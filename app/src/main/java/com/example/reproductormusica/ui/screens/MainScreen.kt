package com.example.reproductormusica.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.reproductormusica.R
import com.example.reproductormusica.ui.MainViewModel
import com.example.reproductormusica.ui.PlaylistViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: MainViewModel,
    playlistViewModel: PlaylistViewModel,
    onNavigateToPlayer: () -> Unit,
    onNavigateToDownload: () -> Unit,
    onNavigateToPlaylistDetail: (Long) -> Unit,
    themeMode: String,
    greenAccent: Boolean,
    onThemeModeChange: (String) -> Unit,
    onGreenAccentChange: (Boolean) -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabStateHolder = rememberSaveableStateHolder()
    val refreshProgress by viewModel.metadataRefreshProgress.collectAsState()
    var showCreatePlaylistDialog by rememberSaveable { mutableStateOf(false) }
    var newPlaylistName by rememberSaveable { mutableStateOf("") }

    val pickAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri: Uri? -> uri?.let { viewModel.addSongFromUri(it) } }
    )

    BackHandler(enabled = selectedTab != 0) { selectedTab = 0 }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            floatingActionButton = {
                if (selectedTab == 1) {
                    FloatingActionButton(
                        onClick = { showCreatePlaylistDialog = true },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = stringResource(R.string.new_playlist))
                    }
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            NavigationBarItem(
                                icon = { Icon(Icons.Default.Home, contentDescription = null) },
                                label = { Text("Inicio") },
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 }
                            )
                            NavigationBarItem(
                                icon = { Icon(Icons.AutoMirrored.Filled.PlaylistPlay, contentDescription = null) },
                                label = { Text("Playlists") },
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 }
                            )
                            NavigationBarItem(
                                icon = { Icon(Icons.Default.LibraryMusic, contentDescription = null) },
                                label = { Text("Biblioteca") },
                                selected = selectedTab == 2,
                                onClick = { selectedTab = 2 }
                            )
                            NavigationBarItem(
                                icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                label = { Text("Ajustes") },
                                selected = selectedTab == 3,
                                onClick = { selectedTab = 3 }
                            )
                        }
                }
            }
        ) { padding ->
            Row(Modifier.fillMaxSize().padding(padding)) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        header = {
                            Icon(
                                painter = painterResource(R.drawable.ic_feed),
                                contentDescription = "Reproductor",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(vertical = 16.dp).size(28.dp)
                            )
                        }
                    ) {
                        NavigationRailItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = { Icon(Icons.Default.Home, null) },
                            label = { Text("Inicio") }
                        )
                        NavigationRailItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = { Icon(Icons.AutoMirrored.Filled.PlaylistPlay, null) },
                            label = { Text("Playlists") }
                        )
                        NavigationRailItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = { Icon(Icons.Default.LibraryMusic, null) },
                            label = { Text("Biblioteca") }
                        )
                        NavigationRailItem(
                            selected = selectedTab == 3,
                            onClick = { selectedTab = 3 },
                            icon = { Icon(Icons.Default.Settings, null) },
                            label = { Text("Ajustes") }
                        )
                    }
                }
                Column(Modifier.fillMaxSize().weight(1f)) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        tabStateHolder.SaveableStateProvider(selectedTab) {
                            when (selectedTab) {
                            0 -> FeedScreen(
                                viewModel = viewModel,
                                playlistViewModel = playlistViewModel,
                                onPickAudio = { pickAudioLauncher.launch(arrayOf("audio/*")) },
                                onNavigateToDownload = onNavigateToDownload,
                                onNavigateToPlaylist = onNavigateToPlaylistDetail,
                                onPlaySong = { song ->
                                    viewModel.playSong(song)
                                    onNavigateToPlayer()
                                }
                            )
                            1 -> PlaylistListScreen(
                                playlistViewModel = playlistViewModel,
                                mainViewModel = viewModel,
                                onNavigateToPlaylist = onNavigateToPlaylistDetail,
                                onPickAudio = { pickAudioLauncher.launch(arrayOf("audio/*")) },
                                onNavigateToDownload = onNavigateToDownload
                            )
                            2 -> LibraryScreen(
                                viewModel = viewModel,
                                onNavigateToPlayer = onNavigateToPlayer,
                                onNavigateToDownload = onNavigateToDownload
                            )
                            else -> SettingsScreen(
                                themeMode = themeMode,
                                greenAccent = greenAccent,
                                metadataRefreshProgress = refreshProgress,
                                onThemeModeChange = onThemeModeChange,
                                onGreenAccentChange = onGreenAccentChange,
                                onRefreshMetadata = viewModel::refreshAllSongsMetadata,
                                onBack = { selectedTab = 0 }
                            )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreatePlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            title = { Text(stringResource(R.string.new_playlist)) },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text(stringResource(R.string.name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newPlaylistName.isNotBlank()) {
                            playlistViewModel.createPlaylist(newPlaylistName.trim())
                            newPlaylistName = ""
                            showCreatePlaylistDialog = false
                        }
                    },
                    enabled = newPlaylistName.isNotBlank()
                ) { Text(stringResource(R.string.create)) }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}
