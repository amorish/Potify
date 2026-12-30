package com.music.spotui.data.offline

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.local.LocalTrack
import com.music.spotui.di.Graph
import com.music.spotui.di.SongPlayer
import com.music.spotui.extensions.ExtensionAudio
import org.json.JSONArray
import org.json.JSONObject

data class CachedTrack(
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String,
    val coverUrl: String,
    val durationMs: Long,
    val cachedAt: Long,
    val cachedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val isComplete: Boolean = false,
)

/**
 * Metadata index for extension streams stored in Media3's `SimpleCache` (`cacheDir/media`,
 * keyed as `ext:<trackId>`). Cross-checks the live cache so evicted or cleared songs vanish
 * automatically from the Library's Cached folder.
 */
object CachedSongsStore {
    private const val PREFS = "cached_songs_index"
    private const val KEY = "items"
    private const val MAX_ENTRIES = 500

    /** Bumped whenever an entry is added, removed, cleared, or a stream finishes buffering. */
    var version by mutableIntStateOf(0)
        private set

    fun bump() {
        val main = runCatching { android.os.Looper.getMainLooper() }.getOrNull()
        if (main == null || android.os.Looper.myLooper() == main) version++
        else android.os.Handler(main).post { version++ }
    }

    private fun prefs(context: Context = Graph.app) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun record(context: Context, song: SongsModel) {
        val id = song.spotifyTrackId.trim()
        if (id.isBlank()) return
        val map = loadMap(context)
        map[id] = CachedTrack(
            trackId = id,
            title = song.title.ifBlank { "Unknown" },
            artist = song.singer,
            album = song.album,
            coverUrl = song.coverUri,
            durationMs = song.durationMs.toLong(),
            cachedAt = System.currentTimeMillis(),
        )
        saveMap(context, map)
        version++
    }

    @Synchronized
    fun recordMeta(
        context: Context,
        trackId: String,
        title: String,
        artist: String,
        album: String,
        coverUrl: String,
        durationMs: Long,
    ) {
        val id = trackId.trim()
        if (id.isBlank() || title.isBlank()) return
        val map = loadMap(context)
        map[id] = CachedTrack(
            trackId = id,
            title = title,
            artist = artist,
            album = album,
            coverUrl = coverUrl,
            durationMs = durationMs,
            cachedAt = System.currentTimeMillis(),
        )
        saveMap(context, map)
        version++
    }

    /** Returns tracks that still have audio bytes present inside `SimpleCache`, newest first. */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun snapshot(context: Context): List<CachedTrack> {
        val map = synchronized(this) { loadMap(context) }
        if (map.isEmpty()) return emptyList()
        val cache = runCatching { SongPlayer.mediaCache(context.applicationContext) }.getOrNull() ?: return emptyList()
        val live = ArrayList<CachedTrack>(map.size)
        var pruned = false
        val iter = map.entries.iterator()
        while (iter.hasNext()) {
            val (id, item) = iter.next()
            val key = "ext:$id"
            val bytes = runCatching { cache.getCachedBytes(key, 0L, Long.MAX_VALUE) }.getOrDefault(0L)
            if (bytes > 0L) {
                val total = runCatching {
                    androidx.media3.datasource.cache.ContentMetadata.getContentLength(cache.getContentMetadata(key))
                }.getOrDefault(-1L)
                val contiguous = contiguousCachedBytes(cache, key)
                val complete = total > 0L && contiguous >= total
                live += item.copy(cachedBytes = bytes, totalBytes = total, isComplete = complete)
            } else {
                val hasKey = runCatching { key in cache.keys }.getOrDefault(false)
                // Keep very fresh records (< 30 s) or keys still present in SimpleCache.
                if (!hasKey && System.currentTimeMillis() - item.cachedAt > 30_000L) {
                    iter.remove()
                    pruned = true
                }
            }
        }
        if (pruned) synchronized(this) { saveMap(context, map) }
        return live.sortedByDescending { it.cachedAt }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun contiguousCachedBytes(
        cache: androidx.media3.datasource.cache.SimpleCache,
        key: String,
    ): Long {
        val spans = runCatching {
            cache.getCachedSpans(key)
                .filter { it.isCached && it.length > 0L }
                .sortedBy { it.position }
        }.getOrDefault(emptyList())
        var pos = 0L
        for (span in spans) {
            if (span.position > pos) break
            val end = span.position + span.length
            if (end > pos) pos = end
        }
        return pos
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun hasAny(context: Context): Boolean = synchronized(this) { loadMap(context).isNotEmpty() }

    data class CacheExport(
        val bytesCopied: Long,
        val totalLength: Long,
        val complete: Boolean,
    )

    /**
     * Copies strictly contiguous cached bytes starting at offset 0 for `ext:<trackId>` into
     * [outFile] using local cache spans only (zero network). Returns exact byte count and whether
     * the cached stream covers the full reported content length.
     */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun exportPrefix(context: Context, trackId: String, outFile: java.io.File): CacheExport {
        if (trackId.isBlank()) return CacheExport(0L, -1L, false)
        val cache = runCatching { SongPlayer.mediaCache(context.applicationContext) }.getOrNull()
            ?: return CacheExport(0L, -1L, false)
        val key = "ext:$trackId"
        val totalLength = runCatching {
            androidx.media3.datasource.cache.ContentMetadata.getContentLength(cache.getContentMetadata(key))
        }.getOrDefault(-1L)
        val spans = runCatching {
            cache.getCachedSpans(key)
                .filter { it.isCached && it.file != null && it.file!!.isFile && it.length > 0L }
                .sortedBy { it.position }
        }.getOrDefault(emptyList())
        if (spans.isEmpty()) return CacheExport(0L, totalLength, false)

        outFile.parentFile?.mkdirs()
        var pos = 0L
        val buf = ByteArray(128 * 1024)
        val copied = runCatching {
            outFile.outputStream().use { out ->
                while (true) {
                    val span = spans.firstOrNull { it.position <= pos && it.position + it.length > pos } ?: break
                    val file = span.file ?: break
                    val sliceOffset = pos - span.position
                    val available = span.length - sliceOffset
                    java.io.RandomAccessFile(file, "r").use { raf ->
                        raf.seek(sliceOffset)
                        var remaining = available
                        while (remaining > 0L) {
                            val want = minOf(buf.size.toLong(), remaining).toInt()
                            val n = raf.read(buf, 0, want)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            pos += n
                            remaining -= n
                        }
                    }
                    if (pos == span.position + sliceOffset) break
                }
            }
            pos
        }.getOrElse {
            outFile.delete()
            return CacheExport(0L, totalLength, false)
        }
        val complete = totalLength > 0L && copied >= totalLength
        return CacheExport(bytesCopied = copied, totalLength = totalLength, complete = complete)
    }

    /** True when SimpleCache holds the complete audio stream for [trackId] on disk. */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun isFullyCached(context: Context, trackId: String): Boolean {
        if (trackId.isBlank()) return false
        val cache = runCatching { SongPlayer.mediaCache(context.applicationContext) }.getOrNull() ?: return false
        val key = "ext:$trackId"
        val total = runCatching {
            androidx.media3.datasource.cache.ContentMetadata.getContentLength(cache.getContentMetadata(key))
        }.getOrDefault(-1L)
        if (total <= 0L) return false
        val bytes = runCatching { cache.getCachedBytes(key, 0L, total) }.getOrDefault(0L)
        return bytes >= total
    }

    /** Identifies an audio container strictly by its opening magic bytes. */
    internal fun detectAudioExt(head: ByteArray): String? {
        if (head.size >= 4 && head[0] == 'f'.code.toByte() && head[1] == 'L'.code.toByte() &&
            head[2] == 'a'.code.toByte() && head[3] == 'C'.code.toByte()
        ) return "flac"
        if (head.size >= 12 && head[4] == 'f'.code.toByte() && head[5] == 't'.code.toByte() &&
            head[6] == 'y'.code.toByte() && head[7] == 'p'.code.toByte()
        ) return "m4a"
        if (head.size >= 4 && head[0] == 'O'.code.toByte() && head[1] == 'g'.code.toByte() &&
            head[2] == 'g'.code.toByte() && head[3] == 'S'.code.toByte()
        ) return "ogg"
        if (head.size >= 3 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() &&
            head[2] == '3'.code.toByte()
        ) return "mp3"
        if (head.size >= 2 && (head[0].toInt() and 0xFF) == 0xFF && (head[1].toInt() and 0xE0) == 0xE0) return "mp3"
        return null
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun remove(context: Context, trackId: String) {
        runCatching { SongPlayer.mediaCache(context.applicationContext).removeResource("ext:$trackId") }
        synchronized(this) {
            val map = loadMap(context)
            if (map.remove(trackId) != null) saveMap(context, map)
        }
        version++
    }

    @Synchronized
    fun clear(context: Context) {
        prefs(context).edit().remove(KEY).apply()
        version++
    }

    fun toSong(t: CachedTrack): SongsModel = SongsModel(
        id = ("cached:" + t.trackId).hashCode() and 0x7fffffff,
        title = t.title,
        album = t.album,
        singer = t.artist,
        coverUri = t.coverUrl,
        url = "spotify:track:${t.trackId}",
        durationMs = t.durationMs.toInt(),
        spotifyTrackId = t.trackId,
    )

    fun toLocalTrack(t: CachedTrack): LocalTrack = LocalTrack(
        id = ("cached:" + t.trackId).hashCode().toLong() and 0x7fffffffL,
        title = t.title,
        artist = t.artist,
        album = t.album,
        durationMs = t.durationMs,
        uri = ExtensionAudio.uri(toSong(t)),
        artUri = android.net.Uri.parse(t.coverUrl),
    )

    internal fun serialize(items: List<CachedTrack>): String {
        val arr = JSONArray()
        items.sortedByDescending { it.cachedAt }.take(MAX_ENTRIES).forEach { t ->
            arr.put(
                JSONObject().apply {
                    put("id", t.trackId)
                    put("title", t.title)
                    put("artist", t.artist)
                    put("album", t.album)
                    put("cover", t.coverUrl)
                    put("dur", t.durationMs)
                    put("at", t.cachedAt)
                },
            )
        }
        return arr.toString()
    }

    internal fun deserialize(raw: String?): LinkedHashMap<String, CachedTrack> {
        val out = LinkedHashMap<String, CachedTrack>()
        if (raw.isNullOrBlank()) return out
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return out
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id")
            if (id.isBlank()) continue
            out[id] = CachedTrack(
                trackId = id,
                title = o.optString("title"),
                artist = o.optString("artist"),
                album = o.optString("album"),
                coverUrl = o.optString("cover"),
                durationMs = o.optLong("dur"),
                cachedAt = o.optLong("at"),
            )
        }
        return out
    }

    private fun loadMap(context: Context): LinkedHashMap<String, CachedTrack> =
        deserialize(prefs(context).getString(KEY, null))

    private fun saveMap(context: Context, map: Map<String, CachedTrack>) {
        prefs(context).edit().putString(KEY, serialize(map.values.toList())).apply()
    }
}
