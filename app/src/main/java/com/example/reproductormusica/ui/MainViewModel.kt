package com.example.reproductormusica.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.reproductormusica.data.database.AppDatabase
import com.example.reproductormusica.data.repository.MusicRepository
import com.example.reproductormusica.models.Song
import com.example.reproductormusica.services.MusicService
import com.example.reproductormusica.utils.advancedMatch
import com.example.reproductormusica.utils.MetadataCleaner
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getDatabase(application)
    private val preferences = application.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    private val _recentPlaylistIds = MutableStateFlow(loadRecentIds(RECENT_PLAYLISTS_KEY))
    val recentPlaylistIds: StateFlow<List<Long>> = _recentPlaylistIds.asStateFlow()
    private val _recentSongIds = MutableStateFlow(loadRecentIds(RECENT_SONGS_KEY))
    val recentSongIds: StateFlow<List<Long>> = _recentSongIds.asStateFlow()
    private val repository = MusicRepository(
        songDao = database.songDao(),
        contentResolver = application.contentResolver,
        context = application
    )

    private val playlistViewModel: PlaylistViewModel by lazy { PlaylistViewModel(application) }

    private var musicService: MusicService? = null

    private val _allSongs = MutableStateFlow<List<Song>>(emptyList())
    private val _searchQuery = MutableStateFlow("")
    private val _selectedTags = MutableStateFlow<Set<String>>(emptySet())
    private val _metadataRefreshProgress = MutableStateFlow<Pair<Int, Int>?>(null)
    private val _pendingSongDeletion = MutableStateFlow<Song?>(null)
    val pendingSongDeletion: StateFlow<Song?> = _pendingSongDeletion.asStateFlow()
    private var pendingSongDeletionJob: Job? = null
    val metadataRefreshProgress: StateFlow<Pair<Int, Int>?> = _metadataRefreshProgress.asStateFlow()
    private var metadataRefreshJob: Job? = null

    val songs: StateFlow<List<Song>> = combine(_allSongs, _searchQuery, _selectedTags, _pendingSongDeletion) { songs, query, tags, pending ->
        songs.filter { song ->
            val songTags = song.tags.split(",", ";").map(String::trim)
            song.id != pending?.id &&
                (query.isBlank() || advancedMatch(query, song.title) || advancedMatch(query, song.artist)) &&
                tags.all { selected -> songTags.any { it.equals(selected, ignoreCase = true) } }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val allSongs: StateFlow<List<Song>> = _allSongs.asStateFlow()
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _currentSong = MutableStateFlow<Song?>(null)
    val currentSong: StateFlow<Song?> = _currentSong.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _shuffleEnabled = MutableStateFlow(false)
    val shuffleEnabled: StateFlow<Boolean> = _shuffleEnabled.asStateFlow()

    private val _repeatMode = MutableStateFlow(androidx.media3.common.Player.REPEAT_MODE_OFF)
    val repeatMode: StateFlow<Int> = _repeatMode.asStateFlow()

    private val _playbackPosition = MutableStateFlow(0L)
    val playbackPosition: StateFlow<Long> = _playbackPosition.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    private val _playingPlaylistId = MutableStateFlow<Long?>(null)
    val playingPlaylistId: StateFlow<Long?> = _playingPlaylistId.asStateFlow()

    init {
        loadSongs()
        viewModelScope.launch {
            while (true) {
                musicService?.let { svc ->
                    _playbackPosition.value = svc.getCurrentPosition()
                    _duration.value = svc.getDuration().coerceAtLeast(0L)
                    _isPlaying.value = svc.isPlaying()
                }
                kotlinx.coroutines.delay(500)
            }
        }
    }

    fun setSearchQuery(query: String) { _searchQuery.value = query }
    fun setTagFilters(tags: Set<String>) { _selectedTags.value = tags.map(String::trim).filter(String::isNotBlank).toSet() }

    fun setMusicService(service: MusicService) {
        musicService = service
        service.onPlaybackStateChanged = { playing -> _isPlaying.value = playing }
        service.onSongChanged = { song ->
            _currentSong.value = song
            rememberRecentlyPlayed(RECENT_SONGS_KEY, _recentSongIds, song.id)
        }
        service.onShuffleModeChanged = { enabled -> _shuffleEnabled.value = enabled }
        service.onRepeatModeChanged = { mode -> _repeatMode.value = mode }
        _currentSong.value = service.currentSongValue()
        _isPlaying.value = service.isPlaying()
        _shuffleEnabled.value = service.isShuffleModeEnabled()
        _repeatMode.value = service.repeatModeValue()
        if (_allSongs.value.isNotEmpty() && _playingPlaylistId.value == null) service.setQueue(_allSongs.value)
    }

    fun setQueue(songs: List<Song>) {
        musicService?.setQueue(songs)
    }

    fun playSongInQueue(song: Song, queue: List<Song>, playlistId: Long?) {
        _playingPlaylistId.value = playlistId
        playlistId?.let { rememberRecentlyPlayed(RECENT_PLAYLISTS_KEY, _recentPlaylistIds, it) }
        musicService?.setQueue(queue)
        musicService?.playSong(song)
    }

    private fun loadSongs() {
        viewModelScope.launch {
            repository.getAllSongs().collect { list ->
                _allSongs.value = list
                if (_playingPlaylistId.value == null && list.isNotEmpty()) musicService?.setQueue(list)
            }
        }
    }

    fun playSong(song: Song) {
        _playingPlaylistId.value = null
        if (_allSongs.value.isNotEmpty()) musicService?.setQueue(_allSongs.value)
        musicService?.playSong(song)
    }
    fun playPause()          { musicService?.playPause() }
    fun playNext()           { musicService?.playNext() }
    fun playPrevious()       { musicService?.playPrevious() }
    fun seekTo(position: Long) { musicService?.seekTo(position) }

    fun setRepeatMode(mode: Int) {
        _repeatMode.value = mode
        musicService?.setRepeatMode(mode)
    }
    fun setShuffleMode(enabled: Boolean) {
        _shuffleEnabled.value = enabled
        musicService?.setShuffleMode(enabled)
    }

    fun addSongFromUri(uri: Uri) {
        viewModelScope.launch {
            val songId = repository.addSongFromUri(uri, getApplication())
            if (songId > 0) {
                playlistViewModel.addSongToDefaultPlaylist(songId)
            }
        }
    }

    fun refreshSongMetadata(song: Song) {
        viewModelScope.launch {
            val updated = repository.refreshSongMetadata(song)
            if (_currentSong.value?.id == song.id) _currentSong.value = updated
        }
    }

    fun refreshAllSongsMetadata() {
        if (metadataRefreshJob?.isActive == true) return
        val snapshot = _allSongs.value
        if (snapshot.isEmpty()) return
        metadataRefreshJob = viewModelScope.launch {
            _metadataRefreshProgress.value = 0 to snapshot.size
            try {
                snapshot.forEachIndexed { index, song ->
                    runCatching { repository.refreshSongMetadata(song) }
                        .getOrNull()
                        ?.let { updated ->
                            if (_currentSong.value?.id == updated.id) _currentSong.value = updated
                        }
                    _metadataRefreshProgress.value = (index + 1) to snapshot.size
                }
            } finally {
                _metadataRefreshProgress.value = null
            }
        }
    }

    fun deleteSong(song: Song) {
        viewModelScope.launch {
            _pendingSongDeletion.value?.let { commitSongDeletion(it) }
            pendingSongDeletionJob?.cancel()
            _pendingSongDeletion.value = song
            pendingSongDeletionJob = viewModelScope.launch {
                kotlinx.coroutines.delay(12_000)
                if (_pendingSongDeletion.value?.id == song.id) commitSongDeletion(song)
            }
        }
    }

    fun undoSongDeletion() {
        pendingSongDeletionJob?.cancel()
        pendingSongDeletionJob = null
        _pendingSongDeletion.value = null
    }

    private suspend fun commitSongDeletion(song: Song) {
        if (_currentSong.value?.id == song.id) {
            musicService?.stop()
            _currentSong.value = null
            _isPlaying.value = false
        }
        repository.deleteSong(song)
        playlistViewModel.cleanupDefaultPlaylistIfEmpty()
        if (_pendingSongDeletion.value?.id == song.id) _pendingSongDeletion.value = null
    }

    fun updateSongAlbumArt(song: Song, artUri: Uri) {
        viewModelScope.launch {
            repository.updateSongAlbumArt(song, artUri)
            if (_currentSong.value?.id == song.id) {
                _currentSong.value = _currentSong.value?.copy(albumArtUriString = artUri.toString())
            }
        }
    }

    fun updateSongInfo(song: Song, newTitle: String, newArtist: String, tags: String = song.tags) {
        val cleanedTitle = MetadataCleaner.cleanTrackTitle(newTitle)
        val cleanedArtist = MetadataCleaner.cleanArtistName(newArtist)
        val normalizedTags = tags.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.joinToString(",")
        viewModelScope.launch {
            repository.updateSongInfo(song.id, cleanedTitle, cleanedArtist, normalizedTags)
            if (_currentSong.value?.id == song.id) {
                _currentSong.value = _currentSong.value?.copy(title = cleanedTitle, artist = cleanedArtist, tags = normalizedTags)
            }
        }
    }

    fun playPlaylist(playlistId: Long, songs: List<Song>) {
        _playingPlaylistId.value = playlistId
        rememberRecentlyPlayed(RECENT_PLAYLISTS_KEY, _recentPlaylistIds, playlistId)
        musicService?.setQueue(songs)
        if (songs.isNotEmpty()) {
            musicService?.playSong(songs.first())
        }
    }

    fun stopPlaylist() {
        _playingPlaylistId.value = null
    }

    private fun loadRecentIds(key: String): List<Long> = preferences.getString(key, "")
        .orEmpty()
        .split(',')
        .mapNotNull(String::toLongOrNull)
        .distinct()
        .take(MAX_RECENT_ITEMS)

    private fun rememberRecentlyPlayed(key: String, state: MutableStateFlow<List<Long>>, id: Long) {
        val updated = (listOf(id) + state.value.filterNot { it == id }).take(MAX_RECENT_ITEMS)
        state.value = updated
        preferences.edit().putString(key, updated.joinToString(",")).apply()
    }

    companion object {
        private const val RECENT_PLAYLISTS_KEY = "recent_playlist_ids"
        private const val RECENT_SONGS_KEY = "recent_song_ids"
        private const val MAX_RECENT_ITEMS = 20
    }
}