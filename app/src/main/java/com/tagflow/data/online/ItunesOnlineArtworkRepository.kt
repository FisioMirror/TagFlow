package com.tagflow.data.online

import com.tagflow.domain.model.CoverArt
import com.tagflow.domain.model.CoverCandidate
import com.tagflow.domain.model.CoverSource
import com.tagflow.domain.model.Track
import com.tagflow.domain.repository.OnlineArtworkRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject

@Singleton
class ItunesOnlineArtworkRepository @Inject constructor(
    private val client: OkHttpClient
) : OnlineArtworkRepository {

    override suspend fun search(track: Track): Result<CoverArt?> =
        withContext(Dispatchers.IO) {
            try {
                val artworkUrl = findArtworkUrl(track)
                    ?: findDeezerArtworkUrl(track)
                    ?: return@withContext Result.success(null)
                Result.success(fetchArtwork(artworkUrl).getOrNull())
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                Result.failure(
                    OnlineArtworkException(
                        "No se pudo obtener la portada online: ${error.message ?: "error desconocido"}",
                        error
                    )
                )
            }
        }

    override suspend fun searchCandidates(track: Track): Result<List<CoverCandidate>> =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(ItunesArtworkMapper.buildSearchUrl(track))
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .build()
                val candidates = client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        emptyList()
                    } else {
                        val body = response.body?.string()
                            ?: return@use emptyList()
                        val extracted = ItunesArtworkMapper.extractCandidates(body)
                        val ranked = ItunesArtworkMapper.rankCandidates(extracted, track.durationMs)
                        ranked.take(5).map { candidate ->
                            CoverCandidate(
                                title = candidate.trackName,
                                artist = candidate.artistName,
                                album = candidate.collectionName,
                                artworkUrl100 = candidate.artworkUrl100,
                                artworkUrlHd = ItunesArtworkMapper.upgradeArtworkUrl(candidate.artworkUrl100),
                                score = 0
                            )
                        }
                    }
                }
                Result.success(candidates)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                Result.failure(
                    OnlineArtworkException(
                        "No se pudo buscar portadas candidatas: ${error.message ?: "error desconocido"}",
                        error
                    )
                )
            }
        }

    override suspend fun fetchArtwork(artworkUrl: String): Result<CoverArt> =
        withContext(Dispatchers.IO) {
            try {
                Result.success(downloadArtwork(artworkUrl))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                Result.failure(
                    OnlineArtworkException(
                        "No se pudo descargar la portada: ${error.message ?: "error desconocido"}",
                        error
                    )
                )
            }
        }

    private fun findArtworkUrl(track: Track): String? {
        val request = Request.Builder()
            .url(ItunesArtworkMapper.buildSearchUrl(track))
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                null
            } else {
                val body = response.body?.string()
                    ?: return null
                val candidates = ItunesArtworkMapper.extractCandidates(body)
                val best = ItunesArtworkMapper.pickBestCandidate(candidates, track)
                best?.artworkUrl100?.let(ItunesArtworkMapper::upgradeArtworkUrl)
            }
        }
    }

    private fun findDeezerArtworkUrl(track: Track): String? {
        val term = TrackQueryCleaner.searchTerm(track)
        val url = "https://api.deezer.com/search?q=${java.net.URLEncoder.encode(term, "UTF-8")}&limit=10"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                null
            } else {
                val body = response.body?.string()
                    ?: return null
                val root = try {
                    JSONObject(body)
                } catch (e: JSONException) {
                    return null
                }
                val data = root.optJSONArray("data") ?: return null
                if (data.length() == 0) return null
                for (i in 0 until data.length()) {
                    val item = data.optJSONObject(i) ?: continue
                    val album = item.optJSONObject("album") ?: continue
                    val cover = album.optString("cover_xl").takeIf { it.isNotBlank() }
                    if (cover != null) return cover
                }
                return null
            }
        }
    }

    private fun downloadArtwork(artworkUrl: String): CoverArt {
        val request = Request.Builder()
            .url(artworkUrl.toHttpUrl())
            .header("User-Agent", USER_AGENT)
            .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw OnlineArtworkException(
                    "No se pudo descargar la portada (HTTP ${response.code})."
                )
            }
            val body = response.body
                ?: throw OnlineArtworkException("La portada llegó vacía.")
            if (body.contentLength() ?: 0L > ItunesArtworkMapper.MAX_BYTES) {
                throw OnlineArtworkException("La portada supera el límite de 5 MB.")
            }
            val mimeType = ItunesArtworkMapper.validateMime(body.contentType()?.toString())
                ?: throw OnlineArtworkException("La portada no es una imagen válida.")
            val bytes = body.bytes()
            if (!ItunesArtworkMapper.isWithinLimit(bytes.size.toLong())) {
                throw OnlineArtworkException("La portada supera el límite de 5 MB.")
            }
            CoverArt(
                bytes = bytes,
                mimeType = mimeType,
                source = CoverSource.ITUNES
            )
        }
    }

    private companion object {
        const val USER_AGENT = "TagFlow/0.1 (https://github.com/FisioMirror/TagFlow)"
    }
}

class OnlineArtworkException(
    message: String,
    cause: Throwable? = null
) : IOException(message, cause)
