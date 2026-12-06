package com.tagflow.domain.repository

import com.tagflow.domain.model.OnlineMetadata
import com.tagflow.domain.model.Track
import kotlinx.coroutines.flow.Flow
import kotlin.Result

interface SettingsRepository {
    val safTreeUri: Flow<String?>
    suspend fun setSafTreeUri(uri: String?)

    val aiEnabled: Flow<Boolean>
    val aiApiKey: Flow<String?>
    val aiModel: Flow<String?>
    suspend fun setAiEnabled(enabled: Boolean)
    suspend fun setAiApiKey(apiKey: String?)
    suspend fun setAiModel(model: String?)
}
