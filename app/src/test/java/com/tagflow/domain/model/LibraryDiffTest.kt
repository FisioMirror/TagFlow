package com.tagflow.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryDiffTest {

    private fun track(
        id: Long,
        dateModified: Long = 100L,
        sizeBytes: Long = 1_000L
    ) = Track(
        uri = "content://media/audio/$id",
        mediaStoreId = id,
        displayName = "track-$id.mp3",
        title = "Track $id",
        artist = "Artist",
        albumArtist = null,
        album = "Album",
        year = 2024,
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

    @Test
    fun classifiesNewTracks() {
        val diff = LibraryDiff.compute(
            mediaStoreTracks = listOf(track(1)),
            cachedTracks = emptyList()
        )

        assertEquals(listOf(1L), diff.newTracks.map { it.mediaStoreId })
        assertTrue(diff.changedTracks.isEmpty())
        assertTrue(diff.deletedIds.isEmpty())
        assertTrue(diff.unchangedTracks.isEmpty())
        assertTrue(diff.hasChanges)
    }

    @Test
    fun classifiesChangedTracksByDateModified() {
        val diff = LibraryDiff.compute(
            mediaStoreTracks = listOf(track(1, dateModified = 200L)),
            cachedTracks = listOf(track(1, dateModified = 100L))
        )

        assertEquals(listOf(1L), diff.changedTracks.map { it.mediaStoreId })
        assertTrue(diff.newTracks.isEmpty())
        assertTrue(diff.deletedIds.isEmpty())
        assertTrue(diff.unchangedTracks.isEmpty())
    }

    @Test
    fun classifiesChangedTracksBySizeBytes() {
        val diff = LibraryDiff.compute(
            mediaStoreTracks = listOf(track(1, sizeBytes = 2_000L)),
            cachedTracks = listOf(track(1, sizeBytes = 1_000L))
        )

        assertEquals(listOf(1L), diff.changedTracks.map { it.mediaStoreId })
        assertTrue(diff.unchangedTracks.isEmpty())
    }

    @Test
    fun classifiesDeletedTracks() {
        val diff = LibraryDiff.compute(
            mediaStoreTracks = emptyList(),
            cachedTracks = listOf(track(1), track(2))
        )

        assertEquals(listOf(1L, 2L), diff.deletedIds)
        assertTrue(diff.newTracks.isEmpty())
        assertTrue(diff.changedTracks.isEmpty())
        assertTrue(diff.unchangedTracks.isEmpty())
    }

    @Test
    fun classifiesUnchangedTracks() {
        val diff = LibraryDiff.compute(
            mediaStoreTracks = listOf(track(1)),
            cachedTracks = listOf(track(1))
        )

        assertEquals(listOf(1L), diff.unchangedTracks.map { it.mediaStoreId })
        assertTrue(diff.newTracks.isEmpty())
        assertTrue(diff.changedTracks.isEmpty())
        assertTrue(diff.deletedIds.isEmpty())
        assertTrue(!diff.hasChanges)
    }

    @Test
    fun mixesAllCategories() {
        val diff = LibraryDiff.compute(
            mediaStoreTracks = listOf(
                track(1),
                track(2, dateModified = 300L),
                track(3)
            ),
            cachedTracks = listOf(
                track(1),
                track(2, dateModified = 100L),
                track(4)
            )
        )

        assertEquals(listOf(3L), diff.newTracks.map { it.mediaStoreId })
        assertEquals(listOf(2L), diff.changedTracks.map { it.mediaStoreId })
        assertEquals(listOf(4L), diff.deletedIds)
        assertEquals(listOf(1L), diff.unchangedTracks.map { it.mediaStoreId })
    }
}
