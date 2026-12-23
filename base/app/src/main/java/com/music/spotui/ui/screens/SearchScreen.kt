package com.music.spotui.ui.screens

import com.music.spotui.ui.components.cappedPageWidth
import com.music.spotui.ui.components.secondaryClick
import com.music.spotui.ui.theme.tone
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.AppMuted

import kotlinx.coroutines.launch
import com.music.spotui.ui.components.SearchClearButton
import com.music.spotui.ui.components.pressable
import com.music.spotui.ui.components.launchVoiceSearch
import androidx.compose.ui.res.stringResource

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.music.spotui.ui.components.SongOptionsSheet
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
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
import com.music.spotui.data.entity.SearchResults
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.navigation.Routes
import com.music.spotui.ui.navigation.albumRoute
import com.music.spotui.ui.navigation.artistRoute
import com.music.spotui.ui.navigation.categoryRoute
import com.music.spotui.ui.navigation.localAudiobookRoute
import com.music.spotui.ui.navigation.playlistRoute
import com.music.spotui.ui.navigation.showRoute
import com.music.spotui.ui.theme.AppBackground
import com.music.spotui.ui.theme.AppPalette
import com.music.spotui.ui.viewmodel.SearchViewModel
import com.music.spotui.data.preferences.toRecentItem
import com.music.spotui.data.preferences.toSong


@Composable
fun SearchScreen(navController: NavController) {
    val searchViewModel : SearchViewModel = viewModel()
    val results by searchViewModel.results.collectAsState()

    // Results are live search hits (or empty); never gate the search UI on them.
    val searchResults = (results as? Response.Success)?.data ?: SearchResults()

    Surface(
        color = com.music.spotui.ui.theme.PageFill,
        modifier = Modifier
            .fillMaxSize()
            .background(com.music.spotui.ui.theme.PageFill)
    ) {
        SumUpSearchScreen(navController = navController, searchResults, searchViewModel,
            loading = results is Response.Loading, failed = results is Response.Error)
    }
}


@OptIn(ExperimentalFoundationApi::class, ExperimentalGlideComposeApi::class)
@Composable
fun SumUpSearchScreen(
    navController: NavController,
    results: SearchResults,
    searchViewModel: SearchViewModel,
    loading: Boolean = false,
    failed: Boolean = false,
) {
    val context = LocalContext.current

    val text = searchViewModel.query
    LaunchedEffect(Unit) {
        SearchViewModel.consumePendingQuery()?.let { pending ->
            searchViewModel.onQueryTextChange(pending)
        }
    }
    // Recents are the *items opened from results* (songs/artists/albums), not the
    // typed queries, and only appear once the user taps into the search bar.
    var searchFocused by remember { mutableStateOf(false) }
    var recents by remember {
        mutableStateOf(com.music.spotui.data.preferences.getRecentItems(context).filter { com.music.spotui.data.api.Features.PODCASTS || it.type != "show" })
    }
    var menuSong by remember { mutableStateOf<SongsModel?>(null) }
    // Re-tapping the Search tab while already on it focuses the field (official behaviour)
    // and shows the recents again; no query is re-run. The field lives in the sticky bar,
    // so a focus requester is handed down to it.
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val searchFieldFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) {
        com.music.spotui.ui.navigation.TabReselect.search.collect {
            // Focus first: the keyboard should be up as soon as the tab is tapped.
            // Not attached yet (screen being torn down): the tap is simply dropped.
            runCatching { searchFieldFocus.requestFocus() }
            if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) {
                listState.animateScrollToItem(0)
            }
        }
    }
    // Spotify's filter chips: Top (mixed), or one kind of result.
    val filter = searchViewModel.filter
    menuSong?.let { sel ->
        SongOptionsSheet(
            song = sel,
            navController = navController,
            context = context,
            onDismiss = { menuSong = null },
        )
    }

    // A tap on a result puts the keyboard away; the query and the list stay as they are.
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val dismissKeyboard = { keyboard?.hide(); focusManager.clearFocus() }
    val recordRecent: (com.music.spotui.data.preferences.RecentItem) -> Unit = { item ->
        dismissKeyboard()
        com.music.spotui.data.preferences.addRecentItem(context, item)
        recents = com.music.spotui.data.preferences.getRecentItems(context).filter { com.music.spotui.data.api.Features.PODCASTS || it.type != "show" }
    }
    // Merged Spotify + YouTube results according to the active source & filter.
    val source = searchViewModel.source
    val ytResults by searchViewModel.ytResults.collectAsState()
    val ytLoading by searchViewModel.ytLoading.collectAsState()
    val radioResults by searchViewModel.radioResults.collectAsState()
    val radioLoading by searchViewModel.radioLoading.collectAsState()
    val radioError by searchViewModel.radioError.collectAsState()
    val openAudiobooks by searchViewModel.openAudiobooks.collectAsState()
    val openAudiobooksLoading by searchViewModel.openAudiobooksLoading.collectAsState()
    val localAudiobooks by searchViewModel.localAudiobooks.collectAsState()
    val audiobookCatalog by searchViewModel.audiobookCatalog.collectAsState()
    val audiobookCatalogLoading by searchViewModel.audiobookCatalogLoading.collectAsState()
    val audiobookCatalogError by searchViewModel.audiobookCatalogError.collectAsState()
    val audiobookNextOffset by searchViewModel.audiobookNextOffset.collectAsState()
    val audiobookLoadingMore by searchViewModel.audiobookLoadingMore.collectAsState()
    val savedSpotifyBooks = remember(audiobookCatalog) { audiobookCatalog.filter { it.saved } }
    val catalogSpotifyBooks = remember(audiobookCatalog) { audiobookCatalog.filterNot { it.saved } }
    val mixed = remember(results, ytResults, source, filter) { mergeSearchRows(results, ytResults, source, filter) }
    val ytSeeds = remember(source) {
        if (source == SearchSource.YouTube) {
            com.music.spotui.video.YouTubeStreamPlayback.recentStationSeeds(context)
        } else {
            emptyList()
        }
    }
    // Profiles are searched only when their chip is on (Spotify keeps them out of Top).
    val profiles by androidx.compose.runtime.produceState(emptyList<app.myspoti.api.MediaCard>(), text, filter, source) {
        value = emptyList()
        if (source == SearchSource.YouTube || source == SearchSource.Radio || source == SearchSource.Audiobooks || filter != SearchFilter.Profiles || text.isBlank()) return@produceState
        kotlinx.coroutines.delay(250)
        value = runCatching { app.myspoti.host.android.MyspotiRuntime.api.search.users(text.trim(), limit = 30).items }.getOrDefault(emptyList())
    }
    val suggestions by androidx.compose.runtime.produceState(emptyList<String>(), text, source) {
        value = emptyList()
        if (source == SearchSource.YouTube || source == SearchSource.Radio || source == SearchSource.Audiobooks || text.isBlank()) return@produceState
        kotlinx.coroutines.delay(300)
        value = runCatching { app.myspoti.host.android.MyspotiRuntime.api.search.suggestions(text.trim(), 6) }.getOrDefault(emptyList())
            .filter { !it.equals(text.trim(), ignoreCase = true) }
    }

    LazyColumn(
        state = listState,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = com.music.spotui.ui.components.bottomBarsSpace()),
        modifier = Modifier
            .fillMaxSize()
            // The field and the results capped at a readable width, centred, on wide windows
            // (they ran 1800 dp long); the browse grid spreads over that width.
            .cappedPageWidth()
            .background(com.music.spotui.ui.theme.PageFill)
            .statusBarsPadding()

    ){
        item{
            SearchTopBar()
        }
        stickyHeader {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(com.music.spotui.ui.theme.PageFill),
            ) {
                val hintRes = when (source) {
                    SearchSource.Both -> R.string.search_hint_both
                    SearchSource.Spotify -> R.string.search_header_field_hint
                    SearchSource.YouTube -> R.string.search_hint_youtube
                    SearchSource.Radio -> R.string.search_hint_radio
                    SearchSource.Audiobooks -> R.string.search_hint_audiobooks
                }
                SearchStickyBar(
                    text = text,
                    placeholderRes = hintRes,
                    onFocusChange = { searchFocused = it },
                    focusRequester = searchFieldFocus,
                ) {
                    searchViewModel.onQueryTextChange(it)
                }
                val showSpotify = com.music.spotui.data.preferences.AudioauraFilterPrefs.showSpotify
                val showYouTube = com.music.spotui.data.preferences.AudioauraFilterPrefs.showYouTube
                val showRadio = com.music.spotui.data.preferences.AudioauraFilterPrefs.showRadio
                val offlineOnly = com.music.spotui.data.preferences.AudioauraFilterPrefs.offlineOnly
                val availableSources = remember(showSpotify, showYouTube, showRadio, offlineOnly) {
                    buildList {
                        if (!offlineOnly) {
                            if (showSpotify && showYouTube) add(SearchSource.Both)
                            if (showSpotify) add(SearchSource.Spotify)
                            if (showYouTube) add(SearchSource.YouTube)
                            if (showRadio) add(SearchSource.Radio)
                        }
                        add(SearchSource.Audiobooks)
                    }
                }
                LaunchedEffect(availableSources, source) {
                    if (source !in availableSources) {
                        searchViewModel.selectSource(availableSources.first())
                    }
                }
                var showSourceSheet by remember { mutableStateOf(false) }
                if (showSourceSheet) {
                    com.music.spotui.ui.components.SourceFilterBottomSheet { showSourceSheet = false }
                }
                SearchSourceBar(
                    selected = source,
                    sources = availableSources,
                    onOpenFilters = { showSourceSheet = true },
                    onSelect = { searchViewModel.selectSource(it) },
                )
                if (!offlineOnly && (source == SearchSource.YouTube || source == SearchSource.Both)) {
                    com.music.spotui.ui.components.YouTubeSignInPrompt()
                }
            }
        }

        if (text.isBlank()) {
            if (source == SearchSource.YouTube || source == SearchSource.Radio || source == SearchSource.Audiobooks) {
                if (ytSeeds.isNotEmpty()) {
                    item(key = "yt-station-seeds") {
                        YouTubeStationSeedsRow(
                            seeds = ytSeeds,
                            onStartStation = { seed ->
                                dismissKeyboard()
                                com.music.spotui.video.YouTubeStreamPlayback.startTrackStation(
                                    videoId = seed.videoId,
                                    title = seed.title,
                                    artist = seed.artist,
                                    thumbnailUrl = seed.thumbnailUrl,
                                    durationMs = seed.durationMs,
                                )
                            },
                        )
                    }
                }
                item {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = if (ytSeeds.isNotEmpty()) 28.dp else 48.dp),
                    ) {
                        Text(
                            text = stringResource(
                                when (source) {
                                    SearchSource.Radio -> R.string.search_hint_radio
                                    SearchSource.Audiobooks -> R.string.search_hint_audiobooks
                                    else -> R.string.search_hint_youtube
                                },
                            ),
                            color = AppText,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = when (source) {
                                SearchSource.Radio -> stringResource(R.string.live_radio_subtitle)
                                SearchSource.Audiobooks -> stringResource(R.string.search_audiobooks_subtitle)
                                else -> stringResource(R.string.youtube_videos_section_title) + " • " + stringResource(R.string.youtube_station_button)
                            },
                            color = AppMuted,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                // ── Spotify-style "Browse all" category grid ──
                item {
                    // Real Spotify opens a genre *catalogue* (a page of curated
                    // playlists) rather than running a keyword song search.
                    BrowseAllSection { genre, title ->
                        if (genre == NEW_RELEASES_GENRE) navController.navigate(com.music.spotui.ui.navigation.Routes.NewReleases.route)
                        else navController.navigate(categoryRoute(genre, title))
                    }
                }
            }
        } else if (source == SearchSource.Audiobooks) {
            val offlineOnlyBooks = com.music.spotui.data.preferences.AudioauraFilterPrefs.offlineOnly
            val showSpotifyBooks = !offlineOnlyBooks && com.music.spotui.data.preferences.AudioauraFilterPrefs.showSpotify
            val showOpenBooks = !offlineOnlyBooks
            val shownSavedSpotify = if (showSpotifyBooks) savedSpotifyBooks else emptyList()
            val shownCatalogSpotify = if (showSpotifyBooks) catalogSpotifyBooks else emptyList()
            val shownOpenBooks = if (showOpenBooks) openAudiobooks else emptyList()
            val anyAudiobooks = localAudiobooks.isNotEmpty() || shownSavedSpotify.isNotEmpty() || shownCatalogSpotify.isNotEmpty() || shownOpenBooks.isNotEmpty()
            if (!anyAudiobooks) {
                item {
                    SearchAudiobookStatus(
                        query = text,
                        loading = !offlineOnlyBooks && (audiobookCatalogLoading || openAudiobooksLoading),
                        failed = !offlineOnlyBooks && audiobookCatalogError,
                        onRetry = { searchViewModel.retryAudiobooks() },
                    )
                }
            }
            // 1. Local audiobooks first
            items(localAudiobooks.size, key = { i -> "ab-local:${localAudiobooks[i].id}:$i" }) { i ->
                val book = localAudiobooks[i]
                SearchDedicatedLocalAudiobookRow(book) {
                    dismissKeyboard()
                    navController.navigate(localAudiobookRoute(book.id))
                }
            }
            // 2. Saved Spotify audiobooks already in the user's library
            items(shownSavedSpotify.size, key = { i -> "ab-saved:${shownSavedSpotify[i].id}:$i" }) { i ->
                val book = shownSavedSpotify[i]
                SearchDedicatedSpotifyAudiobookRow(book, savedInLibrary = true) {
                    dismissKeyboard()
                    navController.navigate(showRoute(book.id, book.name))
                }
            }
            // 3. Other Spotify catalog audiobooks
            items(shownCatalogSpotify.size, key = { i -> "ab-spotify:${shownCatalogSpotify[i].id}:$i" }) { i ->
                val book = shownCatalogSpotify[i]
                SearchDedicatedSpotifyAudiobookRow(book, savedInLibrary = false) {
                    dismissKeyboard()
                    navController.navigate(showRoute(book.id, book.name))
                }
            }
            if (showSpotifyBooks && audiobookNextOffset != null && text.isNotBlank()) {
                item(key = "ab-load-more") {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        OutlinedButton(
                            onClick = { searchViewModel.loadMoreAudiobooks() },
                            enabled = !audiobookLoadingMore,
                            border = BorderStroke(1.dp, tone(0xFF3A3A3A)),
                            shape = RoundedCornerShape(20.dp),
                        ) {
                            if (audiobookLoadingMore) {
                                CircularProgressIndicator(
                                    color = AppAccent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                text = stringResource(R.string.search_audiobooks_load_more),
                                color = AppText,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
            // 4. Open / public-domain audiobooks
            items(shownOpenBooks.size, key = { i -> "ab-open:${shownOpenBooks[i].id}:$i" }) { i ->
                val book = shownOpenBooks[i]
                OpenAudiobookSearchRow(
                    book = book,
                    onOpen = {
                        dismissKeyboard()
                        com.music.spotui.data.audiobooks.OpenAudiobookClient.remember(book)
                        navController.navigate(com.music.spotui.ui.navigation.openAudiobookRoute(book.id))
                    },
                    onQuickPlay = {
                        dismissKeyboard()
                        com.music.spotui.data.audiobooks.OpenAudiobookPlayback.playBook(context, book)
                    },
                )
            }
        } else if (source == SearchSource.Radio) {
            if (radioResults.isEmpty()) item {
                SearchStatus(text, radioLoading, radioError) { searchViewModel.retryRadio() }
            }
            items(radioResults.size, key = { i -> "radio:${radioResults[i].stationUuid}:$i" }) { i ->
                val station = radioResults[i]
                SearchRadioStationRow(station = station) {
                    dismissKeyboard()
                    com.music.spotui.radio.RadioPlayer.play(station)
                }
            }
        } else {
            // Spotify's completions for what is typed: one tap searches it.
            if (suggestions.isNotEmpty()) item {
                androidx.compose.foundation.lazy.LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    items(suggestions.size) { i ->
                        val q = suggestions[i]
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(tone(0xFF2A2A2A))
                                .pressable(0.96f) { searchViewModel.onQueryTextChange(q) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Icon(painterResource(R.drawable.ic_search_big), null, tint = AppMuted, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(q, color = AppText, fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            item { SearchFilterChips(filter, source) { searchViewModel.selectFilter(it) } }
            val hasCatalogAudiobooks = source != SearchSource.YouTube && (results.audiobooks.isNotEmpty() || localAudiobooks.isNotEmpty())
            val hasPodcasts = com.music.spotui.data.api.Features.PODCASTS && (results.shows.isNotEmpty() || results.episodes.isNotEmpty())
            // Loading, nothing found and a failure each say what they are (never an empty page).
            val showStatus = when {
                filter == SearchFilter.Audiobooks -> openAudiobooks.isEmpty() && !hasCatalogAudiobooks
                source == SearchSource.YouTube -> mixed.isEmpty()
                source == SearchSource.Spotify -> when (filter) {
                    SearchFilter.Profiles -> false
                    SearchFilter.Podcasts -> !hasPodcasts
                    SearchFilter.Top -> mixed.isEmpty() && !hasPodcasts && !hasCatalogAudiobooks
                    else -> mixed.isEmpty()
                }
                else -> when (filter) {
                    SearchFilter.Profiles -> false
                    SearchFilter.Podcasts -> !hasPodcasts
                    SearchFilter.Top -> mixed.isEmpty() && !hasPodcasts && !hasCatalogAudiobooks
                    else -> mixed.isEmpty()
                }
            }
            if (showStatus) item {
                val effectiveLoading = when {
                    filter == SearchFilter.Audiobooks -> if (source == SearchSource.YouTube) openAudiobooksLoading else openAudiobooksLoading || loading
                    source == SearchSource.YouTube -> ytLoading
                    source == SearchSource.Spotify -> loading
                    else -> when (filter) {
                        SearchFilter.Videos -> ytLoading
                        SearchFilter.Albums, SearchFilter.Playlists, SearchFilter.Podcasts -> loading
                        else -> loading || ytLoading
                    }
                }
                val effectiveFailed = when {
                    filter == SearchFilter.Audiobooks -> false
                    source == SearchSource.YouTube -> false
                    source == SearchSource.Spotify -> failed
                    else -> if (filter == SearchFilter.Videos) false else failed && ytResults.isEmpty()
                }
                SearchStatus(text, effectiveLoading, effectiveFailed) { searchViewModel.retrySearch() }
            }
            if (filter == SearchFilter.Audiobooks) {
                if (source != SearchSource.YouTube) {
                    items(results.audiobooks.size, key = { i -> "spab:${results.audiobooks[i].id}:$i" }) { i ->
                        val book = results.audiobooks[i]
                        SearchAudiobookRow(book) {
                            dismissKeyboard()
                            navController.navigate(showRoute(book.id, book.name))
                        }
                    }
                    items(localAudiobooks.size, key = { i -> "lab:${localAudiobooks[i].id}:$i" }) { i ->
                        val book = localAudiobooks[i]
                        SearchLocalAudiobookRow(book) {
                            dismissKeyboard()
                            navController.navigate(localAudiobookRoute(book.id))
                        }
                    }
                }
                items(openAudiobooks.size, key = { i -> "ob:${openAudiobooks[i].id}" }) { i ->
                    val book = openAudiobooks[i]
                    OpenAudiobookSearchRow(
                        book = book,
                        onOpen = {
                            dismissKeyboard()
                            com.music.spotui.data.audiobooks.OpenAudiobookClient.remember(book)
                            navController.navigate(com.music.spotui.ui.navigation.openAudiobookRoute(book.id))
                        },
                        onQuickPlay = {
                            dismissKeyboard()
                            com.music.spotui.data.audiobooks.OpenAudiobookPlayback.playBook(context, book)
                        },
                    )
                }
            }
            if (source != SearchSource.YouTube && filter == SearchFilter.Profiles) {
                items(profiles.size) { i ->
                    val u = profiles[i]
                    SearchProfileRow(u.title, u.images.firstOrNull()?.url) {
                        dismissKeyboard()
                        navController.navigate(com.music.spotui.ui.navigation.profileRoute(u.uri.substringAfterLast(':'), u.title))
                    }
                }
            }
            if (source == SearchSource.YouTube && filter == SearchFilter.Top && !ytResults.isEmpty()) {
                item(key = "yt-top-result") {
                    val topArtist = ytResults.artists.firstOrNull()
                    val topSong = ytResults.songs.firstOrNull()
                    val topStation = ytResults.liveStations.firstOrNull()
                    val topVideo = ytResults.videos.firstOrNull()
                    when {
                        topArtist != null -> SearchYouTubeTopResultCard(
                            title = topArtist.name,
                            subtitle = stringResource(R.string.search_youtube_artist_badge),
                            imageUrl = topArtist.thumbnailUrl,
                            typeLabel = stringResource(R.string.search_youtube_artist_badge),
                            isRound = true,
                            onPlay = {
                                dismissKeyboard()
                                com.music.spotui.video.YouTubeStreamPlayback.startArtistStation(topArtist.name, topArtist.browseId)
                            },
                        )
                        topSong != null -> SearchYouTubeTopResultCard(
                            title = topSong.title,
                            subtitle = topSong.artist,
                            imageUrl = topSong.thumbnailUrl,
                            typeLabel = stringResource(R.string.search_youtube_song_badge),
                            isRound = false,
                            onPlay = {
                                val asModel = com.music.spotui.video.YouTubeStreamPlayback.toSongsModel(topSong, asVideo = false)
                                recordRecent(asModel.toRecentItem())
                                com.music.spotui.video.YouTubeStreamPlayback.playItems(
                                    items = ytResults.songs,
                                    index = 0,
                                    contextName = text.trim(),
                                    asVideo = false,
                                    stationPlaylistId = "RDAMVM${topSong.videoId}",
                                    artistName = topSong.artist,
                                )
                            },
                        )
                        topStation != null -> SearchYouTubeTopResultCard(
                            title = topStation.name,
                            subtitle = topStation.channelName.ifBlank { stringResource(R.string.aa_yt_live_discovery_chip) },
                            imageUrl = topStation.favicon,
                            typeLabel = stringResource(R.string.aa_yt_live_discovery_chip),
                            isRound = false,
                            onPlay = {
                                com.music.spotui.radio.RadioPlayer.play(topStation)
                            },
                        )
                        topVideo != null -> SearchYouTubeTopResultCard(
                            title = topVideo.title,
                            subtitle = topVideo.artist,
                            imageUrl = topVideo.thumbnailUrl,
                            typeLabel = stringResource(R.string.youtube_videos_section_title),
                            isRound = false,
                            onPlay = {
                                val asModel = com.music.spotui.video.YouTubeStreamPlayback.toSongsModel(topVideo, asVideo = true)
                                recordRecent(asModel.toRecentItem())
                                com.music.spotui.video.YouTubeStreamPlayback.playItems(
                                    items = ytResults.videos,
                                    index = 0,
                                    contextName = text.trim(),
                                    asVideo = true,
                                )
                                com.music.spotui.ui.navigation.PlayerSheet.show()
                            },
                        )
                    }
                }
            }
            items(mixed.size) { i ->
                when (val row = mixed[i]) {
                    is SearchRow.Song -> com.music.spotui.ui.components.SwipeToQueue(row.song) {
                        SearchSongRow(row.song, searchViewModel, onPlayed = {
                            recordRecent(row.song.toRecentItem())
                        }, onLongClick = { menuSong = row.song })
                    }
                    is SearchRow.Artist -> SearchArtistRow(
                        artist = row.artist,
                        onStartStation = {
                            dismissKeyboard()
                            com.music.spotui.video.YouTubeStreamPlayback.startArtistStation(row.artist.name, row.artist.id)
                        },
                    ) {
                        recordRecent(com.music.spotui.data.preferences.RecentItem(
                            type = "artist",
                            key = row.artist.id.ifBlank { row.artist.name },
                            name = row.artist.name,
                            image = row.artist.coverUri,
                        ))
                        navController.navigate(artistRoute(row.artist.name, row.artist.id))
                    }
                    is SearchRow.Album -> SearchAlbumRow(row.album) {
                        recordRecent(com.music.spotui.data.preferences.RecentItem(
                            type = "album",
                            key = row.album.spotifyId.ifBlank { row.album.name },
                            name = row.album.name,
                            singer = row.album.artists,
                            image = row.album.coverUri,
                        ))
                        navController.navigate(albumRoute(row.album.name, row.album.artists, row.album.spotifyId))
                    }
                    is SearchRow.Playlist -> SearchPlaylistRow(row.playlist) {
                        recordRecent(com.music.spotui.data.preferences.RecentItem(
                            type = "playlist",
                            key = row.playlist.spotifyId,
                            name = row.playlist.name,
                            singer = row.playlist.subtitle,
                            image = row.playlist.coverUri,
                        ))
                        navController.navigate(playlistRoute(row.playlist.spotifyId, row.playlist.name))
                    }
                    is SearchRow.YtSong -> {
                        val asModel = com.music.spotui.video.YouTubeStreamPlayback.toSongsModel(row.item, asVideo = false)
                        com.music.spotui.ui.components.SwipeToQueue(asModel) {
                            SearchYouTubeSongRow(
                                item = row.item,
                                onClick = {
                                    recordRecent(asModel.toRecentItem())
                                    com.music.spotui.video.YouTubeStreamPlayback.playItems(
                                        items = ytResults.songs,
                                        index = row.indexInYtSongs,
                                        contextName = text.trim(),
                                        asVideo = false,
                                        stationPlaylistId = "RDAMVM${row.item.videoId}",
                                        artistName = row.item.artist,
                                    )
                                },
                                onLongClick = { menuSong = asModel },
                            )
                        }
                    }
                    is SearchRow.YtArtist -> SearchYouTubeArtistRow(
                        artist = row.artist,
                        onStartStation = {
                            dismissKeyboard()
                            com.music.spotui.video.YouTubeStreamPlayback.startArtistStation(row.artist.name, row.artist.browseId)
                        },
                    ) {
                        val navId = "ytmusic:artist:${row.artist.browseId}"
                        recordRecent(com.music.spotui.data.preferences.RecentItem(
                            type = "artist",
                            key = navId,
                            name = row.artist.name,
                            image = row.artist.thumbnailUrl,
                        ))
                        navController.navigate(artistRoute(row.artist.name, navId))
                    }
                    is SearchRow.YtVideo -> {
                        val asModel = com.music.spotui.video.YouTubeStreamPlayback.toSongsModel(row.item, asVideo = true)
                        SearchYouTubeVideoRow(
                            video = row.item,
                            onClick = {
                                recordRecent(asModel.toRecentItem())
                                com.music.spotui.video.YouTubeStreamPlayback.playItems(
                                    items = ytResults.videos,
                                    index = row.indexInYtVideos,
                                    contextName = text.trim(),
                                    asVideo = true,
                                )
                                com.music.spotui.ui.navigation.PlayerSheet.show()
                            },
                            onLongClick = { menuSong = asModel },
                        )
                    }
                    is SearchRow.YtLiveStation -> {
                        SearchRadioStationRow(station = row.station) {
                            com.music.spotui.radio.RadioPlayer.play(row.station)
                        }
                    }
                }
            }
            // ── Audiobooks: Spotify audiobooks + local device audiobooks ──
            if (source != SearchSource.YouTube && filter == SearchFilter.Top && (results.audiobooks.isNotEmpty() || localAudiobooks.isNotEmpty())) {
                item { SearchSectionHeader(stringResource(R.string.search_filter_audiobooks)) }
                items(results.audiobooks.size, key = { i -> "top-spab:${results.audiobooks[i].id}:$i" }) { i ->
                    val book = results.audiobooks[i]
                    SearchAudiobookRow(book) {
                        dismissKeyboard()
                        navController.navigate(showRoute(book.id, book.name))
                    }
                }
                items(localAudiobooks.size, key = { i -> "top-lab:${localAudiobooks[i].id}:$i" }) { i ->
                    val book = localAudiobooks[i]
                    SearchLocalAudiobookRow(book) {
                        dismissKeyboard()
                        navController.navigate(localAudiobookRoute(book.id))
                    }
                }
            }
            // ── Podcasts: shows (→ detail) then individual episodes (→ play) ──
            if (source != SearchSource.YouTube && com.music.spotui.data.api.Features.PODCASTS && (filter == SearchFilter.Top || filter == SearchFilter.Podcasts)) {
            if (results.shows.isNotEmpty()) {
                item { SearchSectionHeader(stringResource(R.string.assisted_curation_search_filter_podcasts)) }
                items(results.shows.size) { i ->
                    val show = results.shows[i]
                    SearchShowRow(show) {
                        recordRecent(com.music.spotui.data.preferences.RecentItem(
                            type = "show",
                            key = show.id,
                            name = show.name,
                            singer = show.publisher,
                            image = show.coverUri,
                        ))
                        navController.navigate(showRoute(show.id, show.name))
                    }
                }
            }
            if (results.episodes.isNotEmpty()) {
                item { SearchSectionHeader(stringResource(R.string.assisted_curation_search_filter_episodes)) }
                items(results.episodes.size) { i ->
                    val ep = results.episodes[i]
                    SearchSongRow(ep, searchViewModel, onPlayed = {
                        recordRecent(ep.toRecentItem())
                    }, onLongClick = { menuSong = ep })
                }
            }
            // What extensions add for this search (search.provide), under Spotify's results.
            if (filter != SearchFilter.Profiles) item {
                com.music.spotui.extensions.ExtensionBlocks(
                    app.myspoti.extensions.Hook.SEARCH, app.myspoti.extensions.Surface.SEARCH,
                    kotlinx.serialization.json.buildJsonObject { put("query", kotlinx.serialization.json.JsonPrimitive(text.trim())) }.toString(),
                    delayMs = 400,
                )
            }
            }
        }

    }
}

/** A single row in the merged search results (Spotify or YouTube). */
sealed class SearchRow {
    data class Song(val song: SongsModel) : SearchRow()
    data class Artist(val artist: com.music.spotui.data.entity.ArtistsModel) : SearchRow()
    data class Album(val album: com.music.spotui.data.entity.AlbumsModel) : SearchRow()
    data class Playlist(val playlist: com.music.spotui.data.entity.LibraryEntry) : SearchRow()
    data class YtSong(val item: com.music.spotui.video.YouTubeTrackItem, val indexInYtSongs: Int) : SearchRow()
    data class YtArtist(val artist: com.music.spotui.video.YouTubeArtistRef) : SearchRow()
    data class YtVideo(val item: com.music.spotui.video.YouTubeTrackItem, val indexInYtVideos: Int) : SearchRow()
    data class YtLiveStation(val station: com.music.spotui.radio.RadioStation) : SearchRow()
}

enum class SearchSource(@androidx.annotation.StringRes val label: Int) {
    Both(R.string.search_source_both),
    Spotify(R.string.search_source_spotify),
    YouTube(R.string.search_source_youtube),
    Radio(R.string.search_source_radio),
    Audiobooks(R.string.search_source_audiobooks),
}

@Composable
private fun SearchAudiobookStatus(query: String, loading: Boolean, failed: Boolean, onRetry: () -> Unit) {
    val mode = when {
        loading -> 0
        failed -> 1
        else -> 2
    }
    Crossfade(
        targetState = mode,
        animationSpec = tween(220),
        label = "search_audiobook_status",
    ) { state ->
        when (state) {
            0 -> com.music.spotui.ui.components.SkeletonList(
                count = 7,
                modifier = Modifier.padding(top = 12.dp),
            )
            1 -> Column(Modifier.fillMaxWidth().padding(24.dp, 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                com.music.spotui.ui.components.ErrorRetry(stringResource(R.string.search_failed), Modifier.padding(0.dp), onRetry)
            }
            else -> Column(Modifier.fillMaxWidth().padding(24.dp, 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    stringResource(R.string.search_audiobooks_empty, query.trim()),
                    color = AppText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** The search filter chips (official labels). Podcasts shows shows + episodes. */
@Composable
private fun SearchStatus(query: String, loading: Boolean, failed: Boolean, onRetry: () -> Unit) {
    val mode = when {
        loading -> 0
        failed -> 1
        else -> 2
    }
    Crossfade(
        targetState = mode,
        animationSpec = tween(220),
        label = "search_status",
    ) { state ->
        when (state) {
            0 -> com.music.spotui.ui.components.SkeletonList(
                count = 7,
                modifier = Modifier.padding(top = 12.dp),
            )
            1 -> Column(Modifier.fillMaxWidth().padding(24.dp, 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                com.music.spotui.ui.components.ErrorRetry(stringResource(R.string.search_failed), Modifier.padding(0.dp), onRetry)
            }
            else -> Column(Modifier.fillMaxWidth().padding(24.dp, 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    stringResource(R.string.assisted_curation_search_empty_view_no_result_title, query.trim()),
                    color = AppText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

enum class SearchFilter(@androidx.annotation.StringRes val label: Int) {
    Top(R.string.assisted_curation_search_filter_top),
    Songs(R.string.assisted_curation_search_filter_songs),
    Artists(R.string.assisted_curation_search_filter_artists),
    Albums(R.string.assisted_curation_search_filter_albums),
    Playlists(R.string.assisted_curation_search_filter_playlists),
    Podcasts(R.string.assisted_curation_search_filter_podcasts),
    Audiobooks(R.string.search_filter_audiobooks),
    Videos(R.string.search_filter_videos),
    Profiles(R.string.search_filter_profiles),
}

internal fun mergeSearchRows(
    results: SearchResults,
    ytResults: com.music.spotui.ui.viewmodel.YouTubeSearchResults,
    source: SearchSource,
    filter: SearchFilter,
): List<SearchRow> {
    if (source == SearchSource.Spotify) return filterSearchResults(results, filter)
    if (source == SearchSource.Radio || source == SearchSource.Audiobooks) return emptyList()
    if (source == SearchSource.YouTube) {
        return when (filter) {
            SearchFilter.Top -> mixYouTubeResults(ytResults)
            SearchFilter.Songs -> ytResults.songs.mapIndexed { idx, item -> SearchRow.YtSong(item, idx) }
            SearchFilter.Artists -> ytResults.artists.map { SearchRow.YtArtist(it) }
            SearchFilter.Videos -> ytResults.videos.mapIndexed { idx, item -> SearchRow.YtVideo(item, idx) }
            else -> emptyList()
        }
    }
    // SearchSource.Both
    val spotifyArtistNames = results.artists.map { it.name.trim().lowercase() }.toSet()
    val extraYtArtists = ytResults.artists.filter { it.name.trim().lowercase() !in spotifyArtistNames }
    return when (filter) {
        SearchFilter.Top -> {
            val spSongs = results.songs.iterator()
            val spArtists = results.artists.iterator()
            val spAlbums = results.albums.iterator()
            val spPlaylists = results.playlists.take(5).iterator()
            val ytSongs = ytResults.songs.withIndex().iterator()
            val ytArtists = extraYtArtists.iterator()
            val ytVideos = ytResults.videos.take(5).withIndex().iterator()
            val out = ArrayList<SearchRow>()
            while (
                spSongs.hasNext() || spArtists.hasNext() || spAlbums.hasNext() || spPlaylists.hasNext() ||
                ytSongs.hasNext() || ytArtists.hasNext() || ytVideos.hasNext()
            ) {
                repeat(2) { if (spSongs.hasNext()) out += SearchRow.Song(spSongs.next()) }
                if (ytSongs.hasNext()) ytSongs.next().let { out += SearchRow.YtSong(it.value, it.index) }
                if (spArtists.hasNext()) out += SearchRow.Artist(spArtists.next())
                if (ytArtists.hasNext()) out += SearchRow.YtArtist(ytArtists.next())
                if (spAlbums.hasNext()) out += SearchRow.Album(spAlbums.next())
                if (ytVideos.hasNext()) ytVideos.next().let { out += SearchRow.YtVideo(it.value, it.index) }
                if (spPlaylists.hasNext()) out += SearchRow.Playlist(spPlaylists.next())
            }
            out
        }
        SearchFilter.Songs -> {
            val sp = results.songs.iterator()
            val yt = ytResults.songs.withIndex().iterator()
            val out = ArrayList<SearchRow>(results.songs.size + ytResults.songs.size)
            while (sp.hasNext() || yt.hasNext()) {
                repeat(2) { if (sp.hasNext()) out += SearchRow.Song(sp.next()) }
                if (yt.hasNext()) yt.next().let { out += SearchRow.YtSong(it.value, it.index) }
            }
            out
        }
        SearchFilter.Artists -> results.artists.map { SearchRow.Artist(it) } + extraYtArtists.map { SearchRow.YtArtist(it) }
        SearchFilter.Videos -> ytResults.videos.mapIndexed { idx, item -> SearchRow.YtVideo(item, idx) }
        else -> filterSearchResults(results, filter)
    }
}

private fun mixYouTubeResults(ytResults: com.music.spotui.ui.viewmodel.YouTubeSearchResults): List<SearchRow> {
    val liveStations = ytResults.liveStations.iterator()
    val songs = ytResults.songs.withIndex().iterator()
    val artists = ytResults.artists.iterator()
    val videos = ytResults.videos.withIndex().iterator()
    val out = ArrayList<SearchRow>()
    while (liveStations.hasNext() || songs.hasNext() || artists.hasNext() || videos.hasNext()) {
        if (liveStations.hasNext()) out += SearchRow.YtLiveStation(liveStations.next())
        repeat(2) { if (songs.hasNext()) songs.next().let { out += SearchRow.YtSong(it.value, it.index) } }
        if (artists.hasNext()) out += SearchRow.YtArtist(artists.next())
        if (videos.hasNext()) videos.next().let { out += SearchRow.YtVideo(it.value, it.index) }
    }
    return out
}

private fun filterSearchResults(results: SearchResults, filter: SearchFilter): List<SearchRow> = when (filter) {
    SearchFilter.Top -> mixSearchResults(results)
    SearchFilter.Songs -> results.songs.map { SearchRow.Song(it) }
    SearchFilter.Artists -> results.artists.map { SearchRow.Artist(it) }
    SearchFilter.Albums -> results.albums.map { SearchRow.Album(it) }
    SearchFilter.Playlists -> results.playlists.map { SearchRow.Playlist(it) }
    SearchFilter.Podcasts, SearchFilter.Audiobooks, SearchFilter.Videos, SearchFilter.Profiles -> emptyList()
}

@Composable
private fun SearchSourceBar(
    selected: SearchSource,
    sources: List<SearchSource>,
    onOpenFilters: () -> Unit,
    onSelect: (SearchSource) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        item(key = "source-filter-btn") {
            com.music.spotui.ui.components.SourceFilterButton(onClick = onOpenFilters)
        }
        items(sources.size) { idx ->
            val src = sources[idx]
            val on = src == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(if (on) AppAccent else tone(0xFF232323))
                    .pressable(0.96f) { onSelect(src) }
                    .padding(horizontal = 14.dp),
            ) {
                Text(
                    text = stringResource(src.label),
                    color = if (on) com.music.spotui.ui.theme.AppOnAccent else AppText,
                    fontSize = 13.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun SearchFilterChips(selected: SearchFilter, source: SearchSource, onSelect: (SearchFilter) -> Unit) {
    androidx.compose.foundation.lazy.LazyRow(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    ) {
        val filters = when (source) {
            SearchSource.Radio, SearchSource.Audiobooks -> emptyList()
            SearchSource.YouTube -> listOf(SearchFilter.Top, SearchFilter.Songs, SearchFilter.Artists, SearchFilter.Videos)
            SearchSource.Spotify -> SearchFilter.entries.filter {
                it != SearchFilter.Videos && (it != SearchFilter.Podcasts || com.music.spotui.data.api.Features.PODCASTS)
            }
            SearchSource.Both -> SearchFilter.entries.filter {
                it != SearchFilter.Podcasts || com.music.spotui.data.api.Features.PODCASTS
            }
        }
        items(filters.size) { i ->
            val f = filters[i]
            val on = f == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.height(32.dp).clip(RoundedCornerShape(16.dp))
                    .background(if (on) com.music.spotui.ui.theme.AppAccent else tone(0xFF2A2A2A))
                    .pressable(0.96f) { onSelect(if (on && f != SearchFilter.Top) SearchFilter.Top else f) }
                    .padding(horizontal = 14.dp),
            ) {
                Text(stringResource(f.label), color = if (on) com.music.spotui.ui.theme.AppOnAccent else AppText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

/**
 * Interleaves the three result types into one list, weighted toward songs
 * (2 songs per artist+album cycle) so the list reads as mixed rather than
 * grouped, while songs — the most common search intent — stay prominent.
 */
private fun mixSearchResults(results: SearchResults): List<SearchRow> {
    val songs = results.songs.iterator()
    val artists = results.artists.iterator()
    val albums = results.albums.iterator()
    // A few playlists in the mix; the Playlists chip lists them all.
    val playlists = results.playlists.take(5).iterator()
    val out = ArrayList<SearchRow>()
    while (songs.hasNext() || artists.hasNext() || albums.hasNext() || playlists.hasNext()) {
        repeat(2) { if (songs.hasNext()) out += SearchRow.Song(songs.next()) }
        if (artists.hasNext()) out += SearchRow.Artist(artists.next())
        if (albums.hasNext()) out += SearchRow.Album(albums.next())
        if (playlists.hasNext()) out += SearchRow.Playlist(playlists.next())
    }
    return out
}

/** A recent item row (song/artist/album/show the user opened), with remove (x). */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun RecentItemRow(
    item: com.music.spotui.data.preferences.RecentItem,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.pressable(0.96f) { onClick() }
            .fillMaxWidth()
            
            .padding(16.dp, 8.dp),
    ) {
        GlideImage(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(if (item.type == "artist") 100.dp else 6.dp)),
            model = item.image,
            contentScale = ContentScale.Crop,
            failure = placeholder(R.drawable.placeholder),
            loading = placeholder(R.drawable.placeholder),
            contentDescription = "",
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp, end = 8.dp),
        ) {
            Text(text = item.name, color = AppText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            val subtitle = when (item.type) {
                "song" -> stringResource(R.string.assisted_curation_search_song) + " • ${item.singer}"
                "artist" -> stringResource(R.string.artist_subtitle)
                "album" -> stringResource(R.string.album) + " • ${item.singer}"
                "show" -> stringResource(R.string.album_type_podcast) + (if (item.singer.isNotBlank()) " • ${item.singer}" else "")
                "playlist" -> stringResource(R.string.assisted_curation_search_playlist) + (if (item.singer.isNotBlank()) " • ${item.singer}" else "")
                else -> ""
            }
            Text(text = subtitle, color = AppMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Icon(
            imageVector = Icons.Default.Close,
            tint = AppMuted,
            modifier = Modifier.pressable(0.96f) { onRemove() }
                .size(20.dp)
                ,
            contentDescription = stringResource(R.string.aligned_curation_first_save_default_row_remove_action_description),
        )
    }
}

@OptIn(ExperimentalGlideComposeApi::class, ExperimentalFoundationApi::class)
@Composable
fun SearchSongRow(
    song: SongsModel,
    searchViewModel: SearchViewModel,
    onPlayed: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val isLiked = com.music.spotui.di.rememberTrackSaved(song)
    val currentPlayingIndicatorColor =
        if (song.id == searchViewModel.currentSongId.value) Color(AppPalette.toArgb()) else AppText

    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp, 8.dp)
            // A mouse's right click opens the same menu as the long press (DeX, tablets).
            .secondaryClick(onLongClick)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onLongClick = onLongClick,
                onClick = {
                    onPlayed()
                    SongPlayer.playSong(song.url, context, songs = listOf(song), alone = true)
                },
            ),
    ) {
        Row(
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
        ) {
            GlideImage(
                modifier = Modifier
                    .padding(0.dp, 0.dp, 10.dp, 0.dp)
                    .size(48.dp)
                    .clip(RoundedCornerShape(6.dp)),
                model = song.coverUri,
                contentScale = ContentScale.Crop,
                failure = placeholder(R.drawable.placeholder),
                loading = placeholder(R.drawable.placeholder),
                contentDescription = "",
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(text = song.title, color = currentPlayingIndicatorColor, fontSize = 16.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                    com.music.spotui.ui.components.LyricsBadge(song, size = 13.dp)
                    if (song.explicit) { com.music.spotui.ui.screens.ExplicitBadge(); androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp)) }
                    Text(text = stringResource(R.string.assisted_curation_search_song) + " • ${song.singer}", color = AppMuted, fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }

com.music.spotui.ui.screens.AddButton(song = { song }, liked = isLiked, size = 22.dp) {
                    // Spotify library, per track (not the now-playing like state).
                    com.music.spotui.di.SongPlayer.setTrackSaved(song.spotifyTrackId, !isLiked)
        }
    }
}

@Composable
fun SearchSectionHeader(title: String) {
    Text(
        text = title,
        color = AppText,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(16.dp, 18.dp, 16.dp, 4.dp),
    )
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun SearchShowRow(show: com.music.spotui.data.entity.PodcastModel, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.pressable(0.96f) { onClick() }
            .fillMaxWidth()
            .padding(16.dp, 8.dp)
            ,
    ) {
        GlideImage(
            modifier = Modifier
                .padding(0.dp, 0.dp, 10.dp, 0.dp)
                .size(48.dp)
                .clip(RoundedCornerShape(6.dp)),
            model = show.coverUri,
            contentScale = ContentScale.Crop,
            failure = placeholder(R.drawable.placeholder),
            loading = placeholder(R.drawable.placeholder),
            contentDescription = "",
        )
        Column {
            Text(text = show.name, color = AppText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(
                text = stringResource(R.string.album_type_podcast) + (if (show.publisher.isNotBlank()) " • ${show.publisher}" else ""),
                color = AppMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun SearchAudiobookRow(book: com.music.spotui.data.entity.PodcastModel, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .pressable(0.96f) { onClick() }
            .fillMaxWidth()
            .padding(16.dp, 8.dp),
    ) {
        GlideImage(
            modifier = Modifier
                .padding(end = 10.dp)
                .size(48.dp)
                .clip(RoundedCornerShape(6.dp)),
            model = book.coverUri,
            contentScale = ContentScale.Crop,
            failure = placeholder(R.drawable.placeholder),
            loading = placeholder(R.drawable.placeholder),
            contentDescription = book.name,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = book.name,
                color = AppText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            val meta = if (book.publisher.isNotBlank()) {
                "${stringResource(R.string.search_audiobook_badge)} • ${book.publisher}"
            } else {
                stringResource(R.string.search_audiobook_badge)
            }
            Text(
                text = meta,
                color = AppMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun SearchLocalAudiobookRow(book: com.music.spotui.data.local.LocalAudiobook, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .pressable(0.96f) { onClick() }
            .fillMaxWidth()
            .padding(16.dp, 8.dp),
    ) {
        GlideImage(
            modifier = Modifier
                .padding(end = 10.dp)
                .size(48.dp)
                .clip(RoundedCornerShape(6.dp)),
            model = book.artUri,
            contentScale = ContentScale.Crop,
            failure = placeholder(R.drawable.local_files_cover),
            loading = placeholder(R.drawable.placeholder),
            contentDescription = book.title,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = book.title,
                color = AppText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            val meta = if (book.author.isNotBlank()) {
                "${stringResource(R.string.search_local_audiobook_badge)} • ${book.author}"
            } else {
                stringResource(R.string.search_local_audiobook_badge)
            }
            Text(
                text = meta,
                color = AppMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AudiobookSourceBadge(label: String, emphasized: Boolean = false) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (emphasized) AppAccent.copy(alpha = 0.2f) else tone(0xFF282828))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text = label,
            color = if (emphasized) AppAccent else AppMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun SearchDedicatedLocalAudiobookRow(
    book: com.music.spotui.data.local.LocalAudiobook,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .pressable(0.96f) { onClick() }
            .fillMaxWidth()
            .padding(16.dp, 8.dp),
    ) {
        GlideImage(
            modifier = Modifier
                .padding(end = 10.dp)
                .size(52.dp)
                .clip(RoundedCornerShape(6.dp)),
            model = book.artUri,
            contentScale = ContentScale.Crop,
            failure = placeholder(R.drawable.local_files_cover),
            loading = placeholder(R.drawable.placeholder),
            contentDescription = book.title,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = book.title,
                color = AppText,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            val details = buildList {
                if (book.author.isNotBlank()) add(book.author)
                if (book.chapters.isNotEmpty()) {
                    add(androidx.compose.ui.res.pluralStringResource(R.plurals.local_audiobook_chapters_count, book.chapters.size, book.chapters.size))
                }
                if (book.totalDurationMs > 0L) add(formatReadableDuration(book.totalDurationMs))
            }.joinToString(" • ")
            if (details.isNotBlank()) {
                Text(
                    text = details,
                    color = AppMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 4.dp),
            ) {
                AudiobookSourceBadge(stringResource(R.string.search_audiobook_badge_local), emphasized = true)
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun SearchDedicatedSpotifyAudiobookRow(
    book: com.music.spotui.data.entity.PodcastModel,
    savedInLibrary: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .pressable(0.96f) { onClick() }
            .fillMaxWidth()
            .padding(16.dp, 8.dp),
    ) {
        GlideImage(
            modifier = Modifier
                .padding(end = 10.dp)
                .size(52.dp)
                .clip(RoundedCornerShape(6.dp)),
            model = book.coverUri,
            contentScale = ContentScale.Crop,
            failure = placeholder(R.drawable.placeholder),
            loading = placeholder(R.drawable.placeholder),
            contentDescription = book.name,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = book.name,
                color = AppText,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            val authorText = book.authors.joinToString(", ").ifBlank { book.publisher }
            val narratorText = book.narrators.joinToString(", ")
            val details = buildList {
                if (authorText.isNotBlank()) add(authorText)
                if (narratorText.isNotBlank()) add(stringResource(R.string.show_narrators, narratorText))
                if (book.chapterCount > 0) {
                    add(androidx.compose.ui.res.pluralStringResource(R.plurals.local_audiobook_chapters_count, book.chapterCount, book.chapterCount))
                }
                if (book.durationMs > 0L) add(formatReadableDuration(book.durationMs))
            }.joinToString(" • ")
            if (details.isNotBlank()) {
                Text(
                    text = details,
                    color = AppMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 4.dp),
            ) {
                if (savedInLibrary) {
                    AudiobookSourceBadge(stringResource(R.string.audiobook_library_saved), emphasized = true)
                }
                AudiobookSourceBadge(stringResource(R.string.search_audiobook_badge_spotify), emphasized = false)
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun SearchRadioStationRow(
    station: com.music.spotui.radio.RadioStation,
    onClick: () -> Unit,
) {
    val currentId by com.music.spotui.di.Graph.currentSongState.songId
    val current = currentId == com.music.spotui.radio.RadioPlayer.songIdFor(station)
    val playing = current && com.music.spotui.di.Graph.currentSongState.playingState.value
    val fav = com.music.spotui.radio.RadioFavoritesStore.favorites.containsKey(station.stationUuid)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .pressable(0.97f) { onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Box(Modifier.size(48.dp)) {
            GlideImage(
                model = station.favicon,
                contentDescription = station.name,
                contentScale = ContentScale.Crop,
                loading = placeholder(R.drawable.live_radio_cover),
                failure = placeholder(R.drawable.live_radio_cover),
                modifier = Modifier.matchParentSize().clip(RoundedCornerShape(4.dp)),
            )
            if (playing) com.music.spotui.ui.components.PlayingBars(Modifier.align(Alignment.Center))
        }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(
                text = station.name,
                color = if (current) AppAccent else AppText,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            val subtitle = com.music.spotui.radio.ui.stationSubtitle(station).ifBlank {
                stringResource(R.string.live_radio_title)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val badge = com.music.spotui.radio.YouTubeLiveStations.classifyBadge(station)
                if (badge == com.music.spotui.ui.components.BadgeKind.YT_LIVE) {
                    com.music.spotui.ui.components.CompactSourceBadge(com.music.spotui.ui.components.BadgeKind.YT_LIVE)
                } else if (station.hls) {
                    com.music.spotui.ui.components.CompactSourceBadge(com.music.spotui.ui.components.BadgeKind.LIVE_RADIO)
                }
                Text(
                    text = subtitle,
                    color = AppMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            painter = painterResource(if (fav) R.drawable.ic_favorite_filled else R.drawable.ic_favorite),
            contentDescription = stringResource(if (fav) R.string.live_radio_unfavorite else R.string.live_radio_favorite),
            tint = if (fav) AppAccent else AppText,
            modifier = Modifier
                .size(24.dp)
                .pressable(0.9f) { com.music.spotui.radio.RadioFavoritesStore.toggle(station) },
        )
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun SearchArtistRow(
    artist: com.music.spotui.data.entity.ArtistsModel,
    onStartStation: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.pressable(0.96f) { onClick() }
            .fillMaxWidth()
            .padding(16.dp, 8.dp),
    ) {
        GlideImage(
            modifier = Modifier
                .padding(0.dp, 0.dp, 10.dp, 0.dp)
                .size(48.dp)
                .clip(RoundedCornerShape(100.dp)),
            model = artist.coverUri,
            contentScale = ContentScale.Crop,
            failure = placeholder(R.drawable.placeholder),
            loading = placeholder(R.drawable.placeholder),
            contentDescription = "",
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = artist.name, color = AppText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(text = stringResource(R.string.artist_subtitle), color = AppMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
        if (onStartStation != null && artist.name.isNotBlank()) {
            Icon(
                imageVector = Icons.Outlined.Radio,
                contentDescription = stringResource(R.string.youtube_station_button),
                tint = AppAccent,
                modifier = Modifier
                    .pressable(0.92f) { onStartStation() }
                    .padding(start = 8.dp)
                    .size(22.dp),
            )
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class, ExperimentalFoundationApi::class)
@Composable
private fun SearchYouTubeSongRow(
    item: com.music.spotui.video.YouTubeTrackItem,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val activeVideoId = SongPlayer.currentYouTubeVideoId.value
    val isPlaying = activeVideoId == item.videoId
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .secondaryClick(onLongClick)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .padding(16.dp, 8.dp),
    ) {
        GlideImage(
            modifier = Modifier
                .padding(end = 10.dp)
                .size(48.dp)
                .clip(RoundedCornerShape(6.dp)),
            model = item.thumbnailUrl,
            contentScale = ContentScale.Crop,
            failure = placeholder(R.drawable.placeholder),
            loading = placeholder(R.drawable.placeholder),
            contentDescription = item.title,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = if (isPlaying) Color(AppPalette.toArgb()) else AppText,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            val meta = buildString {
                append(stringResource(R.string.search_youtube_song_badge))
                if (item.artist.isNotBlank()) append(" • ${item.artist}")
                if (item.durationMs > 0) {
                    val sec = item.durationMs / 1000L
                    append(" • %d:%02d".format(sec / 60L, sec % 60L))
                }
            }
            Text(
                text = meta,
                color = AppMuted,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        if (onLongClick != null) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.content_description_context_menu),
                tint = AppMuted,
                modifier = Modifier
                    .size(com.music.spotui.ui.components.MinTouch)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onLongClick,
                    )
                    .padding(12.dp),
            )
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun YouTubeStationSeedsRow(
    seeds: List<com.music.spotui.video.YouTubeTrackItem>,
    onStartStation: (com.music.spotui.video.YouTubeTrackItem) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text(
            text = stringResource(R.string.youtube_stations_section_title),
            color = AppText,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(seeds.size, key = { i -> "yt-seed:${seeds[i].videoId}" }) { i ->
                val seed = seeds[i]
                Column(
                    modifier = Modifier
                        .width(124.dp)
                        .pressable(0.96f) { onStartStation(seed) },
                ) {
                    Box(
                        modifier = Modifier
                            .size(124.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(tone(0xFF282828)),
                    ) {
                        GlideImage(
                            model = seed.thumbnailUrl,
                            contentScale = ContentScale.Crop,
                            failure = placeholder(R.drawable.placeholder),
                            loading = placeholder(R.drawable.placeholder),
                            contentDescription = seed.title,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(6.dp)
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.72f)),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Radio,
                                contentDescription = stringResource(R.string.youtube_start_station),
                                tint = AppAccent,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.song_radio_name, seed.title),
                        color = AppText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    Text(
                        text = seed.artist.ifBlank { stringResource(R.string.youtube_station_seed_subtitle) },
                        color = AppMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun SearchYouTubeArtistRow(
    artist: com.music.spotui.video.YouTubeArtistRef,
    onStartStation: () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .pressable(0.96f) { onClick() }
            .fillMaxWidth()
            .padding(16.dp, 8.dp),
    ) {
        GlideImage(
            modifier = Modifier
                .padding(end = 10.dp)
                .size(48.dp)
                .clip(RoundedCornerShape(100.dp)),
            model = artist.thumbnailUrl,
            contentScale = ContentScale.Crop,
            failure = placeholder(R.drawable.placeholder),
            loading = placeholder(R.drawable.placeholder),
            contentDescription = artist.name,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artist.name,
                color = AppText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.search_youtube_artist_badge),
                color = AppMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Icon(
            imageVector = Icons.Outlined.Radio,
            contentDescription = stringResource(R.string.youtube_station_button),
            tint = AppAccent,
            modifier = Modifier
                .pressable(0.92f) { onStartStation() }
                .padding(start = 8.dp)
                .size(22.dp),
        )
    }
}

@OptIn(ExperimentalGlideComposeApi::class, ExperimentalFoundationApi::class)
@Composable
private fun SearchYouTubeVideoRow(
    video: com.music.spotui.video.YouTubeTrackItem,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val activeVideoId = SongPlayer.currentYouTubeVideoId.value
    val isPlaying = activeVideoId == video.videoId
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .secondaryClick(onLongClick)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .padding(16.dp, 8.dp),
    ) {
        Box(
            modifier = Modifier
                .padding(end = 10.dp)
                .size(width = 74.dp, height = 42.dp)
                .clip(RoundedCornerShape(6.dp)),
        ) {
            GlideImage(
                model = video.thumbnailUrl,
                contentScale = ContentScale.Crop,
                failure = placeholder(R.drawable.placeholder),
                loading = placeholder(R.drawable.placeholder),
                contentDescription = video.title,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = video.title,
                color = if (isPlaying) Color(AppPalette.toArgb()) else AppText,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            val meta = buildString {
                append(stringResource(R.string.youtube_video_subtitle))
                if (video.artist.isNotBlank()) append(" • ${video.artist}")
                if (video.durationMs > 0) {
                    val sec = video.durationMs / 1000L
                    append(" • %d:%02d".format(sec / 60L, sec % 60L))
                }
            }
            Text(
                text = meta,
                color = AppMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        if (onLongClick != null) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.content_description_context_menu),
                tint = AppMuted,
                modifier = Modifier
                    .size(com.music.spotui.ui.components.MinTouch)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onLongClick,
                    )
                    .padding(12.dp),
            )
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun SearchYouTubeTopResultCard(
    title: String,
    subtitle: String,
    imageUrl: String,
    typeLabel: String,
    isRound: Boolean = false,
    onPlay: () -> Unit,
) {
    androidx.compose.material3.Card(
        shape = RoundedCornerShape(12.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = tone(0xFF222222)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clickable { onPlay() },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(14.dp),
        ) {
            GlideImage(
                model = imageUrl,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                failure = placeholder(R.drawable.placeholder),
                loading = placeholder(R.drawable.placeholder),
                modifier = Modifier
                    .size(64.dp)
                    .clip(if (isRound) CircleShape else RoundedCornerShape(8.dp)),
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = typeLabel.uppercase(java.util.Locale.ROOT),
                    color = AppAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = title,
                    color = AppText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    color = AppMuted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(AppAccent),
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Play",
                    tint = Color.Black,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun SearchAlbumRow(album: com.music.spotui.data.entity.AlbumsModel, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.pressable(0.96f) { onClick() }
            .fillMaxWidth()
            .padding(16.dp, 8.dp)
            ,
    ) {
        GlideImage(
            modifier = Modifier
                .padding(0.dp, 0.dp, 10.dp, 0.dp)
                .size(48.dp)
                .clip(RoundedCornerShape(6.dp)),
            model = album.coverUri,
            contentScale = ContentScale.Crop,
            failure = placeholder(R.drawable.placeholder),
            loading = placeholder(R.drawable.placeholder),
            contentDescription = "",
        )
        Column {
            Text(text = album.name, color = AppText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(text = stringResource(R.string.album) + " • ${album.artists}", color = AppMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun SearchPlaylistRow(playlist: com.music.spotui.data.entity.LibraryEntry, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.pressable(0.96f) { onClick() }.fillMaxWidth().padding(16.dp, 8.dp),
    ) {
        GlideImage(
            modifier = Modifier.padding(0.dp, 0.dp, 10.dp, 0.dp).size(48.dp).clip(RoundedCornerShape(6.dp)),
            model = playlist.coverUri,
            contentScale = ContentScale.Crop,
            failure = placeholder(R.drawable.placeholder),
            loading = placeholder(R.drawable.placeholder),
            contentDescription = "",
        )
        Column {
            Text(text = playlist.name, color = AppText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(text = stringResource(R.string.assisted_curation_search_playlist) +
                (if (playlist.subtitle.isNotBlank()) " • ${playlist.subtitle}" else ""),
                color = AppMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}

/** Genre key of the "New releases" tile, opened in its own screen. */
const val NEW_RELEASES_GENRE = "new-releases"

/** One "Browse all" tile: Spotify's own category (title, colour, artwork). */
private data class BrowseTile(val key: String, val title: String, val color: Color, val image: String)

@Composable
fun BrowseAllSection(onCategoryClick: (genre: String, title: String) -> Unit) {
    val newReleases = stringResource(R.string.browse_new_releases)
    var retryTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    // Spotify's real categories (the Web Player's "Browse all"), New releases first when all categories are available.
    val tiles by androidx.compose.runtime.produceState<List<BrowseTile>?>(initialValue = null, newReleases, retryTick) {
        value = null
        val cached = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.music.spotui.data.api.ScreenCache.browseCategories.read().orEmpty()
        }
        fun toTiles(raw: List<com.music.spotui.data.api.CachedBrowseCategory>): List<BrowseTile> {
            val filtered = raw.filter {
                com.music.spotui.data.api.Features.PODCASTS || !it.title.contains("odcast", ignoreCase = true)
            }
            if (filtered.isEmpty()) return emptyList()
            return listOf(BrowseTile(NEW_RELEASES_GENRE, newReleases, Color(0xFFE8115B), "")) +
                filtered.map { c ->
                    val color = runCatching { Color(android.graphics.Color.parseColor(c.color ?: "#333333")) }
                        .getOrDefault(tone(0xFF333333))
                    BrowseTile(c.uri, c.title, color, c.image)
                }
        }
        // Show cached categories right away so offline mode still shows the full grid when available.
        if (cached.isNotEmpty()) value = toTiles(cached)

        var categories = emptyList<app.myspoti.api.Category>()
        for (attempt in 0 until 3) {
            categories = runCatching { app.myspoti.host.android.MyspotiRuntime.api.home.categories() }.getOrDefault(emptyList())
            if (categories.isNotEmpty()) break
            if (attempt < 2) kotlinx.coroutines.delay(if (attempt == 0) 600L else 1200L)
        }
        if (categories.isNotEmpty()) {
            val mapped = categories.map { c ->
                com.music.spotui.data.api.CachedBrowseCategory(
                    uri = c.uri,
                    title = c.title,
                    color = c.color,
                    image = c.images.firstOrNull()?.url.orEmpty(),
                )
            }
            com.music.spotui.data.api.ScreenCache.browseCategories.write(mapped)
            value = toTiles(mapped)
        } else if (cached.isEmpty()) {
            // Never show a lone full-width "New releases" card when categories failed or device is offline.
            value = emptyList()
        }
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.browse_all),
            color = AppText,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 8.dp),
        )
        // Wide windows: more tiles per row (two on phones), counted in the list's own width
        // (capped on wide windows), not the window's.
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cols = com.music.spotui.ui.components.WindowSize.columnsIn(maxWidth, 2, 220.dp)
            Crossfade(
                targetState = tiles,
                animationSpec = tween(220),
                label = "browse_all_grid",
            ) { currentTiles ->
                when {
                    currentTiles == null -> {
                        com.music.spotui.ui.components.SkeletonBrowseGrid(cols = cols, rows = 5)
                    }
                    currentTiles.isEmpty() -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 48.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.browse_error_title),
                                color = AppText,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(16.dp))
                            Surface(
                                shape = CircleShape,
                                color = AppText,
                                modifier = Modifier.pressable(0.96f) { retryTick++ },
                            ) {
                                Text(
                                    text = stringResource(R.string.home_retry),
                                    color = Color.Black,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp),
                                )
                            }
                        }
                    }
                    else -> {
                        Column(Modifier.fillMaxWidth()) {
                            currentTiles.chunked(cols).forEach { rowItems ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(8.dp, 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    rowItems.forEach { t ->
                                        BrowseCategoryTile(t.title, t.color, t.image, Modifier.weight(1f)) { onCategoryClick(t.key, t.title) }
                                    }
                                    // Keep the tiles' width on a last row that is not full.
                                    repeat(cols - rowItems.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun BrowseCategoryTile(
    name: String,
    color: Color,
    cover: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(96.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(color)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onClick() },
    ) {
        if (cover.isNotBlank()) {
            GlideImage(
                model = cover,
                contentScale = ContentScale.Crop,
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(64.dp)
                    .offset(x = 16.dp, y = 10.dp)
                    .rotate(25f)
                    .clip(RoundedCornerShape(4.dp)),
            )
        }
        Text(
            text = name,
            color = AppText,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Composable
fun SearchTopBar() {
    val ctx = LocalContext.current
    remember { com.music.spotui.data.api.ProfileCache.seed(ctx); true }
    androidx.compose.runtime.LaunchedEffect(Unit) { com.music.spotui.data.api.ProfileCache.ensure(ctx) }
    val sidebar = com.music.spotui.ui.components.LocalSidebarController.current
    Row(horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        if (sidebar != null) {
            Box(
                modifier = Modifier
                    .padding(end = 12.dp)
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                    ) { sidebar.open() },
            ) {
                com.music.spotui.ui.components.ProfileAvatar(
                    url = com.music.spotui.data.api.ProfileCache.imageUrl,
                    name = com.music.spotui.data.api.ProfileCache.name,
                    size = 34.dp,
                )
            }
        }
        Text(text = stringResource(R.string.navigationbar_musicappitems_search_title), color = AppText, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }

}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchStickyBar(
    text: String,
    @androidx.annotation.StringRes placeholderRes: Int = R.string.search_header_field_hint,
    onFocusChange: (Boolean) -> Unit = {},
    focusRequester: androidx.compose.ui.focus.FocusRequester? = null,
    onTextChange: (String) -> Unit,
) {

    // The field is always attached to a requester, so the clear button can put the cursor back in it.
    val ownFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val fieldFocus = focusRequester ?: ownFocus
    val context = LocalContext.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .height(55.dp)
                .background(tone(0xFF2A2A2A))
                .padding(10.dp, 0.dp)
        ){
            Icon(
                painterResource(id = R.drawable.ic_search_big),
                tint = AppText,
                contentDescription = "")

            TextField(
                enabled = true,
                // The rest of the bar, so the clear button sits at its end and not after a 280 dp field.
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(fieldFocus)
                    .onFocusChanged { onFocusChange(it.isFocused) },
                value = text,
                textStyle = TextStyle.Default.copy(fontSize = 16.sp, color = AppText, fontWeight = FontWeight(500)),
                colors = TextFieldDefaults.colors(
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = AppText,
                    unfocusedTextColor = AppText,
                    cursorColor = AppPalette

                ),
                singleLine = true,
                onValueChange = onTextChange,
                placeholder = {
                    // At the field's start, after the magnifier, where the typed text goes, and on
                    // one line: a hint longer than the field is cut short, never wrapped onto two
                    // lines centred in the bar.
                    Text(
                        textAlign = TextAlign.Start,
                        color = AppMuted,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        text = stringResource(placeholderRes),
                    )
                },
                trailingIcon = if (text.isEmpty()) null else {
                    { SearchClearButton(fieldFocus, AppText) { onTextChange("") } }
                },
            )
        }
        Spacer(Modifier.width(10.dp))
        // Voice search: the Google app's own "Search with your voice" for music, one tap away.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(55.dp)
                .clip(CircleShape)
                .background(tone(0xFF2A2A2A))
                .pressable(0.9f) { launchVoiceSearch(context) },
        ) {
            Icon(
                imageVector = Icons.Outlined.Mic,
                contentDescription = stringResource(R.string.voice_search),
                tint = AppText,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}


/** A user found by the Profiles chip: round picture, name, "Profile". */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun SearchProfileRow(name: String, image: String?, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().pressable(0.98f, onClick = onClick).padding(16.dp, 8.dp),
    ) {
        com.bumptech.glide.integration.compose.GlideImage(
            model = image, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            failure = com.bumptech.glide.integration.compose.placeholder(R.drawable.placeholder),
            modifier = Modifier.size(52.dp).clip(androidx.compose.foundation.shape.CircleShape),
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text(name, color = AppText, fontSize = 15.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(stringResource(R.string.recently_played_user_profile), color = AppMuted, fontSize = 13.sp)
        }
    }
}

/** Spotify's own recent searches, cleared with the app's list. */
private fun clearSpotifyRecents() {
    val runtime = app.myspoti.host.android.MyspotiRuntime
    runtime.scope.launch { runCatching { runtime.api.search.clearRecent() } }
}
