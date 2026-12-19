package com.music.spotui.ui.screens

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val StatsSubtle: Color get() = AppMuted
private val StatsCardBg: Color @Composable get() = tone(0xFF1F1F1F)
private val StatsBlueHighlight = Color(0xFF72B6FF)

internal val rangeLabels = listOf(
    TimeRange.SHORT_TERM to R.string.stats_range_short,
    TimeRange.MEDIUM_TERM to R.string.stats_range_medium,
    TimeRange.LONG_TERM to R.string.stats_range_long,
)

internal data class StatsArtistItem(
    val rank: Int,
    val name: String,
    val imageUrl: String,
    val uri: String? = null,
    val weeksInTop10: Int = 0,
    val trendUp: Boolean = false,
)

internal data class StatsSongItem(
    val rank: Int,
    val title: String,
    val subtitle: String,
    val imageUrl: String,
    val playCount: Int? = null,
    val uri: String? = null,
)

internal data class StatsDetailSnapshot(
    val dateLabel: String = "",
    val phrase: String = "",
    val artistTotal: Int = 0,
    val songTotal: Int = 0,
    val artists: List<StatsArtistItem> = emptyList(),
    val songs: List<StatsSongItem> = emptyList(),
)

internal object StatsDrilldown {
    var snapshot: StatsDetailSnapshot by mutableStateOf(StatsDetailSnapshot())
    var shareSummary: String by mutableStateOf("")
}

/** Clean borderless pill selector matching img3 for Listening stats time ranges. */
@Composable
internal fun StatsChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        color = if (selected) Color.Black else AppText,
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

/** The tab switch at the top of Listening stats (`On Spotify` | `On this phone`) styled cleanly as sleek borderless pills. */
@Composable
internal fun StatsTabs(tab: Int, onTab: (Int) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(50))
            .background(tone(0xFF171717))
            .padding(3.dp),
    ) {
        listOf(R.string.stats_tab_spotify, R.string.stats_tab_phone).forEachIndexed { i, label ->
            val selected = i == tab
            Text(
                text = stringResource(label),
                color = if (selected) Color.Black else AppText,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) AppAccent else Color.Transparent)
                    .clickable { onTab(i) }
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            )
        }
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
    val scope = rememberCoroutineScope()
    var range by rememberSaveable { mutableIntStateOf(0) }
    var attempt by remember { mutableIntStateOf(0) }
    var showInfo by remember { mutableStateOf(false) }
    val timeRange = rangeLabels[range].first
    val state by produceState<Result<TopContent>?>(TopStats.cached(timeRange)?.let { Result.success(it) }, timeRange, attempt) {
        value = runCatching { TopStats.get(timeRange, force = attempt > 0) }
    }
    val periodData by produceState<Triple<Long, List<ListenHistory.WeekSummary>, List<ListenHistory.Listen>>?>(null, range, attempt) {
        value = withContext(Dispatchers.IO) {
            val days = when (range) {
                0 -> 28L
                1 -> 180L
                else -> 365L
            }
            val nowMs = System.currentTimeMillis()
            val since = nowMs - days * 86_400_000L
            val remoteEntries = runCatching {
                val page1 = MyspotiRuntime.api.recents.recentEntries(0, 50)
                val page2 = if (page1.items.size >= 50) {
                    runCatching { MyspotiRuntime.api.recents.recentEntries(50, 50).items }.getOrDefault(emptyList())
                } else emptyList()
                (page1.items + page2).mapNotNull { entry ->
                    val item = entry.item
                    val dayMs = item.playedAtMs ?: return@mapNotNull null
                    if (entry.saved || item.kind != MediaKind.TRACK || item.durationMs <= 0L) return@mapNotNull null
                    ListenHistory.RemotePlay(
                        playedDayMs = dayMs,
                        key = item.uri,
                        title = item.title,
                        artist = item.subtitle.orEmpty(),
                        cover = spotifyImageUrl(item.images.best(200)?.url).orEmpty(),
                        durationMs = item.durationMs,
                    )
                }
            }.getOrDefault(emptyList())
            val merged = ListenHistory.mergeWithRemote(ListenHistory.allUnified(), remoteEntries, nowMs)
            val recap = ListenHistory.recapBetweenFor(merged, since, limit = 10)
            val weeks = ListenHistory.pastWeekSummariesFor(merged, 4, nowMs)
            Triple(recap.minutes, weeks, merged)
        }
    }
    val top = state?.getOrNull()
    val listenedMinutes = periodData?.first ?: 0L
    val pastWeeks = periodData?.second.orEmpty()
    val mergedListens = periodData?.third.orEmpty()
    val rangeTitle = stringResource(
        when (range) {
            0 -> R.string.stats_heading_short
            1 -> R.string.stats_heading_medium
            else -> R.string.stats_heading_long
        },
    )
    val phrase = stringResource(
        when (range) {
            0 -> R.string.stats_past_4_weeks_phrase
            1 -> R.string.stats_past_6_months_phrase
            else -> R.string.stats_this_year_phrase
        },
    )
    val locale = remember { java.util.Locale.getDefault() }
    val dayMonthPattern = remember(locale) { android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMM") }
    val dayMonthFormat = remember(dayMonthPattern, locale) { java.text.SimpleDateFormat(dayMonthPattern, locale) }
    val rangeDateSubtitle = remember(range, dayMonthFormat) {
        val now = System.currentTimeMillis()
        val days = when (range) {
            0 -> 28L
            1 -> 180L
            else -> 365L
        }
        "${dayMonthFormat.format(java.util.Date(now - days * 86_400_000L))} – ${dayMonthFormat.format(java.util.Date(now))}"
    }

    fun publishSnapshot(content: TopContent) {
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
        StatsDrilldown.snapshot = StatsDetailSnapshot(
            dateLabel = rangeTitle,
            phrase = phrase,
            artistTotal = content.artistTotal ?: artistItems.size,
            songTotal = content.trackTotal ?: songItems.size,
            artists = artistItems,
            songs = songItems,
        )
        val topArtist = artistItems.firstOrNull()?.name.orEmpty()
        val topSong = songItems.firstOrNull()?.title.orEmpty()
        StatsDrilldown.shareSummary = buildString {
            append("Listening stats ($rangeTitle)")
            if (topArtist.isNotBlank()) append("\nTop artist: $topArtist")
            if (topSong.isNotBlank()) append("\nTop song: $topSong")
        }
    }

    LaunchedEffect(top, rangeTitle, phrase) {
        if (top != null) publishSnapshot(top)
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
            else -> {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(rangeTitle, color = AppText, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    Icons.Outlined.HelpOutline,
                                    contentDescription = null,
                                    tint = AppMuted,
                                    modifier = Modifier.size(18.dp).clickable { showInfo = true },
                                )
                            }
                            Text(
                                text = rangeDateSubtitle,
                                color = StatsSubtle,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
                item {
                    val leadArtist = top.artists.firstOrNull()
                    val leadTrack = top.tracks.firstOrNull()
                    StatsBentoGrid(
                        metricLabel = stringResource(R.string.stats_minutes_listened),
                        metricValue = listenedMinutes.toString(),
                        metricDetail = null,
                        topArtistName = leadArtist?.name.orEmpty(),
                        topArtistImage = spotifyImageUrl(leadArtist?.images?.best(300)?.url).orEmpty(),
                        topSongName = leadTrack?.name.orEmpty(),
                        topSongDetail = leadTrack?.artists?.joinToString(", ") { it.name }.orEmpty(),
                        topSongImage = spotifyImageUrl(leadTrack?.album?.images?.best(300)?.url).orEmpty(),
                        onArtistClick = {
                            publishSnapshot(top)
                            navController.navigate(statsDetailRoute("artists"))
                        },
                        onSongClick = {
                            publishSnapshot(top)
                            navController.navigate(statsDetailRoute("songs"))
                        },
                    )
                }
                if (pastWeeks.isNotEmpty()) {
                    item {
                        StatsSectionRow(title = stringResource(R.string.stats_past_weeks))
                    }
                    items(pastWeeks, key = { it.startMs }) { wk ->
                        val rangeStr = "${dayMonthFormat.format(java.util.Date(wk.startMs))} – ${dayMonthFormat.format(java.util.Date(wk.endMs))}"
                        val hasData = wk.listens > 0
                        val leadTrack = wk.topTrack
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(tone(if (hasData) 0xFF1F1F1F else 0xFF151515))
                                .then(
                                    if (hasData) {
                                        Modifier.clickable {
                                            scope.launch {
                                                val weekData = withContext(Dispatchers.IO) {
                                                    val base = mergedListens.ifEmpty { ListenHistory.allUnified() }
                                                    ListenHistory.recapBetweenFor(base, wk.startMs, wk.endMs + 1, limit = 50)
                                                }
                                                StatsDrilldown.snapshot = StatsDetailSnapshot(
                                                    dateLabel = rangeStr,
                                                    phrase = context.getString(R.string.stats_this_week_phrase),
                                                    artistTotal = weekData.uniqueArtists,
                                                    songTotal = weekData.uniqueTracks,
                                                    artists = weekData.topArtists.mapIndexed { idx, r ->
                                                        StatsArtistItem(idx + 1, r.name, r.cover, weeksInTop10 = 1, trendUp = idx < 3 && r.count >= 2)
                                                    },
                                                    songs = weekData.topTracks.mapIndexed { idx, r ->
                                                        StatsSongItem(idx + 1, r.name, r.subtitle, r.cover, playCount = r.count)
                                                    },
                                                )
                                                navController.navigate(statsDetailRoute("songs"))
                                            }
                                        }
                                    } else Modifier,
                                )
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                        ) {
                            if (hasData && !leadTrack?.cover.isNullOrBlank()) {
                                GlideImage(
                                    model = leadTrack!!.cover,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)),
                                )
                            } else {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(tone(if (hasData) 0xFF282828 else 0xFF1C1C1C)),
                                ) {
                                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = StatsSubtle.copy(alpha = if (hasData) 0.9f else 0.4f))
                                }
                            }
                            Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
                                Text(
                                    text = rangeStr,
                                    color = if (hasData) AppText else StatsSubtle.copy(alpha = 0.65f),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (hasData && leadTrack != null) {
                                    Text(
                                        text = leadTrack.name,
                                        color = StatsSubtle,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = stringResource(R.string.recap_plays, leadTrack.count),
                                        color = StatsSubtle,
                                        fontSize = 12.sp,
                                    )
                                } else {
                                    Text(
                                        text = stringResource(R.string.stats_no_week_stats),
                                        color = StatsSubtle.copy(alpha = 0.55f),
                                        fontSize = 12.5.sp,
                                    )
                                }
                            }
                            if (hasData) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = StatsSubtle)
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
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (topArtistName.isNotBlank()) {
                        com.music.spotui.ui.components.ProfileAvatar(
                            url = topArtistImage.ifBlank { null },
                            name = topArtistName,
                            size = 112.dp,
                        )
                    } else {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(112.dp).clip(CircleShape).background(tone(0xFF282828)),
                        ) {
                            Icon(Icons.Outlined.PersonOutline, contentDescription = null, tint = StatsSubtle, modifier = Modifier.size(44.dp))
                        }
                    }
                }
            }
        }

        // Right column: tall Top song card with square album cover at bottom.
        Column(
            modifier = Modifier
                .weight(1f)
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
            Spacer(Modifier.height(16.dp))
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
                    if (years.size >= 2) {
                        val bars = years.map { ChartBar(it.year.toString(), it.minutes) }
                        Triple("yearly", (years.lastOrNull()?.minutes ?: 0L).toString(), bars)
                    } else {
                        val months = ListenHistory.monthly(12)
                        val fmt = java.text.SimpleDateFormat("MMM", locale)
                        val bars = months.map { ChartBar(fmt.format(java.util.Date(it.startMs)), it.minutes) }
                        Triple("monthly", (months.lastOrNull()?.minutes ?: 0L).toString(), bars)
                    }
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
                Column(
                    Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (bar.minutes > 0) {
                        Text(
                            "${bar.minutes}",
                            color = StatsSubtle,
                            fontSize = if (bars.size > 8) 9.sp else 10.sp,
                            maxLines = 1,
                        )
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height((96f * bar.minutes / max).coerceAtLeast(2f).dp)
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(if (i == bars.lastIndex) AppAccent else tone(0xFF535353)),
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
fun StatsDetailScreen(navController: NavController, mode: String) {
    val context = LocalContext.current
    val snapshot = StatsDrilldown.snapshot
    val isArtists = mode != "songs"
    val titleRes = if (isArtists) R.string.stats_top_artists_screen else R.string.stats_top_songs_screen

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
                onClick = {
                    val shareText = StatsDrilldown.shareSummary.ifBlank { snapshot.dateLabel }
                    val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText)
                    context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                },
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
                    val headline = buildAnnotatedString {
                        append(stringResource(R.string.stats_you_listened_to))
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
                            .clickable(enabled = !artist.uri.isNullOrBlank()) {
                                artist.uri?.let { navController.navigate(artistRoute(artist.name, it.substringAfterLast(':'))) }
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.width(28.dp),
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
                            size = 60.dp,
                        )
                        Column(Modifier.weight(1f).padding(start = 14.dp, end = 8.dp)) {
                            Text(
                                text = artist.name,
                                color = AppText,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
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
                        IconButton(
                            onClick = {
                                artist.uri?.let { navController.navigate(artistRoute(artist.name, it.substringAfterLast(':'))) }
                            },
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = null, tint = StatsSubtle, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            } else {
                items(snapshot.songs, key = { "${it.rank}_${it.title}_${it.subtitle}" }) { song ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !song.uri.isNullOrBlank()) {
                                song.uri?.let { SongPlayer.playSong(it) }
                            }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                    ) {
                        Text(
                            text = song.rank.toString(),
                            color = AppText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(28.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        if (song.imageUrl.isNotBlank()) {
                            GlideImage(
                                model = song.imageUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(6.dp)),
                            )
                        } else {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(6.dp)).background(tone(0xFF282828)),
                            ) {
                                Icon(Icons.Default.MusicNote, contentDescription = null, tint = StatsSubtle)
                            }
                        }
                        Column(Modifier.weight(1f).padding(start = 14.dp, end = 8.dp)) {
                            Text(
                                text = song.title,
                                color = AppText,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (song.subtitle.isNotBlank()) {
                                Text(
                                    text = song.subtitle,
                                    color = StatsSubtle,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            song.playCount?.takeIf { it > 0 }?.let { count ->
                                Text(
                                    text = stringResource(R.string.recap_plays, count),
                                    color = StatsSubtle,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(top = 1.dp),
                                )
                            }
                        }
                        IconButton(onClick = { song.uri?.let { SongPlayer.playSong(it) } }) {
                            Icon(Icons.Default.MoreVert, contentDescription = null, tint = StatsSubtle, modifier = Modifier.size(20.dp))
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
 * "Your #3 artist of the past 4 weeks" under an artist's name, when the account's Spotify top
 * artists hold them.
 */
@Composable
fun ArtistTopBadge(artistId: String, modifier: Modifier = Modifier) {
    if (artistId.isBlank()) return
    val uri = if (artistId.startsWith("spotify:")) artistId else "spotify:artist:$artistId"
    val rank by produceState<Pair<TimeRange, Int>?>(null, uri) {
        value = runCatching {
            TopStats.rankOf(uri, TimeRange.entries.associateWith { r -> TopStats.get(r).artists.map { it.uri } })
        }.getOrNull()
    }
    val (range, n) = rank ?: return
    val text = when (range) {
        TimeRange.SHORT_TERM -> R.string.artist_top_short
        TimeRange.MEDIUM_TERM -> R.string.artist_top_medium
        TimeRange.LONG_TERM -> R.string.artist_top_long
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.padding(16.dp, 10.dp, 16.dp, 0.dp)
            .clip(RoundedCornerShape(50)).background(AppText.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = AppAccent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(text, n), color = AppText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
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
                    Box(Modifier.size(8.dp).clip(CircleShape).background(AppAccent))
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
