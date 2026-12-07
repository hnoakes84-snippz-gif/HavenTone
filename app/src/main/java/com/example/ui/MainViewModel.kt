package com.example.ui

import android.app.Activity
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.billing.BillingManager
import com.example.billing.BillingOffer
import com.example.billing.BillingUiStatus
import com.example.billing.PendingPurchaseVerification
import com.example.data.model.CoachingExerciseTemplate
import com.example.data.model.CoachingLibrary
import com.example.data.model.DecryptedAnalysis
import com.example.data.model.DecryptedCoachingNotesPayload
import com.example.data.model.DecryptedCoachingSession
import com.example.data.model.DecryptedDailySummary
import com.example.data.model.DecryptedThread
import com.example.data.model.EntitlementDoc
import com.example.data.model.EntitlementStatus
import com.example.data.model.InputSource
import com.example.data.model.PatternCategory
import com.example.data.model.PatternValence
import com.example.data.model.PlanTier
import com.example.data.model.RelationshipType
import com.example.data.model.UserProfileDoc
import com.example.data.model.VerifiedEntitlementState
import com.example.data.remote.AiAnalyzerRepository
import com.example.data.remote.VaultSyncRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface VaultGateState {
    data object Checking : VaultGateState
    data object NeedsSetup : VaultGateState
    data object NeedsUnlock : VaultGateState
    data object Unlocked : VaultGateState
}

sealed interface LiveToneState {
    data object Idle : LiveToneState
    data object StreamingStart : LiveToneState
    data class Streaming(val text: String) : LiveToneState
    data class Error(val message: String) : LiveToneState
}

sealed interface AnalysisRunState {
    data object Idle : AnalysisRunState
    data object Running : AnalysisRunState
    data class Completed(val analysis: DecryptedAnalysis) : AnalysisRunState
    data object QuotaReached : AnalysisRunState
    data class Error(val message: String) : AnalysisRunState
}

sealed interface DigestRunState {
    data object Idle : DigestRunState
    data object Generating : DigestRunState
    data class Error(val message: String) : DigestRunState
}

sealed interface CoachingRunState {
    data object Idle : CoachingRunState
    data object Evaluating : CoachingRunState
    data class FeedbackReady(val feedback: String) : CoachingRunState
    data class Error(val message: String) : CoachingRunState
}

data class RankedCoachingRecommendation(
    val template: CoachingExerciseTemplate,
    val matchedPattern: PatternCategory?,
    val matchCount: Int,
    val sampleQuoteFromHistory: String
)

class MainViewModel(
    private val syncRepo: VaultSyncRepository,
    private val aiRepo: AiAnalyzerRepository,
    private val billingManager: BillingManager,
    private val currentUserId: String
) : ViewModel() {

    private val _vaultGateState = MutableStateFlow<VaultGateState>(VaultGateState.Checking)
    val vaultGateState: StateFlow<VaultGateState> = _vaultGateState.asStateFlow()

    private val _vaultError = MutableStateFlow<String?>(null)
    val vaultError: StateFlow<String?> = _vaultError.asStateFlow()

    private val _userProfile = MutableStateFlow<UserProfileDoc?>(null)
    val userProfile: StateFlow<UserProfileDoc?> = _userProfile.asStateFlow()

    private val _entitlementDoc = MutableStateFlow<EntitlementDoc?>(null)
    private val _cachedOfflineEntitlement = MutableStateFlow<VerifiedEntitlementState?>(null)

    val entitlementState: StateFlow<VerifiedEntitlementState> = combine(
        _entitlementDoc,
        _userProfile,
        _cachedOfflineEntitlement
    ) { doc, profile, cached ->
        val now = System.currentTimeMillis()
        when {
            doc != null -> {
                val status = EntitlementStatus.fromRaw(doc.status)
                val tier = if (status.grantsAccess && (doc.expiresAtMillis == 0L || now < doc.expiresAtMillis)) {
                    PlanTier.fromRaw(doc.planTier)
                } else {
                    PlanTier.FREE
                }
                VerifiedEntitlementState(
                    tier = tier,
                    status = status,
                    expiresAtMillis = doc.expiresAtMillis,
                    autoRenewing = doc.autoRenewing,
                    source = doc.source,
                    isOfflineCached = false
                )
            }
            cached != null && now < cached.expiresAtMillis -> cached
            profile != null && PlanTier.fromRaw(profile.planTier).isPro -> {
                VerifiedEntitlementState(
                    tier = PlanTier.fromRaw(profile.planTier),
                    status = EntitlementStatus.ACTIVE,
                    expiresAtMillis = 0L,
                    autoRenewing = true,
                    source = "GOOGLE_PLAY",
                    isOfflineCached = false
                )
            }
            else -> VerifiedEntitlementState(
                tier = PlanTier.FREE,
                status = EntitlementStatus.FREE,
                expiresAtMillis = 0L,
                autoRenewing = false,
                source = "NONE",
                isOfflineCached = false
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = VerifiedEntitlementState(
            tier = PlanTier.FREE,
            status = EntitlementStatus.FREE,
            expiresAtMillis = 0L,
            autoRenewing = false,
            source = "NONE"
        )
    )

    private val _syncStatusMessage = MutableStateFlow<String?>(null)
    val syncStatusMessage: StateFlow<String?> = _syncStatusMessage.asStateFlow()

    private val _isOnline = MutableStateFlow(syncRepo.isOnline())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _liveToneState = MutableStateFlow<LiveToneState>(LiveToneState.Idle)
    val liveToneState: StateFlow<LiveToneState> = _liveToneState.asStateFlow()

    private val _analysisRunState = MutableStateFlow<AnalysisRunState>(AnalysisRunState.Idle)
    val analysisRunState: StateFlow<AnalysisRunState> = _analysisRunState.asStateFlow()

    private val _digestRunState = MutableStateFlow<DigestRunState>(DigestRunState.Idle)
    val digestRunState: StateFlow<DigestRunState> = _digestRunState.asStateFlow()

    private val _coachingRunState = MutableStateFlow<CoachingRunState>(CoachingRunState.Idle)
    val coachingRunState: StateFlow<CoachingRunState> = _coachingRunState.asStateFlow()

    private val _selectedThreadFilterId = MutableStateFlow<String?>(null)
    val selectedThreadFilterId: StateFlow<String?> = _selectedThreadFilterId.asStateFlow()

    private val _selectedRangeDays = MutableStateFlow(30)
    val selectedRangeDays: StateFlow<Int> = _selectedRangeDays.asStateFlow()

    private val _sharedDraftText = MutableStateFlow("")
    val sharedDraftText: StateFlow<String> = _sharedDraftText.asStateFlow()

    private val _sharedInputSource = MutableStateFlow(InputSource.PASTE)
    val sharedInputSource: StateFlow<InputSource> = _sharedInputSource.asStateFlow()

    val billingStatus: StateFlow<BillingUiStatus> = billingManager.billingStatus
    val billingMessage: StateFlow<String?> = billingManager.lastPurchaseMessage

    val threads: StateFlow<List<DecryptedThread>> = syncRepo.observeDecryptedThreads(currentUserId)
        .catch { err ->
            handleStreamFailure("threads", err)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val analyses: StateFlow<List<DecryptedAnalysis>> = syncRepo.observeDecryptedAnalyses(currentUserId)
        .catch { err ->
            handleStreamFailure("analyses", err)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val dailySummaries: StateFlow<List<DecryptedDailySummary>> = syncRepo.observeDecryptedDailySummaries(currentUserId)
        .catch { err ->
            handleStreamFailure("daily_summaries", err)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val coachingSessions: StateFlow<List<DecryptedCoachingSession>> = syncRepo.observeDecryptedCoachingSessions(currentUserId)
        .catch { err ->
            handleStreamFailure("coaching_sessions", err)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val coachingRecommendations: StateFlow<List<RankedCoachingRecommendation>> =
        analyses.combine(coachingSessions) { history, _ ->
            buildRankedCoaching(history)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private var liveToneJob: Job? = null

    init {
        billingManager.startConnection()
        bootstrapVaultAndSync()
    }

    private fun bootstrapVaultAndSync() {
        viewModelScope.launch {
            launch {
                _cachedOfflineEntitlement.value = syncRepo.readCachedEntitlement(currentUserId)
            }

            // Observe authoritative server-verified entitlement
            launch {
                syncRepo.observeEntitlement(currentUserId)
                    .catch { err -> handleStreamFailure("entitlements", err) }
                    .collect { doc ->
                        _entitlementDoc.value = doc
                    }
            }

            // Observe remote profile
            launch {
                syncRepo.observeUserProfile(currentUserId)
                    .catch { err ->
                        handleStreamFailure("user_profile", err)
                        // Offline or uninitialized fallback check
                        if (_vaultGateState.value == VaultGateState.Checking) {
                            val unlocked = syncRepo.cryptoEngine.isVaultUnlocked() ||
                                syncRepo.tryAutoUnlockWithKeystore(currentUserId)
                            _vaultGateState.value = if (unlocked) VaultGateState.Unlocked else VaultGateState.NeedsSetup
                        }
                    }
                    .collect { profile ->
                        _userProfile.value = profile
                        if (profile == null) {
                            _vaultGateState.value = VaultGateState.NeedsSetup
                        } else if (syncRepo.cryptoEngine.isVaultUnlocked()) {
                            _vaultGateState.value = VaultGateState.Unlocked
                        } else {
                            val unlocked = syncRepo.tryAutoUnlockWithKeystore(currentUserId)
                            _vaultGateState.value = if (unlocked) VaultGateState.Unlocked else VaultGateState.NeedsUnlock
                        }
                    }
            }

            // Remote -> Room sync listeners
            launch {
                syncRepo.syncRemoteThreadsIntoLocal(currentUserId)
                    .catch { err -> handleStreamFailure("sync_threads", err) }
                    .collect()
            }
            launch {
                syncRepo.syncRemoteAnalysesIntoLocal(currentUserId)
                    .catch { err -> handleStreamFailure("sync_analyses", err) }
                    .collect()
            }
            launch {
                syncRepo.syncRemoteSummariesIntoLocal(currentUserId)
                    .catch { err -> handleStreamFailure("sync_summaries", err) }
                    .collect()
            }
            launch {
                syncRepo.syncRemoteCoachingIntoLocal(currentUserId)
                    .catch { err -> handleStreamFailure("sync_coaching", err) }
                    .collect()
            }

            // Flush offline mutations if online
            launch {
                _isOnline.value = syncRepo.isOnline()
                if (_isOnline.value && syncRepo.cryptoEngine.isVaultUnlocked()) {
                    syncRepo.flushPendingUploads()
                }
            }
        }
    }

    private fun handleStreamFailure(source: String, error: Throwable) {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        val root = fsError ?: error
        Log.w(TAG, "Stream error [$source]: ${root.message}", root)
        _syncStatusMessage.value = root.localizedMessage ?: "Sync paused (offline vault active)"
    }

    fun refreshConnectivityAndSync() {
        viewModelScope.launch {
            _isOnline.value = syncRepo.isOnline()
            if (!_isOnline.value) {
                _syncStatusMessage.value = "Offline mode: changes saved safely to local encrypted vault."
                return@launch
            }
            val synced = syncRepo.flushPendingUploads()
            _syncStatusMessage.value = if (synced > 0) {
                "Synced $synced encrypted item(s) across devices."
            } else {
                "Encrypted cloud vault is up to date."
            }
        }
    }

    fun clearSyncStatusMessage() {
        _syncStatusMessage.value = null
    }

    fun setupNewPassphrase(passphrase: String, enableQuickUnlock: Boolean) {
        if (passphrase.length < 6) {
            _vaultError.value = "Please enter at least 6 characters for your recovery passphrase."
            return
        }
        viewModelScope.launch {
            _vaultError.value = null
            val res = syncRepo.initializeNewVault(passphrase, enableQuickUnlock)
            if (res.isSuccess) {
                _vaultGateState.value = VaultGateState.Unlocked
            } else {
                _vaultError.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to create encrypted vault."
            }
        }
    }

    fun unlockWithPassphrase(passphrase: String, enableQuickUnlock: Boolean) {
        val profile = _userProfile.value
        if (profile == null) {
            _vaultError.value = "Vault profile not loaded yet. Check connection or create a new vault."
            return
        }
        viewModelScope.launch {
            _vaultError.value = null
            val ok = syncRepo.unlockVaultWithPassphrase(profile, passphrase, enableQuickUnlock)
            if (ok) {
                _vaultGateState.value = VaultGateState.Unlocked
                syncRepo.flushPendingUploads()
            } else {
                _vaultError.value = "Incorrect recovery passphrase. Please try again."
            }
        }
    }

    fun rotatePassphrase(newPassphrase: String, onDone: (Boolean, String) -> Unit) {
        if (newPassphrase.length < 6) {
            onDone(false, "Passphrase must be at least 6 characters.")
            return
        }
        viewModelScope.launch {
            val res = syncRepo.rotateVaultPassphrase(newPassphrase)
            if (res.isSuccess) {
                onDone(true, "Recovery passphrase updated and re-wrapped.")
            } else {
                onDone(false, res.exceptionOrNull()?.localizedMessage ?: "Failed to update passphrase.")
            }
        }
    }

    fun lockVaultNow() {
        syncRepo.cryptoEngine.lockVault()
        _vaultGateState.value = VaultGateState.NeedsUnlock
    }

    fun setAutoScrubRawText(enabled: Boolean) {
        viewModelScope.launch {
            syncRepo.updateAutoScrubSetting(enabled)
        }
    }

    fun setSharedInput(text: String, source: InputSource) {
        _sharedDraftText.value = text
        _sharedInputSource.value = source
    }

    fun consumeSharedDraftText() {
        _sharedDraftText.value = ""
        _sharedInputSource.value = InputSource.PASTE
    }

    fun createThread(name: String, type: RelationshipType, onCreated: (DecryptedThread?) -> Unit) {
        if (name.isBlank()) return
        val tier = entitlementState.value.tier
        if (threads.value.size >= tier.maxThreads) {
            _syncStatusMessage.value = "Free Sanctuary allows up to ${tier.maxThreads} relationship threads. Upgrade to Pro for unlimited threads."
            onCreated(null)
            return
        }
        viewModelScope.launch {
            val res = syncRepo.createThread(name, type)
            onCreated(res.getOrNull())
        }
    }

    fun setThreadFilter(threadId: String?) {
        _selectedThreadFilterId.value = threadId
    }

    fun setRangeDays(days: Int) {
        _selectedRangeDays.value = days
    }

    fun onMessageTextChangedForLiveTone(text: String) {
        liveToneJob?.cancel()
        if (text.trim().length < 24) {
            _liveToneState.value = LiveToneState.Idle
            return
        }
        liveToneJob = viewModelScope.launch {
            delay(850L)
            _liveToneState.value = LiveToneState.StreamingStart
            try {
                aiRepo.streamRealTimeSentiment(text).collect { streamed ->
                    _liveToneState.value = LiveToneState.Streaming(streamed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _liveToneState.value = LiveToneState.Error(
                    e.localizedMessage ?: "Live tone stream unavailable offline."
                )
            }
        }
    }

    fun runConversationAnalysis(
        messageText: String,
        screenshots: List<Bitmap>,
        thread: DecryptedThread?,
        inputSource: InputSource
    ) {
        if (messageText.isBlank() && screenshots.isEmpty()) {
            _analysisRunState.value = AnalysisRunState.Error("Please paste messages, import a chat file, or select a screenshot.")
            return
        }

        val profile = _userProfile.value
        val tier = entitlementState.value.tier
        val today = syncRepo.todayKey()
        val usedToday = if (profile?.lastAnalysisDate == today) profile.dailyAnalysesCount.toInt() else 0
        if (!tier.isPro && usedToday >= tier.dailyFreeQuota) {
            _analysisRunState.value = AnalysisRunState.QuotaReached
            return
        }
        if (!tier.allowsScreenshots && screenshots.isNotEmpty()) {
            _analysisRunState.value = AnalysisRunState.QuotaReached
            return
        }
        if (!tier.allowsFileImport && inputSource == InputSource.FILE) {
            _analysisRunState.value = AnalysisRunState.QuotaReached
            return
        }

        viewModelScope.launch {
            _analysisRunState.value = AnalysisRunState.Running
            try {
                val targetThread = thread ?: threads.value.firstOrNull() ?: run {
                    syncRepo.createThread("Partner", RelationshipType.PARTNER).getOrThrow()
                }
                val scrub = profile?.autoScrubRawText ?: false
                val output = aiRepo.analyzeConversation(
                    messageText = messageText,
                    screenshots = screenshots,
                    threadName = targetThread.label,
                    relationshipType = targetThread.relationshipType.label,
                    scrubRawAfterAnalysis = scrub
                )
                val saveRes = syncRepo.saveAnalysis(targetThread, inputSource, output)
                if (saveRes.isFailure) {
                    throw saveRes.exceptionOrNull() ?: IllegalStateException("Failed to save encrypted analysis.")
                }
                syncRepo.incrementDailyQuota(profile)

                val savedId = saveRes.getOrThrow()
                val completed = DecryptedAnalysis(
                    id = savedId,
                    threadId = targetThread.id,
                    threadLabel = targetThread.label,
                    analyzedDay = today,
                    healthScore = output.healthScore,
                    warmthScore = output.warmthScore,
                    clarityScore = output.clarityScore,
                    tensionScore = output.tensionScore,
                    primaryTone = output.primaryTone,
                    inputSource = inputSource,
                    dominantCategories = output.dominantCategories,
                    payload = output.payload,
                    createdAtMillis = System.currentTimeMillis(),
                    pendingSync = !syncRepo.isOnline()
                )
                _analysisRunState.value = AnalysisRunState.Completed(completed)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _analysisRunState.value = AnalysisRunState.Error(
                    e.localizedMessage ?: "Unable to complete analysis right now."
                )
            }
        }
    }

    fun resetAnalysisRunState() {
        _analysisRunState.value = AnalysisRunState.Idle
    }

    fun generateDailyDigest(dayKey: String) {
        val dayAnalyses = analyses.value.filter { it.analyzedDay == dayKey }
        if (dayAnalyses.isEmpty()) {
            _digestRunState.value = DigestRunState.Error("Analyze at least one conversation on $dayKey to generate its daily summary.")
            return
        }
        val alreadyExists = dailySummaries.value.any { it.dayKey == dayKey }
        viewModelScope.launch {
            _digestRunState.value = DigestRunState.Generating
            try {
                val digest = aiRepo.generateDailySummary(dayKey, dayAnalyses)
                val avg = dayAnalyses.map { it.healthScore }.average().toInt()
                val res = syncRepo.saveDailySummary(dayKey, avg, dayAnalyses.size, digest, alreadyExists)
                if (res.isFailure) {
                    throw res.exceptionOrNull() ?: IllegalStateException("Failed to save summary.")
                }
                _digestRunState.value = DigestRunState.Idle
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _digestRunState.value = DigestRunState.Error(
                    e.localizedMessage ?: "Failed to generate daily summary."
                )
            }
        }
    }

    fun submitCoachingPractice(
        template: CoachingExerciseTemplate,
        targetPattern: PatternCategory,
        sourceQuote: String,
        userDraft: String
    ) {
        if (userDraft.trim().length < 8) {
            _coachingRunState.value = CoachingRunState.Error("Write a short practice reply (at least 8 characters) to receive coaching feedback.")
            return
        }
        viewModelScope.launch {
            _coachingRunState.value = CoachingRunState.Evaluating
            try {
                val feedback = aiRepo.evaluateCoachingPractice(
                    exerciseTitle = template.title,
                    targetPattern = targetPattern,
                    sourceQuote = sourceQuote,
                    userDraft = userDraft
                )
                val notes = DecryptedCoachingNotesPayload(
                    exerciseTitle = template.title,
                    userDraftResponse = userDraft.trim(),
                    aiCoachFeedback = feedback,
                    sourceQuote = sourceQuote
                )
                syncRepo.saveCoachingSession(
                    targetPattern = targetPattern,
                    exerciseType = template.exerciseType,
                    completed = true,
                    notes = notes
                )
                _coachingRunState.value = CoachingRunState.FeedbackReady(feedback)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _coachingRunState.value = CoachingRunState.Error(
                    e.localizedMessage ?: "Unable to reach AI coach right now."
                )
            }
        }
    }

    fun resetCoachingState() {
        _coachingRunState.value = CoachingRunState.Idle
    }

    fun launchSubscriptionPurchase(activity: Activity, offer: BillingOffer) {
        billingManager.launchSubscriptionFlow(activity, offer)
    }

    fun refreshPurchases() {
        billingManager.queryExistingPurchases()
    }

    fun onPurchaseNeedsServerVerification(submission: PendingPurchaseVerification) {
        viewModelScope.launch {
            val res = syncRepo.verifyPurchaseOnServer(submission)
            res.onSuccess { verified ->
                _syncStatusMessage.value = verified.message
                billingManager.clearMessage()
            }.onFailure { err ->
                _syncStatusMessage.value = err.localizedMessage
                    ?: "Purchase captured; waiting for server verification."
            }
        }
    }

    fun buildExportableReflectionMarkdown(): String {
        val history = analyses.value.take(30)
        return buildString {
            appendLine("# HavenTone Decrypted Reflection Report")
            appendLine("Generated: ${syncRepo.todayKey()}")
            appendLine()
            if (history.isEmpty()) {
                appendLine("No analyzed conversations recorded yet.")
            } else {
                val avgHealth = history.map { it.healthScore }.average().toInt()
                appendLine("- Entries Included: ${history.size}")
                appendLine("- Average Health Score: $avgHealth/100")
                appendLine()
                history.forEach { item ->
                    appendLine("## ${item.analyzedDay} — ${item.threadLabel} (${item.healthScore}/100, ${item.primaryTone})")
                    appendLine(item.payload.summaryFeedback)
                    item.payload.patternEvidences.forEach { ev ->
                        appendLine("- **${ev.category.title}** (${ev.valence.label}): \"${ev.quotedExcerpt}\"")
                    }
                    appendLine()
                }
            }
        }
    }

    fun clearBillingMessage() {
        billingManager.clearMessage()
    }

    fun prepareSignOutCleanup() {
        viewModelScope.launch {
            syncRepo.clearLocalKeystoreOnSignOut(currentUserId)
        }
    }

    private fun buildRankedCoaching(history: List<DecryptedAnalysis>): List<RankedCoachingRecommendation> {
        val patternCounts = mutableMapOf<PatternCategory, Int>()
        val sampleQuotes = mutableMapOf<PatternCategory, String>()

        history.forEach { entry ->
            entry.payload.patternEvidences.forEach { ev ->
                if (ev.valence != PatternValence.HEALTHY) {
                    patternCounts[ev.category] = (patternCounts[ev.category] ?: 0) + 1
                    if (!sampleQuotes.containsKey(ev.category) && ev.quotedExcerpt.isNotBlank()) {
                        sampleQuotes[ev.category] = ev.quotedExcerpt
                    }
                }
            }
        }

        return CoachingLibrary.templates.map { template ->
            val bestCategory = template.targetedCategories
                .maxByOrNull { patternCounts[it] ?: 0 }
            val count = bestCategory?.let { patternCounts[it] ?: 0 } ?: 0
            val quote = bestCategory?.let { sampleQuotes[it] }.orEmpty()
            RankedCoachingRecommendation(
                template = template,
                matchedPattern = if (count > 0) bestCategory else template.targetedCategories.firstOrNull(),
                matchCount = count,
                sampleQuoteFromHistory = quote
            )
        }.sortedByDescending { it.matchCount }
    }

    private companion object {
        const val TAG = "MainViewModel"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
