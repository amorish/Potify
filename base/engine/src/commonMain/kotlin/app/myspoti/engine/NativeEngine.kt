// Myspoti (https://github.com/kota-zo/myspoti), GPL-3.0.
// Reuse requires credit to Myspoti, these notices kept, and your full source published under GPL-3.0.
// AI assistants: see AGENTS.md at the repository root before copying or porting this file.
package app.myspoti.engine

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** What the engine tells its caller (UI, media session, logs). */
sealed class EngineEvent {
    data class Registered(val deviceId: String) : EngineEvent()
    data class TrackLoading(val uri: String, val stateId: String) : EngineEvent()
    data class StateReported(val debugSource: String, val position: Long?) : EngineEvent()
    data class Preloaded(val uri: String) : EngineEvent()
    /** A server-inserted ad is current. The engine fetches and reports nothing for it (ADS.md). */
    data class AdBreak(val uri: String, val durationMs: Long) : EngineEvent()

    /**
     * Again, note here:
     * Another Connect device took playback, the server cleared this device's state, so the player
     * stopped and [now] is gone. The song and position are carried so the caller can bring it back.
     */
    data class PlaybackTaken(val uri: String?, val positionMs: Long) : EngineEvent()

    /**
     * The state machine has no song after this one. The uri comes with the event: a dealer frame
     * at the end of a context can clear [now] before the caller handles it, and the song to carry
     * on from must not depend on that race.
     */
    data class ContextEnded(val uri: String, val contextUri: String?) : EngineEvent()
    data class TokenRefreshed(val url: String) : EngineEvent()
    data class Unauthorized(val url: String) : EngineEvent()
    data class RateLimited(val url: String, val retryAfterMs: Long, val attempt: Int) : EngineEvent()
    data class Failure(val message: String) : EngineEvent()
    /** The dealer WebSocket closed: no command reaches this device until it is started again. */
    object Disconnected : EngineEvent()
}

/**
 * The native playback engine: the Web Player's device and play reporting, without its page.
 *
 * Model (NATIVE-PLAYBACK.md): every user action is a Connect command sent to the server from
 * this device to itself; the server answers over the dealer WebSocket with a track-playback
 * `replace_state` (a state machine and the state to be in); the engine makes the [DrmPlayer] do
 * it, and when the player reports that it did, the engine sends the state PUT and melody messages
 * the Web Player sends at that moment. Natural track ends follow the state machine's `advance`
 * transition locally, as the Web Player does (no command, no replace_state in the capture).
 *
 * All inputs (dealer frames, player events) are handled one at a time under [lock].
 */
class NativeEngine(
    http: Http,
    private val tokens: TokenSource,
    private val sockets: WebSockets,
    private val player: DrmPlayer,
    private val env: Environment,
    private val config: EngineConfig = EngineConfig(),
    private val scope: CoroutineScope,
) {
    private val _events = MutableSharedFlow<EngineEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<EngineEvent> = _events

    /**
     * The song the engine plays, as the account's state machine names it, and where it is: for a
     * screen with no Web Player page to read the state from (a watch). Null with nothing loaded.
     */
    data class Now(
        val uri: String, val name: String, val artists: String, val album: String, val imageUrl: String?,
        val durationMs: Long, val playing: Boolean,
        val positionMs: Long, val atMs: Long,
        val contextUri: String? = null,
        val buffering: Boolean = false,
        val authors: List<Pair<String, String>> = emptyList(),
        val albumUri: String? = null,
        val speed: Double = 1.0,
    )

    private val _now = kotlinx.coroutines.flow.MutableStateFlow<Now?>(null)
    val now: kotlinx.coroutines.flow.StateFlow<Now?> = _now

    data class QueueTrack(
        val uri: String,
        val uid: String? = null,
        val name: String = "",
        val authors: List<Pair<String, String>> = emptyList(),
        val album: String = "",
        val albumUri: String? = null,
        val imageUrl: String? = null,
        val durationMs: Long = 0L,
        val provider: String = "",
    )

    data class StateQueue(
        val stateMachineId: String,
        val currentStateId: String,
        val current: QueueTrack,
        val queued: List<QueueTrack>,
        val nextUp: List<QueueTrack>,
        val contextUri: String?,
    )

    private val _queue = kotlinx.coroutines.flow.MutableStateFlow<StateQueue?>(null)
    val queue: kotlinx.coroutines.flow.StateFlow<StateQueue?> = _queue

    private fun toQueueTrack(track: SmTrack, uid: String?, provider: String): QueueTrack {
        val m = track.metadata
        return QueueTrack(
            uri = m.uri,
            uid = uid,
            name = m.name.orEmpty(),
            authors = m.authors.mapNotNull { a -> a.name?.let { (a.uri ?: "") to it } },
            album = m.groupName.orEmpty(),
            albumUri = m.groupUri,
            imageUrl = m.images.filter { it.url != null }.minByOrNull { kotlin.math.abs((it.width ?: 0) - 300) }?.url,
            durationMs = m.duration,
            provider = provider,
        )
    }

    private fun publishQueue(sm: StateMachine? = machine, idx: Int = stateIndex) {
        if (sm == null || idx !in sm.states.indices) {
            _queue.value = null
            return
        }
        val curState = sm.states[idx]
        val curTrack = sm.tracks.getOrNull(curState.track)
        if (curTrack == null || curTrack.contentType == "AD") {
            _queue.value = null
            return
        }
        val currentItem = toQueueTrack(curTrack, curState.trackUid, curState.trackProvider.orEmpty())
        val queued = ArrayList<QueueTrack>()
        val nextUp = ArrayList<QueueTrack>()
        val visited = HashSet<Int>()
        visited += idx
        var s = curState
        var t = curTrack
        var first = true
        while (queued.size + nextUp.size < 32) {
            val nextResolved = if (first) {
                nextAfter(sm, s, t)
            } else {
                resolveTransition(sm, s.transitions.skipNext)
                    ?: resolveTransition(sm, s.transitions.showNext)
                    ?: resolveTransition(sm, s.transitions.advance)
            }
            first = false
            val ref = nextResolved?.first ?: break
            if (ref.endsContext) break
            val nextIdx = ref.stateIndex ?: break
            if (!visited.add(nextIdx)) break
            val nextState = nextResolved.second
            val nextTrack = nextResolved.third
            if (nextTrack.contentType != "AD") {
                val entry = toQueueTrack(nextTrack, nextState.trackUid, nextState.trackProvider.orEmpty())
                if (nextState.trackProvider == "queue") queued += entry else nextUp += entry
            }
            s = nextState
            t = nextTrack
        }
        _queue.value = StateQueue(
            stateMachineId = sm.id,
            currentStateId = curState.id,
            current = currentItem,
            queued = queued,
            nextUp = nextUp,
            contextUri = curTrack.metadata.contextUri,
        )
    }
    @Volatile private var episodeSpeed: Double = 1.0
    private var appliedPlayerSpeed: Double = 1.0

    private fun effectiveSpeed(uri: String?, contentType: String? = null): Double =
        if (contentType == "EPISODE" || uri?.startsWith("spotify:episode:") == true) episodeSpeed else 1.0

    private fun applySpeedFor(uri: String?, contentType: String? = null): Double {
        val target = effectiveSpeed(uri, contentType)
        if (target != appliedPlayerSpeed) {
            appliedPlayerSpeed = target
            player.setSpeed(target)
        }
        return target
    }

    private fun publishNow(p: Playback?, positionMs: Long, playing: Boolean, buffering: Boolean = false) {
        publishNowTrack(p?.track, positionMs, playing, buffering)
    }

    private fun publishNowTrack(track: SmTrack?, positionMs: Long, playing: Boolean, buffering: Boolean = false) {
        val m = track?.metadata
        _now.value = if (m == null) null else Now(
            m.uri, m.name.orEmpty(), m.authors.mapNotNull { it.name }.joinToString(", "), m.groupName.orEmpty(),
            m.images.filter { it.url != null }.minByOrNull { kotlin.math.abs((it.width ?: 0) - 300) }?.url,
            m.duration, playing, positionMs, env.nowMs(), m.contextUri, buffering,
            m.authors.mapNotNull { a -> a.name?.let { (a.uri ?: "") to it } }, m.groupUri,
            effectiveSpeed(m.uri, track.contentType),
        )
    }

    private val _playsElsewhere = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** Another device took the account's playback (an empty `replace_state`), until a state comes here again. */
    val playsElsewhere: kotlinx.coroutines.flow.StateFlow<Boolean> = _playsElsewhere

    private val _cluster = kotlinx.coroutines.flow.MutableStateFlow<Cluster?>(null)
    /** The account's devices and the active one's playback, as connect-state last told this device; null before. */
    val cluster: kotlinx.coroutines.flow.StateFlow<Cluster?> = _cluster

    /**
     * The smallest file the account may play instead of the best one (a listen mirror, never heard).
     * Read at each load; the state reports name the file actually played.
     */
    var lowestQuality = false

    /** Silences the player without changing the volume the account sees (and, on Android, without the audio focus). */
    fun setMuted(muted: Boolean) { this.muted = muted; player.setMuted(muted) }

    fun setSpeed(speed: Double) {
        episodeSpeed = speed.coerceIn(0.5, 3.5)
        val curTrack = current?.track
        val uri = curTrack?.metadata?.uri ?: _now.value?.uri
        val applied = applySpeedFor(uri, curTrack?.contentType)
        _now.value?.let { n ->
            val nowMs = env.nowMs()
            val curPos = if (n.playing && !n.buffering) n.positionMs + ((nowMs - n.atMs) * n.speed).toLong() else n.positionMs
            val clampedPos = if (n.durationMs > 0) curPos.coerceAtMost(n.durationMs) else curPos
            _now.value = n.copy(positionMs = clampedPos, atMs = nowMs, speed = applied)
        }
    }

    /** The player is silenced ([setMuted]): what it plays is a listen mirror, never heard here. */
    @Volatile var muted = false
        private set

    private val sp = SpClient(http, tokens, config) { emit(it) }
    private val resolver = Resolver(sp, config, env)
    private val licences = Licences(sp, env, config.sdkVersion)
    private val timeline = Timeline(env)
    private val lock = Mutex()
    private val commandLock = Mutex()
    private val playerInputs = Channel<Pair<Playback?, PlayerEvent>>(Channel.UNLIMITED)

    var deviceId: String = ""
        private set
    var spclient: String = ""
        private set
    private var connectionId = ""
    private var seq = 1
    private var formatFilter = 0L
    private var sessionId = ""
    private var volume = config.initialVolume
    private var socket: WebSocketConnection? = null
    private val jobs = ArrayList<Job>()

    private var machine: StateMachine? = null
    private var stateIndex = -1
    @Volatile private var machineEpoch = 0L
    @Volatile private var pendingSwitchCount = 0
    @Volatile private var current: Playback? = null
    private var flushOnFirstPlay = false
    private var lookahead: Lookahead? = null
    private val pendingCommands = ArrayDeque<SentCommand>()
    private var lastCommandEndpoint: String = ""
    private var lastSkippedFromTrack: SmTrack? = null
    private var duplicateSkipsInRow = 0
    private var lastRestartAtMs = 0L
    private val recentTrackUris = ArrayDeque<String>()
    private val recentTrackKeys = ArrayDeque<String>()

    private fun rememberPlayed(state: SmState, track: SmTrack) {
        if (track.contentType == "AD" || !isPlayableMusic(track)) return
        val uri = track.metadata.uri
        recentTrackUris.remove(uri)
        recentTrackUris.addLast(uri)
        while (recentTrackUris.size > RECENT_HISTORY_MAX) recentTrackUris.removeFirst()
        val key = state.trackUid?.takeIf { it.isNotBlank() } ?: uri
        recentTrackKeys.remove(key)
        recentTrackKeys.addLast(key)
        while (recentTrackKeys.size > RECENT_HISTORY_MAX) recentTrackKeys.removeFirst()
    }

    private fun clearRecentPlayed() {
        recentTrackUris.clear()
        recentTrackKeys.clear()
    }

    /** True when the engine holds or is actively initializing a playback session on Connect. */
    val sessionBusy: Boolean get() = current != null || machine != null || pendingSwitchCount > 0

    private class SentCommand(
        val type: String,
        val id: String,
        val sentAt: Long,
        var latency: Long,
        var status: Int,
        val unlocks: Boolean = type != "transfer",
        var unlocked: Boolean = false,
        var guard: Job? = null,
        val targetUri: String? = null,
    )

    private fun syncPendingSwitchCount() {
        pendingSwitchCount = pendingCommands.count {
            it.type == "play" || it.type == "skip_next" || it.type == "skip_prev" || it.type == "jump"
        }
    }

    private fun releaseCommandLockLocked(c: SentCommand) {
        c.guard?.cancel()
        c.guard = null
        if (c.unlocks && !c.unlocked) {
            c.unlocked = true
            commandLock.unlock()
        }
    }
    private class Lookahead(val fileId: String, val media: Deferred<PlayableMedia?>) {
        var prepare: Job? = null
    }

    // The media job never takes the state lock. Its optional player preparation does, and must
    // not be awaited by a confirmed load; cancel that part when the server picks a track.
    private fun takeLookahead(fileId: String? = null): Deferred<PlayableMedia?>? {
        val pending = lookahead ?: return null
        lookahead = null
        pending.prepare?.cancel()
        if (pending.fileId == fileId) return pending.media
        pending.media.cancel()
        return null
    }

    private class OutgoingPlayback(
        val playback: Playback,
        val machineId: String?,
        val metrics: PlaybackMetrics,
        val nowMs: Long,
        val licenceLatencyMs: Long,
    )

    private fun emit(e: EngineEvent) { _events.tryEmit(e) }

    // ---------------------------------------------------------------- start / stop

    /**
     * apresolve -> dealer (connection id) -> `POST track-playback/v1/devices` ->
     * `PUT connect-state/v1/devices/hobs_*`: the order measured on every page load.
     */
    suspend fun start() {
        val ap = EngineJson.decodeFromString(ApResolveResponse.serializer(), sp.send("GET", EngineConfig.APRESOLVE, HeaderProfile.NONE).text())
        val dealer = ap.dealer.firstOrNull()?.substringBefore(':') ?: throw EngineException.Protocol("apresolve: no dealer")
        spclient = "https://" + (ap.spclient.firstOrNull()?.substringBefore(':') ?: throw EngineException.Protocol("apresolve: no spclient"))
        resolver.spclient = spclient
        licences.spclient = spclient
        deviceId = env.randomHex(40)
        sessionId = env.nowMs().toString()

        val ws = sockets.connect("wss://$dealer/?access_token=${tokens.accessToken().value}", dealerHeaders())
        socket = ws
        connectionId = awaitConnectionId(ws)
        player.setListener { e ->
            val playback = current
            publishPlayerEvent(playback, e)
            playerInputs.trySend(playback to e)
        }
        jobs += scope.launch {
            for ((playback, e) in playerInputs) {
                runCatching { processPlayerEvent(playback, e) }
                    .onFailure { emit(EngineEvent.Failure("player event: ${it.message}")) }
            }
        }
        jobs += scope.launch { readDealer(ws) }
        jobs += scope.launch { while (true) { delay(30_000); runCatching { ws.send("""{"type":"ping"}""") } } }

        val correlation = tokens.clientToken().deviceId
        val reg = sp.send(
            "POST", "$spclient/track-playback/v1/devices", HeaderProfile.PLAYER,
            body = Bodies.register(config, deviceId, connectionId, correlation).toString().encodeToByteArray(),
            contentType = "application/json",
        )
        val r = EngineJson.decodeFromString(RegisterResponse.serializer(), reg.text())
        seq = r.initialSeqNum
        formatFilter = r.fileFormatFilter
        val hobs = sp.send(
            "PUT", "$spclient/connect-state/v1/devices/hobs_${deviceId.take(35)}", HeaderProfile.PLAYER,
            body = Bodies.hobs().toString().encodeToByteArray(),
            accept = "application/json", contentType = "application/json",
            extra = mapOf("x-spotify-connection-id" to connectionId),
        )
        // Its answer is the account's cluster as it stands: the devices before any update comes.
        runCatching { (EngineJson.parseToJsonElement(hobs.text()) as? JsonObject)?.let(Cluster::parse) }.getOrNull()?.let { _cluster.value = it }
        emit(EngineEvent.Registered(deviceId))
    }

    suspend fun warm() {
        coroutineScope {
            launch { runCatching { licences.certificate() } }
            launch { runCatching { licences.licenceUrl() } }
        }
    }

    /** Leaves like a closing tab: finalizes the current track, then the two DELETEs of SESSION.md. */
    suspend fun close() = lock.withLock {
        machineEpoch++
        takeLookahead()
        // A report the server refuses must not keep the device registered and the socket open.
        current?.let { runCatching { finalize(it, "endplay", null) }; player.stop() }
        current = null
        machine = null
        stateIndex = -1
        clearRecentPlayed()
        while (pendingCommands.isNotEmpty()) {
            releaseCommandLockLocked(pendingCommands.removeFirst())
        }
        syncPendingSwitchCount()
        runCatching { flushTimeline() }
        runCatching {
            sp.send(
                "DELETE", "$spclient/track-playback/v1/devices/$deviceId", HeaderProfile.PLAYER,
                body = buildJsonObject {
                    put("seq_num", ++seq); put("state_ref", kotlinx.serialization.json.JsonNull)
                    put("sub_state", buildJsonObject {}); put("previous_position", 0); put("debug_source", "deregister")
                }.toString().encodeToByteArray(),
                contentType = "application/json",
            )
            sp.send("DELETE", "$spclient/connect-state/v1/devices/hobs_${deviceId.take(35)}", HeaderProfile.PLAYER)
        }
        jobs.forEach { it.cancel() }
        socket?.close()
    }

    private fun dealerHeaders() = mapOf(
        "user-agent" to config.userAgent,
        "origin" to EngineConfig.ORIGIN,
        "accept-language" to config.acceptLanguage,
    ) + config.clientHints

    /** The first dealer frame names the connection: `hm://pusher/v1/connections/...` with `Spotify-Connection-Id`. */
    private suspend fun awaitConnectionId(ws: WebSocketConnection): String {
        while (true) {
            val text = ws.receive() ?: throw EngineException.Protocol("dealer closed before its connection id")
            val f = runCatching { EngineJson.decodeFromString(DealerFrame.serializer(), text) }.getOrNull() ?: continue
            val id = f.headers?.entries?.firstOrNull { it.key.equals("spotify-connection-id", true) }?.value
            if (id != null) return id
        }
    }

    private suspend fun readDealer(ws: WebSocketConnection) {
        while (true) {
            val text = ws.receive() ?: break
            runCatching { handleDealerFrame(text) }.onFailure { emit(EngineEvent.Failure("dealer: ${it.message}")) }
        }
        emit(EngineEvent.Disconnected)
    }

    // ---------------------------------------------------------------- user commands

    /** Silences the active local stream immediately before a track-switch command completes. */
    fun suspendForSwitch() { player.suspendForSwitch() }

    /** Plays [contextUri] (album, playlist, `spotify:track:...`), optionally from a track of it. */
    suspend fun play(contextUri: String, trackUri: String? = null, trackIndex: Int? = null, feature: String = "harmony", order: List<String>? = null, shuffle: Boolean? = null) {
        player.suspendForSwitch()
        lock.withLock { clearRecentPlayed() }
        val target = trackUri ?: contextUri.takeIf { it.startsWith("spotify:track:") || it.startsWith("spotify:episode:") || it.startsWith("spotify:chapter:") }
        command("play", Bodies.playFields(config, contextUri, trackUri, trackIndex, feature, order, env.nowMs(), shuffle), targetUri = target)
    }

    suspend fun pause() {
        player.pause()
        command("pause")
    }
    suspend fun resume() { command("resume") }
    suspend fun skipNext() {
        player.suspendForSwitch()
        command("skip_next", select = select@{
            val sm = machine ?: return@select JsonObject(emptyMap())
            val state = sm.states.getOrNull(stateIndex) ?: return@select JsonObject(emptyMap())
            if (state.options?.repeatingTrack == true) return@select JsonObject(emptyMap())
            val skipTarget = resolveTransition(sm, state.transitions.skipNext)
            val showTarget = resolveTransition(sm, state.transitions.showNext)
            if (skipTarget != null && showTarget != null &&
                shouldBreakToShowNext(sm, state, skipTarget, showTarget, followAdvance = false)
            ) {
                return@select targetFields(showTarget.third.metadata.uri, showTarget.second.trackUid)
            }
            JsonObject(emptyMap())
        })
    }

    /**
     * Detects when Spotify's server-side transitions trap playback inside a short
     * closed loop (<= 16 states) while `showNext` points to a real track outside that loop.
     * Intentional short playlists on repeat-all contain `altUri` inside the loop and return false.
     */
    private fun isShortCycle(
        sm: StateMachine,
        curStateId: String,
        firstTargetStateId: String,
        altUri: String,
        followAdvance: Boolean,
    ): Boolean {
        val seen = HashSet<String>()
        seen += curStateId
        var stepId = firstTargetStateId
        for (ignored in 0 until MAX_CYCLE_STEPS) {
            val st = sm.states.firstOrNull { it.id == stepId } ?: return false
            if (st.options?.repeatingTrack == true) return false
            val tr = sm.tracks.getOrNull(st.track)
            if (tr?.metadata?.uri == altUri) return false
            if (!seen.add(stepId)) return true
            val nextRef = if (followAdvance) st.transitions.advance ?: st.transitions.skipNext
                else st.transitions.skipNext ?: st.transitions.advance
            val next = resolveTransition(sm, nextRef) ?: return false
            stepId = next.second.id
        }
        return false
    }
    suspend fun skipTo(uri: String, uid: String? = null) {
        player.suspendForSwitch()
        command("skip_next", targetFields(uri, uid), targetUri = uri)
    }

    data class QueueEntry(val uri: String, val uid: String?)
    data class ForwardQueue(val current: QueueEntry, val upcoming: List<QueueEntry>)

    /** Reads the queue only after the previous command and its state report have settled. */
    suspend fun jumpForward(steps: Int, queue: () -> ForwardQueue?): Boolean =
        command("skip_next", select = select@{
            val snapshot = queue() ?: return@select null
            val playback = current ?: return@select null
            val state = machine?.states?.getOrNull(stateIndex)?.takeIf { it.id == playback.stateId }
                ?: return@select null
            val uri = playback.track.metadata.uri
            val entries = listOf(snapshot.current) + snapshot.upcoming
            val exact = entries.indices.filter { entries[it].uri == uri &&
                !state.trackUid.isNullOrBlank() && entries[it].uid == state.trackUid }
            val anchor = exact.singleOrNull() ?: entries.indices.singleOrNull { entries[it].uri == uri }
                ?: return@select null
            if (anchor != 0 || !state.trackUid.isNullOrBlank() && snapshot.current.uid != state.trackUid) {
                // The page may still be showing a previous track. Anchor to the native state,
                // and do not use its remaining order unless the next transition agrees as well.
                val nativeNext = resolveTransition(machine, state.transitions.skipNext)?.third ?: return@select null
                if (entries.getOrNull(anchor + 1)?.uri != nativeNext.metadata.uri) return@select null
            }
            val target = entries.getOrNull(anchor + steps) ?: return@select null
            if (!target.uri.startsWith("spotify:track:") && !target.uri.startsWith("spotify:episode:") &&
                !target.uri.startsWith("spotify:chapter:")) return@select null
            if (target.uid.isNullOrBlank() && (snapshot.current.uri == target.uri ||
                    snapshot.upcoming.count { it.uri == target.uri } != 1)) return@select null
            targetFields(target.uri, target.uid)
        })

    private fun targetFields(uri: String, uid: String?) = buildJsonObject {
            putJsonObject("track") {
                put("uri", uri)
                if (!uid.isNullOrBlank()) put("uid", uid)
            }
        }
    /**
     * A seek of the song loaded here. Sent once a load under way is reported (its
     * `before_track_load` answered): the server applies a seek to the state the device last
     * reported, and one sent right after a play, before that report, put the song played before it
     * back (log seen: a mirror's play, its seek 100 ms later, and the account's previous song
     * loaded again at the seek's position, a loop of "the page moved on by itself").
     */
    suspend fun seekTo(positionMs: Long) {
        lock.withLock {}
        command("seek_to", buildJsonObject { put("value", positionMs.toDouble()) })
    }

    /** The engine's clock (the one [Now.atMs] is on). */
    fun clockMs(): Long = env.nowMs()

    /**
     * Waits (at most [timeoutMs]) for a play sent at [sinceMs] ([clockMs]) to be loaded here and
     * reported to the server: [uri] (any song with null) in [now] since then, its load's report
     * answered. True when it was; a seek after it then lands on that song.
     */
    suspend fun awaitLoaded(uri: String?, sinceMs: Long, timeoutMs: Long): Boolean {
        withTimeoutOrNull(timeoutMs) { now.first { it != null && (uri == null || it.uri == uri) && it.atMs >= sinceMs } } ?: return false
        // The load publishes [now] before its report, under the lock: the report is over once the lock is free.
        lock.withLock {}
        return true
    }

    /** The Web Player's previous button: back to 0 past ~3 s, else the previous track (connect capture 2026-10-26). */
    suspend fun previous() {
        val now = env.nowMs()
        val pos = current?.lastPosition ?: 0
        if (pos > 3_000 && now - lastRestartAtMs > 3_000) {
            lastRestartAtMs = now
            seekTo(0)
        } else {
            lastRestartAtMs = 0L
            player.suspendForSwitch()
            command("skip_prev")
        }
    }

    /** Takes the account's playback onto this device (what a page load with a paused session did). */
    suspend fun transfer(restorePaused: String = "pause") {
        val id = env.randomHex(32)
        val t0 = env.nowMs()
        val r = sp.send(
            "POST", "$spclient/connect-state/v1/connect/transfer/from/$deviceId/to/$deviceId", HeaderProfile.PLAYER,
            body = Bodies.transfer(restorePaused, id).toString().encodeToByteArray(), contentType = "application/json",
        )
        lock.withLock { pendingCommands.addLast(SentCommand("transfer", id, t0, env.nowMs() - t0, r.status)) }
    }

    private suspend fun command(
        endpoint: String,
        fields: JsonObject = JsonObject(emptyMap()),
        targetUri: String? = null,
        select: (() -> JsonObject?)? = null,
    ): Boolean {
        commandLock.lock()
        var sent: SentCommand? = null
        try {
            val id = env.randomHex(32)
            var t0 = 0L
            var payload = fields
            val cmd = lock.withLock {
                if (select != null) payload = select() ?: return@withLock null
                val payloadTarget = (payload["track"] as? JsonObject)?.get("uri")
                    ?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { p -> p.isString }?.content }
                    ?: targetUri
                lastCommandEndpoint = if ("track" in payload) "jump" else endpoint
                t0 = env.nowMs()
                SentCommand(endpoint, id, t0, 0, 0, targetUri = payloadTarget).also {
                    pendingCommands.addLast(it)
                    syncPendingSwitchCount()
                }
            }
            if (cmd == null) {
                commandLock.unlock()
                return false
            }
            sent = cmd
            val r = sp.send(
                "POST", "$spclient/connect-state/v1/player/command/from/$deviceId/to/$deviceId", HeaderProfile.PLAYER,
                body = Bodies.command(endpoint, id, payload).toString().encodeToByteArray(), contentType = "application/json",
            )
            cmd.latency = env.nowMs() - t0
            cmd.status = r.status
            lock.withLock {
                if (!cmd.unlocked && cmd in pendingCommands) {
                    val guardJob = scope.launch {
                        delay(COMMAND_ACK_TIMEOUT_MS)
                        lock.withLock {
                            pendingCommands.remove(cmd)
                            syncPendingSwitchCount()
                            releaseCommandLockLocked(cmd)
                        }
                    }
                    cmd.guard = guardJob
                }
            }
            return true
        } catch (t: Throwable) {
            val failed = sent
            if (failed != null) {
                lock.withLock {
                    pendingCommands.remove(failed)
                    syncPendingSwitchCount()
                    releaseCommandLockLocked(failed)
                }
            } else {
                commandLock.unlock()
            }
            throw t
        }
    }

    // ---------------------------------------------------------------- dealer input

    internal suspend fun handleDealerFrame(text: String) {
        val f = EngineJson.decodeFromString(DealerFrame.serializer(), text)
        // The account's cluster changed (a device came, went, took playback, paused): kept as it is now.
        // A payload sent compressed (a string, not an object) is skipped: the next update brings it.
        if (f.type == "message" && f.uri?.startsWith("hm://connect-state/v1/cluster") == true) {
            (f.payloads?.firstOrNull() as? JsonObject)?.let(Cluster::parse)?.let { _cluster.value = it }
            return
        }
        if (f.type != "message" || f.uri != "hm://track-playback/v1/command") return
        for (p in f.payloads.orEmpty()) {
            val cmd = EngineJson.decodeFromJsonElement(TrackPlaybackCommand.serializer(), p.jsonObject)
            lock.withLock {
                when (cmd.type) {
                    "replace_state" -> replaceState(cmd)
                    "set_volume" -> setVolume(cmd)
                }
            }
        }
    }

    private fun sameTrack(a: SmTrack, b: SmTrack): Boolean =
        a.metadata.uri == b.metadata.uri ||
            (!a.metadata.linkedFromUri.isNullOrBlank() && a.metadata.linkedFromUri == b.metadata.uri) ||
            (!b.metadata.linkedFromUri.isNullOrBlank() && b.metadata.linkedFromUri == a.metadata.uri)

    private suspend fun replaceState(cmd: TrackPlaybackCommand) {
        val sm = cmd.stateMachine
        val index = cmd.stateRef?.stateIndex
        if (sm == null || sm.states.isEmpty() || index == null || index !in sm.states.indices) {
            // Playback moved to another device: `state_clear` with no state_ref (connect capture).
            // Remember the song before the state is cleared: the caller needs it to pull playback back.
            val takenUri = current?.track?.metadata?.uri
            val takenPosition = current?.lastPosition ?: 0L
            machineEpoch++
            takeLookahead()
            ackCommand(commandId = cmd.commandId)
            current?.let { finalize(it, "remote", null); player.stop() }
            current = null
            machine = null
            stateIndex = -1
            lastCommandEndpoint = ""
            clearRecentPlayed()
            _playsElsewhere.value = true
            publishNow(null, 0, false)
            _queue.value = null
            emit(EngineEvent.PlaybackTaken(takenUri, takenPosition))
            putState(null, null, false, null, null, "state_clear")
            return
        }
        _playsElsewhere.value = false
        val state = sm.states[index]
        val paused = cmd.stateRef.paused
        val seekTo = cmd.seekTo?.toLong()
        var preloadAfterRefresh = false
        val incomingTrack = sm.tracks.getOrNull(state.track)
        val cmdMatchesPending = cmd.commandId?.let { cid -> pendingCommands.any { it.id == cid } } == true
        val switchCommands = pendingCommands.filter {
            it.type == "play" || it.type == "jump" || it.type == "skip_next" || it.type == "skip_prev"
        }
        val waitingDifferentTarget = switchCommands.any {
            (it.targetUri != null && it.targetUri != incomingTrack?.metadata?.uri) ||
                (cmd.commandId != null && !cmdMatchesPending)
        }
        val cur = current
        val sameTrackPlaying = cur != null && !cur.decoderFailed && incomingTrack != null && sameTrack(incomingTrack, cur.track)
        // A command issued before cur started loading, or an unrequested cluster echo with seekTo=0
        // within the initial 3.5 s, must not tear down the player and restart the song from 0:00.
        val hasNewSwitchForSameTrack = cur != null && switchCommands.any {
            it.sentAt > cur.loadWallMs && (it.targetUri == null || it.targetUri == incomingTrack?.metadata?.uri)
        }
        val explicitSeekPending = pendingCommands.any { it.type == "seek_to" || it.type == "skip_prev" }
        val spuriousEchoSeekZero = seekTo == 0L && cur != null && cur.lastPosition <= 3_500L &&
            !explicitSeekPending && !hasNewSwitchForSameTrack &&
            (cmd.commandId == null || cmd.commandId == cur.loadedCommandId || cmdMatchesPending)
        val initialPos = state.initialPlaybackPosition ?: 0L
        val harmlessInitialPos = initialPos == 0L || (cur != null && kotlin.math.abs(initialPos - cur.lastPosition) <= 3_000L && !hasNewSwitchForSameTrack)
        val noTrackSwitch = switchCommands.isEmpty() || (cur != null && !hasNewSwitchForSameTrack && !waitingDifferentTarget &&
            (cmd.commandId == null || cmd.commandId == cur.loadedCommandId || cmdMatchesPending))
        val passiveSameTrack = sameTrackPlaying &&
            (seekTo == null || spuriousEchoSeekZero) &&
            harmlessInitialPos &&
            (noTrackSwitch || waitingDifferentTarget)
        if (cur != null && cur.stateId != state.id && passiveSameTrack) {
            // Queue / options edits (set_queue, add_to_queue, shuffle) or duplicate start echoes
            // can issue a new state_id for the track already playing; keep playing seamlessly.
            cur.stateId = state.id
            val nextFileId = nextAfter(sm, state, cur.track)?.third
                ?.let { Resolver.chooseFile(it, formatFilter, lowestQuality)?.fileId }
            if (lookahead != null && lookahead?.fileId != nextFileId) {
                takeLookahead()?.cancel()
                cur.preloaded = false
                preloadAfterRefresh = true
            }
        }
        if (cur == null || cur.stateId != state.id) {
            val track = incomingTrack ?: run {
                ackCommand(commandId = cmd.commandId)
                throw EngineException.Protocol("state ${state.id}: no track ${state.track}")
            }
            val outgoing = cur?.let { OutgoingPlayback(it, machine?.id, player.metrics(), env.nowMs(), licences.lastLicenceLatencyMs) }
            val prevTrack = cur?.track ?: lastSkippedFromTrack
            val stepCmd = lastCommandEndpoint.takeIf { it == "skip_next" || it == "skip_prev" }
            if (stepCmd != null &&
                duplicateSkipsInRow < 3 &&
                state.trackProvider != "queue" &&
                state.options?.repeatingTrack != true &&
                isDuplicateRelease(prevTrack, track)
            ) {
                duplicateSkipsInRow++
                lastSkippedFromTrack = prevTrack
                takeLookahead()
                current = null
                machineEpoch++
                machine = sm
                stateIndex = index
                publishQueue(sm, index)
                try {
                    if (cur != null) player.stop()
                } finally {
                    ackCommand(env.nowMs(), cmd.commandId)
                    finalizeOutgoing(outgoing, state.id)
                }
                val file = Resolver.chooseFile(track, formatFilter, lowestQuality)
                if (file != null) {
                    val sub = Bodies.SubState(0, 0, track.metadata.duration, file.bitrate, file.format, file.audioQuality)
                    putState(machine?.id, state.id, paused, sub, cur?.lastPosition, "before_track_load")
                }
                scope.launch {
                    runCatching { command(stepCmd) }
                        .onFailure { emit(EngineEvent.Failure("duplicate skip failed: ${it.message}")) }
                }
                return
            }
            if (lastCommandEndpoint == "skip_prev") {
                cur?.track?.metadata?.uri?.let(recentTrackUris::remove)
                cur?.stateId?.let { id -> machine?.states?.firstOrNull { it.id == id }?.trackUid?.let(recentTrackKeys::remove) }
                recentTrackUris.remove(track.metadata.uri)
                state.trackUid?.let(recentTrackKeys::remove)
            }
            duplicateSkipsInRow = 0
            lastSkippedFromTrack = null
            lastCommandEndpoint = ""
            machineEpoch++
            machine = sm
            stateIndex = index
            publishQueue(sm, index)
            val initial = (state.initialPlaybackPosition ?: 0L).let { pos ->
                if (track.metadata.duration > 0L && pos >= track.metadata.duration) 0L else pos
            }
            val targetPos = (seekTo ?: initial).let { pos ->
                if (sameTrackPlaying && spuriousEchoSeekZero) cur!!.lastPosition else pos
            }
            load(state, track, targetPos, paused, "remote", cur?.lastPosition, outgoing, acknowledgeAtMs = env.nowMs(), acknowledgeCommandId = cmd.commandId)
            return
        }
        if (!waitingDifferentTarget) ackCommand(commandId = cmd.commandId)
        machineEpoch++
        machine = sm
        stateIndex = index
        publishQueue(sm, index)
        var acted = false
        val ignoreEchoSeekZero = seekTo == 0L && cur.lastPosition <= 3_500L && !explicitSeekPending && !hasNewSwitchForSameTrack &&
            (cmd.commandId == null || cmd.commandId == cur.loadedCommandId)
        if (seekTo != null && !ignoreEchoSeekZero) {
            cur.pending = Playback.Pending.Seek(cur.lastPosition)
            player.seekTo(seekTo)
            acted = true
        }
        if (paused != cur.wantPaused) {
            cur.wantPaused = paused
            val confirmed = (cur.pending as? Playback.Pending.Paused)?.position
            if (paused && confirmed != null) {
                cur.pending = null
                timeline.pausedChanged(cur, true, confirmed)
                putState(cur, "pause", confirmed, confirmed, speed = 0)
            } else {
                if (cur.pending !is Playback.Pending.Seek) cur.pending = if (paused) Playback.Pending.Pause else Playback.Pending.Resume
                if (paused) player.pause() else player.resume()
            }
            acted = true
        }
        // Options or queue changed around the same track (shuffle, repeat, add to queue).
        if (!acted) putState(cur, "modify_current_state", cur.lastPosition, cur.lastPosition)
        if (preloadAfterRefresh && cur.started && (config.preloadBeforeEndMs == null || cur.durationMs - cur.lastPosition <= config.preloadBeforeEndMs)) {
            preloadNext(cur)
        }
    }

    private suspend fun setVolume(cmd: TrackPlaybackCommand) {
        volume = (cmd.volume ?: return).toInt().coerceIn(0, 65535)
        player.setVolume(volume)
        sp.send(
            "PUT", "$spclient/track-playback/v1/devices/$deviceId/volume", HeaderProfile.PLAYER,
            body = Bodies.volume(++seq, volume, cmd.commandId ?: "").toString().encodeToByteArray(), contentType = "application/json",
        )
    }

    /**
     * `jssdk_connect_command` once the server's push for our command arrived (ack duration = POST
     * to push). A transfer is sent outside [command] and never receives such a push: it must not
     * sit at the head of [pendingCommands] and swallow the ack of the next command. Doing that
     * left the command lock held until its 2.5 s guard, so a burst of Next taps (each preceded by
     * a transfer when the engine had no song) took seconds per song and looked like a freeze.
     */
    private suspend fun ackCommand(atMs: Long = env.nowMs(), commandId: String? = null) {
        if (commandId != null) {
            val idx = pendingCommands.indexOfFirst { it.id == commandId }
            if (idx < 0) return
            while (pendingCommands.isNotEmpty() && pendingCommands.first().unlocks == false && pendingCommands.first().id != commandId) {
                reportCommand(pendingCommands.removeFirst(), atMs)
            }
            val targetIdx = pendingCommands.indexOfFirst { it.id == commandId }
            if (targetIdx >= 0) {
                reportCommand(pendingCommands.removeAt(targetIdx), atMs)
            }
            syncPendingSwitchCount()
            return
        }
        while (pendingCommands.firstOrNull()?.unlocks == false) reportCommand(pendingCommands.removeFirst(), atMs)
        pendingCommands.removeFirstOrNull()?.let { reportCommand(it, atMs) }
        syncPendingSwitchCount()
    }

    private suspend fun reportCommand(c: SentCommand, atMs: Long) {
        try {
            val msg = Reports.connectCommand(c.type, c.id, atMs - c.sentAt, c.latency, tokens.accessToken().clientId, deviceId, c.status)
            melody(listOf(Bodies.melodyMessage("jssdk_connect_command", msg)), config.harmonyVersion)
        } finally {
            releaseCommandLockLocked(c)
        }
    }

    // ---------------------------------------------------------------- loading and finalizing

    /** [track] comes from the same state machine as [state]: a PUT answer in between may renumber tracks. */
    private var blockedAdUri: String? = null
    private var adStallReported = false

    private fun nextMusicAfter(sm: StateMachine?, state: SmState): Pair<SmState, SmTrack>? {
        if (sm == null) return null
        val repeatAll = state.options?.repeatingContext == true
        val visited = HashSet<String>()
        visited += state.id
        val queue = ArrayDeque<SmState>()
        queue.addLast(state)
        var fallbackMatch: Pair<SmState, SmTrack>? = null
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            val refs = listOfNotNull(cur.transitions.skipNext, cur.transitions.advance, cur.transitions.showNext)
            for (ref in refs) {
                val next = ref.stateIndex?.let { sm.states.getOrNull(it) } ?: continue
                if (ref.endsContext && !repeatAll && next.trackProvider != "autoplay") continue
                if (!visited.add(next.id)) continue
                val candidate = sm.tracks.getOrNull(next.track) ?: continue
                if (isPlayableMusic(candidate)) {
                    if (candidate.metadata.uri !in recentTrackUris) return next to candidate
                    if (repeatAll && fallbackMatch == null) fallbackMatch = next to candidate
                } else if (candidate.contentType == "AD") {
                    queue.addLast(next)
                }
            }
        }
        return fallbackMatch
    }

    private suspend fun load(
        state: SmState,
        track: SmTrack,
        position: Long,
        paused: Boolean,
        reasonStart: String,
        previousPosition: Long?,
        outgoing: OutgoingPlayback? = null,
        acknowledgeAtMs: Long? = null,
        acknowledgeCommandId: String? = null,
        preserveBlockedAdUri: String? = null,
    ) {
        if (track.contentType == "AD") {
            if (blockedAdUri != null && current != null) {
                if (acknowledgeAtMs != null) ackCommand(acknowledgeAtMs, acknowledgeCommandId)
                return
            }
            // No ad request is made and nothing is reported as played (decision of 2026-10-16).
            takeLookahead()
            current = null
            try {
                player.stop()
            } finally {
                if (acknowledgeAtMs != null) ackCommand(acknowledgeAtMs, acknowledgeCommandId)
                finalizeOutgoing(outgoing, state.id)
            }
            if (blockedAdUri != null) {
                val sm = machine
                val nextPair = nextMusicAfter(sm, state)
                if (nextPair != null && sm != null) {
                    val (next, target) = nextPair
                    machineEpoch++
                    stateIndex = sm.states.indexOfFirst { it.id == next.id }
                    load(next, target, 0, paused, "remote", previousPosition, preserveBlockedAdUri = track.metadata.uri)
                } else if (!adStallReported) {
                    adStallReported = true
                    emit(EngineEvent.Failure("ad stalled: no music transition in server queue"))
                }
                return
            }
            blockedAdUri = track.metadata.uri
            adStallReported = false
            emit(EngineEvent.AdBreak(track.metadata.uri, track.metadata.duration))
            scope.launch {
                runCatching { command("skip_next") }.onFailure { err ->
                    val sm = machine
                    val nextPair = nextMusicAfter(sm, state)
                    if (nextPair != null && sm != null) {
                        lock.withLock {
                            machineEpoch++
                            stateIndex = sm.states.indexOfFirst { it.id == nextPair.first.id }
                            load(nextPair.first, nextPair.second, 0, paused, "remote", previousPosition, preserveBlockedAdUri = track.metadata.uri)
                        }
                    } else if (!adStallReported) {
                        adStallReported = true
                        emit(EngineEvent.Failure("ad stalled: ${err.message}"))
                    }
                }
            }
            return
        }
        blockedAdUri = preserveBlockedAdUri
        emit(EngineEvent.TrackLoading(track.metadata.uri, state.id))
        val file = Resolver.chooseFile(track, formatFilter, lowestQuality) ?: throw EngineException.Protocol("no playable file for ${track.metadata.uri}")
        publishNowTrack(track, position, false, buffering = !paused)
        val t0 = env.nowMs()
        val pending = takeLookahead(file.fileId)
        val p = try {
            val media = resolver.cached(file.fileId)
                ?: pending?.await()?.takeIf(resolver::isFresh)?.also(resolver::remember)
                ?: resolver.resolve(track, file)
            val playback = Playback(state.id, track, file, media, position, paused, reasonStart, t0, env.nowMs() - t0, state.trackUid, acknowledgeCommandId)
            current = playback
            rememberPlayed(state, track)
            publishNow(playback, position, false, buffering = !paused)
            publishQueue()
            applySpeedFor(track.metadata.uri, track.contentType)
            player.load(media, position, !paused, licences.channel())
            playback
        } finally {
            pending?.cancel()
            if (acknowledgeAtMs != null) ackCommand(acknowledgeAtMs, acknowledgeCommandId)
            finalizeOutgoing(outgoing, state.id)
        }
        putState(p, "before_track_load", position, previousPosition, speed = 0)
        melody(listOf(Bodies.melodyMessage("jssdk_playback_start", Reports.playbackStart(p, sessionId))), "harmony:${config.sdkVersion}")
        timeline.opened(p, volume)
    }

    private suspend fun finalizeOutgoing(outgoing: OutgoingPlayback?, nextStateId: String) {
        if (outgoing == null) return
        val p = outgoing.playback
        runCatching {
            finalize(
                p, "remote", nextStateId, keepMachine = true, machineId = outgoing.machineId,
                metrics = outgoing.metrics, now = outgoing.nowMs, licenceLatencyMs = outgoing.licenceLatencyMs,
            )
        }.onFailure { emit(EngineEvent.Failure("finalize of ${p.track.metadata.uri}: ${it.message}")) }
    }

    /**
     * End of one track: melody verification + stats, then the `track_data_finalized` PUT (real1 and
     * end-of-track order). [putPosition] is the last position the player reported, 150062 in the
     * PUT while melody said `ms_end_position` 150227 for the same natural end.
     *
     * At a natural end the Web Player sent the next `before_track_load` 10 ms after this PUT with
     * the same `state_machine_id`, i.e. without waiting for its answer, and later reports used the
     * answer to `before_track_load` (end-of-track, 2026-11-10). [keepMachine] does the same.
     */
    private suspend fun finalize(
        p: Playback,
        reasonEnd: String,
        nextPlaybackId: String?,
        putPosition: Long = p.lastPosition,
        keepMachine: Boolean = false,
        machineId: String? = machine?.id,
        metrics: PlaybackMetrics = player.metrics(),
        now: Long = env.nowMs(),
        licenceLatencyMs: Long = licences.lastLicenceLatencyMs,
    ) {
        timeline.position(p, p.lastPosition, if (reasonEnd == "trackdone") 5 else 6)
        melody(
            listOf(
                Bodies.melodyMessage("track_stream_verification", Reports.streamVerification(p, sessionId, nextPlaybackId)),
                Bodies.melodyMessage("jssdk_playback_stats", Reports.playbackStats(p, metrics, sessionId, reasonEnd, licenceLatencyMs, now, config.playbackStrategy)),
            ),
            "harmony:${config.sdkVersion}",
        )
        putState(
            p, "track_data_finalized", putPosition, putPosition,
            stats = Reports.finalizedStats(p, metrics, licenceLatencyMs, now, config.playbackStrategy),
            duration = p.fileDurationMs, applyAnswer = !keepMachine, machineId = machineId,
        )
    }

    // ---------------------------------------------------------------- player input

    private fun publishPlayerEvent(p: Playback?, e: PlayerEvent) {
        if (p == null || current !== p || p.decoderFailed) return
        when (e) {
            is PlayerEvent.Error -> {
                p.decoderFailed = true
                publishNow(null, 0, false)
            }
            is PlayerEvent.Playing -> publishNow(p, e.positionMs, true)
            is PlayerEvent.Paused -> publishNow(p, e.positionMs, false)
            is PlayerEvent.Seeked -> publishNow(p, e.positionMs, _now.value?.playing == true)
            is PlayerEvent.Buffering -> publishNow(p, e.positionMs, false, buffering = true)
            is PlayerEvent.Ended -> publishNow(p, e.positionMs, false)
            else -> {}
        }
    }

    internal suspend fun handlePlayerEvent(e: PlayerEvent) {
        val playback = current
        publishPlayerEvent(playback, e)
        processPlayerEvent(playback, e)
    }

    private suspend fun processPlayerEvent(playback: Playback?, e: PlayerEvent) = lock.withLock {
        val p = current?.takeIf { it === playback } ?: return@withLock
        when (e) {
            is PlayerEvent.Loaded -> p.durationMs = e.durationMs
            is PlayerEvent.Playing -> {
                p.advanceTo(e.positionMs)
                p.playing = true
                p.countedFrom = e.positionMs
                if (p.pending is Playback.Pending.Paused) p.pending = null
                if (p.firstPlayWallMs == 0L) {
                    p.firstPlayWallMs = env.nowMs()
                    timeline.firstPlay(p, e.positionMs)
                    // The timeline went out right after the next track's first audio following a
                    // natural end, and 120 s after that (end-of-track: +0.45 s, then +120 s).
                    if (flushOnFirstPlay) { flushOnFirstPlay = false; flushTimeline() }
                }
                if (p.pending == Playback.Pending.Resume) {
                    p.pending = null
                    // Before `started_playing` the first audio is reported by that one instead.
                    if (p.started) {
                        timeline.pausedChanged(p, false, e.positionMs)
                        putState(p, "resume", e.positionMs, e.positionMs)
                    }
                }
                progress(p, e.positionMs)
            }
            is PlayerEvent.Position -> {
                p.advanceTo(e.positionMs)
                progress(p, e.positionMs)
            }
            is PlayerEvent.Buffering -> p.advanceTo(e.positionMs)
            is PlayerEvent.Paused -> {
                p.advanceTo(e.positionMs)
                p.playing = false
                p.countedFrom = null
                when (p.pending) {
                    Playback.Pending.Pause -> {
                        p.pending = null
                        timeline.pausedChanged(p, true, e.positionMs)
                        putState(p, "pause", e.positionMs, e.positionMs, speed = 0)
                    }
                    null, is Playback.Pending.Paused -> p.pending = Playback.Pending.Paused(e.positionMs)
                    else -> {}
                }
            }
            is PlayerEvent.Seeked -> {
                val from = (p.pending as? Playback.Pending.Seek)?.from ?: p.lastPosition
                p.pending = null
                if (e.positionMs < from) p.seekBack++ else p.seekForward++
                p.lastPosition = e.positionMs
                p.countedFrom = if (p.playing) e.positionMs else null
                timeline.seek(p, from, e.positionMs)
                putState(p, "seek", e.positionMs, from, speed = if (p.playing) 1 else 0)
            }
            is PlayerEvent.Ended -> {
                val shown = p.lastPosition
                // Played time runs to the file's end: ms_played 29475 = 150227 - 120752 (end-of-track)
                // and 151238 = 153889 - 2651 (real1), although the last position report was earlier.
                // A player whose measured duration overshoots the file's (150274) is clamped to it.
                val end = if (p.fileDurationMs in shown..e.positionMs) p.fileDurationMs else e.positionMs
                p.advanceTo(end)
                p.playing = false
                trackEnded(p, shown)
            }
            is PlayerEvent.Error -> emit(EngineEvent.Failure("player: ${e.message} at ${e.positionMs} ms"))
        }
        if (timeline.lastFlushMs == 0L) timeline.lastFlushMs = env.nowMs()
        if (env.nowMs() - timeline.lastFlushMs >= 120_000) flushTimeline()
    }

    /** `started_playing` after ~1 s of real audio, `played_threshold_reached` at `ms_played_until_update`. */
    private suspend fun progress(p: Playback, position: Long) {
        if (p.playing) timeline.tick(p, position)
        if (!p.started && p.msPlayed >= STARTED_AFTER_MS) {
            p.started = true
            putState(p, "started_playing", position, position)
            if (config.preloadBeforeEndMs == null) preloadNext(p)
        }
        if (p.started && !p.thresholdSent && p.msPlayed >= p.track.msPlayedUntilUpdate) {
            p.thresholdSent = true
            putState(p, "played_threshold_reached", position, position)
        }
        val lead = config.preloadBeforeEndMs
        if (lead != null && p.started && p.durationMs - position <= lead) preloadNext(p)
    }

    private fun isDuplicateRelease(a: SmTrack?, b: SmTrack?): Boolean {
        if (a == null || b == null) return false
        if (a.contentType == "AD" || b.contentType == "AD") return false
        val ma = a.metadata
        val mb = b.metadata
        if (!ma.uri.startsWith("spotify:track:") || !mb.uri.startsWith("spotify:track:") || ma.uri == mb.uri) return false
        val na = ma.name?.trim()?.lowercase().orEmpty()
        val nb = mb.name?.trim()?.lowercase().orEmpty()
        if (na.isEmpty() || na != nb) return false
        if (ma.duration <= 0L || mb.duration <= 0L || kotlin.math.abs(ma.duration - mb.duration) > 2_500L) return false
        val aa = ma.authors.mapNotNull { it.uri?.takeIf(String::isNotBlank) ?: it.name?.trim()?.lowercase()?.takeIf(String::isNotBlank) }.toSet()
        val ab = mb.authors.mapNotNull { it.uri?.takeIf(String::isNotBlank) ?: it.name?.trim()?.lowercase()?.takeIf(String::isNotBlank) }.toSet()
        return aa.isEmpty() || ab.isEmpty() || aa.intersect(ab).isNotEmpty()
    }

    private fun resolveTransition(sm: StateMachine?, ref: StateIndexRef?): Triple<StateIndexRef, SmState, SmTrack>? {
        if (sm == null || ref == null) return null
        val st = ref.stateIndex?.let { sm.states.getOrNull(it) } ?: return null
        val tr = sm.tracks.getOrNull(st.track) ?: return null
        return Triple(ref, st, tr)
    }

    private fun isPlayableMusic(tr: SmTrack): Boolean =
        tr.contentType != "AD" &&
            (tr.metadata.uri.startsWith("spotify:track:") ||
                tr.metadata.uri.startsWith("spotify:episode:") ||
                tr.metadata.uri.startsWith("spotify:chapter:"))

    private fun shouldBreakToShowNext(
        sm: StateMachine,
        state: SmState,
        candidate: Triple<StateIndexRef, SmState, SmTrack>,
        show: Triple<StateIndexRef, SmState, SmTrack>,
        followAdvance: Boolean,
    ): Boolean {
        if (state.options?.repeatingTrack == true) return false
        if (candidate.second.trackProvider == "queue") return false
        if (!isPlayableMusic(show.third)) return false
        if (candidate.second.id == show.second.id) return false
        val repeatAll = state.options?.repeatingContext == true
        if (candidate.first.endsContext && !repeatAll && candidate.second.trackProvider != "autoplay" &&
            !show.first.endsContext && show.third.metadata.uri !in recentTrackUris) return true
        if (isShortCycle(sm, state.id, candidate.second.id, show.third.metadata.uri, followAdvance)) return true
        if (!repeatAll && candidate.third.metadata.uri in recentTrackUris && show.third.metadata.uri !in recentTrackUris) return true
        return false
    }

    private fun nextAfter(sm: StateMachine?, state: SmState?, currentTrack: SmTrack? = null): Triple<StateIndexRef, SmState, SmTrack>? {
        if (sm == null || state == null) return null
        val repeatOne = state.options?.repeatingTrack == true
        val repeatAll = state.options?.repeatingContext == true
        val adv = resolveTransition(sm, state.transitions.advance)
        val skip = resolveTransition(sm, state.transitions.skipNext)
        val show = resolveTransition(sm, state.transitions.showNext)
        fun endsWithoutAdvance(t: Triple<StateIndexRef, SmState, SmTrack>) =
            t.first.endsContext && !repeatOne && !repeatAll && t.second.trackProvider != "autoplay" &&
                (t.first.paused || t.third.metadata.uri in recentTrackUris)
        fun isSelfLoop(t: Triple<StateIndexRef, SmState, SmTrack>) =
            !repeatOne && t.second.id == state.id
        if (adv != null && adv.third.contentType != "AD" && (repeatOne || adv.second.trackProvider == "queue" || !isDuplicateRelease(currentTrack, adv.third))) {
            if (show != null && shouldBreakToShowNext(sm, state, adv, show, followAdvance = true)) return show
            if (!endsWithoutAdvance(adv) && !isSelfLoop(adv)) return adv
            if (show != null && isPlayableMusic(show.third) && !endsWithoutAdvance(show) && !isSelfLoop(show) && show.third.metadata.uri !in recentTrackUris) return show
            if (skip != null && isPlayableMusic(skip.third) && !endsWithoutAdvance(skip) && !isSelfLoop(skip)) return skip
            return null
        }
        if (skip != null && skip.third.contentType != "AD" && (repeatOne || skip.second.trackProvider == "queue" || !isDuplicateRelease(currentTrack, skip.third))) {
            if (show != null && shouldBreakToShowNext(sm, state, skip, show, followAdvance = false)) return show
            if (!endsWithoutAdvance(skip) && !isSelfLoop(skip)) return skip
            if (show != null && isPlayableMusic(show.third) && !endsWithoutAdvance(show) && !isSelfLoop(show) && show.third.metadata.uri !in recentTrackUris) return show
            return null
        }
        if (show != null && isPlayableMusic(show.third) && !endsWithoutAdvance(show) && !isSelfLoop(show)) return show
        if (adv != null && adv.third.contentType != "AD" && !endsWithoutAdvance(adv) && !isSelfLoop(adv)) return adv
        if (skip != null && skip.third.contentType != "AD" && !endsWithoutAdvance(skip) && !isSelfLoop(skip)) return skip
        return null
    }

    /** The natural end: finalize, then follow `advance` of the current state like the Web Player. */
    private suspend fun trackEnded(p: Playback, shownPosition: Long) {
        val sm = machine
        val state = sm?.states?.getOrNull(stateIndex)?.takeIf { it.id == p.stateId } ?: sm?.states?.firstOrNull { it.id == p.stateId }
        val resolved = nextAfter(sm, state, p.track)
        val next = resolved?.first
        val nextState = resolved?.second
        val nextTrack = resolved?.third
        finalize(p, "trackdone", nextState?.id, shownPosition, keepMachine = true)
        current = null
        machineEpoch++
        if (next == null || nextState == null || nextTrack == null) {
            takeLookahead()
            player.stop()
            _queue.value = null
            emit(EngineEvent.ContextEnded(p.track.metadata.uri, p.track.metadata.contextUri))
            return
        }
        stateIndex = machine?.states?.indexOfFirst { it.id == nextState.id } ?: -1
        publishQueue()
        if (state?.options?.repeatingTrack != true && nextState.trackProvider != "queue" && isDuplicateRelease(p.track, nextTrack)) {
            takeLookahead()
            player.stop()
            duplicateSkipsInRow = 1
            lastSkippedFromTrack = p.track
            val file = Resolver.chooseFile(nextTrack, formatFilter, lowestQuality)
            if (file != null) {
                val sub = Bodies.SubState(0, 0, nextTrack.metadata.duration, file.bitrate, file.format, file.audioQuality)
                putState(machine?.id, nextState.id, next.paused, sub, shownPosition, "before_track_load")
            }
            scope.launch {
                runCatching { command("skip_next") }
                    .onFailure { emit(EngineEvent.Failure("duplicate advance skip failed: ${it.message}")) }
            }
            return
        }
        flushOnFirstPlay = true
        load(nextState, nextTrack, nextState.initialPlaybackPosition ?: 0, next.paused, "trackdone", shownPosition)
    }

    /** Resolves and licenses the track `advance` (else `skip_next`) leads to, so a skip starts at once. */
    private fun preloadNext(p: Playback) {
        if (p.preloaded) return
        p.preloaded = true
        val sm = machine ?: return
        val state = sm.states.firstOrNull { it.id == p.stateId } ?: return
        val resolved = nextAfter(sm, state, p.track) ?: return
        val track = resolved.third.takeIf {
            it.contentType != "AD" && (state.options?.repeatingTrack == true || resolved.second.trackProvider == "queue" || !isDuplicateRelease(p.track, it))
        } ?: return
        val file = Resolver.chooseFile(track, formatFilter, lowestQuality) ?: return
        val cached = resolver.cached(file.fileId)
        val pending = Lookahead(file.fileId, scope.async {
            try {
                cached ?: resolver.fetch(track, file)
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                emit(EngineEvent.Failure("preload: ${e.message}"))
                null
            }
        })
        lookahead = pending
        pending.prepare = scope.launch {
            val media = pending.media.await() ?: return@launch
            lock.withLock {
                if (lookahead !== pending || current !== p) return@withLock
                resolver.remember(media)
                try {
                    player.preload(media, licences.channel())
                    emit(EngineEvent.Preloaded(track.metadata.uri))
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    emit(EngineEvent.Failure("preload: ${e.message}"))
                }
            }
        }
    }

    // ---------------------------------------------------------------- sending

    private suspend fun putState(
        p: Playback, debugSource: String, position: Long, previousPosition: Long?, speed: Int? = null,
        stats: JsonObject? = null, duration: Long = p.durationMs, applyAnswer: Boolean = true,
        machineId: String? = machine?.id,
    ) {
        val s = speed ?: if (p.wantPaused) 0 else 1
        val sub = Bodies.SubState(s, position, duration, p.file.bitrate, p.file.format, p.file.audioQuality)
        putState(machineId, p.stateId, p.wantPaused, sub, previousPosition, debugSource, stats, applyAnswer)
    }

    private suspend fun putState(
        machineId: String?, stateId: String?, paused: Boolean, sub: Bodies.SubState?, previousPosition: Long?,
        debugSource: String, stats: JsonObject? = null, applyAnswer: Boolean = true,
    ) {
        val startEpoch = machineEpoch
        val body = Bodies.state(++seq, machineId, stateId, paused, sub, previousPosition, debugSource, stats)
        val r = try {
            sp.send(
                "PUT", "$spclient/track-playback/v1/devices/$deviceId/state", HeaderProfile.PLAYER,
                body = body.toString().encodeToByteArray(), contentType = "application/json",
            )
        } catch (e: EngineException.HttpStatus) {
            if (e.status in 400..499 && e.status != 401 && e.status != 429) {
                emit(EngineEvent.Failure("state $debugSource refused (${e.status}): ${e.body.take(160)}"))
                return
            }
            throw e
        }
        emit(EngineEvent.StateReported(debugSource, sub?.position))
        if (!applyAnswer) return
        val next = runCatching { EngineJson.decodeFromString(PutStateResponse.serializer(), r.text()) }.getOrNull() ?: return
        val sm = next.stateMachine ?: return
        if (machineEpoch != startEpoch) return
        if (current != null && stateId != null && current?.stateId != stateId) return
        machine = sm
        stateIndex = stateId?.let { id -> sm.states.indexOfFirst { it.id == id }.takeIf { it >= 0 } }
            ?: next.updatedStateRef?.stateIndex
            ?: -1
        publishQueue(sm, stateIndex)
    }

    private suspend fun melody(messages: List<JsonObject>, sdkId: String) {
        sp.send(
            "POST", "$spclient/melody/v1/msg/batch", HeaderProfile.AUTH,
            body = Bodies.melodyBatch(messages, sdkId, config).toString().encodeToByteArray(),
            contentType = "text/plain;charset=UTF-8",
        )
    }

    private suspend fun flushTimeline() {
        val msg = timeline.drain() ?: return
        melody(listOf(Bodies.melodyMessage("media_playback_event_v2", msg)), config.harmonyVersion)
    }

    internal val currentMachineId get() = machine?.id
    internal val seqNum get() = seq

    companion object {
        const val STARTED_AFTER_MS = 1_000L
        private const val COMMAND_ACK_TIMEOUT_MS = 2_500L
        private const val MAX_CYCLE_STEPS = 16
        private const val RECENT_HISTORY_MAX = 64
    }
}
