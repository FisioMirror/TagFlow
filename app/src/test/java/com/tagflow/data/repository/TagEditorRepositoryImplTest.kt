package com.tagflow.data.repository

import android.content.Context
import com.tagflow.data.history.HistoryArtifactStore
import com.tagflow.data.history.TagSnapshotCodec
import com.tagflow.data.local.ChangeHistoryDao
import com.tagflow.data.local.ChangeHistoryEntity
import com.tagflow.data.media.TrackMetadata
import com.tagflow.data.media.TrackMetadataProbe
import com.tagflow.domain.audio.AudioTagEngine
import com.tagflow.domain.audio.ExternalModificationException
import com.tagflow.domain.model.AudioFormat
import com.tagflow.domain.model.AudioTagSnapshot
import com.tagflow.domain.model.AudioTechnicalInfo
import com.tagflow.domain.model.Lyrics
import com.tagflow.domain.model.LyricsFolderIndex
import com.tagflow.domain.model.LyricsFormat
import com.tagflow.domain.model.LyricsSource
import com.tagflow.domain.model.LyricsTarget
import com.tagflow.domain.model.SidecarLyrics
import com.tagflow.domain.model.SidecarSnapshot
import com.tagflow.domain.model.TagField
import com.tagflow.domain.model.TagPatch
import com.tagflow.domain.model.Track
import com.tagflow.domain.model.TrackTags
import com.tagflow.domain.repository.LyricsRepository
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock

class TagEditorRepositoryImplTest {

    private val tempDir = Files.createTempDirectory("tagflow_repo_test_").toFile()
    private val codec = TagSnapshotCodec(
        HistoryArtifactStore(
            mock(Context::class.java).also { context ->
                `when`(context.filesDir).thenReturn(tempDir)
            }
        )
    )

    private val engine = FakeAudioTagEngine()
    private val lyricsRepository = FakeLyricsRepository()
    private val historyDao = FakeChangeHistoryDao()

    private fun repository(probe: TrackMetadataProbe) = TagEditorRepositoryImpl(
        engine = engine,
        lyricsRepository = lyricsRepository,
        changeHistoryDao = historyDao,
        codec = codec,
        metadataProbe = probe
    )

    @Test
    fun `save fails when file changed outside TagFlow`() = runBlocking {
        val track = track(dateModified = 100L, sizeBytes = 200L)
        val probe = FakeTrackMetadataProbe(
            listOf(TrackMetadata(dateModified = 999L, sizeBytes = 200L))
        )

        val result = repository(probe).save(track, titlePatch())

        assertTrue(result.isFailure)
        assertIs<ExternalModificationException>(result.exceptionOrNull())
        assertEquals(
            "El archivo cambió fuera de TagFlow. Volvé a abrirlo antes de guardar.",
            result.exceptionOrNull()?.message
        )
        assertTrue(engine.writes.isEmpty())
    }

    @Test
    fun `save fails when file is no longer available`() = runBlocking {
        val track = track(dateModified = 100L, sizeBytes = 200L)
        val probe = FakeTrackMetadataProbe(listOf(null))

        val result = repository(probe).save(track, titlePatch())

        assertTrue(result.isFailure)
        assertIs<ExternalModificationException>(result.exceptionOrNull())
        assertEquals("El archivo ya no está disponible.", result.exceptionOrNull()?.message)
        assertTrue(engine.writes.isEmpty())
    }

    @Test
    fun `save refreshes metadata so the next save does not report a false conflict`() = runBlocking {
        val track = track(dateModified = 100L, sizeBytes = 200L)
        val probe = FakeTrackMetadataProbe(
            listOf(
                TrackMetadata(dateModified = 100L, sizeBytes = 200L),
                TrackMetadata(dateModified = 300L, sizeBytes = 400L)
            )
        )

        val result = repository(probe).save(track, titlePatch())

        assertTrue(result.isSuccess)
        val source = assertNotNull(result.getOrNull())
        assertEquals(300L, source.track.dateModified)
        assertEquals(400L, source.track.sizeBytes)
        assertEquals(1, engine.writes.size)
    }

    @Test
    fun `revert rewrites the previous sidecar content`() = runBlocking {
        val before = SidecarSnapshot(
            text = "[00:01.00]Nueva",
            format = LyricsFormat.LRC,
            target = LyricsTarget.SIDECAR_LRC,
            uri = "content://music/song.lrc",
            displayName = "song.lrc",
            relativePath = "Music",
            title = "Canción",
            artist = "Artista",
            album = "Álbum"
        )
        val after = before.copy(text = "[00:01.00]Vieja")

        repository(FakeTrackMetadataProbe(listOf(null)))
            .restoreSidecar("content://music/1", before, after)

        assertEquals(1, lyricsRepository.writeCalls.size)
        val (track, lyrics) = lyricsRepository.writeCalls.single()
        assertEquals("Music", track.relativePath)
        assertEquals("song.lrc", track.displayName)
        assertEquals(LyricsFormat.LRC, lyrics.format)
        assertEquals("[00:01.00]Nueva", lyrics.raw)
    }

    @Test
    fun `revert deletes a sidecar created after the snapshot`() = runBlocking {
        val after = SidecarSnapshot(
            text = "letra",
            format = LyricsFormat.TXT,
            target = LyricsTarget.SIDECAR_TXT,
            uri = "content://music/song.txt",
            displayName = "song.txt",
            relativePath = "Music"
        )

        repository(FakeTrackMetadataProbe(listOf(null)))
            .restoreSidecar("content://music/1", null, after)

        val deleted = lyricsRepository.deleted.single()
        assertEquals("content://music/song.txt", deleted.uri)
        assertEquals(LyricsFormat.TXT, deleted.format)
        assertTrue(lyricsRepository.writeCalls.isEmpty())
    }

    @Test
    fun `revert restores sidecar when after snapshot lost it`() = runBlocking {
        val before = SidecarSnapshot(
            text = "letra original",
            format = LyricsFormat.TXT,
            target = LyricsTarget.SIDECAR_TXT,
            uri = "content://music/song.txt",
            displayName = "song.txt",
            relativePath = "Music"
        )

        repository(FakeTrackMetadataProbe(listOf(null)))
            .restoreSidecar("content://music/1", before, null)

        assertEquals(1, lyricsRepository.writeCalls.size)
        assertEquals("letra original", lyricsRepository.writeCalls.single().second.raw)
        assertTrue(lyricsRepository.deleted.isEmpty())
    }

    @Test
    fun `save records sidecar in before and after snapshots`() = runBlocking {
        val track = track(dateModified = 100L, sizeBytes = 200L)
        lyricsRepository.sidecar = SidecarLyrics(
            uri = "content://music/song.lrc",
            displayName = "song.lrc",
            format = LyricsFormat.LRC
        )
        lyricsRepository.content = "[00:01.00]Hola"
        val probe = FakeTrackMetadataProbe(
            listOf(
                TrackMetadata(100L, 200L),
                TrackMetadata(300L, 400L)
            )
        )

        val result = repository(probe).save(track, titlePatch())

        assertTrue(result.isSuccess)
        val inserted = assertNotNull(historyDao.inserted)
        val before = codec.decode(inserted.beforeSnapshot).getOrThrow()
        val after = codec.decode(inserted.afterSnapshot).getOrThrow()
        assertEquals("[00:01.00]Hola", before.sidecar?.text)
        assertEquals("[00:01.00]Hola", after.sidecar?.text)
    }

    private fun titlePatch() = TagPatch(setFields = mapOf(TagField.TITLE to "Nuevo"))

    private fun track(dateModified: Long, sizeBytes: Long) = Track(
        uri = "content://media/external/audio/media/1",
        mediaStoreId = 1L,
        displayName = "song.mp3",
        title = "Canción",
        artist = "Artista",
        albumArtist = null,
        album = "Álbum",
        year = null,
        genre = null,
        trackNumber = null,
        trackTotal = null,
        discNumber = null,
        discTotal = null,
        durationMs = 1_000L,
        sizeBytes = sizeBytes,
        mimeType = "audio/mpeg",
        relativePath = "Music",
        dateModified = dateModified,
        format = AudioFormat.MP3
    )

    private class FakeTrackMetadataProbe(
        results: List<TrackMetadata?>
    ) : TrackMetadataProbe {
        private val pending = results.toMutableList()

        override suspend fun probe(track: Track): TrackMetadata? =
            if (pending.size > 1) pending.removeAt(0) else pending.firstOrNull()
    }

    private class FakeAudioTagEngine : AudioTagEngine {
        var snapshot = AudioTagSnapshot(
            tags = TrackTags(title = "Canción", artist = "Artista"),
            cover = null,
            embeddedLyrics = null,
            technical = AudioTechnicalInfo(
                format = AudioFormat.MP3,
                bitrateKbps = 320,
                sampleRateHz = 44_100,
                channels = 2,
                durationMs = 1_000L,
                sizeBytes = 200L,
                codec = null
            )
        )
        val writes = mutableListOf<TagPatch>()

        override suspend fun read(uri: String): AudioTagSnapshot = snapshot

        override suspend fun write(uri: String, patch: TagPatch) {
            writes += patch
        }
    }

    private class FakeLyricsRepository : LyricsRepository {
        var sidecar: SidecarLyrics? = null
        var content: String? = null
        val writeCalls = mutableListOf<Pair<Track, Lyrics>>()
        val deleted = mutableListOf<SidecarLyrics>()

        override suspend fun indexFolders(folders: Set<String>): LyricsFolderIndex =
            LyricsFolderIndex.Empty

        override suspend fun findSidecar(track: Track): SidecarLyrics? = sidecar

        override suspend fun readSidecar(sidecar: SidecarLyrics): Result<Lyrics> {
            val text = content
                ?: return Result.failure(IllegalStateException("Sin letra"))
            return Result.success(
                Lyrics(
                    raw = text,
                    lines = emptyList(),
                    format = sidecar.format,
                    source = LyricsSource.SIDECAR
                )
            )
        }

        override suspend fun writeSidecar(
            track: Track,
            lyrics: Lyrics
        ): Result<SidecarLyrics> {
            writeCalls += track to lyrics
            return Result.success(
                SidecarLyrics(
                    uri = "content://written/${track.displayName}",
                    displayName = track.displayName,
                    format = lyrics.format
                )
            )
        }

        override suspend fun deleteSidecar(sidecar: SidecarLyrics) {
            deleted += sidecar
        }
    }

    private class FakeChangeHistoryDao : ChangeHistoryDao {
        var inserted: ChangeHistoryEntity? = null
        var entry: ChangeHistoryEntity? = null

        override suspend fun insert(entry: ChangeHistoryEntity): Long {
            inserted = entry
            return 1L
        }

        override fun observeAll(): Flow<List<ChangeHistoryEntity>> = flowOf(emptyList())

        override fun observeForTrack(trackUri: String): Flow<List<ChangeHistoryEntity>> =
            flowOf(emptyList())

        override suspend fun findById(id: Long): ChangeHistoryEntity? = entry

        override suspend fun markReverted(id: Long, revertedAt: Long) = Unit

        override suspend fun clear() = Unit
    }
}
