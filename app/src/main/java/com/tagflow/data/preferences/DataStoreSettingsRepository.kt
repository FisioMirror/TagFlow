package com.tagflow.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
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

    private companion object {
        val SAF_TREE_URI = stringPreferencesKey("saf_tree_uri")
    }
}
