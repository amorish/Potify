package com.music.spotui.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import app.myspoti.api.MediaCard
import app.myspoti.engine.R
import app.myspoti.host.android.MyspotiRuntime
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.integration.compose.placeholder
import com.music.spotui.audiobook.FreeAudiobooks
import com.music.spotui.audiobook.LibriVoxBook
import com.music.spotui.data.api.Response
import com.music.spotui.data.entity.PodcastModel
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.preferences.EpisodeFilter
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.components.EpisodeDownloadButton
import com.music.spotui.ui.components.EpisodeOptionsSheet
import com.music.spotui.ui.components.EpisodeProgressBar
import com.music.spotui.ui.components.Loader
import com.music.spotui.ui.components.LookSheet
import com.music.spotui.ui.components.PlayPauseIcon
import com.music.spotui.ui.components.ShareTarget
import com.music.spotui.ui.components.SpotifyCode
import com.music.spotui.ui.components.bottomBarsSpace
import com.music.spotui.ui.components.episodeClock
import com.music.spotui.ui.components.episodeDateLabel
import com.music.spotui.ui.components.episodeFilterLabel
import com.music.spotui.ui.components.episodeMinutes
import com.music.spotui.ui.components.pressable
import com.music.spotui.ui.components.rememberLinkedText
import com.music.spotui.ui.components.shareEpisode
import com.music.spotui.ui.components.spotifyUri
import com.music.spotui.ui.components.verticalScrollbar
import com.music.spotui.ui.components.wideClickable
import com.music.spotui.ui.navigation.episodeRoute
import com.music.spotui.ui.navigation.showRoute
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppBackground
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.PageFade
import com.music.spotui.ui.theme.PageFill
import com.music.spotui.ui.theme.headerTint
import com.music.spotui.ui.theme.tone
import com.music.spotui.ui.viewmodel.ShowViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Redesigned Podcast show and Audiobook pages matching docs/podcast and docs/audiobook screenshots:
 * - Audiobooks: supports free public-domain LibriVox recordings (direct `lv:` IDs or auto-matched
 *   against any Spotify audiobook!), centered cover, green "Free · LibriVox" or "Paid audiobook"
 *   badge, author row, rating/date/duration meta line, lock badge ONLY when paid, sticky Play button
 *   on scroll, underlined About | Chapters | More like this tabs, Credits, and overflow sheet.
 * - Podcasts: compact show header with Follow & Share, sticky top bar, overflow sheet, underlined
 *   Episodes | About | More like this tabs, episode cards with progress bar & action row, and
 *   floating "Back to top" pill on scroll.
 */
@OptIn(ExperimentalGlideComposeApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ShowScreen(navController: NavController, showId: String, showName: String = "") {
    val isDirectLv = showId.removePrefix("spotify:audiobook:").startsWith(FreeAudiobooks.LV_PREFIX)
    val vm: ShowViewModel = viewModel()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(showId) { vm.loadShow(showId) }

    val pageState by vm.page.collectAsState()
    val spotifyPage = if (isDirectLv) null else (pageState as? Response.Success)?.data
    var directBook by remember(showId) { mutableStateOf<LibriVoxBook?>(null) }
    var directLoading by remember(showId) { mutableStateOf(isDirectLv) }
    LaunchedEffect(showId) {
        if (isDirectLv) {
            directLoading = true
            directBook = FreeAudiobooks.loadBook(showId)
            directLoading = false
        }
    }

    val audiobook = isDirectLv || showId.startsWith("spotify:audiobook:") || spotifyPage?.audiobook == true
    val spotifyShow = spotifyPage?.show
    val baseTitle = directBook?.title ?: spotifyShow?.name?.takeIf { it.isNotBlank() } ?: showName
    val baseAuthors = directBook?.authors?.map { it.name } ?: spotifyShow?.authors.orEmpty()

    // Try matching any opened Spotify audiobook to a free LibriVox recording!
    var freeMatch by remember(showId) { mutableStateOf<FreeAudiobooks.Match?>(null) }
    LaunchedEffect(showId, audiobook, baseTitle, baseAuthors) {
        if (isDirectLv) {
            directBook?.let { freeMatch = FreeAudiobooks.Match.Free(it, emptyList()) }
        } else if (audiobook && baseTitle.isNotBlank()) {
            freeMatch = FreeAudiobooks.match(context, baseTitle, baseAuthors, showId.substringAfterLast(':'))
        }
    }
    var selectedBook by remember(showId) { mutableStateOf<LibriVoxBook?>(null) }
    val activeFreeBook: LibriVoxBook? = selectedBook ?: (freeMatch as? FreeAudiobooks.Match.Free)?.book
    val otherFreeBooks: List<LibriVoxBook> = (freeMatch as? FreeAudiobooks.Match.Free)?.others.orEmpty()

    val displayShow: PodcastModel? = if (isDirectLv && directBook != null) {
        val b = directBook!!
        PodcastModel(
            id = showId,
            name = b.title,
            publisher = b.authorLine,
            coverUri = b.cover,
            description = b.description,
            authors = b.authors.map { it.name },
            narrators = b.readers,
            audiobook = true,
            durationMs = b.totalSeconds * 1000L,
            isPaid = false,
            accessLabel = "Free · LibriVox",
        )
    } else if (spotifyShow != null && activeFreeBook != null) {
        spotifyShow.copy(
            isPaid = false,
            accessLabel = "Free · LibriVox",
            narrators = activeFreeBook.readers.ifEmpty { spotifyShow.narrators },
            durationMs = (activeFreeBook.totalSeconds * 1000L).takeIf { it > 0L } ?: spotifyShow.durationMs,
        )
    } else {
        spotifyShow
    }

    val cover = displayShow?.coverUri?.ifBlank { spotifyPage?.coverUri.orEmpty() }.orEmpty()
    val items = spotifyPage?.items.orEmpty()
    val isPaidLocked = audiobook && activeFreeBook == null && (displayShow?.isPaid == true || freeMatch is FreeAudiobooks.Match.NotFree)

    // Related items for "More like this" tab.
    val similar by produceState<List<MediaCard>>(emptyList(), showId, audiobook, baseTitle, baseAuthors) {
        if (baseTitle.isBlank()) return@produceState
        value = withContext(Dispatchers.IO) {
            val query = if (audiobook) baseAuthors.firstOrNull()?.takeIf { it.isNotBlank() } ?: baseTitle else spotifyShow?.publisher?.takeIf { it.isNotBlank() } ?: baseTitle
            runCatching {
                if (audiobook) {
                    MyspotiRuntime.api.search.audiobooks(query, 0, 12).items
                        .filterNot { it.uri.substringAfterLast(':') == showId.substringAfterLast(':') }
                } else {
                    MyspotiRuntime.api.search.shows(query, 0, 12).items
                        .filterNot { it.uri.substringAfterLast(':') == showId.substringAfterLast(':') }
                }
            }.getOrDefault(emptyList())
        }
    }

    var tab by remember { mutableStateOf(0) }
    var oldestFirst by remember { mutableStateOf(false) }
    var menuSong by remember { mutableStateOf<SongsModel?>(null) }
    var showOverflow by remember { mutableStateOf(false) }
    var showSwitchRecording by remember { mutableStateOf(false) }
    val np by SongPlayer.nowPlaying
    val listState = rememberLazyListState()
    val barAlpha by remember(listState) {
        derivedStateOf {
            when {
                listState.firstVisibleItemIndex > 0 -> 1f
                else -> (listState.firstVisibleItemScrollOffset / 220f).coerceIn(0f, 1f)
            }
        }
    }
    val showBackToTop by remember(listState, tab, audiobook) {
        derivedStateOf { !audiobook && tab == 0 && listState.firstVisibleItemIndex >= 4 }
    }

    fun playSpotifyAt(index: Int) {
        val song = items.getOrNull(index) ?: return
        vm.updateQueue(items)
        SongPlayer.playSong(song.url, context, contextUri = spotifyPage?.contextUri?.ifBlank { null } ?: "spotify:show:$showId", songs = items)
        vm.updateSongState(song.coverUri, song.title, song.singer, true, song.id, index, song.album)
    }

    fun playFreeChapter(index: Int) {
        val b = activeFreeBook ?: return
        FreeAudiobooks.playChapters(b, cover, index)
    }

    val filter = vm.filter.value
    val rows by remember(items, oldestFirst, filter) {
        derivedStateOf { filter.apply(if (oldestFirst) items.reversed() else items) { vm.isFinished(it) } }
    }
    val titleText = displayShow?.name?.takeIf { it.isNotBlank() } ?: baseTitle

    menuSong?.let { sel ->
        EpisodeOptionsSheet(
            song = sel,
            finished = vm.isFinished(sel),
            onPlay = {
                val index = items.indexOfFirst { it.url == sel.url }
                if (index >= 0) playSpotifyAt(index)
            },
            onMarkFinished = { vm.setFinished(sel, it) },
            onOpen = { navController.navigate(episodeRoute(sel.url, sel.title)) },
            onDismiss = { menuSong = null },
        )
    }

    if (showSwitchRecording && otherFreeBooks.isNotEmpty() && activeFreeBook != null) {
        LookSheet(onDismissRequest = { showSwitchRecording = false }, containerColor = tone(0xFF1F1F1F)) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 20.dp)) {
                Text("Recordings", color = AppText, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
                (listOf(activeFreeBook) + otherFreeBooks).distinctBy { it.id }.take(10).forEach { r ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable {
                            selectedBook = r
                            showSwitchRecording = false
                        }.padding(horizontal = 20.dp, vertical = 12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(r.title, color = AppText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${r.language} · ${formatBookDuration(r.totalSeconds * 1000L)}", color = AppMuted, fontSize = 12.5.sp)
                        }
                        if (r.id == activeFreeBook.id) Icon(Icons.Default.Check, contentDescription = null, tint = AppAccent)
                    }
                }
            }
        }
    }

    if (showOverflow) {
        ShowOverflowSheet(
            title = titleText,
            subtitle = if (audiobook) displayShow?.authors.orEmpty().joinToString(", ") else displayShow?.publisher.orEmpty(),
            cover = cover,
            audiobook = audiobook,
            following = vm.following.value,
            hasMultipleRecordings = otherFreeBooks.isNotEmpty(),
            onToggleFollow = {
                showOverflow = false
                if (!isDirectLv) vm.setFollow(showId, !vm.following.value)
            },
            onSwitchRecording = {
                showOverflow = false
                showSwitchRecording = true
            },
            onShowCode = {
                showOverflow = false
                if (!isDirectLv) {
                    val uri = if (audiobook) "spotify:audiobook:${showId.substringAfterLast(':')}" else "spotify:show:${showId.substringAfterLast(':')}"
                    SpotifyCode.show(ShareTarget(uri, titleText, displayShow?.publisher.orEmpty(), cover))
                }
            },
            onShare = {
                showOverflow = false
                if (activeFreeBook != null && activeFreeBook.pageUrl.isNotBlank() && isDirectLv) {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "$titleText\n${activeFreeBook.pageUrl}")
                    }
                    runCatching { context.startActivity(Intent.createChooser(send, context.getString(R.string.a11y_share))) }
                } else shareShowOrBook(context, showId, audiobook)
            },
            onDismiss = { showOverflow = false },
        )
    }

    val headerColor = if (audiobook) Color(0xFF28373E) else Color(0xFF24343B)
    val bookPlaying = activeFreeBook != null && np.contextUri == "spotify:audiobook:${FreeAudiobooks.LV_PREFIX}${activeFreeBook.id}" && SongPlayer.isPlaying()
    val spotifyPlaying = items.any { np.uri == "spotify:${it.url}" } && SongPlayer.isPlaying()
    val playPrimary: () -> Unit = {
        if (activeFreeBook != null && activeFreeBook.chapters.isNotEmpty()) {
            if (bookPlaying) SongPlayer.pause() else playFreeChapter(0)
        } else if (items.isNotEmpty()) {
            val active = items.indexOfFirst { np.uri == "spotify:${it.url}" }
            if (active >= 0 && SongPlayer.isPlaying()) SongPlayer.pause() else playSpotifyAt(active.coerceAtLeast(0))
        }
    }

    Box(Modifier.fillMaxSize().background(PageFill)) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottomBarsSpace() + 24.dp),
            modifier = Modifier.fillMaxSize().verticalScrollbar(listState, color = Color.White.copy(alpha = 0.25f)),
        ) {
            item(key = "header") {
                if (audiobook) {
                    AudiobookHeader(
                        show = displayShow,
                        fallbackName = baseTitle,
                        cover = cover,
                        following = vm.following.value,
                        playing = bookPlaying || spotifyPlaying,
                        locked = isPaidLocked,
                        onFollow = { if (!isDirectLv) vm.setFollow(showId, it) },
                        onShare = {
                            if (activeFreeBook != null && isDirectLv && activeFreeBook.pageUrl.isNotBlank()) {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, "$titleText\n${activeFreeBook.pageUrl}")
                                }
                                runCatching { context.startActivity(Intent.createChooser(send, context.getString(R.string.a11y_share))) }
                            } else shareShowOrBook(context, showId, true)
                        },
                        onPlay = playPrimary,
                    )
                } else {
                    PodcastHeader(
                        show = displayShow,
                        fallbackName = baseTitle,
                        cover = cover,
                        following = vm.following.value,
                        onFollow = { vm.setFollow(showId, it) },
                        onShare = { shareShowOrBook(context, showId, false) },
                    )
                }
            }
            item(key = "tabs") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (audiobook) {
                        ShowTabLabel(stringResource(R.string.show_tab_about), selected = tab == 0, modifier = Modifier.weight(1f)) { tab = 0 }
                        ShowTabLabel(stringResource(R.string.show_tab_chapters), selected = tab == 1, modifier = Modifier.weight(1f)) { tab = 1 }
                        ShowTabLabel(stringResource(R.string.audiobook_tab_more), selected = tab == 2, modifier = Modifier.weight(1f)) { tab = 2 }
                    } else {
                        ShowTabLabel(stringResource(R.string.show_tab_episodes), selected = tab == 0, modifier = Modifier.weight(1f)) { tab = 0 }
                        ShowTabLabel(stringResource(R.string.show_tab_about), selected = tab == 1, modifier = Modifier.weight(1f)) { tab = 1 }
                        ShowTabLabel(stringResource(R.string.show_tab_more), selected = tab == 2, modifier = Modifier.weight(1f)) { tab = 2 }
                    }
                }
                HorizontalDivider(color = AppText.copy(alpha = 0.08f))
            }

            if ((isDirectLv && directLoading) || (!isDirectLv && pageState is Response.Loading && spotifyPage == null)) {
                item(key = "loader") { Loader() }
            }
            if (!isDirectLv && pageState is Response.Error && items.isEmpty() && activeFreeBook == null) {
                item(key = "error") {
                    com.music.spotui.ui.components.ErrorRetry(
                        message = stringResource(R.string.page_load_failed),
                        onGoToDownloads = { navController.navigate(com.music.spotui.ui.navigation.Routes.Downloads.route) },
                    ) { vm.loadShow(showId) }
                }
            }

            val showListTab = if (audiobook) tab == 1 else tab == 0
            val showAboutTab = if (audiobook) tab == 0 else tab == 1
            val showMoreTab = tab == 2

            if (showAboutTab) {
                item(key = "about") {
                    if (audiobook) AudiobookAboutSection(displayShow) else PodcastAboutSection(displayShow)
                }
            }

            if (showMoreTab) {
                if (similar.isEmpty()) {
                    item(key = "more-empty") {
                        Text("No similar titles found yet.", color = AppMuted, fontSize = 14.sp, modifier = Modifier.padding(20.dp))
                    }
                } else {
                    items(similar, key = { it.uri }) { card ->
                        SimilarMediaRow(card, audiobook) {
                            navController.navigate(showRoute(card.uri, card.title))
                        }
                    }
                }
            }

            if (showListTab && audiobook && activeFreeBook != null && activeFreeBook.chapters.isNotEmpty()) {
                itemsIndexed(activeFreeBook.chapters, key = { _, ch -> "lv:${ch.number}" }) { idx, ch ->
                    val currentCh = np.contextUri == "spotify:audiobook:${FreeAudiobooks.LV_PREFIX}${activeFreeBook.id}" &&
                        com.music.spotui.di.Graph.currentSongState.title.value == ch.title
                    FreeChapterRow(
                        title = ch.title,
                        durationMs = ch.durationMs,
                        playing = currentCh && SongPlayer.isPlaying(),
                        onPlay = { playFreeChapter(idx) },
                    )
                }
            } else if (showListTab && items.isNotEmpty()) {
                if (!audiobook) {
                    item(key = "sort") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f).clickable { oldestFirst = !oldestFirst }.padding(vertical = 10.dp),
                            ) {
                                Icon(Icons.Default.Tune, contentDescription = null, tint = AppText.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = stringResource(if (oldestFirst) R.string.show_sort_oldest else R.string.show_sort_newest),
                                    color = AppText.copy(alpha = 0.85f),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            val epFilterFg = com.music.spotui.ui.components.animatedTint(
                                if (filter == EpisodeFilter.ALL) AppText.copy(alpha = 0.8f) else AppAccent,
                                label = "epFilterFg",
                            )
                            val epFilterBg = com.music.spotui.ui.components.animatedTint(
                                AppText.copy(alpha = if (filter == EpisodeFilter.ALL) 0.08f else 0.14f),
                                label = "epFilterBg",
                            )
                            Text(
                                text = stringResource(episodeFilterLabel(filter)),
                                color = epFilterFg,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(epFilterBg)
                                    .clickable { vm.setFilter(showId, filter.next()) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
                if (rows.isEmpty()) {
                    item(key = "all-played") {
                        Text(stringResource(R.string.show_filter_all_played), color = AppMuted, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
                    }
                }
                items(rows, key = { it.url }) { ep ->
                    if (audiobook) {
                        ChapterRow(
                            chapter = ep,
                            playing = np.uri == "spotify:${ep.url}" && SongPlayer.isPlaying(),
                            finished = vm.isFinished(ep),
                            onPlay = {
                                val index = items.indexOfFirst { it.url == ep.url }
                                if (index >= 0) playSpotifyAt(index)
                            },
                            onMenu = { menuSong = ep },
                        )
                    } else {
                        LaunchedEffect(ep.url) { SongPlayer.requestSaved(ep.spotifyUri) }
                        EpisodeCardRow(
                            episode = ep,
                            playing = np.uri == "spotify:${ep.url}" && SongPlayer.isPlaying(),
                            finished = vm.isFinished(ep),
                            isNew = vm.isNew(ep),
                            saved = SongPlayer.library[ep.spotifyUri] == true,
                            onSaveToggle = {
                                val nowSaved = SongPlayer.library[ep.spotifyUri] == true
                                SongPlayer.setSaved(ep.spotifyUri, !nowSaved)
                            },
                            onShare = { shareEpisode(context, ep) },
                            onPlay = {
                                val index = items.indexOfFirst { it.url == ep.url }
                                if (index >= 0) playSpotifyAt(index)
                            },
                            onOpen = { navController.navigate(episodeRoute(ep.url, ep.title)) },
                            onMenu = { menuSong = ep },
                        )
                    }
                }
            } else if (showListTab && !directLoading && pageState !is Response.Loading) {
                item(key = "empty") {
                    Text(
                        stringResource(if (audiobook) R.string.show_chapters_empty else R.string.show_empty),
                        color = AppMuted,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }

        // Sticky top bar fading smoothly over hero (keeps Play button pinned for scrolled audiobooks).
        Box(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
            Box(
                Modifier.matchParentSize().graphicsLayer { alpha = barAlpha }.background(headerTint(headerColor, 0.55f)),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.wideClickable { navController.navigateUp() }.size(40.dp).clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.35f * (1f - barAlpha))),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.accessibility_navigate_back), tint = Color.White)
                }
                Text(
                    text = titleText,
                    color = AppText,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp).graphicsLayer { alpha = barAlpha },
                )
                androidx.compose.animation.Crossfade(
                    targetState = audiobook && barAlpha > 0.7f,
                    animationSpec = androidx.compose.animation.core.tween(com.music.spotui.ui.components.Motion.FADE_MS),
                    label = "showStickyAction",
                ) { showPlay ->
                    if (showPlay) {
                        Box(contentAlignment = Alignment.BottomEnd, modifier = Modifier.padding(end = 6.dp)) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(38.dp).clip(CircleShape).background(AppAccent).pressable(0.92f, onClick = playPrimary),
                            ) {
                                PlayPauseIcon(
                                    playing = bookPlaying || spotifyPlaying,
                                    contentDescription = stringResource(R.string.episode_play),
                                    tint = Color.Black,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            if (isPaidLocked) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(16.dp).clip(CircleShape).background(tone(0xFF181818)).border(1.dp, Color(0xFFFFB74D), CircleShape),
                                ) {
                                    Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFFFFB74D), modifier = Modifier.size(9.dp))
                                }
                            }
                        }
                    } else {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.wideClickable { showOverflow = true }.size(40.dp).clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.35f * (1f - barAlpha))),
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.episode_options), tint = Color.White)
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showBackToTop,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottomBarsSpace() + 14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(tone(0xFF282828))
                    .border(1.dp, AppText.copy(alpha = 0.12f), RoundedCornerShape(50))
                    .pressable(0.95f) { scope.launch { listState.animateScrollToItem(0) } }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            ) {
                Icon(Icons.Default.ArrowUpward, contentDescription = null, tint = AppText, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.show_back_to_top), color = AppText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun AudiobookHeader(
    show: PodcastModel?,
    fallbackName: String,
    cover: String,
    following: Boolean,
    playing: Boolean,
    locked: Boolean,
    onFollow: (Boolean) -> Unit,
    onShare: () -> Unit,
    onPlay: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(headerTint(Color(0xFF28373E), 0.1f), PageFade)))
            .statusBarsPadding()
            .padding(top = 56.dp, start = 20.dp, end = 20.dp, bottom = 14.dp),
    ) {
        GlideImage(
            model = cover,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            failure = placeholder(R.drawable.placeholder),
            modifier = Modifier.size(210.dp).clip(RoundedCornerShape(4.dp)),
        )
        Spacer(Modifier.height(16.dp))
        val accessBadge = when {
            show?.accessLabel?.isNotBlank() == true -> show.accessLabel to if (locked) Color(0xFFFFB74D) else AppAccent
            locked -> stringResource(R.string.audiobook_locked) to Color(0xFFFFB74D)
            else -> null
        }
        if (accessBadge != null) {
            Text(
                text = accessBadge.first,
                color = accessBadge.second,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(accessBadge.second.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(10.dp))
        }
        Text(
            text = show?.name?.takeIf { it.isNotBlank() } ?: fallbackName,
            color = AppText,
            fontSize = 23.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        val authors = show?.authors.orEmpty().joinToString(" · ")
        if (authors.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                InitialAvatar(name = show?.authors?.firstOrNull().orEmpty(), size = 22.dp)
                Spacer(Modifier.width(8.dp))
                Text(authors, color = AppText, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val metaParts = buildList {
            if ((show?.rating ?: 0.0) > 0.0) {
                val r = String.format(java.util.Locale.getDefault(), "%.1f", show!!.rating)
                add(if (show.ratingCount > 0) "★ $r (${show.ratingCount})" else "★ $r")
            }
            val date = episodeDateLabel(show?.releaseDate.orEmpty())
            if (date.isNotBlank()) add(date)
            val dur = show?.durationMs ?: 0L
            if (dur > 0L) add(formatBookDuration(dur))
        }
        if (metaParts.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(metaParts.joinToString(" · "), color = AppMuted, fontSize = 12.5.sp, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            val followBg = com.music.spotui.ui.components.animatedTint(if (following) AppAccent else Color.Transparent, label = "bookFollowBg")
            val followBorder = com.music.spotui.ui.components.animatedTint(if (following) Color.Transparent else AppText.copy(alpha = 0.6f), label = "bookFollowBorder")
            val followFg = com.music.spotui.ui.components.animatedTint(if (following) Color.Black else AppText, label = "bookFollowFg")
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(34.dp).clip(CircleShape)
                    .background(followBg)
                    .border(1.5.dp, followBorder, CircleShape)
                    .pressable(0.9f) { onFollow(!following) },
            ) {
                com.music.spotui.ui.components.GlyphSwap(target = following) { on ->
                    Icon(
                        if (on) Icons.Default.Check else Icons.Outlined.Add,
                        contentDescription = stringResource(if (on) R.string.show_following else R.string.show_follow),
                        tint = followFg,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.width(18.dp))
            Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.a11y_share), tint = AppText.copy(alpha = 0.85f), modifier = Modifier.size(24.dp).pressable(0.9f, onClick = onShare))
            Spacer(Modifier.weight(1f))
            Box(contentAlignment = Alignment.BottomEnd) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(56.dp).clip(CircleShape).background(AppAccent).pressable(0.92f, onClick = onPlay),
                ) {
                    PlayPauseIcon(playing = playing, contentDescription = stringResource(R.string.episode_play), tint = Color.Black, modifier = Modifier.size(26.dp))
                }
                if (locked) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(22.dp).clip(CircleShape).background(tone(0xFF181818)).border(1.dp, Color(0xFFFFB74D), CircleShape),
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFFFFB74D), modifier = Modifier.size(12.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun PodcastHeader(
    show: PodcastModel?,
    fallbackName: String,
    cover: String,
    following: Boolean,
    onFollow: (Boolean) -> Unit,
    onShare: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(headerTint(Color(0xFF24343B), 0.1f), PageFade)))
            .statusBarsPadding()
            .padding(top = 56.dp, start = 16.dp, end = 16.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            GlideImage(
                model = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                failure = placeholder(R.drawable.placeholder),
                modifier = Modifier.size(116.dp).clip(RoundedCornerShape(4.dp)),
            )
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(
                    text = show?.name?.takeIf { it.isNotBlank() } ?: fallbackName,
                    color = AppText,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!show?.publisher.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(show!!.publisher, color = AppText.copy(alpha = 0.8f), fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if ((show?.rating ?: 0.0) > 0.0) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Star, contentDescription = null, tint = AppText.copy(alpha = 0.85f), modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(String.format(java.util.Locale.getDefault(), "%.1f", show!!.rating), color = AppText.copy(alpha = 0.85f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
            FollowPill(following) { onFollow(!following) }
            Spacer(Modifier.width(16.dp))
            Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.a11y_share), tint = AppText.copy(alpha = 0.85f), modifier = Modifier.size(23.dp).pressable(0.9f, onClick = onShare))
        }
    }
}

@Composable
private fun FollowPill(following: Boolean, onClick: () -> Unit) {
    val bg = com.music.spotui.ui.components.animatedTint(if (following) AppText.copy(alpha = 0.14f) else Color.Transparent, label = "showFollowBg")
    val border = com.music.spotui.ui.components.animatedTint(if (following) Color.Transparent else AppText.copy(alpha = 0.5f), label = "showFollowBorder")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.height(34.dp).clip(RoundedCornerShape(17.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(17.dp))
            .pressable(0.96f, onClick = onClick)
            .padding(horizontal = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.animation.AnimatedVisibility(
                visible = following,
                enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(150)) +
                    androidx.compose.animation.expandHorizontally(androidx.compose.animation.core.tween(150)),
                exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)) +
                    androidx.compose.animation.shrinkHorizontally(androidx.compose.animation.core.tween(120)),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = AppAccent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                }
            }
            Text(stringResource(if (following) R.string.show_following else R.string.show_follow), color = AppText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ShowTabLabel(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val labelColor = com.music.spotui.ui.components.animatedTint(if (selected) AppText else AppMuted, label = "showTabText")
    val barWidth by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (selected) 56.dp else 0.dp,
        animationSpec = androidx.compose.animation.core.tween(180, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "showTabBarW",
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.clickable(onClick = onClick).padding(top = 10.dp)) {
        Text(text, color = labelColor, fontSize = 14.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.height(2.5.dp).width(barWidth).clip(RoundedCornerShape(2.dp)).background(AppAccent))
    }
}

@Composable
private fun AudiobookAboutSection(show: PodcastModel?) {
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val narrators = show?.narrators.orEmpty().joinToString(", ")
        if (narrators.isNotBlank()) {
            Text(stringResource(R.string.show_narrators, narrators), color = AppText.copy(alpha = 0.85f), fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
        }
        val desc = show?.description.orEmpty()
        if (desc.isNotBlank()) {
            Column(Modifier.animateContentSize(tween(220))) {
                Text(
                    text = rememberLinkedText(desc, AppAccent),
                    color = AppText.copy(alpha = 0.8f),
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    maxLines = if (expanded) Int.MAX_VALUE else 5,
                    overflow = TextOverflow.Ellipsis,
                )
                if (desc.length > 220) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(if (expanded) R.string.episode_show_less else R.string.episode_show_more),
                        color = AppText, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { expanded = !expanded },
                    )
                }
            }
        }
        if ((show?.rating ?: 0.0) > 0.0) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(tone(0xFF1E1E1E)).padding(16.dp)) {
                Text(stringResource(R.string.audiobook_what_listeners_say), color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(String.format(java.util.Locale.getDefault(), "%.1f", show!!.rating), color = AppText, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            val filled = kotlin.math.round(show.rating).toInt().coerceIn(0, 5)
                            repeat(5) { i -> Icon(Icons.Default.Star, null, tint = if (i < filled) AppAccent else AppText.copy(alpha = 0.2f), modifier = Modifier.size(16.dp)) }
                        }
                        if (show.ratingCount > 0) Text("${show.ratingCount} ratings", color = AppMuted, fontSize = 12.sp)
                    }
                }
            }
        }
        val credits = buildList {
            show?.authors.orEmpty().forEach { add(it to "Author") }
            show?.narrators.orEmpty().forEach { add(it to "Narrator") }
        }
        if (credits.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.audiobook_credits), color = AppText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                credits.forEach { (person, role) ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        InitialAvatar(name = person, size = 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(person, color = AppText, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(role, color = AppMuted, fontSize = 12.sp)
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = AppMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PodcastAboutSection(show: PodcastModel?) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(rememberLinkedText(show?.description.orEmpty(), AppAccent), color = AppText.copy(alpha = 0.8f), fontSize = 14.sp, lineHeight = 21.sp)
        if (!show?.publisher.isNullOrBlank()) Text(show!!.publisher, color = AppMuted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun SimilarMediaRow(card: MediaCard, audiobook: Boolean, onClick: () -> Unit) {
    val cover = card.images.maxByOrNull { it.width ?: 0 }?.url.orEmpty()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        GlideImage(
            model = cover,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            failure = placeholder(R.drawable.placeholder),
            modifier = Modifier.size(62.dp).clip(RoundedCornerShape(4.dp)),
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(card.title, color = AppText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(if (audiobook) "Audiobook" else "Podcast", card.subtitle?.takeIf { it.isNotBlank() }).joinToString(" · ")
            Text(sub, color = AppMuted, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!card.description.isNullOrBlank()) {
                Text(card.description!!, color = AppMuted.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(28.dp).clip(CircleShape).border(1.4.dp, AppText.copy(alpha = 0.6f), CircleShape),
        ) {
            Icon(Icons.Outlined.Add, contentDescription = null, tint = AppText, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun FreeChapterRow(title: String, durationMs: Long, playing: Boolean, onPlay: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = if (playing) AppAccent else AppText, fontSize = 15.sp, fontWeight = if (playing) FontWeight.Bold else FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (durationMs > 0L) Text(episodeMinutes(durationMs.toInt()), color = AppMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 3.dp))
            }
            PlayPauseIcon(playing = playing, contentDescription = null, tint = AppAccent, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = AppText.copy(alpha = 0.06f))
    }
}

@Composable
private fun ChapterRow(chapter: SongsModel, playing: Boolean, finished: Boolean, onPlay: () -> Unit, onMenu: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(chapter.title, color = if (playing) AppAccent else AppText, fontSize = 15.sp, fontWeight = if (playing) FontWeight.Bold else FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (finished) { Icon(Icons.Default.Check, null, tint = AppAccent, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)) }
                    Text(if (chapter.durationMs > 0) episodeMinutes(chapter.durationMs) else "", color = AppMuted, fontSize = 12.5.sp)
                }
                if (chapter.playedPositionMs > 0 && !finished) {
                    Spacer(Modifier.height(6.dp))
                    EpisodeProgressBar(chapter.playedPositionMs, chapter.durationMs, AppAccent, AppText.copy(alpha = 0.14f))
                }
            }
            Icon(Icons.Default.MoreVert, stringResource(R.string.episode_options), tint = AppText.copy(alpha = 0.7f), modifier = Modifier.padding(start = 8.dp).size(22.dp).pressable(0.9f, onClick = onMenu))
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = AppText.copy(alpha = 0.06f))
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun EpisodeCardRow(
    episode: SongsModel,
    playing: Boolean,
    finished: Boolean,
    isNew: Boolean,
    saved: Boolean,
    onSaveToggle: () -> Unit,
    onShare: () -> Unit,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
    onMenu: () -> Unit,
) {
    val date = episodeDateLabel(episode.releaseDate)
    val minutes = episodeMinutes(episode.durationMs)
    Column(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row {
            GlideImage(model = episode.coverUri, contentDescription = null, contentScale = ContentScale.Crop, failure = placeholder(R.drawable.placeholder), modifier = Modifier.size(64.dp).clip(RoundedCornerShape(4.dp)))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(episode.title, color = if (playing) AppAccent else AppText, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (episode.description.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(episode.description, color = AppMuted, fontSize = 12.5.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isNew) { Text(stringResource(R.string.episode_new), color = AppAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold); Text(" • ", color = AppMuted, fontSize = 12.sp) }
            if (finished) { Icon(Icons.Default.Check, null, tint = AppAccent, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)); Text(stringResource(R.string.episode_marked_played), color = AppMuted, fontSize = 12.sp); Text(" • ", color = AppMuted, fontSize = 12.sp) }
            val started = episode.playedPositionMs > 0 && !finished
            Text(if (date.isBlank()) minutes else "$date • $minutes", color = AppMuted, fontSize = 12.sp)
            if (started) { Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.episode_remaining, episodeClock(episode.durationMs - episode.playedPositionMs)), color = AppAccent, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
        }
        if (!finished && episode.playedPositionMs > 0) {
            Spacer(Modifier.height(6.dp))
            EpisodeProgressBar(episode.playedPositionMs, episode.durationMs, AppAccent, AppText.copy(alpha = 0.14f))
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
            Icon(Icons.Default.MoreVert, stringResource(R.string.episode_options), tint = AppText.copy(alpha = 0.78f), modifier = Modifier.size(22.dp).pressable(0.9f, onClick = onMenu))
            Spacer(Modifier.width(18.dp))
            Icon(Icons.Outlined.Share, stringResource(R.string.a11y_share), tint = AppText.copy(alpha = 0.78f), modifier = Modifier.size(20.dp).pressable(0.9f, onClick = onShare))
            Spacer(Modifier.width(12.dp))
            EpisodeDownloadButton(episode, size = 22.dp)
            Spacer(Modifier.width(10.dp))
            val epSaveBg = com.music.spotui.ui.components.animatedTint(if (saved) AppAccent else Color.Transparent, label = "epSaveBg")
            val epSaveBorder = com.music.spotui.ui.components.animatedTint(if (saved) Color.Transparent else AppText.copy(alpha = 0.65f), label = "epSaveBorder")
            val epSaveFg = com.music.spotui.ui.components.animatedTint(if (saved) Color.Black else AppText, label = "epSaveFg")
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(26.dp).clip(CircleShape)
                    .background(epSaveBg)
                    .border(1.5.dp, epSaveBorder, CircleShape)
                    .pressable(0.9f, onClick = onSaveToggle),
            ) {
                com.music.spotui.ui.components.GlyphSwap(target = saved) { on ->
                    Icon(if (on) Icons.Default.Check else Icons.Outlined.Add, stringResource(if (on) R.string.episode_unsave else R.string.episode_save), tint = epSaveFg, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(Modifier.weight(1f))
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(40.dp).clip(CircleShape).background(AppText).pressable(0.92f, onClick = onPlay)) {
                PlayPauseIcon(playing = playing, contentDescription = stringResource(R.string.episode_play), tint = AppBackground, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = AppText.copy(alpha = 0.06f))
    }
}

@OptIn(ExperimentalGlideComposeApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ShowOverflowSheet(
    title: String,
    subtitle: String,
    cover: String,
    audiobook: Boolean,
    following: Boolean,
    hasMultipleRecordings: Boolean,
    onToggleFollow: () -> Unit,
    onSwitchRecording: () -> Unit,
    onShowCode: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    LookSheet(onDismissRequest = onDismiss, containerColor = tone(0xFF1F1F1F)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                GlideImage(model = cover, contentDescription = null, contentScale = ContentScale.Crop, failure = placeholder(R.drawable.placeholder), modifier = Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)))
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(title, color = AppText, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (subtitle.isNotBlank()) Text(subtitle, color = AppMuted, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            HorizontalDivider(color = AppText.copy(alpha = 0.08f), modifier = Modifier.padding(vertical = 6.dp))
            SheetActionRow(Icons.Default.Share, stringResource(R.string.a11y_share), AppText, onClick = onShare)
            SheetActionRow(
                if (following) Icons.Default.Check else Icons.Outlined.Add,
                stringResource(if (following) R.string.show_following else R.string.show_follow),
                if (following) AppAccent else AppText,
                onClick = onToggleFollow,
            )
            if (audiobook && hasMultipleRecordings) {
                SheetActionRow(Icons.Default.SwapHoriz, "Switch recording", AppText, onClick = onSwitchRecording)
            }
            SheetActionRow(Icons.Default.QrCode2, stringResource(R.string.spotify_code_description), AppText, onClick = onShowCode)
        }
    }
}

@Composable
private fun InitialAvatar(name: String, size: androidx.compose.ui.unit.Dp) {
    val ch = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size).clip(CircleShape).background(tone(0xFF343434))) {
        Text(ch, color = AppText, fontSize = (size.value * 0.44f).sp, fontWeight = FontWeight.Bold)
    }
}

private fun formatBookDuration(ms: Long): String {
    val totalMin = (ms / 60_000L).coerceAtLeast(1L)
    val h = totalMin / 60L
    val m = totalMin % 60L
    return when {
        h > 0L && m > 0L -> "${h}h ${m}m"
        h > 0L -> "${h}h"
        else -> "${m}m"
    }
}

private fun shareShowOrBook(context: Context, showId: String, audiobook: Boolean) {
    val id = showId.substringAfterLast(':')
    val kind = if (audiobook || showId.startsWith("spotify:audiobook:")) "audiobook" else "show"
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "https://open.spotify.com/$kind/$id")
    }
    runCatching { context.startActivity(Intent.createChooser(send, context.getString(R.string.a11y_share))) }
}
