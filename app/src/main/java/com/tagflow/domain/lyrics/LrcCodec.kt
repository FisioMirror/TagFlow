package com.tagflow.domain.lyrics

import com.tagflow.domain.model.Lyrics
import com.tagflow.domain.model.LyricsFormat
import com.tagflow.domain.model.LyricsLine
import com.tagflow.domain.model.LyricsSource
import java.util.Locale

object LrcCodec {
    private val metadataRegex = Regex("""^\[([a-zA-Z]{1,12}):(.*)]\s*$""")
    private val leadingTimestampsRegex =
        Regex("""^(?:\s*\[\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?])+""")
    private val timestampRegex = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val wordTimestampRegex = Regex("""<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>""")

    fun parse(raw: String, source: LyricsSource = LyricsSource.SIDECAR): Lyrics {
        val content = raw.trimStart('\uFEFF')
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        val metadata = linkedMapOf<String, String>()
        val parsed = mutableListOf<Pair<Long?, String>>()
        var hasTimestamps = false

        for (line in content.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) {
                parsed += null to ""
                continue
            }

            val leading = leadingTimestampsRegex.find(trimmed)
            if (leading != null) {
                val matches = timestampRegex.findAll(leading.value).toList()
                if (matches.isNotEmpty()) {
                    hasTimestamps = true
                    val rawText = trimmed.substring(leading.range.last + 1).trim()
                    val text = wordTimestampRegex.replace(rawText, "")
                    matches.forEach { match ->
                        parsed += parseTimestamp(match) to text
                    }
                    continue
                }
            }

            val meta = metadataRegex.matchEntire(trimmed)
            if (meta != null) {
                metadata[meta.groupValues[1].lowercase(Locale.ROOT)] = meta.groupValues[2].trim()
                continue
            }

            parsed += null to wordTimestampRegex.replace(trimmed, "")
        }

        val offset = metadata["offset"]?.toLongOrNull() ?: 0L
        val lines = parsed
            .dropWhile { (time, text) -> time == null && text.isBlank() }
            .map { (time, text) ->
            LyricsLine(
                timeMs = time?.let { (it + offset).coerceAtLeast(0L) },
                text = text
            )
        }.dropLastWhile { it.timeMs == null && it.text.isBlank() }

        return Lyrics(
            raw = raw,
            lines = lines,
            format = if (hasTimestamps) LyricsFormat.LRC else LyricsFormat.TXT,
            source = source,
            metadata = metadata
        )
    }

    fun toLrc(
        lyrics: Lyrics,
        title: String? = null,
        artist: String? = null,
        album: String? = null
    ): String {
        val timed = lyrics.lines.filter { it.timeMs != null }.sortedBy { it.timeMs }
        if (timed.isEmpty()) return toPlainText(lyrics)

        val metaTitle = title ?: lyrics.metadata["ti"]
        val metaArtist = artist ?: lyrics.metadata["ar"]
        val metaAlbum = album ?: lyrics.metadata["al"]
        val header = buildList {
            metaTitle?.takeIf { it.isNotBlank() }?.let { add("[ti:${sanitize(it)}]") }
            metaArtist?.takeIf { it.isNotBlank() }?.let { add("[ar:${sanitize(it)}]") }
            metaAlbum?.takeIf { it.isNotBlank() }?.let { add("[al:${sanitize(it)}]") }
            add("[by:TagFlow]")
            add("[offset:0]")
            add("")
        }
        val body = timed.joinToString("\n") { line ->
            "[${formatTimestamp(line.timeMs!!)}]${line.text}"
        }
        return (header + body).joinToString("\n").trimEnd()
    }

    fun toPlainText(lyrics: Lyrics): String =
        lyrics.lines.joinToString("\n") { it.text }.trim()

    fun looksLikeLrc(raw: String): Boolean = timestampRegex.containsMatchIn(raw)

    private fun parseTimestamp(match: MatchResult): Long {
        val minutes = match.groupValues[1].toLongOrNull() ?: 0L
        val seconds = match.groupValues[2].toLongOrNull() ?: 0L
        return minutes * 60_000L + seconds * 1_000L + fractionToMillis(match.groupValues[3])
    }

    private fun fractionToMillis(fraction: String): Long = when {
        fraction.isEmpty() -> 0L
        fraction.length == 1 -> fraction.toLong() * 100L
        fraction.length == 2 -> fraction.toLong() * 10L
        else -> fraction.take(3).toLong()
    }

    private fun formatTimestamp(timeMs: Long): String {
        val totalCentiseconds = timeMs.coerceAtLeast(0L) / 10L
        val minutes = totalCentiseconds / 6000L
        val seconds = (totalCentiseconds / 100L) % 60L
        val centiseconds = totalCentiseconds % 100L
        return String.format(Locale.US, "%02d:%02d.%02d", minutes, seconds, centiseconds)
    }

    private fun sanitize(value: String): String =
        value.replace('\n', ' ').replace(']', ')').trim()
}
