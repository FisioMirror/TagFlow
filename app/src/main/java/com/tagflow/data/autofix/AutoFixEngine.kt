package com.tagflow.data.autofix

import com.tagflow.data.local.AutoFixDao
import com.tagflow.data.repository.TagEditorRepository
import com.tagflow.domain.model.TagField
import com.tagflow.domain.model.TagPatch
import com.tagflow.domain.model.Track
import com.tagflow.domain.repository.OnlineMetadataRepository
import javax.inject.Inject

data class AutoFixOutcome(
    val trackUri: String,
    val mediaStoreId: Long,
    val applied: List<String>,
    val source: String?,
    val success: Boolean,
    val error: String? = null
)

class AutoFixEngine @Inject constructor(
    private val metadataRepository: OnlineMetadataRepository,
    private val tagEditorRepository: TagEditorRepository,
    private val dao: AutoFixDao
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
            if (track.title.isNullOrBlank() && metadata.title.isNotBlank()) {
                setFields[TagField.TITLE] = metadata.title
                applied += "título"
            }
            if (track.artist.isNullOrBlank() && metadata.artist.isNotBlank()) {
                setFields[TagField.ARTIST] = metadata.artist
                applied += "artista"
            }
            if (track.album.isNullOrBlank() && metadata.album.isNotBlank()) {
                setFields[TagField.ALBUM] = metadata.album
                applied += "álbum"
            }
            if (track.albumArtist.isNullOrBlank() && metadata.albumArtist.isNotBlank()) {
                setFields[TagField.ALBUM_ARTIST] = metadata.albumArtist
                applied += "artista álbum"
            }
            if (track.year == null && metadata.year != null) {
                setFields[TagField.YEAR] = metadata.year.toString()
                applied += "año"
            }
            if (track.genre.isNullOrBlank() && metadata.genre.isNotBlank()) {
                setFields[TagField.GENRE] = metadata.genre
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

        dao.updateResult(
            id = track.mediaStoreId,
            status = if (saved || setFields.isEmpty()) "DONE" else "FAILED",
            attempts = 1,
            error = error,
            applied = applied.joinToString(", "),
            source = source,
            ts = System.currentTimeMillis()
        )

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
