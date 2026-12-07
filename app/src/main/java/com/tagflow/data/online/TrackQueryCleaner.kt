package com.tagflow.data.online

import com.tagflow.domain.model.Track
import java.text.Normalizer
import java.util.Locale

object TrackQueryCleaner {

    // --- Nuevas expresiones regulares para los patrones observados ---

    /** Quita calidad/bitrate embebida: MP3_128K, MP3_160K, M4A_128 K, (MP3_160K), 320kbps */
    private val qualitySuffixRegex = Regex(
        """[\(\[]?\s*(?:mp3|m4a|aac|flac|ogg)?[_\-\s]*(?:96|128|160|192|256|320)[_\-\s]?k(?:bps)?\s*[\)\]]?""",
        RegexOption.IGNORE_CASE
    )

    /** Quita sufijo "(1)", "(2)" etc. que indican pistas múltiples/descargas */
    private val trackNumberSuffixRegex = Regex("""\s*[\(\[]\s*\d+\s*[\)\]]\s*""", RegexOption.IGNORE_CASE)

    /** Quita prefijo de fecha tipo AUD-20231206- o 20231206- */
    private val datePrefixRegex = Regex("""^(?:AUD[-_]?)?\d{8}[-_]?\s*""", RegexOption.IGNORE_CASE)

    /** Quita puntos suspensivos "..." que aparecen por corte en nombres truncados */
    private val ellipsisRegex = Regex("""\s*\.\s*\.\s*\.\s*""", RegexOption.IGNORE_CASE)

    /** Normaliza "&" rodeado de espacios a " y " para búsquedas consistentes */
    private val normalizeAmpersandRegex = Regex("""\s*[&]\s*""", RegexOption.IGNORE_CASE)

    /** Reemplaza múltiples espacios por uno solo (ya existía, pero ahora se usa al final) */
    private val normalizeSpacesRegex = Regex("""\s+""", RegexOption.IGNORE_CASE)

    // Expresiones que ya existían y mantenemos:
    private val trackPrefixRegex = Regex("""^(\d{1,2}[-.\s]|track\s*\d{1,2}[-.\s])""", RegexOption.IGNORE_CASE)
    private val suffixRegex = Regex("""\s*[\(\[]\s*(official|lyric|video|remaster|remastered|feat|ft|prod|featuring)\s*[\)\]]""", RegexOption.IGNORE_CASE)
    private val extensionRegex = Regex("""\.(mp3|m4a|ogg|wav|flac)$""", RegexOption.IGNORE_CASE)
    private val parenthesisContentRegex = Regex("""\s*[\(\[].*?[\)\]]\s*""", RegexOption.IGNORE_CASE)

    fun cleanTitle(track: Track): String? {
        val raw = track.title?.takeIf { it.isNotBlank() } ?: track.displayName
        return cleanQuery(raw)
    }

    /** Improved: separa artistas con "&" y los normaliza */
    fun cleanArtist(track: Track): String? {
        val artist = track.artist?.takeIf { 
            it.isNotBlank() && it != "Artista desconocido" && it != "Artista" 
        }
        if (artist == null) return null
        // Normalizar "&" a " y " para consistencia en búsquedas
        val normalized = normalizeAmpersandRegex.replace(artist, " y ")
        return normalized.trim()
    }

    fun cleanAlbum(track: Track): String? {
        return track.album?.takeIf { it.isNotBlank() }
    }

    /** Mantiene la lógica original pero ahora el artista no duplica si ya está en el título */
    fun searchTerm(track: Track): String {
        val title = cleanTitle(track) ?: track.displayName
        val artist = cleanArtist(track)
        if (artist != null && artist.isNotBlank()) {
            // Si el título ya contiene el artista (por " - "), no lo duplicamos
            val titleLower = title.toLowerCase(Locale.ROOT)
            val artistLower = artist.toLowerCase(Locale.ROOT)
            if (!titleLower.contains(artistLower)) {
                return "$title $artist"
            }
            return title
        }
        return title
    }

    /** Tokens del artista para matching fino */
    fun artistTokens(artist: String): List<String> {
        val normalized = normalizeAndRemoveTokens(artist)
        return normalized.split(" ").filter { it.isNotBlank() }
    }

    /** Key de álbum: artista - álbum normalizado */
    fun albumKey(track: Track): String {
        val album = cleanAlbum(track)?.takeIf { it.isNotBlank() } ?: return ""
        val artist = cleanArtist(track)?.takeIf { it.isNotBlank() } ?: ""
        return "$artist - $album".normalizeNormalize()
    }

    /** Key de pista: artista - título normalizado */
    fun trackKey(track: Track): String {
        val title = cleanTitle(track)?.takeIf { it.isNotBlank() } ?: ""
        val artist = cleanArtist(track)?.takeIf { it.isNotBlank() } ?: ""
        return "$artist - $title".normalizeNormalize()
    }

    /** Normalización NFD + quita tilde + lowercase + quita tokens basura */
    private fun String.normalizeNormalize(): String {
        val nfd = Normalizer.normalize(this, Normalizer.Form.NFD)
        return nfd.replace(Regex("\\p{Mn}+"), "").toLowerCase(Locale.ROOT)
    }

    /** Quita tokens basura de un nombre de artista: paréntesis, extensión, sufijos, calidad, fecha, "..." */
    private fun normalizeAndRemoveTokens(raw: String): String {
        var result = raw
        // 1. Quitar contenido entre paréntesis/corchetes [opcional]
        result = parenthesisContentRegex.replace(result, " ")
        // 2. Quitar extensión de archivo
        result = extensionRegex.replace(result, " ")
        // 3. Quitar calidad/bitrate (128K, 160K, kbps, K, VBR, HQ, LO)
        result = qualitySuffixRegex.replace(result, " ")
        // 4. Quitar sufijo (1), (2) etc.
        result = trackNumberSuffixRegex.replace(result, " ")
        // 5. Quitar prefijo de fecha AUD-YYYYMMDD- o similar
        result = datePrefixRegex.replace(result, " ")
        // 6. Quitar puntos suspensivos "..." ( corte de nombre )
        result = ellipsisRegex.replace(result, " ")
        // 7. Normalizar "&" a " y "
        result = normalizeAmpersandRegex.replace(result, " y ")
        // 8. Reemplazar múltiples espacios por uno solo y trim
        result = result.replace(normalizeSpacesRegex, " ").trim()
        return result.takeIf { it.isNotBlank() } ?: raw
    }

    /** Limpia una query completa desde un nombre de archivo crudo */
    private fun cleanQuery(raw: String): String {
        var result = raw
        // 1. Normalizar a NFD, quitar tilde, lowercase ROOT
        result = Normalizer.normalize(result, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").toLowerCase(Locale.ROOT)
        // 2. Quitar extensión
        result = extensionRegex.replace(result, " ")
        // 3. Quitar sufijo de oficial/lyric/video/remaster/feat/etc.
        result = suffixRegex.replace(result, " ")
        // 4. Quitar prefijo numérico de pista 01 - / track 1 -
        result = trackPrefixRegex.replace(result, " ")
        // 5. Quitar paréntesis/corchetes (incluye "(1)", "(MP3_160K)")
        result = parenthesisContentRegex.replace(result, " ")
        // 6. Quitar calidad/bitrate suelta fuera de paréntesis
        result = qualitySuffixRegex.replace(result, " ")
        // 7. Quitar prefijo de fecha AUD-YYYYMMDD-
        result = datePrefixRegex.replace(result, " ")
        // 8. Quitar puntos suspensivos por nombres truncados
        result = ellipsisRegex.replace(result, " ")
        // 9. Reemplazar múltiples espacios por uno solo y trim final
        result = result.replace(normalizeSpacesRegex, " ").trim()
        return result.takeIf { it.isNotBlank() } ?: raw
    }
}

/** Normaliza a NFC (forma canónica compuesta) para comparar con las APIs. */
internal fun String.normalizeNFC(): String = Normalizer.normalize(this, Normalizer.Form.NFC)
