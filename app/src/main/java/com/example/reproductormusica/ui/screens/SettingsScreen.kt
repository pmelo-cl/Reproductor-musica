package com.example.reproductormusica.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    themeMode: String,
    greenAccent: Boolean,
    metadataRefreshProgress: Pair<Int, Int>?,
    onThemeModeChange: (String) -> Unit,
    onGreenAccentChange: (Boolean) -> Unit,
    onRefreshMetadata: () -> Unit,
    onBack: () -> Unit
) {
    var confirmRefresh by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ajustes") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            SettingsSection(title = "Apariencia", icon = Icons.Default.Palette) {
                Text("Tema", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    listOf("system" to "Sistema", "light" to "Claro", "dark" to "Oscuro")
                        .forEachIndexed { index, (value, label) ->
                            SegmentedButton(
                                selected = themeMode == value,
                                onClick = { onThemeModeChange(value) },
                                shape = SegmentedButtonDefaults.itemShape(index, 3)
                            ) {
                                Text(label)
                            }
                        }
                }
                Spacer(Modifier.height(16.dp))
                Text("Color de acento", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = greenAccent,
                        onClick = { onGreenAccentChange(true) },
                        shape = SegmentedButtonDefaults.itemShape(0, 2)
                    ) { Text("Verde") }
                    SegmentedButton(
                        selected = !greenAccent,
                        onClick = { onGreenAccentChange(false) },
                        shape = SegmentedButtonDefaults.itemShape(1, 2)
                    ) { Text("Morado") }
                }
                Text(
                    "Cambia el aspecto de los controles; ambos colores siguen presentes en la interfaz.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            SettingsSection(title = "Biblioteca") {
                Text(
                    "Actualiza títulos, artistas, álbumes y portadas usando los metadatos disponibles.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = { confirmRefresh = true },
                    enabled = metadataRefreshProgress == null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (metadataRefreshProgress != null) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(10.dp))
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                    }
                    val progress = metadataRefreshProgress
                    Text(
                        if (progress == null) "Recalcular toda la biblioteca"
                        else "Actualizando ${progress.first} de ${progress.second}"
                    )
                }
                Text(
                    "Se necesita conexión para consultar portadas en línea. Tus canciones no se eliminan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            }
        }
    }

    if (confirmRefresh) {
        AlertDialog(
            onDismissRequest = { confirmRefresh = false },
            title = { Text("Actualizar la biblioteca") },
            text = { Text("Se volverán a buscar metadatos para todas las canciones. Este proceso puede tardar un poco.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRefresh = false
                    onRefreshMetadata()
                }) { Text("Actualizar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRefresh = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                icon?.let {
                    Icon(it, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                }
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}
