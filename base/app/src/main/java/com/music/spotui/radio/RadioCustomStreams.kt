package com.music.spotui.radio

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Persisted user-added custom radio streams: MP3/AAC, `.m3u8` / HLS playlists,
 * and HTTP cleartext personal stream proxy URLs.
 */
object RadioCustomStreams {
    const val CUSTOM_ID_PREFIX = "custom-"
    private const val VERSION = 1
    private var file: File? = null
    private val lock = Any()
    private var started = false

    val streams: SnapshotStateList<RadioStation> = mutableStateListOf()

    fun init(context: Context) {
        if (started) return
        started = true
        val f = File(context.filesDir, "custom_radio_streams.json")
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { load(f) }
    }

    internal fun load(f: File) {
        synchronized(lock) {
            streams.clear()
            if (f.exists()) runCatching { read(f.readText()) }
            file = f
        }
    }

    fun list(): List<RadioStation> = streams.toList()

    /** Validates and adds a custom stream (MP3/AAC, HLS .m3u8, or HTTP cleartext URL). */
    fun add(
        name: String,
        streamUrl: String,
        genre: String = "",
        countryCode: String = "",
    ): RadioStation? {
        val url = streamUrl.trim()
        if (!RadioBrowserApi.playable(url)) return null
        val displayName = name.trim().ifBlank { url.substringAfter("://").substringBefore("/") }
        val hls = RadioBrowserApi.looksHls(url)
        val station = RadioStation(
            stationUuid = CUSTOM_ID_PREFIX + UUID.randomUUID().toString(),
            name = displayName,
            streamUrl = url,
            homepage = "",
            favicon = "",
            tags = listOfNotNull(genre.trim().takeIf { it.isNotBlank() }),
            country = countryCode.trim().uppercase(),
            countryCode = countryCode.trim().uppercase(),
            language = "",
            codec = if (hls) "HLS" else "STREAM",
            bitrateKbps = 0,
            votes = 0,
            clickCount = 0,
            lastCheckOk = true,
            hls = hls,
            source = RadioSource.CUSTOM,
        )
        synchronized(lock) {
            streams.add(0, station)
            reindexSortOrderLocked()
            persistLocked()
        }
        return station
    }

    /**
     * Adds or updates a 24/7 YouTube Live Station.
     * Persists ONLY the stable canonical `videoId` (`ytlive://<videoId>`) — never ephemeral HLS/DASH manifest URLs.
     */
    fun addYouTubeLive(station: RadioStation): RadioStation? {
        val vid = station.youtubeVideoId.ifBlank {
            YouTubeLiveStations.videoIdFromStreamUri(station.streamUrl).orEmpty()
        }
        if (vid.isBlank()) return null
        val canonical = station.copy(
            stationUuid = YouTubeLiveStations.stationUuidFor(vid),
            streamUrl = YouTubeLiveStations.canonicalUri(vid),
            homepage = YouTubeLiveStations.canonicalWatchUrl(vid),
            favicon = YouTubeLiveStations.thumbnailUrlFor(vid, station.favicon),
            source = RadioSource.YOUTUBE,
            youtubeVideoId = vid,
        )
        synchronized(lock) {
            val existingIdx = streams.indexOfFirst { it.stationUuid == canonical.stationUuid }
            if (existingIdx >= 0) {
                streams[existingIdx] = canonical.copy(sortOrder = existingIdx)
            } else {
                streams.add(0, canonical)
            }
            reindexSortOrderLocked()
            persistLocked()
        }
        return canonical
    }

    fun reorder(ids: List<String>): Boolean {
        synchronized(lock) {
            val byId = streams.associateBy { it.stationUuid }
            if (ids.size != byId.size || ids.toSet() != byId.keys) return false
            streams.clear()
            ids.forEachIndexed { idx, id ->
                byId[id]?.let { streams.add(it.copy(sortOrder = idx)) }
            }
            persistLocked()
            return true
        }
    }

    fun remove(stationUuid: String) {
        synchronized(lock) {
            streams.removeAll { it.stationUuid == stationUuid }
            reindexSortOrderLocked()
            persistLocked()
        }
    }

    private fun reindexSortOrderLocked() {
        for (i in streams.indices) {
            if (streams[i].sortOrder != i) {
                streams[i] = streams[i].copy(sortOrder = i)
            }
        }
    }

    private fun persistLocked() {
        val f = file ?: return
        val tmp = File(f.parentFile, f.name + ".tmp")
        runCatching {
            tmp.writeText(write())
            java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }
    }

    internal fun write(): String {
        val arr = JSONArray()
        streams.forEachIndexed { idx, s ->
            val persistedUrl = if (s.isYouTubeLive || s.source == RadioSource.YOUTUBE) {
                val vid = s.youtubeVideoId.ifBlank { YouTubeLiveStations.videoIdFromStreamUri(s.streamUrl).orEmpty() }
                if (vid.isNotBlank()) YouTubeLiveStations.canonicalUri(vid) else s.streamUrl
            } else {
                s.streamUrl
            }
            arr.put(
                JSONObject()
                    .put("uuid", s.stationUuid)
                    .put("name", s.name)
                    .put("url", persistedUrl)
                    .put("favicon", s.favicon)
                    .put("homepage", s.homepage)
                    .put("tags", JSONArray(s.tags))
                    .put("country", s.country)
                    .put("countrycode", s.countryCode)
                    .put("codec", s.codec)
                    .put("hls", s.hls)
                    .put("source", s.source.name)
                    .put("videoId", s.youtubeVideoId)
                    .put("channelName", s.channelName)
                    .put("sortOrder", idx),
            )
        }
        return JSONObject().put("version", VERSION).put("streams", arr).toString()
    }

    internal fun read(text: String) {
        val o = JSONObject(text)
        if (o.optInt("version") != VERSION) return
        val arr = o.optJSONArray("streams") ?: JSONArray()
        val parsed = ArrayList<RadioStation>()
        for (i in 0 until arr.length()) {
            runCatching {
                val obj = arr.getJSONObject(i)
                val uuid = obj.getString("uuid")
                val rawUrl = obj.getString("url")
                val rawSource = runCatching {
                    RadioSource.valueOf(obj.optString("source").uppercase())
                }.getOrNull()
                val ytId = obj.optString("videoId").ifBlank {
                    if (rawSource == RadioSource.YOUTUBE || uuid.startsWith(YouTubeLiveStations.ID_PREFIX) || rawUrl.startsWith(YouTubeLiveStations.STREAM_URI_PREFIX)) {
                        YouTubeLiveStations.videoIdFromStreamUri(rawUrl)
                            ?: uuid.removePrefix(YouTubeLiveStations.ID_PREFIX).takeIf { uuid.startsWith(YouTubeLiveStations.ID_PREFIX) }
                            ?: ""
                    } else ""
                }
                val isYt = rawSource == RadioSource.YOUTUBE || (ytId.isNotBlank() && (uuid.startsWith(YouTubeLiveStations.ID_PREFIX) || rawUrl.startsWith(YouTubeLiveStations.STREAM_URI_PREFIX)))
                if (!isYt && !RadioBrowserApi.playable(rawUrl)) return@runCatching null
                if (isYt && ytId.isBlank()) return@runCatching null
                val url = if (isYt) YouTubeLiveStations.canonicalUri(ytId) else rawUrl
                val tagsJson = obj.optJSONArray("tags")
                val favicon = if (isYt) YouTubeLiveStations.thumbnailUrlFor(ytId, obj.optString("favicon")) else obj.optString("favicon")
                RadioStation(
                    stationUuid = if (isYt) YouTubeLiveStations.stationUuidFor(ytId) else uuid,
                    name = obj.optString("name").ifBlank { if (isYt) "YouTube Live" else url },
                    streamUrl = url,
                    homepage = if (isYt) YouTubeLiveStations.canonicalWatchUrl(ytId) else obj.optString("homepage"),
                    favicon = favicon,
                    tags = (0 until (tagsJson?.length() ?: 0)).map { tagsJson!!.getString(it) },
                    country = obj.optString("country"),
                    countryCode = obj.optString("countrycode"),
                    language = "",
                    codec = obj.optString("codec").ifBlank { if (isYt) "HLS" else "" },
                    bitrateKbps = 0,
                    votes = 0,
                    clickCount = 0,
                    lastCheckOk = true,
                    hls = obj.optBoolean("hls") || isYt || RadioBrowserApi.looksHls(url),
                    source = if (isYt) RadioSource.YOUTUBE else RadioSource.CUSTOM,
                    youtubeVideoId = if (isYt) ytId else "",
                    channelName = obj.optString("channelName"),
                    sortOrder = obj.optInt("sortOrder", i),
                )
            }.getOrNull()?.let { parsed.add(it) }
        }
        parsed.sortedBy { it.sortOrder }.forEach { streams.add(it) }
    }
}
