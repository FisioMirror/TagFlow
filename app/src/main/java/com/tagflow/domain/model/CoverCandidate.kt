package com.tagflow.domain.model

data class CoverCandidate(
    val title: String?,
    val artist: String?,
    val album: String?,
    val artworkUrl100: String,
    val artworkUrlHd: String,
    val score: Int
)
