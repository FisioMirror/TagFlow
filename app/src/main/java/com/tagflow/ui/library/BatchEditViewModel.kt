package com.tagflow.ui.library

import android.content.IntentSender
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tagflow.core.permissions.WritePermissionPolicy
import com.tagflow.domain.model.TagField
import com.tagflow.domain.model.TagPatch
import com.tagflow.domain.model.Track
import com.tagflow.domain.repository.TagEditorRepository
import com.tagflow.ui.editor.isNumericField
import com.tagflow.ui.editor.spanishLabel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BatchEditUiState(
    val isApplying: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val error: String? = null,
    val message: String? = null,
    val pendingIntentSender: IntentSender? = null,
    val completed: Boolean = false
)

@HiltViewModel
class BatchEditViewModel @Inject constructor(
    private val tagEditorRepository: TagEditorRepository,
    private val writePermission: WritePermissionPolicy
) : ViewModel() {

    private val _uiState = MutableStateFlow(BatchEditUiState())
    val uiState = _uiState.asStateFlow()

    private var job: Job? = null
    private var pendingTracks: List<Track>? = null
    private var pendingPatch: TagPatch? = null

    fun apply(tracks: List<Track>, fields: Map<TagField, String>) {
        if (_uiState.value.isApplying) return
        if (tracks.isEmpty()) {
            _uiState.update { it.copy(error = "No hay pistas seleccionadas.") }
            return
        }
        val patch = try {
            buildBatchPatch(fields)
        } catch (error: IllegalArgumentException) {
            _uiState.update {
                it.copy(error = error.message ?: "Revisá los valores ingresados.")
            }
            return
        }
        if (patch.isEmpty) {
            _uiState.update {
                it.copy(error = "Completá al menos un campo para aplicar a las pistas.")
            }
            return
        }

        val sender = writePermission
            .requestBatch(tracks.map { Uri.parse(it.uri) })
            .getOrNull()
        if (sender != null) {
            pendingTracks = tracks
            pendingPatch = patch
            _uiState.update {
                it.copy(
                    isApplying = false,
                    processed = 0,
                    total = tracks.size,
                    error = null,
                    message = null,
                    pendingIntentSender = sender,
                    completed = false
                )
            }
            return
        }
        execute(tracks, patch)
    }

    fun retryAfterPermission() {
        val tracks = pendingTracks
        val patch = pendingPatch
        if (tracks == null || patch == null) {
            onPermissionDenied()
            return
        }
        _uiState.update { it.copy(pendingIntentSender = null) }
        execute(tracks, patch)
    }

    fun onPermissionDenied() {
        pendingTracks = null
        pendingPatch = null
        _uiState.update {
            it.copy(
                isApplying = false,
                pendingIntentSender = null,
                error = "No se concedió permiso para modificar el audio. " +
                    "No se actualizó ninguna pista."
            )
        }
    }

    fun consumePermissionRequest() {
        _uiState.update { it.copy(pendingIntentSender = null) }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }

    fun consumeCompleted() {
        _uiState.update { it.copy(completed = false) }
    }

    fun dismissError() {
        _uiState.update { it.copy(error = null) }
    }

    private fun execute(tracks: List<Track>, patch: TagPatch) {
        job?.cancel()
        pendingTracks = null
        pendingPatch = null
        job = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isApplying = true,
                    processed = 0,
                    total = tracks.size,
                    error = null,
                    message = null,
                    pendingIntentSender = null,
                    completed = false
                )
            }
            var failures = 0
            var firstFailure: String? = null
            tracks.forEachIndexed { index, track ->
                val result = try {
                    tagEditorRepository.save(track, patch)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    Result.failure(error)
                }
                if (result.isFailure) {
                    failures++
                    if (firstFailure == null) {
                        firstFailure = result.exceptionOrNull()?.userMessage(
                            "No se pudo guardar una de las pistas."
                        )
                    }
                }
                _uiState.update { it.copy(processed = index + 1) }
            }
            val updated = tracks.size - failures
            val detail = firstFailure?.let { " $it" }.orEmpty()
            _uiState.update {
                it.copy(
                    isApplying = false,
                    completed = true,
                    message = if (failures == 0) {
                        "Se actualizaron $updated pistas."
                    } else {
                        "Se actualizaron $updated de ${tracks.size} pistas. " +
                            "$failures fallaron.$detail"
                    }
                )
            }
        }
    }

}

internal fun buildBatchPatch(fields: Map<TagField, String>): TagPatch {
    val setFields = linkedMapOf<TagField, String>()
    fields.forEach { (field, rawValue) ->
        val value = rawValue.trim()
        if (value.isEmpty()) return@forEach
        if (field.isNumericField) {
            val number = value.toIntOrNull()
            if (number == null || number < 0) {
                throw IllegalArgumentException(
                    "${field.spanishLabel()} debe ser un número entero."
                )
            }
            setFields[field] = number.toString()
        } else {
            setFields[field] = value
        }
    }
    return TagPatch(setFields = setFields)
}
