package com.tagflow.domain.repository

import com.tagflow.domain.model.CoverArt
import com.tagflow.domain.model.CoverCandidate
import com.tagflow.domain.model.Track

interface OnlineArtworkRepository {
    suspend fun search(track: Track): Result<CoverArt?>
    suspend fun searchCandidates(track: Track): Result<List<CoverCandidate>>
    suspend fun fetchArtwork(artworkUrl: String): Result<CoverArt>
}
