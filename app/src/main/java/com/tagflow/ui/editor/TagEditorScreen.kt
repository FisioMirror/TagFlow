package com.tagflow.ui.editor

import android.app.Activity
import android.graphics.BitmapFactory
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tagflow.core.permissions.AudioPermissions
import com.tagflow.domain.model.CoverCandidate
import com.tagflow.domain.model.LyricsTarget
import com.tagflow.domain.model.OnlineMetadata
import com.tagflow.domain.model.TagField
import com.tagflow.domain.model.TagHistoryEntry
import com.tagflow.domain.model.Track
import com.tagflow.ui.components.ArtworkThumbnail
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagEditorScreen(
    onBack: () -> Unit,
    viewModel: TagEditorViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var revertEntry by remember { mutableStateOf<TagHistoryEntry?>(null) }

    val coverPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.chooseCover(uri)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.retryPendingSave()
        } else {
            viewModel.onPermissionDenied()
        }
    }
    val legacyWritePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.save()
        } else {
            viewModel.onPermissionDenied()
        }
    }
    val requestSave: () -> Unit = {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            !AudioPermissions.isWriteGranted(context)
        ) {
            legacyWritePermissionLauncher.launch(AudioPermissions.writePermission)
        } else {
            viewModel.save()
        }
    }

    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.consumeMessage()
        }
    }

    LaunchedEffect(state.pendingIntentSender) {
        val sender = state.pendingIntentSender ?: return@LaunchedEffect
        permissionLauncher.launch(IntentSenderRequest.Builder(sender).build())
        viewModel.consumePermission()
    }

    val handleBack: () -> Unit = {
        if (!state.isSaving) {
            if (state.hasChanges) {
                viewModel.requestDiscard()
            } else {
                onBack()
            }
        }
    }

    // Consume siempre el back: durante el guardado no debe cerrarse la pantalla.
    BackHandler(onBack = handleBack)

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = handleBack,
                        enabled = !state.isSaving
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ArrowBack,
                            contentDescription = "Volver"
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "Editar etiquetas",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = state.track?.displayTitle ?: "Cargando pista…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when {
            state.isLoading -> LoadingEditor(modifier = Modifier.padding(padding))

            state.track == null -> LoadError(
                message = state.error ?: "No se pudo abrir la pista.",
                onRetry = viewModel::retry,
                onBack = onBack,
                modifier = Modifier.padding(padding)
            )

            else -> EditorContent(
                state = state,
                onFieldChange = viewModel::updateField,
                onCoverPick = { coverPicker.launch(arrayOf("image/*")) },
                onCoverRemove = viewModel::removeCover,
                onLyricsChange = viewModel::updateLyrics,
                onLyricsTargetChange = viewModel::selectLyricsTarget,
                onSearchOnlineLyrics = viewModel::searchOnlineLyrics,
                onSearchOnlineArtwork = viewModel::searchOnlineArtwork,
                onSearchOnlineMetadata = viewModel::searchOnlineMetadata,
                onSearchOnlineArtworkCandidates = viewModel::searchOnlineArtworkCandidates,
                onSelectArtworkCandidate = viewModel::selectArtworkCandidate,
                onClearArtworkCandidates = viewModel::clearArtworkCandidates,
                onTriggerAIFallback = viewModel::triggerAIFallback,
                onApplyAiSuggestion = viewModel::applyAiSuggestion,
                onDismissAiSuggestion = viewModel::dismissAiSuggestion,
                onSave = viewModel::save,
                onRevert = viewModel::revert,
                onDiscard = viewModel::dismissDiscard,
                onDismissError = viewModel::dismissError,
                onRequestDiscard = viewModel::requestDiscard,
                onDismissDiscard = viewModel::dismissDiscard,
                onBack = handleBack,
                modifier = Modifier.padding(padding)
            )
        }
    }
}

@Composable
private fun LoadingEditor(modifier: Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun LoadError(
    message: String,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(text = message, style = MaterialTheme.typography.bodyLarge)
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                TextButton(onClick = onRetry) {
                    Text("Reintentar")
                }
                TextButton(onClick = onBack) {
                    Text("Volver")
                }
            }
        }
    }
}

@Composable
private fun EditorContent(
    state: TagEditorUiState,
    onFieldChange: (TagField, String) -> Unit,
    onCoverPick: () -> Unit,
    onCoverRemove: () -> Unit,
    onLyricsChange: (String) -> Unit,
    onLyricsTargetChange: (LyricsTarget) -> Unit,
    onSearchOnlineLyrics: () -> Unit,
    onSearchOnlineArtwork: () -> Unit,
    onSearchOnlineArtworkCandidates: () -> Unit,
    onSelectArtworkCandidate: (CoverCandidate) -> Unit,
    onClearArtworkCandidates: () -> Unit,
    onSearchOnlineMetadata: () -> Unit,
    onTriggerAIFallback: (Track) -> Unit,
    onApplyAiSuggestion: () -> Unit,
    onDismissAiSuggestion: () -> Unit,
    onSave: () -> Unit,
    onRevert: (Long) -> Unit,
    onDiscard: () -> Unit,
    onDismissError: () -> Unit,
    onRequestDiscard: () -> Unit,
    onDismissDiscard: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        CoverSection(
            state = state,
            onPickCover = onCoverPick,
            onRemoveCover = onCoverRemove,
            onSearchOnline = onSearchOnlineArtwork,
            onSearchOnlineCandidates = onSearchOnlineArtworkCandidates,
            onSelectCandidate = onSelectArtworkCandidate,
            onClearCandidates = onClearArtworkCandidates,
            onAISuggestion = { state.track?.let { onTriggerAIFallback(it) } },
            onApplyAICover = { onApplyAiSuggestion() },
            onSearchAICover = { onDismissAiSuggestion() }
        )
        FieldsSection(
            state = state,
            onFieldChange = onFieldChange,
            onSearchOnlineMetadata = onSearchOnlineMetadata,
            onAISuggestion = { state.track?.let { onTriggerAIFallback(it) } },
            onApplyAiSuggestion = { onApplyAiSuggestion() },
            onDismissAiSuggestion = { onDismissAiSuggestion() }
        )
        LyricsSection(
            state = state,
            onLyricsChange = onLyricsChange,
            onLyricsTargetChange = onLyricsTargetChange,
            onSearchOnline = onSearchOnlineLyrics
        )
        HistorySection(
            state = state,
            onRevert = onRevert
        )
        ActionBar(
            state = state,
            onSave = onSave,
            onRequestDiscard = onRequestDiscard,
            onDismissDiscard = onDismissDiscard,
            onDismissError = onDismissError
        )
    }
}

@Composable
private fun CoverSection(
    state: TagEditorUiState,
    onPickCover: () -> Unit,
    onRemoveCover: () -> Unit,
    onSearchOnline: () -> Unit,
    onSearchOnlineCandidates: () -> Unit,
    onSelectCandidate: (CoverCandidate) -> Unit,
    onClearCandidates: () -> Unit,
    onAISuggestion: () -> Unit = {},
    onApplyAICover: (OnlineMetadata) -> Unit = {},
    onSearchAICover: () -> Unit = {}
) {
    val track = state.track ?: return
    EditorSection(title = "Portada") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val preview by produceState<ImageBitmap?>(
                initialValue = null,
                key1 = state.coverBytes
            ) {
                value = null
                value = state.coverBytes?.let { bytes ->
                    withContext(Dispatchers.Default) { decodeCoverPreview(bytes) }
                }
            }
            val previewBitmap = preview
            if (previewBitmap != null) {
                Box(
                    modifier = Modifier
                        .size(112.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = previewBitmap,
                        contentDescription = "Portada seleccionada",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                key(state.artworkRevision) {
                    ArtworkThumbnail(
                        uri = track.uri,
                        title = track.displayTitle,
                        modifier = Modifier.size(112.dp)
                    )
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (state.coverRemoved) "Portada eliminada" else "Portada actual",
                    style = MaterialTheme.typography.bodyMedium
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    androidx.compose.material3.OutlinedButton(onClick = onPickCover) {
                        Text("Elegir imagen")
                    }
                    if (state.cover != null || state.coverBytes != null) {
                        androidx.compose.material3.OutlinedButton(
                            onClick = onRemoveCover,
                            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        ) {
                            Text("Eliminar portada")
                        }
                    }
                }
                androidx.compose.material3.OutlinedButton(
                    onClick = onSearchOnline,
                    enabled = !state.isOnlineArtworkLoading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (state.isOnlineArtworkLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        if (state.isOnlineArtworkLoading) {
                            "Buscando portada…"
                        } else {
                            "Buscar portada online"
                        }
                    )
                }

                androidx.compose.material3.OutlinedButton(
                    onClick = onSearchOnlineCandidates,
                    enabled = !state.isSearchingArtworkCandidates,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (state.isSearchingArtworkCandidates) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        if (state.isSearchingArtworkCandidates) {
                            "Buscando candidatas…"
                        } else {
                            "Buscar portadas candidatas"
                        }
                    )
                }

                if (state.artworkCandidates.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Portadas candidatas",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        state.artworkCandidates.forEach { candidate ->
                            val thumbnail = state.artworkThumbnails[candidate.artworkUrl100]
                            Card(
                                modifier = Modifier.size(112.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(4.dp)
                                        .clickable { onSelectCandidate(candidate) },
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    if (thumbnail != null) {
                                        Image(
                                            bitmap = thumbnail,
                                            contentDescription = "Portada candidata de ${candidate.title ?: ""}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(80.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                    } else {
                                        androidx.compose.material3.OutlinedButton(
                                            onClick = { onSelectCandidate(candidate) },
                                            modifier = Modifier.size(80.dp)
                                        ) {
                                            Text("IMG", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                    Text(
                                        text = candidate.title ?: candidate.artist ?: "Sin título",
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = candidate.artist ?: "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    androidx.compose.material3.TextButton(onClick = onClearCandidates) {
                        Text("Ocultar candidatas")
                }
            }
            if (state.aiEnabled && state.aiApiKey != null && !state.aiConsentGiven) {
                androidx.compose.material3.OutlinedButton(
                    onClick = onAISuggestion,
                    enabled = !state.isAiLoading,
                    colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.warning,
                        contentColor = MaterialTheme.colorScheme.onWarning
                    )
                ) {
                    if (state.isAiLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        if (state.isAiLoading) {
                            "Sugerencia IA…"
                        } else {
                            "Sugerir con IA"
                        }
                    )
                }
            }
            if (state.aiSuggestion != null) {
                    Spacer(Modifier.height(8.dp))
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = "Sugerencia de IA para portada",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Basado en los datos de la pista y candidatos online",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterStart) {
                                    Text(
                                        text = "Artista:",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Text(
                                        text = state.aiSuggestion?.artist ?: "",
                                        style = MaterialTheme.typography.bodySmall,
                                        overflow = TextOverflow.Ellipsis,
                                        maxLines = 1
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterStart) {
                                    Text(
                                        text = "Álbum:",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Text(
                                        text = state.aiSuggestion?.album ?: "",
                                        style = MaterialTheme.typography.bodySmall,
                                        overflow = TextOverflow.Ellipsis,
                                        maxLines = 1
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterStart) {
                                    Text(
                                        text = "Año:",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Text(
                                        text = state.aiSuggestion?.year?.toString() ?: "-",
                                        style = MaterialTheme.typography.bodySmall,
                                        overflow = TextOverflow.Ellipsis,
                                        maxLines = 1
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterStart
                            ) {
                                androidx.compose.material3.OutlinedButton(
                                    onClick = { onApplyAICover(state.aiSuggestion!!) },
                                    enabled = state.aiSuggestion != null,
                                    colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    )
                                ) {
                                    Text("Aplicar portada IA", style = MaterialTheme.typography.bodySmall)
                                }
                                androidx.compose.material3.OutlinedButton(
                                    onClick = onSearchAICover,
                                    enabled = state.aiSuggestion != null,
                                    colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.colorScheme.secondary,
                                        contentColor = MaterialTheme.colorScheme.onSecondary
                                    )
                                ) {
                                    Text("Buscar portada con estos datos", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            androidx.compose.material3.OutlinedButton(
                                onClick = { /* Descartar sugerencia */ },
                                colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                )
                            ) {
                                Text("Descartar", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FieldsSection(
    state: TagEditorUiState,
    onFieldChange: (TagField, String) -> Unit,
    onSearchOnlineMetadata: () -> Unit,
    onAISuggestion: () -> Unit = {},
    onApplyAiSuggestion: () -> Unit = {},
    onDismissAiSuggestion: () -> Unit = {}
) {
    EditorSection(title = "Campos") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            androidx.compose.material3.OutlinedButton(
                onClick = onSearchOnlineMetadata,
                enabled = !state.isOnlineMetadataLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (state.isOnlineMetadataLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    if (state.isOnlineMetadataLoading) {
                        "Buscando metadatos…"
                    } else {
                        "Buscar metadatos online"
                    }
                )
            }
            if (state.aiSuggestion != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Sugerencia de IA",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Se detectaron campos que pueden mejorarse. ¿Aplicar los cambios seleccionados?",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalArrangement = Alignment.CenterVertically) {
                        androidx.compose.material3.OutlinedButton(
                            onClick = onApplyAiSuggestion,
                            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Text("Aplicar seleccionados", style = MaterialTheme.typography.bodySmall)
                        }
                        androidx.compose.material3.OutlinedButton(
                            onClick = onDismissAiSuggestion,
                            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            )
                        ) {
                            Text("Descartar", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            TagField.entries.forEach { field ->
                FieldRow(
                    field = field,
                    value = state.fields[field] ?: "",
                    onChange = { onFieldChange(field, it) }
                )
            }
        }
    }
}

@Composable
private fun FieldRow(
    field: TagField,
    value: String,
    onChange: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = field.spanishLabel(),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier
                .width(120.dp)
                .padding(end = 16.dp)
        )
        androidx.compose.material3.OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.weight(1f),
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (field.isNumericField) KeyboardType.Number else KeyboardType.Text
            )
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LyricsSection(
    state: TagEditorUiState,
    onLyricsChange: (String) -> Unit,
    onLyricsTargetChange: (LyricsTarget) -> Unit,
    onSearchOnline: () -> Unit
) {
    EditorSection(title = "Letra") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                LyricsTarget.entries.forEachIndexed { index, target ->
                    SegmentedButton(
                        selected = state.lyricsTarget == target,
                        onClick = { onLyricsTargetChange(target) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = LyricsTarget.entries.size
                        ),
                        label = { Text(text = target.spanishLabel()) }
                    )
                }
            }
            androidx.compose.material3.OutlinedButton(
                onClick = onSearchOnline,
                enabled = !state.isOnlineLyricsLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (state.isOnlineLyricsLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    if (state.isOnlineLyricsLoading) {
                        "Buscando letra…"
                    } else {
                        "Buscar letra online"
                    }
                )
            }
            androidx.compose.material3.OutlinedTextField(
                value = state.lyricsText,
                onValueChange = onLyricsChange,
                modifier = Modifier.fillMaxWidth(),
                minLines = 6,
                maxLines = 12,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = androidx.compose.ui.text.input.ImeAction.Default
                )
            )
        }
    }
}

@Composable
private fun HistorySection(
    state: TagEditorUiState,
    onRevert: (Long) -> Unit
) {
    if (state.history.isEmpty()) return
    EditorSection(title = "Historial") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.history.forEach { entry ->
                androidx.compose.material3.Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = androidx.compose.material3.CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = entry.trackTitle,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = DateFormat.getDateTimeInstance().format(Date(entry.createdAt)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "Campos: ${entry.appliedFields.joinToString(", ") { it.spanishLabel() }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (entry.hasSidecarChange) {
                            Text(
                                text = "Letra externa",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (entry.canRevert) {
                            androidx.compose.material3.TextButton(
                                onClick = { onRevert(entry.id) },
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Text("Revertir")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionBar(
    state: TagEditorUiState,
    onSave: () -> Unit,
    onRequestDiscard: () -> Unit,
    onDismissDiscard: () -> Unit,
    onDismissError: () -> Unit
) {
    if (state.error != null) {
        androidx.compose.material3.Card(
            modifier = Modifier.fillMaxWidth(),
            colors = androidx.compose.material3.CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer
            )
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = state.error!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                androidx.compose.material3.TextButton(onClick = onDismissError) {
                    Text("Descartar")
                }
            }
        }
    }
    if (state.showDiscardDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = onDismissDiscard,
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = onRequestDiscard) {
                    Text("Descartar cambios")
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = onDismissDiscard) {
                    Text("Cancelar")
                }
            },
            title = { Text("Descartar cambios") },
            text = { Text("¿Seguro que quieres salir sin guardar los cambios?") }
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        androidx.compose.material3.OutlinedButton(
            onClick = onRequestDiscard,
            modifier = Modifier.weight(1f)
        ) {
            Text("Descartar")
        }
        androidx.compose.material3.Button(
            onClick = onSave,
            modifier = Modifier.weight(1f),
            enabled = state.hasChanges && !state.isSaving
        ) {
            if (state.isSaving) {
                androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Text("Guardar")
            }
        }
    }
}

@Composable
private fun EditorSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary
        )
        androidx.compose.material3.Card(
            modifier = Modifier.fillMaxWidth(),
            colors = androidx.compose.material3.CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                content()
            }
        }
    }
}

private fun decodeCoverPreview(bytes: ByteArray): ImageBitmap? {
    val options = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
    }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    val maxDimension = 1024
    var sampleSize = 1
    while (options.outWidth / sampleSize > maxDimension || options.outHeight / sampleSize > maxDimension) {
        sampleSize *= 2
    }
    options.inJustDecodeBounds = false
    options.inSampleSize = sampleSize
    return try {
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    } catch (_: Exception) {
        null
    }
}
