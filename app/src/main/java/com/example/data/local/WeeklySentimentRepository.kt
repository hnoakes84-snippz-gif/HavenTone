package com.example.data.local

import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class WeekBucketInfo(
    val weekKey: String,
    val weekLabel: String,
    val weekStartMillis: Long
)

object WeeklyBucketHelper {
    private const val MILLIS_PER_DAY = 86_400_000L

    fun bucketForTimestamp(timestampMillis: Long): WeekBucketInfo {
        val cal = Calendar.getInstance(Locale.US).apply {
            firstDayOfWeek = Calendar.MONDAY
            minimalDaysInFirstWeek = 4
            timeInMillis = timestampMillis
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val weekStartMillis = cal.timeInMillis
        val isoYear = cal.get(Calendar.YEAR)
        val isoWeek = cal.get(Calendar.WEEK_OF_YEAR)
        // Handle edge case where late December belongs to week 1 of next year
        val month = cal.get(Calendar.MONTH)
        val adjustedYear = when {
            month == Calendar.DECEMBER && isoWeek == 1 -> isoYear + 1
            month == Calendar.JANUARY && isoWeek >= 52 -> isoYear - 1
            else -> isoYear
        }
        val weekKey = String.format(Locale.US, "%04d-W%02d", adjustedYear, isoWeek)
        val weekLabel = SimpleDateFormat("MMM d", Locale.US).format(Date(weekStartMillis))
        return WeekBucketInfo(
            weekKey = weekKey,
            weekLabel = weekLabel,
            weekStartMillis = weekStartMillis
        )
    }

    fun bucketForWeeksAgo(weeksAgo: Int, nowMillis: Long = System.currentTimeMillis()): WeekBucketInfo {
        val targetMillis = nowMillis - (weeksAgo.coerceAtLeast(0).toLong() * 7L * MILLIS_PER_DAY)
        return bucketForTimestamp(targetMillis)
    }
}

class WeeklySentimentRepository(
    private val dao: VaultDao
) {
    fun observeWeeklySentiments(userId: String): Flow<List<WeeklySentimentEntity>> =
        dao.observeWeeklySentiments(userId)

    fun observeAnalysesForSync(userId: String): Flow<List<AnalysisEntity>> =
        dao.observeAnalyses(userId)

    suspend fun syncWeeksFromAnalyses(userId: String): List<WeeklySentimentEntity> {
        val analyses = dao.getAnalysesOnce(userId)
        val existing = dao.getWeeklySentimentsOnce(userId).associateBy { it.weekKey }

        if (analyses.isEmpty()) {
            return existing.values.sortedBy { it.weekStartMillis }
        }

        val grouped = analyses.groupBy { analysis ->
            WeeklyBucketHelper.bucketForTimestamp(analysis.createdAtMillis)
        }

        val aggregated = grouped.map { (bucket, entries) ->
            val avgSentiment = entries.map { it.healthScore.toFloat() }.average().toFloat()
            val avgWarmth = entries.map { it.warmthScore.toFloat() }.average().toFloat()
            val avgTension = entries.map { it.tensionScore.toFloat() }.average().toFloat()
            val dominantTone = entries
                .groupingBy { it.primaryTone.ifBlank { "Balanced" } }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key ?: "Balanced"
            val latestEntryMillis = entries.maxOfOrNull { it.createdAtMillis } ?: System.currentTimeMillis()

            WeeklySentimentEntity(
                userId = userId,
                weekKey = bucket.weekKey,
                weekLabel = bucket.weekLabel,
                weekStartMillis = bucket.weekStartMillis,
                averageSentimentScore = avgSentiment.coerceIn(0f, 100f),
                averageWarmthScore = avgWarmth.coerceIn(0f, 100f),
                averageTensionScore = avgTension.coerceIn(0f, 100f),
                conversationCount = entries.size,
                dominantTone = dominantTone,
                isManualCheckIn = false,
                updatedAtMillis = latestEntryMillis
            )
        }

        if (aggregated.isNotEmpty()) {
            dao.upsertWeeklySentiments(aggregated)
        }

        // Remove stale auto-derived rows whose underlying analyses were all deleted
        val activeKeys = aggregated.map { it.weekKey }.toSet()
        existing.values
            .filter { !it.isManualCheckIn && it.weekKey !in activeKeys }
            .forEach { stale -> dao.deleteWeeklySentiment(userId, stale.weekKey) }

        return dao.getWeeklySentimentsOnce(userId)
    }

    suspend fun recordWeeklyCheckIn(
        userId: String,
        weeksAgo: Int,
        sentimentScore: Float,
        warmthScore: Float,
        tensionScore: Float,
        dominantTone: String
    ): WeeklySentimentEntity {
        val bucket = WeeklyBucketHelper.bucketForWeeksAgo(weeksAgo)
        val entity = WeeklySentimentEntity(
            userId = userId,
            weekKey = bucket.weekKey,
            weekLabel = bucket.weekLabel,
            weekStartMillis = bucket.weekStartMillis,
            averageSentimentScore = sentimentScore.coerceIn(0f, 100f),
            averageWarmthScore = warmthScore.coerceIn(0f, 100f),
            averageTensionScore = tensionScore.coerceIn(0f, 100f),
            conversationCount = 1,
            dominantTone = dominantTone.trim().ifBlank { "Reflective" }.take(32),
            isManualCheckIn = true,
            updatedAtMillis = System.currentTimeMillis()
        )
        dao.upsertWeeklySentiment(entity)
        return entity
    }

    suspend fun deleteWeekScore(userId: String, weekKey: String) {
        dao.deleteWeeklySentiment(userId, weekKey)
    }
}
