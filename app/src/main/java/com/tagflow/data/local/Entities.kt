package com.tagflow.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.tagflow.domain.model.AudioFormat
import com.tagflow.domain.model.LyricsFormat
import com.tagflow.domain.model.SidecarLyrics
import com.tagflow.domain.model.Track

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

@Entity(tableName = "cached_tracks")
data class CachedTrackEntity(
    @PrimaryKey @ColumnInfo(name = "media_store_id") val mediaStoreId: Long,
    @ColumnInfo(name = "uri") val uri: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "title") val title: String?,
    @ColumnInfo(name = "artist") val artist: String?,
    @ColumnInfo(name = "album_artist") val albumArtist: String?,
    @ColumnInfo(name = "album") val album: String?,
    @ColumnInfo(name = "year") val year: Int?,
    @ColumnInfo(name = "genre") val genre: String?,
    @ColumnInfo(name = "track_number") val trackNumber: Int?,
    @ColumnInfo(name = "track_total") val trackTotal: Int?,
    @ColumnInfo(name = "disc_number") val discNumber: Int?,
    @ColumnInfo(name = "disc_total") val discTotal: Int?,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "mime_type") val mimeType: String?,
    @ColumnInfo(name = "relative_path") val relativePath: String,
    @ColumnInfo(name = "date_modified") val dateModified: Long,
    @ColumnInfo(name = "format") val format: String,
    @ColumnInfo(name = "sidecar_uri") val sidecarUri: String? = null,
    @ColumnInfo(name = "sidecar_display_name") val sidecarDisplayName: String? = null,
    @ColumnInfo(name = "sidecar_format") val sidecarFormat: String? = null,
    @ColumnInfo(name = "last_seen_at") val lastSeenAt: Long
)

fun CachedTrackEntity.toTrack(): Track = Track(
    uri = uri,
    mediaStoreId = mediaStoreId,
    displayName = displayName,
    title = title,
    artist = artist,
    albumArtist = albumArtist,
    album = album,
    year = year,
    genre = genre,
    trackNumber = trackNumber,
    trackTotal = trackTotal,
    discNumber = discNumber,
    discTotal = discTotal,
    durationMs = durationMs,
    sizeBytes = sizeBytes,
    mimeType = mimeType,
    relativePath = relativePath,
    dateModified = dateModified,
    format = format.toAudioFormat(),
    sidecar = toSidecar()
)

fun CachedTrackEntity.toSidecar(): SidecarLyrics? = sidecarUri?.let { uri ->
    SidecarLyrics(
        uri = uri,
        displayName = sidecarDisplayName.orEmpty(),
        format = sidecarFormat.toLyricsFormat()
    )
}

fun Track.toCachedEntity(lastSeenAt: Long): CachedTrackEntity = CachedTrackEntity(
    mediaStoreId = mediaStoreId,
    uri = uri,
    displayName = displayName,
    title = title,
    artist = artist,
    albumArtist = albumArtist,
    album = album,
    year = year,
    genre = genre,
    trackNumber = trackNumber,
    trackTotal = trackTotal,
    discNumber = discNumber,
    discTotal = discTotal,
    durationMs = durationMs,
    sizeBytes = sizeBytes,
    mimeType = mimeType,
    relativePath = relativePath,
    dateModified = dateModified,
    format = format.name,
    sidecarUri = sidecar?.uri,
    sidecarDisplayName = sidecar?.displayName,
    sidecarFormat = sidecar?.format?.name,
    lastSeenAt = lastSeenAt
)

private fun String.toAudioFormat(): AudioFormat =
    AudioFormat.entries.firstOrNull { it.name == this } ?: AudioFormat.UNKNOWN

private fun String?.toLyricsFormat(): LyricsFormat =
    LyricsFormat.entries.firstOrNull { it.name == this } ?: LyricsFormat.LRC