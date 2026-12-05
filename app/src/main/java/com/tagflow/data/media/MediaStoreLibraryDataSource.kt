package com.tagflow.data.media

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.tagflow.domain.model.AudioFormat
import com.tagflow.domain.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaStoreLibraryDataSource @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun queryTracks(): List<Track> {
        val tracks = mutableListOf<Track>()
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            trackProjection(),
            null,
            null,
            "${MediaStore.Audio.Media.DISPLAY_NAME} ASC"
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                tracks += cursor.toTrack() ?: continue
            }
        }
        return tracks
    }

    fun queryTrack(mediaStoreId: Long): Track? = context.contentResolver.query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        trackProjection(),
        "${MediaStore.Audio.Media._ID} = ?",
        arrayOf(mediaStoreId.toString()),
        null
    )?.use { cursor ->
        if (cursor.moveToFirst()) cursor.toTrack() else null
    }

    private fun trackProjection(): Array<String> {
        val projection = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATE_MODIFIED
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projection.add(MediaStore.MediaColumns.RELATIVE_PATH)
        } else {
            @Suppress("DEPRECATION")
            projection.add(MediaStore.MediaColumns.DATA)
        }
        return projection.toTypedArray()
    }

    private fun Cursor.toTrack(): Track? {
        val id = long(MediaStore.Audio.Media._ID) ?: return null
        val displayName = string(MediaStore.Audio.Media.DISPLAY_NAME) ?: "Audio $id"
        val mimeType = string(MediaStore.Audio.Media.MIME_TYPE)
        val relativePath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            string(MediaStore.MediaColumns.RELATIVE_PATH).orEmpty().trim('/')
        } else {
            @Suppress("DEPRECATION")
            legacyRelativePath(string(MediaStore.MediaColumns.DATA))
        }
        return Track(
            uri = ContentUris.withAppendedId(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                id
            ).toString(),
            mediaStoreId = id,
            displayName = displayName,
            title = string(MediaStore.Audio.Media.TITLE),
            artist = string(MediaStore.Audio.Media.ARTIST),
            albumArtist = null,
            album = string(MediaStore.Audio.Media.ALBUM),
            year = int(MediaStore.Audio.Media.YEAR)?.takeIf { it > 0 },
            genre = null,
            trackNumber = int(MediaStore.Audio.Media.TRACK)?.takeIf { it > 0 },
            trackTotal = null,
            discNumber = null,
            discTotal = null,
            durationMs = long(MediaStore.Audio.Media.DURATION) ?: 0L,
            sizeBytes = long(MediaStore.Audio.Media.SIZE) ?: 0L,
            mimeType = mimeType,
            relativePath = relativePath,
            dateModified = long(MediaStore.Audio.Media.DATE_MODIFIED) ?: 0L,
            format = AudioFormat.from(displayName, mimeType)
        )
    }

    private fun Cursor.string(column: String): String? {
        val index = getColumnIndex(column)
        if (index < 0 || isNull(index)) return null
        return getString(index)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun Cursor.long(column: String): Long? {
        val index = getColumnIndex(column)
        if (index < 0 || isNull(index)) return null
        return getLong(index)
    }

    private fun Cursor.int(column: String): Int? {
        val index = getColumnIndex(column)
        if (index < 0 || isNull(index)) return null
        return getInt(index)
    }

    @Suppress("DEPRECATION")
    private fun legacyRelativePath(path: String?): String {
        if (path.isNullOrBlank()) return ""
        val root = Environment.getExternalStorageDirectory().absolutePath
        val parent = File(path).parent ?: return ""
        return parent.removePrefix(root).trim('/')
    }
}
