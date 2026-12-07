package com.tagflow.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tagflow.BuildConfig
import com.tagflow.core.permissions.AudioPermissions
import com.tagflow.domain.model.StorageFolder

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var hasAudioPermission by remember {
        mutableStateOf(AudioPermissions.isGranted(context))
    }
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) viewModel.attachTree(uri)
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPermission = granted
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasAudioPermission = AudioPermissions.isGranted(context)
    }
    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Ajustes", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Accesos y almacenamiento local",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SettingsCard(title = "Permiso de audio") {
                Text(
                    text = if (hasAudioPermission) {
                        "Concedido. TagFlow puede leer los archivos de audio del dispositivo."
                    } else {
                        "Pendiente. Sin este permiso la biblioteca no puede escanearse."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (hasAudioPermission) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
                if (!hasAudioPermission) {
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
                        permissionLauncher.launch(AudioPermissions.permission)
                    }) {
                        Text("Conceder permiso")
                    }
                }
            }

            SettingsCard(title = "Letras .lrc y .txt") {
                Text(
                    text = "Elegí la carpeta raíz que contiene tu música. TagFlow busca " +
                        "cada archivo de letra en la misma carpeta que la canción y con " +
                        "el mismo nombre base. Si existen .lrc y .txt, gana el .lrc.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(12.dp))
                FolderStatus(folder = state.folder)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { folderPicker.launch(null) }) {
                        Text(if (state.folder == null) "Elegir carpeta" else "Cambiar")
                    }
                    if (state.folder != null) {
                        TextButton(onClick = viewModel::clearTree) {
                            Text("Quitar acceso")
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Android conserva este permiso entre reinicios. Quitarlo no " +
                        "borra ningún archivo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SettingsCard(title = "Cómo funciona TagFlow") {
                Text(
                    text = "La biblioteca se lee desde MediaStore para abrir rápido la app. " +
                        "Los tags completos, la portada y las letras embebidas se leen del " +
                        "archivo cuando abrís el detalle de una pista.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Formatos: MP3, FLAC, M4A, OGG y WAV. Procesamiento local, sin " +
                        "subir audio a servidores.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SettingsCard(title = "Asistente IA (NVIDIA)") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Asistente IA",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Switch(
                            checked = state.aiEnabled,
                            onCheckedChange = { viewModel.setAiEnabled(it) }
                        )
                    }
                    if (state.aiEnabled) {
                        OutlinedTextField(
                            value = state.aiApiKey.orEmpty(),
                            onValueChange = { value ->
                                viewModel.setAiApiKey(value.takeIf { it.isNotBlank() })
                            },
                            label = { Text("API key de NVIDIA") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = state.aiModel.orEmpty(),
                            onValueChange = { value ->
                                viewModel.setAiModel(value.takeIf { it.isNotBlank() })
                            },
                            label = { Text("Modelo") },
                            placeholder = { Text("meta/llama-3.1-70b-instruct") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "La key se guarda solo en este dispositivo. Las consultas " +
                                "envían título y artista a NVIDIA; revisá siempre antes de aplicar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2
                        )
                    }
                }
            }

            SettingsCard(title = "Acerca de") {
                InfoLine("Versión", BuildConfig.VERSION_NAME)
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                InfoLine("Paquete", BuildConfig.APPLICATION_ID)
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                InfoLine("Almacenamiento", "Offline-first")
            }
        }
    }
}

@Composable
private fun FolderStatus(folder: StorageFolder?) {
    if (folder == null) {
        Text(
            text = "Sin carpeta vinculada",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.error
        )
        Text(
            text = "Las letras externas no se van a detectar hasta elegir una carpeta.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else {
        Text(
            text = folder.name,
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = if (folder.canWrite) {
                "Lectura y escritura concedidas"
            } else {
                "Solo lectura: se pueden leer letras pero no crear archivos nuevos"
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (folder.canWrite) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.error
            }
        )
        Text(
            text = Uri.parse(folder.uri).lastPathSegment.orEmpty(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(text = value, style = MaterialTheme.typography.bodySmall)
    }
}
