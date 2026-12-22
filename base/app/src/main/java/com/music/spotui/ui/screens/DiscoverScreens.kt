package com.music.spotui.ui.screens

import com.music.spotui.ui.components.spotifyUri
import com.music.spotui.ui.components.wideClickable
import com.music.spotui.ui.theme.tone
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.AppMuted

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import app.myspoti.api.best
import app.myspoti.engine.R
import app.myspoti.host.android.MyspotiRuntime
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.music.spotui.data.local.ListenHistory
import com.music.spotui.di.Graph
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.navigation.albumRoute
import com.music.spotui.ui.navigation.episodeRoute
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalContext
import com.music.spotui.ui.navigation.showRoute
import com.music.spotui.ui.navigation.statsDetailRoute
import com.music.spotui.ui.theme.AppAccent
import kotlinx.coroutines.launch

private val Background: Color get() = com.music.spotui.ui.theme.PageFill
private val Subtle: androidx.compose.ui.graphics.Color get() = AppMuted

@Composable
private fun ScreenHeader(
    title: String,
    navController: NavController,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(8.dp, 12.dp, 16.dp, 8.dp),
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = stringResource(R.string.accessibility_navigate_back),
            tint = AppText,
            modifier = Modifier.wideClickable(horizontal = 8.dp, vertical = 10.dp) { navController.popBackStack() }.size(40.dp).padding(8.dp),
        )
        Text(title, fontWeight = FontWeight.Bold, color = AppText, fontSize = 22.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 6.dp))
        trailing?.invoke()
    }
}

@Composable
private fun Loading() = com.music.spotui.ui.components.SkeletonList(count = 7)

@Composable
private fun SectionTitle(text: String) =
    Text(text, color = AppText, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp, 18.dp, 16.dp, 8.dp))

/** [kind] is the Spotify uri type ("album", "show" or "episode"): the what's-new feed also carries followed podcasts. */
internal data class ReleaseTile(val id: String, val name: String, val artists: String, val cover: String, val detail: String, val kind: String = "album")

/** The page a tile opens: a show and an episode have their own pages, an album tile opens the album. */
internal fun ReleaseTile.route(): String = when (kind) {
    "show" -> showRoute(id, name)
    "episode" -> episodeRoute(id, name)
    else -> albumRoute(name, artists, id)
}

/** "New releases": what the followed artists just released, then the latest albums Spotify features. */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun NewReleasesScreen(navController: NavController) {
    val followed by produceState<List<ReleaseTile>?>(null) {
        value = runCatching {
            MyspotiRuntime.api.home.whatsNew(0, 50).items.map { a ->
                ReleaseTile(a.uri.substringAfterLast(':'), a.name, a.artists.joinToString(", ") { it.name },
                    a.images.best(300)?.url.orEmpty(), listOfNotNull(a.type.lowercase().replaceFirstChar { it.uppercase() }, a.releaseDate?.take(10)).joinToString(" • "),
                    a.uri.split(':').getOrElse(1) { "album" })
            }
        }.getOrDefault(emptyList())
    }
    val latest by produceState<List<ReleaseTile>?>(null) {
        value = runCatching {
            Graph.api.newReleases().map { ReleaseTile(it.spotifyId, it.name, it.artists, it.coverUri, it.artists) }
        }.getOrDefault(emptyList())
    }
    Column(Modifier.fillMaxSize().background(Background).statusBarsPadding()) {
        ScreenHeader(stringResource(R.string.browse_new_releases), navController)
        LazyVerticalGrid(
            columns = GridCells.Fixed(com.music.spotui.ui.components.windowSize().columns(2, 200.dp)),
            contentPadding = PaddingValues(12.dp, 0.dp, 12.dp, com.music.spotui.ui.components.bottomBarsSpace()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            fun section(title: Int, list: List<ReleaseTile>?) {
                item(span = { GridItemSpan(2) }) { SectionTitle(stringResource(title)) }
                when {
                    list == null -> item(span = { GridItemSpan(2) }) { Loading() }
                    list.isEmpty() -> item(span = { GridItemSpan(2) }) {
                        Text(stringResource(R.string.nothing_here), color = Subtle, fontSize = 14.sp, modifier = Modifier.padding(16.dp, 4.dp))
                    }
                    else -> items(list, key = { "$title:${it.id}" }) { t ->
                        Column(Modifier.clickable { navController.navigate(t.route()) }) {
                            GlideImage(model = t.cover, contentDescription = null, contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(6.dp)))
                            Text(t.name, color = AppText, fontSize = 13.sp, fontWeight = FontWeight.Bold, lineHeight = 16.sp, minLines = 2, maxLines = 2,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                            Text(t.detail.ifBlank { t.artists }, color = AppMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            section(R.string.new_releases_followed, followed)
            section(R.string.new_releases_latest, latest)
        }
    }
}

/** "Your Episodes": saved podcast episodes, newest first, using the shared Spotify-style card. */
@Composable
fun EpisodesScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val episodes by produceState<List<com.music.spotui.data.entity.SongsModel>?>(null) { value = Graph.api.getSavedEpisodes() }
    var filter by remember { mutableStateOf(com.music.spotui.data.preferences.PodcastPrefs.libraryFilter()) }
    var menuSong by remember { mutableStateOf<com.music.spotui.data.entity.SongsModel?>(null) }
    var addToPlaylistSong by remember { mutableStateOf<com.music.spotui.data.entity.SongsModel?>(null) }
    val np by SongPlayer.nowPlaying

    fun toggleFinished(ep: com.music.spotui.data.entity.SongsModel, played: Boolean) {
        com.music.spotui.data.preferences.PodcastPrefs.setEpisodeFinished(ep.url, played)
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { Graph.api.setEpisodePlayed(ep.spotifyUri, played) }
        }
    }

    menuSong?.let { ep ->
        com.music.spotui.ui.components.EpisodeOptionsSheet(
            song = ep,
            finished = com.music.spotui.data.preferences.PodcastPrefs.isFinished(ep),
            onMarkFinished = { played -> toggleFinished(ep, played) },
            onAddToPlaylist = { addToPlaylistSong = ep },
            onGoToQueue = { navController.navigate(com.music.spotui.ui.navigation.Routes.Queue.route) },
            onGoToPodcast = ep.showId.takeIf { it.isNotBlank() }?.let { sid -> { navController.navigate(showRoute(sid, ep.singer)) } },
            onOpen = { navController.navigate(episodeRoute(ep.url, ep.title)) },
            onDismiss = { menuSong = null },
        )
    }
    addToPlaylistSong?.let { ep ->
        com.music.spotui.ui.components.AddToPlaylistSheet(
            song = ep,
            context = context,
            onDismiss = { addToPlaylistSong = null },
        )
    }

    Column(Modifier.fillMaxSize().background(Background).statusBarsPadding()) {
        val yourEpisodesTitle = stringResource(R.string.your_episodes_title)
        ScreenHeader(yourEpisodesTitle, navController)
        when (val list = episodes) {
            null -> Loading()
            else -> if (list.isEmpty()) Text(stringResource(R.string.your_episodes_empty), color = Subtle, fontSize = 14.sp, modifier = Modifier.padding(20.dp))
            else LazyColumn(contentPadding = PaddingValues(bottom = com.music.spotui.ui.components.bottomBarsSpace())) {
                item(key = "filter") {
                    Text(
                        text = stringResource(com.music.spotui.ui.components.episodeFilterLabel(filter)),
                        color = if (filter == com.music.spotui.data.preferences.EpisodeFilter.ALL) AppText.copy(alpha = 0.8f) else AppAccent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clickable {
                                filter = filter.next()
                                com.music.spotui.data.preferences.PodcastPrefs.setLibraryFilter(filter)
                            }
                            .padding(16.dp, 12.dp),
                    )
                }
                val shown = filter.apply(list) { com.music.spotui.data.preferences.PodcastPrefs.isFinished(it) }
                if (shown.isEmpty()) item(key = "all-played") {
                    Text(stringResource(R.string.show_filter_all_played), color = Subtle, fontSize = 14.sp, modifier = Modifier.padding(20.dp))
                }
                itemsIndexed(shown, key = { _, it -> it.url }) { index, e ->
                    val current = np.uri == e.spotifyUri || Graph.currentSongState.songId.value == e.id
                    val playing = current && (SongPlayer.isPlaying() || Graph.currentSongState.playingState.value)
                    com.music.spotui.ui.components.PodcastEpisodeCard(
                        episode = e,
                        playing = playing,
                        finished = com.music.spotui.data.preferences.PodcastPrefs.isFinished(e),
                        showDivider = index < shown.lastIndex,
                        onCardClick = { navController.navigate(episodeRoute(e.url, e.title)) },
                        onPlayClick = {
                            when {
                                playing -> SongPlayer.pause()
                                current && com.music.spotui.di.EpisodeListQueue.active -> SongPlayer.play()
                                else -> com.music.spotui.di.EpisodeListQueue.start(
                                    episodes = shown,
                                    startIndex = index,
                                    contextName = yourEpisodesTitle,
                                    contextUri = "spotify:collection:your-episodes",
                                )
                            }
                        },
                        onMenuClick = { menuSong = e },
                        onToggleFinished = { mark -> toggleFinished(e, mark) },
                    )
                }
            }
        }
    }
}

/** "New episodes": Continue listening header + Spotify-style episode cards with playlist-style queue playback. */
@Composable
fun NewEpisodesScreen(
    navController: NavController,
    episodesOverride: List<com.music.spotui.data.entity.SongsModel>? = null,
    continueEpisodeOverride: com.music.spotui.data.entity.SongsModel? = null,
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val episodes by produceState<List<com.music.spotui.data.entity.SongsModel>?>(episodesOverride, episodesOverride) {
        if (episodesOverride == null) value = Graph.api.getNewEpisodes()
    }
    val newEpisodesTitle = stringResource(R.string.new_episodes_title)
    val newEpisodesSubtitle = stringResource(R.string.new_episodes_subtitle)
    var showMenu by remember { mutableStateOf(false) }
    var menuSong by remember { mutableStateOf<com.music.spotui.data.entity.SongsModel?>(null) }
    var addToPlaylistSong by remember { mutableStateOf<com.music.spotui.data.entity.SongsModel?>(null) }
    val np by SongPlayer.nowPlaying

    fun toggleFinished(ep: com.music.spotui.data.entity.SongsModel, played: Boolean) {
        com.music.spotui.data.preferences.PodcastPrefs.setEpisodeFinished(ep.url, played)
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { Graph.api.setEpisodePlayed(ep.spotifyUri, played) }
        }
    }

    if (showMenu) {
        LibraryItemSheet(
            entry = com.music.spotui.data.entity.LibraryEntry(
                spotifyId = com.music.spotui.data.api.Api.HomeCache.NEW_EPISODES_ID,
                name = newEpisodesTitle,
                subtitle = newEpisodesSubtitle,
                coverUri = "",
                isPlaylist = true,
                pinned = com.music.spotui.data.preferences.NewEpisodesPinPref.pinned,
            ),
            onDismiss = { showMenu = false },
            onChanged = {},
        )
    }
    menuSong?.let { ep ->
        com.music.spotui.ui.components.EpisodeOptionsSheet(
            song = ep,
            finished = com.music.spotui.data.preferences.PodcastPrefs.isFinished(ep),
            onMarkFinished = { played -> toggleFinished(ep, played) },
            onAddToPlaylist = { addToPlaylistSong = ep },
            onGoToQueue = { navController.navigate(com.music.spotui.ui.navigation.Routes.Queue.route) },
            onGoToPodcast = ep.showId.takeIf { it.isNotBlank() }?.let { sid -> { navController.navigate(showRoute(sid, ep.singer)) } },
            onOpen = { navController.navigate(episodeRoute(ep.url, ep.title)) },
            onDismiss = { menuSong = null },
        )
    }
    addToPlaylistSong?.let { ep ->
        com.music.spotui.ui.components.AddToPlaylistSheet(
            song = ep,
            context = context,
            onDismiss = { addToPlaylistSong = null },
        )
    }

    val lastPlayed = com.music.spotui.data.preferences.PodcastPrefs.lastPlayedEpisode()
    val continueEpisode by remember(continueEpisodeOverride, lastPlayed, episodes) {
        androidx.compose.runtime.derivedStateOf {
            val raw = when {
                continueEpisodeOverride != null -> continueEpisodeOverride
                lastPlayed != null -> {
                    val match = episodes?.firstOrNull {
                        com.music.spotui.data.preferences.PodcastPrefs.normalizedEpisodeUrl(it.url) ==
                            com.music.spotui.data.preferences.PodcastPrefs.normalizedEpisodeUrl(lastPlayed.url)
                    }
                    if (match != null) {
                        match.copy(
                            playedPositionMs = maxOf(match.playedPositionMs, lastPlayed.playedPositionMs),
                            durationMs = match.durationMs.takeIf { it > 0 } ?: lastPlayed.durationMs,
                        )
                    } else lastPlayed
                }
                else -> episodes?.firstOrNull {
                    !com.music.spotui.data.preferences.PodcastPrefs.isFinished(it) &&
                        com.music.spotui.data.preferences.PodcastPrefs.effectivePositionMs(it) > 0L
                }
            }
            raw?.takeUnless { com.music.spotui.data.preferences.PodcastPrefs.isFinished(it) }
        }
    }

    Column(Modifier.fillMaxSize().background(Background).statusBarsPadding()) {
        ScreenHeader(
            title = newEpisodesTitle,
            navController = navController,
            trailing = {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.content_description_context_menu),
                    tint = AppText,
                    modifier = Modifier
                        .size(com.music.spotui.ui.components.MinTouch)
                        .clip(CircleShape)
                        .clickable { showMenu = true }
                        .padding(12.dp),
                )
            },
        )
        when (val list = episodes) {
            null -> Loading()
            else -> if (list.isEmpty() && continueEpisode == null) {
                Text(stringResource(R.string.new_episodes_empty), color = Subtle, fontSize = 14.sp, modifier = Modifier.padding(20.dp))
            } else {
                val unplayedList = remember(list) {
                    list.filterNot { com.music.spotui.data.preferences.PodcastPrefs.isFinished(it) }
                }
                LazyColumn(contentPadding = PaddingValues(bottom = com.music.spotui.ui.components.bottomBarsSpace())) {
                    continueEpisode?.let { cont ->
                        item(key = "continue-listening") {
                            val contCurrent = np.uri == cont.spotifyUri ||
                                Graph.currentSongState.songId.value == cont.id
                            val contPlaying = contCurrent && (SongPlayer.isPlaying() || Graph.currentSongState.playingState.value)
                            com.music.spotui.ui.components.ContinueListeningCard(
                                episode = cont,
                                playing = contPlaying,
                                onOpenOrPlay = {
                                    val idx = list.indexOfFirst {
                                        com.music.spotui.data.preferences.PodcastPrefs.normalizedEpisodeUrl(it.url) ==
                                            com.music.spotui.data.preferences.PodcastPrefs.normalizedEpisodeUrl(cont.url)
                                    }
                                    if (idx >= 0) {
                                        val mergedList = list.mapIndexed { i, item -> if (i == idx) cont else item }
                                        com.music.spotui.di.EpisodeListQueue.start(
                                            mergedList,
                                            idx,
                                            contextName = newEpisodesTitle,
                                            excludePlayed = { com.music.spotui.data.preferences.PodcastPrefs.isFinished(it) },
                                        )
                                    } else {
                                        val pos = com.music.spotui.data.preferences.PodcastPrefs.effectivePositionMs(cont).takeIf { it > 0L }
                                        SongPlayer.playSong(cont.url, context, positionMs = pos)
                                        Graph.currentSongState.updateSongState(cont.coverUri, cont.title, cont.singer, true, cont.id, 0, cont.album)
                                    }
                                },
                                onMarkFinished = { toggleFinished(cont, true) },
                            )
                        }
                    }
                    itemsIndexed(unplayedList, key = { _, item -> item.url }) { index, e ->
                        val current = np.uri == e.spotifyUri ||
                            Graph.currentSongState.songId.value == e.id
                        val playing = current && (SongPlayer.isPlaying() || Graph.currentSongState.playingState.value)
                        val finished = com.music.spotui.data.preferences.PodcastPrefs.isFinished(e)
                        com.music.spotui.ui.components.PodcastEpisodeCard(
                            episode = e,
                            playing = playing,
                            finished = finished,
                            showDivider = index < unplayedList.lastIndex,
                            onCardClick = {
                                com.music.spotui.di.EpisodeListQueue.start(
                                    unplayedList,
                                    index,
                                    contextName = newEpisodesTitle,
                                    excludePlayed = { com.music.spotui.data.preferences.PodcastPrefs.isFinished(it) },
                                )
                            },
                            onPlayClick = {
                                when {
                                    playing -> SongPlayer.pause()
                                    current && com.music.spotui.di.EpisodeListQueue.active -> SongPlayer.play()
                                    else -> com.music.spotui.di.EpisodeListQueue.start(
                                        unplayedList,
                                        index,
                                        contextName = newEpisodesTitle,
                                        excludePlayed = { com.music.spotui.data.preferences.PodcastPrefs.isFinished(it) },
                                    )
                                }
                            },
                            onMenuClick = { menuSong = e },
                            onToggleFinished = { mark -> toggleFinished(e, mark) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Listening stats ("On Spotify" & "On this phone"): combines Spotify account top rankings with
 * on-device playback analytics (weekly / monthly / yearly breakdowns + Past weeks + Top artist / song drilldowns).
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun RecapScreen(navController: NavController) {
    val context = LocalContext.current
    val periods = listOf(
        R.string.aa_stats_range_week to 7L,
        R.string.recap_month to 30L,
        R.string.recap_year to 365L,
        R.string.recap_all to 36_500L,
    )
    val sourceFilters = listOf<Pair<Int, ListenHistory.Source?>>(
        R.string.aa_stats_source_all to null,
        R.string.aa_filter_spotify to ListenHistory.Source.SPOTIFY,
        R.string.aa_filter_youtube to ListenHistory.Source.YOUTUBE,
        R.string.aa_filter_radio to ListenHistory.Source.RADIO,
        R.string.aa_stats_source_local to ListenHistory.Source.LOCAL,
    )
    var period by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(1) }
    var sourceFilterIdx by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var tab by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var showPhoneInfo by remember { mutableStateOf(false) }

    val selectedSource = sourceFilters.getOrNull(sourceFilterIdx)?.second
    val loaded by produceState<Triple<ListenHistory.Recap, List<ListenHistory.WeekSummary>, Map<String, Int>>?>(null, period, sourceFilterIdx) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val since = if (period == periods.lastIndex) 0L else now - periods[period].second * 86_400_000L
            val fetchSince = if (period == periods.lastIndex) 0L else minOf(since, now - 35L * 86_400_000L)
            val allRows = when (selectedSource) {
                null -> ListenHistory.allUnified(sinceMs = fetchSince)
                ListenHistory.Source.LOCAL -> ListenHistory.allUnified(sinceMs = fetchSince).filter {
                    it.source == ListenHistory.Source.LOCAL || it.source == ListenHistory.Source.DOWNLOAD
                }
                else -> ListenHistory.allUnified(sinceMs = fetchSince, source = selectedSource)
            }
            val r = ListenHistory.recapBetweenFor(allRows, since, limit = 50)
            val weeks = ListenHistory.pastWeekSummariesFor(allRows, 4, now)
            val streaks = HashMap<String, Int>()
            for (w in weeks) {
                if (w.minutes <= 0L) continue
                val wkTop = ListenHistory.recapBetweenFor(allRows, w.startMs, w.endMs + 1, 10).topArtists
                for (artist in wkTop) {
                    streaks[artist.name] = (streaks[artist.name] ?: 0) + 1
                }
            }
            Triple(r, weeks, streaks)
        }
    }
    val recap = loaded?.first ?: ListenHistory.Recap(0, 0, emptyMap(), emptyList(), emptyList(), emptyList())
    val artistStreaks = loaded?.third.orEmpty()
    val periodLabel = stringResource(periods[period].first)
    val periodPhrase = stringResource(
        when (period) {
            0 -> R.string.stats_this_week_phrase
            1 -> R.string.stats_this_month_phrase
            2 -> R.string.stats_this_year_phrase
            else -> R.string.stats_all_time_phrase
        },
    )

    fun publishPhoneSnapshot(
        data: ListenHistory.Recap = recap,
        dateText: String = periodLabel,
        phraseText: String = periodPhrase,
    ) {
        val artistItems = data.topArtists.mapIndexed { idx, r ->
            val streak = artistStreaks[r.name] ?: 0
            StatsArtistItem(
                rank = idx + 1,
                name = r.name,
                imageUrl = r.cover,
                weeksInTop10 = streak.coerceAtLeast(if (r.count > 0) 1 else 0),
                trendUp = idx < 3 && r.count >= 2,
            )
        }
        val songItems = data.topTracks.mapIndexed { idx, r ->
            StatsSongItem(
                rank = idx + 1,
                title = r.name,
                subtitle = r.subtitle,
                imageUrl = r.cover,
                playCount = r.count,
            )
        }
        StatsDrilldown.snapshot = StatsDetailSnapshot(
            dateLabel = dateText,
            phrase = phraseText,
            artistTotal = data.uniqueArtists,
            songTotal = data.uniqueTracks,
            artists = artistItems,
            songs = songItems,
        )
        StatsDrilldown.shareSummary = buildString {
            append("Listening stats ($dateText): ${data.minutes} minutes listened")
            artistItems.firstOrNull()?.let { append("\nTop artist: ${it.name}") }
            songItems.firstOrNull()?.let { append("\nTop song: ${it.title}") }
        }
    }

    LaunchedEffect(tab, loaded, periodLabel, periodPhrase) {
        if (tab == 1 && loaded != null) publishPhoneSnapshot()
    }

    if (showPhoneInfo) {
        AlertDialog(
            onDismissRequest = { showPhoneInfo = false },
            containerColor = tone(0xFF282828),
            title = { Text(stringResource(R.string.stats_listening_stats), color = AppText, fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.recap_private_note), color = Subtle, fontSize = 13.5.sp) },
            confirmButton = {
                TextButton(onClick = { showPhoneInfo = false }) { Text("OK", color = AppAccent, fontWeight = FontWeight.Bold) }
            },
        )
    }

    Column(Modifier.fillMaxSize().background(Background).statusBarsPadding()) {
        // Centered "Listening stats" header with Back arrow and Share button (matching img4).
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
                text = stringResource(R.string.recap_title),
                color = AppText,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center),
            )
            Row(modifier = Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        navController.navigate(com.music.spotui.ui.navigation.settingsRoute(category = 8))
                    },
                ) {
                    Icon(
                        Icons.Outlined.Tune,
                        stringResource(R.string.aa_stats_settings_title),
                        tint = AppText,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = {
                        val text = StatsDrilldown.shareSummary.ifBlank { context.getString(R.string.recap_title) }
                        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    },
                ) {
                    Icon(Icons.Outlined.Share, stringResource(R.string.a11y_share), tint = AppText, modifier = Modifier.size(20.dp))
                }
            }
        }

        StatsTabs(tab) { tab = it }

        if (tab == 0) {
            SpotifyStatsTab(navController)
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = com.music.spotui.ui.components.bottomBarsSpace())) {
                item {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(16.dp, 12.dp, 16.dp, 0.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        periods.forEachIndexed { i, (label, _) ->
                            StatsChip(stringResource(label), i == period) { period = i }
                        }
                    }
                }
                item {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(16.dp, 8.dp, 16.dp, 0.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        sourceFilters.forEachIndexed { i, (label, _) ->
                            StatsChip(stringResource(label), i == sourceFilterIdx) { sourceFilterIdx = i }
                        }
                    }
                }
                item {
                    val src = recap.bySource
                    Column(Modifier.padding(16.dp, 20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.recap_minutes, recap.minutes),
                                color = AppText,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                Icons.Outlined.HelpOutline,
                                contentDescription = null,
                                tint = Subtle,
                                modifier = Modifier.size(18.dp).clickable { showPhoneInfo = true },
                            )
                        }
                        Text(stringResource(R.string.recap_listens, recap.listens), color = Subtle, fontSize = 14.sp)
                        Spacer(Modifier.height(10.dp))
                        val ytMin = src[ListenHistory.Source.YOUTUBE] ?: 0L
                        val radioMin = src[ListenHistory.Source.RADIO] ?: 0L
                        val baseSources = stringResource(
                            R.string.recap_sources,
                            src[ListenHistory.Source.SPOTIFY] ?: 0L,
                            src[ListenHistory.Source.DOWNLOAD] ?: 0L,
                            src[ListenHistory.Source.LOCAL] ?: 0L,
                        )
                        Text(
                            text = buildString {
                                append(baseSources)
                                if (ytMin > 0L) append(" • YouTube ${ytMin}m")
                                if (radioMin > 0L) append(" • Radio ${radioMin}m")
                            },
                            color = Subtle,
                            fontSize = 13.sp,
                        )
                    }
                }

                // Always show the bar chart matching img5 style (weekly / monthly / yearly by selected period).
                item { PeriodMinutesChart(period = (period - 1).coerceAtLeast(0)) }

                if (recap.listens == 0) {
                    item {
                        Text(stringResource(R.string.recap_empty), color = Subtle, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
                    }
                }

                fun phoneRanked(title: Int, list: List<ListenHistory.Ranked>, drillMode: String? = null) {
                    if (list.isEmpty()) return
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(16.dp, 18.dp, 16.dp, 8.dp),
                        ) {
                            Text(stringResource(title), color = AppText, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            if (drillMode != null) {
                                Text(
                                    text = stringResource(R.string.stats_see_all),
                                    color = Subtle,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable {
                                            publishPhoneSnapshot()
                                            navController.navigate(statsDetailRoute(drillMode))
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                    items(list.take(10).size) { i ->
                        val r = list[i]
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(16.dp, 6.dp)) {
                            Text("${i + 1}", color = Subtle, fontSize = 16.sp, modifier = Modifier.width(28.dp))
                            GlideImage(
                                model = r.cover,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)),
                            )
                            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                Text(r.name, color = AppText, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOf(r.subtitle, stringResource(R.string.recap_plays, r.count)).filter { it.isNotBlank() }.joinToString(" • "),
                                    color = Subtle,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                phoneRanked(R.string.recap_top_tracks, recap.topTracks, drillMode = "songs")
                phoneRanked(R.string.recap_top_artists, recap.topArtists, drillMode = "artists")
                phoneRanked(R.string.recap_top_albums, recap.topAlbums)
                phoneRanked(R.string.recap_top_podcasts, recap.topPodcasts)
                phoneRanked(R.string.recap_top_radio_stations, recap.topRadioStations)

                item {
                    Text(stringResource(R.string.recap_private_note), color = Color(0xFF7A7A7A), fontSize = 12.sp, modifier = Modifier.padding(16.dp, 24.dp))
                }
            }
        }
    }
}
