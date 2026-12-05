package com.tagflow.domain.model

import java.util.Locale

enum class AudioFormat(
    val extensions: Set<String>,
    val mimeTypes: Set<String>
) {
    MP3(setOf("mp3"), setOf("audio/mpeg", "audio/mp3", "audio/x-mp3")),
    FLAC(setOf("flac"), setOf("audio/flac", "audio/x-flac")),
    M4A(
        setOf("m4a", "mp4", "m4b", "aac"),
        setOf("audio/mp4", "audio/x-m4a", "audio/aac", "audio/x-aac")
    ),
    OGG(
        setOf("ogg", "oga", "opus"),
        setOf("audio/ogg", "application/ogg", "audio/opus", "audio/vorbis")
    ),
    WAV(setOf("wav", "wave"), setOf("audio/wav", "audio/x-wav", "audio/wave")),
    UNKNOWN(emptySet(), emptySet());

    val isSupported: Boolean
        get() = this != UNKNOWN

    val primaryExtension: String
        get() = extensions.firstOrNull() ?: "bin"

    companion object {
        fun from(fileName: String, mimeType: String?): AudioFormat {
            val extension = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            entries.firstOrNull { extension in it.extensions }?.let { return it }
            val normalizedMime = mimeType
                ?.lowercase(Locale.ROOT)
                ?.substringBefore(';')
                ?.trim()
            return entries.firstOrNull {
                normalizedMime != null && normalizedMime in it.mimeTypes
            } ?: UNKNOWN
        }

        fun fromEngineName(name: String?): AudioFormat = when (name?.uppercase(Locale.ROOT)) {
            "MP3" -> MP3
            "FLAC" -> FLAC
            "MP4", "M4A", "M4P" -> M4A
            "OGG", "VORBIS" -> OGG
            "WAV", "WAVE" -> WAV
            else -> UNKNOWN
        }
    }
}
