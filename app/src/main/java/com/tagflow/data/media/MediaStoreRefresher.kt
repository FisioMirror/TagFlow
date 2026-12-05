package com.tagflow.data.media

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaStoreRefresher @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun refresh(uri: Uri) {
        val path = dataPath(uri)
        if (!path.isNullOrBlank()) {
            MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
            return
        }
        runCatching {
            context.contentResolver.update(
                uri,
                ContentValues().apply {
                    put(
                        MediaStore.MediaColumns.DATE_MODIFIED,
                        System.currentTimeMillis() / 1000L
                    )
                },
                null,
                null
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun dataPath(uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns.DATA),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()
}
