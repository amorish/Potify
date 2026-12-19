package com.music.spotui.data.local

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.time.Instant
import java.util.zip.ZipInputStream

/**
 * Pure parsers and Storage Access Framework helpers for importing historical listening data
 * (Spotify Extended Streaming History JSON/ZIP, Google Takeout YouTube Music `watch-history.json`)
 * and lossless Audioaura JSON backup/export.
 */
object ListenHistoryImportExport {
    private const val BACKUP_SCHEMA = 1
    private const val DEFAULT_TAKEOUT_PLAY_MS = 180_000L

    data class ImportResult(val parsed: Int, val inserted: Int, val sourceLabel: String)

    /** Parses Spotify Extended Streaming History (`Streaming_History_Audio_*.json` / `endsong_*.json`). */
    fun parseSpotifyHistoryJson(jsonText: String): List<ListenHistory.Listen> {
        val arr = runCatching { JSONArray(jsonText) }.getOrNull() ?: return emptyList()
        val out = ArrayList<ListenHistory.Listen>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val ms = o.optLong("ms_played", 0L)
            if (ms < ListenHistory.MIN_PLAYED_MS) continue
            val ts = o.optString("ts").ifBlank { o.optString("endTime") }
            val atMs = parseTimestampMs(ts) ?: continue
            val episodeName = o.optString("episode_name").takeIf { it.isNotBlank() && it != "null" }
            val bookTitle = o.optString("audiobook_title").takeIf { it.isNotBlank() && it != "null" }
            val chapterTitle = o.optString("audiobook_chapter_title").takeIf { it.isNotBlank() && it != "null" }
            val trackName = o.optString("master_metadata_track_name").takeIf { it.isNotBlank() && it != "null" }
                ?: o.optString("trackName").takeIf { it.isNotBlank() && it != "null" }
            val title = trackName ?: chapterTitle ?: episodeName ?: bookTitle ?: continue
            val artist = o.optString("master_metadata_album_artist_name").takeIf { it.isNotBlank() && it != "null" }
                ?: o.optString("episode_show_name").takeIf { it.isNotBlank() && it != "null" }
                ?: o.optString("artistName").takeIf { it.isNotBlank() && it != "null" }
                ?: bookTitle.orEmpty()
            val album = o.optString("master_metadata_album_album_name").takeIf { it.isNotBlank() && it != "null" }
                ?: bookTitle.orEmpty()
            val uri = o.optString("spotify_track_uri").takeIf { it.isNotBlank() && it != "null" }
                ?: o.optString("spotify_episode_uri").takeIf { it.isNotBlank() && it != "null" }
                ?: o.optString("audiobook_chapter_uri").takeIf { it.isNotBlank() && it != "null" }
                ?: "spotify:import:${title.hashCode()}"
            val source = when {
                chapterTitle != null || bookTitle != null -> ListenHistory.Source.AUDIOBOOK
                episodeName != null -> ListenHistory.Source.PODCAST
                else -> ListenHistory.Source.SPOTIFY
            }
            val artists = artist.split(", ").map { it.trim() }.filter { it.isNotBlank() }.ifEmpty { emptyList() }
            out += ListenHistory.Listen(
                atMs = atMs,
                key = uri,
                title = title,
                artist = artist,
                album = album,
                cover = "",
                playedMs = ms,
                source = source,
                artists = artists,
            )
        }
        return out
    }

    /** Parses Google Takeout `watch-history.json` (preferring YouTube Music entries). */
    fun parseYouTubeTakeoutJson(jsonText: String): List<ListenHistory.Listen> {
        val arr = runCatching { JSONArray(jsonText) }.getOrNull() ?: return emptyList()
        val out = ArrayList<ListenHistory.Listen>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val header = o.optString("header")
            val rawTitle = o.optString("title")
            val titleUrl = o.optString("titleUrl")
            val isMusic = header.contains("YouTube Music", ignoreCase = true) ||
                titleUrl.contains("music.youtube.com", ignoreCase = true)
            if (!isMusic) continue
            val cleanedTitle = rawTitle.removePrefix("Watched ").removePrefix("Listened to ").trim()
            if (cleanedTitle.isBlank() || cleanedTitle.startsWith("http")) continue
            val atMs = parseTimestampMs(o.optString("time")) ?: continue
            val channel = o.optJSONArray("subtitles")
                ?.optJSONObject(0)
                ?.optString("name")
                ?.removeSuffix(" - Topic")
                ?.trim()
                .orEmpty()
            val videoId = titleUrl.substringAfter("v=", "").substringBefore("&").ifBlank { cleanedTitle.hashCode().toString() }
            val artists = if (channel.isNotBlank()) listOf(channel) else emptyList()
            out += ListenHistory.Listen(
                atMs = atMs,
                key = "ytmusic:$videoId",
                title = cleanedTitle,
                artist = channel,
                album = "",
                cover = "",
                playedMs = DEFAULT_TAKEOUT_PLAY_MS,
                source = ListenHistory.Source.YOUTUBE,
                artists = artists,
            )
        }
        return out
    }

    /** Encodes [rows] into an Audioaura JSON backup payload. */
    fun encodeBackupJson(rows: List<ListenHistory.Listen>): String {
        val items = JSONArray()
        for (l in rows) {
            items.put(
                JSONObject()
                    .put("at", l.atMs)
                    .put("key", l.key)
                    .put("title", l.title)
                    .put("artist", l.artist)
                    .put("album", l.album)
                    .put("cover", l.cover)
                    .put("ms", l.playedMs)
                    .put("src", l.source.name)
                    .put("artists", JSONArray(l.artists)),
            )
        }
        return JSONObject()
            .put("app", "Audioaura")
            .put("schema", BACKUP_SCHEMA)
            .put("exportedAtMs", System.currentTimeMillis())
            .put("count", rows.size)
            .put("listens", items)
            .toString(2)
    }

    /** Parses an Audioaura JSON backup payload produced by [encodeBackupJson]. */
    fun parseBackupJson(jsonText: String): List<ListenHistory.Listen> {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("listens") ?: return emptyList()
        val out = ArrayList<ListenHistory.Listen>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val title = o.optString("title").trim()
            val ms = o.optLong("ms", 0L)
            val at = o.optLong("at", 0L)
            if (title.isBlank() || ms < ListenHistory.MIN_PLAYED_MS || at <= 0L) continue
            val artist = o.optString("artist")
            val srcName = o.optString("src", "SPOTIFY")
            val src = runCatching { ListenHistory.Source.valueOf(srcName) }.getOrDefault(ListenHistory.Source.SPOTIFY)
            val artists = o.optJSONArray("artists")?.let { a ->
                List(a.length()) { a.optString(it) }.filter { it.isNotBlank() }
            }.orEmpty().ifEmpty { listOf(artist.substringBefore(",").trim()).filter { it.isNotBlank() } }
            out += ListenHistory.Listen(
                atMs = at,
                key = o.optString("key"),
                title = title,
                artist = artist,
                album = o.optString("album"),
                cover = o.optString("cover"),
                playedMs = ms,
                source = src,
                artists = artists,
            )
        }
        return out
    }

    suspend fun importSpotifyUri(context: Context, uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri).orEmpty()
        val name = uri.lastPathSegment.orEmpty().lowercase()
        val rows = ArrayList<ListenHistory.Listen>()
        resolver.openInputStream(uri)?.use { raw ->
            if (mime.contains("zip") || name.endsWith(".zip")) {
                extractJsonEntriesFromZip(raw) { entryName, text ->
                    if (entryName.lowercase().endsWith(".json")) {
                        rows += parseSpotifyHistoryJson(text)
                    }
                }
            } else {
                rows += parseSpotifyHistoryJson(raw.bufferedReader(Charsets.UTF_8).use { it.readText() })
            }
        }
        val inserted = ListenLedgerDb.insertBatch(rows, importedFrom = "spotify_export")
        ImportResult(parsed = rows.size, inserted = inserted, sourceLabel = "Spotify History")
    }

    suspend fun importYouTubeTakeoutUri(context: Context, uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val rows = parseYouTubeTakeoutJson(text)
        val inserted = ListenLedgerDb.insertBatch(rows, importedFrom = "youtube_takeout")
        ImportResult(parsed = rows.size, inserted = inserted, sourceLabel = "YouTube Takeout")
    }

    suspend fun importBackupUri(context: Context, uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val rows = parseBackupJson(text)
        val inserted = ListenLedgerDb.insertBatch(rows, importedFrom = "audioaura_backup")
        ImportResult(parsed = rows.size, inserted = inserted, sourceLabel = "Audioaura Backup")
    }

    suspend fun exportBackupUri(context: Context, uri: Uri): Int = withContext(Dispatchers.IO) {
        val rows = ListenHistory.allUnified()
        val json = encodeBackupJson(rows)
        context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
            it.write(json)
        }
        rows.size
    }

    private fun extractJsonEntriesFromZip(input: InputStream, onEntry: (String, String) -> Unit) {
        ZipInputStream(input).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && entry.name.endsWith(".json", ignoreCase = true)) {
                    val bytes = zis.readBytes()
                    onEntry(entry.name, bytes.toString(Charsets.UTF_8))
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    private fun parseTimestampMs(raw: String): Long? {
        if (raw.isBlank()) return null
        return runCatching { Instant.parse(raw).toEpochMilli() }.getOrElse {
            runCatching {
                val normalized = raw.replace(" ", "T").let { if (it.endsWith("Z")) it else "${it}Z" }
                Instant.parse(normalized).toEpochMilli()
            }.getOrNull()
        }
    }
}
