package com.tagflow.data.autofix

import com.tagflow.data.repository.TagEditorRepositoryImpl
import com.tagflow.domain.model.TagField
import com.tagflow.domain.model.TagPatch
import com.tagflow.domain.model.Track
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
    private val metadataRepository: OnlineMetadataRepository,
    private val tagEditorRepository: TagEditorRepositoryImpl
) {

    suspend fun fixTrack(track: Track): AutoFixOutcome {
        val metadataResult = metadataRepository.search(track)
        val metadata = metadataResult.getOrNull()

        val applied = mutableListOf<String>()
        var source: String? = null
        var error: String? = null

        val setFields = mutableMapOf<TagField, String>()
        if (metadata != null) {
            source = metadata.source
                if (track.title.isNullOrBlank() && metadata.title?.isNotBlank() == true) {
                setFields[TagField.TITLE] = metadata.title.orEmpty()
                applied += "título"
            }
            if (track.artist.isNullOrBlank() && metadata.artist?.isNotBlank() == true) {
                setFields[TagField.ARTIST] = metadata.artist.orEmpty()
                applied += "artista"
            }
            if (track.album.isNullOrBlank() && metadata.album?.isNotBlank() == true) {
                setFields[TagField.ALBUM] = metadata.album.orEmpty()
                applied += "álbum"
            }
            if (track.albumArtist.isNullOrBlank() && metadata.albumArtist?.isNotBlank() == true) {
                setFields[TagField.ALBUM_ARTIST] = metadata.albumArtist.orEmpty()
                applied += "artista álbum"
            }
            if (track.year == null && metadata.year != null) {
                setFields[TagField.YEAR] = metadata.year.toString()
                applied += "año"
            }
            if (track.genre.isNullOrBlank() && metadata.genre?.isNotBlank() == true) {
                setFields[TagField.GENRE] = metadata.genre.orEmpty()
                applied += "género"
            }
            if (track.trackNumber == null && metadata.trackNumber != null) {
                setFields[TagField.TRACK_NUMBER] = metadata.trackNumber.toString()
                applied += "n.º pista"
            }
            if (track.trackTotal == null && metadata.trackTotal != null) {
                setFields[TagField.TRACK_TOTAL] = metadata.trackTotal.toString()
                applied += "total pistas"
            }
            if (track.discNumber == null && metadata.discNumber != null) {
                setFields[TagField.DISC_NUMBER] = metadata.discNumber.toString()
                applied += "n.º disco"
            }
            if (track.discTotal == null && metadata.discTotal != null) {
                setFields[TagField.DISC_TOTAL] = metadata.discTotal.toString()
                applied += "total discos"
            }
        }

        var saved = false
        if (setFields.isNotEmpty()) {
            val patch = TagPatch(
                setFields = setFields,
                clearFields = emptySet(),
                cover = null,
                lyrics = null
            )
            val saveResult = tagEditorRepository.save(track, patch)
            saved = saveResult.getOrNull() != null
            if (!saved) {
                error = saveResult.exceptionOrNull()?.message
                    ?: "No se pudo guardar el parche."
            }
        }

        return AutoFixOutcome(
            trackUri = track.uri,
            mediaStoreId = track.mediaStoreId,
            applied = applied.toList(),
            source = source,
            success = saved || setFields.isEmpty(),
            error = error
        )
    }
}
