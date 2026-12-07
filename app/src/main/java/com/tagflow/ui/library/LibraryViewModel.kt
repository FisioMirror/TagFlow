package com.tagflow.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tagflow.domain.model.LibraryScanEvent
import com.tagflow.domain.model.TagCompleteness
import com.tagflow.domain.model.Track
import com.tagflow.domain.model.TrackDetails
import com.tagflow.domain.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LibraryFilter(val label: String) {
    ALL("Todas"),
    WITH_LYRICS("Con letra"),
    MISSING_TAGS("Sin tags"),
    COMPLETE("Completos");

    fun matches(track: Track): Boolean = when (this) {
        ALL -> true
        WITH_LYRICS -> track.sidecar != null
        MISSING_TAGS -> track.tagCompleteness == TagCompleteness.MISSING
        COMPLETE -> track.tagCompleteness == TagCompleteness.COMPLETE
    }
}

data class LibraryUiState(
    val isLoading: Boolean = false,
    val tracks: List<Track> = emptyList(),
    val query: String = "",
    val filter: LibraryFilter = LibraryFilter.ALL,
    val layout: LibraryLayout = LibraryLayout.TRACKS,
    val foldersProcessed: Int = 0,
    val foldersTotal: Int = 0,
    val error: String? = null,
    val selectedTrack: Track? = null,
    val details: TrackDetails? = null,
    val isDetailsLoading: Boolean = false,
    val detailsError: String? = null
) {
    val visibleTracks: List<Track>
        get() {
            val term = query.trim().lowercase(Locale.ROOT)
            if (term.isEmpty() && filter == LibraryFilter.ALL) return tracks
            return tracks.filter { track ->
                filter.matches(track) &&
                    (term.isEmpty() || track.searchKey.contains(term))
            }
        }

    val totalSizeBytes: Long
        get() = tracks.sumOf { it.sizeBytes }

    val visibleAlbums: List<AlbumGroup>
        get() = if (layout == LibraryLayout.ALBUMS) {
            groupAlbums(visibleTracks)
        } else {
            emptyList()
        }

    val withLyricsCount: Int
        get() = tracks.count { it.sidecar != null }

    val missingTagsCount: Int
        get() = tracks.count { it.tagCompleteness == TagCompleteness.MISSING }

    val scanProgress: Float?
        get() = if (foldersTotal > 0) {
            foldersProcessed.toFloat() / foldersTotal.toFloat()
        } else {
            null
        }
}

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: LibraryRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState = _uiState.asStateFlow()

    private var scanJob: Job? = null
    private var detailsJob: Job? = null

    fun scan() {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    isLoading = true,
                    error = null,
                    foldersProcessed = 0,
                    foldersTotal = 0
                )
            }
            repository.scan()
                .catch { error ->
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            error = error.userMessage(
                                "No se pudo escanear la biblioteca de audio."
                            )
                        )
                    }
                }
                .collect { event ->
                    when (event) {
                        is LibraryScanEvent.Cached -> _uiState.update { state ->
                            state.copy(tracks = event.tracks)
                        }
                        is LibraryScanEvent.Started -> _uiState.update { state ->
                            state.copy(
                                foldersProcessed = 0,
                                foldersTotal = 0
                            )
                        }
                        is LibraryScanEvent.Progress -> _uiState.update { state ->
                            state.copy(
                                tracks = event.tracks,
                                foldersProcessed = event.foldersProcessed,
                                foldersTotal = event.foldersTotal
                            )
                        }
                        is LibraryScanEvent.Completed -> _uiState.update { state ->
                            state.copy(
                                tracks = event.tracks,
                                isLoading = false,
                                foldersProcessed = state.foldersTotal
                            )
                        }
                    }
                }
        }
    }

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query) }
    }

    fun onFilterChange(filter: LibraryFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    fun onLayoutChange(layout: LibraryLayout) {
        _uiState.update { it.copy(layout = layout) }
    }

    fun openDetails(track: Track) {
        detailsJob?.cancel()
        _uiState.update { state ->
            state.copy(
                selectedTrack = track,
                details = null,
                detailsError = null,
                isDetailsLoading = true
            )
        }
        detailsJob = viewModelScope.launch {
            repository.loadDetails(track)
                .onSuccess { details ->
                    if (_uiState.value.selectedTrack?.uri == track.uri) {
                        _uiState.update { state ->
                            state.copy(details = details, isDetailsLoading = false)
                        }
                    }
                }
                .onFailure { error ->
                    if (_uiState.value.selectedTrack?.uri == track.uri) {
                        _uiState.update { state ->
                            state.copy(
                                isDetailsLoading = false,
                                detailsError = error.userMessage(
                                    "No se pudieron leer los detalles del archivo."
                                )
                            )
                        }
                    }
                }
        }
    }

    fun retryDetails() {
        _uiState.value.selectedTrack?.let(::openDetails)
    }

    fun closeDetails() {
        detailsJob?.cancel()
        _uiState.update { state ->
            state.copy(
                selectedTrack = null,
                details = null,
                isDetailsLoading = false,
                detailsError = null
            )
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(error = null) }
    }
}

internal fun Throwable.userMessage(fallback: String): String =
    message?.takeIf { it.isNotBlank() } ?: fallback
