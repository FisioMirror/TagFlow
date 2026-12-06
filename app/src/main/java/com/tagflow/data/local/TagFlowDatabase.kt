package com.tagflow.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ChangeHistoryEntity::class, CachedLyricsEntity::class, CachedTrackEntity::class, AutoFixItemEntity::class],
    version = 4,
    exportSchema = true
)
abstract class TagFlowDatabase : RoomDatabase() {
    abstract fun changeHistoryDao(): ChangeHistoryDao
    abstract fun lyricsCacheDao(): LyricsCacheDao
    abstract fun cachedTrackDao(): CachedTrackDao
    abstract fun autoFixDao(): AutoFixDao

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

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS `cached_tracks` (" +
                        "`media_store_id` INTEGER NOT NULL, " +
                        "`uri` TEXT NOT NULL, " +
                        "`display_name` TEXT NOT NULL, " +
                        "`title` TEXT, " +
                        "`artist` TEXT, " +
                        "`album_artist` TEXT, " +
                        "`album` TEXT, " +
                        "`year` INTEGER, " +
                        "`genre` TEXT, " +
                        "`track_number` INTEGER, " +
                        "`track_total` INTEGER, " +
                        "`disc_number` INTEGER, " +
                        "`disc_total` INTEGER, " +
                        "`duration_ms` INTEGER NOT NULL, " +
                        "`size_bytes` INTEGER NOT NULL, " +
                        "`mime_type` TEXT, " +
                        "`relative_path` TEXT NOT NULL, " +
                        "`date_modified` INTEGER NOT NULL, " +
                        "`format` TEXT NOT NULL, " +
                        "`sidecar_uri` TEXT, " +
                        "`sidecar_display_name` TEXT, " +
                        "`sidecar_format` TEXT, " +
                        "`last_seen_at` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`media_store_id`))"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS `autofix_items` (" +
                        "`media_store_id` INTEGER NOT NULL, " +
                        "`track_uri` TEXT NOT NULL, " +
                        "`snapshot_title` TEXT, " +
                        "`snapshot_artist` TEXT, " +
                        "`snapshot_album` TEXT, " +
                        "`status` TEXT NOT NULL, " +
                        "`attempt_count` INTEGER NOT NULL, " +
                        "`last_error` TEXT, " +
                        "`applied_fields` TEXT, " +
                        "`source` TEXT, " +
                        "`created_at` INTEGER NOT NULL, " +
                        "`updated_at` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`media_store_id`))"
                )
            }
        }
    }
}