/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.music.spotui.audiobook.FreeAudiobooks
import com.music.spotui.audiobook.LibriVoxBook
import com.music.spotui.data.api.Response
import com.music.spotui.data.entity.ShowPage
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.di.Graph
import com.music.spotui.di.LocalPlayer
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.components.EpisodeProgressBar
import com.music.spotui.ui.components.episodeClock
import com.music.spotui.ui.components.episodeMinutes
import com.music.spotui.ui.components.speedLabel
import com.music.spotui.ui.look.MeshPalette
import com.music.spotui.ui.screens.EpPlayerExtras
import com.music.spotui.ui.screens.EpTranscript
import com.music.spotui.ui.screens.PodcastExtrasLoader
import com.music.spotui.ui.screens.activeParagraphIndex
import com.music.spotui.ui.screens.episodeShowId
import com.music.spotui.ui.screens.formatEpisodeReleaseDate
import com.music.spotui.ui.screens.groupIntoParagraphs
import com.music.spotui.ui.theme.AppSans
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs

internal enum class TvPodcastPanel { NONE, CAPTIONS, CHAPTERS, ABOUT, QUEUE, SPEED, SLEEP }

private val PODCAST_SPEEDS = listOf(0.5, 0.8, 1.0, 1.2, 1.5, 1.8, 2.0, 2.5, 3.0)

/**
 * Stateful TV wrapper that loads episode metadata, read-along captions, and sibling
 * chapters / episodes (Spotify podcasts, Spotify audiobooks, and free LibriVox books).
 */
@Composable
internal fun TvPodcastNowPlaying(
    state: TvPlayerState,
    actions: TvPlayerActions,
    palette: MeshPalette,
    onOpenShow: (uri: String, name: String) -> Unit,
    onDevices: () -> Unit,
    onDarkMode: () -> Unit,
    onHideTopBar: (Boolean) -> Unit,
) {
    val np by SongPlayer.nowPlaying
    val uri = np.uri
    val epId = uri.substringAfterLast(':')
    val isFreeBook = LocalPlayer.active.value && LocalPlayer.current()?.speech == true && np.contextUri.startsWith("spotify:audiobook:")
    val isAudiobook = isFreeBook || uri.startsWith("spotify:chapter:") || np.contextUri.startsWith("spotify:audiobook:")
    var extras by remember(uri) { mutableStateOf<EpPlayerExtras?>(null) }
    var showPage by remember(np.contextUri, uri) { mutableStateOf<ShowPage?>(null) }
    var loadedFreeBook by remember(np.contextUri) { mutableStateOf<LibriVoxBook?>(null) }

    LaunchedEffect(uri) {
        extras = null
        if (!isFreeBook && (uri.startsWith("spotify:episode:") || uri.startsWith("spotify:chapter:"))) {
            val loaded = PodcastExtrasLoader.load(uri, state.durationMs)
            if (loaded?.episodeId == epId) extras = loaded
        }
    }
    val validExtras = extras?.takeIf { it.episodeId == epId }
    val showId = validExtras?.showId?.takeIf { it.isNotBlank() } ?: episodeShowId(np.contextUri)
    val showUri = when {
        np.contextUri.startsWith("spotify:audiobook:") -> np.contextUri
        showId.isNotBlank() && isAudiobook -> "spotify:audiobook:$showId"
        showId.isNotBlank() -> "spotify:show:$showId"
        else -> ""
    }

    LaunchedEffect(showUri, isFreeBook) {
        showPage = null
        if (showUri.isBlank()) return@LaunchedEffect
        if (isFreeBook) {
            val b = FreeAudiobooks.loadBook(showUri) ?: return@LaunchedEffect
            loadedFreeBook = b
            showPage = ShowPage(
                show = com.music.spotui.data.entity.PodcastModel(
                    id = showUri,
                    name = b.title,
                    publisher = b.authorLine,
                    coverUri = b.cover,
                    description = b.description,
                    authors = b.authors.map { it.name },
                    narrators = b.readers,
                    audiobook = true,
                    durationMs = b.totalSeconds * 1000L,
                    accessLabel = "Free · LibriVox",
                ),
                items = b.chapters.mapIndexed { idx, ch ->
                    SongsModel(
                        id = idx,
                        title = ch.title.ifBlank { "Chapter ${ch.number}" },
                        album = b.title,
                        singer = b.authorLine.ifBlank { "LibriVox" },
                        coverUri = b.cover,
                        url = "lv:${b.id}:${ch.number}",
                        durationMs = ch.durationMs.toInt().coerceAtLeast(0),
                    )
                },
                audiobook = true,
                coverUri = b.cover,
                contextUri = showUri,
            )
            return@LaunchedEffect
        }
        runCatching {
            Graph.api.getShowPage(showUri).collect { r ->
                if (r is Response.Success) showPage = r.data
            }
        }
    }

    LaunchedEffect(uri, showUri, isFreeBook) {
        if (!isFreeBook && uri.isNotBlank()) SongPlayer.requestSaved(uri)
        if (!isFreeBook && showUri.startsWith("spotify:show:")) SongPlayer.requestSaved(showUri)
    }

    TvPodcastPlayerScreen(
        state = state,
        actions = actions,
        palette = palette,
        extras = validExtras,
        showPage = showPage,
        episodeUri = uri,
        showUri = showUri,
        isAudiobook = isAudiobook,
        isFreeBook = isFreeBook,
        speed = SongPlayer.speed.value,
        sleepEndsAt = SongPlayer.sleepEndsAt.value,
        onSetSpeed = { SongPlayer.setSpeed(it) },
        onSetSleepTimer = { SongPlayer.setSleepTimer(it) },
        onToggleSaveEpisode = { if (!isFreeBook && uri.isNotBlank()) SongPlayer.setSaved(uri, !state.liked) },
        onToggleFollowShow = {
            if (!isFreeBook && showUri.startsWith("spotify:show:")) {
                SongPlayer.setSaved(showUri, SongPlayer.library[showUri] != true)
            }
        },
        onPlaySibling = { idx, item ->
            val sp = showPage
            val fb = loadedFreeBook
            if (isFreeBook && fb != null && item.url.startsWith("lv:")) {
                val cover = fb.cover.ifBlank { sp?.coverUri.orEmpty() }
                FreeAudiobooks.playChapters(fb, cover, idx)
                Graph.currentSongState.updateSongState(cover, item.title, item.singer, true, item.id, idx, fb.title)
            } else {
                SongPlayer.playSong(
                    item.url,
                    contextUri = sp?.contextUri?.ifBlank { showUri } ?: showUri,
                    songs = sp?.items.orEmpty(),
                )
                Graph.currentSongState.updateSongState(item.coverUri, item.title, item.singer, true, item.id, idx, item.album)
            }
        },
        onOpenShow = {
            if (showUri.isNotBlank()) onOpenShow(showUri, validExtras?.showName ?: state.artist)
        },
        onDevices = onDevices,
        onDarkMode = onDarkMode,
        onHideTopBar = onHideTopBar,
    ) { modifier -> TvQueuePanel(modifier, PaddingValues(vertical = 4.dp), compact = true) }
}

/**
 * Pure, testable 10-foot Spotify-TV Podcast & Audiobook Now Playing screen:
 * - Dedicated controls: Play/Pause, −15s, +15s, playback speed picker (`0.5×`–`3×`), sleep timer.
 * - Sub-sections: `Captions` (read-along word highlight), `Chapters`/`Episodes` drawer,
 *   `About` drawer (`Episode | Show/Host | Credits`), `Queue`, and `Dark Mode`.
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun TvPodcastPlayerScreen(
    state: TvPlayerState,
    actions: TvPlayerActions,
    palette: MeshPalette,
    extras: EpPlayerExtras? = null,
    showPage: ShowPage? = null,
    episodeUri: String = "",
    showUri: String = "",
    isAudiobook: Boolean = false,
    isFreeBook: Boolean = false,
    speed: Double = 1.0,
    sleepEndsAt: Long? = null,
    initialPanel: TvPodcastPanel = TvPodcastPanel.NONE,
    onSetSpeed: (Double) -> Unit = {},
    onSetSleepTimer: (Int?) -> Unit = {},
    onToggleSaveEpisode: () -> Unit = {},
    onToggleFollowShow: () -> Unit = {},
    onPlaySibling: (Int, SongsModel) -> Unit = { _, _ -> },
    onOpenShow: () -> Unit = {},
    onDevices: () -> Unit = {},
    onDarkMode: () -> Unit = {},
    onHideTopBar: (Boolean) -> Unit = {},
    queuePanel: @Composable (Modifier) -> Unit,
) {
    var panel by remember { mutableStateOf(initialPanel) }
    var aboutTab by remember { mutableIntStateOf(0) }
    var chromeVisible by remember { mutableStateOf(true) }
    var lastNavMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val overlayMode = panel == TvPodcastPanel.CHAPTERS ||
        panel == TvPodcastPanel.ABOUT ||
        panel == TvPodcastPanel.QUEUE ||
        panel == TvPodcastPanel.SPEED ||
        panel == TvPodcastPanel.SLEEP
    val hideTopBar = overlayMode || (panel == TvPodcastPanel.CAPTIONS && !chromeVisible)
    LaunchedEffect(hideTopBar) { onHideTopBar(hideTopBar) }

    BackHandler(enabled = panel != TvPodcastPanel.NONE) { panel = TvPodcastPanel.NONE }

    LaunchedEffect(chromeVisible, lastNavMs, state.playing, panel) {
        if (!chromeVisible || !state.playing || overlayMode || panel != TvPodcastPanel.CAPTIONS) return@LaunchedEffect
        while (isActive) {
            delay(500)
            if (System.currentTimeMillis() - lastNavMs > 9_000L) {
                chromeVisible = false
                break
            }
        }
    }

    val tint = palette.colors.firstOrNull() ?: Color(0xFF1E323A)
    val captionsBg = lerp(tint, Color(0xFF0C1418), 0.56f)
    val highlightBox = lerp(tint, Color(0xFFE94B7A), 0.42f)

    val effectiveTitle = extras?.title?.takeIf { it.isNotBlank() } ?: state.title
    val effectiveShow = extras?.showName?.takeIf { it.isNotBlank() }
        ?: showPage?.show?.name?.takeIf { it.isNotBlank() }
        ?: state.artist.ifBlank { state.contextName }
    val effectiveCover = state.coverUrl.ifBlank { extras?.showCover.orEmpty() }.ifBlank { showPage?.coverUri.orEmpty() }
    val publisherOrAuthors = showPage?.show?.byline?.takeIf { it.isNotBlank() }
        ?: extras?.showPublisher.orEmpty()
    val releaseLabel = formatEpisodeReleaseDate(extras?.releaseIso.orEmpty())
    val episodeSaved = state.liked || (episodeUri.isNotBlank() && SongPlayer.library[episodeUri] == true)
    val showFollowed = showUri.isNotBlank() && SongPlayer.library[showUri] == true
    val siblings = showPage?.items.orEmpty()
    val hasSiblings = siblings.isNotEmpty()
    val badgeText = when {
        isFreeBook -> stringResource(R.string.tv_free_librivox_badge)
        isAudiobook -> stringResource(R.string.tv_audiobook_badge)
        else -> stringResource(R.string.tv_podcast_badge)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(if (panel == TvPodcastPanel.CAPTIONS) captionsBg else TvBg)
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown) {
                    lastNavMs = System.currentTimeMillis()
                    if (!chromeVisible) {
                        chromeVisible = true
                        return@onPreviewKeyEvent true
                    }
                }
                false
            },
    ) {
        if (panel != TvPodcastPanel.CAPTIONS) {
            TvHeroBackdrop(
                imageUrl = effectiveCover,
                seed = effectiveShow.ifBlank { effectiveTitle },
                modifier = Modifier.fillMaxSize(),
                rightWeighted = false,
            ) {}
        }

        // Captions hero mode when active.
        if (panel == TvPodcastPanel.CAPTIONS) {
            val transcript = extras?.transcript
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = if (chromeVisible) TvBarHeight else 24.dp, start = 96.dp, end = 96.dp, bottom = if (chromeVisible) 246.dp else 44.dp)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.00f to Color.Transparent,
                                0.08f to Color.Black,
                                0.78f to Color.Black,
                                0.94f to Color.Transparent,
                                1.00f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                    .clipToBounds(),
            ) {
                if (transcript != null) {
                    TvLiveCaptionsPanel(
                        transcript = transcript,
                        positionMs = state.positionMs,
                        backgroundColor = captionsBg,
                        highlightColor = highlightBox,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        stringResource(R.string.tv_no_captions),
                        style = TvType.headlineSmall,
                        color = TvSubtle,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        // Bottom-anchored Podcast / Audiobook info + dedicated transport controls.
        val chromeAlpha by animateFloatAsState(
            if (chromeVisible || overlayMode) 1f else 0f,
            tween(220, easing = FastOutSlowInEasing),
            label = "tvPodcastChrome",
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(if (overlayMode) 0.53f else 1f)
                .padding(start = TvSpace.start, end = if (overlayMode) 20.dp else TvSpace.start, bottom = 26.dp),
        ) {
            // Cover + Badge + Title + Clickable Show/Host + Release/Duration + Save pill.
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    Modifier
                        .size(if (overlayMode) 128.dp else 136.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(tvSeedBrush(effectiveShow.ifBlank { effectiveTitle })),
                ) {
                    if (effectiveCover.isNotBlank()) {
                        GlideImage(
                            model = effectiveCover,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Column(
                    Modifier
                        .weight(1f)
                        .padding(start = 18.dp, bottom = 4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (isFreeBook) TvAccent else Color.White.copy(alpha = 0.16f))
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                        ) {
                            Text(
                                badgeText.uppercase(),
                                color = if (isFreeBook) Color.Black else Color.White,
                                fontFamily = AppSans,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                            )
                        }
                        val meta = buildList {
                            if (releaseLabel.isNotBlank()) add(releaseLabel)
                            if (state.durationMs > 0L) add(episodeMinutes(state.durationMs.toInt()))
                        }.joinToString(" · ")
                        if (meta.isNotBlank()) {
                            Text(meta, style = TvType.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (overlayMode) {
                        Text(
                            text = effectiveTitle,
                            color = Color.White,
                            fontFamily = AppSans,
                            fontSize = 23.sp,
                            lineHeight = 28.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        TvMarquee(effectiveTitle, 28.sp, FontWeight.Bold, Color.White)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            effectiveShow,
                            color = TvAccent,
                            fontFamily = AppSans,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .tvPill(RoundedCornerShape(6.dp), focusedFill = Color(0x26FFFFFF), focusedScale = 1f, onClick = onOpenShow)
                                .padding(horizontal = 3.dp, vertical = 1.dp),
                        )
                        if (publisherOrAuthors.isNotBlank() && publisherOrAuthors != effectiveShow) {
                            Text("•", color = TvSubtle, fontFamily = AppSans, fontSize = 13.sp)
                            Text(
                                publisherOrAuthors,
                                style = TvType.bodyMedium,
                                color = TvSubtle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (!isFreeBook && !overlayMode) {
                    TvActionPill(
                        painter = if (episodeSaved) rememberVectorPainter(Icons.Rounded.CheckCircle) else painterResource(R.drawable.ic_add),
                        label = stringResource(if (episodeSaved) R.string.tv_saved else R.string.tv_save),
                        modifier = Modifier.padding(bottom = 12.dp).graphicsLayer { alpha = chromeAlpha },
                        onClick = onToggleSaveEpisode,
                    )
                }
            }

            if (!overlayMode) {
                Spacer(Modifier.height(16.dp))
                val playFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { delay(80); playFocus.requestFocus() } }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = chromeAlpha },
                ) {
                    TvIconButton(
                        painter = painterResource(if (state.playing) R.drawable.ic_bc_pause else R.drawable.ic_bc_play),
                        label = stringResource(if (state.playing) R.string.immersive_player_pause else R.string.immersive_player_play),
                        size = 52.dp,
                        tint = Color.Black,
                        base = Color.White,
                        iconFraction = 0.56f,
                        modifier = Modifier.focusRequester(playFocus),
                        onClick = actions.playPause,
                    )
                    Spacer(Modifier.width(16.dp))
                    TvSeekBar(state, actions, Modifier.weight(1f), scrubStepMs = 15_000L)
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = chromeAlpha },
                ) {
                    // Podcast transport controls (left): −15s, +15s, Speed pill, Sleep timer.
                    TvSkipButton(back = true) { SongPlayer.skipBy(-15_000L) }
                    Spacer(Modifier.width(8.dp))
                    TvSkipButton(back = false) { SongPlayer.skipBy(15_000L) }
                    Spacer(Modifier.width(10.dp))
                    TvActionPill(
                        icon = null,
                        label = stringResource(R.string.player_speed_chip, speedLabel(speed)),
                        selected = abs(speed - 1.0) > 0.03,
                        onClick = { panel = if (panel == TvPodcastPanel.SPEED) TvPodcastPanel.NONE else TvPodcastPanel.SPEED },
                    )
                    Spacer(Modifier.width(8.dp))
                    val sleepActive = sleepEndsAt != null
                    if (sleepActive) {
                        TvActionPill(
                            icon = Icons.Outlined.Timer,
                            label = stringResource(R.string.tv_sleep_timer_on),
                            selected = true,
                            onClick = { panel = if (panel == TvPodcastPanel.SLEEP) TvPodcastPanel.NONE else TvPodcastPanel.SLEEP },
                        )
                    } else {
                        TvIconButton(
                            painter = rememberVectorPainter(Icons.Outlined.Timer),
                            label = stringResource(R.string.tv_sleep_timer),
                            size = 40.dp,
                            tint = if (panel == TvPodcastPanel.SLEEP) TvAccent else Color.White.copy(alpha = 0.88f),
                            iconFraction = 0.52f,
                            onClick = { panel = if (panel == TvPodcastPanel.SLEEP) TvPodcastPanel.NONE else TvPodcastPanel.SLEEP },
                        )
                    }
                    if (state.deviceName != null) {
                        Spacer(Modifier.width(6.dp))
                        TvIconButton(
                            painter = painterResource(R.drawable.ic_devices),
                            label = stringResource(R.string.listen_on),
                            size = 40.dp,
                            tint = TvAccent,
                            iconFraction = 0.50f,
                            onClick = onDevices,
                        )
                    }

                    Spacer(Modifier.weight(1f))

                    // Podcast sub-section tabs (right): Captions, Chapters/Episodes, About, Queue, Dark Mode.
                    TvActionPill(
                        icon = Icons.Outlined.ClosedCaption,
                        label = stringResource(R.string.tv_captions),
                        selected = panel == TvPodcastPanel.CAPTIONS,
                        onClick = { panel = if (panel == TvPodcastPanel.CAPTIONS) TvPodcastPanel.NONE else TvPodcastPanel.CAPTIONS },
                    )
                    if (hasSiblings) {
                        Spacer(Modifier.width(8.dp))
                        TvActionPill(
                            icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                            label = stringResource(if (isAudiobook) R.string.show_tab_chapters else R.string.show_tab_episodes),
                            selected = panel == TvPodcastPanel.CHAPTERS,
                            onClick = { panel = if (panel == TvPodcastPanel.CHAPTERS) TvPodcastPanel.NONE else TvPodcastPanel.CHAPTERS },
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    TvActionPill(
                        icon = Icons.Outlined.Info,
                        label = stringResource(R.string.show_tab_about),
                        selected = panel == TvPodcastPanel.ABOUT,
                        onClick = { panel = if (panel == TvPodcastPanel.ABOUT) TvPodcastPanel.NONE else TvPodcastPanel.ABOUT },
                    )
                    Spacer(Modifier.width(8.dp))
                    TvActionPill(
                        painter = painterResource(R.drawable.ic_queue),
                        label = stringResource(R.string.immersive_player_queue),
                        selected = panel == TvPodcastPanel.QUEUE,
                        onClick = { panel = if (panel == TvPodcastPanel.QUEUE) TvPodcastPanel.NONE else TvPodcastPanel.QUEUE },
                    )
                    Spacer(Modifier.width(8.dp))
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_sleep_timer),
                        label = stringResource(R.string.tv_dark_mode),
                        size = 40.dp,
                        tint = Color.White.copy(alpha = 0.88f),
                        iconFraction = 0.50f,
                        onClick = onDarkMode,
                    )
                }
            }
        }

        // Right-side drawer: Chapters / Episodes.
        TvPodcastOverlayDrawer(
            visible = panel == TvPodcastPanel.CHAPTERS,
            modifier = Modifier.align(Alignment.CenterEnd).padding(top = 24.dp, end = TvSpace.start, bottom = 24.dp),
        ) {
            Text(
                stringResource(if (isAudiobook) R.string.show_tab_chapters else R.string.show_tab_episodes),
                style = TvType.titleLarge,
                color = Color.White,
            )
            if (effectiveShow.isNotBlank()) {
                Text(
                    effectiveShow,
                    style = TvType.bodySmall,
                    color = TvSubtle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
                )
            }
            val listState = rememberLazyListState()
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth().tvScrollbar(listState),
                contentPadding = PaddingValues(end = 10.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                itemsIndexed(siblings, key = { i, item -> "$i:${item.url}" }) { idx, item ->
                    val active = item.title == effectiveTitle ||
                        (episodeUri.isNotBlank() && ("spotify:${item.url}" == episodeUri || item.url == episodeUri))
                    TvPodcastSiblingRow(
                        index = idx + 1,
                        item = item,
                        active = active,
                        isAudiobook = isAudiobook,
                    ) {
                        onPlaySibling(idx, item)
                        panel = TvPodcastPanel.NONE
                    }
                }
            }
        }

        // Right-side drawer: About Episode / About Podcast & Host / Credits.
        TvPodcastOverlayDrawer(
            visible = panel == TvPodcastPanel.ABOUT,
            modifier = Modifier.align(Alignment.CenterEnd).padding(top = 24.dp, end = TvSpace.start, bottom = 24.dp),
        ) {
            val subTabs = listOf(
                stringResource(R.string.tv_about_episode),
                stringResource(if (isAudiobook) R.string.tv_about_audiobook else R.string.tv_about_podcast),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                subTabs.forEachIndexed { idx, label ->
                    TvFilterChip(label = label, selected = aboutTab == idx) { aboutTab = idx }
                }
            }
            val scrollState = rememberLazyListState()
            LazyColumn(
                state = scrollState,
                modifier = Modifier.weight(1f).fillMaxWidth().tvScrollbar(scrollState),
                contentPadding = PaddingValues(end = 8.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (aboutTab == 0) {
                    item("epTitle") {
                        Text(effectiveTitle, style = TvType.titleLarge, color = Color.White)
                        if (releaseLabel.isNotBlank() || state.durationMs > 0L) {
                            Text(
                                listOfNotNull(
                                    releaseLabel.takeIf { it.isNotBlank() },
                                    state.durationMs.takeIf { it > 0L }?.let { episodeMinutes(it.toInt()) },
                                ).joinToString(" · "),
                                style = TvType.bodySmall,
                                color = TvSubtle,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                    val epDesc = extras?.description?.takeIf { it.isNotBlank() }
                        ?: showPage?.items?.firstOrNull { it.title == effectiveTitle }?.description.orEmpty()
                    if (epDesc.isNotBlank()) {
                        item("epDesc") {
                            Text(epDesc, style = TvType.bodyMedium, color = Color.White.copy(alpha = 0.85f), lineHeight = 20.sp)
                        }
                    }
                    if (!isFreeBook) {
                        item("epActions") {
                            TvActionPill(
                                painter = if (episodeSaved) rememberVectorPainter(Icons.Rounded.CheckCircle) else painterResource(R.drawable.ic_add),
                                label = stringResource(if (episodeSaved) R.string.tv_saved else R.string.tv_save),
                                onClick = onToggleSaveEpisode,
                            )
                        }
                    }
                } else {
                    item("showHeader") {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(
                                Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(tvSeedBrush(effectiveShow)),
                            ) {
                                val sCover = showPage?.coverUri?.ifBlank { extras?.showCover.orEmpty() }.orEmpty().ifBlank { effectiveCover }
                                if (sCover.isNotBlank()) {
                                    GlideImage(model = sCover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                }
                            }
                            Column(Modifier.weight(1f)) {
                                Text(effectiveShow, style = TvType.titleMedium, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (publisherOrAuthors.isNotBlank()) {
                                    Text(publisherOrAuthors, style = TvType.bodySmall, color = TvSubtle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    val showDesc = showPage?.show?.description?.takeIf { it.isNotBlank() } ?: extras?.showDescription.orEmpty()
                    if (showDesc.isNotBlank()) {
                        item("showDesc") {
                            Text(showDesc, style = TvType.bodyMedium, color = Color.White.copy(alpha = 0.85f), lineHeight = 20.sp)
                        }
                    }
                    val credits = buildList {
                        showPage?.show?.authors.orEmpty().forEach { add(it to "Author") }
                        showPage?.show?.narrators.orEmpty().forEach { add(it to "Narrator") }
                        if (isEmpty() && publisherOrAuthors.isNotBlank()) add(publisherOrAuthors to if (isAudiobook) "Creator" else "Host / Publisher")
                    }
                    if (credits.isNotEmpty()) {
                        item("credits") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(stringResource(R.string.tv_host_publisher), style = TvType.titleSmall, color = Color.White)
                                credits.forEach { (person, role) ->
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF333333)),
                                        ) {
                                            Text(
                                                person.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                                                fontFamily = AppSans,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                            )
                                        }
                                        Column {
                                            Text(person, style = TvType.bodyMedium, color = Color.White, fontWeight = FontWeight.SemiBold)
                                            Text(role, style = TvType.bodySmall, color = TvSubtle)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item("showButtons") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!isFreeBook && showUri.startsWith("spotify:show:")) {
                                TvActionPill(
                                    icon = null,
                                    label = stringResource(if (showFollowed) R.string.show_following else R.string.show_follow),
                                    selected = showFollowed,
                                    onClick = onToggleFollowShow,
                                )
                            }
                            if (showUri.isNotBlank()) {
                                TvActionPill(null, stringResource(R.string.tv_go_to_show), onClick = onOpenShow)
                            }
                        }
                    }
                }
            }
        }

        // Right-side drawer: Queue.
        TvPodcastOverlayDrawer(
            visible = panel == TvPodcastPanel.QUEUE,
            modifier = Modifier.align(Alignment.CenterEnd).padding(top = 24.dp, end = TvSpace.start, bottom = 24.dp),
        ) {
            Text(
                text = if (effectiveShow.isNotBlank()) stringResource(R.string.tv_next_from, effectiveShow)
                else stringResource(R.string.immersive_player_queue),
                style = TvType.titleMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 10.dp),
            )
            queuePanel(Modifier.weight(1f).fillMaxWidth())
        }

        // Right-side drawer: Playback Speed picker.
        TvPodcastOverlayDrawer(
            visible = panel == TvPodcastPanel.SPEED,
            width = 280.dp,
            fillHeight = false,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = TvSpace.start),
        ) {
            Text(stringResource(R.string.playback_speed), style = TvType.titleLarge, color = Color.White, modifier = Modifier.padding(bottom = 12.dp))
            PODCAST_SPEEDS.chunked(3).forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                ) {
                    row.forEach { sp ->
                        val active = abs(speed - sp) < 0.03
                        TvFilterChip(
                            label = stringResource(R.string.player_speed_chip, speedLabel(sp)),
                            selected = active,
                        ) {
                            onSetSpeed(sp)
                            panel = TvPodcastPanel.NONE
                        }
                    }
                }
            }
        }

        // Right-side drawer: Sleep timer picker.
        TvPodcastOverlayDrawer(
            visible = panel == TvPodcastPanel.SLEEP,
            width = 290.dp,
            fillHeight = false,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = TvSpace.start),
        ) {
            Text(stringResource(R.string.tv_sleep_timer), style = TvType.titleLarge, color = Color.White, modifier = Modifier.padding(bottom = 10.dp))
            val endLabel = stringResource(R.string.tv_end_of_episode)
            val options = buildList {
                listOf(5, 10, 15, 30, 45).forEach { m -> add(stringResource(R.string.sleep_minutes, m) to m) }
                add(stringResource(R.string.mute_chat_duration_one_hour) to 60)
                add(endLabel to 0)
            }
            options.forEach { (label, mins) ->
                TvOptionRow(label = label, active = false) {
                    onSetSleepTimer(mins)
                    panel = TvPodcastPanel.NONE
                }
            }
            if (sleepEndsAt != null) {
                Spacer(Modifier.height(4.dp))
                TvOptionRow(label = stringResource(R.string.context_menu_sleep_timer_turn_off), active = true) {
                    onSetSleepTimer(null)
                    panel = TvPodcastPanel.NONE
                }
            }
        }
    }
}

@Composable
private fun TvPodcastOverlayDrawer(
    visible: Boolean,
    width: androidx.compose.ui.unit.Dp = 368.dp,
    fillHeight: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(tween(220)) { it / 2 } + fadeIn(tween(180)),
        exit = slideOutHorizontally(tween(180)) { it / 2 } + fadeOut(tween(140)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .width(width)
                .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xE8141414))
                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                .padding(horizontal = 18.dp, vertical = 18.dp),
            content = content,
        )
    }
}

@Composable
private fun TvSkipButton(back: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, tween(130), label = "tvSkipScale")
    val tint = if (focused) Color.Black else Color.White.copy(alpha = 0.92f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(42.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(if (focused) Color.White else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        Icon(
            imageVector = if (back) Icons.Default.RotateLeft else Icons.Default.RotateRight,
            contentDescription = stringResource(if (back) R.string.player_back_15 else R.string.player_forward_15),
            tint = tint,
            modifier = Modifier.size(34.dp),
        )
        Text(
            text = "15",
            color = tint,
            fontFamily = AppSans,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun TvPodcastSiblingRow(
    index: Int,
    item: SongsModel,
    active: Boolean,
    isAudiobook: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val fg = when {
        focused -> Color.Black
        active -> TvAccent
        else -> Color.White
    }
    val sub = if (focused) Color.Black.copy(alpha = 0.72f) else TvSubtle
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) Color.White else if (active) Color(0x1F1DB954) else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (isAudiobook) {
                Text(
                    "$index",
                    color = sub,
                    fontFamily = AppSans,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(22.dp),
                    textAlign = TextAlign.End,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(item.title, color = fg, fontFamily = AppSans, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (item.durationMs > 0) {
                    Text(episodeMinutes(item.durationMs), color = sub, fontFamily = AppSans, fontSize = 11.5.sp, modifier = Modifier.padding(top = 2.dp))
                }
            }
            if (active && !focused) {
                Icon(Icons.Default.Check, null, tint = TvAccent, modifier = Modifier.size(16.dp))
            }
        }
        if (item.playedPositionMs > 0L && item.durationMs > 0) {
            Spacer(Modifier.height(6.dp))
            EpisodeProgressBar(
                positionMs = item.playedPositionMs,
                durationMs = item.durationMs,
                color = if (focused) Color.Black else TvAccent,
                track = if (focused) Color.Black.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.16f),
            )
        }
    }
}

@Composable
private fun TvOptionRow(label: String, active: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val fg = when {
        focused -> Color.Black
        active -> TvAccent
        else -> Color.White
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) Color.White else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text(label, color = fg, fontFamily = AppSans, fontSize = 14.sp, fontWeight = if (active || focused) FontWeight.Bold else FontWeight.Medium)
    }
}

/** 10-foot read-along podcast captions reusing mobile paragraph grouping + AppSans typography. */
@Composable
private fun TvLiveCaptionsPanel(
    transcript: EpTranscript,
    positionMs: () -> Long,
    backgroundColor: Color,
    highlightColor: Color,
    modifier: Modifier = Modifier,
) {
    var pos by remember { mutableLongStateOf(positionMs()) }
    LaunchedEffect(positionMs) {
        while (isActive) withFrameMillis { pos = positionMs() }
    }
    val paragraphs = remember(transcript) { groupIntoParagraphs(transcript, maxChars = 150, maxWords = 26) }
    if (paragraphs.isEmpty()) return
    val paraIdx = activeParagraphIndex(paragraphs, pos).coerceIn(0, paragraphs.lastIndex)
    val dim = remember(backgroundColor) { lerp(Color.White, backgroundColor, 0.48f) }

    Box(contentAlignment = Alignment.CenterStart, modifier = modifier) {
        AnimatedContent(
            targetState = paraIdx,
            transitionSpec = {
                val forward = targetState >= initialState
                (fadeIn(tween(220)) + slideInVertically(tween(260, easing = FastOutSlowInEasing)) { if (forward) it / 12 else -it / 12 }) togetherWith
                    (fadeOut(tween(150)) + slideOutVertically(tween(190, easing = FastOutSlowInEasing)) { if (forward) -it / 12 else it / 12 })
            },
            label = "tvCaptionParagraph",
        ) { shownIdx ->
            val p = paragraphs[shownIdx]
            val activeWord = p.wordSpans.indexOfLast { it.startMs <= pos }.takeIf { it >= 0 }
            val annotated = buildAnnotatedString {
                append(p.text)
                addStyle(SpanStyle(color = dim), 0, p.text.length)
                val span = activeWord?.let { p.wordSpans.getOrNull(it) }
                if (span != null && span.range.first >= 0 && span.range.last < p.text.length) {
                    if (span.range.first > 0) {
                        addStyle(SpanStyle(color = lerp(Color.White, dim, 0.25f)), 0, span.range.first)
                    }
                    addStyle(SpanStyle(color = Color.White, background = highlightColor), span.range.first, span.range.last + 1)
                } else if (p.isMusic) {
                    addStyle(SpanStyle(color = Color.White), 0, p.text.length)
                }
            }
            Text(
                text = annotated,
                fontFamily = AppSans,
                fontSize = 28.sp,
                lineHeight = 40.sp,
                fontWeight = FontWeight.Bold,
                fontStyle = if (p.isMusic) FontStyle.Italic else FontStyle.Normal,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
