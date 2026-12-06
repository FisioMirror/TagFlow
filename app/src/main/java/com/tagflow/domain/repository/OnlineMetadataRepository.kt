package com.tagflow.domain.repository

import com.tagflow.domain.model.OnlineMetadata
import com.tagflow.domain.model.Track
import kotlin.Result

interface OnlineMetadataRepository {
    suspend fun search(track: Track): Result<OnlineMetadata?>
}
