package com.tagflow.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ChangeHistoryEntity::class, CachedLyricsEntity::class],
    version = 2,
    exportSchema = true
)
abstract class TagFlowDatabase : RoomDatabase() {
    abstract fun changeHistoryDao(): ChangeHistoryDao
    abstract fun lyricsCacheDao(): LyricsCacheDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE change_history ADD COLUMN cover_hash TEXT")
                database.execSQL(
                    "UPDATE change_history SET cover_hash = (" +
                    "  SELECT json_extract(json_extract(before_snapshot, '$.cover'), '$.hash') " +
                    "  WHERE json_extract(before_snapshot, '$.cover') IS NOT NULL " +
                    "    AND json_extract(json_extract(before_snapshot, '$.cover'), '$.hash') IS NOT NULL" +
                    "  LIMIT 1" +
                    ")"
                )
            }
        }
    }
}