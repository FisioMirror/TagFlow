package com.tagflow.domain.repository

import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val safTreeUri: Flow<String?>
    suspend fun setSafTreeUri(uri: String?)
}
