/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.ui.tv

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.myspoti.engine.R
import com.music.spotui.data.entity.LyricLine
import com.music.spotui.data.entity.Lyrics
import com.music.spotui.data.preferences.LyricsRomanizationPref
import com.music.spotui.di.Graph
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.look.rememberReduceMotion
import com.music.spotui.ui.theme.AppSans
import com.music.spotui.ui.viewmodel.LyricsViewModel
import kotlinx.coroutines.delay

/**
 * Spotify-style synced lyrics panel for Android TV:
 * - Clean left-aligned bold `AppSans` lines — zero Apple Music blur shaders, zero glow halos,
 *   zero zoom/bounce scale (matches `player_lyrics_view.png` and keeps weak TV GPUs fast).
 * - Smooth color transition: active line pure `#FFFFFF`, sung lines softer white (`0.60f`),
 *   upcoming lines muted (`0.38f`), backing vocals dimmed cleanly and timed strictly to their span.
 * - Smooth vertical auto-scroll centering the active line ~1/3 down the viewport.
 */
@Composable
fun TvLyricsPanel(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    large: Boolean = false,
) {
    val vm: LyricsViewModel = viewModel()
    val song = Graph.currentSongState
    val blend = com.music.spotui.ui.components.rememberSongBlend()
    val hold = blend?.outgoingWords == true
    val title = song.title.value
    val artist = song.singer.value
    val playingUri = SongPlayer.nowPlaying.value.uri
    val state = com.music.spotui.ui.screens.rememberLyricsState(vm, title, artist, hold)
    com.music.spotui.ui.screens.KeepScreenOnForLyrics(song.playingState.value && state is LyricsViewModel.State.Loaded)

    val liveKey = "$playingUri|${SongPlayer.currentTrackId}|$title|$artist"
    val heldKey = remember { arrayOf(liveKey) }
    if (!hold) heldKey[0] = liveKey
    val trackKey = if (hold) heldKey[0] else liveKey

    DisposableEffect(hold, blend) {
        lyricsPosition = if (hold && blend != null) ({ blend.positionMs().coerceAtLeast(0L) })
        else ({ SongPlayer.getCurrentPosition().coerceAtLeast(0L) })
        onDispose { lyricsPosition = { SongPlayer.getCurrentPosition().coerceAtLeast(0L) } }
    }

    when (val current = state) {
        is LyricsViewModel.State.Loading -> TvLyricsSkeleton(modifier.padding(contentPadding))
        is LyricsViewModel.State.NotFound -> Box(
            modifier.padding(contentPadding),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = stringResource(if (SongPlayer.isEpisode) R.string.tv_no_captions else R.string.immersive_lyrics_none),
                fontFamily = AppSans,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.65f),
            )
        }
        is LyricsViewModel.State.Loaded -> {
            key(trackKey) {
                Crossfade(
                    targetState = current.lyrics,
                    animationSpec = tween(260),
                    label = "tvLyricsSwap",
                    modifier = modifier.fillMaxSize(),
                ) { shown ->
                    val live = shown === current.lyrics
                    TvSpotifyLyricsList(
                        lyrics = shown,
                        trackKey = trackKey,
                        contentPadding = contentPadding,
                        translations = current.translations.takeIf { live && current.showTranslation },
                        romanizing = LyricsRomanizationPref.on && shown.hasRomanization,
                        large = large,
                    )
                }
            }
        }
    }
}

@Composable
private fun TvSpotifyLyricsList(
    lyrics: Lyrics,
    trackKey: String,
    contentPadding: PaddingValues,
    translations: List<String>?,
    romanizing: Boolean,
    large: Boolean,
) {
    val lines = lyrics.lines
    val synced = lines.any { it.timeMs > 0L } || lyrics.synced
    val playing = Graph.currentSongState.playingState.value
    val playhead = rememberLyricsPlayhead(trackKey, playing, fps = 15)
    val listState = rememberLazyListState()
    val reduce = rememberReduceMotion()
    val density = LocalDensity.current
    val focusOffsetPx = with(density) { (if (large) 128.dp else 74.dp).roundToPx() }

    val nowMs = playhead.clock.longValue
    val activeIdx = if (synced) {
        var found = -1
        for (i in lines.indices) {
            if (lines[i].timeMs <= nowMs) found = i else break
        }
        found
    } else -1

    var userScrollAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect {
            if (it is DragInteraction.Start || it is DragInteraction.Stop) userScrollAt = System.currentTimeMillis()
        }
    }

    var placed by remember(trackKey) { mutableStateOf(false) }
    LaunchedEffect(activeIdx, synced) {
        if (!synced || activeIdx < 0) return@LaunchedEffect
        if (!placed) {
            placed = true
            listState.scrollToItem(activeIdx, -focusOffsetPx)
            return@LaunchedEffect
        }
        val wait = 2_800L - (System.currentTimeMillis() - userScrollAt)
        if (wait > 0L) delay(wait)
        if (reduce) listState.scrollToItem(activeIdx, -focusOffsetPx)
        else {
            val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIdx }
            if (item != null) {
                val delta = (item.offset - focusOffsetPx).toFloat()
                if (kotlin.math.abs(delta) > 2f) {
                    listState.animateScrollToItem(activeIdx, -focusOffsetPx)
                }
            } else {
                listState.animateScrollToItem(activeIdx, -focusOffsetPx)
            }
        }
    }

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(if (large) 14.dp else 10.dp),
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val h = size.height.coerceAtLeast(1f)
                val topStop = (32.dp.toPx() / h).coerceIn(0f, 0.20f)
                val botFade = (64.dp.toPx() / h).coerceIn(0.10f, 0.40f)
                drawRect(
                    brush = Brush.verticalGradient(
                        0.00f to Color.Transparent,
                        (topStop * 0.4f) to Color.Black.copy(alpha = 0.35f),
                        topStop to Color.Black,
                        (1f - botFade) to Color.Black,
                        (1f - botFade * 0.55f) to Color.Black.copy(alpha = 0.48f),
                        (1f - botFade * 0.22f) to Color.Black.copy(alpha = 0.12f),
                        0.97f to Color.Transparent,
                        1.00f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        itemsIndexed(lines, key = { i, l -> "$i:${l.timeMs}" }) { i, line ->
            val state = when {
                !synced -> 2
                activeIdx < 0 -> 1
                i < activeIdx -> -1
                i == activeIdx -> 0
                else -> 1
            }
            val nextMs = lines.getOrNull(i + 1)?.timeMs
            TvSpotifyLyricRow(
                line = line,
                state = state,
                nowMs = nowMs,
                nextLineMs = nextMs,
                translation = translations?.getOrNull(i)?.takeIf { it.isNotBlank() },
                romanization = if (romanizing) line.romanization?.takeIf { it.isNotBlank() } else null,
                large = large,
                onSeek = if (synced && line.timeMs >= 0L) ({ SongPlayer.seekTo(line.timeMs) }) else null,
            )
        }
        item("pad-bottom") { Spacer(Modifier.height(140.dp)) }
    }
}

@Composable
private fun TvSpotifyLyricRow(
    line: LyricLine,
    state: Int, // -1 sung, 0 current, 1 upcoming, 2 unsynced
    nowMs: Long,
    nextLineMs: Long?,
    translation: String?,
    romanization: String?,
    large: Boolean,
    onSeek: (() -> Unit)?,
) {
    var focused by remember { mutableStateOf(false) }
    val targetColor = when {
        focused -> Color.White
        state == 0 || state == 2 -> Color.White
        state < 0 -> Color.White.copy(alpha = 0.58f)
        else -> Color.White.copy(alpha = 0.36f)
    }
    val color by animateColorAsState(targetColor, tween(260, easing = FastOutSlowInEasing), label = "tvSpLyricColor")
    val fontSize = if (large) 31.sp else 24.sp
    val lineHeight = if (large) 38.sp else 30.sp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) Color.White.copy(alpha = 0.10f) else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .then(
                if (onSeek != null) Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onSeek,
                ) else Modifier,
            )
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = line.text.ifBlank { "♪" },
            fontFamily = AppSans,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = FontWeight.Bold,
            color = color,
        )
        if (!line.background.isNullOrBlank()) {
            val bgWords = line.backgroundWords
            val bgStart = bgWords?.firstOrNull()?.startMs ?: line.timeMs
            val bgEnd = bgWords?.lastOrNull()?.endMs ?: nextLineMs ?: (line.timeMs + 4_000L)
            val bgActive = state == 0 && nowMs in bgStart..bgEnd
            val bgDone = state < 0 || (state == 0 && nowMs > bgEnd)
            val bgTarget = when {
                bgActive -> Color.White.copy(alpha = 0.88f)
                bgDone -> Color.White.copy(alpha = 0.48f)
                else -> Color.White.copy(alpha = 0.30f)
            }
            val bgColor by animateColorAsState(bgTarget, tween(220, easing = FastOutSlowInEasing), label = "tvSpBgColor")
            Text(
                text = line.background.orEmpty(),
                fontFamily = AppSans,
                fontSize = if (large) 19.sp else 16.sp,
                lineHeight = if (large) 24.sp else 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = bgColor,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (romanization != null) {
            Text(
                text = romanization,
                fontFamily = AppSans,
                fontSize = if (large) 16.sp else 13.5.sp,
                color = color.copy(alpha = color.alpha * 0.78f),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (translation != null) {
            Text(
                text = translation,
                fontFamily = AppSans,
                fontSize = if (large) 17.sp else 14.sp,
                color = color.copy(alpha = color.alpha * 0.85f),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun TvLyricsSkeleton(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "tvLyrSk")
    val a by t.animateFloat(0.08f, 0.18f, infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    val bar = Color.White.copy(alpha = a)
    Column(modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        listOf(0.58f, 0.72f, 0.48f, 0.66f, 0.40f).forEach { w ->
            Box(Modifier.fillMaxWidth(w).height(24.dp).clip(RoundedCornerShape(6.dp)).background(bar))
        }
    }
}
