/*
 * Adapted from BitChord (https://github.com/kushagrasinghx/BitChord), GPL-3.0-or-later.
 * Modified for Myspoti / Revera / Potify.
 */
package com.music.spotui.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.spotui.data.preferences.PlayerLyricsPreviewLinesPref
import com.music.spotui.di.Haptics
import com.music.spotui.ui.look.SweptLine
import com.music.spotui.ui.look.SweptLyricLine
import com.music.spotui.ui.look.toSwept
import com.music.spotui.ui.viewmodel.LyricsViewModel

@Composable
internal fun lyricPreviewHeight() = with(LocalDensity.current) {
    maxOf(28.dp, 19.sp.toDp() + 8.dp) * PlayerLyricsPreviewLinesPref.lines
}

private data class ActiveInlineLyric(
    val index: Int,
    val text: String,
    val swept: SweptLine?,
    val prevText: String?,
    val nextText: String?,
)

private fun previewLineTextOrNull(raw: String?): String? =
    raw?.trim()?.takeUnless { it.isBlank() || it == "♪" || it == "•••" || it == "..." }

@Composable
internal fun CurrentLyricLine(
    lyricsState: LyricsViewModel.State,
    playing: Boolean,
    position: () -> Long,
    onOpenLyrics: () -> Unit,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
) {
    if (!visible) {
        Spacer(modifier.height(lyricPreviewHeight()))
        return
    }
    val frame = rememberFrameClock(playing && lyricsState is LyricsViewModel.State.Loaded, fps = 60)
    val currentPosition by rememberUpdatedState(position)
    val loadedLyrics = (lyricsState as? LyricsViewModel.State.Loaded)?.lyrics
    val wordMode = remember(loadedLyrics) { loadedLyrics?.lines?.any { !it.words.isNullOrEmpty() } == true }
    val clock = remember { mutableLongStateOf(currentPosition().coerceAtLeast(0L)) }
    LaunchedEffect(playing, wordMode, loadedLyrics) {
        clock.longValue = currentPosition().coerceAtLeast(0L)
        if (!playing || !wordMode) return@LaunchedEffect
        while (true) {
            withFrameMillis {
                clock.longValue = currentPosition().coerceAtLeast(0L)
            }
        }
    }
    val activeIndex by remember(lyricsState, frame) {
        derivedStateOf {
            frame.value
            val pos = currentPosition().coerceAtLeast(0L)
            if (!playing || !wordMode) clock.longValue = pos
            val lyrics = loadedLyrics ?: return@derivedStateOf -1
            if (!lyrics.synced || lyrics.lines.isEmpty()) return@derivedStateOf -1
            val idx = lyrics.lines.indexOfLast { it.timeMs <= pos + 180L }
            if (idx < 0) return@derivedStateOf -1
            val text = lyrics.lines[idx].text.trim()
            if (text.isBlank() || text == "♪" || text == "•••" || text == "...") -1 else idx
        }
    }
    val activeLine = remember(loadedLyrics, activeIndex, wordMode) {
        val lyrics = loadedLyrics
        if (lyrics == null || activeIndex !in lyrics.lines.indices) null
        else {
            val line = lyrics.lines[activeIndex]
            val nextMs = lyrics.lines.getOrNull(activeIndex + 1)?.timeMs
            val swept = if (wordMode && !line.words.isNullOrEmpty()) line.toSwept(nextMs).takeIf { it.words.isNotEmpty() } else null
            ActiveInlineLyric(
                index = activeIndex,
                text = line.text.trim(),
                swept = swept,
                prevText = previewLineTextOrNull(lyrics.lines.getOrNull(activeIndex - 1)?.text),
                nextText = previewLineTextOrNull(lyrics.lines.getOrNull(activeIndex + 1)?.text),
            )
        }
    }
    val instrumentalProgress by remember(lyricsState, frame) {
        derivedStateOf {
            frame.value
            val lyrics = loadedLyrics ?: return@derivedStateOf null
            if (!lyrics.synced || lyrics.lines.isEmpty()) return@derivedStateOf null
            val pos = currentPosition().coerceAtLeast(0L)
            val rawIdx = lyrics.lines.indexOfLast { it.timeMs <= pos + 180L }
            val window = com.music.spotui.ui.screens.instrumentalGapWindow(lyrics.lines, rawIdx, pos, leadMs = 180L)
                ?: return@derivedStateOf null
            ((pos - window.first).toFloat() / (window.second - window.first).coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
        }
    }
    val isInstrumental = instrumentalProgress != null
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(lyricPreviewHeight())
            .then(
                if (activeLine != null || isInstrumental) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        Haptics.click()
                        onOpenLyrics()
                    }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        val previewMaxLines = PlayerLyricsPreviewLinesPref.lines
        val lyricStyle = TextStyle(
            fontFamily = com.music.spotui.ui.theme.AppSans,
            fontSize = 15.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.SemiBold,
            platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
        )
        AnimatedContent(
            modifier = Modifier.clipToBounds(),
            targetState = activeLine?.takeUnless { isInstrumental },
            contentKey = { if (it != null) "l:${it.index}" else if (isInstrumental) "inst" else "none" },
            transitionSpec = {
                val from = initialState
                val to = targetState
                if (previewMaxLines >= 2 && from != null && to != null) {
                    val direction = to.index - from.index
                    if (kotlin.math.abs(direction) == 1) {
                        (fadeIn(tween(260)) + slideInVertically(tween(260)) { direction * it / previewMaxLines })
                            .togetherWith(fadeOut(tween(260)) + slideOutVertically(tween(260)) { -direction * it / previewMaxLines })
                    } else fadeIn(tween(150)).togetherWith(fadeOut(tween(150)))
                } else (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 3 })
                    .togetherWith(fadeOut(tween(150)) + slideOutVertically(tween(150)) { -it / 3 })
            },
            label = "currentLyricStrip",
        ) { item ->
            if (item != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val multiLineWindow = previewMaxLines >= 3
                    val showNext = (previewMaxLines == 2 && item.nextText != null) || multiLineWindow
                    Column(Modifier.weight(1f, fill = false)) {
                        if (multiLineWindow) {
                            Text(
                                text = item.prevText.orEmpty(),
                                color = Color.White.copy(alpha = 0.45f),
                                style = lyricStyle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (item.swept != null) {
                            SweptLyricLine(
                                line = item.swept,
                                clock = clock,
                                style = lyricStyle,
                                dimAlpha = 0.42f,
                                maxLines = if (showNext) 1 else previewMaxLines,
                                overflow = TextOverflow.Ellipsis,
                                feather = true,
                                rise = false,
                                color = Color.White,
                            )
                        } else {
                            Text(
                                text = item.text,
                                color = Color.White.copy(alpha = 0.92f),
                                style = lyricStyle,
                                maxLines = if (showNext) 1 else previewMaxLines,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (showNext) {
                            Text(
                                text = item.nextText.orEmpty(),
                                color = Color.White.copy(alpha = 0.65f),
                                style = lyricStyle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else if (isInstrumental) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    com.music.spotui.ui.screens.InstrumentalBreakDots(
                        inactiveColor = Color.White.copy(alpha = 0.36f),
                        activeColor = Color.White,
                        progress = instrumentalProgress ?: 0f,
                        dotSize = 7.dp,
                    )
                    Spacer(Modifier.weight(1f))
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else {
                Spacer(Modifier.fillMaxWidth().height(19.dp))
            }
        }
    }
}

/** Source metadata never shares this row. Very large times can wrap onto separate rows. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlayerTimeLabels(modifier: Modifier = Modifier, labels: @Composable () -> Unit) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        labels()
    }
}
