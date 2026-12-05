package com.tagflow.domain.model

import java.util.Locale

data class Track(
    val uri: String,
    val mediaStoreId: Long,
    val displayName: String,
    val title: String?,
    val artist: String?,
    val albumArtist: String?,
    val album: String?,
    val year: Int?,
    val genre: String?,
    val trackNumber: Int?,
    val trackTotal: Int?,
    val discNumber: Int?,
    val discTotal: Int?,
    val durationMs: Long,
    val sizeBytes: Long,
    val mimeType: String?,
    val relativePath: String,
    val dateModified: Long,
    val format: AudioFormat,
    val sidecar: SidecarLyrics? = null
) {
    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() } ?: displayName.substringBeforeLast('.')

    val displayArtist: String
        get() = artist?.takeIf { it.isNotBlank() } ?: "Artista desconocido"

    val folderLabel: String
        get() = relativePath.trim('/').substringAfterLast('/').ifBlank { "Almacenamiento" }

    val tagCompleteness: TagCompleteness
        get() = TagCompleteness.of(title, artist, album)

    val baseName: String
        get() = displayName.substringBeforeLast('.')

    val searchKey: String
        get() = "$displayTitle ${displayArtist} ${album.orEmpty()} $displayName"
            .lowercase(Locale.ROOT)
}
