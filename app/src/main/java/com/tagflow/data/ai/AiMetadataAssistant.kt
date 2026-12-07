package com.tagflow.data.ai

import com.tagflow.domain.model.OnlineMetadata
import com.tagflow.domain.model.Track
import javax.inject.Inject
import org.json.JSONException
import org.json.JSONObject

class AiMetadataAssistant @Inject constructor(
    private val client: NvidiaAiClient
) {

    suspend fun suggestMetadata(
        apiKey: String,
        model: String?,
        track: Track,
        currentTitle: String?,
        currentArtist: String?,
        currentAlbum: String?,
        currentAlbumArtist: String?,
        currentYear: Int?,
        currentGenre: String?,
        onlineCandidates: List<OnlineMetadata>? = null
    ): Result<OnlineMetadata> {
        if (apiKey.isBlank()) {
            return Result.failure(
                AiException("No hay API key de NVIDIA configurada en Ajustes.")
            )
        }

        val model = model?.takeIf { it.isNotBlank() } ?: "meta/llama-3.1-70b-instruct"

        val onlineSummary = onlineCandidates?.takeIf { it.isNotEmpty() }
            ?.map { candidate ->
                "- ${candidate.source}: \"${candidate.title?.orEmpty()}\" / ${candidate.artist?.orEmpty()}" +
                    "/ ${candidate.album?.orEmpty()}" +
                    "${candidate.year?.let { " / $it" } ?: ""}" +
                    "${candidate.confidence?.let { " / score ${it.toInt()}" } ?: ""}"
            }?.joinToString("\n") ?: ""

        val prompt = buildPrompt(
            track, currentTitle, currentArtist, currentAlbum, currentAlbumArtist,
            currentYear, currentGenre, onlineSummary
        )

        val chatResult = client.chat(
            apiKey = apiKey,
            model = model,
            systemPrompt = SYSTEM_PROMPT,
            userPrompt = prompt
        )

        val response = chatResult.getOrNull() ?: return Result.failure(
            AiException("NVIDIA AI no devolvió contenido.")
        )

        val content = response.content
        if (content.isNullOrBlank()) {
            return Result.failure(AiException("NVIDIA AI devolvió una respuesta vacía."))
        }

        return Result.success(parseMetadata(content))
    }

    private fun buildPrompt(
        track: Track,
        currentTitle: String?,
        currentArtist: String?,
        currentAlbum: String?,
        currentAlbumArtist: String?,
        currentYear: Int?,
        currentGenre: String?,
        onlineSummary: String?
    ): String {
        val sb = StringBuilder()
        sb.append("Eres un asistente que corrige metadatos de canciones. Responde ÚNICAMENTE con un objeto JSON válido, sin texto antes ni después.\n")
        sb.append("Campos: title, artist, album, albumArtist, year (número o null), genre (string o null).\n")
        sb.append("Usa null si no estás seguro de un campo. No inventes datos.\n\n")
        sb.append("Canción actual en el dispositivo:\n")
        sb.append("- Título actual: ${currentTitle.orEmpty()}\n")
        sb.append("- Artista actual: ${currentArtist.orEmpty()}\n")
        sb.append("- Álbum actual: ${currentAlbum.orEmpty()}\n")
        sb.append("- Artista del álbum actual: ${currentAlbumArtist.orEmpty()}\n")
        sb.append("- Año actual: ${currentYear ?: "null"}\n")
        sb.append("- Género actual: ${currentGenre.orEmpty()}\n")
        sb.append("- Nombre de archivo: ${track.displayName}\n")
        sb.append("- Duración (ms): ${track.durationMs}\n")
        if (!onlineSummary.isNullOrBlank()) {
            sb.append("- Candidatos online:\n")
            sb.append("$onlineSummary\n")
        }
        sb.append("\nDevuelve solo el JSON con los metadatos corregidos.")
        return sb.toString()
    }

    internal fun parseMetadata(content: String): OnlineMetadata {
        val json = extractJsonObject(content)
        return OnlineMetadata(
            title = safeString(json, "title"),
            artist = safeString(json, "artist"),
            album = safeString(json, "album"),
            albumArtist = safeString(json, "albumArtist"),
            year = safeInt(json, "year"),
            genre = safeString(json, "genre"),
            trackNumber = null,
            trackTotal = null,
            discNumber = null,
            discTotal = null,
            source = "NVIDIA AI",
            confidence = confidenceFromJson(json)
        )
    }

    private fun confidenceFromJson(json: JSONObject): Float {
        val raw = json.optString("confidence", "").trim()
        return raw.takeIf { it.isNotBlank() }?.toFloatOrNull() ?: 0.5f
    }

    internal fun extractJsonObject(content: String): JSONObject {
        val trimmed = content.trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start == -1 || end == -1 || end <= start) {
            throw AiException("NVIDIA AI no devolvió un JSON válido: $content")
        }
        val jsonText = trimmed.substring(start, end + 1)
        return try {
            JSONObject(jsonText)
        } catch (e: JSONException) {
            throw AiException("NVIDIA AI devolvió JSON inválido: $content", e)
        }
    }

    internal fun safeString(json: JSONObject, key: String): String? {
        if (json.isNull(key)) return null
        return json.optString(key, "").trim().ifBlank { null }
    }

    internal fun safeInt(json: JSONObject, key: String): Int? {
        if (json.isNull(key)) return null
        return json.optString(key, "").trim().toIntOrNull()
    }

    private companion object {
        val SYSTEM_PROMPT = """
            Eres un asistente experto en metadatos de música. Tu tarea es devolver ÚNICAMENTE un objeto JSON
            con los campos title, artist, album, albumArtist, year (número entero o null) y genre (string o null).
            No agregues explicaciones, ni markdown, ni texto fuera del JSON. Usa null cuando no estés seguro.
            No inventes datos que no puedas deducir de la canción dada.
            """.trimIndent()
    }
}