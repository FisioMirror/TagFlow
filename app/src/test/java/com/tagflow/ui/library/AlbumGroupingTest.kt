package com.tagflow.ui.library

import com.tagflow.domain.model.AudioFormat
import com.tagflow.domain.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumGroupingTest {

    @Test
    fun `accented and case variants share the same album group`() {
        val groups = groupAlbums(
            listOf(
                track(id = 1, album = "Álbum", artist = "Café"),
                track(id = 2, album = "album", artist = "CAFE")
            )
        )

        assertEquals(1, groups.size)
        assertEquals(2, groups.single().trackCount)
    }

    @Test
    fun `albumArtist wins over artist for grouping and display`() {
        val groups = groupAlbums(
            listOf(
                track(id = 1, artist = "Solista A", albumArtist = "Varios Artistas"),
                track(id = 2, artist = "Solista B", albumArtist = "varios artistas")
            )
        )

        assertEquals(1, groups.size)
        assertEquals("Varios Artistas", groups.single().artist)
    }

    @Test
    fun `different artists split the group when albumArtist is missing`() {
        val groups = groupAlbums(
            listOf(
                track(id = 1, artist = "Artista A"),
                track(id = 2, artist = "Artista B")
            )
        )

        assertEquals(2, groups.size)
    }

    @Test
    fun `blank album groups tracks by folder`() {
        val groups = groupAlbums(
            listOf(
                track(id = 1, album = "", relativePath = "Music/Disco/"),
                track(id = 2, album = "   ", relativePath = "Music/Disco/"),
                track(id = 3, album = null, relativePath = "Music/Otro/")
            )
        )

        assertEquals(2, groups.size)
        assertTrue(groups.all { it.key.startsWith("folder:") })
        val disco = groups.first { it.title == "Disco" }
        assertEquals(2, disco.trackCount)
    }

    @Test
    fun `album tracks are ordered by disc then track number`() {
        val album = groupAlbums(
            listOf(
                track(id = 1, discNumber = 2, trackNumber = 1, title = "Segundo disco"),
                track(id = 2, discNumber = 1, trackNumber = 2, title = "Pista 2"),
                track(id = 3, discNumber = 1, trackNumber = 1, title = "Pista 1")
            )
        ).single()

        assertEquals(
            listOf("Pista 1", "Pista 2", "Segundo disco"),
            album.tracks.map { it.title }
        )
        assertEquals(3L, album.representativeTrack.mediaStoreId)
    }

    @Test
    fun `album order is artist then year then title`() {
        val groups = groupAlbums(
            listOf(
                track(id = 1, artist = "Alfa", album = "B", year = 2001),
                track(id = 2, artist = "Alfa", album = "C", year = 1999),
                track(id = 3, artist = "Alfa", album = "A", year = 2001),
                track(id = 4, artist = "Alfa", album = "D", year = null),
                track(id = 5, artist = "Zeta", album = "Z", year = 1990)
            )
        )

        assertEquals(listOf("C", "A", "B", "D", "Z"), groups.map { it.title })
    }

    @Test
    fun `total duration and missing tags are aggregated per album`() {
        val groups = groupAlbums(
            listOf(
                track(
                    id = 1,
                    durationMs = 60_000L,
                    title = null,
                    artist = null,
                    album = null,
                    relativePath = "Music/Sin tags/"
                ),
                track(
                    id = 2,
                    durationMs = 90_000L,
                    title = null,
                    artist = null,
                    album = null,
                    relativePath = "Music/Sin tags/"
                ),
                track(id = 3, durationMs = 30_000L, title = "Con título")
            )
        )

        val folder = groups.first { it.key.startsWith("folder:") }
        assertEquals(150_000L, folder.totalDurationMs)
        assertEquals(2, folder.missingTagsCount)
    }

    private fun track(
        id: Long,
        title: String? = "Canción $id",
        artist: String? = "Artista",
        albumArtist: String? = null,
        album: String? = "Álbum",
        year: Int? = 2020,
        trackNumber: Int? = null,
        discNumber: Int? = null,
        durationMs: Long = 180_000L,
        relativePath: String = "Music/Álbum/",
        displayName: String = "track$id.mp3"
    ): Track = Track(
        uri = "content://media/external/audio/media/$id",
        mediaStoreId = id,
        displayName = displayName,
        title = title,
        artist = artist,
        albumArtist = albumArtist,
        album = album,
        year = year,
        genre = null,
        trackNumber = trackNumber,
        trackTotal = null,
        discNumber = discNumber,
        discTotal = null,
        durationMs = durationMs,
        sizeBytes = 1_000L,
        mimeType = "audio/mpeg",
        relativePath = relativePath,
        dateModified = 0L,
        format = AudioFormat.MP3
    )
}
