package com.tagflow.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tagflow.domain.model.Lyrics
import com.tagflow.domain.model.LyricsFormat
import com.tagflow.domain.model.LyricsSource
import com.tagflow.domain.model.TagCompleteness
import com.tagflow.domain.model.Track
import com.tagflow.domain.model.TrackDetails
import com.tagflow.ui.library.LibraryUiState
import com.tagflow.ui.util.formatBytes
import com.tagflow.ui.util.formatDuration

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackDetailsSheet(
    state: LibraryUiState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onEdit: (Track) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        val details = state.details
        val detailsError = state.detailsError
        when {
            state.isDetailsLoading -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Leyendo metadatos del archivo…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            detailsError != null -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = detailsError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(12.dp))
                Row {
                    TextButton(onClick = onDismiss) { Text("Cerrar") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = onRetry) { Text("Reintentar") }
                }
            }

            details != null -> DetailsContent(details = details, onEdit = onEdit)

            else -> Spacer(Modifier.height(48.dp))
        }
    }
}

@Composable
private fun DetailsContent(
    details: TrackDetails,
    onEdit: (Track) -> Unit
) {
    val track = details.track
    val tags = details.tags
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 32.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ArtworkThumbnail(
                uri = track.uri,
                title = track.displayTitle,
                modifier = Modifier.size(112.dp)
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.displayTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.displayArtist,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPill(
                        text = track.format.name,
                        color = MaterialTheme.colorScheme.primary
                    )
                    val completeness = track.tagCompleteness
                    StatusPill(
                        text = when (completeness) {
                            TagCompleteness.COMPLETE -> "Tags completos"
                            TagCompleteness.PARTIAL -> "Tags parciales"
                            TagCompleteness.MISSING -> "Sin tags"
                        },
                        color = when (completeness) {
                            TagCompleteness.COMPLETE -> MaterialTheme.colorScheme.primary
                            TagCompleteness.PARTIAL -> MaterialTheme.colorScheme.secondary
                            TagCompleteness.MISSING -> MaterialTheme.colorScheme.error
                        }
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { onEdit(track) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Editar etiquetas")
        }

        SectionTitle("Metadatos")
        val metadata = buildList {
            add("Archivo" to track.displayName)
            add("Título" to (tags.title ?: "Sin dato"))
            add("Artista" to (tags.artist ?: "Sin dato"))
            add("Álbum" to (tags.album ?: "Sin dato"))
            tags.albumArtist?.let { add("Artista del álbum" to it) }
            tags.year?.let { add("Año" to it.toString()) }
            tags.genre?.let { add("Género" to it) }
            val trackLabel = buildTrackLabel(tags.trackNumber, tags.trackTotal)
            trackLabel?.let { add("Pista" to it) }
            val discLabel = buildTrackLabel(tags.discNumber, tags.discTotal)
            discLabel?.let { add("Disco" to it) }
            tags.comment?.let { add("Comentario" to it) }
        }
        metadata.forEach { (label, value) ->
            InfoRow(label = label, value = value)
        }

        SectionTitle("Técnico")
        val technical = details.technical
        InfoRow("Formato", technical.format.name)
        InfoRow("Duración", formatDuration(technical.durationMs))
        technical.bitrateKbps?.let { InfoRow("Bitrate", "$it kbps") }
        technical.sampleRateHz?.let { InfoRow("Frecuencia", "$it Hz") }
        technical.channels?.let { InfoRow("Canales", it.toString()) }
        technical.codec?.let { InfoRow("Códec", it) }
        InfoRow("Tamaño", formatBytes(technical.sizeBytes))
        InfoRow("Ruta", track.relativePath.ifBlank { "Almacenamiento" })

        SectionTitle("Letra")
        val lyrics = details.lyrics
        if (lyrics == null) {
            Text(
                text = "Sin letra asociada. Agregá un archivo .lrc o .txt con el mismo " +
                    "nombre que la canción en la misma carpeta.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LyricsPreview(lyrics)
        }
    }
}

@Composable
private fun LyricsPreview(lyrics: Lyrics) {
    val source = when (lyrics.source) {
        LyricsSource.SIDECAR -> "Archivo externo"
        LyricsSource.EMBEDDED -> "Etiqueta embebida"
        LyricsSource.LRCLIB -> "LRCLIB"
        LyricsSource.MANUAL -> "Manual"
        LyricsSource.AI_ASSISTED -> "Asistida por IA"
    }
    val format = when {
        lyrics.isSynced -> "LRC sincronizada"
        lyrics.format == LyricsFormat.LRC -> "LRC sin tiempos"
        else -> "Texto plano"
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StatusPill(text = source, color = MaterialTheme.colorScheme.tertiary)
        StatusPill(text = format, color = MaterialTheme.colorScheme.primary)
    }
    Spacer(Modifier.height(8.dp))
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = lyrics.raw.trim().take(4_000),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = if (lyrics.isSynced) FontFamily.Monospace else FontFamily.Default,
            modifier = Modifier.padding(12.dp)
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Spacer(Modifier.height(20.dp))
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary
    )
    HorizontalDivider(modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(120.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

private fun buildTrackLabel(number: Int?, total: Int?): String? = when {
    number != null && total != null -> "$number / $total"
    number != null -> number.toString()
    else -> null
}
