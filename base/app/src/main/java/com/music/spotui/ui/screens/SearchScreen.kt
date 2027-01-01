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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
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

    Box(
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
    // Active search mode replaces avatar/"Search" header with compact ← search bar (mic stays inside).
    var searchActive by remember { mutableStateOf(text.isNotBlank()) }
    var submitted by remember { mutableStateOf(false) }
    var recents by remember {
        mutableStateOf(com.music.spotui.data.preferences.getRecentItems(context).filter { com.music.spotui.data.api.Features.PODCASTS || it.type != "show" })
    }
    // Live verified cache so even older saved RecentItem artists display Spotify's verified badge.
    val recentVerified = remember { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(searchActive, recents) {
        if (!searchActive) return@LaunchedEffect
        val toCheck = recents.filter { it.type == "artist" && !it.verified && it.key.length == 22 && it.key !in recentVerified }.take(10)
        toCheck.forEach { item ->
            runCatching { app.myspoti.host.android.MyspotiRuntime.api.catalog.artist("spotify:artist:${item.key}") }
                .onSuccess { a -> recentVerified[item.key] = a.verified }
        }
    }
    var menuSong by remember { mutableStateOf<SongsModel?>(null) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val searchFieldFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val dismissKeyboard = { keyboard?.hide(); focusManager.clearFocus() }
    LaunchedEffect(Unit) {
        com.music.spotui.ui.navigation.TabReselect.search.collect {
            searchActive = true
            if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) {
                listState.animateScrollToItem(0)
            }
        }
    }
    LaunchedEffect(searchActive) {
        if (searchActive) {
            kotlinx.coroutines.delay(40)
            runCatching { searchFieldFocus.requestFocus() }
            keyboard?.show()
        }
    }
    val filter = searchViewModel.filter
    menuSong?.let { sel ->
        SongOptionsSheet(
            song = sel,
            navController = navController,
            context = context,
            onDismiss = { menuSong = null },
        )
    }

    val recordRecent: (com.music.spotui.data.preferences.RecentItem) -> Unit = { item ->
        dismissKeyboard()
        com.music.spotui.data.preferences.addRecentItem(context, item)
        recents = com.music.spotui.data.preferences.getRecentItems(context).filter { com.music.spotui.data.api.Features.PODCASTS || it.type != "show" }
    }
    val mixed = remember(results, filter) { filterSearchResults(results, filter) }
    val profiles by androidx.compose.runtime.produceState(emptyList<app.myspoti.api.MediaCard>(), text, filter) {
        value = emptyList()
        if (filter != SearchFilter.Profiles || text.isBlank()) return@produceState
        kotlinx.coroutines.delay(150)
        value = runCatching { app.myspoti.host.android.MyspotiRuntime.api.search.users(text.trim(), limit = 30).items }.getOrDefault(emptyList())
    }
    val suggestions by androidx.compose.runtime.produceState(emptyList<String>(), text, submitted) {
        value = emptyList()
        if (text.isBlank() || submitted) return@produceState
        kotlinx.coroutines.delay(140)
        value = runCatching { app.myspoti.host.android.MyspotiRuntime.api.search.suggestions(text.trim(), 5) }.getOrDefault(emptyList())
            .filter { !it.equals(text.trim(), ignoreCase = true) }
    }
    val submitQuery: (String) -> Unit = { q ->
        val trimmed = q.trim()
        searchViewModel.search(trimmed)
        submitted = trimmed.isNotBlank()
        dismissKeyboard()
    }
    val exitSearch: () -> Unit = {
        dismissKeyboard()
        searchViewModel.search("")
        searchViewModel.filter = SearchFilter.Top
        submitted = false
        searchActive = false
    }

    LazyColumn(
        state = listState,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = com.music.spotui.ui.components.bottomBarsSpace()),
        modifier = Modifier
            .fillMaxSize()
            .cappedPageWidth()
            .background(com.music.spotui.ui.theme.PageFill)
            .statusBarsPadding()
    ) {
        if (!searchActive && text.isBlank()) {
            item(key = "search-top-bar") { SearchTopBar() }
        }
        stickyHeader(key = "search-sticky-bar") {
            if (!searchActive && text.isBlank()) {
                SearchIdleBar(
                    onActivate = {
                        searchActive = true
                        submitted = false
                    },
                )
            } else {
                SearchActiveBar(
                    text = text,
                    focusRequester = searchFieldFocus,
                    onBack = exitSearch,
                    onTextChange = { next ->
                        searchViewModel.search(next)
                        if (submitted) submitted = false
                        if (next.isBlank()) searchViewModel.filter = SearchFilter.Top
                    },
                    onSubmit = { submitQuery(text) },
                )
            }
        }

        if (text.isBlank()) {
            if (searchActive) {
                if (recents.isNotEmpty()) {
                    item(key = "recents-header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp, 14.dp, 16.dp, 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                stringResource(R.string.assisted_curation_search_search_history_title),
                                color = AppText,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                stringResource(R.string.chat_content_picker_clear_recent_searches),
                                color = AppMuted,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.pressable(0.96f) {
                                    com.music.spotui.data.preferences.clearRecentItems(context)
                                    recents = emptyList()
                                    clearSpotifyRecents()
                                },
                            )
                        }
                    }
                    items(recents.size, key = { "recent:${recents[it].type}:${recents[it].key}" }) { i ->
                        val item = recents[i]
                        val isVerifiedArtist = item.type == "artist" && (item.verified || recentVerified[item.key] == true)
                        val row: @Composable () -> Unit = {
                            RecentItemRow(
                                item = item,
                                verified = isVerifiedArtist,
                                onClick = {
                                    when (item.type) {
                                        "song" -> item.toSong()?.let { song ->
                                            searchViewModel.startRadioFromSong(song)
                                            SongPlayer.playSong(song.url, context, songs = listOf(song), alone = true)
                                        }
                                        "artist" -> navController.navigate(artistRoute(item.name, item.key.takeIf { it != item.name }.orEmpty()))
                                        "album" -> navController.navigate(albumRoute(item.name, item.singer, item.key.takeIf { it != item.name }.orEmpty()))
                                        "show" -> navController.navigate(showRoute(item.key, item.name))
                                        "playlist" -> navController.navigate(playlistRoute(item.key, item.name))
                                    }
                                },
                                onRemove = {
                                    com.music.spotui.data.preferences.removeRecentItem(context, item)
                                    recents = com.music.spotui.data.preferences.getRecentItems(context).filter { com.music.spotui.data.api.Features.PODCASTS || it.type != "show" }
                                },
                            )
                        }
                        val song = item.toSong()
                        if (song != null) com.music.spotui.ui.components.SwipeToQueue(song, content = row) else row()
                    }
                }
            } else {
                item(key = "browse-sections") {
                    BrowseAllSection(
                        onCategoryClick = { genre, title ->
                            if (genre == NEW_RELEASES_GENRE) navController.navigate(com.music.spotui.ui.navigation.Routes.NewReleases.route)
                            else navController.navigate(categoryRoute(genre, title))
                        },
                        onSeeAll = { key ->
                            navController.navigate("${com.music.spotui.ui.navigation.Routes.BrowseSection.route}/${android.net.Uri.encode(key)}")
                        },
                    )
                }
            }
        } else {
            // Active live typing: vertical suggestion rows directly under the bar (Spotify img4).
            if (!submitted && suggestions.isNotEmpty()) {
                items(suggestions.size, key = { "sug:${suggestions[it]}" }) { i ->
                    val q = suggestions[i]
                    SearchSuggestionRow(
                        text = q,
                        onSelect = { submitQuery(q) },
                        onFill = {
                            searchViewModel.search(q)
                            submitted = false
                            runCatching { searchFieldFocus.requestFocus() }
                        },
                    )
                }
            }
            // Submitted results: type filter chips ONLY (no suggestion pills above chips, Spotify img5).
            if (submitted) {
                item(key = "search-filter-chips") { SearchFilterChips(filter) { searchViewModel.filter = it } }
            }
            // Loading, nothing found and a failure each say what they are (never an empty page).
            if (filter != SearchFilter.Profiles && mixed.isEmpty() && results.shows.isEmpty() && results.episodes.isEmpty()) item {
                SearchStatus(text, loading, failed) { searchViewModel.retry() }
            }
            if (filter == SearchFilter.Profiles) {
                items(profiles.size, key = { "profile:${profiles[it].uri}#$it" }) { i ->
                    val u = profiles[i]
                    SearchProfileRow(u.title, u.images.firstOrNull()?.url) {
                        dismissKeyboard()
                        navController.navigate(com.music.spotui.ui.navigation.profileRoute(u.uri.substringAfterLast(':'), u.title))
                    }
                }
            }
            // When submitted on All, elevate top artist row with Follow button (Spotify img5).
            val topArtist = if (submitted && filter == SearchFilter.Top) results.artists.firstOrNull() else null
            val displayRows = if (topArtist != null) mixed.filterNot { it is SearchRow.Artist && it.artist.id == topArtist.id && it.artist.name == topArtist.name } else mixed
            if (topArtist != null) {
                item(key = "top-artist:${topArtist.id.ifBlank { topArtist.name }}") {
                    SearchArtistRow(
                        artist = topArtist,
                        showFollow = true,
                    ) {
                        recordRecent(com.music.spotui.data.preferences.RecentItem(
                            type = "artist",
                            key = topArtist.id.ifBlank { topArtist.name },
                            name = topArtist.name,
                            image = topArtist.coverUri,
                            verified = topArtist.verified,
                        ))
                        navController.navigate(artistRoute(topArtist.name, topArtist.id))
                    }
                }
            }
            items(displayRows.size) { i ->
                when (val row = displayRows[i]) {
                    is SearchRow.Song -> com.music.spotui.ui.components.SwipeToQueue(row.song) {
                        SearchSongRow(row.song, searchViewModel, onPlayed = {
                            recordRecent(row.song.toRecentItem())
                        }, onLongClick = { menuSong = row.song })
                    }
                    is SearchRow.Artist -> SearchArtistRow(row.artist) {
                        recordRecent(com.music.spotui.data.preferences.RecentItem(
                            type = "artist",
                            key = row.artist.id.ifBlank { row.artist.name },
                            name = row.artist.name,
                            image = row.artist.coverUri,
                            verified = row.artist.verified,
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
                }
            }
            // ── Podcasts: shows (→ detail) then individual episodes (→ play) ──
            if (com.music.spotui.data.api.Features.PODCASTS && (filter == SearchFilter.Top || filter == SearchFilter.Podcasts)) {
            if (results.shows.isNotEmpty()) {
                item { SearchSectionHeader(stringResource(R.string.assisted_curation_search_filter_podcasts)) }
                items(results.shows.size, key = { "show:${results.shows[it].id}#$it" }) { i ->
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
                items(results.episodes.size, key = { "ep:${results.episodes[it].spotifyTrackId.ifBlank { results.episodes[it].url }}#$it" }) { i ->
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

/** A single row in the search results: a track, an artist, or an album. */
sealed class SearchRow {
    data class Song(val song: SongsModel) : SearchRow()
    data class Artist(val artist: com.music.spotui.data.entity.ArtistsModel) : SearchRow()
    data class Album(val album: com.music.spotui.data.entity.AlbumsModel) : SearchRow()
    data class Playlist(val playlist: com.music.spotui.data.entity.LibraryEntry) : SearchRow()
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
                com.music.spotui.ui.components.ErrorRetry(
                    message = stringResource(R.string.search_failed),
                    modifier = Modifier.padding(0.dp),
                    onRetry = onRetry,
                )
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
    Top(R.string.search_filter_all),
    Artists(R.string.assisted_curation_search_filter_artists),
    Playlists(R.string.assisted_curation_search_filter_playlists),
    Songs(R.string.assisted_curation_search_filter_songs),
    Albums(R.string.assisted_curation_search_filter_albums),
    Podcasts(R.string.assisted_curation_search_filter_podcasts),
    Profiles(R.string.search_filter_profiles),
}

private fun filterSearchResults(results: SearchResults, filter: SearchFilter): List<SearchRow> = when (filter) {
    SearchFilter.Top -> mixSearchResults(results)
    SearchFilter.Songs -> results.songs.map { SearchRow.Song(it) }
    SearchFilter.Artists -> results.artists.map { SearchRow.Artist(it) }
    SearchFilter.Albums -> results.albums.map { SearchRow.Album(it) }
    SearchFilter.Playlists -> results.playlists.map { SearchRow.Playlist(it) }
    SearchFilter.Podcasts, SearchFilter.Profiles -> emptyList()
}

@Composable
private fun SearchFilterChips(selected: SearchFilter, onSelect: (SearchFilter) -> Unit) {
    androidx.compose.foundation.lazy.LazyRow(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    ) {
        val filters = SearchFilter.entries.filter { it != SearchFilter.Podcasts || com.music.spotui.data.api.Features.PODCASTS }
        items(filters.size, key = { filters[it].name }) { i ->
            val f = filters[i]
            val on = f == selected
            val chipBg = com.music.spotui.ui.components.animatedTint(if (on) AppAccent else tone(0xFF2A2A2A), label = "searchChipBg")
            val chipFg = com.music.spotui.ui.components.animatedTint(if (on) Color.Black else AppText, label = "searchChipFg")
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.height(32.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(chipBg)
                    .pressable(0.96f) { onSelect(if (on && f != SearchFilter.Top) SearchFilter.Top else f) }
                    .padding(horizontal = 14.dp),
            ) {
                Text(stringResource(f.label), color = chipFg, fontSize = 14.sp, fontWeight = FontWeight.Medium)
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
    verified: Boolean = item.verified,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val playlistWord = stringResource(R.string.assisted_curation_search_playlist)
    val madeForYouWord = stringResource(R.string.playlist_made_for_you)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.pressable(0.96f) { onClick() }
            .fillMaxWidth()
            .padding(16.dp, 8.dp),
    ) {
        GlideImage(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(if (item.type == "artist") 100.dp else 4.dp)),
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.name,
                    color = AppText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (item.type == "artist" && verified) {
                    Spacer(Modifier.width(5.dp))
                    Image(
                        painter = painterResource(R.drawable.ic_verified_badge),
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            val subtitle = when (item.type) {
                "song" -> stringResource(R.string.assisted_curation_search_song) + " • ${item.singer}"
                "artist" -> stringResource(R.string.artist_subtitle)
                "album" -> stringResource(R.string.album) + " • ${item.singer}"
                "show" -> stringResource(R.string.album_type_podcast) + (if (item.singer.isNotBlank()) " • ${item.singer}" else "")
                "playlist" -> com.music.spotui.ui.components.PlaylistLabels.searchSubtitle(item.singer, item.name, playlistWord, madeForYouWord)
                else -> ""
            }
            Text(text = subtitle, color = AppMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(
            imageVector = Icons.Default.Close,
            tint = AppMuted,
            modifier = Modifier.pressable(0.96f) { onRemove() }.size(20.dp),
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
            .secondaryClick(onLongClick)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onLongClick = onLongClick,
                onClick = {
                    onPlayed()
                    searchViewModel.startRadioFromSong(song)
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
                    .clip(RoundedCornerShape(4.dp)),
                model = song.coverUri,
                contentScale = ContentScale.Crop,
                failure = placeholder(R.drawable.placeholder),
                loading = placeholder(R.drawable.placeholder),
                contentDescription = "",
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(text = song.title, color = currentPlayingIndicatorColor, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                    if (song.explicit) { com.music.spotui.ui.screens.ExplicitBadge(); androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp)) }
                    Text(text = stringResource(R.string.assisted_curation_search_song) + " • ${song.singer}", color = AppMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        com.music.spotui.ui.screens.AddButton(song = { song }, liked = isLiked, size = 22.dp) {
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
            .padding(16.dp, 8.dp),
    ) {
        GlideImage(
            modifier = Modifier
                .padding(0.dp, 0.dp, 10.dp, 0.dp)
                .size(48.dp)
                .clip(RoundedCornerShape(4.dp)),
            model = show.coverUri,
            contentScale = ContentScale.Crop,
            failure = placeholder(R.drawable.placeholder),
            loading = placeholder(R.drawable.placeholder),
            contentDescription = "",
        )
        Column {
            Text(text = show.name, color = AppText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = stringResource(R.string.album_type_podcast) + (if (show.publisher.isNotBlank()) " • ${show.publisher}" else ""),
                color = AppMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun SearchArtistRow(
    artist: com.music.spotui.data.entity.ArtistsModel,
    showFollow: Boolean = false,
    onClick: () -> Unit,
) {
    val artistUri = artist.id.takeIf { it.isNotBlank() }?.let { "spotify:artist:$it" }
    var following by remember(artistUri) { mutableStateOf(false) }
    LaunchedEffect(showFollow, artistUri) {
        val uri = if (showFollow) artistUri else null
        if (uri != null) {
            SongPlayer.library[uri]?.let { following = it } ?: run {
                runCatching { SongPlayer.libraryContains(listOf(uri)) }
                    .onSuccess { res -> following = uri in res }
            }
        }
    }
    val isFollowing = artistUri?.let { SongPlayer.library[it] ?: following } ?: false
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.pressable(0.96f) { onClick() }
            .fillMaxWidth()
            .padding(16.dp, 8.dp),
    ) {
        GlideImage(
            modifier = Modifier
                .padding(0.dp, 0.dp, 10.dp, 0.dp)
                .size(if (showFollow) 54.dp else 48.dp)
                .clip(RoundedCornerShape(100.dp)),
            model = artist.coverUri,
            contentScale = ContentScale.Crop,
            failure = placeholder(R.drawable.placeholder),
            loading = placeholder(R.drawable.placeholder),
            contentDescription = "",
        )
        Column(modifier = Modifier.weight(1f).padding(end = if (showFollow && artistUri != null) 12.dp else 0.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = artist.name,
                    color = AppText,
                    fontSize = if (showFollow) 16.sp else 14.sp,
                    fontWeight = if (showFollow) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (artist.verified) {
                    Spacer(Modifier.width(5.dp))
                    Image(
                        painter = painterResource(R.drawable.ic_verified_badge),
                        contentDescription = null,
                        modifier = Modifier.size(if (showFollow) 16.dp else 14.dp),
                    )
                }
            }
            Text(text = stringResource(R.string.artist_subtitle), color = AppMuted, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = showFollow && artistUri != null && !isFollowing,
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(150)) +
                androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(150), initialScale = 0.85f),
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140)) +
                androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(140), targetScale = 0.85f),
        ) {
            Box(
                modifier = Modifier
                    .pressable(0.95f) {
                        following = true
                        com.music.spotui.di.Haptics.toggle(true)
                        if (artistUri != null) SongPlayer.setSaved(artistUri, true)
                    }
                    .clip(RoundedCornerShape(50))
                    .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(50))
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Text(
                    text = stringResource(R.string.curation_button_follow_state_text),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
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
            .padding(16.dp, 8.dp),
    ) {
        GlideImage(
            modifier = Modifier
                .padding(0.dp, 0.dp, 10.dp, 0.dp)
                .size(48.dp)
                .clip(RoundedCornerShape(4.dp)),
            model = album.coverUri,
            contentScale = ContentScale.Crop,
            failure = placeholder(R.drawable.placeholder),
            loading = placeholder(R.drawable.placeholder),
            contentDescription = "",
        )
        Column {
            Text(text = album.name, color = AppText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(text = stringResource(R.string.album) + " • ${album.artists}", color = AppMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun SearchPlaylistRow(playlist: com.music.spotui.data.entity.LibraryEntry, onClick: () -> Unit) {
    val playlistWord = stringResource(R.string.assisted_curation_search_playlist)
    val madeForYouWord = stringResource(R.string.playlist_made_for_you)
    val subtitle = remember(playlist.subtitle, playlist.name, playlistWord, madeForYouWord) {
        com.music.spotui.ui.components.PlaylistLabels.searchSubtitle(playlist.subtitle, playlist.name, playlistWord, madeForYouWord)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.pressable(0.96f) { onClick() }.fillMaxWidth().padding(16.dp, 8.dp),
    ) {
        GlideImage(
            modifier = Modifier.padding(0.dp, 0.dp, 10.dp, 0.dp).size(48.dp).clip(RoundedCornerShape(4.dp)),
            model = playlist.coverUri,
            contentScale = ContentScale.Crop,
            failure = placeholder(R.drawable.placeholder),
            loading = placeholder(R.drawable.placeholder),
            contentDescription = "",
        )
        Column {
            Text(text = playlist.name, color = AppText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(text = subtitle, color = AppMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Genre key of the "New releases" tile, opened in its own screen. */
const val NEW_RELEASES_GENRE = "new-releases"

/** One browse category tile: Spotify's own category (title, colour, artwork). */
internal data class BrowseTile(val key: String, val title: String, val color: Color, val image: String)
internal data class BrowseSectionUi(val id: String, val title: String?, val items: List<BrowseTile>, val isTopCompact: Boolean = false)

internal object BrowseSectionCache {
    private val map = java.util.concurrent.ConcurrentHashMap<String, BrowseSectionUi>()
    fun putAll(sections: List<BrowseSectionUi>) {
        sections.forEach { map[it.id] = it }
    }
    fun get(id: String): BrowseSectionUi? = map[id]
}

private const val TOP_COMPACT_COUNT = 6
private const val SECTION_PREVIEW_COUNT = 6

private fun normalizeBrowseSections(raw: List<BrowseSectionUi>): List<BrowseSectionUi> {
    if (raw.isEmpty()) return emptyList()
    // If Spotify already returned multiple titled sections, keep them as-is with the top 6 compact.
    val hasTitledMulti = raw.size > 1 && raw.drop(1).any { !it.title.isNullOrBlank() }
    if (hasTitledMulti) {
        val first = raw.first()
        val topItems = first.items.take(TOP_COMPACT_COUNT)
        val overflow = first.items.drop(TOP_COMPACT_COUNT)
        val out = ArrayList<BrowseSectionUi>()
        if (topItems.isNotEmpty()) out += BrowseSectionUi("sec_top", null, topItems, isTopCompact = true)
        if (overflow.isNotEmpty()) out += BrowseSectionUi("sec_more_for_you", first.title ?: "More for you", overflow)
        raw.drop(1).forEachIndexed { i, sec ->
            if (sec.items.isNotEmpty()) {
                val safeId = "sec_${i}_${sec.title.orEmpty().lowercase(java.util.Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_")}"
                out += sec.copy(id = safeId, isTopCompact = false)
            }
        }
        return out
    }

    // Spotify's web API returns one flat "Browse all" list — classify the real tiles into
    // Spotify mobile's exact subsection order (preserving real URIs, colors, and covers).
    val all = raw.flatMap { it.items }.distinctBy { it.key.ifBlank { it.title.lowercase(java.util.Locale.ROOT) } }
    if (all.isEmpty()) return emptyList()

    fun norm(t: BrowseTile) = t.title.lowercase(java.util.Locale.ROOT)
    val used = HashSet<String>()
    fun pick(pred: (String) -> Boolean, max: Int = Int.MAX_VALUE): List<BrowseTile> {
        val list = ArrayList<BrowseTile>()
        for (t in all) {
            val k = t.key.ifBlank { norm(t) }
            if (k in used) continue
            if (pred(norm(t))) {
                used += k
                list += t
                if (list.size >= max) break
            }
        }
        return list
    }

    val topKeywords = listOf("music", "podcast", "audiobook", "live event", "made for you", "home of i-pop", "i-pop", "bollywood")
    val top = ArrayList<BrowseTile>()
    for (kw in topKeywords) {
        if (top.size >= TOP_COMPACT_COUNT) break
        val match = all.firstOrNull { t ->
            val k = t.key.ifBlank { norm(t) }
            k !in used && (norm(t) == kw || (kw.length > 5 && kw in norm(t) && (kw != "podcast" || "chart" !in norm(t)) && (kw != "music" || norm(t) == "music")))
        }
        if (match != null) {
            used += match.key.ifBlank { norm(match) }
            top += match
        }
    }
    if (top.size < TOP_COMPACT_COUNT) {
        for (t in all) {
            if (top.size >= TOP_COMPACT_COUNT) break
            val k = t.key.ifBlank { norm(t) }
            if (k !in used && "new releases" !in norm(t)) {
                used += k
                top += t
            }
        }
    }

    val moreForYou = pick({ n ->
        n.contains("new release") || n.contains("upcoming") || n.contains("chart") || n.contains("wrapped") ||
            n.contains("new year") || n.contains("echo") || n.contains("trending")
    })
    val genres = pick({ n ->
        listOf(
            "pop", "rock", "indie", "alternative", "dance", "electronic", "classical", "hip-hop", "hip hop",
            "rap", "r&b", "soul", "jazz", "metal", "country", "k-pop", "latin", "afro", "folk", "punk",
            "blues", "funk", "ambient", "reggae", "punjabi", "hindi", "tamil", "telugu", "malayalam",
            "desi", "devotional", "sufi", "instrumental", "acoustic", "lo-fi", "lofi", "ghazal",
        ).any { it in n } && "podcast" !in n && "audiobook" !in n
    })
    val podcasts = if (com.music.spotui.data.api.Features.PODCASTS) {
        pick({ n ->
            listOf(
                "podcast", "arts", "entertainment", "history", "self-care", "business", "technology",
                "comedy", "true crime", "news", "sport", "education", "health", "society", "culture",
                "documentary", "science",
            ).any { it in n }
        })
    } else emptyList()
    val audiobooks = pick({ n ->
        listOf(
            "audiobook", "romance", "self-help", "happiness", "literature", "fiction", "historical",
            "biography", "memoir", "thriller", "fantasy", "sci-fi", "mystery",
        ).any { it in n }
    })
    val moods = pick({ n ->
        listOf(
            "love", "sleep", "mood", "party", "student", "chill", "workout", "focus", "study",
            "gaming", "cooking", "dining", "travel", "commute", "wellness", "kids", "family",
            "summer", "winter", "monsoon", "rain", "romantic", "sad", "happy", "energy", "relax",
            "at home", "feel good",
        ).any { it in n }
    })
    val explore = all.filter { (it.key.ifBlank { norm(it) }) !in used }

    return buildList {
        if (top.isNotEmpty()) add(BrowseSectionUi("sec_top", null, top, isTopCompact = true))
        if (moreForYou.isNotEmpty()) add(BrowseSectionUi("sec_more_for_you", "More for you", moreForYou))
        if (genres.isNotEmpty()) add(BrowseSectionUi("sec_genres", "Genres", genres))
        if (podcasts.isNotEmpty()) add(BrowseSectionUi("sec_podcasts", "Podcasts", podcasts))
        if (audiobooks.isNotEmpty()) add(BrowseSectionUi("sec_audiobooks", "Audiobooks", audiobooks))
        if (moods.isNotEmpty()) add(BrowseSectionUi("sec_moods", "Moods & Activities", moods))
        if (explore.isNotEmpty()) add(BrowseSectionUi("sec_explore", "Explore", explore))
    }
}

@Composable
fun BrowseAllSection(
    onCategoryClick: (genre: String, title: String) -> Unit,
    onSeeAll: (sectionKey: String) -> Unit = {},
) {
    val newReleases = stringResource(R.string.browse_new_releases)
    var retryTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val sections by androidx.compose.runtime.produceState<List<BrowseSectionUi>?>(initialValue = null, newReleases, retryTick) {
        value = null
        val cached = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.music.spotui.data.api.ScreenCache.browseCategories.read().orEmpty()
        }
        fun toFlatSection(raw: List<com.music.spotui.data.api.CachedBrowseCategory>): List<BrowseSectionUi> {
            val filtered = raw.filter {
                com.music.spotui.data.api.Features.PODCASTS || !it.title.contains("odcast", ignoreCase = true)
            }
            if (filtered.isEmpty()) return emptyList()
            val tiles = listOf(BrowseTile(NEW_RELEASES_GENRE, newReleases, Color(0xFFE8115B), "")) +
                filtered.map { c ->
                    val color = runCatching { Color(android.graphics.Color.parseColor(c.color ?: "#333333")) }
                        .getOrDefault(tone(0xFF333333))
                    BrowseTile(c.uri, c.title, color, c.image)
                }
            return normalizeBrowseSections(listOf(BrowseSectionUi("flat", "Explore", tiles))).also {
                BrowseSectionCache.putAll(it)
            }
        }
        if (cached.isNotEmpty()) value = toFlatSection(cached)

        var apiSections = emptyList<app.myspoti.api.BrowseCategorySection>()
        for (attempt in 0 until 3) {
            apiSections = runCatching { app.myspoti.host.android.MyspotiRuntime.api.home.categorySections() }.getOrDefault(emptyList())
            if (apiSections.isNotEmpty()) break
            val flat = runCatching { app.myspoti.host.android.MyspotiRuntime.api.home.categories() }.getOrDefault(emptyList())
            if (flat.isNotEmpty()) {
                apiSections = listOf(app.myspoti.api.BrowseCategorySection(null, flat))
                break
            }
            if (attempt < 2) kotlinx.coroutines.delay(if (attempt == 0) 600L else 1200L)
        }
        if (apiSections.isNotEmpty()) {
            val ui = apiSections.mapIndexedNotNull { idx, sec ->
                val tiles = sec.items
                    .filter { com.music.spotui.data.api.Features.PODCASTS || !it.title.contains("odcast", ignoreCase = true) }
                    .map { c ->
                        val color = runCatching { Color(android.graphics.Color.parseColor(c.color ?: "#333333")) }
                            .getOrDefault(tone(0xFF333333))
                        BrowseTile(c.uri, c.title, color, c.images.firstOrNull()?.url.orEmpty())
                    }
                if (tiles.isEmpty()) null else BrowseSectionUi(
                    id = "api_$idx",
                    title = sec.title?.takeIf { it.isNotBlank() && !it.equals("Browse all", ignoreCase = true) },
                    items = tiles,
                )
            }
            val firstList = ui.firstOrNull()?.let { first ->
                first.copy(items = listOf(BrowseTile(NEW_RELEASES_GENRE, newReleases, Color(0xFFE8115B), "")) + first.items)
            }
            val rawCombined = if (firstList != null) listOf(firstList) + ui.drop(1) else emptyList()
            val normalized = normalizeBrowseSections(rawCombined)
            BrowseSectionCache.putAll(normalized)
            value = normalized
            val mapped = apiSections.flatMap { it.items }.map { c ->
                com.music.spotui.data.api.CachedBrowseCategory(
                    uri = c.uri,
                    title = c.title,
                    color = c.color,
                    image = c.images.firstOrNull()?.url.orEmpty(),
                )
            }
            com.music.spotui.data.api.ScreenCache.browseCategories.write(mapped)
        } else if (cached.isEmpty()) {
            value = emptyList()
        }
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cols = com.music.spotui.ui.components.WindowSize.columnsIn(maxWidth, 2, 220.dp)
            Crossfade(
                targetState = sections,
                animationSpec = tween(220),
                label = "browse_all_grid",
            ) { currentSections ->
                when {
                    currentSections == null -> {
                        com.music.spotui.ui.components.SkeletonBrowseGrid(cols = cols, rows = 5)
                    }
                    currentSections.isEmpty() -> {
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
                            currentSections.forEachIndexed { secIdx, sec ->
                                val showSeeAll = !sec.isTopCompact && sec.items.size > SECTION_PREVIEW_COUNT
                                val visibleItems = if (sec.isTopCompact) {
                                    sec.items.take(TOP_COMPACT_COUNT)
                                } else {
                                    sec.items.take(SECTION_PREVIEW_COUNT)
                                }
                                if (!sec.title.isNullOrBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 16.dp, end = 12.dp, top = if (secIdx == 0) 8.dp else 22.dp, bottom = 8.dp),
                                    ) {
                                        Text(
                                            text = sec.title,
                                            color = AppText,
                                            fontSize = 19.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (showSeeAll) {
                                            Text(
                                                text = stringResource(R.string.stats_see_all),
                                                color = AppMuted,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(50))
                                                    .clickable { onSeeAll(sec.id) }
                                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                }
                                visibleItems.chunked(cols).forEach { rowItems ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        rowItems.forEach { t ->
                                            BrowseCategoryTile(
                                                name = t.title,
                                                color = t.color,
                                                cover = t.image,
                                                compact = sec.isTopCompact,
                                                modifier = Modifier.weight(1f),
                                            ) { onCategoryClick(t.key, t.title) }
                                        }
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
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun BrowseCategoryTile(
    name: String,
    color: Color,
    cover: String,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tileHeight = if (compact) 60.dp else 96.dp
    val imgSize = if (compact) 48.dp else 66.dp
    val imgOffX = if (compact) 12.dp else 14.dp
    val imgOffY = if (compact) 6.dp else 8.dp
    Box(
        modifier = modifier
            .height(tileHeight)
            .clip(RoundedCornerShape(4.dp))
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
                    .size(imgSize)
                    .offset(x = imgOffX, y = imgOffY)
                    .rotate(25f)
                    .clip(RoundedCornerShape(4.dp)),
            )
        }
        Text(
            text = name,
            color = AppText,
            fontSize = if (compact) 13.5.sp else 15.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = if (compact) 16.sp else 18.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth(0.72f)
                .padding(horizontal = if (compact) 10.dp else 12.dp, vertical = if (compact) 9.dp else 11.dp),
        )
    }
}

/** Dedicated full-grid screen opened when tapping "See all" on any Search browse subsection. */
@Composable
fun BrowseSectionScreen(navController: NavController, sectionKey: String) {
    val section = remember(sectionKey) { BrowseSectionCache.get(sectionKey) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(com.music.spotui.ui.theme.PageFill)
            .statusBarsPadding(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 8.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.accessibility_navigate_back),
                tint = AppText,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { navController.navigateUp() }
                    .padding(10.dp)
                    .size(24.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = section?.title.orEmpty(),
                color = AppText,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val cols = com.music.spotui.ui.components.WindowSize.columnsIn(maxWidth, 2, 220.dp)
            LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    top = 4.dp,
                    bottom = com.music.spotui.ui.components.bottomBarsSpace(),
                ),
            ) {
                val rows = section?.items.orEmpty().chunked(cols)
                items(rows.size) { rowIdx ->
                    val rowItems = rows[rowIdx]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowItems.forEach { t ->
                            BrowseCategoryTile(
                                name = t.title,
                                color = t.color,
                                cover = t.image,
                                compact = false,
                                modifier = Modifier.weight(1f),
                            ) {
                                if (t.key == NEW_RELEASES_GENRE) navController.navigate(com.music.spotui.ui.navigation.Routes.NewReleases.route)
                                else navController.navigate(categoryRoute(t.key, t.title))
                            }
                        }
                        repeat(cols - rowItems.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchSuggestionRow(text: String, onSelect: () -> Unit, onFill: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(start = 16.dp, end = 8.dp, top = 11.dp, bottom = 11.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_search_big),
            contentDescription = null,
            tint = AppMuted,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = text,
            color = AppText,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 14.dp),
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(onClick = onFill),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = null,
                tint = AppMuted,
                modifier = Modifier.size(18.dp).rotate(45f),
            )
        }
    }
}

@Composable
fun SearchTopBar() {
    val ctx = LocalContext.current
    remember { com.music.spotui.data.api.ProfileCache.seed(ctx); true }
    androidx.compose.runtime.LaunchedEffect(Unit) { com.music.spotui.data.api.ProfileCache.ensure(ctx) }
    val sidebar = com.music.spotui.ui.components.LocalSidebarController.current
    Row(
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
    ) {
        if (sidebar != null) {
            Box(
                modifier = Modifier
                    .padding(end = 12.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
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

/** Idle white Spotify search bar (`img3` LEFT). */
@Composable
private fun SearchIdleBar(onActivate: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(com.music.spotui.ui.theme.PageFill)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.White)
                .clickable(onClick = onActivate)
                .padding(horizontal = 14.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_search_big),
                contentDescription = null,
                tint = Color(0xFF121212),
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.search_header_field_hint),
                color = Color(0xFF121212).copy(alpha = 0.78f),
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Active dark search bar (`img4`/`img5`/`img6`): ← back, query, × clear, and mic kept inside. */
@Composable
private fun SearchActiveBar(
    text: String,
    focusRequester: androidx.compose.ui.focus.FocusRequester,
    onBack: () -> Unit,
    onTextChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(com.music.spotui.ui.theme.PageFill)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(tone(0xFF2A2A2A))
                .padding(start = 4.dp, end = 6.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onBack),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.accessibility_navigate_back),
                    tint = AppText,
                    modifier = Modifier.size(22.dp),
                )
            }
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                singleLine = true,
                textStyle = androidx.compose.material3.LocalTextStyle.current.copy(color = AppText, fontSize = 15.5.sp, fontWeight = FontWeight.Medium),
                cursorBrush = SolidColor(AppPalette),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 4.dp)
                    .focusRequester(focusRequester),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (text.isEmpty()) {
                            Text(
                                text = stringResource(R.string.search_header_field_hint),
                                color = AppMuted,
                                fontSize = 15.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        inner()
                    }
                },
            )
            if (text.isNotEmpty()) {
                SearchClearButton(focusRequester, AppText.copy(alpha = 0.85f)) { onTextChange("") }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .pressable(0.9f) { launchVoiceSearch(context) },
            ) {
                Icon(
                    imageVector = Icons.Outlined.Mic,
                    contentDescription = stringResource(R.string.voice_search),
                    tint = AppText,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
fun SearchStickyBar(
    text: String,
    onFocusChange: (Boolean) -> Unit = {},
    focusRequester: androidx.compose.ui.focus.FocusRequester? = null,
    onTextChange: (String) -> Unit,
) {
    val ownFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val fieldFocus = focusRequester ?: ownFocus
    LaunchedEffect(Unit) { onFocusChange(false) }
    SearchActiveBar(
        text = text,
        focusRequester = fieldFocus,
        onBack = { onTextChange("") },
        onTextChange = onTextChange,
        onSubmit = {},
    )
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
