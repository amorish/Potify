package com.music.spotui.ui.components

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.myspoti.engine.R
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.preferences.SwipeActionPref
import com.music.spotui.data.preferences.TrackSwipeAction
import com.music.spotui.data.api.SpotifySync
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppBackground
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun ConfigurableSwipeRow(
    song: SongsModel,
    modifier: Modifier = Modifier,
    background: Color = AppBackground,
    onAddToPlaylist: ((SongsModel) -> Unit)? = null,
    onRemoveFromPlaylist: ((SongsModel) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val threshold = with(density) { 96.dp.toPx() }
    val maxDrag = threshold * 1.4f
    val offset = remember { Animatable(0f) }
    var armed by remember { mutableStateOf(false) }
    val current by rememberUpdatedState(song)

    val leftAction = SwipeActionPref.leftAction
    val rightAction = SwipeActionPref.rightAction

    val allowRight = leftAction != TrackSwipeAction.OFF
    val allowLeft = rightAction != TrackSwipeAction.OFF

    val revealed by remember(offset) { derivedStateOf { offset.value != 0f } }
    val isRightSwipe by remember(offset) { derivedStateOf { offset.value > 0f } }

    val activeAction = if (isRightSwipe) leftAction else rightAction

    fun executeAction(action: TrackSwipeAction) {
        when (action) {
            TrackSwipeAction.ADD_TO_QUEUE -> SongQueue.add(context, current)
            TrackSwipeAction.PLAY_NEXT -> SongQueue.add(context, current, next = true)
            TrackSwipeAction.LIKE_FAVORITE -> {
                val trackId = current.spotifyTrackId
                if (trackId.isNotBlank()) {
                    val currentlyLiked = com.music.spotui.di.SongPlayer.library[trackId] == true
                    com.music.spotui.di.SongPlayer.setTrackSaved(trackId, !currentlyLiked)
                }
            }
            TrackSwipeAction.ADD_TO_PLAYLIST -> onAddToPlaylist?.invoke(current)
            TrackSwipeAction.REMOVE_FROM_PLAYLIST -> onRemoveFromPlaylist?.invoke(current)
            TrackSwipeAction.OFF -> {}
        }
    }

    Box(modifier = modifier.fillMaxWidth()) {
        if (revealed && activeAction != TrackSwipeAction.OFF) {
            val (color, icon) = when (activeAction) {
                TrackSwipeAction.ADD_TO_QUEUE -> AppAccent to Icons.AutoMirrored.Filled.PlaylistAdd
                TrackSwipeAction.PLAY_NEXT -> Color(0xFF10B981) to Icons.AutoMirrored.Filled.PlaylistPlay
                TrackSwipeAction.LIKE_FAVORITE -> Color(0xFFEC4899) to Icons.Filled.Favorite
                TrackSwipeAction.ADD_TO_PLAYLIST -> Color(0xFF3B82F6) to Icons.AutoMirrored.Filled.PlaylistAddCheck
                TrackSwipeAction.REMOVE_FROM_PLAYLIST -> Color(0xFFEF4444) to Icons.Outlined.Delete
                TrackSwipeAction.OFF -> AppAccent to Icons.AutoMirrored.Filled.PlaylistAdd
            }
            Box(
                contentAlignment = if (isRightSwipe) Alignment.CenterStart else Alignment.CenterEnd,
                modifier = Modifier
                    .matchParentSize()
                    .background(if (armed) color else color.copy(alpha = 0.6f)),
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.padding(horizontal = 24.dp).size(26.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .background(background)
                .pointerInput(song.id, allowRight, allowLeft) {
                    if (!allowRight && !allowLeft) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (armed) executeAction(activeAction)
                            armed = false
                            scope.launch { offset.animateTo(0f, spring()) }
                        },
                        onDragCancel = {
                            armed = false
                            scope.launch { offset.animateTo(0f, spring()) }
                        },
                    ) { change, dx ->
                        change.consume()
                        val minBound = if (allowLeft) -maxDrag else 0f
                        val maxBound = if (allowRight) maxDrag else 0f
                        val next = (offset.value + dx).coerceIn(minBound, maxBound)
                        scope.launch { offset.snapTo(next) }
                        val nowArmed = abs(next) >= threshold
                        if (nowArmed && !armed) haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        armed = nowArmed
                    }
                },
        ) { content() }
    }
}

/** Legacy wrapper mapping [SwipeToQueue] to [ConfigurableSwipeRow]. */
@Composable
fun SwipeToQueue(
    song: SongsModel,
    modifier: Modifier = Modifier,
    strip: Color = AppAccent,
    iconTint: Color = Color.Black,
    background: Color = AppBackground,
    content: @Composable () -> Unit,
) {
    ConfigurableSwipeRow(
        song = song,
        modifier = modifier,
        background = background,
        content = content,
    )
}
