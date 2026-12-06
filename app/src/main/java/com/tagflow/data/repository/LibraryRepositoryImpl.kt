package com.tagflow.data.repository

import com.tagflow.data.local.CachedTrackDao
import com.tagflow.data.local.toCachedEntity
import com.tagflow.data.local.toSidecar
import com.tagflow.data.local.toTrack
import com.tagflow.data.media.MediaStoreLibraryDataSource
import com.tagflow.domain.audio.AudioTagEngine
import com.tagflow.domain.lyrics.LrcCodec
import com.tagflow.domain.model.LibraryDiff
import com.tagflow.domain.model.LibraryScanEvent
import com.tagflow.domain.model.Lyrics
import com.tagflow.domain.model.LyricsFolderIndex
import com.tagflow.domain.model.LyricsSource
import com.tagflow.domain.model.Track
import com.tagflow.domain.model.TrackDetails
import com.tagflow.domain.repository.LibraryRepository
import com.tagflow.domain.repository.LyricsRepository
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

private val trackOrder = compareBy<Track> { it.relativePath.lowercase(Locale.ROOT) }
    .thenBy { it.displayName.lowercase(Locale.ROOT) }

@Singleton
class LibraryRepositoryImpl @Inject constructor(
    private val dataSource: MediaStoreLibraryDataSource,
    private val tagEngine: AudioTagEngine,
    private val lyricsRepository: LyricsRepository,
    private val cachedTrackDao: CachedTrackDao
) : LibraryRepository {

    override fun scan(): Flow<LibraryScanEvent> = flow {
        val cachedEntities = cachedTrackDao.getAll()
        val cachedTracks = cachedEntities.map { it.toTrack() }.sortedWith(trackOrder)
        if (cachedTracks.isNotEmpty()) {
            emit(LibraryScanEvent.Cached(cachedTracks))
        }

        val mediaStoreTracks = dataSource.queryTracks()
            .filter { it.format.isSupported }
            .sortedWith(trackOrder)
        emit(LibraryScanEvent.Started(mediaStoreTracks.size))

        val diff = LibraryDiff.compute(mediaStoreTracks, cachedTracks)
        val cachedById = cachedEntities.associateBy { it.mediaStoreId }
        val unchangedIds = diff.unchangedTracks.mapTo(HashSet()) { it.mediaStoreId }

        val foldersToIndex = LinkedHashSet<String>()
        diff.newTracks.forEach { foldersToIndex += it.relativePath }
        diff.changedTracks.forEach { foldersToIndex += it.relativePath }
        mediaStoreTracks.forEach { track ->
            if (cachedById[track.mediaStoreId]?.sidecarUri == null) {
                foldersToIndex += track.relativePath
            }
        }

        val index = try {
            lyricsRepository.indexFolders(foldersToIndex)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            LyricsFolderIndex.Empty
        }

        val resolved = mediaStoreTracks.map { track ->
            val cached = cachedById[track.mediaStoreId]
            val sidecar = if (track.mediaStoreId in unchangedIds && cached != null) {
                cached.toSidecar() ?: index.find(track)
            } else {
                index.find(track)
            }
            track.copy(sidecar = sidecar)
        }
        val resolvedById = resolved.associateBy { it.mediaStoreId }

        val now = System.currentTimeMillis()
        val toUpsert = (diff.newTracks + diff.changedTracks).mapNotNull { track ->
            resolvedById[track.mediaStoreId]?.toCachedEntity(now)
        }
        if (toUpsert.isNotEmpty()) {
            cachedTrackDao.upsertAll(toUpsert)
        }
        if (diff.deletedIds.isNotEmpty()) {
            cachedTrackDao.deleteMissing(diff.deletedIds)
        }

        if (resolved.isEmpty()) {
            emit(LibraryScanEvent.Completed(emptyList()))
            return@flow
        }

        val groups = resolved
            .groupBy { it.relativePath }
            .toList()
            .sortedBy { it.first.lowercase(Locale.ROOT) }
        val accumulated = mutableListOf<Track>()
        groups.forEachIndexed { position, (_, group) ->
            accumulated += group
            emit(
                LibraryScanEvent.Progress(
                    tracks = accumulated.toList(),
                    foldersProcessed = position + 1,
                    foldersTotal = groups.size
                )
            )
            yield()
        }
        emit(LibraryScanEvent.Completed(accumulated.toList()))
    }.flowOn(Dispatchers.IO)

    override suspend fun loadDetails(track: Track): Result<TrackDetails> = try {
        Result.success(readDetails(track))
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Result.failure(error)
    }

    override suspend fun findTrack(mediaStoreId: Long): Track? = withContext(Dispatchers.IO) {
        val track = dataSource.queryTrack(mediaStoreId)
            ?.takeIf { it.format.isSupported }
            ?: return@withContext null
        val sidecar = try {
            lyricsRepository.findSidecar(track)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        }
        track.copy(sidecar = sidecar)
    }

    private suspend fun readDetails(track: Track): TrackDetails {
        val snapshot = tagEngine.read(track.uri)
        val sidecar = try {
            lyricsRepository.findSidecar(track) ?: track.sidecar
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            track.sidecar
        }
        val sidecarLyrics: Lyrics? = sidecar
            ?.let { lyricsRepository.readSidecar(it).getOrNull() }
        val embeddedLyrics = snapshot.embeddedLyrics
            ?.let { raw -> LrcCodec.parse(raw, LyricsSource.EMBEDDED) }
        return TrackDetails(
            track = track,
            tags = snapshot.tags,
            cover = snapshot.cover,
            embeddedLyrics = embeddedLyrics,
            sidecarLyrics = sidecarLyrics,
            technical = snapshot.technical
        )
    }
}
