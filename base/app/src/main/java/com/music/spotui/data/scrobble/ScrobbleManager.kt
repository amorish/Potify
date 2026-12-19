package com.music.spotui.data.scrobble

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.myspoti.engine.BuildConfig
import com.music.spotui.data.local.ListenHistory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.TreeMap
import java.util.concurrent.TimeUnit

/**
 * Opt-in local-queue scrobbler for **ListenBrainz** (API v1) and **Last.fm** (API 2.0).
 *
 * - Never scrobbles to stats.fm (no public third-party API).
 * - Uses `submission_client = "Audioaura"` and keeps all tokens/keys exclusively in [ScrobbleSecretStore].
 * - Queue persists only track metadata (no credentials) so offline listens retry cleanly later.
 */
object ScrobbleManager {
    const val SUBMISSION_CLIENT = "Audioaura"
    private const val LB_SUBMIT_URL = "https://api.listenbrainz.org/1/submit-listens"
    private const val LB_VALIDATE_URL = "https://api.listenbrainz.org/1/validate-token"
    private const val LASTFM_URL = "https://ws.audioscrobbler.com/2.0/"
    private const val PREFS = "audioaura_scrobble_prefs"
    private const val K_LB_ON = "lb_enabled"
    private const val K_LASTFM_ON = "lastfm_enabled"
    private const val K_INCLUDE_YT = "include_youtube"
    private const val K_INCLUDE_OFFLINE = "include_offline"
    private const val K_PROFILE_CARD = "profile_stats_visible"
    private const val MAX_QUEUE = 500

    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueLock = Any()
    private var queueFile: File? = null

    var listenBrainzEnabled by mutableStateOf(false)
        private set
    var lastFmEnabled by mutableStateOf(false)
        private set
    var includeYouTube by mutableStateOf(true)
        private set
    var includeOffline by mutableStateOf(true)
        private set
    var profileStatsVisible by mutableStateOf(true)
        private set
    var pendingCount by mutableIntStateOf(0)
        private set
    var lastStatusMessage by mutableStateOf("")
        private set

    data class PendingScrobble(
        val atSec: Long,
        val title: String,
        val artist: String,
        val album: String,
        val durationSec: Long,
        val sendLb: Boolean,
        val sendLastFm: Boolean,
    )

    fun init(context: Context) {
        val ctx = context.applicationContext
        ScrobbleSecretStore.init(ctx)
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        listenBrainzEnabled = p.getBoolean(K_LB_ON, false)
        lastFmEnabled = p.getBoolean(K_LASTFM_ON, false)
        includeYouTube = p.getBoolean(K_INCLUDE_YT, true)
        includeOffline = p.getBoolean(K_INCLUDE_OFFLINE, true)
        profileStatsVisible = p.getBoolean(K_PROFILE_CARD, true)
        queueFile = File(ctx.filesDir, "audioaura_scrobble_queue.json")
        pendingCount = readQueue().size
        ListenHistory.onListenRecorded = { listen -> onListenRecorded(listen) }
    }

    fun setListenBrainzEnabled(context: Context, on: Boolean) {
        listenBrainzEnabled = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(K_LB_ON, on).apply()
    }

    fun setLastFmEnabled(context: Context, on: Boolean) {
        lastFmEnabled = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(K_LASTFM_ON, on).apply()
    }

    fun setIncludeYouTube(context: Context, on: Boolean) {
        includeYouTube = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(K_INCLUDE_YT, on).apply()
    }

    fun setIncludeOffline(context: Context, on: Boolean) {
        includeOffline = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(K_INCLUDE_OFFLINE, on).apply()
    }

    fun setProfileStatsVisible(context: Context, on: Boolean) {
        profileStatsVisible = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(K_PROFILE_CARD, on).apply()
    }

    fun isEligible(
        listen: ListenHistory.Listen,
        lbOn: Boolean = listenBrainzEnabled,
        fmOn: Boolean = lastFmEnabled,
        allowYt: Boolean = includeYouTube,
        allowOffline: Boolean = includeOffline,
    ): Boolean {
        if (!lbOn && !fmOn) return false
        if (listen.playedMs < ListenHistory.MIN_PLAYED_MS || listen.title.isBlank() || listen.artist.isBlank()) return false
        // Never scrobble 24/7 Live Radio or YouTube Live broadcasts (no reliable per-track ICY metadata).
        if (listen.key.startsWith("audioaura:radio:") || listen.key.startsWith("ytlive:") || listen.key.startsWith("ytlive://")) {
            return false
        }
        return when (listen.source) {
            ListenHistory.Source.SPOTIFY -> true
            ListenHistory.Source.YOUTUBE -> allowYt
            ListenHistory.Source.DOWNLOAD, ListenHistory.Source.LOCAL -> allowOffline
            ListenHistory.Source.RADIO, ListenHistory.Source.PODCAST, ListenHistory.Source.AUDIOBOOK -> false
        }
    }

    private fun onListenRecorded(listen: ListenHistory.Listen) {
        if (!isEligible(listen)) return
        val lb = listenBrainzEnabled && ScrobbleSecretStore.has(ScrobbleSecretStore.KEY_LB_TOKEN)
        val fm = lastFmEnabled && ScrobbleSecretStore.has(ScrobbleSecretStore.KEY_LASTFM_API_KEY) &&
            ScrobbleSecretStore.has(ScrobbleSecretStore.KEY_LASTFM_API_SECRET) &&
            ScrobbleSecretStore.has(ScrobbleSecretStore.KEY_LASTFM_SESSION_KEY)
        if (!lb && !fm) return
        val item = PendingScrobble(
            atSec = listen.atMs / 1000L,
            title = listen.title,
            artist = listen.artist,
            album = listen.album,
            durationSec = (listen.playedMs / 1000L).coerceAtLeast(30L),
            sendLb = lb,
            sendLastFm = fm,
        )
        enqueue(item)
        scope.launch { flushQueue() }
    }

    fun clearQueue() = synchronized(queueLock) {
        queueFile?.delete()
        pendingCount = 0
    }

    private fun enqueue(item: PendingScrobble) = synchronized(queueLock) {
        val updated = (readQueue() + item).takeLast(MAX_QUEUE)
        writeQueue(updated)
    }

    private fun readQueue(): List<PendingScrobble> {
        val f = queueFile?.takeIf { it.isFile } ?: return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                PendingScrobble(
                    atSec = o.getLong("at"),
                    title = o.getString("t"),
                    artist = o.getString("a"),
                    album = o.optString("al"),
                    durationSec = o.optLong("d", 180L),
                    sendLb = o.optBoolean("lb", false),
                    sendLastFm = o.optBoolean("fm", false),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun writeQueue(items: List<PendingScrobble>) {
        val f = queueFile ?: return
        val arr = JSONArray()
        for (it in items) {
            arr.put(
                JSONObject()
                    .put("at", it.atSec)
                    .put("t", it.title)
                    .put("a", it.artist)
                    .put("al", it.album)
                    .put("d", it.durationSec)
                    .put("lb", it.sendLb)
                    .put("fm", it.sendLastFm),
            )
        }
        runCatching { f.writeText(arr.toString()) }
        pendingCount = items.size
    }

    /** Builds the ListenBrainz `/1/submit-listens` JSON payload with `submission_client = "Audioaura"`. */
    fun buildListenBrainzPayload(items: List<PendingScrobble>, clientVersion: String = BuildConfig.VERSION_NAME): String {
        val payloadArr = JSONArray()
        for (item in items) {
            val additional = JSONObject()
                .put("submission_client", SUBMISSION_CLIENT)
                .put("submission_client_version", clientVersion)
                .put("duration", item.durationSec)
            val meta = JSONObject()
                .put("artist_name", item.artist)
                .put("track_name", item.title)
                .put("additional_info", additional)
            if (item.album.isNotBlank()) meta.put("release_name", item.album)
            payloadArr.put(JSONObject().put("listened_at", item.atSec).put("track_metadata", meta))
        }
        return JSONObject()
            .put("listen_type", "import")
            .put("payload", payloadArr)
            .toString()
    }

    /** Builds the Last.fm API 2.0 MD5 `api_sig` from sorted params + user's shared secret. */
    fun buildLastFmSignature(params: Map<String, String>, secret: String): String {
        val sorted = TreeMap(params)
        val raw = buildString {
            for ((k, v) in sorted) {
                if (k == "format" || k == "callback") continue
                append(k).append(v)
            }
            append(secret)
        }
        val bytes = MessageDigest.getInstance("MD5").digest(raw.toByteArray(Charsets.UTF_8))
        return buildString(bytes.size * 2) {
            for (b in bytes) append(String.format(Locale.US, "%02x", b))
        }
    }

    suspend fun validateListenBrainzToken(token: String): Result<String> = withContext(Dispatchers.IO) {
        val clean = token.trim()
        if (clean.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Enter a ListenBrainz token."))
        runCatching {
            val req = Request.Builder()
                .url(LB_VALIDATE_URL)
                .header("Authorization", "Token $clean")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body.string()
                val json = JSONObject(body)
                if (resp.isSuccessful && json.optBoolean("valid", false)) {
                    json.optString("user_name").ifBlank { "valid" }
                } else {
                    error(json.optString("message").ifBlank { "Invalid token (HTTP ${resp.code})" })
                }
            }
        }
    }

    suspend fun authenticateLastFm(
        apiKey: String,
        apiSecret: String,
        username: String,
        password: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        val secret = apiSecret.trim()
        val user = username.trim()
        if (key.isEmpty() || secret.isEmpty() || user.isEmpty() || password.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("All Last.fm fields are required."))
        }
        runCatching {
            val params = mapOf(
                "method" to "auth.getMobileSession",
                "api_key" to key,
                "username" to user,
                "password" to password,
            )
            val sig = buildLastFmSignature(params, secret)
            val form = FormBody.Builder()
            params.forEach { (k, v) -> form.add(k, v) }
            form.add("api_sig", sig)
            form.add("format", "json")
            val req = Request.Builder().url(LASTFM_URL).post(form.build()).build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body.string()
                val json = JSONObject(body)
                val sk = json.optJSONObject("session")?.optString("key").orEmpty()
                val name = json.optJSONObject("session")?.optString("name").orEmpty().ifBlank { user }
                if (resp.isSuccessful && sk.isNotBlank()) {
                    ScrobbleSecretStore.put(ScrobbleSecretStore.KEY_LASTFM_API_KEY, key)
                    ScrobbleSecretStore.put(ScrobbleSecretStore.KEY_LASTFM_API_SECRET, secret)
                    ScrobbleSecretStore.put(ScrobbleSecretStore.KEY_LASTFM_SESSION_KEY, sk)
                    ScrobbleSecretStore.put(ScrobbleSecretStore.KEY_LASTFM_USERNAME, name)
                    name
                } else {
                    error(json.optString("message").ifBlank { "Last.fm auth failed (HTTP ${resp.code})" })
                }
            }
        }
    }

    /** Sends queued scrobbles to ListenBrainz and/or Last.fm, keeping failed items for retry. */
    suspend fun flushQueue(): Int = withContext(Dispatchers.IO) {
        val current = synchronized(queueLock) { readQueue() }
        if (current.isEmpty()) return@withContext 0
        val lbToken = ScrobbleSecretStore.get(ScrobbleSecretStore.KEY_LB_TOKEN)
        val lbItems = current.filter { it.sendLb && lbToken.isNotBlank() }
        val lbOk = if (lbItems.isEmpty()) true else runCatching {
            val payload = buildListenBrainzPayload(lbItems)
            val req = Request.Builder()
                .url(LB_SUBMIT_URL)
                .header("Authorization", "Token $lbToken")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            http.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)

        val fmKey = ScrobbleSecretStore.get(ScrobbleSecretStore.KEY_LASTFM_API_KEY)
        val fmSecret = ScrobbleSecretStore.get(ScrobbleSecretStore.KEY_LASTFM_API_SECRET)
        val fmSk = ScrobbleSecretStore.get(ScrobbleSecretStore.KEY_LASTFM_SESSION_KEY)
        val fmReady = fmKey.isNotBlank() && fmSecret.isNotBlank() && fmSk.isNotBlank()
        val remaining = ArrayList<PendingScrobble>()
        var sentCount = 0

        for (item in current) {
            val lbStillPending = item.sendLb && lbToken.isNotBlank() && !lbOk
            var fmStillPending = false
            if (item.sendLastFm && fmReady) {
                val ok = submitLastFmOne(item, fmKey, fmSecret, fmSk)
                if (!ok) fmStillPending = true
            }
            if (lbStillPending || fmStillPending) {
                remaining += item.copy(sendLb = lbStillPending, sendLastFm = fmStillPending)
            } else {
                sentCount++
            }
        }
        synchronized(queueLock) { writeQueue(remaining) }
        lastStatusMessage = if (remaining.isEmpty()) {
            "Synced $sentCount scrobble(s)"
        } else {
            "Synced $sentCount; ${remaining.size} pending"
        }
        sentCount
    }

    private fun submitLastFmOne(item: PendingScrobble, apiKey: String, apiSecret: String, sk: String): Boolean =
        runCatching {
            val params = mutableMapOf(
                "method" to "track.scrobble",
                "api_key" to apiKey,
                "sk" to sk,
                "artist[0]" to item.artist,
                "track[0]" to item.title,
                "timestamp[0]" to item.atSec.toString(),
                "duration[0]" to item.durationSec.toString(),
            )
            if (item.album.isNotBlank()) params["album[0]"] = item.album
            val sig = buildLastFmSignature(params, apiSecret)
            val form = FormBody.Builder()
            params.forEach { (k, v) -> form.add(k, v) }
            form.add("api_sig", sig)
            form.add("format", "json")
            val req = Request.Builder().url(LASTFM_URL).post(form.build()).build()
            http.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
}
