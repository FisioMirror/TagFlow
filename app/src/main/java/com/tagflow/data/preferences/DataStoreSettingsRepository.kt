package com.tagflow.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.tagflow.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.tagFlowSettingsDataStore by preferencesDataStore(name = "tagflow_settings")

@Singleton
class DataStoreSettingsRepository @Inject constructor(
    @ApplicationContext context: Context
) : SettingsRepository {

    private val dataStore = context.tagFlowSettingsDataStore

    override val safTreeUri: Flow<String?> = dataStore.data
        .catch { error ->
            if (error is IOException) {
                emit(emptyPreferences())
            } else {
                throw error
            }
        }
        .map { preferences -> preferences[SAF_TREE_URI] }

    override suspend fun setSafTreeUri(uri: String?) {
        dataStore.edit { preferences ->
            if (uri == null) {
                preferences.remove(SAF_TREE_URI)
            } else {
                preferences[SAF_TREE_URI] = uri
            }
        }
    }

    override val aiEnabled: Flow<Boolean> = dataStore.data
        .catch { error ->
            if (error is IOException) {
                emit(emptyPreferences())
            } else {
                throw error
            }
        }
        .map { preferences -> preferences[AI_ENABLED] ?: false }

    override val aiApiKey: Flow<String?> = dataStore.data
        .catch { error ->
            if (error is IOException) {
                emit(emptyPreferences())
            } else {
                throw error
            }
        }
        .map { preferences -> preferences[AI_API_KEY] }

    override val aiModel: Flow<String?> = dataStore.data
        .catch { error ->
            if (error is IOException) {
                emit(emptyPreferences())
            } else {
                throw error
            }
        }
        .map { preferences -> preferences[AI_MODEL] }

    override suspend fun setAiEnabled(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[AI_ENABLED] = enabled }
    }

    override suspend fun setAiApiKey(apiKey: String?) {
        dataStore.edit { preferences ->
            if (apiKey == null) {
                preferences.remove(AI_API_KEY)
            } else {
                preferences[AI_API_KEY] = apiKey
            }
        }
    }

    override suspend fun setAiModel(model: String?) {
        dataStore.edit { preferences ->
            if (model == null) {
                preferences.remove(AI_MODEL)
            } else {
                preferences[AI_MODEL] = model
            }
        }
    }

    private companion object {
        val SAF_TREE_URI = stringPreferencesKey("saf_tree_uri")
        val AI_ENABLED = booleanPreferencesKey("ai_enabled")
        val AI_API_KEY = stringPreferencesKey("ai_api_key")
        val AI_MODEL = stringPreferencesKey("ai_model")
        private const val DEFAULT_AI_MODEL = "meta/llama-3.1-70b-instruct"
    }
}
