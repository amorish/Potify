/* SPDX-License-Identifier: GPL-3.0-only */
@file:OptIn(com.google.android.horologist.annotations.ExperimentalHorologistApi::class)

package app.myspoti.wear

import android.os.SystemClock
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items as lazyItems
import androidx.compose.foundation.lazy.itemsIndexed as lazyItemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.Typography
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.google.android.horologist.audio.ui.VolumeUiState
import com.google.android.horologist.audio.ui.material3.VolumeLevelIndicator
import com.google.android.horologist.audio.ui.material3.volumeRotaryBehavior
import com.google.android.horologist.images.base.paintable.BitmapPaintable
import com.google.android.horologist.images.base.paintable.Paintable
import com.google.android.horologist.images.coil.CoilPaintable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Date
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ── Potify Wear OS Design Tokens ──

private val WearBg = Color.Black
private val WearSurface = Color(0xFF181818)
private val WearCard = Color(0xFF242424)
private val WearAccent = Color(0xFF1ED760)
private val WearText = Color.White
private val WearMuted = Color(0xFFB3B3B3)
private val WearError = Color(0xFFF15E6C)

@OptIn(ExperimentalTextApi::class)
private fun wearSans(weight: Int) = Font(
    R.font.app_sans,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.coerceIn(200, 800))),
)

internal val WatchAppSans: FontFamily = FontFamily(
    wearSans(400), wearSans(500), wearSans(600), wearSans(700), wearSans(800),
)

private val WatchColorScheme = ColorScheme(
    primary = WearAccent,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF182A1E),
    onPrimaryContainer = Color.White,
    secondary = Color.White,
    onSecondary = Color.Black,
    secondaryContainer = WearCard,
    onSecondaryContainer = Color.White,
    background = WearBg,
    onBackground = WearText,
    onSurface = WearText,
    onSurfaceVariant = WearMuted,
    surfaceContainerLow = WearSurface,
    surfaceContainer = WearSurface,
    surfaceContainerHigh = WearCard,
    error = WearError,
    onError = Color.Black,
)

private val WatchTypography = Typography(
    displayLarge = TextStyle(fontFamily = WatchAppSans, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp),
    titleLarge = TextStyle(fontFamily = WatchAppSans, fontWeight = FontWeight.Bold, fontSize = 18.sp),
    titleMedium = TextStyle(fontFamily = WatchAppSans, fontWeight = FontWeight.Bold, fontSize = 15.sp),
    titleSmall = TextStyle(fontFamily = WatchAppSans, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp),
    bodyLarge = TextStyle(fontFamily = WatchAppSans, fontWeight = FontWeight.Normal, fontSize = 13.5.sp),
    bodyMedium = TextStyle(fontFamily = WatchAppSans, fontWeight = FontWeight.Normal, fontSize = 12.sp),
    bodySmall = TextStyle(fontFamily = WatchAppSans, fontWeight = FontWeight.Normal, fontSize = 11.sp),
    labelMedium = TextStyle(fontFamily = WatchAppSans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
    labelSmall = TextStyle(fontFamily = WatchAppSans, fontWeight = FontWeight.Medium, fontSize = 10.5.sp),
)

private val SeedTints = listOf(
    Color(0xFFC8A57E), // warm sand/gold
    Color(0xFF83C5B2), // soft sage
    Color(0xFFDEA38B), // amber peach
    Color(0xFF7CA9E1), // soft blue
    Color(0xFFB398D8), // soft violet
    Color(0xFF8CC97E), // fresh moss
)

private fun seedAccent(seed: String): Color =
    if (seed.isBlank()) WearAccent
    else SeedTints[(seed.hashCode() and 0x7fffffff) % SeedTints.size]

private fun seedBg(seed: String): Color = lerp(seedAccent(seed), Color(0xFF0A0A0A), 0.72f)

private val coverAccentCache = ConcurrentHashMap<String, Color>()

private fun vibrantColorFromBitmap(bmp: android.graphics.Bitmap): Color? {
    val w = bmp.width
    val h = bmp.height
    if (w <= 0 || h <= 0) return null
    val stepX = (w / 16).coerceAtLeast(1)
    val stepY = (h / 16).coerceAtLeast(1)
    val hsv = FloatArray(3)
    var bestScore = 0f
    var bestColor: Color? = null
    var sumR = 0f; var sumG = 0f; var sumB = 0f; var count = 0
    for (y in 0 until h step stepY) {
        for (x in 0 until w step stepX) {
            val px = bmp.getPixel(x, y)
            if (android.graphics.Color.alpha(px) < 128) continue
            android.graphics.Color.colorToHSV(px, hsv)
            val sat = hsv[1]
            val bri = hsv[2]
            sumR += android.graphics.Color.red(px)
            sumG += android.graphics.Color.green(px)
            sumB += android.graphics.Color.blue(px)
            count++
            // Favor saturated mid-bright hues so the progress arc pops crisply on OLED black.
            if (bri in 0.22f..0.96f && sat > 0.18f) {
                val score = sat * 0.72f + (1f - kotlin.math.abs(bri - 0.65f)) * 0.28f
                if (score > bestScore) {
                    bestScore = score
                    hsv[2] = bri.coerceAtLeast(0.62f)
                    hsv[1] = sat.coerceAtLeast(0.45f)
                    bestColor = Color(android.graphics.Color.HSVToColor(hsv))
                }
            }
        }
    }
    if (bestColor != null) return bestColor
    if (count > 0) {
        val avg = android.graphics.Color.rgb((sumR / count).toInt(), (sumG / count).toInt(), (sumB / count).toInt())
        android.graphics.Color.colorToHSV(avg, hsv)
        if (hsv[2] < 0.55f) hsv[2] = 0.72f
        return Color(android.graphics.Color.HSVToColor(hsv))
    }
    return null
}

/** Smoothly animated vibrant accent extracted from the current song's actual cover art. */
@Composable
private fun rememberCoverAccent(coverBitmap: ImageBitmap?, url: String?, seed: String): Color {
    val fallback = remember(seed) { seedAccent(seed) }
    var extracted by remember(url, coverBitmap, seed) {
        mutableStateOf(
            when {
                !url.isNullOrBlank() && coverAccentCache.containsKey(url) -> coverAccentCache[url]!!
                coverBitmap != null -> runCatching { vibrantColorFromBitmap(coverBitmap.asAndroidBitmap()) }.getOrNull() ?: fallback
                else -> fallback
            },
        )
    }
    LaunchedEffect(url, coverBitmap) {
        if (coverBitmap != null) {
            val bmpColor = runCatching { vibrantColorFromBitmap(coverBitmap.asAndroidBitmap()) }.getOrNull()
            if (bmpColor != null) extracted = bmpColor
            return@LaunchedEffect
        }
        if (url.isNullOrBlank() || coverAccentCache.containsKey(url)) return@LaunchedEffect
        val fetched = withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5_000
                    readTimeout = 6_000
                }
                conn.inputStream.use { stream ->
                    val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
                    val bmp = BitmapFactory.decodeStream(stream, null, opts) ?: return@use null
                    vibrantColorFromBitmap(bmp).also { bmp.recycle() }
                }
            }.getOrNull()
        }
        if (fetched != null) {
            coverAccentCache[url] = fetched
            extracted = fetched
        }
    }
    val animated by animateColorAsState(
        targetValue = extracted,
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "wearCoverAccent",
    )
    return animated
}

/** Current song state shown on the watch. */
internal class WatchPlaying(
    val name: String,
    val artists: String,
    val playing: Boolean,
    val source: String?,
    val cover: String?,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val atElapsedMs: Long = 0L,
    val buffering: Boolean = false,
    val uri: String = "",
    val album: String = "",
)

/** Volume level, rotary events, and action callbacks. */
internal class WatchVolumeUi(
    val state: () -> VolumeUiState,
    val shown: Flow<Unit>?,
    val set: (Int) -> Unit,
    val open: () -> Unit,
)

@Composable
internal fun WatchTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WatchColorScheme,
        typography = WatchTypography,
        content = content,
    )
}

@Composable
private fun rememberWatchClock(overrideText: String?): String {
    if (!overrideText.isNullOrBlank()) return overrideText
    val context = LocalContext.current
    val fmt = remember(context) { DateFormat.getTimeFormat(context) }
    var text by remember { mutableStateOf(fmt.format(Date())) }
    LaunchedEffect(fmt) {
        while (isActive) {
            text = fmt.format(Date())
            delay(15_000L)
        }
    }
    return text
}

private fun predictedPositionMs(playing: WatchPlaying?, nowElapsedMs: Long): Long {
    if (playing == null || playing.durationMs <= 0L) return 0L
    val delta = if (playing.playing) (nowElapsedMs - playing.atElapsedMs).coerceAtLeast(0L) else 0L
    return (playing.positionMs + delta).coerceIn(0L, playing.durationMs)
}

private fun formatRemainingMs(remainingMs: Long): String {
    val s = (remainingMs / 1_000L).coerceAtLeast(0L)
    return "-%d:%02d".format(s / 60L, s % 60L)
}

private sealed interface WatchOverlay {
    data object None : WatchOverlay
    data object Queue : WatchOverlay
    data object Playlist : WatchOverlay
}

private fun formatDurationSummary(tracks: List<WatchTrack>): String {
    val totalMin = (tracks.sumOf { it.durationMs.coerceAtLeast(0L) } / 60_000L).toInt()
    val h = totalMin / 60
    val m = totalMin % 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        totalMin > 0 -> "${totalMin}m"
        else -> ""
    }
}

/**
 * 5-page Spotify-styled Potify Wear OS pager:
 * - Page 0: Full-bleed Album Art Cover Glance (tap -> Controls)
 * - Page 1: Playback Controls (cover-tinted circular progress ring on round; horizontal bar on square;
 *   switches Prev/Next to 15s back/forward for podcast episodes)
 * - Page 2: Synced Lyrics (smooth centered LazyColumn with scale/alpha/color animations, tap-to-seek)
 * - Page 3: Your Library (Liked Songs, Your Episodes, playlists -> Playlist Detail)
 * - Page 4: Settings (Phone extensions sync, Pair by Wi-Fi, Sleep timer, Volume, Audio source, About)
 * Plus animated overlays for Queue and Playlist Detail.
 */
@Composable
internal fun WatchPager(
    playing: WatchPlaying?,
    error: String?,
    onPrevious: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    volume: WatchVolumeUi,
    lists: Result<List<WatchList>>?,
    onPlay: (WatchList) -> Unit,
    onRetry: () -> Unit,
    extensionsNote: String,
    onSyncExtensions: () -> Unit,
    aboutSummary: String = "Potify Wear",
    saved: Boolean = false,
    queue: List<WatchTrack> = emptyList(),
    shuffle: Boolean = false,
    repeatMode: Int = WatchLocal.REPEAT_OFF,
    sleepMode: Int = WatchSleepTimer.OFF,
    sleepEndsAtMs: Long? = null,
    lyrics: WatchLyrics? = null,
    lyricsLoading: Boolean = false,
    loadingUri: String? = null,
    openPlaylist: WatchList? = null,
    playlistTracks: List<WatchTrack>? = null,
    playlistError: String? = null,
    onOpenPlaylist: (WatchList) -> Unit = onPlay,
    onClosePlaylist: () -> Unit = {},
    onPlayPlaylist: (WatchList, List<WatchTrack>, Int, Boolean?) -> Unit = { list, _, _, _ -> onPlay(list) },
    onRetryPlaylist: () -> Unit = {},
    onToggleSave: () -> Unit = {},
    onToggleShuffle: () -> Unit = {},
    onCycleRepeat: () -> Unit = {},
    onCycleSleep: () -> Unit = {},
    onSkipQueueItem: (String) -> Unit = {},
    onSeek: (Long) -> Unit = {},
    initialPage: Int = 1,
    initialShowQueue: Boolean = false,
    welcomeStep: Int? = null,
    welcomeConnecting: Boolean = false,
    welcomeError: String? = null,
    onWelcomeNext: () -> Unit = {},
    onWelcomeConnect: () -> Unit = {},
    onWelcomeSkip: () -> Unit = {},
    showWifiPair: Boolean = false,
    wifiInitialHost: String = "",
    wifiPairing: Boolean = false,
    wifiPairError: String? = null,
    onOpenWifiPair: () -> Unit = {},
    onCloseWifiPair: () -> Unit = {},
    onSubmitWifiPair: (String, String) -> Unit = { _, _ -> },
    clockText: String? = null,
    artwork: Paintable? = playing?.cover?.let { remember(it) { CoilPaintable(it) } },
    coverBitmap: ImageBitmap? = null,
) {
    if (showWifiPair) {
        AppScaffold(timeText = {}) {
            WatchWifiPairPage(
                initialHost = wifiInitialHost,
                pairing = wifiPairing,
                error = wifiPairError,
                onSubmit = onSubmitWifiPair,
                onClose = onCloseWifiPair,
            )
        }
        return
    }
    if (welcomeStep != null) {
        AppScaffold(timeText = {}) {
            WatchWelcomeScreen(
                step = welcomeStep,
                connecting = welcomeConnecting,
                error = welcomeError,
                onNext = onWelcomeNext,
                onConnect = onWelcomeConnect,
                onWifiPair = onOpenWifiPair,
                onSkip = onWelcomeSkip,
            )
        }
        return
    }
    val pageCount = 5
    val pager = rememberPagerState(initialPage = initialPage.coerceIn(0, pageCount - 1)) { pageCount }
    val scope = rememberCoroutineScope()
    val clock = rememberWatchClock(clockText)
    var showQueue by remember { mutableStateOf(initialShowQueue) }
    val isRound = LocalConfiguration.current.isScreenRound

    val overlay = when {
        showQueue -> WatchOverlay.Queue
        openPlaylist != null -> WatchOverlay.Playlist
        else -> WatchOverlay.None
    }

    BackHandler(enabled = overlay != WatchOverlay.None) {
        when (overlay) {
            WatchOverlay.Queue -> showQueue = false
            WatchOverlay.Playlist -> onClosePlaylist()
            WatchOverlay.None -> Unit
        }
    }

    AppScaffold(timeText = {}) {
        Box(Modifier.fillMaxSize().background(WearBg)) {
            AnimatedContent(
                targetState = overlay,
                transitionSpec = {
                    (fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                        scaleIn(tween(260, easing = FastOutSlowInEasing), initialScale = 0.96f)) togetherWith
                        (fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                            scaleOut(tween(180, easing = FastOutSlowInEasing), targetScale = 0.98f))
                },
                label = "wearOverlaySwap",
            ) { current ->
                when (current) {
                    WatchOverlay.Queue -> WatchQueuePage(
                        contextTitle = playing?.source ?: playing?.name.orEmpty(),
                        queue = queue,
                        artwork = artwork,
                        clock = clock,
                        shuffle = shuffle,
                        repeatMode = repeatMode,
                        sleepMode = sleepMode,
                        sleepEndsAtMs = sleepEndsAtMs,
                        onToggleShuffle = onToggleShuffle,
                        onCycleRepeat = onCycleRepeat,
                        onCycleSleep = onCycleSleep,
                        onSkipQueueItem = { uri ->
                            onSkipQueueItem(uri)
                            showQueue = false
                        },
                        onOpenLyrics = {
                            showQueue = false
                            scope.launch { pager.animateScrollToPage(2) }
                        },
                        onClose = { showQueue = false },
                    )
                    WatchOverlay.Playlist -> openPlaylist?.let { list ->
                        WatchPlaylistPage(
                            list = list,
                            tracks = playlistTracks,
                            error = playlistError,
                            clock = clock,
                            isRound = isRound,
                            onPlayTrack = { idx, shuffleOn ->
                                val listTracks = playlistTracks ?: return@WatchPlaylistPage
                                onPlayPlaylist(list, listTracks, idx, shuffleOn)
                                onClosePlaylist()
                                scope.launch { pager.animateScrollToPage(1) }
                            },
                            onRetry = onRetryPlaylist,
                            onClose = onClosePlaylist,
                        )
                    }
                    WatchOverlay.None -> Box(Modifier.fillMaxSize()) {
                        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
                            when (page) {
                                0 -> WatchCoverGlance(
                                    playing = playing,
                                    artwork = artwork,
                                    coverBitmap = coverBitmap,
                                    clock = clock,
                                    onTap = { scope.launch { pager.animateScrollToPage(1) } },
                                )
                                1 -> WatchControlsPage(
                                    playing = playing,
                                    error = error,
                                    artwork = artwork,
                                    coverBitmap = coverBitmap,
                                    clock = clock,
                                    saved = saved,
                                    isRound = isRound,
                                    active = pager.currentPage == 1,
                                    volume = volume,
                                    onPrevious = onPrevious,
                                    onToggle = onToggle,
                                    onNext = onNext,
                                    onSeek = onSeek,
                                    onToggleSave = onToggleSave,
                                    onOpenQueue = { showQueue = true },
                                    onSyncExtensions = onSyncExtensions,
                                    onOpenLibrary = { scope.launch { pager.animateScrollToPage(3) } },
                                )
                                2 -> WatchLyricsPage(
                                    playing = playing,
                                    lyrics = lyrics,
                                    loading = lyricsLoading,
                                    coverBitmap = coverBitmap,
                                    active = pager.currentPage == 2,
                                    onSeek = onSeek,
                                )
                                3 -> WatchLibraryPage(
                                    lists = lists,
                                    loadingUri = loadingUri,
                                    onPlay = onOpenPlaylist,
                                    onRetry = onRetry,
                                    onOpenSettings = { scope.launch { pager.animateScrollToPage(4) } },
                                )
                                else -> WatchSettingsPage(
                                    extensionsNote = extensionsNote,
                                    aboutSummary = aboutSummary,
                                    audioSource = playing?.source,
                                    sleepSummary = formatSleepSummary(sleepMode, sleepEndsAtMs),
                                    wifiPairSummary = if (wifiInitialHost.isNotBlank()) wifiInitialHost else stringResource(R.string.wear_pair_wifi_sub),
                                    onOpenWifiPair = onOpenWifiPair,
                                    onCycleSleep = onCycleSleep,
                                    onSyncExtensions = onSyncExtensions,
                                    onOpenVolume = volume.open,
                                    onRefreshStatus = onRetry,
                                )
                            }
                        }

                        // Subtle right-edge vertical dots on round watches (never overlaps controls/lists).
                        if (isRound) {
                            WatchVerticalDots(
                                count = pageCount,
                                current = pager.currentPage,
                                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 5.dp),
                            )
                        } else if (pager.currentPage != 1) {
                            WatchHorizontalDots(
                                count = pageCount,
                                current = pager.currentPage,
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun formatSleepSummary(mode: Int, endsAtMs: Long?): String = when {
    mode == WatchSleepTimer.END_OF_TRACK -> stringResource(R.string.wear_sleep_end_of_track)
    mode > 0 -> {
        val leftMin = endsAtMs?.let { ((it - System.currentTimeMillis() + 59_999L) / 60_000L).toInt().coerceAtLeast(1) } ?: mode
        stringResource(R.string.wear_sleep_minutes, leftMin)
    }
    else -> stringResource(R.string.wear_sleep_off)
}

@Composable
private fun formatSleepShort(mode: Int, endsAtMs: Long?): String? = when {
    mode == WatchSleepTimer.END_OF_TRACK -> stringResource(R.string.wear_sleep_short_end)
    mode > 0 -> {
        val leftMin = endsAtMs?.let { ((it - System.currentTimeMillis() + 59_999L) / 60_000L).toInt().coerceAtLeast(1) } ?: mode
        stringResource(R.string.wear_sleep_short_min, leftMin)
    }
    else -> null
}

/** Page 0: Full-bleed Album Cover Glance (matches Spotify Wear OS cover card). */
@Composable
private fun WatchCoverGlance(
    playing: WatchPlaying?,
    artwork: Paintable?,
    coverBitmap: ImageBitmap?,
    clock: String,
    onTap: () -> Unit,
) {
    val accent = rememberCoverAccent(coverBitmap, playing?.cover, playing?.name.orEmpty())
    val fallbackBg = lerp(accent, Color(0xFF0A0A0A), 0.72f)
    Box(
        Modifier
            .fillMaxSize()
            .background(fallbackBg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTap),
    ) {
        WatchFullArtwork(artwork, alpha = 0.92f)
        // Soft top & bottom gradient scrims for crisp time/title readability.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.58f),
                    0.26f to Color.Transparent,
                    0.56f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.92f),
                ),
            ),
        )
        Text(
            text = clock,
            color = lerp(accent, Color.White, 0.35f),
            fontFamily = WatchAppSans,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 24.dp),
        ) {
            if (playing == null) {
                Text(
                    stringResource(R.string.wear_nothing_playing),
                    color = Color.White,
                    fontFamily = WatchAppSans,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            } else {
                Text(
                    text = playing.name,
                    color = Color.White,
                    fontFamily = WatchAppSans,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(16.dp).clip(CircleShape).background(accent),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_potify_mark),
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(11.dp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = playing.artists.ifBlank { "Potify" },
                        color = lerp(accent, Color.White, 0.55f),
                        fontFamily = WatchAppSans,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Page 1: Spotify-style Playback Controls (round circular green ring OR square horizontal green bar). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WatchControlsPage(
    playing: WatchPlaying?,
    error: String?,
    artwork: Paintable?,
    coverBitmap: ImageBitmap?,
    clock: String,
    saved: Boolean,
    isRound: Boolean,
    active: Boolean,
    volume: WatchVolumeUi,
    onPrevious: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleSave: () -> Unit,
    onOpenQueue: () -> Unit,
    onSyncExtensions: () -> Unit,
    onOpenLibrary: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(active) { if (active) runCatching { focus.requestFocus() } }

    var nowElapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(playing?.playing, playing?.atElapsedMs, active) {
        while (isActive && playing?.playing == true && active) {
            nowElapsed = SystemClock.elapsedRealtime()
            delay(250L)
        }
        nowElapsed = SystemClock.elapsedRealtime()
    }
    val posMs = predictedPositionMs(playing, nowElapsed)
    val durMs = playing?.durationMs ?: 0L
    val rawProgress = if (durMs > 0L) (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f) else 0f
    val progress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(260, easing = LinearEasing),
        label = "wearProgress",
    )
    val coverAccent = rememberCoverAccent(coverBitmap, playing?.cover, playing?.name.orEmpty())
    val artistTint = lerp(coverAccent, Color.White, 0.58f)
    val isEpisode = playing?.uri?.startsWith("spotify:episode:") == true
    val seekBack15 = { onSeek((posMs - 15_000L).coerceAtLeast(0L)) }
    val seekFwd15 = { onSeek(if (durMs > 0L) (posMs + 15_000L).coerceAtMost(durMs) else posMs + 15_000L) }

    ScreenScaffold(
        scrollIndicator = {
            VolumeLevelIndicator(volumeUiState = volume.state, displayIndicatorEvents = volume.shown)
        },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(WearBg)
                .rotaryScrollable(volumeRotaryBehavior(volume.state, volume.set), focus)
                .focusRequester(focus)
                .focusable(),
        ) {
            WatchFullArtwork(artwork, alpha = if (playing != null) 0.42f else 0.12f)
            Box(
                Modifier.fillMaxSize().background(
                    Brush.radialGradient(
                        0f to Color.Black.copy(alpha = 0.25f),
                        0.68f to Color.Black.copy(alpha = 0.62f),
                        1f to Color.Black.copy(alpha = 0.94f),
                    ),
                ),
            )

            if (!isRound) {
                // Square watch layout (Apple Watch Spotify style: brand header + linear green bar).
                WatchSquareControlsBody(
                    playing = playing,
                    error = error,
                    clock = clock,
                    progress = progress,
                    accentColor = coverAccent,
                    remainingMs = (durMs - posMs).coerceAtLeast(0L),
                    saved = saved,
                    isEpisode = isEpisode,
                    onPrevious = if (isEpisode) seekBack15 else onPrevious,
                    onToggle = onToggle,
                    onNext = if (isEpisode) seekFwd15 else onNext,
                    onToggleSave = onToggleSave,
                    onOpenQueue = onOpenQueue,
                    onOpenVolume = volume.open,
                    onSyncExtensions = onSyncExtensions,
                    onOpenLibrary = onOpenLibrary,
                )
            } else {
                // Round watch layout (Spotify Wear OS style: crisp green ring + white dot thumb).
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
                ) {
                    Text(
                        text = clock,
                        color = Color.White,
                        fontFamily = WatchAppSans,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    Spacer(Modifier.height(6.dp))
                    if (playing == null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.wear_nothing_playing),
                            color = Color.White.copy(alpha = 0.85f),
                            fontFamily = WatchAppSans,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    } else {
                        Text(
                            text = playing.name,
                            color = Color.White,
                            fontFamily = WatchAppSans,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 12.dp).basicMarquee(),
                        )
                        if (playing.artists.isNotBlank()) {
                            Text(
                                text = playing.artists,
                                color = artistTint,
                                fontFamily = WatchAppSans,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 18.dp),
                            )
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    // Transport row: Prev/15s-back | Play/Pause with crisp circular green ring | Next/15s-fwd
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (isEpisode) {
                            WatchVectorButton(
                                icon = WatchIcons.Replay15,
                                label = stringResource(R.string.wear_back_15),
                                enabled = true,
                                size = 38.dp,
                                iconSize = 27.dp,
                                onClick = seekBack15,
                            )
                        } else {
                            WatchGlyphButton(
                                res = R.drawable.ic_player_back,
                                label = stringResource(R.string.wear_previous),
                                enabled = playing != null,
                                size = 38.dp,
                                iconSize = 24.dp,
                                onClick = onPrevious,
                            )
                        }
                        WatchProgressPlayButton(
                            playing = playing?.playing == true,
                            enabled = playing != null,
                            buffering = playing?.buffering == true,
                            progress = progress,
                            accentColor = coverAccent,
                            size = 66.dp,
                            onClick = onToggle,
                        )
                        if (isEpisode) {
                            WatchVectorButton(
                                icon = WatchIcons.Forward15,
                                label = stringResource(R.string.wear_forward_15),
                                enabled = true,
                                size = 38.dp,
                                iconSize = 27.dp,
                                onClick = seekFwd15,
                            )
                        } else {
                            WatchGlyphButton(
                                res = R.drawable.ic_player_skip,
                                label = stringResource(R.string.wear_next),
                                enabled = playing != null,
                                size = 38.dp,
                                iconSize = 24.dp,
                                onClick = onNext,
                            )
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    if (error != null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = error,
                                color = WearError,
                                fontFamily = WatchAppSans,
                                fontSize = 9.5.sp,
                                lineHeight = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                WatchCompactPill(stringResource(R.string.wear_sync_now), accent = true, onClick = onSyncExtensions)
                                WatchCompactPill(stringResource(R.string.wear_open_library), accent = false, onClick = onOpenLibrary)
                            }
                        }
                    } else {
                        // Bottom 3-action row with identical optical sizing (~21dp visual height) and equal 36dp touch targets.
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(bottom = 14.dp),
                        ) {
                            WatchSaveButton(
                                saved = saved,
                                enabled = playing != null && playing.uri.startsWith("spotify:track:"),
                                visualSize = 21.dp,
                                touchSize = 36.dp,
                                onClick = onToggleSave,
                            )
                            WatchGlyphButton(
                                res = R.drawable.ic_queue,
                                label = stringResource(R.string.wear_queue),
                                enabled = true,
                                size = 36.dp,
                                iconSize = 35.dp,
                                onClick = onOpenQueue,
                            )
                            WatchGlyphButton(
                                res = R.drawable.ic_volume,
                                label = stringResource(R.string.wear_volume),
                                enabled = true,
                                tint = WearAccent,
                                size = 36.dp,
                                iconSize = 35.dp,
                                onClick = volume.open,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchSquareControlsBody(
    playing: WatchPlaying?,
    error: String?,
    clock: String,
    progress: Float,
    accentColor: Color,
    remainingMs: Long,
    saved: Boolean,
    isEpisode: Boolean,
    onPrevious: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onToggleSave: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenVolume: () -> Unit,
    onSyncExtensions: () -> Unit,
    onOpenLibrary: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Potify", color = WearAccent, fontFamily = WatchAppSans, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(clock, color = Color.White, fontFamily = WatchAppSans, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = playing?.name ?: stringResource(R.string.wear_nothing_playing),
            color = Color.White,
            fontFamily = WatchAppSans,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!playing?.artists.isNullOrBlank()) {
            Text(
                text = playing.artists,
                color = WearMuted,
                fontFamily = WatchAppSans,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.24f))) {
                Box(Modifier.fillMaxWidth(progress).height(3.dp).background(accentColor))
            }
            if ((playing?.durationMs ?: 0L) > 0L) {
                Spacer(Modifier.width(6.dp))
                Text(
                    formatRemainingMs(remainingMs),
                    color = WearMuted,
                    fontFamily = WatchAppSans,
                    fontSize = 9.5.sp,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            if (isEpisode) {
                WatchVectorButton(WatchIcons.Replay15, stringResource(R.string.wear_back_15), playing != null, size = 36.dp, iconSize = 25.dp, onClick = onPrevious)
            } else {
                WatchGlyphButton(R.drawable.ic_player_back, stringResource(R.string.wear_previous), playing != null, size = 36.dp, iconSize = 22.dp, onClick = onPrevious)
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (playing != null) Color.White else Color.White.copy(alpha = 0.35f))
                    .clickable(enabled = playing != null, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onToggle),
            ) {
                Icon(
                    painter = painterResource(if (playing?.playing == true) R.drawable.ic_bc_pause else R.drawable.ic_bc_play),
                    contentDescription = stringResource(if (playing?.playing == true) R.string.wear_pause else R.string.wear_play),
                    tint = Color.Black,
                    modifier = Modifier.size(26.dp),
                )
            }
            if (isEpisode) {
                WatchVectorButton(WatchIcons.Forward15, stringResource(R.string.wear_forward_15), playing != null, size = 36.dp, iconSize = 25.dp, onClick = onNext)
            } else {
                WatchGlyphButton(R.drawable.ic_player_skip, stringResource(R.string.wear_next), playing != null, size = 36.dp, iconSize = 22.dp, onClick = onNext)
            }
        }
        Spacer(Modifier.weight(1f))
        if (error != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            ) {
                Text(
                    text = error,
                    color = WearError,
                    fontFamily = WatchAppSans,
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WatchCompactPill(stringResource(R.string.wear_sync_now), accent = true, onClick = onSyncExtensions)
                    WatchCompactPill(stringResource(R.string.wear_open_library), accent = false, onClick = onOpenLibrary)
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                WatchSaveButton(
                    saved = saved,
                    enabled = playing != null && playing.uri.startsWith("spotify:track:"),
                    visualSize = 20.dp,
                    touchSize = 34.dp,
                    onClick = onToggleSave,
                )
                WatchGlyphButton(R.drawable.ic_queue, stringResource(R.string.wear_queue), true, size = 34.dp, iconSize = 33.dp, onClick = onOpenQueue)
                WatchGlyphButton(R.drawable.ic_volume, stringResource(R.string.wear_volume), true, tint = WearAccent, size = 34.dp, iconSize = 33.dp, onClick = onOpenVolume)
            }
        }
    }
}

/** Crisp Spotify Wear OS Play/Pause button with thin circular green arc, dot thumb & resolving spinner. */
@Composable
private fun WatchProgressPlayButton(
    playing: Boolean,
    enabled: Boolean,
    buffering: Boolean = false,
    progress: Float,
    accentColor: Color,
    size: Dp,
    onClick: () -> Unit,
) {
    val spinTransition = rememberInfiniteTransition(label = "wearPlayLoad")
    val spinAngle by spinTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "wearPlaySpin",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 3.2.dp.toPx()
            val inset = stroke / 2f + 2.dp.toPx()
            val diameter = this.size.minDimension - inset * 2f
            val topLeft = Offset(inset, inset)
            val arcSize = Size(diameter, diameter)
            drawCircle(color = Color.Black.copy(alpha = if (enabled) 0.48f else 0.25f), radius = diameter / 2f)
            drawArc(
                color = Color.White.copy(alpha = if (enabled) 0.24f else 0.14f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            if (buffering && enabled) {
                drawArc(
                    color = accentColor,
                    startAngle = spinAngle - 90f,
                    sweepAngle = 100f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            } else if (enabled && progress > 0f) {
                val sweep = (progress * 360f).coerceIn(2f, 360f)
                drawArc(
                    color = accentColor,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                val rad = ((-90f + sweep) * PI / 180.0)
                val r = diameter / 2f
                val hx = center.x + (r * cos(rad)).toFloat()
                val hy = center.y + (r * sin(rad)).toFloat()
                drawCircle(color = Color.White, radius = stroke * 1.15f, center = Offset(hx, hy))
            }
        }
        Icon(
            painter = painterResource(if (playing) R.drawable.ic_bc_pause else R.drawable.ic_bc_play),
            contentDescription = stringResource(if (playing) R.string.wear_pause else R.string.wear_play),
            tint = Color.White.copy(alpha = if (enabled) (if (buffering) 0.72f else 1f) else 0.45f),
            modifier = Modifier.size(size * 0.48f),
        )
    }
}

@Composable
private fun WatchSaveButton(
    saved: Boolean,
    enabled: Boolean,
    visualSize: Dp,
    touchSize: Dp = visualSize,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(touchSize)
            .clip(CircleShape)
            .clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        if (saved) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(visualSize).clip(CircleShape).background(WearAccent),
            ) {
                Icon(Icons.Rounded.Check, stringResource(R.string.wear_saved), tint = Color.Black, modifier = Modifier.size(visualSize * 0.68f))
            }
        } else {
            // ic_add circle occupies ~81.7% of its 24x24 viewport.
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = stringResource(R.string.wear_save),
                tint = Color.White.copy(alpha = if (enabled) 0.92f else 0.40f),
                modifier = Modifier.size(visualSize * 1.22f),
            )
        }
    }
}

@Composable
private fun WatchGlyphButton(
    res: Int,
    label: String,
    enabled: Boolean,
    tint: Color = Color.White,
    size: Dp = 36.dp,
    iconSize: Dp = 22.dp,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        Icon(
            painter = painterResource(res),
            contentDescription = label,
            tint = tint.copy(alpha = if (enabled) 1f else 0.35f),
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun WatchVectorButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    tint: Color = Color.White,
    size: Dp = 36.dp,
    iconSize: Dp = 24.dp,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint.copy(alpha = if (enabled) 1f else 0.35f),
            modifier = Modifier.size(iconSize),
        )
    }
}

// ── Mobile-matching lyrics box palette & word-by-word sweep math ──

private const val LYRIC_LINE_LEAD_MS = 150L
private const val LYRIC_MIN_CONTRAST = 3.2f

private data class WatchLyricsPalette(val background: Color, val text: Color, val highlight: Color)

private fun colorContrast(a: Color, b: Color): Float {
    val la = a.luminance(); val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

private fun lyricSecondaryShade(bg: Color, highlight: Color): Color {
    val bgLum = bg.luminance()
    return if (bgLum > 0.13f) {
        var t = 0.24f
        var c = lerp(bg, Color.Black, t)
        while (colorContrast(c, bg) < 2.0f && t < 0.36f) {
            t += 0.02f
            c = lerp(bg, Color.Black, t)
        }
        c
    } else {
        var t = 0.22f
        var c = lerp(bg, highlight, t)
        while (colorContrast(c, bg) < 2.1f && t < 0.34f) {
            t += 0.02f
            c = lerp(bg, highlight, t)
        }
        while (colorContrast(c, bg) > 3.1f && t > 0.14f) {
            t -= 0.02f
            c = lerp(bg, highlight, t)
        }
        c
    }
}

private fun lyricsPaletteFor(lyrics: WatchLyrics?, accent: Color): WatchLyricsPalette {
    lyrics?.colors?.let { c ->
        val hi = Color(c.highlight)
        var bg = Color(c.background)
        var step = 0
        while (colorContrast(hi, bg) < LYRIC_MIN_CONTRAST && step < 8) {
            bg = lerp(bg, if (hi.luminance() > 0.5f) Color.Black else Color.White, 0.12f)
            step++
        }
        return WatchLyricsPalette(bg, lyricSecondaryShade(bg, hi), hi)
    }
    var bg = lerp(accent, Color.Black, 0.15f)
    var step = 0
    while (colorContrast(Color.White, bg) < LYRIC_MIN_CONTRAST && step < 8) {
        bg = lerp(bg, Color.Black, 0.12f)
        step++
    }
    return WatchLyricsPalette(bg, lyricSecondaryShade(bg, Color.White), Color.White)
}

private fun sungCharsAt(words: List<WatchLyricWord>, starts: List<Int>, posMs: Long): Float {
    var out = 0f
    for (i in words.indices) {
        val w = words[i]
        if (posMs < w.startMs) break
        val end = w.endMs.takeIf { it > w.startMs }
            ?: words.getOrNull(i + 1)?.startMs?.takeIf { it > w.startMs }
            ?: (w.startMs + 420L)
        if (posMs >= end) {
            out = (starts[i] + w.text.length).toFloat()
        } else {
            val frac = ((posMs - w.startMs).toFloat() / (end - w.startMs).toFloat()).coerceIn(0f, 1f)
            out = starts[i] + w.text.length * frac
            break
        }
    }
    return out
}

/** Synthesizes smooth character-weighted word timings when a synced line has no word timestamps. */
private fun effectiveWords(line: WatchLyricLine, nextLineMs: Long?, durationMs: Long): List<WatchLyricWord> {
    if (line.words.isNotEmpty()) return line.words
    val text = line.text
    if (text.isBlank()) return emptyList()
    val rawEnd = when {
        nextLineMs != null && nextLineMs > line.timeMs -> nextLineMs
        durationMs > line.timeMs -> durationMs
        else -> line.timeMs + 3_000L
    }
    val maxReasonable = (text.length * 105L).coerceAtLeast(1_200L)
    val span = (rawEnd - line.timeMs).coerceIn(600L, maxReasonable)
    val parts = Regex("\\S+\\s*").findAll(text).map { it.value }.toList()
    if (parts.isEmpty()) return emptyList()
    val totalChars = parts.sumOf { it.length }.coerceAtLeast(1)
    var cursor = line.timeMs
    var walkedChars = 0
    return parts.mapIndexed { idx, part ->
        walkedChars += part.length
        val end = if (idx == parts.lastIndex) line.timeMs + span
        else line.timeMs + (span * walkedChars / totalChars)
        WatchLyricWord(cursor, end.coerceAtLeast(cursor + 1L), part).also { cursor = end }
    }
}

/** Page 2: Mobile-matching Lyrics page (exact lyrics box color + smooth word-by-word karaoke sweep). */
@Composable
internal fun WatchLyricsPage(
    playing: WatchPlaying?,
    lyrics: WatchLyrics?,
    loading: Boolean,
    coverBitmap: ImageBitmap? = null,
    active: Boolean,
    onSeek: (Long) -> Unit,
) {
    val listState = rememberLazyListState()
    var nowElapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(playing?.playing, playing?.atElapsedMs, active) {
        if (active && playing?.playing == true) {
            while (isActive) {
                withFrameMillis { nowElapsed = SystemClock.elapsedRealtime() }
            }
        } else {
            nowElapsed = SystemClock.elapsedRealtime()
        }
    }
    val posMs = predictedPositionMs(playing, nowElapsed)
    val leadPosMs = posMs + LYRIC_LINE_LEAD_MS
    val lines = lyrics?.lines.orEmpty()
    val activeIdx = remember(lines, lyrics?.synced, leadPosMs) {
        if (lyrics?.synced != true || lines.isEmpty()) -1
        else lines.indexOfLast { it.timeMs <= leadPosMs }.coerceAtLeast(0)
    }

    var userBrowsingUntil by remember { mutableLongStateOf(0L) }
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) userBrowsingUntil = SystemClock.elapsedRealtime() + 4_000L
    }

    val coverAccent = rememberCoverAccent(coverBitmap, playing?.cover, playing?.name.orEmpty())
    val palette = remember(lyrics?.colors, coverAccent) { lyricsPaletteFor(lyrics, coverAccent) }
    val bgColor by animateColorAsState(
        targetValue = palette.background,
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "wearLyricsBg",
    )
    val isRound = LocalConfiguration.current.isScreenRound
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().background(bgColor)) {
        val centerOffsetPx = with(density) { (maxHeight * 0.34f).toPx().toInt() }
        var lastAutoIdx by remember { mutableIntStateOf(-1) }
        LaunchedEffect(activeIdx, active, centerOffsetPx) {
            if (active && activeIdx >= 0 && activeIdx != lastAutoIdx && SystemClock.elapsedRealtime() >= userBrowsingUntil) {
                lastAutoIdx = activeIdx
                runCatching { listState.animateScrollToItem(index = activeIdx + 1, scrollOffset = -centerOffsetPx) }
            }
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                top = if (isRound) 26.dp else 16.dp,
                bottom = if (isRound) 56.dp else 44.dp,
                start = 18.dp,
                end = if (isRound) 22.dp else 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = WatchIcons.Lyrics,
                            contentDescription = null,
                            tint = palette.highlight,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            stringResource(R.string.wear_lyrics),
                            color = palette.highlight,
                            fontFamily = WatchAppSans,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    val sub = lyrics?.provider?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.wear_lyrics_provider, it) }
                        ?: playing?.name.orEmpty()
                    if (sub.isNotBlank()) {
                        Text(
                            sub,
                            color = palette.highlight.copy(alpha = 0.72f),
                            fontFamily = WatchAppSans,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            when {
                playing == null -> item {
                    Text(
                        stringResource(R.string.wear_nothing_playing),
                        color = palette.highlight.copy(alpha = 0.78f),
                        fontFamily = WatchAppSans,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
                    )
                }
                loading -> item {
                    WatchLoadingView(modifier = Modifier.fillMaxWidth().padding(top = 18.dp))
                }
                lines.isEmpty() -> item {
                    Text(
                        stringResource(R.string.wear_no_lyrics),
                        color = palette.highlight.copy(alpha = 0.78f),
                        fontFamily = WatchAppSans,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
                    )
                }
                else -> lazyItemsIndexed(lines, key = { idx, line -> "${idx}_${line.timeMs}" }) { idx, line ->
                    if (line.text.isBlank()) return@lazyItemsIndexed
                    val isCurrent = activeIdx == idx
                    val isSung = activeIdx > idx
                    val lineScale by animateFloatAsState(
                        targetValue = if (lyrics?.synced != true || isCurrent) 1.0f else 0.94f,
                        animationSpec = tween(360, easing = FastOutSlowInEasing),
                        label = "wearLyricScale",
                    )
                    val tapModifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = lineScale
                            scaleY = lineScale
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                        }
                        .clickable(
                            enabled = lyrics?.synced == true && playing.durationMs > 0L,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSeek(line.timeMs) }

                    if (lyrics?.synced == true && isCurrent) {
                        val nextMs = lines.getOrNull(idx + 1)?.timeMs
                        val words = remember(line, nextMs, playing.durationMs) {
                            effectiveWords(line, nextMs, playing.durationMs)
                        }
                        val shown = remember(words, line.text) {
                            if (words.isNotEmpty()) words.joinToString("") { it.text }.trimEnd() else line.text
                        }
                        val starts = remember(words) {
                            var c = 0
                            words.map { w -> c.also { c += w.text.length } }
                        }
                        var textLayout by remember(shown) { mutableStateOf<TextLayoutResult?>(null) }
                        Box(modifier = tapModifier) {
                            // Unsung base copy in mobile's harmonious secondary shade.
                            Text(
                                text = shown,
                                color = palette.text,
                                fontFamily = WatchAppSans,
                                fontSize = 14.5.sp,
                                lineHeight = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                onTextLayout = { textLayout = it },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            // Word-by-word karaoke highlight wipe matching mobile LyricsScreen.
                            Text(
                                text = shown,
                                color = palette.highlight,
                                fontFamily = WatchAppSans,
                                fontSize = 14.5.sp,
                                lineHeight = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.fillMaxWidth().drawWithContent {
                                    val l = textLayout ?: return@drawWithContent
                                    if (words.isEmpty()) { drawContent(); return@drawWithContent }
                                    val off = sungCharsAt(words, starts, leadPosMs).coerceAtMost(shown.length.toFloat())
                                    if (off <= 0f) return@drawWithContent
                                    if (off >= shown.length) { drawContent(); return@drawWithContent }
                                    val whole = off.toInt()
                                    val row = l.getLineForOffset(whole)
                                    val x0 = l.getHorizontalPosition(whole, true)
                                    val x1 = if (whole + 1 < shown.length && l.getLineForOffset(whole + 1) == row) {
                                        l.getHorizontalPosition(whole + 1, true)
                                    } else l.getLineRight(row)
                                    val x = x0 + (x1 - x0) * (off - whole)
                                    val path = Path()
                                    for (r in 0 until row) {
                                        path.addRect(Rect(0f, l.getLineTop(r), size.width, l.getLineBottom(r)))
                                    }
                                    path.addRect(Rect(0f, l.getLineTop(row), x, l.getLineBottom(row)))
                                    clipPath(path) { this@drawWithContent.drawContent() }
                                },
                            )
                        }
                    } else {
                        val targetColor = when {
                            lyrics?.synced != true -> palette.highlight.copy(alpha = 0.92f)
                            isSung -> lerp(palette.text, palette.highlight, 0.55f)
                            else -> palette.text
                        }
                        val lineColor by animateColorAsState(
                            targetValue = targetColor,
                            animationSpec = tween(360, easing = FastOutSlowInEasing),
                            label = "wearLyricColor",
                        )
                        Text(
                            text = line.text,
                            color = lineColor,
                            fontFamily = WatchAppSans,
                            fontSize = 14.5.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = tapModifier,
                        )
                    }
                }
            }
        }
        // Soft top & bottom fades using the exact lyrics card background color.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(22.dp)
                .background(Brush.verticalGradient(0f to bgColor.copy(alpha = 0.92f), 1f to Color.Transparent)),
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(if (isRound) 24.dp else 30.dp)
                .background(Brush.verticalGradient(0f to Color.Transparent, 1f to bgColor)),
        )
    }
}

/** Page 3: Spotify-styled Your Library (Liked Songs, Your Episodes, playlists). */
@Composable
internal fun WatchLibraryPage(
    lists: Result<List<WatchList>>?,
    onPlay: (WatchList) -> Unit,
    onRetry: () -> Unit,
    loadingUri: String? = null,
    onOpenSettings: () -> Unit = {},
) {
    val state = rememberLazyListState()
    val isRound = LocalConfiguration.current.isScreenRound
    ScreenScaffold(scrollState = state, scrollIndicator = {}) { _ ->
        LazyColumn(
            state = state,
            contentPadding = PaddingValues(
                top = if (isRound) 24.dp else 12.dp,
                bottom = if (isRound) 40.dp else 24.dp,
                start = if (isRound) 16.dp else 12.dp,
                end = if (isRound) 22.dp else 14.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize().background(WearBg),
        ) {
            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_library_filled),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.wear_your_library),
                        color = Color.White,
                        fontFamily = WatchAppSans,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            when {
                lists == null -> item {
                    WatchLoadingView(modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                }
                lists.isFailure -> item {
                    WatchErrorView(
                        message = stringResource(R.string.wear_no_phone),
                        onRetry = onRetry,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    )
                }
                else -> lazyItems(lists.getOrThrow(), key = { it.uri }) { list ->
                    val isLiked = list.uri == "spotify:collection:tracks"
                    val isEpisodes = list.uri == "spotify:collection:episodes" || list.name.equals("Your Episodes", ignoreCase = true)
                    WatchLibraryRow(
                        list = list,
                        isLiked = isLiked,
                        isEpisodes = isEpisodes,
                        loading = loadingUri == list.uri,
                        onClick = { onPlay(list) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item {
                Spacer(Modifier.height(4.dp))
                WatchPillAction(
                    label = stringResource(R.string.wear_settings),
                    accent = false,
                    onClick = onOpenSettings,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun WatchLibraryRow(
    list: WatchList,
    isLiked: Boolean,
    isEpisodes: Boolean = false,
    loading: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        WatchListCover(list = list, size = 38.dp, isLiked = isLiked, isEpisodes = isEpisodes)
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(
                text = list.name,
                color = if (isLiked) WearAccent else Color.White,
                fontFamily = WatchAppSans,
                fontSize = 13.5.sp,
                fontWeight = if (isLiked) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (list.subtitle.isNotBlank()) {
                Text(
                    text = list.subtitle,
                    color = WearMuted,
                    fontFamily = WatchAppSans,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (loading) {
            Spacer(Modifier.width(6.dp))
            WatchSpinner(size = 14.dp, color = WearAccent)
        }
    }
}

/** Page 4: Minimal Spotify-styled Settings page on OLED black. */
@Composable
internal fun WatchSettingsPage(
    extensionsNote: String,
    aboutSummary: String = "Potify Wear",
    audioSource: String?,
    sleepSummary: String,
    wifiPairSummary: String,
    onOpenWifiPair: () -> Unit,
    onCycleSleep: () -> Unit,
    onSyncExtensions: () -> Unit,
    onOpenVolume: () -> Unit,
    onRefreshStatus: () -> Unit = {},
) {
    val state = rememberLazyListState()
    val isRound = LocalConfiguration.current.isScreenRound
    ScreenScaffold(scrollState = state, scrollIndicator = {}) { _ ->
        LazyColumn(
            state = state,
            contentPadding = PaddingValues(
                top = if (isRound) 24.dp else 12.dp,
                bottom = if (isRound) 40.dp else 24.dp,
                start = if (isRound) 20.dp else 14.dp,
                end = if (isRound) 24.dp else 14.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize().background(WearBg),
        ) {
            item {
                Text(
                    stringResource(R.string.wear_settings),
                    color = Color.White,
                    fontFamily = WatchAppSans,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                WatchSettingRow(
                    title = stringResource(R.string.wear_extensions_sync),
                    subtitle = extensionsNote,
                    onClick = onSyncExtensions,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                WatchSettingRow(
                    title = stringResource(R.string.wear_pair_wifi),
                    subtitle = wifiPairSummary,
                    onClick = onOpenWifiPair,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                WatchSettingRow(
                    title = stringResource(R.string.wear_sleep_timer),
                    subtitle = sleepSummary,
                    onClick = onCycleSleep,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                WatchSettingRow(
                    title = stringResource(R.string.wear_volume),
                    subtitle = null,
                    onClick = onOpenVolume,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                WatchSettingRow(
                    title = stringResource(R.string.wear_audio_source),
                    subtitle = audioSource?.takeIf { it.isNotBlank() } ?: stringResource(R.string.wear_source_engine),
                    onClick = {},
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                WatchSettingRow(
                    title = stringResource(R.string.wear_about),
                    subtitle = aboutSummary,
                    onClick = onRefreshStatus,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun WatchSettingRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(vertical = 2.dp),
    ) {
        Text(title, color = Color.White, fontFamily = WatchAppSans, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, color = WearMuted, fontFamily = WatchAppSans, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Playlist detail overlay inspired by Spotify Wear OS (cover art, green Play, Shuffle, top/bottom Back icons). */
@Composable
private fun WatchPlaylistPage(
    list: WatchList,
    tracks: List<WatchTrack>?,
    error: String?,
    clock: String,
    isRound: Boolean,
    onPlayTrack: (Int, Boolean?) -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    val state = rememberLazyListState()
    val isLiked = list.uri == "spotify:collection:tracks"
    val isEpisodes = list.uri == "spotify:collection:episodes" || list.name.equals("Your Episodes", ignoreCase = true)
    val coverPaintable = if (isLiked || isEpisodes) null else list.cover?.let { remember(it) { CoilPaintable(it) } }
    val bgTint = when {
        isLiked -> Color(0xFF4F38B0).copy(alpha = 0.72f)
        isEpisodes -> Color(0xFF006450).copy(alpha = 0.72f)
        else -> seedBg(list.name).copy(alpha = 0.65f)
    }
    val countLine = tracks?.let {
        val dur = formatDurationSummary(it)
        if (dur.isNotBlank()) stringResource(R.string.wear_songs_count_duration, it.size, dur) else "${it.size} songs"
    } ?: list.subtitle

    ScreenScaffold(scrollState = state, scrollIndicator = {}) { _ ->
        Box(Modifier.fillMaxSize().background(WearBg)) {
            WatchFullArtwork(coverPaintable, alpha = 0.24f)
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0f to bgTint, 0.45f to Color.Black.copy(alpha = 0.85f), 1f to WearBg),
                ),
            )
            LazyColumn(
                state = state,
                contentPadding = PaddingValues(
                    top = if (isRound) 20.dp else 10.dp,
                    bottom = if (isRound) 40.dp else 26.dp,
                    start = if (isRound) 16.dp else 12.dp,
                    end = if (isRound) 20.dp else 14.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (!isRound) {
                    item {
                        WatchSquareBackHeader(
                            title = list.name,
                            clock = clock,
                            onBack = onClose,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        ) {
                            WatchListCover(list = list, size = 54.dp, isLiked = isLiked, isEpisodes = isEpisodes)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                WatchCircleAction(
                                    size = 34.dp,
                                    background = WearCard,
                                    onClick = { onPlayTrack(0, true) },
                                ) {
                                    Icon(painterResource(R.drawable.ic_player_shuffle), stringResource(R.string.wear_shuffle), tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                                WatchCircleAction(
                                    size = 46.dp,
                                    background = WearAccent,
                                    onClick = { onPlayTrack(0, false) },
                                ) {
                                    Icon(painterResource(R.drawable.ic_bc_play), stringResource(R.string.wear_play_all), tint = Color.Black, modifier = Modifier.size(24.dp))
                                }
                            }
                        }
                    }
                    item {
                        Column(Modifier.fillMaxWidth()) {
                            Text(list.name, color = Color.White, fontFamily = WatchAppSans, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (countLine.isNotBlank()) {
                                Text(countLine, color = WearMuted, fontFamily = WatchAppSans, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                } else {
                    item {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            WatchListCover(list = list, size = 48.dp, isLiked = isLiked, isEpisodes = isEpisodes)
                            Spacer(Modifier.height(5.dp))
                            if (countLine.isNotBlank()) {
                                Text(countLine, color = WearMuted, fontFamily = WatchAppSans, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        ) {
                            Text(
                                list.name,
                                color = Color.White,
                                fontFamily = WatchAppSans,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 10.dp),
                            )
                            WatchCircleAction(
                                size = 44.dp,
                                background = WearAccent,
                                onClick = { onPlayTrack(0, false) },
                            ) {
                                Icon(painterResource(R.drawable.ic_bc_play), stringResource(R.string.wear_play_all), tint = Color.Black, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                    item {
                        // Top Back icon directly before Shuffle as requested.
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        ) {
                            WatchIconBackButton(onClick = onClose, size = 34.dp)
                            Spacer(Modifier.width(12.dp))
                            WatchCircleAction(
                                size = 34.dp,
                                background = WearCard,
                                onClick = { onPlayTrack(0, true) },
                            ) {
                                Icon(painterResource(R.drawable.ic_player_shuffle), stringResource(R.string.wear_shuffle), tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                when {
                    tracks == null && error == null -> item {
                        WatchLoadingView(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp))
                    }
                    error != null -> item {
                        WatchErrorView(message = error, onRetry = onRetry, modifier = Modifier.fillMaxWidth())
                    }
                    else -> lazyItemsIndexed(tracks.orEmpty(), key = { idx, t -> "${idx}_${t.uri}" }) { idx, t ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onPlayTrack(idx, false) }
                                .padding(horizontal = 4.dp, vertical = 3.dp),
                        ) {
                            WatchThumb(url = t.cover, seed = t.name, size = 30.dp)
                            Column(Modifier.weight(1f).padding(start = 9.dp)) {
                                Text(t.name, color = Color.White, fontFamily = WatchAppSans, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(t.artists.joinToString(", "), color = WearMuted, fontFamily = WatchAppSans, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                item {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                        WatchIconBackButton(onClick = onClose, size = 34.dp)
                    }
                }
            }
        }
    }
}

/** Queue overlay matching Spotify Wear OS ("Queue / Playing <context>" + Shuffle/Repeat/Sleep timer + blurred art). */
@Composable
private fun WatchQueuePage(
    contextTitle: String,
    queue: List<WatchTrack>,
    artwork: Paintable?,
    clock: String,
    shuffle: Boolean,
    repeatMode: Int,
    sleepMode: Int,
    sleepEndsAtMs: Long?,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onCycleSleep: () -> Unit,
    onSkipQueueItem: (String) -> Unit,
    onOpenLyrics: () -> Unit,
    onClose: () -> Unit,
) {
    val state = rememberLazyListState()
    val sleepBadge = formatSleepShort(sleepMode, sleepEndsAtMs)
    val isRound = LocalConfiguration.current.isScreenRound
    ScreenScaffold(scrollState = state, scrollIndicator = {}) { _ ->
        Box(Modifier.fillMaxSize().background(WearBg)) {
            WatchFullArtwork(artwork, alpha = 0.20f)
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.5f to Color.Black.copy(alpha = 0.72f), 1f to WearBg),
                ),
            )
            LazyColumn(
                state = state,
                contentPadding = PaddingValues(
                    top = if (isRound) 18.dp else 10.dp,
                    bottom = if (isRound) 38.dp else 24.dp,
                    start = 16.dp,
                    end = 18.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        WatchIconBackButton(onClick = onClose, size = 30.dp)
                        Spacer(Modifier.height(3.dp))
                        Text(clock, color = WearMuted, fontFamily = WatchAppSans, fontSize = 10.5.sp)
                        Text(stringResource(R.string.wear_queue), color = Color.White, fontFamily = WatchAppSans, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                        if (contextTitle.isNotBlank()) {
                            Text(
                                stringResource(R.string.wear_queue_playing, contextTitle),
                                color = WearMuted,
                                fontFamily = WatchAppSans,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.padding(vertical = 2.dp),
                        ) {
                            WatchQueueToggle(
                                res = R.drawable.ic_player_shuffle,
                                label = stringResource(R.string.wear_shuffle),
                                active = shuffle,
                                badge = null,
                                onClick = onToggleShuffle,
                            )
                            WatchQueueToggle(
                                res = R.drawable.ic_repeat,
                                label = stringResource(R.string.wear_repeat),
                                active = repeatMode != WatchLocal.REPEAT_OFF,
                                badge = if (repeatMode == WatchLocal.REPEAT_ONE) "1" else null,
                                onClick = onCycleRepeat,
                            )
                            WatchQueueToggle(
                                res = R.drawable.ic_sleep_timer,
                                label = stringResource(R.string.wear_sleep_timer),
                                active = sleepMode != WatchSleepTimer.OFF,
                                badge = sleepBadge,
                                onClick = onCycleSleep,
                            )
                        }
                    }
                }
                if (queue.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.wear_queue_empty),
                            color = WearMuted,
                            fontFamily = WatchAppSans,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        )
                    }
                } else {
                    lazyItems(queue, key = { it.uri }) { t ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                    onSkipQueueItem(t.uri)
                                }
                                .padding(vertical = 2.dp),
                        ) {
                            WatchThumb(url = t.cover, seed = t.name, size = 30.dp)
                            Column(Modifier.weight(1f).padding(start = 9.dp)) {
                                Text(t.name, color = Color.White, fontFamily = WatchAppSans, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(t.artists.joinToString(", "), color = WearMuted, fontFamily = WatchAppSans, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                item {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 6.dp),
                    ) {
                        WatchCompactPill(
                            label = stringResource(R.string.wear_lyrics),
                            accent = false,
                            icon = WatchIcons.Lyrics,
                            onClick = onOpenLyrics,
                        )
                        WatchIconBackButton(onClick = onClose, size = 30.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchIconBackButton(onClick: () -> Unit, size: Dp = 32.dp) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        Text(
            "‹",
            color = Color.White,
            fontFamily = WatchAppSans,
            fontSize = (size.value * 0.62f).sp,
            fontWeight = FontWeight.Bold,
            lineHeight = (size.value * 0.62f).sp,
            modifier = Modifier.padding(bottom = 2.dp),
        )
    }
}

@Composable
private fun WatchSquareBackHeader(title: String, clock: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onBack)
            .padding(vertical = 2.dp),
    ) {
        Text("‹", color = WearAccent, fontFamily = WatchAppSans, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 4.dp))
        Text(
            title,
            color = WearAccent,
            fontFamily = WatchAppSans,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        Text(clock, color = Color.White, fontFamily = WatchAppSans, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun WatchCircleAction(size: Dp, background: Color, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(background)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) { content() }
}

/** Silky-smooth 60fps thin rotating breathing arc. */
@Composable
private fun WatchLoadingView(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "wearSmoothLoad")
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(950, easing = LinearEasing), RepeatMode.Restart),
        label = "wearSmoothSpin",
    )
    val sweep by transition.animateFloat(
        initialValue = 38f,
        targetValue = 235f,
        animationSpec = infiniteRepeatable(tween(820, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "wearSmoothSweep",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        Canvas(Modifier.size(34.dp)) {
            val stroke = 3.dp.toPx()
            val inset = stroke / 2f
            val d = size.minDimension - stroke
            drawArc(
                color = WearAccent.copy(alpha = 0.16f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(d, d),
                style = Stroke(width = stroke),
            )
            drawArc(
                color = WearAccent,
                startAngle = spin - 90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(d, d),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.wear_loading),
            color = WearMuted,
            fontFamily = WatchAppSans,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/** Outlined-pill OLED error screen matching Spotify Wear OS ("Something went wrong" + outlined "Try again"). */
@Composable
private fun WatchErrorView(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.padding(horizontal = 8.dp),
    ) {
        Text(
            stringResource(R.string.wear_something_went_wrong),
            color = Color.White,
            fontFamily = WatchAppSans,
            fontSize = 14.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(5.dp))
        Text(
            message,
            color = WearMuted,
            fontFamily = WatchAppSans,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .border(1.5.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(50))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onRetry)
                .padding(horizontal = 22.dp, vertical = 9.dp),
        ) {
            Text(
                stringResource(R.string.wear_retry),
                color = Color.White,
                fontFamily = WatchAppSans,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun WatchQueueToggle(
    res: Int,
    label: String,
    active: Boolean,
    badge: String?,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Icon(
            painter = painterResource(res),
            contentDescription = label,
            tint = if (active) WearAccent else Color.White,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.height(2.dp))
        Box(contentAlignment = Alignment.Center, modifier = Modifier.height(11.dp)) {
            when {
                !badge.isNullOrBlank() -> Text(
                    badge,
                    color = WearAccent,
                    fontFamily = WatchAppSans,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                active -> Box(Modifier.size(4.dp).clip(CircleShape).background(WearAccent))
            }
        }
    }
}

@Composable
private fun WatchCompactPill(
    label: String,
    accent: Boolean,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val contentColor = if (accent) Color.Black else Color.White
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (accent) WearAccent else WearCard)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(12.dp),
            )
        }
        Text(
            label,
            color = contentColor,
            fontFamily = WatchAppSans,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
private fun WatchSpinner(size: Dp, color: Color) {
    val transition = rememberInfiniteTransition(label = "wearSpinner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "wearSpinnerAngle",
    )
    Canvas(Modifier.size(size)) {
        val stroke = 2.dp.toPx()
        val inset = stroke / 2f
        val d = this.size.minDimension - stroke
        drawArc(
            color = color.copy(alpha = 0.25f),
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(d, d),
            style = Stroke(width = stroke),
        )
        drawArc(
            color = color,
            startAngle = angle,
            sweepAngle = 105f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(d, d),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun WatchPillAction(
    label: String,
    accent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: (@Composable () -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (accent) WearAccent else WearCard)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        if (icon != null) {
            icon()
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label,
            color = if (accent) Color.Black else Color.White,
            fontFamily = WatchAppSans,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/** 2-step Potify Wear OS welcome flow: brand welcome -> connect with phone (Data Layer or Wi-Fi). */
@Composable
private fun WatchWelcomeScreen(
    step: Int,
    connecting: Boolean,
    error: String?,
    onNext: () -> Unit,
    onConnect: () -> Unit,
    onWifiPair: () -> Unit,
    onSkip: () -> Unit,
) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val isRound = LocalConfiguration.current.isScreenRound
    ScreenScaffold(scrollState = state, scrollIndicator = {}) { padding ->
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    0f to WearAccent.copy(alpha = 0.24f),
                    0.58f to WearBg,
                    1f to WearBg,
                ),
            ),
        ) {
            if (step == 0) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = if (isRound) 22.dp else 16.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(46.dp).clip(CircleShape).background(WearAccent),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_potify_mark),
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.app_name),
                        color = Color.White,
                        fontFamily = WatchAppSans,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        stringResource(R.string.wear_welcome_tagline),
                        color = WearMuted,
                        fontFamily = WatchAppSans,
                        fontSize = 11.5.sp,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(14.dp))
                    WatchPillAction(
                        label = stringResource(R.string.wear_get_started),
                        accent = true,
                        onClick = onNext,
                        modifier = Modifier.fillMaxWidth(0.86f),
                    )
                }
            } else {
                TransformingLazyColumn(
                    state = state,
                    contentPadding = PaddingValues(
                        top = padding.calculateTopPadding() + 14.dp,
                        bottom = padding.calculateBottomPadding() + 20.dp,
                        start = if (isRound) 20.dp else 14.dp,
                        end = if (isRound) 20.dp else 14.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        if (connecting) {
                            WatchLoadingView(modifier = Modifier.fillMaxWidth().padding(top = 6.dp).transformedHeight(this, spec))
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(34.dp).clip(CircleShape).background(WearAccent),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_potify_mark),
                                        contentDescription = null,
                                        tint = Color.Black,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    stringResource(R.string.wear_connect_title),
                                    color = Color.White,
                                    fontFamily = WatchAppSans,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    error ?: stringResource(R.string.wear_connect_body),
                                    color = if (error != null) WearError else WearMuted,
                                    fontFamily = WatchAppSans,
                                    fontSize = 10.5.sp,
                                    lineHeight = 13.5.sp,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                    if (!connecting) {
                        item {
                            WatchPillAction(
                                label = stringResource(R.string.wear_pair_wifi),
                                accent = true,
                                onClick = onWifiPair,
                                modifier = Modifier.fillMaxWidth(0.90f).transformedHeight(this, spec),
                            )
                        }
                        item {
                            WatchPillAction(
                                label = stringResource(R.string.wear_connect_action),
                                accent = false,
                                onClick = onConnect,
                                modifier = Modifier.fillMaxWidth(0.84f).transformedHeight(this, spec),
                            )
                        }
                    }
                    item {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth(0.72f)
                                .clip(RoundedCornerShape(50))
                                .border(1.2.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50))
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onSkip)
                                .padding(vertical = 7.dp)
                                .transformedHeight(this, spec),
                        ) {
                            Text(
                                stringResource(R.string.wear_skip),
                                color = Color.White,
                                fontFamily = WatchAppSans,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Watch-friendly 2-step numeric keypad to pair directly with the phone over local Wi-Fi. */
@Composable
private fun WatchWifiPairPage(
    initialHost: String,
    pairing: Boolean,
    error: String?,
    onSubmit: (String, String) -> Unit,
    onClose: () -> Unit,
) {
    val cfg = LocalConfiguration.current
    val compact = cfg.screenHeightDp <= 205
    val keyH = if (compact) 21.dp else 24.dp
    val keyW = if (compact) 36.dp else 42.dp
    val gap = if (compact) 2.5.dp else 3.dp
    var step by remember { mutableIntStateOf(0) } // 0 = phone IP, 1 = 6-digit code
    var ip by remember(initialHost) { mutableStateOf(initialHost.ifBlank { "192.168." }) }
    var code by remember { mutableStateOf("") }
    BackHandler(onBack = { if (step == 1) step = 0 else onClose() })

    Box(Modifier.fillMaxSize().background(WearBg), contentAlignment = Alignment.Center) {
        if (pairing) {
            WatchLoadingView()
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (compact) 12.dp else 18.dp, vertical = if (compact) 6.dp else 10.dp),
            ) {
                Text(
                    text = stringResource(if (step == 0) R.string.wear_pair_phone_ip else R.string.wear_pair_enter_code),
                    color = WearAccent,
                    fontFamily = WatchAppSans,
                    fontSize = if (compact) 10.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Spacer(Modifier.height(1.dp))
                val shown = if (step == 0) {
                    ip.ifBlank { "192.168." }
                } else {
                    val padded = code.padEnd(6, '_')
                    "${padded.take(3)} ${padded.drop(3)}"
                }
                Text(
                    text = shown,
                    color = Color.White,
                    fontFamily = WatchAppSans,
                    fontSize = when {
                        step == 0 && compact -> 13.sp
                        step == 0 -> 14.sp
                        compact -> 14.5.sp
                        else -> 16.sp
                    },
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
                Text(
                    text = stringResource(R.string.wear_pair_guide),
                    color = WearMuted,
                    fontFamily = WatchAppSans,
                    fontSize = if (compact) 8.sp else 8.8.sp,
                    lineHeight = if (compact) 9.5.sp else 10.5.sp,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                )
                if (!error.isNullOrBlank()) {
                    Text(
                        text = error,
                        color = WearError,
                        fontFamily = WatchAppSans,
                        fontSize = 8.5.sp,
                        lineHeight = 9.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(if (compact) 2.dp else 4.dp))
                val rows = if (step == 0) {
                    listOf(
                        listOf("1", "2", "3"),
                        listOf("4", "5", "6"),
                        listOf("7", "8", "9"),
                        listOf(".", "0", ":"),
                    )
                } else {
                    listOf(
                        listOf("1", "2", "3"),
                        listOf("4", "5", "6"),
                        listOf("7", "8", "9"),
                        listOf("←", "0", "⌫"),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            row.forEach { key ->
                                WatchKeyButton(key, width = keyW, height = keyH) {
                                    when {
                                        key == "←" -> step = 0
                                        key == "⌫" && step == 0 -> ip = ip.dropLast(1)
                                        key == "⌫" && step == 1 -> code = code.dropLast(1)
                                        step == 0 && ip.length < 21 -> ip += key
                                        step == 1 && code.length < 6 -> code += key
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(if (compact) 4.dp else 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (step == 0) {
                        WatchCompactPill("⌫", accent = false) { ip = ip.dropLast(1) }
                        WatchCompactPill(stringResource(R.string.wear_next_step), accent = true) { step = 1 }
                        WatchCompactPill("×", accent = false, onClick = onClose)
                    } else {
                        WatchCompactPill(stringResource(R.string.wear_back), accent = false) { step = 0 }
                        WatchCompactPill(stringResource(R.string.wear_pair_action), accent = true) {
                            if (code.length == 6) onSubmit(ip, code)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchKeyButton(label: String, width: Dp = 40.dp, height: Dp = 26.dp, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(7.dp))
            .background(WearCard)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        Text(
            label,
            color = Color.White,
            fontFamily = WatchAppSans,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun WatchListCover(list: WatchList, size: Dp, isLiked: Boolean, isEpisodes: Boolean) {
    when {
        isLiked -> Image(
            painter = painterResource(R.drawable.ic_liked_songs_s),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(RoundedCornerShape(4.dp)),
        )
        isEpisodes -> Image(
            painter = painterResource(R.drawable.episodes_cover),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(RoundedCornerShape(4.dp)),
        )
        else -> WatchThumb(url = list.cover, seed = list.name, size = size)
    }
}

@Composable
private fun WatchThumb(url: String?, seed: String, size: Dp) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).clip(shape).background(seedBg(seed)),
    ) {
        if (!url.isNullOrBlank()) {
            val painter = remember(url) { CoilPaintable(url) }.rememberPainter()
            Image(painter = painter, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_potify_mark),
                contentDescription = null,
                tint = seedAccent(seed).copy(alpha = 0.72f),
                modifier = Modifier.size(size * 0.48f),
            )
        }
    }
}

@Composable
private fun WatchFullArtwork(artwork: Paintable?, alpha: Float) {
    // Always draw Coil/Bitmap painters even while intrinsicSize starts as Unspecified.
    Crossfade(targetState = artwork, animationSpec = tween(320, easing = FastOutSlowInEasing), label = "wearArt") { current ->
        val painter = current?.rememberPainter() ?: return@Crossfade
        Image(
            painter = painter,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = alpha,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun WatchVerticalDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        repeat(count) { i ->
            Box(
                Modifier
                    .size(if (i == current) 5.dp else 4.dp)
                    .clip(CircleShape)
                    .background(if (i == current) Color.White else Color.White.copy(alpha = 0.35f)),
            )
        }
    }
}

@Composable
private fun WatchHorizontalDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        repeat(count) { i ->
            Box(
                Modifier
                    .size(if (i == current) 4.5.dp else 3.5.dp)
                    .clip(CircleShape)
                    .background(if (i == current) Color.White else Color.White.copy(alpha = 0.35f)),
            )
        }
    }
}
