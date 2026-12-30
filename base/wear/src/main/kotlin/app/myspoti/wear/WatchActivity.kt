package app.myspoti.wear

import android.content.Context
import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.myspoti.api.sync.LocalNow
import com.google.android.horologist.audio.ui.VolumeUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Potify for Wear OS:
 * - Full-bleed Now Playing glance -> Playback controls (with cover-tinted circular progress ring
 *   on round watches and horizontal bar on square watches) -> Synced Lyrics -> Your Library -> Settings.
 * - Queue and Playlist Detail open smoothly as overlays.
 */
class WatchActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WatchSync.init(applicationContext)
        setContent { WatchTheme { WatchApp() } }
    }
}

@Composable
internal fun WatchApp() {
    val context = LocalContext.current
    val engineNow by WatchEngine.now.collectAsState()
    val localNow by WatchLocal.now.collectAsState()
    val engineError by WatchEngine.error.collectAsState()
    val localError by WatchLocal.error.collectAsState()
    val shuffle by WatchLocal.shuffle.collectAsState()
    val repeatMode by WatchLocal.repeatMode.collectAsState()
    val sleepMode by WatchSleepTimer.mode.collectAsState()
    val sleepEndsAt by WatchSleepTimer.endsAtMs.collectAsState()
    val loadingUri by WatchPlay.loadingUri.collectAsState()
    val extensions by WatchExtensions.installed.collectAsState()
    val ui = rememberCoroutineScope()
    var syncNote by remember { mutableStateOf<String?>(null) }
    val savedMap = remember { mutableStateMapOf<String, Boolean>() }
    val store = remember { WatchStore(context.applicationContext) }
    remember { WatchExtensions.init(context.applicationContext) }
    var welcomeStep by remember {
        val seen = store.get("welcome_done") == "1" || store.get("library") != null
        mutableStateOf<Int?>(if (seen) null else 0)
    }
    var welcomeConnecting by remember { mutableStateOf(false) }
    var welcomeError by remember { mutableStateOf<String?>(null) }
    var showWifiPair by remember { mutableStateOf(false) }
    var wifiInitialHost by remember { mutableStateOf(PhoneLink(context.applicationContext).lastLanHost()) }
    var wifiPairing by remember { mutableStateOf(false) }
    var wifiPairError by remember { mutableStateOf<String?>(null) }
    var openPlaylist by remember { mutableStateOf<WatchList?>(null) }
    var playlistRetry by remember { mutableStateOf(0) }
    val playlistState by produceState<Pair<List<WatchTrack>?, String?>>(null to null, openPlaylist?.uri, playlistRetry) {
        val target = openPlaylist ?: run { value = null to null; return@produceState }
        value = null to null
        val loaded = runCatching { PhoneLink(context.applicationContext).tracks(target.uri) }
        value = loaded.fold(
            { list -> list to null },
            { e -> null to (e.message ?: context.getString(R.string.wear_no_phone)) },
        )
    }

    val local = localNow
    var localPosition by remember { mutableStateOf<LocalNow?>(null) }
    LaunchedEffect(local != null) {
        while (local != null) {
            localPosition = WatchLocal.localNow()
            delay(500)
        }
        localPosition = null
    }

    val playing = local?.let {
        val p = localPosition
        WatchPlaying(
            name = it.name,
            artists = it.artists,
            playing = it.playing,
            source = it.source,
            cover = it.cover,
            positionMs = p?.positionMs ?: 0L,
            durationMs = p?.durationMs?.takeIf { d -> d > 0L } ?: it.durationMs,
            atElapsedMs = SystemClock.elapsedRealtime(),
            buffering = it.resolving || p?.buffering == true,
            uri = it.uri,
            album = it.album,
        )
    } ?: engineNow?.let {
        val at = SystemClock.elapsedRealtime() - (System.currentTimeMillis() - it.atMs)
        WatchPlaying(
            name = it.name,
            artists = it.artists,
            playing = it.playing,
            source = null,
            cover = it.imageUrl,
            positionMs = it.positionMs,
            durationMs = it.durationMs,
            atElapsedMs = at,
            buffering = it.buffering,
            uri = it.uri,
        )
    }

    var attempt by remember { mutableStateOf(0) }
    val lists by produceState<Result<List<WatchList>>?>(null, attempt) {
        value = runCatching { PhoneLink(context.applicationContext).library() }
    }
    val hasLayerNode by produceState(false, attempt, wifiInitialHost) {
        value = PhoneLink(context.applicationContext).hasConnectedNode()
    }
    val aboutStatus = when {
        lists?.isSuccess == true && wifiInitialHost.isNotBlank() -> "Potify Wear · Connected ($wifiInitialHost)"
        lists?.isSuccess == true -> "Potify Wear · Connected"
        wifiInitialHost.isNotBlank() -> "Potify Wear · Paired ($wifiInitialHost)"
        hasLayerNode -> "Potify Wear · Connected (Bluetooth)"
        else -> "Potify Wear · Not paired"
    }

    val queue = remember(local?.uri, engineNow?.uri, shuffle) {
        if (WatchLocal.active) WatchLocal.queued() else emptyList()
    }
    val curUri = playing?.uri.orEmpty()
    val isSaved = curUri.isNotBlank() && savedMap[curUri] == true

    LaunchedEffect(curUri) {
        if (!curUri.startsWith("spotify:track:") || curUri in savedMap) return@LaunchedEffect
        val checked = runCatching { PhoneLink(context.applicationContext).isSaved(curUri) }.getOrNull()
        if (checked != null) savedMap[curUri] = checked
    }

    var lyrics by remember { mutableStateOf<WatchLyrics?>(null) }
    var lyricsLoading by remember { mutableStateOf(false) }
    LaunchedEffect(curUri, playing?.name) {
        if (playing == null || curUri.isBlank()) {
            lyrics = null
            lyricsLoading = false
            return@LaunchedEffect
        }
        lyrics = null
        lyricsLoading = true
        val track = WatchTrack(
            uri = playing.uri,
            name = playing.name,
            artists = playing.artists.split(",").map { it.trim() }.filter { it.isNotBlank() },
            album = playing.album,
            durationMs = playing.durationMs,
            cover = playing.cover,
        )
        val found = withContext(Dispatchers.IO) {
            runCatching { PhoneLink(context.applicationContext).lyrics(track) }.getOrNull()
                ?: runCatching { WatchExtensions.lyrics(track) }.getOrNull()
        }
        lyrics = found
        lyricsLoading = false
    }

    // Auto-sync phone extensions once paired if none are on the watch yet.
    LaunchedEffect(wifiInitialHost, extensions.size) {
        if (wifiInitialHost.isNotBlank() && extensions.isEmpty() && syncNote == null) {
            syncNote = context.getString(R.string.wear_loading)
            syncNote = runCatching { WatchExtensions.sync(context.applicationContext) }
                .fold(
                    { n -> context.getString(R.string.wear_extensions_synced, n) },
                    { e -> context.getString(R.string.wear_failed, e.message ?: "?") },
                )
        }
    }
    val extCounts by produceState(0 to 0, extensions) {
        value = withContext(Dispatchers.IO) { WatchExtensions.audioCount() to WatchExtensions.lyricsCount() }
    }
    val defaultExtNote = if (extensions.isEmpty()) {
        stringResource(R.string.wear_extensions_count, 0)
    } else {
        stringResource(R.string.wear_extensions_detail, extensions.size, extCounts.first, extCounts.second)
    }

    WatchPager(
        playing = playing,
        error = localError ?: engineError,
        saved = isSaved,
        queue = queue,
        shuffle = shuffle,
        repeatMode = repeatMode,
        sleepMode = sleepMode,
        sleepEndsAtMs = sleepEndsAt,
        lyrics = lyrics,
        lyricsLoading = lyricsLoading,
        loadingUri = loadingUri,
        openPlaylist = openPlaylist,
        playlistTracks = playlistState.first,
        playlistError = playlistState.second,
        onOpenPlaylist = { list -> openPlaylist = list },
        onClosePlaylist = { openPlaylist = null },
        onPlayPlaylist = { list, tracks, start, shuffleOn ->
            WatchPlay.playTracks(context, tracks, start, list.uri, shuffleOnStart = shuffleOn)
        },
        onRetryPlaylist = { playlistRetry++ },
        welcomeStep = welcomeStep,
        welcomeConnecting = welcomeConnecting,
        welcomeError = welcomeError,
        onWelcomeNext = { welcomeStep = 1; welcomeError = null },
        onWelcomeConnect = {
            welcomeConnecting = true
            welcomeError = null
            ui.launch {
                val res = runCatching {
                    val link = PhoneLink(context.applicationContext)
                    link.refreshSession()
                    link.library()
                }
                welcomeConnecting = false
                res.onSuccess {
                    store.put("welcome_done", "1")
                    attempt++
                    welcomeStep = null
                }.onFailure {
                    welcomeError = context.getString(R.string.wear_no_phone)
                }
            }
        },
        onWelcomeSkip = {
            store.put("welcome_done", "1")
            welcomeStep = null
        },
        showWifiPair = showWifiPair,
        wifiInitialHost = wifiInitialHost,
        wifiPairing = wifiPairing,
        wifiPairError = wifiPairError,
        onOpenWifiPair = {
            wifiPairError = null
            wifiInitialHost = PhoneLink(context.applicationContext).lastLanHost()
            showWifiPair = true
        },
        onCloseWifiPair = { showWifiPair = false },
        onSubmitWifiPair = { host, code ->
            wifiPairing = true
            wifiPairError = null
            ui.launch {
                val res = runCatching {
                    val link = PhoneLink(context.applicationContext)
                    link.pairOverWifi(host, code)
                    link.library()
                }
                wifiPairing = false
                res.onSuccess {
                    store.put("welcome_done", "1")
                    wifiInitialHost = PhoneLink(context.applicationContext).lastLanHost()
                    runCatching { WatchExtensions.sync(context.applicationContext) }
                    attempt++
                    showWifiPair = false
                    welcomeStep = null
                }.onFailure { e ->
                    wifiPairError = e.message ?: context.getString(R.string.wear_no_phone)
                }
            }
        },
        onToggleSave = {
            if (curUri.startsWith("spotify:track:")) {
                val target = !isSaved
                savedMap[curUri] = target
                ui.launch {
                    runCatching { PhoneLink(context.applicationContext).setSaved(curUri, target) }
                        .onFailure { savedMap[curUri] = !target }
                }
            }
        },
        onToggleShuffle = { WatchLocal.toggleShuffle() },
        onCycleRepeat = { WatchLocal.cycleRepeat() },
        onCycleSleep = { WatchSleepTimer.cycle() },
        onSkipQueueItem = { uri -> if (WatchLocal.active) WatchLocal.skipTo(uri) },
        onSeek = { ms -> if (WatchLocal.active) WatchLocal.seekTo(ms) else WatchEngine.seekTo(context, ms) },
        onPrevious = { if (WatchLocal.active) WatchLocal.previous() else WatchEngine.previous(context) },
        onToggle = { if (WatchLocal.active) WatchLocal.toggle() else WatchEngine.toggle(context) },
        onNext = { if (WatchLocal.active) WatchLocal.next() else WatchEngine.next(context) },
        volume = rememberWatchVolume(),
        lists = lists,
        onPlay = { WatchPlay.play(context, it.uri) },
        onRetry = { attempt++ },
        extensionsNote = syncNote ?: defaultExtNote,
        aboutSummary = aboutStatus,
        onSyncExtensions = {
            syncNote = context.getString(R.string.wear_loading)
            ui.launch {
                syncNote = runCatching { WatchExtensions.sync(context.applicationContext) }
                    .fold(
                        { n ->
                            WatchLocal.clearError()
                            WatchEngine.clearError()
                            context.getString(R.string.wear_extensions_synced, n)
                        },
                        { e -> context.getString(R.string.wear_failed, e.message ?: "?") },
                    )
            }
        },
    )
}

@Composable
private fun rememberWatchVolume(): WatchVolumeUi {
    val context = LocalContext.current
    return remember(context) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        fun read() = VolumeUiState(
            audio.getStreamVolume(AudioManager.STREAM_MUSIC),
            audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
        )
        var level by mutableStateOf(read())
        val shown = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        WatchVolumeUi(
            state = { level },
            shown = shown,
            set = { v ->
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
                level = read()
                shown.tryEmit(Unit)
            },
            open = {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
                level = read()
            },
        )
    }
}

object WatchPlay {
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
    private var playSeq = 0L

    private val _loadingUri = MutableStateFlow<String?>(null)
    val loadingUri: StateFlow<String?> = _loadingUri

    fun playTracks(
        context: Context,
        tracks: List<WatchTrack>,
        start: Int,
        uri: String,
        shuffleOnStart: Boolean? = null,
    ) {
        if (tracks.isEmpty()) { play(context, uri); return }
        val app = context.applicationContext
        val seq = ++playSeq
        WatchExtensions.init(app)
        WatchLocal.clearError()
        WatchEngine.clearError()
        if (WatchExtensions.installed.value.isNotEmpty()) {
            WatchEngine.pause()
            _loadingUri.value = null
            WatchLocal.playList(app, tracks, start, uri = uri, shuffleOnStart = shuffleOnStart) {
                if (seq == playSeq) {
                    WatchLocal.stop()
                    WatchEngine.play(app, uri)
                }
            }
            return
        }
        _loadingUri.value = uri
        WatchLocal.stop()
        WatchEngine.play(app, uri)
        _loadingUri.value = null
    }

    fun play(context: Context, uri: String) {
        val app = context.applicationContext
        val seq = ++playSeq
        _loadingUri.value = uri
        WatchLocal.clearError()
        WatchEngine.clearError()
        scope.launch {
            try {
                WatchExtensions.init(app)
                val fromExt = withContext(Dispatchers.IO) {
                    val tracks = runCatching { PhoneLink(app).tracks(uri) }.getOrNull().orEmpty()
                    tracks.indices.take(10).firstNotNullOfOrNull { i ->
                        WatchLocal.resolveAudio(tracks[i])?.let { Triple(tracks, i, it) }
                    }
                }
                if (seq != playSeq) return@launch
                if (fromExt != null) {
                    WatchEngine.pause()
                    WatchLocal.play(app, fromExt.first, fromExt.second, fromExt.third, uri = uri)
                } else {
                    WatchLocal.stop()
                    WatchEngine.play(app, uri)
                }
            } finally {
                if (seq == playSeq) _loadingUri.value = null
            }
        }
    }
}
