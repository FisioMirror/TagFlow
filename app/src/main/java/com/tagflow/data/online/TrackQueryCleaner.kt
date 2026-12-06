package com.tagflow.data.online

import com.tagflow.domain.model.Track

object TrackQueryCleaner {

    private val trackPrefixRegex = Regex("""^(\d{1,2}[-.\s]|track\s*\d{1,2}[-.\s])""", RegexOption.IGNORE_CASE)
    private val suffixRegex = Regex("""\s*[\(\[]\s*(official|lyric|video|remaster|remastered|feat|ft|prod)\s*[\)\]]""", RegexOption.IGNORE_CASE)
    private val extensionRegex = Regex("""\.(mp3|m4a|ogg|wav|flac)$""", RegexOption.IGNORE_CASE)
    private val dashRegex = Regex("""\s*-\s*""")

    fun cleanTitle(track: Track): String? {
        val raw = track.title?.takeIf { it.isNotBlank() } ?: track.displayName
        return cleanQuery(raw)
    }

    fun cleanArtist(track: Track): String? {
        return track.artist?.takeIf { it.isNotBlank() && it != "Artista desconocido" }
    }

    fun cleanAlbum(track: Track): String? {
        return track.album?.takeIf { it.isNotBlank() }
    }

    fun searchTerm(track: Track): String {
        val title = cleanTitle(track) ?: track.displayName
        val artist = cleanArtist(track)
        return if (artist != null && artist.isNotBlank()) "$title $artist" else title
    }

    private fun cleanQuery(raw: String): String {
        var result = raw
        result = extensionRegex.replace(result, "")
        result = suffixRegex.replace(result, "")
        result = trackPrefixRegex.replace(result, "")
        result = result.replace("""[\(\[]\s*\)\s*[\)\]]""", "").trim()
        result = result.replace("""\s+""", " ").trim()
        return result.takeIf { it.isNotBlank() } ?: raw
    }
}
