package com.tagflow.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tagflow.domain.model.Track
import com.tagflow.ui.components.ArtworkThumbnail
import com.tagflow.ui.components.StatusPill
import com.tagflow.ui.components.TrackRow

@Composable
fun AlbumSection(
    album: AlbumGroup,
    expanded: Boolean,
    selectionMode: Boolean,
    selectedUris: Set<String>,
    onToggleExpanded: () -> Unit,
    onToggleAlbumSelection: () -> Unit,
    onSelectAlbum: () -> Unit,
    onAutoFixAlbum: () -> Unit,
    onTrackClick: (Track) -> Unit,
    onToggleTrackSelection: (Track) -> Unit,
    onEnterTrackSelection: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val allSelected = album.tracks.all { it.uri in selectedUris }
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selectionMode) {
                    Checkbox(
                        checked = allSelected,
                        onCheckedChange = { onToggleAlbumSelection() },
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                ArtworkThumbnail(
                    uri = album.representativeTrack.uri,
                    title = album.title,
                    modifier = Modifier.size(56.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = album.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = albumSubtitle(album),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Text(
                            text = trackCountLabel(album),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (album.missingTagsCount > 0) {
                            StatusPill(
                                text = "${album.missingTagsCount} sin tags",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = "Acciones del álbum"
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Seleccionar álbum") },
                            onClick = {
                                menuExpanded = false
                                onSelectAlbum()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("AutoFix del álbum") },
                            onClick = {
                                menuExpanded = false
                                onAutoFixAlbum()
                            }
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) {
                        Icons.Default.KeyboardArrowUp
                    } else {
                        Icons.Default.KeyboardArrowDown
                    },
                    contentDescription = if (expanded) {
                        "Contraer álbum"
                    } else {
                        "Expandir álbum"
                    },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (expanded) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
                album.tracks.forEachIndexed { index, track ->
                    TrackRow(
                        track = track,
                        selected = track.uri in selectedUris,
                        selectionMode = selectionMode,
                        onClick = {
                            if (selectionMode) {
                                onToggleTrackSelection(track)
                            } else {
                                onTrackClick(track)
                            }
                        },
                        onLongClick = if (selectionMode) {
                            null
                        } else {
                            { onEnterTrackSelection(track) }
                        }
                    )
                    if (index < album.tracks.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 84.dp, end = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                    }
                }
            }
        }
    }
}

private fun albumSubtitle(album: AlbumGroup): String =
    listOfNotNull(album.artist, album.year?.toString()).joinToString(" · ")

private fun trackCountLabel(album: AlbumGroup): String {
    val countLabel = if (album.trackCount == 1) "1 pista" else "${album.trackCount} pistas"
    val minutes = album.totalDurationMs / 60_000L
    return "$countLabel · $minutes min"
}
