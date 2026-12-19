package com.music.spotui.ui.screens

import com.music.spotui.ui.components.mixBeat
import com.music.spotui.ui.components.CurrentLyricLine
import com.music.spotui.ui.components.PlayerTimeLabels
import com.music.spotui.ui.components.mixSqueeze
import com.music.spotui.ui.components.mixWave
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.positionChange
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import com.music.spotui.ui.components.pressable
import com.music.spotui.ui.components.titleMarquee
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.myspoti.power.EnergySettings
import androidx.navigation.NavController
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import app.myspoti.engine.R
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.di.Palette
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.navigation.Routes
import com.music.spotui.ui.navigation.albumRoute
import com.music.spotui.ui.navigation.artistRoute
import com.music.spotui.ui.theme.AppBackground
import com.music.spotui.ui.viewmodel.PlayerViewModel
import com.music.spotui.ui.viewmodel.confirmedTrackIdForDisplay
import com.music.spotui.ui.viewmodel.confirmedTrackIdFromUri
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalGlideComposeApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PlayerScreen(navController: NavController) {
    val playerViewModel : PlayerViewModel = viewModel()
    val songTitle = playerViewModel.currentSongTitle.value
    val songSinger = playerViewModel.currentSongSinger.value
    val songCoverUri = playerViewModel.currentSongCoverUri.value
    val songPlayingState = playerViewModel.currentSongPlayingState.value
    val audioBuffering = SongPlayer.isBuffering
    // T4: the page shows no track during an ad break; an explicit ad state is shown instead.
    val adPlaying = SongPlayer.adPlaying
    val songId = playerViewModel.currentSongId.value
    val context = LocalContext.current
    val energy by EnergySettings.state.collectAsStateWithLifecycle()
    // Liked state is Spotify's (LibraryAPI), pushed by the engine.
    val isLiked = playerViewModel.likeState
    val titleScope = androidx.compose.runtime.rememberCoroutineScope()
    var showMenu by rememberSaveable { mutableStateOf(false) }
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var showSavedIn by remember { mutableStateOf(false) }
    var showDevices by remember { mutableStateOf(false) }
    var showQueue by rememberSaveable { mutableStateOf(false) }
    var showSourceSheet by remember { mutableStateOf(false) }
    var showStats by remember { mutableStateOf(false) }
    var creditsFlipped by remember(songId) { mutableStateOf(false) }
    var mediaMode by remember(songId) { mutableStateOf(com.music.spotui.ui.components.NowPlayingMediaMode.ART) }
    // A Live Radio station has no lyrics and no queue: their entry points are off while it plays.
    val radioActive = com.music.spotui.radio.RadioPlayer.isActive()
    LaunchedEffect(radioActive) {
        if (radioActive) {
            showLyrics = false
            creditsFlipped = false
        }
    }
    val isAudiobookNow = SongPlayer.nowPlaying.value.uri.startsWith("spotify:chapter:") ||
        SongPlayer.nowPlaying.value.uri.startsWith("spotify:audiobook:") ||
        com.music.spotui.di.LocalPlayer.contextUri.startsWith(com.music.spotui.data.local.LocalAudiobookProgress.CONTEXT_PREFIX)
    val isPodcastNow = !isAudiobookNow && (SongPlayer.nowPlaying.value.uri.startsWith("spotify:episode:") ||
        com.music.spotui.di.LocalPlayer.current()?.speech == true)
    // Immersive view (official app: a tap on the artwork): artwork full-bleed, no top bar,
    // no title / controls block, only one compact strip. A second tap leaves it.
    var immersive by remember { mutableStateOf(false) }
    if (showDevices) com.music.spotui.ui.components.DevicesSheet { showDevices = false }
    if (showStats) com.music.spotui.ui.components.StatsForNerdsSheet { showStats = false }
    if (showSourceSheet) com.music.spotui.ui.components.SourceSwitcherSheet(
        title = songTitle,
        artist = songSinger,
        onOpenStats = { showStats = true },
        onOpenDevices = { showDevices = true },
        onDismiss = { showSourceSheet = false },
    )
    if (showQueue) com.music.spotui.ui.components.QueueSheet(
        // B26: the list's own name (the page's label is blank for some lists), not the album's.
        contextName = playerContextName(playerViewModel),
        onDismiss = { showQueue = false },
    )

    BackHandler(enabled = showLyrics) {
        showLyrics = false
    }
    // Back leaves the immersive view first; the lyrics (handled above) keep priority.
    BackHandler(enabled = immersive && !showLyrics) {
        immersive = false
    }

    if (showMenu) {
        PlayerOptionsSheet(
            navController = navController,
            playerViewModel = playerViewModel,
            context = context,
            onDismiss = { showMenu = false },
            onOpenQueue = { showQueue = true },
        )
    }

    if (showSavedIn) {
        playerViewModel.queue.value.firstOrNull { it.id == songId }?.let { track ->
            com.music.spotui.ui.components.SavedInSheet(
                song = track,
                context = context,
                onDismiss = { showSavedIn = false },
                onLikedChanged = { isLiked.value = it },
            )
        } ?: run { showSavedIn = false }
    }


    // Known cover (warmed by the mini player): the colour is there from the first frame.
    var coverColor by remember { mutableStateOf(Palette.cachedSecond(songCoverUri) ?: AppBackground) }
    var tintColor by remember { mutableStateOf(Palette.cachedFirst(songCoverUri)) }
    var paletteSettledOnce by remember { mutableStateOf(false) }
    LaunchedEffect(songCoverUri) {
        if (songCoverUri.isBlank()) {
            coverColor = AppBackground
            tintColor = null
            paletteSettledOnce = true
            return@LaunchedEffect
        }
        val hitFirst = Palette.cachedFirst(songCoverUri)
        val hitSecond = Palette.cachedSecond(songCoverUri)
        hitSecond?.let { coverColor = it }
        hitFirst?.let { tintColor = it }
        if (hitFirst != null && hitSecond != null) {
            paletteSettledOnce = true
            return@LaunchedEffect
        }
        if (paletteSettledOnce) kotlinx.coroutines.delay(240L)
        paletteSettledOnce = true
        val (first, second) = Palette.warm(context, songCoverUri)
        tintColor = first
        second?.let { coverColor = it }
    }
    // Track changes cross-fade the background instead of snapping.
    val dominentColor by androidx.compose.animation.animateColorAsState(coverColor, androidx.compose.animation.core.tween(450), label = "cover")
    // The page's own gradient uses the mini player's colour (same cache entry, so no second
    // extraction when the mini player has already seen the cover); the muted colour above stays
    // for the lyrics and as a fallback for covers without a dark vibrant swatch.
    val backdropColor by androidx.compose.animation.animateColorAsState(tintColor ?: coverColor, androidx.compose.animation.core.tween(450), label = "backdrop")
    // A real crossfade (see SongBlend): the cover and the backdrop go from the outgoing song to
    // this one with the fade's progress, the words and times switch once, half way.
    val blend = com.music.spotui.ui.components.rememberSongBlend()
    val outgoing = blend?.takeIf { it.outgoingWords }?.song
    // An AutoMix mix planned or playing: its stretch on the seek bar, the cover beating with it.
    val mixCue = com.music.spotui.ui.components.rememberMixCue()
    val mixPulse = com.music.spotui.ui.components.rememberMixPulse(mixCue)
    // The backdrop's colour when the fade began, before this song's took over.
    val outgoingBackdrop = remember(blend) { backdropColor }

    val shuffle = playerViewModel.shuffleState.value
    val repeat = playerViewModel.repeatState.value
    val queueSongs = playerViewModel.queue.value
    val np by SongPlayer.nowPlaying
    val currentTrack = queueSongs.firstOrNull { it.id == songId }
    val actualTrackId = confirmedTrackIdFromUri(np.uri)
    val displayedTrackId = confirmedTrackIdForDisplay(np.uri, songId)
    // The artists are looked up ahead: a tap on the artist line opens the page (or the choice) at once.
    LaunchedEffect(displayedTrackId) { com.music.spotui.ui.components.ArtistChooser.prefetch(displayedTrackId) }

    // Smooth progress: redrawn every frame from the engine clock (see SpotifySeekBar).
    // As many ticks as the knob has pixels to move: ~5 a second on a 3-minute song, up to 15 on
    // a short one. Each tick redraws the whole window, so 15 on every song was ~3x the work for
    // steps nobody can see.
    val barFps = run {
        val d = com.music.spotui.video.MusicVideoController.duration()
        val widthPx = context.resources.displayMetrics.widthPixels
        if (d > 0) (widthPx * 1000L / d).toInt().coerceIn(4, 15) else 15
    }
    val frame = com.music.spotui.ui.components.rememberFrameClock(songPlayingState && !audioBuffering, fps = barFps)

    // ── Swipe the artwork to change track: [previous, current, next] from Spotify ──
    val artworkPagerState = rememberPagerState(initialPage = 1, pageCount = { 3 })
    val classicSlideX = remember { androidx.compose.animation.core.Animatable(0f) }
    var classicLastRewindMs by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    val coverNavTracker = remember {
        object {
            var pendingDir = 0
            var pendingUntilMs = 0L
            var suppressNext = false
            var lastFrame: Pair<Int, String>? = null
        }
    }
    val classicStepAnim: (Int) -> Unit = remember(titleScope) {
        { dir ->
            val now = android.os.SystemClock.elapsedRealtime()
            val pos = SongPlayer.getCurrentPosition()
            if (dir > 0 && pos > 3_000L && now - classicLastRewindMs > 3_000L) {
                classicLastRewindMs = now
                titleScope.launch {
                    classicSlideX.snapTo(0f)
                    classicSlideX.animateTo(0.08f, tween(90, easing = FastOutSlowInEasing))
                    classicSlideX.animateTo(0f, spring(dampingRatio = 0.64f, stiffness = 500f))
                }
            } else {
                classicLastRewindMs = 0L
                coverNavTracker.pendingDir = dir
                coverNavTracker.pendingUntilMs = now + 1_800L
            }
        }
    }
    // Only a swipe changes track: the pager also lands on another page by itself when it is
    // laid out again at another size (the clip going full screen turns the phone landscape),
    // which skipped the song.
    var artworkSwiped by remember { mutableStateOf(false) }
    LaunchedEffect(artworkPagerState) {
        artworkPagerState.interactionSource.interactions.collect {
            if (it is androidx.compose.foundation.interaction.DragInteraction.Start) artworkSwiped = true
        }
    }
    LaunchedEffect(artworkPagerState) {
        snapshotFlow { artworkPagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                if (page == 1) return@collect
                if (!artworkSwiped) { artworkPagerState.scrollToPage(1); return@collect }
                artworkSwiped = false
                coverNavTracker.suppressNext = true
                when (page) {
                    2 -> SongPlayer.swipeNext()
                    0 -> SongPlayer.swipePrevious()
                }
                artworkPagerState.scrollToPage(1)
            }
    }

    // The confirmed URI can change after an optimistic songId already changed.
    // Hide a stale result in this composition, before the loading effect runs.
    val apiReady by app.myspoti.host.android.MyspotiRuntime.api.ready.collectAsStateWithLifecycle()
    val canvasAllowed = energy.policy.allowCanvas && !com.music.spotui.data.DataSaver.active &&
            !(com.music.spotui.data.DataSaver.metered && com.music.spotui.data.preferences.isCanvasWifiOnly(context))
    var canvasSettledOnce by remember { mutableStateOf(false) }
    LaunchedEffect(displayedTrackId, canvasAllowed, audioBuffering, apiReady) {
        if (!canvasAllowed || displayedTrackId.isBlank()) {
            playerViewModel.loadCanvas("", allowFetch = false)
            return@LaunchedEffect
        }
        val known = com.music.spotui.di.Graph.api.knownCanvas(displayedTrackId)
        if (known == null && !audioBuffering && canvasSettledOnce) {
            kotlinx.coroutines.delay(280L)
        }
        canvasSettledOnce = true
        playerViewModel.loadCanvas(
            displayedTrackId,
            allowFetch = !audioBuffering,
        )
    }
    val canvas = playerViewModel.canvasState.value
    // Read from the cache in this very frame when already looked up (the view model's state
    // only follows one frame later): the screen then opens on the Canvas, not on the cover.
    val knownCanvas = remember(displayedTrackId) { com.music.spotui.di.Graph.api.knownCanvas(displayedTrackId)?.getOrNull() }
    val canvasUrl = (if (canvas.trackId == displayedTrackId) canvas.url else knownCanvas).takeIf {
        canvasAllowed && displayedTrackId.isNotBlank()
    }
    // The cover stays until the Canvas has drawn its first frame: hiding it earlier showed
    // the bare background for a moment (a flash) between the cover and the clip.
    // Prepared beforehand by the mini player: the clip is shown from the first frame, no cover.
    var canvasShown by remember(canvasUrl) { mutableStateOf(canvasUrl != null && com.music.spotui.ui.components.CanvasPlayer.isReady(canvasUrl)) }
    var canvasFailed by remember(canvasUrl) { mutableStateOf(canvasUrl != null && com.music.spotui.ui.components.CanvasPlayer.isFailed(canvasUrl)) }
    // Cover to Canvas as one cross-fade: the clip (full screen) fades in while the cover fades
    // out and grows a little into it, instead of the background switching at once.
    val canvasOn = canvasUrl != null && canvasShown && !canvasFailed
    // The immersive view is the Canvas's, but a skip must not collapse it while the next clip
    // loads: it is left only once the new song is known to have no Canvas (lookup done with no
    // url, or Canvases off). A lookup that never answers gives up after a few seconds.
    LaunchedEffect(immersive, canvasUrl, canvasAllowed, displayedTrackId) {
        if (!immersive || canvasUrl != null || displayedTrackId.isBlank()) return@LaunchedEffect
        kotlinx.coroutines.withTimeoutOrNull(8000) {
            while (canvasAllowed && com.music.spotui.di.Graph.api.knownCanvas(displayedTrackId) == null) kotlinx.coroutines.delay(250)
        }
        immersive = false
    }
    // Opening on a clip that is already showing starts at the end of the fade (the only
    // time it is not played); every later change animates, so a skip never cuts it short.
    val canvasProgress = remember { androidx.compose.animation.core.Animatable(if (canvasOn) 1f else 0f) }
    // Keyed on the target alone: a new song with the same target leaves the running fade
    // alone, and a real change continues from where it is, over the part still to travel.
    LaunchedEffect(canvasOn) {
        val target = if (canvasOn) 1f else 0f
        val left = kotlin.math.abs(target - canvasProgress.value)
        if (left > 0f) canvasProgress.animateTo(
            target,
            androidx.compose.animation.core.tween((CANVAS_FADE_MS * left).toInt(), easing = androidx.compose.animation.core.FastOutSlowInEasing),
        )
    }
    // A tap on the Canvas no longer needs its own mode: the immersive view below handles both
    // cases (Canvas playing or plain cover), so the Canvas-only fade ("chrome") is gone.
    // Music video (YouTube, synced to the Spotify playback): looked up for every track
    // shown here, offered once its time map is known, shown in place of the artwork.
    val mv = com.music.spotui.video.MusicVideoController
    androidx.compose.runtime.DisposableEffect(mv) {
        mv.attachPlayerScreen()
        SongPlayer.refreshLikedIfStale()
        onDispose { mv.detachPlayerScreen() }
    }
    val ytVideoId = SongPlayer.currentYouTubeVideoId.value
    var mvSettledOnce by remember { mutableStateOf(false) }
    LaunchedEffect(actualTrackId, ytVideoId, songTitle, audioBuffering) {
        // Settings, "Music videos" off: no lookup, no button, no clip.
        if (!audioBuffering && com.music.spotui.data.preferences.MusicVideoPref.on) {
            if (ytVideoId.isNotBlank()) {
                val localUri = com.music.spotui.di.LocalPlayer.current()?.uri
                mv.prepareDirect(
                    trackId = "yt:$ytVideoId",
                    videoUrl = "https://www.youtube.com/watch?v=$ytVideoId",
                    title = songTitle,
                    artist = songSinger,
                    durationMs = SongPlayer.getDuration(),
                    autoEnable = com.music.spotui.video.YouTubeStreamPlayback.isVideoItem(localUri),
                )
            } else if (actualTrackId.isNotBlank()) {
                if (!mv.hasCached(actualTrackId) && mvSettledOnce) kotlinx.coroutines.delay(300L)
                mvSettledOnce = true
                mv.prepare(actualTrackId, songTitle, songSinger, SongPlayer.getDuration())
            }
        }
    }
    val remote = SongPlayer.activeDevice.value != null
    val readyVideo = mv.state.value as? com.music.spotui.video.MusicVideoController.State.Ready
    val videoMatchesTrack = if (ytVideoId.isNotBlank()) {
        readyVideo?.trackId == "yt:$ytVideoId"
    } else {
        displayedTrackId.isNotBlank() && actualTrackId == displayedTrackId && readyVideo?.trackId == actualTrackId
    }
    val videoReady = videoMatchesTrack && !remote && !audioBuffering && !com.music.spotui.data.DataSaver.active &&
            com.music.spotui.data.preferences.MusicVideoPref.on
    // Switching to mobile data with the data saver on stops a clip that is playing.
    LaunchedEffect(com.music.spotui.data.DataSaver.active) {
        if (com.music.spotui.data.DataSaver.active && mv.on.value) mv.setOn(false)
    }
    val videoOn = mv.on.value && videoMatchesTrack && !remote && com.music.spotui.data.preferences.MusicVideoPref.on
    // Canvas / clip players are built once the sheet has finished rising (then kept):
    // creating them in the first frame stalled it and the slide jumped.
    val settled by com.music.spotui.ui.navigation.LocalPageSettled.current
    var mediaReady by remember { mutableStateOf(false) }
    LaunchedEffect(settled) { if (settled) mediaReady = true }
    val carConnected by com.music.spotui.data.preferences.AndroidAutoPrefs.carConnected.collectAsStateWithLifecycle()
    val ytLiveStation = if (radioActive) com.music.spotui.radio.RadioPlayer.current()?.takeIf { it.isYouTubeLive } else null
    val ytLiveActive = ytLiveStation != null
    LaunchedEffect(carConnected) {
        if (carConnected && mediaMode != com.music.spotui.ui.components.NowPlayingMediaMode.ART) {
            mediaMode = com.music.spotui.ui.components.NowPlayingMediaMode.ART
            mv.setOn(false)
        }
        if (carConnected && com.music.spotui.radio.RadioPlayer.videoModeEnabled.value) {
            com.music.spotui.radio.RadioPlayer.videoModeEnabled.value = false
        }
    }
    val showYtLiveVideo = !carConnected && ytLiveActive && com.music.spotui.radio.RadioPlayer.videoModeEnabled.value && !showLyrics && !mv.fullscreen.value
    val showVideo = !carConnected && videoOn && mediaMode == com.music.spotui.ui.components.NowPlayingMediaMode.VIDEO && !showLyrics && !mv.fullscreen.value && mediaReady
    val showBehindVideo = !carConnected && !ytLiveActive && videoOn && mediaMode == com.music.spotui.ui.components.NowPlayingMediaMode.BEHIND && !showLyrics && !mv.fullscreen.value && mediaReady
    LaunchedEffect(songId, showVideo) {
        if (!showVideo && artworkPagerState.currentPage != 1) {
            artworkSwiped = false
            artworkPagerState.scrollToPage(1)
        }
    }
    // Buffer the clip as soon as it is known for the track on screen.
    LaunchedEffect(mv.state.value, remote, audioBuffering, displayedTrackId) { if (videoReady && !audioBuffering) mv.warm() }
    // Pulled down from the top, the player closes, like the back button (issue #4).
    val pullToClose = com.music.spotui.ui.components.rememberPullToDismiss(com.music.spotui.ui.navigation.PlayerSheet.open.value) { com.music.spotui.ui.navigation.PlayerSheet.close() }
    pullToClose.enabled = !showLyrics && !mv.fullscreen.value
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = Modifier
            .graphicsLayer { translationY = pullToClose.offset }
            .fillMaxSize()
            // Drawn, not composed: the colour moves every frame of a crossfade (and of a change),
            // and only this draw follows it.
            .drawBehind {
                // The tint follows the cover in BOTH modes: AMOLED used to be pure black, and the
                // colour was asked for anyway (that replaces the halo idea). The screen keeps its
                // gradient, the toggle still governs the rest of the app.
                // Official look: the cover's colour at the top, fading to near-black by the
                // bottom (still faintly tinted halfway), so white text stays readable.
                val top = blend?.let { androidx.compose.ui.graphics.lerp(outgoingBackdrop, backdropColor, it.progress()) } ?: backdropColor
                drawRect(Brush.verticalGradient(
                    0f to top,
                    0.55f to androidx.compose.ui.graphics.lerp(top, PLAYER_BASE, 0.40f),
                    0.80f to androidx.compose.ui.graphics.lerp(top, PLAYER_BASE, 0.78f),
                    1f to PLAYER_BASE,
                ))
            }
    ) {
        // The window's height (the inner constraints below shadow `maxHeight`) and the status
        // bar's, to size the page item itself: a LazyColumn item cannot ask for "parent minus x".
        val pageHeight = maxHeight
        val statusTop = androidx.compose.foundation.layout.WindowInsets.Companion.statusBars.asPaddingValues().calculateTopPadding()
        // The strip the lyrics card peeks into under the buttons is kept whether the song has lyrics
        // or not, an ad plays or the words are still loading: the controls never move with them
        // (reported: the controls sometimes at the bottom, on songs without lyrics; the page grew by
        // the strip when the lyrics were not found, late or not, and shrank again for the next song).
        // Without lyrics the strip stays empty (it was taken away for #85: their place came first).
        // Only the setting that hides the card gives the strip to the page.
        // The state is read here too, as the card sits below the page and is not composed to load it.
        val lyricsState = rememberLyricsState(viewModel<com.music.spotui.ui.viewmodel.LyricsViewModel>(), songTitle, songSinger, hold = outgoing != null)
        // A window under 640 dp tall (a small phone, a phone on its side): the fixed gaps of the
        // controls shrink and the lyrics card peeks in less, so the cover keeps a real size (it was
        // 124 dp on a 320 x 568 phone) and the Connect row is not cut off in landscape.
        val shortWindow = com.music.spotui.ui.components.windowSize().heightDp < SHORT_PLAYER_DP
        val lyricsPeek = if (!com.music.spotui.data.preferences.PlayerLyricsCardPref.shown) 0
            else if (shortWindow) SHORT_PLAYER_PEEK_DP else PLAYER_PEEK_DP
        val pillAboveTitle = canvasUrl != null && !videoOn && !canvasFailed
        if (showBehindVideo) {
            // Full-bleed Behind-screen video layer: audio remains solely on SongPlayer (no double audio).
            com.music.spotui.ui.components.VideoSurface(
                active = true,
                fitHeight = true,
                modifier = Modifier.fillMaxSize(),
            )
            com.music.spotui.ui.components.BehindVideoScrimOverlay(Modifier.fillMaxSize())
        } else if (canvasUrl != null && !videoOn && !canvasFailed) {
            CanvasVideo(
                url = canvasUrl,
                onFirstFrame = { canvasShown = true },
                onError = { canvasFailed = true; canvasShown = false },
                playing = songPlayingState && !showLyrics && !audioBuffering,
                // Read in the layer: the fade then changes the alpha only, without recomposing
                // the whole player for each of its frames.
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = canvasProgress.value },
            )
            // Darker only at the top header and behind the bottom controls, leaving the middle Canvas open.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // Lighter dim in the immersive view: the clip is the page there, only the
                    // compact strip needs something to sit on.
                    .graphicsLayer { alpha = canvasProgress.value * if (immersive) 0.35f else 1f }
                    .background(
                        Brush.verticalGradient(
                            0.00f to Color.Black.copy(alpha = 0.45f),
                            0.16f to Color.Transparent,
                            0.52f to Color.Transparent,
                            0.70f to Color.Black.copy(alpha = 0.50f),
                            0.88f to Color.Black.copy(alpha = 0.80f),
                            1.00f to Color.Black.copy(alpha = 0.90f),
                        )
                    )
            )
        }
        // The content comes in after the sheet's background (see PlayerOverlay).
        val reveal = com.music.spotui.ui.navigation.LocalPlayerReveal.current
        val revealShift = with(androidx.compose.ui.platform.LocalDensity.current) { 24.dp.toPx() }
        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { val r = reveal(); alpha = r; translationY = (1f - r) * revealShift }
                // An AutoMix mix: the player draws in with it, springs back after it, and a wave leaves the cover.
                .mixSqueeze(mixPulse)
                .mixWave(mixPulse, Color.White, androidx.compose.ui.geometry.Offset(0.5f, 0.3f))
                .nestedScroll(pullToClose.connection)
                .statusBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
        item {
        // Sized from the real space (foldables, tablets), not the screen: wide windows centre
        // the content in a capped column and the cover fits both the width and the height.
        androidx.compose.foundation.layout.BoxWithConstraints(
            modifier = (if (immersive) Modifier.fillParentMaxHeight()
                // The page stops short of the screen's bottom so the lyrics card peeks in under
                // the buttons, as in the official app (scroll to open it).
                else Modifier.height(
                    (pageHeight - statusTop - lyricsPeek.dp).coerceAtLeast(300.dp)
                )).fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
        // Large windows wider than tall (tablets, foldables, DeX) and large portrait tablets: the
        // cover on the left, the title and controls on the right, each in a capped half.
        // A phone on its side too: in one column the controls had no height left and the
        // previous / next buttons were cut off (reported). Never a phone held upright, whatever
        // this box measures for a moment (WindowSize.portraitPhone).
        val twoPane = !immersive && com.music.spotui.ui.components.windowSize().playerSideBySide(maxWidth, maxHeight, minWidth = 600.dp)
        // One column is capped too: on a foldable or a portrait tablet the cover grew to 750 dp
        // and shuffle and repeat sat 730 dp apart. Phones are narrower than the cap.
        val contentWidth = if (twoPane) ((maxWidth - 72.dp) / 2).coerceIn(0.dp, 560.dp)
            else maxWidth.coerceAtMost(520.dp)
        // Immersive: the artwork takes the whole height instead of leaving room for controls.
        val screenHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp
        val topBar: @Composable () -> Unit = {
            // Immersive mode has no top bar: only the artwork and the compact strip remain.
            if (!immersive) {
                PlayerTopBar(
                    navController,
                    onMenuClick = { showMenu = true },
                    np = np,
                    fallbackName = playerViewModel.currentSongAlbum.value,
                )
                // Official: the cover starts closer to the header.
                Spacer(modifier = Modifier.height(if (shortWindow) 4.dp else 14.dp))
            }
        }
        val mediaArea: @Composable (Modifier, Alignment) -> Unit = { mediaModifier, mediaAlignment ->
            // Media area: the artwork (swipe to change track), the Canvas behind it.
            // Square, but never taller than what the controls leave (foldables, landscape-ish
            // screens): otherwise play / pause ends up under the lyrics card.
            // A clear upward drag on the artwork opens the lyrics (observed on the initial pass,
            // never consumed, so the pager and the pull-to-close keep working).
            // The media slot takes whatever height the controls below leave (they are measured
            // first, so they are never squeezed): the Connect row always stays above the lyrics
            // peek, with or without Canvas, on short screens too. The art shrinks, the
            // controls do not; on tall screens the slot's spare height sits under the art.
            androidx.compose.foundation.layout.BoxWithConstraints(
                modifier = mediaModifier,
                contentAlignment = mediaAlignment,
            ) {
            val artSide = if (immersive) screenHeight
                else minOf(contentWidth, maxHeight).coerceAtLeast(0.dp)
            // The cover: the width less its 24dp margins, or all the height when that is shorter.
            // The margins used to be taken off the height-bound side too, a cover 48dp smaller
            // than the room it had on most phones (reported: it looks small).
            val coverInset = ((artSide - minOf(contentWidth - 48.dp, maxHeight)) / 2).coerceAtLeast(0.dp)
            Box(modifier = Modifier.size(artSide).pointerInput(immersive, showVideo, canvasOn, radioActive) {
                detectTapGestures(onTap = {
                    when {
                        !showVideo && canvasOn -> immersive = !immersive
                        !showVideo && !radioActive -> creditsFlipped = !creditsFlipped
                    }
                })
            }.pointerInput(Unit) {
                val threshold = 80.dp.toPx()
                // A deliberate flick, judged on release: an upward drag that crosses the threshold in
                // under [maxMs]. Reported bug: scrolling up through the player opened the lyrics —
                // that gesture crosses a distance threshold too, but never that fast, so distance
                // alone was not a gesture.
                val maxMs = 350L
                while (true) awaitPointerEventScope {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    var dx = 0f
                    var dy = 0f
                    while (true) {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        val d = change.positionChange()
                        dx += d.x; dy += d.y
                        if (!change.pressed) {
                            val quick = change.uptimeMillis - down.uptimeMillis <= maxMs
                            if (quick && com.music.spotui.radio.RadioPlayer.current() == null && -dy > threshold && -dy > kotlin.math.abs(dx) * 2f) showLyrics = true
                            break
                        }
                    }
                }
            }) {
            if (showYtLiveVideo) Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize(),
            ) {
                // Single-player live broadcast surface: reuses LocalPlayer's active ExoPlayer (zero double audio).
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { ctx ->
                        androidx.media3.ui.PlayerView(ctx).apply {
                            useController = false
                            setShowBuffering(androidx.media3.ui.PlayerView.SHOW_BUFFERING_NEVER)
                            setArtworkDisplayMode(androidx.media3.ui.PlayerView.ARTWORK_DISPLAY_MODE_OFF)
                            resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                            com.music.spotui.di.LocalPlayer.bindVideoView(this)
                        }
                    },
                    update = { view ->
                        com.music.spotui.di.LocalPlayer.bindVideoView(view)
                    },
                    onRelease = { view ->
                        com.music.spotui.di.LocalPlayer.unbindVideoView(view)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black),
                )
            } else if (showVideo) Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize(),
            ) {
                // The full-screen button in the clip's corner: under it, it overlapped the pills.
                Box {
                    com.music.spotui.ui.components.VideoSurface(onTap = { mv.fullscreen.value = true })
                    if (!immersive) com.music.spotui.ui.components.VideoFullscreenButton(Modifier.align(Alignment.BottomEnd))
                }
            } else androidx.compose.runtime.key("artwork") {
            HorizontalPager(
                state = artworkPagerState,
                // Immersive: the artwork fills the screen instead of sitting in a square.
                modifier = if (immersive) Modifier.fillMaxSize()
                    else Modifier.fillMaxWidth().aspectRatio(1f),
                // A Live Radio station is a "queue" of one with nothing to swipe to: without this the
                // artwork could be dragged onto a page falling back to the very same cover.
                // (Read again each time np changes, which a station starting does.)
                userScrollEnabled = com.music.spotui.radio.RadioPlayer.current() == null,
            ) { page ->
                val cover = when (page) {
                    0 -> np.prev?.coverUri
                    2 -> np.next?.coverUri
                    else -> null
                } ?: songCoverUri
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    val coverMode = com.music.spotui.data.preferences.CoverAnimationPref.mode
                    val songAlbum = playerViewModel.currentSongAlbum.value
                    val wifiBlocked = com.music.spotui.data.DataSaver.metered && com.music.spotui.data.preferences.isCanvasWifiOnly(context)
                    var appleVideoUrl by remember(songId, songTitle, songSinger, songAlbum, coverMode) {
                        mutableStateOf(
                            if (page == 1 && coverMode == com.music.spotui.data.preferences.CoverAnimationPref.Mode.APPLE_ANIMATED &&
                                songTitle.isNotBlank() && songSinger.isNotBlank()
                            ) com.music.spotui.data.api.AppleAnimatedArtwork.cached(songTitle, songSinger, songAlbum)?.second
                            else null,
                        )
                    }
                    var appleSettledOnce by remember { mutableStateOf(false) }
                    LaunchedEffect(coverMode, songId, songTitle, songSinger, songAlbum, energy.policy.lowPower, canvasOn, adPlaying, wifiBlocked) {
                        if (page != 1 || coverMode != com.music.spotui.data.preferences.CoverAnimationPref.Mode.APPLE_ANIMATED ||
                            adPlaying || canvasOn || energy.policy.lowPower || wifiBlocked ||
                            songTitle.isBlank() || songSinger.isBlank()
                        ) {
                            appleVideoUrl = null
                            return@LaunchedEffect
                        }
                        val cachedHit = com.music.spotui.data.api.AppleAnimatedArtwork.cached(songTitle, songSinger, songAlbum)
                        if (cachedHit != null) {
                            appleSettledOnce = true
                            appleVideoUrl = cachedHit.second
                            return@LaunchedEffect
                        }
                        if (appleSettledOnce) kotlinx.coroutines.delay(280L)
                        appleSettledOnce = true
                        appleVideoUrl = com.music.spotui.data.api.AppleAnimatedArtwork.resolve(songTitle, songSinger, songAlbum)
                    }
                    var animatedCoverShown by remember(appleVideoUrl) {
                        mutableStateOf(appleVideoUrl != null && com.music.spotui.ui.components.AnimatedCoverPlayer.isReady(appleVideoUrl!!))
                    }
                    var animatedCoverFailed by remember(appleVideoUrl) {
                        mutableStateOf(appleVideoUrl != null && com.music.spotui.ui.components.AnimatedCoverPlayer.isFailed(appleVideoUrl!!))
                    }
                    val coverBoxMod = if (immersive) Modifier.fillMaxSize().clipToBounds()
                        // Normal layout keeps the inset, rounded cover.
                        else Modifier.padding(horizontal = coverInset).aspectRatio(1f).clip(RoundedCornerShape(8.dp))
                    val showAppleVideo = page == 1 &&
                        coverMode == com.music.spotui.data.preferences.CoverAnimationPref.Mode.APPLE_ANIMATED &&
                        appleVideoUrl != null && !animatedCoverFailed &&
                        !canvasOn && !showLyrics && !adPlaying && !energy.policy.lowPower && !wifiBlocked
                    val layerGraphics: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {
                        val shown = 1f - canvasProgress.value
                        val rewindFrac = if (page == 1) classicSlideX.value else 0f
                        alpha = shown
                        translationX = rewindFrac * size.width
                        val beat = if (page == 1) 1f + 0.025f * (mixPulse?.level() ?: 0f) else 1f
                        val grow = (1f + (1f - shown) * 0.06f) * beat
                        scaleX = grow; scaleY = grow
                    }
                    val largeCover = app.myspoti.host.android.Covers.large(cover)
                    if (page != 1) {
                        GlideImage(
                            modifier = coverBoxMod.graphicsLayer(layerGraphics),
                            model = largeCover,
                            contentScale = ContentScale.Crop,
                            contentDescription = "",
                        )
                    } else {
                        val frame = songId to largeCover
                        val (slideDir, suppress) = remember(frame) {
                            val prev = coverNavTracker.lastFrame
                            coverNavTracker.lastFrame = frame
                            if (prev == null || prev == frame) {
                                0 to false
                            } else {
                                val sup = coverNavTracker.suppressNext
                                val dir = if (!sup && android.os.SystemClock.elapsedRealtime() <= coverNavTracker.pendingUntilMs) coverNavTracker.pendingDir else 0
                                coverNavTracker.suppressNext = false
                                coverNavTracker.pendingDir = 0
                                dir to sup
                            }
                        }
                        AnimatedContent(
                            targetState = frame,
                            modifier = coverBoxMod.graphicsLayer(layerGraphics),
                            transitionSpec = {
                                when {
                                    suppress -> EnterTransition.None togetherWith ExitTransition.None
                                    slideDir != 0 -> {
                                        val enterSign = -slideDir
                                        val slideSpec = tween<androidx.compose.ui.unit.IntOffset>(260, easing = FastOutSlowInEasing)
                                        val fadeSpec = tween<Float>(200, easing = FastOutSlowInEasing)
                                        (slideInHorizontally(slideSpec) { w -> (w * 0.85f * enterSign).toInt() } + fadeIn(fadeSpec))
                                            .togetherWith(slideOutHorizontally(slideSpec) { w -> (-w * 0.85f * enterSign).toInt() } + fadeOut(fadeSpec))
                                    }
                                    else -> (fadeIn(tween(240, easing = FastOutSlowInEasing)) + scaleIn(initialScale = 0.96f, animationSpec = tween(240, easing = FastOutSlowInEasing)))
                                        .togetherWith(fadeOut(tween(180, easing = FastOutSlowInEasing)))
                                }.using(SizeTransform(clip = false))
                            },
                            label = "artwork_transition",
                        ) { animFrame ->
                            Box(Modifier.fillMaxSize()) {
                                val activeAnim = animFrame == frame
                                GlideImage(
                                    modifier = Modifier.fillMaxSize(),
                                    model = animFrame.second,
                                    contentScale = ContentScale.Crop,
                                    contentDescription = "",
                                )
                                if (activeAnim && showAppleVideo) {
                                    val videoUrl = appleVideoUrl!!
                                    com.music.spotui.ui.components.AnimatedCoverVideo(
                                        url = videoUrl,
                                        playing = songPlayingState && !audioBuffering,
                                        onFirstFrame = { animatedCoverShown = true },
                                        onError = { animatedCoverFailed = true },
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer { alpha = if (animatedCoverShown) 1f else 0f },
                                    )
                                }
                            }
                        }
                    }
                    // The song a crossfade fades out, dissolving into this one.
                    if (page == 1) com.music.spotui.ui.components.SongBlendCover(
                        blend,
                        coverBoxMod
                            .graphicsLayer { alpha = 1f - canvasProgress.value }
                            .mixBeat(mixPulse),
                    )
                }
            }
            }
            // Tap-to-flip Tidal-style inline hyperlinked credits overlay over album artwork.
            if (!immersive && !showVideo && !radioActive) {
                com.music.spotui.ui.components.InlineCreditsOverlay(
                    visible = creditsFlipped,
                    trackId = displayedTrackId,
                    artist = outgoing?.artist ?: songSinger,
                    onPersonTap = { person ->
                        creditsFlipped = false
                        com.music.spotui.ui.viewmodel.SearchViewModel.requestQuery(person)
                        com.music.spotui.ui.navigation.PlayerSheet.close()
                        navController.navigate(Routes.Search.route) { launchSingleTop = true }
                    },
                    onClose = { creditsFlipped = false },
                    modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp),
                )
            }
            // 2-mode Art | Video switcher for YouTube 24/7 Live Stations (no Behind muted-sync on single live stream).
            if (!immersive && ytLiveActive && !carConnected) {
                val ytVideoOn = com.music.spotui.radio.RadioPlayer.videoModeEnabled.value
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 28.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(3.dp),
                ) {
                    listOf(false to R.string.aa_yt_live_mode_art, true to R.string.aa_yt_live_mode_video).forEach { (isVid, labelRes) ->
                        val selected = ytVideoOn == isVid
                        Text(
                            text = stringResource(labelRes),
                            color = if (selected) Color.Black else Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) Color.White else Color.Transparent)
                                .clickable { com.music.spotui.radio.RadioPlayer.videoModeEnabled.value = isVid }
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }
            } else if (!immersive && (videoReady || videoOn) && !pillAboveTitle) {
                com.music.spotui.ui.components.MediaModeSwitcher(
                    mode = mediaMode,
                    onSelect = { next ->
                        mediaMode = next
                        mv.setOn(next != com.music.spotui.ui.components.NowPlayingMediaMode.ART)
                    },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
                )
            }
            }
            }
        }
        val controls: @Composable ColumnScope.() -> Unit = {
            val pillIn by androidx.compose.animation.core.animateFloatAsState(
                if (!immersive && (videoReady || videoOn)) 1f else 0f, tween(250), label = "pillIn",
            )
            val showLyricsStrip = !immersive && !canvasOn && com.music.spotui.data.preferences.PlayerLyricsCardPref.shown && !adPlaying
            if (!immersive && showBehindVideo) {
                com.music.spotui.ui.components.BehindVideoScrimBar()
            }
            if (!immersive && pillAboveTitle && pillIn > 0f) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(bottom = if (shortWindow) 4.dp else 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    com.music.spotui.ui.components.MediaModeSwitcher(
                        mode = mediaMode,
                        onSelect = { next ->
                            mediaMode = next
                            mv.setOn(next != com.music.spotui.ui.components.NowPlayingMediaMode.ART)
                        },
                        modifier = Modifier.graphicsLayer { alpha = pillIn; val k = 0.85f + 0.15f * pillIn; scaleX = k; scaleY = k },
                    )
                }
            }

            // Immersive mode keeps none of this: the compact strip at the bottom of
            // the screen replaces the title block and every control.
            if (showLyricsStrip) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 24.dp,
                            end = 24.dp,
                            top = 0.dp,
                            bottom = if (shortWindow) 10.dp else 22.dp,
                        ),
                ) {
                    CurrentLyricLine(
                        lyricsState = lyricsState,
                        playing = songPlayingState && !audioBuffering,
                        position = { blend?.takeIf { outgoing != null }?.positionMs() ?: mv.position() },
                        onOpenLyrics = { if (!radioActive) showLyrics = true },
                        modifier = Modifier.fillMaxWidth(),
                        visible = !showLyrics,
                    )
                }
            } else if (!immersive && !(pillAboveTitle && pillIn > 0f)) {
                Spacer(modifier = Modifier.height(if (canvasOn) 6.dp else if (shortWindow) 12.dp else 28.dp))
            }

            if (!immersive) {
                PlayerInfo(
                    songTitle = outgoing?.title ?: songTitle,
                    songSinger = outgoing?.artist ?: songSinger,
                    wordsAlpha = { blend?.wordsAlpha() ?: 1f },
                    explicit = outgoing == null && (np.explicit || currentTrack?.explicit == true),
                    liked = com.music.spotui.radio.RadioPlayer.likedOr(isLiked.value),
                    onLikeClick = { playerViewModel.updateLikeState(!com.music.spotui.radio.RadioPlayer.likedOr(isLiked.value)) },
                    likeSong = { nowPlayingSong(playerViewModel) },
                    adPlaying = adPlaying,
                    coverUri = outgoing?.coverUri ?: songCoverUri,
                    showMiniCover = canvasOn,
                    onTitleClick = { openNowPlayingAlbum(playerViewModel, songSinger, titleScope) { navController.navigate(it) } },
                    onArtistClick = {
                        playerViewModel.goToArtist(SongPlayer.currentTrackId, songSinger) { route ->
                            navController.navigate(route)
                        }
                    },
                    // One tap per artist: each name opens that artist, not the choice.
                    artistCredit = com.music.spotui.ui.components.rememberArtistCredit(displayedTrackId, outgoing?.artist ?: songSinger, Color.White.copy(alpha = 0.7f)) { a ->
                        navController.navigate(com.music.spotui.ui.components.ArtistChooser.routeOf(a))
                    },
                )
                // Compact tappable Source / Quality chip (+ independent Audiobook/Podcast speed chip).
                // Hidden only on ultra-short passing windows so Play/Pause never clips off-screen.
                if (!adPlaying && !shortWindow) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .padding(top = 6.dp),
                    ) {
                        com.music.spotui.ui.components.SourceQualityChip(onClick = { showSourceSheet = true })
                        if (isAudiobookNow || isPodcastNow) {
                            com.music.spotui.ui.components.SpokenSpeedChip(isAudiobook = isAudiobookNow)
                        }
                    }
                }

                // Seek bar: follows the finger while dragging, seeks once on release.
                var isDragging by remember { mutableStateOf(false) }
                var dragValue by remember { mutableStateOf(0f) }
                // The outgoing song's times until half way through a crossfade, as its words.
                val duration = outgoing?.durationMs ?: mv.duration()
                val outgoingAt = blend?.takeIf { outgoing != null }
                SpotifySeekBar(
                    fraction = {
                        frame.value // redraw each frame
                        if (isDragging) dragValue else {
                            val d = if (outgoingAt != null) duration else mv.duration()
                            val at = outgoingAt?.positionMs() ?: mv.position()
                            if (d > 0) (at.toFloat() / d).coerceIn(0f, 1f) else 0f
                        }
                    },
                    onDrag = { isDragging = true; dragValue = it },
                    onRelease = {
                        val target = (dragValue * mv.duration()).toLong()
                        mv.seekTo(target)
                        isDragging = false
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(top = if (shortWindow) 6.dp else 11.dp),
                )
                PlayerTimeLabels(Modifier.padding(horizontal = 24.dp)) {
                    ElapsedLabel(songPlayingState, if (isDragging) (dragValue * duration).toLong() else null,
                        position = outgoingAt?.let { o -> { o.positionMs() } } ?: mv::position) {
                        playerViewModel.formatDuration(it)
                    }
                    Text(
                        text = playerViewModel.formatDuration(duration.coerceAtLeast(0)),
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 13.sp,
                        lineHeight = 14.sp,
                        style = androidx.compose.material3.LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                    )
                }

                com.music.spotui.ui.components.PlaybackSpeedNote(Color.White.copy(alpha = 0.8f), com.music.spotui.ui.theme.AppAccent,
                    Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp))
                if (radioActive) {
                    val rStatus = com.music.spotui.radio.RadioPlayer.streamStatus.value
                    val rErr = com.music.spotui.radio.RadioPlayer.streamErrorMessage.value
                    if (rStatus == com.music.spotui.radio.RadioPlayer.StreamStatus.ENDED ||
                        rStatus == com.music.spotui.radio.RadioPlayer.StreamStatus.ERROR ||
                        rStatus == com.music.spotui.radio.RadioPlayer.StreamStatus.RECONNECTING ||
                        rStatus == com.music.spotui.radio.RadioPlayer.StreamStatus.CONNECTING
                    ) {
                        val isFail = rStatus == com.music.spotui.radio.RadioPlayer.StreamStatus.ENDED ||
                            rStatus == com.music.spotui.radio.RadioPlayer.StreamStatus.ERROR
                        val label = when (rStatus) {
                            com.music.spotui.radio.RadioPlayer.StreamStatus.ENDED -> rErr.ifBlank { stringResource(R.string.aa_yt_live_status_ended) }
                            com.music.spotui.radio.RadioPlayer.StreamStatus.ERROR -> rErr.ifBlank { stringResource(R.string.aa_radio_status_error) }
                            com.music.spotui.radio.RadioPlayer.StreamStatus.RECONNECTING -> stringResource(R.string.aa_radio_status_reconnecting)
                            else -> stringResource(R.string.aa_radio_status_connecting)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp),
                        ) {
                            Text(label, color = if (isFail) Color(0xFFF15E6C) else com.music.spotui.ui.theme.AppAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            if (isFail) {
                                Text(
                                    stringResource(R.string.aa_yt_live_retry),
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.White.copy(alpha = 0.18f))
                                        .clickable { com.music.spotui.radio.RadioPlayer.retryCurrent() }
                                        .padding(horizontal = 10.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
                PlayerFull(
                    songPlayingState,
                    playerViewModel,
                    context,
                    shuffle,
                    repeat,
                    queueSongs,
                    compact = shortWindow,
                    radioActive = radioActive,
                    onStepAnim = classicStepAnim,
                )

                PlayerConnectRow(
                    context = context,
                    title = songTitle,
                    artist = songSinger,
                    coverUri = songCoverUri,
                    onDevices = { showDevices = true },
                    onQueue = { showQueue = true },
                    queueEnabled = !radioActive,
                )
                // Buttons from extensions (player.buttons), under the player's own controls.
                val extTrack = androidx.compose.runtime.remember(songTitle, songSinger) { com.music.spotui.extensions.Extensions.currentTrack() }
                com.music.spotui.extensions.MirrorIndicator()
                com.music.spotui.extensions.ExtensionPlayerButtons(extTrack)
                // 8dp card margin + the Connect row's lower half (24 dp) + this = the official 37dp
                // from the row's centre to the card.
                Spacer(modifier = Modifier.height(4.dp))
            }
        }
        if (twoPane) Column(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.width(contentWidth * 2 + 72.dp)) { Column { topBar() } }
            Row(
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(72.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                mediaArea(Modifier.width(contentWidth).fillMaxHeight(), Alignment.Center)
                // Scrolls when the window is lower than the controls (a phone on its side): never cut off.
                Column(Modifier.width(contentWidth).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) { controls() }
            }
        } else Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(contentWidth)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            topBar()
            mediaArea(if (immersive) Modifier else Modifier.fillMaxWidth().weight(1f), Alignment.Center)
            controls()
        }
        }
        }
        // The lyrics card belongs to the scrolled layout; in immersive mode the list holds the
        // artwork only, so a swipe there cannot pull a card up under the compact strip.
        // T4: no lyrics card during an ad break — the song it belongs to is not what plays. No item
        // at all without lyrics: an empty one at the very foot of a page as tall as the window was
        // laid out again at each frame of a held swipe, and the player shook (#192).
        if (!immersive && lyricsState is com.music.spotui.ui.viewmodel.LyricsViewModel.State.Loaded &&
            !audioBuffering && !adPlaying && com.music.spotui.data.preferences.PlayerLyricsCardPref.shown) item {
            InlineLyrics(
                title = songTitle,
                artist = songSinger,
                album = playerViewModel.currentSongAlbum.value,
                accentColor = dominentColor,
                onExpand = { if (!radioActive) showLyrics = true },
            )
        }
        if (!immersive && !adPlaying && !radioActive && songTitle.isNotBlank()) item(key = "aa-info-cards") {
            com.music.spotui.ui.components.NowPlayingInfoCards(
                trackId = displayedTrackId,
                title = songTitle,
                artist = songSinger,
                album = playerViewModel.currentSongAlbum.value,
                durationMs = mv.duration(),
                onCreditTap = { person ->
                    com.music.spotui.ui.viewmodel.SearchViewModel.requestQuery(person)
                    com.music.spotui.ui.navigation.PlayerSheet.close()
                    navController.navigate(Routes.Search.route) { launchSingleTop = true }
                },
            )
        }
        }
        // Immersive: one compact strip at the bottom of the full-bleed artwork, the official
        // app's collapsed layout. It swallows taps, so only the artwork leaves the mode.
        if (immersive) {
            var immersiveSavedIn by remember { mutableStateOf<SongsModel?>(null) }
            immersiveSavedIn?.let { s ->
                com.music.spotui.ui.components.SavedInSheet(song = s, context = context, onDismiss = { immersiveSavedIn = null })
            }
            val currentLiked = com.music.spotui.radio.RadioPlayer.likedOr(isLiked.value)
            ImmersiveStrip(
                modifier = Modifier.align(Alignment.BottomCenter),
                coverUri = songCoverUri,
                title = songTitle,
                artists = songSinger,
                liked = currentLiked,
                onLike = {
                    val wasLiked = currentLiked
                    playerViewModel.updateLikeState(!wasLiked)
                    if (!radioActive) {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(if (wasLiked) R.string.snackbar_removed_from_liked_songs else R.string.snackbar_added_to_liked_songs),
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                onLongLike = if (!radioActive && SongPlayer.canLike) {
                    {
                        com.music.spotui.di.Haptics.confirm()
                        immersiveSavedIn = nowPlayingSong(playerViewModel)
                    }
                } else null,
                fraction = {
                    frame.value // redraw each frame
                    val d = mv.duration()
                    if (d > 0) (mv.position().toFloat() / d).coerceIn(0f, 1f) else 0f
                },
            )
        }

        // Container transform out of / back into the inline card (slide-up when it is not on screen).
        com.music.spotui.ui.screens.LyricsOverlay(
            visible = showLyrics,
            title = songTitle,
            artist = songSinger,
            album = playerViewModel.currentSongAlbum.value,
            accentColor = dominentColor,
            onClose = { showLyrics = false },
        )
        // Full-screen clip: the video over everything, turned sideways, with its own controls.
        if (videoOn && mv.fullscreen.value) VideoFullscreen()
    }
}

/**
 * The immersive player's single control strip (official app): cover, title, artists, like
 * and a thin progress line. No transport row, no timestamps, no Connect/Share/Queue — those
 * disappear with the rest of the player when the artwork is tapped.
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun ImmersiveStrip(
    modifier: Modifier = Modifier,
    coverUri: String,
    title: String,
    artists: String,
    liked: Boolean,
    onLike: () -> Unit,
    onLongLike: (() -> Unit)? = null,
    fraction: () -> Float,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            // Swallows taps: the strip is not the artwork, so hitting it must not close the
            // mode (its own like button still works).
            .pointerInput(Unit) { detectTapGestures(onTap = {}) }
            .background(
                // Scrim only under the strip: the artwork above stays untouched.
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)))
            )
            // After the background, so the scrim runs down behind the navigation bar too.
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlideImage(
                model = coverUri,
                contentDescription = "",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(4.dp)),
            )
            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.titleMarquee(iterations = 1),
                )
                if (artists.isNotBlank()) Text(
                    text = artists,
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.titleMarquee(iterations = 1),
                )
            }
            LikeButton(liked = liked, size = 26.dp, onLongClick = onLongLike, onClick = onLike)
        }
        Spacer(modifier = Modifier.height(10.dp))
        // Read in the draw phase, so the line follows playback without recomposing.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .clip(RoundedCornerShape(1.dp))
                .graphicsLayer()
                .drawBehind {
                    drawRect(Color.White.copy(alpha = 0.3f))
                    val played = fraction().coerceIn(0f, 1f)
                    drawRect(
                        color = Color.White,
                        size = androidx.compose.ui.geometry.Size(size.width * played, size.height),
                    )
                },
        )
    }
}

/** The clip filling the screen, landscape while it shows; back or the exit button leaves. */
@Composable
private fun VideoFullscreen() {
    val activity = androidx.activity.compose.LocalActivity.current
    androidx.compose.runtime.DisposableEffect(activity) {
        val before = activity?.requestedOrientation
        activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val window = activity?.window
        val bars = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, it.decorView) }
        bars?.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        onDispose {
            bars?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = before ?: android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        com.music.spotui.ui.components.VideoSurface(fitHeight = true)
        com.music.spotui.ui.components.VideoFullscreenOverlay()
    }
}









/** B26: the list the music plays from — the page's own label, else the name the app knows
 *  (the list the play started from), else the album's name. */
private fun contextDisplayName(np: SongPlayer.NowPlaying, fallbackName: String): String =
    np.contextName.ifBlank { SongPlayer.knownContextName(np.contextUri) }.ifBlank { fallbackName }

/** The list name both the header and the queue sheet show (B26). */
private fun playerContextName(playerViewModel: PlayerViewModel): String =
    contextDisplayName(SongPlayer.nowPlaying.value, playerViewModel.currentSongAlbum.value)

/** "Lecture à partir de <type>" + context name, or the queue (like the official app). */
@Composable
private fun playingFromLabels(np: SongPlayer.NowPlaying, fallbackName: String): Pair<String, String> {
    if (np.provider == "queue") return stringResource(R.string.context_type_description_play_queue) to ""
    val type = np.contextUri.split(":").getOrNull(1).orEmpty()
    val name = contextDisplayName(np, fallbackName)
    return when {
        isLikedContext(np.contextUri) -> stringResource(R.string.context_type_description_collection_your_library) to stringResource(R.string.collection_liked_songs_title)
        com.music.spotui.video.YouTubeStreamPlayback.isTrackStationUri(np.contextUri) -> stringResource(R.string.youtube_radio_playing_from) to name
        np.contextUri.startsWith(com.music.spotui.video.YouTubeStreamPlayback.STATION_CONTEXT_PREFIX) -> stringResource(R.string.youtube_station_playing_from) to name
        type == "playlist" -> stringResource(R.string.context_type_description_playlist) to name
        type == "album" -> stringResource(R.string.context_type_description_album) to name
        type == "artist" -> stringResource(R.string.context_type_description_artist) to name
        type == "show" -> stringResource(R.string.context_type_description_show) to name
        type == "search" -> stringResource(R.string.context_type_description_search) to name
        else -> stringResource(R.string.default_notification_channel_name) to name
    }
}

/** Spotify's uri of the user's Liked Songs: spotify:collection:tracks, or the older spotify:user:<name>:collection (by one artist: ...:artist:<id>). */
private val LIKED_CONTEXT = Regex("spotify:(collection(:tracks)?|user:[^:]+:collection(:artist:[^:]+)?)")

/** Only Liked Songs itself, not another collection (episodes) nor a radio that mentions one. */
private fun isLikedContext(uri: String) = LIKED_CONTEXT.matches(uri)

/**
 * Route of the page the music is playing from (playlist, album, artist, liked); null when there
 * is none to open. A radio (spotify:station:...) has no page of its own: it never falls back to
 * Liked Songs.
 */
private fun contextRoute(np: SongPlayer.NowPlaying): String? {
    val parts = np.contextUri.split(":")
    val id = parts.getOrNull(2).orEmpty()
    // B26: opening that page again must carry the name the header shows.
    val name = contextDisplayName(np, "")
    return when {
        isLikedContext(np.contextUri) -> Routes.Liked.route
        parts.getOrNull(1) == "station" -> null
        // The older form of a playlist's uri: spotify:user:<name>:playlist:<id>.
        parts.getOrNull(1) == "user" && parts.getOrNull(3) == "playlist" && parts.getOrNull(4).orEmpty().isNotBlank() ->
            com.music.spotui.ui.navigation.playlistRoute(parts[4], name)
        parts.getOrNull(1) == "playlist" && id.isNotBlank() -> com.music.spotui.ui.navigation.playlistRoute(id, name)
        parts.getOrNull(1) == "album" && id.isNotBlank() -> albumRoute(name, "", id)
        parts.getOrNull(1) == "artist" && id.isNotBlank() -> com.music.spotui.ui.navigation.artistRoute(name, id)
        else -> null
    }
}

@Composable
fun PlayerTopBar(
    navController: NavController,
    onMenuClick: () -> Unit,
    np: SongPlayer.NowPlaying,
    fallbackName: String = "",
) {
    val (line1, line2) = playingFromLabels(np, fallbackName)
    val route = contextRoute(np)
    // Close and More answer in 48 dp squares around their glyphs (26 and 24 dp were hard to hit);
    // the paddings give back the difference, so the glyphs sit where they did (20 dp from the edges).
    Row(verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier
            .fillMaxWidth()
            .padding(start = 9.dp, end = 8.dp, top = 2.5.dp, bottom = 2.5.dp)
    ) {
        Icon(modifier = Modifier
            .size(com.music.spotui.ui.components.MinTouch)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                       com.music.spotui.ui.navigation.PlayerSheet.close()
            }
            .wrapContentSize()
            .size(26.dp),
            // Official chevron: wide and thin (the old drawable was a short, heavy one).
            imageVector = PlayerIcons.chevronDown,
            tint = Color.White,
            contentDescription = stringResource(R.string.a11y_close_player))

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .weight(1f)
                .padding(start = 1.dp)
                .clickable(
                    enabled = route != null,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { route?.let { navController.navigate(it) } },
        ) {
            Text(
                text = line1,
                color = Color.White,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            if (line2.isNotBlank()) Text(
                text = line2,
                color = Color.White,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.titleMarquee(iterations = 3),
            )
        }
        Icon(
            imageVector = Icons.Default.MoreVert,
            tint = Color.White,
            modifier = Modifier
                .size(com.music.spotui.ui.components.MinTouch)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onMenuClick() }
                .wrapContentSize()
                .size(24.dp),
            contentDescription = stringResource(R.string.content_description_context_menu))
    }
}

/** Small grey "E" badge for explicit tracks. */
@Composable
fun ExplicitBadge(modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(16.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(Color.White.copy(alpha = 0.65f)),
    ) {
        // No font padding + trimmed line height so the "E" sits dead centre.
        Text(
            stringResource(R.string.explicit_badge),
            color = Color.Black,
            fontWeight = FontWeight.Bold,
            style = androidx.compose.ui.text.TextStyle(
                fontFamily = com.music.spotui.ui.theme.AppSans,
                fontSize = 10.sp,
                lineHeight = 10.sp,
                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                    alignment = androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                    trim = androidx.compose.ui.text.style.LineHeightStyle.Trim.Both,
                ),
            ),
        )
    }
}

/**
 * Liked = green disc with a check; not liked = outlined plus (official app). [touch]: the square
 * that answers the finger, the glyph centred in it at [size] (a 28 dp target was hard to hit).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun LikeButton(
    liked: Boolean,
    size: androidx.compose.ui.unit.Dp = 28.dp,
    touch: androidx.compose.ui.unit.Dp = size,
    trackKey: Any? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val pop = com.music.spotui.ui.components.rememberTogglePop(active = liked, itemKey = trackKey)
    val progress by animateFloatAsState(
        targetValue = if (liked) 1f else 0f,
        animationSpec = if (pop.reduceMotion) androidx.compose.animation.core.snap()
        else if (liked) spring(dampingRatio = 0.78f, stiffness = 620f)
        else tween(150),
        label = "likeProgress",
    )
    val mod = Modifier
        .size(maxOf(size, touch))
        .graphicsLayer { scaleX = pop.scale; scaleY = pop.scale }
        .combinedClickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onLongClick = onLongClick,
            onClick = onClick,
        )
        .wrapContentSize()
        .size(size)
    val accent = com.music.spotui.ui.theme.AppAccent
    Box(contentAlignment = Alignment.Center, modifier = mod) {
        if (pop.burst > 0f && pop.burst < 1f) {
            Canvas(Modifier.size(size * 1.55f)) {
                val r = (size.toPx() * 0.48f) * (0.92f + 0.56f * pop.burst)
                val a = (1f - pop.burst) * 0.46f
                val sw = (2.dp.toPx() * (1f - 0.7f * pop.burst)).coerceAtLeast(0.5f)
                drawCircle(color = accent.copy(alpha = a), radius = r, style = Stroke(width = sw))
            }
        }
        val plusAlpha = (1f - progress * 2.4f).coerceIn(0f, 1f)
        if (plusAlpha > 0.01f) {
            val plusScale = 1f - 0.30f * progress
            Icon(
                painterResource(id = R.drawable.ic_add),
                contentDescription = if (!liked) stringResource(R.string.aligned_curation_context_menu_item_add_to_liked_songs) else null,
                tint = Color.White,
                modifier = Modifier
                    .size(size)
                    .graphicsLayer { scaleX = plusScale; scaleY = plusScale; alpha = plusAlpha },
            )
        }
        if (progress > 0.01f) {
            val discScale = 0.36f + 0.64f * progress
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size)
                    .graphicsLayer { scaleX = discScale; scaleY = discScale; alpha = progress.coerceIn(0f, 1f) }
                    .background(accent, CircleShape),
            ) {
                val checkAlpha = ((progress - 0.14f) / 0.42f).coerceIn(0f, 1f)
                if (checkAlpha > 0.01f) {
                    val checkScale = 0.55f + 0.45f * progress
                    Icon(
                        PlayerIcons.check,
                        contentDescription = if (liked) stringResource(R.string.remove_from_liked) else null,
                        tint = Color.Black,
                        modifier = Modifier
                            .size(size * 0.7f)
                            .graphicsLayer { scaleX = checkScale; scaleY = checkScale; alpha = checkAlpha },
                    )
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, ExperimentalGlideComposeApi::class)
@Composable
fun PlayerInfo(
    songTitle: String,
    songSinger: String,
    explicit: Boolean,
    liked: Boolean,
    onLikeClick: () -> Unit,
    /** The track behind the +: with it, the + opens "Saved in" once the track is saved. */
    likeSong: (() -> SongsModel)? = null,
    onArtistClick: (() -> Unit)? = null,
    /** The artist line with each artist its own tap target (rememberArtistCredit), when known. */
    artistCredit: androidx.compose.ui.text.AnnotatedString? = null,
    onTitleClick: (() -> Unit)? = null,
    /** T4: an ad break is on: what the caller passes is the song from before it, not what plays. */
    adPlaying: Boolean = false,
    /** Mini thumbnail shown left of title/artist while fullscreen Canvas plays. */
    coverUri: String = "",
    showMiniCover: Boolean = false,
    /** The words' dip through a crossfade's switch (SongBlend.wordsAlpha), read at draw. */
    wordsAlpha: () -> Float = { 1f },
) {
    // The + answers in a 48 dp square around its 28 dp glyph: the end paddings give back the 10 dp.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 14.dp)
    ) {
        androidx.compose.animation.AnimatedVisibility(
            visible = showMiniCover && !adPlaying && coverUri.isNotBlank(),
            enter = androidx.compose.animation.fadeIn(tween(260)) +
                androidx.compose.animation.expandHorizontally(tween(260), expandFrom = Alignment.Start),
            exit = androidx.compose.animation.fadeOut(tween(180)) +
                androidx.compose.animation.shrinkHorizontally(tween(180), shrinkTowards = Alignment.Start),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlideImage(
                    model = coverUri,
                    contentScale = ContentScale.Crop,
                    contentDescription = "",
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(6.dp)),
                )
                Spacer(modifier = Modifier.width(12.dp))
            }
        }
        // A new song's title and artist fade in (over 0.2 s) instead of replacing the old ones
        // in one frame, while its cover slides in above them.
        val textAlpha = remember { androidx.compose.animation.core.Animatable(1f) }
        var shownTitle by remember { mutableStateOf(songTitle) }
        LaunchedEffect(songTitle) {
            if (songTitle == shownTitle) return@LaunchedEffect
            shownTitle = songTitle
            textAlpha.snapTo(0f)
            textAlpha.animateTo(1f, androidx.compose.animation.core.tween(200))
        }
        Column(modifier = Modifier.weight(1f).padding(end = 6.dp).graphicsLayer { alpha = textAlpha.value * wordsAlpha() }) {
            Text(
                modifier = Modifier
                    // Nothing to open during an ad: the title would lead to the previous song.
                    .then(if (onTitleClick != null && !adPlaying) Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onTitleClick() } else Modifier)
                    // A few passes, after the sheet has settled (not an endless 120 Hz animation);
                    // inside the tap target, which scrolling leaves as it was.
                    .titleMarquee(iterations = 3),
                text = if (adPlaying) stringResource(R.string.ad_playing) else songTitle,
                color = Color.White,
                fontSize = if (showMiniCover) 19.sp else 22.sp,
                lineHeight = if (showMiniCover) 23.sp else 26.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                softWrap = false,
            )
            // The artist row belongs to the song: during an ad the previous one's artist is
            // what the state still holds, so it is not shown as if it were playing.
            if (!adPlaying) Row(verticalAlignment = Alignment.CenterVertically) {
                if (explicit) {
                    ExplicitBadge()
                    Spacer(modifier = Modifier.width(6.dp))
                }
                // A line too long for its row scrolls, and a scrolling text draws its names away from
                // where their taps land (reported: a tap on one artist opened another, or only a tap
                // beside the name worked). So the names are tap targets only while the line holds
                // still; a line that scrolls is one target, which opens the choice of its artists.
                val scrolls = com.music.spotui.ui.components.rememberArtistLineScrolls(songSinger)
                Text(
                    text = artistCredit?.takeIf { !scrolls.value } ?: androidx.compose.ui.text.AnnotatedString(songSinger),
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = if (showMiniCover) 14.5.sp else 16.sp,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    onTextLayout = { if (it.hasVisualOverflow) scrolls.value = true },
                    modifier = (if (onArtistClick != null) Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onArtistClick() } else Modifier).titleMarquee(enabled = scrolls.value, iterations = 3),
                )
            }
        }
        // No like for a file of the device (not in the Spotify library; an extension's stream or a
        // download is), and none during an ad break: the + would save the song from before the break.
        if (!adPlaying && SongPlayer.canLike) {
            if (likeSong != null) AddButton(song = likeSong, liked = liked, touch = com.music.spotui.ui.components.MinTouch, unlikeOnTap = true, onLike = onLikeClick)
            else LikeButton(liked = liked, touch = com.music.spotui.ui.components.MinTouch, onClick = onLikeClick)
        }
    }
}

/** Elapsed time text with its own ticker (doesn't recompose the whole player). */
@Composable
private fun ElapsedLabel(playing: Boolean, override: Long?, position: () -> Long, format: (Long) -> String) {
    val mv = com.music.spotui.video.MusicVideoController
    val at by androidx.compose.runtime.rememberUpdatedState(position)
    var now by remember { mutableStateOf(position()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(playing, mv.on.value, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = at()
                if (!playing) break
                delay(250L)
            }
        }
    }
    // Seek while paused: pick the new position up as soon as it changes.
    LaunchedEffect(override, position) { if (override == null) now = position() }
    Text(
        text = format(override ?: now),
        color = Color.White.copy(alpha = 0.7f),
        fontSize = 13.sp,
        lineHeight = 14.sp,
        style = androidx.compose.material3.LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
    )
}

/** Thin Spotify-style seek bar: 2dp track, small white thumb, drag to scrub. */
@Composable
fun SpotifySeekBar(
    fraction: () -> Float,
    onDrag: (Float) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var widthPx by remember { mutableStateOf(1f) }
    val seekDescription = stringResource(R.string.playback_seek_description)
    // Read only in semantics: playback ticks do not recompose the player.
    // Whole percent updates also avoid publishing a new semantic value every frame.
    val semanticProgress = remember(fraction) {
        derivedStateOf {
            val value = fraction()
            if (value.isFinite()) (value.coerceIn(0f, 1f) * 100f).roundToInt() / 100f else 0f
        }
    }
    androidx.compose.foundation.Canvas(
        modifier = modifier
            .height(24.dp)
            // Its own layer: each tick of the clock re-records only the bar. Without it the
            // tick invalidated the player's whole layer (cover included): ~5 ms of UI thread
            // per tick at 15 ticks a second, measured with Perfetto.
            .graphicsLayer()
            .semantics {
                contentDescription = seekDescription
                progressBarRangeInfo = ProgressBarRangeInfo(semanticProgress.value, 0f..1f)
                setProgress { requested ->
                    if (!requested.isFinite()) return@setProgress false
                    onDrag(requested.coerceIn(0f, 1f))
                    onRelease()
                    true
                }
            }
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { o -> onDrag((o.x / widthPx).coerceIn(0f, 1f)); onRelease() }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> onDrag((o.x / widthPx).coerceIn(0f, 1f)) },
                    onDragEnd = { onRelease() },
                    onDragCancel = { onRelease() },
                ) { change, _ ->
                    change.consume()
                    onDrag((change.position.x / widthPx).coerceIn(0f, 1f))
                }
            }
    ) {
        val y = size.height / 2
        // Official: a hairline track and a small knob (the old one was thicker and bigger).
        val track = 2.dp.toPx()
        val f = fraction().coerceIn(0f, 1f)
        drawLine(Color.White.copy(alpha = 0.3f), androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), track, androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(Color.White, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width * f, y), track, androidx.compose.ui.graphics.StrokeCap.Round)
        drawCircle(Color.White, radius = 5.dp.toPx(), center = androidx.compose.ui.geometry.Offset(size.width * f, y))
    }
}

@Composable
fun PlayerFull(
    songPlayingState: Boolean,
    playerViewModel: PlayerViewModel,
    context: Context,
    shuffle: Boolean,
    repeat: Boolean,
    queueSongs: List<SongsModel>,
    compact: Boolean = false,
    radioActive: Boolean = false,
    onStepAnim: (Int) -> Unit = {},
) {
    val smartOn = !radioActive && SmartShuffle.on.value != null && SmartShuffle.on.value == SongPlayer.nowPlaying.value.contextUri
    val smartScope = androidx.compose.runtime.rememberCoroutineScope()
    val prevKickX = remember { androidx.compose.animation.core.Animatable(0f) }
    val nextKickX = remember { androidx.compose.animation.core.Animatable(0f) }




    Row(verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            // Official spacing: the icons' centres sit 36dp from the edges, the row 57dp under
            // the time labels and 74dp above the device row's centre (the row is 48 dp tall now).
            // Each glyph answers in a 48 dp square (shuffle and repeat were 28 dp, previous and
            // next 40): the side paddings give back the difference, the centres stay put.
            .padding(start = 12.dp, end = 12.dp, top = if (compact) 8.dp else 18.dp, bottom = if (compact) 4.dp else 18.dp)
            .height(64.dp)
    ) {
        Icon(
            modifier = Modifier
                .size(com.music.spotui.ui.components.MinTouch)
                .graphicsLayer { alpha = if (radioActive) 0.25f else 1f }
                .then(if (radioActive) Modifier else Modifier.pressable {
                    // As in Spotify: off → shuffle → smart shuffle (playlists, Liked Songs) → off.
                    val ctx = SongPlayer.nowPlaying.value.contextUri
                    when {
                        smartOn -> { SmartShuffle.on.value = null; playerViewModel.updateShuffleState(false) }
                        shuffle && SmartShuffle.canPlay(ctx) -> {
                            SmartShuffle.on.value = ctx
                            android.widget.Toast.makeText(context, context.getString(R.string.smart_shuffle_on), android.widget.Toast.LENGTH_SHORT).show()
                            smartScope.launch {
                                if (!SmartShuffle.startFor(ctx)) {
                                    SmartShuffle.on.value = null
                                    android.widget.Toast.makeText(context, context.getString(R.string.page_load_failed), android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        else -> playerViewModel.updateShuffleState(!shuffle)
                    }
                })
                .wrapContentSize()
                .size(28.dp)
                .drawWithContent {
                    drawContent()
                    if (!radioActive && (shuffle || smartOn)) drawCircle(com.music.spotui.ui.theme.AppAccent, radius = 2.dp.toPx(),
                        center = androidx.compose.ui.geometry.Offset(size.width / 2, size.height + 7.dp.toPx()))
                }
            ,
            tint = if (!radioActive && (shuffle || smartOn)){
                com.music.spotui.ui.theme.AppAccent
            }
            else{
                Color.White
            },
            // Smart shuffle has its own glyph (shuffle + sparkle), so it reads differently from plain shuffle.
            painter = painterResource(id = if (smartOn) R.drawable.ic_shuffle_smart_active else R.drawable.ic_player_shuffle),
            contentDescription = stringResource(when { smartOn -> R.string.notif_shuffle_disable_smart; shuffle -> R.string.notif_shuffle_disable; else -> R.string.notif_shuffle_enable }))
        
        Icon(
            modifier = Modifier
                .size(com.music.spotui.ui.components.MinTouch)
                .pressable {
                    smartScope.launch {
                        prevKickX.snapTo(0f)
                        prevKickX.animateTo(-7f, androidx.compose.animation.core.tween(85, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                        prevKickX.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.52f, stiffness = 520f))
                    }
                    onStepAnim(1)
                    playerViewModel.playPreviousSong(queueSongs, context)
                }
                .wrapContentSize()
                .size(40.dp)
                .graphicsLayer { translationX = prevKickX.value.dp.toPx() }
            ,
            tint = Color.White,
            painter = painterResource(id = R.drawable.ic_player_back),
            contentDescription = stringResource(R.string.np_content_desc_prev))
        val playBuffering = SongPlayer.isBuffering && !SongPlayer.adPlaying
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                // requiredSize forces an exact 64×64 square even if the parent Column
                // constrains height — .size() alone let it get squished into an ellipse.
                .requiredSize(64.dp)  // never below 56dp
                .pressable(pressedScale = 0.92f) {
                    if (songPlayingState || playBuffering) {
                        SongPlayer.pause()
                        playerViewModel.updateSongState(
                            playerViewModel.currentSongCoverUri.value,
                            playerViewModel.currentSongTitle.value,
                            playerViewModel.currentSongSinger.value,
                            false,
                            playerViewModel.currentSongId.value,
                            playerViewModel.currentSongIndex.value,
                            playerViewModel.currentSongAlbum.value
                        )
                    } else {
                        SongPlayer.play()
                        playerViewModel.updateSongState(
                            playerViewModel.currentSongCoverUri.value,
                            playerViewModel.currentSongTitle.value,
                            playerViewModel.currentSongSinger.value,
                            true,
                            playerViewModel.currentSongId.value,
                            playerViewModel.currentSongIndex.value,
                            playerViewModel.currentSongAlbum.value
                        )
                    }
                }
                .clip(CircleShape)
                .background(Color.White)
            ,
            contentAlignment = Alignment.Center
        ) {
            com.music.spotui.ui.components.PlayPauseIcon(
                modifier = Modifier.size(36.dp),
                tint = Color.Black,
                playing = songPlayingState,
                loading = playBuffering,
                contentDescription = stringResource(if (songPlayingState) R.string.notif_action_pause else R.string.notif_action_play))
        }

        Icon(
            modifier = Modifier
                .size(com.music.spotui.ui.components.MinTouch)
                .pressable {
                    smartScope.launch {
                        nextKickX.snapTo(0f)
                        nextKickX.animateTo(7f, androidx.compose.animation.core.tween(85, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                        nextKickX.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.52f, stiffness = 520f))
                    }
                    onStepAnim(-1)
                    playerViewModel.playNextSongs(queueSongs, context)
                }
                .wrapContentSize()
                .size(40.dp)
                .graphicsLayer { translationX = nextKickX.value.dp.toPx() }
            ,
            tint = Color.White,
            painter = painterResource(id = R.drawable.ic_player_skip),
            contentDescription = stringResource(R.string.np_content_desc_next))
        Icon(
            modifier = Modifier
                .size(com.music.spotui.ui.components.MinTouch)
                .graphicsLayer { alpha = if (radioActive) 0.25f else 1f }
                .then(if (radioActive) Modifier else Modifier.pressable {
                    SongPlayer.cycleRepeat()
                })
                .wrapContentSize()
                .size(28.dp)
            ,
            tint = if (!radioActive && repeat){
                com.music.spotui.ui.theme.AppAccent
            }
            else{
                Color.White
            },
            painter = when (SongPlayer.repeatMode.value) {
                2 -> androidx.compose.ui.graphics.vector.rememberVectorPainter(PlayerIcons.repeatOne)
                3 -> androidx.compose.ui.graphics.vector.rememberVectorPainter(com.music.spotui.ui.components.RepeatIcons.once)
                else -> painterResource(id = R.drawable.ic_repeat)
            },
            contentDescription = when (SongPlayer.repeatMode.value) { 1 -> stringResource(R.string.repeat_on); 2 -> stringResource(R.string.repeat_one); 3 -> stringResource(R.string.repeat_once); else -> stringResource(R.string.repeat_off) })
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PlayerConnectRow(
    context: Context,
    title: String,
    artist: String,
    coverUri: String,
    onDevices: () -> Unit,
    onQueue: () -> Unit,
    /** False: the queue button is greyed out and does nothing (a Live Radio station has no queue). */
    queueEnabled: Boolean = true,
) {
    // 48 dp tall, Share and Queue in 48 dp squares (their glyphs were the whole 24 dp target);
    // the end padding and the gap between them give back the difference, so the glyphs stay put.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = com.music.spotui.ui.components.MinTouch)
            .padding(start = 20.dp, end = 8.dp),
    ) {
        // Spotify Connect icon (tap to open device picker) + aligned "{quality} ⌄" label (tap for QualitySheet).
        val remoteConnected = SongPlayer.activeDevice.value != null || com.music.spotui.cast.CastPlayback.device.value != null
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f, fill = false),
        ) {
            Icon(
                imageVector = com.music.spotui.ui.components.activeDeviceIcon(),
                tint = if (remoteConnected) com.music.spotui.ui.theme.AppAccent else Color.White,
                modifier = Modifier
                    .size(com.music.spotui.ui.components.MinTouch)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onDevices() }
                    .wrapContentSize()
                    .size(22.dp),
                contentDescription = stringResource(R.string.mr_user_route_category_name),
            )
            val source = com.music.spotui.ui.components.playingSourceLabel()
            var quality by remember { mutableStateOf(false) }
            var nerd by remember { mutableStateOf(false) }
            if (quality) com.music.spotui.ui.components.QualitySheet { quality = false }
            if (nerd) com.music.spotui.ui.components.StatsForNerdsSheet { nerd = false }
            if (source.isNotBlank() && com.music.spotui.data.preferences.PlayerSourceLinePref.shown) Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .heightIn(min = com.music.spotui.ui.components.MinTouch)
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onLongClick = { nerd = true },
                    ) { quality = true }
                    .padding(start = 2.dp, end = 6.dp),
            ) {
                Text(
                    text = source,
                    color = Color.White.copy(alpha = 0.88f),
                    style = androidx.compose.material3.LocalTextStyle.current.copy(
                        fontSize = 13.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                        lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                            alignment = androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                            trim = androidx.compose.ui.text.style.LineHeightStyle.Trim.Both,
                        ),
                    ),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.padding(start = 2.dp).size(15.dp),
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val ytVideoId = SongPlayer.currentYouTubeVideoId.value
            if (ytVideoId.isNotBlank() && !com.music.spotui.radio.RadioPlayer.isActive()) {
                val activeStation = com.music.spotui.video.YouTubeStreamPlayback.currentStation()
                val isThisTrackStation = activeStation?.isTrackRadio == true && activeStation.seedVideoId == ytVideoId
                Icon(
                    imageVector = Icons.Outlined.Radio,
                    tint = if (isThisTrackStation) com.music.spotui.ui.theme.AppAccent else Color.White,
                    modifier = Modifier
                        .size(com.music.spotui.ui.components.MinTouch)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            com.music.spotui.video.YouTubeStreamPlayback.startTrackStation(
                                videoId = ytVideoId,
                                title = title,
                                artist = artist,
                                thumbnailUrl = coverUri,
                            )
                        }
                        .wrapContentSize()
                        .size(22.dp),
                    contentDescription = stringResource(R.string.youtube_start_station),
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            val shareScope = androidx.compose.runtime.rememberCoroutineScope()
            Icon(
                painter = painterResource(id = R.drawable.ic_share),
                tint = Color.White,
                modifier = Modifier
                    .size(com.music.spotui.ui.components.MinTouch)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        val parts = SongPlayer.nowPlaying.value.uri.split(':')
                        val uri = if (parts.size == 3 && parts[0] == "spotify") {
                            SongPlayer.nowPlaying.value.uri
                        } else {
                            SongPlayer.currentTrackId.takeIf { it.isNotBlank() }?.let { "spotify:track:$it" }
                        }
                        if (uri != null) {
                            com.music.spotui.ui.components.SpotifyCode.show(
                                com.music.spotui.ui.components.ShareTarget(uri, title, artist, coverUri),
                            )
                        } else {
                            shareScope.launch {
                                com.music.spotui.ui.components.ShareCard.share(
                                    context, title, artist, coverUri, context.getString(R.string.action_share_label),
                                )
                            }
                        }
                    }
                    .wrapContentSize()
                    .size(24.dp),
                contentDescription = stringResource(R.string.action_share_label),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                painter = painterResource(id = R.drawable.ic_queue),
                tint = Color.White,
                modifier = Modifier
                    .size(com.music.spotui.ui.components.MinTouch)
                    .then(if (queueEnabled) Modifier else Modifier.alpha(0.3f))
                    .clickable(
                        enabled = queueEnabled,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onQueue() }
                    .wrapContentSize()
                    .size(24.dp),
                contentDescription = stringResource(R.string.action_queue_label),
            )
        }
    }
}

@Composable
fun PlayerOptionsSheet(
    navController: NavController,
    playerViewModel: PlayerViewModel,
    context: Context,
    onDismiss: () -> Unit,
    onOpenQueue: (() -> Unit)? = null,
) {
    val song = nowPlayingSong(playerViewModel)
    com.music.spotui.ui.components.SongOptionsSheet(
        song = song,
        navController = navController,
        context = context,
        onDismiss = onDismiss,
        nowPlaying = true,
        onOpenQueue = onOpenQueue,
    )
}


/**
 * Opens the album of the track that plays, for both looks. An extension's or a download's song
 * has no album in Spotify's state: the song's own, as the options' "Go to album". A radio's
 * tracks may come without one: asked from the track, else by the album's name (the album page
 * resolves it).
 */
fun openNowPlayingAlbum(playerViewModel: PlayerViewModel, singer: String, scope: kotlinx.coroutines.CoroutineScope, navigate: (String) -> Unit) {
    val song = nowPlayingSong(playerViewModel)
    val albumId = song.albumId
    val albumName = playerViewModel.currentSongAlbum.value.ifBlank { song.album }
    @Suppress("NAME_SHADOWING") val singer = singer.ifBlank { song.singer }
    if (albumId.isNotBlank()) { navigate(albumRoute(albumName, singer, albumId)); return }
    val trackId = SongPlayer.currentTrackId
    scope.launch {
        val resolved = if (trackId.isBlank()) "" else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { app.myspoti.host.android.MyspotiRuntime.api.catalog.track("spotify:track:$trackId").album?.uri }
                .getOrNull()?.substringAfterLast(":").orEmpty()
        }
        if (resolved.isNotBlank() || albumName.isNotBlank()) navigate(albumRoute(albumName, singer, resolved))
    }
}

/** The track that plays, as Spotify reports it (the local queue may not have it). */
fun nowPlayingSong(playerViewModel: PlayerViewModel): SongsModel {
    val np = SongPlayer.nowPlaying.value
    val songId = playerViewModel.currentSongId.value
    val known = playerViewModel.queue.value.firstOrNull { it.id == songId }
        ?: SongPlayer.engineQueue.value.current?.takeIf { it.url.removePrefix("catalog:") == np.uri }
    return SongsModel(
        id = songId,
        title = playerViewModel.currentSongTitle.value,
        album = known?.album?.ifBlank { null } ?: playerViewModel.currentSongAlbum.value,
        singer = playerViewModel.currentSongSinger.value,
        coverUri = playerViewModel.currentSongCoverUri.value,
        url = known?.url?.ifBlank { null } ?: np.uri.removePrefix("spotify:"),
        spotifyTrackId = SongPlayer.currentTrackId,
        explicit = np.explicit,
        albumId = np.albumUri.substringAfterLast(":", "").ifBlank { known?.albumId.orEmpty() },
        artistIds = known?.artistIds.orEmpty(),
    )
}

/**
 * The + of a track: on the player ([unlikeOnTap] = true), a tap toggles Liked Songs directly
 * (unticking/unliking when already liked) while a long-press opens "Saved in" to add/edit playlists;
 * elsewhere, a saved check opens "Saved in" on tap or long-press.
 */
@Composable
fun AddButton(
    song: () -> SongsModel,
    liked: Boolean,
    size: androidx.compose.ui.unit.Dp = 28.dp,
    touch: androidx.compose.ui.unit.Dp = size,
    unlikeOnTap: Boolean = false,
    onLike: () -> Unit,
) {
    // A Live Radio station: the same button saves it as a radio favorite (no Spotify "Saved in" sheet).
    if (com.music.spotui.radio.RadioPlayer.isActive()) {
        val current = song()
        LikeButton(
            liked = com.music.spotui.radio.RadioPlayer.likedOr(liked),
            size = size,
            touch = touch,
            trackKey = current.spotifyTrackId.ifBlank { current.url },
        ) { onLike() }
        return
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    var savedIn by remember { mutableStateOf<SongsModel?>(null) }
    savedIn?.let { s ->
        com.music.spotui.ui.components.SavedInSheet(song = s, context = context, onDismiss = { savedIn = null })
    }
    // A song smart shuffle mixed in is not in the playlist: its + adds it there (Spotify's sparkle +).
    val current = song()
    // Saved somewhere, as in the official app: liked, or playing from one of the user's own
    // playlists (reported: songs of one's playlists showed a bare +, as if saved nowhere).
    val contextUri = SongPlayer.nowPlaying.value.contextUri
    val inOwnList by androidx.compose.runtime.produceState(false, contextUri) {
        value = contextUri.startsWith("spotify:playlist:") &&
            contextUri.substringAfterLast(':') in com.music.spotui.data.api.EditablePlaylists.ids()
    }
    // A queued song plays with the list still as its context: only the list's own rows count.
    val fromList = SongPlayer.nowPlaying.value.provider.let { it.isBlank() || it == "context" }
    val saved = com.music.spotui.ui.components.savedSomewhere(
        liked = liked,
        isRecommendation = SmartShuffle.isRecommendation(current.spotifyTrackId),
        // The list is the player's: it says nothing of a row of a search result or an album.
        isPlayingTrack = current.spotifyTrackId.isNotBlank() && current.spotifyTrackId == SongPlayer.currentTrackId,
        playingFromOwnList = inOwnList,
        fromList = fromList,
    )
    if (SmartShuffle.isRecommendation(current.spotifyTrackId)) {
        Icon(
            Icons.Outlined.AddCircleOutline,
            contentDescription = stringResource(R.string.smart_shuffle_add),
            tint = Color.White,
            modifier = Modifier.size(maxOf(size, touch)).clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
            ) { SmartShuffle.keep(context, current) }.wrapContentSize().size(size).clip(CircleShape),
        )
        return
    }
    LikeButton(
        liked = if (unlikeOnTap) liked else saved,
        size = size,
        touch = touch,
        trackKey = current.spotifyTrackId.ifBlank { current.url },
        onLongClick = {
            com.music.spotui.di.Haptics.confirm()
            savedIn = song()
        },
    ) {
        if (unlikeOnTap) {
            val wasLiked = liked
            onLike()
            android.widget.Toast.makeText(
                context,
                context.getString(if (wasLiked) R.string.snackbar_removed_from_liked_songs else R.string.snackbar_added_to_liked_songs),
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        } else if (saved) {
            savedIn = song()
        } else {
            onLike()
            android.widget.Toast.makeText(context, context.getString(R.string.snackbar_added_to_liked_songs), android.widget.Toast.LENGTH_SHORT).show()
        }
    }
}

/**
 * Plays a Spotify Canvas clip: a short, muted, looping video filling the
 * now-playing background, on the shared [CanvasPlayer] (separate from the audio engine),
 * paused when the composable leaves. [onFirstFrame]: the clip is visible.
 *
 * Loops are served from the media cache: without it every loop re-downloaded the
 * clip, and since ExoPlayer ignores the activity lifecycle it kept doing so in the
 * background (#87, gigabytes per hour). It also pauses while the app is not visible, and
 * its decoder is given back then (CanvasPlayer.onBackground).
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun CanvasVideo(
    url: String,
    playing: Boolean,
    onFirstFrame: () -> Unit,
    onError: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val exo = remember(url) { com.music.spotui.ui.components.CanvasPlayer.get(context, url) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val requested by androidx.compose.runtime.rememberUpdatedState(playing)
    val shown by androidx.compose.runtime.rememberUpdatedState(onFirstFrame)
    val failed by androidx.compose.runtime.rememberUpdatedState(onError)
    LaunchedEffect(exo, url, playing, lifecycle) {
        exo.playWhenReady = playing && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
    }
    androidx.compose.runtime.DisposableEffect(exo, url, lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            // Back on screen: the clip given back in the background (CanvasPlayer.onBackground) is loaded again.
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) com.music.spotui.ui.components.CanvasPlayer.get(context, url)
            exo.playWhenReady = requested && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        }
        lifecycle.addObserver(observer)
        val removeFrame = com.music.spotui.ui.components.CanvasPlayer.onFirstFrame(url) { shown() }
        val removeErr = com.music.spotui.ui.components.CanvasPlayer.onError(url) { failed() }
        if (com.music.spotui.ui.components.CanvasPlayer.isReady(url)) shown()
        exo.playWhenReady = requested && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        onDispose {
            lifecycle.removeObserver(observer)
            removeFrame()
            removeErr()
            exo.playWhenReady = false
        }
    }
    androidx.compose.ui.viewinterop.AndroidView(
        modifier = modifier,
        // factory runs once; a new track's clip gets a new player, so rebind only when changed.
        update = {
            it.resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            if (it.player !== exo) it.player = exo
        },
        factory = { ctx ->
            // Inflated: the surface type (texture view) can only be set from XML.
            (android.view.LayoutInflater.from(ctx).inflate(R.layout.canvas_player_view, null) as androidx.media3.ui.PlayerView).apply {
                resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                setArtworkDisplayMode(androidx.media3.ui.PlayerView.ARTWORK_DISPLAY_MODE_OFF)
                setDefaultArtwork(null)
                player = exo
            }
        },
    )
}

/** Cover to Canvas cross-fade. */
private const val CANVAS_FADE_MS = 680

/** How much of the lyrics card shows under the buttons (its 8dp margin included). */
private const val PLAYER_PEEK_DP = 65

/** ...on a window under [SHORT_PLAYER_DP] tall, where every dp goes to the cover. */
private const val SHORT_PLAYER_PEEK_DP = 40

/** Below this window height the player's fixed gaps shrink (small phones, phones on their side). */
private const val SHORT_PLAYER_DP = 640
/** The gradient's bottom: near-black with a hint of blue, like the official page. */
private val PLAYER_BASE = Color(0xFF0F1114)

/**
 * Glyphs drawn to look like the official player's (outlined, round-capped strokes). Material's
 * own repeat / queue / check differ in shape, and the app may not ship Spotify's artwork.
 */
private object PlayerIcons {
    private fun stroked(name: String, w: Float = 2f, build: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = androidx.compose.ui.graphics.SolidColor(Color.Black),
                strokeLineWidth = w,
                strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round,
                strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
                pathBuilder = build,
            )
        }.build()

    val chevronDown: ImageVector = stroked("chevronDown", 1.8f) {
        moveTo(4f, 8.5f); lineTo(12f, 16.5f); lineTo(20f, 8.5f)
    }
    val check: ImageVector = stroked("check", 3f) {
        moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 7f)
    }
    private fun androidx.compose.ui.graphics.vector.PathBuilder.loop() {
        // Rounded frame open at the lower left, where the arrow head sits.
        moveTo(3f, 12f); verticalLineTo(9f); arcTo(4f, 4f, 0f, false, true, 7f, 5f)
        horizontalLineTo(17f); arcTo(4f, 4f, 0f, false, true, 21f, 9f)
        verticalLineTo(12f); arcTo(4f, 4f, 0f, false, true, 17f, 16f)
        horizontalLineTo(8f)
        moveTo(11f, 12.5f); lineTo(7.5f, 16f); lineTo(11f, 19.5f)
    }
    val repeat: ImageVector = stroked("repeat") { loop() }
    val repeatOne: ImageVector = stroked("repeatOne") {
        loop()
        moveTo(10.5f, 8.8f); lineTo(12.5f, 7.8f); verticalLineTo(13f)
    }
    val device: ImageVector = stroked("device") {
        moveTo(6f, 5f); horizontalLineTo(18f); arcTo(1.5f, 1.5f, 0f, false, true, 19.5f, 6.5f)
        verticalLineTo(14f); arcTo(1.5f, 1.5f, 0f, false, true, 18f, 15.5f)
        horizontalLineTo(6f); arcTo(1.5f, 1.5f, 0f, false, true, 4.5f, 14f)
        verticalLineTo(6.5f); arcTo(1.5f, 1.5f, 0f, false, true, 6f, 5f)
        moveTo(3f, 19.5f); horizontalLineTo(21f)
    }
    val queue: ImageVector = stroked("queue", 1.8f) {
        moveTo(8.5f, 5f); horizontalLineTo(15.5f)
        moveTo(4.5f, 10f); horizontalLineTo(19.5f)
        moveTo(4.5f, 14.5f); horizontalLineTo(19.5f)
        moveTo(4.5f, 19f); horizontalLineTo(19.5f)
    }
}
