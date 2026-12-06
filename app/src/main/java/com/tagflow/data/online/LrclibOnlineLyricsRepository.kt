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
        val cleanTitle = TrackQueryCleaner.cleanTitle(track) ?: track.displayTitle
        val cleanArtist = TrackQueryCleaner.cleanArtist(track)

        // Intento 1: título + artista (si el artista es real)
        val result1 = tryFetch(cleanTitle, cleanArtist, track.album, track.durationMs)
        if (result1 != null) return result1

        // Intento 2: solo título (evita basura como "Artista desconocido")
        val result2 = tryFetch(cleanTitle, null, track.album, track.durationMs)
        if (result2 != null) return result2

        // Intento 3: título + álbum (si se conoce el álbum)
        if (track.album?.isNotBlank() == true) {
            val result3 = tryFetch(cleanTitle, null, track.album, track.durationMs)
            if (result3 != null) return result3
        }

        return null
    }

    private fun tryFetch(
        trackName: String?,
        artistName: String?,
        albumName: String?,
        durationMs: Long
    ): LrclibLyricsPayload? {
        val url = SEARCH_URL.toHttpUrl().newBuilder()
            .addQueryParameter("track_name", trackName ?: "")
        if (artistName != null && artistName.isNotBlank()) {
            url.addQueryParameter("artist_name", artistName)
        }
        if (albumName != null && albumName.isNotBlank()) {
            url.addQueryParameter("album_name", albumName)
        }
        url.addQueryParameter("duration", (durationMs / 1000L).toString())
            .build()

        val request = Request.Builder()
            .url(url.build())
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()

        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                null
            } else {
                val body = response.body?.string()
                    ?: return null
                LrclibLyricsParser.pick(LrclibLyricsParser.parseCandidates(body))
            }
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
