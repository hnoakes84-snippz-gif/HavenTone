package com.example

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AnalysisEntity
import com.example.data.local.SyncState
import com.example.data.local.VaultDatabase
import com.example.data.local.WeeklySentimentRepository
import com.example.data.model.DecryptedAnalysisPayload
import com.example.data.model.PatternCategory
import com.example.data.model.PatternEvidence
import com.example.data.model.PatternValence
import com.example.data.model.RephrasingScript
import com.example.security.CryptoVaultEngine
import com.example.ui.WeeklySentimentUiState
import com.example.ui.WeeklySentimentViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("HavenTone", appName)
    }

    @Test
    fun `crypto vault encrypts decrypts and unwraps with recovery passphrase`() {
        val engine1 = CryptoVaultEngine()
        val wrapped = engine1.generateNewDekAndWrap("tranquil-pass-2026")
        assertTrue(engine1.isVaultUnlocked())

        val payload = DecryptedAnalysisPayload(
            rawMessageExcerpt = "I feel like you never listen to me.",
            summaryFeedback = "Elevated defensiveness detected.",
            toneTags = listOf("Guarded", "Tense"),
            patternEvidences = listOf(
                PatternEvidence(
                    category = PatternCategory.EXCESSIVE_CRITICISM,
                    valence = PatternValence.RED_FLAG,
                    severity = "MODERATE",
                    quotedExcerpt = "you never listen to me",
                    dynamicExplanation = "Global 'never' phrasing triggers defensive pushback.",
                    constructiveShift = "Switch to an observation + 'I' statement."
                )
            ),
            rephrasingScripts = listOf(
                RephrasingScript(
                    originalSnippet = "you never listen",
                    suggestedRewrite = "I felt unheard during our talk earlier.",
                    whyItHelps = "Keeps focus on your experience without blaming."
                )
            ),
            recommendedCoachFocus = "'I' Statement Practice"
        )

        val encrypted = engine1.encryptText(payload.toJsonString())
        assertNotEquals(payload.toJsonString(), encrypted.ciphertextBase64)

        val engine2 = CryptoVaultEngine()
        assertFalse(engine2.unlockWithPassphrase("wrong-passphrase", wrapped))
        assertTrue(engine2.unlockWithPassphrase("tranquil-pass-2026", wrapped))

        val decryptedJson = engine2.decryptText(encrypted)
        val restored = DecryptedAnalysisPayload.fromJsonString(decryptedJson)
        assertEquals(payload.rawMessageExcerpt, restored.rawMessageExcerpt)
        assertEquals(PatternCategory.EXCESSIVE_CRITICISM, restored.patternEvidences.first().category)
        assertEquals("you never listen to me", restored.patternEvidences.first().quotedExcerpt)
    }

    @Test
    fun `weekly sentiment room schema and repository aggregate analyses by week`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val viewModelStore = ViewModelStore()
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val dao = db.vaultDao()
            val repo = WeeklySentimentRepository(dao)
            val now = System.currentTimeMillis()
            val oneWeekMs = 7L * 86_400_000L

            dao.upsertAnalyses(
                listOf(
                    AnalysisEntity(
                        id = "a1",
                        userId = "u1",
                        threadId = "t1",
                        analyzedDay = "2026-11-09",
                        healthScore = 60,
                        warmthScore = 58,
                        clarityScore = 62,
                        tensionScore = 44,
                        primaryTone = "Guarded",
                        inputSource = "PASTE",
                        dominantCategoriesCsv = "DEFENSIVE_REACTION",
                        encryptedPayload = "c1",
                        payloadIv = "iv1",
                        createdAtMillis = now - oneWeekMs,
                        syncState = SyncState.SYNCED
                    ),
                    AnalysisEntity(
                        id = "a2",
                        userId = "u1",
                        threadId = "t1",
                        analyzedDay = "2026-11-16",
                        healthScore = 82,
                        warmthScore = 84,
                        clarityScore = 80,
                        tensionScore = 18,
                        primaryTone = "Warm",
                        inputSource = "PASTE",
                        dominantCategoriesCsv = "ACTIVE_EMPATHY",
                        encryptedPayload = "c2",
                        payloadIv = "iv2",
                        createdAtMillis = now,
                        syncState = SyncState.SYNCED
                    ),
                    AnalysisEntity(
                        id = "a3",
                        userId = "u1",
                        threadId = "t1",
                        analyzedDay = "2026-11-17",
                        healthScore = 90,
                        warmthScore = 88,
                        clarityScore = 88,
                        tensionScore = 12,
                        primaryTone = "Warm",
                        inputSource = "PASTE",
                        dominantCategoriesCsv = "ACTIVE_EMPATHY",
                        encryptedPayload = "c3",
                        payloadIv = "iv3",
                        createdAtMillis = now + 3_600_000L,
                        syncState = SyncState.SYNCED
                    )
                )
            )

            val weeks = repo.syncWeeksFromAnalyses("u1")
            assertEquals(2, weeks.size)
            assertEquals(60f, weeks[0].averageSentimentScore, 0.01f)
            assertEquals(86f, weeks[1].averageSentimentScore, 0.01f)
            assertEquals("Warm", weeks[1].dominantTone)
            assertEquals(2, weeks[1].conversationCount)

            val factory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return WeeklySentimentViewModel(repo, "u1") as T
                }
            }
            val vm = ViewModelProvider(viewModelStore, factory)[WeeklySentimentViewModel::class.java]
            val success = vm.uiState
                .filterIsInstance<WeeklySentimentUiState.Success>()
                .first { it.weeks.size == 2 }
            assertNotNull(success.latestScore)
            assertEquals(86f, success.latestScore!!, 0.01f)
            assertEquals(26f, success.weekOverWeekDelta!!, 0.01f)
        } finally {
            viewModelStore.clear()
            Dispatchers.resetMain()
            db.close()
        }
    }

    @Test
    fun `plan tier gating matrix separates free pro and plus capabilities`() {
        val free = com.example.data.model.PlanTier.FREE
        assertFalse(free.isPro)
        assertFalse(free.isPlus)
        assertEquals(2, free.maxThreads)
        assertEquals(30, free.maxRangeDays)
        assertFalse(free.allowsFileImport)
        assertFalse(free.allowsScreenshots)
        assertFalse(free.allowsFullPatternEvidence)
        assertFalse(free.allowsDailyDigest)
        assertFalse(free.allowsAiCoachingEval)
        assertFalse(free.allowsHistoricalDeepDive)
        assertFalse(free.allowsReportExport)

        val pro = com.example.data.model.PlanTier.PRO_ANNUAL
        assertTrue(pro.isPro)
        assertFalse(pro.isPlus)
        assertEquals(90, pro.maxRangeDays)
        assertTrue(pro.allowsFileImport)
        assertTrue(pro.allowsScreenshots)
        assertTrue(pro.allowsFullPatternEvidence)
        assertTrue(pro.allowsDailyDigest)
        assertTrue(pro.allowsAiCoachingEval)
        assertTrue(pro.allowsHistoricalDeepDive)
        assertFalse(pro.allowsReportExport)

        val plus = com.example.data.model.PlanTier.PLUS_ANNUAL
        assertTrue(plus.isPro)
        assertTrue(plus.isPlus)
        assertEquals(365, plus.maxRangeDays)
        assertTrue(plus.allowsReportExport)
        assertTrue(plus.allowsHistoricalDeepDive)
    }

    @Test
    fun `entitlement status and obfuscated account id hashing behave securely`() {
        assertTrue(com.example.data.model.EntitlementStatus.ACTIVE.grantsAccess)
        assertTrue(com.example.data.model.EntitlementStatus.IN_GRACE_PERIOD.grantsAccess)
        assertTrue(com.example.data.model.EntitlementStatus.CANCELED.grantsAccess)
        assertFalse(com.example.data.model.EntitlementStatus.ON_HOLD.grantsAccess)
        assertFalse(com.example.data.model.EntitlementStatus.EXPIRED.grantsAccess)
        assertFalse(com.example.data.model.EntitlementStatus.REVOKED.grantsAccess)
        assertFalse(com.example.data.model.EntitlementStatus.FREE.grantsAccess)

        val hash1 = com.example.billing.EntitlementVerificationClient.obfuscatedAccountIdForUser("uid_alpha_123")
        val hash2 = com.example.billing.EntitlementVerificationClient.obfuscatedAccountIdForUser("uid_alpha_123")
        val hash3 = com.example.billing.EntitlementVerificationClient.obfuscatedAccountIdForUser("uid_beta_456")

        assertEquals(64, hash1.length)
        assertEquals(hash1, hash2)
        assertNotEquals(hash1, hash3)
        assertFalse(hash1.contains("uid_alpha_123"))
    }
}

