package com.tagflow.domain.repository

import kotlinx.coroutines.flow.Flow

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
