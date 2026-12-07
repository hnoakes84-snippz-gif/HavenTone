package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultDao {
    @Query("SELECT * FROM threads WHERE userId = :userId ORDER BY updatedAtMillis DESC")
    fun observeThreads(userId: String): Flow<List<ThreadEntity>>

    @Query("SELECT * FROM threads WHERE userId = :userId AND syncState = :syncState")
    suspend fun getThreadsBySyncState(userId: String, syncState: String): List<ThreadEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertThread(thread: ThreadEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertThreads(threads: List<ThreadEntity>)

    @Query("SELECT * FROM analyses WHERE userId = :userId ORDER BY createdAtMillis DESC")
    fun observeAnalyses(userId: String): Flow<List<AnalysisEntity>>

    @Query("SELECT * FROM analyses WHERE userId = :userId AND syncState = :syncState")
    suspend fun getAnalysesBySyncState(userId: String, syncState: String): List<AnalysisEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAnalysis(analysis: AnalysisEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAnalyses(analyses: List<AnalysisEntity>)

    @Query("DELETE FROM analyses WHERE userId = :userId AND id = :analysisId")
    suspend fun deleteAnalysis(userId: String, analysisId: String)

    @Query("SELECT * FROM daily_summaries WHERE userId = :userId ORDER BY dayKey DESC")
    fun observeDailySummaries(userId: String): Flow<List<DailySummaryEntity>>

    @Query("SELECT * FROM daily_summaries WHERE userId = :userId AND syncState = :syncState")
    suspend fun getSummariesBySyncState(userId: String, syncState: String): List<DailySummaryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailySummary(summary: DailySummaryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailySummaries(summaries: List<DailySummaryEntity>)

    @Query("SELECT * FROM coaching_sessions WHERE userId = :userId ORDER BY createdAtMillis DESC")
    fun observeCoachingSessions(userId: String): Flow<List<CoachingSessionEntity>>

    @Query("SELECT * FROM coaching_sessions WHERE userId = :userId AND syncState = :syncState")
    suspend fun getCoachingBySyncState(userId: String, syncState: String): List<CoachingSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCoachingSession(session: CoachingSessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCoachingSessions(sessions: List<CoachingSessionEntity>)

    @Query("DELETE FROM threads WHERE userId = :userId")
    suspend fun clearThreadsForUser(userId: String)

    @Query("DELETE FROM analyses WHERE userId = :userId")
    suspend fun clearAnalysesForUser(userId: String)

    @Query("DELETE FROM daily_summaries WHERE userId = :userId")
    suspend fun clearSummariesForUser(userId: String)

    @Query("DELETE FROM coaching_sessions WHERE userId = :userId")
    suspend fun clearCoachingForUser(userId: String)

    @Query("SELECT * FROM analyses WHERE userId = :userId ORDER BY createdAtMillis ASC")
    suspend fun getAnalysesOnce(userId: String): List<AnalysisEntity>

    @Query("SELECT * FROM weekly_sentiment_scores WHERE userId = :userId ORDER BY weekStartMillis ASC")
    fun observeWeeklySentiments(userId: String): Flow<List<WeeklySentimentEntity>>

    @Query("SELECT * FROM weekly_sentiment_scores WHERE userId = :userId ORDER BY weekStartMillis ASC")
    suspend fun getWeeklySentimentsOnce(userId: String): List<WeeklySentimentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeeklySentiment(score: WeeklySentimentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeeklySentiments(scores: List<WeeklySentimentEntity>)

    @Query("DELETE FROM weekly_sentiment_scores WHERE userId = :userId AND weekKey = :weekKey")
    suspend fun deleteWeeklySentiment(userId: String, weekKey: String)

    @Query("DELETE FROM weekly_sentiment_scores WHERE userId = :userId")
    suspend fun clearWeeklySentimentsForUser(userId: String)
}
