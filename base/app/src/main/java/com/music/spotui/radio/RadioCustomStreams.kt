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
        )
        synchronized(lock) {
            streams.add(0, station)
            persistLocked()
        }
        return station
    }

    fun remove(stationUuid: String) {
        synchronized(lock) {
            streams.removeAll { it.stationUuid == stationUuid }
            persistLocked()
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
        streams.forEach { s ->
            arr.put(
                JSONObject()
                    .put("uuid", s.stationUuid)
                    .put("name", s.name)
                    .put("url", s.streamUrl)
                    .put("tags", JSONArray(s.tags))
                    .put("country", s.country)
                    .put("countrycode", s.countryCode)
                    .put("codec", s.codec)
                    .put("hls", s.hls),
            )
        }
        return JSONObject().put("version", VERSION).put("streams", arr).toString()
    }

    internal fun read(text: String) {
        val o = JSONObject(text)
        if (o.optInt("version") != VERSION) return
        val arr = o.optJSONArray("streams") ?: JSONArray()
        for (i in 0 until arr.length()) {
            runCatching {
                val obj = arr.getJSONObject(i)
                val url = obj.getString("url")
                if (!RadioBrowserApi.playable(url)) return@runCatching null
                val tagsJson = obj.optJSONArray("tags")
                RadioStation(
                    stationUuid = obj.getString("uuid"),
                    name = obj.optString("name").ifBlank { url },
                    streamUrl = url,
                    homepage = "",
                    favicon = "",
                    tags = (0 until (tagsJson?.length() ?: 0)).map { tagsJson!!.getString(it) },
                    country = obj.optString("country"),
                    countryCode = obj.optString("countrycode"),
                    language = "",
                    codec = obj.optString("codec"),
                    bitrateKbps = 0,
                    votes = 0,
                    clickCount = 0,
                    lastCheckOk = true,
                    hls = obj.optBoolean("hls") || RadioBrowserApi.looksHls(url),
                )
            }.getOrNull()?.let { streams.add(it) }
        }
    }
}
