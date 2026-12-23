/*
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * YouTube Music InnerTube artist, station, and video discovery client.
 * InnerTube WEB_REMIX endpoint and response-parsing conventions follow
 * Myspoti (https://github.com/kota-zo/myspoti) and SimpMusic
 * (https://github.com/maxrave-dev/SimpMusic, kotlinYtmusicScraper).
 */
package com.music.spotui.video

import android.util.Log
import com.music.spotui.data.offline.InterruptibleHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.Normalizer
import java.util.Locale

data class YouTubeArtistRef(
    val browseId: String,
    val name: String,
    val thumbnailUrl: String = "",
)

data class YouTubeTrackItem(
    val videoId: String,
    val title: String,
    val artist: String,
    val artistBrowseId: String = "",
    val album: String = "",
    val durationMs: Long = 0L,
    val thumbnailUrl: String = "",
    val isVideo: Boolean = false,
)

data class YouTubeArtistBundle(
    val browseId: String,
    val name: String,
    val thumbnailUrl: String = "",
    val radioPlaylistId: String? = null,
    val stationTracks: List<YouTubeTrackItem> = emptyList(),
    val videos: List<YouTubeTrackItem> = emptyList(),
    val radioContinuationToken: String? = null,
)

data class YouTubeStationPage(
    val tracks: List<YouTubeTrackItem>,
    val continuationToken: String? = null,
    val playlistId: String? = null,
)

/**
 * Lightweight YouTube Music InnerTube (`WEB_REMIX`) client for:
 * - resolving an artist's YouTube Music channel (`UC...`),
 * - loading the artist's Radio / Station (`RDEM...` or `RDAMVM<seed>`) and continuation tracks,
 * - loading an artist's official YouTube Music / YouTube videos, and
 * - searching YouTube Music artists and videos.
 */
object YtMusicArtistClient {
    private const val TAG = "YtMusicArtistClient"
    private const val BASE_URL = "https://music.youtube.com/youtubei/v1"
    private const val ORIGIN = "https://music.youtube.com"
    private const val CLIENT_NAME = "WEB_REMIX"
    private const val CLIENT_NAME_ID = "67"
    private const val CLIENT_VERSION = "1.20251103.01.00"
    private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"

    private const val SEARCH_PARAM_ARTISTS = "EgWKAQIgAWoMEAMQBBAJEAoQBRAV"
    private const val SEARCH_PARAM_VIDEOS = "EgWKAQIQAWoMEAMQBBAJEAoQBRAV"
    private const val SEARCH_PARAM_SONGS = "EgWKAQIIAWoMEAMQBBAJEAoQBRAV"

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
    private val DURATION_REGEX = Regex("""\b(\d{1,2}:)?\d{1,2}:\d{2}\b""")
    private val YEAR_ONLY_REGEX = Regex("""^(19|20)\d{2}$""")
    private val STATS_REGEX = Regex("""\b(?:views?|plays?|subscribers?|listeners?)\b""", RegexOption.IGNORE_CASE)
    private val BADGE_WORDS = setOf("song", "video", "single", "ep", "album", "playlist", "podcast", "episode", "•", "-", "|", "·")

    @Volatile var customAuthCookies: String? = null
    @Volatile var customAuthHeaders: Map<String, String> = emptyMap()

    enum class ClientProfile(val clientName: String, val clientVersion: String, val userAgent: String) {
        ANDROID_MUSIC("ANDROID_MUSIC", "7.26.51", "com.google.android.apps.youtube.music/7.26.51 (Linux; U; Android 14; gms)"),
        IOS("IOS", "19.45.4", "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 17_5 like Mac OS X; en_US)"),
        TVHTML5("TVHTML5", "7.20250101.00.00", "Mozilla/5.0 (PlayStation; PlayStation 5/7.20) AppleWebKit/605.1.15 (KHTML, like Gecko) TV HTML5"),
    }

    data class PlayerAudioStream(
        val url: String,
        val mimeType: String,
        val bitrate: Int,
        val audioQuality: String = "",
        val contentLength: Long = 0L,
        val signatureCipher: String = "",
    )

    private val artistCache = SingleFlightCache<String, YouTubeArtistBundle>(24, 10 * 60_000L)

    suspend fun searchArtists(query: String, limit: Int = 10): List<YouTubeArtistRef> = withContext(Dispatchers.IO) {
        searchArtistsInternal(query, limit)
    }

    private fun searchArtistsInternal(query: String, limit: Int = 10): List<YouTubeArtistRef> {
        if (query.isBlank()) return emptyList()
        val body = baseContext().put("query", query.trim()).put("params", SEARCH_PARAM_ARTISTS)
        val raw = runCatching { post("search", body) }.getOrNull() ?: return emptyList()
        return parseArtistSearch(raw).take(limit)
    }

    suspend fun searchSongs(query: String, limit: Int = 15): List<YouTubeTrackItem> = withContext(Dispatchers.IO) {
        searchSongsInternal(query, limit)
    }

    private fun searchSongsInternal(query: String, limit: Int = 15): List<YouTubeTrackItem> {
        if (query.isBlank()) return emptyList()
        val body = baseContext().put("query", query.trim()).put("params", SEARCH_PARAM_SONGS)
        val raw = runCatching { post("search", body) }.getOrNull() ?: return emptyList()
        return parseVideoSearch(raw, isVideoResult = false).take(limit)
    }

    suspend fun searchVideos(query: String, limit: Int = 20): List<YouTubeTrackItem> = withContext(Dispatchers.IO) {
        searchVideosInternal(query, limit)
    }

    private fun searchVideosInternal(query: String, limit: Int = 20): List<YouTubeTrackItem> {
        if (query.isBlank()) return emptyList()
        val body = baseContext().put("query", query.trim()).put("params", SEARCH_PARAM_VIDEOS)
        val raw = runCatching { post("search", body) }.getOrNull()
        val ytmHits = raw?.let { parseVideoSearch(it) }.orEmpty()
        val candidates = if (ytmHits.isNotEmpty()) {
            ytmHits
        } else {
            runCatching {
                YouTubeSource.searchVideos(query.trim()).mapNotNull { hit ->
                    val vid = YouTubeSource.videoId(hit.url) ?: return@mapNotNull null
                    YouTubeTrackItem(
                        videoId = vid,
                        title = hit.name,
                        artist = hit.uploader,
                        durationMs = if (hit.durationSec > 0) hit.durationSec * 1000L else 0L,
                        thumbnailUrl = "https://i.ytimg.com/vi/$vid/hqdefault.jpg",
                        isVideo = true,
                    )
                }
            }.getOrDefault(emptyList())
        }
        return filterAndPrioritizeVideos(candidates, query).take(limit)
    }

    private fun filterAndPrioritizeVideos(videos: List<YouTubeTrackItem>, query: String): List<YouTubeTrackItem> {
        val cleanQuery = query.lowercase(Locale.ROOT)
        val filtered = videos.filter { item ->
            val title = item.title.lowercase(Locale.ROOT)
            val artist = item.artist.lowercase(Locale.ROOT)
            val isGenericLive = title.contains("live now") || title.contains("24/7 live") || title.contains("streamed")
            val isOfficialArtistStation = isGenericLive && (
                artist.contains("official") ||
                artist.contains("vevo") ||
                artist.contains("billy joel") ||
                artist.contains("elton john") ||
                cleanQuery.contains("live") ||
                cleanQuery.contains("station") ||
                (cleanQuery.isNotBlank() && artist.contains(cleanQuery))
            )
            !isGenericLive || isOfficialArtistStation
        }
        return filtered.sortedWith(
            compareByDescending<YouTubeTrackItem> { item ->
                val title = item.title.lowercase(Locale.ROOT)
                val artist = item.artist.lowercase(Locale.ROOT)
                when {
                    title.contains("official music video") || title.contains("official video") -> 4
                    title.contains("mv") || title.contains("official audio") -> 3
                    artist.contains("official") || artist.contains("vevo") -> 2
                    else -> 0
                }
            }
        )
    }

    suspend fun resolveArtist(artistName: String, knownId: String = ""): YouTubeArtistRef? = withContext(Dispatchers.IO) {
        resolveArtistInternal(artistName, knownId)
    }

    private fun resolveArtistInternal(artistName: String, knownId: String = ""): YouTubeArtistRef? {
        val cleanId = knownId.removePrefix("ytmusic:artist:").trim()
        if (cleanId.startsWith("UC")) {
            return YouTubeArtistRef(cleanId, artistName.ifBlank { cleanId })
        }
        val query = artistName.trim()
        if (query.isBlank()) return null
        val hits = searchArtistsInternal(query, limit = 10)
        return pickBestArtist(query, hits)
    }

    suspend fun loadArtistBundle(artistName: String, knownId: String = ""): YouTubeArtistBundle? = withContext(Dispatchers.IO) {
        val cleanId = knownId.removePrefix("ytmusic:artist:").trim()
        val key = "${cleanId.ifBlank { norm(artistName) }}|${Locale.getDefault().toLanguageTag()}"
        artistCache.get(key) {
            val resolved = resolveArtistInternal(artistName, knownId) ?: return@get YouTubeArtistBundle("", artistName)
            val browseRaw = runCatching {
                post("browse", baseContext().put("browseId", resolved.browseId))
            }.getOrNull()
            val parsed = if (browseRaw != null) parseArtistBrowse(browseRaw, resolved.browseId, resolved.name) else null

            val videos = LinkedHashMap<String, YouTubeTrackItem>()
            parsed?.inlineVideos?.forEach { videos.putIfAbsent(it.videoId, it.copy(isVideo = true)) }

            val vBrowseId = parsed?.videosBrowseId
            if (!vBrowseId.isNullOrBlank()) {
                val vBody = baseContext().put("browseId", vBrowseId).apply {
                    if (!parsed.videosBrowseParams.isNullOrBlank()) put("params", parsed.videosBrowseParams)
                }
                runCatching { post("browse", vBody) }.getOrNull()?.let { vRaw ->
                    parseVideosBrowse(vRaw, parsed.name.ifBlank { artistName }).forEach {
                        videos.putIfAbsent(it.videoId, it.copy(isVideo = true))
                    }
                }
            }

            // If inline & browse Videos yielded few clips, supplement with YouTube Music Videos search for this artist.
            if (videos.size < 6) {
                val targetName = parsed?.name?.ifBlank { artistName } ?: artistName
                val searched = searchVideosInternal(targetName, limit = 20)
                val targetNorm = norm(targetName)
                val matched = searched.filter { item ->
                    val aNorm = norm(item.artist)
                    targetNorm.isNotBlank() && (aNorm == targetNorm || aNorm.contains(targetNorm) || targetNorm.contains(aNorm))
                }
                (matched.ifEmpty { searched.take(8) }).forEach {
                    videos.putIfAbsent(it.videoId, it.copy(isVideo = true))
                }
            }

            // Station tracks: prefer artist's official RDEM radio playlist, else seed RDAMVM from top song or artist search.
            var radioPlaylistId = parsed?.radioPlaylistId
            val seedVideoId = parsed?.topSongs?.firstOrNull()?.videoId
                ?: videos.values.firstOrNull()?.videoId
                ?: searchSongSeed(parsed?.name?.ifBlank { artistName } ?: artistName)
            if (radioPlaylistId.isNullOrBlank() && !seedVideoId.isNullOrBlank()) {
                radioPlaylistId = "RDAMVM$seedVideoId"
            }

            val stationPage = if (!radioPlaylistId.isNullOrBlank() || !seedVideoId.isNullOrBlank()) {
                fetchStationPageInternal(
                    videoId = seedVideoId,
                    playlistId = radioPlaylistId,
                ).getOrNull()
            } else {
                null
            }
            val stationTracks = stationPage?.tracks.orEmpty()

            val mergedStation = if (stationTracks.isNotEmpty()) stationTracks else parsed?.topSongs.orEmpty()
            YouTubeArtistBundle(
                browseId = resolved.browseId,
                name = parsed?.name?.ifBlank { resolved.name } ?: resolved.name,
                thumbnailUrl = parsed?.thumbnailUrl?.ifBlank { resolved.thumbnailUrl } ?: resolved.thumbnailUrl,
                radioPlaylistId = stationPage?.playlistId?.takeIf { it.isNotBlank() } ?: radioPlaylistId,
                stationTracks = mergedStation,
                videos = videos.values.toList(),
                radioContinuationToken = stationPage?.continuationToken,
            )
        }.takeIf { it.browseId.isNotBlank() || it.stationTracks.isNotEmpty() || it.videos.isNotEmpty() }
    }

    suspend fun loadStationTracks(
        playlistId: String?,
        seedVideoId: String? = null,
        excludeVideoIds: Set<String> = emptySet(),
    ): List<YouTubeTrackItem> = withContext(Dispatchers.IO) {
        loadStationTracksInternal(playlistId, seedVideoId, excludeVideoIds)
    }

    suspend fun fetchStationPage(
        videoId: String? = null,
        playlistId: String? = null,
        continuation: String? = null,
        excludeVideoIds: Set<String> = emptySet(),
    ): Result<YouTubeStationPage> = withContext(Dispatchers.IO) {
        fetchStationPageInternal(
            videoId = videoId,
            playlistId = playlistId,
            continuation = continuation,
            excludeVideoIds = excludeVideoIds,
        )
    }

    private fun loadStationTracksInternal(
        playlistId: String?,
        seedVideoId: String?,
        excludeVideoIds: Set<String> = emptySet(),
    ): List<YouTubeTrackItem> =
        fetchStationPageInternal(
            videoId = seedVideoId,
            playlistId = playlistId,
            excludeVideoIds = excludeVideoIds,
        ).getOrElse {
            Log.w(TAG, "next($playlistId) failed: ${it.message}")
            return emptyList()
        }.tracks

    private fun fetchStationPageInternal(
        videoId: String? = null,
        playlistId: String? = null,
        continuation: String? = null,
        excludeVideoIds: Set<String> = emptySet(),
    ): Result<YouTubeStationPage> {
        val cleanVideoId = videoId?.takeIf { it.isNotBlank() }
        val cleanContinuation = continuation?.takeIf { it.isNotBlank() }
        val effectivePlaylist = playlistId?.takeIf { it.isNotBlank() }
            ?: cleanVideoId?.let { "RDAMVM$it" }
        if (cleanContinuation == null && effectivePlaylist == null) {
            return Result.failure(IllegalArgumentException("Missing videoId, playlistId, or continuation"))
        }
        val body = buildNextRequestBody(
            playlistId = effectivePlaylist,
            seedVideoId = cleanVideoId,
            continuation = cleanContinuation,
        )
        return runCatching {
            val raw = post("next", body)
            val parsed = parseNextPanelPage(raw, fallbackPlaylistId = effectivePlaylist)
            parsed.copy(tracks = parsed.tracks.filter { it.videoId !in excludeVideoIds })
        }
    }

    internal fun buildNextRequestBody(
        playlistId: String? = null,
        seedVideoId: String? = null,
        continuation: String? = null,
    ): JSONObject = baseContext()
        .put("isAudioOnly", true)
        .put(
            "watchEndpointMusicSupportedConfigs",
            JSONObject().put(
                "watchEndpointMusicConfig",
                JSONObject()
                    .put("hasPersistentPlaylistPanel", true)
                    .put("musicVideoType", "MUSIC_VIDEO_TYPE_ATV"),
            ),
        )
        .apply {
            if (!continuation.isNullOrBlank()) {
                put("continuation", continuation)
                if (!playlistId.isNullOrBlank()) put("playlistId", playlistId)
            } else {
                if (!playlistId.isNullOrBlank()) put("playlistId", playlistId)
                if (!seedVideoId.isNullOrBlank()) put("videoId", seedVideoId)
            }
        }

    private fun searchSongSeed(artistName: String): String? {
        if (artistName.isBlank()) return null
        val body = baseContext().put("query", artistName).put("params", SEARCH_PARAM_SONGS)
        val raw = runCatching { post("search", body) }.getOrNull() ?: return null
        return parseVideoSearch(raw, isVideoResult = false).firstOrNull()?.videoId
    }

    private fun baseContext(): JSONObject {
        val loc = Locale.getDefault()
        return JSONObject().put(
            "context",
            JSONObject().put(
                "client",
                JSONObject()
                    .put("clientName", CLIENT_NAME)
                    .put("clientVersion", CLIENT_VERSION)
                    .put("hl", loc.language.ifBlank { "en" })
                    .put("gl", loc.country.ifBlank { "US" }),
            ),
        )
    }

    private fun post(endpoint: String, body: JSONObject): String {
        val reqBuilder = Request.Builder()
            .url("$BASE_URL/$endpoint?prettyPrint=false")
            .post(body.toString().toRequestBody(JSON_MEDIA))
            .header("Content-Type", "application/json")
            .header("User-Agent", USER_AGENT)
            .header("Origin", ORIGIN)
            .header("Referer", "$ORIGIN/")
            .header("X-Youtube-Client-Name", CLIENT_NAME_ID)
            .header("X-Youtube-Client-Version", CLIENT_VERSION)
        
        customAuthCookies?.takeIf { it.isNotBlank() }?.let { reqBuilder.header("Cookie", it) }
        customAuthHeaders.forEach { (k, v) -> if (v.isNotBlank()) reqBuilder.header(k, v) }

        return InterruptibleHttp.read(YouTubeSource.http.newCall(reqBuilder.build())) { res ->
            if (!res.isSuccessful) throw IOException("YTM $endpoint HTTP ${res.code}")
            res.body.string()
        }
    }

    suspend fun fetchPlayerAudioStreams(
        videoId: String,
        profile: ClientProfile = ClientProfile.ANDROID_MUSIC,
    ): List<PlayerAudioStream> = withContext(Dispatchers.IO) {
        val loc = Locale.getDefault()
        val body = JSONObject().put(
            "context", JSONObject().put(
                "client", JSONObject()
                    .put("clientName", profile.clientName)
                    .put("clientVersion", profile.clientVersion)
                    .put("hl", loc.language.ifBlank { "en" })
                    .put("gl", loc.country.ifBlank { "US" })
            )
        ).put("videoId", videoId)
            .put("playbackContext", JSONObject().put("contentPlaybackContext", JSONObject().put("html5Preference", "HTML5_PREFER_FORMAT_22")))

        val reqBuilder = Request.Builder()
            .url("$BASE_URL/player?prettyPrint=false")
            .post(body.toString().toRequestBody(JSON_MEDIA))
            .header("Content-Type", "application/json")
            .header("User-Agent", profile.userAgent)
            .header("Origin", ORIGIN)
            .header("Referer", "$ORIGIN/")

        customAuthCookies?.takeIf { it.isNotBlank() }?.let { reqBuilder.header("Cookie", it) }
        customAuthHeaders.forEach { (k, v) -> if (v.isNotBlank()) reqBuilder.header(k, v) }

        val jsonStr = InterruptibleHttp.read(YouTubeSource.http.newCall(reqBuilder.build())) { res ->
            if (!res.isSuccessful) throw IOException("YTM player HTTP ${res.code}")
            res.body.string()
        }
        parsePlayerStreamingData(jsonStr)
    }

    internal fun parsePlayerStreamingData(json: String): List<PlayerAudioStream> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val streamingData = root.optJSONObject("streamingData") ?: return emptyList()
        val formats = ArrayList<JSONObject>()
        streamingData.optJSONArray("adaptiveFormats")?.let { arr ->
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { formats.add(it) }
        }
        streamingData.optJSONArray("formats")?.let { arr ->
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { formats.add(it) }
        }
        val out = ArrayList<PlayerAudioStream>()
        for (fmt in formats) {
            val mime = fmt.optString("mimeType", "")
            if (!mime.startsWith("audio/")) continue
            val url = fmt.optString("url", "")
            val cipher = fmt.optString("signatureCipher", "").ifBlank { fmt.optString("cipher", "") }
            if (url.isBlank() && cipher.isBlank()) continue
            out.add(
                PlayerAudioStream(
                    url = url,
                    mimeType = mime.substringBefore(';'),
                    bitrate = fmt.optInt("bitrate", 0),
                    audioQuality = fmt.optString("audioQuality", ""),
                    contentLength = fmt.optLong("contentLength", 0L),
                    signatureCipher = cipher,
                )
            )
        }
        return out.sortedByDescending { it.bitrate }
    }

    // ── Pure JSON Parsers (internal for JVM unit tests) ──

    internal fun pickBestArtist(targetName: String, candidates: List<YouTubeArtistRef>): YouTubeArtistRef? {
        if (candidates.isEmpty()) return null
        val target = norm(targetName)
        if (target.isEmpty()) return candidates.first()
        return candidates.firstOrNull { norm(it.name) == target }
            ?: candidates.firstOrNull { norm(it.name).startsWith(target) || target.startsWith(norm(it.name)) }
            ?: candidates.firstOrNull { norm(it.name).contains(target) || target.contains(norm(it.name)) }
            ?: candidates.first()
    }

    internal fun parseArtistSearch(json: String): List<YouTubeArtistRef> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val out = ArrayList<YouTubeArtistRef>()
        val seen = HashSet<String>()
        val items = ArrayList<JSONObject>()
        collectObjectsNamed(root, "musicResponsiveListItemRenderer", items)
        for (item in items) {
            val browseId = item.optJSONObject("navigationEndpoint")
                ?.optJSONObject("browseEndpoint")
                ?.optString("browseId")
                .orEmpty()
            if (!browseId.startsWith("UC")) continue
            val name = item.optJSONArray("flexColumns")
                ?.optJSONObject(0)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
                ?.let(::runsText)
                .orEmpty()
                .trim()
            if (name.isBlank() || !seen.add(browseId)) continue
            val thumb = extractThumb(item.optJSONObject("thumbnail"))
            out += YouTubeArtistRef(browseId = browseId, name = name, thumbnailUrl = thumb)
        }
        return out
    }

    internal fun parseVideoSearch(json: String, isVideoResult: Boolean = true): List<YouTubeTrackItem> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val out = ArrayList<YouTubeTrackItem>()
        val seen = HashSet<String>()
        val items = ArrayList<JSONObject>()
        collectObjectsNamed(root, "musicResponsiveListItemRenderer", items)
        for (item in items) {
            parseResponsiveTrackItem(item, defaultArtist = "", forceVideo = isVideoResult)?.let { track ->
                if (seen.add(track.videoId)) out += track
            }
        }
        return out
    }

    internal data class ParsedArtistBrowse(
        val browseId: String,
        val name: String,
        val thumbnailUrl: String,
        val radioPlaylistId: String?,
        val topSongs: List<YouTubeTrackItem>,
        val inlineVideos: List<YouTubeTrackItem>,
        val videosBrowseId: String?,
        val videosBrowseParams: String?,
    )

    internal fun parseArtistBrowse(json: String, browseId: String, fallbackName: String): ParsedArtistBrowse? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val headerObj = root.optJSONObject("header")
        val header = headerObj?.optJSONObject("musicImmersiveHeaderRenderer")
            ?: headerObj?.optJSONObject("musicVisualHeaderRenderer")
            ?: headerObj?.optJSONObject("musicDetailHeaderRenderer")

        val name = header?.optJSONObject("title")?.let(::runsText)?.trim().orEmpty().ifBlank { fallbackName }
        val thumb = extractThumb(header?.optJSONObject("thumbnail"))
            .ifBlank { extractThumb(header?.optJSONObject("foregroundThumbnail")) }

        var radioPlaylistId = header?.optJSONObject("startRadioButton")
            ?.optJSONObject("buttonRenderer")
            ?.optJSONObject("navigationEndpoint")
            ?.let(::extractWatchPlaylistId)
        if (radioPlaylistId.isNullOrBlank() && header != null) {
            radioPlaylistId = findRadioPlaylistId(header)
        }
        if (radioPlaylistId.isNullOrBlank()) {
            radioPlaylistId = findRadioPlaylistId(root)
        }

        val topSongs = ArrayList<YouTubeTrackItem>()
        val inlineVideos = ArrayList<YouTubeTrackItem>()
        var videosBrowseId: String? = null
        var videosBrowseParams: String? = null

        val shelves = ArrayList<JSONObject>()
        collectObjectsNamed(root, "musicShelfRenderer", shelves)
        collectObjectsNamed(root, "musicCarouselShelfRenderer", shelves)

        for (shelf in shelves) {
            val shelfTitle = shelf.optJSONObject("title")?.let(::runsText)
                ?: shelf.optJSONObject("header")
                    ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                    ?.optJSONObject("title")
                    ?.let(::runsText)
                ?: ""
            val lower = shelfTitle.lowercase(Locale.ROOT)
            val isVideosShelf = lower.contains("video")
            val isSongsShelf = lower.contains("song") || lower.contains("top")

            if (isVideosShelf && videosBrowseId == null) {
                val moreEp = shelf.optJSONObject("header")
                    ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                    ?.optJSONObject("moreContentButton")
                    ?.optJSONObject("buttonRenderer")
                    ?.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?: shelf.optJSONObject("bottomEndpoint")?.optJSONObject("browseEndpoint")
                val bid = moreEp?.optString("browseId").orEmpty()
                if (bid.isNotBlank()) {
                    videosBrowseId = bid
                    videosBrowseParams = moreEp?.optString("params")?.takeIf { it.isNotBlank() }
                }
            }

            val contents = shelf.optJSONArray("contents") ?: continue
            for (i in 0 until contents.length()) {
                val row = contents.optJSONObject(i) ?: continue
                val listItem = row.optJSONObject("musicResponsiveListItemRenderer")
                val twoRow = row.optJSONObject("musicTwoRowItemRenderer")
                val parsed = when {
                    listItem != null -> parseResponsiveTrackItem(listItem, defaultArtist = name, forceVideo = isVideosShelf)
                    twoRow != null -> parseTwoRowTrackItem(twoRow, defaultArtist = name, forceVideo = isVideosShelf)
                    else -> null
                } ?: continue

                if (isVideosShelf || parsed.isVideo) {
                    inlineVideos += parsed.copy(isVideo = true)
                } else if (isSongsShelf || topSongs.size < 10) {
                    topSongs += parsed
                }
            }
        }

        return ParsedArtistBrowse(
            browseId = browseId,
            name = name,
            thumbnailUrl = thumb,
            radioPlaylistId = radioPlaylistId,
            topSongs = topSongs.distinctBy { it.videoId },
            inlineVideos = inlineVideos.distinctBy { it.videoId },
            videosBrowseId = videosBrowseId,
            videosBrowseParams = videosBrowseParams,
        )
    }

    internal fun parseVideosBrowse(json: String, artistName: String): List<YouTubeTrackItem> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val out = ArrayList<YouTubeTrackItem>()
        val seen = HashSet<String>()

        val twoRows = ArrayList<JSONObject>()
        collectObjectsNamed(root, "musicTwoRowItemRenderer", twoRows)
        for (item in twoRows) {
            parseTwoRowTrackItem(item, defaultArtist = artistName, forceVideo = true)?.let {
                if (seen.add(it.videoId)) out += it
            }
        }

        val listItems = ArrayList<JSONObject>()
        collectObjectsNamed(root, "musicResponsiveListItemRenderer", listItems)
        for (item in listItems) {
            parseResponsiveTrackItem(item, defaultArtist = artistName, forceVideo = true)?.let {
                if (seen.add(it.videoId)) out += it
            }
        }
        return out
    }

    internal fun parseNextPanel(json: String): List<YouTubeTrackItem> =
        parseNextPanelPage(json).tracks

    internal fun parseNextPanelPage(
        json: String,
        fallbackPlaylistId: String? = null,
    ): YouTubeStationPage {
        val root = runCatching { JSONObject(json) }.getOrNull()
            ?: return YouTubeStationPage(emptyList(), null, fallbackPlaylistId)
        val out = ArrayList<YouTubeTrackItem>()
        val seen = HashSet<String>()
        val rows = ArrayList<JSONObject>()
        collectObjectsNamed(root, "playlistPanelVideoRenderer", rows)
        for (row in rows) {
            val videoId = row.optString("videoId").takeIf { VIDEO_ID_REGEX.matches(it) }
                ?: extractWatchVideoId(row.optJSONObject("navigationEndpoint"))
                ?: continue
            if (!seen.add(videoId)) continue
            val title = row.optJSONObject("title")?.let(::runsText)?.trim().orEmpty()
            if (title.isBlank()) continue
            val lengthRuns = row.optJSONObject("lengthText")?.let(::runsText).orEmpty()
            val byline = row.optJSONObject("longBylineText") ?: row.optJSONObject("shortBylineText")
            val (artist, artistId, album, durFallback) = parseByline(byline)
            val durationMs = parseDurationMs(lengthRuns).takeIf { it > 0L } ?: durFallback
            val thumb = extractThumbArray(row.optJSONObject("thumbnail")?.optJSONArray("thumbnails"))
            val type = row.optJSONObject("navigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optJSONObject("watchEndpointMusicConfig")
                ?.optString("musicVideoType")
                .orEmpty()
            val isVid = type == "MUSIC_VIDEO_TYPE_OMV" || type == "MUSIC_VIDEO_TYPE_UGC"
            out += YouTubeTrackItem(
                videoId = videoId,
                title = title,
                artist = artist,
                artistBrowseId = artistId,
                album = album,
                durationMs = durationMs,
                thumbnailUrl = thumb,
                isVideo = isVid,
            )
        }
        val panels = ArrayList<JSONObject>().apply {
            collectObjectsNamed(root, "playlistPanelRenderer", this)
            collectObjectsNamed(root, "playlistPanelContinuation", this)
        }
        val resolvedPlaylistId = panels.firstNotNullOfOrNull {
            it.optString("playlistId").takeIf { id -> id.isNotBlank() }
        } ?: fallbackPlaylistId
        val continuation = extractNextContinuationToken(root, panels)
        return YouTubeStationPage(
            tracks = out,
            continuationToken = continuation,
            playlistId = resolvedPlaylistId,
        )
    }

    private fun extractNextContinuationToken(root: JSONObject, panels: List<JSONObject>): String? {
        fun tokenFromContinuationEntry(entry: JSONObject?): String? {
            entry ?: return null
            entry.optJSONObject("nextRadioContinuationData")?.optString("continuation")
                ?.takeIf { it.isNotBlank() }?.let { return it }
            entry.optJSONObject("nextContinuationData")?.optString("continuation")
                ?.takeIf { it.isNotBlank() }?.let { return it }
            entry.optJSONObject("continuationEndpoint")?.optJSONObject("continuationCommand")
                ?.optString("token")?.takeIf { it.isNotBlank() }?.let { return it }
            return null
        }

        for (panel in panels) {
            val conts = panel.optJSONArray("continuations")
            if (conts != null) {
                for (i in 0 until conts.length()) {
                    tokenFromContinuationEntry(conts.optJSONObject(i))?.let { return it }
                }
            }
            val contents = panel.optJSONArray("contents")
            if (contents != null) {
                for (i in 0 until contents.length()) {
                    contents.optJSONObject(i)?.optJSONObject("continuationItemRenderer")?.let { item ->
                        tokenFromContinuationEntry(item)?.let { return it }
                    }
                }
            }
        }
        val radioData = ArrayList<JSONObject>()
        collectObjectsNamed(root, "nextRadioContinuationData", radioData)
        radioData.firstNotNullOfOrNull { it.optString("continuation").takeIf(String::isNotBlank) }?.let { return it }

        val nextData = ArrayList<JSONObject>()
        collectObjectsNamed(root, "nextContinuationData", nextData)
        return nextData.firstNotNullOfOrNull { it.optString("continuation").takeIf(String::isNotBlank) }
    }

    private fun parseResponsiveTrackItem(
        item: JSONObject,
        defaultArtist: String,
        forceVideo: Boolean,
    ): YouTubeTrackItem? {
        val playlistVideoId = item.optJSONObject("playlistItemData")?.optString("videoId")
            ?.takeIf { VIDEO_ID_REGEX.matches(it) }
        val overlayEp = item.optJSONObject("overlay")
            ?.optJSONObject("musicItemThumbnailOverlayRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("musicPlayButtonRenderer")
            ?.optJSONObject("playNavigationEndpoint")
        val videoId = playlistVideoId
            ?: extractWatchVideoId(overlayEp)
            ?: extractWatchVideoId(item.optJSONObject("navigationEndpoint"))
            ?: extractWatchVideoId(item.optJSONArray("flexColumns")?.optJSONObject(0)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")?.optJSONArray("runs")?.optJSONObject(0)
                ?.optJSONObject("navigationEndpoint"))
            ?: return null

        val cols = item.optJSONArray("flexColumns")
        val col0Text = cols?.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
        val title = col0Text?.let(::runsText)?.trim().orEmpty()
        if (title.isBlank()) return null

        val col1Text = cols?.optJSONObject(1)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
        val (artist, artistId, album, dur1) = parseByline(col1Text)
        val col2Text = cols?.optJSONObject(2)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.let(::runsText)
            .orEmpty()
        val fixedDur = item.optJSONArray("fixedColumns")
            ?.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
            ?.optJSONObject("text")
            ?.let(::runsText)
            .orEmpty()
        val durationMs = parseDurationMs(fixedDur)
            .takeIf { it > 0L }
            ?: parseDurationMs(col2Text).takeIf { it > 0L }
            ?: dur1

        val thumb = extractThumb(item.optJSONObject("thumbnail"))
        val type = (overlayEp ?: item.optJSONObject("navigationEndpoint"))
            ?.optJSONObject("watchEndpoint")
            ?.optJSONObject("watchEndpointMusicConfig")
            ?.optString("musicVideoType")
            .orEmpty()
        val isVid = forceVideo || type == "MUSIC_VIDEO_TYPE_OMV" || type == "MUSIC_VIDEO_TYPE_UGC"

        return YouTubeTrackItem(
            videoId = videoId,
            title = title,
            artist = artist.ifBlank { defaultArtist },
            artistBrowseId = artistId,
            album = album,
            durationMs = durationMs,
            thumbnailUrl = thumb,
            isVideo = isVid,
        )
    }

    private fun parseTwoRowTrackItem(
        item: JSONObject,
        defaultArtist: String,
        forceVideo: Boolean,
    ): YouTubeTrackItem? {
        val navEp = item.optJSONObject("navigationEndpoint")
        val overlayEp = item.optJSONObject("thumbnailOverlay")
            ?.optJSONObject("musicItemThumbnailOverlayRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("musicPlayButtonRenderer")
            ?.optJSONObject("playNavigationEndpoint")
        val videoId = extractWatchVideoId(navEp) ?: extractWatchVideoId(overlayEp) ?: return null
        val title = item.optJSONObject("title")?.let(::runsText)?.trim().orEmpty()
        if (title.isBlank()) return null
        val (artist, artistId, album, dur) = parseByline(item.optJSONObject("subtitle"))
        val thumb = extractThumb(item.optJSONObject("thumbnailRenderer"))
        val type = (navEp ?: overlayEp)?.optJSONObject("watchEndpoint")
            ?.optJSONObject("watchEndpointMusicConfig")
            ?.optString("musicVideoType")
            .orEmpty()
        val isVid = forceVideo || type == "MUSIC_VIDEO_TYPE_OMV" || type == "MUSIC_VIDEO_TYPE_UGC"
        return YouTubeTrackItem(
            videoId = videoId,
            title = title,
            artist = artist.ifBlank { defaultArtist },
            artistBrowseId = artistId,
            album = album,
            durationMs = dur,
            thumbnailUrl = thumb,
            isVideo = isVid,
        )
    }

    private data class BylineInfo(
        val artist: String,
        val artistId: String,
        val album: String,
        val durationMs: Long,
    )

    private fun parseByline(textObj: JSONObject?): BylineInfo {
        val runs = textObj?.optJSONArray("runs") ?: return BylineInfo("", "", "", 0L)
        val artists = ArrayList<String>()
        var artistId = ""
        var album = ""
        var durationMs = 0L

        for (i in 0 until runs.length()) {
            val run = runs.optJSONObject(i) ?: continue
            val raw = run.optString("text").trim()
            if (raw.isBlank()) continue
            val dur = parseDurationMs(raw)
            if (dur > 0L) {
                if (durationMs == 0L) durationMs = dur
                continue
            }
            val lower = raw.lowercase(Locale.ROOT)
            if (lower in BADGE_WORDS || YEAR_ONLY_REGEX.matches(raw) || STATS_REGEX.containsMatchIn(raw)) continue

            val browse = run.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
            val browseId = browse?.optString("browseId").orEmpty()
            val pageType = browse?.optJSONObject("browseEndpointContextSupportedConfigs")
                ?.optJSONObject("browseEndpointContextMusicConfig")
                ?.optString("pageType")
                .orEmpty()

            when {
                browseId.startsWith("MPREb") || pageType == "MUSIC_PAGE_TYPE_ALBUM" -> {
                    if (album.isBlank()) album = raw
                }
                browseId.startsWith("UC") || pageType == "MUSIC_PAGE_TYPE_ARTIST" -> {
                    if (artistId.isBlank()) artistId = browseId
                    if (raw !in artists) artists += raw
                }
                else -> {
                    if (album.isBlank() && artists.isEmpty()) {
                        if (raw !in artists) artists += raw
                    }
                }
            }
        }
        return BylineInfo(
            artist = artists.joinToString(", "),
            artistId = artistId,
            album = album,
            durationMs = durationMs,
        )
    }

    private fun extractWatchVideoId(ep: JSONObject?): String? {
        val vid = ep?.optJSONObject("watchEndpoint")?.optString("videoId").orEmpty()
        return vid.takeIf { VIDEO_ID_REGEX.matches(it) }
    }

    private fun extractWatchPlaylistId(ep: JSONObject?): String? {
        val watch = ep?.optJSONObject("watchEndpoint")?.optString("playlistId").orEmpty()
        if (watch.isNotBlank()) return watch
        val watchPl = ep?.optJSONObject("watchPlaylistEndpoint")?.optString("playlistId").orEmpty()
        return watchPl.takeIf { it.isNotBlank() }
    }

    private fun findRadioPlaylistId(node: JSONObject): String? {
        val stack = ArrayDeque<Any>()
        stack.addLast(node)
        while (stack.isNotEmpty()) {
            when (val cur = stack.removeLast()) {
                is JSONObject -> {
                    val w = cur.optJSONObject("watchEndpoint")?.optString("playlistId").orEmpty()
                    if (w.startsWith("RD")) return w
                    val wp = cur.optJSONObject("watchPlaylistEndpoint")?.optString("playlistId").orEmpty()
                    if (wp.startsWith("RD")) return wp
                    val keys = cur.keys()
                    while (keys.hasNext()) {
                        stack.addLast(cur.get(keys.next()))
                    }
                }
                is JSONArray -> {
                    for (i in 0 until cur.length()) stack.addLast(cur.get(i))
                }
            }
        }
        return null
    }

    private fun collectObjectsNamed(node: Any?, keyName: String, out: MutableList<JSONObject>) {
        when (node) {
            is JSONObject -> {
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = node.opt(k)
                    if (k == keyName && v is JSONObject) out += v
                    collectObjectsNamed(v, keyName, out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) collectObjectsNamed(node.opt(i), keyName, out)
            }
        }
    }

    private fun runsText(textObj: JSONObject): String {
        val runs = textObj.optJSONArray("runs") ?: return textObj.optString("simpleText")
        return buildString {
            for (i in 0 until runs.length()) {
                append(runs.optJSONObject(i)?.optString("text").orEmpty())
            }
        }
    }

    private fun extractThumb(renderer: JSONObject?): String {
        val thumbs = renderer?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?: renderer?.optJSONArray("thumbnails")
        return extractThumbArray(thumbs)
    }

    private fun extractThumbArray(thumbs: JSONArray?): String {
        if (thumbs == null || thumbs.length() == 0) return ""
        return thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
    }

    internal fun parseDurationMs(text: String): Long {
        val match = DURATION_REGEX.find(text) ?: return 0L
        val parts = match.value.split(':').mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60 + parts[1]) * 1000L
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000L
            else -> 0L
        }
    }

    private fun norm(s: String): String =
        Normalizer.normalize(s.replace('$', 's'), Normalizer.Form.NFD)
            .replace(Regex("""\p{M}+"""), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{N}]+"""), "")
}
