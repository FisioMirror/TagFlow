package com.tagflow.domain.model

data class TrackDetails(
    val track: Track,
    val tags: TrackTags,
    val cover: CoverArt?,
    val embeddedLyrics: Lyrics?,
    val sidecarLyrics: Lyrics?,
    val technical: AudioTechnicalInfo
) {
    val lyrics: Lyrics?
        get() = sidecarLyrics ?: embeddedLyrics

    val hasLyrics: Boolean
        get() = lyrics != null
}
