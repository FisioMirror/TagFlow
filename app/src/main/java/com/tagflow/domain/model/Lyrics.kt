package com.tagflow.domain.model

enum class LyricsFormat(val extension: String) {
    LRC("lrc"),
    TXT("txt")
}

enum class LyricsSource {
    SIDECAR,
    EMBEDDED,
    LRCLIB,
    MANUAL,
    AI_ASSISTED
}

data class LyricsLine(
    val timeMs: Long?,
    val text: String
)

data class Lyrics(
    val raw: String,
    val lines: List<LyricsLine>,
    val format: LyricsFormat,
    val source: LyricsSource,
    val metadata: Map<String, String> = emptyMap()
) {
    val isSynced: Boolean
        get() = format == LyricsFormat.LRC && lines.any { it.timeMs != null }

    val plainText: String
        get() = lines.joinToString("\n") { it.text }
}

data class SidecarLyrics(
    val uri: String,
    val displayName: String,
    val format: LyricsFormat
)
