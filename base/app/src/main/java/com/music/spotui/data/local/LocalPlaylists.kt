package com.music.spotui.data.local
import app.myspoti.host.android.AppLog

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.SnapshotStateMap
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

/** One occurrence of a phone file in a list (its own [key]: the same file can be there twice). */
data class LocalItem(
    val key: String,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artUri: String,
) {
    fun toTrack() = LocalTrack(
        id = key.hashCode().toLong() and 0x7fffffffL,
        uri = Uri.parse(uri), title = title, artist = artist, album = album,
        durationMs = durationMs, artUri = Uri.parse(artUri),
    )

    companion object {
        fun of(t: LocalTrack) = LocalItem(
            key = UUID.randomUUID().toString(), uri = t.uri.toString(), title = t.title,
            artist = t.artist, album = t.album, durationMs = t.durationMs, artUri = t.artUri.toString(),
        )
    }
}

/** A playlist kept on this phone only (Spotify cannot hold phone files). */
data class LocalPlaylist(
    val id: String,
    val name: String,
    val items: List<LocalItem>,
    val createdAt: Long,
    val folderId: String? = null,
)

/** A user-created folder for organizing [LocalPlaylist]s on this device. */
data class LocalPlaylistFolder(
    val id: String,
    val name: String,
    val createdAt: Long,
)

/**
 * Playlists of phone files, folders for those playlists, and phone files added to Spotify
 * playlists ("Added on this device"). Stored in the app's files; nothing is sent to Spotify,
 * whose API does not accept local files.
 */
object LocalPlaylists {
    private const val VERSION = 1
    private lateinit var file: File
    private val lock = Any()

    val playlists: SnapshotStateMap<String, LocalPlaylist> = mutableStateMapOf()
    val folders: SnapshotStateMap<String, LocalPlaylistFolder> = mutableStateMapOf()
    /** Spotify playlist id → phone files added to it on this phone. */
    val additions: SnapshotStateMap<String, List<LocalItem>> = mutableStateMapOf()

    @Volatile private var loaded = false

    fun init(context: Context) {
        if (::file.isInitialized) return
        file = File(context.filesDir, "local_playlists.json")
        // Read off the main thread; the screens show the lists as they land, and a change made
        // before then reads the file first ([ensureLoaded]) so it cannot overwrite it.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { ensureLoaded() }
    }

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            if (loaded || !::file.isInitialized) return
            loaded = true
            runCatching { read(file.readText()) }
        }
    }

    /** Newest first. */
    fun list(): List<LocalPlaylist> = playlists.values.sortedByDescending { it.createdAt }

    /** Alphabetical by name. */
    fun folderList(): List<LocalPlaylistFolder> = folders.values.sortedBy { it.name.lowercase() }

    /** Playlists at top level (when [folderId] is null) or inside [folderId], newest first. */
    fun playlistsInFolder(folderId: String?): List<LocalPlaylist> {
        val valid = folders.keys
        return list().filter { p ->
            if (folderId == null) p.folderId == null || p.folderId !in valid
            else p.folderId == folderId
        }
    }

    fun create(name: String, folderId: String? = null): LocalPlaylist {
        val targetFolder = folderId?.takeIf { it in folders }
        val p = LocalPlaylist(UUID.randomUUID().toString(), name.trim(), emptyList(), System.currentTimeMillis(), targetFolder)
        update { playlists[p.id] = p }
        return p
    }

    fun rename(id: String, name: String) = update { playlists[id]?.let { playlists[id] = it.copy(name = name.trim()) } }
    fun delete(id: String) = update { playlists.remove(id) }

    fun createFolder(name: String): LocalPlaylistFolder {
        val f = LocalPlaylistFolder(UUID.randomUUID().toString(), name.trim(), System.currentTimeMillis())
        update { folders[f.id] = f }
        return f
    }

    fun renameFolder(id: String, name: String) =
        update { folders[id]?.let { folders[id] = it.copy(name = name.trim()) } }

    fun deleteFolder(id: String) = update {
        folders.remove(id)
        playlists.values.filter { it.folderId == id }.forEach { p ->
            playlists[p.id] = p.copy(folderId = null)
        }
    }

    fun moveToFolder(playlistId: String, folderId: String?) = update {
        val targetFolder = folderId?.takeIf { it in folders }
        playlists[playlistId]?.let { playlists[playlistId] = it.copy(folderId = targetFolder) }
    }

    fun add(id: String, track: LocalTrack) =
        update { playlists[id]?.let { playlists[id] = it.copy(items = it.items + LocalItem.of(track)) } }

    fun addAll(id: String, tracks: List<LocalTrack>) {
        if (tracks.isEmpty()) return
        update {
            playlists[id]?.let {
                playlists[id] = it.copy(items = it.items + tracks.map(LocalItem::of))
            }
        }
    }

    fun remove(id: String, key: String) =
        update { playlists[id]?.let { playlists[id] = it.copy(items = it.items.filterNot { i -> i.key == key }) } }

    fun addToSpotify(playlistId: String, track: LocalTrack) =
        update { additions[playlistId] = additions[playlistId].orEmpty() + LocalItem.of(track) }

    fun removeFromSpotify(playlistId: String, key: String) = update {
        val left = additions[playlistId].orEmpty().filterNot { it.key == key }
        if (left.isEmpty()) additions.remove(playlistId) else additions[playlistId] = left
    }

    private fun update(change: () -> Unit) {
        synchronized(lock) {
            ensureLoaded()
            change()
            if (::file.isInitialized) {
                runCatching { com.music.spotui.data.writeTextSafely(file, write()) }
                    .onFailure { AppLog.d("local playlists not saved: ${it.message}") }
            }
        }
    }

    // ── JSON ──

    private fun itemJson(i: LocalItem) = JSONObject().put("key", i.key).put("uri", i.uri).put("title", i.title)
        .put("artist", i.artist).put("album", i.album).put("duration", i.durationMs).put("art", i.artUri)

    private fun itemOf(o: JSONObject) = LocalItem(o.getString("key"), o.getString("uri"), o.optString("title"),
        o.optString("artist"), o.optString("album"), o.optLong("duration"), o.optString("art"))

    private fun items(a: JSONArray?) = (0 until (a?.length() ?: 0)).mapNotNull { runCatching { itemOf(a!!.getJSONObject(it)) }.getOrNull() }

    internal fun write(): String {
        val lists = JSONArray()
        playlists.values.forEach { p ->
            lists.put(JSONObject().put("id", p.id).put("name", p.name).put("created", p.createdAt)
                .apply { if (p.folderId != null) put("folderId", p.folderId) }
                .put("items", JSONArray().apply { p.items.forEach { put(itemJson(it)) } }))
        }
        val flds = JSONArray()
        folders.values.forEach { f ->
            flds.put(JSONObject().put("id", f.id).put("name", f.name).put("created", f.createdAt))
        }
        val adds = JSONObject()
        additions.forEach { (id, list) -> adds.put(id, JSONArray().apply { list.forEach { put(itemJson(it)) } }) }
        return JSONObject().put("version", VERSION).put("playlists", lists).put("folders", flds).put("additions", adds).toString()
    }

    internal fun read(text: String) {
        val o = JSONObject(text)
        if (o.optInt("version") != VERSION) return
        playlists.clear()
        folders.clear()
        additions.clear()
        val flds = o.optJSONArray("folders") ?: JSONArray()
        for (i in 0 until flds.length()) {
            val f = flds.getJSONObject(i)
            folders[f.getString("id")] = LocalPlaylistFolder(f.getString("id"), f.optString("name"), f.optLong("created"))
        }
        val lists = o.optJSONArray("playlists") ?: JSONArray()
        for (i in 0 until lists.length()) {
            val p = lists.getJSONObject(i)
            val fid = p.optString("folderId").takeIf { it.isNotBlank() }
            playlists[p.getString("id")] = LocalPlaylist(p.getString("id"), p.optString("name"), items(p.optJSONArray("items")), p.optLong("created"), fid)
        }
        val adds = o.optJSONObject("additions") ?: JSONObject()
        adds.keys().forEach { id -> items(adds.optJSONArray(id)).takeIf { it.isNotEmpty() }?.let { additions[id] = it } }
    }

    internal fun resetForTest() {
        playlists.clear()
        folders.clear()
        additions.clear()
        loaded = true
    }
}
