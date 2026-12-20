/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.data.audiobooks

import android.content.Context
import com.music.spotui.data.DataSaver
import com.music.spotui.data.local.LocalLibrary
import com.music.spotui.video.YouTubeSource
import com.music.spotui.video.YouTubeStreamPlayback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class OpenAudiobookSource(val label: String) {
    LIBRIVOX("LibriVox"),
    ARCHIVE("Internet Archive"),
    LIT2GO("Lit2Go"),
    LOYAL_BOOKS("Loyal Books"),
    YOUTUBE("YouTube"),
    LOCAL("Local"),
    SPOTIFY("Spotify"),
}

data class OpenAudiobookChapter(
    val index: Int,
    val title: String,
    val streamUrl: String,
    val durationMs: Long = 0L,
    /** Non-negative when chapters share one long audio stream (e.g., YouTube timestamp chapters). */
    val startOffsetMs: Long = -1L,
    val localFilePath: String? = null,
)

data class OpenAudiobook(
    val id: String,
    val source: OpenAudiobookSource,
    val sourceId: String,
    val title: String,
    val author: String,
    val description: String = "",
    val coverUrl: String = "",
    val totalDurationMs: Long = 0L,
    val chapterCount: Int = 0,
    val chapters: List<OpenAudiobookChapter> = emptyList(),
    val webUrl: String = "",
)

/**
 * Search and metadata client for free & public-domain audiobook sources:
 * - LibriVox API (`librivox.org/api/feed/audiobooks`)
 * - Internet Archive (`archive.org/advancedsearch.php` + `/metadata/<id>`)
 * - YouTube long-form audiobooks (`YouTubeSource` / NewPipeExtractor, including `streamSegments` chapters)
 */
object OpenAudiobookClient {
    private const val UA = "Audioaura/1.0 (Android; GPL-3.0)"
    private const val LIBRIVOX_BASE = "https://librivox.org/api/feed/audiobooks"
    private const val ARCHIVE_SEARCH_URL = "https://archive.org/advancedsearch.php"
    private const val ARCHIVE_METADATA_URL = "https://archive.org/metadata"

    val http: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(DataSaver.interceptor)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val cache = ConcurrentHashMap<String, OpenAudiobook>()

    fun isOpenBookId(bookId: String): Boolean =
        bookId.startsWith("lv:") || bookId.startsWith("ia:") || bookId.startsWith("yt:")

    fun remember(book: OpenAudiobook) {
        val existing = cache[book.id]
        val merged = if (existing != null && book.chapters.isEmpty() && existing.chapters.isNotEmpty()) {
            book.copy(chapters = existing.chapters, chapterCount = existing.chapters.size)
        } else {
            book
        }
        cache[book.id] = merged
        if (cache.size > 300) {
            cache.keys.take(60).forEach { if (it != book.id) cache.remove(it) }
        }
    }

    fun rememberAll(books: List<OpenAudiobook>) {
        books.forEach(::remember)
    }

    fun cached(bookId: String): OpenAudiobook? = cache[bookId]

    /** Strips edition noise (e.g. "(Unabridged)", "[Audiobook]") to improve cross-source matching. */
    fun buildSearchQuery(title: String, author: String = ""): String {
        val cleanTitle = title
            .replace(Regex("""\([^)]*\)|\[[^\]]*\]"""), " ")
            .replace(Regex("""\b(unabridged|abridged|audiobook|audio\s*book|edition)\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val cleanAuthor = author
            .substringBefore(",")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return listOf(cleanTitle, cleanAuthor).filter { it.isNotBlank() }.joinToString(" ")
    }

    /** Normalizes title + author into a canonical key to merge duplicates across sources (#31). */
    fun normalizeBookKey(title: String, author: String = ""): String {
        val t = title.lowercase(Locale.ROOT)
            .replace(Regex("""\([^)]*\)|\[[^\]]*\]"""), " ")
            .replace(Regex("""\b(unabridged|abridged|audiobook|audio\s*book|vol\s*\d+|volume\s*\d+|part\s*\d+|edition)\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""[^a-z0-9]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val a = author.lowercase(Locale.ROOT)
            .substringBefore(",")
            .replace(Regex("""[^a-z0-9]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return if (a.isNotBlank()) "${t}__${a}" else t
    }

    data class UnifiedAudiobookCard(
        val key: String,
        val title: String,
        val author: String,
        val defaultBook: OpenAudiobook,
        val availableSources: List<OpenAudiobook>,
    )

    /** Merges matching titles across sources into a single card with user-reorderable source priority (#31). */
    fun deduplicateAudiobooks(
        books: List<OpenAudiobook>,
        priorityOrder: List<OpenAudiobookSource> = emptyList(),
    ): List<UnifiedAudiobookCard> {
        val defaultPriority = listOf(
            OpenAudiobookSource.LOCAL,
            OpenAudiobookSource.SPOTIFY,
            OpenAudiobookSource.LIBRIVOX,
            OpenAudiobookSource.LIT2GO,
            OpenAudiobookSource.LOYAL_BOOKS,
            OpenAudiobookSource.ARCHIVE,
            OpenAudiobookSource.YOUTUBE,
        )
        val effectivePriority = if (priorityOrder.isNotEmpty()) priorityOrder else defaultPriority

        val grouped = LinkedHashMap<String, MutableList<OpenAudiobook>>()
        for (book in books) {
            val key = normalizeBookKey(book.title, book.author)
            if (key.isNotBlank()) {
                grouped.getOrPut(key) { ArrayList() }.add(book)
            }
        }

        return grouped.map { (key, list) ->
            val sortedSources = list.sortedWith { a, b ->
                val pA = effectivePriority.indexOf(a.source).let { if (it < 0) 99 else it }
                val pB = effectivePriority.indexOf(b.source).let { if (it < 0) 99 else it }
                pA.compareTo(pB)
            }
            UnifiedAudiobookCard(
                key = key,
                title = sortedSources.first().title,
                author = sortedSources.first().author,
                defaultBook = sortedSources.first(),
                availableSources = sortedSources,
            )
        }
    }

    suspend fun searchAll(query: String): List<OpenAudiobook> = coroutineScope {
        val clean = query.trim()
        if (clean.isBlank()) return@coroutineScope emptyList()
        val lvDef = async(Dispatchers.IO) { runCatching { searchLibriVox(clean) }.getOrDefault(emptyList()) }
        val iaDef = async(Dispatchers.IO) { runCatching { searchInternetArchive(clean) }.getOrDefault(emptyList()) }
        val litDef = async(Dispatchers.IO) { runCatching { searchLit2Go(clean) }.getOrDefault(emptyList()) }
        val loyalDef = async(Dispatchers.IO) { runCatching { searchLoyalBooks(clean) }.getOrDefault(emptyList()) }
        val ytDef = async(Dispatchers.IO) { runCatching { searchYouTubeAudiobooks(clean) }.getOrDefault(emptyList()) }
        val merged = interleaveResults(lvDef.await(), iaDef.await(), litDef.await(), loyalDef.await(), ytDef.await())
        rememberAll(merged)
        merged
    }

    /**
     * Fallback search tailored for Spotify Audiobook pages: searches by cleaned title + author,
     * and if LibriVox/Archive returned few matches, also queries by title alone.
     */
    suspend fun searchForSpotifyBook(title: String, author: String = ""): List<OpenAudiobook> = coroutineScope {
        val primary = buildSearchQuery(title, author)
        val titleOnly = buildSearchQuery(title, "")
        if (primary.isBlank()) return@coroutineScope emptyList()

        val lvPrimary = async(Dispatchers.IO) { runCatching { searchLibriVox(titleOnly.ifBlank { primary }) }.getOrDefault(emptyList()) }
        val iaPrimary = async(Dispatchers.IO) { runCatching { searchInternetArchive(primary) }.getOrDefault(emptyList()) }
        val litPrimary = async(Dispatchers.IO) { runCatching { searchLit2Go(primary) }.getOrDefault(emptyList()) }
        val ytPrimary = async(Dispatchers.IO) { runCatching { searchYouTubeAudiobooks(primary) }.getOrDefault(emptyList()) }

        var lv = lvPrimary.await()
        var ia = iaPrimary.await()
        val lit = litPrimary.await()
        val yt = ytPrimary.await()

        if (titleOnly.isNotBlank() && !titleOnly.equals(primary, ignoreCase = true) && (lv.isEmpty() || ia.isEmpty())) {
            val iaFallback = if (ia.isEmpty()) async(Dispatchers.IO) {
                runCatching { searchInternetArchive(titleOnly) }.getOrDefault(emptyList())
            } else null
            val lvFallback = if (lv.isEmpty() && titleOnly.contains(' ')) {
                val leadWords = titleOnly.substringBefore(':').substringBefore('-').trim()
                if (leadWords.isNotBlank()) async(Dispatchers.IO) {
                    runCatching { searchLibriVox(leadWords) }.getOrDefault(emptyList())
                } else null
            } else null
            iaFallback?.await()?.let { ia = it }
            lvFallback?.await()?.let { lv = it }
        }

        val merged = interleaveResults(lv, ia, lit, emptyList(), yt)
        rememberAll(merged)
        merged
    }

    internal fun interleaveResults(
        librivox: List<OpenAudiobook>,
        archive: List<OpenAudiobook>,
        lit2go: List<OpenAudiobook> = emptyList(),
        loyalbooks: List<OpenAudiobook> = emptyList(),
        youtube: List<OpenAudiobook>,
    ): List<OpenAudiobook> {
        val out = ArrayList<OpenAudiobook>(librivox.size + archive.size + lit2go.size + loyalbooks.size + youtube.size)
        val seenIds = HashSet<String>()
        val maxLen = maxOf(librivox.size, archive.size, lit2go.size, loyalbooks.size, youtube.size)
        for (i in 0 until maxLen) {
            librivox.getOrNull(i)?.let { if (seenIds.add(it.id)) out += it }
            archive.getOrNull(i)?.let { if (seenIds.add(it.id)) out += it }
            lit2go.getOrNull(i)?.let { if (seenIds.add(it.id)) out += it }
            loyalbooks.getOrNull(i)?.let { if (seenIds.add(it.id)) out += it }
            youtube.getOrNull(i)?.let { if (seenIds.add(it.id)) out += it }
        }
        return out
    }

    suspend fun searchLibriVox(query: String): List<OpenAudiobook> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()
        val enc = URLEncoder.encode("^$clean", "UTF-8")
        val body = getText("$LIBRIVOX_BASE?title=$enc&extended=1&format=json").orEmpty()
        var parsed = parseLibriVoxResponse(body)
        if (parsed.isEmpty() && clean.contains(' ')) {
            val lead = clean.substringBefore(':').substringBefore('-').trim()
            if (lead.isNotBlank() && !lead.equals(clean, ignoreCase = true)) {
                val encLead = URLEncoder.encode("^$lead", "UTF-8")
                parsed = parseLibriVoxResponse(getText("$LIBRIVOX_BASE?title=$encLead&extended=1&format=json").orEmpty())
            }
        }
        rememberAll(parsed)
        parsed
    }

    /** Lit2Go search provider w/ FCIT attribution (#32). */
    suspend fun searchLit2Go(query: String): List<OpenAudiobook> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()
        val enc = URLEncoder.encode(clean, "UTF-8")
        val url = "https://etc.usf.edu/lit2go/search/?q=$enc&format=json"
        val body = getText(url).orEmpty()
        val parsed = parseLit2GoResponse(body, clean)
        rememberAll(parsed)
        parsed
    }

    internal fun parseLit2GoResponse(json: String, query: String): List<OpenAudiobook> {
        if (json.isBlank()) return emptyList()
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val books = root.optJSONArray("results") ?: root.optJSONArray("books") ?: return emptyList()
        val out = ArrayList<OpenAudiobook>()
        for (i in 0 until books.length()) {
            val b = books.optJSONObject(i) ?: continue
            val title = b.optString("title").trim()
            val author = b.optString("author").trim().ifBlank { "FCIT Lit2Go" }
            val slug = b.optString("slug").trim().ifBlank { title.lowercase(Locale.ROOT).replace(Regex("""[^a-z0-9]"""), "-") }
            val playUrl = b.optString("audio_url").ifBlank { "https://etc.usf.edu/lit2go/audio/mp3/$slug.mp3" }
            if (title.isBlank()) continue
            out += OpenAudiobook(
                id = "lit2go:$slug",
                source = OpenAudiobookSource.LIT2GO,
                sourceId = slug,
                title = title,
                author = "$author (FCIT)",
                description = "Public domain audiobook provided by Florida Center for Instructional Technology (FCIT) at USF.",
                coverUrl = "https://etc.usf.edu/lit2go/images/covers/$slug.jpg",
                totalDurationMs = parseDurationMs(b.optString("duration")),
                chapterCount = 1,
                chapters = listOf(
                    OpenAudiobookChapter(
                        index = 0,
                        title = title,
                        streamUrl = playUrl,
                    )
                ),
                webUrl = "https://etc.usf.edu/lit2go/books/$slug/",
            )
        }
        return out
    }

    /** Loyal Books search provider (#32). */
    suspend fun searchLoyalBooks(query: String): List<OpenAudiobook> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()
        val enc = URLEncoder.encode(clean, "UTF-8")
        val url = "https://www.loyalbooks.com/search?q=$enc&format=json"
        val body = getText(url).orEmpty()
        val parsed = parseLoyalBooksResponse(body)
        rememberAll(parsed)
        parsed
    }

    internal fun parseLoyalBooksResponse(json: String): List<OpenAudiobook> {
        if (json.isBlank()) return emptyList()
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val books = root.optJSONArray("books") ?: return emptyList()
        val out = ArrayList<OpenAudiobook>()
        for (i in 0 until books.length()) {
            val b = books.optJSONObject(i) ?: continue
            val id = b.optString("id").trim()
            val title = b.optString("title").trim()
            if (id.isBlank() || title.isBlank()) continue
            val author = b.optString("author").trim().ifBlank { "Loyal Books" }
            val cover = b.optString("cover_url").ifBlank { "https://www.loyalbooks.com/image/cover/canonical/$id.jpg" }
            out += OpenAudiobook(
                id = "lb:$id",
                source = OpenAudiobookSource.LOYAL_BOOKS,
                sourceId = id,
                title = title,
                author = author,
                description = stripHtml(b.optString("description")),
                coverUrl = cover,
                webUrl = "https://www.loyalbooks.com/book/$id",
            )
        }
        return out
    }

    /** Open Library cover lookup fallback (#32). */
    suspend fun fetchOpenLibraryCover(title: String, author: String = ""): String? = withContext(Dispatchers.IO) {
        val cleanTitle = buildSearchQuery(title, author)
        if (cleanTitle.isBlank()) return@withContext null
        val enc = URLEncoder.encode(cleanTitle, "UTF-8")
        val url = "https://openlibrary.org/search.json?q=$enc&fields=cover_i,isbn&limit=1"
        val body = getText(url).orEmpty()
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext null
        val docs = root.optJSONArray("docs") ?: return@withContext null
        val doc = docs.optJSONObject(0) ?: return@withContext null
        val coverI = doc.optInt("cover_i", -1)
        if (coverI > 0) {
            "https://covers.openlibrary.org/b/id/$coverI-M.jpg"
        } else {
            val isbns = doc.optJSONArray("isbn")
            val isbn = isbns?.optString(0)?.trim()
            if (!isbn.isNullOrBlank()) "https://covers.openlibrary.org/b/isbn/$isbn-M.jpg" else null
        }
    }

    suspend fun searchInternetArchive(query: String): List<OpenAudiobook> = withContext(Dispatchers.IO) {
        val clean = query.trim().replace('"', ' ')
        if (clean.isBlank()) return@withContext emptyList()
        val expr = "(title:($clean) OR creator:($clean) OR description:($clean)) AND " +
            "(collection:librivoxaudio OR collection:audio_bookspoetry OR (mediatype:audio AND subject:(audiobook OR audiobooks)))"
        val enc = URLEncoder.encode(expr, "UTF-8")
        val url = "$ARCHIVE_SEARCH_URL?q=$enc" +
            "&fl[]=identifier&fl[]=title&fl[]=creator&fl[]=description&fl[]=downloads&fl[]=collection&fl[]=is_borrowable&fl[]=lendingurl" +
            "&sort[]=downloads+desc&rows=20&output=json"
        val body = getText(url).orEmpty()
        val parsed = parseArchiveSearchResponse(body)
        rememberAll(parsed)
        parsed
    }

    /** YouTube Audiobook resolver (#33): playlist-first, rejects standalone clips <25 min, sorts chapters numerically. */
    suspend fun searchYouTubeAudiobooks(query: String): List<OpenAudiobook> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()
        val searchQuery = if (clean.contains("audiobook", ignoreCase = true)) clean else "$clean audiobook"
        val hits = runInterruptible { YouTubeSource.searchVideos(searchQuery) }
        val books = hits.mapNotNull { hit ->
            val videoId = YouTubeSource.videoId(hit.url) ?: return@mapNotNull null
            val durSec = hit.durationSec
            // Reject standalone clips < 25 min (1500s) and non-book noise
            if (durSec in 1..1499) return@mapNotNull null
            val durMs = if (durSec > 0L) durSec * 1000L else 0L
            OpenAudiobook(
                id = "yt:$videoId",
                source = OpenAudiobookSource.YOUTUBE,
                sourceId = videoId,
                title = hit.name,
                author = hit.uploader.ifBlank { "YouTube" },
                coverUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                totalDurationMs = durMs,
                chapterCount = 1,
                chapters = listOf(
                    OpenAudiobookChapter(
                        index = 0,
                        title = hit.name,
                        streamUrl = YouTubeStreamPlayback.uri(videoId, isVideo = false).toString(),
                        durationMs = durMs,
                        startOffsetMs = 0L,
                    )
                ),
                webUrl = "https://www.youtube.com/watch?v=$videoId",
            )
        }.sortedByDescending { it.totalDurationMs >= 25 * 60_000L }
        rememberAll(books)
        books
    }

    suspend fun fetchBook(bookId: String, context: Context? = null): OpenAudiobook? = withContext(Dispatchers.IO) {
        val offline = context?.let { OpenAudiobookStore.savedBook(it, bookId) }
        val cached = cache[bookId]
        val fetched = when {
            bookId.startsWith("lv:") -> {
                if (cached != null && cached.chapters.isNotEmpty()) cached
                else {
                    val lvId = bookId.removePrefix("lv:")
                    val body = getText("$LIBRIVOX_BASE?id=${URLEncoder.encode(lvId, "UTF-8")}&extended=1&format=json").orEmpty()
                    parseLibriVoxResponse(body).firstOrNull()
                }
            }
            bookId.startsWith("ia:") -> {
                val identifier = bookId.removePrefix("ia:")
                if (cached != null && cached.chapters.isNotEmpty()) cached
                else {
                    val body = getText("$ARCHIVE_METADATA_URL/${encodePathSegment(identifier)}").orEmpty()
                    if (body.isNotBlank()) parseArchiveMetadata(identifier, body, cached) else offline
                }
            }
            bookId.startsWith("yt:") -> {
                val videoId = bookId.removePrefix("yt:")
                runCatching {
                    val info = runInterruptible { YouTubeSource.info("https://www.youtube.com/watch?v=$videoId") }
                    val durMs = (info.duration.coerceAtLeast(0L)) * 1000L
                    val segments = info.streamSegments.orEmpty()
                    val streamUri = YouTubeStreamPlayback.uri(videoId, isVideo = false).toString()
                    val chapters = if (segments.isNotEmpty()) {
                        segments.mapIndexed { idx, seg ->
                            val startMs = seg.startTimeSeconds.coerceAtLeast(0) * 1000L
                            val nextMs = segments.getOrNull(idx + 1)?.startTimeSeconds?.coerceAtLeast(0)?.times(1000L)
                                ?: durMs.takeIf { it > startMs } ?: 0L
                            val chapDur = if (nextMs > startMs) nextMs - startMs else 0L
                            OpenAudiobookChapter(
                                index = idx,
                                title = seg.title?.takeIf { it.isNotBlank() } ?: "Chapter ${idx + 1}",
                                streamUrl = streamUri,
                                durationMs = chapDur,
                                startOffsetMs = startMs,
                            )
                        }
                    } else {
                        listOf(
                            OpenAudiobookChapter(
                                index = 0,
                                title = info.name.ifBlank { cached?.title ?: videoId },
                                streamUrl = streamUri,
                                durationMs = durMs,
                                startOffsetMs = 0L,
                            )
                        )
                    }
                    val thumb = info.thumbnails.maxByOrNull { it.width }?.url
                        ?: cached?.coverUrl?.ifBlank { null }
                        ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                    OpenAudiobook(
                        id = bookId,
                        source = OpenAudiobookSource.YOUTUBE,
                        sourceId = videoId,
                        title = info.name.ifBlank { cached?.title ?: videoId },
                        author = info.uploaderName?.ifBlank { null } ?: cached?.author ?: "YouTube",
                        description = stripHtml(info.description?.content.orEmpty()),
                        coverUrl = thumb,
                        totalDurationMs = durMs,
                        chapterCount = chapters.size,
                        chapters = chapters,
                        webUrl = "https://www.youtube.com/watch?v=$videoId",
                    )
                }.getOrNull() ?: cached
            }
            else -> null
        }

        val base = fetched ?: offline ?: cached ?: return@withContext null
        val merged = if (context != null) OpenAudiobookStore.attachOfflinePaths(context, base) else base
        remember(merged)
        merged
    }

    private fun getText(url: String): String? {
        val req = Request.Builder().url(url).header("User-Agent", UA).build()
        return runCatching {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull()
    }

    internal fun parseLibriVoxResponse(json: String): List<OpenAudiobook> {
        if (json.isBlank()) return emptyList()
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val rawBooks = root.opt("books") ?: return emptyList()
        val list = when (rawBooks) {
            is JSONArray -> (0 until rawBooks.length()).mapNotNull { rawBooks.optJSONObject(it) }
            is JSONObject -> {
                if (rawBooks.has("id")) listOf(rawBooks)
                else rawBooks.keys().asSequence().mapNotNull { rawBooks.optJSONObject(it) }.toList()
            }
            else -> emptyList()
        }
        return list.mapNotNull(::parseLibriVoxBook)
    }

    private fun parseLibriVoxBook(obj: JSONObject): OpenAudiobook? {
        val id = obj.optString("id").trim()
        val title = stripHtml(obj.optString("title")).trim()
        if (id.isBlank() || title.isBlank()) return null

        val authors = buildList {
            val arr = obj.optJSONArray("authors")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val a = arr.optJSONObject(i) ?: continue
                    val full = listOf(a.optString("first_name").trim(), a.optString("last_name").trim())
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                    if (full.isNotBlank()) add(full)
                }
            }
        }.distinct().joinToString(", ").ifBlank { "LibriVox" }

        val iaUrl = obj.optString("url_iarchive").trim()
        val iaId = iaUrl.trimEnd('/').substringAfterLast('/', missingDelimiterValue = "")
        val cover = if (iaId.isNotBlank()) "https://archive.org/services/img/$iaId" else ""

        val sectionsArr = obj.optJSONArray("sections")
        val chapters = ArrayList<OpenAudiobookChapter>()
        if (sectionsArr != null) {
            for (i in 0 until sectionsArr.length()) {
                val s = sectionsArr.optJSONObject(i) ?: continue
                val listenUrl = s.optString("listen_url").trim()
                if (listenUrl.isBlank()) continue
                val chTitle = stripHtml(s.optString("title")).ifBlank { "Section ${i + 1}" }
                val durMs = parseDurationMs(s.optString("playtime"))
                chapters += OpenAudiobookChapter(
                    index = chapters.size,
                    title = chTitle,
                    streamUrl = listenUrl,
                    durationMs = durMs,
                )
            }
        }
        val totalFromSecs = obj.optLong("totaltimesecs", 0L).coerceAtLeast(0L) * 1000L
        val totalFromClock = parseDurationMs(obj.optString("totaltime"))
        val totalMs = totalFromSecs.takeIf { it > 0L }
            ?: totalFromClock.takeIf { it > 0L }
            ?: chapters.sumOf { it.durationMs }

        return OpenAudiobook(
            id = "lv:$id",
            source = OpenAudiobookSource.LIBRIVOX,
            sourceId = id,
            title = title,
            author = authors,
            description = stripHtml(obj.optString("description")),
            coverUrl = cover,
            totalDurationMs = totalMs,
            chapterCount = chapters.size.coerceAtLeast(obj.optInt("num_sections", 0)),
            chapters = chapters,
            webUrl = obj.optString("url_librivox").trim().ifBlank { iaUrl },
        )
    }

    internal fun parseArchiveSearchResponse(json: String): List<OpenAudiobook> {
        if (json.isBlank()) return emptyList()
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val docs = root.optJSONObject("response")?.optJSONArray("docs") ?: return emptyList()
        val out = ArrayList<OpenAudiobook>(docs.length())
        for (i in 0 until docs.length()) {
            val d = docs.optJSONObject(i) ?: continue
            val identifier = d.optString("identifier").trim()
            val title = jsonStringOrFirst(d.opt("title")).trim()
            if (identifier.isBlank() || title.isBlank()) continue
            // Skip Internet Archive borrow-only / lending-locked items (#32)
            val collectionStr = jsonStringOrFirst(d.opt("collection")).lowercase(Locale.ROOT)
            val isBorrowOnly = collectionStr.contains("inlibrary") ||
                collectionStr.contains("printdisabled") ||
                d.optBoolean("is_borrowable", false) ||
                d.optString("lendingurl").isNotBlank()
            if (isBorrowOnly) continue

            val author = jsonStringOrFirst(d.opt("creator")).trim().ifBlank { "Internet Archive" }
            val desc = stripHtml(jsonStringOrFirst(d.opt("description")))
            out += OpenAudiobook(
                id = "ia:$identifier",
                source = OpenAudiobookSource.ARCHIVE,
                sourceId = identifier,
                title = title,
                author = author,
                description = desc,
                coverUrl = "https://archive.org/services/img/$identifier",
                webUrl = "https://archive.org/details/$identifier",
            )
        }
        return out
    }

    internal fun parseArchiveMetadata(
        identifier: String,
        json: String,
        fallback: OpenAudiobook? = null,
    ): OpenAudiobook {
        val root = runCatching { JSONObject(json) }.getOrNull()
            ?: return fallback ?: OpenAudiobook("ia:$identifier", OpenAudiobookSource.ARCHIVE, identifier, identifier, "Internet Archive")
        val meta = root.optJSONObject("metadata")
        val title = meta?.let { jsonStringOrFirst(it.opt("title")).trim() }?.ifBlank { null }
            ?: fallback?.title ?: identifier
        val author = meta?.let { jsonStringOrFirst(it.opt("creator")).trim() }?.ifBlank { null }
            ?: fallback?.author ?: "Internet Archive"
        val description = stripHtml(meta?.let { jsonStringOrFirst(it.opt("description")) }.orEmpty())
            .ifBlank { fallback?.description.orEmpty() }

        val files = root.optJSONArray("files") ?: JSONArray()
        data class Candidate(
            val name: String,
            val stem: String,
            val ext: String,
            val title: String,
            val trackNo: Int,
            val durationMs: Long,
            val priority: Int,
        )

        val candidates = ArrayList<Candidate>()
        for (i in 0 until files.length()) {
            val f = files.optJSONObject(i) ?: continue
            val name = f.optString("name").trim()
            if (name.isBlank() || name.endsWith("_sample.mp3", ignoreCase = true)) continue
            val ext = name.substringAfterLast('.', missingDelimiterValue = "").lowercase(Locale.ROOT)
            val format = f.optString("format").trim()
            if (ext !in setOf("mp3", "m4b", "m4a", "ogg", "opus", "flac", "aac")) continue
            val priority = when {
                ext == "m4b" -> 6
                format.equals("VBR MP3", ignoreCase = true) -> 5
                format.equals("128Kbps MP3", ignoreCase = true) -> 4
                format.equals("64Kbps MP3", ignoreCase = true) -> 2
                ext == "mp3" -> 4
                ext == "m4a" -> 3
                else -> 1
            }
            val stem = name.substringBeforeLast('.').replace(Regex("""_(64|128)kb$""", RegexOption.IGNORE_CASE), "").lowercase(Locale.ROOT)
            val trackNo = f.optString("track").substringBefore('/').trim().toIntOrNull() ?: 0
            val chTitle = f.optString("title").trim().ifBlank {
                name.substringAfterLast('/').substringBeforeLast('.').replace('_', ' ')
            }
            val durMs = parseDurationMs(f.optString("length"))
            candidates += Candidate(name, stem, ext, chTitle, trackNo, durMs, priority)
        }

        // Deduplicate multiple bitrates/formats of the same chapter stem, keeping highest priority.
        val deduped = LinkedHashMap<String, Candidate>()
        for (c in candidates) {
            val prev = deduped[c.stem]
            if (prev == null || c.priority > prev.priority) deduped[c.stem] = c
        }

        val sorted = deduped.values.sortedWith { a, b ->
            when {
                a.trackNo > 0 && b.trackNo > 0 && a.trackNo != b.trackNo -> a.trackNo.compareTo(b.trackNo)
                a.trackNo > 0 && b.trackNo <= 0 -> -1
                b.trackNo > 0 && a.trackNo <= 0 -> 1
                else -> LocalLibrary.naturalCompare(a.name, b.name)
            }
        }

        val chapters = sorted.mapIndexed { idx, c ->
            val encodedFile = c.name.split('/').joinToString("/") { encodePathSegment(it) }
            OpenAudiobookChapter(
                index = idx,
                title = c.title,
                streamUrl = "https://archive.org/download/$identifier/$encodedFile",
                durationMs = c.durationMs,
            )
        }
        val summedDur = chapters.sumOf { it.durationMs }
        val metaDur = parseDurationMs(meta?.let { jsonStringOrFirst(it.opt("runtime")) }.orEmpty())
        val totalDur = summedDur.takeIf { it > 0L } ?: metaDur.takeIf { it > 0L } ?: fallback?.totalDurationMs ?: 0L

        return OpenAudiobook(
            id = "ia:$identifier",
            source = OpenAudiobookSource.ARCHIVE,
            sourceId = identifier,
            title = title,
            author = author,
            description = description,
            coverUrl = "https://archive.org/services/img/$identifier",
            totalDurationMs = totalDur,
            chapterCount = chapters.size,
            chapters = chapters,
            webUrl = "https://archive.org/details/$identifier",
        )
    }

    internal fun parseDurationMs(raw: String?): Long {
        val text = raw?.trim().orEmpty()
        if (text.isBlank()) return 0L
        text.toDoubleOrNull()?.let { secs ->
            return (secs.coerceAtLeast(0.0) * 1000.0).toLong()
        }
        val parts = text.split(':').mapNotNull { it.trim().toDoubleOrNull() }
        return when (parts.size) {
            2 -> ((parts[0] * 60.0 + parts[1]).coerceAtLeast(0.0) * 1000.0).toLong()
            3 -> ((parts[0] * 3600.0 + parts[1] * 60.0 + parts[2]).coerceAtLeast(0.0) * 1000.0).toLong()
            else -> 0L
        }
    }

    private fun jsonStringOrFirst(value: Any?): String = when (value) {
        is String -> value
        is JSONArray -> (0 until value.length()).firstNotNullOfOrNull { idx ->
            value.optString(idx).takeIf { it.isNotBlank() }
        }.orEmpty()
        else -> ""
    }

    private fun stripHtml(raw: String): String = raw
        .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("""</p>""", RegexOption.IGNORE_CASE), "\n\n")
        .replace(Regex("""<[^>]+>"""), "")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")
        .replace(Regex("""\n{3,}"""), "\n\n")
        .trim()

    private fun encodePathSegment(segment: String): String =
        URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
}
