package com.example.reproductormusica.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.reproductormusica.R
import com.example.reproductormusica.models.PlaylistWithSongs
import com.example.reproductormusica.models.Song
import com.example.reproductormusica.ui.MainViewModel
import com.example.reproductormusica.ui.PlaylistViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(
    viewModel: MainViewModel,
    playlistViewModel: PlaylistViewModel,
    onPickAudio: () -> Unit,
    onNavigateToDownload: () -> Unit,
    onNavigateToPlaylist: (Long) -> Unit,
    onPlaySong: (Song) -> Unit
) {
    val playlists by playlistViewModel.playlistsWithSongs.collectAsState()
    val allSongs by viewModel.allSongs.collectAsState()
    val recentPlaylistIds by viewModel.recentPlaylistIds.collectAsState()
    val recentSongIds by viewModel.recentSongIds.collectAsState()
    val currentSong by viewModel.currentSong.collectAsState()

    val recentPlaylists = remember(playlists, recentPlaylistIds) {
        recentPlaylistIds.mapNotNull { id -> playlists.firstOrNull { it.playlist.id == id } }
    }
    val recentSongs = remember(allSongs, recentSongIds) {
        recentSongIds.mapNotNull { id -> allSongs.firstOrNull { it.id == id } }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.feed),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    IconButton(onClick = onPickAudio) {
                        Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_song))
                    }
                    IconButton(onClick = onNavigateToDownload) {
                        Icon(Icons.Default.Download, contentDescription = stringResource(R.string.download_music))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Tu música, a tu ritmo",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Vuelve a lo que estabas escuchando o descubre algo de tu biblioteca.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    currentSong?.let { song ->
                        CurrentSongCard(song = song, onClick = { onPlaySong(song) })
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(
                        onClick = onPickAudio,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.import_songs))
                    }
                    OutlinedButton(
                        onClick = onNavigateToDownload,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Descargar")
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Escuchado recientemente", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    if (recentPlaylists.isEmpty()) {
                        EmptyRecentCard(
                            message = if (playlists.isEmpty()) {
                                "Tus playlists aparecerán aquí cuando crees una y la escuches."
                            } else {
                                "Reproduce una playlist y aparecerá aquí."
                            }
                        )
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(recentPlaylists, key = { it.playlist.id }) { playlist ->
                                RecentPlaylistCard(playlist = playlist) {
                                    onNavigateToPlaylist(playlist.playlist.id)
                                }
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Reproducidas hace poco", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    if (recentSongs.isEmpty()) {
                        EmptyRecentCard(message = "Las canciones que reproduzcas aparecerán aquí.")
                    } else {
                        recentSongs.forEach { song ->
                            RecentSongRow(song = song, onClick = { onPlaySong(song) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CurrentSongCard(song: Song, onClick: () -> Unit) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AlbumImage(song.albumArtUri, Modifier.size(56.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Continuar escuchando", style = MaterialTheme.typography.labelLarge)
                Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(song.artist, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Default.PlayArrow, contentDescription = "Reproducir")
        }
    }
}

@Composable
private fun RecentPlaylistCard(playlist: PlaylistWithSongs, onClick: () -> Unit) {
    ElevatedCard(
        modifier = Modifier.width(164.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val artwork = playlist.playlist.coverUriString ?: playlist.songs.firstOrNull()?.albumArtUriString
            AlbumImage(artwork, Modifier.fillMaxWidth().aspectRatio(1f))
            Text(
                playlist.playlist.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${playlist.songs.size} canciones",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun RecentSongRow(song: Song, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingContent = { AlbumImage(song.albumArtUri, Modifier.size(48.dp)) },
        trailingContent = { Icon(Icons.Default.PlayArrow, contentDescription = "Reproducir") },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    )
}

@Composable
private fun EmptyRecentCard(message: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.AutoMirrored.Filled.PlaylistPlay, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AlbumImage(model: Any?, modifier: Modifier = Modifier) {
    if (model != null) {
        AsyncImage(
            model = model,
            contentDescription = null,
            modifier = modifier.clip(RoundedCornerShape(12.dp)),
            contentScale = ContentScale.Crop
        )
    } else {
        Surface(
            modifier = modifier.clip(RoundedCornerShape(12.dp)),
            color = MaterialTheme.colorScheme.secondaryContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
    }
}
