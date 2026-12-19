package com.music.spotui.radio.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import app.myspoti.engine.R
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.integration.compose.placeholder
import com.music.spotui.radio.RadioFavoritesStore
import com.music.spotui.radio.RadioPlayer
import com.music.spotui.radio.RadioStation
import com.music.spotui.ui.components.FindInListField
import com.music.spotui.ui.components.pressable
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppBackground
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.headerTint

/**
 * The Live Radio screen: search the radio-browser.info directory, browse a handful of popular
 * genres, and keep favorites (see [LiveRadioState]). Deliberately its own small screen rather than
 * reusing Library's list/grid machinery — stations have no album, no artist, no duration, so little
 * of that machinery would apply.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun LiveRadioScreen(navController: NavController) {
    val state = rememberLiveRadioState()
    val favorites = RadioFavoritesStore.list()
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) {
        com.music.spotui.ui.navigation.TabReselect.liveRadio.collect {
            if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) {
                listState.animateScrollToItem(0)
            }
        }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    // "Move": a handle on each favorite, to put them in another order (again: done), as on a playlist.
    var moving by remember { mutableStateOf(false) }
    val reordering = moving && favorites.size > 1 && state.browsing
    val drag = rememberRadioFavoriteDrag(listState) { "fav-$it" }
    drag.ids = favorites.map { it.stationUuid }
    LaunchedEffect(favorites, reordering) { drag.settle() }
    val shownFavorites = drag.order?.takeIf { reordering }?.mapNotNull { id -> favorites.firstOrNull { it.stationUuid == id } } ?: favorites

    Box(Modifier.fillMaxSize().background(com.music.spotui.ui.theme.PageFill)) {
        PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = { state.refresh() }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = androidx.compose.foundation.layout.PaddingValues(
            bottom = com.music.spotui.ui.components.bottomBarsSpace())) {
            item {
                Column(
                    Modifier.fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(headerTint(Color(0xFF1C6E7A), 0f), com.music.spotui.ui.theme.PageFade)))
                        .statusBarsPadding().padding(horizontal = 16.dp),
                ) {
                    Spacer(Modifier.height(56.dp))
                    Image(
                        painterResource(R.drawable.live_radio_cover), null,
                        modifier = Modifier.align(Alignment.CenterHorizontally).size(120.dp).clip(RoundedCornerShape(6.dp)),
                    )
                    Text(stringResource(R.string.live_radio_title), color = AppText, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 16.dp))
                    Text(stringResource(R.string.live_radio_subtitle), color = AppMuted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                    Spacer(Modifier.height(14.dp))
                    FindInListField(state.query, { state.query = it }, stringResource(R.string.live_radio_search_hint), Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    var showAddStream by remember { mutableStateOf(false) }
                    if (showAddStream) AddCustomStreamDialog { showAddStream = false }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(Modifier.weight(1f)) {
                            ShuffleButton(RadioPlayer.shuffling.value) {
                                scope.launch { announceShuffle(context, RadioPlayer.shuffle()) }
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .height(44.dp)
                                .clip(RoundedCornerShape(50))
                                .background(com.music.spotui.ui.theme.AppSurfaceElevated)
                                .pressable(0.96f) { showAddStream = true }
                                .padding(horizontal = 14.dp),
                        ) {
                            Text(
                                text = "+ " + stringResource(R.string.aa_radio_add_stream),
                                color = AppText,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                    // Explicit live stream status banner (Connecting / Buffering / Reconnecting / Stream Ended / Error + Retry).
                    val activeStation = RadioPlayer.startedStation()
                    val status = RadioPlayer.streamStatus.value
                    val errorMsg = RadioPlayer.streamErrorMessage.value
                    val ended = activeStation != null && status == RadioPlayer.StreamStatus.ENDED
                    val failed = activeStation != null && (status == RadioPlayer.StreamStatus.ERROR || ended)
                    val buffering = activeStation != null && !failed && (com.music.spotui.di.SongPlayer.isBuffering || status == RadioPlayer.StreamStatus.BUFFERING || status == RadioPlayer.StreamStatus.CONNECTING || status == RadioPlayer.StreamStatus.RECONNECTING)
                    if (activeStation != null && (buffering || failed)) {
                        val statusText = when {
                            ended -> errorMsg.ifBlank { stringResource(R.string.aa_yt_live_status_ended) }
                            failed -> errorMsg.ifBlank { stringResource(R.string.aa_radio_status_error) }
                            status == RadioPlayer.StreamStatus.RECONNECTING -> stringResource(R.string.aa_radio_status_reconnecting)
                            status == RadioPlayer.StreamStatus.CONNECTING -> stringResource(R.string.aa_radio_status_connecting)
                            else -> stringResource(R.string.aa_radio_status_buffering)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .padding(top = 10.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(com.music.spotui.ui.theme.AppSurfaceElevated)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = statusText,
                                color = if (failed) Color(0xFFF15E6C) else AppAccent,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (failed) {
                                Text(
                                    text = stringResource(R.string.aa_retry),
                                    color = AppAccent,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.pressable(0.92f) { RadioPlayer.retryCurrent() },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }

            val customStreams = com.music.spotui.radio.RadioCustomStreams.streams
            if (customStreams.isNotEmpty() && state.browsing) {
                item(key = "custom-header") { SectionTitle(stringResource(R.string.aa_radio_custom_section)) }
                itemsIndexed(customStreams, key = { _, s -> "custom-${s.stationUuid}" }) { _, s ->
                    StationRow(s, isCustom = true)
                }
                item { Spacer(Modifier.height(8.dp)) }
            }

            if (favorites.isNotEmpty() && state.browsing) {
                item(key = "fav-header") {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(end = 4.dp)) {
                        Box(Modifier.weight(1f)) { SectionTitle(stringResource(R.string.live_radio_favorites)) }
                        if (favorites.size > 1) Icon(
                            Icons.Default.DragHandle,
                            contentDescription = stringResource(if (moving) R.string.done else R.string.edit_playlist_items_move_chip),
                            tint = if (moving) AppAccent else AppText.copy(alpha = 0.8f),
                            modifier = Modifier.size(com.music.spotui.ui.components.MinTouch).pressable(0.9f) { moving = !moving }.wrapContentSize().size(26.dp),
                        )
                    }
                }
                if (reordering) item(key = "fav-hint") {
                    Text(stringResource(R.string.live_radio_reorder_hint), color = AppMuted, fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                }
                itemsIndexed(shownFavorites, key = { _, s -> "fav-${s.stationUuid}" }) { _, s ->
                    StationRow(
                        s,
                        rowModifier = if (reordering) movableFavorite(drag, s.stationUuid, com.music.spotui.ui.theme.tone(0xFF2A2A2A)) else Modifier,
                        handle = if (reordering) drag.handle(s.stationUuid) else null,
                    )
                }
                item { Spacer(Modifier.height(8.dp)) }
            }

            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    val ytOn = state.ytLiveMode
                    Text(
                        stringResource(R.string.aa_yt_live_discovery_chip),
                        color = if (ytOn) com.music.spotui.ui.theme.AppOnAccent else AppText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(50))
                            .background(if (ytOn) Color(0xFFEF4444) else com.music.spotui.ui.theme.tone(0xFF2A2A2A))
                            .pressable(0.95f) { state.toggleYtLiveMode() }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                    for (g in state.genres) {
                        val on = g == state.genre && !ytOn
                        Text(
                            g, color = if (on) com.music.spotui.ui.theme.AppOnAccent else AppText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(50))
                                .background(if (on) AppAccent else com.music.spotui.ui.theme.tone(0xFF2A2A2A))
                                .pressable(0.95f) { state.pick(g) }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }
            }

            item {
                SectionTitle(
                    when {
                        state.ytLiveMode -> stringResource(R.string.aa_yt_live_discovery_chip)
                        state.query.isNotBlank() -> stringResource(R.string.live_radio_search_results)
                        state.genre.isNotBlank() -> state.genre.replaceFirstChar { it.uppercase() }
                        else -> stringResource(R.string.live_radio_popular)
                    },
                )
            }

            // Said even over the curated picks: what follows them is missing.
            if (state.error) item {
                Text(stringResource(R.string.live_radio_error), color = AppMuted, fontSize = 14.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 16.dp))
            }
            val results = state.results
            when {
                state.loading && results == null -> item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AppAccent)
                    }
                }
                results?.isEmpty() == true && !state.error -> item {
                    Text(stringResource(R.string.live_radio_no_results), color = AppMuted, fontSize = 14.sp,
                        modifier = Modifier.fillMaxWidth().padding(32.dp), textAlign = TextAlign.Center)
                }
                else -> itemsIndexed(results.orEmpty(), key = { _, s -> s.stationUuid }) { _, s ->
                    StationRow(s)
                }
            }
        }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.statusBarsPadding().padding(12.dp).size(40.dp).clip(CircleShape)
                .background(AppBackground.copy(alpha = 0.4f)).pressable { navController.navigateUp() },
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.accessibility_navigate_back), tint = AppText)
        }
        var menuOpen by remember { mutableStateOf(false) }
        val inLibrary = com.music.spotui.radio.RadioFeaturePref.showInLibrary
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(AppBackground.copy(alpha = 0.4f))
                    .pressable { menuOpen = true },
            ) {
                Icon(Icons.Default.MoreVert, stringResource(R.string.content_description_context_menu), tint = AppText)
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(
                                if (inLibrary) R.string.whats_new_remove_library
                                else R.string.live_radio_add_to_library,
                            ),
                        )
                    },
                    onClick = {
                        menuOpen = false
                        com.music.spotui.radio.RadioFeaturePref.setShowInLibrary(context, !inLibrary)
                    },
                )
            }
        }
    }
}

/** The pill under the search field: plays a random station of the whole directory; a spinner while one is looked for. */
@Composable
private fun ShuffleButton(busy: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(50)).background(AppAccent)
            .pressable(0.97f) { if (!busy) onClick() }.padding(horizontal = 16.dp),
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.Black, strokeWidth = 2.dp)
        else Icon(painterResource(R.drawable.ic_shuffle), null, tint = Color.Black, modifier = Modifier.size(20.dp))
        Text(stringResource(R.string.live_radio_shuffle), color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = AppText, fontSize = 17.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
}

@Composable
private fun StationRow(
    station: RadioStation,
    rowModifier: Modifier = Modifier,
    handle: Modifier? = null,
    isCustom: Boolean = false,
) {
    val currentId by com.music.spotui.di.Graph.currentSongState.songId
    val current = currentId == RadioPlayer.songIdFor(station)
    val playing = current && com.music.spotui.di.Graph.currentSongState.playingState.value
    val fav = RadioFavoritesStore.favorites.containsKey(station.stationUuid)
    var menuOpen by remember { mutableStateOf(false) }
    var customizeOpen by remember { mutableStateOf(false) }

    if (customizeOpen) {
        CustomizeRadioCoverSheet(station = station, onDismiss = { customizeOpen = false })
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = rowModifier.fillMaxWidth().pressable(0.97f) { RadioPlayer.play(station) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Box(Modifier.size(48.dp)) {
            RadioStationCover(
                station = station,
                compact = true,
                modifier = Modifier.matchParentSize().clip(RoundedCornerShape(6.dp)),
            )
            if (playing) com.music.spotui.ui.components.PlayingBars(Modifier.align(Alignment.Center))
        }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(station.name, color = if (current) AppAccent else AppText, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val badge = com.music.spotui.radio.YouTubeLiveStations.classifyBadge(station)
                if (badge == com.music.spotui.ui.components.BadgeKind.YT_LIVE) {
                    com.music.spotui.ui.components.CompactSourceBadge(com.music.spotui.ui.components.BadgeKind.YT_LIVE)
                } else if (station.hls) {
                    com.music.spotui.ui.components.CompactSourceBadge(com.music.spotui.ui.components.BadgeKind.LIVE_RADIO)
                }
                val subtitle = stationSubtitle(station)
                if (subtitle.isNotBlank()) Text(subtitle, color = AppMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (handle != null) {
            Icon(
                Icons.Default.DragHandle,
                contentDescription = stringResource(R.string.edit_playlist_items_move_chip),
                tint = AppText.copy(alpha = 0.7f),
                modifier = handle.size(28.dp),
            )
        } else {
            Icon(
                painterResource(if (fav) R.drawable.ic_favorite_filled else R.drawable.ic_favorite),
                contentDescription = stringResource(if (fav) R.string.live_radio_unfavorite else R.string.live_radio_favorite),
                tint = if (fav) AppAccent else AppText,
                modifier = Modifier.size(24.dp).pressable(0.9f) { RadioFavoritesStore.toggle(station) },
            )
            val context = androidx.compose.ui.platform.LocalContext.current
            Box {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.content_description_context_menu),
                    tint = AppMuted,
                    modifier = Modifier.size(32.dp).pressable(0.9f) { menuOpen = true }.wrapContentSize().size(20.dp),
                )
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (station.isYouTubeLive) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.aa_yt_live_share_link)) },
                            onClick = {
                                menuOpen = false
                                RadioPlayer.share(context, stationOverride = station)
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.aa_radio_cover_customize)) },
                        onClick = { menuOpen = false; customizeOpen = true },
                    )
                    if (isCustom || station.stationUuid.startsWith(com.music.spotui.radio.RadioCustomStreams.CUSTOM_ID_PREFIX) ||
                        station.stationUuid.startsWith(com.music.spotui.radio.YouTubeLiveStations.ID_PREFIX)
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.aa_radio_delete_stream), color = Color(0xFFF15E6C)) },
                            onClick = {
                                menuOpen = false
                                com.music.spotui.radio.RadioCustomStreams.remove(station.stationUuid)
                            },
                        )
                    }
                }
            }
        }
    }
}
