package com.tagflow.data.online

import com.tagflow.domain.model.Track
import java.util.Locale

internal object LyricsCacheKey {
    const val TTL_MS: Long = 30L * 24L * 60L * 60L * 1000L

    fun of(track: Track): String = build(
        title = track.displayTitle,
        artist = track.displayArtist,
        album = track.album,
        durationSeconds = track.durationMs / 1000L
    )

    fun build(
        title: String?,
        artist: String?,
        album: String?,
        durationSeconds: Long
    ): String = listOf(
        normalize(title),
        normalize(artist),
        normalize(album),
        durationSeconds.toString()
    ).joinToString(separator = "|")

    fun normalize(value: String?): String = value
        .orEmpty()
        .trim()
        .lowercase(Locale.ROOT)
        .replace(whitespaceRegex, " ")

    private val whitespaceRegex = Regex("\\s+")
}
