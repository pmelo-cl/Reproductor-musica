package com.example.reproductormusica.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.LruCache
import com.example.reproductormusica.R
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.max

data class FetchedTrackMetadata(
    val albumArtUriString: String?,
    val artistDisplayName: String?,
    val albumTitle: String?
)

class MetadataFetcher private constructor(private val appContext: Context) {
    private val userAgent get() = appContext.getString(R.string.musicbrainz_user_agent)
    private val mbMutex = Mutex()
    @Volatile private var lastMusicBrainzRequestAt = 0L
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", userAgent).build())
        }.build()
    private val api = Retrofit.Builder()
        .baseUrl("https://musicbrainz.org/ws/2/")
        .client(http)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(MusicBrainzApi::class.java)
    private val metadataCache = LruCache<String, CachedMeta>(300)
    private val missingCoverIds = ConcurrentHashMap.newKeySet<String>()
    private val coverArtDir by lazy { File(appContext.filesDir, "covers").apply { mkdirs() } }

    private data class CachedMeta(val metadata: FetchedTrackMetadata?, val expiresAt: Long)
    private data class RankedRecording(
        val recording: MbRecordingJson,
        val artistName: String?,
        val confidence: Double
    )

    suspend fun fetchTrackMetadata(title: String, artist: String, albumHint: String? = null): FetchedTrackMetadata? {
        val cleanTitle = MetadataCleaner.cleanTrackTitle(title)
        val cleanArtist = MetadataCleaner.cleanArtistName(artist)
        val cleanAlbum = albumHint?.let(MetadataCleaner::cleanAlbumName)?.takeIf(String::isNotBlank)
        if (cleanTitle.isBlank() || isUnknown(cleanTitle) || !isNetworkAvailable()) return null

        val key = listOf(cleanTitle, cleanArtist, cleanAlbum.orEmpty())
            .joinToString("|") { MetadataCleaner.normalizedForMatch(it) }
        metadataCache.get(key)?.let { cached ->
            if (cached.expiresAt > System.currentTimeMillis()) return cached.metadata
            metadataCache.remove(key)
        }

        val queries = buildList {
            add(recordingQuery(cleanTitle, cleanArtist, cleanAlbum, quoted = true))
            add(recordingQuery(cleanTitle, cleanArtist, cleanAlbum, quoted = false))
            if (cleanAlbum != null) add("recording:\"${escapeLucene(cleanTitle)}\" AND release:\"${escapeLucene(cleanAlbum)}\"")
        }.distinct()

        var ranked: List<RankedRecording> = emptyList()
        var receivedSuccessfulResponse = false
        for (query in queries) {
            val response = search(query) ?: continue
            receivedSuccessfulResponse = true
            ranked = response.recordings.orEmpty()
                .mapNotNull { rank(it, cleanTitle, cleanArtist, cleanAlbum) }
                .sortedByDescending { it.confidence }
            if (ranked.isNotEmpty()) break
        }
        val best = ranked.firstOrNull() ?: run {
            if (receivedSuccessfulResponse) {
                metadataCache.put(key, CachedMeta(null, System.currentTimeMillis() + NO_MATCH_TTL_MS))
            }
            return null
        }

        var selected = best
        var selectedRelease: MbReleaseJson? = null
        var cover: File? = null
        for (candidate in ranked.take(MAX_RECORDING_CANDIDATES)) {
            // Search responses usually omit releases; load them from the recording lookup
            // before trying CAA so artwork retrieval works for ordinary search results too.
            val recordingWithReleases = if (candidate.recording.releases.isNullOrEmpty()) {
                lookupRecording(candidate.recording.id.orEmpty()) ?: candidate.recording
            } else {
                candidate.recording
            }
            val hydratedCandidate = candidate.copy(
                recording = recordingWithReleases,
                artistName = recordingWithReleases.artistCredit
                    ?.joinToString("") { (it.name ?: it.artist?.name.orEmpty()) + it.joinPhrase.orEmpty() }
                    ?.trim()
                    ?.takeIf(String::isNotBlank)
                    ?: candidate.artistName
            )
            if (candidate == best) selected = hydratedCandidate
            val orderedReleases = orderReleases(recordingWithReleases.releases.orEmpty(), cleanAlbum)
            val plausibleReleases = if (cleanAlbum.isNullOrBlank()) orderedReleases else orderedReleases.filter {
                similarity(cleanAlbum, it.title.orEmpty()) >= MIN_RELEASE_SIMILARITY
            }
            for (release in plausibleReleases.take(MAX_RELEASES_TO_CHECK)) {
                val releaseId = release.id?.takeIf(String::isNotBlank) ?: continue
                val file = fetchCover(releaseId) ?: continue
                selected = hydratedCandidate
                selectedRelease = release
                cover = file
                break
            }
            if (cover != null) break
        }
        if (selectedRelease == null) {
            val releases = orderReleases(selected.recording.releases.orEmpty(), cleanAlbum)
            selectedRelease = if (cleanAlbum.isNullOrBlank()) releases.firstOrNull() else releases.firstOrNull {
                similarity(cleanAlbum, it.title.orEmpty()) >= MIN_RELEASE_SIMILARITY
            }
        }

        val result = FetchedTrackMetadata(
            albumArtUriString = cover?.let { Uri.fromFile(it).toString() },
            artistDisplayName = selected.artistName?.let(MetadataCleaner::cleanArtistName),
            albumTitle = selectedRelease?.title?.let(MetadataCleaner::cleanAlbumName)?.takeIf(String::isNotBlank)
        )
        metadataCache.put(key, CachedMeta(result, System.currentTimeMillis() + MATCH_TTL_MS))
        return result
    }

    private fun rank(
        recording: MbRecordingJson,
        title: String,
        artist: String,
        album: String?
    ): RankedRecording? {
        val titleScore = similarity(title, MetadataCleaner.cleanTrackTitle(recording.title.orEmpty()))
        if (titleScore < MIN_TITLE_SIMILARITY) return null

        val credit = recording.artistCredit.orEmpty().joinToString("") {
            (it.name ?: it.artist?.name.orEmpty()) + it.joinPhrase.orEmpty()
        }.trim().takeIf(String::isNotBlank)
        val artistKnown = !isUnknown(artist)
        val artistScore = if (!artistKnown) 0.7 else credit?.let { similarity(artist, it) } ?: 0.0
        if (artistKnown && artistScore < MIN_ARTIST_SIMILARITY) return null

        val albumScore = album?.let { expected ->
            recording.releases.orEmpty().maxOfOrNull { similarity(expected, it.title.orEmpty()) } ?: 0.0
        } ?: 0.0
        val confidence = titleScore * 0.52 + artistScore * 0.28 +
            ((recording.score ?: 0.0).coerceIn(0.0, 100.0) / 100.0) * 0.12 +
            albumScore * if (album != null) 0.08 else 0.0
        if (confidence < MIN_CONFIDENCE) return null
        return RankedRecording(recording, credit, confidence)
    }

    private fun recordingQuery(title: String, artist: String, album: String?, quoted: Boolean): String {
        val titleValue = escapeLucene(title).let { if (quoted) "\"$it\"" else it }
        return buildString {
            append("recording:$titleValue")
            if (!isUnknown(artist)) append(" AND artist:\"${escapeLucene(artist)}\"")
            if (!album.isNullOrBlank()) append(" AND release:\"${escapeLucene(album)}\"")
        }
    }

    private suspend fun lookupRecording(id: String): MbRecordingJson? {
        if (id.isBlank()) return null
        return try {
            mbMutex.withLock {
                val remaining = MIN_MUSICBRAINZ_INTERVAL_MS - (System.currentTimeMillis() - lastMusicBrainzRequestAt)
                if (lastMusicBrainzRequestAt != 0L && remaining > 0L) delay(remaining)
                lastMusicBrainzRequestAt = System.currentTimeMillis()
                api.lookupRecording(id, "releases+artist-credits", "json")
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun search(query: String): MbRecordingSearchResponse? = try {
        mbMutex.withLock {
            val remaining = MIN_MUSICBRAINZ_INTERVAL_MS - (System.currentTimeMillis() - lastMusicBrainzRequestAt)
            if (lastMusicBrainzRequestAt != 0L && remaining > 0L) delay(remaining)
            lastMusicBrainzRequestAt = System.currentTimeMillis()
            api.searchRecording(query = query, format = "json", limit = 30)
        }
    } catch (_: Exception) {
        null
    }

    private fun orderReleases(releases: List<MbReleaseJson>, albumHint: String?): List<MbReleaseJson> {
        val hint = albumHint.orEmpty()
        return releases.sortedWith(
            compareBy<MbReleaseJson>(
                { if (hint.isBlank()) 0.0 else 1.0 - similarity(hint, it.title.orEmpty()) },
                {
                    when {
                        it.status.equals("Official", true) -> 0
                        it.status.equals("Promotion", true) -> 1
                        else -> 2
                    }
                },
                {
                    when (it.releaseGroup?.primaryType?.lowercase()) {
                        "album" -> 0
                        "ep" -> 1
                        "single" -> 2
                        else -> 3
                    }
                },
                { it.date.orEmpty() }
            )
        )
    }

    private suspend fun fetchCover(releaseId: String): File? = withContext(Dispatchers.IO) {
        val id = releaseId.filter { it.isLetterOrDigit() || it == '-' }
        if (id.isBlank() || id in missingCoverIds) return@withContext null
        val destination = File(coverArtDir, "mb_$id.img")
        if (destination.isFile && destination.length() > 0) return@withContext destination

        val request = Request.Builder()
            .url("https://coverartarchive.org/release/$id/front-500")
            .get()
            .build()
        try {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    if (response.code == 404) missingCoverIds.add(id)
                    return@withContext null
                }
                val body = response.body ?: return@withContext null
                if (body.contentType()?.type != "image") {
                    missingCoverIds.add(id)
                    return@withContext null
                }
                val bytes = readBounded(body.byteStream()) ?: return@withContext null
                if (!isImage(bytes)) {
                    missingCoverIds.add(id)
                    return@withContext null
                }
                val temp = File(coverArtDir, "mb_$id.tmp")
                temp.writeBytes(bytes)
                if (destination.exists()) destination.delete()
                if (!temp.renameTo(destination)) {
                    temp.delete()
                    return@withContext null
                }
                destination
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readBounded(input: java.io.InputStream): ByteArray? {
        input.use { stream ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                total += count
                if (total > MAX_COVER_BYTES) return null
                output.write(buffer, 0, count)
            }
            return output.toByteArray()
        }
    }

    private fun isImage(data: ByteArray): Boolean =
        data.size >= 8 &&
            ((data[0] == 0xFF.toByte() && data[1] == 0xD8.toByte()) ||
                (data[0] == 0x89.toByte() && data[1] == 0x50.toByte() &&
                    data[2] == 0x4E.toByte() && data[3] == 0x47.toByte()) ||
                (data[0] == 'R'.code.toByte() && data[1] == 'I'.code.toByte() &&
                    data[2] == 'F'.code.toByte() && data[3] == 'F'.code.toByte()))

    private fun similarity(left: String, right: String): Double {
        val a = MetadataCleaner.normalizedForMatch(left)
        val b = MetadataCleaner.normalizedForMatch(right)
        if (a.isBlank() || b.isBlank()) return 0.0
        if (a == b) return 1.0
        val contains = if (a.contains(b) || b.contains(a)) minOf(a.length, b.length).toDouble() / max(a.length, b.length) else 0.0
        val first = a.split(' ').toSet()
        val second = b.split(' ').toSet()
        val union = first union second
        val overlap = if (union.isEmpty()) 0.0 else (first intersect second).size.toDouble() / union.size
        val edit = 1.0 - levenshtein(a, b).toDouble() / max(a.length, b.length)
        return max(contains, max(overlap, edit))
    }

    private fun levenshtein(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            for (j in b.indices) {
                val replace = previous[j] + if (a[i] == b[j]) 0 else 1
                current[j + 1] = minOf(previous[j + 1] + 1, current[j] + 1, replace)
            }
            previous = current
        }
        return previous[b.length]
    }

    private fun isUnknown(value: String): Boolean =
        MetadataCleaner.normalizedForMatch(value) in UNKNOWN_VALUES

    private fun isNetworkAvailable(): Boolean {
        val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return false
        return manager.getNetworkCapabilities(network)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    private fun escapeLucene(value: String): String =
        value.replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("+", "\\+")
            .replace("-", "\\-")
            .replace(":", "\\:")
            .replace("(", "\\(")
            .replace(")", "\\)")
            .replace("[", "\\[")
            .replace("]", "\\]")
            .replace("{", "\\{")
            .replace("}", "\\}")
            .replace("~", "\\~")
            .replace("*", "\\*")
            .replace("?", "\\?")
            .replace("^", "\\^")

    companion object {
        const val MIN_MUSICBRAINZ_INTERVAL_MS = 1_100L
        const val MAX_RECORDING_CANDIDATES = 5
        const val MAX_RELEASES_TO_CHECK = 3
        const val MAX_COVER_BYTES = 8 * 1024 * 1024
        const val MIN_TITLE_SIMILARITY = 0.68
        const val MIN_ARTIST_SIMILARITY = 0.40
        const val MIN_RELEASE_SIMILARITY = 0.62
        const val MIN_CONFIDENCE = 0.53
        const val MATCH_TTL_MS = 7L * 24 * 60 * 60 * 1000
        const val NO_MATCH_TTL_MS = 12L * 60 * 60 * 1000
        val UNKNOWN_VALUES = setOf("", "unknown", "desconocido", "artista desconocido")

        @Volatile
        private var instance: MetadataFetcher? = null

        fun getInstance(context: Context): MetadataFetcher {
            val app = context.applicationContext
            return instance ?: synchronized(this) {
                instance ?: MetadataFetcher(app).also { instance = it }
            }
        }
    }
}

private interface MusicBrainzApi {
    @GET("recording/{id}")
    suspend fun lookupRecording(
        @Path("id") id: String,
        @Query("inc") includes: String,
        @Query("fmt") format: String
    ): MbRecordingJson

    @GET("recording")
    suspend fun searchRecording(
        @Query("query") query: String,
        @Query("fmt") format: String,
        @Query("limit") limit: Int
    ): MbRecordingSearchResponse
}

private data class MbRecordingSearchResponse(val recordings: List<MbRecordingJson>?)

private data class MbRecordingJson(
    val id: String?,
    val title: String?,
    val score: Double?,
    val releases: List<MbReleaseJson>?,
    @SerializedName("artist-credit") val artistCredit: List<MbArtistCreditJson>?
)

private data class MbReleaseJson(
    val id: String?,
    val title: String?,
    val status: String? = null,
    val date: String? = null,
    @SerializedName("release-group") val releaseGroup: MbReleaseGroupJson? = null
)

private data class MbReleaseGroupJson(
    @SerializedName("primary-type") val primaryType: String? = null
)

private data class MbArtistCreditJson(
    val name: String?,
    @SerializedName("joinphrase") val joinPhrase: String? = null,
    val artist: MbArtistJson? = null
)

private data class MbArtistJson(val name: String?)
