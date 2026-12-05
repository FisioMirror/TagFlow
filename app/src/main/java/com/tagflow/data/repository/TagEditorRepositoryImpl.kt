package com.tagflow.data.repository

import com.tagflow.data.history.TagSnapshotCodec
import com.tagflow.data.local.ChangeHistoryDao
import com.tagflow.data.local.ChangeHistoryEntity
import com.tagflow.domain.audio.AudioTagEngine
import com.tagflow.domain.lyrics.LrcCodec
import com.tagflow.domain.model.AudioTagSnapshot
import com.tagflow.domain.model.LyricsFormat
import com.tagflow.domain.model.LyricsSource
import com.tagflow.domain.model.LyricsTarget
import com.tagflow.domain.model.SidecarLyrics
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
    private val codec: TagSnapshotCodec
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
                    val before = engine.read(track.uri)
                    if (patch.isEmpty) {
                        return@withLock buildSource(track, before)
                    }
                    engine.write(track.uri, patch)
                    val after = engine.read(track.uri)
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
                                beforeSnapshot = codec.encode(before).getOrThrow(),
                                afterSnapshot = codec.encode(after).getOrThrow(),
                                appliedFields = encodeAppliedFields(patch)
                            )
                        )
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        // El archivo ya se guardó; el historial es secundario.
                    }
                    buildSource(track, after)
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
        canRevert = revertedAt == null
    )
}
