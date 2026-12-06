package com.tagflow.data.online

import com.tagflow.domain.model.AudioFormat
import com.tagflow.domain.model.Track

internal fun onlineTestTrack(
    title: String? = "Canción de prueba",
    artist: String? = "Artista",
    album: String? = "Álbum",
    durationMs: Long = 215_000L
): Track = Track(
    uri = "content://media/external/audio/media/1",
    mediaStoreId = 1L,
    displayName = "cancion-de-prueba.mp3",
    title = title,
    artist = artist,
    albumArtist = artist,
    album = album,
    year = 2020,
    genre = "Rock",
    trackNumber = 1,
    trackTotal = 10,
    discNumber = 1,
    discTotal = 1,
    durationMs = durationMs,
    sizeBytes = 4_000_000L,
    mimeType = "audio/mpeg",
    relativePath = "Music/Album/cancion-de-prueba.mp3",
    dateModified = 1_700_000_000_000L,
    format = AudioFormat.MP3
)
