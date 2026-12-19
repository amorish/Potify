package com.music.spotui.radio

import android.content.Context
import android.content.Intent
import com.music.spotui.data.local.LocalTrack
import com.music.spotui.di.Graph
import com.music.spotui.di.LocalPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Starts a Live Radio station (Radio Browser, custom stream, or 24/7 YouTube Live broadcast) by
 * handing it to [LocalPlayer] as a one-item "queue" (no duration, no next/previous, no crossfade).
 */
object RadioPlayer {
    private var started: RadioStation? = null

    /** Counts the stations started: a shuffle or async YT live resolve that finishes late is ignored. */
    private var playRequest = 0

    /** Single-retry guard for expired YouTube Live manifest URLs (cleared on each manual play/retry). */
    @Volatile private var ytLiveReResolved = false

    /** A random station is being looked for (the shuffle buttons show it, and are not pressed twice). */
    val shuffling = androidx.compose.runtime.mutableStateOf(false)

    enum class Shuffled { STARTED, NOTHING_FOUND, DIRECTORY_UNREACHABLE, SUPERSEDED }

    enum class StreamStatus { IDLE, CONNECTING, BUFFERING, RECONNECTING, ENDED, ERROR }

    /** Live stream connection status for explicit UI badges and Retry controls. */
    val streamStatus = androidx.compose.runtime.mutableStateOf(StreamStatus.IDLE)

    /** Optional user-facing message explaining the current [StreamStatus.ENDED] or [StreamStatus.ERROR] state. */
    val streamErrorMessage = androidx.compose.runtime.mutableStateOf("")

    /**
     * Audio-only default (`false` = Art mode) for YouTube 24/7 Live Stations.
     * Forced to `false` while `AndroidAutoPrefs.carConnected` is `true` or when leaving a station.
     */
    val videoModeEnabled = androidx.compose.runtime.mutableStateOf(false)

    /** True if the active station has already attempted one automatic manifest re-resolution. */
    fun hasRetriedManifest(): Boolean = ytLiveReResolved

    fun retryCurrent() {
        val station = started ?: return
        play(station)
    }

    /**
     * Re-resolves the active YouTube Live broadcast manifest once automatically after expiry.
     * Returns `false` if no YouTube Live station is active or if the single automatic retry was already used.
     */
    fun reResolveCurrent(): Boolean {
        val station = current()?.takeIf { it.isYouTubeLive } ?: return false
        if (!YouTubeLiveStations.shouldAutoReResolve(ytLiveReResolved, YouTubeLiveStations.ErrorKind.EXPIRED_MANIFEST)) {
            return false
        }
        ytLiveReResolved = true
        val req = ++playRequest
        streamStatus.value = StreamStatus.RECONNECTING
        streamErrorMessage.value = ""
        YouTubeLiveStations.invalidateManifest(station.youtubeVideoId)
        startYouTubeLive(station, req)
        return true
    }

    /** Reports a terminal YouTube Live error/ended state to the UI without infinite retries. */
    fun markYouTubeLiveFailure(kind: YouTubeLiveStations.ErrorKind, message: String = "") {
        streamStatus.value = if (kind == YouTubeLiveStations.ErrorKind.STREAM_ENDED) {
            StreamStatus.ENDED
        } else {
            StreamStatus.ERROR
        }
        streamErrorMessage.value = message.ifBlank {
            runCatching { Graph.app.getString(YouTubeLiveStations.userMessageRes(kind)) }.getOrDefault("")
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The station [LocalPlayer] is on (playing or paused) — null once anything else plays, or nothing does. */
    fun current(): RadioStation? {
        val station = started ?: return null
        return station.takeIf { LocalPlayer.current()?.let { it.isRadio && it.id == stableId(station) } == true }
    }

    /** Returns the station currently being started or played (including during initial YT Live resolve). */
    fun startedStation(): RadioStation? = started

    /**
     * Whether a Live Radio station is what plays, for a composable: reads the shown song's id, so the
     * caller recomposes when the song (and with it the playback source) changes.
     */
    fun isActive(): Boolean {
        Graph.currentSongState.songId.value
        return current() != null
    }

    /**
     * The Spotify-liked state [spotifyLiked] a screen holds, or - while a station plays - whether that
     * station is a Live Radio favorite. Reads the favorites map, so a screen using it recomposes on a change.
     */
    fun likedOr(spotifyLiked: Boolean): Boolean =
        current()?.let { RadioFavoritesStore.favorites.containsKey(it.stationUuid) } ?: spotifyLiked

    /** Sets whether the station playing is a favorite; false (nothing done) when no station plays, so the caller keeps its own like. */
    fun setCurrentFavorite(on: Boolean): Boolean {
        val station = current() ?: return false
        if (on) RadioFavoritesStore.add(station) else RadioFavoritesStore.remove(station.stationUuid)
        return true
    }

    /** Starts [station]: LocalPlayer.play pauses Spotify / whatever else was playing on its own. */
    fun play(station: RadioStation) {
        videoModeEnabled.value = false
        streamErrorMessage.value = ""
        if (station.isYouTubeLive || station.source == RadioSource.YOUTUBE) {
            val vid = station.youtubeVideoId.ifBlank { YouTubeLiveStations.videoIdFromStreamUri(station.streamUrl).orEmpty() }
            if (vid.isBlank()) {
                markYouTubeLiveFailure(YouTubeLiveStations.ErrorKind.OTHER)
                return
            }
            val canonical = station.copy(
                stationUuid = YouTubeLiveStations.stationUuidFor(vid),
                streamUrl = YouTubeLiveStations.canonicalUri(vid),
                homepage = YouTubeLiveStations.canonicalWatchUrl(vid),
                favicon = YouTubeLiveStations.thumbnailUrlFor(vid, station.favicon),
                source = RadioSource.YOUTUBE,
                youtubeVideoId = vid,
            )
            started = canonical
            ytLiveReResolved = false
            val req = ++playRequest
            streamStatus.value = StreamStatus.CONNECTING
            startYouTubeLive(canonical, req)
            return
        }
        // A favorite saved before a stream was checked, say: never handed to a player that would fail on it.
        if (!RadioBrowserApi.playable(station.streamUrl)) {
            streamStatus.value = StreamStatus.ERROR
            return
        }
        started = station
        ytLiveReResolved = false
        playRequest++
        streamStatus.value = StreamStatus.CONNECTING
        RadioStreamInfo.begin(station.streamUrl)
        LocalPlayer.play(
            listOf(track(station)), 0,
            context = Graph.app.getString(app.myspoti.engine.R.string.live_radio_title), contextUri = "",
        )
        scope.launch { RadioBrowserApi.reportClick(station.stationUuid) }
    }

    private fun startYouTubeLive(station: RadioStation, requestId: Int) {
        scope.launch {
            val check = YouTubeLiveStations.resolveLive(
                videoId = station.youtubeVideoId,
                fresh = true,
                existing = station,
            )
            withContext(Dispatchers.Main) {
                if (playRequest != requestId) return@withContext
                when (check) {
                    is YouTubeLiveStations.LiveCheckResult.Live -> {
                        started = check.station
                        RadioStreamInfo.begin(check.resolved.url)
                        LocalPlayer.play(
                            listOf(track(check.station, resolvedManifest = check.resolved)),
                            0,
                            context = Graph.app.getString(app.myspoti.engine.R.string.live_radio_title),
                            contextUri = "",
                        )
                    }
                    is YouTubeLiveStations.LiveCheckResult.NotLiveVod -> {
                        markYouTubeLiveFailure(YouTubeLiveStations.ErrorKind.VOD_NOT_LIVE)
                    }
                    is YouTubeLiveStations.LiveCheckResult.Failed -> {
                        markYouTubeLiveFailure(check.kind)
                    }
                }
            }
        }
    }

    /**
     * Plays a random working station of the whole directory (see [RadioBrowserApi.randomReachable]).
     */
    suspend fun shuffle(): Shuffled {
        return shuffle({ RadioBrowserApi.randomReachable() }, ::play)
    }

    internal suspend fun shuffle(find: suspend () -> RadioStation?, start: (RadioStation) -> Unit): Shuffled {
        if (shuffling.value) return Shuffled.SUPERSEDED
        shuffling.value = true
        val request = ++playRequest
        try {
            val station = try { find() } catch (e: java.io.IOException) { return Shuffled.DIRECTORY_UNREACHABLE }
                ?: return Shuffled.NOTHING_FOUND
            if (playRequest != request) return Shuffled.SUPERSEDED
            start(station)
            return Shuffled.STARTED
        } finally {
            shuffling.value = false
        }
    }

    /** Leaves radio: only actually stops LocalPlayer if it is still on the station (not, say, a song since played). */
    fun stop() {
        playRequest++
        if (LocalPlayer.current()?.isRadio == true) LocalPlayer.stop()
        started = null
        ytLiveReResolved = false
        videoModeEnabled.value = false
        streamStatus.value = StreamStatus.IDLE
        streamErrorMessage.value = ""
        RadioStreamInfo.end()
    }

    /**
     * Shares the canonical URL: for YouTube Live stations `https://www.youtube.com/watch?v=<videoId>`
     * (never an ephemeral manifest URL), otherwise the station's stream address.
     */
    fun share(context: Context, stationOverride: RadioStation? = null) {
        val station = stationOverride ?: current() ?: return
        val url = if (station.isYouTubeLive) {
            station.canonicalShareUrl
        } else {
            LocalPlayer.current()?.uri?.toString()?.takeIf { it.isNotBlank() } ?: station.streamUrl
        }
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
        context.startActivity(Intent.createChooser(send, context.getString(app.myspoti.engine.R.string.action_share_label)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** The synthetic song id LocalPlayer/SongPlayer show [station] under, to match against Graph.currentSongState. */
    fun songIdFor(station: RadioStation): Int = ("local:" + stableId(station)).hashCode() and 0x7fffffff

    private fun resolveArtUri(station: RadioStation): android.net.Uri {
        RadioCoverPrefs.localImageOverride(station.stationUuid)?.let { return android.net.Uri.parse(it) }
        if (station.isYouTubeLive && station.favicon.startsWith("https://", ignoreCase = true)) {
            return android.net.Uri.parse(station.favicon.trim())
        }
        val needsGen = RadioCoverMetadataParser.shouldUseGeneratedCover(
            favicon = station.favicon,
            autoGenerateEnabled = RadioCoverPrefs.autoGenerate,
        )
        if (!needsGen && station.favicon.isNotBlank()) return android.net.Uri.parse(station.favicon.trim())
        if (RadioCoverPrefs.autoGenerate) {
            val cached = runCatching {
                RadioCoverGenerator.cachedFileIfExists(Graph.app, station, compact = false)
            }.getOrNull()
            if (cached != null) return android.net.Uri.fromFile(cached)
            scope.launch {
                runCatching { RadioCoverGenerator.getOrRenderFile(Graph.app, station, compact = false) }
            }
        }
        return android.net.Uri.parse("android.resource://${Graph.app.packageName}/drawable/live_radio_cover")
    }

    private fun track(
        station: RadioStation,
        resolvedManifest: YouTubeLiveStations.ResolvedLiveManifest? = null,
    ): LocalTrack {
        val playUri = resolvedManifest?.url ?: station.streamUrl
        val mime = resolvedManifest?.mimeType ?: androidx.media3.common.MimeTypes.APPLICATION_M3U8.takeIf { station.hls }
        val artist = if (station.isYouTubeLive) {
            station.channelName.ifBlank { station.tags.firstOrNull().orEmpty().ifBlank { "YouTube Live" } }
        } else {
            station.tags.firstOrNull()?.ifBlank { null } ?: station.country
        }
        return LocalTrack(
            id = stableId(station),
            uri = android.net.Uri.parse(playUri),
            title = station.name,
            artist = artist,
            album = Graph.app.getString(app.myspoti.engine.R.string.live_radio_title),
            durationMs = 0L,
            artUri = resolveArtUri(station),
            isRadio = true,
            mimeType = mime,
        )
    }

    /**
     * Below -2^32: out of the range MediaStore hands out (always >= 0) and of the downloads' own
     * negative ids (OfflineStore.localIdOf, -1 to -2^31), so it is never taken for either.
     */
    internal fun stableId(station: RadioStation) = -(1L shl 32) - (station.stationUuid.hashCode().toLong() and 0x7fffffffL)
}
