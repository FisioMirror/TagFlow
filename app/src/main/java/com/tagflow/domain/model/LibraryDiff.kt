package com.tagflow.domain.model

data class LibraryDiff(
    val newTracks: List<Track> = emptyList(),
    val changedTracks: List<Track> = emptyList(),
    val deletedIds: List<Long> = emptyList(),
    val unchangedTracks: List<Track> = emptyList()
) {
    val hasChanges: Boolean
        get() = newTracks.isNotEmpty() || changedTracks.isNotEmpty() || deletedIds.isNotEmpty()

    companion object {
        fun compute(
            mediaStoreTracks: List<Track>,
            cachedTracks: List<Track>
        ): LibraryDiff {
            val cachedById = cachedTracks.associateBy { it.mediaStoreId }
            val mediaIds = mediaStoreTracks.mapTo(HashSet()) { it.mediaStoreId }

            val newTracks = mutableListOf<Track>()
            val changedTracks = mutableListOf<Track>()
            val unchangedTracks = mutableListOf<Track>()

            mediaStoreTracks.forEach { track ->
                val cached = cachedById[track.mediaStoreId]
                when {
                    cached == null -> newTracks += track
                    cached.dateModified != track.dateModified ||
                        cached.sizeBytes != track.sizeBytes -> changedTracks += track
                    else -> unchangedTracks += track
                }
            }

            val deletedIds = cachedTracks
                .asSequence()
                .map { it.mediaStoreId }
                .filter { it !in mediaIds }
                .toList()

            return LibraryDiff(
                newTracks = newTracks,
                changedTracks = changedTracks,
                deletedIds = deletedIds,
                unchangedTracks = unchangedTracks
            )
        }
    }
}
