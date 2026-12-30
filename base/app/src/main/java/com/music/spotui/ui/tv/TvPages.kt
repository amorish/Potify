/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.ui.tv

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import app.myspoti.api.MediaCard
import app.myspoti.engine.R
import app.myspoti.host.android.MyspotiRuntime
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.music.spotui.audiobook.FreeAudiobooks
import com.music.spotui.audiobook.LibriVoxBook
import com.music.spotui.data.api.Response
import com.music.spotui.data.entity.ArtistOverviewModel
import com.music.spotui.data.entity.LibraryEntry
import com.music.spotui.data.entity.PodcastModel
import com.music.spotui.data.entity.ShowPage
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.preferences.EpisodeFilter
import com.music.spotui.di.Graph
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.components.EpisodeProgressBar
import com.music.spotui.ui.components.episodeClock
import com.music.spotui.ui.components.episodeDateLabel
import com.music.spotui.ui.components.episodeMinutes
import com.music.spotui.ui.theme.AppSans
import com.music.spotui.ui.viewmodel.PlayerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import kotlin.math.roundToInt

internal sealed interface TvPage {
    data class Songs(val entry: LibraryEntry) : TvPage
    data class Artist(val id: String, val name: String) : TvPage
    data class Show(val id: String, val name: String) : TvPage
}

@Composable
internal fun TvArtist(page: TvPage.Artist, onOpen: (TvPage) -> Unit, onPlayed: () -> Unit) {
    val vm: PlayerViewModel = viewModel()
    var overview by remember(page) { mutableStateOf<ArtistOverviewModel?>(null) }
    var failed by remember(page) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(page, attempt) {
        failed = false
        Graph.api.getArtistOverview(page.name, page.id).collect { r ->
            when (r) {
                is Response.Success -> overview = r.data
                is Response.Loading -> Unit
                else -> if (overview == null) failed = true
            }
        }
    }
    val o = overview
    when {
        failed && o == null -> TvRetry { attempt++ }
        o == null -> TvShelfSkeleton(rows = 2)
        else -> TvArtistPage(o, onOpen) { index, shuffled ->
            val songs = o.topTracks.map { it.song }
            val s = songs.getOrNull(index) ?: return@TvArtistPage
            vm.updateShuffleState(shuffled)
            vm.updateQueue(songs)
            SongPlayer.playSong(s.url, contextUri = "spotify:artist:${o.id}", songs = songs)
            vm.updateSongState(s.coverUri, s.title, s.singer, true, s.id, index)
            onPlayed()
        }
    }
}

/**
 * Two-column Spotify-TV Artist page (`artist.png` + tab screenshots):
 * - Left fixed column: Name, verified badge, monthly listeners, short bio, Follow / Shuffle / Play.
 * - Right column: `All | Popular | Discography | Featuring | Fans also like` pill tabs.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TvArtistPage(
    o: ArtistOverviewModel,
    onOpen: (TvPage) -> Unit,
    initialTab: Int = 0,
    onPlayTrack: (index: Int, shuffle: Boolean) -> Unit,
) {
    val playFocus = remember { FocusRequester() }
    var selectedTab by remember(o.id) { mutableIntStateOf(initialTab) }
    val wantLogo = com.music.spotui.data.preferences.ArtistLogoPref.on && !com.music.spotui.data.DataSaver.active
    var artistMedia by remember(o.name, o.id, wantLogo) {
        mutableStateOf(
            if (wantLogo) com.music.spotui.data.api.AppleArtistMedia.cached(o.name, o.id)
                ?: com.music.spotui.data.api.AppleArtistMedia.ArtistMedia()
            else com.music.spotui.data.api.AppleArtistMedia.ArtistMedia(),
        )
    }
    LaunchedEffect(o.name, o.id, wantLogo) {
        if (wantLogo && artistMedia.preferredBadgeUrl == null) {
            artistMedia = com.music.spotui.data.api.AppleArtistMedia.resolve(o.name, o.id)
        }
    }
    val tabs = listOf(
        stringResource(R.string.tv_tab_all),
        stringResource(R.string.tv_tab_popular),
        stringResource(R.string.tv_tab_discography),
        stringResource(R.string.tv_tab_featuring),
        stringResource(R.string.tv_tab_fans_also_like),
    )

    TvArtistHero(
        imageUrl = o.headerImage.ifBlank { o.avatarImage },
        seed = o.name,
        modifier = Modifier.fillMaxSize(),
    ) {
        Row(
            Modifier.fillMaxSize().padding(start = TvSpace.detailStart, end = TvSpace.start, top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(32.dp),
        ) {
            // Left fixed hero column.
            Column(
                Modifier.width(292.dp).fillMaxSize().padding(bottom = 44.dp),
                verticalArrangement = Arrangement.Bottom,
            ) {
                com.music.spotui.ui.components.ArtistNameOrLogo(
                    name = o.name,
                    logoUrl = artistMedia.preferredBadgeUrl,
                    logoAspect = artistMedia.logoAspect,
                    tintWhite = artistMedia.tintBadgeWhite,
                    maxHeight = 52.dp,
                    maxWidth = 260.dp,
                ) {
                    Text(o.name, style = TvType.displayMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (o.verified) {
                    Spacer(Modifier.height(8.dp))
                    TvVerifiedRow()
                }
                o.worldRank?.takeIf { it > 0 }?.let { rank ->
                    Text(
                        stringResource(R.string.artist_world_rank, rank),
                        style = TvType.bodySmall.copy(color = Color.White.copy(alpha = 0.85f)),
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                o.monthlyListeners?.let {
                    Text(
                        stringResource(R.string.monthly_listeners_text, NumberFormat.getIntegerInstance().format(it)),
                        style = TvType.bodySmall,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                if (!o.biography.isNullOrBlank()) {
                    Text(
                        o.biography,
                        style = TvType.bodySmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
                Spacer(Modifier.height(18.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val artistUri = "spotify:artist:${o.id}"
                    val isFollowing = SongPlayer.library[artistUri] == true
                    if (o.id.isNotBlank() && !o.id.contains(':')) {
                        TvActionPill(
                            icon = null,
                            label = stringResource(if (isFollowing) R.string.curation_button_following_state_text else R.string.curation_button_follow_state_text),
                            selected = isFollowing,
                            onClick = { SongPlayer.setSaved(artistUri, !isFollowing) },
                        )
                    }
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_player_shuffle),
                        label = stringResource(R.string.immersive_shell_shuffle),
                        size = 44.dp,
                        tint = Color.White,
                        base = TvCard,
                        iconFraction = 0.46f,
                    ) {
                        if (o.topTracks.isNotEmpty()) onPlayTrack(o.topTracks.indices.random(), true)
                    }
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_bc_play),
                        label = stringResource(R.string.immersive_player_play),
                        size = 54.dp,
                        tint = Color.Black,
                        base = TvAccent,
                        iconFraction = 0.56f,
                        modifier = Modifier.focusRequester(playFocus),
                    ) {
                        if (o.topTracks.isNotEmpty()) onPlayTrack(0, false)
                    }
                }
            }

            // Right tabbed content column.
            Column(Modifier.weight(1f).fillMaxSize()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(bottom = 16.dp),
                ) {
                    tabs.forEachIndexed { idx, label ->
                        TvFilterChip(label = label, selected = selectedTab == idx) { selectedTab = idx }
                    }
                }
                when (selectedTab) {
                    0 -> {
                        LazyColumn(
                            Modifier.weight(1f).focusRestorer(),
                            contentPadding = PaddingValues(bottom = 44.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            if (o.topTracks.isNotEmpty()) item("pop") {
                                TvCompactShelf(stringResource(R.string.tv_tab_popular)) {
                                    itemsIndexed(o.topTracks.take(8), key = { i, t -> "$i:${t.song.url}" }) { idx, t ->
                                        val songTag = listOf(stringResource(R.string.share_tab_song), t.song.album).filter { it.isNotBlank() }.joinToString(" · ")
                                        TvAlbumCard(t.song.title, songTag, t.song.coverUri, 128.dp) { onPlayTrack(idx, false) }
                                    }
                                }
                            }
                            val releases = o.popularReleases.filter { it.spotifyId.isNotBlank() }
                            if (releases.isNotEmpty()) item("rel") {
                                TvCompactShelf(stringResource(R.string.popular_releases_section_title)) {
                                    itemsIndexed(releases, key = { i, a -> "$i:${a.spotifyId}" }) { _, a ->
                                        TvAlbumCard(a.name, a.year, a.coverUri, 128.dp) {
                                            onOpen(TvPage.Songs(LibraryEntry(a.spotifyId, a.name, a.artists, a.coverUri, isPlaylist = false, uri = "spotify:album:${a.spotifyId}")))
                                        }
                                    }
                                }
                            }
                            val featuring = o.featuring.filter { it.uri.isNotBlank() || it.spotifyId.isNotBlank() }
                            if (featuring.isNotEmpty()) item("feat") {
                                TvCompactShelf(stringResource(R.string.artist_featuring_title, o.name)) {
                                    itemsIndexed(featuring, key = { i, p -> "$i:${p.uri.ifBlank { p.spotifyId }}" }) { _, p ->
                                        TvAlbumCard(p.name, p.subtitle, p.coverUri, 128.dp) {
                                            onOpen(TvPage.Songs(p))
                                        }
                                    }
                                }
                            }
                            val artistPlaylists = o.artistPlaylists.filter { it.uri.isNotBlank() || it.spotifyId.isNotBlank() }
                            if (artistPlaylists.isNotEmpty()) item("artistPl") {
                                TvCompactShelf(stringResource(R.string.artist_playlists_title)) {
                                    itemsIndexed(artistPlaylists, key = { i, p -> "$i:${p.uri.ifBlank { p.spotifyId }}" }) { _, p ->
                                        TvAlbumCard(p.name, p.subtitle, p.coverUri, 128.dp) {
                                            onOpen(TvPage.Songs(p))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        val popState = rememberLazyListState()
                        LazyColumn(
                            state = popState,
                            modifier = Modifier.weight(1f).focusRestorer().tvScrollbar(popState),
                            contentPadding = PaddingValues(end = 14.dp, bottom = 44.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            itemsIndexed(o.topTracks.take(10), key = { i, t -> "$i:${t.song.url}" }) { i, t ->
                                TvSongRow(t.song, number = null) { onPlayTrack(i, false) }
                            }
                        }
                    }
                    2 -> {
                        val releases = o.popularReleases.filter { it.spotifyId.isNotBlank() }
                        LazyColumn(
                            Modifier.weight(1f).focusRestorer(),
                            contentPadding = PaddingValues(bottom = 44.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            releases.firstOrNull()?.let { latest ->
                                item("latest") {
                                    Column {
                                        TvSectionTitle(stringResource(R.string.tv_latest_release), Modifier)
                                        Spacer(Modifier.height(8.dp))
                                        TvAlbumCard(latest.name, latest.year, latest.coverUri, 144.dp) {
                                            onOpen(TvPage.Songs(LibraryEntry(latest.spotifyId, latest.name, latest.artists, latest.coverUri, isPlaylist = false, uri = "spotify:album:${latest.spotifyId}")))
                                        }
                                    }
                                }
                            }
                            if (releases.size > 1) item("albums") {
                                TvCompactShelf(stringResource(R.string.assisted_curation_search_filter_albums)) {
                                    itemsIndexed(releases.drop(1), key = { i, a -> "$i:${a.spotifyId}" }) { _, a ->
                                        TvAlbumCard(a.name, a.year, a.coverUri, 128.dp) {
                                            onOpen(TvPage.Songs(LibraryEntry(a.spotifyId, a.name, a.artists, a.coverUri, isPlaylist = false, uri = "spotify:album:${a.spotifyId}")))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    3 -> {
                        val featuring = o.featuring.filter { it.uri.isNotBlank() || it.spotifyId.isNotBlank() }
                        val artistPlaylists = o.artistPlaylists.filter { it.uri.isNotBlank() || it.spotifyId.isNotBlank() }
                        val appears = o.appearsOn.filter { it.spotifyId.isNotBlank() }
                        if (featuring.isEmpty() && artistPlaylists.isEmpty()) {
                            LazyVerticalGrid(
                                GridCells.Adaptive(130.dp),
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(bottom = 44.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                itemsIndexed(appears, key = { i, a -> "$i:${a.spotifyId}" }) { _, a ->
                                    TvAlbumCard(a.name, a.artists.ifBlank { a.year }, a.coverUri, 128.dp) {
                                        onOpen(TvPage.Songs(LibraryEntry(a.spotifyId, a.name, a.artists, a.coverUri, isPlaylist = false, uri = "spotify:album:${a.spotifyId}")))
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                Modifier.weight(1f).focusRestorer(),
                                contentPadding = PaddingValues(bottom = 44.dp),
                                verticalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                if (featuring.isNotEmpty()) item("featuring") {
                                    TvCompactShelf(stringResource(R.string.artist_featuring_title, o.name)) {
                                        itemsIndexed(featuring, key = { i, p -> "$i:${p.uri.ifBlank { p.spotifyId }}" }) { _, p ->
                                            TvAlbumCard(p.name, p.subtitle, p.coverUri, 128.dp) {
                                                onOpen(TvPage.Songs(p))
                                            }
                                        }
                                    }
                                }
                                if (artistPlaylists.isNotEmpty()) item("artistPlaylists") {
                                    TvCompactShelf(stringResource(R.string.artist_playlists_title)) {
                                        itemsIndexed(artistPlaylists, key = { i, p -> "$i:${p.uri.ifBlank { p.spotifyId }}" }) { _, p ->
                                            TvAlbumCard(p.name, p.subtitle, p.coverUri, 128.dp) {
                                                onOpen(TvPage.Songs(p))
                                            }
                                        }
                                    }
                                }
                                if (appears.isNotEmpty()) item("appearsOn") {
                                    TvCompactShelf(stringResource(R.string.tv_tab_featuring)) {
                                        itemsIndexed(appears, key = { i, a -> "$i:${a.spotifyId}" }) { _, a ->
                                            TvAlbumCard(a.name, a.artists.ifBlank { a.year }, a.coverUri, 128.dp) {
                                                onOpen(TvPage.Songs(LibraryEntry(a.spotifyId, a.name, a.artists, a.coverUri, isPlaylist = false, uri = "spotify:album:${a.spotifyId}")))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        val related = o.relatedArtists.filter { it.id.isNotBlank() }
                        LazyVerticalGrid(
                            GridCells.Adaptive(128.dp),
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(bottom = 44.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            itemsIndexed(related, key = { i, a -> "$i:${a.id}" }) { _, a ->
                                TvAlbumCard(a.name, "", a.coverUri, 120.dp, round = true) {
                                    onOpen(TvPage.Artist(a.id, a.name))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(o.id) { runCatching { delay(80); playFocus.requestFocus() } }
}

@Composable
internal fun TvShow(
    page: TvPage.Show,
    onOpen: (TvPage) -> Unit = {},
    onPlayed: () -> Unit,
) {
    val context = LocalContext.current
    val isEpisodeUri = page.id.startsWith("spotify:episode:") || page.id.startsWith("spotify:chapter:")
    val isDirectLv = page.id.removePrefix("spotify:audiobook:").startsWith(FreeAudiobooks.LV_PREFIX)
    var show by remember(page) { mutableStateOf<ShowPage?>(null) }
    var directBook by remember(page) { mutableStateOf<LibriVoxBook?>(null) }
    var freeMatch by remember(page) { mutableStateOf<FreeAudiobooks.Match?>(null) }
    var selectedBook by remember(page) { mutableStateOf<LibriVoxBook?>(null) }
    var failed by remember(page) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(page, attempt) {
        failed = false
        if (isEpisodeUri) {
            val ep = runCatching { Graph.api.getEpisode(page.id) }.getOrNull()
            if (ep != null) {
                show = ShowPage(
                    show = PodcastModel(
                        id = page.id,
                        name = ep.title,
                        publisher = ep.singer,
                        coverUri = ep.coverUri,
                        description = ep.album,
                        audiobook = page.id.startsWith("spotify:chapter:"),
                    ),
                    items = listOf(ep),
                    audiobook = page.id.startsWith("spotify:chapter:"),
                    coverUri = ep.coverUri,
                    contextUri = page.id,
                )
            } else {
                failed = true
            }
            return@LaunchedEffect
        }
        if (isDirectLv) {
            val loaded = FreeAudiobooks.loadBook(page.id)
            if (loaded != null) {
                directBook = loaded
                freeMatch = FreeAudiobooks.Match.Free(loaded, emptyList())
            } else {
                failed = true
            }
            return@LaunchedEffect
        }
        Graph.api.getShowPage(page.id).collect { r ->
            when (r) {
                is Response.Success -> show = r.data
                is Response.Loading -> Unit
                else -> if (show == null) failed = true
            }
        }
    }

    val isAudiobook = isDirectLv || page.id.startsWith("spotify:audiobook:") || show?.audiobook == true
    val matchTitle = directBook?.title ?: show?.show?.name?.takeIf { it.isNotBlank() } ?: page.name
    val matchAuthors = directBook?.authors?.map { it.name } ?: show?.show?.authors.orEmpty()
    LaunchedEffect(page.id, isAudiobook, matchTitle, matchAuthors) {
        if (!isDirectLv && isAudiobook && matchTitle.isNotBlank()) {
            freeMatch = FreeAudiobooks.match(context, matchTitle, matchAuthors, page.id.substringAfterLast(':'))
        }
    }

    val activeFreeBook = selectedBook ?: directBook ?: (freeMatch as? FreeAudiobooks.Match.Free)?.book
    val otherFreeBooks = (freeMatch as? FreeAudiobooks.Match.Free)?.others.orEmpty()
    val similar by produceState<List<MediaCard>>(emptyList(), page.id, isAudiobook, matchTitle, matchAuthors) {
        if (matchTitle.isBlank()) return@produceState
        value = withContext(Dispatchers.IO) {
            val query = if (isAudiobook) matchAuthors.firstOrNull()?.takeIf { it.isNotBlank() } ?: matchTitle
            else show?.show?.publisher?.takeIf { it.isNotBlank() } ?: matchTitle
            runCatching {
                if (isAudiobook) {
                    MyspotiRuntime.api.search.audiobooks(query, 0, 12).items
                        .filterNot { it.uri.substringAfterLast(':') == page.id.substringAfterLast(':') }
                } else {
                    MyspotiRuntime.api.search.shows(query, 0, 12).items
                        .filterNot { it.uri.substringAfterLast(':') == page.id.substringAfterLast(':') }
                }
            }.getOrDefault(emptyList())
        }
    }

    val resolvedPage: ShowPage? = when {
        isDirectLv && activeFreeBook != null -> {
            val b = activeFreeBook
            val items = b.chapters.mapIndexed { idx, ch ->
                SongsModel(
                    id = idx,
                    title = ch.title.ifBlank { "Chapter ${ch.number}" },
                    album = b.title,
                    singer = b.authorLine.ifBlank { "LibriVox" },
                    coverUri = b.cover,
                    url = "lv:${b.id}:${ch.number}",
                    durationMs = ch.durationMs.toInt().coerceAtLeast(0),
                )
            }
            ShowPage(
                show = PodcastModel(
                    id = page.id,
                    name = b.title,
                    publisher = b.authorLine,
                    coverUri = b.cover,
                    description = b.description,
                    authors = b.authors.map { it.name },
                    narrators = b.readers,
                    audiobook = true,
                    durationMs = b.totalSeconds * 1000L,
                    isPaid = false,
                    accessLabel = stringResource(R.string.tv_free_librivox_badge),
                ),
                items = items,
                audiobook = true,
                coverUri = b.cover,
                contextUri = "spotify:audiobook:${FreeAudiobooks.LV_PREFIX}${b.id}",
            )
        }
        show != null && activeFreeBook != null -> {
            val s = show!!
            val chapters = activeFreeBook.chapters.mapIndexed { idx, ch ->
                SongsModel(
                    id = idx,
                    title = ch.title.ifBlank { "Chapter ${ch.number}" },
                    album = activeFreeBook.title,
                    singer = activeFreeBook.authorLine.ifBlank { "LibriVox" },
                    coverUri = activeFreeBook.cover.ifBlank { s.coverUri },
                    url = "lv:${activeFreeBook.id}:${ch.number}",
                    durationMs = ch.durationMs.toInt().coerceAtLeast(0),
                )
            }
            s.copy(
                show = s.show.copy(
                    isPaid = false,
                    narrators = activeFreeBook.readers.ifEmpty { s.show.narrators },
                    durationMs = (activeFreeBook.totalSeconds * 1000L).takeIf { it > 0L } ?: s.show.durationMs,
                    accessLabel = stringResource(R.string.tv_free_librivox_badge),
                ),
                items = chapters.ifEmpty { s.items },
            )
        }
        else -> show
    }
    val paidLocked = isAudiobook && activeFreeBook == null && (resolvedPage?.show?.isPaid == true || freeMatch is FreeAudiobooks.Match.NotFree)
    val followUri = when {
        isDirectLv || isEpisodeUri -> ""
        page.id.startsWith("spotify:show:") -> page.id
        !isAudiobook -> "spotify:show:${page.id.substringAfterLast(':')}"
        else -> ""
    }
    LaunchedEffect(followUri) {
        if (followUri.isNotBlank()) SongPlayer.requestSaved(followUri)
    }

    when {
        failed && resolvedPage == null -> TvRetry { attempt++ }
        resolvedPage == null -> TvShelfSkeleton(rows = 2)
        else -> TvShowPage(
            s = resolvedPage,
            paidLocked = paidLocked,
            similar = similar,
            following = followUri.isNotBlank() && SongPlayer.library[followUri] == true,
            canFollow = followUri.isNotBlank(),
            otherRecordings = otherFreeBooks,
            onToggleFollow = {
                if (followUri.isNotBlank()) SongPlayer.setSaved(followUri, SongPlayer.library[followUri] != true)
            },
            onSwitchRecording = {
                val all = listOfNotNull(activeFreeBook) + otherFreeBooks
                if (all.size > 1) {
                    val idx = all.indexOfFirst { it.id == activeFreeBook?.id }.coerceAtLeast(0)
                    selectedBook = all[(idx + 1) % all.size]
                }
            },
            onOpenSimilar = { card -> onOpen(TvPage.Show(card.uri, card.title)) },
        ) { ep ->
            if (activeFreeBook != null && ep.url.startsWith("lv:")) {
                val idx = resolvedPage.items.indexOf(ep).coerceAtLeast(0)
                FreeAudiobooks.playChapters(activeFreeBook, resolvedPage.coverUri.ifBlank { resolvedPage.show.coverUri }, idx)
                val cover = activeFreeBook.cover.ifBlank { resolvedPage.coverUri.ifBlank { resolvedPage.show.coverUri } }
                Graph.currentSongState.updateSongState(cover, ep.title, ep.singer, true, ep.id, idx, activeFreeBook.title)
                onPlayed()
            } else if (!paidLocked) {
                SongPlayer.playSong(ep.url, contextUri = resolvedPage.contextUri.ifBlank { "spotify:show:${page.id.substringAfterLast(':')}" }, songs = resolvedPage.items)
                Graph.currentSongState.updateSongState(ep.coverUri, ep.title, ep.singer, true, ep.id, 0, ep.album)
                onPlayed()
            }
        }
    }
}

/**
 * Redesigned Spotify-TV Podcast Show & Audiobook page matching mobile `ShowScreen.kt`:
 * - Left fixed column: cover, badge (`Free · LibriVox` / `Paid audiobook` / `Podcast`), title,
 *   publisher/author byline, rating + duration, description preview, Play/Follow pills.
 * - Right tabbed column:
 *   - Podcast: `Episodes` (Sort + Filter chips + rich cards with progress bars) | `About` (host card + bio) | `More like this`
 *   - Audiobook: `Chapters` (numbered chapters + progress bars) | `About` (rating stars + author/narrator credits) | `More like this`
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalGlideComposeApi::class)
@Composable
internal fun TvShowPage(
    s: ShowPage,
    paidLocked: Boolean = false,
    similar: List<MediaCard> = emptyList(),
    following: Boolean = false,
    canFollow: Boolean = false,
    otherRecordings: List<LibriVoxBook> = emptyList(),
    initialTab: Int = 0,
    onToggleFollow: () -> Unit = {},
    onSwitchRecording: () -> Unit = {},
    onOpenSimilar: (MediaCard) -> Unit = {},
    onEpisode: (SongsModel) -> Unit,
) {
    val playFocus = remember { FocusRequester() }
    val cover = s.coverUri.ifBlank { s.show.coverUri }
    val listState = rememberLazyListState()
    var selectedTab by remember(s.show.id) { mutableIntStateOf(initialTab) }
    var oldestFirst by remember(s.show.id) { mutableStateOf(false) }
    var filter by remember(s.show.id) { mutableStateOf(EpisodeFilter.ALL) }

    val tabs = if (s.audiobook) {
        listOf(
            stringResource(R.string.show_tab_chapters),
            stringResource(R.string.show_tab_about),
            stringResource(R.string.audiobook_tab_more),
        )
    } else {
        listOf(
            stringResource(R.string.show_tab_episodes),
            stringResource(R.string.show_tab_about),
            stringResource(R.string.show_tab_more),
        )
    }
    val visibleItems = remember(s.items, oldestFirst, filter, s.audiobook) {
        val ordered = if (!s.audiobook && oldestFirst) s.items.reversed() else s.items
        if (s.audiobook) ordered else filter.apply(ordered) { it.played }
    }
    val resumeEp = remember(s.items) { s.items.firstOrNull { !it.played && it.playedPositionMs > 0L } ?: s.items.firstOrNull() }

    TvBackdrop(cover, s.show.name, Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxSize().padding(start = TvSpace.detailStart, end = TvSpace.start, top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(32.dp),
        ) {
            // Left fixed hero column.
            Column(
                Modifier.width(288.dp).fillMaxSize().padding(bottom = 36.dp),
                verticalArrangement = Arrangement.Top,
            ) {
                TvCover(cover, Modifier.size(168.dp), RoundedCornerShape(TvSpace.coverCorner), seed = s.show.name)
                Spacer(Modifier.height(10.dp))
                val badgeText = when {
                    s.audiobook && paidLocked -> stringResource(R.string.tv_paid_audiobook_badge)
                    s.audiobook -> s.show.accessLabel.ifBlank { stringResource(R.string.tv_free_librivox_badge) }
                    else -> stringResource(R.string.tv_podcast_badge)
                }
                val badgeAccent = !paidLocked && (s.audiobook && s.show.accessLabel.isNotBlank())
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (badgeAccent) TvAccent else Color.White.copy(alpha = 0.14f))
                        .padding(horizontal = 11.dp, vertical = 3.dp),
                ) {
                    Text(
                        badgeText.uppercase(),
                        fontFamily = AppSans,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                        color = if (badgeAccent) Color.Black else if (paidLocked) TvSubtle else Color.White,
                    )
                }
                Text(
                    s.show.name,
                    style = TvType.headlineLarge.copy(fontSize = 24.sp, lineHeight = 29.sp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp),
                )
                val byline = s.show.byline
                if (byline.isNotBlank()) {
                    Text(
                        byline,
                        style = TvType.titleSmall,
                        color = TvAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                val metaParts = buildList {
                    if (s.show.rating > 0.0) {
                        val r = String.format(java.util.Locale.getDefault(), "%.1f", s.show.rating)
                        add(if (s.show.ratingCount > 0) "★ $r (${NumberFormat.getIntegerInstance().format(s.show.ratingCount)})" else "★ $r")
                    }
                    if (s.show.durationMs > 0L) add(tvFormatDuration(s.show.durationMs))
                    else if (s.items.isNotEmpty()) add("${s.items.size} ${if (s.audiobook) "ch" else "ep"}")
                }
                if (metaParts.isNotEmpty()) {
                    Text(metaParts.joinToString(" · "), style = TvType.bodySmall, modifier = Modifier.padding(top = 4.dp))
                }
                if (paidLocked) {
                    Text(
                        stringResource(R.string.tv_audiobook_paid_note),
                        style = TvType.bodySmall,
                        color = TvSubtle,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                } else if (s.show.description.isNotBlank()) {
                    Text(
                        s.show.description,
                        style = TvType.bodySmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (resumeEp != null) {
                        TvActionPill(
                            painter = painterResource(R.drawable.ic_bc_play),
                            label = stringResource(if (resumeEp.playedPositionMs > 0L) R.string.episode_play else R.string.immersive_player_play),
                            filledAccent = true,
                            modifier = Modifier.focusRequester(playFocus),
                            onClick = { onEpisode(resumeEp) },
                        )
                    }
                    if (canFollow) {
                        TvActionPill(
                            icon = null,
                            label = stringResource(if (following) R.string.show_following else R.string.show_follow),
                            selected = following,
                            onClick = onToggleFollow,
                        )
                    }
                }
                if (otherRecordings.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    TvActionPill(null, stringResource(R.string.tv_switch_recording), onClick = onSwitchRecording)
                }
            }

            // Right tabbed column.
            Column(Modifier.weight(1f).fillMaxSize()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(bottom = 12.dp),
                ) {
                    tabs.forEachIndexed { idx, label ->
                        TvFilterChip(label = label, selected = selectedTab == idx) { selectedTab = idx }
                    }
                }
                when (selectedTab) {
                    0 -> {
                        if (!s.audiobook) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(bottom = 10.dp),
                            ) {
                                TvFilterChip(
                                    label = stringResource(if (oldestFirst) R.string.tv_sort_oldest else R.string.tv_sort_newest),
                                    selected = oldestFirst,
                                ) { oldestFirst = !oldestFirst }
                                TvFilterChip(
                                    label = stringResource(
                                        when (filter) {
                                            EpisodeFilter.ALL -> R.string.tv_filter_all
                                            EpisodeFilter.UNPLAYED_FIRST -> R.string.tv_filter_unplayed
                                            EpisodeFilter.HIDE_PLAYED -> R.string.tv_filter_hide_played
                                        },
                                    ),
                                    selected = filter != EpisodeFilter.ALL,
                                ) { filter = filter.next() }
                            }
                        }
                        if (visibleItems.isEmpty()) {
                            Text(
                                stringResource(if (s.audiobook) R.string.show_chapters_empty else R.string.show_filter_all_played),
                                style = TvType.bodyMedium,
                                color = TvSubtle,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.weight(1f).focusRestorer().tvScrollbar(listState),
                                contentPadding = PaddingValues(end = 14.dp, bottom = 40.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                itemsIndexed(visibleItems, key = { i, e -> "$i:${e.url}" }) { idx, e ->
                                    if (s.audiobook) {
                                        TvChapterRow(
                                            number = idx + 1,
                                            chapter = e,
                                            locked = paidLocked,
                                        ) { onEpisode(e) }
                                    } else {
                                        TvEpisodeCard(episode = e) { onEpisode(e) }
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        val aboutState = rememberLazyListState()
                        LazyColumn(
                            state = aboutState,
                            modifier = Modifier.weight(1f).tvScrollbar(aboutState),
                            contentPadding = PaddingValues(end = 14.dp, bottom = 40.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            if (s.show.description.isNotBlank()) {
                                item("bio") {
                                    Text(
                                        s.show.description,
                                        style = TvType.bodyLarge.copy(lineHeight = 22.sp),
                                        color = Color.White.copy(alpha = 0.88f),
                                    )
                                }
                            }
                            if (s.show.rating > 0.0) {
                                item("rating") {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(TvCard)
                                            .padding(16.dp),
                                    ) {
                                        Text(
                                            String.format(java.util.Locale.getDefault(), "%.1f", s.show.rating),
                                            fontFamily = AppSans,
                                            fontSize = 30.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                        )
                                        Spacer(Modifier.width(14.dp))
                                        Column {
                                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                                val filled = s.show.rating.roundToInt().coerceIn(0, 5)
                                                repeat(5) { i ->
                                                    Icon(
                                                        Icons.Default.Star,
                                                        contentDescription = null,
                                                        tint = if (i < filled) TvAccent else Color.White.copy(alpha = 0.22f),
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            }
                                            if (s.show.ratingCount > 0) {
                                                Text(
                                                    "${NumberFormat.getIntegerInstance().format(s.show.ratingCount)} ratings",
                                                    style = TvType.bodySmall,
                                                    modifier = Modifier.padding(top = 3.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            val credits = buildList {
                                s.show.authors.forEach { add(it to "Author") }
                                s.show.narrators.forEach { add(it to "Narrator") }
                                if (isEmpty() && s.show.publisher.isNotBlank()) add(s.show.publisher to "Host / Publisher")
                            }
                            if (credits.isNotEmpty()) {
                                item("credits") {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            stringResource(if (s.audiobook) R.string.audiobook_credits else R.string.tv_host_publisher),
                                            style = TvType.titleMedium,
                                            color = Color.White,
                                        )
                                        credits.forEach { (person, role) ->
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(Color(0x1AFFFFFF))
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                            ) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF343434)),
                                                ) {
                                                    Text(
                                                        person.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                                                        fontFamily = AppSans,
                                                        fontSize = 15.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White,
                                                    )
                                                }
                                                Column(Modifier.weight(1f)) {
                                                    Text(person, style = TvType.titleSmall, color = Color.White)
                                                    Text(role, style = TvType.bodySmall, color = TvSubtle)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        if (similar.isEmpty()) {
                            Text(
                                stringResource(R.string.show_empty),
                                style = TvType.bodyMedium,
                                color = TvSubtle,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        } else {
                            LazyVerticalGrid(
                                GridCells.Adaptive(132.dp),
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(bottom = 40.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                itemsIndexed(similar, key = { i, c -> "$i:${c.uri}" }) { _, card ->
                                    val cImg = card.images.maxByOrNull { it.width ?: 0 }?.url.orEmpty()
                                    TvAlbumCard(card.title, card.subtitle.orEmpty(), cImg, 128.dp) {
                                        onOpenSimilar(card)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(s.show.id, resumeEp != null) {
        if (resumeEp != null) runCatching { delay(80); playFocus.requestFocus() }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun TvEpisodeCard(episode: SongsModel, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val fg = if (focused) Color.Black else Color.White
    val sub = if (focused) Color.Black.copy(alpha = 0.72f) else TvSubtle
    val date = episodeDateLabel(episode.releaseDate)
    val mins = episodeMinutes(episode.durationMs)
    val started = episode.playedPositionMs > 0L && !episode.played
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) Color.White else Color(0x18FFFFFF))
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(10.dp),
    ) {
        Box(
            Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(tvSeedBrush(episode.title)),
        ) {
            if (episode.coverUri.isNotBlank()) {
                GlideImage(model = episode.coverUri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(episode.title, color = fg, fontFamily = AppSans, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (episode.description.isNotBlank()) {
                Text(episode.description, color = sub, fontFamily = AppSans, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 5.dp),
            ) {
                if (episode.played) {
                    Icon(Icons.Default.Check, null, tint = if (focused) Color.Black else TvAccent, modifier = Modifier.size(13.dp))
                }
                Text(if (date.isBlank()) mins else "$date · $mins", color = sub, fontFamily = AppSans, fontSize = 11.5.sp)
                if (started) {
                    Text(
                        stringResource(R.string.episode_remaining, episodeClock(episode.durationMs - episode.playedPositionMs)),
                        color = if (focused) Color.Black else TvAccent,
                        fontFamily = AppSans,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            if (started) {
                Spacer(Modifier.height(5.dp))
                EpisodeProgressBar(
                    positionMs = episode.playedPositionMs,
                    durationMs = episode.durationMs,
                    color = if (focused) Color.Black else TvAccent,
                    track = if (focused) Color.Black.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.16f),
                )
            }
        }
    }
}

@Composable
private fun TvChapterRow(number: Int, chapter: SongsModel, locked: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val fg = if (focused) Color.Black else Color.White
    val sub = if (focused) Color.Black.copy(alpha = 0.72f) else TvSubtle
    val started = chapter.playedPositionMs > 0L && !chapter.played
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) Color.White else Color(0x14FFFFFF))
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "$number",
                color = sub,
                fontFamily = AppSans,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.End,
                modifier = Modifier.width(24.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(chapter.title, color = fg, fontFamily = AppSans, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (chapter.durationMs > 0) {
                    Text(episodeMinutes(chapter.durationMs), color = sub, fontFamily = AppSans, fontSize = 11.5.sp, modifier = Modifier.padding(top = 2.dp))
                }
            }
            if (chapter.played) Icon(Icons.Default.Check, null, tint = if (focused) Color.Black else TvAccent, modifier = Modifier.size(16.dp))
            if (locked) Icon(Icons.Default.Lock, null, tint = if (focused) Color.Black else Color(0xFFFFB74D), modifier = Modifier.size(16.dp))
        }
        if (started) {
            Spacer(Modifier.height(6.dp))
            EpisodeProgressBar(
                positionMs = chapter.playedPositionMs,
                durationMs = chapter.durationMs,
                color = if (focused) Color.Black else TvAccent,
                track = if (focused) Color.Black.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.16f),
            )
        }
    }
}

private fun tvFormatDuration(ms: Long): String {
    val totalMin = (ms / 60_000L).coerceAtLeast(1L)
    val h = totalMin / 60L
    val m = totalMin % 60L
    return when {
        h > 0L && m > 0L -> "${h}h ${m}m"
        h > 0L -> "${h}h"
        else -> "${m}m"
    }
}

@Composable
internal fun TvDevicesDialog(onDismiss: () -> Unit) {
    var devices by remember { mutableStateOf<List<SongPlayer.ConnectDevice>?>(null) }
    LaunchedEffect(Unit) { devices = runCatching { SongPlayer.devices() }.getOrDefault(emptyList()) }
    Dialog(onDismissRequest = onDismiss) {
        TvDevicesList(devices) { d -> SongPlayer.transferTo(d); onDismiss() }
    }
}

@Composable
internal fun TvDevicesList(devices: List<SongPlayer.ConnectDevice>?, onPick: (SongPlayer.ConnectDevice) -> Unit) {
    val first = remember { FocusRequester() }
    Column(
        Modifier
            .width(420.dp)
            .clip(RoundedCornerShape(TvSpace.dialogCorner))
            .background(TvDialogBg)
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(TvSpace.dialogCorner))
            .padding(16.dp),
    ) {
        Text(stringResource(R.string.listen_on), style = TvType.titleLarge, color = Color.White, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
        val list = devices
        if (list == null) {
            Box(Modifier.padding(12.dp).fillMaxWidth().height(20.dp).clip(RoundedCornerShape(4.dp)).background(TvCard))
        } else {
            list.forEachIndexed { i, d ->
                val playing = d.isActive || (d.isSelf && list.none { it.isActive })
                TvDeviceRow(d, playing, if (i == 0) Modifier.focusRequester(first) else Modifier) { onPick(d) }
            }
        }
        LaunchedEffect(list?.isNotEmpty()) { if (!list.isNullOrEmpty()) runCatching { delay(80); first.requestFocus() } }
    }
}

@Composable
private fun TvDeviceRow(d: SongPlayer.ConnectDevice, playing: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, tween(130), label = "deviceFocus")
    val fg = when {
        playing -> TvAccent
        focused -> TvInverseOnSurface
        else -> Color.White
    }
    Row(
        modifier
            .fillMaxWidth()
            .graphicsLayer { val sc = 1f + 0.02f * f; scaleX = sc; scaleY = sc }
            .clip(RoundedCornerShape(8.dp))
            .background(TvOnSurface.copy(alpha = f))
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(if (focused) Color.Black.copy(alpha = 0.08f) else TvCard),
            contentAlignment = Alignment.Center,
        ) {
            Icon(deviceIcon(d.type), null, tint = fg, modifier = Modifier.size(22.dp))
        }
        Text(
            d.name,
            style = TvType.titleMedium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 14.dp),
        )
    }
}

private fun deviceIcon(type: String) = when (type.uppercase()) {
    "TV", "CAST_VIDEO", "GAME_CONSOLE" -> Icons.Default.Tv
    "SMARTPHONE", "TABLET" -> Icons.Default.Smartphone
    "COMPUTER" -> Icons.Default.Computer
    "CAST_AUDIO" -> Icons.Default.Cast
    else -> Icons.Default.Speaker
}

@Composable
internal fun TvSectionTitle(title: String, modifier: Modifier = Modifier.padding(start = TvSpace.start)) {
    Text(title, style = TvType.headlineSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier.padding(bottom = 6.dp))
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TvShelf(title: String, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        TvSectionTitle(title, Modifier.padding(start = TvSpace.start))
        LazyRow(
            Modifier.focusRestorer(),
            contentPadding = PaddingValues(horizontal = TvSpace.start, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(TvSpace.item),
            content = content,
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TvCompactShelf(title: String, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        TvSectionTitle(title, Modifier)
        LazyRow(
            Modifier.focusRestorer(),
            contentPadding = PaddingValues(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}
