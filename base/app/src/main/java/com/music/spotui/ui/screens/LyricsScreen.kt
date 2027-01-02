package com.music.spotui.ui.screens

import com.music.spotui.ui.components.secondaryClick
import com.music.spotui.ui.look.lastPress
import com.music.spotui.ui.look.tapTime
import com.music.spotui.ui.look.toSwept
import com.music.spotui.ui.components.pressable
import androidx.compose.ui.res.stringResource

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.rounded.Abc
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import com.music.spotui.data.entity.LyricWord
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.music.spotui.data.api.LyricsApi
import com.music.spotui.data.entity.LyricLine
import com.music.spotui.data.entity.Lyrics
import com.music.spotui.data.preferences.LyricsRomanizationPref
import com.music.spotui.data.preferences.getLyricTranslateLang
import com.music.spotui.data.preferences.isLyricsExtraSources
import com.music.spotui.data.preferences.setLyricsExtraSources
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.components.ShareTarget
import com.music.spotui.ui.components.SpotifyCode
import com.music.spotui.ui.components.rememberFrameClock
import com.music.spotui.ui.components.shareLyricLines
import com.music.spotui.ui.viewmodel.LyricsViewModel
import app.myspoti.engine.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.util.Locale

/**
 * Spotify's lyrics, as the official Android app shows them: the lyrics card in the
 * Now Playing scroll and the full-screen view, both on the track's own colour
 * (color-lyrics `colors`). Sung and current lines are in the highlight colour,
 * upcoming lines in the text colour; tapping a line seeks to it.
 */

/** The three colours of a lyrics view: background, upcoming text, sung / current text. */
private data class LyricsPalette(val background: Color, val text: Color, val highlight: Color)

private fun paletteFor(lyrics: Lyrics?, accent: Color): LyricsPalette {
    lyrics?.colors?.let { c ->
        // Spotify's colours for the song, with the sung highlight kept readable: on some songs the
        // background is light enough for white words to fade into it. The background is darkened
        // only as much as that takes.
        val hi = Color(c.highlight)
        var bg = Color(c.background)
        var step = 0
        while (contrast(hi, bg) < MIN_CONTRAST && step < 8) { bg = lerp(bg, if (hi.luminance() > 0.5f) Color.Black else Color.White, 0.12f); step++ }
        // Upcoming lines stay a balanced lighter or darker shade of the box colour itself:
        // neither too dark/muddy on bright cards nor too bright/washed on dark cards.
        val text = secondaryShade(bg, hi)
        return LyricsPalette(bg, text, hi)
    }
    // No Spotify colours (fallback source): the artwork colour, like Spotify's own fallback.
    val bg = lerp(accent, Color.Black, 0.15f)
    val text = secondaryShade(bg, Color.White)
    return LyricsPalette(bg, text, Color.White)
}

/**
 * Computes a harmonious muted shade of [bg] for non-playing lyric lines that sits cleanly in a
 * readable mid-contrast band (never too dark or too washed out).
 */
internal fun secondaryShade(bg: Color, highlight: Color): Color {
    val bgLum = bg.luminance()
    return if (bgLum > 0.13f) {
        // Brighter card: darken gently toward black so it reads clearly without turning muddy black.
        var t = 0.24f
        var c = lerp(bg, Color.Black, t)
        while (contrast(c, bg) < 2.0f && t < 0.36f) {
            t += 0.02f
            c = lerp(bg, Color.Black, t)
        }
        c
    } else {
        // Darker card: tint lightly toward highlight/white without jumping too close to full brightness.
        var t = 0.22f
        var c = lerp(bg, highlight, t)
        while (contrast(c, bg) < 2.1f && t < 0.34f) {
            t += 0.02f
            c = lerp(bg, highlight, t)
        }
        while (contrast(c, bg) > 3.1f && t > 0.14f) {
            t -= 0.02f
            c = lerp(bg, highlight, t)
        }
        c
    }
}

/** WCAG contrast ratio of two colours (1 = the same, 21 = black on white). */
private fun contrast(a: Color, b: Color): Float {
    val la = a.luminance(); val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

/** What the sung (and karaoke) words need against the background to read at a glance. */
private const val MIN_CONTRAST = 3.2f

/** Playback position, re-read on every vsync frame while playing (smooth 60/120Hz animation). */
@Composable
private fun rememberPosition(running: Boolean): () -> Long {
    val frame = rememberFrameClock(running, fps = 60)
    return remember(frame) {
        // What is heard: Bluetooth plays it a little later than the player is.
        { frame.value; (SongPlayer.getCurrentPosition() - com.music.spotui.di.OutputLag.ms()).coerceAtLeast(0L) }
    }
}

/**
 * How early a line turns current and a word lights, the same for both: words lit only when sung,
 * after their line had turned current early, looked late next to line-timed lyrics (reported).
 */
private const val LINE_LEAD_MS = 150L

private fun activeIndexFor(lyrics: Lyrics, positionMs: Long): Int {
    if (!lyrics.synced) return -1
    // Binary search: last line starting at or before the position.
    var lo = 0
    var hi = lyrics.lines.size - 1
    var found = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (lyrics.lines[mid].timeMs <= positionMs + LINE_LEAD_MS) { found = mid; lo = mid + 1 } else hi = mid - 1
    }
    return found
}

/**
 * How many characters of a word-timed line are lit at [p] (ms): interpolates smoothly within
 * each word's active duration so karaoke sweeps continuously at display refresh rate.
 */
private fun sungChars(words: List<LyricWord>, starts: List<Int>, p: Long): Float {
    var out = 0f
    for (i in words.indices) {
        val w = words[i]
        if (p < w.startMs) break
        val end = w.endMs.takeIf { it > w.startMs }
            ?: words.getOrNull(i + 1)?.startMs?.takeIf { it > w.startMs }
            ?: (w.startMs + 420L)
        if (p >= end) {
            out = (starts[i] + w.text.length).toFloat()
        } else {
            val frac = ((p - w.startMs).toFloat() / (end - w.startMs).toFloat()).coerceIn(0f, 1f)
            out = starts[i] + w.text.length * frac
            break
        }
    }
    return out
}

/** Seek to a tapped synced line and make sure we're playing. */
private fun jumpTo(timeMs: Long) {
    com.music.spotui.di.Haptics.click()
    SongPlayer.logLyricJump(timeMs)
    SongPlayer.seekTo(timeMs)
    if (!SongPlayer.isPlaying()) SongPlayer.play()
}

@Composable
internal fun rememberLyricsState(vm: LyricsViewModel, title: String, artist: String, hold: Boolean = false): LyricsViewModel.State {
    // currentTrackId is plain data, not Compose state: the playing item's uri re-runs the load on a skip.
    val playingUri = SongPlayer.nowPlaying.value.uri
    // The lyrics extensions changed (one installed, removed…): the song is read again from the new set.
    val sources by com.music.spotui.data.api.LyricsApi.sourcesTick.collectAsState()
    var seen by remember { mutableStateOf(sources) }
    LaunchedEffect(title, artist, playingUri, SongPlayer.currentTrackId, sources, hold) {
        // The first half of a mix: the words of the song going out stay, the new song's load after it.
        if (hold) return@LaunchedEffect
        val again = seen != sources
        seen = sources
        SongPlayer.currentLyricsTrack()?.let { vm.load(it, force = again) }
    }
    return vm.state.collectAsState().value
}

/**
 * The screen stays on while [active] (the lyrics shown and the song playing), unless turned off in
 * the settings ([com.music.spotui.data.preferences.LyricsKeepAwakePref]). Both looks. For
 * [LYRICS_AWAKE_MS] after the last touch, or with no limit while the phone charges: a phone left
 * on a table with the lyrics open stayed lit (and drew them) until its battery ran out.
 */
@Composable
internal fun KeepScreenOnForLyrics(active: Boolean) {
    val view = androidx.compose.ui.platform.LocalView.current
    val on = active && com.music.spotui.data.preferences.LyricsKeepAwakePref.on
    LaunchedEffect(view, on) {
        if (!on) return@LaunchedEffect
        val battery = view.context.getSystemService(android.os.BatteryManager::class.java)
        try {
            while (true) {
                val charging = runCatching { battery?.isCharging == true }.getOrDefault(false)
                val touchedAt = com.music.spotui.ui.components.UserTouch.lastAt.value
                val left = LYRICS_AWAKE_MS - (android.os.SystemClock.uptimeMillis() - touchedAt)
                view.keepScreenOn = charging || left > 0
                // Looked at again at the limit, a touch, or now and then for the charger.
                kotlinx.coroutines.withTimeoutOrNull(if (!charging && left > 0) left else LYRICS_AWAKE_RECHECK_MS) {
                    com.music.spotui.ui.components.UserTouch.lastAt.first { it != touchedAt }
                }
            }
        } finally { view.keepScreenOn = false }
    }
}

/** The lyrics keep the screen on this long after the last touch (see [KeepScreenOnForLyrics]). */
private const val LYRICS_AWAKE_MS = 10 * 60_000L
/** How often a kept screen looks whether the phone was put on or off its charger. */
private const val LYRICS_AWAKE_RECHECK_MS = 60_000L

private val LyricAdvanceEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Glides [listState] smoothly to put [targetIndex] at [targetOffsetPx] from the top edge.
 * Using `animateScrollBy` for visible items avoids Compose's abrupt default snap curve.
 */
private suspend fun smoothScrollToLine(
    listState: LazyListState,
    targetIndex: Int,
    targetOffsetPx: Int,
    reduceMotion: Boolean,
    stagger: com.music.spotui.ui.look.LyricsStagger? = null,
) {
    if (reduceMotion) {
        listState.scrollToItem(targetIndex, -targetOffsetPx)
        return
    }
    val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
    if (item != null) {
        val delta = (item.offset - targetOffsetPx).toFloat()
        if (kotlin.math.abs(delta) > 1f) {
            if (stagger != null) {
                stagger.anchorRow = targetIndex
                listState.scroll {
                    var previous = 0f
                    androidx.compose.animation.core.animate(
                        initialValue = 0f,
                        targetValue = delta,
                        animationSpec = tween(durationMillis = 560, easing = LyricAdvanceEasing),
                    ) { value, _ ->
                        val step = value - previous
                        previous = value
                        val consumed = scrollBy(step)
                        if (consumed != 0f) {
                            for (visible in listState.layoutInfo.visibleItemsInfo) {
                                if (visible.index > targetIndex) {
                                    stagger.holdBack(visible.index, consumed)
                                }
                            }
                        }
                    }
                }
            } else {
                listState.animateScrollBy(
                    value = delta,
                    animationSpec = tween(durationMillis = 520, easing = LyricAdvanceEasing),
                )
            }
        }
    } else {
        listState.animateScrollToItem(targetIndex, -targetOffsetPx)
    }
}

/**
 * Computes the active instrumental break window `(startMs, endMs)` for intro or middle gaps
 * where music plays without lyrics (never for unloaded/unsynced/trailing silence).
 */
internal fun instrumentalGapWindow(lines: List<LyricLine>, activeIdx: Int, positionMs: Long, leadMs: Long = LINE_LEAD_MS): Pair<Long, Long>? {
    if (lines.isEmpty()) return null
    val first = lines.first()
    if (activeIdx < 0) {
        return if (first.timeMs >= 3_500L && positionMs < first.timeMs - leadMs) {
            0L to first.timeMs
        } else null
    }
    if (activeIdx !in lines.indices) return null
    val cur = lines[activeIdx]
    val next = lines.getOrNull(activeIdx + 1) ?: return null
    if (next.timeMs <= cur.timeMs) return null
    if (isInstrumentalPlaceholder(cur.text)) {
        return cur.timeMs to next.timeMs
    }
    val wordEnd = cur.words?.lastOrNull()?.endMs?.takeIf { it > cur.timeMs }
    if (wordEnd != null) {
        val gapStart = wordEnd + 300L
        return if (next.timeMs - wordEnd >= 3_500L && positionMs >= gapStart && positionMs < next.timeMs - leadMs) {
            gapStart to next.timeMs
        } else null
    }
    // Line-timed lyrics fallback: estimate vocal line length so guitar solos / bridges still show the 3 circles.
    val estVocalMs = (cur.text.trim().length * 65L).coerceIn(2_000L, 4_200L)
    val estEnd = cur.timeMs + estVocalMs
    val gapStart = estEnd + 200L
    return if (next.timeMs - estEnd >= 3_800L && positionMs >= gapStart && positionMs < next.timeMs - leadMs) {
        gapStart to next.timeMs
    } else null
}

/**
 * Lyric-letter-style three-circle instrumental indicator: progresses sequentially left-to-right
 * from muted lyric shade ([inactiveColor]) to crisp highlight white ([activeColor]) strictly with
 * playback progress (never a looping loading/buffer spinner).
 */
@Composable
internal fun InstrumentalBreakDots(
    inactiveColor: Color,
    activeColor: Color,
    progress: Float,
    dotSize: androidx.compose.ui.unit.Dp = 10.dp,
    modifier: Modifier = Modifier,
) {
    val p = progress.coerceIn(0f, 1f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dotSize * 0.72f),
        modifier = modifier,
    ) {
        repeat(3) { i ->
            val segStart = i / 3f
            val dotFill = ((p - segStart) * 3f).coerceIn(0f, 1f)
            val color = lerp(inactiveColor, activeColor, dotFill)
            val scale = 0.92f + 0.10f * dotFill
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(color),
            )
        }
    }
}

internal fun isInstrumentalPlaceholder(text: String): Boolean {
    val t = text.trim()
    return t.isEmpty() || t == "♪" || t == "•••" || t == "..." || t == "♫"
}

/**
 * Keeps the active line about a third down the view, like Spotify, and always resets cleanly
 * to the top (index 0) before the first timestamped line starts. A manual scroll pauses follow for 3 s.
 */
@Composable
private fun AutoFollow(
    listState: LazyListState,
    activeIndex: Int,
    offsetPx: Int,
    enabled: Boolean,
    resetKey: Any,
    stagger: com.music.spotui.ui.look.LyricsStagger? = null,
) {
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    var userScrollAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect {
            if (it is DragInteraction.Start || it is DragInteraction.Stop) userScrollAt = System.currentTimeMillis()
        }
    }
    var placed by remember(listState, resetKey) { mutableStateOf(false) }
    LaunchedEffect(activeIndex, enabled, resetKey) {
        if (!enabled) return@LaunchedEffect
        if (activeIndex < 0) {
            if (!placed) {
                placed = true
                listState.scrollToItem(0, 0)
            } else {
                val wait = 3000 - (System.currentTimeMillis() - userScrollAt)
                if (wait > 0) delay(wait)
                smoothScrollToLine(listState, 0, 0, reduce, null)
            }
            return@LaunchedEffect
        }
        if (!placed) { placed = true; listState.scrollToItem(activeIndex, -offsetPx); return@LaunchedEffect }
        val wait = 3000 - (System.currentTimeMillis() - userScrollAt)
        if (wait > 0) delay(wait)
        smoothScrollToLine(listState, activeIndex, offsetPx, reduce, if (reduce) null else stagger)
    }
}

/**
 * One lyric line. Word-synced lines fill word by word; others switch colour as a
 * whole when they become current.
 */
@Composable
private fun LyricLineText(
    line: LyricLine,
    state: Int, // -1 sung, 0 current, 1 upcoming, 2 unsynced
    palette: LyricsPalette,
    fontSize: TextUnit,
    position: () -> Long,
    translation: String?,
    /** Gets the time to play from: the start of the word tapped on a word-synced line. */
    onTap: ((Long) -> Unit)?,
    modifier: Modifier = Modifier,
    /** The line in Latin letters, shown under it (and under its backing vocals); null when it is off or there is none. */
    romanization: String? = null,
    /** The song has two singers: the second one's lines sit at the end of the row. */
    duet: Boolean = false,
    annotated: Boolean = false,
    onHold: (() -> Unit)? = null,
    /** Picked to be shared: solid white pill with deep tinted text (Spotify style). */
    selected: Boolean = false,
    /** Adjacent line suggested to extend the selection: subtle translucent pill. */
    suggested: Boolean = false,
    /** Selection mode active: keep unselected lines clean white without dotted underlines. */
    selecting: Boolean = false,
    amStyle: Boolean = false,
    amClock: MutableLongState? = null,
    nextLineMs: Long? = null,
    lineDistance: Int = 0,
    unblur: Boolean = false,
) {
    val appearance = com.music.spotui.ui.components.rememberLyricsAppearance()
    val shownPalette = palette.copy(text = appearance.color(palette.text), highlight = appearance.color(palette.highlight))
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    val selectedInk = remember(palette.background) { lerp(palette.background, Color.Black, 0.55f) }
    val target = when {
        selected -> selectedInk
        suggested -> Color.White
        selecting -> Color.White.copy(alpha = 0.88f)
        amStyle && state == 0 -> shownPalette.highlight
        amStyle && state < 0 -> shownPalette.text.copy(alpha = shownPalette.text.alpha * 0.72f)
        amStyle && state == 1 -> shownPalette.text.copy(alpha = shownPalette.text.alpha * 0.85f)
        state == 1 -> shownPalette.text
        else -> shownPalette.highlight
    }
    val color by animateColorAsState(target, tween(380, easing = FastOutSlowInEasing), label = "lyricColor")
    val amDimAlpha by animateFloatAsState(
        targetValue = if (state == 0) 0.44f else 0.36f,
        animationSpec = tween(380, easing = FastOutSlowInEasing),
        label = "amDimAlpha",
    )
    val amGlowAlpha by animateFloatAsState(
        targetValue = if (state == 0) com.music.spotui.ui.look.GLOW_ALPHA else 0f,
        animationSpec = tween(380, easing = FastOutSlowInEasing),
        label = "amGlowAlpha",
    )
    val amBlur by animateDpAsState(
        targetValue = if (!amStyle || reduce || state == 2 || state == 0 || unblur) 0.dp else (lineDistance.coerceIn(1, 4) * 0.9f).dp,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "amBlur",
    )
    // Explained by Genius: a light dotted line under each row of the text.
    var layout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    var pressAt by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val swept = remember(line) { line.toSwept() }
    val picked by animateFloatAsState(if (selected) 1f else 0f, tween(160), label = "lyricPicked")
    val suggestedAmt by animateFloatAsState(if (!selected && suggested) 1f else 0f, tween(160), label = "lyricSuggested")
    // Duet: the second voice at the end of the row (right in left-to-right), the first and the
    // lines sung together at the start. The text fills the row so its wrapped rows align as one block.
    val align = if (duet && line.voice == 2) TextAlign.End else TextAlign.Start
    val pillShape = RoundedCornerShape(10.dp)
    val pillColor = when {
        picked > 0f -> Color.White.copy(alpha = picked)
        suggestedAmt > 0f -> Color.White.copy(alpha = 0.18f * suggestedAmt)
        else -> Color.Transparent
    }
    val lineScale by animateFloatAsState(
        targetValue = if (amStyle && !selecting && !reduce && state == 0) 1.032f else 1f,
        animationSpec = tween(durationMillis = 440, easing = LyricAdvanceEasing),
        label = "amLineScale",
    )
    val amPivotX = if (duet && line.voice == 2) 1f else 0f
    val lineModifier = modifier
        .fillMaxWidth()
        .graphicsLayer {
            scaleX = lineScale
            scaleY = lineScale
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(amPivotX, 0.5f)
        }
        .then(
            if (selecting) {
                Modifier
                    .clip(pillShape)
                    .background(pillColor, pillShape)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            } else {
                Modifier
            },
        )
        .then(
            if (onTap != null || onHold != null) Modifier.secondaryClick(onHold)
                .lastPress { at, _ -> pressAt = at }
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onLongClick = onHold,
                    onClick = { onTap?.invoke(layout?.let { tapTime(swept, it, pressAt) } ?: line.timeMs) },
                ) else Modifier
        )
    val underline = if (!annotated) Modifier else Modifier.drawBehind {
        val t = layout ?: return@drawBehind
        val dot = 2.dp.toPx()
        val effect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(0.01f, dot * 2.5f))
        for (r in 0 until t.lineCount) {
            val y = t.getLineBaseline(r) + 5.dp.toPx()
            drawLine(color.copy(alpha = color.alpha * 0.55f), androidx.compose.ui.geometry.Offset(t.getLineLeft(r), y),
                androidx.compose.ui.geometry.Offset(t.getLineRight(r), y), strokeWidth = dot, cap = androidx.compose.ui.graphics.StrokeCap.Round, pathEffect = effect)
        }
    }
    val words = line.words
    // Keep font scale and inner glow room uniform across every line in AM mode so adjacent lines never
    // shrink, swell, or wrap-shift when the active line advances.
    val amModifier = if (!selecting && amStyle && state != 2 && amBlur > 0.01.dp) {
        lineModifier.blur(amBlur, edgeTreatment = BlurredEdgeTreatment.Unbounded)
    } else lineModifier
    Column(amModifier) {
        if (!selecting && amStyle && words != null && swept.isWordSynced && amClock != null && state != 2) {
            val amSwept = remember(line, nextLineMs) { line.toSwept(nextLineMs) }
            val lineTextStyle = androidx.compose.ui.text.TextStyle(
                fontFamily = com.music.spotui.ui.theme.AppSans,
                fontSize = fontSize,
                lineHeight = fontSize * 1.25f,
                fontWeight = FontWeight.Bold,
                textAlign = align,
            )
            com.music.spotui.ui.look.SweptLyricLine(
                line = amSwept,
                clock = amClock,
                style = lineTextStyle,
                dimAlpha = amDimAlpha,
                glowAlpha = amGlowAlpha,
                glowRoom = com.music.spotui.ui.look.GLOW_ROOM,
                feather = true,
                rise = true,
                alignEnd = align == TextAlign.End,
                laneLocked = duet,
                color = shownPalette.highlight,
                annotatedUnderline = annotated,
                modifier = Modifier.fillMaxWidth(),
            )
        } else if (!selecting && state == 0 && words != null && swept.isWordSynced) {
            // Karaoke: each word wipes continuously at display refresh rate.
            val shown = remember(line) { words.joinToString("") { it.text }.trimEnd() }
            val starts = remember(line) { var c = 0; words.map { w -> c.also { c += w.text.length } } }
            var fill by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
            Box {
                Text(
                    text = shown,
                    // The words to come keep the colour of the lines to come; sung, they turn white.
                    color = shownPalette.text,
                    fontFamily = com.music.spotui.ui.theme.AppSans,
                    fontSize = fontSize,
                    lineHeight = fontSize * 1.25f,
                    fontWeight = FontWeight.Bold,
                    textAlign = align,
                    onTextLayout = { layout = it },
                    modifier = Modifier.fillMaxWidth().then(underline),
                )
                Text(
                    text = shown,
                    color = shownPalette.highlight,
                    fontFamily = com.music.spotui.ui.theme.AppSans,
                    fontSize = fontSize,
                    lineHeight = fontSize * 1.25f,
                    fontWeight = FontWeight.Bold,
                    textAlign = align,
                    onTextLayout = { fill = it },
                    modifier = Modifier.fillMaxWidth().drawWithContent {
                        val l = fill ?: return@drawWithContent
                        val off = sungChars(words, starts, position() + LINE_LEAD_MS).coerceAtMost(shown.length.toFloat())
                        if (off <= 0f) return@drawWithContent
                        if (off >= shown.length) { drawContent(); return@drawWithContent }
                        val whole = off.toInt()
                        val row = l.getLineForOffset(whole)
                        val x0 = l.getHorizontalPosition(whole, true)
                        val x1 = if (l.getLineForOffset(whole + 1) == row) l.getHorizontalPosition(whole + 1, true) else l.getLineRight(row)
                        val x = x0 + (x1 - x0) * (off - whole)
                        val path = androidx.compose.ui.graphics.Path()
                        for (r in 0 until row) path.addRect(androidx.compose.ui.geometry.Rect(0f, l.getLineTop(r), size.width, l.getLineBottom(r)))
                        path.addRect(androidx.compose.ui.geometry.Rect(0f, l.getLineTop(row), x, l.getLineBottom(row)))
                        clipPath(path) { this@drawWithContent.drawContent() }
                    },
                )
            }
        } else {
            val amPadding = if (amStyle && state != 2) com.music.spotui.ui.look.GLOW_ROOM else 0.dp
            val plainUnderline = if (!annotated) Modifier else Modifier.drawBehind {
                val t = layout ?: return@drawBehind
                val dot = 2.dp.toPx()
                val inset = amPadding.toPx()
                val effect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(0.01f, dot * 2.5f))
                for (r in 0 until t.lineCount) {
                    val y = inset + t.getLineBaseline(r) + 5.dp.toPx()
                    drawLine(
                        color.copy(alpha = color.alpha * 0.55f),
                        androidx.compose.ui.geometry.Offset(inset + t.getLineLeft(r), y),
                        androidx.compose.ui.geometry.Offset(inset + t.getLineRight(r), y),
                        strokeWidth = dot,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        pathEffect = effect,
                    )
                }
            }
            Text(
                text = line.text,
                color = color,
                fontFamily = com.music.spotui.ui.theme.AppSans,
                fontSize = fontSize,
                lineHeight = fontSize * 1.25f,
                fontWeight = FontWeight.Bold,
                textAlign = align,
                onTextLayout = { layout = it },
                modifier = Modifier.fillMaxWidth()
                    .then(plainUnderline)
                    .then(if (amPadding > 0.dp) Modifier.padding(amPadding) else Modifier),
            )
        }
        // Under the line, smaller and dimmer: its backing vocals, the romanization, the translation.
        // Backing vocals follow their own word timings when available (never flashing white before
        // their cue), sweeping word-by-word in both Spotify and Apple Music styles; when only
        // line-timed, colour smoothly cross-fades instead of snapping ahead of the main line.
        val extraHorizontalPad = if (amStyle && !selecting && state != 2) com.music.spotui.ui.look.GLOW_ROOM else 0.dp
        val bgWordsData = remember(line) { buildBackgroundWords(line) }
        val bgSwept = remember(line, nextLineMs, state) {
            if (state != 2) buildBackgroundSwept(line, nextLineMs) else null
        }
        val bgTimingState by remember(bgWordsData, state, nextLineMs, position) {
            derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy()) {
                if (state == 2) 2
                else if (bgWordsData != null) {
                    val ws = bgWordsData.second
                    val startMs = ws.first().startMs
                    val last = ws.last()
                    val endMs = last.endMs.takeIf { it > last.startMs }
                        ?: nextLineMs?.takeIf { it > last.startMs }
                        ?: (last.startMs + 600L)
                    val now = position() + LINE_LEAD_MS
                    when {
                        now < startMs -> 1
                        now <= endMs -> 0
                        else -> -1
                    }
                } else state
            }
        }
        val bgAlpha by animateFloatAsState(
            targetValue = when (bgTimingState) {
                0 -> 0.92f
                -1 -> 0.50f
                2 -> 0.65f
                else -> 0.42f
            },
            animationSpec = tween(
                durationMillis = 400,
                delayMillis = if (bgWordsData == null && bgTimingState == 0 && !reduce) 90 else 0,
                easing = LyricAdvanceEasing,
            ),
            label = "bgVocalAlpha",
        )
        val bgShiftY by animateDpAsState(
            targetValue = if (reduce || bgTimingState == 2) 0.dp else when (bgTimingState) {
                0 -> 0.dp
                -1 -> (-1).dp
                else -> 3.dp
            },
            animationSpec = tween(
                durationMillis = 400,
                delayMillis = if (bgWordsData == null && bgTimingState == 0) 90 else 0,
                easing = LyricAdvanceEasing,
            ),
            label = "bgVocalShift",
        )
        val bgScale by animateFloatAsState(
            targetValue = if (reduce || bgTimingState == 0 || bgTimingState == 2) 1f else 0.97f,
            animationSpec = tween(
                durationMillis = 400,
                delayMillis = if (bgWordsData == null && bgTimingState == 0) 90 else 0,
                easing = LyricAdvanceEasing,
            ),
            label = "bgVocalScale",
        )
        val bgLineTargetColor = when {
            selected -> selectedInk
            suggested -> Color.White
            selecting -> Color.White.copy(alpha = 0.88f)
            bgTimingState == 1 -> shownPalette.text
            amStyle && bgTimingState < 0 -> shownPalette.text
            else -> shownPalette.highlight
        }
        val bgLineColor by animateColorAsState(
            targetValue = bgLineTargetColor,
            animationSpec = tween(
                durationMillis = 380,
                delayMillis = if (bgWordsData == null && bgTimingState == 0 && !reduce) 90 else 0,
                easing = FastOutSlowInEasing,
            ),
            label = "bgVocalColor",
        )
        val bgDimAlpha by animateFloatAsState(
            targetValue = if (bgTimingState == -1) 0.56f else 0.44f,
            animationSpec = tween(380, easing = FastOutSlowInEasing),
            label = "bgVocalDimAlpha",
        )
        val bgSungHighlightAlpha by animateFloatAsState(
            targetValue = if (bgTimingState == -1) 0.54f else 1f,
            animationSpec = tween(380, easing = FastOutSlowInEasing),
            label = "bgSungHighlightAlpha",
        )
        val extraAlpha by animateFloatAsState(
            targetValue = when (state) {
                0 -> 0.86f
                -1 -> 0.50f
                2 -> 0.68f
                else -> 0.44f
            },
            animationSpec = tween(durationMillis = 400, easing = LyricAdvanceEasing),
            label = "extraLyricAlpha",
        )
        val extraShiftY by animateDpAsState(
            targetValue = if (reduce || state == 2) 0.dp else when (state) {
                0 -> 0.dp
                -1 -> (-1).dp
                else -> 3.dp
            },
            animationSpec = tween(durationMillis = 400, easing = LyricAdvanceEasing),
            label = "extraLyricShift",
        )
        val extraColor by animateColorAsState(
            targetValue = if (state == 0) shownPalette.highlight else color,
            animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
            label = "extraLyricColor",
        )
        val extraPivotX = if (align == TextAlign.End) 1f else 0f
        AnimatedVisibility(
            visible = !line.background.isNullOrBlank(),
            enter = expandVertically(tween(300, easing = LyricAdvanceEasing)) + fadeIn(tween(300, easing = LyricAdvanceEasing)),
            exit = shrinkVertically(tween(260, easing = FastOutSlowInEasing)) + fadeOut(tween(240)),
        ) {
            val bgFontSize = (fontSize.value * 0.7f).sp
            val bgLineHeight = (fontSize.value * 0.88f).sp
            val bgFontWeight = if (bgTimingState == 0) FontWeight.SemiBold else FontWeight.Medium
            val bgMod = Modifier
                .fillMaxWidth()
                .padding(start = extraHorizontalPad, end = extraHorizontalPad, top = 2.dp)
                .graphicsLayer {
                    translationY = bgShiftY.toPx()
                    scaleX = bgScale
                    scaleY = bgScale
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(extraPivotX, 0.5f)
                }
            if (!selecting && amStyle && bgSwept != null && amClock != null && state != 2) {
                com.music.spotui.ui.look.SweptLyricLine(
                    line = bgSwept,
                    clock = amClock,
                    style = androidx.compose.ui.text.TextStyle(
                        fontFamily = com.music.spotui.ui.theme.AppSans,
                        fontSize = bgFontSize,
                        lineHeight = bgLineHeight,
                        fontWeight = bgFontWeight,
                        textAlign = align,
                    ),
                    dimAlpha = bgDimAlpha,
                    feather = true,
                    rise = true,
                    alignEnd = align == TextAlign.End,
                    laneLocked = duet,
                    color = shownPalette.highlight,
                    modifier = bgMod.graphicsLayer { alpha = bgAlpha },
                )
            } else if (!selecting && bgWordsData != null && state != 2) {
                val (bgShown, bgWords) = bgWordsData
                val bgStarts = remember(bgWordsData) { var c = 0; bgWords.map { w -> c.also { c += w.text.length } } }
                var bgFill by remember(bgWordsData) { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
                Box(bgMod) {
                    Text(
                        text = bgShown,
                        color = shownPalette.text.copy(alpha = shownPalette.text.alpha * if (bgTimingState == 0) 0.90f else 0.76f),
                        fontFamily = com.music.spotui.ui.theme.AppSans,
                        fontSize = bgFontSize,
                        lineHeight = bgLineHeight,
                        fontWeight = bgFontWeight,
                        textAlign = align,
                        onTextLayout = { bgFill = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = bgShown,
                        color = shownPalette.highlight.copy(alpha = shownPalette.highlight.alpha * bgSungHighlightAlpha),
                        fontFamily = com.music.spotui.ui.theme.AppSans,
                        fontSize = bgFontSize,
                        lineHeight = bgLineHeight,
                        fontWeight = bgFontWeight,
                        textAlign = align,
                        modifier = Modifier.fillMaxWidth().drawWithContent {
                            val l = bgFill ?: return@drawWithContent
                            val maxLen = bgShown.length
                            if (maxLen == 0) return@drawWithContent
                            val off = sungChars(bgWords, bgStarts, position() + LINE_LEAD_MS).coerceAtMost(maxLen.toFloat())
                            if (off <= 0f) return@drawWithContent
                            if (off >= maxLen) { drawContent(); return@drawWithContent }
                            val whole = off.toInt().coerceIn(0, maxLen - 1)
                            val row = l.getLineForOffset(whole)
                            val x0 = l.getHorizontalPosition(whole, true)
                            val nextOff = (whole + 1).coerceAtMost(maxLen)
                            val x1 = if (nextOff < maxLen && l.getLineForOffset(nextOff) == row) {
                                l.getHorizontalPosition(nextOff, true)
                            } else l.getLineRight(row)
                            val x = x0 + (x1 - x0) * (off - whole)
                            val path = androidx.compose.ui.graphics.Path()
                            for (r in 0 until row) {
                                path.addRect(androidx.compose.ui.geometry.Rect(0f, l.getLineTop(r), size.width, l.getLineBottom(r)))
                            }
                            path.addRect(androidx.compose.ui.geometry.Rect(0f, l.getLineTop(row), x, l.getLineBottom(row)))
                            clipPath(path) { this@drawWithContent.drawContent() }
                        },
                    )
                }
            } else {
                Text(
                    text = line.background.orEmpty(),
                    color = bgLineColor.copy(alpha = bgLineColor.alpha * bgAlpha),
                    fontFamily = com.music.spotui.ui.theme.AppSans,
                    fontSize = bgFontSize,
                    lineHeight = bgLineHeight,
                    fontWeight = bgFontWeight,
                    textAlign = align,
                    modifier = bgMod,
                )
            }
        }
        AnimatedVisibility(
            visible = !romanization.isNullOrBlank(),
            enter = expandVertically(tween(300, easing = LyricAdvanceEasing)) + fadeIn(tween(300, easing = LyricAdvanceEasing)),
            exit = shrinkVertically(tween(260, easing = FastOutSlowInEasing)) + fadeOut(tween(240)),
        ) {
            Text(
                text = romanization.orEmpty(),
                color = extraColor.copy(alpha = extraColor.alpha * extraAlpha),
                fontFamily = com.music.spotui.ui.theme.AppSans,
                fontSize = 15.sp * appearance.scale,
                fontWeight = if (state == 0) FontWeight.Medium else FontWeight.Normal,
                fontStyle = FontStyle.Italic,
                textAlign = align,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = extraHorizontalPad, end = extraHorizontalPad, top = 2.dp)
                    .graphicsLayer { translationY = extraShiftY.toPx() },
            )
        }
        AnimatedVisibility(
            visible = !translation.isNullOrBlank(),
            enter = expandVertically(tween(300, easing = LyricAdvanceEasing)) + fadeIn(tween(300, easing = LyricAdvanceEasing)),
            exit = shrinkVertically(tween(260, easing = FastOutSlowInEasing)) + fadeOut(tween(240)),
        ) {
            Text(
                text = translation.orEmpty(),
                color = extraColor.copy(alpha = extraColor.alpha * extraAlpha),
                fontFamily = com.music.spotui.ui.theme.AppSans,
                fontSize = 15.sp * appearance.scale,
                fontWeight = if (state == 0) FontWeight.Medium else FontWeight.Normal,
                textAlign = align,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = extraHorizontalPad,
                        end = extraHorizontalPad,
                        top = if (romanization.isNullOrBlank()) 2.dp else 8.dp,
                    )
                    .graphicsLayer { translationY = extraShiftY.toPx() },
            )
        }
    }
}

private fun lineState(lyrics: Lyrics, index: Int, active: Int): Int = when {
    !lyrics.synced -> 2
    index < active -> -1
    index == active -> 0
    else -> 1
}

/**
 * Fade + small rise of one part of the screen while the container settles. [reveal] is the
 * open progress (0..1), read in the draw phase only: nothing recomposes per frame.
 */
private fun Modifier.revealIn(reveal: (() -> Float)?, start: Float, riseDp: Float, span: Float = 0.3f): Modifier =
    if (reveal == null) this else graphicsLayer {
        val a = ((reveal() - start) / span).coerceIn(0f, 1f)
        alpha = a
        translationY = (1f - a) * riseDp.dp.toPx()
    }

/** Full-screen lyrics (Spotify's "Lyrics" view). [reveal] drives the staggered entrance, null = all shown. */
@Composable
fun LyricsScreen(
    title: String,
    artist: String,
    album: String,
    accentColor: Color,
    onClose: () -> Unit,
    reveal: (() -> Float)? = null,
) {
    val context = LocalContext.current
    val vm: LyricsViewModel = viewModel()
    val state = rememberLyricsState(vm, title, artist)
    val lyrics = (state as? LyricsViewModel.State.Loaded)?.lyrics
    val palette = paletteFor(lyrics, accentColor)
    val bg by animateColorAsState(palette.background, tween(300), label = "lyricsBg")
    val playing = com.music.spotui.di.Graph.currentSongState.playingState.value
    val position = rememberPosition(playing)
    KeepScreenOnForLyrics(playing && lyrics != null)
    val targetLanguage = getLyricTranslateLang(context).ifBlank { Locale.getDefault().language.ifBlank { "en" } }
    var menu by remember { mutableStateOf(false) }
    var sourcesOpen by remember { mutableStateOf(false) }
    // Lines picked to share: a long press on a line, or "Share lyrics" in the menu, starts it.
    val selecting by vm.selecting.collectAsState()
    val picked by vm.picked.collectAsState()
    androidx.activity.compose.BackHandler(enabled = selecting) { vm.stopSelecting() }
    DisposableEffect(Unit) { onDispose { vm.stopSelecting() } }
    // What the song means, from Genius: asked once the lyrics are there; the button shows only when it says something.
    // Looked up when the song started (App.kt): here at once, and still here on coming back.
    val lang = com.music.spotui.ui.components.readerLanguage()
    val trackId = SongPlayer.nowPlaying.value.uri.substringAfterLast(':')
    val geniusOn = com.music.spotui.data.preferences.GeniusPref.on
    val meaning = if (geniusOn) com.music.spotui.data.api.GeniusMeaning.currentFor(trackId) else null
    var meaningOpen by remember { mutableStateOf(false) }
    var noteOpen by remember { mutableStateOf<Int?>(null) }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val hintPrefs = remember { context.getSharedPreferences("lyrics", android.content.Context.MODE_PRIVATE) }
    var hintSeen by remember { mutableStateOf(hintPrefs.getBoolean("genius_hold_hint_seen", false)) }
    LaunchedEffect(trackId, title, artist, geniusOn) {
        // Opened before the look-up began (or it failed): asked now while Genius is on.
        if (geniusOn && meaning == null) com.music.spotui.data.api.GeniusMeaning.prefetch(trackId, title, artist, lang)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // The background comes in over the first instants so the card's own lines
            // dissolve under it instead of vanishing on the first frame.
            .drawBehind { drawRect(bg, alpha = if (reveal == null) 1f else (reveal() / 0.08f).coerceIn(0f, 1f)) }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // ── Header: close, title / artist, more ──
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp).revealIn(reveal, 0.3f, 8f),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(48.dp).clickable(
                    interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose,
                ),
            ) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = stringResource(R.string.lyrics_fullscreen_close_button_readout_value), tint = palette.highlight, modifier = Modifier.size(32.dp))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Text(title, color = palette.highlight, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(artist, color = palette.highlight.copy(alpha = 0.75f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            meaning?.takeIf { !it.about.isNullOrBlank() }?.let { m ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(48.dp).clickable(
                        interactionSource = remember { MutableInteractionSource() }, indication = null,
                    ) { meaningOpen = true },
                ) {
                    Icon(Icons.Outlined.Lightbulb, contentDescription = stringResource(R.string.lyrics_meaning_title), tint = palette.highlight)
                }
                if (meaningOpen) com.music.spotui.ui.components.AboutSheet(m, palette.background) { meaningOpen = false }
            }
            Box {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(48.dp).clickable(
                        interactionSource = remember { MutableInteractionSource() }, indication = null,
                    ) { menu = true },
                ) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.content_description_context_menu), tint = palette.highlight)
                }
                LyricsMenu(
                    expanded = menu,
                    onDismiss = { menu = false },
                    canTranslate = state is LyricsViewModel.State.Loaded,
                    translating = (state as? LyricsViewModel.State.Loaded)?.showTranslation == true,
                    onTranslate = { vm.toggleTranslation(targetLanguage) },
                    onReload = {
                        val t = SongPlayer.currentLyricsTrack() ?: LyricsApi.Track(
                            trackId = trackId, title = title, artist = artist, album = album,
                            durationMs = SongPlayer.getDuration().coerceAtLeast(0L),
                        )
                        vm.load(t, force = true)
                    },
                    canShare = state is LyricsViewModel.State.Loaded,
                    onShare = {
                        val loaded = lyrics
                        if (loaded != null) {
                            SpotifyCode.show(shareTargetForLyrics(title, artist, loaded))
                        } else {
                            vm.startSelecting()
                        }
                    },
                    canRomanize = lyrics?.hasRomanization == true,
                    romanizing = LyricsRomanizationPref.on,
                    onRomanize = { LyricsRomanizationPref.set(context, !LyricsRomanizationPref.on) },
                    canPickSource = true,
                    onPickSource = { sourcesOpen = true },
                )
            }
        }

        if (sourcesOpen) com.music.spotui.ui.components.LyricsSourceSheet(onDismiss = { sourcesOpen = false }, vm = vm)

        when (state) {
            is LyricsViewModel.State.Loading ->
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    com.music.spotui.ui.components.SkeletonLyrics(palette.highlight)
                }
            is LyricsViewModel.State.NotFound ->
                Box(Modifier.weight(1f).fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.lyrics_fullscreen_no_lyrics_error_version_two), color = palette.highlight, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            is LyricsViewModel.State.Loaded -> {
                val l = state.lyrics
                val m = meaning
                val lyricsScale = com.music.spotui.ui.components.rememberLyricsAppearance().scale
                noteOpen?.let { n -> if (m != null) com.music.spotui.ui.components.NoteSheet(m, n, palette.background) { noteOpen = null } }
                // Translation is requested by onTranslate; do not upload lyrics on screen entry.
                val active by remember(l) { derivedStateOf { activeIndexFor(l, position()) } }
                // Other lyrics for the same song (Spotify's lines, then the word-timed ones; or the
                // setting changed): the new ones fade in over the old, already on the line being
                // sung, instead of the list jumping.
                androidx.compose.animation.Crossfade(
                    targetState = l, animationSpec = tween(450), label = "lyricsSwap",
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) { l ->
                val active by remember(l) { derivedStateOf { activeIndexFor(l, position()) } }
                val notes = remember(l, meaning) { meaning?.let { m -> com.music.spotui.ui.components.notesByLine(m, l.lines.map { it.text }) }.orEmpty() }
                val listState = rememberLazyListState()
                val duet = l.hasDuet
                val romanizing = LyricsRomanizationPref.on && l.hasRomanization
                val amStyle = com.music.spotui.data.preferences.LyricsAnimationPref.style == com.music.spotui.data.preferences.LyricsAnimationPref.Style.APPLE_MUSIC
                val amClock = remember(l) { mutableLongStateOf((position() + LINE_LEAD_MS).coerceAtLeast(0L)) }
                val playing = SongPlayer.isPlaying()
                LaunchedEffect(amStyle, playing, l) {
                    amClock.longValue = (position() + LINE_LEAD_MS).coerceAtLeast(0L)
                    if (!amStyle || !playing) return@LaunchedEffect
                    while (true) {
                        withFrameMillis { amClock.longValue = (position() + LINE_LEAD_MS).coerceAtLeast(0L) }
                    }
                }
                // Only unblur neighboring lines during manual finger drags, never during AutoFollow's
                // programmatic scroll — otherwise advancing lines briefly flash unblurred.
                var userDragging by remember(listState) { mutableStateOf(false) }
                var userScrolling by remember(listState) { mutableStateOf(false) }
                LaunchedEffect(listState) {
                    listState.interactionSource.interactions.collect { interaction ->
                        when (interaction) {
                            is DragInteraction.Start -> {
                                userDragging = true
                                userScrolling = true
                            }
                            is DragInteraction.Stop, is DragInteraction.Cancel -> {
                                userDragging = false
                            }
                        }
                    }
                }
                LaunchedEffect(userDragging) {
                    if (!userDragging && userScrolling) {
                        delay(2400L)
                        userScrolling = false
                    }
                }
                val amStagger = remember(l) { com.music.spotui.ui.look.LyricsStagger(l.lines.size + 4) }
                LaunchedEffect(amStagger, amStyle) {
                    if (amStyle) amStagger.run()
                }
                val firstLineMs = l.lines.firstOrNull()?.timeMs ?: 0L
                val showIntroDots = l.synced && !selecting && firstLineMs >= 3_500L && position() < firstLineMs - LINE_LEAD_MS
                val rowOffset = (if (notes.isNotEmpty() && !hintSeen) 1 else 0) + (if (!l.synced) 1 else 0) + (if (showIntroDots) 1 else 0)
                // Lines near the current one rise in one after the other, the first just
                // above it; the rest of the screen's lines have no visible entrance.
                val staggerBase = remember(l) { (active - 4).coerceAtLeast(0) }
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val offsetPx = with(LocalDensity.current) { (maxHeight * 0.28f).roundToPx() }
                    AutoFollow(
                        listState = listState,
                        activeIndex = if (active >= 0) active + rowOffset else -1,
                        offsetPx = offsetPx,
                        enabled = l.synced && !selecting,
                        resetKey = l,
                        stagger = if (amStyle && !selecting) amStagger else null,
                    )
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(if (amStyle && !selecting) 14.dp else if (selecting) 14.dp else 24.dp, 8.dp, if (amStyle && !selecting) 14.dp else if (selecting) 14.dp else 24.dp, 48.dp),
                        verticalArrangement = Arrangement.spacedBy(if (amStyle && !selecting) 4.dp else if (selecting) 6.dp else 14.dp),
                    ) {
                        if (notes.isNotEmpty() && !hintSeen) item(key = "genius-hint") {
                            Text(
                                stringResource(R.string.lyrics_meaning_hint),
                                color = palette.highlight.copy(alpha = 0.8f), fontSize = 13.sp,
                                modifier = Modifier.padding(bottom = 8.dp).revealIn(reveal, 0.35f, 22f),
                            )
                        }
                        if (!l.synced) item {
                            Text(
                                stringResource(R.string.lyrics_fullscreen_unsynced),
                                color = palette.highlight.copy(alpha = 0.8f),
                                fontSize = 13.sp,
                                modifier = Modifier.padding(bottom = 8.dp).revealIn(reveal, 0.35f, 22f),
                            )
                        }
                        if (showIntroDots) item(key = "intro-dots") {
                            val introEnd = firstLineMs.coerceAtLeast(1L).toFloat()
                            InstrumentalBreakDots(
                                inactiveColor = palette.text,
                                activeColor = palette.highlight,
                                progress = (position() / introEnd).coerceIn(0f, 1f),
                                dotSize = 10.dp,
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = if (amStyle) 10.dp else 0.dp),
                            )
                        }
                        itemsIndexed(l.lines, key = { i, _ -> i }) { i, line ->
                            val isSelected = picked?.let { i in it } == true
                            val canExtend = picked != null && (picked!!.last - picked!!.first + 1) < LyricsViewModel.MAX_SHARED_LINES
                            val isSuggested = selecting && canExtend && line.text.trim().isNotEmpty() && line.text.trim() != "♪" &&
                                (i == picked!!.first - 1 || i == picked!!.last + 1)
                            val placeholder = !selecting && l.synced && isInstrumentalPlaceholder(line.text)
                            val posNow = position()
                            val gapWindow = if (!selecting && l.synced && i == active) {
                                instrumentalGapWindow(l.lines, i, posNow)
                            } else null
                            val gapProgress = gapWindow?.let { (s, e) ->
                                ((posNow - s).toFloat() / (e - s).coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
                            } ?: 0f
                            if (placeholder && i == active && gapWindow != null) {
                                InstrumentalBreakDots(
                                    inactiveColor = palette.text,
                                    activeColor = palette.highlight,
                                    progress = gapProgress,
                                    dotSize = 10.dp,
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = if (amStyle) 10.dp else 0.dp),
                                )
                            } else {
                            LyricLineText(
                                line = line,
                                state = lineState(l, i, active),
                                palette = palette,
                                fontSize = (if (amStyle) 26.sp else 24.sp) * lyricsScale,
                                position = position,
                                translation = if (state.showTranslation) state.translations?.getOrNull(i) else null,
                                romanization = if (romanizing) line.romanization?.trim()?.takeIf { it.isNotEmpty() && !it.equals(line.text.trim(), ignoreCase = true) } else null,
                                duet = duet,
                                // Picking lines: a tap selects instead of seeking.
                                onTap = if (selecting) ({ _ ->
                                    if (!vm.pick(i)) android.widget.Toast.makeText(context, context.getString(R.string.lyrics_select_max, LyricsViewModel.MAX_SHARED_LINES), android.widget.Toast.LENGTH_SHORT).show()
                                }) else if (l.synced) ({
                                    userScrolling = false
                                    jumpTo(it)
                                }) else null,
                                annotated = !selecting && i in notes,
                                // A line Genius explains opens its note; any other starts picking lines to share.
                                onHold = if (selecting) null else notes[i]?.let { n -> {
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    noteOpen = n
                                    if (!hintSeen) { hintSeen = true; hintPrefs.edit().putBoolean("genius_hold_hint_seen", true).apply() }
                                } } ?: {
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    vm.startSelecting(i)
                                },
                                selected = isSelected,
                                suggested = isSuggested,
                                selecting = selecting,
                                amStyle = amStyle,
                                amClock = amClock,
                                nextLineMs = l.lines.getOrNull(i + 1)?.timeMs,
                                lineDistance = if (active >= 0) kotlin.math.abs(i - active) else 0,
                                unblur = selecting || userScrolling,
                                modifier = Modifier
                                    .graphicsLayer {
                                        if (amStyle && !selecting) {
                                            translationY = amStagger.lagOf(i + rowOffset)
                                        }
                                    }
                                    .revealIn(reveal, 0.35f + 0.045f * (i - staggerBase).coerceIn(0, 8), 22f),
                            )
                            if (!placeholder && gapWindow != null) {
                                InstrumentalBreakDots(
                                    inactiveColor = palette.text,
                                    activeColor = palette.highlight,
                                    progress = gapProgress,
                                    dotSize = 9.dp,
                                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp, start = if (amStyle) 10.dp else 0.dp),
                                )
                            }
                            }
                        }
                        l.provider?.let { p ->
                            item {
                                Text(
                                    stringResource(R.string.lyrics_credential_note, p),
                                    color = palette.highlight.copy(alpha = 0.8f),
                                    fontSize = 12.sp,
                                    // With the lines, in and out: alone it stayed up through the close, then vanished.
                                    modifier = Modifier.padding(top = 24.dp).revealIn(reveal, 0.71f, 22f),
                                )
                            }
                        }
                    }
                }
                }
                val sameLanguage = LyricsViewModel.sameLanguage(state.sourceLanguage, targetLanguage)
                if (selecting) LyricsSelectionBar(
                    palette = palette,
                    selectedCount = picked?.let { it.last - it.first + 1 } ?: 0,
                    canShare = picked != null,
                    onCancel = { vm.stopSelecting() },
                    onShare = {
                        picked?.let { range ->
                            val target = shareTargetForLyrics(title, artist, l, pickedRange = range)
                            if (target.uri.isNotBlank() || target.initialLyricLines.isNotEmpty()) {
                                SpotifyCode.show(target)
                            } else {
                                shareLyricLines(context, l, range, title, artist)
                            }
                            vm.stopSelecting()
                        }
                    },
                ) else LyricsControls(
                    palette = palette,
                    position = position,
                    showTranslate = state.translationChecked && !sameLanguage,
                    translationActive = state.showTranslation,
                    translating = state.translating && state.translationRequested,
                    onTranslate = { vm.toggleTranslation(targetLanguage) },
                    showRomanize = l.hasRomanization,
                    romanizationActive = LyricsRomanizationPref.on,
                    onRomanize = { LyricsRomanizationPref.set(context, !LyricsRomanizationPref.on) },
                    modifier = Modifier.revealIn(reveal, 0.5f, 16f, span = 0.5f),
                )
            }
        }
    }
}

private fun filteredLyricRange(lines: List<LyricLine>, picked: IntRange): IntRange? {
    val kept = lines.indices.filter { i ->
        val t = lines[i].text.trim()
        t.isNotEmpty() && t != "♪"
    }
    if (kept.isEmpty()) return null
    val mappedStart = kept.indexOfFirst { it >= picked.first }.takeIf { it >= 0 } ?: return null
    val mappedEnd = kept.indexOfLast { it <= picked.last }.takeIf { it >= mappedStart } ?: mappedStart
    return mappedStart..mappedEnd
}

private fun shareTargetForLyrics(
    title: String,
    artist: String,
    lyrics: Lyrics,
    pickedRange: IntRange? = null,
): ShareTarget {
    val now = SongPlayer.nowPlaying.value
    val uri = now.uri.ifBlank {
        SongPlayer.currentTrackId.takeIf { it.isNotBlank() }?.let { "spotify:track:$it" }.orEmpty()
    }
    val initialRange = pickedRange?.let { filteredLyricRange(lyrics.lines, it) }
    val coverUri = SongPlayer.currentLyricsTrack()?.coverUrl.orEmpty()
        .ifBlank { com.music.spotui.di.Graph.currentSongState.coverUri.value }
    return ShareTarget(
        uri = uri,
        title = title,
        subtitle = artist,
        coverUri = coverUri,
        openToLyrics = true,
        initialLyricRange = initialRange,
        initialLyricLines = lyrics.lines,
        initialLyricsTopColor = lyrics.colors?.background,
    )
}

@Composable
private fun LyricsMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    canTranslate: Boolean,
    translating: Boolean,
    onTranslate: () -> Unit,
    onReload: () -> Unit,
    canShare: Boolean,
    onShare: () -> Unit,
    canRomanize: Boolean,
    romanizing: Boolean,
    onRomanize: () -> Unit,
    canPickSource: Boolean,
    onPickSource: () -> Unit,
) {
    val context = LocalContext.current
    var extra by remember(expanded) { mutableStateOf(isLyricsExtraSources(context)) }
    var genius by remember(expanded) { mutableStateOf(com.music.spotui.data.preferences.GeniusPref.on) }
    var words by remember(expanded) { mutableStateOf(com.music.spotui.data.preferences.isLyricsWordSync(context)) }
    val accent = com.music.spotui.ui.theme.AppAccent

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = com.music.spotui.ui.theme.tone(0xFF1F1F1F),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.widthIn(min = 270.dp),
    ) {
        DropdownMenuItem(
            text = {
                Column(Modifier.padding(vertical = 2.dp)) {
                    Text(stringResource(R.string.lyrics_word_sync_title), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(
                        stringResource(if (words) R.string.lyrics_word_sync_on else R.string.lyrics_word_sync_off),
                        fontSize = 12.sp,
                        color = Color(0xFFB3B3B3),
                    )
                }
            },
            trailingIcon = { if (words) Icon(Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp)) },
            onClick = {
                words = !words
                com.music.spotui.data.preferences.setLyricsWordSync(context, words)
                LyricsApi.wordSync = words
                LyricsApi.forgetAll()
                onDismiss()
                onReload()
            },
        )
        if (canTranslate) {
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(if (translating) R.string.lyrics_hide_translation else R.string.lyrics_fullscreen_context_menu_main_page_translate_lyrics_action),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                },
                trailingIcon = { if (translating) Icon(Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp)) },
                onClick = { onDismiss(); onTranslate() },
            )
        }
        if (canRomanize) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.lyrics_romanization), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium) },
                trailingIcon = { if (romanizing) Icon(Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp)) },
                onClick = { onDismiss(); onRomanize() },
            )
        }
        if (canShare) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.lyrics_share), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium) },
                onClick = { onDismiss(); onShare() },
            )
        }
        DropdownMenuItem(
            text = {
                Column(Modifier.padding(vertical = 2.dp)) {
                    Text(stringResource(R.string.lyrics_extra_title), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(stringResource(R.string.lyrics_extra_summary), fontSize = 12.sp, color = Color(0xFFB3B3B3))
                }
            },
            trailingIcon = { if (extra) Icon(Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp)) },
            onClick = {
                extra = !extra
                setLyricsExtraSources(context, extra)
                LyricsApi.extraSources = extra
                LyricsApi.extraSourcesOff = !extra
                LyricsApi.forgetAll()
                onDismiss()
                onReload()
            },
        )
        DropdownMenuItem(
            text = {
                Column(Modifier.padding(vertical = 2.dp)) {
                    Text(stringResource(R.string.settings_genius_title), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(stringResource(R.string.settings_genius_detail), fontSize = 12.sp, color = Color(0xFFB3B3B3), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            },
            trailingIcon = { if (genius) Icon(Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp)) },
            onClick = {
                genius = !genius
                com.music.spotui.data.preferences.GeniusPref.set(context, genius)
                LyricsApi.forgetAll()
                LyricsApi.bumpSources()
                onDismiss()
                onReload()
            },
        )
        if (canPickSource) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.lyrics_other_source), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium) },
                onClick = { onDismiss(); onPickSource() },
            )
        }
        val isAm = com.music.spotui.data.preferences.LyricsAnimationPref.style == com.music.spotui.data.preferences.LyricsAnimationPref.Style.APPLE_MUSIC
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                stringResource(R.string.settings_lyrics_animation_title),
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f).padding(end = 10.dp),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(com.music.spotui.ui.theme.tone(0xFF2B2B2B))
                    .padding(3.dp),
            ) {
                listOf(
                    true to "Apple Music",
                    false to "Spotify",
                ).forEach { (amOption, label) ->
                    val active = isAm == amOption
                    Text(
                        text = label,
                        color = if (active) Color.Black else Color(0xFFB3B3B3),
                        fontSize = 11.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (active) accent else Color.Transparent)
                            .clickable {
                                com.music.spotui.data.preferences.LyricsAnimationPref.set(
                                    context,
                                    if (amOption) com.music.spotui.data.preferences.LyricsAnimationPref.Style.APPLE_MUSIC
                                    else com.music.spotui.data.preferences.LyricsAnimationPref.Style.SPOTIFY,
                                )
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.lyrics_reload), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium) },
            onClick = { onDismiss(); onReload() },
        )
    }
}

@Composable
private fun LyricsChip(label: String, icon: Painter?, active: Boolean, loading: Boolean, palette: LyricsPalette, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) palette.highlight else Color.Black.copy(alpha = 0.22f))
            .clickable(enabled = !loading, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        if (loading) CircularProgressIndicator(color = palette.highlight, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
        else if (icon != null) Icon(icon, contentDescription = null, tint = if (active) palette.background else palette.highlight, modifier = Modifier.size(16.dp))
        if (loading || icon != null) Spacer(Modifier.width(6.dp))
        Text(
            label,
            color = if (active) palette.background else palette.highlight,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Where the controls are while lines are being picked: what to do, then Cancel and Share. */
@Composable
private fun LyricsSelectionBar(palette: LyricsPalette, selectedCount: Int, canShare: Boolean, onCancel: () -> Unit, onShare: () -> Unit) {
    val hint = when {
        selectedCount >= LyricsViewModel.MAX_SHARED_LINES -> stringResource(R.string.lyrics_selected_max)
        selectedCount > 0 -> stringResource(R.string.lyrics_selected_count, selectedCount)
        else -> stringResource(R.string.lyrics_select_hint)
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 16.dp)) {
        Text(hint, color = palette.highlight.copy(alpha = 0.85f), fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LyricsChip(stringResource(R.string.cancel), null, false, false, palette, onCancel)
            // Nothing picked yet: the chip waits, dimmed.
            Box(Modifier.graphicsLayer { alpha = if (canShare) 1f else 0.4f }) {
                LyricsChip(stringResource(R.string.lyrics_fullscreen_chip_label_share), painterResource(R.drawable.ic_share), true, false, palette) { if (canShare) onShare() }
            }
        }
    }
}

@Composable
private fun LyricsControls(
    palette: LyricsPalette,
    position: () -> Long,
    showTranslate: Boolean,
    translationActive: Boolean,
    translating: Boolean,
    onTranslate: () -> Unit,
    showRomanize: Boolean,
    romanizationActive: Boolean,
    onRomanize: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val durationMs = SongPlayer.getDuration().coerceAtLeast(0L)
    val playing = com.music.spotui.di.Graph.currentSongState.playingState.value
    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 8.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 10.dp),
        ) {
            if (com.music.spotui.data.preferences.LyricsTranslateButtonPref.on && (showTranslate || translationActive)) LyricsChip(stringResource(if (translationActive) R.string.lyrics_hide_translation else R.string.lyrics_fullscreen_chip_label_translate), painterResource(R.drawable.ic_translate_lyrics), translationActive, translating, palette, onTranslate)
            if (showRomanize) LyricsChip(stringResource(R.string.lyrics_romanize), rememberVectorPainter(Icons.Rounded.Abc), romanizationActive, false, palette, onRomanize)
        }
        LyricsSeekBar(
            progress = { if (durationMs > 0) (position().toFloat() / durationMs).coerceIn(0f, 1f) else 0f },
            color = palette.highlight,
            onSeek = { SongPlayer.seekTo((durationMs * it).toLong()) },
        )
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            val pos by remember { derivedStateOf { position() / 1000 } }
            Text(formatLyricsTime(pos * 1000), color = palette.highlight.copy(alpha = 0.75f), fontSize = 12.sp)
            Text(formatLyricsTime(durationMs), color = palette.highlight.copy(alpha = 0.75f), fontSize = 12.sp)
        }
        val lyricsBuffering = SongPlayer.isBuffering && !SongPlayer.adPlaying
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 4.dp)
                .size(60.dp)
                .clip(CircleShape)
                .background(palette.highlight)
                .pressable(0.92f) { if (SongPlayer.isPlaying() || lyricsBuffering) SongPlayer.pause() else SongPlayer.play() },
        ) {
            com.music.spotui.ui.components.PlayPauseIcon(
                playing = playing,
                loading = lyricsBuffering,
                contentDescription = if (playing) stringResource(R.string.content_description_pause_button) else stringResource(R.string.content_description_play_button),
                tint = palette.background,
                modifier = Modifier.size(30.dp),
            )
        }
    }
}

@Composable
private fun LyricsSeekBar(progress: () -> Float, color: Color, onSeek: (Float) -> Unit) {
    var widthPx by remember { mutableStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableStateOf(0f) }
    val dragState = rememberDraggableState { delta -> dragValue = (dragValue + delta / widthPx).coerceIn(0f, 1f) }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(24.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(widthPx) {
                detectTapGestures { onSeek((it.x / widthPx).coerceIn(0f, 1f)) }
            }
            .draggable(
                state = dragState,
                orientation = Orientation.Horizontal,
                onDragStarted = { dragging = true; dragValue = progress() },
                onDragStopped = { dragging = false; onSeek(dragValue) },
            ),
    ) {
        val value = if (dragging) dragValue else progress()
        val h = 3.dp.toPx()
        val y = size.height / 2f
        drawRoundRect(color.copy(alpha = 0.3f), Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2))
        drawRoundRect(color, Offset(0f, y - h / 2), Size(size.width * value, h), CornerRadius(h / 2))
        drawCircle(color, radius = 6.dp.toPx(), center = Offset(size.width * value, y))
    }
}

/** Cleans surrounding brackets from backing vocal words while preserving word offsets and timings. */
private fun buildBackgroundWords(line: LyricLine): Pair<String, List<LyricWord>>? {
    val cleaned = line.backgroundWords.orEmpty()
        .map { it.copy(text = it.text.replace("(", "").replace(")", "")) }
        .filter { it.text.isNotEmpty() }
    val firstIdx = cleaned.indexOfFirst { it.text.isNotBlank() }
    if (firstIdx < 0) return null
    val trimmed = cleaned.drop(firstIdx).toMutableList()
    trimmed[0] = trimmed[0].copy(text = trimmed[0].text.trimStart())
    val words = trimmed.filter { it.text.isNotEmpty() }
    val shown = words.joinToString("") { it.text }.trimEnd()
    if (shown.isBlank()) return null
    return shown to words
}

/** Builds a [SweptLine] from a line's word-timed backing vocals for Apple Music style sweep rendering. */
private fun buildBackgroundSwept(line: LyricLine, nextLineMs: Long?): com.music.spotui.ui.look.SweptLine? {
    val (shown, words) = buildBackgroundWords(line) ?: return null
    return LyricLine(words.first().startMs, shown, words).toSwept(nextLineMs).takeIf { it.isWordSynced }
}

private fun formatLyricsTime(timeMs: Long): String {
    val totalSeconds = timeMs.coerceAtLeast(0L) / 1000L
    return "%d:%02d".format(totalSeconds / 60L, totalSeconds % 60L)
}

/** Height of the lines window in the Now Playing card. */
private val CARD_LINES_HEIGHT = 296.dp

/**
 * The lyrics card in the Now Playing scroll. Hidden while loading and when the
 * track has no lyrics, as in the official app.
 */
@Composable
fun InlineLyrics(
    title: String,
    artist: String,
    album: String,
    accentColor: Color,
    onExpand: () -> Unit,
) {
    val context = LocalContext.current
    val vm: LyricsViewModel = viewModel()
    // Only read: the player's page loads the song. This card enters the list whenever a scroll
    // reaches it, and a load from here asked a song without lyrics again each time: Loading gave
    // the page its lyrics peek back, NotFound took it away, and the page shook under a held finger (#192).
    val state = vm.state.collectAsState().value
    val s = state as? LyricsViewModel.State.Loaded ?: return
    val l = s.lyrics
    val palette = paletteFor(l, accentColor)
    val position = rememberPosition(com.music.spotui.di.Graph.currentSongState.playingState.value)
    val active by remember(l) { derivedStateOf { activeIndexFor(l, position()) } }
    val listState = rememberLazyListState()
    val reduceInline = com.music.spotui.ui.look.rememberReduceMotion()
    LaunchedEffect(active, l) {
        if (l.synced && active >= 0) {
            smoothScrollToLine(listState, (active - 1).coerceAtLeast(0), 0, reduceInline)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp, 8.dp, 16.dp, 12.dp)
            // The card's live bounds are read when the lyrics open / close (see LyricsOverlay).
            .onGloballyPositioned { LyricsCardAnchor.coords = it }
            .clip(RoundedCornerShape(12.dp))
            .background(palette.background)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onExpand() }
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(if (l.uncapped) R.string.lyrics_card_title else R.string.lyrics_card_title_preview),
                color = palette.highlight,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            CardIconButton(palette, stringResource(R.string.lyrics_fullscreen), { Icon(painterResource(R.drawable.ic_fullscreen), null, tint = palette.highlight, modifier = Modifier.size(18.dp)) }, onExpand)
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(
            state = listState,
            userScrollEnabled = false,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().height(CARD_LINES_HEIGHT),
        ) {
            itemsIndexed(l.lines, key = { i, _ -> i }) { i, line ->
                LyricLineText(
                    line = line,
                    state = lineState(l, i, active),
                    palette = palette,
                    fontSize = 22.sp * com.music.spotui.ui.components.rememberLyricsAppearance().scale,
                    position = position,
                    translation = null,
                    onTap = null,
                    duet = l.hasDuet,
                    nextLineMs = l.lines.getOrNull(i + 1)?.timeMs,
                )
            }
        }
        if (!l.uncapped) {
            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(palette.highlight)
                    .clickable { onExpand() }
                    .padding(16.dp, 8.dp),
            ) {
                Text(stringResource(R.string.lyrics_card_show_lyrics_button), color = palette.background, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CardIconButton(palette: LyricsPalette, description: String, icon: @Composable () -> Unit, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.25f))
            .clickable(onClick = onClick),
    ) { icon() }
}

/** The inline card's layout node, so the full screen can grow out of it and fold back into it. */
private object LyricsCardAnchor { var coords: LayoutCoordinates? = null }

/** The visible part of the container: a rounded rectangle that moves from the card to the screen. */
private class LyricsWindow(private val rect: Rect, private val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(rect, CornerRadius(radius)))
}

private val CARD_CORNER = 12.dp

/**
 * Hosts [LyricsScreen] as a container transform: the screen is laid out once at full size and
 * revealed through a window that grows from the inline card's bounds (position, size, corner
 * radius, same colour) to the whole page, while its lines rise in staggered; closing plays
 * it backwards into the card. Only graphicsLayer / draw state moves per frame, no recomposition.
 * Without a visible card (scrolled away) it slides up as it always did.
 */
@Composable
fun LyricsOverlay(
    visible: Boolean,
    title: String,
    artist: String,
    album: String,
    accentColor: Color,
    onClose: () -> Unit,
) {
    val progress = remember { Animatable(0f) }
    var mounted by remember { mutableStateOf(false) }
    // Window the container starts from, in this host's pixels; null = slide-up fallback.
    var from by remember { mutableStateOf<Rect?>(null) }
    val host = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // "Remove animations": the lyrics are there, or gone, at once.
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()

    fun cardRect(): Rect? {
        val h = host[0]?.takeIf { it.isAttached } ?: return null
        val card = LyricsCardAnchor.coords?.takeIf { it.isAttached } ?: return null
        val r = h.localBoundingBoxOf(card, clipBounds = false)
        val screen = Rect(0f, 0f, h.size.width.toFloat(), h.size.height.toFloat())
        val seen = r.intersect(screen)
        // Mostly off-screen card: growing out of it would look odd, slide up instead.
        return if (r.height > 0f && seen.height >= r.height * 0.4f && seen.width > 0f) r else null
    }

    LaunchedEffect(visible) {
        if (visible) {
            from = cardRect()
            mounted = true
            val spec = if (from != null) tween<Float>(560, easing = FastOutSlowInEasing) else tween(250, easing = EaseOut)
            if (reduce) progress.snapTo(1f) else progress.animateTo(1f, spec)
        } else if (mounted) {
            // Fold into the card where it is now; a slide-up opening slides back down.
            if (from != null) cardRect()?.let { from = it }
            val spec = if (from != null) tween<Float>(470, easing = FastOutSlowInEasing) else tween(200, easing = EaseOut)
            if (reduce) progress.snapTo(0f) else progress.animateTo(0f, spec)
            mounted = false
        }
    }

    Box(Modifier.fillMaxSize().onGloballyPositioned { host[0] = it }) {
        if (!mounted) return@Box
        val window = from
        val cornerPx = with(LocalDensity.current) { CARD_CORNER.toPx() }
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val p = progress.value
                if (window == null) {
                    translationY = (1f - p) * size.height
                } else {
                    shape = LyricsWindow(
                        Rect(
                            window.left * (1f - p), window.top * (1f - p),
                            window.right + (size.width - window.right) * p, window.bottom + (size.height - window.bottom) * p,
                        ),
                        cornerPx * (1f - p),
                    )
                    clip = true
                }
            },
        ) {
            LyricsScreen(
                title = title,
                artist = artist,
                album = album,
                accentColor = accentColor,
                onClose = onClose,
                reveal = if (window == null) null else ({ progress.value }),
            )
        }
    }
}

/**
 * The line being sung and the one after it, for the picture-in-picture window ([SongPip]): both
 * null while the song has no synced lyrics (or none were found).
 */
@Composable
internal fun rememberPipLyricLines(title: String, artist: String): Pair<String?, String?> {
    val state = rememberLyricsState(viewModel(), title, artist)
    val l = (state as? LyricsViewModel.State.Loaded)?.lyrics?.takeIf { it.synced } ?: return null to null
    val position = rememberPosition(com.music.spotui.di.Graph.currentSongState.playingState.value)
    val active by remember(l) { derivedStateOf { activeIndexFor(l, position()) } }
    val now = l.lines.getOrNull(active)?.text?.takeIf { it.isNotBlank() }
    val next = l.lines.drop(active + 1).firstOrNull { it.text.isNotBlank() }?.text
    return now to next
}
