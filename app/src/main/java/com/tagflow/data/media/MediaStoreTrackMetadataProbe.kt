package com.tagflow.data.media

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.tagflow.domain.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class MediaStoreTrackMetadataProbe @Inject constructor(
    @ApplicationContext private val context: Context
) : TrackMetadataProbe {

    override suspend fun probe(track: Track): TrackMetadata? = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(track.uri) }.getOrNull()
            ?: return@withContext null
        runCatching {
            context.contentResolver.query(uri, PROJECTION, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val dateIndex = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
                val sizeIndex = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                if (dateIndex < 0 || sizeIndex < 0) return@use null
                TrackMetadata(
                    dateModified = cursor.getLong(dateIndex),
                    sizeBytes = cursor.getLong(sizeIndex)
                )
            }
        }.getOrNull()
    }

    private companion object {
        val PROJECTION = arrayOf(
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.SIZE
        )
    }
}
