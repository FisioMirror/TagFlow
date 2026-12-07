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

suspend fun resolveDeezerAlbumArtwork(
    artist: String?,
    album: String?,
    okHttpClient: OkHttpClient
): Result<List<CoverCandidate>> {
    return try {
        val artistPart = artist?.takeIf { it.isNotBlank() } ?: ""
        val albumPart = album?.takeIf { it.isNotBlank() } ?: ""
        val term = "$artistPart $albumPart".takeIf { it.isNotBlank() } ?: return Result.failure(
            RuntimeException("Faltan datos para búsqueda en Deezer")
        )

        val url = "https://api.deezer.com/search/album?q=${java.net.URLEncoder.encode(term, "UTF-8")}&limit=10"
        val request = Request.Builder().url(url).build()

        val response = okHttpClient.newCall(request).execute()
        if (!response.isSuccessful) {
            return Result.failure(RuntimeException("Deezer respondió HTTP ${response.code}"))
        }

        val body = response.body?.string()
        val candidates = body?.takeIf { it.isNotBlank() }
            ?.let { JSONObject(it)?.optJSONArray("data") }
            ?.takeIf { it != null }
            ?.mapIndexed { idx, item ->
                val it = item as JSONObject
                val albumObj = it.optJSONObject("album") ?: continue
                DeezerAlbumCandidate(
                    id = albumObj.optString("id").takeIf { it.isNotBlank() },
                    title = albumObj.optString("title").takeIf { it.isNotBlank() },
                    artistName = it.optJSONObject("artist")?.optString("name").takeIf { it.isNotBlank() },
                    albumTitle = albumObj.optString("title").takeIf { it.isNotBlank() },
                    coverXl = albumObj.optString("cover_xl").takeIf { it.isNotBlank() } ?: "",
                    coverBig = albumObj.optString("cover_big").takeIf { it.isNotBlank() },
                    nbTracks = albumObj.optInt("nb_tracks", 0).takeIf { it > 0 },
                    releaseDate = albumObj.optString("release_date").takeIf { it.isNotBlank() }
                )
            } ?: emptyList()

        Result.success(candidates.map { candidate ->
            CoverCandidate(
                title = candidate.title,
                artist = candidate.artistName,
                album = candidate.albumTitle,
                artworkUrl100 = candidate.coverXl,
                artworkUrlHd = candidate.coverXl,
                score = computeDeezerAlbumScore(candidate),
                source = CoverSource.DEEZER,
                remoteId = candidate.id,
                albumYear = candidate.releaseDate?.takeIf { it.length >= 4 }?.substring(0, 4)?.toIntOrNull(),
                width = 1000,
                height = 1000,
                fallbackUrls = emptyList()
            )
        })
    } catch (e: Exception) {
        Result.failure(RuntimeException("Error buscando en Deezer: ${e.message}"))
    }
}

private data class DeezerAlbumCandidate(
    val id: String?,
    val title: String?,
    val artistName: String?,
    val albumTitle: String?,
    val coverXl: String,
    val coverBig: String?,
    val nbTracks: Int?,
    val releaseDate: String?
)

private fun computeDeezerAlbumScore(candidate: DeezerAlbumCandidate): Int {
    var score = 50
    if (candidate.nbTracks != null && candidate.nbTracks > 0) score += 10
    if (candidate.releaseDate != null) score += 5
    return score.coerceIn(0, 100)
}