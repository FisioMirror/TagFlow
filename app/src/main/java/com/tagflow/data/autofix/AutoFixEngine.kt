package com.tagflow.data.autofix

import com.tagflow.data.repository.TagEditorRepositoryImpl
import com.tagflow.domain.model.CoverArt
import com.tagflow.domain.model.CoverMutation
import com.tagflow.domain.model.Lyrics
import com.tagflow.domain.model.LyricsFormat
import com.tagflow.domain.model.LyricsMutation
import com.tagflow.domain.model.OnlineLyrics
import com.tagflow.domain.model.OnlineMetadata
import com.tagflow.domain.model.TagEditorSource
import com.tagflow.domain.model.TagField
import com.tagflow.domain.model.TagPatch
import com.tagflow.domain.model.Track
import com.tagflow.domain.repository.LyricsRepository
import com.tagflow.domain.repository.OnlineArtworkRepository
import com.tagflow.domain.repository.OnlineLyrics
import com.tagflow.domain.repository.OnlineLyricsRepository
import com.tagflow.domain.repository.OnlineMetadataRepository

data class AutoFixOutcome(
    val trackUri: String,
    val mediaStoreId: Long,
    val applied: List<String>,
    val source: String?,
    val success: Boolean,
    val error: String? = null
)

class AutoFixEngine constructor(
    private val tagEditorRepository: TagEditorRepositoryImpl,
    private val lyricsRepository: LyricsRepository,
    private val onlineLyricsRepository: OnlineLyricsRepository,
    private val onlineArtworkRepository: OnlineArtworkRepository,
    private val onlineMetadataRepository: OnlineMetadataRepository
) {

    suspend fun fixTrack(track: Track): AutoFixOutcome {
        val applied = mutableListOf<String>()
        val tracker = SourceTracker()
        var error: String? = null

        val loadResult = tagEditorRepository.load(track)
        val snapshot = loadResult.getOrNull()
            ?: return AutoFixOutcome(
                trackUri = track.uri,
                mediaStoreId = track.mediaStoreId,
                applied = emptyList(),
                source = null,
                success = false,
                error = loadResult.exceptionOrNull()?.message ?: "No se pudo cargar el track."
            )

        val lyricsMutation = findLyrics(track, snapshot, tracker)
        val coverMutation = findCover(track, snapshot, tracker)
        val setFields = findMetadata(track, snapshot, tracker)

        if (lyricsMutation == null && coverMutation == null && setFields.isEmpty()) {
            return AutoFixOutcome(
                trackUri = track.uri,
                mediaStoreId = track.mediaStoreId,
                applied = emptyList(),
                source = null,
                success = true
            )
        }

        val patch = TagPatch(
            setFields = setFields,
            clearFields = emptySet(),
            cover = coverMutation,
            lyrics = lyricsMutation
        )

        val saveResult = tagEditorRepository.save(track, patch)
        val saved = saveResult.getOrNull() != null
        if (!saved) {
            error = saveResult.exceptionOrNull()?.message ?: "No se pudo guardar el parche."
        }

        if (lyricsMutation != null) applied += "letras"
        if (coverMutation != null) applied += "portada"

        return AutoFixOutcome(
            trackUri = track.uri,
            mediaStoreId = track.mediaStoreId,
            applied = applied.toList(),
            source = tracker.primarySource,
            success = saved,
            error = error
        )
    }

    private suspend fun findLyrics(track: Track, snapshot: TagEditorSource, tracker: SourceTracker): LyricsMutation? {
        val hasEmbedded = snapshot.embeddedLyrics?.plainText?.isNotBlank() == true
        val hasSidecar = snapshot.sidecar != null

        if (hasEmbedded) {
            val lyrics = snapshot.embeddedLyrics!!
            return LyricsMutation.Replace(lyrics.raw)
        }

        if (hasSidecar) {
            val sidecarResult = lyricsRepository.readSidecar(snapshot.sidecar!!)
            val lyrics = sidecarResult.getOrNull()
            if (lyrics != null && lyrics.plainText.isNotBlank()) {
                return LyricsMutation.Replace(lyrics.raw)
            }
        }

        val onlineResult = onlineLyricsRepository.search(track)
        val online = onlineResult.getOrNull()
        if (online != null) {
            val hasSynced = online.synced
            val hasPlain = online.raw.isNotBlank()
            if (hasSynced || hasPlain) {
                tracker.primarySource = online.source
                return LyricsMutation.Replace(online.raw)
            }
        }

        return null
    }

    private suspend fun findCover(track: Track, snapshot: TagEditorSource, tracker: SourceTracker): CoverMutation? {
        if (snapshot.cover != null) {
            return CoverMutation.Replace(snapshot.cover!!)
        }

        val artworkResult = onlineArtworkRepository.search(track)
        val artwork = artworkResult.getOrNull()
        if (artwork != null) {
            tracker.primarySource = tracker.primarySource ?: artwork.source.name
            return CoverMutation.Replace(artwork)
        }

        return null
    }

    private suspend fun findMetadata(track: Track, snapshot: TagEditorSource, tracker: SourceTracker): Map<TagField, String> {
        val metadataResult = onlineMetadataRepository.search(track)
        val metadata = metadataResult.getOrNull()
            ?: return emptyMap()

        val confidence = metadata.confidence
        if (confidence < 0.55f) return emptyMap()

        val setFields = mutableMapOf<TagField, String>()

        if (track.title.isNullOrBlank() && metadata.title?.isNotBlank() == true) {
            setFields[TagField.TITLE] = metadata.title.orEmpty()
        }
        if (track.artist.isNullOrBlank() && metadata.artist?.isNotBlank() == true) {
            setFields[TagField.ARTIST] = metadata.artist.orEmpty()
        }
        if (track.album.isNullOrBlank() && metadata.album?.isNotBlank() == true) {
            setFields[TagField.ALBUM] = metadata.album.orEmpty()
        }
        if (track.albumArtist.isNullOrBlank() && metadata.albumArtist?.isNotBlank() == true) {
            setFields[TagField.ALBUM_ARTIST] = metadata.albumArtist.orEmpty()
        }
        if (track.year == null && metadata.year != null) {
            setFields[TagField.YEAR] = metadata.year.toString()
        }
        if (track.genre.isNullOrBlank() && metadata.genre?.isNotBlank() == true) {
            setFields[TagField.GENRE] = metadata.genre.orEmpty()
        }
        if (track.trackNumber == null && metadata.trackNumber != null) {
            setFields[TagField.TRACK_NUMBER] = metadata.trackNumber.toString()
        }
        if (track.trackTotal == null && metadata.trackTotal != null) {
            setFields[TagField.TRACK_TOTAL] = metadata.trackTotal.toString()
        }
        if (track.discNumber == null && metadata.discNumber != null) {
            setFields[TagField.DISC_NUMBER] = metadata.discNumber.toString()
        }
        if (track.discTotal == null && metadata.discTotal != null) {
            setFields[TagField.DISC_TOTAL] = metadata.discTotal.toString()
        }

        if (setFields.isNotEmpty()) {
            tracker.primarySource = metadata.source
        }

        return setFields
    }

    private class SourceTracker {
        var primarySource: String? = null
    }
}
