package com.tagflow.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tagflow.data.lyrics.SafDocumentStore
import com.tagflow.domain.model.StorageFolder
import com.tagflow.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val isLoading: Boolean = true,
    val folder: StorageFolder? = null,
    val aiEnabled: Boolean = false,
    val aiApiKey: String? = null,
    val aiModel: String? = null,
    val message: String? = null,
    val isError: Boolean = false
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val documentStore: SafDocumentStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            settingsRepository.safTreeUri.collectLatest {
                refreshFolder()
            }
        }
        viewModelScope.launch {
            settingsRepository.aiEnabled.collectLatest { enabled ->
                _uiState.update { it.copy(aiEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            settingsRepository.aiApiKey.collectLatest { key ->
                _uiState.update { it.copy(aiApiKey = key) }
            }
        }
        viewModelScope.launch {
            settingsRepository.aiModel.collectLatest { model ->
                _uiState.update { it.copy(aiModel = model) }
            }
        }
    }

    fun attachTree(uri: Uri) {
        viewModelScope.launch {
            runCatching { documentStore.attachTree(uri) }
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            message = "Carpeta de música vinculada.",
                            isError = false
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            message = error.message
                                ?: "No se pudo conservar el acceso a la carpeta.",
                            isError = true
                        )
                    }
                }
        }
    }

    fun clearTree() {
        viewModelScope.launch {
            runCatching { documentStore.clearTree() }
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            message = "Acceso a la carpeta quitado.",
                            isError = false
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(message = error.message ?: "No se pudo quitar el acceso.", isError = true)
                    }
                }
        }
    }

    fun setAiEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { settingsRepository.setAiEnabled(enabled) }
                .onSuccess {
                    _uiState.update { it.copy(aiEnabled = enabled, message = null) }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(message = error.message ?: "No se pudo cambiar la IA.", isError = true)
                    }
                }
        }
    }

    fun setAiApiKey(apiKey: String?) {
        viewModelScope.launch {
            runCatching { settingsRepository.setAiApiKey(apiKey) }
                .onSuccess {
                    _uiState.update { it.copy(aiApiKey = apiKey, message = null) }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(message = error.message ?: "No se pudo guardar la key.", isError = true)
                    }
                }
        }
    }

    fun setAiModel(model: String?) {
        viewModelScope.launch {
            runCatching { settingsRepository.setAiModel(model) }
                .onSuccess {
                    _uiState.update { it.copy(aiModel = model, message = null) }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(message = error.message ?: "No se pudo guardar el modelo.", isError = true)
                    }
                }
        }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }

    private suspend fun refreshFolder() {
        val folder = documentStore.activeTreeInfo()
        _uiState.update { it.copy(folder = folder, isLoading = false) }
    }
}
