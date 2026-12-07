package com.example.data.remote

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.DecryptedAnalysis
import com.example.data.model.DecryptedAnalysisPayload
import com.example.data.model.DecryptedDailyDigestPayload
import com.example.data.model.PatternCategory
import com.example.data.model.PatternEvidence
import com.example.data.model.PatternValence
import com.example.data.model.RephrasingScript
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

data class AiAnalysisOutput(
    val healthScore: Int,
    val warmthScore: Int,
    val clarityScore: Int,
    val tensionScore: Int,
    val primaryTone: String,
    val dominantCategories: List<PatternCategory>,
    val payload: DecryptedAnalysisPayload
)

class AiAnalyzerRepository {

    private val streamingSentimentModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_FLASH,
            systemInstruction = content {
                text(
                    "You are HavenTone, a calm, objective relationship communication coach. " +
                        "Provide concise, compassionate real-time tone & sentiment feedback in 2-3 short sentences. " +
                        "Note warmth, tension, or subtle friction cues without sounding judgmental."
                )
            }
        )
    }

    private val analysisSchema = Schema.obj(
        properties = mapOf(
            "healthScore" to Schema.integer("Overall communication health score from 0 to 100"),
            "warmthScore" to Schema.integer("Emotional warmth and care score from 0 to 100"),
            "clarityScore" to Schema.integer("Clarity and directness score from 0 to 100"),
            "tensionScore" to Schema.integer("Tension, conflict, or defensiveness score from 0 to 100"),
            "primaryTone" to Schema.string("One or two word primary tone label, e.g. Warm & Open, Guarded, Tense"),
            "toneTags" to Schema.array(
                items = Schema.string(),
                description = "Up to 4 concise tone tags"
            ),
            "summaryFeedback" to Schema.string("Calm 2-3 sentence summary of conversation health and dynamics"),
            "recommendedCoachFocus" to Schema.string("Actionable focus area for the user's long-term communication habits"),
            "extractedTranscript" to Schema.string("If images were provided, brief transcribed text excerpt; otherwise empty string"),
            "patterns" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "category" to Schema.enumeration(
                            PatternCategory.entries.map { it.name },
                            description = "Specific nuanced communication pattern category"
                        ),
                        "valence" to Schema.enumeration(
                            PatternValence.entries.map { it.name },
                            description = "HEALTHY, FRICTION, or RED_FLAG"
                        ),
                        "severity" to Schema.enumeration(
                            listOf("LOW", "MODERATE", "HIGH"),
                            description = "Impact level"
                        ),
                        "quotedExcerpt" to Schema.string("Specific verbatim quote or phrase from the conversation illustrating this pattern"),
                        "dynamicExplanation" to Schema.string("Why this quote exemplifies the pattern and how it affects the relationship dynamic"),
                        "constructiveShift" to Schema.string("Specific habit or mindset shift to improve this dynamic")
                    )
                ),
                description = "2 to 5 categorized patterns with verbatim message quotes"
            ),
            "rephrasingScripts" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "originalSnippet" to Schema.string("Phrase from the conversation that escalated tension or ambiguity"),
                        "suggestedRewrite" to Schema.string("Calm, empathetic, clear alternative phrasing"),
                        "whyItHelps" to Schema.string("Brief explanation of why this phrasing improves safety and clarity")
                    )
                ),
                description = "1 to 3 concrete before/after rephrasing scripts"
            )
        )
    )

    private val structuredAnalysisModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_FLASH,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = analysisSchema
            },
            systemInstruction = content {
                text(
                    "You are HavenTone, an expert relationship communication analyst trained in Gottman dynamics, " +
                        "Nonviolent Communication, and healthy boundary setting. Analyze text messages or conversation screenshots " +
                        "with nuance and empathy. Always detect specific patterns—such as STONEWALLING, DEFENSIVE_REACTION, " +
                        "EXCESSIVE_CRITICISM, CONTEMPT, GUILT_FRAMING, PASSIVE_AGGRESSION, MIXED_SIGNALS, MISUNDERSTANDING, " +
                        "as well as healthy habits like ACTIVE_VALIDATION, CLEAR_BOUNDARIES, REPAIR_ATTEMPT, and EMPATHETIC_REFLECTION. " +
                        "Always quote exact verbatim snippets from the provided messages as evidence for each pattern."
                )
            }
        )
    }

    private val dailyDigestSchema = Schema.obj(
        properties = mapOf(
            "emotionalWeather" to Schema.string("2-4 word poetic yet clear summary of today's relational climate"),
            "narrativeSummary" to Schema.string("3-4 sentence synthesis of today's conversations and relational patterns"),
            "strengthsObserved" to Schema.array(items = Schema.string(), description = "2-3 healthy habits demonstrated today"),
            "watchPatterns" to Schema.array(items = Schema.string(), description = "1-3 recurring friction or red-flag dynamics to watch"),
            "habitActionStep" to Schema.string("One concrete, compassionate daily communication habit experiment for tomorrow")
        )
    )

    private val dailyDigestModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_FLASH,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = dailyDigestSchema
            }
        )
    }

    private val coachingFeedbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_FLASH,
            systemInstruction = content {
                text(
                    "You are a gentle, practical relationship communication coach. Evaluate the user's drafted practice message " +
                        "(e.g., an 'I' statement, active listening mirror, or boundary script) against their target pattern. " +
                        "Give 3-4 sentences: highlight what worked warmly, note one subtle improvement if helpful, and offer a polished optional variation."
                )
            }
        )
    }

    fun streamRealTimeSentiment(text: String): Flow<String> = flow {
        val trimmed = text.trim()
        if (trimmed.length < 12) return@flow
        val prompt = "Give a brief real-time emotional tone read on this in-progress message exchange:\n\n$trimmed"
        val accumulated = StringBuilder()
        try {
            withTimeout(TIMEOUT_MS) {
                streamingSentimentModel.generateContentStream(prompt).collect { chunk ->
                    val piece = chunk.text.orEmpty()
                    if (piece.isNotEmpty()) {
                        accumulated.append(piece)
                        emit(accumulated.toString())
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Real-time tone stream timed out", e)
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Real-time tone stream failed", e)
            throw e
        }
    }

    suspend fun analyzeConversation(
        messageText: String,
        screenshots: List<Bitmap>,
        threadName: String,
        relationshipType: String,
        scrubRawAfterAnalysis: Boolean
    ): AiAnalysisOutput {
        try {
            val promptContent = content {
                text(
                    "Relationship context: '$threadName' ($relationshipType).\n" +
                        "Analyze the conversation below (text and/or attached chat screenshots) for emotional tone, " +
                        "health score, subtle red flags, friction patterns (stonewalling, defensive reactions, excessive criticism, " +
                        "misunderstandings, passive aggression, guilt framing), and healthy communication habits. " +
                        "Quote specific verbatim phrases from the messages in each pattern.\n\n" +
                        if (messageText.isNotBlank()) "Messages:\n$messageText" else "Please read and analyze the attached conversation screenshot(s)."
                )
                screenshots.take(3).forEach { bmp ->
                    image(bmp)
                }
            }

            val response = withTimeout(TIMEOUT_MS) {
                structuredAnalysisModel.generateContent(promptContent)
            }
            val rawJson = response.text
                ?: throw IllegalStateException("AI returned an empty analysis response.")

            val json = JSONObject(rawJson)
            val health = json.optInt("healthScore", 70).coerceIn(0, 100)
            val warmth = json.optInt("warmthScore", 65).coerceIn(0, 100)
            val clarity = json.optInt("clarityScore", 65).coerceIn(0, 100)
            val tension = json.optInt("tensionScore", 30).coerceIn(0, 100)
            val primaryTone = json.optString("primaryTone", "Reflective").take(60).ifBlank { "Reflective" }

            val tagsArr = json.optJSONArray("toneTags") ?: JSONArray()
            val tags = (0 until tagsArr.length()).mapNotNull { tagsArr.optString(it).takeIf { s -> s.isNotBlank() } }.take(5)

            val patternsArr = json.optJSONArray("patterns") ?: JSONArray()
            val evidences = (0 until patternsArr.length()).mapNotNull { idx ->
                val obj = patternsArr.optJSONObject(idx) ?: return@mapNotNull null
                val category = PatternCategory.fromRaw(obj.optString("category"))
                val valence = PatternValence.fromRaw(obj.optString("valence", category.defaultValence.name))
                PatternEvidence(
                    category = category,
                    valence = valence,
                    severity = obj.optString("severity", "MODERATE"),
                    quotedExcerpt = obj.optString("quotedExcerpt", ""),
                    dynamicExplanation = obj.optString("dynamicExplanation", ""),
                    constructiveShift = obj.optString("constructiveShift", "")
                )
            }

            val scriptsArr = json.optJSONArray("rephrasingScripts") ?: JSONArray()
            val scripts = (0 until scriptsArr.length()).mapNotNull { idx ->
                val obj = scriptsArr.optJSONObject(idx) ?: return@mapNotNull null
                RephrasingScript(
                    originalSnippet = obj.optString("originalSnippet", ""),
                    suggestedRewrite = obj.optString("suggestedRewrite", ""),
                    whyItHelps = obj.optString("whyItHelps", "")
                )
            }

            val extractedText = json.optString("extractedTranscript", "")
            val storedExcerpt = if (scrubRawAfterAnalysis) {
                "[Raw message text scrubbed per privacy setting]"
            } else {
                messageText.ifBlank { extractedText }.take(2500)
            }

            val dominantCategories = evidences.map { it.category }.distinct().take(10)

            return AiAnalysisOutput(
                healthScore = health,
                warmthScore = warmth,
                clarityScore = clarity,
                tensionScore = tension,
                primaryTone = primaryTone,
                dominantCategories = dominantCategories,
                payload = DecryptedAnalysisPayload(
                    rawMessageExcerpt = storedExcerpt,
                    summaryFeedback = json.optString("summaryFeedback", ""),
                    toneTags = tags,
                    patternEvidences = evidences,
                    rephrasingScripts = scripts,
                    recommendedCoachFocus = json.optString("recommendedCoachFocus", "")
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Structured conversation analysis timed out", e)
            throw IllegalStateException("Analysis timed out after 60 seconds. Please try again.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Structured conversation analysis failed", e)
            throw e
        }
    }

    suspend fun generateDailySummary(
        dayKey: String,
        analyses: List<DecryptedAnalysis>
    ): DecryptedDailyDigestPayload {
        try {
            val digestInput = analyses.joinToString("\n---\n") { item ->
                val patterns = item.payload.patternEvidences.joinToString("; ") {
                    "${it.category.title} (${it.valence.label}): \"${it.quotedExcerpt}\""
                }
                "Thread: ${item.threadLabel} | Health: ${item.healthScore}/100 | Tone: ${item.primaryTone}\n" +
                    "Summary: ${item.payload.summaryFeedback}\nPatterns: $patterns"
            }

            val prompt = "Synthesize a calm daily relationship summary for $dayKey based on these analyzed exchanges:\n\n$digestInput"
            val response = withTimeout(TIMEOUT_MS) {
                dailyDigestModel.generateContent(prompt)
            }
            val json = JSONObject(response.text ?: throw IllegalStateException("Empty daily summary response."))
            val strengthsArr = json.optJSONArray("strengthsObserved") ?: JSONArray()
            val watchArr = json.optJSONArray("watchPatterns") ?: JSONArray()

            return DecryptedDailyDigestPayload(
                emotionalWeather = json.optString("emotionalWeather", "Calm & Reflective"),
                narrativeSummary = json.optString("narrativeSummary", ""),
                strengthsObserved = (0 until strengthsArr.length()).map { strengthsArr.optString(it) }.filter { it.isNotBlank() },
                watchPatterns = (0 until watchArr.length()).map { watchArr.optString(it) }.filter { it.isNotBlank() },
                habitActionStep = json.optString("habitActionStep", "")
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Daily summary timed out", e)
            throw IllegalStateException("Daily summary timed out. Please retry.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Daily summary failed", e)
            throw e
        }
    }

    suspend fun evaluateCoachingPractice(
        exerciseTitle: String,
        targetPattern: PatternCategory,
        sourceQuote: String,
        userDraft: String
    ): String {
        try {
            val prompt = buildString {
                appendLine("Exercise: $exerciseTitle")
                appendLine("Target pattern to transform: ${targetPattern.title}")
                if (sourceQuote.isNotBlank()) {
                    appendLine("Recent message example from history: \"$sourceQuote\"")
                }
                appendLine("User's drafted practice message:")
                appendLine(userDraft)
                appendLine("\nGive warm, specific coaching feedback and a refined optional phrasing.")
            }
            val response = withTimeout(TIMEOUT_MS) {
                coachingFeedbackModel.generateContent(prompt)
            }
            return response.text?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Coach returned an empty response.")
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Coaching evaluation timed out", e)
            throw IllegalStateException("Coaching feedback timed out. Please try again.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Coaching evaluation failed", e)
            throw e
        }
    }

    private companion object {
        const val TAG = "AiAnalyzerRepo"
        const val MODEL_FLASH = "gemini-3.8-flash"
        const val TIMEOUT_MS = 60_000L
    }
}
