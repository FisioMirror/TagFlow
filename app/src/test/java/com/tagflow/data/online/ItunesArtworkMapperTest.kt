package com.tagflow.data.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ItunesArtworkMapperTest {

    @Test
    fun upgradesLowResolutionArtworkUrl() {
        val upgraded = ItunesArtworkMapper.upgradeArtworkUrl(
            "https://is1-ssl.mzstatic.com/image/thumb/Music/abc/100x100bb.jpg"
        )

        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Music/abc/3000x3000bb.jpg",
            upgraded
        )
    }

    @Test
    fun leavesUrlsWithoutLowResolutionMarkerUnchanged() {
        val url = "https://example.com/cover.jpg"

        assertEquals(url, ItunesArtworkMapper.upgradeArtworkUrl(url))
    }

    @Test
    fun buildsSearchTermFromTitleAndArtist() {
        val track = onlineTestTrack(title = "Tema", artist = "Artista Real")

        assertEquals("tema Artista Real", ItunesArtworkMapper.searchTerm(track))
    }

    @Test
    fun buildsSearchUrlWithExpectedQueryParameters() {
        val track = onlineTestTrack(title = "Tema", artist = "Artista Real")

        val url = ItunesArtworkMapper.buildSearchUrl(track)

        assertEquals("itunes.apple.com", url.host)
        assertEquals("/search", url.encodedPath)
        assertEquals("tema Artista Real", url.queryParameter("term"))
        assertEquals("song", url.queryParameter("entity"))
        assertEquals("25", url.queryParameter("limit"))
        assertEquals("US", url.queryParameter("country"))
    }

    @Test
    fun acceptsImageContentTypesAndDropsCharset() {
        assertEquals("image/jpeg", ItunesArtworkMapper.validateMime("image/jpeg"))
        assertEquals(
            "image/png",
            ItunesArtworkMapper.validateMime("IMAGE/PNG; charset=utf-8")
        )
    }

    @Test
    fun rejectsNonImageContentTypes() {
        assertNull(ItunesArtworkMapper.validateMime(null))
        assertNull(ItunesArtworkMapper.validateMime("text/html"))
        assertNull(ItunesArtworkMapper.validateMime("image/"))
    }

    @Test
    fun enforcesFiveMegabyteLimit() {
        assertTrue(ItunesArtworkMapper.isWithinLimit(1L))
        assertTrue(ItunesArtworkMapper.isWithinLimit(5L * 1024L * 1024L))
        assertFalse(ItunesArtworkMapper.isWithinLimit(5L * 1024L * 1024L + 1L))
        assertFalse(ItunesArtworkMapper.isWithinLimit(0L))
    }
}
