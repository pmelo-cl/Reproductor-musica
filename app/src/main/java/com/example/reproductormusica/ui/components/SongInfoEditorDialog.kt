package com.example.reproductormusica.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.example.reproductormusica.models.Song
import com.example.reproductormusica.utils.MetadataCleaner

private const val EDITOR_SEPARATOR = "\u001F"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SongInfoEditorDialog(
    song: Song,
    onDismiss: () -> Unit,
    onSave: (title: String, artist: String, tags: String) -> Unit
) {
    var title by rememberSaveable(song.id) { mutableStateOf(song.title) }
    var artistDraft by rememberSaveable(song.id) { mutableStateOf("") }
    var tagDraft by rememberSaveable(song.id) { mutableStateOf("") }
    var artistValues by rememberSaveable(song.id) {
        mutableStateOf(MetadataCleaner.splitArtistCredits(song.artist).joinToString(EDITOR_SEPARATOR))
    }
    var tagValues by rememberSaveable(song.id) {
        mutableStateOf(song.tags.split(',', ';').map(String::trim).filter(String::isNotBlank)
            .distinctBy { it.lowercase() }.joinToString(EDITOR_SEPARATOR))
    }

    val artists = artistValues.split(EDITOR_SEPARATOR).map(String::trim).filter(String::isNotBlank)
    val tags = tagValues.split(EDITOR_SEPARATOR).map(String::trim).filter(String::isNotBlank)

    fun addArtists() {
        val additions = MetadataCleaner.splitArtistCredits(artistDraft)
        if (additions.isNotEmpty()) {
            artistValues = (artists + additions).distinctBy { it.lowercase() }.joinToString(EDITOR_SEPARATOR)
            artistDraft = ""
        }
    }
    fun addTags() {
        val additions = tagDraft.split(',', ';').map { it.trim().replace(Regex("\\s+"), " ") }
            .filter(String::isNotBlank)
        if (additions.isNotEmpty()) {
            tagValues = (tags + additions).distinctBy { it.lowercase() }.joinToString(EDITOR_SEPARATOR)
            tagDraft = ""
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editar canción") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Artistas", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    artists.forEach { artist ->
                        AssistChip(
                            onClick = {
                                artistValues = artists.filterNot { it == artist }.joinToString(EDITOR_SEPARATOR)
                            },
                            label = { Text(artist) },
                            trailingIcon = { Icon(Icons.Default.Close, contentDescription = "Quitar $artist") }
                        )
                    }
                }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = artistDraft,
                        onValueChange = { artistDraft = it },
                        label = { Text("Añadir artista") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { addArtists() })
                    )
                    IconButton(onClick = ::addArtists, enabled = artistDraft.isNotBlank()) {
                        Icon(Icons.Default.Add, contentDescription = "Añadir artista")
                    }
                }

                Text("Etiquetas", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tags.forEach { tag ->
                        AssistChip(
                            onClick = {
                                tagValues = tags.filterNot { it == tag }.joinToString(EDITOR_SEPARATOR)
                            },
                            label = { Text(tag) },
                            trailingIcon = { Icon(Icons.Default.Close, contentDescription = "Quitar $tag") }
                        )
                    }
                }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = tagDraft,
                        onValueChange = { tagDraft = it },
                        label = { Text("Añadir etiqueta") },
                        supportingText = { Text("Puedes añadir varias separadas por comas") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { addTags() })
                    )
                    IconButton(onClick = ::addTags, enabled = tagDraft.isNotBlank()) {
                        Icon(Icons.Default.Add, contentDescription = "Añadir etiqueta")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    MetadataCleaner.cleanTrackTitle(title),
                    artists.joinToString(", "),
                    tags.joinToString(", ")
                )
            }, enabled = title.isNotBlank()) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
