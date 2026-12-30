package com.music.spotui.data.offline

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import app.myspoti.api.best
import com.music.spotui.data.preferences.getCachedFollowedArtists
import com.music.spotui.di.Graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Lightweight disk-cached artist avatar resolver for offline collections (Downloads & Cached)
 * whose track metadata only stores album art and artist names (no artistId).
 * Seeds instantly from cached followed artists and lazily resolves missing names via Spotify search.
 */
object ArtistAvatarCache {
    private const val PREFS = "artist_avatar_cache"
    private const val KEY_MAP = "urls"
    private const val MAX_ENTRIES = 600
    private const val MISS_BACKOFF_MS = 10 * 60 * 1000L

    val urls = mutableStateMapOf<String, String>()

    @Volatile private var seeded = false
    private val attemptedAt = HashMap<String, Long>()

    fun seed(context: Context = Graph.app) {
        if (seeded) return
        synchronized(this) {
            if (seeded) return
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_MAP, null)
            val loaded = HashMap<String, String>()
            if (!raw.isNullOrBlank()) {
                runCatching {
                    val obj = JSONObject(raw)
                    obj.keys().forEach { k ->
                        val v = obj.optString(k)
                        if (k.isNotBlank() && v.isNotBlank()) loaded[k] = v
                    }
                }
            }
            runCatching {
                getCachedFollowedArtists(context).forEach { a ->
                    val k = keyOf(a.name)
                    if (k.isNotBlank() && a.coverUri.isNotBlank()) loaded.putIfAbsent(k, a.coverUri)
                }
            }
            urls.putAll(loaded)
            seeded = true
        }
    }

    fun keyOf(name: String): String = name.trim().lowercase()

    fun get(name: String): String? {
        seed()
        return urls[keyOf(name)]?.takeIf { it.isNotBlank() }
    }

    suspend fun resolveMissing(context: Context, names: Collection<String>) {
        seed(context)
        val now = System.currentTimeMillis()
        val missing = synchronized(this) {
            names.asSequence()
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.equals("Unknown artist", ignoreCase = true) }
                .distinctBy(::keyOf)
                .filter { name ->
                    val k = keyOf(name)
                    urls[k].isNullOrBlank() && (now - (attemptedAt[k] ?: 0L)) > MISS_BACKOFF_MS
                }
                .take(24)
                .toList()
        }
        if (missing.isEmpty() || !OfflineStore.isOnline(context)) return
        val fetched = withContext(Dispatchers.IO) {
            val out = ArrayList<Pair<String, String>>()
            for (name in missing) {
                val k = keyOf(name)
                synchronized(this@ArtistAvatarCache) { attemptedAt[k] = now }
                val hits = runCatching {
                    app.myspoti.host.android.MyspotiRuntime.api.search.artists(name, offset = 0, limit = 5).items
                }.getOrNull().orEmpty()
                val match = hits.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: hits.firstOrNull()
                val url = match?.images?.best(300)?.url?.takeIf { it.isNotBlank() }
                if (url != null) out += k to url
            }
            out
        }
        if (fetched.isEmpty()) return
        synchronized(this) {
            for ((k, u) in fetched) urls[k] = u
            persist(context)
        }
    }

    private fun persist(context: Context) {
        val entries = urls.entries.take(MAX_ENTRIES)
        val obj = JSONObject()
        for ((k, v) in entries) obj.put(k, v)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MAP, obj.toString())
            .apply()
    }
}
