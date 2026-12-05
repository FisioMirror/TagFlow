package com.tagflow.domain.lyrics

import com.tagflow.domain.model.LyricsFormat
import com.tagflow.domain.model.LyricsSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcCodecTest {

    @Test
    fun parsesMetadataTimestampsAndOffset() {
        val raw = """
            [ti:Canción de prueba]
            [ar:Artista]
            [offset:+500]
            [00:12.50]Primera línea
            [00:15.00]Segunda línea
        """.trimIndent()

        val lyrics = LrcCodec.parse(raw)

        assertEquals("Canción de prueba", lyrics.metadata["ti"])
        assertEquals("Artista", lyrics.metadata["ar"])
        assertEquals(LyricsFormat.LRC, lyrics.format)
        assertTrue(lyrics.isSynced)
        assertEquals(13_000L, lyrics.lines[0].timeMs)
        assertEquals("Primera línea", lyrics.lines[0].text)
        assertEquals(15_500L, lyrics.lines[1].timeMs)
    }

    @Test
    fun expandsMultipleTimestampsOnOneLine() {
        val lyrics = LrcCodec.parse("[00:01.00][00:10.00]Estribillo")

        assertEquals(2, lyrics.lines.size)
        assertEquals(1_000L, lyrics.lines[0].timeMs)
        assertEquals(10_000L, lyrics.lines[1].timeMs)
        assertEquals("Estribillo", lyrics.lines[1].text)
    }

    @Test
    fun stripsEnhancedWordTimestamps() {
        val lyrics = LrcCodec.parse("[00:01.00]<00:01.00>Hola <00:01.50>mundo")

        assertEquals("Hola mundo", lyrics.lines.single().text)
    }

    @Test
    fun keepsPlainLyricsWithoutTimestamps() {
        val lyrics = LrcCodec.parse("Primera línea\nSegunda línea", LyricsSource.EMBEDDED)

        assertEquals(LyricsFormat.TXT, lyrics.format)
        assertFalse(lyrics.isSynced)
        assertEquals("Primera línea\nSegunda línea", lyrics.plainText)
    }

    @Test
    fun serializesTimedLyricsAsLrc() {
        val parsed = LrcCodec.parse("[00:05.25]Hola\n[00:08.00]Mundo")
        val encoded = LrcCodec.toLrc(parsed, title = "Demo", artist = "TagFlow")
        val reparsed = LrcCodec.parse(encoded)

        assertEquals(5_250L, reparsed.lines[0].timeMs)
        assertEquals(8_000L, reparsed.lines[1].timeMs)
        assertEquals("Hola", reparsed.lines[0].text)
        assertTrue(encoded.contains("[ti:Demo]"))
        assertTrue(encoded.contains("[ar:TagFlow]"))
    }

    @Test
    fun fallsBackToPlainTextWhenThereAreNoTimestamps() {
        val parsed = LrcCodec.parse("Solo texto\nsin tiempos")
        val encoded = LrcCodec.toLrc(parsed)

        assertEquals("Solo texto\nsin tiempos", encoded)
    }
}
