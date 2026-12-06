package com.tagflow.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.tagflow.domain.model.TagField
import com.tagflow.ui.editor.isNumericField
import com.tagflow.ui.editor.spanishLabel

@Composable
fun BatchEditDialog(
    count: Int,
    fields: Map<TagField, String>,
    onFieldChange: (TagField, String) -> Unit,
    isApplying: Boolean,
    processed: Int,
    total: Int,
    onDismiss: () -> Unit,
    onApply: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!isApplying) onDismiss() },
        title = { Text("Editar $count pistas") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Completá solo los campos que querés aplicar. " +
                        "Los campos vacíos se dejan como están en cada archivo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                TagField.entries.forEach { field ->
                    OutlinedTextField(
                        value = fields[field].orEmpty(),
                        onValueChange = { onFieldChange(field, it) },
                        label = { Text(field.spanishLabel()) },
                        singleLine = true,
                        enabled = !isApplying,
                        keyboardOptions = if (field.isNumericField) {
                            KeyboardOptions(keyboardType = KeyboardType.Number)
                        } else {
                            KeyboardOptions.Default
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    )
                }
                if (isApplying) {
                    Spacer(Modifier.height(12.dp))
                    val progress = if (total > 0) {
                        processed.toFloat() / total.toFloat()
                    } else {
                        0f
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Procesando $processed de $total pistas…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onApply, enabled = !isApplying) {
                Text(if (isApplying) "Aplicando…" else "Aplicar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isApplying) {
                Text("Cancelar")
            }
        }
    )
}
