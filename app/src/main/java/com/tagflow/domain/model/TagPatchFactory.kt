package com.tagflow.domain.model

object TagPatchFactory {

    fun restore(before: AudioTagSnapshot, after: AudioTagSnapshot): TagPatch {
        val setFields = linkedMapOf<TagField, String>()
        val clearFields = linkedSetOf<TagField>()

        restoreText(TagField.TITLE, before.tags.title, after.tags.title, setFields, clearFields)
        restoreText(TagField.ARTIST, before.tags.artist, after.tags.artist, setFields, clearFields)
        restoreText(
            TagField.ALBUM_ARTIST,
            before.tags.albumArtist,
            after.tags.albumArtist,
            setFields,
            clearFields
        )
        restoreText(TagField.ALBUM, before.tags.album, after.tags.album, setFields, clearFields)
        restoreNumber(TagField.YEAR, before.tags.year, after.tags.year, setFields, clearFields)
        restoreText(TagField.GENRE, before.tags.genre, after.tags.genre, setFields, clearFields)
        restoreNumber(
            TagField.TRACK_NUMBER,
            before.tags.trackNumber,
            after.tags.trackNumber,
            setFields,
            clearFields
        )
        restoreNumber(
            TagField.TRACK_TOTAL,
            before.tags.trackTotal,
            after.tags.trackTotal,
            setFields,
            clearFields
        )
        restoreNumber(
            TagField.DISC_NUMBER,
            before.tags.discNumber,
            after.tags.discNumber,
            setFields,
            clearFields
        )
        restoreNumber(
            TagField.DISC_TOTAL,
            before.tags.discTotal,
            after.tags.discTotal,
            setFields,
            clearFields
        )
        restoreText(
            TagField.COMMENT,
            before.tags.comment,
            after.tags.comment,
            setFields,
            clearFields
        )

        val targetCover = before.cover
        val cover = when {
            targetCover == null && after.cover == null -> null
            targetCover == null -> CoverMutation.Remove
            targetCover == after.cover -> null
            else -> CoverMutation.Replace(targetCover)
        }

        val targetLyrics = before.embeddedLyrics.normalizeText()
        val currentLyrics = after.embeddedLyrics.normalizeText()
        val lyrics = when {
            targetLyrics == currentLyrics -> null
            targetLyrics == null -> LyricsMutation.Remove
            else -> LyricsMutation.Replace(targetLyrics)
        }

        return TagPatch(
            setFields = setFields,
            clearFields = clearFields,
            cover = cover,
            lyrics = lyrics
        )
    }

    private fun restoreText(
        field: TagField,
        target: String?,
        current: String?,
        setFields: MutableMap<TagField, String>,
        clearFields: MutableSet<TagField>
    ) {
        val normalizedTarget = target.normalizeText()
        val normalizedCurrent = current.normalizeText()
        if (normalizedTarget == normalizedCurrent) return
        if (normalizedTarget == null) {
            clearFields += field
        } else {
            setFields[field] = normalizedTarget
        }
    }

    private fun restoreNumber(
        field: TagField,
        target: Int?,
        current: Int?,
        setFields: MutableMap<TagField, String>,
        clearFields: MutableSet<TagField>
    ) {
        if (target == current) return
        if (target == null) {
            clearFields += field
        } else {
            setFields[field] = target.toString()
        }
    }

    private fun String?.normalizeText(): String? =
        this?.trim()?.takeIf { it.isNotEmpty() }
}
