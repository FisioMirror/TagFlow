package com.tagflow.domain.repository

import com.tagflow.domain.model.TagEditorSource
import com.tagflow.domain.model.TagHistoryEntry
import com.tagflow.domain.model.TagPatch
import com.tagflow.domain.model.Track
import kotlinx.coroutines.flow.Flow

interface TagEditorRepository {
    suspend fun load(track: Track): Result<TagEditorSource>
    suspend fun save(track: Track, patch: TagPatch): Result<TagEditorSource>
    fun observeHistory(trackUri: String): Flow<List<TagHistoryEntry>>
    suspend fun revert(historyId: Long): Result<Unit>
}
