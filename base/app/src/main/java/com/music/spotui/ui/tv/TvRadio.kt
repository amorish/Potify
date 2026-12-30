/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.ui.tv

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.myspoti.engine.R
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.integration.compose.placeholder
import com.music.spotui.di.Graph
import com.music.spotui.radio.RADIO_REGIONS
import com.music.spotui.radio.RadioFavoritesStore
import com.music.spotui.radio.RadioPlayer
import com.music.spotui.radio.RadioStation
import com.music.spotui.radio.radioRegionByCode
import com.music.spotui.radio.ui.announceShuffle
import com.music.spotui.radio.ui.rememberLiveRadioState
import com.music.spotui.radio.ui.stationSubtitle
import com.music.spotui.ui.components.EqualizerBars
import com.music.spotui.ui.theme.AppSans
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Android TV Live Radio screen matching Spotify TV styling and mobile Live Radio capabilities:
 * - Search bar (station name or UUID), Shuffle random station button, Refresh action.
 * - Region picker dialog + Genre filter chips (`state.genres`).
 * - Saved Favorites section + Popular / Search results with live playing equalizer bars & heart toggle.
 */
@Composable
internal fun TvRadio(onPlayed: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = rememberLiveRadioState()
    val favorites = RadioFavoritesStore.list()
    var showRegions by remember { mutableStateOf(false) }

    if (showRegions) {
        TvRadioRegionDialog(
            selectedCode = state.region,
            onPick = { code ->
                state.pickRegion(code)
                showRegions = false
            },
            onDismiss = { showRegions = false },
        )
    }

    TvRadioContent(
        query = state.query,
        regionCode = state.region,
        genres = state.genres,
        selectedGenre = state.genre,
        favorites = if (state.browsing) favorites else emptyList(),
        results = state.results,
        error = state.error,
        shuffling = RadioPlayer.shuffling.value,
        onQuery = { state.query = it },
        onClearQuery = { state.query = "" },
        onPickRegion = { showRegions = true },
        onPickGenre = { state.pick(it) },
        onRefresh = { state.refresh() },
        onShuffle = {
            scope.launch {
                val res = RadioPlayer.shuffle()
                if (res == RadioPlayer.Shuffled.STARTED) onPlayed()
                else announceShuffle(context, res)
            }
        },
        onPlayStation = { s ->
            RadioPlayer.play(s)
            onPlayed()
        },
        onToggleFavorite = { s -> RadioFavoritesStore.toggle(s) },
    )
}

@Composable
internal fun TvRadioContent(
    query: String,
    regionCode: String,
    genres: List<String>,
    selectedGenre: String,
    favorites: List<RadioStation>,
    results: List<RadioStation>?,
    error: Boolean,
    shuffling: Boolean,
    onQuery: (String) -> Unit,
    onClearQuery: () -> Unit,
    onPickRegion: () -> Unit,
    onPickGenre: (String) -> Unit,
    onRefresh: () -> Unit,
    onShuffle: () -> Unit,
    onPlayStation: (RadioStation) -> Unit,
    onToggleFavorite: (RadioStation) -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    var barFocused by remember { mutableStateOf(false) }
    val selectedRegion = radioRegionByCode(regionCode)
    val listState = rememberLazyListState()

    Column(Modifier.fillMaxSize().background(TvBg).padding(top = 8.dp)) {
        // Header: title + compact search field + Shuffle + Refresh.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = TvSpace.start),
        ) {
            Column(Modifier.width(236.dp)) {
                Text(stringResource(R.string.live_radio_title), style = TvType.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.live_radio_subtitle), style = TvType.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            TvSearchBarField(
                query = query,
                onQuery = onQuery,
                onSubmit = {},
                onClear = onClearQuery,
                barFocused = barFocused,
                onFocused = { barFocused = it },
                modifier = Modifier.weight(1f),
            )
            if (shuffling) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.height(34.dp).clip(RoundedCornerShape(50)).background(TvAccent).padding(horizontal = 18.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = Color.Black, strokeWidth = 2.dp)
                }
            } else {
                TvActionPill(
                    painter = painterResource(R.drawable.ic_player_shuffle),
                    label = stringResource(R.string.live_radio_shuffle),
                    filledAccent = true,
                    modifier = Modifier.focusRequester(firstFocus),
                    onClick = onShuffle,
                )
            }
            TvIconButton(
                icon = Icons.Default.Refresh,
                label = stringResource(R.string.retry_button),
                size = 38.dp,
                tint = Color.White,
                base = TvCard,
                onClick = onRefresh,
            )
        }

        Spacer(Modifier.height(14.dp))

        // Filter row: Region dropdown pill + Genre chips.
        LazyRow(
            contentPadding = PaddingValues(horizontal = TvSpace.start),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item("region") {
                val regionOn = regionCode.isNotBlank()
                var regFocused by remember { mutableStateOf(false) }
                val bg by animateColorAsState(
                    when {
                        regionOn -> TvAccent
                        regFocused -> Color(0xFF3E3E3E)
                        else -> TvCard
                    },
                    tween(130),
                    label = "tvRegBg",
                )
                val fg = if (regionOn) Color.Black else Color.White
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(50))
                        .background(bg)
                        .tvConditionalBorder(regFocused && !regionOn, RoundedCornerShape(50), 2.dp, Color.White)
                        .onFocusChanged { regFocused = it.isFocused }
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onPickRegion)
                        .padding(start = 16.dp, end = 12.dp),
                ) {
                    Text(
                        if (regionOn) selectedRegion.label else stringResource(R.string.live_radio_region),
                        color = fg,
                        fontFamily = AppSans,
                        fontSize = 13.sp,
                        fontWeight = if (regionOn) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                    Icon(Icons.Default.KeyboardArrowDown, null, tint = fg, modifier = Modifier.size(16.dp).padding(start = 2.dp))
                }
            }
            items(genres, key = { it }) { g ->
                TvFilterChip(
                    label = g.replaceFirstChar { it.uppercase() },
                    selected = g == selectedGenre,
                    onClick = { onPickGenre(g) },
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Favorites + Results.
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).tvScrollbar(listState),
            contentPadding = PaddingValues(start = TvSpace.start, end = TvSpace.start, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (favorites.isNotEmpty()) {
                item("fav-title") {
                    TvSectionTitle(stringResource(R.string.live_radio_favorites), Modifier.padding(top = 4.dp))
                }
                itemsIndexed(favorites, key = { _, s -> "fav-${s.stationUuid}" }) { _, s ->
                    TvRadioStationRow(s, onPlay = { onPlayStation(s) }, onToggleFavorite = { onToggleFavorite(s) })
                }
                item("fav-gap") { Spacer(Modifier.height(12.dp)) }
            }

            item("res-title") {
                val regionLabel = selectedRegion.label.takeIf { regionCode.isNotBlank() }
                val genreLabel = selectedGenre.takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase() }
                val heading = when {
                    query.isNotBlank() -> stringResource(R.string.live_radio_search_results)
                    genreLabel != null && regionLabel != null -> "$genreLabel · $regionLabel"
                    genreLabel != null -> genreLabel
                    regionLabel != null -> regionLabel
                    else -> stringResource(R.string.live_radio_popular)
                }
                TvSectionTitle(heading, Modifier)
            }

            if (error) {
                item("err") {
                    Text(
                        stringResource(R.string.live_radio_error),
                        style = TvType.bodyMedium,
                        color = TvSubtle,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                }
            }
            when {
                results == null && !error -> item("loading") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 36.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = TvAccent)
                    }
                }
                results?.isEmpty() == true && !error -> item("empty") {
                    Text(
                        stringResource(R.string.live_radio_no_results),
                        style = TvType.bodyMedium,
                        color = TvSubtle,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                }
                else -> itemsIndexed(results.orEmpty(), key = { i, s -> "res-$i-${s.stationUuid}" }) { _, s ->
                    TvRadioStationRow(s, onPlay = { onPlayStation(s) }, onToggleFavorite = { onToggleFavorite(s) })
                }
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { delay(80); firstFocus.requestFocus() } }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun TvRadioStationRow(
    station: RadioStation,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val currentId by Graph.currentSongState.songId
    val current = currentId == RadioPlayer.songIdFor(station)
    val playing = current && Graph.currentSongState.playingState.value
    val fav = RadioFavoritesStore.favorites.containsKey(station.stationUuid)
    var rowFocused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(if (rowFocused) Color(0x33FFFFFF) else TvSurface, tween(120), label = "tvRadBg")

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .tvConditionalBorder(rowFocused, RoundedCornerShape(8.dp), 1.5.dp, Color.White.copy(alpha = 0.78f))
            .padding(start = 10.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(6.dp))
                .onFocusChanged { rowFocused = it.isFocused }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onPlay),
        ) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(4.dp)).background(TvCard), contentAlignment = Alignment.Center) {
                GlideImage(
                    model = station.favicon,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    loading = placeholder(R.drawable.live_radio_cover),
                    failure = placeholder(R.drawable.live_radio_cover),
                    modifier = Modifier.fillMaxSize(),
                )
                if (playing) {
                    Box(Modifier.fillMaxSize().background(Color(0x88000000)), contentAlignment = Alignment.Center) {
                        EqualizerBars(active = true, tint = TvAccent, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Column(Modifier.weight(1f).padding(start = 14.dp, end = 10.dp)) {
                Text(
                    text = station.name,
                    style = TvType.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (current) TvAccent else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = stationSubtitle(station)
                if (subtitle.isNotBlank()) {
                    Text(subtitle, style = TvType.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        TvIconButton(
            painter = painterResource(if (fav) R.drawable.ic_radio_heart_filled else R.drawable.ic_radio_heart),
            label = stringResource(if (fav) R.string.live_radio_unfavorite else R.string.live_radio_favorite),
            size = 36.dp,
            tint = if (fav) TvAccent else Color.White,
            base = Color.Transparent,
            iconFraction = 0.54f,
            onClick = onToggleFavorite,
        )
    }
}

@Composable
private fun TvRadioRegionDialog(
    selectedCode: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(420.dp)
                .clip(RoundedCornerShape(TvSpace.dialogCorner))
                .background(TvDialogBg)
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(TvSpace.dialogCorner))
                .padding(18.dp),
        ) {
            Text(
                stringResource(R.string.live_radio_region_title),
                style = TvType.titleLarge,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            )
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(RADIO_REGIONS, key = { it.code.ifEmpty { "ALL" } }) { region ->
                    val selected = region.code == selectedCode
                    var focused by remember { mutableStateOf(false) }
                    val bg by animateColorAsState(if (focused) TvCardRaised else Color.Transparent, tween(110), label = "tvRegRow")
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(bg)
                            .tvConditionalBorder(focused, RoundedCornerShape(8.dp), 1.5.dp, Color.White)
                            .onFocusChanged { focused = it.isFocused }
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onPick(region.code) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(
                            if (region.code.isBlank()) stringResource(R.string.live_radio_region_all) else region.label,
                            style = TvType.bodyLarge,
                            color = if (selected) TvAccent else Color.White,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.weight(1f),
                        )
                        if (selected) {
                            Icon(Icons.Default.Check, null, tint = TvAccent, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
