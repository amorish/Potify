package com.music.spotui.data.api

import android.util.Log
import com.music.spotui.data.DataSaver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves artist header motion video and transparent typographic logo / signature:
 * 1. **Apple Music** (`amp-api.music.apple.com`): looping artist videos
 *    (`editorialVideo.motionArtistWide16x9` etc.) and full-color transparent RGBA PNG logos
 *    (`editorialArtwork.musicContentColorLogoTrimmed` served as `.png`).
 * 2. **Wikidata fallback** (`query.wikidata.org/sparql`, matched strictly by exact Spotify artist
 *    ID `wdt:P1902`): real handwritten artist signatures (`wdt:P109`, tinted white on dark headers)
 *    or vector logos (`wdt:P154`) when Apple has no logo.
 */
object AppleArtistMedia {
    private const val TAG = "AppleArtistMedia"
    private const val HIT_TTL_MS = 6 * 3_600_000L
    private const val MISS_TTL_MS = 10 * 60_000L
    private const val MAX_CACHE = 128

    private val ARTIST_VIDEO_KEYS = listOf(
        "motionArtistWide16x9",
        "motionArtistFullscreen16x9",
        "motionArtistSquare1x1",
        "motionDetailTall",
    )
    private val ARTIST_LOGO_KEYS = listOf(
        "musicContentColorLogoTrimmed",
        "musicContentColorLogo",
        "contentLogo",
        "artistLogo",
    )
    private val VIDEO_FIELDS = listOf("video", "videoUrl", "hlsUrl", "url")

    data class ArtistMedia(
        val videoUrl: String? = null,
        val logoUrl: String? = null,
        val signatureUrl: String? = null,
        val signatureIsMonochrome: Boolean = true,
        val logoAspect: Float = 3.5f,
    ) {
        /** Display priority: Apple artist logo first (full color), then Wikidata signature/logo fallback. */
        val preferredBadgeUrl: String?
            get() = logoUrl?.takeIf { it.isNotBlank() } ?: signatureUrl?.takeIf { it.isNotBlank() }

        /** True when the active badge is a dark-ink signature that should be tinted white on dark UI. */
        val tintBadgeWhite: Boolean
            get() = logoUrl.isNullOrBlank() && !signatureUrl.isNullOrBlank() && signatureIsMonochrome
    }

    private data class CacheEntry(val media: ArtistMedia, val atMs: Long)

    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<ArtistMedia>>()

    private fun keyOf(name: String, spotifyArtistId: String): String =
        "${AppleAnimatedArtwork.normalizeForComparison(name)}|${spotifyArtistId.trim()}"

    fun cached(name: String, spotifyArtistId: String = ""): ArtistMedia? {
        val key = keyOf(name, spotifyArtistId)
        if (key == "|") return null
        val entry = cache[key] ?: return null
        val ttl = if (entry.media.videoUrl != null || entry.media.preferredBadgeUrl != null) HIT_TTL_MS else MISS_TTL_MS
        return entry.media.takeIf { System.currentTimeMillis() - entry.atMs < ttl }
    }

    suspend fun resolve(name: String, spotifyArtistId: String = ""): ArtistMedia = withContext(Dispatchers.IO) {
        val clean = name.trim()
        val spId = spotifyArtistId.substringAfterLast(':').trim().takeIf { it.isNotBlank() && !it.contains(':') }.orEmpty()
        val key = keyOf(clean, spId)
        if ((clean.isBlank() && spId.isBlank()) || DataSaver.active) return@withContext ArtistMedia()

        cached(clean, spId)?.let { return@withContext it }

        val mine = CompletableDeferred<ArtistMedia>()
        val existing = inFlight.putIfAbsent(key, mine)
        if (existing != null) return@withContext existing.await()

        try {
            val apple = if (clean.isNotBlank()) runCatching { fetchApple(clean) }.getOrDefault(ArtistMedia()) else ArtistMedia()
            val withFallback = if (apple.logoUrl.isNullOrBlank() && spId.isNotBlank()) {
                val wd = runCatching { fetchWikidataBadge(spId) }.getOrNull()
                if (wd != null) {
                    apple.copy(signatureUrl = wd.first, signatureIsMonochrome = wd.second)
                } else apple
            } else apple
            pruneIfNeeded()
            cache[key] = CacheEntry(withFallback, System.currentTimeMillis())
            mine.complete(withFallback)
            withFallback
        } catch (t: Throwable) {
            Log.d(TAG, "resolve($clean) failed: ${t.message}")
            val empty = ArtistMedia()
            mine.complete(empty)
            empty
        } finally {
            inFlight.remove(key, mine)
        }
    }

    private fun pruneIfNeeded() {
        if (cache.size < MAX_CACHE) return
        val oldest = cache.entries.sortedBy { it.value.atMs }.take(cache.size - MAX_CACHE + 16)
        oldest.forEach { cache.remove(it.key) }
    }

    private fun fetchApple(name: String): ArtistMedia {
        val localStore = Locale.getDefault().country.lowercase(Locale.ROOT)
            .takeIf { it.length == 2 && it.all { c -> c in 'a'..'z' } }
        val storefronts = listOfNotNull("us", localStore).distinct()
        var bestMedia = ArtistMedia()
        for (sf in storefronts) {
            val searchBody = AppleAnimatedArtwork.ampGet(
                "/v1/catalog/$sf/search?term=${AppleAnimatedArtwork.enc(name)}&types=artists&limit=5&extend=editorialArtwork,editorialVideo",
            ) ?: continue
            val matchId = pickMatchingArtistId(searchBody, name) ?: continue
            val detailBody = AppleAnimatedArtwork.ampGet(
                "/v1/catalog/$sf/artists/$matchId?extend=editorialArtwork,editorialVideo",
            ) ?: searchBody
            val parsed = parseArtistMedia(detailBody)
            bestMedia = ArtistMedia(
                videoUrl = bestMedia.videoUrl ?: parsed.videoUrl,
                logoUrl = bestMedia.logoUrl ?: parsed.logoUrl,
                logoAspect = if (bestMedia.logoUrl != null) bestMedia.logoAspect else parsed.logoAspect,
            )
            if (bestMedia.videoUrl != null && bestMedia.logoUrl != null) break
        }
        return bestMedia
    }

    /** Queries Wikidata strictly by exact Spotify artist ID (`wdt:P1902`), preferring `P109` signature over `P154` logo. */
    private fun fetchWikidataBadge(spotifyId: String): Pair<String, Boolean>? {
        val sparql = "SELECT ?sig ?logo WHERE { ?item wdt:P1902 \"$spotifyId\" . " +
            "OPTIONAL { ?item wdt:P109 ?sig } OPTIONAL { ?item wdt:P154 ?logo } } LIMIT 3"
        val url = "https://query.wikidata.org/sparql?format=json&query=${URLEncoder.encode(sparql, "UTF-8")}"
        val req = okhttp3.Request.Builder()
            .url(url)
            .header("User-Agent", "Potify/1.4 (https://github.com/amorish/Potify)")
            .header("Accept", "application/sparql-results+json")
            .build()
        val body = runCatching {
            DataSaver.check()
            AppHttp.client(timeoutMs = 5_000L).newCall(req).execute().use { r ->
                if (!r.isSuccessful) null else r.body.string()
            }
        }.getOrNull() ?: return null
        return parseWikidataBadge(body)
    }

    internal fun parseWikidataBadge(body: String): Pair<String, Boolean>? {
        val bindings = runCatching { JSONObject(body).optJSONObject("results")?.optJSONArray("bindings") }.getOrNull()
            ?: return null
        var logoFallback: String? = null
        for (i in 0 until bindings.length()) {
            val row = bindings.optJSONObject(i) ?: continue
            val sig = row.optJSONObject("sig")?.optString("value")?.takeIf { it.isNotBlank() }
            if (sig != null) {
                return toWikimediaPng(sig) to true
            }
            if (logoFallback == null) {
                val logo = row.optJSONObject("logo")?.optString("value")?.takeIf { it.isNotBlank() }
                if (logo != null) logoFallback = toWikimediaPng(logo)
            }
        }
        return logoFallback?.let { it to false }
    }

    private fun toWikimediaPng(rawUrl: String): String {
        val https = rawUrl.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
        return if (https.contains("Special:FilePath/", ignoreCase = true) && !https.contains("width=", ignoreCase = true)) {
            val sep = if ('?' in https) "&" else "?"
            "${https}${sep}width=800"
        } else https
    }

    internal fun pickMatchingArtistId(searchBody: String, requestedName: String): String? {
        val data = runCatching { JSONObject(searchBody) }
            .getOrNull()
            ?.optJSONObject("results")
            ?.optJSONObject("artists")
            ?.optJSONArray("data")
            ?: return null
        val want = AppleAnimatedArtwork.normalizeForComparison(requestedName)
        if (want.isEmpty()) return null
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val cand = AppleAnimatedArtwork.normalizeForComparison(item.optJSONObject("attributes")?.optString("name").orEmpty())
            if (cand == want) return item.optString("id").takeIf { it.isNotBlank() }
        }
        return null
    }

    internal fun parseArtistMedia(body: String): ArtistMedia {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return ArtistMedia()
        val attrs = root.optJSONArray("data")?.optJSONObject(0)?.optJSONObject("attributes")
            ?: root.optJSONObject("results")?.optJSONObject("artists")?.optJSONArray("data")?.optJSONObject(0)?.optJSONObject("attributes")
            ?: return ArtistMedia()

        val videoUrl = attrs.optJSONObject("editorialVideo")?.let { extractVideoUrl(it) }
        val (logoUrl, aspect) = attrs.optJSONObject("editorialArtwork")?.let { extractLogo(it) } ?: (null to 3.5f)
        return ArtistMedia(videoUrl = videoUrl, logoUrl = logoUrl, logoAspect = aspect)
    }

    private fun extractVideoUrl(ev: JSONObject): String? {
        for (key in ARTIST_VIDEO_KEYS) {
            val obj = ev.optJSONObject(key) ?: continue
            for (field in VIDEO_FIELDS) {
                val url = obj.optString(field).trim()
                if (url.startsWith("https://") || url.startsWith("http://")) return url
            }
        }
        return null
    }

    internal fun extractLogo(ea: JSONObject): Pair<String?, Float> {
        for (key in ARTIST_LOGO_KEYS) {
            val obj = ea.optJSONObject(key) ?: continue
            val rawUrl = obj.optString("url").trim()
            if (rawUrl.isBlank()) continue
            val w = obj.optInt("width", 0)
            val h = obj.optInt("height", 0)
            val aspect = if (w > 0 && h > 0) (w.toFloat() / h.toFloat()).coerceIn(1.4f, 8f) else 3.5f
            val targetW = 800
            val targetH = (targetW / aspect).toInt().coerceAtLeast(100)
            val pngUrl = rawUrl
                .replace("{w}", targetW.toString())
                .replace("{h}", targetH.toString())
                .replace("{f}", "png")
                .replace(Regex("""\.jpe?g$""", RegexOption.IGNORE_CASE), ".png")
            if (pngUrl.startsWith("https://") || pngUrl.startsWith("http://")) {
                return pngUrl to aspect
            }
        }
        return null to 3.5f
    }
}
