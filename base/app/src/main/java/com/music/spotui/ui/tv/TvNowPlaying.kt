/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.ui.tv

import android.os.Build
import android.view.TextureView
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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation.compose.rememberNavController
import app.myspoti.engine.R
import app.myspoti.power.EnergySettings
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.music.spotui.data.DataSaver
import com.music.spotui.data.api.Response
import com.music.spotui.data.entity.ArtistOverviewModel
import com.music.spotui.data.preferences.TvMediaPrefs
import com.music.spotui.di.Graph
import com.music.spotui.di.SongPlayer
import com.music.spotui.extensions.Extensions
import com.music.spotui.ui.components.ArtistChooser
import com.music.spotui.ui.components.RepeatIcons
import com.music.spotui.ui.look.rememberArtworkColors
import com.music.spotui.ui.theme.AppSans
import com.music.spotui.ui.vibes.VibeVideoSource
import com.music.spotui.ui.vibes.VibesCanvasController
import com.music.spotui.ui.vibes.VibesRepository
import com.music.spotui.ui.vibes.VibesVideoController
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.NumberFormat

private const val CHROME_HIDE_MS = 9_000L

internal enum class TvPlayerMode { NONE, LYRICS, QUEUE, ABOUT }

@Composable
internal fun TvNowPlaying(
    onArtist: (id: String, name: String) -> Unit,
    onOpenShow: (uri: String, name: String) -> Unit = { _, _ -> },
    onOpenExtensions: () -> Unit = {},
    onDarkMode: () -> Unit = {},
    onHideTopBar: (Boolean) -> Unit = {},
) {
    val bridge = rememberTvPlayer(rememberNavController())
    val state = bridge.state
    var devices by remember { mutableStateOf(false) }
    var artistOverview by remember(state.trackId, state.artist) { mutableStateOf<ArtistOverviewModel?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(state.trackId, state.artist) {
        if (state.artist.isBlank()) return@LaunchedEffect
        val first = runCatching {
            ArtistChooser.artistsOf(state.trackId, state.artist).firstOrNull()
        }.getOrNull()
        val id = first?.uri?.substringAfterLast(':').orEmpty()
        val name = first?.name ?: state.artist.substringBefore(',').trim()
        runCatching {
            Graph.api.getArtistOverview(name, id).collect { r ->
                if (r is Response.Success) artistOverview = r.data
            }
        }
    }

    if (devices) TvDevicesDialog { devices = false }

    val noAudioExt = Extensions.isReady && !Extensions.audioSourceOn() && !state.isEpisode
    val palette = rememberArtworkColors(state.coverUrl.ifBlank { null })

    if (state.isEpisode) {
        TvPodcastNowPlaying(
            state = state,
            actions = bridge.actions,
            palette = palette,
            onOpenShow = onOpenShow,
            onDevices = { devices = true },
            onDarkMode = onDarkMode,
            onHideTopBar = onHideTopBar,
        )
        return
    }

    TvPlayerScreen(
        state = state,
        actions = bridge.actions,
        palette = palette,
        artistOverview = artistOverview,
        noAudioExtension = noAudioExt,
        onOpenExtensions = onOpenExtensions,
        onArtist = {
            scope.launch {
                val a = ArtistChooser.artistsOf(state.trackId, state.artist).firstOrNull { it.uri.isNotBlank() } ?: return@launch
                onArtist(a.uri.substringAfterLast(':'), a.name)
            }
        },
        onDevices = { devices = true },
        onDarkMode = onDarkMode,
        onHideTopBar = onHideTopBar,
    ) { queue, modifier ->
        if (queue) TvQueuePanel(modifier, PaddingValues(vertical = 4.dp), compact = true)
        else TvLyricsPanel(modifier, PaddingValues(vertical = 8.dp))
    }
}

/**
 * Spotify-TV Now Playing screen:
 * - Default (`player.png`): bottom-anchored 120 dp cover (Apple animated when enabled), title, artist,
 *   Saved pill, white Play/Pause circle beside full-width seekbar (`00:12` / `-03:57`), unified
 *   canonical transport buttons + labeled pills.
 * - `Lyrics` (`player_lyrics_view_click.png` -> idle `player_lyrics_view.png`): solid tinted cover backdrop.
 * - `Queue` (`player_queue.png`): hides top bar + bottom controls; shows cover+title bottom-left and
 *   spacious full-height translucent `"Next from <context>"` card on the right.
 * - `About` (`player_about_the_artist.png`): hides top bar + bottom controls; shows full-height
 *   `"About the artist"` card with large artist photo, verified badge, monthly listeners, bio,
 *   `Follow`, and `Go to artist`.
 */
@Composable
internal fun TvPlayerScreen(
    state: TvPlayerState,
    actions: TvPlayerActions,
    palette: com.music.spotui.ui.look.MeshPalette,
    artistOverview: ArtistOverviewModel? = null,
    noAudioExtension: Boolean = false,
    onOpenExtensions: () -> Unit = {},
    initialMode: TvPlayerMode = TvPlayerMode.NONE,
    initialIdle: Boolean = false,
    isRadio: Boolean = com.music.spotui.radio.RadioPlayer.isActive(),
    radioQualityLabel: String? = null,
    onJumpToLive: () -> Unit = { com.music.spotui.radio.RadioPlayer.seekToLive() },
    onArtist: () -> Unit,
    onDevices: () -> Unit,
    onDarkMode: () -> Unit = {},
    onHideTopBar: (Boolean) -> Unit = {},
    panel: @Composable (queue: Boolean, Modifier) -> Unit,
) {
    var mode by remember { mutableStateOf(initialMode) }
    var chromeVisible by remember { mutableStateOf(!initialIdle) }
    var lastNavMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val context = LocalContext.current
    val energy by EnergySettings.state.collectAsState()
    val canMedia = !DataSaver.active &&
        !energy.policy.lowPower &&
        !Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
    var videoActive by remember(TvMediaPrefs.showVideo, TvMediaPrefs.defaultVideo) {
        mutableStateOf(TvMediaPrefs.showVideo && TvMediaPrefs.defaultVideo)
    }
    var canvasUrl by remember(state.trackId) { mutableStateOf<String?>(null) }
    var canvasReady by remember(state.trackId) { mutableStateOf(false) }
    var videoSource by remember(state.trackId) { mutableStateOf<VibeVideoSource?>(null) }
    var videoReady by remember(state.trackId) { mutableStateOf(false) }
    val showVideoLayer = TvMediaPrefs.showVideo && videoActive && !state.isEpisode && mode != TvPlayerMode.LYRICS && canMedia
    val showCanvasLayer = !showVideoLayer && TvMediaPrefs.defaultCanvas && !state.isEpisode && mode != TvPlayerMode.LYRICS && canMedia

    val canvasController = remember(context) { VibesCanvasController(context.applicationContext) }
    val videoController = remember(context) { VibesVideoController(context.applicationContext) }
    DisposableEffect(Unit) {
        canvasController.onFirstFrame = { u -> if (u == canvasUrl) canvasReady = true }
        canvasController.onError = { u -> if (u == canvasUrl) { canvasUrl = null; canvasReady = false } }
        videoController.onFirstFrame = { tid -> if (tid == state.trackId) videoReady = true }
        videoController.onError = { tid -> if (tid == state.trackId) { videoSource = null; videoReady = false } }
        onDispose {
            canvasController.release()
            videoController.release()
        }
    }

    LaunchedEffect(state.trackId, showVideoLayer, showCanvasLayer, state.song) {
        if (!showVideoLayer) {
            videoController.stop()
            videoSource = null
            videoReady = false
        }
        if (!showCanvasLayer) {
            canvasController.stop()
            canvasUrl = null
            canvasReady = false
        }
        val reqId = state.trackId
        if (reqId.isBlank()) return@LaunchedEffect
        if (showVideoLayer) {
            val s = state.song ?: return@LaunchedEffect
            val vs = runCatching { VibesRepository.resolveVideoStream(s) }.getOrNull()
            if (isActive && state.trackId == reqId) videoSource = vs
        } else if (showCanvasLayer) {
            val c = runCatching { VibesRepository.resolveCanvasUrl(reqId) }.getOrNull()
            if (isActive && state.trackId == reqId) canvasUrl = c
        }
    }

    LaunchedEffect(state.playing, showVideoLayer, showCanvasLayer, videoSource, canvasUrl) {
        if (showVideoLayer && videoSource != null) {
            videoController.setPlaying(state.playing)
        }
        if (showCanvasLayer && !canvasUrl.isNullOrBlank()) {
            canvasController.setPlaying(state.playing)
        }
    }

    val radioActive = isRadio
    val overlayMode = !radioActive && (mode == TvPlayerMode.QUEUE || mode == TvPlayerMode.ABOUT)
    val hideTopBar = (!radioActive && mode == TvPlayerMode.LYRICS && !chromeVisible) || overlayMode
    LaunchedEffect(radioActive) { if (radioActive) mode = TvPlayerMode.NONE }
    LaunchedEffect(hideTopBar) { onHideTopBar(hideTopBar) }

    BackHandler(enabled = mode != TvPlayerMode.NONE) { mode = TvPlayerMode.NONE }

    LaunchedEffect(chromeVisible, lastNavMs, state.playing, mode) {
        if (!chromeVisible || !state.playing || overlayMode) return@LaunchedEffect
        while (isActive) {
            delay(500)
            if (System.currentTimeMillis() - lastNavMs > CHROME_HIDE_MS) {
                chromeVisible = false
                break
            }
        }
    }

    val tint = palette.colors.firstOrNull() ?: Color(0xFF1A2340)
    val lyricsBg = lerp(tint, Color(0xFF0A1024), 0.58f)
    val backdropUrl = artistOverview?.headerImage?.takeIf { it.isNotBlank() } ?: state.coverUrl

    Box(
        Modifier
            .fillMaxSize()
            .background(if (mode == TvPlayerMode.LYRICS) lyricsBg else TvBg)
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
        // Optional single TV backdrop video/canvas layer rendered at FULL alpha = 1f underneath the cover scrim.
        if (showVideoLayer && videoSource != null) {
            val activeVs = videoSource!!
            AndroidView(
                factory = { ctx -> TextureView(ctx) },
                update = { view ->
                    videoController.play(activeVs, view, isMuted = true, autoPlay = state.playing)
                },
                modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().background(Color(0x66000000)))
        } else if (showCanvasLayer && !canvasUrl.isNullOrBlank()) {
            val activeCanvas = canvasUrl!!
            AndroidView(
                factory = { ctx -> TextureView(ctx) },
                update = { view ->
                    canvasController.play(activeCanvas, view, autoPlay = state.playing)
                },
                modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().background(Color(0x66000000)))
        }
        val movingBackdropReady = (showVideoLayer && videoReady) || (showCanvasLayer && canvasReady)
        if (mode != TvPlayerMode.LYRICS && !movingBackdropReady) {
            TvHeroBackdrop(
                imageUrl = backdropUrl,
                seed = state.title,
                modifier = Modifier.fillMaxSize(),
                rightWeighted = false,
            ) {}
        }

        if (state.title.isBlank()) {
            Text(stringResource(R.string.immersive_shell_now_playing), style = TvType.headlineSmall, color = TvSubtle, modifier = Modifier.align(Alignment.Center))
            return@Box
        }

        AnimatedContent(
            targetState = mode == TvPlayerMode.LYRICS && !chromeVisible,
            transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(220)) },
            label = "tvPlayerLayout",
        ) { fullLyrics ->
            if (fullLyrics) {
                Row(
                    Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 44.dp),
                    horizontalArrangement = Arrangement.spacedBy(48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.width(300.dp)) {
                        TvAnimatedCover(
                            coverUrl = state.coverUrl,
                            title = state.title,
                            artist = state.artist,
                            album = state.album,
                            playing = state.playing,
                            modifier = Modifier.size(280.dp).clip(RoundedCornerShape(6.dp)),
                            shape = RoundedCornerShape(6.dp),
                        )
                        Spacer(Modifier.height(18.dp))
                        TvMarquee(state.title, 26.sp, FontWeight.Bold, Color.White)
                        Spacer(Modifier.height(4.dp))
                        Text(state.artist, style = TvType.bodyLarge, color = TvSubtle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    panel(false, Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Box(Modifier.fillMaxSize()) {
                    // Lyrics panel with controls visible (`player_lyrics_view_click.png`).
                    if (mode == TvPlayerMode.LYRICS) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .padding(top = TvBarHeight, start = 176.dp, end = 64.dp, bottom = 250.dp)
                                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                .drawWithContent {
                                    drawContent()
                                    // Multi-stop smooth fade that hits alpha 0 well before the bottom edge (zero hard cut).
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            0.00f to Color.Transparent,
                                            0.04f to Color.Black.copy(alpha = 0.25f),
                                            0.11f to Color.Black,
                                            0.50f to Color.Black,
                                            0.68f to Color.Black.copy(alpha = 0.55f),
                                            0.82f to Color.Black.copy(alpha = 0.16f),
                                            0.93f to Color.Transparent,
                                            1.00f to Color.Transparent,
                                        ),
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                                .clipToBounds(),
                        ) {
                            panel(false, Modifier.fillMaxSize())
                        }
                    }

                    // Bottom-anchored track metadata (+ controls hidden when Queue / About overlay is active, matching Spotify TV!).
                    val chromeAlpha by animateFloatAsState(
                        if (chromeVisible) 1f else 0f,
                        tween(220, easing = FastOutSlowInEasing),
                        label = "tvChrome",
                    )
                    Column(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(if (overlayMode) 0.56f else 1f)
                            .padding(start = TvSpace.start, end = if (overlayMode) 16.dp else TvSpace.start, bottom = 28.dp),
                    ) {
                        if (!overlayMode && noAudioExtension) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .padding(bottom = 12.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xE6242424))
                                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    stringResource(R.string.tv_no_audio_ext_summary),
                                    style = TvType.bodySmall,
                                    color = Color.White,
                                    modifier = Modifier.weight(1f, fill = false).padding(end = 12.dp),
                                )
                                TvActionPill(null, stringResource(R.string.tv_open_extensions), filledAccent = true, onClick = onOpenExtensions)
                            }
                        }

                        // Track info row (`cover + title + artist` left, `Saved` pill right).
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            TvAnimatedCover(
                                coverUrl = state.coverUrl,
                                title = state.title,
                                artist = state.artist,
                                album = state.album,
                                playing = state.playing,
                                modifier = Modifier.size(120.dp).clip(RoundedCornerShape(4.dp)),
                                shape = RoundedCornerShape(4.dp),
                            )
                            Column(
                                Modifier
                                    .weight(1f)
                                    .padding(start = 18.dp, bottom = 6.dp),
                            ) {
                                TvMarquee(state.title, 30.sp, FontWeight.Bold, Color.White)
                                Spacer(Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (com.music.spotui.radio.RadioPlayer.isActive()) {
                                        Box(
                                            Modifier
                                                .padding(end = 8.dp)
                                                .clip(RoundedCornerShape(50))
                                                .background(TvAccent)
                                                .padding(horizontal = 8.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                stringResource(R.string.tv_live_badge),
                                                color = Color.Black,
                                                fontFamily = AppSans,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                    if (state.isSmartPick) {
                                        Icon(
                                            Icons.Outlined.AutoAwesome,
                                            contentDescription = stringResource(R.string.smart_shuffle_recommended),
                                            tint = TvAccent,
                                            modifier = Modifier.padding(end = 5.dp).size(15.dp),
                                        )
                                    }
                                    Text(
                                        state.artist,
                                        color = TvSubtle,
                                        fontFamily = AppSans,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .tvPill(RoundedCornerShape(6.dp), focusedFill = Color(0x22FFFFFF), focusedScale = 1f, onClick = onArtist)
                                            .padding(horizontal = 2.dp, vertical = 1.dp),
                                    )
                                }
                            }
                            if (!state.isEpisode && !overlayMode) {
                                if (radioActive) {
                                    TvActionPill(
                                        icon = if (state.liked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                        label = stringResource(if (state.liked) R.string.tv_favourited else R.string.tv_favourite),
                                        selected = state.liked,
                                        modifier = Modifier.padding(bottom = 14.dp).graphicsLayer { alpha = chromeAlpha },
                                        onClick = actions.toggleLike,
                                    )
                                } else {
                                    val addedIds by com.music.spotui.data.api.PlaylistMembership.addedIds.collectAsState()
                                    val npId = SongPlayer.currentTrackId
                                    val inOtherPl = npId.isNotBlank() && npId in addedIds
                                    TvActionPill(
                                        painter = when {
                                            state.liked -> painterResource(R.drawable.ic_radio_heart_filled)
                                            inOtherPl -> rememberVectorPainter(Icons.Rounded.CheckCircle)
                                            else -> painterResource(R.drawable.ic_radio_heart)
                                        },
                                        label = stringResource(if (state.liked || inOtherPl) R.string.tv_saved else R.string.tv_save),
                                        selected = state.liked || inOtherPl,
                                        modifier = Modifier.padding(bottom = 14.dp).graphicsLayer { alpha = chromeAlpha },
                                        onClick = actions.toggleLike,
                                    )
                                }
                            }
                        }

                        if (!overlayMode) {
                            Spacer(Modifier.height(18.dp))

                            // Play/Pause + full-width seekbar (or live elapsed + LIVE button for radio).
                            val playFocus = remember { FocusRequester() }
                            LaunchedEffect(Unit) { runCatching { delay(80); playFocus.requestFocus() } }
                            var liveResetKey by remember(state.title) { mutableStateOf(0) }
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
                                if (radioActive) {
                                    TvRadioLiveBar(
                                        playing = state.playing,
                                        initialElapsedMs = state.positionMs(),
                                        resetKey = liveResetKey,
                                        modifier = Modifier.weight(1f),
                                        onJumpToLive = {
                                            liveResetKey++
                                            onJumpToLive()
                                        },
                                    )
                                } else {
                                    TvSeekBar(state, actions, Modifier.weight(1f))
                                }
                            }

                            Spacer(Modifier.height(14.dp))

                            // Bottom action row: unified canonical transport left, quality/source text center, labeled pills right.
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = chromeAlpha },
                            ) {
                                val dim = Color.White.copy(alpha = 0.88f)
                                TvIconButton(
                                    painter = painterResource(R.drawable.ic_player_back),
                                    label = stringResource(R.string.immersive_player_previous),
                                    size = 40.dp,
                                    tint = dim,
                                    iconFraction = 0.46f,
                                    onClick = actions.previous,
                                )
                                Spacer(Modifier.width(10.dp))
                                TvIconButton(
                                    painter = painterResource(R.drawable.ic_player_skip),
                                    label = stringResource(R.string.immersive_player_next),
                                    size = 40.dp,
                                    tint = dim,
                                    iconFraction = 0.46f,
                                    onClick = actions.next,
                                )
                                if (!radioActive) {
                                    Spacer(Modifier.width(10.dp))
                                    TvShuffleButton(
                                        shuffle = state.shuffle,
                                        smart = state.smart,
                                        onClick = actions.toggleShuffle,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    val repeatOn = state.repeatMode != TvRepeat.OFF
                                    TvIconButton(
                                        painter = when (state.repeatMode) {
                                            TvRepeat.ONE -> rememberVectorPainter(RepeatIcons.repeatOne)
                                            TvRepeat.ONCE -> rememberVectorPainter(RepeatIcons.once)
                                            else -> painterResource(R.drawable.ic_repeat)
                                        },
                                        label = stringResource(
                                            when (state.repeatMode) {
                                                TvRepeat.ALL -> R.string.immersive_player_repeat_all
                                                TvRepeat.ONE -> R.string.immersive_player_repeat_one
                                                TvRepeat.ONCE -> R.string.immersive_player_repeat_once
                                                else -> R.string.immersive_player_repeat_off
                                            },
                                        ),
                                        size = 40.dp,
                                        tint = if (repeatOn) TvAccent else dim,
                                        iconFraction = 0.50f,
                                        onClick = actions.cycleRepeat,
                                    )
                                }
                                if (state.deviceName != null) {
                                    Spacer(Modifier.width(10.dp))
                                    TvIconButton(
                                        painter = painterResource(R.drawable.ic_devices),
                                        label = stringResource(R.string.listen_on),
                                        size = 40.dp,
                                        tint = TvAccent,
                                        iconFraction = 0.50f,
                                        onClick = onDevices,
                                    )
                                }

                                if (radioActive) {
                                    val station = remember(state.title) { com.music.spotui.radio.RadioPlayer.current() }
                                    val measuredKbps = com.music.spotui.radio.RadioStreamInfo.measured()
                                        ?: station?.bitrateKbps?.takeIf { it > 0 }
                                    val qualityText = radioQualityLabel?.takeIf { it.isNotBlank() } ?: listOfNotNull(
                                        station?.codec?.uppercase()?.takeIf { it.isNotBlank() },
                                        measuredKbps?.let { "$it kbps" },
                                        station?.country?.takeIf { it.isNotBlank() },
                                    ).joinToString(" · ")
                                    if (qualityText.isNotBlank()) {
                                        Text(
                                            text = qualityText,
                                            color = TvSubtle,
                                            fontFamily = AppSans,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(start = 16.dp, end = 12.dp),
                                        )
                                    }
                                }

                                Spacer(Modifier.weight(1f))

                                if (TvMediaPrefs.showVideo && !state.isEpisode && !radioActive) {
                                    TvActionPill(
                                        icon = Icons.Outlined.OndemandVideo,
                                        label = stringResource(R.string.tv_player_video_label),
                                        selected = videoActive,
                                        onClick = { videoActive = !videoActive },
                                    )
                                    Spacer(Modifier.width(10.dp))
                                }

                                if (!radioActive) {
                                    if (state.isEpisode) {
                                        TvActionPill(
                                            icon = Icons.Outlined.ClosedCaption,
                                            label = stringResource(R.string.tv_captions),
                                            selected = mode == TvPlayerMode.LYRICS,
                                            onClick = { mode = if (mode == TvPlayerMode.LYRICS) TvPlayerMode.NONE else TvPlayerMode.LYRICS },
                                        )
                                    } else {
                                        TvActionPill(
                                            painter = painterResource(R.drawable.ic_lyrics),
                                            label = stringResource(R.string.immersive_player_lyrics),
                                            selected = mode == TvPlayerMode.LYRICS,
                                            onClick = { mode = if (mode == TvPlayerMode.LYRICS) TvPlayerMode.NONE else TvPlayerMode.LYRICS },
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    TvActionPill(
                                        painter = painterResource(R.drawable.ic_queue),
                                        label = stringResource(R.string.immersive_player_queue),
                                        selected = mode == TvPlayerMode.QUEUE,
                                        onClick = { mode = if (mode == TvPlayerMode.QUEUE) TvPlayerMode.NONE else TvPlayerMode.QUEUE },
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    TvActionPill(
                                        icon = Icons.Outlined.Person,
                                        label = stringResource(R.string.tv_about_artist),
                                        selected = mode == TvPlayerMode.ABOUT,
                                        onClick = { mode = if (mode == TvPlayerMode.ABOUT) TvPlayerMode.NONE else TvPlayerMode.ABOUT },
                                    )
                                    Spacer(Modifier.width(10.dp))
                                }
                                TvActionPill(
                                    painter = painterResource(R.drawable.ic_sleep_timer),
                                    label = stringResource(R.string.tv_dark_mode),
                                    onClick = onDarkMode,
                                )
                            }
                        }
                    }

                    // Full-height right-side Queue overlay matching `player_queue.png`.
                    AnimatedVisibility(
                        visible = !radioActive && mode == TvPlayerMode.QUEUE,
                        enter = slideInHorizontally(tween(220)) { it / 2 } + fadeIn(tween(180)),
                        exit = slideOutHorizontally(tween(180)) { it / 2 } + fadeOut(tween(140)),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(top = 24.dp, end = TvSpace.start, bottom = 24.dp),
                    ) {
                        Column(
                            Modifier
                                .width(360.dp)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xE0141414))
                                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 18.dp, vertical = 18.dp),
                        ) {
                            Text(
                                text = if (state.contextName.isNotBlank()) stringResource(R.string.tv_next_from, state.contextName)
                                else stringResource(R.string.immersive_player_queue),
                                style = TvType.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(bottom = 10.dp),
                            )
                            panel(true, Modifier.weight(1f).fillMaxWidth())
                        }
                    }

                    // Full-height right-side About the Artist overlay matching `player_about_the_artist.png`.
                    AnimatedVisibility(
                        visible = !radioActive && mode == TvPlayerMode.ABOUT,
                        enter = slideInHorizontally(tween(220)) { it / 2 } + fadeIn(tween(180)),
                        exit = slideOutHorizontally(tween(180)) { it / 2 } + fadeOut(tween(140)),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(top = 24.dp, end = TvSpace.start, bottom = 24.dp),
                    ) {
                        TvAboutArtistCard(
                            artistId = artistOverview?.id.orEmpty(),
                            artistName = artistOverview?.name?.ifBlank { state.artist } ?: state.artist,
                            imageUrl = artistOverview?.headerImage?.ifBlank { artistOverview.avatarImage }.orEmpty(),
                            verified = artistOverview?.verified == true,
                            monthlyListeners = artistOverview?.monthlyListeners,
                            biography = artistOverview?.biography.orEmpty(),
                            onGoToArtist = onArtist,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvShuffleButton(shuffle: Boolean, smart: Boolean, onClick: () -> Unit) {
    TvIconButton(
        painter = painterResource(if (smart) R.drawable.ic_shuffle_smart_active else R.drawable.ic_player_shuffle),
        label = stringResource(if (shuffle || smart) R.string.immersive_player_shuffle_on else R.string.immersive_player_shuffle_off),
        size = 40.dp,
        tint = if (shuffle || smart) TvAccent else Color.White.copy(alpha = 0.88f),
        iconFraction = 0.48f,
        onClick = onClick,
    )
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun TvAboutArtistCard(
    artistId: String,
    artistName: String,
    imageUrl: String,
    verified: Boolean,
    monthlyListeners: Long?,
    biography: String,
    onGoToArtist: () -> Unit,
) {
    Column(
        Modifier
            .width(360.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xE6141414))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .padding(18.dp),
    ) {
        Text(stringResource(R.string.tv_about_artist), style = TvType.titleMedium, color = Color.White)
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(152.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(TvCard),
        ) {
            if (imageUrl.isNotBlank()) {
                GlideImage(model = imageUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(artistName, style = TvType.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (verified) {
            Spacer(Modifier.height(6.dp))
            TvVerifiedRow()
        }
        monthlyListeners?.let {
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.monthly_listeners_text, NumberFormat.getIntegerInstance().format(it)),
                style = TvType.bodySmall,
                color = Color.White,
            )
        }
        if (biography.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(biography, style = TvType.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (artistId.isNotBlank() && !artistId.contains(':')) {
                val uri = "spotify:artist:$artistId"
                val following = SongPlayer.library[uri] == true
                TvActionPill(
                    icon = null,
                    label = stringResource(if (following) R.string.curation_button_following_state_text else R.string.curation_button_follow_state_text),
                    selected = following,
                    onClick = { SongPlayer.setSaved(uri, !following) },
                )
            }
            TvActionPill(null, stringResource(R.string.tv_go_to_artist), onClick = onGoToArtist)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TvMarquee(text: String, size: androidx.compose.ui.unit.TextUnit, weight: FontWeight, color: Color) {
    Text(
        text = text,
        color = color,
        fontFamily = AppSans,
        fontSize = size,
        fontWeight = weight,
        maxLines = 1,
        modifier = Modifier.fillMaxWidth().basicMarquee(),
    )
}

/** Crisp Spotify-TV seekbar showing elapsed (`00:12`) and remaining (`-03:57`) without clipping. */
@Composable
internal fun TvSeekBar(
    state: TvPlayerState,
    actions: TvPlayerActions,
    modifier: Modifier,
    scrubStepMs: Long = 10_000L,
) {
    var positionMs by remember { mutableLongStateOf(state.positionMs()) }
    LaunchedEffect(state.positionMs) { while (isActive) withFrameMillis { positionMs = state.positionMs() } }
    val duration = state.durationMs.coerceAtLeast(1L)
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, tween(130), label = "seekFocus")
    var scrubMs by remember(state.title) { mutableLongStateOf(positionMs) }
    val activeMs = if (focused) scrubMs else positionMs
    val progress = (positionMs.toFloat() / duration).coerceIn(0f, 1f)
    val scrub = (scrubMs.toFloat() / duration).coerceIn(0f, 1f)
    val remainingMs = (state.durationMs - activeMs).coerceAtLeast(0L)

    Column(modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(18.dp)
                .onFocusChanged { if (it.isFocused && !focused) scrubMs = positionMs; focused = it.isFocused }
                .onKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (e.key) {
                        Key.DirectionLeft -> { scrubMs = (scrubMs - scrubStepMs).coerceAtLeast(0); true }
                        Key.DirectionRight -> { scrubMs = (scrubMs + scrubStepMs).coerceAtMost(duration); true }
                        else -> false
                    }
                }
                .focusable()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    actions.seekTo(scrubMs)
                    positionMs = scrubMs
                }
                .drawBehind {
                    val y = size.height / 2
                    val stroke = (3f + 2f * f).dp.toPx()
                    val knob = (5f + 2f * f).dp.toPx()
                    drawLine(Color(0x4DFFFFFF), Offset(0f, y), Offset(size.width, y), stroke, StrokeCap.Round)
                    drawLine(Color.White, Offset(0f, y), Offset(size.width * progress, y), stroke, StrokeCap.Round)
                    if (f > 0f) {
                        drawLine(TvAccent, Offset(0f, y), Offset(size.width * scrub, y), stroke, StrokeCap.Round)
                        drawCircle(Color.White, knob, Offset(size.width * scrub, y))
                    }
                },
        )
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(
                formatMs(activeMs),
                style = TvType.bodySmall.copy(fontFeatureSettings = "tnum", color = if (focused) Color.White else TvSubtle),
                maxLines = 1,
            )
            Text(
                "-${formatMs(remainingMs)}",
                style = TvType.bodySmall.copy(fontFeatureSettings = "tnum", color = TvSubtle),
                maxLines = 1,
            )
        }
    }
}

/** Live radio progress bar: elapsed listening time counting live on left, clickable LIVE button on right. */
@Composable
private fun TvRadioLiveBar(
    playing: Boolean,
    initialElapsedMs: Long,
    resetKey: Int,
    modifier: Modifier = Modifier,
    onJumpToLive: () -> Unit,
) {
    var elapsedMs by remember(resetKey) { mutableLongStateOf(initialElapsedMs.coerceAtLeast(0L)) }
    LaunchedEffect(playing, resetKey) {
        if (!playing) return@LaunchedEffect
        var lastTick = System.currentTimeMillis()
        while (isActive) {
            delay(1_000L)
            val now = System.currentTimeMillis()
            elapsedMs += (now - lastTick).coerceAtLeast(0L)
            lastTick = now
        }
    }
    Column(modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(18.dp)
                .drawBehind {
                    val y = size.height / 2
                    val stroke = 3.dp.toPx()
                    drawLine(Color(0x4DFFFFFF), Offset(0f, y), Offset(size.width, y), stroke, StrokeCap.Round)
                    drawLine(Color(0xFFFF453A), Offset(0f, y), Offset(size.width, y), stroke, StrokeCap.Round)
                    drawCircle(Color(0xFFFF453A), 5.dp.toPx(), Offset(size.width - 5.dp.toPx(), y))
                },
        )
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                formatMs(elapsedMs),
                style = TvType.bodySmall.copy(fontFeatureSettings = "tnum", color = TvSubtle),
                maxLines = 1,
            )
            var liveFocused by remember { mutableStateOf(false) }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (liveFocused) Color.White else Color.White.copy(alpha = 0.14f))
                    .onFocusChanged { liveFocused = it.isFocused }
                    .focusable()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onJumpToLive)
                    .padding(horizontal = 9.dp, vertical = 2.dp),
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFFF453A)))
                Text(
                    stringResource(R.string.tv_live_badge),
                    color = if (liveFocused) Color.Black else Color.White,
                    fontFamily = AppSans,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                )
            }
        }
    }
}

/** Dark Mode confirmation toast matching `player_nightmode_onoff_notific.png`. */
@Composable
internal fun TvDarkModeToast(modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xF01C1C1C))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Icon(painterResource(R.drawable.ic_sleep_timer), null, tint = TvAccent, modifier = Modifier.size(20.dp))
        Column(Modifier.padding(start = 12.dp)) {
            Text(stringResource(R.string.tv_dark_mode_active), style = TvType.titleSmall, color = Color.White)
            Text(stringResource(R.string.tv_dark_mode_wake_hint), style = TvType.bodySmall)
        }
    }
}
