package app.myspoti.host.android

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.util.LruCache
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaStyleNotificationHelper
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

/** Active media category driving Android Auto custom button slots and command capabilities. */
enum class AutoMediaType { MUSIC, PODCAST, AUDIOBOOK, LIVE_RADIO }

/** What the notification, lock screen, Bluetooth and Android Auto show. */
data class NowPlayingInfo(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val coverUrl: String?,
    val durationMs: Long,
    val positionMs: Long,
    val playing: Boolean,
    val buffering: Boolean = false,
    val liked: Boolean = false,
    val shuffle: Boolean = false,
    val episode: Boolean = false,
    val streamed: Boolean = true,
    val speed: Float = 1f,
    val speech: Boolean = false,
    val mediaType: AutoMediaType = when {
        episode -> AutoMediaType.PODCAST
        speech -> AutoMediaType.AUDIOBOOK
        else -> AutoMediaType.MUSIC
    },
    val repeatMode: Int = 0,
    val isFavoriteStation: Boolean = false,
) {
    /**
     * Audio goes on, or is about to: a song plays or loads, or an ad break runs. An ad is shown
     * "paused" ([playing] false, for the screens) but the page plays it (muted) and the app is busy
     * getting past it: the service keeps the foreground and its locks then.
     */
    val makesSound: Boolean get() = playing || buffering || id == AD_ID

    /** Everything but the position: a moving position alone is not a new state. */
    fun sameAs(other: NowPlayingInfo) = sameMetadata(other) && playing == other.playing && buffering == other.buffering &&
        liked == other.liked && shuffle == other.shuffle && episode == other.episode && streamed == other.streamed &&
        speech == other.speech && mediaType == other.mediaType && repeatMode == other.repeatMode &&
        isFavoriteStation == other.isFavoriteStation && kotlin.math.abs(speed - other.speed) < 0.01f

    /** The session's metadata is the same (what it carries with its artwork, sent again only when it changes). */
    fun sameMetadata(other: NowPlayingInfo) = id == other.id && title == other.title && artist == other.artist &&
        album == other.album && coverUrl == other.coverUrl && durationMs == other.durationMs &&
        mediaType == other.mediaType

    /** The notification shows the same (its text, its cover, its play / pause and skip buttons): not posted again. */
    fun sameNotification(other: NowPlayingInfo) = title == other.title && artist == other.artist && album == other.album &&
        coverUrl == other.coverUrl && playing == other.playing && episode == other.episode &&
        mediaType == other.mediaType

    fun positionJumpedFrom(before: NowPlayingInfo, elapsedMs: Long, toleranceMs: Long = POSITION_JUMP_MS): Boolean {
        val running = before.playing && !before.buffering
        val expected = before.positionMs + if (running) (elapsedMs * before.speed).toLong() else 0L
        return kotlin.math.abs(positionMs - expected) > toleranceMs
    }

    companion object {
        const val AD_ID = "spotify:ad"
        const val POSITION_JUMP_MS = 2_000L
    }
}

/** A row of the queue the car shows. [iconUri] is a content:// URI (never raw https://). */
data class QueueEntry(val id: Long, val title: String, val artist: String, val iconUri: String?)

/** Commands from the system (notification, headset, car, lock screen) into the app player. */
interface PlaybackControls {
    fun play()
    fun pause()
    fun next()
    fun previous()
    fun seekTo(ms: Long)
    fun setLiked(liked: Boolean)
    fun playFromMediaId(mediaId: String)
    fun playFromSearch(query: String)
    fun setRemoteVolume(volume: Int) {}
    fun setShuffle(on: Boolean) {}
    fun setRepeatMode(mode: Int) {}
    fun toggleFavorite() { setLiked(!(PlaybackService.currentInfo()?.liked ?: false)) }
    fun setSpeed(speed: Float) {}
    fun cycleSpokenSpeed(isAudiobook: Boolean) {
        val next = PlaybackSpeedCycle.next(PlaybackService.currentInfo()?.speed ?: 1f)
        setSpeed(next)
    }
    fun bookmark() {}
    fun nextOrRetryRadio() { next() }
    fun onAutoConnectionChanged(connected: Boolean) {}
    val isEpisode: Boolean get() = false
    fun skipBy(deltaMs: Long) {}
    fun skipToQueueItem(id: Long) {}
    fun ignoreSystemPause(): Boolean = false
}

/** Android Auto / Media3 browse & search content provider implemented by the app. */
interface MediaLibrary {
    suspend fun children(context: Context, parentId: String): List<MediaItem>
    suspend fun item(context: Context, mediaId: String): MediaItem? = null
    suspend fun search(query: String): List<MediaItem>
}

/**
 * Unified Media3 [MediaLibraryService] hosting Audioaura's single exported media session,
 * notification, Android Auto browse tree, dynamic context-aware transport buttons, and
 * legacy `MediaBrowserService` compatibility intent-filter.
 */
@UnstableApi
class PlaybackService : MediaLibraryService() {
    private lateinit var player: AudioauraSessionPlayer
    private lateinit var mediaSession: MediaLibrarySession
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var foreground = false
    private var lastCoverUrl: String? = null
    private var cover: Bitmap? = null
    private var coverBytes: ByteArray? = null
    private var coverJob: Job? = null
    private var lastLayoutKey = ""
    private val autoControllers = ConcurrentHashMap.newKeySet<String>()
    private val searchCache = object : LruCache<String, List<MediaItem>>(12) {}

    private val covers = object : LruCache<String, Bitmap>(COVER_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        createChannel()
        player = AudioauraSessionPlayer(Looper.getMainLooper())
        mediaSession = MediaLibrarySession.Builder(this, player, libraryCallback)
            .setId("Audioaura")
            .apply { launchIntent()?.let(::setSessionActivity) }
            .build()
        published = current
        publishedAt = SystemClock.elapsedRealtime()
        current?.let { apply(it) } ?: applyLayoutFor(null)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession = mediaSession

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val info = current
        startForegroundSafely(build(info), always = true)
        if (info != null) show(info)
        if (info?.playing != true && isStop(intent)) {
            handler.removeCallbacks(leaveForeground)
            inPauseGrace = false
            releaseLocks()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            foreground = false
        }
        return START_NOT_STICKY
    }

    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        val info = current
        if (info != null) {
            show(info)
            if (startInForegroundRequired && !foreground) startForegroundSafely(build(info), always = true)
        } else if (startInForegroundRequired) {
            startForegroundSafely(build(null), always = true)
        }
    }

    private fun isStop(intent: Intent?): Boolean =
        intent?.action == Intent.ACTION_MEDIA_BUTTON &&
            androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, android.view.KeyEvent::class.java)
                ?.keyCode == android.view.KeyEvent.KEYCODE_MEDIA_STOP

    override fun onDestroy() {
        instance = null
        releaseLocks()
        autoControllers.clear()
        controls?.onAutoConnectionChanged(false)
        mediaSession.release()
        scope.cancel()
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (playingRemote || keepsPlayingOnClose(this)) {
            if (current?.makesSound != true) stopSelf()
            return
        }
        val sounding = current?.makesSound == true
        if (current != null) controls?.pause()
        if (!sounding) { stopSelf(); return }
        handler.postDelayed({
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            foreground = false
            stopSelf()
        }, CLOSE_STOP_MS)
    }

    private var playingRemote = false
    private var remoteVolume = 50

    private fun ensureStarted() {
        if (foreground) return
        runCatching {
            ContextCompat.startForegroundService(this, Intent(this, PlaybackService::class.java))
        }.onFailure { AppLog.d("service not started from a car command: ${it.javaClass.simpleName} ${it.message?.take(80)}") }
    }

    private inline fun command(name: String, wake: Boolean = true, run: PlaybackControls.() -> Unit) {
        val c = controls ?: run { android.util.Log.w("Audioaura", "media session: $name dropped, no controls"); return }
        AppLog.d("media session: $name")
        if (wake) ensureStarted()
        c.run()
    }

    private inline fun systemPause(name: String, run: PlaybackControls.() -> Unit) {
        if (controls?.ignoreSystemPause() == true) {
            AppLog.d("media session: $name ignored, mirrored page took the focus")
            return
        }
        command(name, wake = false, run)
    }

    private fun headsetSkipOrMove(forward: Boolean) {
        val episode = current?.let { it.mediaType == AutoMediaType.PODCAST || it.mediaType == AutoMediaType.AUDIOBOOK } == true ||
            controls?.isEpisode == true
        val cmd = if (forward) HeadsetButtons.Command.NEXT else HeadsetButtons.Command.PREVIOUS
        when (val action = HeadsetButtons.map(episode, skipsOnEpisodes(this), cmd)) {
            HeadsetButtons.Action.NEXT -> command("next") { next() }
            HeadsetButtons.Action.PREVIOUS -> command("previous") { previous() }
            HeadsetButtons.Action.SEEK_FORWARD -> command("skip +15s") { skipBy(HeadsetButtons.SKIP_MS) }
            HeadsetButtons.Action.SEEK_BACK -> command("skip -15s") { skipBy(-HeadsetButtons.SKIP_MS) }
            HeadsetButtons.Action.NONE -> Unit
        }
    }

    private val libraryCallback = object : MediaLibrarySession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val allowed = callerMayBrowse(controller)
            if (isAutoController(controller.packageName)) {
                autoControllers.add(controller.packageName)
                controls?.onAutoConnectionChanged(true)
            }
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon().apply {
                add(CMD_SHUFFLE)
                add(CMD_LIKE)
                add(CMD_REPEAT)
                add(CMD_BACK_15)
                add(CMD_FORWARD_15)
                add(CMD_FORWARD_30)
                add(CMD_SPEED)
                add(CMD_BOOKMARK)
                add(CMD_RADIO_RETRY)
            }.build()
            val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS
            return if (allowed) {
                MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .setAvailablePlayerCommands(playerCommands)
                    .build()
            } else {
                MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailablePlayerCommands(playerCommands)
                    .build()
            }
        }

        override fun onDisconnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
            if (autoControllers.remove(controller.packageName)) {
                controls?.onAutoConnectionChanged(autoControllers.isNotEmpty())
            }
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val pkg = browser.packageName
            if (!callerUidMatchesPackage(browser)) {
                return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED))
            }
            if (!mayBrowse(pkg)) {
                android.util.Log.w("Audioaura", "media browser: empty root for $pkg")
                return Futures.immediateFuture(LibraryResult.ofItem(folderItem(EMPTY_ROOT_ID, "Audioaura"), rootParams()))
            }
            if (params?.isRecent == true) {
                val recentRoot = folderItem(RECENT_ROOT_ID, "Recent")
                return Futures.immediateFuture(LibraryResult.ofItem(recentRoot, LibraryParams.Builder().setRecent(true).build()))
            }
            return Futures.immediateFuture(LibraryResult.ofItem(folderItem(ROOT_ID, "Audioaura"), rootParams()))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            if (parentId == EMPTY_ROOT_ID || !callerMayBrowse(browser)) {
                return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(), params))
            }
            if (parentId == RECENT_ROOT_ID) {
                return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(recentItems()), params))
            }
            val lib = library ?: return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(), params))
            return scope.future(Dispatchers.IO) {
                val outcome = runCatching { lib.children(this@PlaybackService, parentId) }
                val items = outcome.getOrNull()
                if (items == null) {
                    android.util.Log.w("Audioaura", "browse $parentId: ${outcome.exceptionOrNull()?.message}")
                    return@future LibraryResult.ofItemList(ImmutableList.of(), params)
                }
                LibraryResult.ofItemList(ImmutableList.copyOf(slice(items, page, pageSize)), params)
            }
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            if (!callerMayBrowse(browser)) {
                return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED))
            }
            if (mediaId == RESUME_ID) {
                val item = recentItems().firstOrNull()
                    ?: return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
                return Futures.immediateFuture(LibraryResult.ofItem(item, null))
            }
            val lib = library ?: return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_NOT_SUPPORTED))
            return scope.future(Dispatchers.IO) {
                val found = runCatching { lib.item(this@PlaybackService, mediaId) }.getOrNull()
                if (found != null) LibraryResult.ofItem(found, null)
                else LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            }
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> {
            if (!callerMayBrowse(browser)) {
                return Futures.immediateFuture(LibraryResult.ofVoid(params))
            }
            val lib = library ?: return Futures.immediateFuture(LibraryResult.ofVoid(params))
            return scope.future(Dispatchers.IO) {
                val results = runCatching { lib.search(query) }
                    .onFailure { android.util.Log.w("Audioaura", "search: ${it.message}") }
                    .getOrDefault(emptyList())
                searchCache.put(query, results)
                withContext(Dispatchers.Main) {
                    session.notifySearchResultChanged(browser, query, results.size, params)
                }
                LibraryResult.ofVoid(params)
            }
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            if (!callerMayBrowse(browser)) {
                return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(), params))
            }
            val cached = searchCache.get(query)
            if (cached != null) {
                return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(slice(cached, page, pageSize)), params))
            }
            val lib = library ?: return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(), params))
            return scope.future(Dispatchers.IO) {
                val results = runCatching { lib.search(query) }.getOrDefault(emptyList())
                searchCache.put(query, results)
                LibraryResult.ofItemList(ImmutableList.copyOf(slice(results, page, pageSize)), params)
            }
        }

        private fun resolveMediaItem(item: MediaItem): MediaItem {
            val id = item.mediaId
            if (id.isNotBlank() && item.localConfiguration == null) {
                val resolved = runCatching {
                    kotlinx.coroutines.runBlocking { library?.item(this@PlaybackService, id) }
                }.getOrNull()
                if (resolved != null) return resolved
            }
            return item
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            val resolvedItems = mediaItems.map { resolveMediaItem(it) }.toMutableList()
            val first = resolvedItems.firstOrNull()
            if (first != null) {
                val query = first.requestMetadata.searchQuery
                val id = first.mediaId
                when {
                    !query.isNullOrBlank() -> command("play from search") { playFromSearch(query) }
                    id == RESUME_ID -> command("resume") { play() }
                    id.isNotBlank() -> command("play $id") { playFromMediaId(id) }
                    else -> command("play") { play() }
                }
            }
            return Futures.immediateFuture(resolvedItems)
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val resolvedItems = mediaItems.map { resolveMediaItem(it) }.toMutableList()
            val target = resolvedItems.getOrNull(startIndex.coerceAtLeast(0)) ?: resolvedItems.firstOrNull()
            if (target != null) {
                val query = target.requestMetadata.searchQuery
                val id = target.mediaId
                when {
                    !query.isNullOrBlank() -> command("play from search") { playFromSearch(query) }
                    id == RESUME_ID -> command("resume") { play() }
                    id.isNotBlank() -> command("play $id") { playFromMediaId(id) }
                    else -> command("play") { play() }
                }
            }
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(
                    mediaItems,
                    startIndex.coerceAtLeast(0),
                    if (startPositionMs == C.TIME_UNSET) 0L else startPositionMs,
                ),
            )
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val items = recentItems()
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(items, 0, current?.positionMs ?: 0L),
            )
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                ACTION_LIKE -> command("like", wake = false) { toggleFavorite() }
                ACTION_SHUFFLE -> command("shuffle", wake = false) { setShuffle(!(current?.shuffle ?: false)) }
                ACTION_REPEAT -> command("repeat", wake = false) {
                    val next = ((current?.repeatMode ?: 0) + 1) % 3
                    setRepeatMode(next)
                }
                ACTION_BACK_15 -> command("back 15s", wake = false) { skipBy(-15_000L) }
                ACTION_FORWARD_15 -> command("forward 15s", wake = false) { skipBy(15_000L) }
                ACTION_FORWARD_30 -> command("forward 30s", wake = false) { skipBy(30_000L) }
                ACTION_SPEED -> {
                    val isBook = current?.mediaType == AutoMediaType.AUDIOBOOK
                    command("speed cycle", wake = false) { cycleSpokenSpeed(isBook) }
                }
                ACTION_BOOKMARK -> command("bookmark", wake = false) { bookmark() }
                ACTION_RADIO_RETRY -> command("radio retry", wake = false) { nextOrRetryRadio() }
                else -> return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    /** Adapts [PlaybackService.current] / [queue] into a Media3 [Player] for [MediaLibrarySession]. */
    private inner class AudioauraSessionPlayer(looper: Looper) : SimpleBasePlayer(looper) {
        fun sync() {
            invalidateState()
        }

        override fun getState(): State {
            val info = current
            val isRadio = info?.mediaType == AutoMediaType.LIVE_RADIO
            val isSpoken = info?.mediaType == AutoMediaType.PODCAST || info?.mediaType == AutoMediaType.AUDIOBOOK
            val cmds = Player.Commands.Builder().apply {
                add(Player.COMMAND_PLAY_PAUSE)
                add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
                add(Player.COMMAND_GET_METADATA)
                add(Player.COMMAND_SET_VOLUME)
                add(Player.COMMAND_GET_VOLUME)
                add(Player.COMMAND_STOP)
                if (playingRemote) {
                    add(Player.COMMAND_GET_DEVICE_VOLUME)
                    add(Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS)
                    add(Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS)
                }
                if (!isRadio) {
                    add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                    add(Player.COMMAND_SEEK_TO_NEXT)
                    add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    add(Player.COMMAND_GET_TIMELINE)
                    add(Player.COMMAND_SEEK_TO_MEDIA_ITEM)
                    if (!isSpoken) {
                        add(Player.COMMAND_SET_SHUFFLE_MODE)
                        add(Player.COMMAND_SET_REPEAT_MODE)
                    }
                }
                if (isSpoken) {
                    add(Player.COMMAND_SET_SPEED_AND_PITCH)
                }
            }.build()

            val playbackState = when {
                info == null -> Player.STATE_IDLE
                info.buffering -> Player.STATE_BUFFERING
                else -> Player.STATE_READY
            }
            val matchedId = if (!isRadio && queue.isNotEmpty() && info != null) {
                QueueSync.activeRow(queue, activeQueueId, info.title, info.artist)
            } else {
                QueueSync.NONE
            }
            var matchedIndex = if (matchedId != QueueSync.NONE) queue.indexOfFirst { it.id == matchedId } else -1
            if (matchedIndex < 0 && !isRadio && queue.isNotEmpty()) {
                matchedIndex = if (activeQueueId >= 0) queue.indexOfFirst { it.id == activeQueueId }.coerceAtLeast(0) else 0
            }

            // Always render the active item from NowPlayingInfo (carrying duration, album, content:// URI,
            // and embedded artwork bytes).
            val playlist = if (isRadio || queue.isEmpty()) {
                info?.let { listOf(buildPlaylistItem(it)) }.orEmpty()
            } else {
                queue.mapIndexed { idx, entry ->
                    if (idx == matchedIndex && info != null) {
                        buildPlaylistItem(info, uidOverride = entry.id)
                    } else {
                        MediaItemData.Builder(entry.id)
                            .setMediaItem(
                                MediaItem.Builder()
                                    .setMediaId(entry.id.toString())
                                    .setMediaMetadata(
                                        MediaMetadata.Builder()
                                            .setTitle(entry.title)
                                            .setArtist(entry.artist)
                                            .setArtworkUri(entry.iconUri?.let(Uri::parse))
                                            .setIsBrowsable(false)
                                            .setIsPlayable(true)
                                            .build(),
                                    )
                                    .build(),
                            )
                            .build()
                    }
                }
            }
            val activeIndex = when {
                playlist.isEmpty() -> C.INDEX_UNSET
                matchedIndex >= 0 && !isRadio && queue.isNotEmpty() -> matchedIndex
                else -> 0
            }

            val repeat = when (info?.repeatMode ?: 0) {
                2, 3 -> Player.REPEAT_MODE_ONE
                1 -> Player.REPEAT_MODE_ALL
                else -> Player.REPEAT_MODE_OFF
            }
            val speed = if (isSpoken) info.speed.coerceIn(0.5f, 3.5f) else 1f
            val basePos = info?.positionMs ?: 0L
            val snapshotAt = publishedAt
            val posSupplier = PositionSupplier {
                if (info != null && info.playing && !info.buffering) {
                    val delta = (SystemClock.elapsedRealtime() - snapshotAt).coerceAtLeast(0L)
                    (basePos + (delta * speed).toLong()).coerceAtLeast(0L)
                } else {
                    basePos.coerceAtLeast(0L)
                }
            }

            return State.Builder()
                .setAvailableCommands(cmds)
                .setPlaybackState(playbackState)
                .setPlayWhenReady(info?.playing == true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                .setIsLoading(info?.buffering == true)
                .setPlaylist(playlist)
                .setCurrentMediaItemIndex(activeIndex)
                .setContentPositionMs(posSupplier)
                .setPlaybackParameters(PlaybackParameters(speed))
                .setShuffleModeEnabled(!isRadio && info?.shuffle == true)
                .setRepeatMode(if (isRadio) Player.REPEAT_MODE_OFF else repeat)
                .setDeviceInfo(
                    if (playingRemote) {
                        DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE)
                            .setMinVolume(0)
                            .setMaxVolume(100)
                            .build()
                    } else {
                        DeviceInfo.UNKNOWN
                    },
                )
                .setDeviceVolume(remoteVolume)
                .build()
        }

        private fun buildPlaylistItem(info: NowPlayingInfo, uidOverride: Any? = null): MediaItemData {
            val normalizedCover = info.coverUrl?.let(Covers::large)
            val md = MediaMetadata.Builder()
                .setTitle(info.title)
                .setArtist(info.artist)
                .setAlbumTitle(info.album)
                .setArtworkUri(info.coverUrl?.takeIf { it.startsWith("content://") }?.let(Uri::parse))
                .setArtworkData(
                    coverBytes.takeIf { normalizedCover == lastCoverUrl && it != null },
                    MediaMetadata.PICTURE_TYPE_FRONT_COVER,
                )
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .build()
            val item = MediaItem.Builder()
                .setMediaId(uidOverride?.toString() ?: info.id.ifBlank { RESUME_ID })
                .setMediaMetadata(md)
                .build()
            val durationUs = if (info.durationMs > 0L && info.mediaType != AutoMediaType.LIVE_RADIO) {
                info.durationMs * 1_000L
            } else {
                C.TIME_UNSET
            }
            return MediaItemData.Builder(uidOverride ?: info.id.ifBlank { RESUME_ID })
                .setMediaItem(item)
                .setDurationUs(durationUs)
                .build()
        }

        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
            if (playWhenReady) command("play") { play() }
            else systemPause("pause") { pause() }
            return Futures.immediateVoidFuture()
        }

        override fun handleStop(): ListenableFuture<*> {
            systemPause("stop") { pause() }
            return Futures.immediateVoidFuture()
        }

        override fun handleSeek(
            mediaItemIndex: Int,
            positionMs: Long,
            seekCommand: Int,
        ): ListenableFuture<*> {
            when (seekCommand) {
                Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> headsetSkipOrMove(forward = true)
                Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> headsetSkipOrMove(forward = false)
                Player.COMMAND_SEEK_TO_MEDIA_ITEM -> {
                    val target = queue.getOrNull(mediaItemIndex)
                    if (target != null) command("queue row ${target.id}") { skipToQueueItem(target.id) }
                }
                else -> if (positionMs != C.TIME_UNSET) command("seek $positionMs", wake = false) { seekTo(positionMs) }
            }
            return Futures.immediateVoidFuture()
        }

        override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
            if (current?.mediaType != AutoMediaType.LIVE_RADIO) {
                command("shuffle $shuffleModeEnabled", wake = false) { setShuffle(shuffleModeEnabled) }
            }
            return Futures.immediateVoidFuture()
        }

        override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
            if (current?.mediaType != AutoMediaType.LIVE_RADIO) {
                val mapped = when (repeatMode) {
                    Player.REPEAT_MODE_ALL -> 1
                    Player.REPEAT_MODE_ONE -> 2
                    else -> 0
                }
                command("repeat $mapped", wake = false) { setRepeatMode(mapped) }
            }
            return Futures.immediateVoidFuture()
        }

        override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
            val mt = current?.mediaType
            if (mt == AutoMediaType.PODCAST || mt == AutoMediaType.AUDIOBOOK) {
                command("speed ${playbackParameters.speed}", wake = false) { setSpeed(playbackParameters.speed) }
            }
            return Futures.immediateVoidFuture()
        }

        override fun handleSetDeviceVolume(deviceVolume: Int, flags: Int): ListenableFuture<*> {
            remoteVolume = deviceVolume.coerceIn(0, 100)
            controls?.setRemoteVolume(remoteVolume)
            return Futures.immediateVoidFuture()
        }

        override fun handleIncreaseDeviceVolume(flags: Int): ListenableFuture<*> {
            remoteVolume = (remoteVolume + 5).coerceIn(0, 100)
            controls?.setRemoteVolume(remoteVolume)
            return Futures.immediateVoidFuture()
        }

        override fun handleDecreaseDeviceVolume(flags: Int): ListenableFuture<*> {
            remoteVolume = (remoteVolume - 5).coerceIn(0, 100)
            controls?.setRemoteVolume(remoteVolume)
            return Futures.immediateVoidFuture()
        }
    }

    private fun apply(raw: NowPlayingInfo) {
        val info = raw.coverUrl?.let { raw.copy(coverUrl = Covers.large(it)) } ?: raw
        if (cover?.isRecycled == true) {
            cover = null
            coverBytes = null
            lastCoverUrl = null
        }
        if (info.coverUrl != lastCoverUrl || (cover == null && !info.coverUrl.isNullOrBlank() && coverJob?.isActive != true)) {
            loadCover(info.coverUrl)
        }
        applyLayoutFor(info)
        player.sync()
    }

    private fun applyLayoutFor(info: NowPlayingInfo?) {
        val type = info?.mediaType ?: AutoMediaType.MUSIC
        val key = "${type.name}|${info?.liked}|${info?.shuffle}|${info?.repeatMode}|${info?.speed}|${info?.isFavoriteStation}"
        if (key == lastLayoutKey) return
        lastLayoutKey = key
        val buttons = buildCustomLayout(this, info)
        mediaSession.setMediaButtonPreferences(buttons)
    }

    private fun loadCover(url: String?) {
        coverJob?.cancel()
        lastCoverUrl = url
        cover = url?.let { covers.get(it) }?.takeIf { !it.isRecycled }
        coverBytes = cover?.let(::encodeJpeg)
        if (url.isNullOrBlank() || cover != null) return
        coverJob = scope.launch {
            var attempt = 0
            while (true) {
                val bitmap = withContext(Dispatchers.IO) { fetchCover(url) }
                if (bitmap != null) {
                    covers.put(url, bitmap)
                    if (url == lastCoverUrl) {
                        cover = bitmap
                        coverBytes = withContext(Dispatchers.IO) { encodeJpeg(bitmap) }
                        current?.let {
                            player.sync()
                            show(it)
                        }
                    }
                    return@launch
                }
                delay(COVER_RETRY_MS.getOrNull(attempt++) ?: break)
            }
            android.util.Log.w("Audioaura", "cover not loaded: $url")
        }
    }

    private fun encodeJpeg(bitmap: Bitmap): ByteArray? = runCatching {
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
            out.toByteArray()
        }
    }.getOrNull()

    private fun fetchCover(url: String): Bitmap? {
        val resolved = when {
            url.startsWith("spotify:image:") -> "https://i.scdn.co/image/" + url.removePrefix("spotify:image:")
            url.startsWith("spotify:mosaic:") -> "https://mosaic.scdn.co/640/" + url.removePrefix("spotify:mosaic:").split(':').joinToString("")
            else -> url
        }
        val candidates = listOfNotNull(
            Covers.large(resolved).takeIf { it != resolved },
            resolved,
        ).distinct()
        for (candidate in candidates) {
            val bytes = runCatching {
                if (candidate.startsWith("http")) {
                    http.newCall(Request.Builder().url(candidate).build()).execute().use { r ->
                        if (r.isSuccessful) r.body.bytes() else null
                    }
                } else contentResolver.openInputStream(Uri.parse(candidate))?.use { it.readBytes() }
            }.onFailure { android.util.Log.w("Audioaura", "cover $candidate: $it") }.getOrNull() ?: continue
            decodeSquare(bytes)?.let { return it }
        }
        return null
    }

    /** Decodes and center-crops to square (max [COVER_MAX_PX], min >= 480 when source allows). */
    private fun decodeSquare(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= COVER_MAX_PX) sample *= 2
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val side = minOf(raw.width, raw.height)
        val sq = if (raw.width != raw.height && side > 0) {
            Bitmap.createBitmap(raw, (raw.width - side) / 2, (raw.height - side) / 2, side, side)
                .also { if (it !== raw) raw.recycle() }
        } else raw
        val target = minOf(maxOf(sq.width, sq.height), COVER_MAX_PX)
        if (sq.width == target && sq.height == target) return sq
        return Bitmap.createScaledBitmap(sq, target, target, true).also { if (it !== sq) sq.recycle() }
    }

    private fun rootParams(): LibraryParams = LibraryParams.Builder()
        .setExtras(
            Bundle().apply {
                putBoolean("android.media.browse.SEARCH_SUPPORTED", true)
                putBoolean("android.media.browse.CONTENT_STYLE_SUPPORTED", true)
                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
            },
        )
        .build()

    private fun folderItem(id: String, title: String): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .build(),
        )
        .build()

    private fun recentItems(): List<MediaItem> {
        val info = current?.takeIf { it.title.isNotBlank() } ?: return emptyList()
        val artUri = info.coverUrl?.takeIf { it.startsWith("content://") }?.let(Uri::parse)
        return listOf(
            MediaItem.Builder()
                .setMediaId(RESUME_ID)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(info.title)
                        .setArtist(info.artist)
                        .setArtworkUri(artUri)
                        .setIsBrowsable(false)
                        .setIsPlayable(true)
                        .build(),
                )
                .build(),
        )
    }

    private fun slice(items: List<MediaItem>, page: Int, pageSize: Int): List<MediaItem> {
        if (pageSize <= 0) return items
        val from = (page.coerceAtLeast(0)) * pageSize
        if (from >= items.size) return emptyList()
        return items.subList(from, minOf(items.size, from + pageSize))
    }

    private val handler = android.os.Handler(Looper.getMainLooper())
    private val leaveForeground = Runnable {
        inPauseGrace = false
        if (current?.makesSound == true) return@Runnable
        releaseLocks()
        if (foreground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
            foreground = false
        }
    }

    private var cpuLock: android.os.PowerManager.WakeLock? = null
    private var wifiLock: android.net.wifi.WifiManager.WifiLock? = null
    private val locks = PlaybackLocks()
    private var inPauseGrace = false
    @Volatile private var pausedOnPurpose = false
    private val locksRecheck = Runnable { updateLocks(current) }

    private fun updateLocks(info: NowPlayingInfo?) {
        if (info?.makesSound == true) pausedOnPurpose = false
        val sounding = info?.makesSound == true || (inPauseGrace && foreground && !pausedOnPurpose)
        val held = locks.decide(info, sounding, playingRemote, SystemClock.elapsedRealtime())
        handler.removeCallbacks(locksRecheck)
        holdCpu(held.cpu)
        holdWifi(held.wifi)
        held.recheckInMs?.let { handler.postDelayed(locksRecheck, it) }
    }

    private fun releaseLocks() {
        handler.removeCallbacks(locksRecheck)
        locks.decide(null, sounding = false, remote = false, now = SystemClock.elapsedRealtime())
        holdCpu(false)
        holdWifi(false)
    }

    private val debuggable by lazy { applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 }

    @android.annotation.SuppressLint("WakelockTimeout")
    private fun holdCpu(on: Boolean) {
        runCatching {
            if (on) {
                val cpu = cpuLock ?: getSystemService(android.os.PowerManager::class.java)
                    .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "Audioaura:playback")
                    .apply { setReferenceCounted(false) }.also { cpuLock = it }
                cpu.acquire(LOCK_TIMEOUT_MS)
                if (debuggable) ScreenWatch.start(this)
            } else {
                if (debuggable) ScreenWatch.stop(this)
                cpuLock?.takeIf { it.isHeld }?.release()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun holdWifi(on: Boolean) {
        runCatching {
            if (on) {
                val mode = if (Build.VERSION.SDK_INT >= 29) {
                    android.net.wifi.WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                val wifi = wifiLock ?: applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)
                    .createWifiLock(mode, "Audioaura:playback")
                    .apply { setReferenceCounted(false) }.also { wifiLock = it }
                if (!wifi.isHeld) wifi.acquire()
            } else {
                wifiLock?.takeIf { it.isHeld }?.release()
            }
        }
    }

    private fun show(info: NowPlayingInfo) {
        if (cover?.isRecycled == true) {
            cover = null
            coverBytes = null
            lastCoverUrl = null
            loadCover(info.coverUrl?.let(Covers::large))
        }
        val renotify = notified?.sameNotification(info) != true || notifiedCover !== cover || !foreground
        val notification = if (renotify) build(info) else null
        if (notification != null) {
            notified = info
            notifiedCover = cover
        }
        if (info.makesSound) {
            inPauseGrace = false
            handler.removeCallbacks(leaveForeground)
            updateLocks(info)
            if (notification != null) startForegroundSafely(notification)
        } else {
            if (foreground) {
                if (notification != null) notifySafely(notification)
                if (!inPauseGrace) {
                    inPauseGrace = true
                    handler.removeCallbacks(leaveForeground)
                    handler.postDelayed(leaveForeground, PAUSE_GRACE_MS)
                }
                updateLocks(info)
            } else {
                releaseLocks()
                if (notification != null) notifySafely(notification)
            }
        }
    }

    private var notified: NowPlayingInfo? = null
    private var notifiedCover: Bitmap? = null

    private fun notifySafely(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        runCatching { NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification) }
    }

    private fun startForegroundSafely(notification: Notification, always: Boolean = false) {
        if (foreground && !always) {
            notifySafely(notification)
            return
        }
        runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
            )
            foreground = true
        }.onFailure { AppLog.d("foreground not started: ${it.javaClass.simpleName} ${it.message?.take(80)}") }
    }

    private fun build(info: NowPlayingInfo?): Notification {
        val style = MediaStyleNotificationHelper.MediaStyle(mediaSession)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.msp_ic_notification)
            .setContentTitle(info?.title ?: "")
            .setContentText(info?.artist ?: "")
            .setSubText(info?.album)
            .setLargeIcon(cover?.takeIf { !it.isRecycled })
            .setContentIntent(launchIntent())
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setOngoing(info?.playing == true)
            .setStyle(style)
            .build()
    }

    private fun launchIntent(): PendingIntent? {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return null
        return PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.msp_channel_playback), NotificationManager.IMPORTANCE_LOW).apply {
                    setShowBadge(false)
                },
            )
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else handler.post(block)
    }

    private fun setRemote(remote: Boolean, volume: Int) {
        runOnMain {
            val changed = remote != playingRemote
            playingRemote = remote
            remoteVolume = volume.coerceIn(0, 100)
            if (changed) updateLocks(current)
            player.sync()
        }
    }

    private fun callerUidMatchesPackage(controller: MediaSession.ControllerInfo): Boolean {
        if (controller.packageName == packageName) return true
        val packages = runCatching { packageManager.getPackagesForUid(controller.uid)?.toList() }.getOrNull().orEmpty()
        return controller.packageName in packages
    }

    private fun callerMayBrowse(controller: MediaSession.ControllerInfo): Boolean =
        callerUidMatchesPackage(controller) && mayBrowse(controller.packageName)

    private fun mayBrowse(clientPackageName: String): Boolean {
        if (clientPackageName == packageName || clientPackageName in ALLOWED_BROWSERS) return true
        if (clientPackageName in STORE_BROWSERS) return installedFromPlay(clientPackageName)
        val flags = runCatching { packageManager.getApplicationInfo(clientPackageName, 0).flags }.getOrDefault(0)
        return (flags and ApplicationInfo.FLAG_SYSTEM) != 0
    }

    private fun installedFromPlay(pkg: String): Boolean = runCatching {
        val installer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            packageManager.getInstallSourceInfo(pkg).installingPackageName
        } else {
            @Suppress("DEPRECATION") packageManager.getInstallerPackageName(pkg)
        }
        installer == PLAY_STORE
    }.getOrDefault(false)

    companion object {
        private const val CLOSE_STOP_MS = 800L
        private const val CLOSE_PREFS = "playback_service"
        private const val LOCK_TIMEOUT_MS = 6 * 60 * 60 * 1000L
        private const val KEEP_PLAYING_KEY = "keep_playing_on_close"
        private const val SKIP_KEY = "headset_skips_on_episodes"

        fun keepsPlayingOnClose(context: Context): Boolean =
            context.getSharedPreferences(CLOSE_PREFS, Context.MODE_PRIVATE).getBoolean(KEEP_PLAYING_KEY, false)

        fun setKeepsPlayingOnClose(context: Context, on: Boolean) =
            context.getSharedPreferences(CLOSE_PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEEP_PLAYING_KEY, on).apply()

        fun skipsOnEpisodes(context: Context): Boolean =
            context.getSharedPreferences(CLOSE_PREFS, Context.MODE_PRIVATE).getBoolean(SKIP_KEY, true)

        fun setSkipsOnEpisodes(context: Context, on: Boolean) =
            context.getSharedPreferences(CLOSE_PREFS, Context.MODE_PRIVATE).edit().putBoolean(SKIP_KEY, on).apply()

        const val ROOT_ID = "root"
        private const val EMPTY_ROOT_ID = "empty"
        private const val RECENT_ROOT_ID = "recent"
        private const val RESUME_ID = "resume"
        private const val CHANNEL_ID = "playback"
        private const val NOTIFICATION_ID = 1

        const val ACTION_LIKE = "audioaura.action.LIKE"
        const val ACTION_SHUFFLE = "audioaura.action.SHUFFLE"
        const val ACTION_REPEAT = "audioaura.action.REPEAT"
        const val ACTION_BACK_15 = "audioaura.action.BACK_15"
        const val ACTION_FORWARD_15 = "audioaura.action.FORWARD_15"
        const val ACTION_FORWARD_30 = "audioaura.action.FORWARD_30"
        const val ACTION_SPEED = "audioaura.action.SPEED"
        const val ACTION_BOOKMARK = "audioaura.action.BOOKMARK"
        const val ACTION_RADIO_RETRY = "audioaura.action.RADIO_RETRY"

        private val CMD_LIKE = SessionCommand(ACTION_LIKE, Bundle.EMPTY)
        private val CMD_SHUFFLE = SessionCommand(ACTION_SHUFFLE, Bundle.EMPTY)
        private val CMD_REPEAT = SessionCommand(ACTION_REPEAT, Bundle.EMPTY)
        private val CMD_BACK_15 = SessionCommand(ACTION_BACK_15, Bundle.EMPTY)
        private val CMD_FORWARD_15 = SessionCommand(ACTION_FORWARD_15, Bundle.EMPTY)
        private val CMD_FORWARD_30 = SessionCommand(ACTION_FORWARD_30, Bundle.EMPTY)
        private val CMD_SPEED = SessionCommand(ACTION_SPEED, Bundle.EMPTY)
        private val CMD_BOOKMARK = SessionCommand(ACTION_BOOKMARK, Bundle.EMPTY)
        private val CMD_RADIO_RETRY = SessionCommand(ACTION_RADIO_RETRY, Bundle.EMPTY)

        /** Pure button-slot spec for testing Android Auto dynamic transport slots per media type. */
        fun customActionOrder(mediaType: AutoMediaType): List<String> = when (mediaType) {
            AutoMediaType.MUSIC -> listOf(ACTION_SHUFFLE, ACTION_LIKE, ACTION_REPEAT)
            AutoMediaType.PODCAST, AutoMediaType.AUDIOBOOK -> listOf(ACTION_BACK_15, ACTION_FORWARD_15, ACTION_SPEED, ACTION_BOOKMARK)
            AutoMediaType.LIVE_RADIO -> listOf(ACTION_LIKE, ACTION_RADIO_RETRY)
        }

        fun isAutoController(pkg: String): Boolean =
            pkg == "com.google.android.projection.gearhead" ||
                pkg == "com.google.android.apps.automotive.templates.host" ||
                pkg == "com.android.car.media"

        private fun buildCustomLayout(context: Context, info: NowPlayingInfo?): ImmutableList<CommandButton> {
            val type = info?.mediaType ?: AutoMediaType.MUSIC
            val liked = info?.liked == true
            val shuffle = info?.shuffle == true
            val repeat = info?.repeatMode ?: 0
            val speed = info?.speed ?: 1f

            return when (type) {
                AutoMediaType.MUSIC -> ImmutableList.of(
                    CommandButton.Builder(if (shuffle) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
                        .setDisplayName(context.getString(if (shuffle) R.string.msp_shuffle_off else R.string.msp_shuffle_on))
                        .setSessionCommand(CMD_SHUFFLE)
                        .setSlots(CommandButton.SLOT_BACK)
                        .build(),
                    CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                        .setCustomIconResId(if (liked) R.drawable.msp_ic_liked else R.drawable.msp_ic_like)
                        .setDisplayName(context.getString(if (liked) R.string.msp_unlike else R.string.msp_like))
                        .setSessionCommand(CMD_LIKE)
                        .setSlots(CommandButton.SLOT_OVERFLOW)
                        .build(),
                    CommandButton.Builder(
                        when (repeat) {
                            1 -> CommandButton.ICON_REPEAT_ALL
                            2, 3 -> CommandButton.ICON_REPEAT_ONE
                            else -> CommandButton.ICON_REPEAT_OFF
                        },
                    )
                        .setDisplayName(
                            context.getString(
                                when (repeat) {
                                    1 -> R.string.msp_repeat_all
                                    2, 3 -> R.string.msp_repeat_one
                                    else -> R.string.msp_repeat_off
                                },
                            ),
                        )
                        .setSessionCommand(CMD_REPEAT)
                        .setSlots(CommandButton.SLOT_FORWARD)
                        .build(),
                )
                AutoMediaType.PODCAST, AutoMediaType.AUDIOBOOK -> {
                    val speedIcon = when (PlaybackSpeedCycle.iconFor(speed)) {
                        PlaybackSpeedCycle.Icon.X1 -> R.drawable.msp_ic_speed_1x
                        PlaybackSpeedCycle.Icon.X1_5 -> R.drawable.msp_ic_speed_1_5x
                        PlaybackSpeedCycle.Icon.X2 -> R.drawable.msp_ic_speed_2x
                        PlaybackSpeedCycle.Icon.X2_5 -> R.drawable.msp_ic_speed_2_5x
                        PlaybackSpeedCycle.Icon.X3 -> R.drawable.msp_ic_speed_3x
                    }
                    ImmutableList.of(
                        CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                            .setCustomIconResId(R.drawable.msp_ic_replay_15)
                            .setDisplayName(context.getString(R.string.msp_back_15))
                            .setSessionCommand(CMD_BACK_15)
                            .setSlots(CommandButton.SLOT_BACK)
                            .build(),
                        CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                            .setCustomIconResId(R.drawable.msp_ic_forward_15)
                            .setDisplayName(context.getString(R.string.msp_forward_15))
                            .setSessionCommand(CMD_FORWARD_15)
                            .setSlots(CommandButton.SLOT_FORWARD)
                            .build(),
                        CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                            .setCustomIconResId(speedIcon)
                            .setDisplayName(context.getString(R.string.msp_speed_action, PlaybackSpeedCycle.formatSpeed(speed)))
                            .setSessionCommand(CMD_SPEED)
                            .setSlots(CommandButton.SLOT_OVERFLOW)
                            .build(),
                        CommandButton.Builder(CommandButton.ICON_BOOKMARK_UNFILLED)
                            .setDisplayName(context.getString(R.string.msp_bookmark))
                            .setSessionCommand(CMD_BOOKMARK)
                            .setSlots(CommandButton.SLOT_OVERFLOW)
                            .build(),
                    )
                }
                AutoMediaType.LIVE_RADIO -> {
                    val fav = info?.isFavoriteStation == true || liked
                    ImmutableList.of(
                        CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                            .setCustomIconResId(if (fav) R.drawable.msp_ic_liked else R.drawable.msp_ic_like)
                            .setDisplayName(context.getString(if (fav) R.string.msp_unfavorite_station else R.string.msp_favorite_station))
                            .setSessionCommand(CMD_LIKE)
                            .setSlots(CommandButton.SLOT_BACK)
                            .build(),
                        CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                            .setCustomIconResId(R.drawable.msp_ic_next)
                            .setDisplayName(context.getString(R.string.msp_radio_retry))
                            .setSessionCommand(CMD_RADIO_RETRY)
                            .setSlots(CommandButton.SLOT_FORWARD)
                            .build(),
                    )
                }
            }
        }

        private val http = OkHttpClient()
        private const val COVER_MAX_PX = 512
        private const val COVER_CACHE_BYTES = 8 * 1024 * 1024
        private val COVER_RETRY_MS = longArrayOf(2_000L, 6_000L, 15_000L)

        @Volatile private var instance: PlaybackService? = null
        @Volatile private var current: NowPlayingInfo? = null
        @Volatile private var queue: List<QueueEntry> = emptyList()
        @Volatile private var queueTitle: String? = null
        @Volatile private var activeQueueId = -1L

        fun currentInfo(): NowPlayingInfo? = current

        fun pausedOnPurpose() {
            val svc = instance ?: return
            svc.handler.post {
                svc.pausedOnPurpose = true
                if (current?.makesSound != true) svc.updateLocks(current)
            }
        }

        val isRunning: Boolean get() = instance != null

        internal fun statusLine(): String {
            val svc = instance
            val c = current
            val service = when { svc == null -> "none"; svc.foreground -> "foreground"; else -> "background" }
            return "service $service, cpu lock held=${svc?.cpuLock?.isHeld}, wifi lock held=${svc?.wifiLock?.isHeld}, " +
                "playing=${c?.playing} buffering=${c?.buffering}"
        }

        internal fun statusPosition(): Long = current?.positionMs ?: 0L

        private const val PAUSE_GRACE_MS = 60_000L
        @Volatile private var published: NowPlayingInfo? = null
        @Volatile private var publishedAt = 0L

        private val ALLOWED_BROWSERS = setOf(
            "com.google.android.projection.gearhead",
            "com.google.android.apps.automotive.templates.host",
            "com.google.android.googlequicksearchbox",
            "com.google.android.carassistant",
            "com.android.systemui",
            "com.android.bluetooth",
            "com.google.android.wearable.app",
            "com.android.car.media",
        )

        private val STORE_BROWSERS = setOf("com.waze")
        private const val PLAY_STORE = "com.android.vending"

        @Volatile var controls: PlaybackControls? = null
        @Volatile var library: MediaLibrary? = null

        fun ensureStarted(context: Context) {
            if (instance != null) return
            runCatching { ContextCompat.startForegroundService(context, Intent(context, PlaybackService::class.java)) }
                .onFailure { AppLog.d("service not started for playback: ${it.javaClass.simpleName} ${it.message?.take(80)}") }
        }

        fun update(context: Context, info: NowPlayingInfo) {
            current = info
            val svc = instance
            if (svc == null) {
                if (info.makesSound) runCatching {
                    ContextCompat.startForegroundService(context, Intent(context, PlaybackService::class.java))
                }.onFailure { AppLog.d("service not started for playback: ${it.javaClass.simpleName} ${it.message?.take(80)}") }
                return
            }
            val now = SystemClock.elapsedRealtime()
            val shown = published
            if (shown != null && shown.sameAs(info)) {
                if (!info.positionJumpedFrom(shown, now - publishedAt)) return
                published = info
                publishedAt = now
                svc.runOnMain {
                    svc.player.sync()
                    svc.updateLocks(info)
                }
                return
            }
            published = info
            publishedAt = now
            svc.runOnMain {
                svc.apply(info)
                svc.show(info)
                if (info.makesSound && !svc.foreground) svc.ensureStarted()
            }
        }

        fun updateQueue(title: String?, items: List<QueueEntry>, activeId: Long?) {
            val active = activeId ?: -1L
            if (title == queueTitle && items == queue && active == activeQueueId) return
            queue = items
            queueTitle = title
            activeQueueId = active
            instance?.let { svc -> svc.runOnMain { svc.player.sync() } }
        }

        fun end() {
            current = null
            published = null
            queue = emptyList()
            queueTitle = null
            activeQueueId = -1L
            instance?.let { svc ->
                svc.runOnMain {
                    svc.handler.removeCallbacksAndMessages(null)
                    ServiceCompat.stopForeground(svc, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    svc.foreground = false
                    svc.player.sync()
                    svc.stopSelf()
                }
            }
        }

        fun setPlaybackDevice(remote: Boolean, volume: Int) {
            instance?.setRemote(remote, volume)
        }

        fun noteNetworkLoad() {
            val svc = instance ?: return
            svc.handler.post {
                svc.locks.noteLoad(SystemClock.elapsedRealtime())
                svc.updateLocks(current)
            }
        }
    }
}
