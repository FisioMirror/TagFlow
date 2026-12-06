package com.tagflow.data.repository

import com.tagflow.data.history.TagSnapshotCodec
import com.tagflow.data.local.ChangeHistoryDao
import com.tagflow.data.local.ChangeHistoryEntity
import com.tagflow.data.media.TrackMetadata
import com.tagflow.data.media.TrackMetadataProbe
import com.tagflow.domain.audio.AudioTagEngine
import com.tagflow.domain.audio.ExternalModificationException
import com.tagflow.domain.lyrics.LrcCodec
import com.tagflow.domain.model.AudioFormat
import com.tagflow.domain.model.AudioTagSnapshot
import com.tagflow.domain.model.LyricsFormat
import com.tagflow.domain.model.LyricsSource
import com.tagflow.domain.model.LyricsTarget
import com.tagflow.domain.model.SidecarLyrics
import com.tagflow.domain.model.SidecarSnapshot
import com.tagflow.domain.model.TagEditorSource
import com.tagflow.domain.model.TagField
import com.tagflow.domain.model.TagHistoryEntry
import com.tagflow.domain.model.TagPatch
import com.tagflow.domain.model.TagPatchFactory
import com.tagflow.domain.model.Track
import com.tagflow.domain.repository.LyricsRepository
import com.tagflow.domain.repository.TagEditorRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
class TagEditorRepositoryImpl @Inject constructor(
    private val engine: AudioTagEngine,
    private val lyricsRepository: LyricsRepository,
    private val changeHistoryDao: ChangeHistoryDao,
    private val codec: TagSnapshotCodec,
    private val metadataProbe: TrackMetadataProbe
) : TagEditorRepository {

    private val mutex = Mutex()

    override suspend fun load(track: Track): Result<TagEditorSource> = try {
        Result.success(
            withContext(Dispatchers.IO) {
                buildSource(track, engine.read(track.uri))
            }
        )
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        Result.failure(error)
    }

    override suspend fun save(
        track: Track,
        patch: TagPatch
    ): Result<TagEditorSource> = try {
        Result.success(
            withContext(Dispatchers.IO) {
                mutex.withLock {
                    if (patch.isEmpty) {
                        return@withLock buildSource(track, engine.read(track.uri))
                    }
                    val currentMetadata = metadataProbe.probe(track)
                        ?: throw ExternalModificationException(FILE_UNAVAILABLE)
                    if (metadataChanged(track, currentMetadata)) {
                        throw ExternalModificationException(FILE_CHANGED)
                    }
                    val before = engine.read(track.uri)
                    val beforeSidecar = captureSidecar(track)
                    engine.write(track.uri, patch)
                    val after = engine.read(track.uri)
                    val afterSidecar = captureSidecar(track)
                    val refreshedMetadata = metadataProbe.probe(track) ?: currentMetadata
                    val updatedTrack = track.copy(
                        dateModified = refreshedMetadata.dateModified,
                        sizeBytes = refreshedMetadata.sizeBytes
                    )
                    // El guardado de etiquetas ya ocurrió: el historial no debe
                    // convertir un éxito real en un error para el usuario.
                    try {
                        changeHistoryDao.insert(
                            ChangeHistoryEntity(
                                trackUri = track.uri,
                                trackTitle = after.tags.title?.takeIf { it.isNotBlank() }
                                    ?: track.displayTitle,
                                artist = after.tags.artist?.takeIf { it.isNotBlank() }
                                    ?: track.artist,
                                createdAt = System.currentTimeMillis(),
                                beforeSnapshot = codec.encode(
                                    before.copy(sidecar = beforeSidecar)
                                ).getOrThrow(),
                                afterSnapshot = codec.encode(
                                    after.copy(sidecar = afterSidecar)
                                ).getOrThrow(),
                                appliedFields = encodeAppliedFields(patch)
                            )
                        )
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        // El archivo ya se guardó; el historial es secundario.
                    }
                    buildSource(updatedTrack, after)
                }
            }
        )
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        Result.failure(error)
    }

    override fun observeHistory(trackUri: String): Flow<List<TagHistoryEntry>> =
        changeHistoryDao.observeForTrack(trackUri)
            .map { entries -> entries.map { entry -> entry.toDomain() } }

    override suspend fun revert(historyId: Long): Result<Unit> = try {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val entry = changeHistoryDao.findById(historyId)
                    ?: error("No se encontró el cambio en el historial.")
                if (entry.revertedAt == null) {
                    val before = codec.decode(entry.beforeSnapshot).getOrElse { cause ->
                        throw IllegalStateException(
                            "El historial está dañado y no se puede revertir.",
                            cause
                        )
                    }
                    val after = codec.decode(entry.afterSnapshot).getOrElse { cause ->
                        throw IllegalStateException(
                            "El historial está dañado y no se puede revertir.",
                            cause
                        )
                    }
                    val patch = TagPatchFactory.restore(before, after)
                    if (!patch.isEmpty) {
                        engine.write(entry.trackUri, patch)
                    }
                    restoreSidecar(entry.trackUri, before.sidecar, after.sidecar)
                    changeHistoryDao.markReverted(historyId, System.currentTimeMillis())
                }
            }
        }
        Result.success(Unit)
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        Result.failure(error)
    }

    private suspend fun buildSource(
        track: Track,
        snapshot: AudioTagSnapshot
    ): TagEditorSource {
        val sidecar = resolveSidecar(track)
        val embeddedLyrics = snapshot.embeddedLyrics
            ?.takeIf { it.isNotBlank() }
            ?.let { raw -> LrcCodec.parse(raw, LyricsSource.EMBEDDED) }
        val displayTrack = track.copy(
            title = snapshot.tags.title,
            artist = snapshot.tags.artist,
            album = snapshot.tags.album,
            albumArtist = snapshot.tags.albumArtist,
            year = snapshot.tags.year,
            genre = snapshot.tags.genre,
            trackNumber = snapshot.tags.trackNumber,
            trackTotal = snapshot.tags.trackTotal,
            discNumber = snapshot.tags.discNumber,
            discTotal = snapshot.tags.discTotal,
            sidecar = sidecar
        )
        return TagEditorSource(
            track = displayTrack,
            tags = snapshot.tags,
            cover = snapshot.cover,
            embeddedLyrics = embeddedLyrics,
            sidecar = sidecar,
            sidecarTarget = sidecar?.format?.toLyricsTarget()
                ?: if (embeddedLyrics != null) LyricsTarget.EMBEDDED else null
        )
    }

    private suspend fun resolveSidecar(track: Track): SidecarLyrics? =
        try {
            // La copia de `track.sidecar` puede quedar vieja después de cambiar de formato.
            lyricsRepository.findSidecar(track) ?: track.sidecar
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            track.sidecar
        }

    private fun metadataChanged(track: Track, current: TrackMetadata): Boolean {
        val dateChanged =
            track.dateModified > 0L && current.dateModified != track.dateModified
        val sizeChanged =
            track.sizeBytes > 0L && current.sizeBytes != track.sizeBytes
        return dateChanged || sizeChanged
    }

    private suspend fun captureSidecar(track: Track): SidecarSnapshot? {
        val sidecar = resolveSidecar(track) ?: return null
        val lyrics = lyricsRepository.readSidecar(sidecar).getOrNull() ?: return null
        return SidecarSnapshot(
            text = lyrics.raw,
            format = sidecar.format,
            target = sidecar.format.toLyricsTarget(),
            uri = sidecar.uri,
            displayName = sidecar.displayName,
            relativePath = track.relativePath,
            title = track.title,
            artist = track.artist,
            album = track.album
        )
    }

    internal suspend fun restoreSidecar(
        trackUri: String,
        before: SidecarSnapshot?,
        after: SidecarSnapshot?
    ) {
        when {
            before == null && after == null -> Unit
            before == null -> after?.let { lyricsRepository.deleteSidecar(it.toSidecarLyrics()) }
            after != null && before.hasSameContent(after) -> Unit
            else -> {
                val track = before.toTrack(trackUri)
                val lyrics = LrcCodec.parse(before.text, LyricsSource.SIDECAR)
                    .copy(format = before.format)
                lyricsRepository.writeSidecar(track, lyrics).getOrThrow()
            }
        }
    }

    private fun SidecarSnapshot.hasSameContent(other: SidecarSnapshot): Boolean =
        text == other.text && format == other.format

    private fun SidecarSnapshot.toSidecarLyrics(): SidecarLyrics = SidecarLyrics(
        uri = uri,
        displayName = displayName,
        format = format
    )

    private fun SidecarSnapshot.toTrack(trackUri: String): Track = Track(
        uri = trackUri,
        mediaStoreId = 0L,
        displayName = displayName,
        title = title,
        artist = artist,
        albumArtist = null,
        album = album,
        year = null,
        genre = null,
        trackNumber = null,
        trackTotal = null,
        discNumber = null,
        discTotal = null,
        durationMs = 0L,
        sizeBytes = 0L,
        mimeType = null,
        relativePath = relativePath,
        dateModified = 0L,
        format = AudioFormat.UNKNOWN
    )

    private fun encodeAppliedFields(patch: TagPatch): String =
        TagField.entries
            .filter { field -> field in patch.setFields.keys || field in patch.clearFields }
            .joinToString(",") { field -> field.name }

    private fun decodeAppliedFields(raw: String): List<TagField> =
        raw.split(',')
            .mapNotNull { name ->
                val normalized = name.trim()
                TagField.entries.firstOrNull { field -> field.name == normalized }
            }

    private fun LyricsFormat.toLyricsTarget(): LyricsTarget = when (this) {
        LyricsFormat.LRC -> LyricsTarget.SIDECAR_LRC
        LyricsFormat.TXT -> LyricsTarget.SIDECAR_TXT
    }

    private fun ChangeHistoryEntity.toDomain(): TagHistoryEntry = TagHistoryEntry(
        id = id,
        trackUri = trackUri,
        trackTitle = trackTitle,
        createdAt = createdAt,
        appliedFields = decodeAppliedFields(appliedFields),
        canRevert = revertedAt == null,
        hasSidecarChange = codec.sidecarChanged(beforeSnapshot, afterSnapshot)
    )

    private companion object {
        const val FILE_CHANGED =
            "El archivo cambió fuera de TagFlow. Volvé a abrirlo antes de guardar."
        const val FILE_UNAVAILABLE = "El archivo ya no está disponible."
    }
}
