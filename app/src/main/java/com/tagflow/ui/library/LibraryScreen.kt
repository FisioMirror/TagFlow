package com.tagflow.ui.library

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tagflow.core.permissions.AudioPermissions
import com.tagflow.domain.model.TagField
import com.tagflow.domain.model.Track
import com.tagflow.ui.components.TrackDetailsSheet
import com.tagflow.ui.components.TrackRow
import com.tagflow.ui.util.formatBytes
import com.tagflow.ui.util.formatNumber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onEditTrack: (Track) -> Unit = {},
    viewModel: LibraryViewModel = hiltViewModel(),
    batchViewModel: BatchEditViewModel = hiltViewModel(),
    autofixViewModel: AutoFixViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val batchState by batchViewModel.uiState.collectAsStateWithLifecycle()
    val autofixState by autofixViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(AudioPermissions.isGranted(context))
    }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBatchDialog by remember { mutableStateOf(false) }
    var showAutofixDialog by remember { mutableStateOf(false) }
    var batchFields by remember { mutableStateOf<Map<TagField, String>>(emptyMap()) }
    var pendingLegacyBatch by remember {
        mutableStateOf<Pair<List<Track>, Map<TagField, String>>?>(null)
    }
    val snackbarHostState = remember { SnackbarHostState() }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
    }
    val batchPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            batchViewModel.retryAfterPermission()
        } else {
            batchViewModel.onPermissionDenied()
        }
    }
    val legacyWriteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingLegacyBatch
        pendingLegacyBatch = null
        if (granted && pending != null) {
            batchViewModel.apply(pending.first, pending.second)
        } else {
            batchViewModel.onPermissionDenied()
        }
    }

    LaunchedEffect(batchState.pendingIntentSender) {
        val sender = batchState.pendingIntentSender
        if (sender != null) {
            batchPermissionLauncher.launch(
                IntentSenderRequest.Builder(sender).build()
            )
            batchViewModel.consumePermissionRequest()
        }
    }
    LaunchedEffect(batchState.message) {
        batchState.message?.let { message ->
            snackbarHostState.showSnackbar(message)
            batchViewModel.consumeMessage()
        }
    }
    LaunchedEffect(batchState.error) {
        batchState.error?.let { message ->
            snackbarHostState.showSnackbar(message)
            batchViewModel.dismissError()
        }
    }
    LaunchedEffect(batchState.completed) {
        if (batchState.completed) {
            selectionMode = false
            selectedUris = emptySet()
            batchFields = emptyMap()
            showBatchDialog = false
            batchViewModel.consumeCompleted()
            viewModel.scan()
        }
    }
    LaunchedEffect(autofixState.message) {
        autofixState.message?.let { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasPermission = AudioPermissions.isGranted(context)
        if (hasPermission) viewModel.scan()
    }

    LaunchedEffect(state.tracks) {
        val available = state.tracks.map { it.uri }.toSet()
        selectedUris = selectedUris.intersect(available)
    }

    val onApplyBatch: () -> Unit = {
        val tracks = state.tracks.filter { it.uri in selectedUris }
        if (tracks.isNotEmpty()) {
            if (
                Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                !AudioPermissions.isWriteGranted(context)
            ) {
                pendingLegacyBatch = tracks to batchFields
                legacyWriteLauncher.launch(AudioPermissions.writePermission)
            } else {
                batchViewModel.apply(tracks, batchFields)
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    if (selectionMode) {
                        Text(
                            text = "${selectedUris.size} seleccionadas",
                            style = MaterialTheme.typography.titleLarge
                        )
                    } else {
                        Column {
                            Text("TagFlow", style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = when {
                                    !hasPermission -> "Permiso de audio pendiente"
                                    state.isLoading -> "Escaneando biblioteca…"
                                    else -> "${formatNumber(state.tracks.size)} pistas · " +
                                        formatBytes(state.totalSizeBytes)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (selectionMode) {
                        IconButton(
                            onClick = {
                                val visible = state.visibleTracks.map { it.uri }.toSet()
                                selectedUris = if (
                                    visible.isNotEmpty() && selectedUris.containsAll(visible)
                                ) {
                                    emptySet()
                                } else {
                                    visible
                                }
                            },
                            enabled = state.visibleTracks.isNotEmpty()
                        ) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = "Seleccionar todo lo visible"
                            )
                        }
                        IconButton(
                            onClick = {
                                selectionMode = false
                                selectedUris = emptySet()
                            }
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Salir de selección"
                            )
                        }
                    } else {
                        IconButton(
                            onClick = { selectionMode = true },
                            enabled = hasPermission && state.tracks.isNotEmpty()
                        ) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = "Seleccionar pistas"
                            )
                        }
                        IconButton(
                            onClick = viewModel::scan,
                            enabled = hasPermission && !state.isLoading
                        ) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = "Escanear de nuevo"
                            )
                        }
                        if (hasPermission && !autofixState.isRunning) {
                            IconButton(
                                onClick = {
                                    val targets = if (selectedUris.isNotEmpty()) {
                                        state.tracks.filter { it.uri in selectedUris }
                                    } else {
                                        state.tracks
                                    }
                                    if (targets.isNotEmpty()) {
                                        autofixViewModel.start(targets)
                                        showAutofixDialog = true
                                    }
                                },
                                enabled = state.tracks.isNotEmpty()
                            ) {
                                Icon(
                                    Icons.Default.Refresh,
                                    contentDescription = "AutoFix"
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (!hasPermission) {
            PermissionGate(
                onRequest = { permissionLauncher.launch(AudioPermissions.permission) },
                onOpenSettings = {
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)
                    )
                    context.startActivity(intent)
                },
                modifier = Modifier.padding(padding)
            )
        } else {
            LibraryContent(
                state = state,
                onRefresh = viewModel::scan,
                onQueryChange = viewModel::onQueryChange,
                onFilterChange = viewModel::onFilterChange,
                onLayoutChange = viewModel::onLayoutChange,
                onTrackClick = viewModel::openDetails,
                onDismissError = viewModel::dismissError,
                selectionMode = selectionMode,
                selectedUris = selectedUris,
                onToggleSelection = { track ->
                    selectedUris = if (track.uri in selectedUris) {
                        selectedUris - track.uri
                    } else {
                        selectedUris + track.uri
                    }
                },
                onEnterSelection = { track ->
                    selectionMode = true
                    selectedUris = selectedUris + track.uri
                },
                onCancelSelection = {
                    selectionMode = false
                    selectedUris = emptySet()
                },
                onSelectAlbum = { album ->
                    selectionMode = true
                    selectedUris = album.tracks.map { it.uri }.toSet()
                },
                onToggleAlbumSelection = { album ->
                    val albumUris = album.tracks.map { it.uri }.toSet()
                    selectedUris = if (selectedUris.containsAll(albumUris)) {
                        selectedUris - albumUris
                    } else {
                        selectedUris + albumUris
                    }
                },
                onAutoFixAlbum = { album ->
                    autofixViewModel.start(album.tracks)
                    showAutofixDialog = true
                },
                onEditBatch = { showBatchDialog = true },
                modifier = Modifier.padding(padding)
            )
        }
    }

    if (state.selectedTrack != null) {
        TrackDetailsSheet(
            state = state,
            onDismiss = viewModel::closeDetails,
            onRetry = viewModel::retryDetails,
            onEdit = { track ->
                viewModel.closeDetails()
                onEditTrack(track)
            }
        )
    }

    if (showBatchDialog) {
        BatchEditDialog(
            count = selectedUris.size,
            fields = batchFields,
            onFieldChange = { field, value ->
                batchFields = batchFields + (field to value)
            },
            isApplying = batchState.isApplying,
            processed = batchState.processed,
            total = batchState.total,
            onDismiss = { showBatchDialog = false },
            onApply = onApplyBatch
        )
    }

    if (showAutofixDialog) {
        AutoFixDialog(
            state = autofixState,
            onDismiss = { showAutofixDialog = false },
            onCancel = { autofixViewModel.cancel(); showAutofixDialog = false }
        )
    }
}

@Composable
private fun LibraryContent(
    state: LibraryUiState,
    onRefresh: () -> Unit,
    onQueryChange: (String) -> Unit,
    onFilterChange: (LibraryFilter) -> Unit,
    onLayoutChange: (LibraryLayout) -> Unit,
    onTrackClick: (Track) -> Unit,
    onDismissError: () -> Unit,
    selectionMode: Boolean,
    selectedUris: Set<String>,
    onToggleSelection: (Track) -> Unit,
    onEnterSelection: (Track) -> Unit,
    onCancelSelection: () -> Unit,
    onSelectAlbum: (AlbumGroup) -> Unit,
    onToggleAlbumSelection: (AlbumGroup) -> Unit,
    onAutoFixAlbum: (AlbumGroup) -> Unit,
    onEditBatch: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (state.isLoading && state.tracks.isEmpty()) {
        LoadingState(state = state, modifier = modifier)
        return
    }
    var expandedAlbumKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    Box(modifier = modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = if (selectionMode) 88.dp else 24.dp)
    ) {
        state.error?.let { message ->
            item(key = "error") {
                ErrorBanner(
                    message = message,
                    onDismiss = onDismissError,
                    onRetry = onRefresh
                )
            }
        }
        item(key = "summary") {
            SummaryCard(state = state)
        }
        item(key = "layout") {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                LibraryLayout.entries.forEachIndexed { index, layout ->
                    SegmentedButton(
                        selected = state.layout == layout,
                        onClick = { onLayoutChange(layout) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = LibraryLayout.entries.size
                        ),
                        label = { Text(layout.label) }
                    )
                }
            }
        }
        item(key = "search") {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQueryChange,
                placeholder = { Text("Título, artista o álbum") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = if (state.query.isNotBlank()) {
                    {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Default.Clear, contentDescription = "Limpiar búsqueda")
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        item(key = "filters") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(LibraryFilter.entries) { filter ->
                    FilterChip(
                        selected = state.filter == filter,
                        onClick = { onFilterChange(filter) },
                        label = { Text(filter.label) }
                    )
                }
            }
        }
        val visibleTracks = state.visibleTracks
        if (visibleTracks.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    hasTracks = state.tracks.isNotEmpty(),
                    onRefresh = onRefresh
                )
            }
        } else if (state.layout == LibraryLayout.ALBUMS) {
            val visibleAlbums = state.visibleAlbums
            items(visibleAlbums, key = { "album:${it.key}" }) { album ->
                AlbumSection(
                    album = album,
                    expanded = album.key in expandedAlbumKeys,
                    selectionMode = selectionMode,
                    selectedUris = selectedUris,
                    onToggleExpanded = {
                        expandedAlbumKeys = if (album.key in expandedAlbumKeys) {
                            expandedAlbumKeys - album.key
                        } else {
                            expandedAlbumKeys + album.key
                        }
                    },
                    onToggleAlbumSelection = { onToggleAlbumSelection(album) },
                    onSelectAlbum = { onSelectAlbum(album) },
                    onAutoFixAlbum = { onAutoFixAlbum(album) },
                    onTrackClick = onTrackClick,
                    onToggleTrackSelection = onToggleSelection,
                    onEnterTrackSelection = onEnterSelection,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
        } else {
            items(visibleTracks, key = { it.uri }) { track ->
                TrackRow(
                    track = track,
                    selected = track.uri in selectedUris,
                    selectionMode = selectionMode,
                    onClick = {
                        if (selectionMode) {
                            onToggleSelection(track)
                        } else {
                            onTrackClick(track)
                        }
                    },
                    onLongClick = if (selectionMode) {
                        null
                    } else {
                        { onEnterSelection(track) }
                    }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 84.dp, end = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
            }
        }
    }
    if (selectionMode) {
        BatchActionBar(
            count = selectedUris.size,
            onCancel = onCancelSelection,
            onEdit = onEditBatch,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
    }
}

@Composable
private fun BatchActionBar(
    count: Int,
    onCancel: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        tonalElevation = 3.dp,
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (count == 1) "1 pista seleccionada" else "$count pistas seleccionadas",
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onCancel) {
                Text("Cancelar")
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onEdit, enabled = count > 0) {
                Text("Editar")
            }
        }
    }
}

@Composable
private fun SummaryCard(state: LibraryUiState) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Biblioteca",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = formatBytes(state.totalSizeBytes),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Spacer(Modifier.height(12.dp))
            Row {
                SummaryStat("Pistas", formatNumber(state.tracks.size))
                SummaryStat("Con letra", formatNumber(state.withLyricsCount))
                SummaryStat("Sin tags", formatNumber(state.missingTagsCount))
            }
            if (state.isLoading) {
                Spacer(Modifier.height(12.dp))
                val progress = state.scanProgress
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Carpetas ${state.foldersProcessed} de ${state.foldersTotal}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

@Composable
private fun SummaryStat(label: String, value: String) {
    Column(modifier = Modifier.width(96.dp)) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
        )
    }
}

@Composable
private fun LoadingState(
    state: LibraryUiState,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Leyendo la biblioteca de audio…",
                style = MaterialTheme.typography.bodyMedium
            )
            state.scanProgress?.let { progress ->
                Spacer(Modifier.height(16.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(0.6f)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Carpetas ${state.foldersProcessed} de ${state.foldersTotal}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PermissionGate(
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(76.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(34.dp)
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = "TagFlow necesita acceso a tu música",
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "El permiso de audio permite leer los archivos locales para mostrar " +
                "sus metadatos, portadas y letras. Nada se sube a internet.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRequest) {
            Text("Permitir acceso")
        }
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = onOpenSettings) {
            Text("Abrir ajustes de la app")
        }
    }
}

@Composable
private fun EmptyState(
    hasTracks: Boolean,
    onRefresh: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (hasTracks) {
                "No hay pistas que coincidan con la búsqueda o el filtro."
            } else {
                "No se encontraron archivos de audio compatibles."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onRefresh) {
            Text("Volver a escanear")
        }
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    onDismiss: () -> Unit,
    onRetry: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Row {
                TextButton(onClick = onRetry) { Text("Reintentar") }
                TextButton(onClick = onDismiss) { Text("Descartar") }
            }
        }
    }
}

@Composable
private fun AutoFixDialog(
    state: AutoFixUiState,
    onDismiss: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cerrar") }
        },
        dismissButton = {
            if (state.isRunning) {
                TextButton(onClick = onCancel) { Text("Cancelar") }
            } else {
                TextButton(onClick = onDismiss) { Text("Cerrar") }
            }
        },
        title = { Text("AutoFix") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = state.message ?: "",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (state.isRunning) {
                    LinearProgressIndicator(
                        progress = {
                            if (state.total > 0) state.processed.toFloat() / state.total else 0f
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    Text(
                        text = "${state.processed} / ${state.total}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (state.error != null) {
                    Text(
                        text = state.error!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }
    )
}
