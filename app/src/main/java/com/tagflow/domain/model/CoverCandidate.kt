package com.tagflow.domain.model

data class CoverCandidate(
    val title: String?,
    val artist: String?,
    val album: String?,
    val artworkUrl100: String,
    val artworkUrlHd: String,
    val score: Int,
    val source: CoverSource = CoverSource.ITUNES,
    val remoteId: String? = null,
    val albumYear: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
    val fallbackUrls: List<String> = emptyList()
)
