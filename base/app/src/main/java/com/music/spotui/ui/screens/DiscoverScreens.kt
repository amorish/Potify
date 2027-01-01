package com.music.spotui.ui.screens

import com.music.spotui.ui.components.wideClickable
import com.music.spotui.ui.theme.tone
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.AppMuted

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
private fun ScreenHeader(title: String, navController: NavController) {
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
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp))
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

/** "Your Episodes": saved podcast episodes, newest first, playable in place. */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun EpisodesScreen(navController: NavController) {
    val episodes by produceState<List<com.music.spotui.data.entity.SongsModel>?>(null) { value = Graph.api.getSavedEpisodes() }
    var filter by remember { mutableStateOf(com.music.spotui.data.preferences.PodcastPrefs.libraryFilter()) }
    Column(Modifier.fillMaxSize().background(Background).statusBarsPadding()) {
        ScreenHeader(stringResource(R.string.your_episodes_title), navController)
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
                val shown = filter.apply(list) { it.played }
                if (shown.isEmpty()) item(key = "all-played") {
                    Text(stringResource(R.string.show_filter_all_played), color = Subtle, fontSize = 14.sp, modifier = Modifier.padding(20.dp))
                }
                items(shown, key = { it.url }) { e ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable {
                            SongPlayer.registerContext(list.map { it.url }, "spotify:collection:your-episodes")
                            SongPlayer.playSong(e.url)
                        }.padding(16.dp, 8.dp),
                    ) {
                        GlideImage(model = e.coverUri, contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(6.dp)))
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(e.title, color = AppText, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(e.singer + " • " + formatMinutes(e.durationMs / 60_000L), color = Subtle, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            if (!e.played) {
                                Spacer(Modifier.height(4.dp))
                                com.music.spotui.ui.components.EpisodeProgressBar(e.playedPositionMs, e.durationMs, AppAccent, AppText.copy(alpha = 0.15f))
                            }
                        }
                        if (e.played) Icon(Icons.Default.Check, contentDescription = stringResource(R.string.episode_marked_played), tint = AppAccent, modifier = Modifier.padding(start = 8.dp).size(18.dp))
                    }
                }
            }
        }
    }
}

/** "New episodes": the episodes not played yet of the followed shows, newest first; a tap opens the episode. */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun NewEpisodesScreen(navController: NavController) {
    val episodes by produceState<List<com.music.spotui.data.entity.SongsModel>?>(null) { value = Graph.api.getNewEpisodes() }
    Column(Modifier.fillMaxSize().background(Background).statusBarsPadding()) {
        ScreenHeader(stringResource(R.string.new_episodes_title), navController)
        when (val list = episodes) {
            null -> Loading()
            else -> if (list.isEmpty()) Text(stringResource(R.string.new_episodes_empty), color = Subtle, fontSize = 14.sp, modifier = Modifier.padding(20.dp))
            else LazyColumn(contentPadding = PaddingValues(bottom = com.music.spotui.ui.components.bottomBarsSpace())) {
                items(list, key = { it.url }) { e ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable {
                            navController.navigate(com.music.spotui.ui.navigation.episodeRoute(e.url.removePrefix("episode:"), e.title))
                        }.padding(16.dp, 8.dp),
                    ) {
                        GlideImage(model = e.coverUri, contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(6.dp)))
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(e.title, color = AppText, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(e.singer + " • " + e.releaseDate.take(10), color = Subtle, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun formatMinutes(min: Long) = if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min"

/**
 * Listening stats ("On Spotify" & "On this phone"): combines Spotify account top rankings with
 * on-device playback analytics (weekly / monthly / yearly breakdowns + Past weeks + Top artist / song drilldowns).
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun RecapScreen(navController: NavController) {
    val context = LocalContext.current
    val periods = listOf(R.string.recap_month to 30L, R.string.recap_year to 365L, R.string.recap_all to 36_500L)
    var period by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var tab by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var showPhoneInfo by remember { mutableStateOf(false) }
    var showShare by remember { mutableStateOf(false) }
    var showPhoneMenu by remember { mutableStateOf(false) }
    val importPrefs = remember(context) { context.getSharedPreferences("ListenHistoryPrefs", android.content.Context.MODE_PRIVATE) }
    var hasImportedHistory by remember { mutableStateOf(importPrefs.getBoolean("spotify_history_imported", false)) }
    var historyRev by remember { mutableIntStateOf(0) }
    var importing by remember { mutableStateOf(false) }
    var backingUp by remember { mutableStateOf(false) }
    val backupStatus by com.music.spotui.data.local.ListenHistoryBackup.status.collectAsState()
    val importScope = androidx.compose.runtime.rememberCoroutineScope()
    val restorePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null || backingUp) return@rememberLauncherForActivityResult
        backingUp = true
        importScope.launch {
            val added = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.music.spotui.data.local.ListenHistoryBackup.restoreFromUri(context, uri)
            }
            backingUp = false
            val msg = when {
                added < 0 -> context.getString(R.string.stats_restore_backup_failed)
                added == 0 -> context.getString(R.string.stats_restore_backup_none)
                else -> context.getString(R.string.stats_restore_backup_done, added)
            }
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
            if (added > 0) historyRev++
        }
    }
    val backupFolderPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri == null || backingUp) return@rememberLauncherForActivityResult
        backingUp = true
        importScope.launch {
            val restored = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.music.spotui.data.local.ListenHistoryBackup.setSafFolder(context, treeUri)
            }
            backingUp = false
            val msg = if (restored > 0) {
                historyRev++
                context.getString(R.string.stats_restore_backup_done, restored)
            } else {
                context.getString(R.string.stats_backup_folder_saved)
            }
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
        }
    }
    val importPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isEmpty() || importing) return@rememberLauncherForActivityResult
        importing = true
        importScope.launch {
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    var addedTotal = 0
                    var parsedAny = false
                    for (uri in uris) {
                        val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: continue
                        val parsed = ListenHistory.parseSpotifyExportJson(raw)
                        if (parsed.isNotEmpty()) parsedAny = true
                        addedTotal += ListenHistory.importListens(parsed)
                    }
                    parsedAny to addedTotal
                }
            }
            importing = false
            result.onSuccess { (parsedAny, added) ->
                if (parsedAny || added > 0) {
                    importPrefs.edit().putBoolean("spotify_history_imported", true).apply()
                    hasImportedHistory = true
                }
                val msg = if (added > 0) context.getString(R.string.stats_import_history_done, added)
                else context.getString(R.string.stats_import_history_none)
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
                if (added > 0) historyRev++
            }.onFailure {
                android.widget.Toast.makeText(context, context.getString(R.string.stats_import_history_failed), android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    val initialLoaded = remember(period, historyRev) {
        val since = System.currentTimeMillis() - periods[period].second * 86_400_000L
        val combined = ListenHistory.all() + listOfNotNull(com.music.spotui.di.SongPlayer.pendingListen())
        ListenHistory.recapBetweenFor(combined, since, limit = 50) to ListenHistory.pastWeekSummariesFor(combined, 4)
    }
    val loaded by produceState<Pair<ListenHistory.Recap, List<ListenHistory.WeekSummary>>?>(initialLoaded, period, historyRev) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val since = System.currentTimeMillis() - periods[period].second * 86_400_000L
            val combined = ListenHistory.all() + listOfNotNull(com.music.spotui.di.SongPlayer.pendingListen())
            val r = ListenHistory.recapBetweenFor(combined, since, limit = 50)
            val weeks = ListenHistory.pastWeekSummariesFor(combined, 4)
            r to weeks
        }
    }
    val recap = loaded?.first ?: ListenHistory.Recap(0, 0, emptyMap(), emptyList(), emptyList(), emptyList())
    val pastWeeks = loaded?.second.orEmpty()
    val periodLabel = stringResource(periods[period].first)
    val periodPhrase = stringResource(
        when (period) {
            0 -> R.string.stats_this_month_phrase
            1 -> R.string.stats_this_year_phrase
            else -> R.string.stats_all_time_phrase
        },
    )

    fun publishPhoneSnapshot(
        data: ListenHistory.Recap = recap,
        dateText: String = periodLabel,
        phraseText: String = periodPhrase,
    ) {
        val artistItems = data.topArtists.mapIndexed { idx, r ->
            val streak = pastWeeks.count { w ->
                w.topArtist?.name == r.name ||
                    (w.minutes > 0 && ListenHistory.recapBetween(w.startMs, w.endMs + 1, 10).topArtists.any { it.name == r.name })
            }
            StatsArtistItem(
                rank = idx + 1,
                name = r.name,
                imageUrl = r.cover,
                weeksInTop10 = streak.coerceAtLeast(if (r.count > 0) 1 else 0),
                trendUp = idx < 3 && r.count >= 2,
                playCount = r.count,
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
        val albumItems = data.topAlbums.mapIndexed { idx, r ->
            StatsAlbumItem(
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
            albums = albumItems,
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

    if (showShare) {
        val livePayload = remember(recap, pastWeeks, periodLabel, tab) {
            if (tab == 1) {
                com.music.spotui.ui.components.StatsSharePayload(
                    dateLabel = periodLabel,
                    artists = recap.topArtists.take(5).mapIndexed { idx, r ->
                        com.music.spotui.ui.components.StatsShareArtist(idx + 1, r.name, r.cover, r.count)
                    },
                    songs = recap.topTracks.take(5).mapIndexed { idx, r ->
                        com.music.spotui.ui.components.StatsShareSong(idx + 1, r.name, r.cover, r.count, r.subtitle)
                    },
                    albums = recap.topAlbums.take(5).mapIndexed { idx, r ->
                        com.music.spotui.ui.components.StatsShareAlbum(idx + 1, r.name, r.subtitle, r.cover, r.count)
                    },
                    summaryText = buildString {
                        append("Listening stats ($periodLabel): ${recap.minutes} minutes listened")
                        recap.topArtists.firstOrNull()?.let { append("\nTop artist: ${it.name}") }
                        recap.topTracks.firstOrNull()?.let { append("\nTop song: ${it.name}") }
                        recap.topAlbums.firstOrNull()?.let { append("\nTop album: ${it.name}") }
                    },
                )
            } else {
                StatsDrilldown.snapshot.toSharePayload(StatsDrilldown.shareSummary)
            }
        }
        com.music.spotui.ui.components.StatsShareSheet(
            payload = livePayload,
            initialPage = 0,
            onDismiss = { showShare = false },
        )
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                IconButton(onClick = { showShare = true }) {
                    Icon(Icons.Outlined.Share, stringResource(R.string.a11y_share), tint = AppText, modifier = Modifier.size(20.dp))
                }
                if (tab == 1) {
                    Box {
                        IconButton(onClick = { showPhoneMenu = true }) {
                            Icon(Icons.Filled.MoreVert, stringResource(R.string.content_description_context_menu), tint = AppText, modifier = Modifier.size(22.dp))
                        }
                        DropdownMenu(
                            expanded = showPhoneMenu,
                            onDismissRequest = { showPhoneMenu = false },
                            shape = RoundedCornerShape(16.dp),
                            containerColor = tone(0xFF232323),
                            tonalElevation = 0.dp,
                            shadowElevation = 12.dp,
                        ) {
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = androidx.compose.material.icons.Icons.Outlined.FileDownload,
                                        contentDescription = null,
                                        tint = AppText,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                                text = {
                                    Text(
                                        text = stringResource(if (importing) R.string.stats_import_history_progress else R.string.stats_import_history_title),
                                        color = AppText,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                },
                                enabled = !importing,
                                onClick = {
                                    showPhoneMenu = false
                                    importPicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                                },
                            )
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = androidx.compose.material.icons.Icons.Outlined.Backup,
                                        contentDescription = null,
                                        tint = AppText,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                                text = {
                                    Text(
                                        stringResource(R.string.stats_backup_now_title),
                                        color = AppText,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                },
                                enabled = !backingUp,
                                onClick = {
                                    showPhoneMenu = false
                                    backingUp = true
                                    importScope.launch {
                                        val count = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            com.music.spotui.data.local.ListenHistoryBackup.backupNow(context)
                                        }
                                        backingUp = false
                                        val msg = if (count >= 0) context.getString(R.string.stats_backup_done, count)
                                        else context.getString(R.string.stats_backup_failed)
                                        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                },
                            )
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = androidx.compose.material.icons.Icons.Outlined.Restore,
                                        contentDescription = null,
                                        tint = AppText,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                                text = {
                                    Text(
                                        stringResource(R.string.stats_restore_backup_title),
                                        color = AppText,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                },
                                enabled = !backingUp,
                                onClick = {
                                    showPhoneMenu = false
                                    restorePicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                                },
                            )
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = androidx.compose.material.icons.Icons.Outlined.FolderOpen,
                                        contentDescription = null,
                                        tint = AppText,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                                text = {
                                    Text(
                                        stringResource(R.string.stats_backup_folder_title),
                                        color = AppText,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                },
                                enabled = !backingUp,
                                onClick = {
                                    showPhoneMenu = false
                                    backupFolderPicker.launch(com.music.spotui.data.local.ListenHistoryBackup.downloadsPotifyHintUri())
                                },
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        com.music.spotui.data.local.ListenHistoryBackup.setEnabled(context, !backupStatus.enabled)
                                    }
                                    .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                            ) {
                                Icon(
                                    imageVector = androidx.compose.material.icons.Icons.Outlined.Autorenew,
                                    contentDescription = null,
                                    tint = AppText,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    stringResource(R.string.stats_auto_backup_label),
                                    color = AppText,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(12.dp))
                                androidx.compose.material3.Switch(
                                    checked = backupStatus.enabled,
                                    onCheckedChange = { com.music.spotui.data.local.ListenHistoryBackup.setEnabled(context, it) },
                                    colors = androidx.compose.material3.SwitchDefaults.colors(
                                        checkedThumbColor = Color.Black,
                                        checkedTrackColor = AppAccent,
                                        uncheckedThumbColor = Color(0xFFB3B3B3),
                                        uncheckedTrackColor = tone(0xFF3E3E3E),
                                        uncheckedBorderColor = Color.Transparent,
                                    ),
                                    modifier = Modifier.height(28.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        StatsTabs(tab) { tab = it }

        if (tab == 0) {
            SpotifyStatsTab(navController)
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = com.music.spotui.ui.components.bottomBarsSpace())) {
                item {
                    Row(Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        periods.forEachIndexed { i, (label, _) ->
                            StatsChip(stringResource(label), i == period) { period = i }
                        }
                    }
                }
                item {
                    val src = recap.bySource
                    Column(Modifier.padding(16.dp, 20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val totalText = if (recap.minutes >= 60) {
                                val h = recap.minutes / 60
                                val m = recap.minutes % 60
                                if (m > 0) "$h hr $m min" else "$h hr"
                            } else {
                                stringResource(R.string.recap_minutes, recap.minutes)
                            }
                            Text(
                                text = totalText,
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
                        Text(
                            text = stringResource(
                                R.string.recap_sources,
                                src[ListenHistory.Source.SPOTIFY] ?: 0,
                                src[ListenHistory.Source.DOWNLOAD] ?: 0,
                                src[ListenHistory.Source.LOCAL] ?: 0,
                            ),
                            color = Subtle,
                            fontSize = 13.sp,
                        )
                    }
                }

                // Always show the bar chart matching img5 style (weekly / monthly / yearly by selected period).
                item { androidx.compose.runtime.key(historyRev) { PeriodMinutesChart(period = period) } }

                if (recap.listens == 0) {
                    item {
                        Text(stringResource(R.string.recap_empty), color = Subtle, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
                    }
                }

                fun phoneRanked(
                    title: Int,
                    list: List<ListenHistory.Ranked>,
                    drillMode: String? = null,
                    onItemClick: (ListenHistory.Ranked) -> Unit,
                ) {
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
                                            val sid = StatsDrilldown.put(StatsDrilldown.snapshot, StatsDrilldown.shareSummary)
                                            navController.navigate(statsDetailRoute(drillMode, sid))
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                    items(list.take(10).size) { i ->
                        val r = list[i]
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onItemClick(r) }
                                .padding(16.dp, 6.dp),
                        ) {
                            Text("${i + 1}", color = Subtle, fontSize = 16.sp, modifier = Modifier.width(28.dp))
                            GlideImage(
                                model = r.cover,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(if (drillMode == "artists") CircleShape else RoundedCornerShape(4.dp)),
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

                phoneRanked(R.string.recap_top_tracks, recap.topTracks, drillMode = "songs") { r ->
                    val artist = r.subtitle.substringBefore(',').trim()
                    if (artist.isNotBlank()) navController.navigate(com.music.spotui.ui.navigation.artistRoute(artist))
                }
                phoneRanked(R.string.recap_top_artists, recap.topArtists, drillMode = "artists") { r ->
                    if (r.name.isNotBlank()) navController.navigate(com.music.spotui.ui.navigation.artistRoute(r.name))
                }
                phoneRanked(R.string.recap_top_albums, recap.topAlbums) { r ->
                    if (r.name.isNotBlank()) navController.navigate(com.music.spotui.ui.navigation.albumRoute(r.name, r.subtitle))
                }

                item {
                    Text(stringResource(R.string.recap_private_note), color = Color(0xFF7A7A7A), fontSize = 12.sp, modifier = Modifier.padding(16.dp, 24.dp))
                }
            }
        }
    }
}
