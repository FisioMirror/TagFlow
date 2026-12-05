package com.tagflow.domain.model

data class TagEditorSource(
    val track: Track,
    val tags: TrackTags,
    val cover: CoverArt?,
    val embeddedLyrics: Lyrics?,
    val sidecar: SidecarLyrics?,
    val sidecarTarget: LyricsTarget?
)
