package com.music.spotui.ui.screens


import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import app.myspoti.api.FriendActivity
import app.myspoti.api.MediaKind
import app.myspoti.api.TimeRange
import app.myspoti.api.TopContent
import app.myspoti.api.best
import app.myspoti.engine.R
import app.myspoti.host.android.MyspotiRuntime
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.music.spotui.data.api.TopStats
import com.music.spotui.data.local.ListenHistory
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.components.spotifyImageUrl
import com.music.spotui.ui.navigation.artistRoute
import com.music.spotui.ui.navigation.profileRoute
import com.music.spotui.ui.navigation.statsDetailRoute
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.tone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

private val StatsSubtle: Color get() = AppMuted
private val StatsCardBg: Color @Composable get() = tone(0xFF1F1F1F)
private val StatsBlueHighlight = Color(0xFF72B6FF)

internal val rangeLabels = listOf(
    TimeRange.SHORT_TERM to R.string.stats_range_short,
    TimeRange.MEDIUM_TERM to R.string.stats_range_medium,
    TimeRange.LONG_TERM to R.string.stats_range_long,
)

internal data class RemoteFetchResult(
    val complete: Boolean,
    val plays: List<ListenHistory.RemotePlay>,
)

/**
 * In-memory + disk-persisted cache of Spotify remote plays per account.
 * Prevents tab switching (`On Spotify` <-> `On this phone`) or transient page errors during
 * multi-page `recents` pagination from overwriting fuller listening history with partial pages.
 */
internal object SpotifyRemoteCache {
    data class Snapshot(
        val accountKey: String,
        val fetchedAtMs: Long,
        val complete: Boolean,
        val plays: List<ListenHistory.RemotePlay>,
    )

    private const val FILE_NAME = "spotify_remote_stats.json"
    private const val CACHE_TTL_MS = 3 * 60_000L
    private val lock = Any()
    @Volatile private var memory: Snapshot? = null

    private fun dayBucket(ms: Long, zone: java.util.TimeZone): Long =
        java.util.Calendar.getInstance(zone).apply {
            timeInMillis = ms
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis

    /**
     * Merges a partial/interrupted fetch (`partial`) with `previous`: days newer than `partial`'s
     * oldest reached day use `partial`; the boundary day takes whichever has more entries; older
     * days (such as past weeks) from `previous` are always kept so partial pagination never loses data.
     */
    internal fun mergePartialRemotePlays(
        previous: List<ListenHistory.RemotePlay>,
        partial: List<ListenHistory.RemotePlay>,
        zone: java.util.TimeZone = java.util.TimeZone.getDefault(),
    ): List<ListenHistory.RemotePlay> {
        if (partial.isEmpty()) return previous
        if (previous.isEmpty()) return partial
        val boundaryDay = partial.minOf { dayBucket(it.playedDayMs, zone) }
        val prevOnBoundary = previous.filter { dayBucket(it.playedDayMs, zone) == boundaryDay }
        val partOnBoundary = partial.filter { dayBucket(it.playedDayMs, zone) == boundaryDay }
        val boundaryPlays = if (prevOnBoundary.size > partOnBoundary.size) prevOnBoundary else partOnBoundary
        val newerPartial = partial.filter { dayBucket(it.playedDayMs, zone) > boundaryDay }
        val olderPrevious = previous.filter { dayBucket(it.playedDayMs, zone) < boundaryDay }
        return newerPartial + boundaryPlays + olderPrevious
    }

    private fun diskFile(context: android.content.Context): File = File(context.filesDir, FILE_NAME)

    private fun readRoot(file: File): org.json.JSONObject =
        runCatching {
            if (file.isFile) org.json.JSONObject(file.readText()) else org.json.JSONObject()
        }.getOrElse { org.json.JSONObject() }

    fun load(context: android.content.Context, accountKey: String): Snapshot? {
        memory?.takeIf { it.accountKey == accountKey }?.let { return it }
        synchronized(lock) {
            memory?.takeIf { it.accountKey == accountKey }?.let { return it }
            val root = readRoot(diskFile(context.applicationContext))
            val obj = (root.optJSONObject(accountKey)
                ?: if (accountKey != "default") root.optJSONObject("default") else null)
                ?: return null
            val arr = obj.optJSONArray("plays") ?: org.json.JSONArray()
            val plays = ArrayList<ListenHistory.RemotePlay>(arr.length())
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                plays += ListenHistory.RemotePlay(
                    playedDayMs = p.optLong("day", 0L),
                    key = p.optString("key"),
                    title = p.optString("title"),
                    artist = p.optString("artist"),
                    cover = p.optString("cover"),
                    durationMs = p.optLong("ms", 0L),
                )
            }
            return Snapshot(
                accountKey = accountKey,
                fetchedAtMs = obj.optLong("fetchedAtMs", 0L),
                complete = obj.optBoolean("complete", false),
                plays = plays,
            ).also { memory = it }
        }
    }

    fun isFresh(context: android.content.Context, accountKey: String, nowMs: Long): Boolean {
        val snap = load(context, accountKey) ?: return false
        return snap.complete && snap.plays.isNotEmpty() && nowMs - snap.fetchedAtMs in 0 until CACHE_TTL_MS
    }

    fun recordFetch(
        context: android.content.Context,
        accountKey: String,
        result: RemoteFetchResult,
        nowMs: Long,
        zone: java.util.TimeZone = java.util.TimeZone.getDefault(),
    ): List<ListenHistory.RemotePlay> {
        synchronized(lock) {
            val prev = load(context, accountKey)
            val prevPlays = prev?.plays.orEmpty()
            val nextPlays = when {
                result.complete && result.plays.isNotEmpty() -> result.plays
                result.complete && prevPlays.isEmpty() -> emptyList()
                !result.complete && result.plays.isNotEmpty() -> mergePartialRemotePlays(prevPlays, result.plays, zone)
                else -> prevPlays
            }
            val nextComplete = result.complete || (prev?.complete == true && nextPlays.size >= prevPlays.size && prevPlays.isNotEmpty())
            val snap = Snapshot(
                accountKey = accountKey,
                fetchedAtMs = if (result.complete) nowMs else (prev?.fetchedAtMs ?: 0L),
                complete = nextComplete,
                plays = nextPlays,
            )
            memory = snap
            runCatching {
                val file = diskFile(context.applicationContext)
                val root = readRoot(file)
                val arr = org.json.JSONArray()
                for (p in nextPlays) {
                    arr.put(
                        org.json.JSONObject()
                            .put("day", p.playedDayMs)
                            .put("key", p.key)
                            .put("title", p.title)
                            .put("artist", p.artist)
                            .put("cover", p.cover)
                            .put("ms", p.durationMs),
                    )
                }
                root.put(
                    accountKey,
                    org.json.JSONObject()
                        .put("fetchedAtMs", snap.fetchedAtMs)
                        .put("complete", snap.complete)
                        .put("plays", arr),
                )
                file.writeText(root.toString())
            }
            return nextPlays
        }
    }

    fun clearSession(context: android.content.Context? = null, forget: Boolean = false) {
        synchronized(lock) {
            memory = null
            if (forget && context != null) {
                runCatching { diskFile(context.applicationContext).delete() }
            }
        }
    }
}

private const val DEFAULT_REMOTE_TRACK_MS = 180_000L

internal suspend fun collectRecentRemotePlays(
    nowMs: Long = System.currentTimeMillis(),
    maxPages: Int = 36,
    retriesPerPage: Int = 3,
    retryDelayMs: Long = 250L,
    zone: java.util.TimeZone = java.util.TimeZone.getDefault(),
    fetchPage: suspend (offset: Int) -> app.myspoti.api.Page<app.myspoti.api.RecentEntry>,
): RemoteFetchResult {
    val cutoffMs = ListenHistory.pastWeekSummariesFor(emptyList(), 4, nowMs, zone).lastOrNull()?.startMs
        ?: ListenHistory.currentWeekStart(nowMs, zone)
    val groupDayMs = HashMap<String, Long>()
    val plays = ArrayList<ListenHistory.RemotePlay>()
    var offset = 0
    for (pageIdx in 0 until maxPages) {
        var page: app.myspoti.api.Page<app.myspoti.api.RecentEntry>? = null
        for (retry in 0 until retriesPerPage.coerceAtLeast(1)) {
            page = try {
                fetchPage(offset)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            if (page != null) break
            if (retry + 1 < retriesPerPage && retryDelayMs > 0L) {
                delay(retryDelayMs * (retry + 1))
            }
        }
        if (page == null) {
            return RemoteFetchResult(complete = false, plays = plays)
        }
        if (page.items.isEmpty()) break
        var oldestInPage: Long? = null
        for (entry in page.items) {
            val item = entry.item
            val dayMs = item.playedAtMs
            if (dayMs != null) {
                if (oldestInPage == null || dayMs < oldestInPage) oldestInPage = dayMs
                entry.childrenGroup?.let { gid -> groupDayMs.putIfAbsent(gid, dayMs) }
            }
            val resolvedDayMs = dayMs ?: entry.group?.let(groupDayMs::get) ?: continue
            if (entry.saved || item.kind != MediaKind.TRACK) continue
            plays += ListenHistory.RemotePlay(
                playedDayMs = resolvedDayMs,
                key = item.uri,
                title = item.title,
                artist = item.subtitle.orEmpty(),
                cover = spotifyImageUrl(item.images.best(200)?.url).orEmpty(),
                durationMs = item.durationMs.takeIf { it > 0L } ?: DEFAULT_REMOTE_TRACK_MS,
            )
        }
        val next = page.nextOffset
        if (next == null || next <= offset) break
        if (oldestInPage != null && oldestInPage < cutoffMs) break
        offset = next
    }
    return RemoteFetchResult(complete = true, plays = plays)
}

internal data class StatsArtistItem(
    val rank: Int,
    val name: String,
    val imageUrl: String,
    val uri: String? = null,
    val weeksInTop10: Int = 0,
    val trendUp: Boolean = false,
    val playCount: Int? = null,
)

internal data class StatsSongItem(
    val rank: Int,
    val title: String,
    val subtitle: String,
    val imageUrl: String,
    val playCount: Int? = null,
    val uri: String? = null,
)

internal data class StatsAlbumItem(
    val rank: Int,
    val title: String,
    val subtitle: String,
    val imageUrl: String,
    val playCount: Int? = null,
)

internal data class StatsDetailSnapshot(
    val dateLabel: String = "",
    val phrase: String = "",
    val artistTotal: Int = 0,
    val songTotal: Int = 0,
    val artists: List<StatsArtistItem> = emptyList(),
    val songs: List<StatsSongItem> = emptyList(),
    val albums: List<StatsAlbumItem> = emptyList(),
    /** True for Spotify Web API affinity lists (top N, not total unique listens). */
    val isAffinityList: Boolean = false,
)

internal fun StatsDetailSnapshot.toSharePayload(summary: String): com.music.spotui.ui.components.StatsSharePayload =
    com.music.spotui.ui.components.StatsSharePayload(
        dateLabel = dateLabel,
        artists = artists.take(5).map {
            com.music.spotui.ui.components.StatsShareArtist(it.rank, it.name, it.imageUrl, it.playCount)
        },
        songs = songs.take(5).map {
            com.music.spotui.ui.components.StatsShareSong(it.rank, it.title, it.imageUrl, it.playCount, it.subtitle)
        },
        summaryText = summary.ifBlank { dateLabel },
        albums = albums.take(5).map {
            com.music.spotui.ui.components.StatsShareAlbum(it.rank, it.title, it.subtitle, it.imageUrl, it.playCount)
        },
    )

/**
 * Formats a calendar week or range cleanly in Spotify's style:
 * same month -> "14 – 20 Dec", across months -> "30 Nov – 6 Dec".
 */
internal fun formatStatsDateRange(
    startMs: Long,
    endMs: Long,
    zone: java.util.TimeZone = java.util.TimeZone.getDefault(),
    locale: java.util.Locale = java.util.Locale.getDefault(),
): String {
    val startCal = java.util.Calendar.getInstance(zone).apply { timeInMillis = startMs }
    val endCal = java.util.Calendar.getInstance(zone).apply { timeInMillis = endMs }
    val monthFmt = java.text.SimpleDateFormat("MMM", locale)
    val startDay = startCal.get(java.util.Calendar.DAY_OF_MONTH)
    val endDay = endCal.get(java.util.Calendar.DAY_OF_MONTH)
    val sameMonth = startCal.get(java.util.Calendar.YEAR) == endCal.get(java.util.Calendar.YEAR) &&
        startCal.get(java.util.Calendar.MONTH) == endCal.get(java.util.Calendar.MONTH)
    return if (sameMonth) {
        "$startDay – $endDay ${monthFmt.format(endCal.time)}"
    } else {
        "$startDay ${monthFmt.format(startCal.time)} – $endDay ${monthFmt.format(endCal.time)}"
    }
}

private fun weekEndMs(weekStartMs: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): Long =
    java.util.Calendar.getInstance(zone).apply {
        timeInMillis = weekStartMs
        add(java.util.Calendar.DAY_OF_MONTH, 6)
        set(java.util.Calendar.HOUR_OF_DAY, 23)
        set(java.util.Calendar.MINUTE, 59)
        set(java.util.Calendar.SECOND, 59)
        set(java.util.Calendar.MILLISECOND, 999)
    }.timeInMillis

internal object StatsDrilldown {
    var snapshot: StatsDetailSnapshot by mutableStateOf(StatsDetailSnapshot())
    var shareSummary: String by mutableStateOf("")
    private val nextId = java.util.concurrent.atomic.AtomicLong(1L)
    private val entries = java.util.concurrent.ConcurrentHashMap<String, Pair<StatsDetailSnapshot, String>>()

    fun put(snap: StatsDetailSnapshot, summary: String): String {
        val id = "s${nextId.getAndIncrement()}"
        entries[id] = snap to summary
        if (entries.size > 24) {
            entries.keys.sortedBy { it.removePrefix("s").toLongOrNull() ?: 0L }
                .take(entries.size - 24)
                .forEach { entries.remove(it) }
        }
        return id
    }

    fun get(id: String?): Pair<StatsDetailSnapshot, String> =
        if (!id.isNullOrBlank()) entries[id] ?: (snapshot to shareSummary)
        else snapshot to shareSummary
}

/** Clean borderless pill selector with smooth color transition for Listening stats time ranges. */
@Composable
internal fun StatsChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val fg by androidx.compose.animation.animateColorAsState(
        if (selected) Color.Black else AppText,
        animationSpec = androidx.compose.animation.core.tween(200, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "statsChipFg",
    )
    Text(
        text = label,
        color = fg,
        fontSize = 13.5.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) AppAccent else tone(0xFF222222))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 9.dp),
    )
}

/** The tab switch at the top of Listening stats (`On Spotify` | `On this phone`) with a smooth sliding indicator pill. */
@Composable
internal fun StatsTabs(tab: Int, onTab: (Int) -> Unit) {
    val labels = listOf(R.string.stats_tab_spotify, R.string.stats_tab_phone)
    com.music.spotui.ui.components.SlidingSegmentedTabs(
        selectedIndex = tab,
        count = labels.size,
        onSelect = onTab,
        containerColor = tone(0xFF171717),
        indicatorColor = AppAccent,
        innerPadding = 3.dp,
        equalWidth = false,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    ) { i, selected ->
        val fg by androidx.compose.animation.animateColorAsState(
            if (selected) Color.Black else AppText,
            animationSpec = androidx.compose.animation.core.tween(180),
            label = "statsTabFg",
        )
        Text(
            text = stringResource(labels[i]),
            color = fg,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
        )
    }
}

/**
 * Spotify account Listening stats tab (`On Spotify`), redesigned in Spotify's bento layout with
 * clickable `Top artist` and `Top song` cards that open dedicated `Top artists` / `Top songs` screens.
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun SpotifyStatsTab(navController: NavController) {
    val context = LocalContext.current
    var range by rememberSaveable { mutableIntStateOf(0) }
    var attempt by remember { mutableIntStateOf(0) }
    var showInfo by remember { mutableStateOf(false) }
    val timeRange = rangeLabels[range.coerceIn(0, rangeLabels.lastIndex)].first
    val state by produceState<Result<TopContent>?>(TopStats.cached(timeRange)?.let { Result.success(it) }, timeRange, attempt) {
        val fresh = runCatching {
            if (!MyspotiRuntime.api.ready.value) {
                withTimeoutOrNull(6_000L) { MyspotiRuntime.api.ready.first { it } }
            }
            TopStats.get(timeRange, force = attempt > 0)
        }
        value = if (fresh.isSuccess) {
            fresh
        } else {
            delay(450L)
            runCatching { TopStats.get(timeRange, force = true) }
        }
    }
    val top = state?.getOrNull()
    val rangeTitle = stringResource(
        when (timeRange) {
            TimeRange.SHORT_TERM -> R.string.stats_heading_short
            TimeRange.MEDIUM_TERM -> R.string.stats_heading_medium
            TimeRange.LONG_TERM -> R.string.stats_heading_long
        },
    )
    val phrase = stringResource(
        when (timeRange) {
            TimeRange.SHORT_TERM -> R.string.stats_past_4_weeks_phrase
            TimeRange.MEDIUM_TERM -> R.string.stats_past_6_months_phrase
            TimeRange.LONG_TERM -> R.string.stats_this_year_phrase
        },
    )

    fun buildTopSnapshot(content: TopContent): Pair<StatsDetailSnapshot, String> {
        val artistItems = content.artists.mapIndexed { idx, a ->
            StatsArtistItem(
                rank = idx + 1,
                name = a.name,
                imageUrl = spotifyImageUrl(a.images.best(300)?.url).orEmpty(),
                uri = a.uri,
            )
        }
        val songItems = content.tracks.mapIndexed { idx, t ->
            StatsSongItem(
                rank = idx + 1,
                title = t.name,
                subtitle = t.artists.joinToString(", ") { it.name },
                imageUrl = spotifyImageUrl(t.album?.images?.best(200)?.url).orEmpty(),
                playCount = null,
                uri = t.uri,
            )
        }
        val snap = StatsDetailSnapshot(
            dateLabel = rangeTitle,
            phrase = phrase,
            artistTotal = content.artistTotal ?: artistItems.size,
            songTotal = content.trackTotal ?: songItems.size,
            artists = artistItems,
            songs = songItems,
            isAffinityList = true,
        )
        val summary = buildString {
            append("Listening stats ($rangeTitle)")
            artistItems.firstOrNull()?.let { append("\nTop artist: ${it.name}") }
            songItems.firstOrNull()?.let { append("\nTop song: ${it.title}") }
        }
        return snap to summary
    }

    LaunchedEffect(top, rangeTitle, phrase) {
        if (top != null) {
            val (snap, summary) = buildTopSnapshot(top)
            StatsDrilldown.snapshot = snap
            StatsDrilldown.shareSummary = summary
        }
    }

    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            containerColor = tone(0xFF282828),
            title = { Text(stringResource(R.string.stats_listening_stats), color = AppText, fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.stats_spotify_note), color = AppMuted, fontSize = 13.5.sp) },
            confirmButton = {
                TextButton(onClick = { showInfo = false }) { Text("OK", color = AppAccent, fontWeight = FontWeight.Bold) }
            },
        )
    }

    LazyColumn(contentPadding = PaddingValues(bottom = com.music.spotui.ui.components.bottomBarsSpace())) {
        item {
            Row(Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rangeLabels.forEachIndexed { i, (_, label) -> StatsChip(stringResource(label), i == range) { range = i } }
            }
        }
        when {
            state == null -> item { com.music.spotui.ui.components.SkeletonList(count = 6) }
            top == null -> item {
                com.music.spotui.ui.components.ErrorRetry(stringResource(R.string.stats_failed)) { attempt++ }
            }
            top.artists.isEmpty() && top.tracks.isEmpty() -> item {
                Text(stringResource(R.string.stats_empty), color = StatsSubtle, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
            }
            else -> {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp),
                    ) {
                        Text(rangeTitle, color = AppText, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.Outlined.HelpOutline,
                            contentDescription = null,
                            tint = AppMuted,
                            modifier = Modifier.size(18.dp).clickable { showInfo = true },
                        )
                    }
                }
                item {
                    val leadArtist = top.artists.firstOrNull()
                    val leadTrack = top.tracks.firstOrNull()
                    SpotifyTopCardsRow(
                        topArtistName = leadArtist?.name.orEmpty(),
                        topArtistImage = spotifyImageUrl(leadArtist?.images?.best(300)?.url).orEmpty(),
                        topSongName = leadTrack?.name.orEmpty(),
                        topSongImage = spotifyImageUrl(leadTrack?.album?.images?.best(300)?.url).orEmpty(),
                        onArtistClick = {
                            val (snap, summary) = buildTopSnapshot(top)
                            val sid = StatsDrilldown.put(snap, summary)
                            navController.navigate(statsDetailRoute("artists", sid))
                        },
                        onSongClick = {
                            val (snap, summary) = buildTopSnapshot(top)
                            val sid = StatsDrilldown.put(snap, summary)
                            navController.navigate(statsDetailRoute("songs", sid))
                        },
                    )
                }
                if (top.artists.isNotEmpty()) {
                    item(key = "top-artists-preview-header") {
                        StatsSectionRow(
                            title = stringResource(R.string.stats_top_artists_screen),
                            actionLabel = if (top.artists.size > 5) stringResource(R.string.stats_see_all) else null,
                            onAction = {
                                val (snap, summary) = buildTopSnapshot(top)
                                val sid = StatsDrilldown.put(snap, summary)
                                navController.navigate(statsDetailRoute("artists", sid))
                            },
                        )
                    }
                    itemsIndexed(top.artists.take(5), key = { idx, a -> "ta_${idx}_${a.uri}" }) { idx, artist ->
                        val img = spotifyImageUrl(artist.images.best(200)?.url).orEmpty()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = artist.uri.isNotBlank()) {
                                    navController.navigate(artistRoute(artist.name, artist.uri.substringAfterLast(':')))
                                }
                                .padding(horizontal = 16.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = (idx + 1).toString(),
                                color = StatsSubtle,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(24.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            com.music.spotui.ui.components.ProfileAvatar(
                                url = img.ifBlank { null },
                                name = artist.name,
                                size = 50.dp,
                            )
                            Text(
                                text = artist.name,
                                color = AppText,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(start = 14.dp, end = 8.dp),
                            )
                        }
                    }
                }
                if (top.tracks.isNotEmpty()) {
                    item(key = "top-songs-preview-header") {
                        StatsSectionRow(
                            title = stringResource(R.string.stats_top_songs_screen),
                            actionLabel = if (top.tracks.size > 5) stringResource(R.string.stats_see_all) else null,
                            onAction = {
                                val (snap, summary) = buildTopSnapshot(top)
                                val sid = StatsDrilldown.put(snap, summary)
                                navController.navigate(statsDetailRoute("songs", sid))
                            },
                        )
                    }
                    itemsIndexed(top.tracks.take(5), key = { idx, t -> "ts_${idx}_${t.uri}" }) { idx, track ->
                        val img = spotifyImageUrl(track.album?.images?.best(200)?.url).orEmpty()
                        val sub = track.artists.joinToString(", ") { it.name }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = track.uri.isNotBlank()) {
                                    SongPlayer.playSong(track.uri)
                                }
                                .padding(horizontal = 16.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = (idx + 1).toString(),
                                color = StatsSubtle,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(24.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            if (img.isNotBlank()) {
                                GlideImage(
                                    model = img,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)),
                                )
                            } else {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)).background(tone(0xFF282828)),
                                ) {
                                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = StatsSubtle)
                                }
                            }
                            Column(Modifier.weight(1f).padding(start = 14.dp, end = 8.dp)) {
                                Text(
                                    text = track.name,
                                    color = AppText,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (sub.isNotBlank()) {
                                    Text(
                                        text = sub,
                                        color = StatsSubtle,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            Text(stringResource(R.string.stats_spotify_note), color = AppMuted, fontSize = 12.sp, modifier = Modifier.padding(16.dp, 24.dp))
        }
    }
}

/** Clean equal-height 2-card layout for verified Spotify rankings (no unverified minutes or filler counts). */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun SpotifyTopCardsRow(
    topArtistName: String,
    topArtistImage: String,
    topSongName: String,
    topSongImage: String,
    onArtistClick: () -> Unit,
    onSongClick: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(StatsCardBg)
                .clickable(enabled = topArtistName.isNotBlank(), onClick = onArtistClick)
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.stats_top_artist_card),
                    color = StatsSubtle,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                if (topArtistName.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = StatsSubtle, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            if (topArtistName.isNotBlank()) {
                Text(
                    text = topArtistName,
                    color = AppText,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    lineHeight = 21.sp,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    text = stringResource(R.string.stats_empty_top_artist),
                    color = AppText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 20.sp,
                )
            }
            Spacer(Modifier.weight(1f).heightIn(min = 12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(CircleShape)
                    .background(tone(0xFF282828)),
                contentAlignment = Alignment.Center,
            ) {
                if (topArtistName.isNotBlank() && topArtistImage.isNotBlank()) {
                    GlideImage(
                        model = topArtistImage,
                        contentDescription = topArtistName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (topArtistName.isNotBlank()) {
                    Text(
                        text = topArtistName.first().uppercase(),
                        color = AppText,
                        fontSize = 40.sp,
                        fontWeight = FontWeight.Bold,
                    )
                } else {
                    Icon(Icons.Outlined.PersonOutline, contentDescription = null, tint = StatsSubtle, modifier = Modifier.size(44.dp))
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(StatsCardBg)
                .clickable(enabled = topSongName.isNotBlank(), onClick = onSongClick)
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.stats_top_song_card),
                    color = StatsSubtle,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                if (topSongName.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = StatsSubtle, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            if (topSongName.isNotBlank()) {
                Text(
                    text = topSongName,
                    color = AppText,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 21.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    text = stringResource(R.string.stats_empty_top_song),
                    color = AppText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 20.sp,
                )
            }
            Spacer(Modifier.weight(1f).heightIn(min = 12.dp))
            if (topSongImage.isNotBlank()) {
                GlideImage(
                    model = topSongImage,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(8.dp)),
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(tone(0xFF2B2B2B)),
                ) {
                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = StatsSubtle, modifier = Modifier.size(40.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun StatsBentoGrid(
    metricLabel: String,
    metricValue: String,
    metricDetail: String?,
    topArtistName: String,
    topArtistImage: String,
    topSongName: String,
    topSongDetail: String,
    topSongImage: String,
    onArtistClick: () -> Unit,
    onSongClick: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        // Left column: Metric card + Top artist card (with circular image).
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(StatsCardBg)
                    .padding(14.dp),
            ) {
                Text(metricLabel, color = StatsSubtle, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = metricValue,
                    color = AppText,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.8).sp,
                )
                if (!metricDetail.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(metricDetail, color = StatsSubtle, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 2)
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(StatsCardBg)
                    .clickable(enabled = topArtistName.isNotBlank(), onClick = onArtistClick)
                    .padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.stats_top_artist_card),
                        color = StatsSubtle,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f),
                    )
                    if (topArtistName.isNotBlank()) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = StatsSubtle, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.height(4.dp))
                if (topArtistName.isNotBlank()) {
                    Text(
                        text = topArtistName,
                        color = AppText,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.stats_empty_top_artist),
                        color = AppText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 20.sp,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(CircleShape)
                        .background(tone(0xFF282828)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (topArtistName.isNotBlank() && topArtistImage.isNotBlank()) {
                        GlideImage(
                            model = topArtistImage,
                            contentDescription = topArtistName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (topArtistName.isNotBlank()) {
                        Text(
                            text = topArtistName.first().uppercase(),
                            color = AppText,
                            fontSize = 40.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    } else {
                        Icon(Icons.Outlined.PersonOutline, contentDescription = null, tint = StatsSubtle, modifier = Modifier.size(44.dp))
                    }
                }
            }
        }

        // Right column: tall Top song card with square album cover aligned cleanly at bottom.
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(StatsCardBg)
                .clickable(enabled = topSongName.isNotBlank(), onClick = onSongClick)
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.stats_top_song_card),
                    color = StatsSubtle,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                if (topSongName.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = StatsSubtle, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            if (topSongName.isNotBlank()) {
                Text(
                    text = topSongName,
                    color = AppText,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 21.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    text = stringResource(R.string.stats_empty_top_song),
                    color = AppText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 20.sp,
                )
            }
            if (topSongDetail.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = topSongDetail,
                    color = StatsSubtle,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.weight(1f).heightIn(min = 12.dp))
            if (topSongImage.isNotBlank()) {
                GlideImage(
                    model = topSongImage,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(8.dp)),
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(tone(0xFF2B2B2B)),
                ) {
                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = StatsSubtle, modifier = Modifier.size(40.dp))
                }
            }
        }
    }
}

@Composable
private fun StatsSectionRow(title: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(16.dp, 20.dp, 16.dp, 10.dp),
    ) {
        Text(title, color = AppText, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                color = StatsSubtle,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

internal data class ChartBar(val label: String, val minutes: Long)

/**
 * Period-aware bar chart for "On this phone":
 * - `period == 0` (1 month / Past month): Minutes per week (last 5 weeks)
 * - `period == 1` (1 year): Minutes per month (last 12 months, labeled Jan..Dec)
 * - `period == 2` (All time): Minutes per year (or per month when only 1 year recorded so all-time never mislabels weekly!)
 */
@Composable
internal fun PeriodMinutesChart(period: Int, modifier: Modifier = Modifier) {
    val chartState by produceState<Triple<String, String, List<ChartBar>>?>(null, period) {
        value = withContext(Dispatchers.IO) {
            val locale = java.util.Locale.getDefault()
            when (period) {
                0 -> {
                    val weeks = ListenHistory.weekly(5)
                    val pat = android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMM")
                    val fmt = java.text.SimpleDateFormat(pat, locale)
                    val bars = weeks.map { ChartBar(fmt.format(java.util.Date(it.startMs)), it.minutes) }
                    Triple("weekly", (weeks.lastOrNull()?.minutes ?: 0L).toString(), bars)
                }
                1 -> {
                    val months = ListenHistory.monthly(12)
                    val fmt = java.text.SimpleDateFormat("MMM", locale)
                    val bars = months.map { ChartBar(fmt.format(java.util.Date(it.startMs)), it.minutes) }
                    Triple("monthly", (months.lastOrNull()?.minutes ?: 0L).toString(), bars)
                }
                else -> {
                    val years = ListenHistory.yearly(6)
                    val bars = years.map { ChartBar(it.year.toString(), it.minutes) }
                    Triple("yearly", (years.lastOrNull()?.minutes ?: 0L).toString(), bars)
                }
            }
        }
    }
    val (mode, currentMinutesStr, bars) = chartState ?: return
    if (bars.isEmpty()) return
    val currentMinutes = currentMinutesStr.toLongOrNull() ?: 0L
    val titleRes = when (mode) {
        "monthly" -> R.string.stats_monthly_minutes
        "yearly" -> R.string.stats_yearly_minutes
        else -> R.string.stats_weekly_minutes
    }
    val subRes = when (mode) {
        "monthly" -> R.string.stats_this_month
        "yearly" -> R.string.stats_this_year
        else -> R.string.stats_this_week
    }
    val max = bars.maxOf { it.minutes }.coerceAtLeast(1)
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        runCatching {
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
    val anims = remember(period, bars) {
        bars.map { androidx.compose.animation.core.Animatable(if (reduceMotion) 1f else 0f) }
    }
    LaunchedEffect(period, bars, reduceMotion) {
        if (reduceMotion) {
            anims.forEach { it.snapTo(1f) }
            return@LaunchedEffect
        }
        val stepMs = if (bars.size > 8) 38L else 62L
        anims.forEachIndexed { idx, anim ->
            launch {
                kotlinx.coroutines.delay(idx * stepMs)
                anim.animateTo(
                    targetValue = 1f,
                    animationSpec = androidx.compose.animation.core.tween(
                        durationMillis = 480,
                        easing = androidx.compose.animation.core.FastOutSlowInEasing,
                    ),
                )
            }
        }
    }

    Column(modifier.padding(16.dp, 12.dp)) {
        Text(stringResource(titleRes), color = AppText, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Text(
            stringResource(subRes, currentMinutes),
            color = StatsSubtle,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
        )
        Row(
            Modifier.fillMaxWidth().height(120.dp),
            horizontalArrangement = Arrangement.spacedBy(if (bars.size > 8) 4.dp else 6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            bars.forEachIndexed { i, bar ->
                val frac = anims.getOrNull(i)?.value ?: 1f
                val targetHeight = (96f * bar.minutes / max).coerceAtLeast(2f)
                val shownHeight = (targetHeight * frac).coerceAtLeast(if (frac > 0.02f) 2f else 0f)
                val shownMinutes = (bar.minutes * frac).toLong()
                Column(
                    Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (bar.minutes > 0 && frac > 0.05f) {
                        Text(
                            "$shownMinutes",
                            color = StatsSubtle,
                            fontSize = if (bars.size > 8) 9.sp else 10.sp,
                            maxLines = 1,
                        )
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(shownHeight.dp)
                            .then(
                                if (i == bars.lastIndex) {
                                    Modifier.clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(AppAccent)
                                } else {
                                    Modifier.clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(tone(0xFF535353))
                                },
                            ),
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(if (bars.size > 8) 4.dp else 6.dp),
        ) {
            bars.forEach { bar ->
                Text(
                    bar.label,
                    color = StatsSubtle,
                    fontSize = if (bars.size > 8) 9.sp else 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** Backwards-compatible wrapper for callers expecting WeeklyMinutesChart(). */
@Composable
internal fun WeeklyMinutesChart(modifier: Modifier = Modifier) = PeriodMinutesChart(period = 0, modifier = modifier)

/**
 * Full-screen "Top artists" (`img6`) and "Top songs" (`img7`) drilldown destination,
 * navigated to from Listening stats bento cards, "See all", or Past weeks rows.
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun StatsDetailScreen(navController: NavController, mode: String, snapshotId: String? = null) {
    val context = LocalContext.current
    val (snapshot, shareSummary) = remember(snapshotId) { StatsDrilldown.get(snapshotId) }
    val isArtists = mode != "songs"
    val titleRes = if (isArtists) R.string.stats_top_artists_screen else R.string.stats_top_songs_screen
    var showShare by remember { mutableStateOf(false) }

    if (showShare) {
        com.music.spotui.ui.components.StatsShareSheet(
            payload = snapshot.toSharePayload(shareSummary),
            initialPage = if (isArtists) 2 else 1,
            onDismiss = { showShare = false },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(com.music.spotui.ui.theme.PageFill)
            .statusBarsPadding(),
    ) {
        // Top header: Back arrow | "Top artists" / "Top songs" | Share button
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 4.dp),
        ) {
            IconButton(
                onClick = { navController.popBackStack() },
                modifier = Modifier.align(Alignment.CenterStart),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.accessibility_navigate_back), tint = AppText)
            }
            Text(
                text = stringResource(titleRes),
                color = AppText,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center),
            )
            IconButton(
                onClick = { showShare = true },
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                Icon(Icons.Outlined.Share, stringResource(R.string.a11y_share), tint = AppText, modifier = Modifier.size(20.dp))
            }
        }

        LazyColumn(contentPadding = PaddingValues(bottom = com.music.spotui.ui.components.bottomBarsSpace())) {
            item(key = "headline") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    if (snapshot.dateLabel.isNotBlank()) {
                        Text(snapshot.dateLabel, color = StatsSubtle, fontSize = 13.sp)
                        Spacer(Modifier.height(6.dp))
                    }
                    val countText = if (isArtists) {
                        stringResource(R.string.stats_n_artists, snapshot.artistTotal)
                    } else {
                        stringResource(R.string.stats_n_songs, snapshot.songTotal)
                    }
                    val prefixRes = if (snapshot.isAffinityList) R.string.stats_your_top else R.string.stats_you_listened_to
                    val headline = buildAnnotatedString {
                        append(stringResource(prefixRes))
                        append(" ")
                        withStyle(SpanStyle(color = StatsBlueHighlight)) {
                            append(countText)
                        }
                        if (snapshot.phrase.isNotBlank()) {
                            append(" ")
                            append(snapshot.phrase)
                        }
                    }
                    Text(
                        text = headline,
                        color = AppText,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 34.sp,
                        letterSpacing = (-0.5).sp,
                    )
                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
                }
            }

            if (isArtists) {
                items(snapshot.artists, key = { "${it.rank}_${it.name}" }) { artist ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = artist.name.isNotBlank()) {
                                val id = artist.uri?.substringAfterLast(':').orEmpty()
                                navController.navigate(artistRoute(artist.name, id))
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.width(26.dp),
                        ) {
                            if (artist.trendUp) {
                                UpTriangle(Modifier.size(8.dp))
                                Spacer(Modifier.height(2.dp))
                            }
                            Text(
                                text = artist.rank.toString(),
                                color = AppText,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        com.music.spotui.ui.components.ProfileAvatar(
                            url = artist.imageUrl.ifBlank { null },
                            name = artist.name,
                            size = 72.dp,
                        )
                        Column(Modifier.weight(1f).padding(start = 16.dp, end = 8.dp)) {
                            Text(
                                text = artist.name,
                                color = AppText,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (artist.weeksInTop10 > 0) {
                                Text(
                                    text = pluralStringResource(R.plurals.stats_weeks_top10, artist.weeksInTop10, artist.weeksInTop10),
                                    color = StatsSubtle,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                        }
                    }
                }
            } else {
                items(snapshot.songs, key = { "${it.rank}_${it.title}_${it.subtitle}" }) { song ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !song.uri.isNullOrBlank() || song.subtitle.isNotBlank()) {
                                val u = song.uri
                                if (!u.isNullOrBlank()) {
                                    SongPlayer.playSong(u)
                                } else {
                                    navController.navigate(artistRoute(song.subtitle.substringBefore(',').trim()))
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = song.rank.toString(),
                            color = AppText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(26.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        if (song.imageUrl.isNotBlank()) {
                            GlideImage(
                                model = song.imageUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(68.dp).clip(RoundedCornerShape(6.dp)),
                            )
                        } else {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(68.dp).clip(RoundedCornerShape(6.dp)).background(tone(0xFF282828)),
                            ) {
                                Icon(Icons.Default.MusicNote, contentDescription = null, tint = StatsSubtle)
                            }
                        }
                        Column(Modifier.weight(1f).padding(start = 16.dp, end = 8.dp)) {
                            Text(
                                text = song.title,
                                color = AppText,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (song.subtitle.isNotBlank()) {
                                Text(
                                    text = song.subtitle,
                                    color = StatsSubtle,
                                    fontSize = 13.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            song.playCount?.takeIf { it > 0 }?.let { count ->
                                Text(
                                    text = stringResource(R.string.recap_plays, count),
                                    color = StatsSubtle,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpTriangle(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val p = Path().apply {
            moveTo(size.width / 2f, 0f)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(p, color = AppAccent)
    }
}

/**
 * "Your #1 artist of the past 4 weeks" under an artist's name, matching Spotify's borderless
 * faded green trend-arrow row and navigating to the corresponding Top artists breakdown.
 */
@Composable
fun ArtistTopBadge(
    artistId: String,
    modifier: Modifier = Modifier,
    onOpenStats: ((snapshotId: String?) -> Unit)? = null,
) {
    if (artistId.isBlank()) return
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val uri = if (artistId.startsWith("spotify:")) artistId else "spotify:artist:$artistId"
    val rank by produceState<Pair<TimeRange, Int>?>(null, uri) {
        value = runCatching {
            TopStats.rankOf(uri, TimeRange.entries.associateWith { r -> TopStats.get(r).artists.map { it.uri } })
        }.getOrNull()
    }
    var displayed by remember(uri) { mutableStateOf<Pair<TimeRange, Int>?>(null) }
    LaunchedEffect(rank) { if (rank != null) displayed = rank }

    androidx.compose.animation.AnimatedVisibility(
        visible = rank != null && displayed != null,
        enter = if (reduce) androidx.compose.animation.EnterTransition.None
        else androidx.compose.animation.expandVertically(
            animationSpec = androidx.compose.animation.core.tween(260, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        ) + androidx.compose.animation.fadeIn(
            animationSpec = androidx.compose.animation.core.tween(260, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        ),
        exit = if (reduce) androidx.compose.animation.ExitTransition.None
        else androidx.compose.animation.shrinkVertically(
            animationSpec = androidx.compose.animation.core.tween(180),
        ) + androidx.compose.animation.fadeOut(
            animationSpec = androidx.compose.animation.core.tween(180),
        ),
    ) {
        val (range, n) = displayed ?: return@AnimatedVisibility
        val textRes = when (range) {
            TimeRange.SHORT_TERM -> R.string.artist_top_short
            TimeRange.MEDIUM_TERM -> R.string.artist_top_medium
            TimeRange.LONG_TERM -> R.string.artist_top_long
        }
        val dateLabelRes = when (range) {
            TimeRange.SHORT_TERM -> R.string.stats_heading_short
            TimeRange.MEDIUM_TERM -> R.string.stats_heading_medium
            TimeRange.LONG_TERM -> R.string.stats_heading_long
        }
        val phraseRes = when (range) {
            TimeRange.SHORT_TERM -> R.string.stats_past_4_weeks_phrase
            TimeRange.MEDIUM_TERM -> R.string.stats_past_6_months_phrase
            TimeRange.LONG_TERM -> R.string.stats_this_year_phrase
        }
        val rawText = stringResource(textRes, n)
        val rankToken = "#$n"
        val styledText = remember(rawText, rankToken) {
            val idx = rawText.indexOf(rankToken)
            buildAnnotatedString {
                if (idx >= 0) {
                    append(rawText.substring(0, idx))
                    withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold)) {
                        append(rankToken)
                    }
                    append(rawText.substring(idx + rankToken.length))
                } else {
                    append(rawText)
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier
                .padding(start = 16.dp, top = 12.dp, end = 16.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = onOpenStats != null) {
                    scope.launch {
                        val content = runCatching { TopStats.get(range) }.getOrNull()
                        val sid = content?.let { c ->
                            val artistItems = c.artists.mapIndexed { idx, a ->
                                StatsArtistItem(
                                    rank = idx + 1,
                                    name = a.name,
                                    imageUrl = spotifyImageUrl(a.images.best(300)?.url).orEmpty(),
                                    uri = a.uri,
                                )
                            }
                            val songItems = c.tracks.mapIndexed { idx, t ->
                                StatsSongItem(
                                    rank = idx + 1,
                                    title = t.name,
                                    subtitle = t.artists.joinToString(", ") { it.name },
                                    imageUrl = spotifyImageUrl(t.album?.images?.best(200)?.url).orEmpty(),
                                    playCount = null,
                                    uri = t.uri,
                                )
                            }
                            val dateText = context.getString(dateLabelRes)
                            val snap = StatsDetailSnapshot(
                                dateLabel = dateText,
                                phrase = context.getString(phraseRes),
                                artistTotal = c.artistTotal ?: artistItems.size,
                                songTotal = c.trackTotal ?: songItems.size,
                                artists = artistItems,
                                songs = songItems,
                                isAffinityList = true,
                            )
                            val summary = buildString {
                                append("Listening stats ($dateText)")
                                artistItems.firstOrNull()?.let { append("\nTop artist: ${it.name}") }
                                songItems.firstOrNull()?.let { append("\nTop song: ${it.title}") }
                            }
                            StatsDrilldown.put(snap, summary)
                        }
                        onOpenStats?.invoke(sid)
                    }
                }
                .padding(vertical = 4.dp),
        ) {
            TrendUpFadedIcon(Modifier.size(width = 26.dp, height = 20.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                text = styledText,
                color = AppText,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Normal,
            )
            if (onOpenStats != null) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = AppText.copy(alpha = 0.65f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/**
 * Half-faded green diagonal trend-up arrow matching Spotify's artist top-ranking indicator:
 * fades smoothly from translucent dark green at the bottom-left tail to vibrant green at the tip.
 */
@Composable
private fun TrendUpFadedIcon(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val sx = size.width / 26f
        val sy = size.height / 20f
        val brush = androidx.compose.ui.graphics.Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to AppAccent.copy(alpha = 0.08f),
                0.38f to AppAccent.copy(alpha = 0.55f),
                0.78f to AppAccent,
                1.0f to Color(0xFF22F26B),
            ),
            start = androidx.compose.ui.geometry.Offset(1f * sx, 19f * sy),
            end = androidx.compose.ui.geometry.Offset(25f * sx, 2f * sy),
        )
        val linePath = Path().apply {
            moveTo(2.4f * sx, 17.6f * sy)
            lineTo(8.0f * sx, 10.6f * sy)
            lineTo(13.0f * sx, 14.2f * sy)
            lineTo(20.4f * sx, 6.2f * sy)
        }
        drawPath(
            path = linePath,
            brush = brush,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = 3.2f * sx,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round,
            ),
        )
        val headPath = Path().apply {
            moveTo(16.6f * sx, 3.6f * sy)
            lineTo(24.6f * sx, 2.2f * sy)
            lineTo(22.8f * sx, 10.2f * sy)
            close()
        }
        drawPath(path = headPath, brush = brush)
        drawPath(
            path = headPath,
            brush = brush,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = 1.6f * sx,
                join = androidx.compose.ui.graphics.StrokeJoin.Round,
            ),
        )
    }
}

/**
 * Friend activity, as the official feed shows it: each followed person sharing their listening,
 * their latest track and where it was played from, "Now" for the past 15 minutes.
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun FriendActivityScreen(navController: NavController) {
    var attempt by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<Result<List<FriendActivity>>?>(null) }
    LaunchedEffect(attempt) {
        state = runCatching { MyspotiRuntime.api.users.friendActivity() }
    }
    val now = remember(state) { System.currentTimeMillis() }
    Column(Modifier.fillMaxSize().background(com.music.spotui.ui.theme.PageFill).statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(4.dp, 12.dp, 8.dp, 8.dp)) {
            IconButton(onClick = { navController.popBackStack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.accessibility_navigate_back), tint = AppText)
            }
            Text(
                stringResource(R.string.friends_title),
                fontWeight = FontWeight.Bold,
                color = AppText,
                fontSize = 22.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.Filled.Refresh,
                stringResource(R.string.friends_refresh),
                tint = AppText,
                modifier = Modifier.size(40.dp).clip(CircleShape).clickable { state = null; attempt++ }.padding(8.dp),
            )
        }
        val s = state
        val friends = s?.getOrNull()
        LazyColumn(contentPadding = PaddingValues(bottom = com.music.spotui.ui.components.bottomBarsSpace())) {
            when {
                s == null -> item { com.music.spotui.ui.components.SkeletonList(count = 6, round = true) }
                friends == null -> item {
                    com.music.spotui.ui.components.ErrorRetry(stringResource(R.string.friends_failed)) { state = null; attempt++ }
                }
                friends.isEmpty() -> item {
                    Text(stringResource(R.string.friends_empty), color = StatsSubtle, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
                }
                else -> items(friends, key = { it.user.uri }) { f -> FriendRow(f, now, navController) }
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun FriendRow(f: FriendActivity, now: Long, navController: NavController) {
    val track = f.track
    val openProfile = { navController.navigate(profileRoute(f.user.uri.substringAfterLast(':'), f.user.name)) }
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth()
            .clickable { if (track != null) SongPlayer.playSong(track.uri, contextUri = f.contextUri) else openProfile() }
            .padding(16.dp, 10.dp),
    ) {
        Box(Modifier.clip(CircleShape).clickable(onClick = openProfile)) {
            com.music.spotui.ui.components.ProfileAvatar(url = f.user.imageUrl, name = f.user.name, size = 48.dp)
        }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    Text(
                        f.user.name,
                        color = AppText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable(onClick = openProfile),
                    )
                }
                if (f.isNowPlaying(now)) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape).background(AppAccent),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.friends_now), color = AppAccent, fontSize = 12.sp, maxLines = 1)
                } else if (f.timestampMs > 0) {
                    Text(
                        android.text.format.DateUtils.getRelativeTimeSpanString(
                            f.timestampMs,
                            now,
                            android.text.format.DateUtils.MINUTE_IN_MILLIS,
                            android.text.format.DateUtils.FORMAT_ABBREV_RELATIVE,
                        ).toString(),
                        color = StatsSubtle,
                        fontSize = 12.sp,
                        maxLines = 1,
                    )
                }
            }
            if (track != null) {
                Text(
                    listOf(track.name, track.artists.joinToString(", ") { it.name }).filter { it.isNotBlank() }.joinToString(" • "),
                    color = AppText,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
                val where = f.contextName ?: track.album?.name
                if (!where.isNullOrBlank()) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    Icon(Icons.Outlined.QueueMusic, contentDescription = null, tint = StatsSubtle, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(where, color = StatsSubtle, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        f.trackImageUrl?.let { cover ->
            GlideImage(
                model = spotifyImageUrl(cover.replaceFirst("http://", "https://")),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.padding(start = 10.dp).size(44.dp).clip(RoundedCornerShape(4.dp)),
            )
        }
    }
}
