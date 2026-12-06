package com.tagflow.data.online

import com.tagflow.domain.model.Track
import java.util.Locale
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONException
import org.json.JSONObject

internal object ItunesArtworkMapper {
    const val MAX_BYTES: Long = 5L * 1024L * 1024L
    private const val SEARCH_URL = "https://itunes.apple.com/search"
    private const val LOW_RES_SIZE = "100x100"
    private const val HIGH_RES_SIZE = "600x600"

    fun searchTerm(track: Track): String =
        listOf(track.displayTitle, track.displayArtist)
            .filter { it.isNotBlank() }
            .joinToString(separator = " ")

    fun buildSearchUrl(track: Track): HttpUrl = SEARCH_URL.toHttpUrl().newBuilder()
        .addQueryParameter("term", searchTerm(track))
        .addQueryParameter("entity", "album")
        .addQueryParameter("limit", "1")
        .build()

    fun upgradeArtworkUrl(url: String): String = url.replace(LOW_RES_SIZE, HIGH_RES_SIZE)

    fun extractArtworkUrl(json: String): String? {
        val root = try {
            JSONObject(json)
        } catch (error: JSONException) {
            throw ItunesParseException("iTunes devolvió una respuesta inválida.", error)
        }
        val results = root.optJSONArray("results") ?: return null
        if (results.length() == 0) return null
        val first = results.optJSONObject(0) ?: return null
        return first.optString("artworkUrl100").takeIf { it.isNotBlank() }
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
