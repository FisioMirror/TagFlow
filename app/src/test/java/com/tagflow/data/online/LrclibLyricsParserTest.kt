package com.tagflow.data.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrclibLyricsParserTest {

    @Test
    fun prefersSyncedLyricsWhenAvailable() {
        val payload = LrclibLyricsParser.pick(
            listOf(
                LrclibLyricsCandidate(
                    syncedLyrics = "[00:01.00]Hola",
                    plainLyrics = "Hola"
                )
            )
        )

        assertEquals("[00:01.00]Hola", payload?.raw)
        assertTrue(payload?.synced == true)
        assertEquals("[00:01.00]Hola", payload?.syncedLyrics)
        assertEquals("Hola", payload?.plainLyrics)
    }

    @Test
    fun fallsBackToPlainLyricsWhenSyncedIsMissing() {
        val payload = LrclibLyricsParser.pick(
            listOf(
                LrclibLyricsCandidate(syncedLyrics = null, plainLyrics = "Solo letra")
            )
        )

        assertEquals("Solo letra", payload?.raw)
        assertTrue(payload?.synced == false)
        assertNull(payload?.syncedLyrics)
        assertEquals("Solo letra", payload?.plainLyrics)
    }

    @Test
    fun skipsCandidatesWithoutLyricsAndPicksFirstUsable() {
        val payload = LrclibLyricsParser.pick(
            listOf(
                LrclibLyricsCandidate(syncedLyrics = "   ", plainLyrics = null),
                LrclibLyricsCandidate(syncedLyrics = null, plainLyrics = "Letra válida")
            )
        )

        assertEquals("Letra válida", payload?.raw)
        assertTrue(payload?.synced == false)
    }

    @Test
    fun returnsNullWhenThereAreNoUsableCandidates() {
        assertNull(LrclibLyricsParser.pick(emptyList()))
        assertNull(
            LrclibLyricsParser.pick(
                listOf(LrclibLyricsCandidate(syncedLyrics = null, plainLyrics = "  "))
            )
        )
    }

    @Test
    fun trimsRawLyrics() {
        val payload = LrclibLyricsParser.pick(
            listOf(
                LrclibLyricsCandidate(
                    syncedLyrics = "  [00:01.00]Hola  ",
                    plainLyrics = null
                )
            )
        )

        assertEquals("[00:01.00]Hola", payload?.raw)
        assertTrue(payload?.synced == true)
    }

    @Test
    fun doesNotExposeBlankPlainLyricsForSyncedCandidate() {
        val payload = LrclibLyricsParser.pick(
            listOf(
                LrclibLyricsCandidate(syncedLyrics = "[00:01.00]Hola", plainLyrics = "   ")
            )
        )

        assertNull(payload?.plainLyrics)
        assertFalse(payload?.plainLyrics?.isNotBlank() == true)
    }
}
