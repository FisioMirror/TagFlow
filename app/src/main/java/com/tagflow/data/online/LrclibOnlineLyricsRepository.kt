package com.tagflow.data.online

import com.tagflow.data.local.CachedLyricsEntity
import com.tagflow.data.local.LyricsCacheDao
import com.tagflow.domain.model.Track
import com.tagflow.domain.repository.OnlineLyrics
import com.tagflow.domain.repository.OnlineLyricsRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

@Singleton
class LrclibOnlineLyricsRepository @Inject constructor(
    private val client: OkHttpClient,
    private val cacheDao: LyricsCacheDao
) : OnlineLyricsRepository {

    override suspend fun search(track: Track): Result<OnlineLyrics?> =
        withContext(Dispatchers.IO) {
            try {
                val now = System.currentTimeMillis()
                val cacheKey = LyricsCacheKey.of(track)
                cacheDao.purgeExpired(now)

                val cached = cacheDao.findFresh(cacheKey, now)?.toOnlineLyrics()
                if (cached != null) {
                    return@withContext Result.success(cached)
                }

                val payload = fetch(track)
                    ?: return@withContext Result.success(null)

                cacheDao.upsert(
                    CachedLyricsEntity(
                        cacheKey = cacheKey,
                        trackTitle = track.displayTitle,
                        artistName = track.displayArtist,
                        albumName = track.album,
                        durationMs = track.durationMs,
                        syncedLyrics = payload.syncedLyrics,
                        plainLyrics = payload.plainLyrics,
                        source = SOURCE,
                        fetchedAt = now,
                        expiresAt = now + LyricsCacheKey.TTL_MS
                    )
                )

                Result.success(
                    OnlineLyrics(
                        raw = payload.raw,
                        synced = payload.synced,
                        source = SOURCE,
                        fromCache = false
                    )
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                Result.failure(
                    OnlineLyricsException(
                        "No se pudieron obtener letras online: ${error.message ?: "error desconocido"}",
                        error
                    )
                )
            }
        }

    private fun fetch(track: Track): LrclibLyricsPayload? {
        val url = SEARCH_URL.toHttpUrl().newBuilder()
            .addQueryParameter("track_name", track.displayTitle)
            .addQueryParameter("artist_name", track.displayArtist)
            .apply {
                track.album
                    ?.takeIf { it.isNotBlank() }
                    ?.let { addQueryParameter("album_name", it) }
            }
            .addQueryParameter("duration", (track.durationMs / 1000L).toString())
            .build()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw OnlineLyricsException("LRCLIB respondió HTTP ${response.code}.")
            }
            val body = response.body?.string()
                ?: throw OnlineLyricsException("LRCLIB devolvió una respuesta vacía.")
            return LrclibLyricsParser.pick(LrclibLyricsParser.parseCandidates(body))
        }
    }

    private fun CachedLyricsEntity.toOnlineLyrics(): OnlineLyrics? {
        val syncedText = syncedLyrics?.takeIf { it.isNotBlank() }
        val plainText = plainLyrics?.takeIf { it.isNotBlank() }
        val raw = syncedText ?: plainText ?: return null
        return OnlineLyrics(
            raw = raw,
            synced = syncedText != null,
            source = source,
            fromCache = true
        )
    }

    private companion object {
        const val SEARCH_URL = "https://lrclib.net/api/search"
        const val USER_AGENT = "TagFlow/0.1 (https://github.com/FisioMirror/TagFlow)"
        const val SOURCE = "LRCLIB"
    }
}

class OnlineLyricsException(
    message: String,
    cause: Throwable? = null
) : IOException(message, cause)
