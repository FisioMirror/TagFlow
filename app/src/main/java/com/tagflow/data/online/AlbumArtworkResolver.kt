package com.tagflow.data.online

import com.tagflow.data.online.TrackQueryCleaner.cleanAlbum
import com.tagflow.data.online.TrackQueryCleaner.cleanArtist
import com.tagflow.domain.model.CoverArt
import com.tagflow.domain.model.CoverCandidate
import com.tagflow.domain.model.CoverSource
import com.tagflow.domain.model.Track
import com.tagflow.data.online.ItunesArtworkMapper.ItunesCandidate
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val ALBUM_RESOLUTION_FALLBACK = intArrayOf(3000, 600, 100)
const val MAX_CONCURRENT_DOWNLOADS = 3

suspend fun resolveAlbumArtwork(
    track: Track,
    okHttpClient: OkHttpClient
): Result<List<CoverCandidate>> {
    return try {
        val album = cleanAlbum(track)
        val artist = cleanArtist(track)

        if (album.isBlank()) {
            return Result.failure(
                RuntimeException("No hay álbum en la pista para búsqueda por álbum")
            )
        }

        // 1. Buscar por álbum en iTunes
        val itunesResult = withContext(Dispatchers.IO) {
            itunesAlbumSearch(artist, album, okHttpClient)
        }.takeIf { it != null && it.candidates.isNotEmpty() } ?

        // 2. Buscar por álbum en Deezer
        val deezerResult = withContext(Dispatchers.IO) {
            deezerAlbumSearch(artist, album, okHttpClient)
        }.takeIf { it != null && it.candidates.isNotEmpty() } ?

        // 3. Buscar por álbum en Cover Art Archive / MusicBrainz
        val caaResult = withContext(Dispatchers.IO) {
            caaAlbumSearch(artist, album, okHttpClient)
        }.takeIf { it != null && it.candidates.isNotEmpty() } ?

        // Combinar y deduplicar candidatos
        val allCandidates = mutableListOf<CoverCandidate>()

        if (itunesResult != null) {
            itunesResult.candidates.forEach { itunesCandidate ->
                val collectionId = itunesCandidate.collectionId
                val hdUrl = upgradeArtworkUrl(itunesCandidate.artworkUrl100)

                val fallbackUrls = mutableListOf<String>()
                val resolvedUrls = ALBUM_RESOLUTION_FALLBACK.map { marker ->
                    val base = itunesCandidate.artworkUrl100
                        .takeIf { it.contains("100x100") }
                        ?.replace("100x100", marker)
                        ?: itunesCandidate.artworkUrl100
                    fallbackUrls.add(base)
                    base
                }

                val albumYear = itunesCandidate.releaseDate
                    ?.takeIf { it.length >= 4 }
                    ?.substring(0, 4)?.toIntOrNull()

                allCandidates += CoverCandidate(
                    title = itunesCandidate.trackName,
                    artist = itunesCandidate.artistName,
                    album = itunesCandidate.collectionName,
                    artworkUrl100 = itunesCandidate.artworkUrl100,
                    artworkUrlHd = hdUrl,
                    score = computeIttunesScore(itunesCandidate),
                    source = CoverSource.ITUNES,
                    remoteId = collectionId,
                    albumYear = albumYear,
                    width = 3000,
                    height = 3000,
                    fallbackUrls = fallbackUrls.toList()
                )
            }
        }

        if (deezerResult != null) {
            deezerResult.candidates.forEach { deezerCandidate ->
                allCandidates += CoverCandidate(
                    title = deezerCandidate.album?.title ?: deezerCandidate.title,
                    artist = deezerCandidate.artist?.name,
                    album = deezerCandidate.album?.title,
                    artworkUrl100 = deezerCandidate.coverXl,
                    artworkUrlHd = upgradeArtworkUrl(deezerCandidate.coverXl),
                    score = 75,
                    source = CoverSource.DEEZER,
                    remoteId = deezerCandidate.album?.id?.toString(),
                    albumYear = null,
                    width = 1000,
                    height = 1000,
                    fallbackUrls = emptyList()
                )
            }
        }

        if (caaResult != null) {
            caaResult.candidates.forEach { caaCandidate ->
                allCandidates += CoverCandidate(
                    title = caaCandidate.title,
                    artist = caaCandidate.artistName,
                    album = caaCandidate.albumName,
                    artworkUrl100 = caaCandidate.thumbnailUrl1200,
                    artworkUrlHd = caaCandidate.frontImageUrl,
                    score = 90,
                    source = CoverSource.COVER_ART_ARCHIVE,
                    remoteId = caaCandidate.mbId,
                    albumYear = caaCandidate.year,
                    width = 1200,
                    height = 1200,
                    fallbackUrls = emptyList()
                )
            }
        }

        // Deduplicar por remoteId / colección
        val deduped = allCandidates
            .groupBy { it.remoteId ?: it.artworkUrl100 }
            .values
            .map { list ->
                list.sortByDescending { it.score }
                .first()
            }

        Result.success(deduped)
    } catch (e: Exception) {
        Result.failure(
            RuntimeException("Error resolviendo portada por álbum: ${e.message}")
        )
    }
}

private fun upgradeArtworkUrl(url: String): String {
    val marker = "100x100bb"
    val result = url.replace(marker, "3000x3000bb")
    return if (result == url) url.replace("100x100", "3000x3000bb") else result
}

private fun computeIttunesScore(candidate: ItunesCandidate): Int {
    if (candidate.trackTimeMillis != null) return 85
    if (candidate.collectionName != null) return 70
    return 50
}

private data class ItunesAlbumResult(val candidates: List<ItunesCandidate>)

private suspend fun itunesAlbumSearch(
    artist: String?,
    album: String?,
    okHttpClient: OkHttpClient
): ItunesAlbumResult? {
    val term = "$artist $album".takeIf { it.isNotBlank() } ?: return null
    val url = "https://itunes.apple.com/search?term=${java.net.URLEncoder.encode(term, "UTF-8")}&entity=album&limit=10&country=US"
    val request = Request.Builder().url(url).build()
    return try {
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) null
            else {
                val body = response.body?.string()
                val candidates = body?.takeIf { it.isNotBlank() }
                    ?.let { JSONObject(it)?.optJSONArray("results") }
                    ?.takeIf { it != null && it.length() > 0 }
                    ?.mapIndexed { index, item ->
                        val it = item as JSONObject
                        ItunesCandidate(
                            trackName = it.optString("trackName").takeIf { it.isNotBlank() },
                            artistName = it.optString("artistName").takeIf { it.isNotBlank() },
                            collectionName = it.optString("collectionName").takeIf { it.isNotBlank() },
                            collectionId = it.optString("collectionId").takeIf { it.isNotBlank() },
                            artworkUrl100 = it.optString("artworkUrl100").takeIf { it.isNotBlank() },
                            trackNumber = it.optInt("trackNumber", 0).takeIf { it > 0 },
                            releaseDate = it.optString("releaseDate").takeIf { it.isNotBlank() },
                            primaryGenreName = it.optString("primaryGenreName").takeIf { it.isNotBlank() },
                            discNumber = it.optInt("discNumber", 0).takeIf { it > 0 },
                            trackCount = it.optInt("trackCount", 0).takeIf { it > 0 },
                            discCount = it.optInt("discCount", 0).takeIf { it > 0 },
                            trackTimeMillis = it.optLong("trackTimeMillis", 0L).takeIf { it > 0 }
                        )
                    } ?: emptyList()
                ItunesAlbumResult(candidates = candidates)
            }
        }
    } catch (e: Exception) {
        null
    }
}

private data class DeezerAlbumResult(val candidates: List<DeezerAlbumCandidate>)

private data class DeezerAlbumCandidate(
    val id: String?,
    val title: String?,
    val artist: DeezerArtist?,
    val album: DeezerAlbum?,
    val coverXl: String,
    val coverBig: String?
)

private data class DeezerArtist(
    val name: String?
)

private data class DeezerAlbum(
    val title: String?,
    val releaseDate: String?,
    val nbTracks: Int?
)

private suspend fun deezerAlbumSearch(
    artist: String?,
    album: String?,
    okHttpClient: OkHttpClient
): DeezerAlbumResult? {
    val artistPart = artist?.takeIf { it.isNotBlank() } ?: ""
    val albumPart = album?.takeIf { it.isNotBlank() } ?: ""
    val term = "$artistPart $albumPart".takeIf { it.isNotBlank() } ?: return null
    val url = "https://api.deezer.com/search/album?q=${java.net.URLEncoder.encode(term, "UTF-8")}&limit=10"
    val request = Request.Builder().url(url).build()
    return try {
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) null
            else {
                val body = response.body?.string()
                val candidates = body?.takeIf { it.isNotBlank() }
                    ?.let { JSONObject(it)?.optJSONArray("data") }
                    ?.takeIf { it != null }
                    ?.mapIndexed { index, item ->
                        val it = item as JSONObject
                        val albumObj = it.optJSONObject("album") ?: continue
                        DeezerAlbumCandidate(
                            id = albumObj.optString("id").takeIf { it.isNotBlank() },
                            title = albumObj.optString("title").takeIf { it.isNotBlank() },
                            artist = DeezerArtist(name = it.optString("artist").optJSONObject("name").takeIf { it.isNotBlank() }),
                            album = albumObj,
                            coverXl = albumObj.optString("cover_xl").takeIf { it.isNotBlank() } ?: "",
                            coverBig = albumObj.optString("cover_big").takeIf { it.isNotBlank() }
                        )
                    } ?: emptyList()
                DeezerAlbumResult(candidates = candidates)
            }
        }
    } catch (e: Exception) {
        null
    }
}

private data class CaaAlbumResult(val candidates: List<CaaAlbumCandidate>)

private data class CaaAlbumCandidate(
    val mbId: String?,
    val title: String?,
    val artistName: String?,
    val albumName: String?,
    val year: Int?,
    val thumbnailUrl1200: String,
    val frontImageUrl: String
)

private suspend fun caaAlbumSearch(
    artist: String?,
    album: String?,
    okHttpClient: OkHttpClient
): CaaAlbumResult? {
    val artistPart = artist?.takeIf { it.isNotBlank() } ?: ""
    val albumPart = album?.takeIf { it.isNotBlank() } ?: ""
    val query = "$albumPart $artistPart".takeIf { it.isNotBlank() } ?: return null
    val mbUrl = "https://musicbrainz.org/ws/2/release-group/?query=release:%22${java.net.URLEncoder.encode(albumPart, "UTF-8")}%22%20AND%20artist:%22${java.net.URLEncoder.encode(artistPart, "UTF-8")}%22&fmt=json&limit=5"
    val caaUrl = "https://coverartarchive.org/release-group/?query=release:%22${java.net.URLEncoder.encode(albumPart, "UTF-8")}%22%20AND%20artist:%22${java.net.URLEncoder.encode(artistPart, "UTF-8")}%22&fmt=json&limit=5"

    return try {
        val mbResponse = okHttpClient.newCall(Request.Builder().url(mbUrl).build()).execute()
        if (!mbResponse.isSuccessful) {
            // Fallback a CAA si MB falla
            caaAlbumSearchFallback(caaUrl, okHttpClient)
        } else {
            val mbBody = mbResponse.body?.string()
            val candidates = mbBody?.takeIf { it.isNotBlank() }
                ?.let { JSONObject(it)?.optJSONArray("release-groups") }
                ?.takeIf { it != null && it.length() > 0 }
                ?.mapIndexed { index, item ->
                    val it = item as JSONObject
                    val mbId = it.optString("id")
                    val score = it.optInt("score", 0)
                    val title = it.optString("title")
                    val artistCredits = it.optJSONArray("artist-credit") ?: continue
                    val artistName = (0 until artistCredits.length())
                        .map { artistCredits.optJSONObject(it).optString("name") }
                        .joinToString(", ")
                    val year = it.optString("first-release-date").takeIf { it.length >= 4 }?.substring(0, 4)?.toIntOrNull()
                    val albumName = title
                    val thumbnailUrl1200 = ""
                    val frontImageUrl = ""

                    CaaAlbumCandidate(
                        mbId = mbId,
                        title = title,
                        artistName = artistName,
                        albumName = albumName,
                        year = year,
                        thumbnailUrl1200 = thumbnailUrl1200,
                        frontImageUrl = frontImageUrl
                    )
                } ?: emptyList()
            CaaAlbumResult(candidates = candidates)
        }
    } catch (e: Exception) {
        null
    }
}

private suspend fun caaAlbumSearchFallback(
    caaUrl: String,
    okHttpClient: OkHttpClient
): CaaAlbumResult? {
    return try {
        val response = okHttpClient.newCall(Request.Builder().url(caaUrl).build()).execute()
        if (!response.isSuccessful) return null

        val body = response.body?.string()
        val candidates = body?.takeIf { it.isNotBlank() }
            ?.let { JSONObject(it)?.optJSONArray("images") }
            ?.takeIf { it != null }
            ?.mapIndexed { index, image ->
                val img = image as JSONObject
                val front = img.optString("front").lowercase() == "true"
                val thumbBase = img.optString("resourceid") ?: ""
                val thumbnailUrl1200 = if (front) "https://coverartarchive.org/release-group/${img.optString("resourceid")}/front-1200" else ""
                val frontImageUrl = if (front) thumbnailUrl1200 else ""

                CaaAlbumCandidate(
                    mbId = "",
                    title = img.optString("title"),
                    artistName = img.optString("artist"),
                    albumName = img.optString("release-name"),
                    year = null,
                    thumbnailUrl1200 = thumbnailUrl1200,
                    frontImageUrl = frontImageUrl
                )
            }?.filter { it.frontImageUrl.isNotBlank() } ?: emptyList()

        CaaAlbumResult(candidates = candidates)
    } catch (e: Exception) {
        null
    }
}