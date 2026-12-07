package com.example.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.R
import com.example.billing.EntitlementVerificationClient
import com.example.billing.PendingPurchaseVerification
import com.example.billing.ServerVerificationResult
import com.example.data.local.AnalysisEntity
import com.example.data.local.CoachingSessionEntity
import com.example.data.local.DailySummaryEntity
import com.example.data.local.SyncState
import com.example.data.local.ThreadEntity
import com.example.data.local.VaultDao
import com.example.data.model.AnalysisDoc
import com.example.data.model.CoachingSessionDoc
import com.example.data.model.DailySummaryDoc
import com.example.data.model.DecryptedAnalysis
import com.example.data.model.DecryptedAnalysisPayload
import com.example.data.model.DecryptedCoachingNotesPayload
import com.example.data.model.DecryptedCoachingSession
import com.example.data.model.DecryptedDailyDigestPayload
import com.example.data.model.DecryptedDailySummary
import com.example.data.model.DecryptedThread
import com.example.data.model.EntitlementDoc
import com.example.data.model.EntitlementStatus
import com.example.data.model.InputSource
import com.example.data.model.PatternCategory
import com.example.data.model.PlanTier
import com.example.data.model.RelationshipType
import com.example.data.model.ThreadDoc
import com.example.data.model.UserProfileDoc
import com.example.data.model.VerifiedEntitlementState
import com.example.security.CryptoVaultEngine
import com.example.security.EncryptedEnvelope
import com.example.security.PassphraseWrappedKey
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val Context.vaultPrefsDataStore by preferencesDataStore(name = "haventone_vault_prefs")

class VaultSyncRepository(
    private val db: FirebaseFirestore,
    private val dao: VaultDao,
    val cryptoEngine: CryptoVaultEngine,
    private val appContext: Context,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context, dao: VaultDao, cryptoEngine: CryptoVaultEngine) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        dao = dao,
        cryptoEngine = cryptoEngine,
        appContext = context.applicationContext
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing vault.")

    private fun keyLocalDekCipher(uid: String) = stringPreferencesKey("local_dek_cipher_$uid")
    private fun keyLocalDekIv(uid: String) = stringPreferencesKey("local_dek_iv_$uid")
    private fun keyCachedTier(uid: String) = stringPreferencesKey("cached_entitlement_tier_$uid")
    private fun keyCachedStatus(uid: String) = stringPreferencesKey("cached_entitlement_status_$uid")
    private fun keyCachedExpiry(uid: String) = longPreferencesKey("cached_entitlement_expiry_$uid")
    private fun keyCachedSource(uid: String) = stringPreferencesKey("cached_entitlement_source_$uid")

    private val verificationClient = EntitlementVerificationClient(appContext)

    fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun isOnline(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    // --- USER PROFILE & E2EE KEY LIFECYCLE ---

    fun observeUserProfile(userId: String): Flow<UserProfileDoc?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(UserProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val toLog = fsError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeEntitlement(userId: String): Flow<EntitlementDoc?> = flow {
        val path = "users/$userId/entitlements/current"
        emitAll(
            db.collection("users").document(userId)
                .collection("entitlements").document("current")
                .snapshots()
                .map { snapshot ->
                    val doc = snapshot.toObject(
                        EntitlementDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                    if (doc != null) {
                        cacheVerifiedEntitlement(userId, doc)
                    }
                    doc
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val toLog = fsError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun readCachedEntitlement(userId: String): VerifiedEntitlementState? {
        val prefs = appContext.vaultPrefsDataStore.data.first()
        val rawTier = prefs[keyCachedTier(userId)] ?: return null
        val rawStatus = prefs[keyCachedStatus(userId)] ?: return null
        val expiry = prefs[keyCachedExpiry(userId)] ?: 0L
        val source = prefs[keyCachedSource(userId)] ?: "GOOGLE_PLAY"
        val status = EntitlementStatus.fromRaw(rawStatus)
        val tier = PlanTier.fromRaw(rawTier)
        val now = System.currentTimeMillis()
        if (!status.grantsAccess || (expiry > 0L && now >= expiry)) {
            return null
        }
        return VerifiedEntitlementState(
            tier = tier,
            status = status,
            expiresAtMillis = expiry,
            autoRenewing = status == EntitlementStatus.ACTIVE,
            source = source,
            isOfflineCached = true
        )
    }

    private suspend fun cacheVerifiedEntitlement(userId: String, doc: EntitlementDoc) {
        appContext.vaultPrefsDataStore.edit { prefs ->
            prefs[keyCachedTier(userId)] = doc.planTier
            prefs[keyCachedStatus(userId)] = doc.status
            prefs[keyCachedExpiry(userId)] = doc.expiresAtMillis
            prefs[keyCachedSource(userId)] = doc.source
        }
    }

    suspend fun fetchUserProfileOnce(userId: String): Result<UserProfileDoc?> = try {
        val snap = db.collection("users").document(userId).get().await()
        val doc = snap.toObject(UserProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        Result.success(doc)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, "users/$userId")
        Result.failure(e)
    }

    suspend fun tryAutoUnlockWithKeystore(userId: String): Boolean {
        val prefs = appContext.vaultPrefsDataStore.data.first()
        val cipher = prefs[keyLocalDekCipher(userId)] ?: return false
        val iv = prefs[keyLocalDekIv(userId)] ?: return false
        return cryptoEngine.unlockFromLocalKeystore(userId, EncryptedEnvelope(cipher, iv))
    }

    suspend fun initializeNewVault(passphrase: String, enableQuickUnlock: Boolean): Result<Unit> = try {
        val uid = requireUserId()
        val wrapped = cryptoEngine.generateNewDekAndWrap(passphrase)
        if (enableQuickUnlock) {
            persistLocalKeystoreWrap(uid)
        }
        val payload = mapOf(
            "userId" to uid,
            "planTier" to PlanTier.FREE.name,
            "dailyAnalysesCount" to 0L,
            "lastAnalysisDate" to todayKey(),
            "passphraseSalt" to wrapped.saltBase64,
            "wrappedDek" to wrapped.wrappedDekBase64,
            "wrappedDekIv" to wrapped.wrappedDekIvBase64,
            "autoScrubRawText" to false,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        db.collection("users").document(uid).set(payload).await()
        // Seed a calm default "Partner" thread so the user has an immediate starting point
        createThread("Partner", RelationshipType.PARTNER)
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "users/${auth.currentUser?.uid}")
        Result.failure(e)
    }

    suspend fun unlockVaultWithPassphrase(
        profile: UserProfileDoc,
        passphrase: String,
        enableQuickUnlock: Boolean
    ): Boolean {
        val wrapped = PassphraseWrappedKey(
            saltBase64 = profile.passphraseSalt,
            wrappedDekBase64 = profile.wrappedDek,
            wrappedDekIvBase64 = profile.wrappedDekIv
        )
        val ok = cryptoEngine.unlockWithPassphrase(passphrase, wrapped)
        if (ok && enableQuickUnlock) {
            persistLocalKeystoreWrap(profile.userId)
        }
        return ok
    }

    suspend fun rotateVaultPassphrase(newPassphrase: String): Result<Unit> = try {
        val uid = requireUserId()
        val wrapped = cryptoEngine.wrapCurrentDekWithNewPassphrase(newPassphrase)
        persistLocalKeystoreWrap(uid)
        db.collection("users").document(uid).update(
            mapOf(
                "passphraseSalt" to wrapped.saltBase64,
                "wrappedDek" to wrapped.wrappedDekBase64,
                "wrappedDekIv" to wrapped.wrappedDekIvBase64,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
        Result.failure(e)
    }

    suspend fun updateAutoScrubSetting(enabled: Boolean): Result<Unit> = try {
        val uid = requireUserId()
        db.collection("users").document(uid).update(
            mapOf(
                "autoScrubRawText" to enabled,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
        Result.failure(e)
    }

    suspend fun verifyPurchaseOnServer(
        submission: PendingPurchaseVerification
    ): Result<ServerVerificationResult> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Google Sign-In required to verify purchase."))
        val result = verificationClient.verifyPlayPurchase(submission)
        result.onSuccess { verified ->
            appContext.vaultPrefsDataStore.edit { prefs ->
                prefs[keyCachedTier(uid)] = verified.tier.name
                prefs[keyCachedStatus(uid)] = verified.status.name
                prefs[keyCachedExpiry(uid)] = verified.expiresAtMillis
                prefs[keyCachedSource(uid)] = "GOOGLE_PLAY"
            }
        }
        return result
    }

    suspend fun incrementDailyQuota(currentProfile: UserProfileDoc?): Result<Unit> = try {
        val uid = requireUserId()
        val today = todayKey()
        val nextCount = if (currentProfile?.lastAnalysisDate == today) {
            currentProfile.dailyAnalysesCount + 1L
        } else {
            1L
        }
        db.collection("users").document(uid).update(
            mapOf(
                "dailyAnalysesCount" to nextCount,
                "lastAnalysisDate" to today,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
        Result.failure(e)
    }

    private suspend fun persistLocalKeystoreWrap(userId: String) {
        val envelope = cryptoEngine.wrapCurrentDekForLocalKeystore(userId)
        appContext.vaultPrefsDataStore.edit { prefs ->
            prefs[keyLocalDekCipher(userId)] = envelope.ciphertextBase64
            prefs[keyLocalDekIv(userId)] = envelope.ivBase64
        }
    }

    suspend fun clearLocalKeystoreOnSignOut(userId: String) {
        cryptoEngine.lockVault()
        appContext.vaultPrefsDataStore.edit { prefs ->
            prefs.remove(keyLocalDekCipher(userId))
            prefs.remove(keyLocalDekIv(userId))
        }
    }

    // --- REALTIME FIRESTORE -> ROOM RECONCILIATION ---

    fun syncRemoteThreadsIntoLocal(userId: String): Flow<Unit> =
        db.collection("users").document(userId).collection("threads")
            .snapshots()
            .map { snapshot ->
                val docs = snapshot.toObjects(ThreadDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val entities = docs.map { doc ->
                    ThreadEntity(
                        id = doc.id,
                        userId = doc.userId,
                        encryptedLabel = doc.encryptedLabel,
                        labelIv = doc.labelIv,
                        relationshipType = doc.relationshipType,
                        latestHealthScore = doc.latestHealthScore.toInt(),
                        analysisCount = doc.analysisCount.toInt(),
                        updatedAtMillis = doc.updatedAt?.toDate()?.time ?: System.currentTimeMillis(),
                        syncState = SyncState.SYNCED
                    )
                }
                if (entities.isNotEmpty()) dao.upsertThreads(entities)
            }

    fun syncRemoteAnalysesIntoLocal(userId: String): Flow<Unit> =
        db.collection("users").document(userId).collection("analyses")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snapshot ->
                val docs = snapshot.toObjects(AnalysisDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val entities = docs.map { doc ->
                    AnalysisEntity(
                        id = doc.id,
                        userId = doc.userId,
                        threadId = doc.threadId,
                        analyzedDay = doc.analyzedDay,
                        healthScore = doc.healthScore.toInt(),
                        warmthScore = doc.warmthScore.toInt(),
                        clarityScore = doc.clarityScore.toInt(),
                        tensionScore = doc.tensionScore.toInt(),
                        primaryTone = doc.primaryTone,
                        inputSource = doc.inputSource,
                        dominantCategoriesCsv = doc.dominantCategories.joinToString(","),
                        encryptedPayload = doc.encryptedPayload,
                        payloadIv = doc.payloadIv,
                        createdAtMillis = doc.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                        syncState = SyncState.SYNCED
                    )
                }
                if (entities.isNotEmpty()) dao.upsertAnalyses(entities)
            }

    fun syncRemoteSummariesIntoLocal(userId: String): Flow<Unit> =
        db.collection("users").document(userId).collection("daily_summaries")
            .snapshots()
            .map { snapshot ->
                val docs = snapshot.toObjects(DailySummaryDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val entities = docs.map { doc ->
                    DailySummaryEntity(
                        dayKey = doc.dayKey,
                        userId = doc.userId,
                        averageScore = doc.averageScore.toInt(),
                        entryCount = doc.entryCount.toInt(),
                        encryptedDigest = doc.encryptedDigest,
                        digestIv = doc.digestIv,
                        updatedAtMillis = doc.updatedAt?.toDate()?.time ?: System.currentTimeMillis(),
                        syncState = SyncState.SYNCED
                    )
                }
                if (entities.isNotEmpty()) dao.upsertDailySummaries(entities)
            }

    fun syncRemoteCoachingIntoLocal(userId: String): Flow<Unit> =
        db.collection("users").document(userId).collection("coaching_sessions")
            .snapshots()
            .map { snapshot ->
                val docs = snapshot.toObjects(CoachingSessionDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val entities = docs.map { doc ->
                    CoachingSessionEntity(
                        id = doc.id,
                        userId = doc.userId,
                        targetPattern = doc.targetPattern,
                        exerciseType = doc.exerciseType,
                        completed = doc.completed,
                        encryptedNotes = doc.encryptedNotes,
                        notesIv = doc.notesIv,
                        createdAtMillis = doc.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                        syncState = SyncState.SYNCED
                    )
                }
                if (entities.isNotEmpty()) dao.upsertCoachingSessions(entities)
            }

    // --- DECRYPTED LOCAL ROOM STREAMS (Offline-first source of truth) ---

    fun observeDecryptedThreads(userId: String): Flow<List<DecryptedThread>> =
        combine(dao.observeThreads(userId), cryptoEngine.isUnlocked) { rows, unlocked ->
            if (!unlocked) return@combine emptyList()
            rows.mapNotNull { row ->
                try {
                    val label = cryptoEngine.decryptText(EncryptedEnvelope(row.encryptedLabel, row.labelIv))
                    DecryptedThread(
                        id = row.id,
                        label = label,
                        relationshipType = RelationshipType.fromRaw(row.relationshipType),
                        latestHealthScore = row.latestHealthScore,
                        analysisCount = row.analysisCount,
                        updatedAtMillis = row.updatedAtMillis,
                        pendingSync = row.syncState != SyncState.SYNCED
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to decrypt thread ${row.id}", e)
                    null
                }
            }
        }

    fun observeDecryptedAnalyses(userId: String): Flow<List<DecryptedAnalysis>> =
        combine(
            dao.observeAnalyses(userId),
            observeDecryptedThreads(userId),
            cryptoEngine.isUnlocked
        ) { rows, threads, unlocked ->
            if (!unlocked) return@combine emptyList()
            val threadNames = threads.associate { it.id to it.label }
            rows.mapNotNull { row ->
                try {
                    val jsonStr = cryptoEngine.decryptText(EncryptedEnvelope(row.encryptedPayload, row.payloadIv))
                    val payload = DecryptedAnalysisPayload.fromJsonString(jsonStr)
                    val cats = row.dominantCategoriesCsv
                        .split(",")
                        .filter { it.isNotBlank() }
                        .map { PatternCategory.fromRaw(it) }
                    DecryptedAnalysis(
                        id = row.id,
                        threadId = row.threadId,
                        threadLabel = threadNames[row.threadId] ?: "Conversation",
                        analyzedDay = row.analyzedDay,
                        healthScore = row.healthScore,
                        warmthScore = row.warmthScore,
                        clarityScore = row.clarityScore,
                        tensionScore = row.tensionScore,
                        primaryTone = row.primaryTone,
                        inputSource = InputSource.fromRaw(row.inputSource),
                        dominantCategories = cats,
                        payload = payload,
                        createdAtMillis = row.createdAtMillis,
                        pendingSync = row.syncState != SyncState.SYNCED
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to decrypt analysis ${row.id}", e)
                    null
                }
            }
        }

    fun observeDecryptedDailySummaries(userId: String): Flow<List<DecryptedDailySummary>> =
        combine(dao.observeDailySummaries(userId), cryptoEngine.isUnlocked) { rows, unlocked ->
            if (!unlocked) return@combine emptyList()
            rows.mapNotNull { row ->
                try {
                    val jsonStr = cryptoEngine.decryptText(EncryptedEnvelope(row.encryptedDigest, row.digestIv))
                    val digest = DecryptedDailyDigestPayload.fromJsonString(jsonStr)
                    DecryptedDailySummary(
                        dayKey = row.dayKey,
                        averageScore = row.averageScore,
                        entryCount = row.entryCount,
                        digest = digest,
                        updatedAtMillis = row.updatedAtMillis,
                        pendingSync = row.syncState != SyncState.SYNCED
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to decrypt daily summary ${row.dayKey}", e)
                    null
                }
            }
        }

    fun observeDecryptedCoachingSessions(userId: String): Flow<List<DecryptedCoachingSession>> =
        combine(dao.observeCoachingSessions(userId), cryptoEngine.isUnlocked) { rows, unlocked ->
            if (!unlocked) return@combine emptyList()
            rows.mapNotNull { row ->
                try {
                    val jsonStr = cryptoEngine.decryptText(EncryptedEnvelope(row.encryptedNotes, row.notesIv))
                    val notes = DecryptedCoachingNotesPayload.fromJsonString(jsonStr)
                    DecryptedCoachingSession(
                        id = row.id,
                        targetPattern = PatternCategory.fromRaw(row.targetPattern),
                        exerciseType = row.exerciseType,
                        completed = row.completed,
                        notes = notes,
                        createdAtMillis = row.createdAtMillis,
                        pendingSync = row.syncState != SyncState.SYNCED
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to decrypt coaching session ${row.id}", e)
                    null
                }
            }
        }

    // --- ENCRYPTED WRITES (ROOM FIRST + FIRESTORE SYNC) ---

    suspend fun createThread(label: String, type: RelationshipType): Result<DecryptedThread> {
        val trimmed = label.trim().take(48)
        require(trimmed.isNotBlank()) { "Relationship name cannot be empty." }
        return try {
            val uid = requireUserId()
            val threadId = "thr_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val enc = cryptoEngine.encryptText(trimmed)
            val nowMillis = System.currentTimeMillis()
            val entity = ThreadEntity(
                id = threadId,
                userId = uid,
                encryptedLabel = enc.ciphertextBase64,
                labelIv = enc.ivBase64,
                relationshipType = type.name,
                latestHealthScore = 75,
                analysisCount = 0,
                updatedAtMillis = nowMillis,
                syncState = SyncState.PENDING_UPLOAD
            )
            dao.upsertThread(entity)
            pushThreadToRemote(entity)
            Result.success(
                DecryptedThread(
                    id = threadId,
                    label = trimmed,
                    relationshipType = type,
                    latestHealthScore = 75,
                    analysisCount = 0,
                    updatedAtMillis = nowMillis,
                    pendingSync = false
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveAnalysis(
        thread: DecryptedThread,
        inputSource: InputSource,
        output: AiAnalysisOutput
    ): Result<String> {
        return try {
            val uid = requireUserId()
            val analysisId = "ana_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val day = todayKey()
            val enc = cryptoEngine.encryptText(output.payload.toJsonString())
            val cats = output.dominantCategories.map { it.name }.take(10)
            val nowMillis = System.currentTimeMillis()

            val entity = AnalysisEntity(
                id = analysisId,
                userId = uid,
                threadId = thread.id,
                analyzedDay = day,
                healthScore = output.healthScore,
                warmthScore = output.warmthScore,
                clarityScore = output.clarityScore,
                tensionScore = output.tensionScore,
                primaryTone = output.primaryTone.take(64),
                inputSource = inputSource.name,
                dominantCategoriesCsv = cats.joinToString(","),
                encryptedPayload = enc.ciphertextBase64,
                payloadIv = enc.ivBase64,
                createdAtMillis = nowMillis,
                syncState = SyncState.PENDING_UPLOAD
            )
            dao.upsertAnalysis(entity)

            // Update thread stats locally
            val encLabel = cryptoEngine.encryptText(thread.label)
            val updatedThread = ThreadEntity(
                id = thread.id,
                userId = uid,
                encryptedLabel = encLabel.ciphertextBase64,
                labelIv = encLabel.ivBase64,
                relationshipType = thread.relationshipType.name,
                latestHealthScore = output.healthScore,
                analysisCount = thread.analysisCount + 1,
                updatedAtMillis = nowMillis,
                syncState = SyncState.PENDING_UPLOAD
            )
            dao.upsertThread(updatedThread)

            pushAnalysisToRemote(entity, cats)
            pushThreadUpdateToRemote(updatedThread)
            Result.success(analysisId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveDailySummary(
        dayKey: String,
        averageScore: Int,
        entryCount: Int,
        digest: DecryptedDailyDigestPayload,
        alreadyExists: Boolean
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val enc = cryptoEngine.encryptText(digest.toJsonString())
            val nowMillis = System.currentTimeMillis()
            val entity = DailySummaryEntity(
                dayKey = dayKey,
                userId = uid,
                averageScore = averageScore.coerceIn(0, 100),
                entryCount = entryCount.coerceAtLeast(1),
                encryptedDigest = enc.ciphertextBase64,
                digestIv = enc.ivBase64,
                updatedAtMillis = nowMillis,
                syncState = SyncState.PENDING_UPLOAD
            )
            dao.upsertDailySummary(entity)
            pushSummaryToRemote(entity, alreadyExists)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveCoachingSession(
        targetPattern: PatternCategory,
        exerciseType: String,
        completed: Boolean,
        notes: DecryptedCoachingNotesPayload
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val sessionId = "coa_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val enc = cryptoEngine.encryptText(notes.toJsonString())
            val nowMillis = System.currentTimeMillis()
            val entity = CoachingSessionEntity(
                id = sessionId,
                userId = uid,
                targetPattern = targetPattern.name,
                exerciseType = exerciseType.take(64),
                completed = completed,
                encryptedNotes = enc.ciphertextBase64,
                notesIv = enc.ivBase64,
                createdAtMillis = nowMillis,
                syncState = SyncState.PENDING_UPLOAD
            )
            dao.upsertCoachingSession(entity)
            pushCoachingToRemote(entity)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun flushPendingUploads(): Int {
        val uid = auth.currentUser?.uid ?: return 0
        var syncedCount = 0
        dao.getThreadsBySyncState(uid, SyncState.PENDING_UPLOAD).forEach {
            if (pushThreadToRemote(it)) syncedCount++
        }
        dao.getAnalysesBySyncState(uid, SyncState.PENDING_UPLOAD).forEach {
            val cats = it.dominantCategoriesCsv.split(",").filter { c -> c.isNotBlank() }
            if (pushAnalysisToRemote(it, cats)) syncedCount++
        }
        dao.getSummariesBySyncState(uid, SyncState.PENDING_UPLOAD).forEach {
            if (pushSummaryToRemote(it, alreadyExists = false)) syncedCount++
        }
        dao.getCoachingBySyncState(uid, SyncState.PENDING_UPLOAD).forEach {
            if (pushCoachingToRemote(it)) syncedCount++
        }
        return syncedCount
    }

    private suspend fun pushThreadToRemote(entity: ThreadEntity): Boolean {
        val path = "users/${entity.userId}/threads/${entity.id}"
        return try {
            val payload = mapOf(
                "userId" to entity.userId,
                "encryptedLabel" to entity.encryptedLabel,
                "labelIv" to entity.labelIv,
                "relationshipType" to entity.relationshipType,
                "latestHealthScore" to entity.latestHealthScore.toLong(),
                "analysisCount" to entity.analysisCount.toLong(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.document(path).set(payload).await()
            dao.upsertThread(entity.copy(syncState = SyncState.SYNCED))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            false
        }
    }

    private suspend fun pushThreadUpdateToRemote(entity: ThreadEntity): Boolean {
        val path = "users/${entity.userId}/threads/${entity.id}"
        return try {
            db.document(path).update(
                mapOf(
                    "encryptedLabel" to entity.encryptedLabel,
                    "labelIv" to entity.labelIv,
                    "relationshipType" to entity.relationshipType,
                    "latestHealthScore" to entity.latestHealthScore.toLong(),
                    "analysisCount" to entity.analysisCount.toLong(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            dao.upsertThread(entity.copy(syncState = SyncState.SYNCED))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            false
        }
    }

    private suspend fun pushAnalysisToRemote(entity: AnalysisEntity, cats: List<String>): Boolean {
        val path = "users/${entity.userId}/analyses/${entity.id}"
        return try {
            val payload = mapOf(
                "userId" to entity.userId,
                "threadId" to entity.threadId,
                "analyzedDay" to entity.analyzedDay,
                "healthScore" to entity.healthScore.toLong(),
                "warmthScore" to entity.warmthScore.toLong(),
                "clarityScore" to entity.clarityScore.toLong(),
                "tensionScore" to entity.tensionScore.toLong(),
                "primaryTone" to entity.primaryTone,
                "inputSource" to entity.inputSource,
                "dominantCategories" to cats,
                "encryptedPayload" to entity.encryptedPayload,
                "payloadIv" to entity.payloadIv,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.document(path).set(payload).await()
            dao.upsertAnalysis(entity.copy(syncState = SyncState.SYNCED))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            false
        }
    }

    private suspend fun pushSummaryToRemote(entity: DailySummaryEntity, alreadyExists: Boolean): Boolean {
        val path = "users/${entity.userId}/daily_summaries/${entity.dayKey}"
        return try {
            val docRef = db.document(path)
            if (alreadyExists) {
                docRef.update(
                    mapOf(
                        "averageScore" to entity.averageScore.toLong(),
                        "entryCount" to entity.entryCount.toLong(),
                        "encryptedDigest" to entity.encryptedDigest,
                        "digestIv" to entity.digestIv,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val existingSnap = docRef.get().await()
                if (existingSnap.exists()) {
                    docRef.update(
                        mapOf(
                            "averageScore" to entity.averageScore.toLong(),
                            "entryCount" to entity.entryCount.toLong(),
                            "encryptedDigest" to entity.encryptedDigest,
                            "digestIv" to entity.digestIv,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else {
                    docRef.set(
                        mapOf(
                            "userId" to entity.userId,
                            "dayKey" to entity.dayKey,
                            "averageScore" to entity.averageScore.toLong(),
                            "entryCount" to entity.entryCount.toLong(),
                            "encryptedDigest" to entity.encryptedDigest,
                            "digestIv" to entity.digestIv,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            dao.upsertDailySummary(entity.copy(syncState = SyncState.SYNCED))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            false
        }
    }

    private suspend fun pushCoachingToRemote(entity: CoachingSessionEntity): Boolean {
        val path = "users/${entity.userId}/coaching_sessions/${entity.id}"
        return try {
            val payload = mapOf(
                "userId" to entity.userId,
                "targetPattern" to entity.targetPattern,
                "exerciseType" to entity.exerciseType,
                "completed" to entity.completed,
                "encryptedNotes" to entity.encryptedNotes,
                "notesIv" to entity.notesIv,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.document(path).set(payload).await()
            dao.upsertCoachingSession(entity.copy(syncState = SyncState.SYNCED))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            false
        }
    }

    private companion object {
        const val TAG = "VaultSyncRepo"
    }
}
