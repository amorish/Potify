package com.music.spotui.data.api

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Fetches artist (and optional song) summaries from Wikipedia's REST API:
 * `https://en.wikipedia.org/api/rest_v1/page/summary/{urlEncodedTitle}`
 * with Wikimedia-compliant descriptive `User-Agent`, disambiguation search fallback,
 * and two-tier memory + disk caching for instant repeat loads and offline fallback.
 */
object WikipediaArtistClient {
    enum class Source { LIVE, CACHED, OFFLINE_PREVIEW }

    data class WikiSummary(
        val key: String,
        val title: String,
        val extract: String,
        val description: String = "",
        val thumbnailUrl: String = "",
        val pageUrl: String = "",
        val source: Source = Source.LIVE,
        val quickFacts: List<String> = emptyList(),
        val fetchedAtMs: Long = System.currentTimeMillis(),
    )

    private const val USER_AGENT = "Audioaura/1.0 (https://github.com/jasonbburks/Audioaura; Android media player)"
    private const val CACHE_FILE = "wikipedia_summaries.json"
    private const val MAX_DISK_ENTRIES = 120
    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    private val memory = ConcurrentHashMap<String, WikiSummary>()
    @Volatile private var diskLoaded = false

    fun normalizeKey(query: String): String =
        query.trim().lowercase().replace(Regex("\\s+"), " ")

    /** Instant memory/disk lookup without network I/O. */
    fun cached(context: Context, query: String): WikiSummary? {
        ensureDiskLoaded(context)
        val key = normalizeKey(query)
        return memory[key]?.copy(source = Source.CACHED)
    }

    suspend fun fetchArtist(
        context: Context,
        artistName: String,
        forceLive: Boolean = false,
    ): WikiSummary? = withContext(Dispatchers.IO) {
        val clean = artistName
            .split(",", "•", "feat.", "ft.", "&")
            .firstOrNull()
            ?.trim()
            .orEmpty()
        if (clean.isBlank()) return@withContext null
        ensureDiskLoaded(context)
        val key = normalizeKey(clean)

        if (!forceLive) {
            memory[key]?.let { return@withContext it.copy(source = Source.CACHED) }
        }

        // Attempt 1: direct summary lookup
        val direct = fetchSummary(clean, key)
            ?: fetchSummary("$clean (band)", key)
            ?: fetchSummary("$clean (musician)", key)
            ?: searchFallback(clean, key)

        if (direct != null) {
            memory[key] = direct
            persistDisk(context)
            return@withContext direct
        }

        // Fallback to stale cache if live failed (offline / rate limited)
        memory[key]?.let { return@withContext it.copy(source = Source.OFFLINE_PREVIEW) }
        null
    }

    /** Optional song article link lookup (non-blocking). */
    suspend fun fetchSongUrl(songTitle: String, artistName: String): String? =
        fetchSongSummary(null, songTitle, artistName)?.pageUrl?.takeIf { it.isNotBlank() }
            ?: withContext(Dispatchers.IO) {
                val cleanTitle = songTitle.trim()
                if (cleanTitle.isBlank()) return@withContext null
                searchFirstUrl("$cleanTitle $artistName song".trim())
            }

    /** Cached REST v1 summary for a song article (used in About This Song when Genius has no blurb). */
    suspend fun fetchSongSummary(
        context: Context?,
        songTitle: String,
        artistName: String,
    ): WikiSummary? = withContext(Dispatchers.IO) {
        val cleanTitle = songTitle.trim()
        if (cleanTitle.isBlank()) return@withContext null
        val key = normalizeKey("song:$cleanTitle:${artistName.substringBefore(',').trim()}")
        if (context != null) ensureDiskLoaded(context)
        memory[key]?.let { return@withContext it.copy(source = Source.CACHED) }
        val found = fetchSummary("$cleanTitle (song)", key)
            ?: fetchSummary("$cleanTitle (${artistName.substringBefore(',').trim()} song)", key)
            ?: fetchSummary(cleanTitle, key)?.takeIf {
                val d = it.description.lowercase()
                d.contains("song") || d.contains("single") || d.contains("track") || d.contains("recording")
            }
        if (found != null) {
            memory[key] = found
            if (context != null) persistDisk(context)
            return@withContext found
        }
        null
    }

    private fun fetchSummary(title: String, cacheKey: String): WikiSummary? = runCatching {
        val encoded = URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
        val req = Request.Builder()
            .url("https://en.wikipedia.org/api/rest_v1/page/summary/$encoded")
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val body = resp.body?.string().orEmpty()
            parseSummaryJson(body, cacheKey, Source.LIVE)
        }
    }.getOrNull()

    private fun searchFallback(query: String, cacheKey: String): WikiSummary? = runCatching {
        val encoded = URLEncoder.encode("$query musician OR band", "UTF-8")
        val req = Request.Builder()
            .url("https://en.wikipedia.org/w/api.php?action=opensearch&search=$encoded&limit=3&format=json")
            .header("User-Agent", USER_AGENT)
            .build()
        val titles = http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use emptyList()
            val arr = JSONArray(resp.body?.string().orEmpty())
            val names = arr.optJSONArray(1) ?: return@use emptyList()
            (0 until names.length()).mapNotNull { names.optString(it).takeIf(String::isNotBlank) }
        }
        titles.firstNotNullOfOrNull { fetchSummary(it, cacheKey) }
    }.getOrNull()

    private fun searchFirstUrl(query: String): String? = runCatching {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val req = Request.Builder()
            .url("https://en.wikipedia.org/w/api.php?action=opensearch&search=$encoded&limit=2&format=json")
            .header("User-Agent", USER_AGENT)
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val arr = JSONArray(resp.body?.string().orEmpty())
            arr.optJSONArray(3)?.optString(0)?.takeIf { it.startsWith("https://") }
        }
    }.getOrNull()

    internal fun parseSummaryJson(raw: String, cacheKey: String, source: Source): WikiSummary? {
        if (raw.isBlank()) return null
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val type = obj.optString("type")
        if (type.equals("disambiguation", ignoreCase = true)) return null
        val extract = obj.optString("extract").trim()
        val title = obj.optString("title").trim()
        if (title.isBlank() || extract.isBlank()) return null
        val desc = obj.optString("description").trim()
        val thumb = obj.optJSONObject("thumbnail")?.optString("source").orEmpty()
        val pageUrl = obj.optJSONObject("content_urls")?.optJSONObject("desktop")?.optString("page").orEmpty()
        return WikiSummary(
            key = cacheKey,
            title = title,
            extract = extract,
            description = desc,
            thumbnailUrl = thumb,
            pageUrl = pageUrl,
            source = source,
            quickFacts = extractQuickFacts(desc, extract),
        )
    }

    internal fun extractQuickFacts(description: String, extract: String): List<String> {
        val facts = mutableListOf<String>()
        if (description.isNotBlank()) facts += description.replaceFirstChar(Char::uppercase).take(36)
        val years = Regex("""\b(19|20)\d{2}\s*[–-]\s*((19|20)\d{2}|present)\b""", RegexOption.IGNORE_CASE)
            .find(extract)?.value
        if (years != null) facts += years
        val origin = Regex("""\b(?:formed in|from|born in)\s+([A-Z][A-Za-z\s,]{2,28})""").find(extract)?.groupValues?.getOrNull(1)
            ?.substringBefore(".")?.substringBefore(" in ")?.trim()
        if (!origin.isNullOrBlank() && origin.length <= 28) facts += origin
        return facts.distinct().take(3)
    }

    private fun ensureDiskLoaded(context: Context) {
        if (diskLoaded) return
        synchronized(this) {
            if (diskLoaded) return
            val f = File(context.cacheDir, CACHE_FILE)
            if (f.isFile) {
                runCatching {
                    val arr = JSONArray(f.readText())
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val key = o.optString("key")
                        if (key.isBlank()) continue
                        val factsJson = o.optJSONArray("facts")
                        memory[key] = WikiSummary(
                            key = key,
                            title = o.optString("title"),
                            extract = o.optString("extract"),
                            description = o.optString("description"),
                            thumbnailUrl = o.optString("thumb"),
                            pageUrl = o.optString("url"),
                            source = Source.CACHED,
                            quickFacts = (0 until (factsJson?.length() ?: 0)).map { factsJson!!.getString(it) },
                            fetchedAtMs = o.optLong("at"),
                        )
                    }
                }
            }
            diskLoaded = true
        }
    }

    private fun persistDisk(context: Context) {
        runCatching {
            val entries = memory.values.sortedByDescending { it.fetchedAtMs }.take(MAX_DISK_ENTRIES)
            val arr = JSONArray()
            entries.forEach { s ->
                arr.put(
                    JSONObject()
                        .put("key", s.key)
                        .put("title", s.title)
                        .put("extract", s.extract)
                        .put("description", s.description)
                        .put("thumb", s.thumbnailUrl)
                        .put("url", s.pageUrl)
                        .put("facts", JSONArray(s.quickFacts))
                        .put("at", s.fetchedAtMs),
                )
            }
            val f = File(context.cacheDir, CACHE_FILE)
            val tmp = File(context.cacheDir, "$CACHE_FILE.tmp")
            tmp.writeText(arr.toString())
            java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
