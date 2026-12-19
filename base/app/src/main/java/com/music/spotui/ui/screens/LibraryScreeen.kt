package com.music.spotui.ui.screens

import com.music.spotui.ui.components.cappedPageWidth
import com.music.spotui.ui.theme.tone
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppAccent

import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import com.music.spotui.ui.components.SearchClearButton
import com.music.spotui.ui.components.pressable
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.music.spotui.data.api.Api
import com.music.spotui.data.api.LibraryEdits
import com.music.spotui.data.api.Response
import com.music.spotui.data.entity.AccountModel
import app.myspoti.engine.R
import com.music.spotui.data.entity.LibraryEntry
import com.music.spotui.data.local.LibraryOrder
import com.music.spotui.data.preferences.isLibraryGridView
import com.music.spotui.data.preferences.setLibraryGridView
import com.music.spotui.ui.components.Snackbar
import com.music.spotui.ui.navigation.Routes
import com.music.spotui.ui.navigation.albumRoute
import com.music.spotui.ui.navigation.artistRoute
import com.music.spotui.ui.navigation.playlistRoute
import com.music.spotui.ui.navigation.folderRoute
import com.music.spotui.ui.navigation.localAudiobookRoute
import com.music.spotui.ui.navigation.localPlaylistRoute
import com.music.spotui.ui.navigation.showRoute
import com.music.spotui.ui.theme.AppBackground
import com.music.spotui.ui.theme.AppPalette
import com.music.spotui.ui.viewmodel.LibraryViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(navController: NavController) {

    val libraryViewModel: LibraryViewModel = viewModel()
    val entries by libraryViewModel.entries.collectAsState()
    // The first lists of the library load in the background, ready before a tap.
    androidx.compose.runtime.LaunchedEffect((entries as? Response.Success)?.data?.take(8)?.map { it.spotifyId }) {
        val top = (entries as? Response.Success)?.data.orEmpty().take(8).mapNotNull { e ->
            when {
                e.isFolder || LibraryEdits.isPending(e.spotifyId) || e.spotifyId.startsWith(LOCAL_PLAYLIST_PREFIX) -> null
                e.spotifyId in setOf(Api.HomeCache.LOCAL_FILES_ID, Api.HomeCache.DOWNLOADS_ID, Api.HomeCache.EPISODES_ID, Api.HomeCache.NEW_EPISODES_ID) -> null
                e.spotifyId == Api.HomeCache.LIKED_SONGS_ID -> "liked" to ""
                e.isPlaylist -> "playlist" to e.spotifyId
                else -> "album" to e.spotifyId
            }
        }
        if (top.isNotEmpty()) ContextViewModel.prefetchSoon(top)
    }
    val account by libraryViewModel.account.collectAsState()
    var showAccount by remember { mutableStateOf(false) }
    val sidebar = com.music.spotui.ui.components.LocalSidebarController.current
    val context = LocalContext.current
    remember { com.music.spotui.data.api.ProfileCache.seed(context); true }
    androidx.compose.runtime.LaunchedEffect(Unit) { com.music.spotui.data.api.ProfileCache.ensure(context) }
    // View mode cycles Grid / List / Compact, persisted across runs.
    val viewMode = com.music.spotui.data.preferences.AudioauraFilterPrefs.libraryViewMode
    val gridView = viewMode == com.music.spotui.data.preferences.AudioauraFilterPrefs.LibraryViewMode.GRID
    val compactView = viewMode == com.music.spotui.data.preferences.AudioauraFilterPrefs.LibraryViewMode.COMPACT
    var showOverflow by remember { mutableStateOf(false) }
    var showSourceSheet by remember { mutableStateOf(false) }
    var searchActive by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var searchQuery by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    // The filter chips under the title; the chosen one is kept while the screen is open.
    var chip by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(com.music.spotui.data.local.LibraryChip.ALL) }

    if (showSourceSheet) {
        com.music.spotui.ui.components.SourceFilterBottomSheet { showSourceSheet = false }
    }

    if (showAccount) {
        AccountSheet(
            account = (account as? Response.Success)?.data ?: AccountModel(),
            navController = navController,
            onDismiss = { showAccount = false },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // The rows (and their header with them) capped at a readable width, centred, on wide
            // windows; the grid uses the whole width.
            .then(if (gridView) Modifier else Modifier.cappedPageWidth())
            .background(com.music.spotui.ui.theme.PageFill)
            .statusBarsPadding()
    ) {
        // Header: account avatar on the left (Spotify layout), title, then search & create (+).
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp, 12.dp, 16.dp, 8.dp)
        ) {
            val accData = (account as? Response.Success)?.data
            val avatarUrl = com.music.spotui.data.api.ProfileCache.imageUrl ?: accData?.imageUrl
            val avatarName = com.music.spotui.data.api.ProfileCache.name ?: accData?.name
            Box(
                modifier = Modifier
                    .padding(end = 12.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { if (sidebar != null) sidebar.open() else showAccount = true },
            ) {
                com.music.spotui.ui.components.ProfileAvatar(
                    url = avatarUrl,
                    name = avatarName,
                    size = 34.dp,
                )
            }
            Text(
                text = stringResource(R.string.navigationbar_musicappitems_yourlibrary_title),
                fontWeight = FontWeight.Bold,
                color = AppText,
                fontSize = 22.sp,
                // The title itself scrolls the list to its top in the official app
                // ("Appuyez pour faire défiler jusqu'en haut de la liste").
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { com.music.spotui.ui.navigation.TabReselect.emit(Routes.Library.route) },
            )
            var creating by remember { mutableStateOf(false) }
            if (creating) LibraryCreateSheet(navController, onDismiss = { creating = false }, onLibraryChanged = { libraryViewModel.load() })
            Icon(
                painter = painterResource(R.drawable.ic_search_big),
                contentDescription = stringResource(R.string.library_search_text_hint),
                tint = if (searchActive) Color(AppPalette.toArgb()) else AppText,
                modifier = Modifier.pressable(0.96f) {
                        searchActive = !searchActive
                        if (!searchActive) searchQuery = ""
                    }
                    .padding(end = 14.dp)
                    .size(22.dp),
            )
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = stringResource(R.string.create_playlist_content_description),
                tint = AppText,
                modifier = Modifier.pressable(0.96f) { creating = true }.padding(end = 8.dp).size(26.dp),
            )
            Box {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.content_description_context_menu),
                    tint = AppText,
                    modifier = Modifier.pressable(0.96f) { showOverflow = true }.size(24.dp),
                )
                androidx.compose.material3.DropdownMenu(
                    expanded = showOverflow,
                    onDismissRequest = { showOverflow = false },
                ) {
                    val radioTabVisible = com.music.spotui.data.preferences.AudioauraFilterPrefs.showLiveRadioTab
                    androidx.compose.material3.DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.aa_live_radio_tab_title),
                                color = AppText,
                            )
                        },
                        trailingIcon = {
                            if (radioTabVisible) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = AppAccent, modifier = Modifier.size(18.dp))
                            }
                        },
                        onClick = {
                            showOverflow = false
                            com.music.spotui.data.preferences.AudioauraFilterPrefs.setShowLiveRadioTab(context, !radioTabVisible)
                        },
                    )
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(stringResource(R.string.aa_filter_sources_title), color = AppText) },
                        onClick = {
                            showOverflow = false
                            showSourceSheet = true
                        },
                    )
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(stringResource(R.string.settings_title), color = AppText) },
                        onClick = {
                            showOverflow = false
                            navController.navigate(Routes.Settings.route)
                        },
                    )
                }
            }
        }

        LibraryChipRow(
            chosen = chip,
            onOpenFilters = { showSourceSheet = true },
            onClear = {
                chip = com.music.spotui.data.local.LibraryChip.ALL
                com.music.spotui.data.preferences.AudioauraFilterPrefs.resetSourceFilters(context)
            },
            onTap = { chip = com.music.spotui.data.local.LibraryChips.toggle(chip, it) },
        )
        LibraryOrder.version
        val activeSort = LibraryOrder.sortFor(chip)

        // Sort + view switcher cycling Grid / List / Compact.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp, 0.dp, 16.dp, 4.dp)
        ) {
            var sorting by remember { mutableStateOf(false) }
            if (sorting) LibrarySortSheet(chip = chip, onDismiss = { sorting = false })
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.pressable(0.96f) { sorting = true }.padding(vertical = 4.dp),
            ) {
                Icon(Icons.Default.SwapVert, contentDescription = null, tint = AppText, modifier = Modifier.size(18.dp))
                Text(stringResource(sortLabel(activeSort)), color = AppText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 6.dp))
            }
            Spacer(modifier = Modifier.weight(1f))
            val viewLabel = when (viewMode) {
                com.music.spotui.data.preferences.AudioauraFilterPrefs.LibraryViewMode.GRID -> stringResource(R.string.grid_view)
                com.music.spotui.data.preferences.AudioauraFilterPrefs.LibraryViewMode.LIST -> stringResource(R.string.list_view)
                com.music.spotui.data.preferences.AudioauraFilterPrefs.LibraryViewMode.COMPACT -> stringResource(R.string.aa_view_compact)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(com.music.spotui.ui.theme.AppSurfaceElevated)
                    .pressable(0.96f) { com.music.spotui.data.preferences.AudioauraFilterPrefs.cycleLibraryViewMode(context) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Icon(
                    painter = painterResource(if (gridView) R.drawable.ic_view_grid else R.drawable.ic_view_list),
                    contentDescription = viewLabel,
                    tint = AppText,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = when (viewMode) {
                        com.music.spotui.data.preferences.AudioauraFilterPrefs.LibraryViewMode.GRID -> "Grid"
                        com.music.spotui.data.preferences.AudioauraFilterPrefs.LibraryViewMode.LIST -> "List"
                        com.music.spotui.data.preferences.AudioauraFilterPrefs.LibraryViewMode.COMPACT -> "Compact"
                    },
                    color = AppMuted,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 5.dp),
                )
            }
        }

        com.music.spotui.ui.components.YouTubeSignInPrompt()

        AnimatedVisibility(visible = searchActive) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp, 0.dp, 16.dp, 6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(tone(0xFF252525))
                    .padding(horizontal = 12.dp),
            ) {
                Icon(painterResource(R.drawable.ic_search_big), contentDescription = null, tint = Color(0xFF888888), modifier = Modifier.size(18.dp))
                val searchFocus = remember { FocusRequester() }
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    textStyle = androidx.compose.material3.LocalTextStyle.current.copy(color = AppText, fontSize = 15.sp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(8.dp, 10.dp)
                        .focusRequester(searchFocus),
                    decorationBox = { inner ->
                        Box {
                            if (searchQuery.isEmpty()) Text(stringResource(R.string.navigationbar_musicappitems_search_title), color = Color(0xFF888888), fontSize = 15.sp)
                            inner()
                        }
                    },
                )
                if (searchQuery.isNotEmpty()) SearchClearButton(searchFocus, Color(0xFF888888)) { searchQuery = "" }
            }
        }

        val followedArtists by libraryViewModel.followedArtists.collectAsState()
        val showsLoad by libraryViewModel.followedShows.collectAsState()
        val localBooks by libraryViewModel.localAudiobooks.collectAsState()
        val followedShows = (showsLoad as? Response.Success)?.data.orEmpty()
        val podcastsShown = com.music.spotui.data.api.Features.PODCASTS
        androidx.compose.runtime.LaunchedEffect(podcastsShown, chip) {
            if (!com.music.spotui.data.local.LibraryChips.supported(chip, podcastsShown)) chip = com.music.spotui.data.local.LibraryChip.ALL
            else if (podcastsShown && chip == com.music.spotui.data.local.LibraryChip.PODCASTS) libraryViewModel.loadFollowedShows()
            else if (chip == com.music.spotui.data.local.LibraryChip.AUDIOBOOKS) {
                libraryViewModel.loadFollowedShows()
                libraryViewModel.loadLocalAudiobooks()
            }
        }
        val refreshing by libraryViewModel.refreshing.collectAsState()
        when (entries) {
            is Response.Loading -> LibrarySkeleton(PaddingValues(0.dp))
            // Offline / error: the pinned folders (Local Files, Downloaded) stay reachable.
            else -> androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = { libraryViewModel.refresh() },
                modifier = Modifier.fillMaxSize(),
            ) {
                val localName = stringResource(R.string.local_files_title)
                val downloadsName = stringResource(R.string.collection_downloaded)
                val localSubtitle = stringResource(R.string.assisted_curation_search_playlist) + " • " + stringResource(R.string.local_playlist_subtitle)
                val hasDownloads = com.music.spotui.data.offline.OfflineStore.tracks.isNotEmpty() ||
                    com.music.spotui.data.offline.OfflineDownloader.requests.isNotEmpty()
                val likedName = stringResource(R.string.collection_liked_songs_title)
                // Liked Songs, Local Files and Downloaded stay on top; the rest follows the
                // chosen sort. "Récents" is not here: it lives on the profile panel, as in the
                // official app (it is the account's history, not a library folder).
                val radioInLibrary = com.music.spotui.radio.RadioFeaturePref.showInLibrary
                val radioName = stringResource(R.string.live_radio_title)
                val newEpisodesPinned = podcastsShown && com.music.spotui.data.preferences.NewEpisodesPinPref.pinned
                val newEpisodesTitle = stringResource(R.string.new_episodes_title)
                val newEpisodesSubtitle = stringResource(R.string.new_episodes_subtitle)
                val showsWithPin = followedShows.map {
                    if (it.spotifyId == Api.HomeCache.NEW_EPISODES_ID) it.copy(pinned = newEpisodesPinned) else it
                }
                val rootPinned = ((entries as? Response.Success)?.data ?: emptyList())
                    .indexOfFirst { it.spotifyId == Api.HomeCache.LIKED_SONGS_ID } + (if (com.music.spotui.data.preferences.LocalFilesPref.shown) 2 else 1) + (if (hasDownloads) 1 else 0) + (if (radioInLibrary) 1 else 0) + (if (newEpisodesPinned) 1 else 0)
                val allEntries = ((entries as? Response.Success)?.data ?: emptyList()).map {
                    if (it.spotifyId == Api.HomeCache.LIKED_SONGS_ID) it.copy(name = likedName, subtitle = "") else it
                }.let { list ->
                    // "Local Files" pinned right under Liked Songs, as in the official app.
                    val local = com.music.spotui.data.entity.LibraryEntry(
                        spotifyId = Api.HomeCache.LOCAL_FILES_ID, name = localName, subtitle = "",
                        coverUri = "android.resource://${LocalContext.current.packageName}/drawable/local_files_cover", isPlaylist = true,
                    )
                    // Live Radio shortcut row, controlled independently by RadioFeaturePref.showInLibrary.
                    val radio = com.music.spotui.data.entity.LibraryEntry(
                        spotifyId = com.music.spotui.radio.RadioFeaturePref.LIBRARY_ENTRY_ID, name = radioName, subtitle = "",
                        coverUri = "android.resource://${LocalContext.current.packageName}/drawable/live_radio_cover", isPlaylist = true,
                    )
                    // "Downloaded" right after it, once something was downloaded.
                    val downloads = com.music.spotui.data.entity.LibraryEntry(
                        spotifyId = Api.HomeCache.DOWNLOADS_ID, name = downloadsName, subtitle = "", coverUri = "", isPlaylist = true,
                    )
                    // "New episodes" pinned at the top of Your Library when toggled on from Podcasts or Settings.
                    val newEpisodes = com.music.spotui.data.entity.LibraryEntry(
                        spotifyId = Api.HomeCache.NEW_EPISODES_ID, name = newEpisodesTitle, subtitle = newEpisodesSubtitle,
                        coverUri = showsWithPin.firstOrNull { it.spotifyId == Api.HomeCache.NEW_EPISODES_ID }?.coverUri.orEmpty(),
                        isPlaylist = true, pinned = true,
                    )
                    val at = list.indexOfFirst { it.spotifyId == Api.HomeCache.LIKED_SONGS_ID } + 1
                    // Then the phone's own playlists (files of this phone, not on Spotify).
                    val localLists = com.music.spotui.data.local.LocalPlaylists.list().map { p ->
                        com.music.spotui.data.entity.LibraryEntry(
                            spotifyId = LOCAL_PLAYLIST_PREFIX + p.id, name = p.name,
                            subtitle = localSubtitle, coverUri = "", isPlaylist = true,
                        )
                    }
                    list.take(at) + (if (com.music.spotui.data.preferences.LocalFilesPref.shown) listOf(local) else emptyList()) + (if (radioInLibrary) listOf(radio) else emptyList()) +
                        (if (hasDownloads) listOf(downloads) else emptyList()) + (if (newEpisodesPinned) listOf(newEpisodes) else emptyList()) + localLists + list.drop(at)
                }
                val audiobookRecents = LinkedHashMap<String, Long>()
                val localAudiobookEntries = localBooks.map { book ->
                    val entryKey = com.music.spotui.data.local.LibraryChips.LOCAL_AUDIOBOOK_PREFIX + book.id
                    val prog = com.music.spotui.data.local.LocalAudiobookProgress.get(book.id)
                    if (prog != null && prog.updatedAt > 0L) audiobookRecents[entryKey] = prog.updatedAt
                    val progressNote = when {
                        prog == null -> ""
                        prog.finished -> " • " + stringResource(R.string.local_audiobook_finished)
                        prog.positionMs > 0L -> {
                            val totalMs = book.totalDurationMs.takeIf { it > 0L } ?: prog.durationMs
                            val pct = if (totalMs > 0L) ((prog.positionMs.toFloat() / totalMs) * 100f).toInt().coerceIn(0, 100) else 0
                            " • $pct%"
                        }
                        else -> ""
                    }
                    com.music.spotui.data.entity.LibraryEntry(
                        spotifyId = entryKey,
                        name = book.title,
                        subtitle = book.author + progressNote,
                        coverUri = book.artUri.toString(),
                        isPlaylist = false,
                        uri = com.music.spotui.data.local.LocalAudiobookProgress.CONTEXT_PREFIX + book.id,
                        artists = book.author,
                    )
                }
                val spotifyAudiobookEntries = (showsWithPin + allEntries)
                    .filter { com.music.spotui.data.local.LibraryChips.isAudiobook(it) && !it.spotifyId.startsWith(com.music.spotui.data.local.LibraryChips.LOCAL_AUDIOBOOK_PREFIX) }
                    .distinctBy { it.uri.ifBlank { it.spotifyId } }
                    .map { entry ->
                        val prog = com.music.spotui.data.local.LocalAudiobookProgress.get(
                            com.music.spotui.data.local.LocalAudiobookProgress.spotifyBookId(entry.uri.ifBlank { entry.spotifyId }),
                        )
                        if (prog != null && prog.updatedAt > 0L) audiobookRecents[LibraryOrder.key(entry)] = prog.updatedAt
                        val progressNote = when {
                            prog == null -> ""
                            prog.finished -> " • " + stringResource(R.string.local_audiobook_finished)
                            prog.durationMs > 0L && prog.positionMs > 0L -> {
                                val pct = ((prog.positionMs.toFloat() / prog.durationMs) * 100f).toInt().coerceIn(0, 100)
                                " • $pct%"
                            }
                            else -> ""
                        }
                        if (progressNote.isNotEmpty() && !entry.subtitle.endsWith(progressNote)) {
                            entry.copy(subtitle = entry.subtitle + progressNote)
                        } else entry
                    }
                val unifiedAudiobooks = spotifyAudiobookEntries + localAudiobookEntries

                val radioFavoriteEntries = (com.music.spotui.radio.RadioFavoritesStore.list() +
                    com.music.spotui.radio.RadioCustomStreams.list())
                    .distinctBy { it.stationUuid }
                    .map { st ->
                        val isYtLive = st.isYouTubeLive
                        com.music.spotui.data.entity.LibraryEntry(
                            spotifyId = if (isYtLive) st.stationUuid else "radio:${st.stationUuid}",
                            name = st.name,
                            subtitle = com.music.spotui.radio.ui.stationSubtitle(st),
                            coverUri = st.favicon,
                            isPlaylist = false,
                            uri = if (isYtLive) com.music.spotui.radio.YouTubeLiveStations.canonicalUri(st.youtubeVideoId)
                            else "audioaura:radio:${st.stationUuid}",
                            artists = if (isYtLive) st.channelName else st.country,
                        )
                    }
                // Read through the name, which redraws the screen once the account is known.
                val myId = com.music.spotui.data.api.ProfileCache.name?.let { com.music.spotui.data.api.ProfileCache.id }
                val (rawChipEntries, chipArtists) = com.music.spotui.data.local.LibraryChips.apply(
                    chip, allEntries, followedArtists,
                    setOf(Api.HomeCache.LIKED_SONGS_ID, Api.HomeCache.LOCAL_FILES_ID, Api.HomeCache.DOWNLOADS_ID,
                        com.music.spotui.radio.RadioFeaturePref.LIBRARY_ENTRY_ID),
                    myId, showsWithPin, setOf(Api.HomeCache.EPISODES_ID, Api.HomeCache.NEW_EPISODES_ID), podcastsShown,
                    audiobooks = unifiedAudiobooks,
                    radioEntries = radioFavoriteEntries,
                )
                val sourceFilteredEntries = rawChipEntries.filter { entry ->
                    val isLocal = entry.spotifyId == Api.HomeCache.LOCAL_FILES_ID ||
                        entry.spotifyId.startsWith(LOCAL_PLAYLIST_PREFIX) ||
                        entry.spotifyId.startsWith(com.music.spotui.data.local.LibraryChips.LOCAL_AUDIOBOOK_PREFIX)
                    val isDownloaded = entry.spotifyId == Api.HomeCache.DOWNLOADS_ID ||
                        com.music.spotui.data.offline.OfflineCollections.collections.containsKey(entry.uri)
                    val isRadioItem = com.music.spotui.data.local.LibraryChips.isRadio(entry)
                    val src = when {
                        isLocal -> com.music.spotui.data.preferences.AudioauraFilterPrefs.MediaSource.LOCAL
                        isRadioItem -> com.music.spotui.data.preferences.AudioauraFilterPrefs.MediaSource.RADIO
                        entry.uri.startsWith("audioaura:yt:") || entry.uri.startsWith("youtube:") ->
                            com.music.spotui.data.preferences.AudioauraFilterPrefs.MediaSource.YOUTUBE
                        else -> com.music.spotui.data.preferences.AudioauraFilterPrefs.MediaSource.SPOTIFY
                    }
                    com.music.spotui.data.preferences.AudioauraFilterPrefs.allows(
                        source = src,
                        isOfflineOrDownloaded = isLocal || isDownloaded,
                    )
                }
                val sortedChipEntries = LibraryOrder.arrange(
                    entries = sourceFilteredEntries,
                    sort = activeSort,
                    saved = LibraryOrder.custom(LibraryOrder.ROOT),
                    pinned = if (chip == com.music.spotui.data.local.LibraryChip.ALL && !com.music.spotui.data.preferences.AudioauraFilterPrefs.hasActiveSourceFilter) rootPinned else 0,
                    recentsByKey = if (chip == com.music.spotui.data.local.LibraryChip.AUDIOBOOKS) audiobookRecents else emptyMap(),
                )
                val filteredEntries = if (searchQuery.isBlank()) sortedChipEntries
                    else sortedChipEntries.filter {
                        it.name.contains(searchQuery, ignoreCase = true) ||
                        it.subtitle.contains(searchQuery, ignoreCase = true) ||
                        it.artists.contains(searchQuery, ignoreCase = true)
                    }
                val filteredArtists = if (com.music.spotui.data.preferences.AudioauraFilterPrefs.offlineOnly ||
                    !com.music.spotui.data.preferences.AudioauraFilterPrefs.showSpotify
                ) emptyList() else LibraryOrder.arrangeArtists(chipArtists, activeSort).let { sorted ->
                    if (searchQuery.isBlank()) sorted else sorted.filter { it.name.contains(searchQuery, ignoreCase = true) }
                }
                // Moving rows only makes sense on the whole list.
                val movable = searchQuery.isBlank() && chip == com.music.spotui.data.local.LibraryChip.ALL && !com.music.spotui.data.preferences.AudioauraFilterPrefs.hasActiveSourceFilter
                val podcasts = chip == com.music.spotui.data.local.LibraryChip.PODCASTS
                val audiobooksChip = chip == com.music.spotui.data.local.LibraryChip.AUDIOBOOKS
                val radioChip = chip == com.music.spotui.data.local.LibraryChip.RADIO
                val showRadioEmpty = radioChip && filteredEntries.isEmpty() && searchQuery.isBlank() && !com.music.spotui.data.preferences.AudioauraFilterPrefs.hasActiveSourceFilter
                val chipNote = when {
                    filteredEntries.isEmpty() && filteredArtists.isEmpty() && com.music.spotui.data.preferences.AudioauraFilterPrefs.hasActiveSourceFilter ->
                        stringResource(R.string.aa_filter_empty)
                    showRadioEmpty ->
                        stringResource(R.string.live_radio_subtitle)
                    audiobooksChip && filteredEntries.isEmpty() && searchQuery.isBlank() && showsLoad !is Response.Loading ->
                        stringResource(R.string.library_audiobooks_empty)
                    !podcasts -> null
                    showsLoad is Response.Error -> stringResource(R.string.library_podcasts_error)
                    showsLoad is Response.Success && showsWithPin.isEmpty() && searchQuery.isBlank() -> stringResource(R.string.library_podcasts_empty)
                    else -> null
                }
                val chipRetry: (() -> Unit)? = when {
                    podcasts && showsLoad is Response.Error -> { { libraryViewModel.loadFollowedShows() } }
                    showRadioEmpty -> { { navController.navigate(Routes.LiveRadio.route) } }
                    else -> null
                }
                val chipActionLabel = if (showRadioEmpty) R.string.aa_settings_open_live_radio else R.string.home_retry
                if ((podcasts || (audiobooksChip && localAudiobookEntries.isEmpty())) && showsLoad is Response.Loading) LibrarySkeleton(PaddingValues(0.dp))
                else if (gridView) LibraryGridScreen(PaddingValues(0.dp), filteredEntries, filteredArtists, navController,
                    reorderLevel = if (movable) LibraryOrder.ROOT else null, pinned = rootPinned,
                    onChanged = { libraryViewModel.load() }, note = chipNote, onRetry = chipRetry, actionLabel = chipActionLabel)
                else SumUpLibraryScreen(PaddingValues(0.dp), filteredEntries, filteredArtists, navController,
                    reorderLevel = if (movable) LibraryOrder.ROOT else null, pinned = rootPinned,
                    onChanged = { libraryViewModel.load() }, note = chipNote, onRetry = chipRetry, actionLabel = chipActionLabel, compact = compactView)
                if (entries !is Response.Success) Box(modifier = Modifier.padding(20.dp, 100.dp)) { Snackbar(showMessage = stringResource(R.string.library_error)) }
            }
        }
    }
}

/** Single horizontal scrollable pill row: [sliders] + optional [×] + Playlists, Albums, Podcasts, Audiobooks, Radio. */
@Composable
private fun LibraryChipRow(
    chosen: com.music.spotui.data.local.LibraryChip,
    onOpenFilters: () -> Unit,
    onClear: () -> Unit,
    onTap: (com.music.spotui.data.local.LibraryChip) -> Unit,
) {
    // Keep Library's Radio pill available whenever Radio source is enabled so saved stations
    // remain reachable even when the Live Radio bottom tab is hidden.
    val radioVisible = com.music.spotui.data.preferences.AudioauraFilterPrefs.showRadio
    val chips = buildList {
        add(com.music.spotui.data.local.LibraryChip.PLAYLISTS to R.string.library_chip_playlists)
        add(com.music.spotui.data.local.LibraryChip.ALBUMS to R.string.library_chip_albums)
        if (com.music.spotui.data.api.Features.PODCASTS) add(com.music.spotui.data.local.LibraryChip.PODCASTS to R.string.library_chip_podcasts)
        add(com.music.spotui.data.local.LibraryChip.AUDIOBOOKS to R.string.library_chip_audiobooks)
        if (radioVisible) add(com.music.spotui.data.local.LibraryChip.RADIO to R.string.aa_filter_radio)
    }
    val hasActive = chosen != com.music.spotui.data.local.LibraryChip.ALL ||
        com.music.spotui.data.preferences.AudioauraFilterPrefs.hasActiveSourceFilter
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(androidx.compose.foundation.rememberScrollState())
            .padding(16.dp, 0.dp, 16.dp, 6.dp),
    ) {
        com.music.spotui.ui.components.SourceFilterButton(onClick = onOpenFilters)
        val glass = com.music.spotui.data.preferences.AudioauraThemePref.isLiquidGlassActive
        if (hasActive) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(32.dp)
                    .then(
                        if (glass) with(com.music.spotui.ui.components.LiquidGlassNavHolder) {
                            Modifier.clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.09f))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        } else Modifier.clip(CircleShape).background(tone(0xFF2A2A2A)),
                    )
                    .clickable(onClick = onClear),
            ) {
                Icon(
                    imageVector = androidx.compose.material.icons.Icons.Default.Close,
                    contentDescription = stringResource(R.string.aa_filter_clear),
                    tint = if (glass) Color.White else AppText,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        for ((chip, label) in chips) {
            val on = chip == chosen
            Text(
                stringResource(label),
                color = when {
                    glass && on -> Color.White
                    glass -> Color.White.copy(alpha = 0.86f)
                    on -> com.music.spotui.ui.theme.AppOnAccent
                    else -> AppText
                },
                fontSize = 13.sp,
                fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .then(
                        if (glass) Modifier.background(
                            brush = androidx.compose.ui.graphics.Brush.linearGradient(
                                if (on) listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.14f))
                                else listOf(Color.White.copy(alpha = 0.09f), Color.White.copy(alpha = 0.07f)),
                            ),
                            shape = RoundedCornerShape(50),
                        ).border(1.dp, Color.White.copy(alpha = if (on) 0.42f else 0.14f), RoundedCornerShape(50))
                        else Modifier.background(if (on) com.music.spotui.ui.theme.AppAccent else tone(0xFF2A2A2A)),
                    )
                    .clickable { onTap(chip) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun AccountAvatar(url: String, size: androidx.compose.ui.unit.Dp) {
    GlideImage(
        modifier = Modifier.size(size).clip(CircleShape),
        model = url,
        contentScale = ContentScale.Crop,
        contentDescription = ""
    )
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun SumUpLibraryScreen(
    padding: PaddingValues,
    entries: List<LibraryEntry>,
    followedArtists: List<com.music.spotui.data.entity.ArtistsModel>,
    navController: NavController,
    /** The library level whose order a long press then a drag changes; null: no moving. */
    reorderLevel: String? = null,
    /** Entries at the top that never move (Liked Songs, Local Files, Downloaded). */
    pinned: Int = 0,
    /** A pin, move or delete changed the library: load it again. */
    onChanged: () -> Unit = {},
    /** Said under the rows, in place of "Your Library is empty" (a chip with nothing of its own). */
    note: String? = null,
    /** With [note]: it tells a failure, and offers to try again. */
    onRetry: (() -> Unit)? = null,
    actionLabel: Int = R.string.home_retry,
    compact: Boolean = false,
) {
    var itemMenu by remember { mutableStateOf<LibraryEntry?>(null) }
    itemMenu?.let { LibraryItemSheet(it, onDismiss = { itemMenu = null }, onChanged = onChanged) }
    if (entries.isEmpty() && followedArtists.isEmpty() && note == null) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
        ) {
            Text(
                text = stringResource(R.string.library_empty),
                color = AppMuted,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        return
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // Re-tap on the Library tab (or on the "Bibliothèque" title): animated scroll back to
    // the top of the rows already loaded, exactly like the official app.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        com.music.spotui.ui.navigation.TabReselect.library.collect {
            if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) {
                listState.animateScrollToItem(0)
            }
        }
    }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    // The rows as shown, moved live under the finger; saved when the finger lifts.
    // One state for the screen's life: the drag gestures hold on to it.
    var rows by remember { mutableStateOf(entries.distinctBy { LibraryOrder.key(it) }) }
    var dragKey by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(0f) }
    val level by androidx.compose.runtime.rememberUpdatedState(reorderLevel)
    val fixed by androidx.compose.runtime.rememberUpdatedState(pinned)
    androidx.compose.runtime.LaunchedEffect(entries) {
        if (dragKey == null) rows = entries.distinctBy { LibraryOrder.key(it) }
    }

    // Moves the dragged row to the row its centre is over (pinned rows excluded).
    fun follow() {
        val key = dragKey ?: return
        val info = listState.layoutInfo.visibleItemsInfo
        val dragged = info.firstOrNull { it.key == key } ?: return
        val centre = dragged.offset + dragOffset + dragged.size / 2f
        val target = info.firstOrNull { it.key != key && it.key is String && centre.toInt() in it.offset until it.offset + it.size } ?: return
        val from = rows.indexOfFirst { LibraryOrder.key(it) == key }
        val to = rows.indexOfFirst { LibraryOrder.key(it) == target.key }
        if (from < fixed || to < fixed || from < 0 || to < 0) return
        // Keeps the list still when the first visible row is involved.
        if (listState.firstVisibleItemIndex == from || listState.firstVisibleItemIndex == to)
            listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        rows = rows.toMutableList().apply { add(to, removeAt(from)) }
        dragOffset += dragged.offset - target.offset
    }

    fun finish() {
        val at = level
        if (dragKey != null && at != null) LibraryOrder.saveCustom(at, rows.drop(fixed).map { LibraryOrder.key(it) })
        dragKey = null
        dragOffset = 0f
    }

    // Near the top or bottom edge, the list scrolls by itself while a row is dragged.
    androidx.compose.runtime.LaunchedEffect(dragKey) {
        if (dragKey == null) return@LaunchedEffect
        val edge = with(density) { 72.dp.toPx() }
        while (dragKey != null) {
            val info = listState.layoutInfo
            val dragged = info.visibleItemsInfo.firstOrNull { it.key == dragKey }
            if (dragged != null) {
                val top = dragged.offset + dragOffset
                val bottom = top + dragged.size
                val speed = when {
                    bottom > info.viewportEndOffset - edge -> 18f
                    top < info.viewportStartOffset + edge -> -18f
                    else -> 0f
                }
                if (speed != 0f) {
                    val moved = listState.scrollBy(speed)
                    dragOffset += moved
                    follow()
                }
            }
            androidx.compose.runtime.withFrameNanos { }
        }
    }

    Box(Modifier.fillMaxSize().padding(padding)) {
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(top = 10.dp, bottom = com.music.spotui.ui.components.bottomBarsSpace()),
        modifier = Modifier
            .fillMaxSize()
            // Rows capped at a readable width, centred, on wide windows (they ran 1800 dp long);
            // the grid layout keeps the whole width.
            .cappedPageWidth()
            .background(com.music.spotui.ui.theme.PageFill)
    ) {
        itemsIndexed(rows, key = { _, e -> LibraryOrder.key(e) }) { index, entry ->
            val key = LibraryOrder.key(entry)
            val dragged = dragKey == key
            val movable = reorderLevel != null && index >= pinned
            val hasMenu = libraryEntryHasMenu(entry)
            Row(
                horizontalArrangement = Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    // Same modifier chain while dragging: changing its shape would rebuild the
                    // gesture detector below and cancel the drag as soon as it starts.
                    .animateItem(fadeInSpec = null, fadeOutSpec = null,
                        placementSpec = if (dragged) null else androidx.compose.animation.core.spring(
                            stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow,
                            visibilityThreshold = androidx.compose.ui.unit.IntOffset.VisibilityThreshold))
                    .zIndex(if (dragged) 1f else 0f)
                    .graphicsLayer {
                        translationY = if (dragged) dragOffset else 0f
                        if (dragged) { scaleX = 1.03f; scaleY = 1.03f }
                    }
                    .background(if (dragged) tone(0xFF2A2A2A) else Color.Transparent, RoundedCornerShape(8.dp))
                    .pressable(0.96f, onPressHint = { prefetchLibraryEntry(entry) }) { openLibraryEntry(entry, navController) }
                    // Inside the clickable, so a long press that ends without moving opens nothing.
                    .then(if (!movable) Modifier else Modifier.pointerInput(key) {
                        try { detectDragGesturesAfterLongPress(
                            onDragStart = {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                dragKey = key
                                dragOffset = 0f
                            },
                            onDrag = { change, amount -> change.consume(); dragOffset += amount.y; follow() },
                            onDragEnd = { finish() },
                            onDragCancel = { finish() },
                        ) } finally { if (dragKey == key) finish() }
                    })
                    .fillMaxWidth()
                    // The ⋮'s 48 dp touch square reaches 6 dp further than its old 36 dp circle:
                    // the end padding gives them back, the glyph stays 26 dp from the edge.
                    .padding(start = 20.dp, end = if (hasMenu) 14.dp else 20.dp, top = if (compact) 3.dp else 6.dp, bottom = if (compact) 3.dp else 6.dp)
            ) {
                LibraryEntryCover(entry, Modifier
                    .size(if (compact) 36.dp else 55.dp)
                    .clip(RoundedCornerShape(if (entry.isPlaylist) 6.dp else 4.dp)),
                )
                Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(text = entry.name, color = AppText, fontSize = if (compact) 13.5.sp else 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (entry.pinned) Icon(Icons.Default.PushPin, null, tint = com.music.spotui.ui.theme.AppAccent,
                            modifier = Modifier.size(12.dp))
                        val badgeKind = when {
                            entry.uri.startsWith(com.music.spotui.radio.YouTubeLiveStations.STREAM_URI_PREFIX) ||
                                entry.spotifyId.startsWith(com.music.spotui.radio.YouTubeLiveStations.ID_PREFIX) ->
                                com.music.spotui.ui.components.BadgeKind.YT_LIVE
                            com.music.spotui.data.local.LibraryChips.isRadio(entry) -> com.music.spotui.ui.components.BadgeKind.LIVE_RADIO
                            entry.spotifyId == Api.HomeCache.LOCAL_FILES_ID ||
                                entry.spotifyId.startsWith(LOCAL_PLAYLIST_PREFIX) ||
                                entry.spotifyId.startsWith(com.music.spotui.data.local.LibraryChips.LOCAL_AUDIOBOOK_PREFIX) ->
                                com.music.spotui.ui.components.BadgeKind.LOCAL
                            entry.spotifyId == Api.HomeCache.DOWNLOADS_ID ||
                                com.music.spotui.data.offline.OfflineCollections.collections.containsKey(entry.uri) ->
                                com.music.spotui.ui.components.BadgeKind.OFFLINE
                            entry.uri.startsWith("audioaura:yt:") || entry.uri.startsWith("youtube:") ->
                                com.music.spotui.ui.components.BadgeKind.YOUTUBE
                            entry.uri.startsWith("spotify:") -> com.music.spotui.ui.components.BadgeKind.SPOTIFY
                            else -> null
                        }
                        if (badgeKind != null && (com.music.spotui.data.local.LibraryChips.isAudiobook(entry) || badgeKind != com.music.spotui.ui.components.BadgeKind.SPOTIFY || !compact)) {
                            com.music.spotui.ui.components.CompactSourceBadge(badgeKind)
                        }
                        Text(text = entry.subtitle, color = AppMuted, fontSize = if (compact) 11.sp else 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (hasMenu) Icon(Icons.Default.MoreVert, stringResource(R.string.content_description_context_menu),
                    tint = AppMuted, modifier = Modifier.size(com.music.spotui.ui.components.MinTouch).clip(CircleShape).clickable { itemMenu = entry }.padding(12.dp))
            }
        }
        // ── Artists the user follows on Spotify ──
        if (followedArtists.isNotEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.song_dna_search_chip_followed_artists),
                    color = AppText,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(20.dp, 16.dp, 20.dp, 4.dp),
                )
            }
            items(followedArtists) { artist ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.pressable(0.96f) { navController.navigate(artistRoute(artist.name, artist.id)) }
                        .fillMaxWidth()
                        .padding(20.dp, 6.dp)
                        
                ) {
                    GlideImage(
                        modifier = Modifier
                            .size(55.dp)
                            .clip(CircleShape),
                        model = artist.coverUri,
                        contentScale = ContentScale.Crop,
                        contentDescription = ""
                    )
                    Column(modifier = Modifier.padding(start = 12.dp)) {
                        Text(text = artist.name, color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(text = stringResource(R.string.artist_subtitle), color = AppMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        if (note != null) item(key = "library:note") { LibraryNote(note, onRetry, actionLabel) }
    }
    com.music.spotui.ui.components.FastScrollbar(listState, Modifier.align(Alignment.CenterEnd))
    }
}

internal fun libraryEntryHasMenu(entry: LibraryEntry): Boolean =
    (entry.uri.isNotBlank() ||
        entry.spotifyId == Api.HomeCache.NEW_EPISODES_ID ||
        entry.spotifyId == com.music.spotui.radio.RadioFeaturePref.LIBRARY_ENTRY_ID) &&
        !LibraryEdits.isPending(entry.spotifyId) &&
        !entry.spotifyId.startsWith(com.music.spotui.data.local.LibraryChips.LOCAL_AUDIOBOOK_PREFIX)

/** An entry's artwork: Spotify's image, or the drawn cover of the app's own folders. */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun LibraryEntryCover(entry: LibraryEntry, modifier: Modifier) {
    val radioStation = when {
        entry.spotifyId.startsWith("radio:") -> {
            val uuid = entry.spotifyId.removePrefix("radio:")
            com.music.spotui.radio.RadioFavoritesStore.favorites[uuid]?.station
        }
        else -> null
    }
    if (radioStation != null) {
        com.music.spotui.radio.ui.RadioStationCover(
            station = radioStation,
            compact = true,
            modifier = modifier,
        )
        return
    }

    val drawn = when {
        entry.spotifyId == Api.HomeCache.DOWNLOADS_ID -> R.drawable.downloads_cover
        entry.spotifyId == Api.HomeCache.LOCAL_FILES_ID || entry.spotifyId.startsWith(LOCAL_PLAYLIST_PREFIX) -> R.drawable.local_files_cover
        entry.spotifyId == com.music.spotui.radio.RadioFeaturePref.LIBRARY_ENTRY_ID -> R.drawable.live_radio_cover
        entry.spotifyId == Api.HomeCache.NEW_EPISODES_ID && entry.coverUri.isBlank() -> R.drawable.new_episodes_cover
        entry.isFolder -> R.drawable.folder_cover
        else -> 0
    }
    // Vector drawables are drawn directly (Glide left them blank).
    if (drawn != 0) androidx.compose.foundation.Image(painterResource(drawn), contentDescription = null, modifier = modifier)
    else GlideImage(model = entry.coverUri, contentScale = ContentScale.Crop, contentDescription = "", modifier = modifier)
}

/** Library ids of the phone's own playlists (see LocalPlaylists). */
const val LOCAL_PLAYLIST_PREFIX = "local-playlist:"

private fun prefetchLibraryEntry(entry: LibraryEntry) = when {
    LibraryEdits.isPending(entry.spotifyId) -> Unit
    entry.isFolder || entry.spotifyId.startsWith(LOCAL_PLAYLIST_PREFIX) || entry.spotifyId.startsWith(Api.HomeCache.SHOW_PREFIX) -> Unit
    entry.spotifyId.startsWith(com.music.spotui.data.local.LibraryChips.LOCAL_AUDIOBOOK_PREFIX) -> Unit
    entry.spotifyId == Api.HomeCache.LOCAL_FILES_ID || entry.spotifyId == Api.HomeCache.DOWNLOADS_ID || entry.spotifyId == Api.HomeCache.EPISODES_ID || entry.spotifyId == Api.HomeCache.NEW_EPISODES_ID -> Unit
    entry.spotifyId == com.music.spotui.radio.RadioFeaturePref.LIBRARY_ENTRY_ID -> Unit
    entry.spotifyId == Api.HomeCache.LIKED_SONGS_ID -> ContextViewModel.prefetch("liked", "")
    entry.isPlaylist -> ContextViewModel.prefetch("playlist", entry.spotifyId)
    else -> ContextViewModel.prefetch("album", entry.spotifyId)
}

private fun openLibraryEntry(entry: LibraryEntry, navController: NavController) {
    // A playlist or folder Spotify is still creating has no page yet.
    if (LibraryEdits.isPending(entry.spotifyId)) return
    if (entry.isFolder) navController.navigate(folderRoute(entry.folderUri, entry.name))
    else if (entry.spotifyId.startsWith(com.music.spotui.data.local.LibraryChips.LOCAL_AUDIOBOOK_PREFIX)) {
        navController.navigate(localAudiobookRoute(entry.spotifyId.removePrefix(com.music.spotui.data.local.LibraryChips.LOCAL_AUDIOBOOK_PREFIX)))
    }
    else if (entry.spotifyId.startsWith(LOCAL_PLAYLIST_PREFIX)) navController.navigate(localPlaylistRoute(entry.spotifyId.removePrefix(LOCAL_PLAYLIST_PREFIX)))
    else if (entry.spotifyId.startsWith(Api.HomeCache.SHOW_PREFIX)) navController.navigate(showRoute(entry.uri.takeIf { it.startsWith("spotify:audiobook:") || it.startsWith("spotify:show:") } ?: entry.spotifyId.removePrefix(Api.HomeCache.SHOW_PREFIX), entry.name))
    else if (entry.spotifyId == Api.HomeCache.DOWNLOADS_ID) navController.navigate(Routes.Downloads.route)
    else if (entry.spotifyId == Api.HomeCache.LOCAL_FILES_ID) navController.navigate(Routes.LocalFiles.route)
    else if (entry.spotifyId == com.music.spotui.radio.RadioFeaturePref.LIBRARY_ENTRY_ID) navController.navigate(Routes.LiveRadio.route)
    else if (entry.spotifyId.startsWith("radio:") || entry.spotifyId.startsWith(com.music.spotui.radio.YouTubeLiveStations.ID_PREFIX)) {
        val uuid = entry.spotifyId.removePrefix("radio:")
        val station = com.music.spotui.radio.RadioFavoritesStore.favorites[uuid]?.station
            ?: com.music.spotui.radio.RadioCustomStreams.list().firstOrNull { it.stationUuid == uuid }
        station?.let { com.music.spotui.radio.RadioPlayer.play(it) }
            ?: navController.navigate(Routes.LiveRadio.route)
    }
    else if (entry.spotifyId == Api.HomeCache.LIKED_SONGS_ID) navController.navigate(Routes.Liked.route)
    else if (entry.spotifyId == Api.HomeCache.EPISODES_ID) navController.navigate(Routes.Episodes.route)
    else if (entry.spotifyId == Api.HomeCache.NEW_EPISODES_ID) navController.navigate(Routes.NewEpisodes.route)
    else if (entry.isPlaylist) navController.navigate(playlistRoute(entry.spotifyId, entry.name))
    else navController.navigate(albumRoute(entry.name, entry.artists, entry.spotifyId))
}

/**
 * Grid layout of the same library content: 3 columns of square covers with the
 * title/subtitle underneath, like Spotify's "Grid" library view. Followed
 * artists render as circles under their own full-width header.
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun LibraryGridScreen(
    padding: PaddingValues,
    entries: List<LibraryEntry>,
    followedArtists: List<com.music.spotui.data.entity.ArtistsModel>,
    navController: NavController,
    /** The library level whose order a long press then a drag changes; null: no moving. */
    reorderLevel: String? = null,
    /** Entries at the top that never move (Liked Songs, Local Files, Downloaded). */
    pinned: Int = 0,
    /** A pin, move or delete changed the library: load it again. */
    onChanged: () -> Unit = {},
    /** As in [SumUpLibraryScreen]. */
    note: String? = null,
    onRetry: (() -> Unit)? = null,
    actionLabel: Int = R.string.home_retry,
) {
    var itemMenu by remember { mutableStateOf<LibraryEntry?>(null) }
    itemMenu?.let { LibraryItemSheet(it, onDismiss = { itemMenu = null }, onChanged = onChanged) }
    if (entries.isEmpty() && followedArtists.isEmpty() && note == null) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
        ) {
            Text(
                text = stringResource(R.string.library_empty),
                color = AppMuted,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        return
    }
    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    // Same re-tap shortcut as the list view: the grid animates back to its first tile.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        com.music.spotui.ui.navigation.TabReselect.library.collect {
            if (gridState.firstVisibleItemIndex != 0 || gridState.firstVisibleItemScrollOffset != 0) {
                gridState.animateScrollToItem(0)
            }
        }
    }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    // Same as the list view, in two dimensions: the tile follows the finger and takes
    // the place of the tile its centre is over.
    var rows by remember { mutableStateOf(entries.distinctBy { LibraryOrder.key(it) }) }
    var dragKey by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val level by androidx.compose.runtime.rememberUpdatedState(reorderLevel)
    val fixed by androidx.compose.runtime.rememberUpdatedState(pinned)
    androidx.compose.runtime.LaunchedEffect(entries) {
        if (dragKey == null) rows = entries.distinctBy { LibraryOrder.key(it) }
    }

    fun follow() {
        val key = dragKey ?: return
        val info = gridState.layoutInfo.visibleItemsInfo
        val dragged = info.firstOrNull { it.key == key } ?: return
        val cx = dragged.offset.x + dragOffset.x + dragged.size.width / 2f
        val cy = dragged.offset.y + dragOffset.y + dragged.size.height / 2f
        val target = info.firstOrNull {
            it.key != key && it.key is String &&
                cx >= it.offset.x && cx < it.offset.x + it.size.width && cy >= it.offset.y && cy < it.offset.y + it.size.height
        } ?: return
        val from = rows.indexOfFirst { LibraryOrder.key(it) == key }
        val to = rows.indexOfFirst { LibraryOrder.key(it) == target.key }
        if (from < fixed || to < fixed || from < 0 || to < 0) return
        if (gridState.firstVisibleItemIndex == from || gridState.firstVisibleItemIndex == to)
            gridState.requestScrollToItem(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset)
        rows = rows.toMutableList().apply { add(to, removeAt(from)) }
        dragOffset += androidx.compose.ui.geometry.Offset(
            (dragged.offset.x - target.offset.x).toFloat(), (dragged.offset.y - target.offset.y).toFloat())
    }

    fun finish() {
        val at = level
        if (dragKey != null && at != null) LibraryOrder.saveCustom(at, rows.drop(fixed).map { LibraryOrder.key(it) })
        dragKey = null
        dragOffset = androidx.compose.ui.geometry.Offset.Zero
    }

    androidx.compose.runtime.LaunchedEffect(dragKey) {
        if (dragKey == null) return@LaunchedEffect
        val edge = with(density) { 72.dp.toPx() }
        while (dragKey != null) {
            val info = gridState.layoutInfo
            val dragged = info.visibleItemsInfo.firstOrNull { it.key == dragKey }
            if (dragged != null) {
                val top = dragged.offset.y + dragOffset.y
                val bottom = top + dragged.size.height
                val speed = when {
                    bottom > info.viewportEndOffset - edge -> 18f
                    top < info.viewportStartOffset + edge -> -18f
                    else -> 0f
                }
                if (speed != 0f) {
                    val moved = gridState.scrollBy(speed)
                    dragOffset += androidx.compose.ui.geometry.Offset(0f, moved)
                    follow()
                }
            }
            androidx.compose.runtime.withFrameNanos { }
        }
    }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(com.music.spotui.ui.components.windowSize().columns(3, 170.dp)),
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .background(com.music.spotui.ui.theme.PageFill),
        contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, com.music.spotui.ui.components.bottomBarsSpace()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        itemsIndexed(rows, key = { _, e -> LibraryOrder.key(e) }) { index, entry ->
            val key = LibraryOrder.key(entry)
            val dragged = dragKey == key
            val movable = reorderLevel != null && index >= pinned
            val hasMenu = libraryEntryHasMenu(entry)
            Column(
                modifier = Modifier
                    // Same modifier chain while dragging (see the list view).
                    .animateItem(fadeInSpec = null, fadeOutSpec = null,
                        placementSpec = if (dragged) null else androidx.compose.animation.core.spring(
                            stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow,
                            visibilityThreshold = androidx.compose.ui.unit.IntOffset.VisibilityThreshold))
                    .zIndex(if (dragged) 1f else 0f)
                    .graphicsLayer {
                        translationX = if (dragged) dragOffset.x else 0f
                        translationY = if (dragged) dragOffset.y else 0f
                        if (dragged) { scaleX = 1.06f; scaleY = 1.06f }
                    }
                    .pressable(0.96f, onPressHint = { prefetchLibraryEntry(entry) }) { openLibraryEntry(entry, navController) }
                    .then(if (!movable && !hasMenu) Modifier else Modifier.pointerInput(key) {
                        if (!movable) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    itemMenu = entry
                                },
                                onDrag = { _, _ -> },
                            )
                        } else {
                            try { detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    dragKey = key
                                    dragOffset = androidx.compose.ui.geometry.Offset.Zero
                                },
                                onDrag = { change, amount -> change.consume(); dragOffset += amount; follow() },
                                onDragEnd = { finish() },
                                onDragCancel = { finish() },
                            ) } finally { if (dragKey == key) finish() }
                        }
                    })
            ) {
                LibraryEntryCover(entry, Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(if (entry.isPlaylist) 6.dp else 4.dp)),
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = entry.name, color = AppText, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (entry.pinned) Icon(Icons.Default.PushPin, null, tint = com.music.spotui.ui.theme.AppAccent,
                                modifier = Modifier.padding(end = 3.dp).size(11.dp))
                            if (com.music.spotui.data.local.LibraryChips.isAudiobook(entry)) {
                                val isLocalBook = entry.spotifyId.startsWith(com.music.spotui.data.local.LibraryChips.LOCAL_AUDIOBOOK_PREFIX)
                                Text(
                                    text = stringResource(if (isLocalBook) R.string.search_audiobook_badge_local else R.string.search_audiobook_badge_spotify),
                                    color = if (isLocalBook) com.music.spotui.ui.theme.AppAccent else AppText,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .padding(end = 4.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(tone(0xFF2D2D2D))
                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                )
                            }
                            Text(text = entry.subtitle, color = AppMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (hasMenu) Icon(
                        Icons.Default.MoreVert,
                        stringResource(R.string.content_description_context_menu),
                        tint = AppMuted,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable { itemMenu = entry }
                            .padding(5.dp),
                    )
                }
            }
        }
        if (followedArtists.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = stringResource(R.string.song_dna_search_chip_followed_artists),
                    color = AppText,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            items(followedArtists) { artist ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.pressable(0.96f) { navController.navigate(artistRoute(artist.name, artist.id)) }
                ) {
                    GlideImage(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(CircleShape),
                        model = artist.coverUri,
                        contentScale = ContentScale.Crop,
                        contentDescription = ""
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = artist.name, color = AppText, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    Text(text = stringResource(R.string.artist_subtitle), color = AppMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
                }
            }
        }
        if (note != null) item(key = "library:note", span = { GridItemSpan(maxLineSpan) }) { LibraryNote(note, onRetry, actionLabel) }
    }
}

/** A line under the library's rows: why a chip shows nothing, with an action when available. */
@Composable
private fun LibraryNote(text: String, onRetry: (() -> Unit)?, actionLabel: Int = R.string.home_retry) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(20.dp, 24.dp),
    ) {
        Text(text = text, color = AppText, fontSize = 15.sp, textAlign = TextAlign.Center)
        if (onRetry != null) androidx.compose.material3.TextButton(onClick = onRetry) {
            Text(stringResource(actionLabel), color = com.music.spotui.ui.theme.AppAccent)
        }
    }
}

@Composable
private fun LibrarySkeleton(padding: PaddingValues) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .background(com.music.spotui.ui.theme.PageFill)
    ) {
        Spacer(modifier = Modifier.height(10.dp))
        repeat(8) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp, 6.dp)
            ) {
                Box(modifier = Modifier.size(55.dp).clip(RoundedCornerShape(4.dp)).background(tone(0xFF1E1E1E)))
                Column(modifier = Modifier.padding(start = 12.dp)) {
                    Box(modifier = Modifier.height(14.dp).width(160.dp).clip(RoundedCornerShape(3.dp)).background(tone(0xFF1E1E1E)))
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(modifier = Modifier.height(11.dp).width(90.dp).clip(RoundedCornerShape(3.dp)).background(tone(0xFF1E1E1E)))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountSheet(
    account: AccountModel,
    navController: NavController,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    com.music.spotui.ui.components.LookSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = tone(0xFF1A1A1A),
    ) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(16.dp, 4.dp, 16.dp, 16.dp)
            ) {
                Box(
                    modifier = Modifier.size(56.dp).clip(CircleShape).background(tone(0xFF3A3A3A)),
                    contentAlignment = Alignment.Center
                ) {
                    if (account.imageUrl.isNotBlank()) AccountAvatar(account.imageUrl, 56.dp)
                    else Icon(Icons.Default.Person, contentDescription = null, tint = AppText, modifier = Modifier.size(30.dp))
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(account.name.ifBlank { stringResource(R.string.spotify_user) }, color = AppText, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (account.email.isNotBlank()) Text(account.email, color = AppMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (account.plan.isNotBlank()) Text(stringResource(R.string.spotify_plan, account.plan), color = AppAccent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
            HorizontalDivider(color = tone(0xFF2A2A2A))

            // Spotify's own account pages (plan, privacy, devices), signed in, in the app.
            val context = androidx.compose.ui.platform.LocalContext.current
            com.music.spotui.data.api.ProfileCache.id?.let { myId ->
                AccountRow(stringResource(R.string.view_profile)) {
                    onDismiss()
                    navController.navigate(com.music.spotui.ui.navigation.profileRoute(myId, account.name))
                }
            }
            AccountRow(stringResource(R.string.settings_title)) {
                onDismiss()
                navController.navigate(com.music.spotui.ui.navigation.Routes.Settings.route)
            }
            AccountRow(stringResource(R.string.account_page_title) + "  \u2197") {
                onDismiss()
                AccountBrowser.open(context, AccountBrowser.ACCOUNT_URL)
            }
            HorizontalDivider(color = tone(0xFF2A2A2A))
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun AccountRow(label: String, tint: Color = AppText, onClick: () -> Unit) {
    Text(
        text = label,
        color = tint,
        fontSize = 15.sp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(20.dp, 16.dp)
    )
}

private fun sortLabel(sort: LibraryOrder.Sort) = when (sort) {
    LibraryOrder.Sort.CUSTOM -> R.string.your_library_sort_order_custom
    LibraryOrder.Sort.RECENTS -> R.string.library_sort_recents
    LibraryOrder.Sort.RECENTLY_ADDED -> R.string.library_sort_recently_added
    LibraryOrder.Sort.RECENTLY_UPDATED -> R.string.aa_sort_recently_updated
    LibraryOrder.Sort.ALPHABETICAL -> R.string.your_library_sort_order_alphabetical
    LibraryOrder.Sort.CREATOR -> R.string.your_library_sort_order_creator
}

/** "Sort by": custom order (moved by hand), alphabetical or by creator. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibrarySortSheet(chip: com.music.spotui.data.local.LibraryChip, onDismiss: () -> Unit) {
    val activeSort = LibraryOrder.sortFor(chip)
    val options = LibraryOrder.availableSorts(chip)
    com.music.spotui.ui.components.LookSheet(onDismissRequest = onDismiss, containerColor = tone(0xFF282828)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(stringResource(R.string.filter_and_sort_sort_section_title), color = AppText, fontSize = 18.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            for (sort in options) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { LibraryOrder.choose(chip, sort); onDismiss() }
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                ) {
                    val selected = activeSort == sort
                    Text(stringResource(sortLabel(sort)), color = if (selected) com.music.spotui.ui.theme.AppAccent else AppText,
                        fontSize = 16.sp, modifier = Modifier.weight(1f))
                    if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = com.music.spotui.ui.theme.AppAccent, modifier = Modifier.size(20.dp))
                }
            }
            if (chip == com.music.spotui.data.local.LibraryChip.ALL) {
                Text(stringResource(R.string.library_reorder_hint), color = AppMuted, fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                Text(stringResource(R.string.library_reorder_reset), color = AppText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth().clickable { LibraryOrder.reset(); onDismiss() }.padding(horizontal = 20.dp, vertical = 14.dp))
            }
        }
    }
}
