package com.example.reproductormusica.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.reproductormusica.models.Song
import com.example.reproductormusica.ui.MainViewModel
import com.example.reproductormusica.ui.components.SongListItem
import com.example.reproductormusica.ui.components.SongInfoEditorDialog
import com.example.reproductormusica.utils.MetadataCleaner

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: MainViewModel,
    onNavigateToPlayer: () -> Unit,
    onNavigateToDownload: () -> Unit
) {
    val songs by viewModel.songs.collectAsState()
    val allSongs by viewModel.allSongs.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val currentSong by viewModel.currentSong.collectAsState()
    val metadataRefreshProgress by viewModel.metadataRefreshProgress.collectAsState()
    val pendingSongDeletion by viewModel.pendingSongDeletion.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var artistsMode by rememberSaveable { mutableStateOf(false) }
    var selectedArtist by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedTagValues by rememberSaveable { mutableStateOf("") }
    val selectedTags = selectedTagValues.split('\u001F').filter(String::isNotBlank).toSet()
    var songForArtChange by remember { mutableStateOf<Song?>(null) }
    var songForDelete by remember { mutableStateOf<Song?>(null) }
    var songForEdit by remember { mutableStateOf<Song?>(null) }
    var confirmMetadataRefresh by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(selectedTagValues) { viewModel.setTagFilters(selectedTags) }
    LaunchedEffect(pendingSongDeletion?.id) {
        val song = pendingSongDeletion ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = "Se eliminó ${song.title}",
            actionLabel = "Deshacer",
            duration = SnackbarDuration.Long
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undoSongDeletion()
    }

    val pickAudioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let(viewModel::addSongFromUri)
    }
    val imagePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { artUri -> songForArtChange?.let { viewModel.updateSongAlbumArt(it, artUri) } }
        songForArtChange = null
    }
    LaunchedEffect(songForArtChange) {
        songForArtChange?.let { imagePickerLauncher.launch(arrayOf("image/*")) }
    }

    val tags = remember(allSongs) {
        allSongs.flatMap { song -> song.tags.split(",", ";").map(String::trim).filter(String::isNotEmpty) }
            .distinctBy(String::lowercase).sortedBy(String::lowercase)
    }
    val visibleSongs = songs.filter { song ->
        selectedArtist == null || MetadataCleaner.splitArtistCredits(song.artist)
            .any { it.equals(selectedArtist, ignoreCase = true) }
    }
    val artists = remember(allSongs) {
        buildMap<String, MutableList<Song>> {
            allSongs.forEach { song ->
                MetadataCleaner.splitArtistCredits(song.artist).forEach { artist ->
                    getOrPut(artist) { mutableListOf() }.add(song)
                }
            }
        }.mapValues { (_, artistSongs) -> artistSongs.distinctBy(Song::id) }
            .toSortedMap(String.CASE_INSENSITIVE_ORDER)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    if (searchActive) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = viewModel::setSearchQuery,
                            placeholder = { Text("Buscar canciones, artistas o etiquetas…") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                    Icon(Icons.Default.Clear, "Limpiar")
                                }
                            }
                        )
                    } else Text(if (selectedArtist != null) selectedArtist!! else "Biblioteca")
                },
                navigationIcon = {
                    if (selectedArtist != null) IconButton(onClick = { selectedArtist = null }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver a artistas")
                    }
                },
                actions = {
                    if (searchActive) {
                        IconButton(onClick = { searchActive = false; viewModel.setSearchQuery("") }) {
                            Icon(Icons.Default.Clear, "Cerrar búsqueda")
                        }
                    } else {
                        IconButton(onClick = { searchActive = true }) { Icon(Icons.Default.Search, "Buscar") }
                        IconButton(onClick = { pickAudioLauncher.launch(arrayOf("audio/*")) }) {
                            Icon(Icons.Default.Add, "Añadir canción")
                        }
                        IconButton(onClick = onNavigateToDownload) { Icon(Icons.Default.Download, "Descargar música") }
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.End
            ) {
                Button(
                    onClick = { confirmMetadataRefresh = true },
                    enabled = metadataRefreshProgress == null && allSongs.isNotEmpty()
                ) {
                    if (metadataRefreshProgress != null) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                    }
                    val progress = metadataRefreshProgress
                    Text(
                        if (progress == null) "Recalcular portadas y nombres"
                        else "Actualizando ${progress.first}/${progress.second}"
                    )
                }
            }
            if (selectedArtist == null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !artistsMode, onClick = { artistsMode = false }, label = { Text("Canciones") })
                    FilterChip(selected = artistsMode, onClick = { artistsMode = true }, label = { Text("Artistas") })
                }
            }
            if (!artistsMode && selectedArtist == null && tags.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(selected = selectedTags.isEmpty(), onClick = {
                        selectedTagValues = ""
                    }, label = { Text("Todas") })
                    tags.forEach { tag ->
                        val isSelected = selectedTags.any { it.equals(tag, true) }
                        FilterChip(selected = isSelected, onClick = {
                            val updated = if (isSelected) selectedTags.filterNot { it.equals(tag, true) }
                            else selectedTags + tag
                            selectedTagValues = updated.joinToString("\u001F")
                        }, label = { Text(tag) })
                    }
                }
            }
            when {
                artistsMode && selectedArtist == null -> {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(artists.keys.toList(), key = { it }) { artist ->
                            ListItem(
                                headlineContent = { Text(artist) },
                                supportingContent = { Text("${artists[artist]?.size ?: 0} canciones") },
                                leadingContent = { Icon(Icons.Default.Person, null) },
                                modifier = Modifier.clickable { selectedArtist = artist; artistsMode = false }
                            )
                            HorizontalDivider()
                        }
                    }
                }
                visibleSongs.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (allSongs.isEmpty()) "No hay canciones" else "No hay resultados")
                            if (allSongs.isEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                Button(onClick = { pickAudioLauncher.launch(arrayOf("audio/*")) }) { Text("Añadir canción") }
                            }
                        }
                    }
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 340.dp),
                    state = rememberLazyGridState(),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    gridItems(visibleSongs, key = { it.id }) { song ->
                        SongListItem(
                            song = song,
                            isCurrentSong = song.id == currentSong?.id,
                            onPlay = { viewModel.playSong(song); onNavigateToPlayer() },
                            onChangeAlbumArt = { songForArtChange = song },
                            onDelete = { songForDelete = song },
                            onEditInfo = { songForEdit = song },
                            onRefreshMetadata = { viewModel.refreshSongMetadata(song) }
                        )
                    }
                }
            }
        }
    }

    if (confirmMetadataRefresh) {
        AlertDialog(
            onDismissRequest = { confirmMetadataRefresh = false },
            title = { Text("Recalcular la biblioteca") },
            text = { Text("Se volverán a limpiar los nombres y buscar portadas para todas las canciones.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmMetadataRefresh = false
                    viewModel.refreshAllSongsMetadata()
                }) { Text("Continuar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmMetadataRefresh = false }) { Text("Cancelar") }
            }
        )
    }

    songForDelete?.let { song ->
        AlertDialog(
            onDismissRequest = { songForDelete = null },
            title = { Text("Eliminar canción") },
            text = { Text("¿Seguro que quieres eliminar '${song.title}'?") },
            confirmButton = { TextButton(onClick = { viewModel.deleteSong(song); songForDelete = null }) { Text("Eliminar") } },
            dismissButton = { TextButton(onClick = { songForDelete = null }) { Text("Cancelar") } }
        )
    }

    songForEdit?.let { song ->
        SongInfoEditorDialog(
            song = song,
            onDismiss = { songForEdit = null },
            onSave = { title, artist, songTags ->
                viewModel.updateSongInfo(song, title, artist, songTags)
                songForEdit = null
            }
        )
    }
}
