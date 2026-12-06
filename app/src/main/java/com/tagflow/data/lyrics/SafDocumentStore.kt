package com.tagflow.data.lyrics

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.tagflow.domain.audio.SidecarAccessException
import com.tagflow.domain.model.LyricsFolderIndex
import com.tagflow.domain.model.LyricsFormat
import com.tagflow.domain.model.SidecarLyrics
import com.tagflow.domain.model.StorageFolder
import com.tagflow.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.OutputStream
import java.io.Reader
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

@Singleton
class SafDocumentStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository
) {
    private val resolver = context.contentResolver
    private val childrenCache = ConcurrentHashMap<String, List<DocumentFile>>()

    suspend fun attachTree(uri: Uri) {
        val readWriteFlags =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            resolver.takePersistableUriPermission(uri, readWriteFlags)
        } catch (_: SecurityException) {
            resolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        settingsRepository.setSafTreeUri(uri.toString())
        childrenCache.clear()
    }

    suspend fun clearTree() {
        val uri = settingsRepository.safTreeUri.first()
            ?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (uri != null) {
            runCatching {
                resolver.releasePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
        }
        settingsRepository.setSafTreeUri(null)
        childrenCache.clear()
    }

    suspend fun activeTreeInfo(): StorageFolder? {
        val uriString = settingsRepository.safTreeUri.first() ?: return null
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        if (!hasReadPermission(uri)) return null
        val document = runCatching { DocumentFile.fromTreeUri(context, uri) }.getOrNull()
        return StorageFolder(
            uri = uriString,
            name = document?.name?.takeIf { it.isNotBlank() } ?: "Carpeta de música",
            canWrite = hasWritePermission(uri)
        )
    }

    fun treeName(uri: Uri): String? =
        runCatching { DocumentFile.fromTreeUri(context, uri)?.name }.getOrNull()

    suspend fun indexLyrics(folders: Set<String>): LyricsFolderIndex =
        withContext(Dispatchers.IO) {
            val root = activeRoot() ?: return@withContext LyricsFolderIndex.Empty
            val rootName = root.name
            val result = LinkedHashMap<String, Map<String, SidecarLyrics>>()
            for (folder in folders) {
                yield()
                val key = normalizeFolder(folder)
                if (result.containsKey(key)) continue
                val directory = resolveFolder(root, rootName, folder) ?: continue
                val entries = listChildren(directory).mapNotNull { child ->
                    val name = child.name ?: return@mapNotNull null
                    val lowerName = name.lowercase(Locale.ROOT)
                    val format = when {
                        lowerName.endsWith(".lrc") -> LyricsFormat.LRC
                        lowerName.endsWith(".txt") -> LyricsFormat.TXT
                        else -> null
                    } ?: return@mapNotNull null
                    lowerName to SidecarLyrics(
                        uri = child.uri.toString(),
                        displayName = name,
                        format = format
                    )
                }.toMap()
                result[key] = entries
            }
            LyricsFolderIndex(result)
        }

    suspend fun findSidecar(
        relativePath: String,
        displayName: String
    ): SidecarLyrics? = withContext(Dispatchers.IO) {
        val root = activeRoot() ?: return@withContext null
        val directory = resolveFolder(root, root.name, relativePath)
            ?: return@withContext null
        val base = displayName.substringBeforeLast('.').lowercase(Locale.ROOT)
        listChildren(directory).firstOrNull {
            it.name?.lowercase(Locale.ROOT) == "$base.lrc"
        }?.let { return@withContext it.toSidecar(LyricsFormat.LRC) }
        listChildren(directory).firstOrNull {
            it.name?.lowercase(Locale.ROOT) == "$base.txt"
        }?.let { return@withContext it.toSidecar(LyricsFormat.TXT) }
        null
    }

    suspend fun readSidecarText(uri: Uri): String? = withContext(Dispatchers.IO) {
        resolver.openInputStream(uri)?.use { stream ->
            stream.bufferedReader(Charsets.UTF_8).use { reader ->
                reader.readLimited(MAX_LYRICS_CHARS)
            }
        }
    }

    suspend fun writeSidecar(
        relativePath: String,
        displayName: String,
        content: String,
        format: LyricsFormat
    ): SidecarLyrics = withContext(Dispatchers.IO) {
        val root = activeRoot()
            ?: throw SidecarAccessException(
                "Elegí la carpeta de música en Ajustes para guardar letras."
            )
        val directory = resolveFolder(root, root.name, relativePath)
            ?: throw SidecarAccessException(
                "No se encontró la carpeta de la canción dentro del acceso concedido."
            )
        val base = displayName.substringBeforeLast('.')
        val lowerBase = base.lowercase(Locale.ROOT)
        val preferredName = "$base.${format.extension}"
        // Refrescar antes de decidir: el sidecar pudo crearse fuera de la app.
        childrenCache.remove(directory.uri.toString())
        val siblings = listChildren(directory).filter { child ->
            val name = child.name?.lowercase(Locale.ROOT) ?: return@filter false
            name == "$lowerBase.lrc" || name == "$lowerBase.txt"
        }
        val existing = siblings.firstOrNull { child ->
            child.name?.lowercase(Locale.ROOT) == preferredName.lowercase(Locale.ROOT)
        }
        val created = existing == null
        val target = existing ?: createLyricsDocument(directory, preferredName)
            ?: throw SidecarAccessException(
                "El proveedor de archivos no permitió crear el archivo de letra."
            )
        val targetUri = target.uri
        val backup = if (created) null else readSidecarBackup(targetUri)
        try {
            writeSidecarContent(targetUri, content)
        } catch (error: Exception) {
            // No dejar un sidecar vacío si la escritura falló a mitad de camino.
            if (created) {
                runCatching { target.delete() }
            } else if (backup != null) {
                val restoreError = runCatching {
                    writeSidecarContent(targetUri, backup)
                }.exceptionOrNull()
                if (restoreError != null) {
                    error.addSuppressed(restoreError)
                    childrenCache.remove(directory.uri.toString())
                    throw SidecarAccessException(
                        "La escritura falló y no se pudo restaurar la letra original.",
                        error
                    )
                }
            }
            childrenCache.remove(directory.uri.toString())
            throw error
        }
        // Un tema debe tener un solo sidecar: recién con la escritura exitosa se borra el anterior.
        siblings.filter { child -> child.uri != targetUri }.forEach { child ->
            runCatching { child.delete() }
        }
        childrenCache.remove(directory.uri.toString())
        SidecarLyrics(
            uri = targetUri.toString(),
            displayName = target.name ?: preferredName,
            format = format
        )
    }

    suspend fun deleteSidecar(sidecar: SidecarLyrics) = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(sidecar.uri) }.getOrNull()
        if (uri != null) {
            val document = runCatching { DocumentFile.fromSingleUri(context, uri) }.getOrNull()
            runCatching { document?.delete() }
        }
        // El listado cacheado de la carpeta ya no refleja el archivo borrado.
        childrenCache.clear()
    }

    private fun writeSidecarContent(uri: Uri, content: String) {
        openSidecarOutput(uri).bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write(content)
        }
    }

    private fun openSidecarOutput(uri: Uri): OutputStream {
        val output = (try {
            resolver.openOutputStream(uri, "wt")
        } catch (_: Exception) {
            null
        }) ?: resolver.openOutputStream(uri)
        return output ?: throw SidecarAccessException(
            "No se pudo abrir el archivo de letra para escritura."
        )
    }

    private fun readSidecarBackup(uri: Uri): String {
        val input = try {
            resolver.openInputStream(uri)
        } catch (error: Exception) {
            throw SidecarAccessException(
                "No se pudo respaldar la letra existente antes de escribir.",
                error
            )
        } ?: throw SidecarAccessException(
            "No se pudo respaldar la letra existente antes de escribir."
        )
        return try {
            input.bufferedReader(Charsets.UTF_8).use { reader -> reader.readText() }
        } catch (error: Exception) {
            throw SidecarAccessException(
                "No se pudo respaldar la letra existente antes de escribir.",
                error
            )
        }
    }

    private suspend fun activeRoot(): DocumentFile? {
        val uriString = settingsRepository.safTreeUri.first() ?: return null
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        if (!hasReadPermission(uri)) return null
        return runCatching { DocumentFile.fromTreeUri(context, uri) }.getOrNull()
    }

    private fun createLyricsDocument(
        directory: DocumentFile,
        fileName: String
    ): DocumentFile? {
        val createdUri = runCatching {
            DocumentsContract.createDocument(
                resolver,
                directory.uri,
                "application/octet-stream",
                fileName
            )
        }.getOrNull() ?: return null
        var document = DocumentFile.fromSingleUri(context, createdUri)
        if (document?.name != fileName) {
            val renamedUri = runCatching {
                DocumentsContract.renameDocument(resolver, createdUri, fileName)
            }.getOrNull()
            if (renamedUri != null) {
                document = DocumentFile.fromSingleUri(context, renamedUri)
            }
        }
        childrenCache.remove(directory.uri.toString())
        if (document?.name != fileName) {
            runCatching { document?.delete() }
            return null
        }
        return document
    }

    private fun resolveFolder(
        root: DocumentFile,
        rootName: String?,
        relativePath: String
    ): DocumentFile? {
        val segments = relativePath.trim('/')
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (segments.isEmpty()) return root
        val candidates = buildList {
            if (rootName != null) {
                segments.forEachIndexed { index, segment ->
                    if (segment.equals(rootName, ignoreCase = true)) {
                        add(segments.drop(index + 1))
                    }
                }
            }
            add(segments)
        }.distinct()
        for (candidate in candidates) {
            var current = root
            var failed = false
            for (segment in candidate) {
                val child = findChild(current, segment)
                if (child == null) {
                    failed = true
                    break
                }
                current = child
            }
            if (!failed) return current
        }
        return null
    }

    private fun findChild(parent: DocumentFile, name: String): DocumentFile? =
        listChildren(parent).firstOrNull { child ->
            child.isDirectory && child.name?.equals(name, ignoreCase = true) == true
        }

    private fun listChildren(directory: DocumentFile): List<DocumentFile> =
        childrenCache.getOrPut(directory.uri.toString()) {
            runCatching { directory.listFiles().toList() }.getOrDefault(emptyList())
        }

    private fun hasReadPermission(uri: Uri): Boolean =
        resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }

    private fun hasWritePermission(uri: Uri): Boolean =
        resolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }

    private fun DocumentFile.toSidecar(format: LyricsFormat): SidecarLyrics =
        SidecarLyrics(
            uri = uri.toString(),
            displayName = name ?: "letra.${format.extension}",
            format = format
        )

    private fun normalizeFolder(path: String): String =
        path.trim('/').lowercase(Locale.ROOT)

    private fun Reader.readLimited(maxChars: Int): String {
        val buffer = CharArray(8192)
        val builder = StringBuilder()
        var total = 0
        while (total < maxChars) {
            val read = read(buffer)
            if (read <= 0) break
            val take = minOf(read, maxChars - total)
            builder.append(buffer, 0, take)
            total += take
        }
        return builder.toString()
    }

    private companion object {
        const val MAX_LYRICS_CHARS = 1_000_000
    }
}
