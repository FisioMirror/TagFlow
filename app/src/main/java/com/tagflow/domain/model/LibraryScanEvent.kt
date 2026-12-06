package com.tagflow.domain.model

sealed interface LibraryScanEvent {
    data class Cached(val tracks: List<Track>) : LibraryScanEvent
    data class Started(val totalTracks: Int) : LibraryScanEvent
    data class Progress(
        val tracks: List<Track>,
        val foldersProcessed: Int,
        val foldersTotal: Int
    ) : LibraryScanEvent

    data class Completed(val tracks: List<Track>) : LibraryScanEvent
}
