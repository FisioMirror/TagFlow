package com.tagflow.data.media

import com.tagflow.domain.model.Track

data class TrackMetadata(
    val dateModified: Long,
    val sizeBytes: Long
)

interface TrackMetadataProbe {
    suspend fun probe(track: Track): TrackMetadata?
}
