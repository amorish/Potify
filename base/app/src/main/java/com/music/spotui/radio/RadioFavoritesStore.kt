package com.music.spotui.radio

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.snapshots.SnapshotStateMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A saved station, with when it was saved (the order the favorites show in). */
data class RadioFavorite(val station: RadioStation, val addedAt: Long)

/**
 * Stations saved as favorites, kept on this phone only (radio-browser.info has no account to
 * sync them to). Same JSON-file-on-disk pattern as [com.music.spotui.data.local.LocalPlaylists].
 */
object RadioFavoritesStore {
    private const val VERSION = 1
    private var file: File? = null
    private val lock = Any()
    private var started = false

    /** stationUuid → the station, as it was when favorited (the directory's own copy may change). */
    val favorites: SnapshotStateMap<String, RadioFavorite> = mutableStateMapOf()

    /**
     * The favorites' ids in the order they show in: newest saved first until the user moves them
     * (see [reorder]), then that order, which is saved with the favorites. Holds exactly [favorites]' keys.
     */
    private val order: SnapshotStateList<String> = mutableStateListOf()

    fun init(context: Context) {
        if (started) return
        started = true
        val f = File(context.filesDir, "radio_favorites.json")
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { load(f) }
    }

    /** The favorites become [f]'s, and every change is saved to it from then on; [init] does it off the main thread. */
    internal fun load(f: File) {
        synchronized(lock) {
            favorites.clear()
            order.clear()
            if (f.exists()) runCatching { read(f.readText()) }
            file = f
        }
    }

    fun isFavorite(stationUuid: String): Boolean = favorites.containsKey(stationUuid)

    fun toggle(station: RadioStation) {
        if (favorites.containsKey(station.stationUuid)) remove(station.stationUuid) else add(station)
    }

    /** A station this app cannot play (see [RadioBrowserApi.playable] / [YouTubeLiveStations]) is not kept. */
    fun add(station: RadioStation, now: Long = System.currentTimeMillis()) {
        val isYt = station.isYouTubeLive || station.source == RadioSource.YOUTUBE
        val ytId = if (isYt) station.youtubeVideoId.ifBlank { YouTubeLiveStations.videoIdFromStreamUri(station.streamUrl).orEmpty() } else ""
        if (isYt && ytId.isBlank()) return
        if (!isYt && !RadioBrowserApi.playable(station.streamUrl)) return
        val persisted = if (isYt) {
            station.copy(
                stationUuid = YouTubeLiveStations.stationUuidFor(ytId),
                streamUrl = YouTubeLiveStations.canonicalUri(ytId),
                homepage = YouTubeLiveStations.canonicalWatchUrl(ytId),
                favicon = YouTubeLiveStations.thumbnailUrlFor(ytId, station.favicon),
                source = RadioSource.YOUTUBE,
                youtubeVideoId = ytId,
            )
        } else station
        update {
            if (favorites.containsKey(persisted.stationUuid)) return@update
            favorites[persisted.stationUuid] = RadioFavorite(persisted, now)
            // On top, but below anything saved later than it (only a clock set back, or a test, has that).
            val at = order.indexOfFirst { (favorites[it]?.addedAt ?: 0L) <= now }
            order.add(if (at < 0) order.size else at, persisted.stationUuid)
        }
    }

    fun remove(stationUuid: String) = update { favorites.remove(stationUuid); order.remove(stationUuid) }

    /** The favorites in their saved order: newest-added first until they are moved by hand. */
    fun list(): List<RadioStation> = order.mapNotNull { favorites[it]?.station }

    /**
     * Puts the favorites in the order [ids] say and saves it. Only an order that names exactly the
     * favorites there are is taken (a favorite added or removed meanwhile makes it stale); returns whether it was.
     */
    fun reorder(ids: List<String>): Boolean {
        var taken = false
        update {
            if (ids.size == favorites.size && ids.toSet() == favorites.keys.toSet()) {
                order.clear(); order.addAll(ids); taken = true
            }
        }
        return taken
    }

    private fun update(change: () -> Unit) {
        synchronized(lock) {
            change()
            val f = file ?: return
            val tmp = File(f.parentFile, f.name + ".tmp")
            runCatching { tmp.writeText(write()); java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING) }
        }
    }

    private fun favoriteJson(fav: RadioFavorite) = fav.station.let { s ->
        val isYt = s.isYouTubeLive || s.source == RadioSource.YOUTUBE
        val ytId = if (isYt) s.youtubeVideoId.ifBlank { YouTubeLiveStations.videoIdFromStreamUri(s.streamUrl).orEmpty() } else ""
        val persistedUrl = if (isYt && ytId.isNotBlank()) YouTubeLiveStations.canonicalUri(ytId) else s.streamUrl
        JSONObject()
            .put("uuid", s.stationUuid).put("name", s.name).put("url", persistedUrl).put("homepage", s.homepage)
            .put("favicon", s.favicon).put("tags", JSONArray(s.tags)).put("country", s.country)
            .put("countrycode", s.countryCode).put("language", s.language).put("codec", s.codec)
            .put("bitrate", s.bitrateKbps).put("votes", s.votes).put("clicks", s.clickCount).put("ok", s.lastCheckOk).put("hls", s.hls)
            .put("source", s.source.name).put("videoId", ytId).put("channelName", s.channelName).put("sortOrder", s.sortOrder)
            .put("added", fav.addedAt)
    }

    private fun favoriteOf(o: JSONObject): RadioFavorite {
        val tags = o.optJSONArray("tags")
        val uuid = o.getString("uuid")
        val rawUrl = o.optString("url")
        val rawSource = runCatching { RadioSource.valueOf(o.optString("source").uppercase()) }.getOrNull()
        val ytId = o.optString("videoId").ifBlank {
            if (rawSource == RadioSource.YOUTUBE || uuid.startsWith(YouTubeLiveStations.ID_PREFIX) || rawUrl.startsWith(YouTubeLiveStations.STREAM_URI_PREFIX)) {
                YouTubeLiveStations.videoIdFromStreamUri(rawUrl)
                    ?: uuid.removePrefix(YouTubeLiveStations.ID_PREFIX).takeIf { uuid.startsWith(YouTubeLiveStations.ID_PREFIX) }
                    ?: ""
            } else ""
        }
        val isYt = rawSource == RadioSource.YOUTUBE || (ytId.isNotBlank() && (uuid.startsWith(YouTubeLiveStations.ID_PREFIX) || rawUrl.startsWith(YouTubeLiveStations.STREAM_URI_PREFIX)))
        val station = RadioStation(
            stationUuid = if (isYt && ytId.isNotBlank()) YouTubeLiveStations.stationUuidFor(ytId) else uuid,
            name = o.optString("name"),
            streamUrl = if (isYt && ytId.isNotBlank()) YouTubeLiveStations.canonicalUri(ytId) else rawUrl,
            homepage = if (isYt && ytId.isNotBlank()) YouTubeLiveStations.canonicalWatchUrl(ytId) else o.optString("homepage"),
            favicon = if (isYt && ytId.isNotBlank()) YouTubeLiveStations.thumbnailUrlFor(ytId, o.optString("favicon")) else o.optString("favicon"),
            tags = (0 until (tags?.length() ?: 0)).map { tags!!.getString(it) },
            country = o.optString("country"), countryCode = o.optString("countrycode"),
            language = o.optString("language"), codec = o.optString("codec"),
            bitrateKbps = o.optInt("bitrate"), votes = o.optInt("votes"), clickCount = o.optInt("clicks"),
            lastCheckOk = o.optBoolean("ok", true),
            hls = o.optBoolean("hls") || isYt || RadioBrowserApi.looksHls(rawUrl),
            source = if (isYt) RadioSource.YOUTUBE else (rawSource ?: RadioSource.RADIO_BROWSER),
            youtubeVideoId = if (isYt) ytId else "",
            channelName = o.optString("channelName"),
            sortOrder = o.optInt("sortOrder", 0),
        )
        return RadioFavorite(station, o.optLong("added"))
    }

    internal fun write(): String {
        val arr = JSONArray()
        favorites.values.forEach { arr.put(favoriteJson(it)) }
        return JSONObject().put("version", VERSION).put("favorites", arr).put("order", JSONArray(order.toList())).toString()
    }

    /** Adds the favorites of [text]; one that is unreadable or no longer playable is left out. */
    internal fun read(text: String) {
        val o = JSONObject(text)
        if (o.optInt("version") != VERSION) return
        val arr = o.optJSONArray("favorites") ?: JSONArray()
        for (i in 0 until arr.length()) {
            runCatching { favoriteOf(arr.getJSONObject(i)) }.getOrNull()
                ?.takeIf {
                    if (it.station.isYouTubeLive) it.station.youtubeVideoId.isNotBlank()
                    else RadioBrowserApi.playable(it.station.streamUrl)
                }
                ?.let { favorites[it.station.stationUuid] = it }
        }
        // The saved order (a file from before it had none: newest first); a favorite it does not name goes by when it was saved.
        val saved = o.optJSONArray("order")
        val named = (0 until (saved?.length() ?: 0)).mapNotNull { saved?.optString(it) }.filter { favorites.containsKey(it) }.distinct()
        val rest = favorites.values.filter { it.station.stationUuid !in named }.sortedByDescending { it.addedAt }.map { it.station.stationUuid }
        order.clear()
        order.addAll(rest + named)
    }
}
