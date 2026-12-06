package com.tagflow.domain.repository

import com.tagflow.domain.model.Track

data class OnlineLyrics(
    val raw: String,
    val synced: Boolean,
    val source: String,
    val fromCache: Boolean
)

interface OnlineLyricsRepository {
    suspend fun search(track: Track): Result<OnlineLyrics?>
}
