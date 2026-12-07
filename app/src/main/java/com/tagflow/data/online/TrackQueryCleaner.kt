package com.tagflow.data.online

import com.tagflow.domain.model.Track
import java.text.Normalizer
import java.util.Locale

object TrackQueryCleaner {

    private val trackPrefixRegex = Regex("""^(\d{1,2}[-.\s]|track\s*\d{1,2}[-.\s])""", RegexOption.IGNORE_CASE)
    private val suffixRegex = Regex("""\s*[\(\[]\s*(official|lyric|video|remaster|remastered|feat|ft|prod|featuring)\s*[\)\]]""", RegexOption.IGNORE_CASE)
    private val extensionRegex = Regex("""\.(mp3|m4a|ogg|wav|flac)$""", RegexOption.IGNORE_CASE)
    private val dashRegex = Regex("""\s*-\s*""")
    private val andRegex = Regex("""\s+and\s+""", RegexOption.IGNORE_CASE)
    private val ampersandRegex = Regex("""\s*&\s*""", RegexOption.IGNORE_CASE)
    private val featuredRegex = Regex("""\s*[\(\[]\s*(feat|ft|featuring)\s*[\)\]]\s*""", RegexOption.IGNORE_CASE)
    private val liveRegex = Regex("""\s*[\(\[]\s*live\s*[\)\]]\s*""", RegexOption.IGNORE_CASE)
    private val remixRegex = Regex("""\s*[\(\[]\s*remix\s*[\)\]]\s*""", RegexOption.IGNORE_CASE)
    private val coverRegex = Regex("""\s*[\(\[]\s*cover\s*[\)\]]\s*""", RegexOption.IGNORE_CASE)
    private val tributeRegex = Regex("""\s*[\(\[]\s*tribute\s*[\)\]]\s*""", RegexOption.IGNORE_CASE)
    private val deluxeRegex = Regex("""\s*[\(\[]\s*deluxe\s*[\)\]]\s*""", RegexOption.IGNORE_CASE)
    private val bonusRegex = Regex("""\s*[\(\[]\s*bonus\s*[\)\]]\s*""", RegexOption.IGNORE_CASE)
    private val acousticRegex = Regex("""\s*[\(\[]\s*acoustic\s*[\)\]]\s*""", RegexOption.IGNORE_CASE)
    private val karaokeRegex = Regex("""\s*[\(\[]\s*karaoke\s*[\)\]]\s*""", RegexOption.IGNORE_CASE)    private val instrumentalRegex = Regex("""\s*[\(\[]\s*instrumental\s*[\)\]]\s*""", RegexOption.IGNORE_CASE)
    private val radioEditRegex = Regex("""\s*[\(\[]\s*radio.?edit\s*[\)\]]\s*""", RegexOption.IGNORE_CASE)
    private val parenthesisContentRegex = Regex("""\s*[\(\[].*?[\)\]]\s*""", RegexOption.IGNORE_CASE)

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

    fun artistTokens(artist: String): List<String> {
        val normalized = normalizeAndRemoveTokens(artist)
        return normalized.split(" ").filter { it.isNotBlank() }
    }

    fun albumKey(track: Track): String {
        val album = cleanAlbum(track)?.takeIf { it.isNotBlank() } ?: return ""
        val artist = cleanArtist(track)?.takeIf { it.isNotBlank() } ?: ""
        return "$artist - $album".normalizeNormalize()
    }

    fun trackKey(track: Track): String {
        val title = cleanTitle(track)?.takeIf { it.isNotBlank() } ?: ""
        val artist = cleanArtist(track)?.takeIf { it.isNotBlank() } ?: ""
        return "$artist - $title".normalizeNormalize()
    }

    private fun String.normalizeNormalize(): String {
        val nfd = Normalizer.normalize(this, Normalizer.Form.NFD)
        return nfd.replace("\\p{Mn}", "").toLowerCase(Locale.ROOT)
    }

    private fun normalizeAndRemoveTokens(raw: String): String {
        var result = raw
        result = parenthesisContentRegex.replace(result, "")
        result = extensionRegex.replace(result, "")
        result = suffixRegex.replace(result, "")
        result = featuredRegex.replace(result, "")
        result = liveRegex.replace(result, "")
        result = remixRegex.replace(result, "")
        result = coverRegex.replace(result, "")
        result = tributeRegex.replace(result, "")
        result = deluxeRegex.replace(result, "")
        result = bonusRegex.replace(result, "")
        result = acousticRegex.replace(result, "")
        result = karaokeRegex.replace(result, "")
        result = instrumentalRegex.replace(result, "")
        result = radioEditRegex.replace(result, "")
        result = andRegex.replace(result, " and ")
        result = ampersandRegex.replace(result, " & ")
        result = result.replace("""\s+""", " ").trim()
        return result.takeIf { it.isNotBlank() } ?: raw
    }

    private fun cleanQuery(raw: String): String {
        var result = raw
        result = Normalizer.normalize(result, Normalizer.Form.NFD).replace("\\p{Mn}", "").toLowerCase(Locale.ROOT)
        result = extensionRegex.replace(result, "")
        result = suffixRegex.replace(result, "")
        result = trackPrefixRegex.replace(result, "")
        result = result.replace("""[\(\[]\s*\)\s*[\)\]]""", "").trim()
        result = result.replace("""\s+""", " ").trim()
        return result.takeIf { it.isNotBlank() } ?: raw
    }
}
