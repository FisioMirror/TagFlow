package com.tagflow.data.tags

import android.net.Uri
import com.tagflow.data.media.MediaStoreRefresher
import com.tagflow.domain.audio.AudioTagEngine
import com.tagflow.domain.audio.TagReadException
import com.tagflow.domain.audio.TagWriteException
import com.tagflow.domain.model.AudioFormat
import com.tagflow.domain.model.AudioTagSnapshot
import com.tagflow.domain.model.AudioTechnicalInfo
import com.tagflow.domain.model.CoverArt
import com.tagflow.domain.model.CoverMutation
import com.tagflow.domain.model.CoverSource
import com.tagflow.domain.model.LyricsMutation
import com.tagflow.domain.model.TagField
import com.tagflow.domain.model.TagPatch
import com.tagflow.domain.model.TrackTags
import java.io.File
import java.util.logging.Level
import java.util.logging.Logger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.TagOptionSingleton
import org.jaudiotagger.tag.images.ArtworkFactory
import org.jaudiotagger.tag.reference.PictureTypes

@Singleton
class JaudiotaggerAudioTagEngine @Inject constructor(
    private val workFileStore: WorkFileStore,
    private val refresher: MediaStoreRefresher
) : AudioTagEngine {

    private val mutex = Mutex()

    init {
        TagOptionSingleton.getInstance().setAndroid(true)
        Logger.getLogger("org.jaudiotagger").level = Level.SEVERE
    }

    override suspend fun read(uri: String): AudioTagSnapshot = withContext(Dispatchers.IO) {
        mutex.withLock {
            val parsed = Uri.parse(uri)
            val workFile = workFileStore.createWorkingCopy(parsed)
            try {
                readFromFile(workFile)
            } catch (error: TagReadException) {
                throw error
            } catch (error: Exception) {
                throw TagReadException(
                    "No se pudo leer el archivo. Formato no soportado o archivo dañado.",
                    error
                )
            } finally {
                workFileStore.deleteWorkingCopy(workFile)
            }
        }
    }

    override suspend fun write(uri: String, patch: TagPatch) {
        if (patch.isEmpty) return
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val parsed = Uri.parse(uri)
                val workFile = workFileStore.createWorkingCopy(parsed)
                try {
                    val audioFile = AudioFileIO.read(workFile)
                    val tag = audioFile.getTagAndConvertOrCreateAndSetDefault()
                    applyPatch(tag, patch)
                    audioFile.commit()
                    workFileStore.copyBack(parsed, workFile)
                    refresher.refresh(parsed)
                } catch (error: Exception) {
                    throw TagWriteException(
                        "No se pudieron guardar los cambios. Verificá el espacio libre y que el archivo no esté en uso.",
                        error
                    )
                } finally {
                    workFileStore.deleteWorkingCopy(workFile)
                }
            }
        }
    }

    private fun readFromFile(file: File): AudioTagSnapshot {
        val audioFile = AudioFileIO.read(file)
        val tag = audioFile.tag
        val header = audioFile.audioHeader
        val tags = tag?.let(::extractTags) ?: TrackTags()
        val artwork = tag?.let { runCatching { it.firstArtwork }.getOrNull() }
        val cover = artwork?.let { art ->
            val bytes = art.binaryData
            if (bytes == null || bytes.isEmpty()) {
                null
            } else {
                CoverArt(
                    bytes = bytes,
                    mimeType = art.mimeType?.takeIf { it.isNotBlank() }
                        ?: ImageMimeTypes.detect(bytes),
                    source = CoverSource.EMBEDDED
                )
            }
        }
        val embeddedLyrics = tag?.let {
            runCatching { it.getFirst(FieldKey.LYRICS) }.getOrNull()
        }?.trim()?.takeIf { it.isNotEmpty() }

        val engineFormat = AudioFormat.fromEngineName(
            runCatching { header?.format }.getOrNull()
        )
        val format = if (engineFormat != AudioFormat.UNKNOWN) {
            engineFormat
        } else {
            AudioFormat.from(file.name, null)
        }
        val technical = AudioTechnicalInfo(
            format = format,
            bitrateKbps = runCatching { header?.bitRateAsNumber?.toInt() }.getOrNull(),
            sampleRateHz = runCatching { header?.sampleRateAsNumber }.getOrNull(),
            channels = runCatching { header?.channels?.toIntOrNull() }.getOrNull(),
            durationMs = runCatching {
                ((header?.preciseTrackLength ?: 0.0) * 1000.0).toLong()
            }.getOrDefault(0L),
            sizeBytes = file.length(),
            codec = runCatching { header?.encodingType }.getOrNull()
        )

        return AudioTagSnapshot(
            tags = tags,
            cover = cover,
            embeddedLyrics = embeddedLyrics,
            technical = technical
        )
    }

    private fun extractTags(tag: Tag): TrackTags {
        val rawTrack = first(tag, FieldKey.TRACK)
        val rawTrackTotal = first(tag, FieldKey.TRACK_TOTAL)
            ?: rawTrack?.substringAfter('/', "")?.takeIf { it.isNotBlank() }
        return TrackTags(
            title = first(tag, FieldKey.TITLE),
            artist = first(tag, FieldKey.ARTIST),
            albumArtist = first(tag, FieldKey.ALBUM_ARTIST),
            album = first(tag, FieldKey.ALBUM),
            year = first(tag, FieldKey.YEAR)?.let(::parseYear),
            genre = first(tag, FieldKey.GENRE),
            trackNumber = rawTrack?.substringBefore('/')?.trim()?.toIntOrNull(),
            trackTotal = rawTrackTotal?.substringBefore('/')?.trim()?.toIntOrNull(),
            discNumber = first(tag, FieldKey.DISC_NO)
                ?.substringBefore('/')?.trim()?.toIntOrNull(),
            discTotal = first(tag, FieldKey.DISC_TOTAL)
                ?.substringBefore('/')?.trim()?.toIntOrNull(),
            comment = first(tag, FieldKey.COMMENT)
        )
    }

    private fun applyPatch(tag: Tag, patch: TagPatch) {
        patch.setFields.forEach { (field, value) ->
            val key = field.toFieldKey()
            if (value.isBlank()) {
                runCatching { tag.deleteField(key) }
            } else {
                tag.setField(key, value.trim())
            }
        }
        patch.clearFields.forEach { field ->
            runCatching { tag.deleteField(field.toFieldKey()) }
        }

        when (val cover = patch.cover) {
            is CoverMutation.Replace -> {
                val artwork = ArtworkFactory.getNew()
                artwork.binaryData = cover.artwork.bytes
                artwork.mimeType = cover.artwork.mimeType
                artwork.description = "Cover"
                artwork.pictureType = PictureTypes.DEFAULT_ID
                tag.setField(artwork)
            }
            CoverMutation.Remove -> runCatching { tag.deleteArtworkField() }
            null -> Unit
        }

        when (val lyrics = patch.lyrics) {
            is LyricsMutation.Replace -> tag.setField(FieldKey.LYRICS, lyrics.text)
            LyricsMutation.Remove -> runCatching { tag.deleteField(FieldKey.LYRICS) }
            null -> Unit
        }
    }

    private fun first(tag: Tag, key: FieldKey): String? =
        runCatching { tag.getFirst(key) }
            .getOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() && it != "null" }

    private fun parseYear(value: String): Int? =
        Regex("""\d{4}""").find(value)?.value?.toIntOrNull()

    private fun TagField.toFieldKey(): FieldKey = when (this) {
        TagField.TITLE -> FieldKey.TITLE
        TagField.ARTIST -> FieldKey.ARTIST
        TagField.ALBUM_ARTIST -> FieldKey.ALBUM_ARTIST
        TagField.ALBUM -> FieldKey.ALBUM
        TagField.YEAR -> FieldKey.YEAR
        TagField.GENRE -> FieldKey.GENRE
        TagField.TRACK_NUMBER -> FieldKey.TRACK
        TagField.TRACK_TOTAL -> FieldKey.TRACK_TOTAL
        TagField.DISC_NUMBER -> FieldKey.DISC_NO
        TagField.DISC_TOTAL -> FieldKey.DISC_TOTAL
        TagField.COMMENT -> FieldKey.COMMENT
    }
}
