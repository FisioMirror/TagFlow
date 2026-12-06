package com.tagflow.domain.model

import java.util.Locale

enum class TagField {
    TITLE,
    ARTIST,
    ALBUM_ARTIST,
    ALBUM,
    YEAR,
    GENRE,
    TRACK_NUMBER,
    TRACK_TOTAL,
    DISC_NUMBER,
    DISC_TOTAL,
    COMMENT
}

sealed interface CoverMutation {
    data class Replace(val artwork: CoverArt) : CoverMutation
    data object Remove : CoverMutation
}

sealed interface LyricsMutation {
    data class Replace(val text: String) : LyricsMutation
    data object Remove : LyricsMutation
}

data class TagPatch(
    val setFields: Map<TagField, String> = emptyMap(),
    val clearFields: Set<TagField> = emptySet(),
    val cover: CoverMutation? = null,
    val lyrics: LyricsMutation? = null
) {
    val isEmpty: Boolean
        get() = setFields.isEmpty() && clearFields.isEmpty() && cover == null && lyrics == null
}

data class AudioTagSnapshot(
    val tags: TrackTags,
    val cover: CoverArt?,
    val embeddedLyrics: String?,
    val technical: AudioTechnicalInfo,
    val sidecar: SidecarSnapshot? = null
)

data class SidecarSnapshot(
    val text: String,
    val format: LyricsFormat,
    val target: LyricsTarget,
    val uri: String = "",
    val displayName: String = "",
    val relativePath: String = "",
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null
)

class LyricsFolderIndex(
    private val folders: Map<String, Map<String, SidecarLyrics>>
) {
    fun find(track: Track): SidecarLyrics? {
        val folderKey = track.relativePath.trim('/').lowercase(Locale.ROOT)
        val base = track.baseName.lowercase(Locale.ROOT)
        val files = folders[folderKey] ?: return null
        return files["$base.lrc"] ?: files["$base.txt"]
    }

    companion object {
        val Empty = LyricsFolderIndex(emptyMap())
    }
}

data class StorageFolder(
    val uri: String,
    val name: String,
    val canWrite: Boolean
)
