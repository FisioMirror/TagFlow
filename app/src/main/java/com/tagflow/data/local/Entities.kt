package com.tagflow.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "change_history")
data class ChangeHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "track_uri") val trackUri: String,
    @ColumnInfo(name = "track_title") val trackTitle: String,
    @ColumnInfo(name = "artist") val artist: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "before_snapshot") val beforeSnapshot: String,
    @ColumnInfo(name = "after_snapshot") val afterSnapshot: String,
    @ColumnInfo(name = "applied_fields") val appliedFields: String,
    @ColumnInfo(name = "reverted_at") val revertedAt: Long? = null,
    @ColumnInfo(name = "cover_hash") val coverHash: String? = null
)

@Entity(tableName = "lyrics_cache")
data class CachedLyricsEntity(
    @PrimaryKey @ColumnInfo(name = "cache_key") val cacheKey: String,
    @ColumnInfo(name = "track_title") val trackTitle: String,
    @ColumnInfo(name = "artist_name") val artistName: String,
    @ColumnInfo(name = "album_name") val albumName: String?,
    @ColumnInfo(name = "duration_ms") val durationMs: Long?,
    @ColumnInfo(name = "synced_lyrics") val syncedLyrics: String?,
    @ColumnInfo(name = "plain_lyrics") val plainLyrics: String?,
    @ColumnInfo(name = "source") val source: String,
    @ColumnInfo(name = "fetched_at") val fetchedAt: Long,
    @ColumnInfo(name = "expires_at") val expiresAt: Long
)