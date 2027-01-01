package com.music.spotui.ui.vibes

import android.view.TextureView
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import android.os.SystemClock
import com.music.spotui.data.local.ListenHistory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController
import app.myspoti.engine.R
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.integration.compose.placeholder
import com.music.spotui.data.entity.Lyrics
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.preferences.VibesDismissedStore
import com.music.spotui.data.preferences.VibesVisualModePref
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.components.LookSheet
import com.music.spotui.ui.components.SavedInSheet
import com.music.spotui.ui.components.ShareTarget
import com.music.spotui.ui.components.SongQueue
import com.music.spotui.ui.components.SpotifyCode
import com.music.spotui.ui.components.pressable
import com.music.spotui.ui.components.rememberTogglePop
import com.music.spotui.ui.navigation.PlayerSheet
import com.music.spotui.ui.navigation.TabReselect
import com.music.spotui.ui.navigation.albumRoute
import com.music.spotui.ui.navigation.artistRoute
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.tone
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Resolved visual kind currently winning the priority chain for a Clips card. */
private enum class ClipVisualKind { COVER, ANIMATED_COVER, LYRICS, VIDEO, CANVAS }

/**
 * Clips — Potify's vertical discovery feed:
 * - Visual priority chain (default): Canvas -> Video -> Animated album cover -> Album cover.
 *   (Switching "Clips visual priority" in Settings tries Video first.)
 * - Every visual fills 100% of the device screen (center-cropped, zero distortion/letterboxing).
 * - Uses instant session caching + background playlist exclusion refresh + shimmering skeleton UI.
 * - Right-bottom column strictly holds: Like (radio heart), Play (single-shot full song), Share, More (⋮).
 * - Tapping a card toggles play/pause and flashes a temporary confirmation glyph ONLY on tap.
 */
@OptIn(ExperimentalGlideComposeApi::class, ExperimentalMaterial3Api::class)
@Composable
fun VibesScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val playerOpen by PlayerSheet.open
    val videoFirst = VibesVisualModePref.useVideo

    val initialCached = remember { VibesRepository.cachedSessionFeed(context) }
    val items = remember { mutableStateListOf<VibeItem>().apply { addAll(initialCached) } }
    val seenIds = remember { HashSet<String>().apply { initialCached.forEach { add(it.song.spotifyTrackId) } } }
    val seenCanon = remember {
        HashSet<String>().apply {
            initialCached.forEach {
                val c = VibesFeedLogic.canonicalTrackKey(it.song.title, it.song.singer)
                if (c.isNotEmpty()) add(c)
            }
        }
    }

    val canvasUrls = remember { mutableStateMapOf<String, String>() }
    val noCanvasIds = remember { mutableStateMapOf<String, Boolean>() }
    val videoSources = remember { mutableStateMapOf<String, VibeVideoSource>() }
    val noVideoIds = remember { mutableStateMapOf<String, Boolean>() }
    val lyricsMap = remember { mutableStateMapOf<String, Lyrics>() }
    val noLyricsIds = remember { mutableStateMapOf<String, Boolean>() }
    val animatedCoverUrls = remember { mutableStateMapOf<String, String>() }
    val noAnimatedCoverIds = remember { mutableStateMapOf<String, Boolean>() }
    val previewUrls = remember { mutableStateMapOf<String, String>() }
    val noPreviewIds = remember { mutableStateMapOf<String, Boolean>() }
    val fallbackAudioTried = remember { mutableStateMapOf<String, Boolean>() }
    val audioResolvingIds = remember { mutableStateMapOf<String, Boolean>() }
    val videoResumeAtMsMap = remember { mutableStateMapOf<String, Long>() }
    val videoResumeElapsedMap = remember { mutableStateMapOf<String, Long>() }

    var loading by remember { mutableStateOf(initialCached.isEmpty()) }
    var loadingMore by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var isResumed by remember { mutableStateOf(true) }
    var isMediaPlaying by remember { mutableStateOf(false) }
    var mediaPlayingTrackId by remember { mutableStateOf<String?>(null) }
    var isMediaBuffering by remember { mutableStateOf(false) }
    var usingVideoAudio by remember { mutableStateOf(false) }
    var userPaused by remember { mutableStateOf(false) }
    val snippetProgress = remember { mutableFloatStateOf(0f) }
    val snippetPositionMs = remember { mutableLongStateOf(0L) }
    var isFullAudioStream by remember { mutableStateOf(false) }
    var progressTrackId by remember { mutableStateOf("") }
    var pausedByFullPlayer by remember { mutableStateOf(false) }
    var lastCardIdx by remember { mutableIntStateOf(-1) }
    var menuItem by remember { mutableStateOf<VibeItem?>(null) }
    var savedInSong by remember { mutableStateOf<SongsModel?>(null) }
    var exclusionVersion by remember { mutableIntStateOf(0) }

    val videoController = remember(context) { VibesVideoController(context.applicationContext) }
    val previewPlayer = remember(context) { VibesPreviewPlayer(context.applicationContext) }
    val canvasController = remember(context) { VibesCanvasController(context.applicationContext) }
    var clipsAccumMs by remember { mutableLongStateOf(0L) }
    fun flushClipsListening() {
        val pending = clipsAccumMs
        if (pending >= 1_000L) {
            clipsAccumMs = 0L
            ListenHistory.recordClips(pending)
        }
    }

    val pagerState = rememberPagerState(pageCount = { items.size })

    DisposableEffect(Unit) {
        videoController.onStateChanged = { tid, p, b ->
            val curId = items.getOrNull(pagerState.settledPage)?.song?.spotifyTrackId
            if (usingVideoAudio && (tid == null || tid == curId)) {
                isMediaPlaying = p && tid != null
                mediaPlayingTrackId = if (p) tid else null
                isMediaBuffering = b
            }
        }
        previewPlayer.onStateChanged = { tid, p, b ->
            val curId = items.getOrNull(pagerState.settledPage)?.song?.spotifyTrackId
            if (!usingVideoAudio && (tid == null || tid == curId)) {
                isMediaPlaying = p && tid != null
                mediaPlayingTrackId = if (p) tid else null
                isMediaBuffering = b
            }
        }
        previewPlayer.onError = { id ->
            // Retry silently once with YouTube Music audio stream if a 30s preview CDN URL failed.
            if (fallbackAudioTried[id] != true) {
                fallbackAudioTried[id] = true
                val failingSong = items.firstOrNull { it.song.spotifyTrackId == id }?.song
                if (failingSong != null) {
                    audioResolvingIds[id] = true
                    scope.launch {
                        val fb = VibesRepository.resolveAudioFallbackUrl(failingSong)
                        audioResolvingIds[id] = false
                        if (fb != null) {
                            previewUrls[id] = fb
                            noPreviewIds.remove(id)
                            if (items.getOrNull(pagerState.settledPage)?.song?.spotifyTrackId == id && !playerOpen && !pausedByFullPlayer && !userPaused && !usingVideoAudio) {
                                previewPlayer.loadAndPlay(
                                    id, fb, muted,
                                    preferredStartMs = VibesRepository.bestStartHintMs(failingSong, lyricsMap[id]),
                                    expectedDurationMs = failingSong.durationMs.toLong(),
                                )
                            }
                        } else {
                            noPreviewIds[id] = true
                            if (previewPlayer.activeTrackId == id) previewPlayer.stop()
                        }
                    }
                } else {
                    noPreviewIds[id] = true
                    if (previewPlayer.activeTrackId == id) previewPlayer.stop()
                }
            } else {
                noPreviewIds[id] = true
                if (previewPlayer.activeTrackId == id) previewPlayer.stop()
            }
        }
        onDispose {
            flushClipsListening()
            videoController.release()
            previewPlayer.release()
            canvasController.release()
        }
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isResumed = true
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    isResumed = false
                    flushClipsListening()
                    videoController.pause()
                    previewPlayer.pause()
                    canvasController.pause()
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // When background playlist exclusion finishes, drop any unplayed tracks that belong to a user playlist.
    LaunchedEffect(exclusionVersion) {
        if (exclusionVersion == 0) return@LaunchedEffect
        val keepUpTo = pagerState.settledPage.coerceAtLeast(0)
        var i = items.lastIndex
        while (i > keepUpTo) {
            if (VibesRepository.isExcludedSong(items[i].song)) {
                items.removeAt(i)
            }
            i--
        }
        VibesRepository.rememberSessionFeed(items.toList())
    }

    // Live-exclude newly liked songs (and keep upcoming cards free of newly added playlist songs).
    LaunchedEffect(Unit) {
        SongPlayer.likedTaps.collect { (tid, liked) ->
            if (liked && tid.isNotBlank()) {
                val match = items.firstOrNull { it.song.spotifyTrackId == tid }?.song
                VibesRepository.recordExcluded(context, tid, match?.title.orEmpty(), match?.singer.orEmpty())
                exclusionVersion++
            }
        }
    }
    LaunchedEffect(Unit) {
        com.music.spotui.data.api.PlaylistMembership.addedIds.collect {
            if (items.isNotEmpty()) exclusionVersion++
        }
    }

    fun fetchMore(reset: Boolean = false) {
        if (reset) {
            loading = true
            seenIds.clear()
            seenCanon.clear()
            items.clear()
            VibesRepository.resetSession()
        } else if (loadingMore) {
            return
        } else {
            loadingMore = true
        }
        scope.launch {
            val batch = VibesRepository.loadBatch(
                context = context,
                alreadyShownIds = seenIds.toSet(),
                onExclusionsRefreshed = { scope.launch { exclusionVersion++ } },
            )
            batch.forEach { v ->
                val canon = VibesFeedLogic.canonicalTrackKey(v.song.title, v.song.singer)
                val dupCanon = canon.isNotEmpty() && canon in seenCanon
                if (!VibesRepository.isExcludedSong(v.song) && VibesFeedLogic.isQualityClipCandidate(v.song) && !dupCanon && seenIds.add(v.song.spotifyTrackId)) {
                    if (canon.isNotEmpty()) seenCanon.add(canon)
                    items += v
                }
            }
            VibesRepository.rememberSessionFeed(items.toList())
            loading = false
            loadingMore = false
        }
    }

    LaunchedEffect(Unit) {
        if (items.isEmpty()) fetchMore(reset = true)
    }

    LaunchedEffect(TabReselect.vibes) {
        TabReselect.vibes.collect {
            if (items.isNotEmpty() && pagerState.currentPage > 0) {
                pagerState.animateScrollToPage(0)
            } else {
                fetchMore(reset = true)
            }
        }
    }

    // Pause Clips media cleanly whenever full player sheet opens.
    LaunchedEffect(playerOpen) {
        if (playerOpen) {
            videoController.pause()
            previewPlayer.pause()
            canvasController.pause()
        }
    }

    LaunchedEffect(videoFirst) {
        videoController.stop()
        canvasController.stop()
        previewPlayer.stop()
        usingVideoAudio = false
        isMediaPlaying = false
        mediaPlayingTrackId = null
        isMediaBuffering = false
        snippetProgress.floatValue = 0f
        progressTrackId = ""
    }

    val isScrolling = pagerState.isScrollInProgress || pagerState.currentPage != pagerState.settledPage

    // Zero-recomposition progress, fade-envelope, and Clips listening-time loop.
    LaunchedEffect(isMediaPlaying, mediaPlayingTrackId, muted, playerOpen, usingVideoAudio, isScrolling) {
        var lastTickMs = SystemClock.elapsedRealtime()
        while (isMediaPlaying && !playerOpen && !isScrolling) {
            val nowMs = SystemClock.elapsedRealtime()
            val dt = (nowMs - lastTickMs).coerceIn(0L, 500L)
            lastTickMs = nowMs
            val activeId = if (usingVideoAudio) videoController.currentTrackId else previewPlayer.activeTrackId
            if (!activeId.isNullOrBlank()) {
                clipsAccumMs += dt
                if (clipsAccumMs >= 10_000L) flushClipsListening()
                val p = if (usingVideoAudio) {
                    videoController.tickAndProgress()
                } else {
                    previewPlayer.tickAndProgress()
                }
                val pos = if (usingVideoAudio) {
                    videoController.currentPositionMs()
                } else {
                    previewPlayer.currentPositionMs()
                }
                isFullAudioStream = !usingVideoAudio && previewPlayer.isFullStream
                progressTrackId = activeId
                snippetProgress.floatValue = p
                snippetPositionMs.longValue = pos
            }
            delay(65L)
        }
        flushClipsListening()
    }

    // Pause outgoing card and clear progress bar immediately when dragging to another page.
    LaunchedEffect(isScrolling) {
        if (isScrolling) {
            videoController.pause()
            previewPlayer.pause()
            snippetProgress.floatValue = 0f
            snippetPositionMs.longValue = 0L
            progressTrackId = ""
        }
    }

    /**
     * Resolves the highest-priority moving visual for [song] lazily (stops as soon as a winner is found!):
     * - Default (Canvas first): Canvas -> Video -> Animated album cover -> Album cover (wave fallback).
     * - Video first: Video -> Canvas -> Animated album cover -> Album cover (wave fallback).
     */
    suspend fun resolveVisualChain(song: SongsModel): ClipVisualKind {
        val id = song.spotifyTrackId
        if (!videoFirst) {
            val canvas = canvasUrls[id] ?: if (noCanvasIds[id] != true) {
                VibesRepository.resolveCanvasUrl(id)?.also { canvasUrls[id] = it }
                    ?: run { noCanvasIds[id] = true; null }
            } else null
            if (canvas != null) return ClipVisualKind.CANVAS

            val video = videoSources[id] ?: if (noVideoIds[id] != true) {
                VibesRepository.resolveVideoStream(song)?.also { videoSources[id] = it }
                    ?: run { noVideoIds[id] = true; null }
            } else null
            if (video != null) return ClipVisualKind.VIDEO
        } else {
            // In video-first mode, probe Canvas alongside YouTube video search so a video miss
            // falls through to Canvas immediately instead of serializing two slow network calls.
            val hit = kotlinx.coroutines.coroutineScope {
                val videoJob = async {
                    videoSources[id] ?: if (noVideoIds[id] != true) {
                        VibesRepository.resolveVideoStream(song)?.also { videoSources[id] = it }
                            ?: run { noVideoIds[id] = true; null }
                    } else null
                }
                val canvasJob = async {
                    canvasUrls[id] ?: if (noCanvasIds[id] != true) {
                        VibesRepository.resolveCanvasUrl(id)?.also { canvasUrls[id] = it }
                            ?: run { noCanvasIds[id] = true; null }
                    } else null
                }
                val video = videoJob.await()
                if (video != null) {
                    canvasJob.cancel()
                    ClipVisualKind.VIDEO
                } else if (canvasJob.await() != null) {
                    ClipVisualKind.CANVAS
                } else {
                    null
                }
            }
            if (hit != null) return hit
        }

        val animated = animatedCoverUrls[id] ?: if (noAnimatedCoverIds[id] != true) {
            VibesRepository.resolveAnimatedCoverUrl(song)?.also { animatedCoverUrls[id] = it }
                ?: run { noAnimatedCoverIds[id] = true; null }
        } else null
        return if (animated != null) ClipVisualKind.ANIMATED_COVER else ClipVisualKind.COVER
    }

    // Resolve media & start active playback ONLY once page settles (butter-smooth swiping).
    LaunchedEffect(
        pagerState.settledPage,
        items.size,
        playerOpen,
        isResumed,
        videoFirst,
        noCanvasIds[items.getOrNull(pagerState.settledPage)?.song?.spotifyTrackId],
        noVideoIds[items.getOrNull(pagerState.settledPage)?.song?.spotifyTrackId],
        noAnimatedCoverIds[items.getOrNull(pagerState.settledPage)?.song?.spotifyTrackId],
    ) {
        val idx = pagerState.settledPage
        val cur = items.getOrNull(idx) ?: return@LaunchedEffect
        val curId = cur.song.spotifyTrackId

        val pageChanged = idx != lastCardIdx
        lastCardIdx = idx
        if (pageChanged) {
            VibesRepository.recordViewed(context, cur)
            userPaused = false
            videoResumeAtMsMap.remove(curId)
            videoResumeElapsedMap.remove(curId)
            // Stop ONLY media belonging to a previous card so pre-warmed Canvas/Video that just mounted on
            // this card is NEVER aborted mid-prepare!
            previewPlayer.stopIfNot(curId)
            videoController.stopIfNot(curId)
            val expectedLoop = when {
                noCanvasIds[curId] != true && canvasUrls[curId] != null -> canvasUrls[curId]
                noAnimatedCoverIds[curId] != true && animatedCoverUrls[curId] != null -> animatedCoverUrls[curId]
                else -> null
            }
            canvasController.stopIfNot(expectedLoop)
            usingVideoAudio = videoSources[curId] != null && videoController.currentTrackId == curId
            isMediaPlaying = false
            mediaPlayingTrackId = null
            isMediaBuffering = false
            isFullAudioStream = false
            snippetProgress.floatValue = 0f
            snippetPositionMs.longValue = 0L
            progressTrackId = ""
        }
        if (pausedByFullPlayer && (pageChanged || !SongPlayer.isPlaying())) {
            pausedByFullPlayer = false
        }

        if (idx >= items.size - 4 && !loadingMore) fetchMore(reset = false)

        suspend fun resolvePlayableAudio(song: SongsModel): String? {
            val sId = song.spotifyTrackId
            previewUrls[sId]?.let { return it }
            audioResolvingIds[sId] = true
            try {
                if (noPreviewIds[sId] != true) {
                    VibesRepository.resolvePreviewUrl(song)?.let {
                        previewUrls[sId] = it
                        return it
                    }
                }
                if (fallbackAudioTried[sId] != true) {
                    fallbackAudioTried[sId] = true
                    VibesRepository.resolveAudioFallbackUrl(song)?.let {
                        previewUrls[sId] = it
                        noPreviewIds.remove(sId)
                        return it
                    }
                }
                noPreviewIds[sId] = true
                return null
            } finally {
                audioResolvingIds[sId] = false
            }
        }

        // Start audio lookup in parallel with visual lookup: in Canvas-first mode start playing
        // right away; in Video-first mode warm the fallback audio URL silently so video misses switch
        // to Canvas/Cover audio with zero extra API wait.
        if (isResumed && !playerOpen && !pausedByFullPlayer && !userPaused) {
            launch {
                val pUrl = resolvePlayableAudio(cur.song)
                if (!videoFirst) {
                    if (pUrl != null && pagerState.settledPage == idx && isResumed && !playerOpen && !pausedByFullPlayer && !userPaused && !usingVideoAudio) {
                        previewPlayer.loadAndPlay(
                            curId, pUrl, muted,
                            preferredStartMs = VibesRepository.bestStartHintMs(cur.song, lyricsMap[curId]),
                            expectedDurationMs = cur.song.durationMs.toLong(),
                        )
                    } else if (pUrl == null && previewPlayer.activeTrackId == curId) {
                        previewPlayer.stop()
                    }
                }
            }
        }

        // Pre-warm the next card's visual & preview in the background.
        items.getOrNull(idx + 1)?.let { next ->
            launch {
                resolveVisualChain(next.song)
                val nId = next.song.spotifyTrackId
                if (!previewUrls.containsKey(nId) && noPreviewIds[nId] != true) {
                    VibesRepository.resolvePreviewUrl(next.song)?.let { previewUrls[nId] = it }
                }
            }
        }

        if (!isResumed || playerOpen || pausedByFullPlayer || userPaused) return@LaunchedEffect

        val winner = resolveVisualChain(cur.song)
        if (pagerState.settledPage != idx || !isResumed || playerOpen || pausedByFullPlayer || userPaused) return@LaunchedEffect

        if (winner == ClipVisualKind.VIDEO) {
            // If preview audio was already playing, preserve its exact current time so video continues seamlessly.
            if (previewPlayer.activeTrackId == curId && previewPlayer.isReadyAndPlaying) {
                val elapsed = previewPlayer.currentElapsedSnippetMs()
                if (elapsed > 0L) videoResumeElapsedMap[curId] = elapsed
                if (previewPlayer.isFullStream) {
                    val pos = previewPlayer.currentPositionMs()
                    if (pos > 0L) videoResumeAtMsMap[curId] = pos
                }
            }
            previewPlayer.stop()
            canvasController.stop()
            usingVideoAudio = true
        } else {
            // Canvas / Lyrics / Apple Music Animated cover / Cover -> run isolated audio seamlessly.
            videoController.stop()
            usingVideoAudio = false
            val alreadyPlayingThisTrack = previewPlayer.activeTrackId == curId &&
                previewPlayer.isReadyAndPlaying &&
                previewPlayer.currentElapsedSnippetMs() > 800L
            val lyricsHit = if (winner == ClipVisualKind.LYRICS) lyricsMap[curId] else null
            // Only swap to the full YouTube stream for Lyrics if audio hasn't already progressed past the start.
            val fullForLyrics = if (lyricsHit != null && lyricsHit.synced && !alreadyPlayingThisTrack) {
                val dur = cur.song.durationMs.toLong()
                val ytUrl = VibesRepository.resolveAudioFallbackUrl(cur.song)
                val startMs = VibesRepository.bestStartHintMs(cur.song, lyricsHit)
                    ?: pickLyricStartOffsetMs(lyricsHit, dur)
                if (ytUrl != null) ytUrl to startMs else null
            } else null
            if (fullForLyrics != null) {
                previewUrls[curId] = fullForLyrics.first
                noPreviewIds.remove(curId)
                if (pagerState.settledPage == idx && isResumed && !playerOpen && !pausedByFullPlayer && !userPaused) {
                    previewPlayer.loadAndPlay(
                        curId, fullForLyrics.first, muted,
                        preferredStartMs = fullForLyrics.second,
                        expectedDurationMs = cur.song.durationMs.toLong(),
                    )
                }
            } else if (!alreadyPlayingThisTrack) {
                val pUrl = resolvePlayableAudio(cur.song)
                if (pUrl != null && pagerState.settledPage == idx && isResumed && !playerOpen && !pausedByFullPlayer && !userPaused) {
                    previewPlayer.loadAndPlay(
                        curId, pUrl, muted,
                        preferredStartMs = VibesRepository.bestStartHintMs(cur.song, lyricsMap[curId]),
                        expectedDurationMs = cur.song.durationMs.toLong(),
                    )
                } else if (pUrl == null) {
                    previewPlayer.stop()
                }
            }
        }
    }

    // Bottom sheet: Three-dot options.
    menuItem?.let { item ->
        val s = item.song
        LookSheet(
            onDismissRequest = { menuItem = null },
            containerColor = tone(0xFF1F1F1F),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 18.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    GlideImage(
                        model = s.coverUri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        failure = placeholder(R.drawable.placeholder),
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)),
                    )
                    Column(Modifier.padding(start = 14.dp).weight(1f)) {
                        Text(s.title, color = AppText, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(s.singer, color = AppMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                HorizontalDivider(color = AppText.copy(alpha = 0.08f), modifier = Modifier.padding(vertical = 4.dp))
                VibeSheetRow(Icons.AutoMirrored.Outlined.PlaylistPlay, stringResource(R.string.vibes_play_next)) {
                    SongQueue.add(context, s, next = true)
                    menuItem = null
                }
                VibeSheetRow(Icons.AutoMirrored.Outlined.QueueMusic, stringResource(R.string.context_menu_add_to_queue)) {
                    SongQueue.add(context, s, next = false)
                    menuItem = null
                }
                VibeSheetRow(Icons.AutoMirrored.Outlined.PlaylistAdd, stringResource(R.string.context_menu_add_to_playlist)) {
                    menuItem = null
                    savedInSong = s
                }
                if (s.singer.isNotBlank()) {
                    VibeSheetRow(Icons.Outlined.Person, stringResource(R.string.context_menu_browse_artist)) {
                        menuItem = null
                        videoController.pause()
                        previewPlayer.pause()
                        canvasController.pause()
                        navController.navigate(artistRoute(s.singer.substringBefore(',').trim()))
                    }
                }
                if (s.album.isNotBlank() || s.albumId.isNotBlank()) {
                    VibeSheetRow(Icons.Outlined.Album, stringResource(R.string.context_menu_browse_album)) {
                        menuItem = null
                        videoController.pause()
                        previewPlayer.pause()
                        canvasController.pause()
                        navController.navigate(albumRoute(s.album, s.singer, s.albumId))
                    }
                }
                HorizontalDivider(color = AppText.copy(alpha = 0.08f), modifier = Modifier.padding(vertical = 4.dp))
                VibeSheetRow(Icons.Outlined.Block, stringResource(R.string.vibes_not_interested), tint = Color(0xFFFF6B6B)) {
                    menuItem = null
                    VibesDismissedStore.dismiss(context, s.spotifyTrackId)
                    val at = items.indexOfFirst { it.song.spotifyTrackId == s.spotifyTrackId }
                    if (at >= 0) {
                        items.removeAt(at)
                        VibesRepository.rememberSessionFeed(items.toList())
                        Toast.makeText(context, R.string.vibes_not_interested, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    savedInSong?.let { s ->
        SavedInSheet(song = s, context = context, onDismiss = { savedInSong = null })
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            loading -> ClipsLoadingSkeleton()
            items.isEmpty() -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    com.music.spotui.ui.components.ErrorRetry(
                        message = stringResource(R.string.vibes_empty),
                        onGoToDownloads = { navController.navigate(com.music.spotui.ui.navigation.Routes.Downloads.route) },
                        onRetry = { fetchMore(reset = true) },
                    )
                }
            }
            else -> {
                val fling = PagerDefaults.flingBehavior(
                    state = pagerState,
                    snapAnimationSpec = spring(
                        stiffness = Spring.StiffnessMediumLow,
                        dampingRatio = Spring.DampingRatioNoBouncy,
                    ),
                )
                VerticalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    flingBehavior = fling,
                    key = { idx -> items.getOrNull(idx)?.song?.spotifyTrackId ?: idx },
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    val item = items.getOrNull(page) ?: return@VerticalPager
                    val isActive = page == pagerState.settledPage && !playerOpen
                    val song = item.song
                    val id = song.spotifyTrackId
                    val uri = "spotify:track:$id"
                    val liked = SongPlayer.library[uri] == true

                    // Compute winning visual cleanly from resolved caches according to priority order:
                    // Canvas -> Video -> Apple Music animated cover -> Normal cover (with wave loader).
                    val hasCanvas = noCanvasIds[id] != true && canvasUrls[id] != null
                    val hasVideo = noVideoIds[id] != true && videoSources[id] != null
                    val hasAnimCover = noAnimatedCoverIds[id] != true && animatedCoverUrls[id] != null

                    val winKind = if (!videoFirst) {
                        when {
                            hasCanvas -> ClipVisualKind.CANVAS
                            hasVideo -> ClipVisualKind.VIDEO
                            hasAnimCover -> ClipVisualKind.ANIMATED_COVER
                            else -> ClipVisualKind.COVER
                        }
                    } else {
                        when {
                            hasVideo -> ClipVisualKind.VIDEO
                            hasCanvas -> ClipVisualKind.CANVAS
                            hasAnimCover -> ClipVisualKind.ANIMATED_COVER
                            else -> ClipVisualKind.COVER
                        }
                    }

                    val activeVideo = if (winKind == ClipVisualKind.VIDEO) videoSources[id] else null
                    val activeLyrics: Lyrics? = null
                    val activeLoopUrl = when (winKind) {
                        ClipVisualKind.CANVAS -> canvasUrls[id]
                        ClipVisualKind.ANIMATED_COVER -> animatedCoverUrls[id]
                        else -> null
                    }

                    val isThisAudioPlaying = isActive && isResumed && !userPaused && !pausedByFullPlayer &&
                        isMediaPlaying && mediaPlayingTrackId == id
                    val isThisAudioLoading = isActive && isResumed && !isScrolling && !userPaused && !pausedByFullPlayer &&
                        !isThisAudioPlaying && (activeVideo != null || audioResolvingIds[id] == true || noPreviewIds[id] != true)

                    VibeCardPage(
                        item = item,
                        isActive = isActive,
                        isResumed = isResumed,
                        isScrolling = isScrolling,
                        muted = muted,
                        userPaused = userPaused,
                        pausedByFullPlayer = pausedByFullPlayer,
                        videoSource = activeVideo,
                        videoResumeAtMs = videoResumeAtMsMap[id],
                        videoResumeElapsedMs = videoResumeElapsedMap[id] ?: 0L,
                        videoController = videoController,
                        lyrics = activeLyrics,
                        loopUrl = activeLoopUrl,
                        loopIsAnimatedCover = winKind == ClipVisualKind.ANIMATED_COVER,
                        canvasController = canvasController,
                        liked = liked,
                        isAudioPlaying = isThisAudioPlaying,
                        isMediaBuffering = isThisAudioLoading,
                        hasNoAudio = noPreviewIds[id] == true && activeVideo == null && audioResolvingIds[id] != true,
                        showSwipeHint = page == 0 && items.size > 1,
                        progressState = snippetProgress,
                        positionMsState = snippetPositionMs,
                        isFullStream = isFullAudioStream && progressTrackId == id,
                        progressTrackId = progressTrackId,
                        onSeekFraction = { frac ->
                            val clamped = frac.coerceIn(0f, 1f)
                            snippetProgress.floatValue = clamped
                            progressTrackId = id
                            if (activeVideo != null) {
                                videoController.seekToFraction(clamped, expectedTrackId = id)
                                snippetPositionMs.longValue = videoController.currentPositionMs()
                            } else {
                                previewPlayer.seekToFraction(clamped, expectedTrackId = id)
                                snippetPositionMs.longValue = previewPlayer.currentPositionMs()
                            }
                        },
                        onVideoFailed = { noVideoIds[id] = true },
                        onLoopFailed = { isAnimCover ->
                            if (isAnimCover) noAnimatedCoverIds[id] = true else noCanvasIds[id] = true
                        },
                        onTogglePause = {
                            when {
                                pausedByFullPlayer -> {
                                    pausedByFullPlayer = false
                                    userPaused = false
                                    if (activeVideo != null) {
                                        usingVideoAudio = true
                                    } else {
                                        previewUrls[id]?.let {
                                            previewPlayer.loadAndPlay(
                                                id, it, muted,
                                                preferredStartMs = VibesRepository.bestStartHintMs(song, lyricsMap[id]),
                                                expectedDurationMs = song.durationMs.toLong(),
                                            )
                                        }
                                    }
                                    true
                                }
                                activeVideo != null -> {
                                    val nowPlaying = userPaused
                                    userPaused = !nowPlaying
                                    videoController.setPlaying(nowPlaying, expectedTrackId = id)
                                    if (nowPlaying) canvasController.pause()
                                    nowPlaying
                                }
                                else -> {
                                    val urlForCard = previewUrls[id]
                                    if (urlForCard == null && previewPlayer.activeTrackId != id) {
                                        // Nothing loaded for this card — trigger a clean audio fallback lookup, never unpause a prior track!
                                        userPaused = false
                                        scope.launch {
                                            val fb = VibesRepository.resolvePreviewUrl(song)
                                                ?: VibesRepository.resolveAudioFallbackUrl(song)
                                            if (fb != null) {
                                                previewUrls[id] = fb
                                                noPreviewIds.remove(id)
                                                if (items.getOrNull(pagerState.settledPage)?.song?.spotifyTrackId == id && !playerOpen && !pausedByFullPlayer && !userPaused) {
                                                    previewPlayer.loadAndPlay(
                                                        id, fb, muted,
                                                        preferredStartMs = VibesRepository.bestStartHintMs(song, lyricsMap[id]),
                                                        expectedDurationMs = song.durationMs.toLong(),
                                                    )
                                                }
                                            }
                                        }
                                        false
                                    } else {
                                        val nowPlaying = userPaused
                                        userPaused = !nowPlaying
                                        if (nowPlaying) {
                                            urlForCard?.let {
                                                previewPlayer.loadAndPlay(
                                                    id, it, muted,
                                                    preferredStartMs = VibesRepository.bestStartHintMs(song, lyricsMap[id]),
                                                    expectedDurationMs = song.durationMs.toLong(),
                                                )
                                            } ?: previewPlayer.togglePause(expectedTrackId = id)
                                        } else {
                                            previewPlayer.pause()
                                            canvasController.setPlaying(false)
                                        }
                                        nowPlaying
                                    }
                                }
                            }
                        },
                        onDoubleTapLike = {
                            if (!liked) SongPlayer.setTrackSaved(id, true)
                        },
                        onLikeClick = { SongPlayer.setTrackSaved(id, !liked) },
                        onPlayFullClick = {
                            videoController.pause()
                            previewPlayer.pause()
                            canvasController.pause()
                            pausedByFullPlayer = true
                            SongPlayer.playSong(
                                song.url.ifBlank { uri },
                                context,
                                songs = listOf(song),
                                alone = true,
                                singleShot = true,
                            )
                            PlayerSheet.show()
                        },
                        onShareClick = {
                            SpotifyCode.show(ShareTarget(uri, song.title, song.singer, song.coverUri))
                        },
                        onMoreClick = { menuItem = item },
                        onArtistClick = {
                            videoController.pause()
                            previewPlayer.pause()
                            canvasController.pause()
                            navController.navigate(artistRoute(song.singer.substringBefore(',').trim()))
                        },
                    )
                }
            }
        }

        // Minimal floating header: Potify logo + "Clips" wordmark + mute toggle pill.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_potify_mark),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .width(24.dp)
                        .height(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Box(contentAlignment = Alignment.CenterStart) {
                    Text(
                        stringResource(R.string.vibes_tab_label),
                        color = Color.White,
                        fontSize = 22.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp,
                    )
                    Text(
                        text = stringResource(R.string.vibes_beta_label),
                        color = Color.White.copy(alpha = 0.80f),
                        fontSize = 7.5.sp,
                        lineHeight = 7.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 22.dp, y = (-3).dp),
                    )
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.42f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                    .pressable(0.9f) {
                        val next = !muted
                        muted = next
                        videoController.setMuted(next)
                        previewPlayer.setMuted(next)
                    },
            ) {
                Icon(
                    imageVector = if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = stringResource(if (muted) R.string.vibes_muted else R.string.vibes_unmuted),
                    tint = Color.White,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

/** Smooth full-screen shimmering skeleton matching the Clips layout while initial batch loads. */
@Composable
private fun ClipsLoadingSkeleton() {
    val transition = rememberInfiniteTransition(label = "clipsShimmer")
    val shift by transition.animateFloat(
        initialValue = -0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(tween(1_350, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmerX",
    )
    val base = Color(0xFF121212)
    val shine = Color(0xFF262626)
    val bgBrush = Brush.linearGradient(
        colors = listOf(base, Color(0xFF1A1A1A), base),
        start = Offset(shift * 600f, 0f),
        end = Offset(shift * 600f + 500f, 900f),
    )
    val blockBrush = Brush.linearGradient(
        colors = listOf(Color(0xFF242424), Color(0xFF3A3A3A), Color(0xFF242424)),
        start = Offset(shift * 450f, 0f),
        end = Offset(shift * 450f + 260f, 200f),
    )

    Box(Modifier.fillMaxSize().background(bgBrush)) {
        // Subtle vignette so header stays anchored visually.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.35f),
                    0.5f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.85f),
                ),
            ),
        )
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 14.dp, bottom = 78.dp),
        ) {
            Column(Modifier.weight(1f).padding(end = 14.dp)) {
                Box(Modifier.width(92.dp).height(22.dp).clip(RoundedCornerShape(50)).background(blockBrush))
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(blockBrush))
                    Column(Modifier.padding(start = 12.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.fillMaxWidth(0.82f).height(16.dp).clip(RoundedCornerShape(4.dp)).background(blockBrush))
                        Box(Modifier.fillMaxWidth(0.48f).height(12.dp).clip(RoundedCornerShape(4.dp)).background(blockBrush))
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                repeat(4) {
                    Box(Modifier.size(46.dp).clip(CircleShape).background(shine))
                }
            }
        }
        // Subtle bottom shimmer rail
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(bottom = 62.dp)
                .fillMaxWidth()
                .height(2.5.dp)
                .background(blockBrush),
        )
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun VibeCardPage(
    item: VibeItem,
    isActive: Boolean,
    isResumed: Boolean,
    isScrolling: Boolean,
    muted: Boolean,
    userPaused: Boolean,
    pausedByFullPlayer: Boolean,
    videoSource: VibeVideoSource?,
    videoResumeAtMs: Long?,
    videoResumeElapsedMs: Long,
    videoController: VibesVideoController,
    lyrics: Lyrics?,
    loopUrl: String?,
    loopIsAnimatedCover: Boolean,
    canvasController: VibesCanvasController,
    liked: Boolean,
    isAudioPlaying: Boolean,
    isMediaBuffering: Boolean,
    hasNoAudio: Boolean,
    showSwipeHint: Boolean,
    progressState: State<Float>,
    positionMsState: State<Long>,
    isFullStream: Boolean,
    progressTrackId: String,
    onSeekFraction: (Float) -> Unit,
    onVideoFailed: () -> Unit,
    onLoopFailed: (isAnimatedCover: Boolean) -> Unit,
    onTogglePause: () -> Boolean,
    onDoubleTapLike: () -> Unit,
    onLikeClick: () -> Unit,
    onPlayFullClick: () -> Unit,
    onShareClick: () -> Unit,
    onMoreClick: () -> Unit,
    onArtistClick: () -> Unit,
) {
    val song = item.song
    var videoReady by remember(videoSource?.trackId) {
        mutableStateOf(videoSource != null && videoController.hasFirstFrame(videoSource.trackId))
    }
    var videoFailed by remember(videoSource?.trackId) { mutableStateOf(false) }
    var loopReady by remember(loopUrl) {
        mutableStateOf(loopUrl != null && canvasController.hasFirstFrame(loopUrl))
    }
    var loopFailed by remember(loopUrl) { mutableStateOf(false) }
    var showHeartBurst by remember { mutableStateOf(false) }
    var tapFeedbackPlaying by remember { mutableStateOf<Boolean?>(null) }
    var feedbackJob by remember { mutableStateOf<Job?>(null) }
    var heartJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    val showVideo = isActive && isResumed && !pausedByFullPlayer && videoSource != null && !videoFailed
    val showLoop = isActive && isResumed && !pausedByFullPlayer && !showVideo && loopUrl != null && !loopFailed
    val showLyrics = !showVideo && !showLoop && lyrics != null
    val isShowingMovingMedia = (showVideo && videoReady && !videoFailed) || (showLoop && loopReady && !loopFailed)
    // Strictly hold Canvas / Animated cover on frame 0 until THIS track's audio has actually loaded & started playing.
    val shouldAnimateLoop = showLoop && isAudioPlaying && !userPaused

    // Keep Canvas playback synchronized whenever the card becomes active/resumed or audio play state changes.
    LaunchedEffect(showLoop, loopUrl, shouldAnimateLoop) {
        if (!showLoop || loopUrl == null) {
            loopReady = false
        } else {
            if (canvasController.hasFirstFrame(loopUrl)) loopReady = true
            canvasController.setPlaying(shouldAnimateLoop)
        }
    }
    LaunchedEffect(showVideo, videoSource?.trackId, userPaused) {
        if (!showVideo || videoSource == null) {
            videoReady = false
        } else if (videoController.hasFirstFrame(videoSource.trackId)) {
            videoReady = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(song.spotifyTrackId) {
                detectTapGestures(
                    onTap = {
                        val nowPlaying = onTogglePause()
                        tapFeedbackPlaying = nowPlaying
                        feedbackJob?.cancel()
                        feedbackJob = scope.launch {
                            delay(800L)
                            tapFeedbackPlaying = null
                        }
                    },
                    onDoubleTap = {
                        onDoubleTapLike()
                        showHeartBurst = true
                        heartJob?.cancel()
                        heartJob = scope.launch {
                            delay(650L)
                            showHeartBurst = false
                        }
                    },
                )
            },
    ) {
        // Video layer rendered underneath cover at FULL alpha=1f so TextureView ALWAYS allocates a SurfaceTexture immediately.
        if (showVideo) {
            AndroidView(
                factory = { ctx -> TextureView(ctx) },
                update = { view ->
                    videoController.onFirstFrame = { tid -> if (tid == song.spotifyTrackId) videoReady = true }
                    videoController.onError = { tid ->
                        if (tid == song.spotifyTrackId) {
                            videoFailed = true
                            onVideoFailed()
                        }
                    }
                    videoController.play(
                        videoSource,
                        view,
                        muted,
                        autoPlay = !userPaused,
                        resumeAtMs = videoResumeAtMs,
                        resumeElapsedMs = videoResumeElapsedMs,
                    )
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Canvas or Apple Music Animated Album Cover layer rendered underneath cover at FULL alpha=1f.
        // Loads frame 0 immediately so there is no black flash, animating ONLY while audio is playing.
        if (showLoop) {
            AndroidView(
                factory = { ctx -> TextureView(ctx) },
                update = { view ->
                    canvasController.onFirstFrame = { u -> if (u == loopUrl) loopReady = true }
                    canvasController.onError = { u ->
                        if (u == loopUrl) {
                            loopFailed = true
                            onLoopFailed(loopIsAnimatedCover)
                        }
                    }
                    canvasController.play(loopUrl, view, autoPlay = shouldAnimateLoop)
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Grace window so fast/cached Canvas or Video transitions straight in without flashing the wave pattern.
        var patternGraceElapsed by remember(song.spotifyTrackId, isActive) { mutableStateOf(false) }
        LaunchedEffect(song.spotifyTrackId, isActive, isShowingMovingMedia) {
            if (!isActive || isShowingMovingMedia) {
                patternGraceElapsed = false
            } else {
                delay(320L)
                if (!isShowingMovingMedia) patternGraceElapsed = true
            }
        }
        val coverAlpha by animateFloatAsState(
            targetValue = if (isShowingMovingMedia) 0f else 1f,
            animationSpec = tween(480, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            label = "coverFadeOut",
        )
        val coverScale by animateFloatAsState(
            targetValue = if (isShowingMovingMedia) 1.035f else 1f,
            animationSpec = tween(480, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            label = "coverSettleScale",
        )
        if (coverAlpha > 0.01f) {
            ClipsWaveCoverFallback(
                coverUri = song.coverUri,
                trackId = song.spotifyTrackId,
                playing = isActive && isResumed && !userPaused && !pausedByFullPlayer && (isAudioPlaying || isMediaBuffering),
                showWaves = patternGraceElapsed && !isShowingMovingMedia,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = coverAlpha
                        scaleX = coverScale
                        scaleY = coverScale
                    },
            )
        }

        // Crisp contrast scrims so title/artist & 4 buttons pop cleanly over any bright full-bleed cover/video.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.52f),
                        0.18f to Color.Transparent,
                        0.56f to Color.Transparent,
                        0.82f to Color.Black.copy(alpha = 0.72f),
                        1f to Color.Black.copy(alpha = 0.92f),
                    ),
                ),
        )

        // Center double-tap heart burst.
        AnimatedVisibility(
            visible = showHeartBurst,
            enter = scaleIn(tween(180)) + fadeIn(tween(120)),
            exit = scaleOut(tween(260)) + fadeOut(tween(260)),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_radio_heart_filled),
                contentDescription = null,
                tint = AppAccent,
                modifier = Modifier.size(92.dp),
            )
        }

        // Temporary play/pause confirmation glyph — shown strictly on tap for ~0.8s.
        AnimatedVisibility(
            visible = tapFeedbackPlaying != null,
            enter = scaleIn(tween(140), initialScale = 0.85f) + fadeIn(tween(100)),
            exit = scaleOut(tween(260), targetScale = 1.08f) + fadeOut(tween(260)),
            modifier = Modifier.align(Alignment.Center),
        ) {
            val resumed = tapFeedbackPlaying == true
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.58f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
            ) {
                Icon(
                    imageVector = if (resumed) Icons.Default.PlayArrow else Icons.Default.Pause,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(36.dp),
                )
            }
        }

        // Bottom content: track metadata (left) + strictly 4 actions (right: Like, Play, Share, More).
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 14.dp, bottom = 78.dp),
        ) {
            Column(Modifier.weight(1f).padding(end = 14.dp)) {
                val badgeRes = when (item.category) {
                    VibeCategory.FOR_YOU -> R.string.vibes_for_you
                    VibeCategory.YOU_MAY_KNOW -> R.string.vibes_you_may_know
                    VibeCategory.TRENDING -> R.string.vibes_trending
                    VibeCategory.NICHE -> R.string.vibes_niche
                    VibeCategory.EXPLORE -> R.string.vibes_explore
                }
                val accentBadge = item.category == VibeCategory.EXPLORE || item.category == VibeCategory.TRENDING
                Text(
                    text = stringResource(badgeRes),
                    color = if (accentBadge) AppAccent else Color.White.copy(alpha = 0.9f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .border(1.dp, (if (accentBadge) AppAccent else Color.White).copy(alpha = 0.28f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlideImage(
                        model = song.coverUri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        failure = placeholder(R.drawable.placeholder),
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
                    )
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(
                            song.title,
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            song.singer,
                            color = Color.White.copy(alpha = 0.80f),
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .clickable(onClick = onArtistClick),
                        )
                    }
                }
                if (showSwipeHint) {
                    Text(
                        stringResource(R.string.vibes_swipe_hint),
                        color = Color.White.copy(alpha = 0.56f),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }

            // Right-bottom column: strictly 4 actions (Like, Play full, Share, More).
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val likePop = rememberTogglePop(active = liked, itemKey = song.spotifyTrackId)
                VibeActionCircle(onClick = onLikeClick) {
                    Box(contentAlignment = Alignment.Center) {
                        if (likePop.burst > 0.01f && !likePop.reduceMotion) {
                            Box(
                                Modifier
                                    .size(34.dp)
                                    .graphicsLayer {
                                        val s = 0.7f + likePop.burst * 0.9f
                                        scaleX = s
                                        scaleY = s
                                        alpha = (1f - likePop.burst).coerceIn(0f, 1f)
                                    }
                                    .border(2.dp, AppAccent, CircleShape),
                            )
                        }
                        Icon(
                            painter = painterResource(if (liked) R.drawable.ic_radio_heart_filled else R.drawable.ic_radio_heart),
                            contentDescription = stringResource(if (liked) R.string.live_radio_unfavorite else R.string.live_radio_favorite),
                            tint = if (liked) AppAccent else Color.White,
                            modifier = Modifier
                                .size(25.dp)
                                .graphicsLayer {
                                    scaleX = likePop.scale
                                    scaleY = likePop.scale
                                },
                        )
                    }
                }
                VibeActionCircle(
                    background = Color.White,
                    onClick = onPlayFullClick,
                ) {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = stringResource(R.string.vibes_play_full),
                        tint = Color.Black,
                        modifier = Modifier.size(26.dp),
                    )
                }
                VibeActionCircle(onClick = onShareClick) {
                    Icon(
                        Icons.Outlined.Share,
                        contentDescription = stringResource(R.string.a11y_share),
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
                VibeActionCircle(onClick = onMoreClick) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.episode_options),
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        // Interactive hairline snippet progress bar (shimmers while buffering; drag/tap to scrub snippet).
        Box(
            contentAlignment = Alignment.BottomStart,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(bottom = 60.dp)
                .fillMaxWidth()
                .height(22.dp)
                .pointerInput(song.spotifyTrackId, isActive) {
                    if (!isActive) return@pointerInput
                    detectTapGestures { off ->
                        if (size.width > 0) onSeekFraction((off.x / size.width).coerceIn(0f, 1f))
                    }
                }
                .pointerInput(song.spotifyTrackId, isActive) {
                    if (!isActive) return@pointerInput
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        if (size.width > 0) onSeekFraction((change.position.x / size.width).coerceIn(0f, 1f))
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp)
                    .height(3.dp)
                    .background(Color.White.copy(alpha = 0.16f)),
            ) {
                if (isMediaBuffering && !isScrolling) {
                    val pulse = rememberInfiniteTransition(label = "bufPulse")
                    val x by pulse.animateFloat(
                        initialValue = -0.25f,
                        targetValue = 1.0f,
                        animationSpec = infiniteRepeatable(tween(980, easing = LinearEasing), RepeatMode.Restart),
                        label = "bufX",
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawBehind {
                                val span = size.width * 0.45f
                                val left = x * size.width
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            Color.White.copy(alpha = 0.90f),
                                            Color.Transparent,
                                        ),
                                        startX = left,
                                        endX = left + span,
                                    ),
                                )
                            },
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .graphicsLayer {
                                scaleX = if (isActive && !isScrolling && progressTrackId == song.spotifyTrackId) {
                                    progressState.value.coerceIn(0f, 1f)
                                } else 0f
                                transformOrigin = TransformOrigin(0f, 0.5f)
                            }
                            .background(AppAccent),
                    )
                }
            }
        }
    }
}

@Composable
private fun VibeActionCircle(
    background: Color = Color.Black.copy(alpha = 0.44f),
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(background)
            .border(1.dp, Color.White.copy(alpha = if (background == Color.White) 0f else 0.14f), CircleShape)
            .pressable(0.9f, onClick = onClick),
    ) {
        content()
    }
}

@Composable
private fun VibeSheetRow(
    icon: ImageVector,
    label: String,
    tint: Color = AppText,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, color = tint, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}
