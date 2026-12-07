package com.tagflow.data.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AiMetadataAssistantTest {

    private val assistant = AiMetadataAssistant(NvidiaAiClient(okhttp3.OkHttpClient()))

    @Test
    fun parseFullMetadata() {
        val m = assistant.parseMetadata(
            """{"title":"Tema","artist":"Artista","album":"Álbum","albumArtist":"AA","year":2022,"genre":"Rock"}"""
        )
        assertEquals("Tema", m.title)
        assertEquals("Artista", m.artist)
        assertEquals("Álbum", m.album)
        assertEquals("AA", m.albumArtist)
        assertEquals(2022, m.year)
        assertEquals("Rock", m.genre)
        assertEquals("NVIDIA AI", m.source)
    }

    @Test
    fun parseWithNullsAndExtraText() {
        val m = assistant.parseMetadata(
            """Resultado: {"title":null,"artist":"Solo artista","album":null,"genre":null} fin"""
        )
        assertNull(m.title)
        assertEquals("Solo artista", m.artist)
        assertNull(m.album)
        assertNull(m.genre)
        assertNull(m.year)
    }

    @Test
    fun parseInvalidJsonThrows() {
        try {
            assistant.parseMetadata("no es json")
            assertEquals(false, true)
        } catch (e: AiException) {
            // expected
        }
    }

    @Test
    fun parseEmptyValuesBecomeNull() {
        val m = assistant.parseMetadata("""{"title":"","artist":" ","album":""}""")
        assertNull(m.title)
        assertNull(m.artist)
        assertNull(m.album)
    }
}
