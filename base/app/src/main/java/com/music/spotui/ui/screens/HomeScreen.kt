package com.music.spotui.ui.screens

import com.music.spotui.ui.theme.tone
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppAccent

import com.music.spotui.ui.components.SkeletonKind
import com.music.spotui.ui.components.pressable

import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import com.music.spotui.di.SongPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.platform.LocalContext
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Extension
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.integration.compose.placeholder
import app.myspoti.engine.R
import com.music.spotui.data.api.Response
import com.music.spotui.data.entity.HomeFeedModel
import com.music.spotui.data.entity.withoutUpcomingReleases
import com.music.spotui.data.entity.HomeItem
import com.music.spotui.data.entity.homeShortcuts
import com.music.spotui.data.entity.withoutDj
import com.music.spotui.data.entity.withoutPodcastShows
import com.music.spotui.data.entity.HomeSection
import com.music.spotui.ui.components.Loader
import com.music.spotui.ui.components.onHomeItemClick
import com.music.spotui.ui.components.prefetchHomeItem
import com.music.spotui.ui.components.prefetchHomeShortcuts
import com.music.spotui.ui.navigation.Routes
import com.music.spotui.ui.theme.AppBackground
import com.music.spotui.ui.theme.GridBackground
import com.music.spotui.ui.viewmodel.HomeViewModel


@Composable
fun HomeScreen(navController: NavController){

    val homeViewModel : HomeViewModel = viewModel()
    // An old feed is read again when Home shows again (see HomeViewModel.refreshIfStale).
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { homeViewModel.refreshIfStale() }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { com.music.spotui.ui.components.HomePlaylistPreview.stop() }
    }
    val home by homeViewModel.home.collectAsState()

    Surface(
        color = com.music.spotui.ui.theme.PageFill,
        modifier = Modifier
            .fillMaxSize()
            .background(com.music.spotui.ui.theme.PageFill)
    ) {
        val feed = (home as? Response.Success)?.data
        val hasFeed = feed != null && feed.sections.isNotEmpty()
        val offline = com.music.spotui.data.offline.OfflineStore.isOfflineNow
        // The feed fades in over the placeholder instead of replacing it in one frame.
        com.music.spotui.ui.components.LoadedFade(!hasFeed && !offline) { waiting ->
        when {
            // Preferred: the real personalized Spotify home feed (online, or cached offline).
            !waiting && feed != null && hasFeed -> {
                HomeFeedContent(navController, feed, homeViewModel.facet.value, offline = offline) { homeViewModel.selectFacet(it) }
            }

            // Offline with no cached home feed: keep header + show offline message & local downloads.
            offline && (home !is Response.Loading || feed != null) -> LazyColumn(
                contentPadding = PaddingValues(bottom = com.music.spotui.ui.components.bottomBarsSpace()),
                modifier = Modifier.fillMaxSize().background(com.music.spotui.ui.theme.PageFill),
            ) {
                stickyHeader {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color(AppBackground.toArgb()),
                                    0.55f to Color(AppBackground.toArgb()).copy(alpha = 0.85f),
                                    1f to Color.Transparent,
                                )
                            )
                            .statusBarsPadding()
                            .padding(bottom = 10.dp)
                    ) {
                        HomeHeaderRow(navController, homeViewModel.facet.value, onFacet = { homeViewModel.selectFacet(it) })
                    }
                }
                item(key = "offline_empty_state") {
                    HomeOfflineSection(navController)
                }
            }

            // No feed to show (loading, empty chip, error): keep the chips on screen
            // so the user can always switch back to "All".
            else -> androidx.compose.foundation.layout.Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                HomeHeaderRow(navController, homeViewModel.facet.value) { homeViewModel.selectFacet(it) }
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    when {
                        // Fading out as the feed fades in: still the placeholder.
                        home is Response.Loading || hasFeed -> Loader(SkeletonKind.Home)
                        else -> androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = if (home is Response.Error) stringResource(R.string.home_error) else stringResource(R.string.home_empty),
                                color = AppText,
                                textAlign = TextAlign.Center,
                            )
                            if (home is Response.Error) androidx.compose.material3.TextButton(onClick = { homeViewModel.retry() }) {
                                Text(stringResource(R.string.home_retry), color = AppAccent)
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun HomeFeedContent(
    navController: NavController,
    feed: HomeFeedModel,
    facet: String = "",
    offline: Boolean = false,
    onFacet: (String) -> Unit = {},
) {
    // Mirror open.spotify.com exactly: sections render in the order the feed
    // returns them. The 2-column "shortcuts" grid is only used for the UNTITLED
    // section the web home starts with — if the feed leads with a titled section
    // ("Jump back in", "Made For …"), it renders as a titled carousel first,
    // not force-squeezed into the grid.
    // With podcasts off, their shows and episodes leave the feed (and a section left empty goes).
    // Kept between recompositions: a new list for every one of them would restart the rows below.
    val hideDj = com.music.spotui.data.preferences.HideDjPref.hidden
    val audiobooksShown = !com.music.spotui.data.preferences.HideAudiobooksPref.on
    val podcastsShown = com.music.spotui.data.api.Features.PODCASTS
    androidx.compose.runtime.LaunchedEffect(podcastsShown, audiobooksShown, facet) {
        val parent = com.music.spotui.data.entity.HomeSubChips.parentOf(facet) ?: facet
        if ((!podcastsShown && parent == "podcasts-chip") || (!audiobooksShown && parent == "audiobooks-chip")) {
            onFacet("")
        }
    }
    val sections = remember(feed, hideDj, podcastsShown, audiobooksShown) {
        val all = feed.sections.withoutPodcastShows().withoutUpcomingReleases()
        if (hideDj && feed.provider == "spotify") all.withoutDj() else all
    }
        val untitled = remember(sections) {
            sections.takeWhile { it.title.isBlank() && it.headerTitle.isBlank() && it.headerImageUrl.isBlank() }
        }
        val gridItems = remember(untitled) { untitled.flatMap { it.items }.takeIf { it.isNotEmpty() } }
        val carousels = remember(sections, untitled) { sections.drop(untitled.size) }
        val carouselKeys = remember(carousels) {
            uniqueKeys(carousels.map { it.sectionUri.ifBlank { it.title + "|" + it.headerTitle + "|" + it.subtitle } })
        }
        // Liked Songs leads the shortcuts when Spotify's grid does not carry it.
        val likedName = stringResource(R.string.collection_liked_songs_title)
        val shortcuts = remember(gridItems, sections, facet, likedName) { homeShortcuts(gridItems, sections.isEmpty(), facet, likedName) }
    // The shortcuts at the top load in the background, ready before a tap.
    androidx.compose.runtime.LaunchedEffect(shortcuts) { prefetchHomeShortcuts(shortcuts) }

    // Re-tapping the Home tab while on Home scrolls this list back to its top (official
    // behaviour): an animation over the existing items, so nothing is fetched again.
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(Unit) {
        com.music.spotui.ui.navigation.TabReselect.home.collect {
            if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) {
                listState.animateScrollToItem(0)
            }
        }
    }

    val density = LocalDensity.current
    var feedBounds by remember { mutableStateOf(Rect.Zero) }
    var headerBottomPx by remember { mutableStateOf(0f) }
    val hasMiniTrack = com.music.spotui.di.Graph.currentSongState.title.value.isNotBlank()
    val isRail = com.music.spotui.ui.components.windowSize().navigationRail
    val navBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
    val bottomOverlayPx = navBottomPx + with(density) {
        ((if (isRail) 0.dp else 62.dp) + (if (hasMiniTrack) 64.dp else 0.dp) + (if (offline) 24.dp else 0.dp)).toPx()
    }
    val viewportBounds = remember(feedBounds, headerBottomPx, bottomOverlayPx) {
        if (feedBounds == Rect.Zero) {
            HomeViewportBounds()
        } else {
            HomeViewportBounds(
                left = feedBounds.left,
                top = maxOf(feedBounds.top, headerBottomPx),
                right = feedBounds.right,
                bottom = (feedBounds.bottom - bottomOverlayPx).coerceAtLeast(feedBounds.top),
            )
        }
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = com.music.spotui.ui.components.bottomBarsSpace()),
        modifier = Modifier
            .fillMaxSize()
            .background(com.music.spotui.ui.theme.PageFill)
            .onGloballyPositioned { feedBounds = it.boundsInWindow() }
    ) {
        // Sticky filter row: content scrolls underneath it, like the official app.
        stickyHeader {
            // Fade (not a solid band): opaque under the status bar, transparent at the bottom.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { headerBottomPx = it.boundsInWindow().bottom }
                    .background(
                        Brush.verticalGradient(
                            0f to Color(AppBackground.toArgb()),
                            0.55f to Color(AppBackground.toArgb()).copy(alpha = 0.85f),
                            1f to Color.Transparent,
                        )
                    )
                    .statusBarsPadding()
                    .padding(bottom = 10.dp)
            ) {
                HomeHeaderRow(navController, facet, feed.facets, onFacet)
            }
        }
        val showSpotifySource = com.music.spotui.data.preferences.AudioauraFilterPrefs.showSpotify
        val offlineOnlyFilter = com.music.spotui.data.preferences.AudioauraFilterPrefs.offlineOnly
        val showOfflineBlock = offline || offlineOnlyFilter
        if (showOfflineBlock) {
            item(key = "home_offline_section") {
                HomeOfflineSection(navController)
            }
        }
        if (showSpotifySource && !offlineOnlyFilter) {
            shortcuts?.let { tiles ->
                item {
                    HomeShortcutGrid(navController, tiles)
                }
            }
            items(carousels.size, key = { carouselKeys[it] }) { i ->
                HomeFeedSection(navController, carousels[i], carouselKeys[i], facet, viewportBounds)
            }
        } else if (!showOfflineBlock && !showSpotifySource) {
            item(key = "home_source_filtered") {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.aa_filter_empty),
                        color = AppMuted,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(10.dp))
                    androidx.compose.material3.TextButton(
                        onClick = { com.music.spotui.data.preferences.AudioauraFilterPrefs.resetSourceFilters(ctx) },
                    ) {
                        Text(stringResource(R.string.aa_filter_clear), color = AppAccent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        // Sections from extensions (home.sections), after Spotify's own, each under its extension's name.
        if (!offlineOnlyFilter) {
            item { com.music.spotui.extensions.ExtensionBlocks(app.myspoti.extensions.Hook.HOME, app.myspoti.extensions.Surface.HOME, "{}") }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun HomeOfflineSection(navController: NavController) {
    val collections = com.music.spotui.data.offline.OfflineCollections.collections.values.toList()
    val downloadedTracks = com.music.spotui.data.offline.OfflineStore.tracks.values.toList()
    val albumKindLabel = stringResource(R.string.downloads_kind_album)
    val playlistKindLabel = stringResource(R.string.downloads_kind_playlist)
    val downloadsLabel = stringResource(R.string.settings_section_downloads)
    val likedLabel = stringResource(R.string.downloads_kind_liked)
    val downloadedCountLabel = if (downloadedTracks.isNotEmpty()) {
        pluralStringResource(R.plurals.liked_songs_header_metadata_text, downloadedTracks.size, downloadedTracks.size)
    } else ""
    val offlineCards = remember(collections, downloadedTracks, albumKindLabel, playlistKindLabel, downloadsLabel, likedLabel, downloadedCountLabel) {
        val list = mutableListOf<Pair<HomeItem, () -> Unit>>()
        collections.forEach { col ->
            val tracks = col.trackIds.mapNotNull { id ->
                com.music.spotui.data.offline.OfflineStore.tracks[id]
                    ?.takeIf { com.music.spotui.data.offline.OfflineStore.isDownloaded(id) }
            }
            val coverUrl = tracks.firstOrNull()?.let { t ->
                com.music.spotui.data.offline.OfflineStore.coverFile(t)?.let { android.net.Uri.fromFile(it).toString() } ?: t.coverUrl
            }.orEmpty()
            val isLiked = col.uri == com.music.spotui.widget.NowPlayingWidget.LIKED_SONGS_URI || col.type == "liked"
            val itemId = if (isLiked) com.music.spotui.data.api.Api.LIKED_SONGS_ID else col.uri.substringAfterLast(':')
            val item = if (col.type == "album") {
                HomeItem.Album(
                    id = itemId,
                    name = col.name,
                    imageUrl = coverUrl,
                    subtitle = albumKindLabel,
                )
            } else {
                HomeItem.Playlist(
                    id = itemId,
                    name = if (isLiked) col.name.ifBlank { likedLabel } else col.name,
                    imageUrl = coverUrl.ifBlank { if (isLiked) com.music.spotui.data.api.Api.LIKED_COVER else "" },
                    subtitle = if (isLiked) playlistKindLabel else playlistKindLabel,
                )
            }
            list += item to { onHomeItemClick(navController, item) }
        }
        if (downloadedTracks.isNotEmpty()) {
            val first = downloadedTracks.first()
            val coverUrl = com.music.spotui.data.offline.OfflineStore.coverFile(first)?.let { android.net.Uri.fromFile(it).toString() } ?: first.coverUrl
            val downloadsItem = HomeItem.Playlist(
                id = com.music.spotui.data.api.Api.DOWNLOADS_ID,
                name = downloadsLabel,
                imageUrl = coverUrl,
                subtitle = downloadedCountLabel,
            )
            list += downloadsItem to { navController.navigate(Routes.Downloads.route) }
        }
        list
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 14.dp),
        ) {
            Text(
                text = stringResource(R.string.home_offline_title),
                color = AppText,
                fontSize = 22.sp,
                lineHeight = 26.sp,
                letterSpacing = (-0.45).sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.home_offline_subtitle),
                color = AppMuted,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (offlineCards.isNotEmpty()) {
            Text(
                text = stringResource(R.string.home_offline_downloads_title),
                color = AppText,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.35).sp,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp),
            )
            LazyRow(contentPadding = PaddingValues(10.dp, 0.dp)) {
                items(offlineCards.size) { i ->
                    val (item, onClick) = offlineCards[i]
                    HomeFeedCard(item, onClick = onClick)
                }
            }
        }
    }
}

/** Spotify-style top row: profile avatar on the left (opens Settings, like the
 *  official app's profile drawer), then the filter pills — one single row. */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun HomeHeaderRow(navController: NavController, facet: String, facets: List<com.music.spotui.data.entity.HomeFacet> = emptyList(), onFacet: (String) -> Unit) {
    var showProfile by remember { androidx.compose.runtime.mutableStateOf(false) }
    if (showProfile) ProfileSheet(onOpen = { route -> showProfile = false; navController.navigate(route) }) { showProfile = false }
    val sidebar = com.music.spotui.ui.components.LocalSidebarController.current
    val context = androidx.compose.ui.platform.LocalContext.current
    remember { com.music.spotui.data.api.ProfileCache.seed(context); true }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        com.music.spotui.data.api.ProfileCache.ensure(context)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        // The row's 10 dp above and below sit in each child instead, so the avatar's tap area
        // takes them in (and the margin up to the separator) without moving anything.
        modifier = Modifier.fillMaxWidth(),
    ) {
        val avatarUrl = com.music.spotui.data.api.ProfileCache.imageUrl
        val profileName = com.music.spotui.data.api.ProfileCache.name
        Box(
            modifier = Modifier
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    if (sidebar != null) sidebar.open() else showProfile = true
                }
                .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        ) {
            com.music.spotui.ui.components.ProfileAvatar(
                url = avatarUrl,
                name = profileName,
                size = 34.dp,
                fallbackColor = Color(0xFFE8622C),
            )
        }
        // Scrolls sideways if the pills don't fit — single row: [sliders] + optional [×] + Music, Podcasts, Audiobooks, Radio.
        var showSourceSheet by remember { mutableStateOf(false) }
        if (showSourceSheet) com.music.spotui.ui.components.SourceFilterBottomSheet { showSourceSheet = false }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(start = 6.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        ) {
            com.music.spotui.ui.components.SourceFilterButton(onClick = { showSourceSheet = true })
            val radioTabOn = com.music.spotui.data.preferences.AudioauraFilterPrefs.showRadio
            val hasFilter = facet.isNotEmpty() || com.music.spotui.data.preferences.AudioauraFilterPrefs.homeFilter != com.music.spotui.data.preferences.AudioauraFilterPrefs.HomeFilter.NONE
            if (hasFilter) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(tone(0xFF2A2A2A))
                        .clickable {
                            onFacet("")
                            com.music.spotui.data.preferences.AudioauraFilterPrefs.setHomeFilter(
                                context,
                                com.music.spotui.data.preferences.AudioauraFilterPrefs.HomeFilter.NONE,
                            )
                        },
                ) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.aa_filter_clear), tint = AppText, modifier = Modifier.size(16.dp))
                }
            }
            val labels = mapOf(
                "music-chip" to stringResource(R.string.recents_content_filter_music),
                "podcasts-chip" to stringResource(R.string.ad_category_title_podcasts),
                "audiobooks-chip" to stringResource(R.string.audiobooks_title),
            )
            val availableParents = buildList {
                add("music-chip")
                if (com.music.spotui.data.api.Features.PODCASTS) add("podcasts-chip")
                if (!com.music.spotui.data.preferences.HideAudiobooksPref.on) add("audiobooks-chip")
            }
            val activeParent = com.music.spotui.data.entity.HomeSubChips.parentOf(facet) ?: facet
            val radioActive = com.music.spotui.data.preferences.AudioauraFilterPrefs.homeFilter ==
                com.music.spotui.data.preferences.AudioauraFilterPrefs.HomeFilter.RADIO

            val allSelected = !radioActive && facet.isEmpty()
            HomePill("All", selected = allSelected) {
                onFacet("")
                com.music.spotui.data.preferences.AudioauraFilterPrefs.setHomeFilter(
                    context,
                    com.music.spotui.data.preferences.AudioauraFilterPrefs.HomeFilter.NONE,
                )
            }

            availableParents.forEach { chipId ->
                val selected = !radioActive && chipId == activeParent
                HomePill(labels.getValue(chipId), selected = selected) {
                    com.music.spotui.data.preferences.AudioauraFilterPrefs.setHomeFilter(
                        context,
                        com.music.spotui.data.preferences.AudioauraFilterPrefs.HomeFilter.NONE,
                    )
                    onFacet(if (activeParent == chipId) "" else chipId)
                }
            }
            if (radioTabOn) {
                HomePill(stringResource(R.string.aa_filter_radio), selected = false) {
                    onFacet("")
                    com.music.spotui.data.preferences.AudioauraFilterPrefs.setHomeFilter(
                        context,
                        com.music.spotui.data.preferences.AudioauraFilterPrefs.HomeFilter.NONE,
                    )
                    navController.navigate(com.music.spotui.ui.navigation.Routes.LiveRadio.route)
                }
            }
        }
    }
}

@Composable
private fun HomePill(
    label: String,
    selected: Boolean = false,
    containerColor: Color = if (selected) com.music.spotui.ui.theme.AppAccent else tone(0xFF2A2A2A),
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(50),
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(shape)
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(text = label, color = if (selected) com.music.spotui.ui.theme.AppOnAccent else AppText, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun HomeShortcutGrid(navController: NavController, items: List<HomeItem>) {
    // Large windows: more tiles per row (two on phones).
    val cols = com.music.spotui.ui.components.windowSize().columns(2, 280.dp)
    Column(modifier = Modifier.padding(8.dp, 4.dp)) {
        items.chunked(cols).forEach { rowItems ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp, 4.dp),
            ) {
                rowItems.forEach { item ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.pressable(0.96f, onPressHint = { prefetchHomeItem(item) }) { onHomeItemClick(navController, item) }
                            .weight(1f)
                            .height(56.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(GridBackground.toArgb())),
                    ) {
                        GlideImage(
                            modifier = Modifier.size(56.dp),
                            contentScale = ContentScale.Crop,
                            model = item.imageUrl,
                            loading = placeholder(R.drawable.placeholder),
                            failure = placeholder(R.drawable.placeholder),
                            contentDescription = "",
                        )
                        Text(
                            text = item.name,
                            color = AppText,
                            fontSize = 12.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            // Two balanced lines ("Daily / Mix 2") rather than a lone "2" under the rest.
                            style = androidx.compose.material3.LocalTextStyle.current.copy(
                                lineBreak = androidx.compose.ui.text.style.LineBreak.Heading,
                            ),
                            modifier = Modifier.padding(8.dp, 4.dp),
                        )
                    }
                }
                repeat(cols - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
    }
}

/** A key per entry that stays with it while the others around it change: [raw], with a counter on repeats. */
internal fun uniqueKeys(raw: List<String>): List<String> {
    val seen = HashMap<String, Int>()
    return raw.map { k ->
        val n = (seen[k] ?: 0) + 1
        seen[k] = n
        if (n == 1) k else "$k#$n"
    }
}

private val artistHeaderCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, String>>()

private data class HomeViewportBounds(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f,
) {
    val isValid: Boolean get() = right > left && bottom > top
    fun isVisible(cardBounds: Rect): Boolean {
        if (!isValid || cardBounds.isEmpty) return true
        val visibleH = (minOf(cardBounds.bottom, bottom) - maxOf(cardBounds.top, top)).coerceAtLeast(0f)
        val visibleW = (minOf(cardBounds.right, right) - maxOf(cardBounds.left, left)).coerceAtLeast(0f)
        return visibleH > 4f && visibleW > 4f
    }
}

@Composable
private fun StopPreviewOnScrollOutEffect(
    cardKey: String,
    isActivePreview: Boolean,
    lastBounds: Rect,
    viewportBounds: HomeViewportBounds,
) {
    LaunchedEffect(isActivePreview, viewportBounds, lastBounds) {
        if (isActivePreview && !lastBounds.isEmpty && !viewportBounds.isVisible(lastBounds)) {
            com.music.spotui.ui.components.HomePlaylistPreview.stopIfMatch(cardKey)
        }
    }
    DisposableEffect(cardKey) {
        onDispose { com.music.spotui.ui.components.HomePlaylistPreview.stopIfMatch(cardKey) }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun HomeFeedSection(
    navController: NavController,
    section: HomeSection,
    sectionKey: String,
    facet: String,
    viewportBounds: HomeViewportBounds,
) {
    val explicitHeader = section.headerImageUrl.isNotBlank() || section.headerTitle.isNotBlank()
    val rawTitle = section.title.trim()
    val inferredArtistName = remember(section.title, section.headerTitle) {
        when {
            section.headerTitle.isNotBlank() -> section.headerTitle
            rawTitle.startsWith("More like ", ignoreCase = true) -> rawTitle.substring("More like ".length).trim()
            else -> ""
        }
    }
    val lookForArtist = !explicitHeader &&
        section.items.size > 1 &&
        inferredArtistName.isNotBlank() &&
        section.items.none { it is HomeItem.Playlist && it.name.equals(inferredArtistName, ignoreCase = true) }

    val resolvedArtist by androidx.compose.runtime.produceState<Pair<String, String>?>(
        initialValue = if (explicitHeader) (section.headerUri to section.headerImageUrl) else artistHeaderCache[inferredArtistName],
        section.title,
        section.headerTitle,
        section.headerImageUrl,
        lookForArtist,
    ) {
        if (!lookForArtist) return@produceState
        artistHeaderCache[inferredArtistName]?.let { value = it; return@produceState }
        val hit = withContext(Dispatchers.IO) {
            runCatching {
                app.myspoti.host.android.MyspotiRuntime.api.search.artists(inferredArtistName, limit = 3).items
                    .firstOrNull { it.name.equals(inferredArtistName, ignoreCase = true) }
            }.getOrNull()
        }
        if (hit != null) {
            val img = hit.images.minByOrNull { kotlin.math.abs((it.width ?: 300) - 300) }?.url.orEmpty()
            if (img.isNotBlank()) {
                val pair = hit.uri to img
                artistHeaderCache[inferredArtistName] = pair
                value = pair
            }
        }
    }

    val headerUri = section.headerUri.ifBlank { resolvedArtist?.first.orEmpty() }
    val headerImg = section.headerImageUrl.ifBlank { resolvedArtist?.second.orEmpty() }

    if (headerImg.isNotBlank() || section.headerTitle.isNotBlank()) {
        val displayMain = when {
            section.headerTitle.isNotBlank() -> section.headerTitle
            inferredArtistName.isNotBlank() -> inferredArtistName
            else -> rawTitle
        }
        val eyebrow = section.subtitle.ifBlank {
            if (rawTitle.endsWith(displayMain, ignoreCase = true) && rawTitle.length > displayMain.length) {
                rawTitle.dropLast(displayMain.length).trim()
            } else ""
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = headerUri.startsWith("spotify:artist:")) {
                    navController.navigate(com.music.spotui.ui.navigation.artistRoute(displayMain, headerUri.substringAfterLast(':')))
                }
                .padding(16.dp, 20.dp, 16.dp, 8.dp),
        ) {
            if (headerImg.isNotBlank()) {
                GlideImage(
                    model = headerImg,
                    contentScale = ContentScale.Crop,
                    contentDescription = displayMain,
                    loading = placeholder(R.drawable.placeholder),
                    failure = placeholder(R.drawable.placeholder),
                    modifier = Modifier.size(44.dp).clip(CircleShape),
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                if (eyebrow.isNotBlank()) {
                    Text(
                        text = eyebrow,
                        color = AppMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = displayMain,
                    color = AppText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
    } else if (rawTitle.isNotBlank()) {
        Column(modifier = Modifier.padding(16.dp, 20.dp, 16.dp, 4.dp)) {
            if (section.subtitle.isNotBlank()) {
                Text(
                    text = section.subtitle,
                    color = AppMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
            Text(
                text = rawTitle,
                color = AppText,
                fontSize = 21.sp,
                lineHeight = 25.sp,
                letterSpacing = (-0.45).sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }

    val singlePlaylist = section.items.singleOrNull() as? HomeItem.Playlist
    if (singlePlaylist != null) {
        SinglePlaylistSpotlightCard(navController, singlePlaylist, sectionKey, viewportBounds)
        return
    }

    val isShowFacet = facet.startsWith("podcasts") || facet.startsWith("audiobooks")
    val showItems = section.items.filterIsInstance<HomeItem.Show>()
    val allShows = section.items.isNotEmpty() && showItems.size == section.items.size
    if (allShows || (isShowFacet && showItems.isNotEmpty())) {
        if (isShowFacet || showItems.size == 1) {
            showItems.forEachIndexed { idx, showItem ->
                PodcastAudiobookSpotlightCard(
                    navController = navController,
                    item = showItem,
                    sectionKey = sectionKey,
                    itemIndex = idx,
                    viewportBounds = viewportBounds,
                    isAudiobookHint = facet.startsWith("audiobooks"),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        } else {
            val showKeys = remember(section) { uniqueKeys(showItems.map { it.uri.ifBlank { it.name } + "|" + it.imageUrl }) }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(showItems.size, key = { showKeys[it] }) { i ->
                    PodcastAudiobookSpotlightCard(
                        navController = navController,
                        item = showItems[i],
                        sectionKey = sectionKey,
                        itemIndex = i,
                        viewportBounds = viewportBounds,
                        isAudiobookHint = facet.startsWith("audiobooks"),
                        modifier = Modifier.width(328.dp).padding(vertical = 6.dp),
                    )
                }
            }
        }
        val otherItems = section.items.filter { it !is HomeItem.Show }
        if (otherItems.isNotEmpty()) {
            val otherKeys = remember(otherItems) { uniqueKeys(otherItems.map { it.name + "|" + it.imageUrl }) }
            LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp, 0.dp)) {
                items(otherItems.size, key = { otherKeys[it] }) { i ->
                    HomeFeedCard(otherItems[i]) { onHomeItemClick(navController, otherItems[i]) }
                }
            }
        }
        return
    }

    val keys = remember(section) { uniqueKeys(section.items.map { it.name + "|" + it.imageUrl }) }
    LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp, 0.dp)) {
        items(section.items.size, key = { keys[it] }) { i ->
            HomeFeedCard(section.items[i]) { onHomeItemClick(navController, section.items[i]) }
        }
    }
}

@Composable
private fun SpotlightPreviewPill(
    idleLabel: String,
    activeLabel: String,
    isActive: Boolean,
    isPlaying: Boolean,
    isEnded: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val label = if (isActive && activeLabel.isNotBlank()) activeLabel else idleLabel
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .animateContentSize()
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = if (isActive) 0.44f else 0.28f))
            .alpha(if (enabled || isActive || isEnded) 1f else 0.45f)
            .then(
                if (enabled || isActive || isEnded) Modifier.pressable(0.94f, onClick = onClick) else Modifier
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        when {
            isActive -> com.music.spotui.ui.components.EqualizerBars(
                active = isPlaying,
                tint = AppText,
                modifier = Modifier.size(width = 16.dp, height = 14.dp),
            )
            isEnded -> Icon(
                imageVector = Icons.Rounded.Replay,
                contentDescription = stringResource(R.string.home_preview_replay),
                tint = AppText,
                modifier = Modifier.size(18.dp),
            )
            else -> Icon(
                imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                contentDescription = idleLabel,
                tint = AppText,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            color = AppText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SpotlightSaveButton(uri: String) {
    LaunchedEffect(uri) {
        if (uri.isNotBlank()) {
            SongPlayer.requestSaved(uri)
        }
    }
    val saved = SongPlayer.library[uri] == true
    LikeButton(
        liked = saved,
        size = 28.dp,
        touch = 34.dp,
        trackKey = uri,
    ) {
        if (uri.isNotBlank()) SongPlayer.setSaved(uri, !saved)
    }
}

@Composable
private fun SpotlightPlayButton(
    playing: Boolean,
    buffering: Boolean,
    size: androidx.compose.ui.unit.Dp = 40.dp,
    iconSize: androidx.compose.ui.unit.Dp = 22.dp,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.White)
            .pressable(0.92f, onClick = onClick),
    ) {
        com.music.spotui.ui.components.PlayPauseIcon(
            playing = playing,
            loading = buffering,
            contentDescription = stringResource(if (playing) R.string.content_description_pause_button else R.string.content_description_play_button),
            tint = Color.Black,
            modifier = Modifier.size(iconSize),
        )
    }
}

@OptIn(ExperimentalGlideComposeApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SinglePlaylistSpotlightCard(
    navController: NavController,
    item: HomeItem.Playlist,
    sectionKey: String,
    viewportBounds: HomeViewportBounds,
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val playlistUri = if (item.id.contains(':')) item.id else "spotify:playlist:${item.id}"
    val cardKey = "$sectionKey|playlist|$playlistUri"
    val coverTint by androidx.compose.runtime.produceState(
        initialValue = com.music.spotui.di.Palette.cachedFirst(item.imageUrl) ?: Color(0xFF4A311B),
        item.imageUrl,
    ) {
        if (item.imageUrl.isNotBlank()) {
            value = com.music.spotui.di.Palette.firstColor(context, item.imageUrl)
        }
    }
    val cardBg = remember(coverTint) { lerp(Color(0xFF282018), coverTint, 0.65f) }

    val nowPlaying = SongPlayer.nowPlaying.value
    val isPlayingState = com.music.spotui.di.Graph.currentSongState.playingState.value
    val isThisPlaylist = nowPlaying.contextUri == playlistUri
    val isPlayingThis = isThisPlaylist && isPlayingState

    val previewState by com.music.spotui.ui.components.HomePlaylistPreview.state.collectAsState()
    val isPreviewThis = previewState.cardKey == cardKey && (previewState.playing || previewState.loading)
    val isEndedThis = previewState.endedCardKey == cardKey

    var cardBounds by remember(cardKey) { mutableStateOf(Rect.Zero) }
    StopPreviewOnScrollOutEffect(cardKey, isPreviewThis, cardBounds, viewportBounds)

    var resolvedMeta by remember(playlistUri) { mutableStateOf<Pair<Int, String>?>(null) }
    LaunchedEffect(playlistUri) {
        val info = com.music.spotui.ui.components.HomePlaylistPreview.loadLeadInfo(playlistUri)
        if (info != null && (item.trackCount <= 0 || item.description.isBlank())) {
            resolvedMeta = info.totalCount to info.artistsSummary
        }
    }

    val trackCount = item.trackCount.takeIf { it > 0 } ?: (resolvedMeta?.first ?: 0)
    val summaryArtists = item.description.ifBlank { resolvedMeta?.second.orEmpty() }
    val summaryText = when {
        trackCount > 0 && summaryArtists.isNotBlank() ->
            pluralStringResource(R.plurals.liked_songs_header_metadata_text, trackCount, trackCount) + " • $summaryArtists"
        summaryArtists.isNotBlank() -> summaryArtists
        trackCount > 0 -> pluralStringResource(R.plurals.liked_songs_header_metadata_text, trackCount, trackCount)
        else -> item.subtitle
    }

    fun playOrToggle() {
        com.music.spotui.ui.components.HomePlaylistPreview.stop()
        when {
            isPlayingThis -> SongPlayer.pause()
            isThisPlaylist -> SongPlayer.play()
            else -> scope.launch {
                val info = com.music.spotui.ui.components.HomePlaylistPreview.loadLeadInfo(playlistUri)
                val firstUri = info?.tracks?.firstOrNull()?.uri ?: withContext(Dispatchers.IO) {
                    runCatching { app.myspoti.host.android.MyspotiRuntime.api.playlists.tracks(playlistUri, 0, 1).items.firstOrNull()?.uri }.getOrNull()
                }
                if (firstUri != null) {
                    SongPlayer.registerContextName(playlistUri, item.name)
                    SongPlayer.playSong(firstUri, contextUri = playlistUri)
                } else {
                    withContext(Dispatchers.IO) {
                        runCatching { app.myspoti.host.android.MyspotiRuntime.api.player.play(playlistUri) }
                    }
                }
            }
        }
    }

    var showMenu by remember { mutableStateOf(false) }
    if (showMenu) {
        com.music.spotui.ui.components.LookSheet(onDismissRequest = { showMenu = false }, containerColor = tone(0xFF282828)) {
            Column(Modifier.windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.navigationBars).padding(bottom = 12.dp)) {
                Text(
                    text = item.name,
                    color = AppText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(20.dp, 0.dp, 20.dp, 8.dp),
                )
                com.music.spotui.ui.components.QueueListRows(playlistUri, null) { showMenu = false }
                com.music.spotui.ui.components.OptionRow(Icons.Outlined.Share, stringResource(R.string.context_menu_share)) {
                    com.music.spotui.ui.components.SpotifyCode.show(
                        com.music.spotui.ui.components.ShareTarget(playlistUri, item.name, item.owner, item.imageUrl),
                    )
                    showMenu = false
                }
                com.music.spotui.ui.components.OptionRow(Icons.Outlined.ContentCopy, stringResource(R.string.copy_link)) {
                    com.music.spotui.ui.components.SpotifyCode.copyLink(context, playlistUri)
                    showMenu = false
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .onGloballyPositioned { coords ->
                val b = coords.boundsInWindow()
                cardBounds = b
                if (isPreviewThis && !viewportBounds.isVisible(b)) {
                    com.music.spotui.ui.components.HomePlaylistPreview.stopIfMatch(cardKey)
                }
            }
            .clip(RoundedCornerShape(12.dp))
            .background(cardBg)
            .clickable { onHomeItemClick(navController, item) }
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
            GlideImage(
                model = item.imageUrl,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                loading = placeholder(R.drawable.placeholder),
                failure = placeholder(R.drawable.placeholder),
                modifier = Modifier.size(86.dp).clip(RoundedCornerShape(8.dp)),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp, end = 6.dp),
            ) {
                Text(
                    text = item.name,
                    color = AppText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                val ownerLabel = item.owner.ifBlank { item.subtitle }
                if (ownerLabel.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = ownerLabel,
                        color = AppText.copy(alpha = 0.72f),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.content_description_context_menu),
                tint = AppText.copy(alpha = 0.85f),
                modifier = Modifier.size(28.dp).pressable(0.92f) { showMenu = true }.padding(2.dp),
            )
        }
        if (summaryText.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = summaryText,
                color = AppText.copy(alpha = 0.88f),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(Modifier.weight(1f, fill = false).padding(end = 12.dp)) {
                SpotlightPreviewPill(
                    idleLabel = stringResource(R.string.home_preview_playlist),
                    activeLabel = previewState.label,
                    isActive = isPreviewThis,
                    isPlaying = previewState.playing,
                    isEnded = isEndedThis,
                ) {
                    com.music.spotui.ui.components.HomePlaylistPreview.togglePlaylist(context, cardKey, playlistUri)
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SpotlightSaveButton(playlistUri)
                val spotlightBuffering = isThisPlaylist && SongPlayer.isBuffering && !SongPlayer.adPlaying
                SpotlightPlayButton(playing = isPlayingThis, buffering = spotlightBuffering) {
                    if (isPlayingThis || spotlightBuffering) SongPlayer.pause() else playOrToggle()
                }
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun PodcastAudiobookSpotlightCard(
    navController: NavController,
    item: HomeItem.Show,
    sectionKey: String,
    itemIndex: Int,
    viewportBounds: HomeViewportBounds,
    isAudiobookHint: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val targetUri = item.uri.ifBlank {
        if (item.isEpisode) "spotify:episode:${item.id}" else "spotify:show:${item.id}"
    }
    val cardKey = "$sectionKey|show|$itemIndex|$targetUri"

    val meta by androidx.compose.runtime.produceState<com.music.spotui.ui.components.HomePlaylistPreview.CachedShowMeta?>(
        initialValue = null,
        targetUri,
        item.isEpisode,
        isAudiobookHint,
    ) {
        value = com.music.spotui.ui.components.HomePlaylistPreview.loadShowMeta(
            uri = targetUri,
            isEpisode = item.isEpisode,
            fallbackSubtitle = item.subtitle,
            fallbackDescription = item.description,
            fallbackReleaseDate = item.releaseDate,
            fallbackDurationMs = item.durationMs,
            fallbackPreviewUrl = item.previewUrl,
            fallbackTitle = item.name,
            isAudiobookHint = isAudiobookHint,
        )
    }

    val isAudiobook = isAudiobookHint ||
        targetUri.startsWith("spotify:audiobook:") ||
        targetUri.startsWith("spotify:chapter:") ||
        meta?.isAudiobook == true

    val coverTint by androidx.compose.runtime.produceState(
        initialValue = com.music.spotui.di.Palette.cachedFirst(item.imageUrl) ?: Color(0xFF282828),
        item.imageUrl,
    ) {
        if (item.imageUrl.isNotBlank()) {
            value = com.music.spotui.di.Palette.firstColor(context, item.imageUrl)
        }
    }
    val cardBg = remember(coverTint) { lerp(Color(0xFF222222), coverTint, 0.72f) }

    val previewState by com.music.spotui.ui.components.HomePlaylistPreview.state.collectAsState()
    val isPreviewThis = previewState.cardKey == cardKey && (previewState.playing || previewState.loading)
    val isEndedThis = previewState.endedCardKey == cardKey

    var cardBounds by remember(cardKey) { mutableStateOf(Rect.Zero) }
    StopPreviewOnScrollOutEffect(cardKey, isPreviewThis, cardBounds, viewportBounds)

    val publisher = meta?.publisherOrAuthor?.takeIf { it.isNotBlank() } ?: item.subtitle
    val releaseDateStr = formatSpotifyShortDate(meta?.releaseDate?.takeIf { it.isNotBlank() } ?: item.releaseDate)
    val durationStr = formatHumanDuration(meta?.durationMs?.takeIf { it > 0L } ?: item.durationMs)
    val metaLine = remember(publisher, releaseDateStr, durationStr) {
        listOf(publisher, releaseDateStr, durationStr).filter { it.isNotBlank() }.joinToString(" • ")
    }
    val description = meta?.description?.takeIf { it.isNotBlank() } ?: item.description

    val nowPlaying = SongPlayer.nowPlaying.value
    val isPlayingState = com.music.spotui.di.Graph.currentSongState.playingState.value
    val playUri = meta?.playableUri?.takeIf { it.isNotBlank() } ?: targetUri
    val epSpotifyUri = when {
        playUri.startsWith("spotify:episode:") || playUri.startsWith("spotify:chapter:") -> playUri
        meta?.episodeSong?.url?.startsWith("episode:") == true -> "spotify:${meta?.episodeSong?.url}"
        meta?.episodeSong?.url?.startsWith("chapter:") == true -> "spotify:${meta?.episodeSong?.url}"
        else -> null
    }
    val isThisPlayingTarget = (epSpotifyUri != null && nowPlaying.uri == epSpotifyUri) ||
        nowPlaying.uri == playUri ||
        (!item.isEpisode && nowPlaying.contextUri == targetUri)
    val isPlayingThis = isThisPlayingTarget && isPlayingState
    val isBufferingThis = isThisPlayingTarget && SongPlayer.isBuffering && !SongPlayer.adPlaying

    fun playOrToggleShow() {
        com.music.spotui.ui.components.HomePlaylistPreview.stop()
        when {
            isPlayingThis || isBufferingThis -> SongPlayer.pause()
            isThisPlayingTarget -> SongPlayer.play()
            else -> scope.launch {
                val resolved = meta ?: com.music.spotui.ui.components.HomePlaylistPreview.loadShowMeta(
                    uri = targetUri,
                    isEpisode = item.isEpisode,
                    fallbackSubtitle = item.subtitle,
                    fallbackDescription = item.description,
                    fallbackReleaseDate = item.releaseDate,
                    fallbackDurationMs = item.durationMs,
                    fallbackPreviewUrl = item.previewUrl,
                )
                val targetEp = resolved?.episodeSong
                if (targetEp != null) {
                    val ctxUri = when {
                        targetEp.isChapter && targetUri.startsWith("spotify:audiobook:") -> targetUri
                        targetEp.isChapter && targetEp.showId.isNotBlank() -> "spotify:audiobook:${targetEp.showId}"
                        targetEp.isChapter -> "spotify:audiobook:${targetUri.substringAfterLast(':')}"
                        item.isEpisode -> null
                        else -> targetUri
                    }
                    ctxUri?.let { SongPlayer.registerContextName(it, item.name) }
                    SongPlayer.playSong(targetEp.url, contextUri = ctxUri, songs = listOf(targetEp))
                } else {
                    onHomeItemClick(navController, item)
                }
            }
        }
    }

    var showMenu by remember { mutableStateOf(false) }
    var addToPlaylistSong by remember { mutableStateOf<com.music.spotui.data.entity.SongsModel?>(null) }
    var finished by remember(targetUri) { mutableStateOf(meta?.episodeSong?.played == true) }
    addToPlaylistSong?.let { target ->
        com.music.spotui.ui.components.AddToPlaylistSheet(
            song = target,
            context = context,
            onDismiss = { addToPlaylistSong = null },
        )
    }
    if (showMenu) {
        val epSong = meta?.episodeSong
        if (item.isEpisode && epSong != null) {
            val isEpFinished = com.music.spotui.data.preferences.PodcastPrefs.isFinished(epSong) || finished
            com.music.spotui.ui.components.EpisodeOptionsSheet(
                song = epSong,
                finished = isEpFinished,
                onPlay = { playOrToggleShow() },
                onMarkFinished = { mark ->
                    finished = mark
                    com.music.spotui.data.preferences.PodcastPrefs.setEpisodeFinished(targetUri, mark)
                    scope.launch(Dispatchers.IO) {
                        runCatching { com.music.spotui.di.Graph.api.setEpisodePlayed(targetUri, mark) }
                    }
                },
                publisher = publisher,
                onAddToPlaylist = { addToPlaylistSong = epSong },
                onGoToQueue = { navController.navigate(com.music.spotui.ui.navigation.Routes.Queue.route) },
                onGoToPodcast = epSong.showId.takeIf { it.isNotBlank() }?.let { showId ->
                    { navController.navigate(com.music.spotui.ui.navigation.showRoute(if (epSong.isChapter) "spotify:audiobook:$showId" else showId, epSong.singer)) }
                },
                onOpen = { navController.navigate(com.music.spotui.ui.navigation.episodeRoute(epSong.url, epSong.title)) },
                onDismiss = { showMenu = false },
            )
        } else {
            val saved = SongPlayer.library[targetUri] == true
            com.music.spotui.ui.components.LookSheet(onDismissRequest = { showMenu = false }, containerColor = tone(0xFF282828)) {
                Column(Modifier.windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.navigationBars).padding(bottom = 12.dp)) {
                    Text(
                        text = item.name,
                        color = AppText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.padding(20.dp, 0.dp, 20.dp, 8.dp),
                    )
                    if (!isAudiobook && epSong != null) {
                        com.music.spotui.ui.components.OptionRow(Icons.Filled.PlayArrow, stringResource(R.string.episode_play)) {
                            showMenu = false
                            playOrToggleShow()
                        }
                    }
                    com.music.spotui.ui.components.OptionRow(
                        Icons.Outlined.Info,
                        stringResource(R.string.episode_open),
                    ) {
                        showMenu = false
                        onHomeItemClick(navController, item)
                    }
                    com.music.spotui.ui.components.OptionRow(
                        if (saved) Icons.Default.Check else Icons.Outlined.Add,
                        stringResource(if (saved) R.string.episode_unsave else R.string.episode_save),
                    ) {
                        SongPlayer.setSaved(targetUri, !saved)
                        showMenu = false
                    }
                    com.music.spotui.ui.components.OptionRow(Icons.Outlined.Share, stringResource(R.string.context_menu_share)) {
                        com.music.spotui.ui.components.SpotifyCode.show(
                            com.music.spotui.ui.components.ShareTarget(targetUri, item.name, publisher, item.imageUrl),
                        )
                        showMenu = false
                    }
                    com.music.spotui.ui.components.OptionRow(Icons.Outlined.ContentCopy, stringResource(R.string.copy_link)) {
                        com.music.spotui.ui.components.SpotifyCode.copyLink(context, targetUri)
                        showMenu = false
                    }
                }
            }
        }
    }

    Column(
        modifier = modifier
            .onGloballyPositioned { coords ->
                val b = coords.boundsInWindow()
                cardBounds = b
                if (isPreviewThis && !viewportBounds.isVisible(b)) {
                    com.music.spotui.ui.components.HomePlaylistPreview.stopIfMatch(cardKey)
                }
            }
            .clip(RoundedCornerShape(14.dp))
            .background(cardBg)
            .clickable { onHomeItemClick(navController, item) }
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
            GlideImage(
                model = item.imageUrl,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                loading = placeholder(R.drawable.placeholder),
                failure = placeholder(R.drawable.placeholder),
                modifier = Modifier.size(82.dp).clip(RoundedCornerShape(10.dp)),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp, end = 4.dp),
            ) {
                Text(
                    text = item.name,
                    color = AppText,
                    fontSize = 15.5.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 3,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                if (metaLine.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = metaLine,
                        color = AppText.copy(alpha = 0.72f),
                        fontSize = 12.5.sp,
                        lineHeight = 16.sp,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.content_description_context_menu),
                tint = AppText.copy(alpha = 0.85f),
                modifier = Modifier.size(28.dp).pressable(0.92f) { showMenu = true }.padding(2.dp),
            )
        }
        if (description.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = description,
                color = AppText.copy(alpha = 0.78f),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            val idlePreviewText = stringResource(if (isAudiobook) R.string.home_preview_audiobook else R.string.home_preview_episode)
            val activePreviewText = if (previewState.durationMs > 0L || previewState.positionMs > 0L) {
                com.music.spotui.ui.components.HomePlaylistPreview.formatCountdown(previewState.positionMs, previewState.durationMs)
            } else {
                idlePreviewText
            }
            Box(Modifier.weight(1f, fill = false).padding(end = 12.dp)) {
                SpotlightPreviewPill(
                    idleLabel = idlePreviewText,
                    activeLabel = activePreviewText,
                    isActive = isPreviewThis,
                    isPlaying = previewState.playing,
                    isEnded = isEndedThis,
                    enabled = true,
                ) {
                    com.music.spotui.ui.components.HomePlaylistPreview.toggleShow(
                        context = context,
                        cardKey = cardKey,
                        uri = targetUri,
                        isEpisode = item.isEpisode,
                        fallbackSubtitle = item.subtitle,
                        fallbackDescription = item.description,
                        fallbackReleaseDate = item.releaseDate,
                        fallbackDurationMs = item.durationMs,
                        fallbackPreviewUrl = item.previewUrl,
                        fallbackTitle = item.name,
                        isAudiobookHint = isAudiobook,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SpotlightSaveButton(targetUri)
                if (!isAudiobook) {
                    SpotlightPlayButton(playing = isPlayingThis, buffering = isBufferingThis, size = 36.dp, iconSize = 20.dp) {
                        playOrToggleShow()
                    }
                }
            }
        }
    }
}

private fun formatSpotifyShortDate(iso: String): String {
    if (iso.isBlank()) return ""
    return runCatching {
        val date = java.time.LocalDate.parse(iso.take(10))
        val pattern = if (date.year == java.time.LocalDate.now().year) "d MMM" else "d MMM yyyy"
        date.format(java.time.format.DateTimeFormatter.ofPattern(pattern, java.util.Locale.ENGLISH))
    }.getOrDefault("")
}

@Composable
private fun formatHumanDuration(durationMs: Long): String {
    if (durationMs <= 0L) return ""
    val totalMinutes = ((durationMs + 30_000L) / 60_000L).coerceAtLeast(1L).toInt()
    val hours = totalMinutes / 60
    val mins = totalMinutes % 60
    return when {
        hours == 0 -> stringResource(if (mins == 1) R.string.home_duration_one_min else R.string.home_duration_mins, mins)
        hours == 1 && mins == 0 -> stringResource(R.string.home_duration_hr, hours)
        hours == 1 && mins == 1 -> stringResource(R.string.home_duration_hr_one_min)
        hours == 1 -> stringResource(R.string.home_duration_hr_min, hours, mins)
        mins == 0 -> stringResource(R.string.home_duration_hrs, hours)
        mins == 1 -> stringResource(R.string.home_duration_hrs_one_min, hours)
        else -> stringResource(R.string.home_duration_hrs_min, hours, mins)
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun HomeFeedCard(item: HomeItem, onClick: () -> Unit) {
    val isArtist = item is HomeItem.Artist
    val playlistTypeLabel = stringResource(R.string.assisted_curation_search_playlist)
    val playlistDescription = (item as? HomeItem.Playlist)?.let { playlist ->
        playlist.description.takeIf { it.isNotBlank() && !it.equals(playlist.name, ignoreCase = true) }
            ?: playlist.subtitle
                .removePrefix("$playlistTypeLabel • ")
                .trim()
                .takeIf {
                    it.isNotBlank() &&
                        !it.equals(playlistTypeLabel, ignoreCase = true) &&
                        !it.equals("Spotify", ignoreCase = true) &&
                        !it.equals("Playlist • Spotify", ignoreCase = true) &&
                        !it.equals(playlist.owner, ignoreCase = true)
                }
    }.orEmpty()
    val subtitle = when (item) {
        is HomeItem.Song -> item.song.singer
        is HomeItem.Album -> item.subtitle
        is HomeItem.Playlist -> playlistDescription.ifBlank {
            item.owner.takeUnless { it.isBlank() || it.equals("Spotify", ignoreCase = true) }.orEmpty()
        }
        is HomeItem.Artist -> stringResource(R.string.artist_subtitle)
        is HomeItem.Show -> item.subtitle
    }
    val hidePlaylistTitle = item is HomeItem.Playlist && playlistDescription.isNotBlank()
    Column(
        horizontalAlignment = if (isArtist) Alignment.CenterHorizontally else Alignment.Start,
        modifier = Modifier.pressable(0.96f, onPressHint = { prefetchHomeItem(item) }) { onClick() }
            .width(156.dp)
            .padding(6.dp),
    ) {
        Box {
            GlideImage(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(if (isArtist) CircleShape else RoundedCornerShape(8.dp)),
                contentScale = ContentScale.Crop,
                model = item.imageUrl,
                loading = placeholder(R.drawable.placeholder),
                failure = placeholder(R.drawable.placeholder),
                contentDescription = "",
            )
            if (item is HomeItem.Show && !item.isEpisode) {
                com.music.spotui.ui.components.NewEpisodeDot(item.id, AppAccent, Modifier.align(Alignment.TopEnd).padding(8.dp))
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        if (!hidePlaylistTitle) {
            Text(
                text = item.name,
                color = AppText,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                textAlign = if (isArtist) TextAlign.Center else TextAlign.Start,
            )
        }
        if (subtitle.isNotBlank() || !hidePlaylistTitle) {
            // Always two lines tall: a long artist mix no longer makes one card taller than its row.
            Text(
                text = subtitle,
                color = AppMuted,
                fontSize = if (hidePlaylistTitle) 12.sp else 11.sp,
                lineHeight = if (hidePlaylistTitle) 16.sp else 14.sp,
                minLines = 2,
                maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                textAlign = if (isArtist) TextAlign.Center else TextAlign.Start,
            )
        }
    }
}

/** The bell beside the avatar: opens "What's New". */
@Composable
private fun WhatsNewBell(onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(end = 10.dp, top = 10.dp, bottom = 10.dp)
            .size(34.dp),
    ) {
        androidx.compose.material3.Icon(
            androidx.compose.material.icons.Icons.Outlined.Notifications,
            contentDescription = stringResource(R.string.whats_new_title),
            tint = AppText,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** Profile sheet behind the avatar: account name and sign-out (in the Web Player). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, ExperimentalGlideComposeApi::class)
@Composable
private fun ProfileSheet(onOpen: (route: String) -> Unit = {}, onDismiss: () -> Unit) {
    val name = com.music.spotui.data.api.ProfileCache.name.orEmpty()
    val avatar = com.music.spotui.data.api.ProfileCache.imageUrl
    // Opened in full: half-open, the sheet and its list both moved under the finger.
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, containerColor = tone(0xFF282828),
        sheetState = androidx.compose.material3.rememberBottomSheetState(
            initialValue = androidx.compose.material3.SheetValue.Hidden,
            enabledValues = setOf(
                androidx.compose.material3.SheetValue.Hidden,
                androidx.compose.material3.SheetValue.Expanded,
            ),
        )) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.fillMaxWidth().then(Modifier.windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.navigationBars))
                .verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(bottom = 16.dp),
        ) {
            // Name and picture open your public profile, as in Spotify.
            val myId = com.music.spotui.data.api.ProfileCache.id
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()
                .clickable(enabled = myId != null) { myId?.let { onOpen(com.music.spotui.ui.navigation.profileRoute(it, name)) } }
                .padding(horizontal = 20.dp, vertical = 8.dp)) {
                com.music.spotui.ui.components.ProfileAvatar(url = avatar, name = name, size = 48.dp)
                Text(name.ifBlank { stringResource(R.string.spotify_account) }, color = AppText, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 14.dp).weight(1f, fill = false))
            }
            if (myId != null) Text(stringResource(R.string.view_profile), color = AppMuted, fontSize = 13.sp,
                modifier = Modifier.padding(start = 82.dp, bottom = 4.dp))
            androidx.compose.material3.HorizontalDivider(color = tone(0xFF3E3E3E), modifier = Modifier.padding(vertical = 8.dp))
            // Sound quality, downloads, data, battery, display: one page.
            androidx.compose.foundation.layout.Column(
                Modifier.fillMaxWidth().clickable { onOpen(com.music.spotui.ui.navigation.Routes.Settings.route) }
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text(stringResource(R.string.settings_title), color = AppText, fontSize = 16.sp)
                Text(stringResource(R.string.settings_detail), color = AppMuted, fontSize = 12.sp)
            }
            // In-app recap: every listen on this phone, Spotify, downloads and local files.
            androidx.compose.foundation.layout.Column(
                Modifier.fillMaxWidth().clickable { onOpen(com.music.spotui.ui.navigation.Routes.Recap.route) }
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text(stringResource(R.string.recap_title), color = AppText, fontSize = 16.sp)
                Text(stringResource(R.string.recap_detail), color = AppMuted, fontSize = 12.sp)
            }
            // The account's own listening history, as Spotify keeps it: it belongs beside the
            // recap (the local counter) because both answer "what did I listen to".
            androidx.compose.foundation.layout.Column(
                Modifier.fillMaxWidth().clickable { onOpen(com.music.spotui.ui.navigation.Routes.Recent.route) }
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text(stringResource(R.string.recents_title), color = AppText, fontSize = 16.sp)
                Text(stringResource(R.string.recents_detail), color = AppMuted, fontSize = 12.sp)
            }
            // Third-party extensions (lyrics, audio, scripts): installed, enabled, repositories.
            val extRegistry by com.music.spotui.extensions.Extensions.registry.collectAsState()
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(com.music.spotui.ui.navigation.Routes.Extensions.route) }
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.extensions_title), color = AppText, fontSize = 16.sp)
                    val installed = extRegistry.extensions
                    Text(
                        if (installed.isEmpty()) stringResource(R.string.extensions_row_detail)
                        else stringResource(R.string.extensions_row_count, installed.size, installed.count { it.enabled }),
                        color = AppMuted, fontSize = 12.sp,
                    )
                }
                androidx.compose.material3.Icon(Icons.Filled.Extension, null, tint = AppMuted,
                    modifier = Modifier.padding(start = 12.dp).size(22.dp))
            }
            // The Spotify account page (plan, privacy, devices), in the app's signed-in browser.
            androidx.compose.foundation.layout.Column(
                Modifier.fillMaxWidth().clickable {
                    onDismiss()
                    com.music.spotui.ui.screens.AccountBrowser.open(com.music.spotui.di.Graph.app, com.music.spotui.ui.screens.AccountBrowser.ACCOUNT_URL)
                }.padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text(stringResource(R.string.account_page_title), color = AppText, fontSize = 16.sp)
                Text(stringResource(R.string.account_page_detail), color = AppMuted, fontSize = 12.sp)
            }
            // About: version and source code.
            var about by remember { androidx.compose.runtime.mutableStateOf(false) }
            if (about) com.music.spotui.ui.components.AboutSheet(onDismiss = { about = false })
            androidx.compose.foundation.layout.Column(
                Modifier.fillMaxWidth().clickable { about = true }.padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text(stringResource(R.string.creator_biography_section_title), color = AppText, fontSize = 16.sp)
                Text(stringResource(R.string.about_detail), color = AppMuted, fontSize = 12.sp)
            }
            // The other Spotify accounts kept on the phone: switch, add, remove.
            var accounts by remember { androidx.compose.runtime.mutableStateOf(false) }
            if (accounts) com.music.spotui.ui.components.AccountsSheet(onDismiss = { accounts = false }, onLeave = { accounts = false; onDismiss() })
            androidx.compose.foundation.layout.Column(
                Modifier.fillMaxWidth().clickable { accounts = true }.padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text(stringResource(R.string.accounts_switch_row), color = AppText, fontSize = 16.sp)
                Text(com.music.spotui.ui.components.switchAccountDetail(), color = AppMuted, fontSize = 12.sp)
            }
            Text(
                stringResource(R.string.connect_device_menu_logout),
                color = AppText, fontSize = 16.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onDismiss()
                        com.music.spotui.di.SessionActions.logout(com.music.spotui.di.Graph.app)
                    }
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            )
        }
    }
}


