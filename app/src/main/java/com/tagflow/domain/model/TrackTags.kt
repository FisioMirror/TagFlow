package com.tagflow.domain.model

data class TrackTags(
    val title: String? = null,
    val artist: String? = null,
    val albumArtist: String? = null,
    val album: String? = null,
    val year: Int? = null,
    val genre: String? = null,
    val trackNumber: Int? = null,
    val trackTotal: Int? = null,
    val discNumber: Int? = null,
    val discTotal: Int? = null,
    val comment: String? = null
) {
    val hasCoreTags: Boolean
        get() = !title.isNullOrBlank() && !artist.isNullOrBlank()

    val isCompletelyEmpty: Boolean
        get() = listOf(
            title,
            artist,
            albumArtist,
            album,
            genre,
            comment
        ).all { it.isNullOrBlank() } &&
            year == null &&
            trackNumber == null &&
            discNumber == null
}
