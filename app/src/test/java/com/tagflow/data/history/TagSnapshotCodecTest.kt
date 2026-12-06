package com.tagflow.data.history

import android.content.Context
import com.tagflow.domain.model.AudioFormat
import com.tagflow.domain.model.AudioTagSnapshot
import com.tagflow.domain.model.AudioTechnicalInfo
import com.tagflow.domain.model.CoverArt
import com.tagflow.domain.model.CoverSource
import com.tagflow.domain.model.LyricsFormat
import com.tagflow.domain.model.LyricsTarget
import com.tagflow.domain.model.SidecarSnapshot
import com.tagflow.domain.model.TrackTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import java.io.File
import java.nio.file.Files

class TagSnapshotCodecTest {

    private val tempDir = Files.createTempDirectory("tagflow_test_").toFile()
    private val artifactStore = HistoryArtifactStore(
        mock(Context::class.java).also { context ->
            `when`(context.filesDir).thenReturn(tempDir)
        }
    )
    private val codec = TagSnapshotCodec(artifactStore)

    @Test
    fun `encode-decode round trip with tags only`() {
        val tags = TrackTags(
            title = "Test Title",
            artist = "Test Artist",
            albumArtist = "Album Artist",
            album = "Test Album",
            year = 2024,
            genre = "Rock",
            trackNumber = 3,
            trackTotal = 12,
            discNumber = 1,
            discTotal = 1,
            comment = "Test comment"
        )
        val snapshot = AudioTagSnapshot(
            tags = tags,
            cover = null,
            embeddedLyrics = null,
            technical = emptyTechnicalInfo()
        )

        val encoded = codec.encode(snapshot)
        val decoded = codec.decode(encoded.getOrThrow())

        assertTrue(encoded.isSuccess)
        assertTrue(decoded.isSuccess)
        assertEquals(snapshot.tags, decoded.getOrThrow().tags)
        assertNull(decoded.getOrThrow().cover)
        assertNull(decoded.getOrThrow().embeddedLyrics)
    }

    @Test
    fun `encode-decode round trip with small cover art`() {
        val tags = TrackTags(title = "Cover Test", artist = "Artist")
        val coverBytes = "small cover data".toByteArray()
        val cover = CoverArt(
            bytes = coverBytes,
            mimeType = "image/jpeg",
            source = CoverSource.LOCAL_FILE
        )
        val snapshot = AudioTagSnapshot(
            tags = tags,
            cover = cover,
            embeddedLyrics = null,
            technical = emptyTechnicalInfo()
        )

        val encoded = codec.encode(snapshot)
        val decoded = codec.decode(encoded.getOrThrow())

        assertTrue(encoded.isSuccess)
        assertTrue(decoded.isSuccess)
        val decodedSnapshot = decoded.getOrThrow()
        assertEquals(snapshot.tags, decodedSnapshot.tags)
        assertNotNull(decodedSnapshot.cover)
        assertEquals(cover.mimeType, decodedSnapshot.cover!!.mimeType)
        assertEquals(cover.source, decodedSnapshot.cover!!.source)
        assertTrue(cover.bytes.contentEquals(decodedSnapshot.cover!!.bytes))
    }

    @Test
    fun `encode-decode round trip with cover art verifies hash and retrieves bytes from store`() {
        val tags = TrackTags(title = "Hash Test", artist = "Artist")
        val coverBytes = "unique cover bytes for hash verification".toByteArray()
        val cover = CoverArt(
            bytes = coverBytes,
            mimeType = "image/png",
            source = CoverSource.EMBEDDED
        )
        val snapshot = AudioTagSnapshot(
            tags = tags,
            cover = cover,
            embeddedLyrics = null,
            technical = emptyTechnicalInfo()
        )

        val encoded = codec.encode(snapshot)
        assertTrue(encoded.isSuccess)

        val encodedJson = encoded.getOrThrow()
        assertTrue(encodedJson.contains("hash"))

        val decoded = codec.decode(encodedJson)
        assertTrue(decoded.isSuccess)

        val decodedSnapshot = decoded.getOrThrow()
        assertNotNull(decodedSnapshot.cover)
        assertEquals(cover.mimeType, decodedSnapshot.cover!!.mimeType)
        assertEquals(cover.source, decodedSnapshot.cover!!.source)
        assertTrue(cover.bytes.contentEquals(decodedSnapshot.cover!!.bytes),
            "Retrieved cover bytes must match original bytes exactly")

        val hash = artifactStore.store(coverBytes)
        val retrievedBytes = artifactStore.retrieve(hash)
        assertNotNull(retrievedBytes)
        assertTrue(coverBytes.contentEquals(retrievedBytes!!),
            "Artifact store must return identical bytes for the same hash")
    }

    @Test
    fun `encode-decode round trip with embedded lyrics`() {
        val tags = TrackTags(title = "Lyrics Test", artist = "Artist")
        val lyrics = "[00:00.00]Test lyrics line 1\n[00:05.00]Test lyrics line 2"
        val snapshot = AudioTagSnapshot(
            tags = tags,
            cover = null,
            embeddedLyrics = lyrics,
            technical = emptyTechnicalInfo()
        )

        val encoded = codec.encode(snapshot)
        val decoded = codec.decode(encoded.getOrThrow())

        assertTrue(encoded.isSuccess)
        assertTrue(decoded.isSuccess)
        assertEquals(snapshot.tags, decoded.getOrThrow().tags)
        assertNull(decoded.getOrThrow().cover)
        assertEquals(lyrics, decoded.getOrThrow().embeddedLyrics)
    }

    @Test
    fun `encode-decode round trip with technical info`() {
        val tags = TrackTags(title = "Tech Test", artist = "Artist")
        val technical = AudioTechnicalInfo(
            format = AudioFormat.MP3,
            bitrateKbps = 320,
            sampleRateHz = 44100,
            channels = 2,
            durationMs = 240000L,
            sizeBytes = 9600000L,
            codec = "LAME3.100"
        )
        val snapshot = AudioTagSnapshot(
            tags = tags,
            cover = null,
            embeddedLyrics = null,
            technical = technical
        )

        val encoded = codec.encode(snapshot)
        val decoded = codec.decode(encoded.getOrThrow())

        assertTrue(encoded.isSuccess)
        assertTrue(decoded.isSuccess)
        val decodedSnapshot = decoded.getOrThrow()
        assertEquals(snapshot.tags, decodedSnapshot.tags)
        assertEquals(technical.format, decodedSnapshot.technical.format)
        assertEquals(technical.bitrateKbps, decodedSnapshot.technical.bitrateKbps)
        assertEquals(technical.sampleRateHz, decodedSnapshot.technical.sampleRateHz)
        assertEquals(technical.channels, decodedSnapshot.technical.channels)
        assertEquals(technical.durationMs, decodedSnapshot.technical.durationMs)
        assertEquals(technical.sizeBytes, decodedSnapshot.technical.sizeBytes)
        assertEquals(technical.codec, decodedSnapshot.technical.codec)
    }

    @Test
    fun `encode-decode round trip with empty snapshot`() {
        val snapshot = AudioTagSnapshot(
            tags = TrackTags(),
            cover = null,
            embeddedLyrics = null,
            technical = emptyTechnicalInfo()
        )

        val encoded = codec.encode(snapshot)
        val decoded = codec.decode(encoded.getOrThrow())

        assertTrue(encoded.isSuccess)
        assertTrue(decoded.isSuccess)
        val decodedSnapshot = decoded.getOrThrow()
        assertTrue(decodedSnapshot.tags.isCompletelyEmpty)
        assertNull(decodedSnapshot.cover)
        assertNull(decodedSnapshot.embeddedLyrics)
        assertEquals(AudioFormat.UNKNOWN, decodedSnapshot.technical.format)
        assertEquals(0L, decodedSnapshot.technical.durationMs)
        assertEquals(0L, decodedSnapshot.technical.sizeBytes)
    }

    @Test
    fun `artifact store deduplicates identical cover bytes`() {
        val coverBytes = "duplicate cover data".toByteArray()
        val hash1 = artifactStore.store(coverBytes)
        val hash2 = artifactStore.store(coverBytes)

        assertEquals(hash1, hash2, "Identical bytes must produce identical hash")
    }

    @Test
    fun `artifact store deleteUnreferenced removes unused artifacts`() {
        val coverBytes1 = "referenced cover".toByteArray()
        val coverBytes2 = "unreferenced cover".toByteArray()
        val hash1 = artifactStore.store(coverBytes1)
        val hash2 = artifactStore.store(coverBytes2)

        artifactStore.deleteUnreferenced(setOf(hash1))

        assertNotNull(artifactStore.retrieve(hash1))
        assertNull(artifactStore.retrieve(hash2))
    }

    @Test
    fun `v3 round trip preserves sidecar snapshot`() {
        val sidecar = SidecarSnapshot(
            text = "[00:01.00]Hola\n[00:05.00]Mundo",
            format = LyricsFormat.LRC,
            target = LyricsTarget.SIDECAR_LRC,
            uri = "content://music/song.lrc",
            displayName = "song.lrc",
            relativePath = "Music/Album",
            title = "Canción",
            artist = "Artista",
            album = "Álbum"
        )
        val snapshot = AudioTagSnapshot(
            tags = TrackTags(title = "Canción"),
            cover = null,
            embeddedLyrics = null,
            technical = emptyTechnicalInfo(),
            sidecar = sidecar
        )

        val decoded = codec.decode(codec.encode(snapshot).getOrThrow()).getOrThrow()

        assertEquals(sidecar, decoded.sidecar)
    }

    @Test
    fun `v2 snapshot without sidecar decodes with null sidecar`() {
        val v2 = """{"version":2,"tags":{"title":"Viejo"}}"""

        val decoded = codec.decode(v2).getOrThrow()

        assertEquals("Viejo", decoded.tags.title)
        assertNull(decoded.sidecar)
    }

    @Test
    fun `sidecarChanged detects added removed and modified sidecars`() {
        val withoutSidecar = AudioTagSnapshot(
            tags = TrackTags(title = "T"),
            cover = null,
            embeddedLyrics = null,
            technical = emptyTechnicalInfo()
        )
        val withSidecar = withoutSidecar.copy(
            sidecar = SidecarSnapshot(
                text = "letra",
                format = LyricsFormat.TXT,
                target = LyricsTarget.SIDECAR_TXT
            )
        )
        val changedSidecar = withSidecar.copy(
            sidecar = withSidecar.sidecar?.copy(text = "otra letra")
        )

        val plain = codec.encode(withoutSidecar).getOrThrow()
        val added = codec.encode(withSidecar).getOrThrow()
        val modified = codec.encode(changedSidecar).getOrThrow()

        assertTrue(codec.sidecarChanged(plain, added))
        assertTrue(codec.sidecarChanged(added, plain))
        assertTrue(codec.sidecarChanged(added, modified))
    }

    @Test
    fun `sidecarChanged is false when sidecar content is identical`() {
        val sidecar = SidecarSnapshot(
            text = "letra",
            format = LyricsFormat.TXT,
            target = LyricsTarget.SIDECAR_TXT
        )
        val first = codec.encode(
            AudioTagSnapshot(TrackTags(), null, null, emptyTechnicalInfo(), sidecar)
        ).getOrThrow()
        val second = codec.encode(
            AudioTagSnapshot(TrackTags(), null, null, emptyTechnicalInfo(), sidecar)
        ).getOrThrow()

        assertTrue(!codec.sidecarChanged(first, second))
    }

    private fun emptyTechnicalInfo(): AudioTechnicalInfo = AudioTechnicalInfo(
        format = AudioFormat.UNKNOWN,
        bitrateKbps = null,
        sampleRateHz = null,
        channels = null,
        durationMs = 0L,
        sizeBytes = 0L,
        codec = null
    )
}