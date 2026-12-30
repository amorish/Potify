package com.music.spotui.data.api

import android.util.Log
import com.music.spotui.data.DataSaver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Base64
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves looping animated album artwork URLs from Apple Music's catalog (`editorialVideo`),
 * following the VIVIMUSIC_XTEN `apple-canvas.js` pipeline:
 * 1. Obtain a public MusicKit JWT by scraping Apple Music's web bundle (with exp validation + fallback JWT).
 * 2. Search `amp-api.music.apple.com/v1/catalog/{storefront}/search` directly with `extend=editorialVideo&include=albums`,
 *    scoring song/album matches cleanly and filtering playlists / DJ mixes / sets.
 * 3. Extract the square/tall `editorialVideo` stream from the hit or its album endpoint, falling back to iTunes search.
 */
object AppleAnimatedArtwork {
    private const val TAG = "AppleAnimatedArt"
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private const val AMP_BASE_URL = "https://amp-api.music.apple.com"
    private const val DEFAULT_STOREFRONT = "us"
    private const val HIT_TTL_MS = 6 * 3_600_000L
    private const val MISS_TTL_MS = 5 * 60_000L
    private const val TOKEN_TTL_MS = 12 * 3_600_000L
    private const val MAX_CACHE = 128
    private const val MIN_SEARCH_SCORE = 12

    // Public read-only MusicKit WebPlay JWT used if scraping music.apple.com fails.
    private const val APPLE_MUSIC_TOKEN_FALLBACK =
        "eyJ0eXAiOiJKV1QiLCJhbGciOiJFUzI1NiIsImtpZCI6IldlYlBsYXlLaWQifQ" +
            ".eyJpc3MiOiJBTVBXZWJQbGF5IiwiaWF0IjoxNzgxMDMyODU1LCJleHAiOjE3ODQw" +
            "NTY4NTUsInJvb3RfaHR0cHNfb3JpZ2luIjpbImFwcGxlLmNvbSJdfQ" +
            ".fiMFcJWkfSlxKP9NVA0UW9CbItD1Rge0SISuepz203XcpU762OqdCpU9M-YkmtKkjRmaIWtjsfGgqZPrlMonpA"

    private data class Entry(val url: String?, val atMs: Long)

    private val cache = ConcurrentHashMap<String, Entry>()
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<String?>>()
    private val storefrontPattern = Regex("""https?://music\.apple\.com/([a-z]{2})/album/""", RegexOption.IGNORE_CASE)
    private val assetPattern = Regex("""((?:https://music\.apple\.com)?/?assets/index(?:-legacy)?[~-][^"'\s<>]+\.js|assets/index[^"'\s<>]+\.js)""")
    private val jwtPattern = Regex("""(ey[A-Za-z0-9_-]{10,}\.ey[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,})""")
    private val artistDelimRegex = Regex("""(?:\s*,\s*|\s*&\s*|\s+×\s+|\s+x\s+|\bfeat\.?\b|\bft\.?\b|\bfeaturing\b|\bwith\b)""", RegexOption.IGNORE_CASE)
    private val diacriticsRegex = Regex("""\p{M}+""")
    private val nonAlnumRegex = Regex("""[^a-z0-9]+""")
    private val trailingDigitsRegex = Regex("""^\d+$""")
    private val blacklistWords = listOf(
        "playlist", "set list", "essentials", "dj mix", "mixed", "apple music", "today's hits", "session",
    )
    private val editionWords = listOf(
        "deluxe", "expanded", "remastered", "remix", "version", "edit", "mix", "bonus",
    )
    private val EDITORIAL_KEYS = listOf(
        "motionDetailSquare",
        "motionSquareVideo1x1",
        "motionDetailRaw",
        "motionSquareVideo",
        "motionDetailTall",
        "motionDetailStatic",
    )
    private val EDITORIAL_KEYS_TALL = listOf(
        "motionDetailTall",
        "motionDetailSquare",
        "motionSquareVideo1x1",
        "motionDetailRaw",
        "motionSquareVideo",
        "motionDetailStatic",
    )
    private val VIDEO_URL_FIELDS = listOf("video", "videoUrl", "hlsUrl", "url")

    @Volatile private var cachedJwt: String? = null
    @Volatile private var cachedJwtExpMs: Long = 0L
    private val tokenLock = Any()

    private fun cacheKey(title: String, artist: String, album: String, preferTall: Boolean = false): String {
        val primaryArtist = artist.substringBefore(",").trim()
        val suffix = if (preferTall) "|tall" else ""
        return "${LyricsApi.matchKey(primaryArtist)}|${LyricsApi.matchKey(album)}|${LyricsApi.matchKey(title)}$suffix"
    }

    /** Non-null Pair(true, urlOrNull) if freshly cached; null if uncached and network lookup is needed. */
    fun cached(title: String, artist: String, album: String, preferTall: Boolean = false): Pair<Boolean, String?>? {
        val key = cacheKey(title, artist, album, preferTall)
        val entry = cache[key] ?: return null
        val ttl = if (entry.url != null) HIT_TTL_MS else MISS_TTL_MS
        return if (System.currentTimeMillis() - entry.atMs < ttl) true to entry.url else null
    }

    suspend fun resolve(title: String, artist: String, album: String, preferTall: Boolean = false): String? = withContext(Dispatchers.IO) {
        val primaryArtist = artist.substringBefore(",").trim()
        val key = cacheKey(title, artist, album, preferTall)
        if (key == "||" || key == "|||tall" || (primaryArtist.isBlank() && title.isBlank())) return@withContext null

        val now = System.currentTimeMillis()
        cache[key]?.let { entry ->
            val ttl = if (entry.url != null) HIT_TTL_MS else MISS_TTL_MS
            if (now - entry.atMs < ttl) return@withContext entry.url
        }

        val mine = CompletableDeferred<String?>()
        val existing = inFlight.putIfAbsent(key, mine)
        if (existing != null) return@withContext existing.await()

        try {
            val found = runCatching { fetchInternal(title.trim(), primaryArtist, album.trim(), preferTall) }
                .onFailure { Log.d(TAG, "resolve failed: ${it.message}") }
                .getOrNull()
            pruneIfNeeded()
            cache[key] = Entry(found, System.currentTimeMillis())
            mine.complete(found)
            found
        } catch (t: Throwable) {
            mine.complete(null)
            null
        } finally {
            inFlight.remove(key, mine)
        }
    }

    private fun pruneIfNeeded() {
        if (cache.size < MAX_CACHE) return
        val oldest = cache.entries.sortedBy { it.value.atMs }.take(cache.size - MAX_CACHE + 16)
        oldest.forEach { cache.remove(it.key) }
    }

    private fun fetchInternal(title: String, artist: String, album: String, preferTall: Boolean): String? {
        val localStore = Locale.getDefault().country.lowercase(Locale.ROOT)
            .takeIf { it.length == 2 && it.all { c -> c in 'a'..'z' } }
        val storefronts = listOfNotNull(DEFAULT_STOREFRONT, localStore).distinct()
        for (sf in storefronts) {
            if (title.isNotBlank() && artist.isNotBlank()) {
                searchAmpMotion(title, artist, album, sf, type = "songs", preferTall = preferTall)?.let { return it }
            }
            if (album.isNotBlank() && artist.isNotBlank()) {
                searchAmpMotion(album, artist, album, sf, type = "albums", preferTall = preferTall)?.let { return it }
            }
        }
        val hit = searchAlbumOrTrack(title, artist, album) ?: return null
        return fetchMotionArtwork(hit.first, hit.second, preferTall)
    }

    internal fun searchAmpMotionFromResponse(
        searchBody: String,
        term: String,
        artist: String,
        album: String,
        type: String,
        preferTall: Boolean = false,
        fetchAlbum: (String) -> String? = { null },
    ): String? {
        val results = runCatching { JSONObject(searchBody) }
            .getOrNull()
            ?.optJSONObject("results")
            ?.optJSONObject(type)
            ?.optJSONArray("data")
            ?: return null
        if (results.length() == 0) return null

        val normTerm = normalizeForComparison(term)
        val normAlbum = normalizeForComparison(album)
        val scored = ArrayList<Pair<Int, JSONObject>>(results.length())
        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            val attrs = item.optJSONObject("attributes") ?: continue
            val resultArtist = attrs.optString("artistName")
            val resultName = attrs.optString("name")
            val resultCollection = attrs.optString("albumName").ifBlank { attrs.optString("collectionName") }
            if (isBlacklistedAlbumName(resultName) || isBlacklistedAlbumName(resultCollection)) continue
            if (artist.isNotBlank() && !artistMatches(artist, resultArtist)) continue

            var score = 10
            val normResultName = normalizeForComparison(resultName)
            score += when {
                normResultName == normTerm -> 15
                normTerm.isNotEmpty() && (normResultName.contains(normTerm) || normTerm.contains(normResultName)) -> 7
                else -> -10
            }
            val termLower = term.lowercase(Locale.ROOT)
            val resultLower = resultName.lowercase(Locale.ROOT)
            for (word in editionWords) {
                val inTerm = word in termLower
                val inResult = word in resultLower
                if (inTerm && inResult) score += 5 else if (inTerm != inResult && inResult) score -= 3
            }
            if (normAlbum.isNotEmpty() && resultCollection.isNotEmpty()) {
                val normCol = normalizeForComparison(resultCollection)
                if (normCol == normAlbum) score += 20
                else if (normCol.contains(normAlbum) || normAlbum.contains(normCol)) score += 10
            }
            if (score >= MIN_SEARCH_SCORE) scored += (score to item)
        }
        scored.sortByDescending { it.first }

        for ((_, item) in scored) {
            val attrs = item.optJSONObject("attributes") ?: continue
            attrs.optJSONObject("editorialVideo")?.let { ev ->
                extractEditorialVideoUrl(ev, preferTall)?.let { return it }
            }
            val targetAlbumId = resolveTargetAlbumId(item, type) ?: continue
            if (targetAlbumId.startsWith("pl.")) continue
            fetchAlbum(targetAlbumId)?.let { return it }
        }
        return null
    }

    private fun resolveTargetAlbumId(item: JSONObject, type: String): String? {
        if (type == "albums") return item.optString("id").takeIf { it.isNotBlank() }
        val relId = item.optJSONObject("relationships")
            ?.optJSONObject("albums")
            ?.optJSONArray("data")
            ?.optJSONObject(0)
            ?.optString("id")
            ?.takeIf { it.isNotBlank() }
        if (relId != null) return relId
        val attrs = item.optJSONObject("attributes")
        attrs?.optString("collectionId")?.takeIf { it.isNotBlank() && it != "0" }?.let { return it }
        val url = attrs?.optString("url").orEmpty()
        val albumSeg = url.substringAfter("/album/", "").substringBefore('?').split('/').lastOrNull { it.isNotBlank() }
        if (albumSeg != null && trailingDigitsRegex.matches(albumSeg)) return albumSeg
        return null
    }

    private fun searchAmpMotion(
        term: String,
        artist: String,
        album: String,
        storefront: String,
        type: String,
        preferTall: Boolean = false,
    ): String? {
        val base = if (artist.isNotBlank() && !term.lowercase(Locale.ROOT).contains(artist.lowercase(Locale.ROOT))) {
            "$artist $term"
        } else {
            term
        }
        val query = if (album.isNotBlank() && !base.lowercase(Locale.ROOT).contains(album.lowercase(Locale.ROOT))) {
            "$base $album"
        } else {
            base
        }
        val path = "/v1/catalog/$storefront/search?term=${enc(query)}&types=$type&limit=10&extend=editorialVideo&include=albums"
        val body = ampGet(path) ?: return null
        return searchAmpMotionFromResponse(body, term, artist, album, type, preferTall) { albumId ->
            fetchMotionArtwork(albumId, storefront, preferTall)
        }
    }

    private fun fetchMotionArtwork(albumId: String, storefront: String, preferTall: Boolean = false): String? {
        if (albumId.isBlank() || albumId.startsWith("pl.")) return null
        val json = ampGet("/v1/catalog/$storefront/albums/$albumId?extend=editorialVideo&include=tracks")
            ?: return null
        val albumObj = runCatching { JSONObject(json).optJSONArray("data")?.optJSONObject(0) }.getOrNull()
            ?: return null
        val attrs = albumObj.optJSONObject("attributes") ?: return null
        if (isBlacklistedAlbumName(attrs.optString("name"))) return null
        val ev = attrs.optJSONObject("editorialVideo") ?: return null
        return extractEditorialVideoUrl(ev, preferTall)
    }

    internal fun ampGet(pathAndQuery: String): String? {
        val token = obtainJwt(forceRefresh = false)
        val url = "$AMP_BASE_URL$pathAndQuery"
        val first = httpGetWithStatus(
            url,
            timeoutMs = 5_000,
            headers = mapOf(
                "Authorization" to "Bearer $token",
                "Origin" to "https://music.apple.com",
                "Referer" to "https://music.apple.com/",
            ),
        )
        if (first.first == 401) {
            val refreshed = obtainJwt(forceRefresh = true)
            if (refreshed != token) {
                return httpGetWithStatus(
                    url,
                    timeoutMs = 5_000,
                    headers = mapOf(
                        "Authorization" to "Bearer $refreshed",
                        "Origin" to "https://music.apple.com",
                        "Referer" to "https://music.apple.com/",
                    ),
                ).second
            }
        }
        return first.second
    }

    internal fun normalizeForComparison(s: String): String =
        Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFKD)
            .replace(diacriticsRegex, "")
            .replace(nonAlnumRegex, " ")
            .trim()

    internal fun artistMatches(requested: String, returned: String): Boolean {
        val req = requested.split(artistDelimRegex).map(::normalizeForComparison).filter { it.isNotEmpty() }
        val ret = returned.split(artistDelimRegex).map(::normalizeForComparison).filter { it.isNotEmpty() }
        if (req.isEmpty() || ret.isEmpty()) return false
        return req.all { r -> ret.any { it == r } }
    }

    internal fun isBlacklistedAlbumName(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return blacklistWords.any { it in lower }
    }

    private fun searchAlbumOrTrack(title: String, artist: String, album: String): Pair<String, String>? {
        if (album.isNotBlank() && artist.isNotBlank()) {
            val q = enc("$artist $album")
            httpGet("https://itunes.apple.com/search?term=$q&entity=album&limit=5", timeoutMs = 4_500)
                ?.let { parseItunesAlbumHit(it, title, artist, album) }
                ?.let { return it }
        }
        val songQ = enc(listOf(artist, title).filter { it.isNotBlank() }.joinToString(" "))
        val songBody = httpGet("https://itunes.apple.com/search?term=$songQ&entity=song&limit=5", timeoutMs = 4_500)
            ?: return null
        return parseItunesAlbumHit(songBody, title, artist, album)
    }

    private fun obtainJwt(forceRefresh: Boolean = false): String {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            cachedJwt?.let { tok ->
                if (now < cachedJwtExpMs - 60_000L) return tok
            }
        }
        synchronized(tokenLock) {
            val curNow = System.currentTimeMillis()
            if (!forceRefresh) {
                cachedJwt?.let { tok ->
                    if (curNow < cachedJwtExpMs - 60_000L) return tok
                }
            }
            val html = httpGet("https://music.apple.com/us/browse", timeoutMs = 5_000)
            if (html != null) {
                val scripts = assetPattern.findAll(html).map { it.groupValues[1] }.distinct().toList()
                for (asset in scripts) {
                    val assetUrl = when {
                        asset.startsWith("http") -> asset
                        else -> "https://music.apple.com/${asset.trimStart('/')}"
                    }
                    val js = httpGet(assetUrl, timeoutMs = 6_000) ?: continue
                    val candidate = selectFreshJwt(js, curNow)
                    if (candidate != null) {
                        val exp = parseJwtExpiryMs(candidate) ?: (curNow + TOKEN_TTL_MS)
                        cachedJwt = candidate
                        cachedJwtExpMs = exp
                        return candidate
                    }
                }
            }
            val fallbackExp = parseJwtExpiryMs(APPLE_MUSIC_TOKEN_FALLBACK) ?: (curNow + TOKEN_TTL_MS)
            cachedJwt = APPLE_MUSIC_TOKEN_FALLBACK
            cachedJwtExpMs = fallbackExp
            return APPLE_MUSIC_TOKEN_FALLBACK
        }
    }

    internal fun selectFreshJwt(js: String, nowMs: Long = System.currentTimeMillis()): String? {
        for (match in jwtPattern.findAll(js)) {
            val tok = match.groupValues[1]
            val expMs = parseJwtExpiryMs(tok)
            if (expMs != null && expMs > nowMs) return tok
        }
        return null
    }

    internal fun parseJwtExpiryMs(jwt: String): Long? {
        val parts = jwt.split('.')
        if (parts.size < 2) return null
        return runCatching {
            val decoded = String(Base64.getUrlDecoder().decode(parts[1]), Charsets.UTF_8)
            val payload = JSONObject(decoded)
            if (!payload.has("iss") || !payload.has("exp")) return@runCatching null
            payload.optLong("exp", 0L).takeIf { it > 0L }?.times(1000L)
        }.getOrNull()
    }

    internal fun extractStorefront(viewUrl: String?): String =
        viewUrl?.let { storefrontPattern.find(it)?.groupValues?.getOrNull(1)?.lowercase() } ?: DEFAULT_STOREFRONT

    internal fun extractAppleAssetPath(html: String): String? =
        assetPattern.find(html)?.groupValues?.getOrNull(1)?.trimStart('/')

    internal fun extractAppleJwt(js: String): String? =
        jwtPattern.find(js)?.groupValues?.getOrNull(1)

    internal fun parseItunesAlbumHit(body: String, title: String, artist: String, album: String): Pair<String, String>? {
        val arr = runCatching { JSONObject(body).optJSONArray("results") }.getOrNull() ?: return null
        val wantArtist = LyricsApi.matchKey(artist)
        val wantAlbum = LyricsApi.matchKey(album)
        val wantTitle = LyricsApi.matchKey(title)
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val candArtist = item.optString("artistName")
            if (wantArtist.isNotEmpty() && !LyricsMatch.sameArtist(candArtist, artist)) continue
            val candAlbum = LyricsApi.matchKey(item.optString("collectionName"))
            val candTrack = LyricsApi.matchKey(item.optString("trackName"))
            val titleMatch = wantTitle.isNotEmpty() && candTrack.isNotEmpty() &&
                (candTrack == wantTitle || candTrack.startsWith(wantTitle) || wantTitle.startsWith(candTrack))
            val albumMatch = wantAlbum.isNotEmpty() && candAlbum.isNotEmpty() &&
                (candAlbum == wantAlbum || candAlbum.startsWith(wantAlbum) || wantAlbum.startsWith(candAlbum))
            if (!titleMatch && !albumMatch) continue
            val albumId = item.optLong("collectionId", 0L).takeIf { it > 0L }?.toString() ?: continue
            val viewUrl = item.optString("collectionViewUrl").ifBlank { item.optString("trackViewUrl") }
            return albumId to extractStorefront(viewUrl)
        }
        return null
    }

    internal fun extractEditorialVideoUrl(editorial: JSONObject, preferTall: Boolean = false): String? {
        val keys = if (preferTall) EDITORIAL_KEYS_TALL else EDITORIAL_KEYS
        for (key in keys) {
            val asset = editorial.optJSONObject(key) ?: continue
            for (field in VIDEO_URL_FIELDS) {
                val url = asset.optString(field).trim()
                if (url.startsWith("https://") || url.startsWith("http://")) return url
            }
        }
        return null
    }

    internal fun parseEditorialVideoUrl(body: String): String? {
        val data = runCatching { JSONObject(body).optJSONArray("data") }.getOrNull() ?: return null
        val editorial = data.optJSONObject(0)?.optJSONObject("attributes")?.optJSONObject("editorialVideo")
            ?: return null
        return extractEditorialVideoUrl(editorial)
    }

    internal fun enc(v: String) = URLEncoder.encode(v, "UTF-8")

    private fun httpGet(spec: String, timeoutMs: Int, headers: Map<String, String> = emptyMap()): String? =
        httpGetWithStatus(spec, timeoutMs, headers).second

    private fun httpGetWithStatus(
        spec: String,
        timeoutMs: Int,
        headers: Map<String, String> = emptyMap(),
    ): Pair<Int, String?> = runCatching {
        DataSaver.check()
        val req = okhttp3.Request.Builder()
            .url(spec)
            .header("User-Agent", UA)
            .header("Accept", "application/json, text/html;q=0.9, */*;q=0.8")
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .build()
        AppHttp.client(timeoutMs = timeoutMs.toLong()).newCall(req).execute().use { r ->
            if (!r.isSuccessful) r.code to null else r.code to r.body.string()
        }
    }.getOrDefault(0 to null)
}
