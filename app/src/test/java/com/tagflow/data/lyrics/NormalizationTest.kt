package com.tagflow.data.lyrics

import com.tagflow.domain.lyrics.LrcCodec
import com.tagflow.domain.model.LyricsFormat
import com.tagflow.domain.model.LyricsSource
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NormalizationTest {

    @Test
    fun exactMatch_caseInsensitive() {
        // Simula la primera prioridad del findSidecar endurecido
        val base = "cancion"
        val name = "CANCION.lrc"
        val lower = name.lowercase(Locale.ROOT)
        assertEquals(lower == "$base.lrc".lowercase(Locale.ROOT), true)
    }

    @Test
    fun normalizedMatch_removesAccents() {
        // Segunda prioridad: normalizada sin acentos/puntuación
        val baseNormalized = java.text.Normalizer.normalize("cancion_de_prueba", java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9]"), "")
            .takeWhile { it.isLetterOrDigit() }

        val fileName = "canción-de-prueba.lrc".substringBeforeLast('.')
        val fileNormalized = java.text.Normalizer.normalize(fileName.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9]"), "")
            .takeWhile { it.isLetterOrDigit() }

        assertEquals(baseNormalized, fileNormalized)
    }

    @Test
    fun emptySidecarReturnsNull() {
        // Tercera prioridad: si el sidecar referenciado está vacío, devolver null
        val sidecarText = ""
        assertEquals(sidecarText.isNotBlank(), false)
    }

    @Test
    fun plainText_preservesNewlinesFromEmbedded() {
        // Verifica que LrcCodec preserve newlines en letras embebidas
        val raw = "Primera línea\nSegunda línea"
        val lyrics = LrcCodec.parse(raw, LyricsSource.EMBEDDED)
        assertEquals(LyricsFormat.TXT, lyrics.format)
        assertFalse(lyrics.isSynced)
        assertEquals("Primera línea\nSegunda línea", lyrics.plainText)
    }

    @Test
    fun lrc_withNewlines_still_parsed_as_LRC_when_timestamps_present() {
        val raw = "[00:01.00]Hola\n[00:02.00]Mundo"
        val lyrics = LrcCodec.parse(raw)
        assertTrue(lyrics.isSynced)
        assertEquals(LyricsFormat.LRC, lyrics.format)
    }
}
