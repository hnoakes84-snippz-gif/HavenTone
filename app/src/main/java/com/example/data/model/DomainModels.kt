package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import org.json.JSONArray
import org.json.JSONObject

enum class PlanTier(
    val displayName: String,
    val shortBadge: String,
    val dailyFreeQuota: Int,
    val maxThreads: Int,
    val maxRangeDays: Int,
    val allowsFileImport: Boolean,
    val allowsScreenshots: Boolean,
    val allowsFullPatternEvidence: Boolean,
    val allowsDailyDigest: Boolean,
    val allowsAiCoachingEval: Boolean,
    val allowsHistoricalDeepDive: Boolean,
    val allowsReportExport: Boolean
) {
    FREE(
        displayName = "Free Sanctuary",
        shortBadge = "Free",
        dailyFreeQuota = 3,
        maxThreads = 2,
        maxRangeDays = 30,
        allowsFileImport = false,
        allowsScreenshots = false,
        allowsFullPatternEvidence = false,
        allowsDailyDigest = false,
        allowsAiCoachingEval = false,
        allowsHistoricalDeepDive = false,
        allowsReportExport = false
    ),
    PRO_MONTHLY(
        displayName = "HavenTone Pro Monthly",
        shortBadge = "Pro",
        dailyFreeQuota = Int.MAX_VALUE,
        maxThreads = Int.MAX_VALUE,
        maxRangeDays = 90,
        allowsFileImport = true,
        allowsScreenshots = true,
        allowsFullPatternEvidence = true,
        allowsDailyDigest = true,
        allowsAiCoachingEval = true,
        allowsHistoricalDeepDive = true,
        allowsReportExport = false
    ),
    PRO_ANNUAL(
        displayName = "HavenTone Pro Annual",
        shortBadge = "Pro",
        dailyFreeQuota = Int.MAX_VALUE,
        maxThreads = Int.MAX_VALUE,
        maxRangeDays = 90,
        allowsFileImport = true,
        allowsScreenshots = true,
        allowsFullPatternEvidence = true,
        allowsDailyDigest = true,
        allowsAiCoachingEval = true,
        allowsHistoricalDeepDive = true,
        allowsReportExport = false
    ),
    PLUS_MONTHLY(
        displayName = "HavenTone Plus Monthly",
        shortBadge = "Plus",
        dailyFreeQuota = Int.MAX_VALUE,
        maxThreads = Int.MAX_VALUE,
        maxRangeDays = 365,
        allowsFileImport = true,
        allowsScreenshots = true,
        allowsFullPatternEvidence = true,
        allowsDailyDigest = true,
        allowsAiCoachingEval = true,
        allowsHistoricalDeepDive = true,
        allowsReportExport = true
    ),
    PLUS_ANNUAL(
        displayName = "HavenTone Plus Annual",
        shortBadge = "Plus",
        dailyFreeQuota = Int.MAX_VALUE,
        maxThreads = Int.MAX_VALUE,
        maxRangeDays = 365,
        allowsFileImport = true,
        allowsScreenshots = true,
        allowsFullPatternEvidence = true,
        allowsDailyDigest = true,
        allowsAiCoachingEval = true,
        allowsHistoricalDeepDive = true,
        allowsReportExport = true
    );

    val isPro: Boolean get() = this != FREE
    val isPlus: Boolean get() = this == PLUS_MONTHLY || this == PLUS_ANNUAL

    companion object {
        fun fromRaw(raw: String?): PlanTier =
            entries.firstOrNull { it.name == raw } ?: FREE
    }
}

enum class EntitlementStatus(val label: String) {
    FREE("Free Tier"),
    ACTIVE("Verified Active"),
    IN_GRACE_PERIOD("Grace Period — Check Billing"),
    ON_HOLD("Payment On Hold"),
    CANCELED("Cancelled (Active Until Period End)"),
    EXPIRED("Expired"),
    REVOKED("Revoked");

    val grantsAccess: Boolean
        get() = this == ACTIVE || this == IN_GRACE_PERIOD || this == CANCELED

    companion object {
        fun fromRaw(raw: String?): EntitlementStatus =
            entries.firstOrNull { it.name == raw } ?: FREE
    }
}

data class VerifiedEntitlementState(
    val tier: PlanTier,
    val status: EntitlementStatus,
    val expiresAtMillis: Long,
    val autoRenewing: Boolean,
    val source: String,
    val isOfflineCached: Boolean = false
)

enum class RelationshipType(val label: String) {
    PARTNER("Partner"),
    FRIEND("Friend"),
    FAMILY("Family"),
    COLLEAGUE("Colleague");

    companion object {
        fun fromRaw(raw: String?): RelationshipType =
            entries.firstOrNull { it.name == raw } ?: PARTNER
    }
}

enum class InputSource(val label: String) {
    PASTE("Pasted"),
    SHARE("Shared"),
    FILE("Chat File"),
    SCREENSHOT("Screenshot");

    companion object {
        fun fromRaw(raw: String?): InputSource =
            entries.firstOrNull { it.name == raw } ?: PASTE
    }
}

enum class PatternValence(val label: String) {
    HEALTHY("Healthy Habit"),
    FRICTION("Friction Pattern"),
    RED_FLAG("Red Flag");

    companion object {
        fun fromRaw(raw: String?): PatternValence =
            entries.firstOrNull { it.name == raw } ?: FRICTION
    }
}

enum class PatternCategory(
    val title: String,
    val defaultValence: PatternValence,
    val coachingExerciseType: String
) {
    STONEWALLING("Stonewalling", PatternValence.RED_FLAG, "DE_ESCALATION_PAUSE"),
    DEFENSIVE_REACTION("Defensive Reaction", PatternValence.FRICTION, "I_STATEMENT_PRACTICE"),
    EXCESSIVE_CRITICISM("Excessive Criticism", PatternValence.RED_FLAG, "GENTLE_STARTUP"),
    CONTEMPT("Contempt / Dismissal", PatternValence.RED_FLAG, "BOUNDARY_CLARITY"),
    GUILT_FRAMING("Guilt Framing", PatternValence.RED_FLAG, "BOUNDARY_CLARITY"),
    PASSIVE_AGGRESSION("Passive Aggression", PatternValence.FRICTION, "GENTLE_STARTUP"),
    MIXED_SIGNALS("Mixed Signals", PatternValence.FRICTION, "ACTIVE_LISTENING_MIRROR"),
    MISUNDERSTANDING("Misunderstanding Loop", PatternValence.FRICTION, "ACTIVE_LISTENING_MIRROR"),
    ACTIVE_VALIDATION("Active Validation", PatternValence.HEALTHY, "ACTIVE_LISTENING_MIRROR"),
    CLEAR_BOUNDARIES("Clear Boundaries", PatternValence.HEALTHY, "BOUNDARY_CLARITY"),
    REPAIR_ATTEMPT("Repair Attempt", PatternValence.HEALTHY, "DE_ESCALATION_PAUSE"),
    EMPATHETIC_REFLECTION("Empathetic Reflection", PatternValence.HEALTHY, "I_STATEMENT_PRACTICE");

    companion object {
        fun fromRaw(raw: String?): PatternCategory =
            entries.firstOrNull { it.name == raw } ?: MISUNDERSTANDING
    }
}

// --- FIRESTORE DOCUMENTS (1:1 parity with firestore.rules) ---

@Keep
@IgnoreExtraProperties
data class UserProfileDoc(
    val userId: String = "",
    val planTier: String = PlanTier.FREE.name,
    val dailyAnalysesCount: Long = 0L,
    val lastAnalysisDate: String = "",
    val passphraseSalt: String = "",
    val wrappedDek: String = "",
    val wrappedDekIv: String = "",
    val autoScrubRawText: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EntitlementDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val planTier: String = PlanTier.FREE.name,
    val status: String = EntitlementStatus.FREE.name,
    val productId: String = "",
    val source: String = "NONE",
    val autoRenewing: Boolean = false,
    val expiresAtMillis: Long = 0L,
    @ServerTimestamp val verifiedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ThreadDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val encryptedLabel: String = "",
    val labelIv: String = "",
    val relationshipType: String = RelationshipType.PARTNER.name,
    val latestHealthScore: Long = 75L,
    val analysisCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AnalysisDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val threadId: String = "",
    val analyzedDay: String = "",
    val healthScore: Long = 75L,
    val warmthScore: Long = 70L,
    val clarityScore: Long = 70L,
    val tensionScore: Long = 25L,
    val primaryTone: String = "Reflective",
    val inputSource: String = InputSource.PASTE.name,
    val dominantCategories: List<String> = emptyList(),
    val encryptedPayload: String = "",
    val payloadIv: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DailySummaryDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val dayKey: String = "",
    val averageScore: Long = 75L,
    val entryCount: Long = 1L,
    val encryptedDigest: String = "",
    val digestIv: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CoachingSessionDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val targetPattern: String = "",
    val exerciseType: String = "",
    val completed: Boolean = false,
    val encryptedNotes: String = "",
    val notesIv: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

// --- DECRYPTED IN-MEMORY DOMAIN MODELS ---

data class PatternEvidence(
    val category: PatternCategory,
    val valence: PatternValence,
    val severity: String,
    val quotedExcerpt: String,
    val dynamicExplanation: String,
    val constructiveShift: String
)

data class RephrasingScript(
    val originalSnippet: String,
    val suggestedRewrite: String,
    val whyItHelps: String
)

data class DecryptedAnalysisPayload(
    val rawMessageExcerpt: String,
    val summaryFeedback: String,
    val toneTags: List<String>,
    val patternEvidences: List<PatternEvidence>,
    val rephrasingScripts: List<RephrasingScript>,
    val recommendedCoachFocus: String
) {
    fun toJsonString(): String {
        val obj = JSONObject()
        obj.put("rawMessageExcerpt", rawMessageExcerpt)
        obj.put("summaryFeedback", summaryFeedback)
        obj.put("recommendedCoachFocus", recommendedCoachFocus)
        obj.put("toneTags", JSONArray(toneTags))

        val patternsArr = JSONArray()
        patternEvidences.forEach { ev ->
            patternsArr.put(
                JSONObject().apply {
                    put("category", ev.category.name)
                    put("valence", ev.valence.name)
                    put("severity", ev.severity)
                    put("quotedExcerpt", ev.quotedExcerpt)
                    put("dynamicExplanation", ev.dynamicExplanation)
                    put("constructiveShift", ev.constructiveShift)
                }
            )
        }
        obj.put("patternEvidences", patternsArr)

        val rephraseArr = JSONArray()
        rephrasingScripts.forEach { script ->
            rephraseArr.put(
                JSONObject().apply {
                    put("originalSnippet", script.originalSnippet)
                    put("suggestedRewrite", script.suggestedRewrite)
                    put("whyItHelps", script.whyItHelps)
                }
            )
        }
        obj.put("rephrasingScripts", rephraseArr)
        return obj.toString()
    }

    companion object {
        fun fromJsonString(jsonStr: String): DecryptedAnalysisPayload {
            val obj = JSONObject(jsonStr)
            val tagsJson = obj.optJSONArray("toneTags") ?: JSONArray()
            val tags = (0 until tagsJson.length()).mapNotNull { tagsJson.optString(it).takeIf { s -> s.isNotBlank() } }

            val evJson = obj.optJSONArray("patternEvidences") ?: JSONArray()
            val evidences = (0 until evJson.length()).mapNotNull { idx ->
                val item = evJson.optJSONObject(idx) ?: return@mapNotNull null
                val category = PatternCategory.fromRaw(item.optString("category"))
                val valence = PatternValence.fromRaw(item.optString("valence", category.defaultValence.name))
                PatternEvidence(
                    category = category,
                    valence = valence,
                    severity = item.optString("severity", "MODERATE"),
                    quotedExcerpt = item.optString("quotedExcerpt", ""),
                    dynamicExplanation = item.optString("dynamicExplanation", ""),
                    constructiveShift = item.optString("constructiveShift", "")
                )
            }

            val rephraseJson = obj.optJSONArray("rephrasingScripts") ?: JSONArray()
            val scripts = (0 until rephraseJson.length()).mapNotNull { idx ->
                val item = rephraseJson.optJSONObject(idx) ?: return@mapNotNull null
                RephrasingScript(
                    originalSnippet = item.optString("originalSnippet", ""),
                    suggestedRewrite = item.optString("suggestedRewrite", ""),
                    whyItHelps = item.optString("whyItHelps", "")
                )
            }

            return DecryptedAnalysisPayload(
                rawMessageExcerpt = obj.optString("rawMessageExcerpt", ""),
                summaryFeedback = obj.optString("summaryFeedback", ""),
                toneTags = tags,
                patternEvidences = evidences,
                rephrasingScripts = scripts,
                recommendedCoachFocus = obj.optString("recommendedCoachFocus", "")
            )
        }
    }
}

data class DecryptedThread(
    val id: String,
    val label: String,
    val relationshipType: RelationshipType,
    val latestHealthScore: Int,
    val analysisCount: Int,
    val updatedAtMillis: Long,
    val pendingSync: Boolean
)

data class DecryptedAnalysis(
    val id: String,
    val threadId: String,
    val threadLabel: String,
    val analyzedDay: String,
    val healthScore: Int,
    val warmthScore: Int,
    val clarityScore: Int,
    val tensionScore: Int,
    val primaryTone: String,
    val inputSource: InputSource,
    val dominantCategories: List<PatternCategory>,
    val payload: DecryptedAnalysisPayload,
    val createdAtMillis: Long,
    val pendingSync: Boolean
)

data class DecryptedDailyDigestPayload(
    val emotionalWeather: String,
    val narrativeSummary: String,
    val strengthsObserved: List<String>,
    val watchPatterns: List<String>,
    val habitActionStep: String
) {
    fun toJsonString(): String = JSONObject().apply {
        put("emotionalWeather", emotionalWeather)
        put("narrativeSummary", narrativeSummary)
        put("strengthsObserved", JSONArray(strengthsObserved))
        put("watchPatterns", JSONArray(watchPatterns))
        put("habitActionStep", habitActionStep)
    }.toString()

    companion object {
        fun fromJsonString(jsonStr: String): DecryptedDailyDigestPayload {
            val obj = JSONObject(jsonStr)
            val strengthsArr = obj.optJSONArray("strengthsObserved") ?: JSONArray()
            val watchArr = obj.optJSONArray("watchPatterns") ?: JSONArray()
            return DecryptedDailyDigestPayload(
                emotionalWeather = obj.optString("emotionalWeather", ""),
                narrativeSummary = obj.optString("narrativeSummary", ""),
                strengthsObserved = (0 until strengthsArr.length()).map { strengthsArr.optString(it) }.filter { it.isNotBlank() },
                watchPatterns = (0 until watchArr.length()).map { watchArr.optString(it) }.filter { it.isNotBlank() },
                habitActionStep = obj.optString("habitActionStep", "")
            )
        }
    }
}

data class DecryptedDailySummary(
    val dayKey: String,
    val averageScore: Int,
    val entryCount: Int,
    val digest: DecryptedDailyDigestPayload,
    val updatedAtMillis: Long,
    val pendingSync: Boolean
)

data class DecryptedCoachingNotesPayload(
    val exerciseTitle: String,
    val userDraftResponse: String,
    val aiCoachFeedback: String,
    val sourceQuote: String
) {
    fun toJsonString(): String = JSONObject().apply {
        put("exerciseTitle", exerciseTitle)
        put("userDraftResponse", userDraftResponse)
        put("aiCoachFeedback", aiCoachFeedback)
        put("sourceQuote", sourceQuote)
    }.toString()

    companion object {
        fun fromJsonString(jsonStr: String): DecryptedCoachingNotesPayload {
            val obj = JSONObject(jsonStr)
            return DecryptedCoachingNotesPayload(
                exerciseTitle = obj.optString("exerciseTitle", ""),
                userDraftResponse = obj.optString("userDraftResponse", ""),
                aiCoachFeedback = obj.optString("aiCoachFeedback", ""),
                sourceQuote = obj.optString("sourceQuote", "")
            )
        }
    }
}

data class DecryptedCoachingSession(
    val id: String,
    val targetPattern: PatternCategory,
    val exerciseType: String,
    val completed: Boolean,
    val notes: DecryptedCoachingNotesPayload,
    val createdAtMillis: Long,
    val pendingSync: Boolean
)

data class CoachingExerciseTemplate(
    val exerciseType: String,
    val title: String,
    val durationLabel: String,
    val targetedCategories: List<PatternCategory>,
    val description: String,
    val steps: List<String>,
    val practicePrompt: String,
    val exampleScript: String
)

object CoachingLibrary {
    val templates: List<CoachingExerciseTemplate> = listOf(
        CoachingExerciseTemplate(
            exerciseType = "I_STATEMENT_PRACTICE",
            title = "'I' Statement Practice",
            durationLabel = "4 min exercise",
            targetedCategories = listOf(
                PatternCategory.DEFENSIVE_REACTION,
                PatternCategory.EXCESSIVE_CRITICISM,
                PatternCategory.EMPATHETIC_REFLECTION
            ),
            description = "Shift from 'You always...' accusations that trigger defensiveness into grounded statements of your own feelings and needs.",
            steps = listOf(
                "Name the specific observation without judgment ('When plans changed last minute...').",
                "State your primary emotion calmly ('I felt anxious and unheard').",
                "Offer one clear, doable request ('Could we confirm by 5 PM next time?')."
            ),
            practicePrompt = "Rewrite a tense message below using the formula: 'When [situation], I feel [emotion], and I would appreciate [clear request].'",
            exampleScript = "When I didn't hear back until late, I felt worried we weren't on the same page. Next time, could you send a quick one-line update?"
        ),
        CoachingExerciseTemplate(
            exerciseType = "ACTIVE_LISTENING_MIRROR",
            title = "Active Listening Mirror",
            durationLabel = "5 min exercise",
            targetedCategories = listOf(
                PatternCategory.MISUNDERSTANDING,
                PatternCategory.MIXED_SIGNALS,
                PatternCategory.ACTIVE_VALIDATION
            ),
            description = "Break recurring misunderstandings by reflecting what you heard and checking accuracy before offering your rebuttal.",
            steps = listOf(
                "Pause before replying and read the core feeling underneath their words.",
                "Summarize their perspective in your own words ('So what matters most to you here is...').",
                "Ask a curious confirmation question ('Did I get that right, or is there more?')."
            ),
            practicePrompt = "Draft a mirroring reply to a recent confusing or tense exchange that validates their point of view before sharing yours.",
            exampleScript = "It sounds like you felt stretched thin today and needed quiet time rather than problem-solving. Am I reading that right?"
        ),
        CoachingExerciseTemplate(
            exerciseType = "DE_ESCALATION_PAUSE",
            title = "Warmth-Preserving Pause",
            durationLabel = "3 min exercise",
            targetedCategories = listOf(
                PatternCategory.STONEWALLING,
                PatternCategory.REPAIR_ATTEMPT
            ),
            description = "Replace abrupt silence or shutdowns (stonewalling) with a transparent, reassuring time-out that sets a return time.",
            steps = listOf(
                "Acknowledge you feel flooded rather than disappearing mid-thread.",
                "Reassure the relationship connection ('This matters to me').",
                "Give a concrete time when you will re-engage ('Let's pick this up at 7 PM')."
            ),
            practicePrompt = "Write a calm pause message you can use the next time a conversation feels overwhelming.",
            exampleScript = "I care about sorting this out with you, and I'm feeling overwhelmed right now. Let me take 30 minutes to reset and text you at 7:30."
        ),
        CoachingExerciseTemplate(
            exerciseType = "GENTLE_STARTUP",
            title = "Gentle Conversation Startup",
            durationLabel = "4 min exercise",
            targetedCategories = listOf(
                PatternCategory.EXCESSIVE_CRITICISM,
                PatternCategory.PASSIVE_AGGRESSION
            ),
            description = "Raise concerns directly without global character critiques ('you never') or veiled passive-aggressive remarks.",
            steps = listOf(
                "Focus strictly on one present moment rather than past scorekeeping.",
                "State what you want positively instead of listing what went wrong.",
                "Keep tone brief, warm, and collaborative."
            ),
            practicePrompt = "Transform a critical or sarcastic urge into a direct, gentle startup message.",
            exampleScript = "I've been missing our relaxed evenings together—could we set aside 20 minutes tonight phone-free to catch up?"
        ),
        CoachingExerciseTemplate(
            exerciseType = "BOUNDARY_CLARITY",
            title = "Compassionate Boundary Script",
            durationLabel = "5 min exercise",
            targetedCategories = listOf(
                PatternCategory.GUILT_FRAMING,
                PatternCategory.CONTEMPT,
                PatternCategory.CLEAR_BOUNDARIES
            ),
            description = "Respond calmly to guilt-tripping or dismissive remarks by holding a steady, kind boundary without counter-attacking.",
            steps = listOf(
                "Acknowledge the other person's disappointment without absorbing blame.",
                "State your boundary clearly in one sentence without over-explaining.",
                "Offer an alternative if appropriate, or close calmly."
            ),
            practicePrompt = "Practice a steady boundary reply to a message that uses guilt or pressure.",
            exampleScript = "I understand you're disappointed I can't make it tonight. I need to protect my rest this evening, and I'd love to see you Saturday."
        )
    )
}
