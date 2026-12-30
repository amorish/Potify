package app.myspoti.wear

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import app.myspoti.api.sync.LocalNow
import app.myspoti.extensions.AudioStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * A list played on the watch from its own extensions ([WatchExtensions]): each song's audio is
 * asked as it comes (the next one while the current one plays) and played by a plain player,
 * straight from the network. Supports shuffle, repeat (off / all / one), queue skip, audio focus,
 * noisy-headphone pause, race-free async transitions, and visible errors when tracks fail.
 */
object WatchLocal {
    private const val TAG = "Potify"
    private const val MAX_MISSES = 8
    private const val CACHE_TTL_MS = 4 * 60_000L
    private const val CACHE_MAX = 12
    const val REPEAT_OFF = 0
    const val REPEAT_ALL = 1
    const val REPEAT_ONE = 2

    class Now(
        val name: String,
        val artists: String,
        val playing: Boolean,
        val source: String,
        val cover: String? = null,
        val uri: String = "",
        val album: String = "",
        val durationMs: Long = 0L,
        val resolving: Boolean = false,
    )

    private class CachedAudio(val value: Pair<AudioStream, String>, val atMs: Long)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var player: ExoPlayer? = null
    private var originalTracks: List<WatchTrack> = emptyList()
    private var tracks: List<WatchTrack> = emptyList()
    private var index = 0
    private var source = ""
    private var ahead: Deferred<Pair<AudioStream, String>?>? = null
    private var aheadUri: String? = null
    private val audioCache = LinkedHashMap<String, CachedAudio>()
    private var moveJob: Job? = null
    private var requestSeq = 0L
    private var resolvingNow = false
    private lateinit var app: Context

    private val _now = MutableStateFlow<Now?>(null)
    /** The song played from an extension; null when the watch plays from the account (or nothing). */
    val now: StateFlow<Now?> = _now
    val active: Boolean get() = _now.value != null

    private val _shuffle = MutableStateFlow(false)
    val shuffle: StateFlow<Boolean> = _shuffle

    private val _repeatMode = MutableStateFlow(REPEAT_OFF)
    val repeatMode: StateFlow<Int> = _repeatMode

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    /** The list being played ([play]'s), for the account's view of the song's context. */
    private var listUri = ""

    /** Plays [list] (the list [uri]) from [start], whose audio [first] was already found, from [positionMs]. */
    fun play(
        context: Context,
        list: List<WatchTrack>,
        start: Int,
        first: Pair<AudioStream, String>,
        uri: String = "",
        positionMs: Long = 0L,
        shuffleOnStart: Boolean? = null,
    ) {
        app = context.applicationContext
        WatchSync.init(app)
        moveJob?.cancel(); moveJob = null
        requestSeq++
        _error.value = null
        originalTracks = list
        listUri = uri
        if (shuffleOnStart != null) _shuffle.value = shuffleOnStart
        if (_shuffle.value && start in list.indices) {
            val cur = list[start]
            tracks = listOf(cur) + list.filterIndexed { idx, _ -> idx != start }.shuffled()
            index = 0
        } else {
            tracks = list
            index = start.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        }
        load(first, positionMs)
    }

    /**
     * Immediately switches the active track UI on tap, pauses the old track, and resolves the
     * selected track (falling back to nearby tracks if unavailable). Calls [onNoExtension] if no
     * candidate resolves on the watch's extensions.
     */
    fun playList(
        context: Context,
        list: List<WatchTrack>,
        start: Int,
        uri: String = "",
        shuffleOnStart: Boolean? = null,
        onNoExtension: (() -> Unit)? = null,
    ) {
        if (list.isEmpty()) { onNoExtension?.invoke(); return }
        app = context.applicationContext
        WatchSync.init(app)
        moveJob?.cancel(); moveJob = null
        val seq = ++requestSeq
        _error.value = null
        originalTracks = list
        listUri = uri
        if (shuffleOnStart != null) _shuffle.value = shuffleOnStart
        val safeStart = start.coerceIn(0, list.lastIndex)
        if (_shuffle.value) {
            val cur = if (shuffleOnStart == true) list.random() else list[safeStart]
            tracks = listOf(cur) + list.filter { it.uri != cur.uri }.shuffled()
            index = 0
        } else {
            tracks = list
            index = safeStart
        }
        // Pause old audio and publish the tapped song immediately (frame 1).
        player?.pause()
        resolvingNow = true
        source = ""
        publish(playing = false, resolving = true)
        val startIdx = index
        moveJob = scope.launch {
            var misses = 0
            val tried = HashSet<Int>()
            var i: Int? = startIdx
            while (i != null && misses < MAX_MISSES && tried.add(i)) {
                val target = tracks[i]
                if (i != index) {
                    index = i
                    publish(playing = false, resolving = true)
                }
                val found = cachedOrResolve(target)
                if (seq != requestSeq) return@launch
                if (found != null) {
                    index = i
                    load(found)
                    return@launch
                }
                misses++
                i = nextIndexFrom(i, 1, wrap = true)
            }
            if (seq == requestSeq) {
                resolvingNow = false
                if (onNoExtension != null) onNoExtension()
                else stop(keepError = "no extension could play this track")
            }
        }
    }

    /** Resolves audio from cache, active prefetch, or the watch's installed extensions. */
    private suspend fun cachedOrResolve(t: WatchTrack): Pair<AudioStream, String>? {
        val now = System.currentTimeMillis()
        synchronized(audioCache) {
            val hit = audioCache[t.uri]
            if (hit != null && now - hit.atMs < CACHE_TTL_MS) return hit.value
            if (hit != null) audioCache.remove(t.uri)
        }
        val fromAhead = if (t.uri == aheadUri) ahead?.await() else null
        val found = fromAhead ?: resolveAudio(t)
        if (found != null) {
            synchronized(audioCache) {
                audioCache[t.uri] = CachedAudio(found, System.currentTimeMillis())
                while (audioCache.size > CACHE_MAX) {
                    val oldest = audioCache.entries.firstOrNull()?.key ?: break
                    audioCache.remove(oldest)
                }
            }
        }
        return found
    }

    /** Resolves audio from the watch's installed extensions. */
    suspend fun resolveAudio(t: WatchTrack, ahead: Boolean = false): Pair<AudioStream, String>? =
        WatchExtensions.audio(t, ahead = ahead)

    private fun ensurePlayer(): ExoPlayer = player ?: run {
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        ExoPlayer.Builder(app)
            .setAudioAttributes(attrs, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { p ->
                p.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == Player.STATE_ENDED) {
                            if (WatchSleepTimer.onTrackEnded()) {
                                publish(false)
                                report()
                                WatchSync.onLocal()
                                return
                            }
                            if (_repeatMode.value == REPEAT_ONE) {
                                p.seekTo(0L)
                                p.play()
                                publish(true)
                                report()
                                WatchSync.onLocal()
                            } else {
                                move(1)
                            }
                        } else {
                            WatchSync.onLocal()
                        }
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        publish()
                        report()
                        WatchSync.onLocal()
                        if (::app.isInitialized) WatchPlaybackService.follow(app, isPlaying)
                    }

                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        WatchSync.onLocal()
                    }

                    override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                        if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                            report()
                            WatchSync.onLocal()
                        }
                    }

                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        Log.w(TAG, "watch player: ${error.message}")
                        _error.value = error.message ?: "playback error"
                        move(1)
                    }
                })
                player = p
            }
    }

    private fun load(found: Pair<AudioStream, String>, positionMs: Long = 0L) {
        val (stream, name) = found
        source = stream.qualityLabel()?.let { "$name · $it" } ?: name
        resolvingNow = false
        _error.value = null
        val p = ensurePlayer()
        p.setMediaSource(sourceOf(stream), positionMs)
        p.prepare(); p.play()
        publish(playing = true, resolving = false)
        report()
        WatchSync.onLocal()
        WatchPlaybackService.follow(app, true)
        prefetchNext()
    }

    private fun prefetchNext() {
        ahead?.cancel()
        ahead = null
        aheadUri = null
        val nextIdx = nextIndexFrom(index, 1, _repeatMode.value == REPEAT_ALL) ?: return
        val nextTrack = tracks.getOrNull(nextIdx) ?: return
        val now = System.currentTimeMillis()
        synchronized(audioCache) {
            val hit = audioCache[nextTrack.uri]
            if (hit != null && now - hit.atMs < CACHE_TTL_MS) return
        }
        aheadUri = nextTrack.uri
        ahead = scope.async(Dispatchers.IO) {
            resolveAudio(nextTrack, ahead = true)?.also { found ->
                synchronized(audioCache) {
                    audioCache[nextTrack.uri] = CachedAudio(found, System.currentTimeMillis())
                    while (audioCache.size > CACHE_MAX) {
                        val oldest = audioCache.entries.firstOrNull()?.key ?: break
                        audioCache.remove(oldest)
                    }
                }
            }
        }
    }

    private fun nextIndexFrom(from: Int, by: Int, wrap: Boolean): Int? {
        if (tracks.isEmpty()) return null
        val candidate = from + by
        return when {
            candidate in tracks.indices -> candidate
            wrap -> ((candidate % tracks.size) + tracks.size) % tracks.size
            else -> null
        }
    }

    private fun sourceOf(s: AudioStream): MediaSource {
        val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(s.headers).setAllowCrossProtocolRedirects(true)
        val data = DefaultDataSource.Factory(app, http)
        return if (s.manifest != null) {
            DashMediaSource.Factory(data).createMediaSource(
                MediaItem.Builder().setUri(Uri.parse("data:application/dash+xml;base64," + s.manifest)).setMimeType(MimeTypes.APPLICATION_MPD).build(),
            )
        } else {
            ProgressiveMediaSource.Factory(data).createMediaSource(MediaItem.fromUri(s.url))
        }
    }

    /** To the song [by] places away whose audio an extension has (switches UI immediately on tap). */
    private fun move(by: Int) {
        if (tracks.isEmpty()) { stop(keepError = _error.value); return }
        val step = if (by < 0) -1 else 1
        val wrap = _repeatMode.value == REPEAT_ALL
        val firstTarget = nextIndexFrom(index, by, wrap) ?: return
        moveJob?.cancel()
        val seq = ++requestSeq
        player?.pause()
        _error.value = null
        index = firstTarget
        resolvingNow = true
        source = ""
        publish(playing = false, resolving = true)
        moveJob = scope.launch {
            var misses = 0
            val tried = HashSet<Int>()
            var i: Int? = firstTarget
            while (i != null && misses < MAX_MISSES && tried.add(i)) {
                val target = tracks[i]
                if (i != index) {
                    index = i
                    publish(playing = false, resolving = true)
                }
                val found = cachedOrResolve(target)
                if (seq != requestSeq) return@launch
                if (found != null) {
                    index = i
                    load(found)
                    return@launch
                }
                misses++
                i = nextIndexFrom(i, step, wrap)
            }
            if (seq == requestSeq) {
                resolvingNow = false
                stop(keepError = "no extension could play this track")
            }
        }
    }

    /** Jumps directly to [uri] in the active queue with immediate visual switch. */
    fun skipTo(uri: String) {
        val targetIdx = tracks.indexOfFirst { it.uri == uri }
        if (targetIdx < 0 || targetIdx == index) return
        moveJob?.cancel()
        val seq = ++requestSeq
        player?.pause()
        _error.value = null
        index = targetIdx
        resolvingNow = true
        source = ""
        publish(playing = false, resolving = true)
        moveJob = scope.launch {
            val target = tracks[targetIdx]
            val found = cachedOrResolve(target)
            if (seq != requestSeq) return@launch
            if (found != null) {
                index = targetIdx
                load(found)
            } else {
                resolvingNow = false
                _error.value = "no extension could play ${target.name}"
                publish(playing = false, resolving = false)
            }
        }
    }

    fun toggleShuffle() {
        val next = !_shuffle.value
        _shuffle.value = next
        if (tracks.isEmpty()) return
        val cur = tracks.getOrNull(index) ?: return
        tracks = if (next) {
            listOf(cur) + originalTracks.filter { it.uri != cur.uri }.shuffled()
        } else {
            originalTracks
        }
        index = tracks.indexOfFirst { it.uri == cur.uri }.coerceAtLeast(0)
        prefetchNext()
        WatchSync.onLocal()
    }

    fun cycleRepeat() {
        _repeatMode.value = (_repeatMode.value + 1) % 3
        prefetchNext()
    }

    fun clearError() { _error.value = null }

    private fun publish(playing: Boolean = player?.isPlaying == true, resolving: Boolean = resolvingNow) {
        val t = tracks.getOrNull(index) ?: return
        _now.value = Now(t.name, t.artists.joinToString(", "), playing, source, t.cover, t.uri, t.album, t.durationMs, resolving)
    }

    fun toggle() { if (resolvingNow) return; player?.let { if (it.playWhenReady) it.pause() else it.play() }; publish() }
    fun pause() { player?.pause(); publish(false) }
    fun resume() { if (resolvingNow) return; player?.play(); publish() }
    fun seekTo(ms: Long) { player?.seekTo(ms) }
    fun next() = move(1)
    fun previous() { val p = player; if (!resolvingNow && p != null && p.currentPosition > 3_000) p.seekTo(0) else move(-1) }

    fun stop(keepError: String? = null) {
        moveJob?.cancel(); moveJob = null
        requestSeq++
        resolvingNow = false
        player?.release(); player = null
        ahead?.cancel(); ahead = null; aheadUri = null
        _error.value = keepError
        if (_now.value != null) {
            _now.value = null
            if (::app.isInitialized) WatchPlaybackService.follow(app, false)
            report(stopped = true)
            WatchSync.stopped("the watch's player stopped")
        }
    }

    /** The song and its state as the listen mirror sees it ([WatchSync]); null with nothing loaded. */
    fun localNow(): LocalNow? {
        val p = player ?: return null
        val t = tracks.getOrNull(index) ?: return null
        val duration = p.duration.takeIf { it > 0 } ?: t.durationMs
        val prevIdx = nextIndexFrom(index, -1, _repeatMode.value == REPEAT_ALL)
        val nextIdx = nextIndexFrom(index, 1, _repeatMode.value == REPEAT_ALL)
        return LocalNow(
            track = WatchSync.trackOf(t), live = true,
            playing = p.playWhenReady, positionMs = p.currentPosition, durationMs = duration,
            knownLengthMs = p.duration.takeIf { it > 0 }, buffering = p.playbackState == Player.STATE_BUFFERING, audible = p.isPlaying,
            previous = prevIdx?.let { tracks.getOrNull(it) }?.let(WatchSync::trackOf),
            next = nextIdx?.let { tracks.getOrNull(it) }?.let(WatchSync::trackOf),
            contextUri = listUri,
        )
    }

    /** The songs after the current one, in active playback order. */
    fun queued(): List<WatchTrack> = if (tracks.isEmpty()) emptyList() else tracks.drop(index + 1)

    /**
     * The song and its state told to the phone, on each change only (the latest wins; a phone out of
     * reach is simply not told): the phone's listen mirror counts it on the account when it is on.
     */
    private fun report(stopped: Boolean = false) {
        if (!::app.isInitialized) return
        val relay = WatchSync.relays
        if (!relay && !relayed) return
        val stop = stopped || !relay
        relayed = !stop
        val p = player
        val t = tracks.getOrNull(index)
        val body = if (stop || p == null || t == null) "{\"stopped\":true}" else kotlinx.serialization.json.buildJsonObject {
            put("uri", kotlinx.serialization.json.JsonPrimitive(t.uri)); put("name", kotlinx.serialization.json.JsonPrimitive(t.name))
            put("artists", kotlinx.serialization.json.JsonArray(t.artists.map { kotlinx.serialization.json.JsonPrimitive(it) }))
            put("durationMs", kotlinx.serialization.json.JsonPrimitive(p.duration.takeIf { it > 0 } ?: t.durationMs))
            put("positionMs", kotlinx.serialization.json.JsonPrimitive(p.currentPosition))
            put("playing", kotlinx.serialization.json.JsonPrimitive(p.playWhenReady))
        }.toString()
        pending = body
        if (reporting) return
        reporting = true
        scope.launch(Dispatchers.IO) {
            try {
                while (true) {
                    val next = pending ?: break
                    pending = null
                    runCatching { PhoneLink(app).listen(next) }.onFailure { Log.d(TAG, "listen not told to the phone: ${it.message}") }
                }
            } finally { reporting = false }
        }
    }

    private var relayed = false
    @Volatile private var pending: String? = null
    @Volatile private var reporting = false
}

/** Local watch sleep timer: Off -> 15 min -> 30 min -> 60 min -> End of track (-1). */
object WatchSleepTimer {
    const val OFF = 0
    const val END_OF_TRACK = -1
    private val MODES = listOf(OFF, 15, 30, 60, END_OF_TRACK)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var timerJob: Job? = null

    private val _mode = MutableStateFlow(OFF)
    val mode: StateFlow<Int> = _mode

    private val _endsAtMs = MutableStateFlow<Long?>(null)
    val endsAtMs: StateFlow<Long?> = _endsAtMs

    fun cycle() {
        val next = MODES[(MODES.indexOf(_mode.value) + 1) % MODES.size]
        setMode(next)
    }

    fun setMode(mode: Int) {
        timerJob?.cancel(); timerJob = null
        _mode.value = mode
        if (mode > 0) {
            val ms = mode * 60_000L
            _endsAtMs.value = System.currentTimeMillis() + ms
            timerJob = scope.launch {
                delay(ms)
                clear()
                WatchLocal.pause()
                WatchEngine.pause()
            }
        } else {
            _endsAtMs.value = null
        }
    }

    fun clear() {
        timerJob?.cancel(); timerJob = null
        _mode.value = OFF
        _endsAtMs.value = null
    }

    /** Called when a track finishes naturally; pauses and returns true if End of track was armed. */
    fun onTrackEnded(): Boolean {
        if (_mode.value != END_OF_TRACK) return false
        clear()
        WatchLocal.pause()
        WatchEngine.pause()
        return true
    }
}
