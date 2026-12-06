package com.tagflow.data.history

import android.content.Context
import com.tagflow.domain.model.AudioFormat
import com.tagflow.domain.model.AudioTagSnapshot
import com.tagflow.domain.model.AudioTechnicalInfo
import com.tagflow.domain.model.CoverArt
import com.tagflow.domain.model.CoverSource
import com.tagflow.domain.model.LyricsFormat
import com.tagflow.domain.model.LyricsTarget
import com.tagflow.domain.model.SidecarSnapshot
import com.tagflow.domain.model.TrackTags
import javax.inject.Inject
import javax.inject.Singleton
import org.json.JSONObject

@Singleton
class TagSnapshotCodec @Inject constructor(
    private val artifactStore: HistoryArtifactStore
) {

    fun encode(snapshot: AudioTagSnapshot): Result<String> = runCatching {
        val root = JSONObject()
        root.put(FIELD_VERSION, VERSION)
        root.put(FIELD_TAGS, encodeTags(snapshot.tags))
        snapshot.cover?.let { cover ->
            val hash = artifactStore.store(cover.bytes)
            val coverJson = JSONObject().apply {
                put(FIELD_COVER_HASH, hash)
                put(FIELD_COVER_MIME, cover.mimeType)
                put(FIELD_COVER_SOURCE, cover.source.name)
            }
            root.put(FIELD_COVER, coverJson)
        }
        snapshot.embeddedLyrics?.let { lyrics -> root.put(FIELD_LYRICS, lyrics) }
        snapshot.sidecar?.let { sidecar -> root.put(FIELD_SIDECAR, encodeSidecar(sidecar)) }
        root.put(FIELD_TECHNICAL, encodeTechnical(snapshot.technical))
        root.toString()
    }

    fun decode(encoded: String): Result<AudioTagSnapshot> = runCatching {
        val root = JSONObject(encoded)
        if (!root.has(FIELD_TAGS) && !root.has(FIELD_TECHNICAL)) {
            error("Snapshot sin datos reconocibles.")
        }
        AudioTagSnapshot(
            tags = root.optJSONObject(FIELD_TAGS)?.let(::decodeTags) ?: TrackTags(),
            cover = root.optJSONObject(FIELD_COVER)?.let(::decodeCover),
            embeddedLyrics = root.optNullableString(FIELD_LYRICS),
            technical = root.optJSONObject(FIELD_TECHNICAL)?.let(::decodeTechnical)
                ?: emptyTechnicalInfo(),
            sidecar = root.optJSONObject(FIELD_SIDECAR)?.let(::decodeSidecar)
        )
    }

    fun sidecarChanged(beforeEncoded: String, afterEncoded: String): Boolean = runCatching {
        sidecarKey(beforeEncoded) != sidecarKey(afterEncoded)
    }.getOrDefault(false)

    private fun sidecarKey(encoded: String): SidecarKey? {
        val json = JSONObject(encoded).optJSONObject(FIELD_SIDECAR) ?: return null
        return SidecarKey(
            text = json.optString(FIELD_SIDECAR_TEXT, ""),
            format = json.optString(FIELD_SIDECAR_FORMAT, "")
        )
    }

    private fun encodeSidecar(sidecar: SidecarSnapshot): JSONObject = JSONObject().apply {
        put(FIELD_SIDECAR_TEXT, sidecar.text)
        put(FIELD_SIDECAR_FORMAT, sidecar.format.name)
        put(FIELD_SIDECAR_TARGET, sidecar.target.name)
        put(FIELD_SIDECAR_URI, sidecar.uri)
        put(FIELD_SIDECAR_DISPLAY_NAME, sidecar.displayName)
        put(FIELD_SIDECAR_RELATIVE_PATH, sidecar.relativePath)
        putNullable(FIELD_SIDECAR_TITLE, sidecar.title)
        putNullable(FIELD_SIDECAR_ARTIST, sidecar.artist)
        putNullable(FIELD_SIDECAR_ALBUM, sidecar.album)
    }

    private fun decodeSidecar(json: JSONObject): SidecarSnapshot? {
        val format = json.optNullableString(FIELD_SIDECAR_FORMAT)
            ?.let { name -> LyricsFormat.entries.firstOrNull { it.name == name } }
            ?: return null
        val target = json.optNullableString(FIELD_SIDECAR_TARGET)
            ?.let { name -> LyricsTarget.entries.firstOrNull { it.name == name } }
            ?: format.toLyricsTarget()
        val text = if (json.has(FIELD_SIDECAR_TEXT) && !json.isNull(FIELD_SIDECAR_TEXT)) {
            json.optString(FIELD_SIDECAR_TEXT)
        } else {
            ""
        }
        if (text.isEmpty()) return null
        return SidecarSnapshot(
            text = text,
            format = format,
            target = target,
            uri = json.optString(FIELD_SIDECAR_URI, ""),
            displayName = json.optString(FIELD_SIDECAR_DISPLAY_NAME, ""),
            relativePath = json.optString(FIELD_SIDECAR_RELATIVE_PATH, ""),
            title = json.optNullableString(FIELD_SIDECAR_TITLE),
            artist = json.optNullableString(FIELD_SIDECAR_ARTIST),
            album = json.optNullableString(FIELD_SIDECAR_ALBUM)
        )
    }

    private fun LyricsFormat.toLyricsTarget(): LyricsTarget = when (this) {
        LyricsFormat.LRC -> LyricsTarget.SIDECAR_LRC
        LyricsFormat.TXT -> LyricsTarget.SIDECAR_TXT
    }

    private fun encodeTags(tags: TrackTags): JSONObject = JSONObject().apply {
        putNullable("title", tags.title)
        putNullable("artist", tags.artist)
        putNullable("albumArtist", tags.albumArtist)
        putNullable("album", tags.album)
        putNullable("year", tags.year)
        putNullable("genre", tags.genre)
        putNullable("trackNumber", tags.trackNumber)
        putNullable("trackTotal", tags.trackTotal)
        putNullable("discNumber", tags.discNumber)
        putNullable("discTotal", tags.discTotal)
        putNullable("comment", tags.comment)
    }

    private fun decodeTags(json: JSONObject): TrackTags = TrackTags(
        title = json.optNullableString("title"),
        artist = json.optNullableString("artist"),
        albumArtist = json.optNullableString("albumArtist"),
        album = json.optNullableString("album"),
        year = json.optNullableInt("year"),
        genre = json.optNullableString("genre"),
        trackNumber = json.optNullableInt("trackNumber"),
        trackTotal = json.optNullableInt("trackTotal"),
        discNumber = json.optNullableInt("discNumber"),
        discTotal = json.optNullableInt("discTotal"),
        comment = json.optNullableString("comment")
    )

    private fun decodeCover(json: JSONObject): CoverArt? {
        val hash = json.optNullableString(FIELD_COVER_HASH) ?: return null
        val bytes = artifactStore.retrieve(hash) ?: return null
        val mimeType = json.optNullableString(FIELD_COVER_MIME) ?: "application/octet-stream"
        val source = json.optNullableString(FIELD_COVER_SOURCE)
            ?.let { name -> CoverSource.entries.firstOrNull { it.name == name } }
            ?: CoverSource.EMBEDDED
        return CoverArt(
            bytes = bytes,
            mimeType = mimeType,
            source = source
        )
    }

    private fun encodeTechnical(technical: AudioTechnicalInfo): JSONObject = JSONObject().apply {
        put("format", technical.format.name)
        putNullable("bitrateKbps", technical.bitrateKbps)
        putNullable("sampleRateHz", technical.sampleRateHz)
        putNullable("channels", technical.channels)
        put("durationMs", technical.durationMs)
        put("sizeBytes", technical.sizeBytes)
        putNullable("codec", technical.codec)
    }

    private fun decodeTechnical(json: JSONObject): AudioTechnicalInfo {
        val format = json.optNullableString("format")
            ?.let { name -> AudioFormat.entries.firstOrNull { it.name == name } }
            ?: AudioFormat.UNKNOWN
        return AudioTechnicalInfo(
            format = format,
            bitrateKbps = json.optNullableInt("bitrateKbps"),
            sampleRateHz = json.optNullableInt("sampleRateHz"),
            channels = json.optNullableInt("channels"),
            durationMs = json.optNullableLong("durationMs") ?: 0L,
            sizeBytes = json.optNullableLong("sizeBytes") ?: 0L,
            codec = json.optNullableString("codec")
        )
    }

    private fun emptyTechnicalInfo(): AudioTechnicalInfo = AudioTechnicalInfo(
        format = AudioFormat.UNKNOWN,
        bitrateKbps = null,
        sampleRateHz = null,
        channels = null,
        durationMs = 0L,
        sizeBytes = 0L,
        codec = null
    )

    private fun JSONObject.putNullable(key: String, value: String?) {
        put(key, value ?: JSONObject.NULL)
    }

    private fun JSONObject.putNullable(key: String, value: Int?) {
        put(key, value ?: JSONObject.NULL)
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).takeIf { it.isNotEmpty() }
    }

    private fun JSONObject.optNullableInt(key: String): Int? {
        if (!has(key) || isNull(key)) return null
        return when (val value = opt(key)) {
            is Number -> value.toInt()
            is String -> value.trim().toIntOrNull()
            else -> null
        }
    }

    private fun JSONObject.optNullableLong(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        return when (val value = opt(key)) {
            is Number -> value.toLong()
            is String -> value.trim().toLongOrNull()
            else -> null
        }
    }

    private companion object {
        const val VERSION = 3
        const val FIELD_VERSION = "version"
        const val FIELD_TAGS = "tags"
        const val FIELD_COVER = "cover"
        const val FIELD_COVER_HASH = "hash"
        const val FIELD_COVER_MIME = "mime"
        const val FIELD_COVER_SOURCE = "source"
        const val FIELD_LYRICS = "embeddedLyrics"
        const val FIELD_TECHNICAL = "technical"
        const val FIELD_SIDECAR = "sidecar"
        const val FIELD_SIDECAR_TEXT = "text"
        const val FIELD_SIDECAR_FORMAT = "format"
        const val FIELD_SIDECAR_TARGET = "target"
        const val FIELD_SIDECAR_URI = "uri"
        const val FIELD_SIDECAR_DISPLAY_NAME = "displayName"
        const val FIELD_SIDECAR_RELATIVE_PATH = "relativePath"
        const val FIELD_SIDECAR_TITLE = "title"
        const val FIELD_SIDECAR_ARTIST = "artist"
        const val FIELD_SIDECAR_ALBUM = "album"
    }

    private data class SidecarKey(
        val text: String,
        val format: String
    )
}