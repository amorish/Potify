/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.ui.tv

import android.os.Build
import android.view.TextureView
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.myspoti.engine.R
import app.myspoti.power.EnergySettings
import com.music.spotui.data.DataSaver
import com.music.spotui.data.preferences.CoverAnimationPref
import com.music.spotui.di.Graph
import com.music.spotui.di.SongPlayer
import com.music.spotui.extensions.Extensions
import com.music.spotui.ui.theme.AppSans
import com.music.spotui.ui.vibes.ClipsWaveCoverFallback
import com.music.spotui.ui.vibes.VibeCategory
import com.music.spotui.ui.vibes.VibeItem
import com.music.spotui.ui.vibes.VibesCanvasController
import com.music.spotui.ui.vibes.VibesFeedLogic
import com.music.spotui.ui.vibes.VibesPreviewPlayer
import com.music.spotui.ui.vibes.VibesRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Low-RAM Clips (BETA) discovery tab for Android TV:
 * - Single `VibesPreviewPlayer` + single `VibesCanvasController` keeps RAM lean on TV hardware.
 * - Immediately stops outgoing audio & canvas before resolving the next clip and guards every
 *   async result against the active trackId so old clips NEVER bleed over new ones.
 * - Visual priority: Spotify Canvas (when Data Saver off) -> Apple animated cover -> mobile's
 *   `ClipsWaveCoverFallback` (dynamic cover tint + sharp-cornered outward flowing contour wires).
 * - D-pad ←/↑ = Previous clip, →/↓ = Next clip.
 */
@Composable
internal fun TvClips(onPlayFull: () -> Unit, onOpenExtensions: () -> Unit = {}) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val energy by EnergySettings.state.collectAsState()
    val items = remember { mutableStateListOf<VibeItem>() }
    var index by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var muted by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var loopUrl by remember { mutableStateOf<String?>(null) }
    var loopIsAnimatedCover by remember { mutableStateOf(false) }
    var loopReady by remember { mutableStateOf(false) }
    var showWaves by remember { mutableStateOf(false) }
    var audioMissingHint by remember { mutableStateOf(false) }

    val previewPlayer = remember(context) { VibesPreviewPlayer(context.applicationContext) }
    val canvasController = remember(context) { VibesCanvasController(context.applicationContext) }
    val currentId = items.getOrNull(index)?.song?.spotifyTrackId

    DisposableEffect(Unit) {
        previewPlayer.onStateChanged = { tid, isPlaying, _ ->
            val active = items.getOrNull(index)?.song?.spotifyTrackId
            if (tid == null || tid == active) {
                playing = isPlaying && tid != null
            }
        }
        canvasController.onFirstFrame = { url ->
            if (url == loopUrl) loopReady = true
        }
        canvasController.onError = { url ->
            if (url == loopUrl) {
                val wasAnim = loopIsAnimatedCover
                val activeSong = items.getOrNull(index)?.song
                loopUrl = null
                loopReady = false
                if (!wasAnim && activeSong != null && CoverAnimationPref.mode == CoverAnimationPref.Mode.APPLE_ANIMATED && !DataSaver.active && !energy.policy.lowPower) {
                    scope.launch {
                        val anim = runCatching { VibesRepository.resolveAnimatedCoverUrl(activeSong) }.getOrNull()
                        if (!anim.isNullOrBlank() && items.getOrNull(index)?.song?.spotifyTrackId == activeSong.spotifyTrackId) {
                            loopIsAnimatedCover = true
                            loopUrl = anim
                        }
                    }
                }
            }
        }
        onDispose {
            previewPlayer.release()
            canvasController.release()
        }
    }

    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                previewPlayer.pause()
                canvasController.pause()
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(Unit) {
        val cached = VibesRepository.cachedSessionFeed(context)
        if (cached.isNotEmpty()) {
            items.addAll(cached)
            loading = false
        }
        val batch = runCatching { VibesRepository.loadBatch(context, items.mapTo(HashSet()) { it.song.spotifyTrackId }) }
            .getOrDefault(emptyList())
        if (batch.isNotEmpty()) {
            val existing = items.mapTo(HashSet()) { it.song.spotifyTrackId }
            items.addAll(batch.filter { it.song.spotifyTrackId !in existing })
            VibesRepository.rememberSessionFeed(items.toList())
        }
        loading = false
    }

    val current = items.getOrNull(index)

    // Pre-fetch next batch when nearing the end.
    LaunchedEffect(index, items.size) {
        if (items.isNotEmpty() && index >= items.lastIndex - 3) {
            val batch = runCatching { VibesRepository.loadBatch(context, items.mapTo(HashSet()) { it.song.spotifyTrackId }) }
                .getOrDefault(emptyList())
            if (batch.isNotEmpty()) {
                val existing = items.mapTo(HashSet()) { it.song.spotifyTrackId }
                items.addAll(batch.filter { it.song.spotifyTrackId !in existing })
                VibesRepository.rememberSessionFeed(items.toList())
            }
        }
    }

    // Stop outgoing clip IMMEDIATELY before resolving next clip audio (prevents old audio bleed).
    LaunchedEffect(current?.song?.spotifyTrackId) {
        previewPlayer.stop()
        canvasController.stop()
        playing = false
        progress = 0f
        loopUrl = null
        loopIsAnimatedCover = false
        loopReady = false
        showWaves = false
        audioMissingHint = false

        val item = current ?: return@LaunchedEffect
        VibesRepository.recordViewed(context, item)
        val reqId = item.song.spotifyTrackId
        val canMedia = !DataSaver.active &&
            !energy.policy.lowPower &&
            !Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        val allowAnimatedCover = canMedia && CoverAnimationPref.mode == CoverAnimationPref.Mode.APPLE_ANIMATED

        // Small grace delay before turning on waves so fast Canvas/animated-cover hits don't flash contour rings.
        val waveJob = launch {
            delay(350L)
            if (isActive && items.getOrNull(index)?.song?.spotifyTrackId == reqId && !loopReady) {
                showWaves = true
            }
        }

        // Visual priority in Clips: Spotify Canvas first -> Apple Music animated album cover -> wave fallback.
        // Respects Show video / Video mode only when enabled by the user.
        val visualJob = launch {
            if (!canMedia) return@launch
            val cUrl = runCatching { VibesRepository.resolveCanvasUrl(reqId) }.getOrNull()
            if (!isActive || items.getOrNull(index)?.song?.spotifyTrackId != reqId) return@launch
            if (!cUrl.isNullOrBlank()) {
                loopIsAnimatedCover = false
                loopUrl = cUrl
                return@launch
            }
            if (allowAnimatedCover) {
                val animUrl = runCatching { VibesRepository.resolveAnimatedCoverUrl(item.song) }.getOrNull()
                if (isActive && items.getOrNull(index)?.song?.spotifyTrackId == reqId && !animUrl.isNullOrBlank()) {
                    loopIsAnimatedCover = true
                    loopUrl = animUrl
                }
            }
        }

        // Resolve audio URL (preview CDN -> YouTube Music fallback).
        val url = runCatching {
            VibesRepository.resolvePreviewUrl(item.song) ?: VibesRepository.resolveAudioFallbackUrl(item.song)
        }.getOrNull()
        if (!isActive || items.getOrNull(index)?.song?.spotifyTrackId != reqId) {
            waveJob.cancel()
            visualJob.cancel()
            return@LaunchedEffect
        }
        if (!url.isNullOrBlank()) {
            previewPlayer.loadAndPlay(
                trackId = reqId,
                url = url,
                isMuted = muted,
                preferredStartMs = VibesRepository.bestStartHintMs(item.song),
                expectedDurationMs = item.song.durationMs.toLong(),
            )
        } else if (Extensions.isReady && !Extensions.audioSourceOn()) {
            audioMissingHint = true
        }
    }

    LaunchedEffect(muted) {
        previewPlayer.setMuted(muted)
    }

    // Drop upcoming TV clip cards immediately when the user likes or adds a song to a playlist.
    LaunchedEffect(Unit) {
        SongPlayer.likedTaps.collect { (tid, liked) ->
            if (liked && tid.isNotBlank()) {
                val match = items.firstOrNull { it.song.spotifyTrackId == tid }?.song
                VibesRepository.recordExcluded(context, tid, match?.title.orEmpty(), match?.singer.orEmpty())
                val keepUpTo = index.coerceAtLeast(0)
                var i = items.lastIndex
                while (i > keepUpTo) {
                    if (VibesRepository.isExcludedSong(items[i].song)) items.removeAt(i)
                    i--
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        com.music.spotui.data.api.PlaylistMembership.addedIds.collect {
            val keepUpTo = index.coerceAtLeast(0)
            var i = items.lastIndex
            while (i > keepUpTo) {
                if (VibesRepository.isExcludedSong(items[i].song)) items.removeAt(i)
                i--
            }
        }
    }

    LaunchedEffect(loopUrl, playing, loopReady) {
        if (!loopUrl.isNullOrBlank()) {
            // Animate once audio is playing (or let frame 0 decode immediately before pausing/running).
            canvasController.setPlaying(playing || !loopReady)
        }
    }

    // Drive snippet progress and smooth fade-in/out envelope.
    LaunchedEffect(currentId) {
        if (currentId == null) return@LaunchedEffect
        while (isActive) {
            if (previewPlayer.activeTrackId == currentId) {
                progress = previewPlayer.tickAndProgress()
            } else {
                progress = 0f
            }
            delay(100L)
        }
    }

    when {
        loading && items.isEmpty() -> Box(Modifier.fillMaxSize().background(TvBg), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = TvAccent)
        }
        current == null -> Box(Modifier.fillMaxSize().background(TvBg), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.vibes_empty), style = TvType.titleMedium, color = TvSubtle)
                Spacer(Modifier.height(16.dp))
                TvActionPill(null, stringResource(R.string.vibes_retry), filledAccent = true) {
                    scope.launch {
                        loading = true
                        val fresh = runCatching { VibesRepository.loadBatch(context, emptySet()) }.getOrDefault(emptyList())
                        items.clear()
                        items.addAll(fresh)
                        index = 0
                        loading = false
                    }
                }
            }
        }
        else -> {
            val song = current.song
            val id = song.spotifyTrackId
            val liked = id.isNotBlank() && SongPlayer.library["spotify:track:$id"] == true
            TvClipsContent(
                item = current,
                liked = liked,
                muted = muted,
                playing = playing,
                progress = progress,
                hasPrev = index > 0,
                hasNext = index < items.lastIndex,
                showWaves = showWaves || (!loopReady && playing),
                canvasUrl = loopUrl,
                canvasReady = loopReady,
                canvasController = canvasController,
                audioMissingHint = audioMissingHint,
                onOpenExtensions = onOpenExtensions,
                onPrev = { if (index > 0) index-- },
                onNext = { if (index < items.lastIndex) index++ },
                onToggleMute = { muted = !muted; previewPlayer.setMuted(muted) },
                onToggleLike = {
                    if (id.isNotBlank()) SongPlayer.setTrackSaved(id, !liked)
                },
                onPlayFull = {
                    previewPlayer.stop()
                    canvasController.stop()
                    SongPlayer.playSong(
                        song.url.ifBlank { "spotify:track:$id" },
                        context,
                        songs = listOf(song),
                        alone = true,
                        singleShot = true,
                    )
                    Graph.currentSongState.updateSongState(song.coverUri, song.title, song.singer, true, song.id, 0, song.album)
                    onPlayFull()
                },
            )
        }
    }
}

@Composable
internal fun TvClipsContent(
    item: VibeItem,
    liked: Boolean,
    muted: Boolean,
    playing: Boolean,
    progress: Float,
    hasPrev: Boolean,
    hasNext: Boolean,
    showWaves: Boolean = true,
    canvasUrl: String? = null,
    canvasReady: Boolean = false,
    canvasController: VibesCanvasController? = null,
    audioMissingHint: Boolean = false,
    onOpenExtensions: () -> Unit = {},
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleLike: () -> Unit,
    onPlayFull: () -> Unit,
) {
    val song = item.song
    val nextFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { delay(80); nextFocus.requestFocus() } }
    val tagRes = when (item.category) {
        VibeCategory.FOR_YOU -> R.string.vibes_for_you
        VibeCategory.YOU_MAY_KNOW -> R.string.vibes_you_may_know
        VibeCategory.TRENDING -> R.string.vibes_trending
        VibeCategory.NICHE -> R.string.vibes_niche
        VibeCategory.EXPLORE -> R.string.vibes_explore
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(TvBg)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionRight, Key.DirectionDown -> { if (hasNext) { onNext(); return@onPreviewKeyEvent true } }
                    Key.DirectionLeft, Key.DirectionUp -> { if (hasPrev) { onPrev(); return@onPreviewKeyEvent true } }
                    else -> Unit
                }
                false
            }
            .focusable(),
    ) {
        // Spotify Canvas or Apple Music animated album cover rendered underneath at FULL alpha = 1f
        // so Android TV's TextureView ALWAYS allocates a SurfaceTexture and emits onRenderedFirstFrame.
        if (!canvasUrl.isNullOrBlank() && canvasController != null) {
            AndroidView(
                factory = { ctx -> TextureView(ctx) },
                update = { view ->
                    canvasController.play(canvasUrl, view, autoPlay = true)
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Fallback / loading cover stage crossfades out cleanly once Canvas or animated art renders frame 0.
        val coverAlpha by animateFloatAsState(
            targetValue = if (!canvasUrl.isNullOrBlank() && canvasReady) 0f else 1f,
            animationSpec = tween(420, easing = FastOutSlowInEasing),
            label = "tvClipCoverFade",
        )
        if (coverAlpha > 0.01f) {
            Crossfade(
                targetState = song,
                animationSpec = tween(260),
                label = "tvClipWave",
                modifier = Modifier.fillMaxSize().alpha(coverAlpha),
            ) { s ->
                ClipsWaveCoverFallback(
                    coverUri = s.coverUri,
                    trackId = s.spotifyTrackId,
                    playing = playing,
                    showWaves = showWaves && !canvasReady,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // Bottom readability scrim over canvas/waves.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(210.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC0A0A0A), Color(0xF00A0A0A)))),
        )

        // Bottom metadata + unified action bar.
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = TvSpace.start, vertical = 22.dp),
        ) {
            if (audioMissingHint) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xE6242424))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        stringResource(R.string.tv_no_audio_ext_title),
                        style = TvType.bodySmall,
                        color = Color.White,
                        modifier = Modifier.padding(end = 12.dp),
                    )
                    TvActionPill(null, stringResource(R.string.tv_open_extensions), filledAccent = true, onClick = onOpenExtensions)
                }
            }
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xCC242424))
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        Text(
                            stringResource(tagRes),
                            color = if (item.isExplore || item.category == VibeCategory.TRENDING) TvAccent else Color.White,
                            fontFamily = AppSans,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(song.title, style = TvType.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.singer, style = TvType.bodyLarge, color = TvSubtle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                Spacer(Modifier.width(20.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TvIconButton(
                        painter = if (muted) rememberVectorPainter(Icons.AutoMirrored.Rounded.VolumeOff) else painterResource(R.drawable.ic_volume),
                        label = stringResource(if (muted) R.string.vibes_muted else R.string.vibes_unmuted),
                        size = 42.dp,
                        onClick = onToggleMute,
                    )
                    TvIconButton(
                        painter = painterResource(if (liked) R.drawable.ic_radio_heart_filled else R.drawable.ic_radio_heart),
                        label = stringResource(if (liked) R.string.immersive_player_unlike else R.string.immersive_player_like),
                        size = 42.dp,
                        tint = if (liked) TvAccent else Color.White,
                        onClick = onToggleLike,
                    )
                    if (hasPrev) {
                        TvIconButton(
                            painter = painterResource(R.drawable.ic_player_back),
                            label = stringResource(R.string.tv_prev_clip),
                            size = 42.dp,
                            iconFraction = 0.44f,
                            onClick = onPrev,
                        )
                    }
                    TvActionPill(
                        painter = painterResource(R.drawable.ic_bc_play),
                        label = stringResource(R.string.vibes_play_full),
                        filledAccent = true,
                        onClick = onPlayFull,
                    )
                    TvIconButton(
                        painter = painterResource(R.drawable.ic_player_skip),
                        label = stringResource(R.string.tv_next_clip),
                        size = 42.dp,
                        iconFraction = 0.44f,
                        modifier = Modifier.focusRequester(nextFocus),
                        onClick = onNext,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.2f))) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(3.dp).background(TvAccent))
            }
        }
    }
}
