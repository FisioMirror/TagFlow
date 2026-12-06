package com.tagflow.data.online

import org.json.JSONArray
import org.json.JSONException

internal data class LrclibLyricsCandidate(
    val syncedLyrics: String?,
    val plainLyrics: String?
)

internal data class LrclibLyricsPayload(
    val raw: String,
    val synced: Boolean,
    val syncedLyrics: String?,
    val plainLyrics: String?
)

internal object LrclibLyricsParser {

    fun parseCandidates(json: String): List<LrclibLyricsCandidate> {
        val array = try {
            JSONArray(json)
        } catch (error: JSONException) {
            throw LrclibParseException("LRCLIB devolvió una respuesta inválida.", error)
        }
        val candidates = ArrayList<LrclibLyricsCandidate>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            candidates += LrclibLyricsCandidate(
                syncedLyrics = item.optString("syncedLyrics").takeIf { it.isNotBlank() },
                plainLyrics = item.optString("plainLyrics").takeIf { it.isNotBlank() }
            )
        }
        return candidates
    }

    fun pick(candidates: List<LrclibLyricsCandidate>): LrclibLyricsPayload? {
        val synced = candidates.firstOrNull { !it.syncedLyrics.isNullOrBlank() }
        if (synced != null) {
            val raw = synced.syncedLyrics.orEmpty().trim()
            return LrclibLyricsPayload(
                raw = raw,
                synced = true,
                syncedLyrics = raw,
                plainLyrics = synced.plainLyrics?.trim()?.takeIf { it.isNotEmpty() }
            )
        }
        val plain = candidates.firstOrNull { !it.plainLyrics.isNullOrBlank() } ?: return null
        val raw = plain.plainLyrics.orEmpty().trim()
        return LrclibLyricsPayload(
            raw = raw,
            synced = false,
            syncedLyrics = null,
            plainLyrics = raw
        )
    }
}

internal class LrclibParseException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)
