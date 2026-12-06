package com.tagflow.data.online

import com.tagflow.domain.model.Track
import java.util.Locale
import kotlin.math.abs
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal object ItunesArtworkMapper {
    const val MAX_BYTES: Long = 5L * 1024L * 1024L
    private const val SEARCH_URL = "https://itunes.apple.com/search"
    private const val LOW_RES_MARKER = "100x100bb"
    private const val HIGH_RES_MARKER = "3000x3000bb"
    private const val MID_RES_MARKER = "600x600bb"

    fun searchTerm(track: Track): String = TrackQueryCleaner.searchTerm(track)

    fun buildSearchUrl(track: Track): HttpUrl = SEARCH_URL.toHttpUrl().newBuilder()
        .addQueryParameter("term", searchTerm(track))
        .addQueryParameter("entity", "song")
        .addQueryParameter("limit", "25")
        .addQueryParameter("country", "US")
        .build()

    fun upgradeArtworkUrl(url: String): String {
        var upgraded = url.replace(LOW_RES_MARKER, HIGH_RES_MARKER)
        if (upgraded == url) {
            upgraded = url.replace("100x100", HIGH_RES_MARKER)
        }
        return upgraded
    }

    fun fallbackArtworkUrl(url: String): String {
        return url.replace(HIGH_RES_MARKER, MID_RES_MARKER)
            .replace("3000x3000bb", MID_RES_MARKER)
    }

    fun extractCandidates(json: String): List<ItunesCandidate> {
        val root = try {
            JSONObject(json)
        } catch (error: JSONException) {
            throw ItunesParseException("iTunes devolvió una respuesta inválida.", error)
        }
        val results = root.optJSONArray("results") ?: return emptyList()
        val candidates = ArrayList<ItunesCandidate>(results.length())
        for (index in 0 until results.length()) {
            val item = results.optJSONObject(index) ?: continue
            val artworkUrl = item.optString("artworkUrl100").takeIf { it.isNotBlank() } ?: continue
            candidates += ItunesCandidate(
                trackName = item.optString("trackName").takeIf { it.isNotBlank() },
                artistName = item.optString("artistName").takeIf { it.isNotBlank() },
                collectionName = item.optString("collectionName").takeIf { it.isNotBlank() },
                artworkUrl100 = artworkUrl,
                trackNumber = item.optInt("trackNumber", 0).takeIf { it > 0 },
                releaseDate = item.optString("releaseDate").takeIf { it.isNotBlank() },
                primaryGenreName = item.optString("primaryGenreName").takeIf { it.isNotBlank() },
                discNumber = item.optInt("discNumber", 0).takeIf { it > 0 },
                trackCount = item.optInt("trackCount", 0).takeIf { it > 0 },
                discCount = item.optInt("discCount", 0).takeIf { it > 0 },
                trackTimeMillis = item.optLong("trackTimeMillis", 0L).takeIf { it > 0 }
            )
        }
        return candidates
    }

    fun pickBestCandidate(candidates: List<ItunesCandidate>, track: Track): ItunesCandidate? {
        if (candidates.isEmpty()) return null

        val title = TrackQueryCleaner.cleanTitle(track) ?: return candidates.firstOrNull()
        val artist = TrackQueryCleaner.cleanArtist(track)
        val album = TrackQueryCleaner.cleanAlbum(track)

        return candidates.maxByOrNull { candidate ->
            score(candidate, title, artist, album, track.durationMs)
        }
    }

    fun rankCandidates(candidates: List<ItunesCandidate>, trackDurationMs: Long): List<ItunesCandidate> {
        return candidates
            .map { it to score(it, "", "", null, trackDurationMs) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    private fun score(
        candidate: ItunesCandidate,
        title: String,
        artist: String?,
        album: String?,
        trackDurationMs: Long
    ): Int {
        var score = 0

        val candidateTitle = candidate.trackName.orEmpty().lowercase(Locale.ROOT)
        val candidateArtist = candidate.artistName.orEmpty().lowercase(Locale.ROOT)
        val candidateAlbum = candidate.collectionName.orEmpty().lowercase(Locale.ROOT)

        val searchTitle = title.lowercase(Locale.ROOT)

        if (candidateTitle == searchTitle) score += 40
        else if (candidateTitle.contains(searchTitle) || searchTitle.contains(candidateTitle)) score += 20

        if (artist != null) {
            val searchArtist = artist.lowercase(Locale.ROOT)
            if (candidateArtist == searchArtist) score += 30
            else if (candidateArtist.contains(searchArtist) || searchArtist.contains(candidateArtist)) score += 15
        }

        if (album != null) {
            val searchAlbum = album.lowercase(Locale.ROOT)
            if (candidateAlbum == searchAlbum) score += 20
            else if (candidateAlbum.contains(searchAlbum) || searchAlbum.contains(candidateAlbum)) score += 10
        }

        // La duración es la señal más fiable para distinguir versiones (Live, Acústico, Remix, radio edit).
        val candidateDuration = candidate.trackTimeMillis ?: 0L
        val diff = abs(candidateDuration - trackDurationMs)
        score += when {
            diff <= 2000 -> 30
            diff <= 5000 -> 15
            else -> 0
        }

        return score
    }

    fun extractArtworkUrl(json: String): String? {
        val candidates = extractCandidates(json)
        return candidates.firstOrNull()?.artworkUrl100
    }

    fun validateMime(contentType: String?): String? {
        val mime = contentType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?: return null
        if (!mime.startsWith("image/")) return null
        val subtype = mime.removePrefix("image/")
        return mime.takeIf { subtype.isNotBlank() }
    }

    fun isWithinLimit(size: Long): Boolean = size in 1L..MAX_BYTES
}

internal class ItunesParseException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

data class ItunesCandidate(
    val trackName: String?,
    val artistName: String?,
    val collectionName: String?,
    val artworkUrl100: String,
    val trackNumber: Int?,
    val releaseDate: String?,
    val primaryGenreName: String?,
    val discNumber: Int?,
    val trackCount: Int?,
    val discCount: Int?,
    val trackTimeMillis: Long?
)
