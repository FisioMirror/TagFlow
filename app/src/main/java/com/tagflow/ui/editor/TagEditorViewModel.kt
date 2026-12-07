package com.tagflow.ui.editor

import android.content.Context
import android.content.IntentSender
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tagflow.core.permissions.WritePermissionPolicy
import com.tagflow.core.permissions.MediaStoreWritePermission
import com.tagflow.data.ai.AiMetadataAssistant
import com.tagflow.data.artwork.ArtworkLoader
import com.tagflow.data.tags.ImageMimeTypes
import com.tagflow.domain.lyrics.LrcCodec
import com.tagflow.domain.model.CoverCandidate
import com.tagflow.domain.model.CoverArt
import com.tagflow.domain.model.CoverMutation
import com.tagflow.domain.model.LyricsFormat
import com.tagflow.domain.model.LyricsMutation
import com.tagflow.domain.model.LyricsSource
import com.tagflow.domain.model.LyricsTarget
import com.tagflow.domain.model.OnlineMetadata
import com.tagflow.domain.model.TagEditorSource
import com.tagflow.domain.model.TagField
import com.tagflow.domain.model.TagHistoryEntry
import com.tagflow.domain.model.TagPatch
import com.tagflow.domain.model.Track
import com.tagflow.domain.model.TrackTags
import com.tagflow.domain.repository.LibraryRepository
import com.tagflow.domain.repository.LyricsRepository
import com.tagflow.domain.repository.OnlineArtworkRepository
import com.tagflow.domain.repository.OnlineLyricsRepository
import com.tagflow.domain.repository.OnlineMetadataRepository
import com.tagflow.domain.repository.SettingsRepository
import com.tagflow.domain.repository.TagEditorRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TagEditorUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val track: Track? = null,
    val fields: Map<TagField, String> = emptyMap(),
    val original: TrackTags? = null,
    val cover: CoverArt? = null,
    val coverBytes: ByteArray? = null,
    val coverMimeType: String? = null,
    val coverRemoved: Boolean = false,
    val embeddedLyrics: String = "",
    val lyricsText: String = "",
    val lyricsTarget: LyricsTarget? = null,
    val originalLyricsText: String = "",
    val originalLyricsTarget: LyricsTarget? = null,
    val history: List<TagHistoryEntry> = emptyList(),
    val isOnlineLyricsLoading: Boolean = false,
    val isOnlineArtworkLoading: Boolean = false,
    val isOnlineMetadataLoading: Boolean = false,
    val isSearchingArtworkCandidates: Boolean = false,
    val artworkCandidates: List<CoverCandidate> = emptyList(),
    val artworkThumbnails: Map<String, ImageBitmap> = emptyMap(),
    val error: String? = null,
    val message: String? = null,
    val pendingIntentSender: IntentSender? = null,
    val pendingPatch: TagPatch? = null,
    val showDiscardDialog: Boolean = false,
    val hasChanges: Boolean = false,
    val artworkRevision: Int = 0,
    val aiSuggestion: OnlineMetadata? = null,
    val isAiLoading: Boolean = false,
    val aiError: String? = null,
    val aiConsentGiven: Boolean = false,
    var aiEnabled: Boolean = false,
    var aiApiKey: String? = null
)

@HiltViewModel
class TagEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val libraryRepository: LibraryRepository,
    private val tagEditorRepository: TagEditorRepository,
    private val lyricsRepository: LyricsRepository,
    private val onlineLyricsRepository: OnlineLyricsRepository,
    private val onlineArtworkRepository: OnlineArtworkRepository,
    private val onlineMetadataRepository: OnlineMetadataRepository,
    private val writePermission: WritePermissionPolicy,
    private val artworkLoader: ArtworkLoader,
    @ApplicationContext private val context: Context,
    private val aiMetadataAssistant: AiMetadataAssistant,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(TagEditorUiState())
    val uiState = _uiState.asStateFlow()

    private val mediaStoreId: Long? =
        when (val raw = savedStateHandle.get<Any?>(MEDIA_STORE_ID_KEY)) {
            is Long -> raw
            is Int -> raw.toLong()
            is String -> raw.toLongOrNull()
            else -> null
        }

    private var historyJob: Job? = null

    init {
        val id = mediaStoreId
        if (id == null || id <= 0L) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    error = "No se indicó una pista válida para editar."
                )
            }
        } else {
            loadTrack(id)
        }
        viewModelScope.launch {
            settingsRepository.aiEnabled.collect { enabled ->
                _uiState.update { it.copy(aiEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            settingsRepository.aiApiKey.collect { key ->
                _uiState.update { it.copy(aiApiKey = key) }
            }
        }
    }

    fun updateField(field: TagField, value: String) {
        _uiState.update { current ->
            val next = current.copy(
                fields = current.fields + (field to value),
                error = null
            )
            next.copy(hasChanges = computeHasChanges(next))
        }
    }

    fun chooseCover(uri: Uri) {
        viewModelScope.launch {
            val data = try {
                withContext(Dispatchers.IO) { readCover(uri) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(error = error.messageOr("No se pudo leer la imagen elegida."))
                }
                return@launch
            }
            _uiState.update { current ->
                val next = current.copy(
                    coverBytes = data.bytes,
                    coverMimeType = data.mimeType,
                    coverRemoved = false,
                    error = null
                )
                next.copy(hasChanges = computeHasChanges(next))
            }
        }
    }

    fun removeCover() {
        _uiState.update { current ->
            if (current.cover == null && current.coverBytes == null) {
                current
            } else {
                val next = current.copy(
                    coverBytes = null,
                    coverMimeType = null,
                    coverRemoved = current.cover != null,
                    error = null
                )
                next.copy(hasChanges = computeHasChanges(next))
            }
        }
    }

    fun updateLyrics(text: String) {
        _uiState.update { current ->
            val next = current.copy(lyricsText = text, error = null)
            next.copy(hasChanges = computeHasChanges(next))
        }
    }

    fun selectLyricsTarget(target: LyricsTarget) {
        _uiState.update { current ->
            val next = current.copy(lyricsTarget = target, error = null)
            next.copy(hasChanges = computeHasChanges(next))
        }
    }

    fun searchOnlineLyrics() {
        val state = _uiState.value
        val track = state.track
        if (track == null || state.isOnlineLyricsLoading) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isOnlineLyricsLoading = true,
                    error = null,
                    message = null
                )
            }
            val result = onlineLyricsRepository.search(track)
            val lyrics = result.getOrNull()
            if (lyrics == null) {
                _uiState.update {
                    it.copy(
                        isOnlineLyricsLoading = false,
                        error = result.exceptionOrNull()?.messageOr(
                            "No se encontraron letras online para esta pista."
                        ) ?: "No se encontraron letras online para esta pista."
                    )
                }
                return@launch
            }
            _uiState.update { current ->
                val next = current.copy(
                    lyricsText = lyrics.raw,
                    isOnlineLyricsLoading = false,
                    message = if (lyrics.fromCache) {
                        "Letra recuperada de la caché de ${lyrics.source}."
                    } else {
                        "Letra encontrada en ${lyrics.source}."
                    }
                )
                next.copy(hasChanges = computeHasChanges(next))
            }
        }
    }

    fun searchOnlineArtwork() {
        val state = _uiState.value
        val track = state.track
        if (track == null || state.isOnlineArtworkLoading) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isOnlineArtworkLoading = true,
                    error = null,
                    message = null
                )
            }
            val result = onlineArtworkRepository.search(track)
            val artwork = result.getOrNull()
            if (artwork == null) {
                _uiState.update {
                    it.copy(
                        isOnlineArtworkLoading = false,
                        error = result.exceptionOrNull()?.messageOr(
                            "No se encontró una portada online para esta pista."
                        ) ?: "No se encontró una portada online para esta pista."
                    )
                }
                return@launch
            }
            _uiState.update { current ->
                val next = current.copy(
                    coverBytes = artwork.bytes,
                    coverMimeType = artwork.mimeType,
                    coverRemoved = false,
                    isOnlineArtworkLoading = false,
                    message = "Portada encontrada en iTunes."
                )
                next.copy(hasChanges = computeHasChanges(next))
            }
        }
    }

    fun searchOnlineMetadata() {
        val state = _uiState.value
        val track = state.track
        if (track == null || state.isOnlineMetadataLoading) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isOnlineMetadataLoading = true, error = null, message = null)
            }
            val result = onlineMetadataRepository.search(track)
            val metadata = result.getOrNull()
            if (metadata == null) {
                triggerAIFallback(track)
                return@launch
            }
            val matchScore = metadata.confidence.coerceIn(0f, 1f) * 100f
            if (matchScore < 55f && aiEnabled && !state.aiConsentGiven && !state.isAiLoading) {
                triggerAIFallback(track)
            } else {
                _uiState.update { current -> applyOnlineMetadata(current, metadata) }
            }
        }
    }

    val aiEnabled: Boolean
        get() = _uiState.value.aiEnabled
    val aiApiKey: String?
        get() = _uiState.value.aiApiKey

    internal fun triggerAIFallback(track: Track) {
        _uiState.update {
            it.copy(isAiLoading = true, aiError = null, aiSuggestion = null)
        }
        viewModelScope.launch {
            val apiKey = settingsRepository.aiApiKey.first() ?: ""
            if (apiKey.isBlank()) {
                _uiState.update {
                    it.copy(isAiLoading = false, aiError = "Configurá la IA en Ajustes para usarla")
                }
                return@launch
            }
            val currentState = _uiState.value
            val onlineCandidates = if (currentState.artworkCandidates.isNotEmpty()) {
                currentState.artworkCandidates.map { it to it.score }
            } else {
                emptyList()
            }

            val result = aiMetadataAssistant.suggestMetadata(
                apiKey = apiKey,
                model = null,
                track = track,
                currentTitle = currentState.fields[TagField.TITLE],
                currentArtist = currentState.fields[TagField.ARTIST],
                currentAlbum = currentState.fields[TagField.ALBUM],
                currentAlbumArtist = currentState.fields[TagField.ALBUM_ARTIST],
                currentYear = currentState.fields[TagField.YEAR]?.toIntOrNull(),
                currentGenre = currentState.fields[TagField.GENRE],
                onlineCandidates = onlineCandidates.map { (c, _) ->
                    com.tagflow.domain.model.OnlineMetadata(
                        title = c.title,
                        artist = c.artist,
                        album = c.album,
                        albumArtist = null,
                        year = null,
                        genre = null,
                        trackNumber = null,
                        trackTotal = null,
                        discNumber = null,
                        discTotal = null,
                        source = c.source.name,
                        confidence = c.score / 100f
                    )
                }
            )

            val metadata = result.getOrNull()
            if (metadata != null) {
                val validated = validateAiSuggestion(metadata)
                if (validated != null) {
                    _uiState.update {
                        it.copy(
                            aiSuggestion = validated,
                            isAiLoading = false,
                            aiConsentGiven = false
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(isAiLoading = false, aiError = "La sugerencia de IA no tenía datos válidos")
                    }
                }
            } else {
                _uiState.update {
                    it.copy(isAiLoading = false, aiError = "NVIDIA AI no respondió")
                }
            }
        }
    }

    fun applyAiSuggestion() {
        _uiState.update { current ->
            val suggestion = current.aiSuggestion ?: return@update current
            val next = applyOnlineMetadata(
                current.copy(aiSuggestion = null, aiConsentGiven = true),
                suggestion
            )
            next.copy(isAiLoading = false)
        }
    }

    fun dismissAiSuggestion() {
        _uiState.update { it.copy(aiSuggestion = null) }
    }

    private fun validateAiSuggestion(raw: OnlineMetadata): OnlineMetadata? {
        val title = raw.title?.trim()?.takeIf { it.isNotBlank() && it.length <= 200 }
        val artist = raw.artist?.trim()?.takeIf { it.isNotBlank() && it.length <= 200 }
        val album = raw.album?.trim()?.takeIf { it.isNotBlank() && it.length <= 300 }
        val year = raw.year?.takeIf { it in 1900..(java.time.Year.now().value + 1) }
        val genre = raw.genre?.trim()?.takeIf { it.isNotBlank() && it.length <= 100 }
        if (title == null && artist == null && album == null) return null
        return raw.copy(title = title, artist = artist, album = album, year = year, genre = genre)
    }

    private fun applyOnlineMetadata(
        state: TagEditorUiState,
        metadata: OnlineMetadata
    ): TagEditorUiState {
        val updated = state.fields.toMutableMap()
        val applied = mutableListOf<String>()

        fun fill(field: TagField, value: String?) {
            if (value.isNullOrBlank()) return
            if (updated[field].isNullOrBlank()) {
                updated[field] = value
                applied += field.spanishLabel()
            }
        }

        fill(TagField.TITLE, metadata.title)
        fill(TagField.ARTIST, metadata.artist)
        fill(TagField.ALBUM, metadata.album)
        fill(TagField.ALBUM_ARTIST, metadata.albumArtist)
        fill(TagField.YEAR, metadata.year?.toString())
        fill(TagField.GENRE, metadata.genre)
        fill(TagField.TRACK_NUMBER, metadata.trackNumber?.toString())
        fill(TagField.TRACK_TOTAL, metadata.trackTotal?.toString())
        fill(TagField.DISC_NUMBER, metadata.discNumber?.toString())
        fill(TagField.DISC_TOTAL, metadata.discTotal?.toString())

        val next = state.copy(
            fields = updated,
            isOnlineMetadataLoading = false,
            message = if (applied.isEmpty()) {
                "Se encontraron metadatos en ${metadata.source}, pero los campos ya estaban completos."
            } else {
                "Metadatos de ${metadata.source} aplicados en: ${applied.joinToString(", ")}."
            }
        )
        return next.copy(hasChanges = computeHasChanges(next))
    }

    fun searchOnlineArtworkCandidates() {
        val state = _uiState.value
        val track = state.track
        if (track == null || state.isSearchingArtworkCandidates) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSearchingArtworkCandidates = true,
                    artworkCandidates = emptyList(),
                    artworkThumbnails = emptyMap(),
                    error = null,
                    message = null
                )
            }
            val result = onlineArtworkRepository.searchCandidates(track)
            val candidates = result.getOrNull() ?: emptyList()
            val thumbnails = mutableMapOf<String, ImageBitmap>()
            if (candidates.isNotEmpty()) {
                candidates.forEach { candidate ->
                    try {
                        val thumbResult = onlineArtworkRepository.fetchArtwork(candidate.artworkUrl100)
                        val cover = thumbResult.getOrNull()
                        val bitmap: ImageBitmap? = cover?.bytes?.let { bytes ->
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        }
                        if (bitmap != null) {
                            thumbnails[candidate.artworkUrl100] = bitmap
                        }
                    } catch (_: Exception) {
                        // Se ignora la miniatura fallida; el candidato sigue aplicable con la URL HD.
                    }
                }
            }
            _uiState.update {
                it.copy(
                    isSearchingArtworkCandidates = false,
                    artworkCandidates = candidates,
                    artworkThumbnails = thumbnails.toMap(),
                    message = if (candidates.isEmpty()) {
                        "No se encontraron portadas candidatas para esta pista."
                    } else {
                        "Se encontraron ${candidates.size} candidatas. Tocá una para aplicarla."
                    }
                )
            }
        }
    }

    fun selectArtworkCandidate(candidate: CoverCandidate) {
        val state = _uiState.value
        val track = state.track
        if (track == null) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isOnlineArtworkLoading = true, error = null, message = null)
            }
            val result = onlineArtworkRepository.fetchArtwork(candidate.artworkUrlHd)
            val artwork = result.getOrNull()
            if (artwork == null) {
                _uiState.update {
                    it.copy(
                        isOnlineArtworkLoading = false,
                        error = result.exceptionOrNull()?.messageOr(
                            "No se pudo aplicar la portada elegida."
                        ) ?: "No se pudo aplicar la portada elegida."
                    )
                }
                return@launch
            }
            _uiState.update { current ->
                val next = current.copy(
                    coverBytes = artwork.bytes,
                    coverMimeType = artwork.mimeType,
                    coverRemoved = false,
                    isOnlineArtworkLoading = false,
                    artworkCandidates = emptyList(),
                    artworkThumbnails = emptyMap(),
                    message = "Portada de ${candidate.artist ?: candidate.title ?: "desconocido"} aplicada."
                )
                next.copy(hasChanges = computeHasChanges(next))
            }
        }
    }

    fun clearArtworkCandidates() {
        _uiState.update {
            it.copy(artworkCandidates = emptyList(), artworkThumbnails = emptyMap())
        }
    }

    fun save() {
        val state = _uiState.value
        if (state.isLoading || state.isSaving) return
        val track = state.track
        if (track == null) {
            _uiState.update { it.copy(error = "No hay una pista cargada para guardar.") }
            return
        }
        val draft = try {
            buildDraft(state)
        } catch (error: IllegalArgumentException) {
            _uiState.update {
                it.copy(error = error.messageOr("Revisá los valores ingresados."))
            }
            return
        }
        if (draft.patch.isEmpty && draft.sidecarFormat == null) {
            _uiState.update { it.copy(message = "No hay cambios para guardar.") }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSaving = true,
                    error = null,
                    message = null,
                    pendingIntentSender = null,
                    pendingPatch = null
                )
            }
            val sidecarFormat = draft.sidecarFormat
            if (!draft.patch.isEmpty) {
                val saveResult = tagEditorRepository.save(track, draft.patch)
                val source = saveResult.getOrNull()
                if (source == null) {
                    handleSaveFailure(track, draft.patch, saveResult.exceptionOrNull())
                    return@launch
                }
                artworkLoader.invalidate(track.uri)
                if (sidecarFormat == null) {
                    applySource(source)
                    _uiState.update { it.copy(message = "Cambios guardados.") }
                    return@launch
                }
                val sidecarFailure = writeSidecar(source.track, sidecarFormat, draft.lyricsText)
                if (sidecarFailure != null) {
                    applySource(source)
                    _uiState.update {
                        it.copy(
                            lyricsText = draft.lyricsText,
                            lyricsTarget = sidecarFormat.toTarget(),
                            hasChanges = true,
                            error = "Las etiquetas se guardaron, pero la letra externa " +
                                "no: ${sidecarFailure.messageOr("error desconocido")}"
                        )
                    }
                    return@launch
                }
                reloadAfterSidecar(source.track, "Cambios y letra guardados.")
                return@launch
            }
            if (sidecarFormat != null) {
                val sidecarFailure = writeSidecar(track, sidecarFormat, draft.lyricsText)
                if (sidecarFailure != null) {
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            error = sidecarFailure.messageOr(
                                "No se pudo guardar la letra externa."
                            )
                        )
                    }
                    return@launch
                }
                reloadAfterSidecar(track, "Letra guardada.")
            }
        }
    }

    private suspend fun writeSidecar(
        track: Track,
        format: LyricsFormat,
        text: String
    ): Throwable? {
        val lyrics = LrcCodec.parse(text, LyricsSource.MANUAL).copy(format = format)
        return lyricsRepository.writeSidecar(track, lyrics).exceptionOrNull()
    }

    fun revert(historyId: Long) {
        val current = _uiState.value
        if (current.isSaving) return
        val track = current.track ?: return
        if (current.hasChanges) {
            _uiState.update {
                it.copy(message = "Guardá o descartá los cambios antes de revertir.")
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, error = null, message = null) }
            val revertResult = tagEditorRepository.revert(historyId)
            val revertFailure = revertResult.exceptionOrNull()
            if (revertFailure != null) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        error = revertFailure.messageOr("No se pudo revertir el cambio.")
                    )
                }
                return@launch
            }
            val loadResult = tagEditorRepository.load(track)
            val source = loadResult.getOrNull()
            if (source != null) {
                artworkLoader.invalidate(track.uri)
                applySource(source)
                _uiState.update { it.copy(message = "Cambio revertido.") }
            } else {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        message = "Cambio revertido.",
                        error = loadResult.exceptionOrNull().messageOr(
                            "El cambio se revirtió, pero no se pudo recargar la pista."
                        )
                    )
                }
            }
        }
    }

    fun retry() {
        val state = _uiState.value
        val track = state.track
        if (track != null) {
            viewModelScope.launch { loadSource(track) }
            return
        }
        val id = mediaStoreId
        if (id == null || id <= 0L) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    error = "No se indicó una pista válida para editar."
                )
            }
        } else {
            loadTrack(id)
        }
    }

    fun retryPendingSave() {
        val state = _uiState.value
        if (state.isSaving || state.pendingPatch == null) return
        // Reintenta el guardado completo para no perder una letra sidecar pendiente.
        save()
    }

    fun onPermissionDenied() {
        _uiState.update {
            it.copy(
                isSaving = false,
                pendingIntentSender = null,
                pendingPatch = null,
                error = "No se concedió permiso para modificar el audio. " +
                    "Los cambios de etiquetas no se guardaron."
            )
        }
    }

    fun consumePermission() {
        _uiState.update { it.copy(pendingIntentSender = null) }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }

    fun requestDiscard() {
        _uiState.update { it.copy(showDiscardDialog = true) }
    }

    fun dismissDiscard() {
        _uiState.update { it.copy(showDiscardDialog = false) }
    }

    fun dismissError() {
        _uiState.update { it.copy(error = null) }
    }

    private fun loadTrack(id: Long) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            val track = try {
                libraryRepository.findTrack(id)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = error.messageOr("No se pudo consultar la biblioteca.")
                    )
                }
                return@launch
            }
            if (track == null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = "No se encontró la pista en la biblioteca."
                    )
                }
                return@launch
            }
            observeHistory(track.uri)
            loadSource(track)
        }
    }

    private suspend fun loadSource(track: Track) {
        _uiState.update { it.copy(isLoading = true, error = null) }
        val result = tagEditorRepository.load(track)
        val source = result.getOrNull()
        if (source == null) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    error = result.exceptionOrNull().messageOr(
                        "No se pudieron leer las etiquetas del archivo."
                    )
                )
            }
            return
        }
        applySource(source)
    }

    private suspend fun applySource(source: TagEditorSource) {
        val target = source.sidecarTarget ?: LyricsTarget.EMBEDDED
        val initialLyrics = resolveInitialLyrics(source, target)
        _uiState.update { current ->
            current.copy(
                isLoading = false,
                isSaving = false,
                track = source.track,
                fields = source.tags.toFieldMap(),
                original = source.tags,
                cover = source.cover,
                coverBytes = null,
                coverMimeType = null,
                coverRemoved = false,
                embeddedLyrics = source.embeddedLyrics?.raw.orEmpty(),
                lyricsText = initialLyrics,
                lyricsTarget = target,
                originalLyricsText = initialLyrics,
                originalLyricsTarget = target,
                error = null,
                pendingIntentSender = null,
                pendingPatch = null,
                artworkRevision = current.artworkRevision + 1,
                hasChanges = false
            )
        }
    }

    private suspend fun resolveInitialLyrics(
        source: TagEditorSource,
        target: LyricsTarget
    ): String {
        if (target == LyricsTarget.EMBEDDED) {
            return source.embeddedLyrics?.raw.orEmpty()
        }
        val sidecar = source.sidecar ?: return ""
        return lyricsRepository.readSidecar(sidecar).getOrNull()?.raw.orEmpty()
    }

    private fun observeHistory(trackUri: String) {
        historyJob?.cancel()
        historyJob = viewModelScope.launch {
            tagEditorRepository.observeHistory(trackUri)
                .catch {
                    _uiState.update { state ->
                        state.copy(
                            error = state.error
                                ?: "No se pudo leer el historial de cambios."
                        )
                    }
                }
                .collect { entries ->
                    _uiState.update { it.copy(history = entries) }
                }
        }
    }

    private fun handleSaveFailure(track: Track, patch: TagPatch, failure: Throwable?) {
        val result = writePermission.request(Uri.parse(track.uri), failure)
        val sender = result.getOrNull()
        _uiState.update {
            it.copy(
                isSaving = false,
                pendingIntentSender = sender,
                pendingPatch = if (sender != null) patch else null,
                error = if (sender == null) {
                    failure.messageOr("No se pudieron guardar los cambios en el archivo.")
                } else {
                    null
                }
            )
        }
    }

    private suspend fun reloadAfterSidecar(track: Track, successMessage: String) {
        val result = tagEditorRepository.load(track)
        val source = result.getOrNull()
        if (source != null) {
            applySource(source)
            _uiState.update { it.copy(message = successMessage) }
        } else {
            _uiState.update {
                it.copy(
                    isSaving = false,
                    message = successMessage,
                    error = result.exceptionOrNull().messageOr(
                        "La letra se guardó, pero no se pudo recargar la pista."
                    )
                )
            }
        }
    }

    private fun LyricsFormat.toTarget(): LyricsTarget = when (this) {
        LyricsFormat.LRC -> LyricsTarget.SIDECAR_LRC
        LyricsFormat.TXT -> LyricsTarget.SIDECAR_TXT
    }

    private fun computeHasChanges(state: TagEditorUiState): Boolean {
        if (state.track == null || state.original == null) return false
        return try {
            val draft = buildDraft(state)
            !draft.patch.isEmpty || draft.sidecarFormat != null
        } catch (_: IllegalArgumentException) {
            true
        }
    }

    private fun buildDraft(state: TagEditorUiState): Draft {
        val original = state.original ?: TrackTags()
        val setFields = linkedMapOf<TagField, String>()
        val clearFields = linkedSetOf<TagField>()

        TagField.entries.forEach { field ->
            val raw = state.fields[field].orEmpty()
            if (field.isNumericField) {
                val text = raw.trim()
                val originalNumber = original.numberValue(field)
                if (text.isEmpty()) {
                    if (originalNumber != null) clearFields += field
                } else {
                    val parsed = text.toIntOrNull()
                        ?: throw IllegalArgumentException(
                            "${field.spanishLabel()} debe ser un número entero."
                        )
                    if (parsed != originalNumber) setFields[field] = parsed.toString()
                }
            } else {
                val text = raw.trim()
                val originalText = original.textValue(field)
                if (text.isEmpty()) {
                    if (originalText.isNotEmpty()) clearFields += field
                } else if (text != originalText) {
                    setFields[field] = text
                }
            }
        }

        val pendingCover = state.coverBytes
        val cover = when {
            pendingCover != null -> CoverMutation.Replace(
                CoverArt(
                    bytes = pendingCover,
                    mimeType = state.coverMimeType ?: ImageMimeTypes.detect(pendingCover)
                )
            )
            state.coverRemoved && state.cover != null -> CoverMutation.Remove
            else -> null
        }

        val target = state.lyricsTarget ?: LyricsTarget.EMBEDDED
        val originalTarget = state.originalLyricsTarget ?: LyricsTarget.EMBEDDED
        val currentLyrics = state.lyricsText.trim()
        val lyricsChanged = currentLyrics != state.originalLyricsText.trim() ||
            target != originalTarget

        var lyricsMutation: LyricsMutation? = null
        var sidecarFormat: LyricsFormat? = null
        if (lyricsChanged) {
            when (target) {
                LyricsTarget.EMBEDDED -> {
                    val embedded = state.embeddedLyrics.trim()
                    lyricsMutation = when {
                        currentLyrics == embedded -> null
                        currentLyrics.isEmpty() && embedded.isNotEmpty() ->
                            LyricsMutation.Remove
                        currentLyrics.isEmpty() -> null
                        else -> LyricsMutation.Replace(currentLyrics)
                    }
                }
                LyricsTarget.SIDECAR_LRC -> {
                    if (currentLyrics.isEmpty()) {
                        throw IllegalArgumentException(
                            "La letra externa no puede estar vacía."
                        )
                    }
                    sidecarFormat = LyricsFormat.LRC
                }
                LyricsTarget.SIDECAR_TXT -> {
                    if (currentLyrics.isEmpty()) {
                        throw IllegalArgumentException(
                            "La letra externa no puede estar vacía."
                        )
                    }
                    sidecarFormat = LyricsFormat.TXT
                }
            }
        }

        return Draft(
            patch = TagPatch(
                setFields = setFields,
                clearFields = clearFields,
                cover = cover,
                lyrics = lyricsMutation
            ),
            sidecarFormat = sidecarFormat,
            lyricsText = state.lyricsText
        )
    }

    private fun readCover(uri: Uri): CoverData {
        val declaredType = context.contentResolver.getType(uri)
        if (declaredType != null && !declaredType.startsWith("image/", ignoreCase = true)) {
            throw IllegalArgumentException("El archivo elegido no es una imagen compatible.")
        }
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException("No se pudo abrir la imagen elegida.")
        val bytes = input.use { stream ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                total += read
                if (total > MAX_COVER_BYTES) {
                    throw IllegalArgumentException("La imagen supera el límite de 8 MB.")
                }
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        }
        if (bytes.isEmpty()) {
            throw IllegalArgumentException("La imagen elegida está vacía.")
        }
        return CoverData(bytes = bytes, mimeType = ImageMimeTypes.detect(bytes))
    }

    private companion object {
        const val MEDIA_STORE_ID_KEY = "mediaStoreId"
        const val MAX_COVER_BYTES = 8 * 1024 * 1024
    }
}

internal val TagField.isNumericField: Boolean
    get() = this == TagField.YEAR ||
        this == TagField.TRACK_NUMBER ||
        this == TagField.TRACK_TOTAL ||
        this == TagField.DISC_NUMBER ||
        this == TagField.DISC_TOTAL

internal fun TagField.spanishLabel(): String = when (this) {
    TagField.TITLE -> "Título"
    TagField.ARTIST -> "Artista"
    TagField.ALBUM_ARTIST -> "Artista del álbum"
    TagField.ALBUM -> "Álbum"
    TagField.YEAR -> "Año"
    TagField.GENRE -> "Género"
    TagField.TRACK_NUMBER -> "Número de pista"
    TagField.TRACK_TOTAL -> "Total de pistas"
    TagField.DISC_NUMBER -> "Número de disco"
    TagField.DISC_TOTAL -> "Total de discos"
    TagField.COMMENT -> "Comentario"
}

internal fun LyricsTarget.spanishLabel(): String = when (this) {
    LyricsTarget.EMBEDDED -> "Embebida"
    LyricsTarget.SIDECAR_LRC -> "Archivo .lrc"
    LyricsTarget.SIDECAR_TXT -> "Archivo .txt"
}

private fun TrackTags.rawFieldValue(field: TagField): String = when (field) {
    TagField.TITLE -> title
    TagField.ARTIST -> artist
    TagField.ALBUM_ARTIST -> albumArtist
    TagField.ALBUM -> album
    TagField.YEAR -> year?.toString()
    TagField.GENRE -> genre
    TagField.TRACK_NUMBER -> trackNumber?.toString()
    TagField.TRACK_TOTAL -> trackTotal?.toString()
    TagField.DISC_NUMBER -> discNumber?.toString()
    TagField.DISC_TOTAL -> discTotal?.toString()
    TagField.COMMENT -> comment
}.orEmpty()

private fun TrackTags.textValue(field: TagField): String = when (field) {
    TagField.TITLE -> title
    TagField.ARTIST -> artist
    TagField.ALBUM_ARTIST -> albumArtist
    TagField.ALBUM -> album
    TagField.GENRE -> genre
    TagField.COMMENT -> comment
    else -> null
}.orEmpty()

private fun TrackTags.numberValue(field: TagField): Int? = when (field) {
    TagField.YEAR -> year
    TagField.TRACK_NUMBER -> trackNumber
    TagField.TRACK_TOTAL -> trackTotal
    TagField.DISC_NUMBER -> discNumber
    TagField.DISC_TOTAL -> discTotal
    else -> null
}

private fun TrackTags.toFieldMap(): Map<TagField, String> = buildMap {
    TagField.entries.forEach { field ->
        put(field, rawFieldValue(field))
    }
}

private fun Throwable?.messageOr(fallback: String): String =
    this?.message?.takeIf { it.isNotBlank() } ?: fallback

private data class CoverData(
    val bytes: ByteArray,
    val mimeType: String
)

private data class Draft(
    val patch: TagPatch,
    val sidecarFormat: LyricsFormat?,
    val lyricsText: String
)
