package com.example.reproductormusica.data.repository

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.OpenableColumns
import com.example.reproductormusica.data.database.SongDao
import com.example.reproductormusica.models.Song
import com.example.reproductormusica.utils.MetadataFetcher
import com.example.reproductormusica.utils.MetadataCleaner
import com.example.reproductormusica.utils.sanitizedFileName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

class MusicRepository(
    private val songDao: SongDao,
    private val contentResolver: ContentResolver,
    private val context: Context
) {
    fun getAllSongs(): Flow<List<Song>> = songDao.getAllSongs()

    suspend fun addSongFromUri(uri: Uri, context: Context): Long {
        return withContext(Dispatchers.IO) {
            val fallbackTitle = MetadataCleaner.cleanTrackTitle(displayName(uri))
            val existing = songDao.getSongByUri(uri.toString())
            if (existing != null) {
                return@withContext -1L
            }

            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (e: SecurityException) {
                e.printStackTrace()
            }

            val retriever = MediaMetadataRetriever()
            return@withContext try {
                retriever.setDataSource(context, uri)
                val extractedTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                val extractedArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                val extractedAlbum = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                val duration = durationStr?.toLongOrNull() ?: 0L

                val title = MetadataCleaner.cleanTrackTitle(
                    extractedTitle?.takeIf { it.isNotBlank() } ?: fallbackTitle
                ).ifBlank { fallbackTitle }
                val artist = MetadataCleaner.cleanArtistName(
                    extractedArtist?.takeIf { it.isNotBlank() } ?: "Artista desconocido"
                ).ifBlank { "Artista desconocido" }

                val embedded = retriever.embeddedPicture
                var albumArtUri: String? = null
                if (embedded != null && embedded.isNotEmpty()) {
                    albumArtUri = saveEmbeddedArt(context, embedded)
                }

                val album = extractedAlbum?.takeIf { it.isNotBlank() }
                    ?.let(MetadataCleaner::cleanAlbumName)?.takeIf { it.isNotBlank() }

                val song = Song(
                    title = title,
                    artist = artist,
                    album = album,
                    uriString = uri.toString(),
                    albumArtUriString = albumArtUri,
                    duration = duration
                )
                val insertId = songDao.insert(song)
                if (insertId == -1L) return@withContext -1L

                val current = song.copy(id = insertId)
                // Embedded art may be a video thumbnail; check a high-confidence album cover online too.
                val shouldFetchOnline = isNetworkAvailable(context)
                if (shouldFetchOnline) {
                    try {
                        val meta = MetadataFetcher.getInstance(context).fetchTrackMetadata(title, artist, album)
                        if (meta != null) {
                            val updated = current.copy(
                                albumArtUriString = meta.albumArtUriString ?: current.albumArtUriString,
                                artist = meta.artistDisplayName?.let(MetadataCleaner::cleanArtistName) ?: current.artist,
                                album = meta.albumTitle?.let(MetadataCleaner::cleanAlbumName) ?: current.album
                            )
                            if (updated != current) {
                                songDao.update(updated)
                            }
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                insertId
            } catch (e: Exception) {
                e.printStackTrace()
                val song = Song(
                    title = fallbackTitle,
                    artist = "Desconocido",
                    uriString = uri.toString(),
                    duration = 0L
                )
                songDao.insert(song)
            } finally {
                retriever.release()
            }
        }
    }

    suspend fun refreshSongMetadata(song: Song): Song = withContext(Dispatchers.IO) {
        val cleanTitle = MetadataCleaner.cleanTrackTitle(song.title)
        val cleanArtist = MetadataCleaner.cleanArtistName(song.artist)
        val cleanAlbum = song.album?.let(MetadataCleaner::cleanAlbumName)
        val meta = if (isNetworkAvailable(context)) {
            runCatching {
                MetadataFetcher.getInstance(context).fetchTrackMetadata(cleanTitle, cleanArtist, cleanAlbum)
            }.getOrNull()
        } else null
        val updated = song.copy(
            title = cleanTitle,
            artist = meta?.artistDisplayName?.let(MetadataCleaner::cleanArtistName) ?: cleanArtist,
            album = meta?.albumTitle?.let(MetadataCleaner::cleanAlbumName) ?: cleanAlbum,
            albumArtUriString = meta?.albumArtUriString ?: song.albumArtUriString
        )
        if (updated != song) songDao.update(updated)
        updated
    }

    suspend fun deleteSong(song: Song) {
        songDao.delete(song)
    }

    suspend fun updateSongAlbumArt(song: Song, artUri: Uri) {
        val updated = song.copy(albumArtUriString = artUri.toString())
        songDao.update(updated)
    }

    suspend fun updateSongInfo(songId: Long, title: String, artist: String, tags: String) {
        songDao.updateInfo(
            songId,
            MetadataCleaner.cleanTrackTitle(title),
            MetadataCleaner.cleanArtistName(artist),
            tags
        )
    }

    private fun displayName(uri: Uri): String {
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.sanitizedFileName()
    }

    private fun saveEmbeddedArt(context: Context, bytes: ByteArray): String {
        val dir = File(context.cacheDir, "album_art").apply { mkdirs() }
        val name = "emb_${abs(bytes.contentHashCode())}.jpg"
        val f = File(dir, name)
        f.writeBytes(bytes)
        return Uri.fromFile(f).toString()
    }

    private fun isNetworkAvailable(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}