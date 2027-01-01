package com.music.spotui.data.api

import android.content.Context
import android.util.Log
import app.myspoti.host.android.MyspotiRuntime
import com.music.spotui.data.local.LocalPlaylists
import com.music.spotui.ui.vibes.VibesFeedLogic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Tracks ONLY flat sets of track IDs and canonical `title|artist` keys present in any of the
 * user's playlists (Spotify + on-device playlists). Intentionally NEVER stores or exposes which
 * playlist a track belongs to.
 */
object PlaylistMembership {
    private const val TAG = "PlaylistMembership"
    private const val TTL_MS = 15 * 60_000L
    private const val MAX_PLAYLISTS = 150
    private const val MAX_TRACKS_PER_PLAYLIST = 5_000
    private const val IDS_FILE = "playlist_membership_ids.txt"
    private const val CANON_FILE = "playlist_membership_canon.txt"
    private const val META_FILE = "playlist_membership_at.txt"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshing = AtomicBoolean(false)
    private val fileLock = Any()

    @Volatile private var appDir: File? = null
    @Volatile private var loadedFromDisk = false
    @Volatile private var lastRefreshMs = 0L

    private val _addedIds = MutableStateFlow<Set<String>>(emptySet())
    val addedIds: StateFlow<Set<String>> = _addedIds.asStateFlow()

    private val _addedCanonical = MutableStateFlow<Set<String>>(emptySet())
    val addedCanonical: StateFlow<Set<String>> = _addedCanonical.asStateFlow()

    fun init(context: Context) {
        val dir = context.applicationContext.filesDir
        appDir = dir
        if (!loadedFromDisk) {
            scope.launch { loadFromDisk(dir) }
        }
    }

    private fun loadFromDisk(dir: File) {
        synchronized(fileLock) {
            if (loadedFromDisk) return
            loadedFromDisk = true
            runCatching {
                val idsFile = File(dir, IDS_FILE)
                val canonFile = File(dir, CANON_FILE)
                val metaFile = File(dir, META_FILE)
                val ids = if (idsFile.isFile) idsFile.readLines().filter { it.isNotBlank() }.toSet() else emptySet()
                val canon = if (canonFile.isFile) canonFile.readLines().filter { it.isNotBlank() }.toSet() else emptySet()
                lastRefreshMs = if (metaFile.isFile) metaFile.readText().trim().toLongOrNull() ?: 0L else 0L
                if (ids.isNotEmpty() || canon.isNotEmpty()) {
                    _addedIds.value = ids + _addedIds.value
                    _addedCanonical.value = canon + _addedCanonical.value
                }
            }
        }
    }

    private fun persist(dir: File?, ids: Set<String>, canon: Set<String>, atMs: Long) {
        val d = dir ?: return
        synchronized(fileLock) {
            runCatching {
                d.mkdirs()
                File(d, IDS_FILE).writeText(ids.joinToString("\n"))
                File(d, CANON_FILE).writeText(canon.joinToString("\n"))
                File(d, META_FILE).writeText(atMs.toString())
            }
        }
    }

    /** Ensures playlist membership is loaded and reasonably fresh; runs off the main thread. */
    fun ensureLoaded(context: Context, force: Boolean = false, onUpdated: (() -> Unit)? = null) {
        val app = context.applicationContext
        val dir = app.filesDir.also { appDir = it }
        if (!loadedFromDisk) scope.launch { loadFromDisk(dir) }
        val now = System.currentTimeMillis()
        if (!force && lastRefreshMs > 0L && now - lastRefreshMs < TTL_MS) return
        if (!MyspotiRuntime.isStarted) return
        if (!refreshing.compareAndSet(false, true)) return
        scope.launch {
            try {
                if (!loadedFromDisk) loadFromDisk(dir)
                val outIds = HashSet<String>()
                val outCanon = HashSet<String>()
                val api = MyspotiRuntime.api
                val playlists = runCatching { api.playlists.mine().take(MAX_PLAYLISTS) }
                    .onFailure { Log.w(TAG, "mine() failed: ${it.message}") }
                    .getOrDefault(emptyList())
                val sem = Semaphore(3)
                val chunks = coroutineScope {
                    playlists.map { pl ->
                        async {
                            sem.withPermit {
                                val found = ArrayList<Pair<String, String>>()
                                runCatching {
                                    var offset = 0
                                    while (offset < MAX_TRACKS_PER_PLAYLIST) {
                                        val page = api.playlists.tracks(pl.uri, offset = offset, limit = 100)
                                        for (item in page.items) {
                                            val id = item.uri.substringAfterLast(':')
                                            val artist = item.artists.firstOrNull()?.name.orEmpty()
                                            val canon = VibesFeedLogic.canonicalTrackKey(item.name, artist)
                                            found += id to canon
                                        }
                                        val next = page.nextOffset ?: break
                                        if (next <= offset) break
                                        offset = next
                                    }
                                }
                                found
                            }
                        }
                    }
                }
                var fetchedAny = playlists.isEmpty()
                for (c in chunks) {
                    val list = c.await()
                    if (list.isNotEmpty()) fetchedAny = true
                    for ((id, canon) in list) {
                        if (id.isNotBlank()) outIds += id
                        if (canon.isNotEmpty()) outCanon += canon
                    }
                }
                // Include phone-only playlists and local additions to Spotify playlists by canonical key.
                collectLocalCanonical(outCanon)
                if (fetchedAny || outIds.isNotEmpty()) {
                    val doneAt = System.currentTimeMillis()
                    lastRefreshMs = doneAt
                    _addedIds.value = outIds
                    _addedCanonical.value = outCanon
                    persist(dir, outIds, outCanon, doneAt)
                    onUpdated?.invoke()
                }
            } catch (e: Exception) {
                Log.w(TAG, "membership scan failed: ${e.message}")
            } finally {
                refreshing.set(false)
            }
        }
    }

    /** Suspend helper for background refreshes (e.g., Clips exclusion scan) that want fresh data immediately. */
    suspend fun refreshBlocking(context: Context): Pair<Set<String>, Set<String>> {
        val app = context.applicationContext
        val dir = app.filesDir.also { appDir = it }
        if (!loadedFromDisk) loadFromDisk(dir)
        val outIds = HashSet<String>(_addedIds.value)
        val outCanon = HashSet<String>(_addedCanonical.value)
        if (!MyspotiRuntime.isStarted) {
            collectLocalCanonical(outCanon)
            return outIds to outCanon
        }
        if (!refreshing.compareAndSet(false, true)) {
            collectLocalCanonical(outCanon)
            return outIds to outCanon
        }
        return try {
            val freshIds = HashSet<String>()
            val freshCanon = HashSet<String>()
            val api = MyspotiRuntime.api
            val playlists = runCatching { api.playlists.mine().take(MAX_PLAYLISTS) }.getOrDefault(emptyList())
            val sem = Semaphore(3)
            val chunks = coroutineScope {
                playlists.map { pl ->
                    async {
                        sem.withPermit {
                            val found = ArrayList<Pair<String, String>>()
                            runCatching {
                                var offset = 0
                                while (offset < MAX_TRACKS_PER_PLAYLIST) {
                                    val page = api.playlists.tracks(pl.uri, offset = offset, limit = 100)
                                    for (item in page.items) {
                                        val id = item.uri.substringAfterLast(':')
                                        val artist = item.artists.firstOrNull()?.name.orEmpty()
                                        val canon = VibesFeedLogic.canonicalTrackKey(item.name, artist)
                                        found += id to canon
                                    }
                                    val next = page.nextOffset ?: break
                                    if (next <= offset) break
                                    offset = next
                                }
                            }
                            found
                        }
                    }
                }
            }
            var fetchedAny = playlists.isEmpty()
            for (c in chunks) {
                val list = c.await()
                if (list.isNotEmpty()) fetchedAny = true
                for ((id, canon) in list) {
                    if (id.isNotBlank()) freshIds += id
                    if (canon.isNotEmpty()) freshCanon += canon
                }
            }
            collectLocalCanonical(freshCanon)
            if (fetchedAny || freshIds.isNotEmpty()) {
                val doneAt = System.currentTimeMillis()
                lastRefreshMs = doneAt
                _addedIds.value = freshIds
                _addedCanonical.value = freshCanon
                persist(dir, freshIds, freshCanon, doneAt)
                freshIds to freshCanon
            } else {
                collectLocalCanonical(outCanon)
                outIds to outCanon
            }
        } finally {
            refreshing.set(false)
        }
    }

    private fun collectLocalCanonical(target: MutableSet<String>) {
        runCatching {
            LocalPlaylists.playlists.values.forEach { pl ->
                pl.items.forEach { item ->
                    val k = VibesFeedLogic.canonicalTrackKey(item.title, item.artist)
                    if (k.isNotEmpty()) target += k
                }
            }
            LocalPlaylists.additions.values.forEach { list ->
                list.forEach { item ->
                    val k = VibesFeedLogic.canonicalTrackKey(item.title, item.artist)
                    if (k.isNotEmpty()) target += k
                }
            }
        }
    }

    fun recordAdded(context: Context, trackId: String, title: String = "", artist: String = "") {
        if (trackId.isBlank()) return
        val dir = context.applicationContext.filesDir.also { appDir = it }
        val nextIds = _addedIds.value + trackId
        _addedIds.value = nextIds
        val canonKey = if (title.isNotBlank()) VibesFeedLogic.canonicalTrackKey(title, artist) else ""
        val nextCanon = if (canonKey.isNotEmpty()) _addedCanonical.value + canonKey else _addedCanonical.value
        _addedCanonical.value = nextCanon
        scope.launch { persist(dir, nextIds, nextCanon, lastRefreshMs) }
    }

    fun recordAddedBatch(context: Context, trackIds: Collection<String>) {
        val clean = trackIds.filter { it.isNotBlank() }
        if (clean.isEmpty()) return
        val dir = context.applicationContext.filesDir.also { appDir = it }
        val nextIds = _addedIds.value + clean
        _addedIds.value = nextIds
        val nextCanon = _addedCanonical.value
        scope.launch { persist(dir, nextIds, nextCanon, lastRefreshMs) }
    }

    /** After a removal, force a rescan so the badge only clears if the song is in NO playlists. */
    fun refreshSoon(context: Context) {
        lastRefreshMs = 0L
        ensureLoaded(context, force = true)
    }

    fun isLocalOrCanonical(title: String, artist: String, canonSet: Set<String> = _addedCanonical.value): Boolean {
        val k = VibesFeedLogic.canonicalTrackKey(title, artist)
        if (k.isEmpty()) return false
        if (k in canonSet) return true
        return LocalPlaylists.playlists.values.any { pl ->
            pl.items.any { VibesFeedLogic.canonicalTrackKey(it.title, it.artist) == k }
        } || LocalPlaylists.additions.values.any { list ->
            list.any { VibesFeedLogic.canonicalTrackKey(it.title, it.artist) == k }
        }
    }

    fun clear() {
        lastRefreshMs = 0L
        _addedIds.value = emptySet()
        _addedCanonical.value = emptySet()
        val dir = appDir ?: return
        scope.launch {
            synchronized(fileLock) {
                runCatching { File(dir, IDS_FILE).delete() }
                runCatching { File(dir, CANON_FILE).delete() }
                runCatching { File(dir, META_FILE).delete() }
            }
        }
    }
}
