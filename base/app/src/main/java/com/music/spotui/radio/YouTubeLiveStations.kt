/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.radio

import androidx.media3.common.MimeTypes
import com.music.spotui.ui.components.BadgeKind
import com.music.spotui.video.MusicVideoController
import com.music.spotui.video.YouTubeSource
import com.music.spotui.video.YouTubeUrlKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Helpers and extractor bridge for **YouTube 24/7 Live Stations** integrated into Audioaura's
 * Live Radio architecture.
 *
 * Persistence invariant: only the stable canonical [videoId] (represented as `ytlive://<videoId>`)
 * is ever written to disk. Ephemeral HLS/DASH manifest URLs from YouTube expire and are resolved
 * fresh in memory when playback starts or reconnects.
 */
object YouTubeLiveStations {
    const val ID_PREFIX = "ytlive-"
    const val STREAM_SCHEME = "ytlive"
    const val STREAM_URI_PREFIX = "$STREAM_SCHEME://"
    const val LISTEN_KEY_PREFIX = "audioaura:radio:ytlive:"

    private val VIDEO_ID_REGEX = Regex("[A-Za-z0-9_-]{11}")
    private val PLAYLIST_ID_REGEX = Regex("[A-Za-z0-9_-]{10,64}")

    data class ResolvedLiveManifest(
        val videoId: String,
        val url: String,
        val mimeType: String?,
        val isHls: Boolean,
        val isDash: Boolean,
        val title: String,
        val channelName: String,
        val thumbnailUrl: String,
        val headers: Map<String, String> = emptyMap(),
        val fetchedAtMs: Long = System.currentTimeMillis(),
    )

    enum class ErrorKind {
        EXPIRED_MANIFEST,
        STREAM_ENDED,
        GEO_BLOCKED,
        AGE_OR_MEMBER_RESTRICTED,
        OFFLINE,
        VOD_NOT_LIVE,
        OTHER,
    }

    sealed class LiveCheckResult {
        data class Live(val station: RadioStation, val resolved: ResolvedLiveManifest) : LiveCheckResult()
        data class NotLiveVod(val videoId: String, val title: String, val channelName: String) : LiveCheckResult()
        data class Failed(val kind: ErrorKind, val detail: String = "") : LiveCheckResult()
    }

    data class PlaylistEntryCandidate(
        val videoId: String,
        val title: String,
        val channelName: String,
        val thumbnailUrl: String,
        val streamType: StreamType,
        val unavailable: Boolean = false,
    )

    data class FilteredPlaylistEntries(
        val live: List<RadioStation>,
        val skippedVod: Int,
        val skippedUnavailable: Int,
        val skippedDuplicate: Int,
    )

    data class PlaylistImportResult(
        val saved: List<RadioStation>,
        val skippedVod: Int,
        val skippedUnavailable: Int,
        val skippedDuplicate: Int,
        val error: ErrorKind? = null,
    )

    /** Ephemeral in-memory cache only (never persisted to disk). */
    private val manifestCache = ConcurrentHashMap<String, ResolvedLiveManifest>()

    // ── Pure URL, ID, Badge, and Classification Helpers ──

    fun stationUuidFor(videoId: String): String = "$ID_PREFIX$videoId"

    fun canonicalUri(videoId: String): String = "$STREAM_URI_PREFIX$videoId"

    fun canonicalWatchUrl(videoId: String): String = "https://www.youtube.com/watch?v=$videoId"

    fun canonicalPlaylistUrl(playlistId: String): String = "https://www.youtube.com/playlist?list=$playlistId"

    fun listenKeyFor(videoId: String): String = "$LISTEN_KEY_PREFIX$videoId"

    fun isYouTubeLiveKey(mediaKey: String): Boolean =
        mediaKey.startsWith(LISTEN_KEY_PREFIX) || mediaKey.startsWith("audioaura:radio:$ID_PREFIX") || mediaKey.startsWith(STREAM_URI_PREFIX)

    fun parseVideoId(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        if (VIDEO_ID_REGEX.matches(trimmed)) return trimmed
        YouTubeUrlKey.videoId(trimmed)?.let { return it }
        return runCatching {
            val normalized = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                trimmed
            } else {
                "https://$trimmed"
            }
            val uri = URI(normalized)
            val host = uri.host?.lowercase(Locale.ROOT) ?: return@runCatching null
            val id = when (host) {
                "youtu.be" -> uri.path.removePrefix("/").substringBefore('/').takeIf { it.isNotBlank() }
                "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com" -> when {
                    uri.path == "/watch" -> queryParam(uri.rawQuery, "v")
                    uri.path.startsWith("/live/") -> uri.path.removePrefix("/live/").substringBefore('/').takeIf { it.isNotBlank() }
                    uri.path.startsWith("/shorts/") -> uri.path.removePrefix("/shorts/").substringBefore('/').takeIf { it.isNotBlank() }
                    uri.path.startsWith("/embed/") -> uri.path.removePrefix("/embed/").substringBefore('/').takeIf { it.isNotBlank() }
                    else -> null
                }
                else -> null
            }
            id?.takeIf { VIDEO_ID_REGEX.matches(it) }
        }.getOrNull()
    }

    fun parsePlaylistId(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            val normalized = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                trimmed
            } else {
                "https://$trimmed"
            }
            val uri = URI(normalized)
            val host = uri.host?.lowercase(Locale.ROOT) ?: return@runCatching null
            if (host !in setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com")) return@runCatching null
            val listId = queryParam(uri.rawQuery, "list") ?: return@runCatching null
            // Single watch URLs carrying algorithmic mixes (RD...) should be treated as single URLs, not playlists.
            if (uri.path == "/watch" && listId.startsWith("RD")) return@runCatching null
            listId.takeIf { PLAYLIST_ID_REGEX.matches(it) }
        }.getOrNull()
    }

    fun isYouTubeUrl(input: String): Boolean =
        parseVideoId(input) != null && (input.contains("youtu", ignoreCase = true) || input.contains("http", ignoreCase = true)) ||
            parsePlaylistId(input) != null

    fun videoIdFromStreamUri(uri: String): String? {
        val trimmed = uri.trim()
        if (trimmed.startsWith(STREAM_URI_PREFIX)) {
            val id = trimmed.removePrefix(STREAM_URI_PREFIX).substringBefore('/').substringBefore('?')
            return id.takeIf { VIDEO_ID_REGEX.matches(it) }
        }
        return parseVideoId(trimmed)
    }

    fun isPersistedYouTubeLiveUri(uri: String): Boolean =
        uri.trim().startsWith(STREAM_URI_PREFIX) && videoIdFromStreamUri(uri) != null

    fun thumbnailUrlFor(videoId: String, candidate: String = ""): String {
        val trimmed = candidate.trim()
        if (trimmed.startsWith("https://", ignoreCase = true)) return trimmed
        return if (VIDEO_ID_REGEX.matches(videoId)) "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" else ""
    }

    fun isLiveStreamType(streamType: StreamType): Boolean =
        streamType == StreamType.LIVE_STREAM || streamType == StreamType.AUDIO_LIVE_STREAM

    fun isEndedStreamType(streamType: StreamType): Boolean =
        streamType == StreamType.POST_LIVE_STREAM || streamType == StreamType.POST_LIVE_AUDIO_STREAM

    fun isVodStreamType(streamType: StreamType): Boolean =
        streamType == StreamType.VIDEO_STREAM || streamType == StreamType.AUDIO_STREAM

    fun classifyBadge(station: RadioStation): BadgeKind =
        if (station.isYouTubeLive || station.source == RadioSource.YOUTUBE || station.stationUuid.startsWith(ID_PREFIX)) {
            BadgeKind.YT_LIVE
        } else {
            BadgeKind.LIVE_RADIO
        }

    fun buildStation(
        videoId: String,
        title: String,
        channelName: String,
        thumbnailUrl: String = "",
        tags: List<String> = emptyList(),
        sortOrder: Int = 0,
        hls: Boolean = true,
    ): RadioStation {
        val cleanTitle = title.trim().ifBlank { channelName.trim().ifBlank { "YouTube Live" } }
        val cleanChannel = channelName.trim()
        val combinedTags = (tags + listOfNotNull(cleanChannel.takeIf { it.isNotBlank() && it !in tags }))
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        return RadioStation(
            stationUuid = stationUuidFor(videoId),
            name = cleanTitle,
            streamUrl = canonicalUri(videoId),
            homepage = canonicalWatchUrl(videoId),
            favicon = thumbnailUrlFor(videoId, thumbnailUrl),
            tags = combinedTags,
            country = "",
            countryCode = "",
            language = "",
            codec = if (hls) "HLS" else "DASH",
            bitrateKbps = 0,
            votes = 0,
            clickCount = 0,
            lastCheckOk = true,
            hls = hls,
            source = RadioSource.YOUTUBE,
            youtubeVideoId = videoId,
            channelName = cleanChannel,
            sortOrder = sortOrder,
        )
    }

    /** Filters playlist entries down to active live streams, reporting skipped VOD/unavailable/duplicate counts. */
    fun filterPlaylistEntries(
        entries: List<PlaylistEntryCandidate>,
        existingVideoIds: Set<String> = emptySet(),
    ): FilteredPlaylistEntries {
        val seen = existingVideoIds.toMutableSet()
        val live = ArrayList<RadioStation>()
        var skippedVod = 0
        var skippedUnavailable = 0
        var skippedDuplicate = 0
        for (entry in entries) {
            if (entry.unavailable || !VIDEO_ID_REGEX.matches(entry.videoId)) {
                skippedUnavailable++
                continue
            }
            when {
                isLiveStreamType(entry.streamType) -> {
                    if (!seen.add(entry.videoId)) {
                        skippedDuplicate++
                    } else {
                        live += buildStation(
                            videoId = entry.videoId,
                            title = entry.title,
                            channelName = entry.channelName,
                            thumbnailUrl = entry.thumbnailUrl,
                            sortOrder = live.size,
                        )
                    }
                }
                isVodStreamType(entry.streamType) -> skippedVod++
                else -> skippedUnavailable++
            }
        }
        return FilteredPlaylistEntries(
            live = live,
            skippedVod = skippedVod,
            skippedUnavailable = skippedUnavailable,
            skippedDuplicate = skippedDuplicate,
        )
    }

    /** Classifies HTTP response codes / extractor exceptions into actionable Live Radio error kinds. */
    fun classifyError(throwable: Throwable?, httpStatus: Int? = null): ErrorKind {
        if (httpStatus != null && httpStatus in setOf(401, 403, 404, 410)) {
            return ErrorKind.EXPIRED_MANIFEST
        }
        var cur = throwable
        var depth = 0
        while (cur != null && depth < 8) {
            when (cur) {
                is GeographicRestrictionException -> return ErrorKind.GEO_BLOCKED
                is AgeRestrictedContentException,
                is PaidContentException,
                is YoutubeMusicPremiumContentException,
                is PrivateContentException,
                -> return ErrorKind.AGE_OR_MEMBER_RESTRICTED
                is UnknownHostException -> return ErrorKind.OFFLINE
                is ContentNotAvailableException -> {
                    val msg = cur.message.orEmpty().lowercase(Locale.ROOT)
                    return when {
                        "geo" in msg || "country" in msg -> ErrorKind.GEO_BLOCKED
                        "age" in msg || "member" in msg || "sign in" in msg || "private" in msg -> ErrorKind.AGE_OR_MEMBER_RESTRICTED
                        "ended" in msg || "offline" in msg && "stream" in msg -> ErrorKind.STREAM_ENDED
                        else -> ErrorKind.OTHER
                    }
                }
                is IOException -> {
                    val msg = cur.message.orEmpty().lowercase(Locale.ROOT)
                    if ("unable to resolve host" in msg || "no address associated" in msg || "network is unreachable" in msg) {
                        return ErrorKind.OFFLINE
                    }
                }
            }
            cur = cur.cause
            depth++
        }
        val msg = throwable?.message.orEmpty().lowercase(Locale.ROOT)
        return when {
            "403" in msg || "404" in msg || "410" in msg || "expired" in msg -> ErrorKind.EXPIRED_MANIFEST
            "live stream" in msg && "ended" in msg -> ErrorKind.STREAM_ENDED
            "geo" in msg || "not available in your country" in msg -> ErrorKind.GEO_BLOCKED
            "age" in msg || "member" in msg || "private" in msg -> ErrorKind.AGE_OR_MEMBER_RESTRICTED
            else -> ErrorKind.OTHER
        }
    }

    /** Single-retry cap: auto re-resolve an expired manifest at most once before showing Retry. */
    fun shouldAutoReResolve(alreadyRetried: Boolean, errorKind: ErrorKind): Boolean =
        !alreadyRetried && errorKind == ErrorKind.EXPIRED_MANIFEST

    fun userMessageRes(kind: ErrorKind): Int = when (kind) {
        ErrorKind.EXPIRED_MANIFEST -> app.myspoti.engine.R.string.aa_yt_live_error_expired
        ErrorKind.STREAM_ENDED -> app.myspoti.engine.R.string.aa_yt_live_status_ended
        ErrorKind.GEO_BLOCKED -> app.myspoti.engine.R.string.aa_yt_live_error_geo
        ErrorKind.AGE_OR_MEMBER_RESTRICTED -> app.myspoti.engine.R.string.aa_yt_live_error_restricted
        ErrorKind.OFFLINE -> app.myspoti.engine.R.string.aa_yt_live_error_offline
        ErrorKind.VOD_NOT_LIVE -> app.myspoti.engine.R.string.aa_yt_live_not_live_vod
        ErrorKind.OTHER -> app.myspoti.engine.R.string.aa_radio_status_error
    }

    // ── Extractor Operations (off main thread) ──

    fun invalidateManifest(videoId: String) {
        manifestCache.remove(videoId)
    }

    fun cachedManifest(videoId: String): ResolvedLiveManifest? = manifestCache[videoId]

    suspend fun resolveLive(
        videoId: String,
        fresh: Boolean = true,
        existing: RadioStation? = null,
    ): LiveCheckResult = withContext(Dispatchers.IO) {
        if (!VIDEO_ID_REGEX.matches(videoId)) {
            return@withContext LiveCheckResult.Failed(ErrorKind.OTHER, "Invalid video ID")
        }
        val info: StreamInfo = try {
            YouTubeSource.info(canonicalWatchUrl(videoId), fresh = fresh)
        } catch (t: Throwable) {
            return@withContext LiveCheckResult.Failed(classifyError(t), t.message.orEmpty())
        }
        classifyStreamInfo(videoId, info, existing)
    }

    internal fun classifyStreamInfo(
        videoId: String,
        info: StreamInfo,
        existing: RadioStation? = null,
    ): LiveCheckResult {
        val title = info.name.orEmpty().ifBlank { existing?.name.orEmpty().ifBlank { videoId } }
        val channel = info.uploaderName.orEmpty().ifBlank { existing?.channelName.orEmpty() }
        val thumb = thumbnailUrlFor(
            videoId,
            info.thumbnails.maxByOrNull { it.width }?.url ?: existing?.favicon.orEmpty(),
        )
        return when {
            isEndedStreamType(info.streamType) ->
                LiveCheckResult.Failed(ErrorKind.STREAM_ENDED, title)
            isVodStreamType(info.streamType) ->
                LiveCheckResult.NotLiveVod(videoId = videoId, title = title, channelName = channel)
            isLiveStreamType(info.streamType) -> {
                val hlsUrl = info.hlsUrl.orEmpty().trim()
                val dashUrl = info.dashMpdUrl.orEmpty().trim()
                val (manifestUrl, mime, isHls, isDash) = when {
                    hlsUrl.startsWith("http", ignoreCase = true) ->
                        Quad(hlsUrl, MimeTypes.APPLICATION_M3U8, true, false)
                    dashUrl.startsWith("http", ignoreCase = true) ->
                        Quad(dashUrl, MimeTypes.APPLICATION_MPD, false, true)
                    else -> {
                        val fallback = info.videoStreams.firstOrNull { it.content.startsWith("http", true) }?.content
                            ?: info.audioStreams.firstOrNull { it.content.startsWith("http", true) }?.content
                            ?: ""
                        if (fallback.isBlank()) {
                            return LiveCheckResult.Failed(ErrorKind.OTHER, "No live manifest available")
                        }
                        Quad(fallback, null, RadioBrowserApi.looksHls(fallback), false)
                    }
                }
                val resolved = ResolvedLiveManifest(
                    videoId = videoId,
                    url = manifestUrl,
                    mimeType = mime,
                    isHls = isHls,
                    isDash = isDash,
                    title = title,
                    channelName = channel,
                    thumbnailUrl = thumb,
                    headers = MusicVideoController.streamHeaders(manifestUrl),
                )
                manifestCache[videoId] = resolved
                val station = (existing ?: buildStation(
                    videoId = videoId,
                    title = title,
                    channelName = channel,
                    thumbnailUrl = thumb,
                    hls = isHls,
                )).copy(
                    name = existing?.name?.takeIf { it.isNotBlank() } ?: title,
                    streamUrl = canonicalUri(videoId),
                    homepage = canonicalWatchUrl(videoId),
                    favicon = thumbnailUrlFor(videoId, existing?.favicon?.ifBlank { thumb } ?: thumb),
                    channelName = channel.ifBlank { existing?.channelName.orEmpty() },
                    source = RadioSource.YOUTUBE,
                    youtubeVideoId = videoId,
                    hls = isHls,
                    codec = if (isHls) "HLS" else if (isDash) "DASH" else "LIVE",
                )
                LiveCheckResult.Live(station = station, resolved = resolved)
            }
            else -> LiveCheckResult.Failed(ErrorKind.OTHER, "Unsupported stream type: ${info.streamType}")
        }
    }

    /** Searches YouTube live broadcasts matching [query] (including artist `"The Station"` channels). */
    suspend fun searchLiveStations(query: String, limit: Int = 20): List<RadioStation> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isBlank()) return@withContext emptyList()
            val effectiveQuery = if (trimmed.contains("live", true) || trimmed.contains("station", true)) {
                trimmed
            } else {
                "$trimmed live station"
            }
            YouTubeSource.searchLiveBroadcasts(effectiveQuery, limit = limit).mapIndexed { index, hit ->
                buildStation(
                    videoId = hit.videoId,
                    title = hit.title,
                    channelName = hit.channelName,
                    thumbnailUrl = hit.thumbnailUrl,
                    sortOrder = index,
                )
            }
        }

    /** Pulls entries from a YouTube playlist URL and saves only live broadcasts to [RadioCustomStreams]. */
    suspend fun importPlaylist(
        playlistUrl: String,
        save: (RadioStation) -> RadioStation? = { RadioCustomStreams.addYouTubeLive(it) },
    ): PlaylistImportResult = withContext(Dispatchers.IO) {
        val playlistId = parsePlaylistId(playlistUrl)
            ?: return@withContext PlaylistImportResult(emptyList(), 0, 0, 0, error = ErrorKind.OTHER)
        val raw = try {
            YouTubeSource.playlistEntries(canonicalPlaylistUrl(playlistId))
        } catch (t: Throwable) {
            return@withContext PlaylistImportResult(emptyList(), 0, 0, 0, error = classifyError(t))
        }
        val existingIds = (RadioCustomStreams.list() + RadioFavoritesStore.list())
            .filter { it.isYouTubeLive }
            .mapTo(HashSet()) { it.youtubeVideoId }
        val filtered = filterPlaylistEntries(
            entries = raw.map {
                PlaylistEntryCandidate(
                    videoId = it.videoId,
                    title = it.title,
                    channelName = it.channelName,
                    thumbnailUrl = it.thumbnailUrl,
                    streamType = it.streamType,
                )
            },
            existingVideoIds = existingIds,
        )
        val saved = filtered.live.mapNotNull(save)
        PlaylistImportResult(
            saved = saved,
            skippedVod = filtered.skippedVod,
            skippedUnavailable = filtered.skippedUnavailable,
            skippedDuplicate = filtered.skippedDuplicate,
        )
    }

    private fun queryParam(rawQuery: String?, key: String): String? {
        if (rawQuery.isNullOrBlank()) return null
        val matches = rawQuery.split('&').mapNotNull { part ->
            if (part.substringBefore('=') != key) null
            else URLDecoder.decode(part.substringAfter('=', ""), "UTF-8")
        }
        return matches.singleOrNull()?.takeIf { it.isNotBlank() }
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
