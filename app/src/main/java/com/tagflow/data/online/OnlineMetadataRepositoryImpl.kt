package com.tagflow.data.online

import com.tagflow.domain.model.OnlineMetadata
import com.tagflow.domain.model.Track
import com.tagflow.domain.repository.OnlineMetadataRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OnlineMetadataRepositoryImpl @Inject constructor(
    private val okHttpClient: OkHttpClient
) : OnlineMetadataRepository {

    private val itunesSearchUrl = "https://itunes.apple.com/search"
    private val deezerSearchUrl = "https://api.deezer.com/search"

    override suspend fun search(track: Track): Result<OnlineMetadata?> {
        return try {
            val term = TrackQueryCleaner.searchTerm(track)
            val itunesResult = searchItunes(term, track)
            if (itunesResult != null) {
                Result.success(itunesResult)
            } else {
                Result.success(searchDeezer(term, track))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun searchItunes(term: String, track: Track): OnlineMetadata? =
        withContext(Dispatchers.IO) {
            val url = "$itunesSearchUrl?term=${java.net.URLEncoder.encode(term, "UTF-8")}&entity=song&limit=25&country=US"
            val request = Request.Builder().url(url).build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                parseItunesResponse(body, track)
            }
        }

    private suspend fun searchDeezer(term: String, track: Track): OnlineMetadata? =
        withContext(Dispatchers.IO) {
            val url = "$deezerSearchUrl?q=${java.net.URLEncoder.encode(term, "UTF-8")}&limit=10"
            val request = Request.Builder().url(url).build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                parseDeezerResponse(body, track)
            }
        }

    private fun parseItunesResponse(json: String, track: Track): OnlineMetadata? {
        val root = JSONObject(json)
        val results = root.optJSONArray("results") ?: return null
        if (results.length() == 0) return null

        val best = pickBestItunes(results, track) ?: return null

        val releaseDate = best.optString("releaseDate")
        val year = releaseDate.takeIf { it.length >= 4 }?.substring(0, 4)?.toIntOrNull()

        return OnlineMetadata(
            title = best.optString("trackName").takeIf { it.isNotBlank() },
            artist = best.optString("artistName").takeIf { it.isNotBlank() },
            album = best.optString("collectionName").takeIf { it.isNotBlank() },
            albumArtist = best.optString("artistName").takeIf { it.isNotBlank() },
            year = year,
            genre = best.optString("primaryGenreName").takeIf { it.isNotBlank() },
            trackNumber = best.optInt("trackNumber", 0).takeIf { it > 0 },
            trackTotal = best.optInt("trackCount", 0).takeIf { it > 0 },
            discNumber = best.optInt("discNumber", 0).takeIf { it > 0 },
            discTotal = best.optInt("discCount", 0).takeIf { it > 0 },
            source = "iTunes",
            confidence = 0.8f
        )
    }

    private fun parseDeezerResponse(json: String, track: Track): OnlineMetadata? {
        val root = JSONObject(json)
        val data = root.optJSONArray("data") ?: return null
        if (data.length() == 0) return null

        val best = pickBestDeezer(data, track) ?: return null

        return OnlineMetadata(
            title = best.optString("title").takeIf { it.isNotBlank() },
            artist = best.optJSONObject("artist")?.optString("name")?.takeIf { it.isNotBlank() },
            album = best.optJSONObject("album")?.optString("title")?.takeIf { it.isNotBlank() },
            albumArtist = best.optJSONObject("artist")?.optString("name")?.takeIf { it.isNotBlank() },
            year = null,
            genre = null,
            trackNumber = best.optInt("track_number", 0).takeIf { it > 0 },
            trackTotal = null,
            discNumber = null,
            discTotal = null,
            source = "Deezer",
            confidence = 0.6f
        )
    }

    private fun pickBestItunes(results: JSONArray, track: Track): JSONObject? {
        val cleanTitle = TrackQueryCleaner.cleanTitle(track) ?: ""
        val cleanArtist = TrackQueryCleaner.cleanArtist(track) ?: ""
        val cleanAlbum = TrackQueryCleaner.cleanAlbum(track) ?: ""
        var best: JSONObject? = null
        var bestScore = -1

        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            val score = scoreItunes(item, cleanTitle, cleanArtist, cleanAlbum)
            if (score > bestScore) {
                bestScore = score
                best = item
            }
        }

        return if (bestScore > 0) best else null
    }

    private fun pickBestDeezer(data: JSONArray, track: Track): JSONObject? {
        val cleanTitle = TrackQueryCleaner.cleanTitle(track) ?: ""
        val cleanArtist = TrackQueryCleaner.cleanArtist(track) ?: ""
        var best: JSONObject? = null
        var bestScore = -1

        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val score = scoreDeezer(item, cleanTitle, cleanArtist)
            if (score > bestScore) {
                bestScore = score
                best = item
            }
        }

        return if (bestScore > 0) best else null
    }

    private fun scoreItunes(item: JSONObject, cleanTitle: String, cleanArtist: String, cleanAlbum: String): Int {
        var score = 0
        val itemTitle = item.optString("trackName").lowercase()
        val itemArtist = item.optString("artistName").lowercase()
        val itemAlbum = item.optString("collectionName").lowercase()

        if (itemTitle == cleanTitle.lowercase()) score += 40
        else if (itemTitle.contains(cleanTitle.lowercase()) || cleanTitle.lowercase().contains(itemTitle)) score += 20

        if (cleanArtist.isNotBlank()) {
            if (itemArtist == cleanArtist.lowercase()) score += 30
            else if (itemArtist.contains(cleanArtist.lowercase()) || cleanArtist.lowercase().contains(itemArtist)) score += 15
        }

        if (cleanAlbum.isNotBlank()) {
            if (itemAlbum == cleanAlbum.lowercase()) score += 20
            else if (itemAlbum.contains(cleanAlbum.lowercase()) || cleanAlbum.lowercase().contains(itemAlbum)) score += 10
        }

        return score
    }

    private fun scoreDeezer(item: JSONObject, cleanTitle: String, cleanArtist: String): Int {
        var score = 0
        val itemTitle = item.optString("title").lowercase()
        val itemArtist = item.optJSONObject("artist")?.optString("name")?.lowercase() ?: ""
        val itemAlbum = item.optJSONObject("album")?.optString("title")?.lowercase() ?: ""

        if (itemTitle == cleanTitle.lowercase()) score += 40
        else if (itemTitle.contains(cleanTitle.lowercase()) || cleanTitle.lowercase().contains(itemTitle)) score += 20

        if (cleanArtist.isNotBlank()) {
            if (itemArtist == cleanArtist.lowercase()) score += 30
            else if (itemArtist.contains(cleanArtist.lowercase()) || cleanArtist.lowercase().contains(itemArtist)) score += 15
        }

        return score
    }
}
