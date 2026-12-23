/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.video

import android.content.Context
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
import com.music.spotui.data.preferences.getRecentItems
import com.music.spotui.di.Graph
import com.music.spotui.di.LocalPlayer
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.repository.AppRepository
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
    const val TRACK_STATION_CONTEXT_PREFIX = "ytstation:track:"
    const val STATION_CONTINUATION_THRESHOLD = 3
    private const val MAX_RECENT_SEEDS = 15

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
        val seedTitle: String = "",
        val seedVideoId: String = "",
        val continuationToken: String? = null,
        val isTrackRadio: Boolean = false,
        val continuationExhausted: Boolean = false,
    )

    private const val AUDIO_CACHE_TTL_MS = 2 * 3_600_000L
    private val resolvedCache = ConcurrentHashMap<String, ResolvedAudio>()
    @Volatile private var activeStation: StationSession? = null
    private val recentSeeds = ArrayList<YouTubeTrackItem>()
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

    fun videoIdFromSong(song: SongsModel, fallbackNowPlayingVideoId: String = ""): String? {
        parseUrl(song.url)?.first?.let { return it }
        if (song.url.startsWith("local:$SCHEME://")) {
            videoIdOf(Uri.parse(song.url.removePrefix("local:")))?.let { return it }
        }
        val raw = song.url.removePrefix("catalog:")
        if (raw.startsWith("ytmusic:track:")) {
            raw.removePrefix("ytmusic:track:").substringBefore('|').takeIf { it.isNotBlank() }?.let { return it }
        }
        if (song.spotifyTrackId.isBlank() && fallbackNowPlayingVideoId.isNotBlank()) {
            return fallbackNowPlayingVideoId
        }
        return null
    }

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

    fun trackStationContextUri(videoId: String): String =
        "$TRACK_STATION_CONTEXT_PREFIX$videoId"

    fun isTrackStationUri(uri: String): Boolean =
        uri.startsWith(TRACK_STATION_CONTEXT_PREFIX)

    fun currentStation(): StationSession? = activeStation

    internal fun setActiveStationForTest(session: StationSession?) {
        activeStation = session
    }

    fun clearStationIfDifferent(contextUri: String) {
        val current = activeStation ?: return
        if (current.contextUri != contextUri) activeStation = null
    }

    fun recordStationSeed(item: YouTubeTrackItem) {
        if (item.videoId.isBlank() || item.title.isBlank()) return
        synchronized(recentSeeds) {
            recentSeeds.removeAll { it.videoId == item.videoId }
            recentSeeds.add(0, item)
            if (recentSeeds.size > MAX_RECENT_SEEDS) {
                recentSeeds.subList(MAX_RECENT_SEEDS, recentSeeds.size).clear()
            }
        }
    }

    fun recentStationSeeds(context: Context, limit: Int = 10): List<YouTubeTrackItem> {
        val out = ArrayList<YouTubeTrackItem>()
        val seen = HashSet<String>()
        synchronized(recentSeeds) {
            for (item in recentSeeds) {
                if (seen.add(item.videoId)) out += item
                if (out.size >= limit) return out
            }
        }
        val recents = runCatching { getRecentItems(context) }.getOrDefault(emptyList())
        for (recent in recents) {
            if (recent.type != "song") continue
            val vid = when {
                isYouTubeUrl(recent.songUrl) -> parseUrl(recent.songUrl)?.first
                recent.songUrl.removePrefix("catalog:").startsWith("ytmusic:track:") ->
                    recent.songUrl.removePrefix("catalog:").removePrefix("ytmusic:track:").substringBefore('|')
                else -> null
            }?.takeIf { it.isNotBlank() } ?: continue
            if (!seen.add(vid)) continue
            out += YouTubeTrackItem(
                videoId = vid,
                title = recent.name,
                artist = recent.singer,
                album = recent.songAlbum,
                durationMs = recent.durationMs.toLong(),
                thumbnailUrl = recent.image.ifBlank { "https://i.ytimg.com/vi/$vid/hqdefault.jpg" },
                isVideo = recent.songUrl.startsWith(URL_VIDEO_PREFIX),
            )
            if (out.size >= limit) break
        }
        return out
    }

    internal fun deduplicateStationTracks(
        candidates: List<YouTubeTrackItem>,
        existingVideoIds: Set<String>,
        lastVideoId: String? = null,
    ): List<YouTubeTrackItem> {
        val seen = existingVideoIds.toHashSet()
        var prev = lastVideoId
        val out = ArrayList<YouTubeTrackItem>(candidates.size)
        for (track in candidates) {
            val vid = track.videoId
            if (vid.isBlank() || vid == prev || !seen.add(vid)) continue
            out += track
            prev = vid
        }
        return out
    }

    internal fun shouldFetchStationContinuation(
        remainingAfterCurrent: Int,
        continuationExhausted: Boolean,
        isStationActive: Boolean,
        threshold: Int = STATION_CONTINUATION_THRESHOLD,
    ): Boolean = isStationActive && !continuationExhausted && remainingAfterCurrent < threshold

    fun playItems(
        items: List<YouTubeTrackItem>,
        index: Int = 0,
        contextName: String,
        contextUri: String = "",
        asVideo: Boolean = false,
        stationPlaylistId: String? = null,
        artistName: String = "",
        seedTitle: String = "",
        seedVideoId: String = "",
        continuationToken: String? = null,
        isTrackRadio: Boolean = false,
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
                seedTitle = seedTitle,
                seedVideoId = seedVideoId,
                continuationToken = continuationToken,
                isTrackRadio = isTrackRadio || isTrackStationUri(effectiveContextUri),
            )
        } else {
            null
        }
        items.getOrNull(index.coerceIn(0, items.lastIndex))?.let(::recordStationSeed)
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

    /** Starts a continuous YouTube Radio station seeded from [song]. Never clears the current song on failure. */
    fun startTrackStation(
        song: SongsModel,
        fallbackNowPlayingVideoId: String = "",
        onFailure: (() -> Unit)? = null,
    ) {
        val videoId = videoIdFromSong(song, fallbackNowPlayingVideoId)
        if (videoId.isNullOrBlank()) {
            main.post {
                onFailure?.invoke() ?: Toast.makeText(
                    Graph.app,
                    Graph.app.getString(app.myspoti.engine.R.string.youtube_track_station_unavailable),
                    Toast.LENGTH_SHORT,
                ).show()
            }
            return
        }
        startTrackStation(
            videoId = videoId,
            title = song.title,
            artist = song.singer,
            thumbnailUrl = song.coverUri,
            durationMs = song.durationMs.toLong(),
            onFailure = onFailure,
        )
    }

    /** Starts a continuous YouTube Radio station seeded from [videoId] via InnerTube `/next` (`RDAMVM<videoId>`). */
    fun startTrackStation(
        videoId: String,
        title: String,
        artist: String = "",
        thumbnailUrl: String = "",
        durationMs: Long = 0L,
        onFailure: (() -> Unit)? = null,
    ) {
        if (videoId.isBlank()) {
            main.post {
                onFailure?.invoke() ?: Toast.makeText(
                    Graph.app,
                    Graph.app.getString(app.myspoti.engine.R.string.youtube_track_station_unavailable),
                    Toast.LENGTH_SHORT,
                ).show()
            }
            return
        }
        if (DataSaver.active) {
            main.post {
                Toast.makeText(Graph.app, app.myspoti.engine.R.string.data_saver_blocked, Toast.LENGTH_SHORT).show()
            }
            return
        }
        val cleanTitle = title.trim().ifBlank { videoId }
        val seedItem = YouTubeTrackItem(
            videoId = videoId,
            title = cleanTitle,
            artist = artist,
            durationMs = durationMs,
            thumbnailUrl = thumbnailUrl.ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" },
            isVideo = false,
        )
        recordStationSeed(seedItem)
        val playlistId = "RDAMVM$videoId"
        val contextUri = trackStationContextUri(videoId)
        val radioTitle = Graph.app.getString(app.myspoti.engine.R.string.song_radio_name, cleanTitle)

        scope.launch {
            val page = AppRepository().fetchYouTubeStation(
                videoId = videoId,
                playlistId = playlistId,
            ).getOrNull()
            val fetched = page?.items.orEmpty()
            val dedupedMix = deduplicateStationTracks(
                candidates = fetched,
                existingVideoIds = setOf(videoId),
                lastVideoId = videoId,
            )
            if (fetched.isEmpty() || dedupedMix.isEmpty()) {
                withContext(Dispatchers.Main) {
                    onFailure?.invoke() ?: Toast.makeText(
                        Graph.app,
                        Graph.app.getString(app.myspoti.engine.R.string.youtube_track_station_unavailable),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                return@launch
            }
            val resolvedSeed = fetched.firstOrNull { it.videoId == videoId }?.let { panelSeed ->
                seedItem.copy(
                    title = panelSeed.title.ifBlank { seedItem.title },
                    artist = panelSeed.artist.ifBlank { seedItem.artist },
                    album = panelSeed.album.ifBlank { seedItem.album },
                    durationMs = panelSeed.durationMs.takeIf { it > 0L } ?: seedItem.durationMs,
                    thumbnailUrl = panelSeed.thumbnailUrl.ifBlank { seedItem.thumbnailUrl },
                    isVideo = false,
                )
            } ?: seedItem
            val effectivePlaylistId = page?.playlistId?.takeIf { it.isNotBlank() } ?: playlistId
            val upcomingLocal = dedupedMix.map { toLocalTrack(it, asVideo = false) }
            val session = StationSession(
                contextUri = contextUri,
                playlistId = effectivePlaylistId,
                artistName = resolvedSeed.artist,
                seedTitle = resolvedSeed.title,
                seedVideoId = videoId,
                continuationToken = page?.continuationToken,
                isTrackRadio = true,
            )
            withContext(Dispatchers.Main) {
                val curUri = LocalPlayer.current()?.uri
                val currentlyPlayingThisTrack = LocalPlayer.active.value &&
                    videoIdOf(curUri) == videoId &&
                    !isVideoItem(curUri)
                if (currentlyPlayingThisTrack) {
                    activeStation = session
                    if (LocalPlayer.attachYouTubeStation(radioTitle, contextUri, upcomingLocal)) {
                        return@withContext
                    }
                }
                playItems(
                    items = listOf(resolvedSeed) + dedupedMix,
                    index = 0,
                    contextName = radioTitle,
                    contextUri = contextUri,
                    asVideo = false,
                    stationPlaylistId = effectivePlaylistId,
                    artistName = resolvedSeed.artist,
                    seedTitle = resolvedSeed.title,
                    seedVideoId = videoId,
                    continuationToken = page?.continuationToken,
                    isTrackRadio = true,
                )
            }
        }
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
            val tracks = deduplicateStationTracks(
                candidates = bundle?.stationTracks?.ifEmpty { bundle.videos }.orEmpty(),
                existingVideoIds = emptySet(),
            )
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
            val resolvedArtist = bundle?.name?.ifBlank { artistName } ?: artistName
            val title = Graph.app.getString(
                app.myspoti.engine.R.string.youtube_artist_station_title,
                resolvedArtist,
            )
            playItems(
                items = tracks,
                index = 0,
                contextName = title,
                contextUri = stationContextUri(bundle?.browseId.orEmpty(), bundle?.radioPlaylistId),
                asVideo = false,
                stationPlaylistId = bundle?.radioPlaylistId,
                artistName = resolvedArtist,
                continuationToken = bundle?.radioContinuationToken,
                isTrackRadio = false,
            )
        }
    }

    /** Loads more station tracks when an active YouTube station queue nears its end (< 3 remaining). */
    suspend fun continuationTracks(current: LocalTrack, existing: List<LocalTrack>): List<LocalTrack> {
        val currentVideoId = videoIdOf(current.uri) ?: return emptyList()
        val station = activeStation?.takeIf { it.contextUri == LocalPlayer.contextUri } ?: return emptyList()
        if (station.continuationExhausted) return emptyList()

        val seen = existing.mapNotNull { videoIdOf(it.uri) }.toSet()
        val lastVideoId = existing.lastOrNull()?.let { videoIdOf(it.uri) } ?: currentVideoId
        val seedVideoId = existing.lastOrNull()?.let { videoIdOf(it.uri) } ?: currentVideoId
        val repo = AppRepository()

        var pageResult = if (!station.continuationToken.isNullOrBlank()) {
            repo.fetchYouTubeStation(
                playlistId = station.playlistId,
                continuation = station.continuationToken,
                excludeVideoIds = seen,
            )
        } else {
            repo.fetchYouTubeStation(
                videoId = seedVideoId,
                playlistId = station.playlistId ?: "RDAMVM$seedVideoId",
                excludeVideoIds = seen,
            )
        }

        var page = pageResult.getOrNull()
        var deduped = deduplicateStationTracks(page?.items.orEmpty(), seen, lastVideoId)

        // Expired/stale continuation token or empty station playlist: recover gracefully once via RDAMVM.
        if (deduped.isEmpty()) {
            val fallbackPlaylist = "RDAMVM$seedVideoId"
            if (!station.continuationToken.isNullOrBlank() || station.playlistId != fallbackPlaylist) {
                pageResult = repo.fetchYouTubeStation(
                    videoId = seedVideoId,
                    playlistId = fallbackPlaylist,
                    excludeVideoIds = seen,
                )
                page = pageResult.getOrNull()
                deduped = deduplicateStationTracks(page?.items.orEmpty(), seen, lastVideoId)
            }
        }

        val currentSession = activeStation
        if (currentSession != null && currentSession.contextUri == station.contextUri) {
            val exhausted = pageResult.isSuccess && deduped.isEmpty() && page?.continuationToken.isNullOrBlank()
            activeStation = currentSession.copy(
                continuationToken = if (pageResult.isSuccess) page?.continuationToken else null,
                playlistId = page?.playlistId?.takeIf { it.isNotBlank() } ?: currentSession.playlistId,
                continuationExhausted = exhausted,
            )
        }

        return deduped.map { toLocalTrack(it, asVideo = false) }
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
            // Check if YouTubeLiveStations has a cached manifest for live broadcasts
            val liveCached = runCatching { com.music.spotui.radio.YouTubeLiveStations.cachedManifest(videoId) }.getOrNull()
            if (liveCached != null && liveCached.url.isNotBlank()) {
                return ResolvedAudio(
                    videoId = videoId,
                    url = liveCached.url,
                    headers = liveCached.headers,
                    mimeType = liveCached.mimeType ?: "application/x-mpegURL",
                ).also { resolvedCache[videoId] = it }
            }
            return null
        }
        val stream = pickAudioStream(info.audioStreams)
        if (stream != null) {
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

        // Fallback for YouTube Live 24/7 streams (audioStreams is empty, live manifest in hlsUrl/dashMpdUrl)
        val hlsUrl = info.hlsUrl.orEmpty().trim()
        val dashUrl = info.dashMpdUrl.orEmpty().trim()
        val liveUrl = when {
            hlsUrl.startsWith("http", ignoreCase = true) -> hlsUrl
            dashUrl.startsWith("http", ignoreCase = true) -> dashUrl
            else -> ""
        }
        if (liveUrl.isNotBlank()) {
            val mime = if (hlsUrl.isNotBlank()) "application/x-mpegURL" else "application/dash+xml"
            val headers = MusicVideoController.streamHeaders(liveUrl)
            return ResolvedAudio(
                videoId = videoId,
                url = liveUrl,
                headers = headers,
                mimeType = mime,
            ).also { resolvedCache[videoId] = it }
        }

        val liveCheck = runCatching { com.music.spotui.radio.YouTubeLiveStations.cachedManifest(videoId) }.getOrNull()
        if (liveCheck != null && liveCheck.url.isNotBlank()) {
            return ResolvedAudio(
                videoId = videoId,
                url = liveCheck.url,
                headers = liveCheck.headers,
                mimeType = liveCheck.mimeType ?: "application/x-mpegURL",
            ).also { resolvedCache[videoId] = it }
        }
        return null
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
