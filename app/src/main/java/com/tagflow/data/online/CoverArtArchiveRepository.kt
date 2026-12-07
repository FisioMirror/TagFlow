package com.tagflow.data.online

import com.tagflow.data.online.TrackQueryCleaner.cleanAlbum
import com.tagflow.data.online.TrackQueryCleaner.cleanArtist
import com.tagflow.domain.model.CoverArt
import com.tagflow.domain.model.CoverCandidate
import com.tagflow.domain.model.CoverSource
import com.tagflow.domain.model.Track
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

suspend fun resolveCaaArtwork(
    artist: String?,
    album: String?,
    okHttpClient: OkHttpClient
): Result<List<CoverCandidate>> {
    return try {
        val artistPart = artist?.takeIf { it.isNotBlank() } ?: ""
        val albumPart = album?.takeIf { it.isNotBlank() } ?: ""
        val query = "$albumPart $artistPart".takeIf { it.isNotBlank() } ?: return Result.failure(
            RuntimeException("Faltan artista u álbum para búsqueda CAA")
        )

        val url = "https://musicbrainz.org/ws/2/release-group/?query=release:%22${java.net.URLEncoder.encode(albumPart, "UTF-8")}%22%20AND%20artist:%22${java.net.URLEncoder.encode(artistPart, "UTF-8")}%22&fmt=json&limit=5"
        val request = Request.Builder().url(url).build()

        val response = okHttpClient.newCall(request).execute()
        if (!response.isSuccessful) {
            return Result.failure(RuntimeException("MusicBrainz respondió HTTP ${response.code}"))
        }

        val body = response.body?.string()
        val candidates = body?.takeIf { it.isNotBlank() }
            ?.let { JSONObject(it)?.optJSONArray("release-groups") }
            ?.takeIf { it != null && it.length() > 0 }
            ?.mapIndexed { idx, item ->
                val it = item as JSONObject
                val mbId = it.optString("id")
                val title = it.optString("title")
                val artistCredits = it.optJSONArray("artist-credit") ?: continue
                val artistName = (0 until artistCredits.length())
                    .map { artistCredits.optJSONObject(it).optString("name") }
                    .filter { it.isNotBlank() }
                    .joinToString(", ")
                val year = it.optString("first-release-date").takeIf { it.length >= 4 }?.substring(0, 4)?.toIntOrNull()
                val albumName = title

                val caaUrl = "https://coverartarchive.org/release-group/$mbId"
                val caaResponse = okHttpClient.newCall(Request.Builder().url(caaUrl).build()).execute()
                if (!caaResponse.isSuccessful) {
                    CaaImageCandidate(
                        mbId = mbId,
                        title = title,
                        artistName = artistName,
                        albumName = albumName,
                        year = year,
                        thumbnailUrl500 = "",
                        frontImageUrl = ""
                    )
                } else {
                    val caaBody = caaResponse.body?.string()
                    val images = caaBody?.takeIf { it.isNotBlank() }
                        ?.let { JSONObject(it)?.optJSONArray("images") }
                        ?.takeIf { it != null }
                        ?.mapIndexed { imgIdx, imgObj ->
                            val img = imgObj as JSONObject
                            val front = img.optString("front").lowercase() == "true"
                            val image = img.optString("image")
                            val thumbnail500 = img.optString("thumbnail-500")
                            CaaImageCandidate(
                                mbId = mbId,
                                title = title,
                                artistName = artistName,
                                albumName = albumName,
                                year = year,
                                thumbnailUrl500 = if (front) thumbnail500 else "",
                                frontImageUrl = if (front && image.isNotBlank()) image else ""
                            )
                        }?.filter { it.frontImageUrl.isNotBlank() } ?: emptyList()
                    CaaImageCandidate(
                        mbId = mbId,
                        title = title,
                        artistName = artistName,
                        albumName = albumName,
                        year = year,
                        thumbnailUrl500 = "",
                        frontImageUrl = ""
                    )
                }

                CaaAlbumCandidate(
                    mbId = mbId,
                    title = title,
                    artistName = artistName,
                    albumName = albumName,
                    year = year,
                    thumbnailUrl500 = candidates.firstOrNull()?.thumbnailUrl500 ?: "",
                    frontImageUrl = candidates.firstOrNull()?.frontImageUrl ?: ""
                )
            }?.filter { it.frontImageUrl.isNotBlank() } ?: emptyList()

        Result.success(candidates)
    } catch (e: Exception) {
        Result.failure(RuntimeException("Error buscando CAA: ${e.message}"))
    }
}

private data class CaaImageCandidate(
    val mbId: String?,
    val title: String?,
    val artistName: String?,
    val albumName: String?,
    val year: Int?,
    val thumbnailUrl500: String,
    val frontImageUrl: String
)

private data class CaaAlbumCandidate(
    val mbId: String?,
    val title: String?,
    val artistName: String?,
    val albumName: String?,
    val year: Int?,
    val thumbnailUrl500: String,
    val frontImageUrl: String
)