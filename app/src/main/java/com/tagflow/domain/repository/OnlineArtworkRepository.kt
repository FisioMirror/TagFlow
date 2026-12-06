package com.tagflow.domain.repository

import com.tagflow.domain.model.CoverArt
import com.tagflow.domain.model.Track

interface OnlineArtworkRepository {
    suspend fun search(track: Track): Result<CoverArt?>
}
