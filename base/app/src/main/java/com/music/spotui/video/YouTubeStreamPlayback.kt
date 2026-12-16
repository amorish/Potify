/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.video

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import com.music.spotui.data.DataSaver
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.local.LocalTrack
import com.music.spotui.di.Graph
import com.music.spotui.di.LocalPlayer
import com.music.spotui.di.SongPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Direct playback & station continuation for YouTube / YouTube Music tracks and videos
 * through [LocalPlayer] + [YouTubeSource] (NewPipeExtractor), without requiring a Spotify track.
 */
object YouTubeStreamPlayback {
    private const val TAG = "YouTubeStream"
    const val SCHEME = "myspoti-yt"
    const val URL_STREAM_PREFIX = "ytstream:"
    const val URL_VIDEO_PREFIX = "ytvideo:"
    const val STATION_CONTEXT_PREFIX = "ytstation:"

    data class ResolvedAudio(
        val videoId: String,
        val url: String,
        val headers: Map<String, String>,
        val mimeType: String?,
        val fetchedAtMs: Long = System.currentTimeMillis(),
    )

    data class StationSession(
        val contextUri: String,
        val playlistId: String?,
        val artistName: String,
    )

    private const val AUDIO_CACHE_TTL_MS = 2 * 3_600_000L
    private val resolvedCache = ConcurrentHashMap<String, ResolvedAudio>()
    @Volatile private var activeStation: StationSession? = null
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun isYouTubeUrl(url: String): Boolean =
        url.startsWith(URL_STREAM_PREFIX) || url.startsWith(URL_VIDEO_PREFIX)

    fun parseUrl(url: String): Pair<String, Boolean>? = when {
        url.startsWith(URL_VIDEO_PREFIX) -> url.removePrefix(URL_VIDEO_PREFIX).substringBefore('|').takeIf { it.isNotBlank() }?.let { it to true }
        url.startsWith(URL_STREAM_PREFIX) -> url.removePrefix(URL_STREAM_PREFIX).substringBefore('|').takeIf { it.isNotBlank() }?.let { it to false }
        else -> null
    }

    fun uri(videoId: String, isVideo: Boolean = false): Uri = Uri.Builder()
        .scheme(SCHEME)
        .authority("track")
        .appendPath(videoId)
        .apply { if (isVideo) appendQueryParameter("video", "1") }
        .build()

    fun videoIdOf(uri: Uri?): String? =
        uri?.takeIf { it.scheme == SCHEME }?.lastPathSegment?.takeIf { it.isNotBlank() }

    fun isVideoItem(uri: Uri?): Boolean =
        uri?.scheme == SCHEME && uri.getQueryParameter("video") == "1"

    fun stableLocalId(videoId: String): Long =
        -2_000_000_000L - (videoId.hashCode().toLong() and 0x0FFF_FFFFL)

    fun toLocalTrack(item: YouTubeTrackItem, asVideo: Boolean = item.isVideo): LocalTrack = LocalTrack(
        id = stableLocalId(item.videoId),
        uri = uri(item.videoId, isVideo = asVideo),
        title = item.title,
        artist = item.artist,
        album = item.album,
        durationMs = item.durationMs.coerceAtLeast(0L),
        artUri = Uri.parse(item.thumbnailUrl),
    )

    fun toSongsModel(item: YouTubeTrackItem, asVideo: Boolean = item.isVideo): SongsModel = SongsModel(
        id = ("yt:${item.videoId}").hashCode() and 0x7fffffff,
        title = item.title,
        album = item.album,
        singer = item.artist,
        coverUri = item.thumbnailUrl,
        url = (if (asVideo) URL_VIDEO_PREFIX else URL_STREAM_PREFIX) + item.videoId,
        durationMs = item.durationMs.toInt().coerceAtLeast(0),
    )

    fun stationContextUri(browseId: String, playlistId: String?): String =
        "$STATION_CONTEXT_PREFIX${browseId.ifBlank { playlistId.orEmpty() }}"

    fun currentStation(): StationSession? = activeStation

    fun clearStationIfDifferent(contextUri: String) {
        val current = activeStation ?: return
        if (current.contextUri != contextUri) activeStation = null
    }

    fun playItems(
        items: List<YouTubeTrackItem>,
        index: Int = 0,
        contextName: String,
        contextUri: String = "",
        asVideo: Boolean = false,
        stationPlaylistId: String? = null,
        artistName: String = "",
    ) {
        if (items.isEmpty()) return
        if (DataSaver.active) {
            main.post {
                Toast.makeText(Graph.app, app.myspoti.engine.R.string.data_saver_blocked, Toast.LENGTH_SHORT).show()
            }
            return
        }
        val effectiveContextUri = contextUri.ifBlank {
            if (!stationPlaylistId.isNullOrBlank()) stationContextUri("", stationPlaylistId) else ""
        }
        activeStation = if (!stationPlaylistId.isNullOrBlank() || effectiveContextUri.startsWith(STATION_CONTEXT_PREFIX)) {
            StationSession(
                contextUri = effectiveContextUri,
                playlistId = stationPlaylistId,
                artistName = artistName.ifBlank { contextName },
            )
        } else {
            null
        }
        val tracks = items.map { toLocalTrack(it, asVideo = asVideo) }
        val startIdx = index.coerceIn(0, tracks.lastIndex)
        main.post {
            LocalPlayer.play(
                list = tracks,
                index = startIdx,
                shuffle = false,
                context = contextName,
                contextUri = effectiveContextUri,
                continues = activeStation != null,
            )
        }
    }

    fun playSingle(
        videoId: String,
        title: String,
        artist: String = "",
        thumbnailUrl: String = "",
        durationMs: Long = 0L,
        asVideo: Boolean = false,
    ) {
        val item = YouTubeTrackItem(
            videoId = videoId,
            title = title.ifBlank { videoId },
            artist = artist,
            durationMs = durationMs,
            thumbnailUrl = thumbnailUrl.ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" },
            isVideo = asVideo,
        )
        playItems(
            items = listOf(item),
            index = 0,
            contextName = artist.ifBlank { title.ifBlank { "YouTube" } },
            asVideo = asVideo,
            stationPlaylistId = if (asVideo) null else "RDAMVM$videoId",
            artistName = artist,
        )
    }

    /** Plays a YouTube artist station by resolving their YTM radio playlist + station tracks. */
    fun startArtistStation(
        artistName: String,
        knownId: String = "",
        onEmpty: (() -> Unit)? = null,
    ) {
        if (DataSaver.active) {
            main.post {
                Toast.makeText(Graph.app, app.myspoti.engine.R.string.data_saver_blocked, Toast.LENGTH_SHORT).show()
            }
            return
        }
        scope.launch {
            val bundle = runCatching { YtMusicArtistClient.loadArtistBundle(artistName, knownId) }.getOrNull()
            val tracks = bundle?.stationTracks?.ifEmpty { bundle.videos }.orEmpty()
            if (tracks.isEmpty()) {
                withContext(Dispatchers.Main) {
                    onEmpty?.invoke() ?: Toast.makeText(
                        Graph.app,
                        Graph.app.getString(app.myspoti.engine.R.string.youtube_station_unavailable),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                return@launch
            }
            val title = Graph.app.getString(
                app.myspoti.engine.R.string.youtube_artist_station_title,
                bundle?.name?.ifBlank { artistName } ?: artistName,
            )
            playItems(
                items = tracks,
                index = 0,
                contextName = title,
                contextUri = stationContextUri(bundle?.browseId.orEmpty(), bundle?.radioPlaylistId),
                asVideo = false,
                stationPlaylistId = bundle?.radioPlaylistId,
                artistName = bundle?.name?.ifBlank { artistName } ?: artistName,
            )
        }
    }

    /** Loads more station tracks when the local YouTube station queue reaches its last item. */
    suspend fun continuationTracks(current: LocalTrack, existing: List<LocalTrack>): List<LocalTrack> {
        val currentVideoId = videoIdOf(current.uri) ?: return emptyList()
        val station = activeStation?.takeIf { it.contextUri == LocalPlayer.contextUri }
        val seen = existing.mapNotNull { videoIdOf(it.uri) }.toSet()
        val playlistId = station?.playlistId ?: "RDAMVM$currentVideoId"
        val more = YtMusicArtistClient.loadStationTracks(
            playlistId = playlistId,
            seedVideoId = currentVideoId,
            excludeVideoIds = seen,
        ).ifEmpty {
            YtMusicArtistClient.loadStationTracks(
                playlistId = "RDAMVM$currentVideoId",
                seedVideoId = currentVideoId,
                excludeVideoIds = seen,
            )
        }
        return more.map { toLocalTrack(it, asVideo = false) }
    }

    fun invalidate(videoId: String) {
        resolvedCache.remove(videoId)
    }

    fun resolveAudio(videoId: String, fresh: Boolean = false): ResolvedAudio? {
        if (!fresh) {
            resolvedCache[videoId]?.takeIf { System.currentTimeMillis() - it.fetchedAtMs < AUDIO_CACHE_TTL_MS }?.let {
                return it
            }
        }
        val watchUrl = "https://www.youtube.com/watch?v=$videoId"
        val info = runCatching { YouTubeSource.info(watchUrl, fresh = fresh) }.getOrElse {
            Log.w(TAG, "YouTubeSource.info($videoId) failed: ${it.message}")
            return null
        }
        val stream = pickAudioStream(info.audioStreams) ?: return null
        val headers = MusicVideoController.streamHeaders(stream.content)
        val mime = when (stream.format) {
            MediaFormat.M4A -> "audio/mp4"
            MediaFormat.WEBMA_OPUS -> "audio/webm"
            else -> stream.format?.mimeType
        }
        return ResolvedAudio(
            videoId = videoId,
            url = stream.content,
            headers = headers,
            mimeType = mime,
        ).also { resolvedCache[videoId] = it }
    }

    internal fun pickAudioStream(streams: List<AudioStream>): AudioStream? =
        streams.filter { it.content.isNotBlank() }
            .sortedWith(
                compareByDescending<AudioStream> {
                    when (it.format) {
                        MediaFormat.M4A -> 2
                        MediaFormat.WEBMA_OPUS -> 1
                        else -> 0
                    }
                }.thenByDescending { it.averageBitrate },
            )
            .firstOrNull()

    @OptIn(UnstableApi::class)
    fun openHttpAudio(
        dataSpec: androidx.media3.datasource.DataSpec,
        videoId: String,
    ): Pair<HttpDataSource, Long> {
        fun tryOpen(fresh: Boolean): Pair<HttpDataSource, Long> {
            val resolved = resolveAudio(videoId, fresh = fresh)
                ?: throw IOException("No YouTube audio stream for $videoId")
            val factory = DefaultHttpDataSource.Factory()
                .apply { resolved.headers["User-Agent"]?.let { setUserAgent(it) } }
                .setDefaultRequestProperties(resolved.headers - "User-Agent")
                .setAllowCrossProtocolRedirects(true)
            val ds = factory.createDataSource()
            val targetSpec = dataSpec.buildUpon()
                .setUri(Uri.parse(resolved.url))
                .setHttpRequestHeaders(dataSpec.httpRequestHeaders + resolved.headers)
                .build()
            return try {
                val len = ds.open(targetSpec)
                ds to len
            } catch (e: IOException) {
                runCatching { ds.close() }
                throw e
            }
        }
        return try {
            tryOpen(fresh = false)
        } catch (e: HttpDataSource.InvalidResponseCodeException) {
            if (e.responseCode in setOf(401, 403, 404, 410)) {
                invalidate(videoId)
                tryOpen(fresh = true)
            } else {
                throw e
            }
        }
    }
}
