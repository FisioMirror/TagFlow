package com.tagflow.data.repository

import android.net.Uri
import com.tagflow.data.lyrics.SafDocumentStore
import com.tagflow.domain.audio.SidecarAccessException
import com.tagflow.domain.lyrics.LrcCodec
import com.tagflow.domain.model.Lyrics
import com.tagflow.domain.model.LyricsFolderIndex
import com.tagflow.domain.model.LyricsFormat
import com.tagflow.domain.model.LyricsSource
import com.tagflow.domain.model.SidecarLyrics
import com.tagflow.domain.model.Track
import com.tagflow.domain.repository.LyricsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

@Singleton
class LyricsRepositoryImpl @Inject constructor(
    private val documentStore: SafDocumentStore
) : LyricsRepository {

    override suspend fun indexFolders(folders: Set<String>): LyricsFolderIndex =
        documentStore.indexLyrics(folders)

    override suspend fun findSidecar(track: Track): SidecarLyrics? =
        documentStore.findSidecar(track.relativePath, track.displayName)

    override suspend fun readSidecar(sidecar: SidecarLyrics): Result<Lyrics> = try {
        Result.success(
            documentStore.readSidecarText(Uri.parse(sidecar.uri))
                ?.let { raw ->
                    LrcCodec.parse(raw, LyricsSource.SIDECAR)
                        .copy(format = sidecar.format)
                }
                ?: throw SidecarAccessException("No se pudo leer el archivo de letra.")
        )
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        Result.failure(error)
    }

    override suspend fun writeSidecar(
        track: Track,
        lyrics: Lyrics
    ): Result<SidecarLyrics> = try {
        val content = if (lyrics.format == LyricsFormat.LRC) {
            LrcCodec.toLrc(
                lyrics = lyrics,
                title = track.displayTitle,
                artist = track.displayArtist,
                album = track.album
            )
        } else {
            LrcCodec.toPlainText(lyrics)
        }
        Result.success(
            documentStore.writeSidecar(
                relativePath = track.relativePath,
                displayName = track.displayName,
                content = content,
                format = lyrics.format
            )
        )
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        Result.failure(error)
    }

    override suspend fun deleteSidecar(sidecar: SidecarLyrics) {
        documentStore.deleteSidecar(sidecar)
    }
}
