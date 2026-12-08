package com.example.reproductormusica.services

import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.LibraryResult
import com.example.reproductormusica.data.database.AppDatabase
import com.example.reproductormusica.models.Song
import com.google.common.util.concurrent.Futures
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class MusicService : MediaLibraryService() {
    private val binder = LocalBinder()
    private lateinit var player: ExoPlayer
    private var librarySession: MediaLibrarySession? = null
    private val serviceScope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var currentSong: Song? = null
    private var songQueue: List<Song> = emptyList()
    private var librarySongs: List<Song> = emptyList()
    private var repeatMode = Player.REPEAT_MODE_OFF

    var onPlaybackStateChanged: ((Boolean) -> Unit)? = null
    var onSongChanged: ((Song) -> Unit)? = null
    var onShuffleModeChanged: ((Boolean) -> Unit)? = null
    var onRepeatModeChanged: ((Int) -> Unit)? = null

    inner class LocalBinder : Binder() {
        fun getService(): MusicService = this@MusicService
    }

    private val libraryCallback = object : MediaLibrarySession.Callback {
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val requestedItem = mediaItems.getOrNull(startIndex.coerceAtLeast(0)) ?: mediaItems.firstOrNull()
            val requestedId = requestedItem?.mediaId
            val libraryIndex = librarySongs.indexOfFirst { it.id.toString() == requestedId }
            if (libraryIndex < 0) {
                return Futures.immediateFuture(
                    MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs)
                )
            }
            songQueue = librarySongs
            val queueItems = librarySongs.map(::toMediaItem)
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(queueItems, libraryIndex, startPositionMs)
            )
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = MediaItem.Builder()
                .setMediaId(ROOT_ID)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("Biblioteca")
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .build()
                )
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val children = if (parentId == ROOT_ID) {
                librarySongs.map(::toMediaItem)
                    .drop(page * pageSize)
                    .take(pageSize)
            } else emptyList()
            return Futures.immediateFuture(
                LibraryResult.ofItemList(com.google.common.collect.ImmutableList.copyOf(children), params)
            )
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val song = librarySongs.firstOrNull { it.id.toString() == mediaId }
                ?: return Futures.immediateFuture(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
            return Futures.immediateFuture(LibraryResult.ofItem(toMediaItem(song), null))
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> {
            return Futures.immediateFuture(LibraryResult.ofVoid())
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val results = librarySongs.filter {
                it.title.contains(query, ignoreCase = true) ||
                    it.artist.contains(query, ignoreCase = true) ||
                    (it.album?.contains(query, ignoreCase = true) == true)
            }.drop(page * pageSize).take(pageSize).map(::toMediaItem)
            return Futures.immediateFuture(
                LibraryResult.ofItemList(com.google.common.collect.ImmutableList.copyOf(results), params)
            )
        }
    }

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this).build()
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                onPlaybackStateChanged?.invoke(isPlaying)
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                onShuffleModeChanged?.invoke(shuffleModeEnabled)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                this@MusicService.repeatMode = repeatMode
                onRepeatModeChanged?.invoke(repeatMode)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val song = mediaItem?.mediaId?.toLongOrNull()
                    ?.let { id -> songQueue.firstOrNull { it.id == id } ?: librarySongs.firstOrNull { it.id == id } }
                if (song != null) {
                    currentSong = song
                    onSongChanged?.invoke(song)
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_IDLE) onPlaybackStateChanged?.invoke(false)
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                Log.e("MusicService", "Error al reproducir", error)
            }
        })
        librarySession = MediaLibrarySession.Builder(this, player, libraryCallback).build()
        serviceScope.launch {
            AppDatabase.getDatabase(this@MusicService).songDao().getAllSongs().collect { songs ->
                librarySongs = songs
                if (songQueue.isEmpty()) setQueue(songs)
                else librarySession?.notifyChildrenChanged(ROOT_ID, songs.size, null)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        librarySession

    override fun onBind(intent: Intent?): IBinder? {
        return when (intent?.action) {
            "androidx.media3.session.MediaLibraryService",
            "android.media.browse.MediaBrowserService" -> super.onBind(intent)
            else -> binder
        }
    }

    private fun toMediaItem(song: Song): MediaItem =
        MediaItem.Builder()
            .setMediaId(song.id.toString())
            .setUri(song.uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(song.title)
                    .setArtist(song.artist)
                    .setAlbumTitle(song.album)
                    .setArtworkUri(song.albumArtUri)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build()
            )
            .build()

    fun setQueue(songs: List<Song>) {
        val currentId = player.currentMediaItem?.mediaId
        val position = player.currentPosition.coerceAtLeast(0L)
        songQueue = songs.toList()
        val items = songQueue.map(::toMediaItem)
        if (items.isEmpty()) {
            player.clearMediaItems()
            currentSong = null
            return
        }
        val currentIndex = items.indexOfFirst { it.mediaId == currentId }
        if (currentIndex >= 0) {
            player.setMediaItems(items, currentIndex, position)
        } else if (player.mediaItemCount == 0) {
            player.setMediaItems(items)
        } else {
            player.setMediaItems(items)
        }
        librarySession?.notifyChildrenChanged(ROOT_ID, librarySongs.size, null)
    }

    fun playSong(song: Song) {
        val index = songQueue.indexOfFirst { it.id == song.id }
        if (index >= 0) {
            player.seekToDefaultPosition(index)
        } else {
            songQueue = listOf(song)
            player.setMediaItems(listOf(toMediaItem(song)))
        }
        currentSong = song
        player.prepare()
        player.play()
        onSongChanged?.invoke(song)
    }

    fun playPause() {
        if (player.isPlaying) player.pause() else {
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
        }
    }

    fun playNext() {
        if (player.hasNextMediaItem()) player.seekToNextMediaItem()
        else if (repeatMode == Player.REPEAT_MODE_ALL && player.mediaItemCount > 0) {
            player.seekToDefaultPosition(0)
            player.play()
        }
    }

    fun playPrevious() {
        if (player.currentPosition > 3_000L) player.seekTo(0)
        else if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem()
    }

    fun seekTo(positionMs: Long) = player.seekTo(positionMs)
    fun getCurrentPosition(): Long = player.currentPosition
    fun getDuration(): Long = player.duration
    fun isPlaying(): Boolean = player.isPlaying
    fun isShuffleModeEnabled(): Boolean = player.shuffleModeEnabled
    fun repeatModeValue(): Int = player.repeatMode
    fun currentSongValue(): Song? = currentSong

    fun stop() {
        player.stop()
        currentSong = null
        onPlaybackStateChanged?.invoke(false)
    }

    fun setRepeatMode(mode: Int) {
        repeatMode = mode
        player.repeatMode = mode
    }

    fun setShuffleMode(enabled: Boolean) {
        player.shuffleModeEnabled = enabled
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.isPlaying) stopSelf()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        librarySession?.release()
        player.release()
        librarySession = null
        super.onDestroy()
    }

    companion object {
        private const val ROOT_ID = "music_root"
        const val ACTION_PLAY = "action_play"
        const val ACTION_PAUSE = "action_pause"
        const val ACTION_NEXT = "action_next"
        const val ACTION_PREVIOUS = "action_previous"
        const val ACTION_STOP = "action_stop"
    }
}
