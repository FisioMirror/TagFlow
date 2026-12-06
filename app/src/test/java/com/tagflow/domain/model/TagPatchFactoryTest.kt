package com.tagflow.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TagPatchFactoryTest {

    @Test
    fun returnsEmptyPatchWhenSnapshotsMatch() {
        val before = snapshot(tags = TrackTags(title = "Tema", artist = "Artista"))
        val after = before.copy(technical = before.technical.copy(bitrateKbps = 128))

        assertTrue(TagPatchFactory.restore(before, after).isEmpty)
    }

    @Test
    fun restoresOnlyChangedTextFields() {
        val before = snapshot(
            tags = TrackTags(title = "Original", artist = "Artista", album = "Álbum")
        )
        val after = snapshot(
            tags = TrackTags(title = "Editado", artist = "Artista", album = "Álbum")
        )

        val patch = TagPatchFactory.restore(before, after)

        assertEquals("Original", patch.setFields[TagField.TITLE])
        assertFalse(patch.setFields.containsKey(TagField.ARTIST))
        assertFalse(patch.clearFields.contains(TagField.ALBUM))
    }

    @Test
    fun clearsTextFieldsThatWereEmptyBefore() {
        val before = snapshot(tags = TrackTags(artist = "Artista"))
        val after = snapshot(tags = TrackTags(title = "Nuevo", artist = "Artista"))

        val patch = TagPatchFactory.restore(before, after)

        assertTrue(patch.clearFields.contains(TagField.TITLE))
        assertFalse(patch.setFields.containsKey(TagField.TITLE))
    }

    @Test
    fun restoresNumericFieldsAsStrings() {
        val before = snapshot(
            tags = TrackTags(year = 1999, trackNumber = 3, discNumber = 1)
        )
        val after = snapshot(
            tags = TrackTags(year = 2024, trackNumber = 9, discNumber = 1)
        )

        val patch = TagPatchFactory.restore(before, after)

        assertEquals("1999", patch.setFields[TagField.YEAR])
        assertEquals("3", patch.setFields[TagField.TRACK_NUMBER])
        assertFalse(patch.setFields.containsKey(TagField.DISC_NUMBER))
    }

    @Test
    fun restoresArtworkReplacingOrRemovingIt() {
        val original = CoverArt(byteArrayOf(1, 2, 3), "image/jpeg")
        val replacement = CoverArt(byteArrayOf(4, 5, 6), "image/png")

        val replaced = TagPatchFactory.restore(
            before = snapshot(cover = original),
            after = snapshot(cover = replacement)
        )
        assertEquals(CoverMutation.Replace(original), replaced.cover)

        val removed = TagPatchFactory.restore(
            before = snapshot(cover = null),
            after = snapshot(cover = replacement)
        )
        assertEquals(CoverMutation.Remove, removed.cover)
    }

    @Test
    fun restoresEmbeddedLyrics() {
        val replaced = TagPatchFactory.restore(
            before = snapshot(lyrics = "[00:01.00]Original"),
            after = snapshot(lyrics = null)
        )
        assertEquals(LyricsMutation.Replace("[00:01.00]Original"), replaced.lyrics)

        val removed = TagPatchFactory.restore(
            before = snapshot(lyrics = null),
            after = snapshot(lyrics = "Letra nueva")
        )
        assertEquals(LyricsMutation.Remove, removed.lyrics)
    }

    @Test
    fun combinesTagArtworkAndLyricsRestoration() {
        val originalCover = CoverArt(byteArrayOf(7), "image/jpeg")
        val before = snapshot(
            tags = TrackTags(title = "Antes", album = "Disco"),
            cover = originalCover,
            lyrics = "Letra original"
        )
        val after = snapshot(
            tags = TrackTags(title = "Después", album = "Disco"),
            cover = null,
            lyrics = null
        )

        val patch = TagPatchFactory.restore(before, after)

        assertEquals("Antes", patch.setFields[TagField.TITLE])
        assertEquals(CoverMutation.Replace(originalCover), patch.cover)
        assertEquals(LyricsMutation.Replace("Letra original"), patch.lyrics)
        assertFalse(patch.isEmpty)
        assertFalse(patch.clearFields.contains(TagField.ALBUM))
    }

    @Test
    fun ignoresTechnicalOnlyDifferences() {
        val before = snapshot(tags = TrackTags(title = "Tema"))
        val after = before.copy(
            technical = before.technical.copy(format = AudioFormat.FLAC, durationMs = 1L)
        )

        assertTrue(TagPatchFactory.restore(before, after).isEmpty)
    }

    @Test
    fun restoresCoverWhenReplacedWithDifferentImage() {
        val original = CoverArt(byteArrayOf(1, 2, 3), "image/jpeg")
        val replacement = CoverArt(byteArrayOf(4, 5, 6), "image/png")

        val patch = TagPatchFactory.restore(
            before = snapshot(cover = original),
            after = snapshot(cover = replacement)
        )

        assertEquals(CoverMutation.Replace(original), patch.cover)
    }

    @Test
    fun restoresCoverThatWasRemoved() {
        val original = CoverArt(byteArrayOf(1, 2, 3), "image/jpeg")

        val patch = TagPatchFactory.restore(
            before = snapshot(cover = original),
            after = snapshot(cover = null)
        )

        assertEquals(CoverMutation.Replace(original), patch.cover)
    }

    @Test
    fun restoresCoverWhenAddedWhereNoneExisted() {
        val replacement = CoverArt(byteArrayOf(4, 5, 6), "image/png")

        val patch = TagPatchFactory.restore(
            before = snapshot(cover = null),
            after = snapshot(cover = replacement)
        )

        assertEquals(CoverMutation.Remove, patch.cover)
    }

    @Test
    fun noCoverMutationWhenSameImage() {
        val original = CoverArt(byteArrayOf(1, 2, 3), "image/jpeg")

        val patch = TagPatchFactory.restore(
            before = snapshot(cover = original),
            after = snapshot(cover = original)
        )

        assertNull(patch.cover)
    }

    @Test
    fun noCoverMutationWhenBothNull() {
        val patch = TagPatchFactory.restore(
            before = snapshot(cover = null),
            after = snapshot(cover = null)
        )

        assertNull(patch.cover)
    }

    @Test
    fun restoresEmbeddedLyricsWhenReplaced() {
        val patch = TagPatchFactory.restore(
            before = snapshot(lyrics = "[00:01.00]Original"),
            after = snapshot(lyrics = "Nueva letra")
        )

        assertEquals(LyricsMutation.Replace("[00:01.00]Original"), patch.lyrics)
    }

    @Test
    fun restoresEmbeddedLyricsThatWereRemoved() {
        val patch = TagPatchFactory.restore(
            before = snapshot(lyrics = "Letra original"),
            after = snapshot(lyrics = null)
        )

        assertEquals(LyricsMutation.Replace("Letra original"), patch.lyrics)
    }

    @Test
    fun restoresEmbeddedLyricsWhenAddedWhereNoneExisted() {
        val patch = TagPatchFactory.restore(
            before = snapshot(lyrics = null),
            after = snapshot(lyrics = "Letra nueva")
        )

        assertEquals(LyricsMutation.Remove, patch.lyrics)
    }

    @Test
    fun noLyricsMutationWhenSameNormalizedText() {
        val patch = TagPatchFactory.restore(
            before = snapshot(lyrics = "  Letra con espacios  "),
            after = snapshot(lyrics = "Letra con espacios")
        )

        assertNull(patch.lyrics)
    }

    @Test
    fun noLyricsMutationWhenBothNull() {
        val patch = TagPatchFactory.restore(
            before = snapshot(lyrics = null),
            after = snapshot(lyrics = null)
        )

        assertNull(patch.lyrics)
    }

    @Test
    fun restoresAllNumericFields() {
        val before = snapshot(
            tags = TrackTags(
                year = 1999,
                trackNumber = 3,
                trackTotal = 10,
                discNumber = 1,
                discTotal = 2
            )
        )
        val after = snapshot(
            tags = TrackTags(
                year = 2024,
                trackNumber = 9,
                trackTotal = 12,
                discNumber = 2,
                discTotal = 3
            )
        )

        val patch = TagPatchFactory.restore(before, after)

        assertEquals("1999", patch.setFields[TagField.YEAR])
        assertEquals("3", patch.setFields[TagField.TRACK_NUMBER])
        assertEquals("10", patch.setFields[TagField.TRACK_TOTAL])
        assertEquals("1", patch.setFields[TagField.DISC_NUMBER])
        assertEquals("2", patch.setFields[TagField.DISC_TOTAL])
    }

    @Test
    fun restoresNumericFieldsThatWereCleared() {
        val before = snapshot(tags = TrackTags(year = 2000, trackNumber = 5))
        val after = snapshot(tags = TrackTags(year = null, trackNumber = null))

        val patch = TagPatchFactory.restore(before, after)

        assertEquals("2000", patch.setFields[TagField.YEAR])
        assertEquals("5", patch.setFields[TagField.TRACK_NUMBER])
        assertFalse(patch.clearFields.contains(TagField.YEAR))
        assertFalse(patch.clearFields.contains(TagField.TRACK_NUMBER))
    }

    @Test
    fun restoresAllTextFields() {
        val before = snapshot(
            tags = TrackTags(
                title = "Título",
                artist = "Artista",
                albumArtist = "Album Artist",
                album = "Álbum",
                genre = "Género",
                comment = "Comentario"
            )
        )
        val after = snapshot(
            tags = TrackTags(
                title = "Nuevo Título",
                artist = "Nuevo Artista",
                albumArtist = "Nuevo Album Artist",
                album = "Nuevo Álbum",
                genre = "Nuevo Género",
                comment = "Nuevo Comentario"
            )
        )

        val patch = TagPatchFactory.restore(before, after)

        assertEquals("Título", patch.setFields[TagField.TITLE])
        assertEquals("Artista", patch.setFields[TagField.ARTIST])
        assertEquals("Album Artist", patch.setFields[TagField.ALBUM_ARTIST])
        assertEquals("Álbum", patch.setFields[TagField.ALBUM])
        assertEquals("Género", patch.setFields[TagField.GENRE])
        assertEquals("Comentario", patch.setFields[TagField.COMMENT])
    }

    @Test
    fun restoresTextFieldValuesThatWereCleared() {
        val before = snapshot(tags = TrackTags(title = "Original", artist = "Artista"))
        val after = snapshot(tags = TrackTags(title = "", artist = "   "))

        val patch = TagPatchFactory.restore(before, after)

        assertEquals("Original", patch.setFields[TagField.TITLE])
        assertEquals("Artista", patch.setFields[TagField.ARTIST])
        assertFalse(patch.clearFields.contains(TagField.TITLE))
        assertFalse(patch.clearFields.contains(TagField.ARTIST))
    }

    @Test
    fun textFieldWhitespaceNormalization() {
        val before = snapshot(tags = TrackTags(title = "  Título con espacios  "))
        val after = snapshot(tags = TrackTags(title = "Título con espacios"))

        val patch = TagPatchFactory.restore(before, after)

        assertNull(patch.setFields[TagField.TITLE])
        assertFalse(patch.clearFields.contains(TagField.TITLE))
    }

    @Test
    fun emptyPatchWhenOnlyCoverSameAndLyricsSame() {
        val cover = CoverArt(byteArrayOf(1, 2, 3), "image/jpeg")
        val before = snapshot(cover = cover, lyrics = "Letra")
        val after = snapshot(cover = cover, lyrics = "Letra")

        val patch = TagPatchFactory.restore(before, after)

        assertTrue(patch.isEmpty)
    }

    @Test
    fun emptyPatchWhenOnlyTechnicalDiffers() {
        val before = snapshot(tags = TrackTags(title = "Tema"))
        val after = before.copy(
            technical = before.technical.copy(bitrateKbps = 192, codec = "AAC")
        )

        assertTrue(TagPatchFactory.restore(before, after).isEmpty)
    }

    @Test
    fun combinedPatchWithAllChangeTypes() {
        val originalCover = CoverArt(byteArrayOf(7), "image/jpeg")
        val before = snapshot(
            tags = TrackTags(
                title = "Antes",
                artist = null,
                year = 2000,
                trackNumber = 1,
                trackTotal = 10,
                genre = "Rock",
                comment = "Original"
            ),
            cover = originalCover,
            lyrics = "Letra original"
        )
        val after = snapshot(
            tags = TrackTags(
                title = "Después",
                artist = "Artista",
                year = 2024,
                trackNumber = 5,
                trackTotal = 12,
                genre = "Pop",
                comment = "Editado"
            ),
            cover = null,
            lyrics = null
        )

        val patch = TagPatchFactory.restore(before, after)

        assertEquals("Antes", patch.setFields[TagField.TITLE])
        assertEquals("2000", patch.setFields[TagField.YEAR])
        assertEquals("1", patch.setFields[TagField.TRACK_NUMBER])
        assertEquals("10", patch.setFields[TagField.TRACK_TOTAL])
        assertEquals("Rock", patch.setFields[TagField.GENRE])
        assertEquals("Original", patch.setFields[TagField.COMMENT])
        assertTrue(patch.clearFields.contains(TagField.ARTIST))
        assertEquals(CoverMutation.Replace(originalCover), patch.cover)
        assertEquals(LyricsMutation.Replace("Letra original"), patch.lyrics)
        assertFalse(patch.isEmpty)
    }

    private fun snapshot(
        tags: TrackTags = TrackTags(),
        cover: CoverArt? = null,
        lyrics: String? = null
    ): AudioTagSnapshot = AudioTagSnapshot(
        tags = tags,
        cover = cover,
        embeddedLyrics = lyrics,
        technical = AudioTechnicalInfo(
            format = AudioFormat.MP3,
            bitrateKbps = 320,
            sampleRateHz = 44_100,
            channels = 2,
            durationMs = 180_000L,
            sizeBytes = 5_000_000L,
            codec = "MPEG-1 Layer 3"
        )
    )
}
