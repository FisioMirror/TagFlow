package com.tagflow.ui.library

import com.tagflow.domain.model.TagCompleteness
import com.tagflow.domain.model.Track
import java.text.Normalizer
import java.util.Locale

enum class LibraryLayout(val label: String) {
    TRACKS("Canciones"),
    ALBUMS("Álbumes")
}

data class AlbumGroup(
    val key: String,
    val title: String,
    val artist: String,
    val year: Int?,
    val tracks: List<Track>,
    val representativeTrack: Track,
    val totalDurationMs: Long,
    val missingTagsCount: Int
) {
    val trackCount: Int get() = tracks.size
}

fun groupAlbums(tracks: List<Track>): List<AlbumGroup> =
    tracks
        .groupBy(::albumKey)
        .map { (key, groupTracks) -> buildAlbumGroup(key, groupTracks) }
        .sortedWith(
            compareBy<AlbumGroup> { normalizeAlbumPart(it.artist) }
                .thenBy { it.year ?: Int.MAX_VALUE }
                .thenBy { normalizeAlbumPart(it.title) }
        )

fun albumKey(track: Track): String {
    val album = track.album?.takeIf { it.isNotBlank() }
    if (album == null) {
        return FOLDER_PREFIX + normalizeAlbumPart(track.relativePath)
    }
    val albumArtist = track.albumArtist?.takeIf { it.isNotBlank() }
        ?: track.artist?.takeIf { it.isNotBlank() }
        ?: UNKNOWN_ARTIST
    return normalizeAlbumPart(albumArtist) + KEY_SEPARATOR + normalizeAlbumPart(album)
}

private fun buildAlbumGroup(key: String, tracks: List<Track>): AlbumGroup {
    val orderedTracks = tracks.sortedWith(
        compareBy<Track> { it.discNumber ?: 1 }
            .thenBy { it.trackNumber ?: Int.MAX_VALUE }
            .thenBy { it.displayTitle.lowercase(Locale.ROOT) }
    )
    val representative = orderedTracks.first()
    val isFolderGroup = key.startsWith(FOLDER_PREFIX)
    val title = if (isFolderGroup) {
        representative.folderLabel
    } else {
        representative.album?.takeIf { it.isNotBlank() } ?: representative.folderLabel
    }
    val artist = representative.albumArtist?.takeIf { it.isNotBlank() }
        ?: representative.artist?.takeIf { it.isNotBlank() }
        ?: UNKNOWN_ARTIST
    return AlbumGroup(
        key = key,
        title = title,
        artist = artist,
        year = orderedTracks.mapNotNull { it.year }.minOrNull(),
        tracks = orderedTracks,
        representativeTrack = representative,
        totalDurationMs = orderedTracks.sumOf { it.durationMs },
        missingTagsCount = orderedTracks.count {
            it.tagCompleteness == TagCompleteness.MISSING
        }
    )
}

internal fun normalizeAlbumPart(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(DIACRITICS_REGEX, "")
        .lowercase(Locale.ROOT)
        .replace(NON_ALPHANUMERIC_REGEX, " ")
        .trim()

private const val KEY_SEPARATOR = "\u0000"
private const val FOLDER_PREFIX = "folder:"
private const val UNKNOWN_ARTIST = "artista desconocido"
private val DIACRITICS_REGEX = Regex("\\p{M}+")
private val NON_ALPHANUMERIC_REGEX = Regex("[^\\p{L}\\p{N}]+")
