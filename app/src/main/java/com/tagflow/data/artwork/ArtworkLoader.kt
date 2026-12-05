package com.tagflow.data.artwork

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class ArtworkLoader @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val cache = LruCache<String, Bitmap>(96)

    suspend fun load(uri: String): Bitmap? = withContext(Dispatchers.IO) {
        cache.get(uri)?.let { return@withContext it }
        val bitmap = runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, Uri.parse(uri))
                retriever.getEmbeddedPicture()?.let(::decodeSampled)
            } finally {
                runCatching { retriever.release() }
            }
        }.getOrNull()
        if (bitmap != null) cache.put(uri, bitmap)
        bitmap
    }

    fun invalidate(uri: String) {
        cache.remove(uri)
    }

    private fun decodeSampled(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > TARGET_PX ||
            bounds.outHeight / sampleSize > TARGET_PX
        ) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private companion object {
        const val TARGET_PX = 320
    }
}
