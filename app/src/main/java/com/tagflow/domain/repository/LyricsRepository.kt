package com.tagflow.domain.repository

import com.tagflow.domain.model.Lyrics
import com.tagflow.domain.model.LyricsFolderIndex
import com.tagflow.domain.model.SidecarLyrics
import com.tagflow.domain.model.Track

interface LyricsRepository {
    suspend fun indexFolders(folders: Set<String>): LyricsFolderIndex
    suspend fun findSidecar(track: Track): SidecarLyrics?
    suspend fun readSidecar(sidecar: SidecarLyrics): Result<Lyrics>
    suspend fun writeSidecar(track: Track, lyrics: Lyrics): Result<SidecarLyrics>
    suspend fun deleteSidecar(sidecar: SidecarLyrics)
}
