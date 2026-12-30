/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.ui.tv

import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.myspoti.engine.R
import com.music.spotui.audiobook.FreeAudiobooks
import com.music.spotui.data.api.Api
import com.music.spotui.data.api.Features
import com.music.spotui.data.api.ProfileCache
import com.music.spotui.data.api.Response
import com.music.spotui.data.entity.ContextPageModel
import com.music.spotui.data.entity.HomeItem
import com.music.spotui.data.entity.HomeSection
import com.music.spotui.data.entity.LibraryEntry
import com.music.spotui.data.entity.SearchResults
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.entity.withoutDj
import com.music.spotui.data.preferences.AudiobookModePref
import com.music.spotui.data.preferences.HideAudiobooksPref
import com.music.spotui.di.Graph
import com.music.spotui.di.SessionActions
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.theme.AppSans
import com.music.spotui.ui.viewmodel.HomeViewModel
import com.music.spotui.ui.viewmodel.PlayerViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

object Tv {
    fun isTv(context: Context): Boolean =
        (context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}

@Composable
fun TvApp() {
    val context = LocalContext.current
    val playerVm: PlayerViewModel = viewModel()
    var tab by remember { mutableStateOf(TvTab.Home) }
    var from by remember { mutableStateOf(TvTab.Home) }
    val pages = remember { mutableStateListOf<TvPage>() }
    var blackout by remember { mutableStateOf(false) }
    var showDarkNotice by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    var showAccountDialog by remember { mutableStateOf(false) }
    var hideTopBar by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { ProfileCache.ensure(context) }

    fun select(t: TvTab) {
        if (t == TvTab.NowPlaying && tab != TvTab.NowPlaying) from = tab
        if (t != TvTab.NowPlaying) hideTopBar = false
        if (t == TvTab.Clips && SongPlayer.isPlaying()) SongPlayer.pause()
        pages.clear()
        tab = t
    }
    val open: (TvPage) -> Unit = { pages += it }
    val played: () -> Unit = { select(TvTab.NowPlaying) }
    val triggerDarkMode: () -> Unit = {
        showDarkNotice = true
        blackout = true
    }

    LaunchedEffect(showDarkNotice) {
        if (showDarkNotice) {
            delay(3_500L)
            showDarkNotice = false
        }
    }

    BackHandler(enabled = blackout) { blackout = false }
    BackHandler(enabled = !blackout && showExitDialog) { showExitDialog = false }
    BackHandler(enabled = !blackout && showAccountDialog) { showAccountDialog = false }
    BackHandler(enabled = !blackout && !showExitDialog && !showAccountDialog && pages.isNotEmpty()) { pages.removeAt(pages.lastIndex) }
    BackHandler(enabled = !blackout && !showExitDialog && !showAccountDialog && pages.isEmpty() && tab == TvTab.Extensions) { tab = TvTab.Settings }
    BackHandler(enabled = !blackout && !showExitDialog && !showAccountDialog && pages.isEmpty() && tab == TvTab.NowPlaying) { tab = from }
    BackHandler(enabled = !blackout && !showExitDialog && !showAccountDialog && pages.isEmpty() && tab != TvTab.Home && tab != TvTab.NowPlaying && tab != TvTab.Extensions) { tab = TvTab.Home }
    BackHandler(enabled = !blackout && !showExitDialog && !showAccountDialog && pages.isEmpty() && tab == TvTab.Home) { showExitDialog = true }

    if (showExitDialog) {
        TvExitDialog(
            onCloseApp = { (context as? Activity)?.finish() },
            onDismiss = { showExitDialog = false },
        )
    }
    if (showAccountDialog) {
        TvAccountDialog(
            onOpenSettings = { select(TvTab.Settings) },
            onSignOut = { SessionActions.logout(Graph.app) },
            onDismiss = { showAccountDialog = false },
        )
    }

    val np by SongPlayer.nowPlaying
    val miniTitle = playerVm.currentSongTitle.value
    val miniSubtitle = playerVm.currentSongSinger.value
    val miniCover = playerVm.currentSongCoverUri.value
    val miniPlaying = playerVm.currentSongPlayingState.value

    Box(Modifier.fillMaxSize()) {
        TvFrame(
            tab = tab,
            onSelect = ::select,
            miniTitle = miniTitle,
            miniSubtitle = miniSubtitle,
            miniCoverUrl = miniCover,
            miniPlaying = miniPlaying,
            miniContextLabel = np.contextName,
            onToggleMiniPlay = { if (miniPlaying) SongPlayer.pause() else SongPlayer.play() },
            onOpenAccount = { showAccountDialog = true },
            hideTopBar = tab == TvTab.NowPlaying && hideTopBar,
        ) {
            when {
                tab == TvTab.NowPlaying -> TvNowPlaying(
                    onArtist = { id, name -> hideTopBar = false; tab = from; pages.clear(); pages += TvPage.Artist(id, name) },
                    onOpenShow = { uri, name -> hideTopBar = false; tab = from; pages.clear(); pages += TvPage.Show(uri, name) },
                    onOpenExtensions = { select(TvTab.Extensions) },
                    onDarkMode = triggerDarkMode,
                    onHideTopBar = { hideTopBar = it },
                )
                pages.isNotEmpty() -> when (val p = pages.last()) {
                    is TvPage.Songs -> TvSongs(p.entry, played)
                    is TvPage.Artist -> TvArtist(p, open, played)
                    is TvPage.Show -> TvShow(p, open, played)
                }
                tab == TvTab.Home -> TvHome(open)
                tab == TvTab.Clips -> TvClips(onPlayFull = played, onOpenExtensions = { select(TvTab.Extensions) })
                tab == TvTab.Library -> TvLibrary(open)
                tab == TvTab.Radio -> TvRadio(onPlayed = played)
                tab == TvTab.Extensions -> TvExtensions()
                tab == TvTab.Settings -> TvSettings(
                    onOpenExtensions = { select(TvTab.Extensions) },
                    onBlackout = triggerDarkMode,
                )
                else -> TvSearch(open, played)
            }
        }
        if (blackout) {
            val wakeFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { delay(50); wakeFocus.requestFocus() } }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .focusRequester(wakeFocus)
                    .focusable()
                    .onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown) { blackout = false; return@onPreviewKeyEvent true }
                        false
                    }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { blackout = false },
            ) {
                if (showDarkNotice) {
                    TvDarkModeToast(Modifier.align(Alignment.TopEnd).padding(28.dp))
                }
            }
        }
    }
}

@Composable
internal fun TvFrame(
    tab: TvTab,
    onSelect: (TvTab) -> Unit,
    miniTitle: String = "",
    miniSubtitle: String = "",
    miniCoverUrl: String = "",
    miniPlaying: Boolean = false,
    miniContextLabel: String = "",
    onToggleMiniPlay: (() -> Unit)? = null,
    onOpenAccount: () -> Unit = {},
    hideTopBar: Boolean = false,
    page: @Composable () -> Unit,
) {
    val labels = mapOf(
        TvTab.Home to stringResource(R.string.navigationbar_musicappitems_home_title),
        TvTab.Clips to stringResource(R.string.vibes_tab_label),
        TvTab.Search to stringResource(R.string.navigationbar_musicappitems_search_title),
        TvTab.Library to stringResource(R.string.aa_library),
        TvTab.Radio to stringResource(R.string.tv_tab_radio),
        TvTab.Settings to stringResource(R.string.tv_tab_settings),
        TvTab.Extensions to stringResource(R.string.extensions_title),
        TvTab.NowPlaying to stringResource(R.string.immersive_shell_now_playing),
    )
    Box(Modifier.fillMaxSize().background(TvBg)) {
        Box(
            Modifier.fillMaxSize().padding(top = if (tab == TvTab.NowPlaying || tab == TvTab.Clips) 0.dp else TvBarHeight),
        ) {
            page()
        }
        if (!hideTopBar) {
            TvTopBar(
                selected = tab,
                labels = labels,
                onSelect = onSelect,
                modifier = Modifier.align(Alignment.TopCenter),
                miniTitle = miniTitle,
                miniSubtitle = miniSubtitle,
                miniCoverUrl = miniCoverUrl,
                miniPlaying = miniPlaying,
                miniContextLabel = miniContextLabel,
                onToggleMiniPlay = onToggleMiniPlay,
                onOpenAccount = onOpenAccount,
            )
        }
    }
}

/** Home: Spotify-TV sticky hero header + filter chips + 2×4 quick-pick grid + dense shelves. */
@Composable
private fun TvHome(onOpen: (TvPage) -> Unit) {
    val context = LocalContext.current
    val vm: HomeViewModel = viewModel()
    val home by vm.home.collectAsState()
    val facet by vm.facet
    val feed = (home as? Response.Success)?.data
    val audiobooksShown = !HideAudiobooksPref.on
    val freeOnly = AudiobookModePref.freeOnly
    val isAudiobooksFacet = facet.startsWith("audiobooks")
    val freeBookShelves by produceState<List<HomeSection>>(
        initialValue = if (freeOnly && audiobooksShown) FreeAudiobooks.cachedShelves(context).orEmpty() else emptyList(),
        freeOnly,
        audiobooksShown,
        isAudiobooksFacet,
    ) {
        value = if (freeOnly && audiobooksShown) FreeAudiobooks.freeShelves(context) else emptyList()
    }
    LaunchedEffect(Features.PODCASTS, audiobooksShown, facet) {
        if ((!Features.PODCASTS && facet.startsWith("podcasts")) || (!audiobooksShown && isAudiobooksFacet)) {
            vm.selectFacet("")
        }
    }
    when {
        isAudiobooksFacet && freeOnly && freeBookShelves.isNotEmpty() -> TvHomeShelves(
            greeting = stringResource(R.string.audiobooks_title),
            feedSections = freeBookShelves,
            selectedFacet = facet,
            onSelectFacet = { vm.selectFacet(it) },
            onOpen = onOpen,
        )
        feed == null && home is Response.Loading -> TvShelfSkeleton(rows = 2, hero = true)
        feed == null -> TvRetry { vm.retry() }
        else -> {
            val merged = remember(feed.sections, freeOnly, audiobooksShown, facet, freeBookShelves) {
                val cleaned = if (freeOnly) {
                    feed.sections.map { s ->
                        s.copy(items = s.items.filterNot { item ->
                            item is HomeItem.Show &&
                                (item.uri.startsWith("spotify:audiobook:") || item.uri.startsWith("spotify:chapter:")) &&
                                !item.id.startsWith(FreeAudiobooks.LV_PREFIX)
                        })
                    }.filter { it.items.isNotEmpty() }
                } else feed.sections
                when {
                    isAudiobooksFacet && freeOnly -> freeBookShelves
                    freeOnly && audiobooksShown && facet.isEmpty() && freeBookShelves.isNotEmpty() ->
                        cleaned + freeBookShelves.first()
                    else -> cleaned
                }
            }
            TvHomeShelves(
                greeting = feed.greeting,
                feedSections = merged,
                selectedFacet = facet,
                onSelectFacet = { vm.selectFacet(it) },
                onOpen = onOpen,
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TvHomeShelves(
    greeting: String,
    feedSections: List<HomeSection>,
    selectedFacet: String = "",
    onSelectFacet: (String) -> Unit = {},
    onOpen: (TvPage) -> Unit,
) {
    val likedName = stringResource(R.string.collection_liked_songs_title)
    val homeName = stringResource(R.string.navigationbar_musicappitems_home_title)
    val kinds = TvKinds(
        stringResource(R.string.album),
        stringResource(R.string.assisted_curation_search_playlist),
        stringResource(R.string.artist_subtitle),
        stringResource(R.string.album_type_podcast),
    )
    val sections = remember(feedSections, likedName) {
        feedSections.withoutDj()
            .map { s -> s.copy(items = s.items.filter { it.page(likedName) != null }) }
            .filter { it.items.isNotEmpty() }
    }
    val quickPicks = remember(sections) {
        sections.flatMap { it.items }.distinctBy { "${it.name}|${it.imageUrl}" }.take(8)
    }
    val shelfSections = remember(sections, quickPicks) {
        if (sections.size > 1 && sections.first().title.isBlank()) sections.drop(1) else sections
    }
    var heroItem by remember(quickPicks) { mutableStateOf(quickPicks.firstOrNull()) }
    val activeHero = heroItem ?: quickPicks.firstOrNull()
    val firstFocus = remember { FocusRequester() }

    val chips = buildList {
        add("" to stringResource(R.string.tv_tab_all))
        add("music-chip" to stringResource(R.string.recents_content_filter_music))
        if (Features.PODCASTS) add("podcasts-chip" to stringResource(R.string.ad_category_title_podcasts))
        if (!com.music.spotui.data.preferences.HideAudiobooksPref.on) {
            add("audiobooks-chip" to stringResource(R.string.audiobooks_title))
        }
    }

    TvHeroBackdrop(
        imageUrl = activeHero?.imageUrl.orEmpty(),
        seed = activeHero?.name.orEmpty().ifBlank { greeting },
        modifier = Modifier.fillMaxSize(),
        rightWeighted = true,
    ) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item(key = "hero-head") {
                Column(Modifier.fillMaxWidth().padding(horizontal = TvSpace.start)) {
                    Crossfade(activeHero, animationSpec = tween(420), label = "tvHeroTitle") { item ->
                        Column(Modifier.fillMaxWidth(0.55f).height(92.dp), verticalArrangement = Arrangement.Bottom) {
                            Text(
                                text = item?.name ?: greeting.ifBlank { homeName },
                                style = TvType.displayMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = if (item != null) {
                                listOf(kinds.of(item), item.subtitleText()).filter { it.isNotBlank() }.joinToString(" · ")
                            } else ""
                            if (meta.isNotBlank()) {
                                Text(
                                    text = meta,
                                    style = TvType.bodyMedium,
                                    color = TvSubtle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        chips.forEach { (id, label) ->
                            TvFilterChip(
                                label = label,
                                selected = selectedFacet.equals(id, ignoreCase = true),
                                onClick = { onSelectFacet(id) },
                            )
                        }
                    }
                }
            }
            if (quickPicks.isNotEmpty()) item(key = "quick-picks") {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = TvSpace.start),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    quickPicks.chunked(4).forEachIndexed { rowIdx, row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEachIndexed { colIdx, item ->
                                val mod = if (rowIdx == 0 && colIdx == 0) Modifier.weight(1f).focusRequester(firstFocus) else Modifier.weight(1f)
                                TvQuickPickTile(
                                    title = item.name,
                                    coverUrl = item.imageUrl,
                                    modifier = mod,
                                    onFocus = { if (it) heroItem = item },
                                    onClick = { item.page(likedName)?.let(onOpen) },
                                )
                            }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            itemsIndexed(shelfSections, key = { i, s -> "$i:${s.title}" }) { idx, section ->
                val secKey = "${selectedFacet.ifBlank { "all" }}:$idx:${section.sectionUri.ifBlank { section.title }}"
                val singlePlaylist = section.items.singleOrNull() as? HomeItem.Playlist
                val showItems = section.items.filterIsInstance<HomeItem.Show>()
                val allPodcasts = section.items.isNotEmpty() &&
                    showItems.size == section.items.size &&
                    !section.sectionUri.startsWith("potify:free-audiobooks:")
                val isPodcastFacet = selectedFacet.startsWith("podcasts")
                when {
                    singlePlaylist != null -> Column(Modifier.fillMaxWidth()) {
                        if (section.title.isNotBlank()) TvSectionTitle(section.title, Modifier.padding(start = TvSpace.start))
                        TvPlaylistSpotlightCard(
                            item = singlePlaylist,
                            sectionKey = secKey,
                            modifier = Modifier.padding(horizontal = TvSpace.start, vertical = 4.dp),
                            onOpen = { singlePlaylist.page(likedName)?.let(onOpen) },
                        )
                    }
                    allPodcasts && (isPodcastFacet || showItems.size <= 2) -> Column(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (section.title.isNotBlank()) TvSectionTitle(section.title, Modifier.padding(start = TvSpace.start))
                        showItems.forEach { sh ->
                            TvPodcastSpotlightCard(
                                item = sh,
                                sectionKey = secKey,
                                isAudiobookHint = selectedFacet.startsWith("audiobooks"),
                                modifier = Modifier.padding(horizontal = TvSpace.start),
                                onOpen = { sh.page(likedName)?.let(onOpen) },
                            )
                        }
                    }
                    allPodcasts -> Column(Modifier.fillMaxWidth()) {
                        if (section.title.isNotBlank()) TvSectionTitle(section.title, Modifier.padding(start = TvSpace.start))
                        LazyRow(
                            Modifier.focusRestorer(),
                            contentPadding = PaddingValues(horizontal = TvSpace.start, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            itemsIndexed(showItems, key = { j, sh -> "$j:${sh.uri.ifBlank { sh.id }}" }) { _, sh ->
                                TvPodcastSpotlightCard(
                                    item = sh,
                                    sectionKey = secKey,
                                    isAudiobookHint = selectedFacet.startsWith("audiobooks"),
                                    modifier = Modifier.width(520.dp),
                                    onOpen = { sh.page(likedName)?.let(onOpen) },
                                )
                            }
                        }
                    }
                    else -> TvShelf(section.title.ifBlank { greeting.ifBlank { homeName } }) {
                        itemsIndexed(section.items, key = { j, it -> "$j:${it.name}:${it.imageUrl}" }) { _, item ->
                            val page = item.page(likedName) ?: return@itemsIndexed
                            TvAlbumCard(
                                title = item.name,
                                subtitle = item.subtitleText(),
                                coverUrl = item.imageUrl,
                                size = 136.dp,
                                round = item is HomeItem.Artist,
                                onFocus = { if (it) heroItem = item },
                            ) { onOpen(page) }
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(quickPicks.isNotEmpty()) {
        if (quickPicks.isNotEmpty()) runCatching { delay(80); firstFocus.requestFocus() }
    }
}

private class TvKinds(val album: String, val playlist: String, val artist: String, val show: String) {
    fun of(item: HomeItem) = when (item) {
        is HomeItem.Song -> ""
        is HomeItem.Album -> album
        is HomeItem.Playlist -> playlist
        is HomeItem.Artist -> artist
        is HomeItem.Show -> show
    }
}

private fun HomeItem.page(likedName: String): TvPage? = when (this) {
    is HomeItem.Song -> null
    is HomeItem.Album -> if (id.isBlank()) null else TvPage.Songs(
        LibraryEntry(id, name, artists.ifBlank { subtitle }, imageUrl, isPlaylist = false, uri = if (id.contains(':')) id else "spotify:album:$id"),
    )
    is HomeItem.Playlist -> when {
        id == Api.HomeCache.LIKED_SONGS_ID -> TvPage.Songs(LibraryEntry("collection", likedName, "", imageUrl, isPlaylist = true, uri = LIKED))
        id.isNotBlank() -> TvPage.Songs(LibraryEntry(id, name, subtitle, imageUrl, isPlaylist = true, uri = if (id.contains(':')) id else "spotify:playlist:$id"))
        else -> null
    }
    is HomeItem.Artist -> if (id.isBlank()) null else TvPage.Artist(id, name)
    is HomeItem.Show -> {
        val isAudiobook = uri.startsWith("spotify:audiobook:") || uri.startsWith("spotify:chapter:") || id.startsWith(FreeAudiobooks.LV_PREFIX)
        val allowed = if (isAudiobook) !HideAudiobooksPref.on else Features.PODCASTS
        val target = uri.ifBlank { if (isEpisode) "spotify:episode:$id" else "spotify:show:$id" }
        if (id.isBlank() || !allowed) null else TvPage.Show(target, name)
    }
}

private fun HomeItem.subtitleText(): String = when (this) {
    is HomeItem.Song -> song.singer
    is HomeItem.Album -> artists.ifBlank { subtitle }
    is HomeItem.Playlist -> subtitle
    is HomeItem.Show -> subtitle
    is HomeItem.Artist -> ""
}

/** Your Library: pill filter chips + dense multi-column Spotify TV cover grid. */
@Composable
private fun TvLibrary(onOpen: (TvPage) -> Unit) {
    val context = LocalContext.current
    var folder by remember { mutableStateOf<LibraryEntry?>(null) }
    var entries by remember { mutableStateOf<List<LibraryEntry>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var filter by remember { mutableIntStateOf(0) }
    BackHandler(enabled = folder != null) { folder = null }
    LaunchedEffect(folder, attempt) {
        failed = false
        val f = folder
        val flow = if (f == null) Graph.api.getLibraryRoot() else Graph.api.getLibraryFolder(f.folderUri)
        when (val r = flow.first { it !is Response.Loading }) {
            is Response.Success -> {
                val liked = LibraryEntry("collection", context.getString(R.string.collection_liked_songs_title), "", Api.HomeCache.LIKED_COVER, isPlaylist = true, uri = LIKED)
                entries = (if (f == null) listOf(liked) else emptyList()) + r.data.filter { it.folderUri.isNotEmpty() || it.opens() }.filterNot { it.uri == LIKED }
            }
            else -> failed = true
        }
    }
    val list = entries
    when {
        failed && list == null -> TvRetry { attempt++ }
        list == null -> TvShelfSkeleton(rows = 2)
        else -> {
            val filtered = remember(list, filter) {
                when (filter) {
                    1 -> list.filter { it.isPlaylist || it.uri == LIKED }
                    2 -> list.filter { ":show:" in it.uri }
                    3 -> list.filter { ":audiobook:" in it.uri }
                    4 -> list.filter { ":album:" in it.uri }
                    else -> list
                }
            }
            TvLibraryContent(
                entries = filtered,
                selectedFilter = filter,
                onFilter = { filter = it },
                onClick = { e -> if (e.folderUri.isNotEmpty()) folder = e else onOpen(e.page()) },
            )
        }
    }
}

@Composable
internal fun TvLibraryContent(
    entries: List<LibraryEntry>,
    selectedFilter: Int,
    onFilter: (Int) -> Unit,
    onClick: (LibraryEntry) -> Unit,
) {
    val first = remember { FocusRequester() }
    val chips = buildList {
        add(0 to stringResource(R.string.tv_tab_all))
        add(1 to stringResource(R.string.assisted_curation_search_filter_playlists))
        if (Features.PODCASTS) add(2 to stringResource(R.string.tv_tab_podcasts))
        if (!HideAudiobooksPref.on) add(3 to stringResource(R.string.tv_tab_audiobooks))
        add(4 to stringResource(R.string.assisted_curation_search_filter_albums))
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = TvSpace.start, vertical = 10.dp),
        ) {
            chips.forEach { (id, label) ->
                TvFilterChip(label = label, selected = selectedFilter == id) { onFilter(id) }
            }
        }
        LazyVerticalGrid(
            GridCells.Adaptive(132.dp),
            contentPadding = PaddingValues(horizontal = TvSpace.start, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            itemsIndexed(entries, key = { _, it -> it.uri.ifEmpty { it.folderUri.ifEmpty { it.spotifyId } } }) { i, e ->
                TvAlbumCard(
                    title = e.name,
                    subtitle = e.subtitle,
                    coverUrl = e.coverUri,
                    size = 132.dp,
                    round = ":artist:" in e.uri,
                    pinned = e.uri == LIKED,
                    modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                ) { onClick(e) }
            }
        }
    }
    LaunchedEffect(entries.isNotEmpty()) {
        if (entries.isNotEmpty()) runCatching { delay(80); first.requestFocus() }
    }
}

/** Lightweight persisted recent searches for TV (zero extra API call on opening Search). */
private object TvRecentSearches {
    private const val PREF = "tv_recent_searches"
    private const val KEY = "items"
    private const val MAX = 10

    data class Entry(val id: String, val title: String, val subtitle: String, val coverUrl: String, val kind: String)

    fun load(context: Context): List<Entry> {
        val raw = context.getSharedPreferences(PREF, 0).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                Entry(o.optString("id"), o.optString("title"), o.optString("sub"), o.optString("cover"), o.optString("kind"))
            }
        }.getOrDefault(emptyList())
    }

    fun add(context: Context, entry: Entry) {
        val current = load(context).filterNot { it.kind == entry.kind && it.id == entry.id && it.title == entry.title }
        val next = (listOf(entry) + current).take(MAX)
        val arr = JSONArray()
        next.forEach { e ->
            arr.put(JSONObject().put("id", e.id).put("title", e.title).put("sub", e.subtitle).put("cover", e.coverUrl).put("kind", e.kind))
        }
        context.getSharedPreferences(PREF, 0).edit().putString(KEY, arr.toString()).apply()
    }
}

/** Search: outlined pill bar + Recent Searches row + compact results grid. */
private object TvSearchCache {
    private const val KEEP = 20
    private const val FRESH_MS = 3 * 60_000L
    private val map = object : LinkedHashMap<String, Pair<Long, SearchResults>>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, SearchResults>>) = size > KEEP
    }
    @Synchronized fun get(q: String): SearchResults? =
        map[q.trim().lowercase()]?.takeIf { System.currentTimeMillis() - it.first < FRESH_MS }?.second
    @Synchronized fun put(q: String, r: SearchResults) {
        if (!r.isEmpty()) map[q.trim().lowercase()] = System.currentTimeMillis() to r
    }
}

@Composable
private fun TvSearch(onOpen: (TvPage) -> Unit, onPlayed: () -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var asked by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<SearchResults?>(null) }
    var failed by remember { mutableStateOf(false) }
    var recents by remember { mutableStateOf(TvRecentSearches.load(context)) }
    val field = remember { FocusRequester() }
    var barFocused by remember { mutableStateOf(false) }

    LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            asked = ""
            found = null
            failed = false
            return@LaunchedEffect
        }
        TvSearchCache.get(trimmed)?.let {
            found = it
            failed = false
            asked = trimmed
            return@LaunchedEffect
        }
        delay(180L)
        asked = trimmed
    }
    LaunchedEffect(asked) {
        if (asked.isBlank()) return@LaunchedEffect
        TvSearchCache.get(asked)?.let {
            found = it
            failed = false
            return@LaunchedEffect
        }
        failed = false
        found = null
        // Collect ALL emissions from searchEverything: fast songs arrive first, then artists/albums/playlists, then shows.
        Graph.api.searchEverything(asked).collect { r ->
            when (r) {
                is Response.Success -> {
                    found = r.data
                    TvSearchCache.put(asked, r.data)
                }
                is Response.Error -> if (found == null) failed = true
                else -> Unit
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { delay(80); field.requestFocus() } }

    Column(Modifier.fillMaxSize().padding(top = 10.dp)) {
        TvSearchBarField(
            query = query,
            onQuery = { query = it },
            onSubmit = { asked = query.trim() },
            onClear = { query = ""; asked = ""; found = null; failed = false },
            barFocused = barFocused,
            onFocused = { barFocused = it },
            focusRequester = field,
            modifier = Modifier.fillMaxWidth().padding(horizontal = TvSpace.start),
        )
        Spacer(Modifier.height(18.dp))
        val f = found
        when {
            failed -> Text(stringResource(R.string.search_failed), color = TvSubtle, fontSize = 15.sp, modifier = Modifier.padding(start = TvSpace.start))
            f == null -> TvRecentSearchesRow(recents) { r ->
                when (r.kind) {
                    "artist" -> onOpen(TvPage.Artist(r.id, r.title))
                    "album" -> onOpen(TvPage.Songs(LibraryEntry(r.id, r.title, r.subtitle, r.coverUrl, isPlaylist = false, uri = "spotify:album:${r.id}")))
                    "playlist" -> onOpen(TvPage.Songs(LibraryEntry(r.id, r.title, r.subtitle, r.coverUrl, isPlaylist = true, uri = r.id)))
                    "show", "audiobook" -> onOpen(TvPage.Show(r.id, r.title))
                    else -> { query = r.title; asked = r.title }
                }
            }
            f.isEmpty() -> Text(
                context.getString(R.string.assisted_curation_search_empty_view_no_result_title, asked),
                color = TvSubtle,
                fontSize = 15.sp,
                modifier = Modifier.padding(start = TvSpace.start),
            )
            else -> TvSearchResults(
                f = f,
                onOpen = { page ->
                    val entry = when (page) {
                        is TvPage.Artist -> {
                            val a = f.artists.firstOrNull { it.id == page.id }
                            TvRecentSearches.Entry(page.id, page.name, "", a?.coverUri.orEmpty(), "artist")
                        }
                        is TvPage.Songs -> TvRecentSearches.Entry(page.entry.uri, page.entry.name, page.entry.subtitle, page.entry.coverUri, if (page.entry.isPlaylist) "playlist" else "album")
                        is TvPage.Show -> {
                        val cover = f.shows.firstOrNull { it.id == page.id.substringAfterLast(':') }?.coverUri
                            ?: f.audiobooks.firstOrNull { it.id == page.id.substringAfterLast(':') }?.coverUri.orEmpty()
                        val kind = if (page.id.startsWith("spotify:audiobook:")) "audiobook" else "show"
                        TvRecentSearches.Entry(page.id, page.name, "", cover, kind)
                    }
                    }
                    TvRecentSearches.add(context, entry)
                    recents = TvRecentSearches.load(context)
                    onOpen(page)
                },
                onSong = { s -> play(s, null, listOf(s)); onPlayed() },
            )
        }
    }
}

@Composable
internal fun TvSearchBarField(
    query: String,
    onQuery: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    barFocused: Boolean,
    onFocused: (Boolean) -> Unit,
    focusRequester: FocusRequester = remember { FocusRequester() },
    modifier: Modifier = Modifier,
) {
    TextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.tv_what_do_you_want), color = TvSubtle, fontFamily = AppSans) },
        leadingIcon = {
            Icon(
                painterResource(R.drawable.ic_search_big),
                contentDescription = null,
                tint = if (barFocused) Color.White else TvSubtle,
                modifier = Modifier.size(20.dp),
            )
        },
        trailingIcon = if (query.isNotEmpty()) {
            {
                Icon(
                    painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.tv_clear_button),
                    tint = TvSubtle,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClear)
                        .padding(7.dp),
                )
            }
        } else null,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        shape = RoundedCornerShape(50),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = TvCard,
            unfocusedContainerColor = TvCard,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            cursorColor = TvAccent,
        ),
        modifier = modifier
            .tvConditionalBorder(barFocused, RoundedCornerShape(50), 2.dp, Color.White)
            .onFocusChanged { onFocused(it.isFocused) }
            .focusRequester(focusRequester),
    )
}

@Composable
private fun TvRecentSearchesRow(recents: List<TvRecentSearches.Entry>, onClick: (TvRecentSearches.Entry) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.tv_recent_searches),
            style = TvType.headlineSmall,
            color = Color.White,
            modifier = Modifier.padding(horizontal = TvSpace.start, vertical = 6.dp),
        )
        if (recents.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = TvSpace.start, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                itemsIndexed(recents, key = { i, r -> "$i:${r.kind}:${r.id}" }) { _, r ->
                    TvAlbumCard(
                        title = r.title,
                        subtitle = r.subtitle,
                        coverUrl = r.coverUrl,
                        size = 128.dp,
                        round = r.kind == "artist",
                    ) { onClick(r) }
                }
            }
        }
    }
}

private fun SearchResults.isEmpty() =
    songs.isEmpty() && albums.isEmpty() && artists.isEmpty() && playlists.isEmpty() &&
        (!Features.PODCASTS || (shows.isEmpty() && episodes.isEmpty())) &&
        (HideAudiobooksPref.on || audiobooks.isEmpty())

@Composable
internal fun TvSearchResults(
    f: SearchResults,
    initialFilter: Int = 0,
    onOpen: (TvPage) -> Unit,
    onSong: (SongsModel) -> Unit,
) {
    var filter by remember { mutableIntStateOf(initialFilter) }
    val chips = buildList {
        add(0 to stringResource(R.string.tv_tab_all))
        add(1 to stringResource(R.string.assisted_curation_search_filter_songs))
        add(2 to stringResource(R.string.assisted_curation_search_filter_artists))
        add(3 to stringResource(R.string.assisted_curation_search_filter_albums))
        add(4 to stringResource(R.string.assisted_curation_search_filter_playlists))
        if (Features.PODCASTS) add(5 to stringResource(R.string.assisted_curation_search_filter_podcasts))
        if (!HideAudiobooksPref.on) add(6 to stringResource(R.string.audiobooks_title))
    }
    val artists = remember(f.artists) { f.artists.filter { it.id.isNotBlank() } }
    val albums = remember(f.albums) { f.albums.filter { it.spotifyId.isNotBlank() } }
    val shows = remember(f.shows, Features.PODCASTS) { if (Features.PODCASTS) f.shows.filter { it.id.isNotBlank() } else emptyList() }
    val books = remember(f.audiobooks, HideAudiobooksPref.on) { if (!HideAudiobooksPref.on) f.audiobooks.filter { it.id.isNotBlank() } else emptyList() }

    Column(Modifier.fillMaxSize()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = TvSpace.start),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(bottom = 14.dp),
        ) {
            itemsIndexed(chips, key = { _, c -> c.first }) { _, (id, label) ->
                TvFilterChip(label = label, selected = filter == id) { filter = id }
            }
        }
        when (filter) {
            1 -> LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = TvSpace.start, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                itemsIndexed(f.songs, key = { i, s -> "$i:${s.url}" }) { _, s ->
                    TvSongRow(s, null) { onSong(s) }
                }
            }
            2 -> LazyVerticalGrid(
                GridCells.Adaptive(132.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = TvSpace.start, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                itemsIndexed(artists, key = { i, a -> "$i:${a.id}" }) { _, a ->
                    TvAlbumCard(a.name, "", a.coverUri, 128.dp, round = true) { onOpen(TvPage.Artist(a.id, a.name)) }
                }
            }
            3 -> LazyVerticalGrid(
                GridCells.Adaptive(136.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = TvSpace.start, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                itemsIndexed(albums, key = { i, a -> "$i:${a.spotifyId}" }) { _, a ->
                    TvAlbumCard(a.name, a.artists, a.coverUri, 136.dp) {
                        onOpen(TvPage.Songs(LibraryEntry(a.spotifyId, a.name, a.artists, a.coverUri, isPlaylist = false, uri = "spotify:album:${a.spotifyId}")))
                    }
                }
            }
            4 -> LazyVerticalGrid(
                GridCells.Adaptive(136.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = TvSpace.start, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                itemsIndexed(f.playlists, key = { i, e -> "$i:${e.uri}" }) { _, e ->
                    TvAlbumCard(e.name, e.subtitle, e.coverUri, 136.dp) { onOpen(TvPage.Songs(e)) }
                }
            }
            5 -> LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = TvSpace.start, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(shows, key = { i, sh -> "$i:${sh.id}" }) { _, sh ->
                    TvPodcastSpotlightCard(
                        item = HomeItem.Show(sh.id, sh.name, sh.coverUri, sh.publisher, isEpisode = false, uri = "spotify:show:${sh.id}", description = sh.description),
                        sectionKey = "search-pod",
                        onOpen = { onOpen(TvPage.Show("spotify:show:${sh.id}", sh.name)) },
                    )
                }
                if (f.episodes.isNotEmpty()) {
                    item("ep-head") { TvSectionTitle(stringResource(R.string.tv_tab_podcasts), Modifier) }
                    itemsIndexed(f.episodes, key = { i, e -> "ep-$i:${e.url}" }) { _, e ->
                        TvSongRow(e, null) { onSong(e) }
                    }
                }
            }
            6 -> LazyVerticalGrid(
                GridCells.Adaptive(136.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = TvSpace.start, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                itemsIndexed(books, key = { i, b -> "$i:${b.id}" }) { _, b ->
                    TvAlbumCard(b.name, b.publisher, b.coverUri, 136.dp) {
                        onOpen(TvPage.Show("spotify:audiobook:${b.id}", b.name))
                    }
                }
            }
            else -> LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                if (f.songs.isNotEmpty()) item("songs") {
                    Column(Modifier.padding(horizontal = TvSpace.start)) {
                        TvSectionTitle(stringResource(R.string.assisted_curation_search_filter_songs), Modifier)
                        val songs = f.songs.take(8)
                        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                            listOf(songs.take(4), songs.drop(4)).forEach { part ->
                                Column(Modifier.weight(1f)) { part.forEach { s -> TvSongRow(s, null) { onSong(s) } } }
                            }
                        }
                    }
                }
                if (artists.isNotEmpty()) item("artists") {
                    TvShelf(stringResource(R.string.assisted_curation_search_filter_artists)) {
                        itemsIndexed(artists, key = { i, a -> "$i:${a.id}" }) { _, a ->
                            TvAlbumCard(a.name, "", a.coverUri, 128.dp, round = true) { onOpen(TvPage.Artist(a.id, a.name)) }
                        }
                    }
                }
                if (albums.isNotEmpty()) item("albums") {
                    TvShelf(stringResource(R.string.assisted_curation_search_filter_albums)) {
                        itemsIndexed(albums, key = { i, a -> "$i:${a.spotifyId}" }) { _, a ->
                            TvAlbumCard(a.name, a.artists, a.coverUri, 136.dp) {
                                onOpen(TvPage.Songs(LibraryEntry(a.spotifyId, a.name, a.artists, a.coverUri, isPlaylist = false, uri = "spotify:album:${a.spotifyId}")))
                            }
                        }
                    }
                }
                if (f.playlists.isNotEmpty()) item("playlists") {
                    TvShelf(stringResource(R.string.assisted_curation_search_filter_playlists)) {
                        itemsIndexed(f.playlists, key = { i, e -> "$i:${e.uri}" }) { _, e ->
                            TvAlbumCard(e.name, e.subtitle, e.coverUri, 136.dp) { onOpen(TvPage.Songs(e)) }
                        }
                    }
                }
                if (shows.isNotEmpty()) item("shows") {
                    TvShelf(stringResource(R.string.assisted_curation_search_filter_podcasts)) {
                        itemsIndexed(shows, key = { i, sh -> "$i:${sh.id}" }) { _, sh ->
                            TvAlbumCard(sh.name, sh.publisher, sh.coverUri, 136.dp) { onOpen(TvPage.Show("spotify:show:${sh.id}", sh.name)) }
                        }
                    }
                }
                if (books.isNotEmpty()) item("audiobooks") {
                    TvShelf(stringResource(R.string.audiobooks_title)) {
                        itemsIndexed(books, key = { i, b -> "$i:${b.id}" }) { _, b ->
                            TvAlbumCard(b.name, b.publisher, b.coverUri, 136.dp) { onOpen(TvPage.Show("spotify:audiobook:${b.id}", b.name)) }
                        }
                    }
                }
            }
        }
    }
}

/** Playlist / Album / Liked Songs page styled after `playlist.png`. */
@Composable
private fun TvSongs(entry: LibraryEntry, onPlayed: () -> Unit) {
    val vm: PlayerViewModel = viewModel()
    var page by remember(entry) { mutableStateOf<ContextPageModel?>(null) }
    var failed by remember(entry) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(entry, attempt) {
        failed = false
        val id = entry.uri.substringAfterLast(':')
        val flow = when {
            entry.uri == LIKED -> Graph.api.getLikedPage()
            ":album:" in entry.uri -> Graph.api.getAlbumPage(id)
            else -> Graph.api.getPlaylistPage(id)
        }
        flow.collect { r ->
            when (r) {
                is Response.Success -> page = r.data
                is Response.Loading -> Unit
                else -> if (page == null) failed = true
            }
        }
    }
    val p = page
    when {
        failed && p == null -> TvRetry { attempt++ }
        p == null -> TvShelfSkeleton(rows = 2)
        else -> TvSongsPage(
            entry = entry,
            p = p,
            onPlay = { p.tracks.firstOrNull()?.let { vm.updateShuffleState(false); play(it, p.uri, p.tracks); onPlayed() } },
            onShuffle = { if (p.tracks.isNotEmpty()) { vm.updateShuffleState(true); play(p.tracks.random(), p.uri, p.tracks); onPlayed() } },
            onSong = { s -> play(s, p.uri, p.tracks); onPlayed() },
        )
    }
}

internal val TvDetailCover = 176.dp

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TvSongsPage(
    entry: LibraryEntry,
    p: ContextPageModel,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onSong: (SongsModel) -> Unit,
) {
    val cover = p.coverUri.ifBlank { entry.coverUri }
    val name = p.name.ifBlank { entry.name }
    val isAlbum = ":album:" in entry.uri || p.type == "album"
    val isLiked = entry.uri == LIKED || p.type == "liked"
    TvBackdrop(cover, name, Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxSize().padding(start = TvSpace.detailStart, end = TvSpace.start, top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(TvSpace.twoColumn),
        ) {
            val playFocus = remember { FocusRequester() }
            Column(Modifier.width(276.dp)) {
                val shape = RoundedCornerShape(TvSpace.coverCorner)
                if (isAlbum) {
                    TvAnimatedCover(
                        coverUrl = cover,
                        title = name,
                        artist = p.ownerName.ifBlank { entry.subtitle },
                        album = name,
                        playing = true,
                        modifier = Modifier.size(TvDetailCover).clip(shape),
                        shape = shape,
                    )
                } else {
                    TvCover(cover, Modifier.size(TvDetailCover), shape, seed = name)
                }
                Text(
                    name,
                    style = TvType.headlineLarge,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 18.dp),
                )
                val owner = p.ownerName.ifBlank { entry.subtitle }
                if (owner.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                        if (isLiked) {
                            TvCover(ProfileCache.imageUrl.orEmpty(), Modifier.size(20.dp), CircleShape, seed = owner)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(owner, style = TvType.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (p.tracks.isNotEmpty()) {
                    Text(
                        pluralStringResource(R.plurals.liked_songs_header_metadata_text, p.tracks.size, p.tracks.size),
                        style = TvType.bodySmall,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Spacer(Modifier.height(22.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_player_shuffle),
                        label = stringResource(R.string.immersive_shell_shuffle),
                        size = 44.dp,
                        tint = Color.White,
                        base = TvCard,
                        iconFraction = 0.46f,
                        onClick = onShuffle,
                    )
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_bc_play),
                        label = stringResource(R.string.immersive_player_play),
                        size = 54.dp,
                        tint = Color.Black,
                        base = TvAccent,
                        iconFraction = 0.56f,
                        modifier = Modifier.focusRequester(playFocus),
                        onClick = onPlay,
                    )
                }
            }
            val listState = rememberLazyListState()
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).focusRestorer().tvScrollbar(listState),
                contentPadding = PaddingValues(top = 4.dp, end = 14.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                itemsIndexed(p.tracks, key = { i, s -> "$i:${s.url}" }) { _, s ->
                    val liked = !isLiked && s.spotifyTrackId.isNotBlank() && SongPlayer.library["spotify:track:${s.spotifyTrackId}"] == true
                    TvSongRow(s, number = null, showLikedCheck = liked) { onSong(s) }
                }
            }
            LaunchedEffect(p.tracks.isNotEmpty()) {
                if (p.tracks.isNotEmpty()) runCatching { delay(80); playFocus.requestFocus() }
            }
        }
    }
}

@Composable
internal fun TvPillButton(
    icon: ImageVector,
    label: String,
    filled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) = TvActionPill(icon = icon, label = label, filledAccent = filled, modifier = modifier, onClick = onClick)

/** Track row matching Spotify TV (`playlist.png`): 46 dp cover, title, artist, optional liked tick & duration. */
@Composable
internal fun TvSongRow(
    s: SongsModel,
    number: Int?,
    showLikedCheck: Boolean = false,
    isCurrent: Boolean = false,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(if (focused) Color(0x33FFFFFF) else Color.Transparent, tween(120), label = "rowBg")
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .tvConditionalBorder(focused, RoundedCornerShape(6.dp), 1.5.dp, Color.White.copy(alpha = 0.7f))
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null) {
            Box(Modifier.width(30.dp), contentAlignment = Alignment.CenterStart) {
                if (focused) Icon(painterResource(R.drawable.ic_bc_play), null, tint = Color.White, modifier = Modifier.size(18.dp))
                else Text("$number", style = TvType.bodyMedium, color = TvSubtle)
            }
        } else {
            TvCover(s.coverUri, Modifier.size(46.dp), RoundedCornerShape(4.dp), seed = s.title)
        }
        Column(Modifier.weight(1f).padding(start = if (number == null) 12.dp else 4.dp)) {
            Text(
                s.title,
                style = TvType.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (isCurrent) TvAccent else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(s.singer, style = TvType.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (showLikedCheck) {
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = TvAccent,
                modifier = Modifier.padding(start = 10.dp).size(18.dp),
            )
        }
        if (s.durationMs > 0) {
            Text(
                formatMs(s.durationMs.toLong()),
                style = TvType.bodySmall,
                modifier = Modifier.padding(start = 14.dp),
            )
        }
    }
}

@Composable
internal fun TvRetry(onRetry: () -> Unit) {
    val focus = remember { FocusRequester() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        TvActionPill(Icons.Default.Refresh, stringResource(R.string.retry_button), filledAccent = true, modifier = Modifier.focusRequester(focus), onClick = onRetry)
    }
    LaunchedEffect(Unit) { runCatching { delay(80); focus.requestFocus() } }
}

private const val LIKED = "spotify:collection:tracks"

private fun LibraryEntry.opens() = ":playlist:" in uri || ":album:" in uri || ":artist:" in uri || uri == LIKED ||
    (Features.PODCASTS && (":show:" in uri || ":episode:" in uri)) ||
    (!HideAudiobooksPref.on && (":audiobook:" in uri || ":chapter:" in uri))

private fun LibraryEntry.page(): TvPage = when {
    ":artist:" in uri -> TvPage.Artist(uri.substringAfterLast(':'), name)
    ":show:" in uri || ":episode:" in uri || ":audiobook:" in uri || ":chapter:" in uri -> TvPage.Show(uri, name)
    else -> TvPage.Songs(this)
}

internal fun formatMs(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

private fun play(song: SongsModel, contextUri: String?, songs: List<SongsModel>) {
    SongPlayer.playSong(song.url, contextUri = contextUri, songs = songs)
    Graph.currentSongState.updateSongState(song.coverUri, song.title, song.singer, true, song.id, songs.indexOf(song).coerceAtLeast(0), song.album)
}
