package app.myspoti.wear

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import app.myspoti.engine.AccessToken
import app.myspoti.engine.ClientToken
import app.myspoti.engine.EngineConfig
import app.myspoti.engine.TokenSource
import app.myspoti.pass.PassInvite
import app.myspoti.pass.PassLink
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Base64
import kotlin.coroutines.resume

/** One word (or syllable) timestamp for karaoke-style lyrics on the watch. */
class WatchLyricWord(val startMs: Long, val endMs: Long, val text: String)

/** Mobile/Spotify lyrics card palette ints (ARGB). */
class WatchLyricsColors(val background: Int, val text: Int, val highlight: Int)

/** A single line of lyrics shown on the watch, with optional word-level timings. */
class WatchLyricLine(val timeMs: Long, val text: String, val words: List<WatchLyricWord> = emptyList())

/** Lyrics for the active track, either from the phone bridge or a watch extension. */
class WatchLyrics(
    val synced: Boolean,
    val lines: List<WatchLyricLine>,
    val provider: String = "",
    val colors: WatchLyricsColors? = null,
)

/** A playlist (or Liked Songs) of the account, as the phone lists it for the watch. */
class WatchList(val uri: String, val name: String, val subtitle: String, val cover: String? = null)

/**
 * The phone's app: asked over the Wearable Data Layer (the link between the user's own phone and
 * watch: Bluetooth, the Wi-Fi or Google's servers), else straight over the Wi-Fi ([PassLink], with
 * the secret the phone gave over the Data Layer; the phone found again by its NSD announce when
 * its address changed). The watch has no browser to sign in with: the session is the phone's,
 * kept sealed on the watch ([WatchStore]) so a restart of the app needs no phone while it lasts.
 */
class PhoneLink(private val context: Context) : TokenSource {
    private val store = WatchStore(context)

    private suspend fun ask(path: String, body: String = ""): String = companionFallback(
        layer = { withTimeout(ASK_MS) { askLayer(path, body) }.also { Log.d(TAG, "watch link: $path via Data Layer") } },
        lan = { askLan(path, body).also { Log.d(TAG, "watch link: $path via Wi-Fi") } },
    )

    private suspend fun phoneNode() = Wearable.getNodeClient(context).connectedNodes.await().let { nodes ->
        nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull() ?: error("no phone connected")
    }

    private suspend fun askLayer(path: String, body: String): String {
        val answer = Wearable.getMessageClient(context).sendRequest(phoneNode().id, path, body.encodeToByteArray()).await()
        return answer.decodeToString().checkedAnswer()
    }

    private fun String.checkedAnswer() = also { if (it.startsWith("error:")) error(it.removePrefix("error:").trim()) }

    /** The phone over the Wi-Fi: at its last address, else where its announce says it is now. */
    private suspend fun askLan(path: String, body: String): String = withContext(Dispatchers.IO) {
        val link = store.secret(LINK)?.let { Json.parseToJsonElement(it).jsonObject } ?: throw IllegalStateException("no Wi-Fi link yet")
        val secret = Base64.getUrlDecoder().decode(link.text("secret"))
        val port = link.text("port").toIntOrNull() ?: 0
        fun at(host: String, p: Int) = PassLink.ask(host, p, secret, path, body).also { if (it.startsWith("error:")) throw IllegalStateException(it.removePrefix("error:").trim()) }
        val last = link.text("host")
        runCatching { if (last.isNotBlank() && port > 0) return@withContext at(last, port) }
        val found = find(link.text("id")) ?: throw IllegalStateException("the phone is not on this network")
        store.putSecret(LINK, JsonObject(link + mapOf("host" to kotlinx.serialization.json.JsonPrimitive(found.first), "port" to kotlinx.serialization.json.JsonPrimitive(found.second.toString()))).toString())
        at(found.first, found.second)
    }

    /** The phone's announce on this network (`Orpheon-<id>`): its address and port, or null within a few seconds. */
    private suspend fun find(id: String): Pair<String, Int>? {
        if (id.isBlank()) return null
        val nsd = context.getSystemService(NsdManager::class.java) ?: return null
        return withTimeoutOrNull(FIND_MS) {
            suspendCancellableCoroutine { cont ->
                val listener = object : NsdManager.DiscoveryListener {
                    override fun onServiceFound(info: NsdServiceInfo) {
                        if (info.serviceName != "Potify-$id" && info.serviceName != "Revera-$id" && info.serviceName != "Orpheon-$id") return
                        @Suppress("DEPRECATION")
                        nsd.resolveService(info, object : NsdManager.ResolveListener {
                            override fun onServiceResolved(r: NsdServiceInfo) {
                                @Suppress("DEPRECATION") val host = r.host?.hostAddress
                                if (host != null && cont.isActive) cont.resume(host to r.port)
                            }
                            override fun onResolveFailed(r: NsdServiceInfo, code: Int) {}
                        })
                    }
                    override fun onDiscoveryStarted(type: String) {}
                    override fun onDiscoveryStopped(type: String) {}
                    override fun onServiceLost(info: NsdServiceInfo) {}
                    override fun onStartDiscoveryFailed(type: String, code: Int) { if (cont.isActive) cont.resume(null) }
                    override fun onStopDiscoveryFailed(type: String, code: Int) {}
                }
                nsd.discoverServices("_potify._tcp", NsdManager.PROTOCOL_DNS_SD, listener)
                cont.invokeOnCancellation { runCatching { nsd.stopServiceDiscovery(listener) } }
            }
        }
    }

    /** The session, asked again once its web token is about to end or after a refusal ([fresh]). */
    private suspend fun session(fresh: Boolean = false): JsonObject = lock.withLock {
        val now = System.currentTimeMillis()
        if (!fresh) {
            cached?.takeIf { now < it.expires() - EARLY_MS }?.let { return it }
            store.secret(SESSION_FILE)?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
                ?.takeIf { now < it.expires() - EARLY_MS }?.let { cached = it; return it }
        }
        val read = Json.parseToJsonElement(ask(SESSION, if (fresh) "fresh" else "")).jsonObject
        // The Wi-Fi link's secret and where the phone is, kept apart from the session.
        if (read.text("lanSecret").isNotBlank()) store.putSecret(LINK, JsonObject(mapOf(
            "secret" to read["lanSecret"]!!, "port" to kotlinx.serialization.json.JsonPrimitive(read.text("lanPort")),
            "id" to (read["lanId"] ?: kotlinx.serialization.json.JsonPrimitive("")), "host" to (read["lanHost"] ?: kotlinx.serialization.json.JsonPrimitive("")),
        )).toString())
        val session = JsonObject(read.filterKeys { !it.startsWith("lan") })
        store.putSecret(SESSION_FILE, session.toString())
        cached = session
        session
    }

    /** True when at least one phone node is currently reachable over Wearable Data Layer. */
    suspend fun hasConnectedNode(): Boolean = runCatching {
        withTimeoutOrNull(2_000L) {
            Wearable.getNodeClient(context).connectedNodes.await().isNotEmpty()
        } == true
    }.getOrDefault(false)

    /** The last paired phone IP over Wi-Fi, or empty when none has been paired yet. */
    fun lastLanHost(): String = runCatching {
        store.secret(LINK)?.let { Json.parseToJsonElement(it).jsonObject.text("host") }.orEmpty()
    }.getOrDefault("")

    /**
     * Pairs directly with the phone's temporary `WatchLan` pairing endpoint over local Wi-Fi using
     * a 6-digit PIN — works even when Google's Wear OS companion app is unavailable or signing keys differ.
     */
    suspend fun pairOverWifi(address: String, code: String) = withContext(Dispatchers.IO) {
        val cleanAddr = address.trim()
        val host = cleanAddr.substringBefore(':').trim()
        val port = cleanAddr.substringAfter(':', "").trim().toIntOrNull() ?: DEFAULT_PAIR_PORT
        require(PassInvite.isPrivate(host)) { "Enter a local Wi-Fi IP (e.g. 192.168.x.x)" }
        require(port in 1..65535) { "Invalid port" }
        val pin = code.filter { it.isDigit() }
        require(pin.length == 6) { "Enter the 6-digit code" }

        val line = Socket().use { s ->
            s.connect(InetSocketAddress(host, port), 5_000)
            s.soTimeout = 10_000
            val req = buildJsonObject { put("code", pin) }.toString() + "\n"
            s.getOutputStream().apply { write(req.encodeToByteArray()); flush() }
            BufferedReader(InputStreamReader(s.getInputStream())).readLine()
                ?: error("No reply from phone")
        }
        val obj = Json.parseToJsonElement(line).jsonObject
        val err = obj.text("error")
        if (err.isNotBlank()) error(err)
        val secret = obj.text("lanSecret")
        val lanPort = obj["lanPort"]?.jsonPrimitive?.content?.toIntOrNull() ?: obj["lanPort"]?.jsonPrimitive?.longOrNull?.toInt() ?: 0
        require(secret.isNotBlank() && lanPort > 0) { "Incomplete pairing reply" }
        store.putSecret(
            LINK,
            buildJsonObject {
                put("secret", secret)
                put("port", lanPort.toString())
                put("id", obj.text("lanId"))
                put("host", host)
            }.toString(),
        )
        cached = null
        refreshSession()
    }

    /** The session read (from the phone, or kept here): it also says whether the listen mirror is on. */
    suspend fun refreshSession() { session() }

    private fun JsonObject.expires() = this["accessExpiresAtMs"]?.jsonPrimitive?.long ?: 0L
    private fun JsonObject.text(key: String) = this[key]?.jsonPrimitive?.content.orEmpty()

    override suspend fun accessToken(forceRefresh: Boolean): AccessToken =
        session(forceRefresh).let { AccessToken(it.text("accessToken"), it.expires(), it.text("clientId")) }

    override suspend fun clientToken(): ClientToken = session().let { ClientToken(it.text("clientToken"), it.text("clientDeviceId")) }

    /** The identity the phone's install already shows the service: the watch's engine presents the same. */
    suspend fun config(): EngineConfig = session().let { s ->
        EngineConfig(
            appVersion = s.text("appVersion"), browserName = "Chrome", browserVersion = s.text("browserVersion"), os = "linux",
            userAgent = s.text("userAgent"), acceptLanguage = s.text("acceptLanguage"),
            clientHints = linkedMapOf("sec-ch-ua" to s.text("secChUa"), "sec-ch-ua-mobile" to "?0", "sec-ch-ua-platform" to "\"Linux\""),
        )
    }

    /** The playlists, from the phone; the last ones read when it is not there. */
    suspend fun library(): List<WatchList> {
        val text = runCatching { ask(LIBRARY).also { store.put("library", it) } }.getOrElse { e -> store.get("library") ?: throw e }
        return Json.parseToJsonElement(text).jsonArray.map { e ->
            e.jsonObject.let { WatchList(it.text("uri"), it.text("name"), it.text("subtitle"), it.text("cover").ifBlank { null }) }
        }
    }

    /** Saves or removes [uri] in the user's Spotify library via the phone. */
    suspend fun setSaved(uri: String, saved: Boolean) {
        ask(LIKE, "${if (saved) "+" else "-"}$uri")
    }

    /** Checks whether [uri] is currently saved in the user's Spotify library. */
    suspend fun isSaved(uri: String): Boolean {
        if (!uri.startsWith("spotify:track:")) return false
        return ask(LIKED, uri).trim() == "true"
    }

    /** Fetches lyrics for [t] from the phone (cached locally on the watch once found). */
    suspend fun lyrics(t: WatchTrack): WatchLyrics? {
        val key = "lyrics-${t.uri.substringAfterLast(':').ifBlank { t.name }}"
        val raw = runCatching {
            val req = buildJsonObject {
                put("id", t.uri.substringAfterLast(':'))
                put("title", t.name)
                put("artist", t.artists.firstOrNull().orEmpty())
                put("album", t.album)
                put("durationMs", t.durationMs)
            }.toString()
            ask(LYRICS, req).also { resp ->
                if (resp.contains("\"lines\"")) store.put(key, resp)
            }
        }.getOrElse { store.get(key) ?: return null }
        return parseLyrics(raw)
    }

    private fun parseLyrics(raw: String): WatchLyrics? = runCatching {
        val o = Json.parseToJsonElement(raw).jsonObject
        val arr = o["lines"]?.jsonArray ?: return null
        val lines = arr.mapNotNull { el ->
            val lo = el.jsonObject
            val text = lo.text("text")
            val words = lo["words"]?.jsonArray?.mapNotNull { wel ->
                val wo = wel.jsonObject
                val wt = wo.text("text")
                if (wt.isEmpty()) null
                else WatchLyricWord(
                    wo["startMs"]?.jsonPrimitive?.longOrNull ?: 0L,
                    wo["endMs"]?.jsonPrimitive?.longOrNull ?: 0L,
                    wt,
                )
            }.orEmpty()
            WatchLyricLine(lo["timeMs"]?.jsonPrimitive?.longOrNull ?: 0L, text, words)
        }
        if (lines.none { it.text.isNotBlank() }) return null
        val colors = o["colors"]?.jsonObject?.let { co ->
            val bg = co["background"]?.jsonPrimitive?.longOrNull?.toInt()
            val tx = co["text"]?.jsonPrimitive?.longOrNull?.toInt()
            val hi = co["highlight"]?.jsonPrimitive?.longOrNull?.toInt()
            if (bg != null && tx != null && hi != null) WatchLyricsColors(bg, tx, hi) else null
        }
        WatchLyrics(
            synced = o["synced"]?.jsonPrimitive?.booleanOrNull == true,
            lines = lines,
            provider = o.text("provider"),
            colors = colors,
        )
    }.getOrNull()

    /** The songs of the list [uri], from the phone; the last ones read when it is not there. */
    suspend fun tracks(uri: String): List<WatchTrack> {
        val text = runCatching { ask(TRACKS, uri).also { store.put("tracks-$uri", it) } }.getOrElse { e -> store.get("tracks-$uri") ?: throw e }
        return Json.parseToJsonElement(text).jsonArray.map { e ->
            val o = e.jsonObject
            WatchTrack(o.text("uri"), o.text("name"), o["artists"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty(), o.text("album"),
                o["durationMs"]?.jsonPrimitive?.long ?: 0L, o.text("cover").ifBlank { null })
        }
    }

    /**
     * What the watch plays from its extensions, told to the phone ([body]: the song and its state, or
     * `{"stopped":true}`): with "Count extension plays" on there, the phone's account plays it unheard.
     */
    suspend fun listen(body: String) { askLan(LISTEN, body) } // The phone only dispatches this path on LAN.

    /** The phone's extensions (packages and state, as the pass carries them): through a Data Layer channel, else the Wi-Fi. */
    suspend fun extensions(): String = companionFallback(
        layer = { extensionsLayer().checkedAnswer().also { Log.d(TAG, "watch link: $EXTENSIONS via Data Layer") } },
        lan = { askLan(EXTENSIONS, "").also { Log.d(TAG, "watch link: $EXTENSIONS via Wi-Fi") } },
    )

    private suspend fun extensionsLayer(): String {
        val client = Wearable.getChannelClient(context)
        val channel = withTimeout(ASK_MS) { client.openChannel(phoneNode().id, EXTENSIONS).await() }
        return try {
            withTimeout(EXTENSIONS_MS) { withContext(Dispatchers.IO) { client.getInputStream(channel).await().use { it.readBytes().decodeToString() } } }
        } finally { client.close(channel) }
    }

    companion object {
        const val SESSION = "/orpheon/session"
        const val LIBRARY = "/orpheon/library"
        const val TRACKS = "/orpheon/tracks"
        const val EXTENSIONS = "/orpheon/extensions"
        const val LISTEN = "/orpheon/listen"
        const val LIKE = "/orpheon/like"
        const val LIKED = "/orpheon/liked"
        const val LYRICS = "/orpheon/lyrics"
        const val DEFAULT_PAIR_PORT = 47923
        private const val TAG = "Potify"
        private const val SESSION_FILE = "session"
        private const val LINK = "link"
        private const val ASK_MS = 30_000L // Allow for the phone's 25-second reply deadline.
        private const val FIND_MS = 5_000L
        private const val EXTENSIONS_MS = 60_000L
        private const val EARLY_MS = 60_000L
        // One session for the whole app: the engine and the screens share it.
        private val lock = Mutex()
        @Volatile private var cached: JsonObject? = null
        /**
         * The phone's "Count extension plays on your account" (Spotify chosen), as the last session
         * read said: the watch's own listen mirror ([WatchSync]) runs only with it.
         */
        val listenSync: Boolean get() = cached?.get("listenSync")?.jsonPrimitive?.content == "true"
    }
}

/** A song of a list, as the phone gives it for the watch's extensions. */
class WatchTrack(val uri: String, val name: String, val artists: List<String>, val album: String, val durationMs: Long, val cover: String?)
