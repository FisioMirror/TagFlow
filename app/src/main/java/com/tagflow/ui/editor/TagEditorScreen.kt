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
import com.tagflow.domain.model.LyricsTarget
import com.tagflow.domain.model.TagField
import com.tagflow.domain.model.TagHistoryEntry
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
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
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
                onPickCover = { coverPicker.launch(arrayOf("image/*")) },
                onRemoveCover = viewModel::removeCover,
                onLyricsChange = viewModel::updateLyrics,
                onTargetChange = viewModel::selectLyricsTarget,
                onRevertClick = { entry -> revertEntry = entry },
                onSave = requestSave,
                onDismissError = viewModel::dismissError,
                modifier = Modifier.padding(padding)
            )
        }
    }

    if (state.showDiscardDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDiscard,
            title = { Text("Descartar cambios") },
            text = {
                Text("Si salís ahora, los cambios sin guardar se pierden.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.dismissDiscard()
                        onBack()
                    }
                ) {
                    Text("Descartar")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissDiscard) {
                    Text("Seguir editando")
                }
            }
        )
    }

    val entryToRevert = revertEntry
    if (entryToRevert != null) {
        AlertDialog(
            onDismissRequest = { revertEntry = null },
            title = { Text("Revertir cambio") },
            text = {
                Text(
                    "Se restaurarán las etiquetas tal como estaban antes de este " +
                        "cambio guardado."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        revertEntry = null
                        viewModel.revert(entryToRevert.id)
                    }
                ) {
                    Text("Revertir")
                }
            },
            dismissButton = {
                TextButton(onClick = { revertEntry = null }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun EditorContent(
    state: TagEditorUiState,
    onFieldChange: (TagField, String) -> Unit,
    onPickCover: () -> Unit,
    onRemoveCover: () -> Unit,
    onLyricsChange: (String) -> Unit,
    onTargetChange: (LyricsTarget) -> Unit,
    onRevertClick: (TagHistoryEntry) -> Unit,
    onSave: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val error = state.error
        if (error != null) {
            ErrorCard(message = error, onDismiss = onDismissError)
        }

        CoverSection(
            state = state,
            onPickCover = onPickCover,
            onRemoveCover = onRemoveCover
        )

        EditorSection(title = "Etiquetas") {
            TagField.entries.forEach { field ->
                TagFieldEditor(
                    field = field,
                    value = state.fields[field].orEmpty(),
                    enabled = !state.isSaving,
                    onValueChange = { value -> onFieldChange(field, value) }
                )
            }
        }

        LyricsSection(
            state = state,
            onLyricsChange = onLyricsChange,
            onTargetChange = onTargetChange
        )

        HistorySection(
            history = state.history,
            revertBlocked = state.isSaving || state.hasChanges,
            onRevertClick = onRevertClick
        )

        Button(
            onClick = onSave,
            enabled = state.hasChanges && !state.isSaving,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (state.isSaving) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(if (state.isSaving) "Guardando…" else "Guardar cambios")
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun CoverSection(
    state: TagEditorUiState,
    onPickCover: () -> Unit,
    onRemoveCover: () -> Unit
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
                    text = when {
                        state.coverBytes != null -> "Nueva portada lista para guardar."
                        state.coverRemoved -> "La portada se quitará al guardar."
                        state.cover != null -> "Portada actual del archivo."
                        else -> "Sin portada embebida."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onPickCover,
                        enabled = !state.isSaving
                    ) {
                        Text("Elegir")
                    }
                    TextButton(
                        onClick = onRemoveCover,
                        enabled = !state.isSaving &&
                            (state.cover != null || state.coverBytes != null)
                    ) {
                        Text("Quitar")
                    }
                }
            }
        }
    }
}

@Composable
private fun TagFieldEditor(
    field: TagField,
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(field.spanishLabel()) },
        enabled = enabled,
        singleLine = field != TagField.COMMENT,
        maxLines = if (field == TagField.COMMENT) 3 else 1,
        keyboardOptions = if (field.isNumericField) {
            KeyboardOptions(keyboardType = KeyboardType.Number)
        } else {
            KeyboardOptions.Default
        },
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun LyricsSection(
    state: TagEditorUiState,
    onLyricsChange: (String) -> Unit,
    onTargetChange: (LyricsTarget) -> Unit
) {
    EditorSection(title = "Letra") {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            LyricsTarget.entries.forEach { target ->
                FilterChip(
                    selected = state.lyricsTarget == target,
                    onClick = { onTargetChange(target) },
                    enabled = !state.isSaving,
                    label = { Text(target.label()) }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = state.lyricsText,
            onValueChange = onLyricsChange,
            label = { Text("Contenido") },
            placeholder = { Text("Pegá la letra o el LRC completo.") },
            enabled = !state.isSaving,
            minLines = 6,
            maxLines = 14,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = when (state.lyricsTarget) {
                LyricsTarget.SIDECAR_LRC -> "Se escribe un archivo .lrc junto al audio. " +
                    "Los tiempos se conservan si pegaste un LRC sincronizado."
                LyricsTarget.SIDECAR_TXT -> "Se escribe un archivo .txt junto al audio."
                LyricsTarget.EMBEDDED, null -> "La letra se guarda dentro del archivo de audio."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun HistorySection(
    history: List<TagHistoryEntry>,
    revertBlocked: Boolean,
    onRevertClick: (TagHistoryEntry) -> Unit
) {
    EditorSection(title = "Historial") {
        if (history.isEmpty()) {
            Text(
                text = "Todavía no hay cambios guardados para esta pista.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            history.forEachIndexed { index, entry ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                }
                HistoryRow(
                    entry = entry,
                    revertBlocked = revertBlocked,
                    onRevertClick = onRevertClick
                )
            }
        }
    }
}

@Composable
private fun HistoryRow(
    entry: TagHistoryEntry,
    revertBlocked: Boolean,
    onRevertClick: (TagHistoryEntry) -> Unit
) {
    val date = remember(entry.createdAt) {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            .format(Date(entry.createdAt))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (entry.appliedFields.isEmpty()) {
                    "Portada o letra"
                } else {
                    entry.appliedFields.joinToString(", ") { it.spanishLabel() }
                },
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = date,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TextButton(
            onClick = { onRevertClick(entry) },
            enabled = entry.canRevert && !revertBlocked
        ) {
            Text(if (entry.canRevert) "Revertir" else "Revertido")
        }
    }
}

@Composable
private fun EditorSection(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}

@Composable
private fun ErrorCard(
    message: String,
    onDismiss: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.End)
            ) {
                Text("Cerrar")
            }
        }
    }
}

@Composable
private fun LoadingEditor(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Leyendo etiquetas y portada…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LoadError(
    message: String,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onBack) {
                Text("Volver")
            }
            Button(onClick = onRetry) {
                Text("Reintentar")
            }
        }
    }
}


private fun decodeCoverPreview(bytes: ByteArray): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > 1024 || bounds.outHeight / sample > 1024) {
        sample *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}

private fun LyricsTarget.label(): String = when (this) {
    LyricsTarget.EMBEDDED -> "Embebida"
    LyricsTarget.SIDECAR_LRC -> "Sidecar .lrc"
    LyricsTarget.SIDECAR_TXT -> "Sidecar .txt"
}
