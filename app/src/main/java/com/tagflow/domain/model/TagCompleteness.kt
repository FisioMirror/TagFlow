package com.tagflow.domain.model

enum class TagCompleteness {
    MISSING,
    PARTIAL,
    COMPLETE;

    companion object {
        fun of(title: String?, artist: String?, album: String?): TagCompleteness {
            val present = listOf(title, artist, album).count { !it.isNullOrBlank() }
            return when (present) {
                0 -> MISSING
                3 -> COMPLETE
                else -> PARTIAL
            }
        }
    }
}
