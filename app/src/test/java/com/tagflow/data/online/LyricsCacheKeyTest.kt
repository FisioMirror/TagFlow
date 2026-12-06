package com.tagflow.data.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LyricsCacheKeyTest {

    @Test
    fun normalizesTitleArtistAndAlbumToLowercase() {
        val key = LyricsCacheKey.build(
            title = "  Canción   de Prueba ",
            artist = "ARTISTA",
            album = "Álbum",
            durationSeconds = 215L
        )

        assertEquals("canción de prueba|artista|álbum|215", key)
    }

    @Test
    fun usesEmptyAlbumWhenMissing() {
        val key = LyricsCacheKey.build(
            title = "Tema",
            artist = "Artista",
            album = null,
            durationSeconds = 180L
        )

        assertEquals("tema|artista||180", key)
    }

    @Test
    fun producesSameKeyRegardlessOfCasing() {
        val first = LyricsCacheKey.build("Tema", "Artista", "Álbum", 200L)
        val second = LyricsCacheKey.build("tema", "ARTISTA", "álbum", 200L)

        assertEquals(first, second)
    }

    @Test
    fun durationIsPartOfTheKey() {
        val first = LyricsCacheKey.build("Tema", "Artista", "Álbum", 200L)
        val second = LyricsCacheKey.build("Tema", "Artista", "Álbum", 201L)

        assertNotEquals(first, second)
    }

    @Test
    fun derivesKeyFromTrackUsingDurationInSeconds() {
        val track = onlineTestTrack(
            title = "Tema",
            artist = "Artista",
            album = "Álbum",
            durationMs = 215_999L
        )

        assertEquals("tema|artista|álbum|215", LyricsCacheKey.of(track))
    }

    @Test
    fun cacheTtlIsThirtyDays() {
        assertEquals(30L * 24L * 60L * 60L * 1000L, LyricsCacheKey.TTL_MS)
    }
}
