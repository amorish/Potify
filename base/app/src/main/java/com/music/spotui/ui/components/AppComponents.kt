package com.music.spotui.ui.components

import com.music.spotui.ui.theme.tone
import com.music.spotui.ui.theme.AppText

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.integration.compose.placeholder
import app.myspoti.engine.R
import com.music.spotui.di.Palette
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.theme.AppBackground
import com.music.spotui.ui.viewmodel.PlayerViewModel
import kotlinx.coroutines.delay

/**
 * Loading placeholder, as in the official app: static grey shapes of the page to
 * come, no spinner. Shown only if loading lasts (cached pages appear without it),
 * with a short fade in, then still (no frames spent while waiting).
 */
@Composable
fun Loader(kind: SkeletonKind = SkeletonKind.List) {
    val shown = placeholderAlpha()
    Column(
        Modifier
            .fillMaxSize()
            .background(com.music.spotui.ui.theme.PageFill)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        val tile = tone(0xFF242424)
        val line = tone(0xFF2A2A2A)
        // The shapes fade in smoothly and gently pulse, while the page background stays opaque.
        Column(Modifier.fillMaxWidth().graphicsLayer { alpha = shown.value }) {
            when (kind) {
                SkeletonKind.Home -> {
                    repeat(4) {
                        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            repeat(2) { Box(Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(4.dp)).background(tile)) }
                        }
                    }
                    repeat(2) {
                        Box(Modifier.padding(top = 24.dp, bottom = 12.dp).width(180.dp).height(18.dp).clip(RoundedCornerShape(4.dp)).background(line))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            repeat(3) { Box(Modifier.size(140.dp).clip(RoundedCornerShape(4.dp)).background(tile)) }
                        }
                    }
                }
                SkeletonKind.Header -> {
                    Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 24.dp, bottom = 20.dp).size(220.dp).clip(RoundedCornerShape(4.dp)).background(tile))
                    Box(Modifier.width(200.dp).height(22.dp).clip(RoundedCornerShape(4.dp)).background(line))
                    Box(Modifier.padding(top = 10.dp, bottom = 20.dp).width(120.dp).height(14.dp).clip(RoundedCornerShape(4.dp)).background(line))
                    SkeletonRows(tile, line, 6)
                }
                SkeletonKind.List -> SkeletonRows(tile, line, 9)
            }
        }
    }
}

/**
 * The opacity of a loading placeholder: ramps cleanly in from 0 without layout pop,
 * then pulses gently while waiting. Flat under "Remove animations".
 */
@Composable
private fun placeholderAlpha(): androidx.compose.runtime.State<Float> {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(50); visible = true }
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    val fadeIn by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (reduce) snap() else tween(220),
        label = "placeholder_fade",
    )
    val pulse = if (reduce) {
        1f
    } else {
        val transition = rememberInfiniteTransition(label = "placeholder_pulse")
        transition.animateFloat(
            initialValue = 0.55f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "placeholder_wave",
        ).value
    }
    return remember { androidx.compose.runtime.derivedStateOf { fadeIn * pulse } }
}

enum class SkeletonKind { List, Home, Header }

/**
 * Rows of grey shapes for a list that is loading, inside a page already drawn (a search, a
 * profile's lists): gently pulsing placeholders without sudden layout jumps.
 * [round] draws circles (people) instead of covers.
 */
@Composable
fun SkeletonList(count: Int = 6, round: Boolean = false, modifier: Modifier = Modifier) {
    val shown = placeholderAlpha()
    Column(modifier.fillMaxWidth().graphicsLayer { alpha = shown.value }.padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (round) repeat(count) {
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(androidx.compose.foundation.shape.CircleShape).background(tone(0xFF242424)))
                Box(Modifier.padding(start = 12.dp).width(150.dp).height(14.dp).clip(RoundedCornerShape(4.dp)).background(tone(0xFF2A2A2A)))
            }
        } else SkeletonRows(tone(0xFF242424), tone(0xFF2A2A2A), count)
    }
}

/** Pulsing category-tile skeleton grid used while Browse categories load. */
@Composable
fun SkeletonBrowseGrid(cols: Int = 2, rows: Int = 5, modifier: Modifier = Modifier) {
    val shown = placeholderAlpha()
    val tile = tone(0xFF242424)
    Column(modifier.fillMaxWidth().graphicsLayer { alpha = shown.value }) {
        repeat(rows) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(8.dp, 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                repeat(cols) {
                    Box(Modifier.weight(1f).height(96.dp).clip(RoundedCornerShape(8.dp)).background(tile))
                }
            }
        }
    }
}

/** Lyrics loading: lines of grey bars of varied widths, in the lyrics' own colour. */
@Composable
fun SkeletonLyrics(color: Color, modifier: Modifier = Modifier) {
    val shown = placeholderAlpha()
    Column(modifier.fillMaxWidth().graphicsLayer { alpha = shown.value }.padding(horizontal = 24.dp, vertical = 16.dp)) {
        for (w in floatArrayOf(0.85f, 0.6f, 0.75f, 0.5f, 0.9f, 0.65f, 0.7f, 0.45f)) {
            Box(Modifier.padding(vertical = 9.dp).fillMaxWidth(w).height(22.dp).clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.18f)))
        }
    }
}

@Composable
private fun SkeletonRows(tile: Color, line: Color, count: Int) {
    repeat(count) {
        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)).background(tile))
            Column(Modifier.padding(start = 12.dp)) {
                Box(Modifier.width(170.dp).height(14.dp).clip(RoundedCornerShape(4.dp)).background(line))
                Box(Modifier.padding(top = 8.dp).width(110.dp).height(12.dp).clip(RoundedCornerShape(4.dp)).background(line))
            }
        }
    }
}

/** The mini player's buttons' touch squares: Material allows 44 dp where 48 does not fit. */
private val MINI_TOUCH = 44.dp

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun MiniPlayer() {
    val vm : PlayerViewModel = viewModel()
    val songTitle = vm.currentSongTitle.value
    val songSinger = vm.currentSongSinger.value
    val songCoverUri = vm.currentSongCoverUri.value
    val songPlayingState = vm.currentSongPlayingState.value
    val songId = vm.currentSongId.value
    val liked = com.music.spotui.radio.RadioPlayer.likedOr(vm.likeState.value)
    val np by SongPlayer.nowPlaying
    val context = LocalContext.current

    // Card tint from the cover — extracted once per cover, cancelable on rapid skips.
    var tint by remember { mutableStateOf(Palette.cachedFirst(songCoverUri) ?: Color(0xFF2A2A2A)) }
    LaunchedEffect(songCoverUri) {
        if (songCoverUri.isBlank()) {
            tint = Color(0xFF2A2A2A)
            return@LaunchedEffect
        }
        val (first, _) = Palette.warm(context, songCoverUri)
        tint = first
    }

    // The big cover the player will open on, loaded now: it is then read from Glide's caches.
    LaunchedEffect(songCoverUri) {
        if (songCoverUri.isBlank()) return@LaunchedEffect
        com.bumptech.glide.Glide.with(context).load(songCoverUri).preload()
    }

    // A new song cross-fades the card's colour instead of snapping to it.
    val animatedTint by androidx.compose.animation.animateColorAsState(tint, androidx.compose.animation.core.tween(400), label = "miniTint")
    // A real crossfade (see SongBlend): cover and colour go from the outgoing song to this one with
    // the fade's progress; the words and the progress line switch once, half way.
    val blend = rememberSongBlend()
    val outgoing = blend?.takeIf { it.outgoingWords }?.song
    val outgoingTint = remember(blend) { animatedTint }

    // The Canvas of the song playing is looked up and loaded now, so the full player
    // opens on it directly instead of showing the cover first.
    val energy by app.myspoti.power.EnergySettings.state.collectAsStateWithLifecycle()
    val canvasWifiBlocked = com.music.spotui.data.DataSaver.metered && com.music.spotui.data.preferences.isCanvasWifiOnly(context)
    val canvasAllowed = energy.policy.allowCanvas && !com.music.spotui.data.DataSaver.active && !canvasWifiBlocked
    var miniCanvasSettled by remember { mutableStateOf(false) }
    LaunchedEffect(np.uri, canvasAllowed) {
        val id = np.uri.removePrefix("spotify:track:").takeIf { np.uri.startsWith("spotify:track:") } ?: return@LaunchedEffect
        if (!canvasAllowed) return@LaunchedEffect
        val known = com.music.spotui.di.Graph.api.knownCanvas(id)?.getOrNull()
        val url = if (known != null) {
            miniCanvasSettled = true
            known
        } else {
            if (miniCanvasSettled) kotlinx.coroutines.delay(280L)
            miniCanvasSettled = true
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    com.music.spotui.di.Graph.api.getCanvasUrl(id)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            } ?: return@LaunchedEffect
        }
        CanvasPlayer.preload(context, url)
    }

    // The next song, made ready while this one plays, so a skip shows it whole at once: its big
    // cover (on storage, not in memory), its colour, and its Canvas (the address always, the clip
    // itself on storage over Wi-Fi only). After the current song's own loads.
    LaunchedEffect(np.next?.spotifyTrackId, energy.policy.allowCanvas, com.music.spotui.data.DataSaver.active) {
        val next = np.next ?: return@LaunchedEffect
        kotlinx.coroutines.delay(2_500)
        if (next.coverUri.isNotBlank()) {
            com.bumptech.glide.Glide.with(context).downloadOnly().load(next.coverUri).submit()
            Palette.warm(context, next.coverUri)
        }
        if (next.spotifyTrackId.isBlank() || !energy.policy.allowCanvas || com.music.spotui.data.DataSaver.active) return@LaunchedEffect
        val url = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                com.music.spotui.di.Graph.api.getCanvasUrl(next.spotifyTrackId)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        } ?: return@LaunchedEffect
        if (!com.music.spotui.data.DataSaver.metered && !com.music.spotui.data.api.AppHttp.isPowerSave(context)) CanvasPlayer.warm(context, url)
    }

    // The thin bar moves ~2 px/s: 4 ticks a second look identical to 20.
    // Covered by the full player: no ticks (they redrew the whole window under it).
    val frame = rememberFrameClock(songPlayingState && !com.music.spotui.ui.navigation.PlayerSheet.open.value, fps = 4)

    var showDevices by remember { mutableStateOf(false) }
    if (showDevices) DevicesSheet { showDevices = false }

    // Swipe the track info left/right to change track: [previous, current, next].
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = 1, pageCount = { 3 })
    LaunchedEffect(songId) { if (pager.currentPage != 1) pager.scrollToPage(1) }
    LaunchedEffect(pager) {
        androidx.compose.runtime.snapshotFlow { pager.settledPage }.collect { page ->
            when (page) {
                2 -> SongPlayer.swipeNext()
                0 -> SongPlayer.swipePrevious()
            }
        }
    }

    val glass = com.music.spotui.data.preferences.AudioauraThemePref.isLiquidGlassActive
    val navController = LocalMiniNavController.current
    val queueDragThresholdPx = with(androidx.compose.ui.platform.LocalDensity.current) { 52.dp.toPx() }
    var miniDragY by remember { mutableStateOf(0f) }

    Column(
        modifier = Modifier
            .pressable(0.96f) { com.music.spotui.ui.navigation.PlayerSheet.show() }
            // Drag / swipe up on the mini-player handle to open the Queue directly in one motion.
            .pointerInput(navController) {
                detectVerticalDragGestures(
                    onDragStart = { miniDragY = 0f },
                    onVerticalDrag = { _, dy -> miniDragY += dy },
                    onDragCancel = { miniDragY = 0f },
                    onDragEnd = {
                        if (miniDragY <= -queueDragThresholdPx && !com.music.spotui.radio.RadioPlayer.isActive()) {
                            navController?.navigate(com.music.spotui.ui.navigation.Routes.Queue.route) {
                                launchSingleTop = true
                            }
                        }
                        miniDragY = 0f
                    },
                )
            }
            // Where the full player rises from and sinks back to.
            .onGloballyPositioned { com.music.spotui.ui.navigation.PlayerSheet.miniTop = it.boundsInWindow().top }
            .padding(horizontal = if (glass) 12.dp else 8.dp)
            .clip(RoundedCornerShape(if (glass) 26.dp else 8.dp))
            .then(
                if (glass) Modifier.liquidGlassChrome(
                    shape = RoundedCornerShape(26.dp),
                    baseTint = blend?.let { androidx.compose.ui.graphics.lerp(outgoingTint, animatedTint, it.progress()) } ?: animatedTint,
                    enabled = true,
                )
                else Modifier.drawBehind {
                    drawRect(blend?.let { androidx.compose.ui.graphics.lerp(outgoingTint, animatedTint, it.progress()) } ?: animatedTint)
                },
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(start = 8.dp, end = 3.dp)
        ) {
            androidx.compose.foundation.pager.HorizontalPager(
                state = pager,
                modifier = Modifier.weight(1f),
            ) { page ->
                val s = when (page) { 0 -> np.prev; 2 -> np.next; else -> null }
                // T4: during an ad break the page publishes no track, so the song before it
                // would sit in the mini player; an explicit ad state is shown instead.
                val adPlaying = com.music.spotui.di.SongPlayer.adPlaying
                // A song change that is no swipe (the end of a song, a skip from the player or
                // the notification) crossfades instead of swapping in one frame. After a swipe the
                // new song is already on screen (the page swiped to): no fade then, or the page
                // jumped back to would show the old song fading out.
                // Through a crossfade the blend below is the transition: no fade of its own.
                val shown = MiniSong(s?.title ?: outgoing?.title ?: songTitle, s?.singer ?: outgoing?.artist ?: songSinger, s?.coverUri ?: songCoverUri)
                androidx.compose.animation.Crossfade(
                    targetState = shown,
                    animationSpec = androidx.compose.animation.core.tween(if (page == 1 && pager.currentPage == 1 && blend == null) 220 else 0),
                    label = "miniSong",
                ) { m ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(if (glass) 8.dp else 4.dp))) {
                        GlideImage(
                            modifier = Modifier.size(40.dp),
                            model = m.cover,
                            contentScale = ContentScale.Crop,
                            failure = placeholder(R.drawable.placeholder),
                            loading = placeholder(R.drawable.placeholder),
                            contentDescription = ""
                        )
                        // The outgoing cover dissolving into this one, laid over it.
                        if (page == 1) SongBlendCover(blend, Modifier.size(40.dp))
                    }
                    val remote = SongPlayer.activeDevice.value
                    Column(modifier = Modifier.padding(start = 12.dp, end = 8.dp)
                        .graphicsLayer { alpha = if (page == 1) blend?.wordsAlpha() ?: 1f else 1f }) {
                        if (adPlaying) {
                            Text(
                                text = stringResource(R.string.ad_playing), color = Color.White, fontSize = 13.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.titleMarquee(iterations = 1),
                            )
                        } else if (remote == null) {
                            Text(
                                text = m.title, color = Color.White, fontSize = 13.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                // Once per song then rests: the mini player is always on screen.
                                modifier = Modifier.titleMarquee(iterations = 1),
                            )
                            Text(
                                text = m.singer,
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                lineHeight = 15.sp,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.titleMarquee(iterations = 1),
                            )
                        } else {
                            // Playing on another device: "Title • Artist", then the device in green.
                            Text(
                                text = androidx.compose.ui.text.buildAnnotatedString {
                                    pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = Color.White))
                                    append(m.title)
                                    pop()
                                    pushStyle(androidx.compose.ui.text.SpanStyle(color = Color.White.copy(alpha = 0.7f)))
                                    append(" • " + (m.singer))
                                    pop()
                                },
                                fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, softWrap = false,
                                // Scrolls once per track then rests: an endless marquee in the always-visible
                                // mini player made the whole app redraw at 120 Hz without pause.
                                modifier = Modifier.titleMarquee(iterations = 1),
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(androidx.compose.ui.res.painterResource(id = R.drawable.ic_volume), contentDescription = null, tint = com.music.spotui.ui.theme.AppAccent, modifier = Modifier.size(14.dp))
                                Text(remote.name, color = com.music.spotui.ui.theme.AppAccent, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(start = 4.dp))
                            }
                        }
                    }
                }
                }
            }
            val miniRemoteConnected = SongPlayer.activeDevice.value != null || com.music.spotui.cast.CastPlayback.device.value != null
            Icon(
                imageVector = com.music.spotui.ui.components.activeDeviceIcon(),
                tint = if (miniRemoteConnected) com.music.spotui.ui.theme.AppAccent else Color.White,
                // Devices, the + and play / pause answer in 44 dp squares around their glyphs (22, 24
                // and 26 dp were the whole target); 48 dp does not fit between their centres, 43-45 dp
                // apart. The gaps and the end padding give back the difference: the glyphs stay put.
                modifier = Modifier.size(MINI_TOUCH).pressable(0.96f) { showDevices = true }
                    .wrapContentSize()
                    .size(22.dp)
                    ,
                contentDescription = stringResource(R.string.mr_user_route_category_name),
            )
            if (SongPlayer.canLike) com.music.spotui.ui.screens.AddButton(song = { com.music.spotui.ui.screens.nowPlayingSong(vm) }, liked = liked, size = 24.dp, touch = MINI_TOUCH) { vm.updateLikeState(!liked) }
            Spacer(modifier = Modifier.width(1.dp))
            val miniBuffering = SongPlayer.isBuffering && !SongPlayer.adPlaying
            com.music.spotui.ui.components.PlayPauseIcon(
                playing = songPlayingState,
                loading = miniBuffering,
                contentDescription = if (songPlayingState) stringResource(R.string.content_description_pause_button) else stringResource(R.string.content_description_play_button),
                tint = Color.White,
                modifier = Modifier.size(MINI_TOUCH).pressable(0.96f) {
                        if (songPlayingState || miniBuffering) {
                            SongPlayer.pause()
                            vm.updateSongState(songCoverUri, songTitle, songSinger, false, songId, vm.currentSongIndex.value, vm.currentSongAlbum.value)
                        } else {
                            SongPlayer.play()
                            vm.updateSongState(songCoverUri, songTitle, songSinger, true, songId, vm.currentSongIndex.value, vm.currentSongAlbum.value)
                        }
                    }
                    .wrapContentSize()
                    .size(26.dp)
                    
            )
        }
        // Thin progress line at the bottom of the card.
        // Drawn every frame from the engine clock: smooth at the display refresh rate.
        androidx.compose.foundation.Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .height(2.dp)
                .clip(RoundedCornerShape(1.dp))
                // Its own layer: a tick re-records these two rectangles, not the whole card.
                .graphicsLayer()
        ) {
            frame.value
            val isLiveOrAd = SongPlayer.adPlaying || com.music.spotui.radio.RadioPlayer.isActive()
            val o = blend?.takeIf { it.outgoingWords }
            val dur = if (isLiveOrAd) 0f else (o?.song?.durationMs ?: SongPlayer.getDuration()).toFloat()
            val p = if (dur > 0f) ((o?.positionMs() ?: SongPlayer.getCurrentPosition()) / dur).coerceIn(0f, 1f) else 0f
            drawRect(Color.White.copy(alpha = 0.25f))
            if (isLiveOrAd && com.music.spotui.radio.RadioPlayer.isActive() && !SongPlayer.adPlaying) {
                drawRect(Color(0xFFEF4444).copy(alpha = 0.85f), size = size)
            } else {
                drawRect(Color.White, size = size.copy(width = size.width * p))
            }
        }
    }
}


@Composable
fun Snackbar(showMessage : String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(AppText),
        contentAlignment = Alignment.Center
    ){
        Text(
            fontWeight = FontWeight.W500,
            fontSize = 14.sp,
            color = com.music.spotui.ui.theme.AppBackground,
            text = showMessage
        )
    }
}


/** Provides the root NavController so MiniPlayer's drag-up gesture can open the Queue directly. */
val LocalMiniNavController = androidx.compose.runtime.staticCompositionLocalOf<androidx.navigation.NavHostController?> { null }

/** What the mini player shows of a song: the crossfade's key, so the old one fades with its own text. */
private data class MiniSong(val title: String, val singer: String, val cover: String)
