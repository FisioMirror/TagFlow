package com.tagflow.data.history

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import dagger.hilt.android.qualifiers.ApplicationContext

@Singleton
class HistoryArtifactStore @Inject constructor(
    @ApplicationContext context: Context
) : this(File(context.filesDir, "history_artifacts")) {

    constructor(artifactsDir: File) {
        this.artifactsDir = artifactsDir.apply { mkdirs() }
    }

    private val artifactsDir: File

    fun store(bytes: ByteArray): String {
        val hash = computeHash(bytes)
        val file = File(artifactsDir, hash)
        if (!file.exists()) {
            writeFileAtomically(file, bytes)
        }
        return hash
    }

    fun retrieve(hash: String): ByteArray? {
        val file = File(artifactsDir, hash)
        if (!file.exists()) return null
        return try {
            FileInputStream(file).use { it.readAllBytes() }
        } catch (_: Exception) {
            null
        }
    }

    fun deleteUnreferenced(usedHashes: Set<String>) {
        val allFiles = artifactsDir.listFiles() ?: return
        for (file in allFiles) {
            if (file.name !in usedHashes) {
                file.delete()
            }
        }
    }

    private fun computeHash(bytes: ByteArray): String {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val hashBytes = digest.digest(bytes)
            hashBytes.joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            throw RuntimeException("Failed to compute SHA-256 hash", e)
        }
    }

    private fun writeFileAtomically(file: File, bytes: ByteArray) {
        val tempFile = File(artifactsDir, "${file.name}.tmp")
        try {
            FileOutputStream(tempFile).use { output ->
                output.write(bytes)
                output.flush()
                output.fd.sync()
            }
            tempFile.renameTo(file)
        } finally {
            if (tempFile.exists()) tempFile.delete()
        }
    }
}