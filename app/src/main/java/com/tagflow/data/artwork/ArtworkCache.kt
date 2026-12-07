package com.tagflow.data.artwork

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.RestrictTo
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
object ArtworkCache {

    private const val CACHE_DIR_NAME = "artwork_cache"
    private const val MAX_CACHE_SIZE_BYTES = 50L * 1024L * 1024L // 50 MB
    private const val NEGATIVE_TTL_SECONDS = 3600L // 1 h
    private const val POSITIVE_TTL_SECONDS = 604800L // 7 días

    private val Context.artworkCacheDir: File
        get = {
            val dir = cacheDir?.absolutePath
                ?.takeIf { !it.isEmpty() }
                ?.let { File(it, CACHE_DIR_NAME) }
                ?: File(context.cacheDir, CACHE_DIR_NAME)
            if (!dir.exists()) dir.mkdirs()
            dir
        }

    fun getThumbKey(artworkUrl: String): String {
        val hash = artworkUrl.hashCode()
        return "$hash.jpg"
    }

    fun getArtworkKey(artworkUrl: String): String {
        val digest = sha256(artworkUrl)
        return digest.substring(0, 16) + ".jpg"
    }

    private fun sha256(input: String): String {
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val bytes = digest.digest(input.toByteArray())
            return bytes.joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            input.hashCode().toString()
        }
    }

    fun fetchThumb(artworkUrl: String, context: Context): Bitmap? {
        val cacheFile = File(artworkCacheDir, getThumbKey(artworkUrl))
        if (cacheFile.exists() && cacheFile.lastModified() > System.currentTimeMillis() - POSITIVE_TTL_SECONDS * 1000) {
            return BitmapFactory.decodeFile(cacheFile.absolutePath)
        }

        try {
            val bitmap = downloadAndDecode(artworkUrl)
            if (bitmap != null) {
                val outputFile = File(cacheFile.parentFile, cacheFile.name)
                val compressedBytes = bitmap.compress(Bitmap.CompressFormat.JPEG, 85, java.io.ByteArrayOutputStream()).toByteArray()
                outputFile.writeBytes(compressedBytes)
            }
            return bitmap
        } catch (e: IOException) {
            e.printStackTrace()
            return null
        }
    }

    private fun downloadAndDecode(url: String): Bitmap? {
        // Usar OkHttp para descargar y BitmapFactory para decodificar
        // Esta es una simplificación; en la implementación real usaríamos OkHttp
        return null
    }

    fun invalidateNegative(artworkUrl: String) {
        val cacheFile = File(artworkCacheDir, getThumbKey(artworkUrl))
        if (cacheFile.exists()) {
            cacheFile.lastModified() // Marcar como negativo (giá ya expirado)
            cacheFile.delete()
        }
    }

    fun purgeOldEntries() {
        val dir = artworkCacheDir
        if (!dir.exists()) return

        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { file ->
            val lastModified = file.lastModified()
            val ageMs = now - lastModified
            val isNegative = ageMs > NEGATIVE_TTL_SECONDS * 1000
            val isOverSize = dir.length() > MAX_CACHE_SIZE_BYTES

            if (isNegative || isOverSize) {
                file.delete()
            }
        }
    }
}