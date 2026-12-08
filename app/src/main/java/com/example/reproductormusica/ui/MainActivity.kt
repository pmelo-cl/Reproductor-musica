package com.example.reproductormusica.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.reproductormusica.services.DownloadService
import com.example.reproductormusica.services.MusicService
import com.example.reproductormusica.ui.screens.*
import com.example.reproductormusica.ui.components.MiniPlayerBar
import com.example.reproductormusica.ui.theme.ReproductorMusicaTheme
import com.example.reproductormusica.utils.AlbumCoverColorExtractor
import com.example.reproductormusica.utils.AlbumCoverPalette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val musicServiceState = mutableStateOf<MusicService?>(null)

    private val _downloadServiceReady = MutableStateFlow(false)
    val downloadServiceReady: StateFlow<Boolean> = _downloadServiceReady.asStateFlow()
    private var downloadService: DownloadService? = null

    private var isMusicBound = false
    private var isDownloadBound = false

    private val musicConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as MusicService.LocalBinder
            musicServiceState.value = binder.getService()
            isMusicBound = true
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            musicServiceState.value = null
            isMusicBound = false
        }
    }

    private val downloadConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as DownloadService.LocalBinder
            downloadService = binder.getService()
            _downloadServiceReady.value = true
            isDownloadBound = true
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            downloadService = null
            _downloadServiceReady.value = false
            isDownloadBound = false
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Intent(this, MusicService::class.java).also { intent ->
            bindService(intent, musicConnection, Context.BIND_AUTO_CREATE)
        }
        Intent(this, DownloadService::class.java).also { intent ->
            bindService(intent, downloadConnection, Context.BIND_AUTO_CREATE)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }

        setContent {
            val mainViewModel: MainViewModel = viewModel()
            val currentSong by mainViewModel.currentSong.collectAsState()
            var coverPalette by remember { mutableStateOf<AlbumCoverPalette?>(null) }
            LaunchedEffect(currentSong?.albumArtUriString) {
                coverPalette = AlbumCoverColorExtractor.extract(this@MainActivity, currentSong?.albumArtUri)
            }
            val preferences = remember { getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
            var themeMode by rememberSaveable {
                mutableStateOf(preferences.getString("theme_mode", "system") ?: "system")
            }
            var greenAccent by rememberSaveable {
                mutableStateOf(preferences.getBoolean("green_accent", true))
            }
            val isDarkTheme = when (themeMode) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            ReproductorMusicaTheme(
                darkTheme = isDarkTheme,
                greenAccent = greenAccent,
                coverPalette = coverPalette
            ) {
                val navController = rememberNavController()
                val downloadViewModel: DownloadViewModel = viewModel()
                val playlistViewModel: PlaylistViewModel = viewModel()

                val musicService = musicServiceState.value
                val downloadReady by downloadServiceReady.collectAsState()
                val isPlaying by mainViewModel.isPlaying.collectAsState()
                val playbackPosition by mainViewModel.playbackPosition.collectAsState()
                val playbackDuration by mainViewModel.duration.collectAsState()
                val currentDestination by navController.currentBackStackEntryAsState()
                val scope = rememberCoroutineScope()

                LaunchedEffect(Unit) {
                    downloadViewModel.onSongDownloaded = { song ->
                        scope.launch {
                            playlistViewModel.addSongToDefaultPlaylist(song.id)
                        }
                    }
                    downloadViewModel.onPlaylistDownloaded = { outcome ->
                        scope.launch {
                            playlistViewModel.createPlaylistFromDownload(
                                outcome.songs,
                                outcome.playlistTitleHint
                            )
                            for (song in outcome.songs) {
                                playlistViewModel.addSongToDefaultPlaylist(song.id)
                            }
                        }
                    }
                }

                LaunchedEffect(musicService) {
                    musicService?.let { mainViewModel.setMusicService(it) }
                }

                LaunchedEffect(downloadReady) {
                    if (downloadReady && downloadService != null) {
                        downloadViewModel.setDownloadService(downloadService!!)
                    }
                }

                Scaffold(
                    bottomBar = {
                        val song = currentSong
                        if (song != null && currentDestination?.destination?.route != "player") {
                            MiniPlayerBar(
                                song = song,
                                isPlaying = isPlaying,
                                positionMs = playbackPosition,
                                durationMs = playbackDuration,
                                onPlayPause = mainViewModel::playPause,
                                onNext = mainViewModel::playNext,
                                onPrevious = mainViewModel::playPrevious,
                                onBarClick = { navController.navigate("player") },
                                modifier = Modifier
                            )
                        }
                    }
                ) { scaffoldPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = "main",
                        modifier = Modifier.padding(scaffoldPadding)
                    ) {
                    composable("main") {
                        MainScreen(
                            viewModel = mainViewModel,
                            playlistViewModel = playlistViewModel,
                            onNavigateToPlayer = { navController.navigate("player") },
                            onNavigateToDownload = { navController.navigate("download") },
                            onNavigateToPlaylistDetail = { playlistId ->
                                navController.navigate("playlist/$playlistId")
                            },
                            themeMode = themeMode,
                            greenAccent = greenAccent,
                            onThemeModeChange = { mode ->
                                themeMode = mode
                                preferences.edit().putString("theme_mode", mode).apply()
                            },
                            onGreenAccentChange = { enabled ->
                                greenAccent = enabled
                                preferences.edit().putBoolean("green_accent", enabled).apply()
                            }
                        )
                    }
                    composable("player") {
                        PlayerScreen(
                            viewModel = mainViewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable("download") {
                        DownloadScreen(
                            viewModel = downloadViewModel,
                            downloadServiceReady = downloadReady,
                            onBack = { navController.popBackStack() },
                            onDownloadComplete = { navController.popBackStack() }
                        )
                    }
                    composable(
                        route = "playlist/{playlistId}",
                        arguments = listOf(navArgument("playlistId") { type = NavType.LongType })
                    ) { backStackEntry ->
                        val playlistId =
                            backStackEntry.arguments?.getLong("playlistId") ?: return@composable
                        PlaylistDetailScreen(
                            playlistId = playlistId,
                            playlistViewModel = playlistViewModel,
                            mainViewModel = mainViewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isMusicBound) unbindService(musicConnection)
        if (isDownloadBound) unbindService(downloadConnection)
    }
}