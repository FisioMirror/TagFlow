package com.tagflow.domain.repository

import com.tagflow.domain.model.LibraryScanEvent
import com.tagflow.domain.model.Track
import com.tagflow.domain.model.TrackDetails
import kotlinx.coroutines.flow.Flow

interface LibraryRepository {
    fun scan(): Flow<LibraryScanEvent>
    suspend fun loadDetails(track: Track): Result<TrackDetails>
    suspend fun findTrack(mediaStoreId: Long): Track?
}
