package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ThreadEntity::class,
        AnalysisEntity::class,
        DailySummaryEntity::class,
        CoachingSessionEntity::class,
        WeeklySentimentEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun vaultDao(): VaultDao

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `weekly_sentiment_scores` (
                        `userId` TEXT NOT NULL,
                        `weekKey` TEXT NOT NULL,
                        `weekLabel` TEXT NOT NULL,
                        `weekStartMillis` INTEGER NOT NULL,
                        `averageSentimentScore` REAL NOT NULL,
                        `averageWarmthScore` REAL NOT NULL,
                        `averageTensionScore` REAL NOT NULL,
                        `conversationCount` INTEGER NOT NULL,
                        `dominantTone` TEXT NOT NULL,
                        `isManualCheckIn` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`userId`, `weekKey`)
                    )
                    """.trimIndent()
                )
            }
        }

        @Volatile
        private var instance: VaultDatabase? = null

        fun getInstance(context: Context): VaultDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    VaultDatabase::class.java,
                    "haventone_encrypted_vault.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
