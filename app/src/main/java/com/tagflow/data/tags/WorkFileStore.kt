package com.tagflow.data.tags

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tagflow.domain.audio.SidecarAccessException
import com.tagflow.domain.model.AudioFormat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject
import javax.inject.Singleton

data class WorkFileConfig(
    val maxFileBytes: Long = 100L * 1024L * 1024L,
    val bufferSize: Int = 64 * 1024,
    val minFreeBytes: Long = 8L * 1024L * 1024L
)

data class CopyMetrics(
    val bytesCopied: Long,
    val durationNanos: Long,
    val source: CopySource
) {
    enum class CopySource { WORKING_COPY, COPY_BACK }
}

@Singleton
class WorkFileStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val config: WorkFileConfig = WorkFileConfig()
) {
    private val workDir = File(context.cacheDir, "tag-engine").apply { mkdirs() }

    fun createWorkingCopy(uri: Uri): File = createWorkingCopyWithMetrics(uri).file

    fun createWorkingCopyWithMetrics(uri: Uri): CopyResult {
        cleanupStale()
        val metadata = queryMetadata(uri)
        val displayName = metadata.name ?: "audio"
        val format = AudioFormat.from(displayName, context.contentResolver.getType(uri))
        val extension = when {
            format.isSupported -> format.primaryExtension
            else -> displayName.substringAfterLast('.', "").takeIf { it.isNotBlank() }
        }
        if (metadata.size != null && workDir.usableSpace < metadata.size + config.minFreeBytes) {
            throw IOException("Espacio insuficiente en la caché para procesar el archivo.")
        }
        val temp = if (extension != null) {
            File.createTempFile("tf-", ".$extension", workDir)
        } else {
            File.createTempFile("tf-", null, workDir)
        }
        val start = System.nanoTime()
        var bytesCopied = 0L
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("No se pudo abrir el archivo de audio.")
        try {
            input.use { source ->
                copyToCacheFileAtomic(source, temp, config.bufferSize) { copied ->
                    bytesCopied = copied
                }
            }
        } catch (e: Exception) {
            temp.delete()
            throw e
        }
        val duration = System.nanoTime() - start
        validateSize(bytesCopied)
        return CopyResult(temp, CopyMetrics(bytesCopied, duration, CopyMetrics.CopySource.WORKING_COPY))
    }

    fun copyBack(uri: Uri, file: File) {
        copyBackWithMetrics(uri, file)
    }

    fun copyBackWithMetrics(uri: Uri, file: File): CopyMetrics {
        val backup = backupOriginalVerified(uri)
            ?: throw SidecarAccessException("No se pudo crear backup verificado del archivo original. Operación abortada para evitar truncado.")
        val start = System.nanoTime()
        var bytesCopied = 0L
        try {
            val output = openOutputStream(uri)
                ?: throw IOException("No se pudo abrir el archivo para guardar los cambios.")
            file.inputStream().use { source ->
                output.use { target ->
                    val buffer = ByteArray(config.bufferSize)
                    var read: Int
                    while (source.read(buffer).also { read = it } != -1) {
                        target.write(buffer, 0, read)
                        bytesCopied += read.toLong()
                    }
                }
            }
        } catch (error: Exception) {
            val restoreError = restoreOriginal(uri, backup)
            if (restoreError != null) {
                error.addSuppressed(restoreError)
            }
            throw error
        } finally {
            backup.delete()
        }
        val duration = System.nanoTime() - start
        return CopyMetrics(bytesCopied, duration, CopyMetrics.CopySource.COPY_BACK)
    }

    fun deleteWorkingCopy(file: File) {
        file.delete()
    }

    fun cleanupStale() {
        val cutoff = System.currentTimeMillis() - CACHE_MAX_AGE_MS
        workDir.listFiles()?.forEach { file ->
            val name = file.name.lowercase()
            val isStale = file.lastModified() < cutoff
            val isTmpOrBackup = name.startsWith("tf-") && (name.endsWith(".tmp") || name.contains("backup"))
            if (isStale || isTmpOrBackup) file.delete()
        }
    }

    private fun backupOriginalVerified(uri: Uri): File? {
        val backup = try {
            File.createTempFile("tf-backup-", ".tmp", workDir)
        } catch (_: Exception) {
            return null
        }
        var backedUp = false
        try {
            val metadata = queryMetadata(uri)
            val size = metadata.size
            if (size != null && size > 0 && workDir.usableSpace < size + config.minFreeBytes) {
                return null
            }
            val input = context.contentResolver.openInputStream(uri) ?: return null
            input.use { source ->
                copyToCacheFileAtomic(source, backup, config.bufferSize) { _ -> }
            }
            val originalSize = metadata.size ?: fileSizeOrNull(uri)
            val backupSize = backup.length()
            if (originalSize != null && originalSize != backupSize) {
                throw IOException("Backup size mismatch: expected $originalSize, got $backupSize")
            }
            backedUp = true
            return backup
        } catch (_: Exception) {
            return null
        } finally {
            if (!backedUp) backup.delete()
        }
    }

    private fun fileSizeOrNull(uri: Uri): Long? {
        return try {
            val metadata = queryMetadata(uri)
            metadata.size
        } catch (_: Exception) {
            null
        }
    }

    private fun restoreOriginal(uri: Uri, backup: File?): Throwable? {
        if (backup == null || !backup.exists()) return null
        return try {
            val primary = try {
                context.contentResolver.openOutputStream(uri, "wt")
            } catch (_: Exception) {
                null
            }
            val output = primary
                ?: openOutputStream(uri)
                ?: throw IOException("No se pudo reabrir el archivo para restaurar el original.")
            backup.inputStream().use { source ->
                output.use { target ->
                    val buffer = ByteArray(config.bufferSize)
                    var read: Int
                    while (source.read(buffer).also { read = it } != -1) {
                        target.write(buffer, 0, read)
                    }
                }
            }
            null
        } catch (error: Exception) {
            error
        }
    }

    private fun queryMetadata(uri: Uri): FileMetadata = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use FileMetadata(null, null)
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            FileMetadata(
                name = if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                    cursor.getString(nameIndex)
                } else {
                    null
                },
                size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    cursor.getLong(sizeIndex)
                } else {
                    null
                }
            )
        }
    }.getOrNull() ?: FileMetadata(null, null)

    private fun openOutputStream(uri: Uri): OutputStream? {
        var lastFailure: Exception? = null
        for (mode in listOf("rwt", "wt")) {
            try {
                context.contentResolver.openOutputStream(uri, mode)?.let { return it }
            } catch (error: Exception) {
                lastFailure = error
            }
        }
        try {
            context.contentResolver.openOutputStream(uri)?.let { return it }
        } catch (error: Exception) {
            lastFailure = error
        }
        lastFailure?.findSecurityException()?.let { throw it }
        return null
    }

    private fun Throwable.findSecurityException(): SecurityException? {
        var current: Throwable? = this
        var depth = 0
        while (current != null && depth < MAX_CAUSE_DEPTH) {
            if (current is SecurityException) return current
            current = current.cause
            depth++
        }
        return null
    }

    private fun validateSize(bytes: Long) {
        if (bytes > config.maxFileBytes) {
            throw IOException("Archivo supera el límite configurado de ${config.maxFileBytes} bytes.")
        }
    }

    private fun copyToCacheFileAtomic(
        source: java.io.InputStream,
        target: File,
        bufferSize: Int,
        onProgress: (Long) -> Unit
    ) {
        val tmpFile = File(target.parentFile, "${target.name}.tmp")
        var bytesCopied = 0L
        try {
            val buffer = ByteArray(bufferSize)
            tmpFile.outputStream().use { out ->
                var read: Int
                while (source.read(buffer).also { read = it } != -1) {
                    out.write(buffer, 0, read)
                    bytesCopied += read.toLong()
                    onProgress(bytesCopied)
                }
            }
            try {
                Files.move(
                    tmpFile.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: UnsupportedOperationException) {
                if (!tmpFile.renameTo(target)) {
                    throw IOException("Fallo al mover archivo temporal (renameTo falló).")
                }
            }
        } catch (e: Exception) {
            tmpFile.delete()
            throw e
        }
    }

    private data class FileMetadata(val name: String?, val size: Long?)
    private data class CopyResult(val file: File, val metrics: CopyMetrics)

    private companion object {
        const val CACHE_MAX_AGE_MS = 2L * 60L * 60L * 1000L
        const val MAX_CAUSE_DEPTH = 16
    }
}
