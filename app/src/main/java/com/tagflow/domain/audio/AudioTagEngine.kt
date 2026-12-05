package com.tagflow.domain.audio

import com.tagflow.domain.model.AudioTagSnapshot
import com.tagflow.domain.model.TagPatch

interface AudioTagEngine {
    suspend fun read(uri: String): AudioTagSnapshot
    suspend fun write(uri: String, patch: TagPatch)
}
