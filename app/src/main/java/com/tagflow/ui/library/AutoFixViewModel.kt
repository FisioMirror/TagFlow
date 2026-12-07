package com.tagflow.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tagflow.data.autofix.AutoFixEngine
import com.tagflow.data.repository.TagEditorRepositoryImpl
import com.tagflow.domain.model.Track
import com.tagflow.domain.repository.LibraryRepository
import com.tagflow.domain.repository.LyricsRepository
import com.tagflow.domain.repository.OnlineArtworkRepository
import com.tagflow.domain.repository.OnlineLyricsRepository
import com.tagflow.domain.repository.OnlineMetadataRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AutoFixUiState(
    val isRunning: Boolean = false,
    val items: List<AutoFixItem> = emptyList(),
    val processed: Int = 0,
    val total: Int = 0,
    val error: String? = null,
    val message: String? = null
)

data class AutoFixItem(
    val mediaStoreId: Long,
    val trackUri: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val status: String,
    val applied: List<String>,
    val source: String?,
    val error: String?
)

@HiltViewModel
class AutoFixViewModel @Inject constructor(
    private val tagEditorRepository: TagEditorRepositoryImpl,
    private val lyricsRepository: LyricsRepository,
    private val onlineLyricsRepository: OnlineLyricsRepository,
    private val onlineArtworkRepository: OnlineArtworkRepository,
    private val onlineMetadataRepository: OnlineMetadataRepository,
    private val libraryRepository: LibraryRepository
) : ViewModel() {

    private val engine = AutoFixEngine(
        tagEditorRepository,
        lyricsRepository,
        onlineLyricsRepository,
        onlineArtworkRepository,
        onlineMetadataRepository
    )

    private val _uiState = MutableStateFlow(AutoFixUiState())
    val uiState = _uiState.asStateFlow()

    private var job: Job? = null

    fun start(tracks: List<Track>) {
        if (job?.isActive == true) return
        job?.cancel()
        job = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRunning = true,
                    error = null,
                    message = null,
                    total = tracks.size,
                    processed = 0,
                    items = tracks.map { t ->
                        AutoFixItem(
                            mediaStoreId = t.mediaStoreId,
                            trackUri = t.uri,
                            title = t.title,
                            artist = t.artist,
                            album = t.album,
                            status = "PENDING",
                            applied = emptyList(),
                            source = null,
                            error = null
                        )
                    }
                )
            }
            var processed = 0
            for (track in tracks) {
                try {
                    val outcome = engine.fixTrack(track)
                    processed++
                    _uiState.update {
                        it.copy(
                            processed = processed,
                            message = "Procesando ${track.displayTitle}",
                            items = it.items.map { item ->
                                if (item.mediaStoreId == track.mediaStoreId) {
                                    item.copy(
                                        status = if (outcome.success) "DONE" else "FAILED",
                                        applied = outcome.applied,
                                        source = outcome.source,
                                        error = outcome.error
                                    )
                                } else item
                            }
                        )
                    }
                } catch (e: Exception) {
                    _uiState.update { it.copy(error = e.message ?: "Error inesperado") }
                }
            }
            _uiState.update {
                it.copy(
                    isRunning = false,
                    message = "AutoFix completado: $processed/${tracks.size}"
                )
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _uiState.update { it.copy(isRunning = false) }
    }
}
