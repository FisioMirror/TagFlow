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
            val collectionId = item.optString("collectionId").takeIf { it.isNotBlank() }
            candidates += ItunesCandidate(
                trackName = item.optString("trackName").takeIf { it.isNotBlank() },
                artistName = item.optString("artistName").takeIf { it.isNotBlank() },
                collectionName = item.optString("collectionName").takeIf { it.isNotBlank() },
                collectionId = collectionId,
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
            .map { it to score(candidate = it, title = "", artist = null, album = null, trackDurationMs = trackDurationMs) }
            .filter { it.second >= 0 }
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

        val candidateTitle = candidate.trackName.orEmpty()
            .normalizeNFC()
            .lowercase(Locale.ROOT)
            .takeIf { it.isNotBlank() } ?: ""
        val candidateArtist = candidate.artistName
            ?.normalizeNFC()
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotBlank() } ?: ""
        val candidateAlbum = candidate.collectionName
            ?.normalizeNFC()
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotBlank() } ?: ""

        val searchTitle = title.normalizeNFC().lowercase(Locale.ROOT)
        val searchArtist = artist?.normalizeNFC()?.lowercase(Locale.ROOT)
        val searchAlbum = album?.normalizeNFC()?.lowercase(Locale.ROOT)

        // Título: exacto 40, overlap de tokens 20
        if (candidateTitle == searchTitle) {
            score += 40
        } else if (tokenOverlap(candidateTitle, searchTitle) > 0) {
            score += 20
        }

        // Artista: exacto 30, overlap de tokens 15; penalizar tribute/cover si el título local no lo pide
        if (!searchArtist.isNullOrBlank()) {
            if (candidateArtist == searchArtist) {
                score += 30
            } else if (tokenOverlap(candidateArtist, searchArtist ?: "") > 0) {
                score += 15
            }
            // Penalización si el artista del candidato parece tributo/cover y el título local no lo menciona
            if (candidateAlbum.isNotBlank()) {
                val albumLower = candidateAlbum.lowercase(Locale.ROOT)
                if (albumLower.contains("tribute") || albumLower.contains("cover") || albumLower.contains("karaoke")) {
                    val titleLower = searchTitle.lowercase(Locale.ROOT)
                    if (!titleLower.contains("tribute") && !titleLower.contains("cover") && !titleLower.contains("karaoke")) {
                        score -= 20
                    }
                }
            }
        }

        // Álbum: exacto 15, contains 8
        if (!searchAlbum.isNullOrBlank()) {
            if (candidateAlbum == searchAlbum) {
                score += 15
            } else if (candidateAlbum.contains(searchAlbum ?: "") || (searchAlbum ?: "").contains(candidateAlbum)) {
                score += 8
            }
        }

        // Duración: si es 0, no puntuar
        val candidateDuration = candidate.trackTimeMillis ?: 0L
        if (trackDurationMs > 0 && candidateDuration > 0) {
            val diff = abs(candidateDuration - trackDurationMs)
            score += when {
                diff <= 2000 -> 10
                diff <= 5000 -> 5
                else -> 0
            }
        }

        // Penalizar live/remix/cover/karaoke si el título local no los pide
        val titleLower = searchTitle.lowercase(Locale.ROOT)
        if (candidateAlbum.isNotBlank()) {
            val albumLower = candidateAlbum.lowercase(Locale.ROOT)
            if (albumLower.contains("live") || albumLower.contains("remix") || albumLower.contains("cover") || albumLower.contains("karaoke")) {
                if (!titleLower.contains("live") && !titleLower.contains("remix") && !titleLower.contains("cover") && !titleLower.contains("karaoke")) {
                    score -= 15
                }
            }
        }

        // Asegurar rango 0-100
        return score.coerceIn(0, 100)
    }

    private fun tokenOverlap(a: String, b: String): Int {
        val tokensA = a.split(" ").filter { it.isNotBlank() }
        val tokensB = b.split(" ").filter { it.isNotBlank() }
        val common = tokensA.intersect(tokensB).size
        return if (common > 0) common else 0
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
    val collectionId: String?,
    val artworkUrl100: String,
    val trackNumber: Int?,
    val releaseDate: String?,
    val primaryGenreName: String?,
    val discNumber: Int?,
    val trackCount: Int?,
    val discCount: Int?,
    val trackTimeMillis: Long?
)
