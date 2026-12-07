package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

object SyncState {
    const val SYNCED = "SYNCED"
    const val PENDING_UPLOAD = "PENDING_UPLOAD"
}

@Entity(tableName = "threads")
data class ThreadEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val encryptedLabel: String,
    val labelIv: String,
    val relationshipType: String,
    val latestHealthScore: Int,
    val analysisCount: Int,
    val updatedAtMillis: Long,
    val syncState: String
)

@Entity(tableName = "analyses")
data class AnalysisEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val threadId: String,
    val analyzedDay: String,
    val healthScore: Int,
    val warmthScore: Int,
    val clarityScore: Int,
    val tensionScore: Int,
    val primaryTone: String,
    val inputSource: String,
    val dominantCategoriesCsv: String,
    val encryptedPayload: String,
    val payloadIv: String,
    val createdAtMillis: Long,
    val syncState: String
)

@Entity(tableName = "daily_summaries")
data class DailySummaryEntity(
    @PrimaryKey val dayKey: String,
    val userId: String,
    val averageScore: Int,
    val entryCount: Int,
    val encryptedDigest: String,
    val digestIv: String,
    val updatedAtMillis: Long,
    val syncState: String
)

@Entity(tableName = "coaching_sessions")
data class CoachingSessionEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val targetPattern: String,
    val exerciseType: String,
    val completed: Boolean,
    val encryptedNotes: String,
    val notesIv: String,
    val createdAtMillis: Long,
    val syncState: String
)

@Entity(
    tableName = "weekly_sentiment_scores",
    primaryKeys = ["userId", "weekKey"]
)
data class WeeklySentimentEntity(
    val userId: String,
    val weekKey: String,
    val weekLabel: String,
    val weekStartMillis: Long,
    val averageSentimentScore: Float,
    val averageWarmthScore: Float,
    val averageTensionScore: Float,
    val conversationCount: Int,
    val dominantTone: String,
    val isManualCheckIn: Boolean = false,
    val updatedAtMillis: Long
)
