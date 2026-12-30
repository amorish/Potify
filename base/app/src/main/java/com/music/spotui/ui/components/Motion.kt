package com.music.spotui.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import app.myspoti.engine.R
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch

/**
 * Official-app press feedback: the control shrinks a little under the finger and
 * springs back on release, no ripple. Animates only while pressed.
 */
fun Modifier.pressable(
    pressedScale: Float = 0.9f,
    enabled: Boolean = true,
    onPressHint: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val hinted = if (onPressHint == null) Modifier else Modifier.pressHint(onPressHint)
    hinted.then(pressScale(source, pressedScale)).clickable(source, indication = null, enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
}

/**
 * Material's minimum touch target. A small glyph keeps its drawn size and gets a box this size
 * to answer the finger: `Modifier.size(MinTouch).pressable { }.wrapContentSize().size(26.dp)`
 * (the click on the box, the glyph centred in it), with the spacing around it reduced by the
 * difference so the drawn layout stays where it was. [pressable] itself never grows anything.
 */
val MinTouch = 48.dp

/**
 * Calls [onHint] when a finger rests on the element (80 ms without moving past the
 * touch slop) or taps it: the page behind it starts loading ~100 ms before the
 * click. A touch that turns into a scroll asks for nothing.
 */
fun Modifier.pressHint(onHint: () -> Unit): Modifier = composed {
    // The gesture is not restarted when a caller passes a new lambda: a recomposition under a finger keeps the touch.
    val currentOnHint by rememberUpdatedState(onHint)
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val slop = viewConfiguration.touchSlop
            var moved = false
            withTimeoutOrNull(80) {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if ((change.position - down.position).getDistance() > slop) { moved = true; break }
                    if (!change.pressed) break
                }
            }
            if (!moved) currentOnHint()
        }
    }
}

/** The shrink of [pressable], for a control whose clickable sits further down the chain. */
fun Modifier.pressScale(source: MutableInteractionSource, pressedScale: Float = 0.9f): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) pressedScale else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "press",
    )
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/**
 * The few durations shared by small transitions across the UI:
 * a colour or glyph changing state, and content arriving in place of its placeholder.
 */
object Motion {
    const val FADE_MS = 150
    const val COLOR_MS = 160
    const val FILTER_IN_MS = 180
    const val FILTER_OUT_MS = 140
    const val CONTENT_MS = 220
}

/** Smoothly transitions a tint/chip/button color, snapping instantly under "Remove animations". */
@Composable
fun animatedTint(
    target: Color,
    durationMs: Int = Motion.COLOR_MS,
    label: String = "animatedTint",
): Color {
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    return androidx.compose.animation.animateColorAsState(
        targetValue = target,
        animationSpec = if (reduce) androidx.compose.animation.core.snap()
        else tween(durationMs, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = label,
    ).value
}

/**
 * One glyph replacing another (play/pause, a heart filling, a follow check), as in the official
 * app: the new one springs in from a smaller size while the old one fades out, instead of
 * swapping in a single frame. Shown at once on first display; a plain swap under "Remove
 * animations". [target] is what the glyph shows (a Boolean, an icon...).
 */
@Composable
fun <T> GlyphSwap(target: T, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    AnimatedContent(
        targetState = target,
        modifier = modifier,
        transitionSpec = {
            if (reduce) EnterTransition.None togetherWith ExitTransition.None
            else (scaleIn(spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.6f) + fadeIn(tween(120))) togetherWith
                (scaleOut(tween(120), targetScale = 0.6f) + fadeOut(tween(90)))
        },
        contentAlignment = Alignment.Center,
        label = "glyphSwap",
    ) { content(it) }
}

/**
 * The play/pause glyph of the official app with a smooth, debounced loading ring transition.
 * [playing] picks the pause glyph; brief buffering flashes (< 160 ms) do not flicker the spinner.
 */
@Composable
fun PlayPauseIcon(
    playing: Boolean,
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
) {
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    var showLoading by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(loading) {
        if (loading) {
            kotlinx.coroutines.delay(160L)
            showLoading = true
        } else {
            showLoading = false
        }
    }
    val visual = when {
        showLoading -> 2
        playing -> 1
        else -> 0
    }
    AnimatedContent(
        targetState = visual,
        transitionSpec = {
            if (reduce) EnterTransition.None togetherWith ExitTransition.None
            else (fadeIn(tween(180, easing = androidx.compose.animation.core.FastOutSlowInEasing)) +
                scaleIn(tween(200, easing = androidx.compose.animation.core.FastOutSlowInEasing), initialScale = 0.86f)) togetherWith
                (fadeOut(tween(140, easing = androidx.compose.animation.core.FastOutSlowInEasing)) +
                    scaleOut(tween(140, easing = androidx.compose.animation.core.FastOutSlowInEasing), targetScale = 0.86f))
        },
        contentAlignment = Alignment.Center,
        label = "playPauseSwap",
    ) { state ->
        if (state == 2) {
            androidx.compose.material3.CircularProgressIndicator(
                color = tint,
                strokeWidth = 2.dp,
                strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                modifier = modifier.padding(3.dp),
            )
        } else {
            Icon(
                painter = painterResource(if (state == 1) R.drawable.ic_playing else R.drawable.play_svgrepo_com),
                contentDescription = contentDescription,
                tint = tint,
                modifier = modifier,
            )
        }
    }
}

/**
 * A page that loads: its content fades in over its placeholder ([Loader]) instead of replacing
 * it in one frame. A page shown from the cache (not loading at first) appears at once, and an
 * update of a page already shown keeps its composition and its state (same [loading], no fade).
 * A plain cut under "Remove animations". [content] gets whether it draws the loading state.
 */
@Composable
fun LoadedFade(loading: Boolean, modifier: Modifier = Modifier, content: @Composable (loading: Boolean) -> Unit) {
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    androidx.compose.animation.Crossfade(
        targetState = loading,
        modifier = modifier,
        animationSpec = if (reduce) androidx.compose.animation.core.snap() else tween(Motion.CONTENT_MS),
        label = "loadedFade",
    ) { content(it) }
}

/**
 * A row of a lazy list arriving in place of the list's placeholder rows: it fades in once instead
 * of popping. A list laid out with its rows at once (from the cache) shows them still, and rows
 * scrolled into view never fade (Compose animates only items new to the list). Nothing moves:
 * no placement animation. Nothing under "Remove animations". Only for items with stable keys.
 */
@Composable
fun LazyItemScope.arrivingRow(): Modifier =
    if (com.music.spotui.ui.look.rememberReduceMotion()) Modifier
    else Modifier.animateItem(fadeInSpec = tween(Motion.CONTENT_MS), placementSpec = null, fadeOutSpec = null)

/**
 * A placeholder row of a lazy list: it fades out as the real rows ([arrivingRow]) fade in over
 * it, instead of vanishing in one frame. Nothing under "Remove animations".
 */
@Composable
fun LazyItemScope.leavingPlaceholder(): Modifier =
    if (com.music.spotui.ui.look.rememberReduceMotion()) Modifier
    else Modifier.animateItem(fadeInSpec = null, placementSpec = null, fadeOutSpec = tween(Motion.CONTENT_MS))

/**
 * A row of a lazy list that reorders or loses items: it slides to its new place, on the spring
 * of the library's rows. No fades (a row that comes or goes simply is, or is not, there), and
 * no slide under "Remove animations". Only for items with stable keys.
 */
@Composable
fun LazyItemScope.animatedRow(): Modifier = Modifier.animateItem(
    fadeInSpec = null, fadeOutSpec = null,
    placementSpec = if (com.music.spotui.ui.look.rememberReduceMotion()) null else spring(
        stiffness = Spring.StiffnessMediumLow,
        visibilityThreshold = androidx.compose.ui.unit.IntOffset.VisibilityThreshold,
    ),
)

/** Smooth fade + gentle bouncy spring placement for live insertions/removals (e.g. Liked Songs). */
@Composable
fun LazyItemScope.animatedInsertRow(): Modifier =
    if (com.music.spotui.ui.look.rememberReduceMotion()) Modifier
    else Modifier.animateItem(
        fadeInSpec = tween(320),
        fadeOutSpec = tween(220),
        placementSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioLowBouncy,
            visibilityThreshold = androidx.compose.ui.unit.IntOffset.VisibilityThreshold,
        ),
    )

/**
 * Crisp fade + spring placement for filtered, sorted, or deletable lazy list rows.
 * Use ONLY on items with unique stable keys; becomes a no-op under "Remove animations".
 */
@Composable
fun LazyItemScope.animatedFilterRow(): Modifier =
    if (com.music.spotui.ui.look.rememberReduceMotion()) Modifier
    else Modifier.animateItem(
        fadeInSpec = tween(Motion.FILTER_IN_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        fadeOutSpec = tween(Motion.FILTER_OUT_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        placementSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            visibilityThreshold = androidx.compose.ui.unit.IntOffset.VisibilityThreshold,
        ),
    )

internal class TogglePopState(
    val scale: Float,
    val burst: Float,
    val reduceMotion: Boolean,
)

/**
 * Tactile spring pop + expanding burst ring when [active] toggles on the same [itemKey]
 * (like/add to playlist), suppressed when [itemKey] changes (track skip / recycled row).
 */
@Composable
internal fun rememberTogglePop(active: Boolean, itemKey: Any? = null): TogglePopState {
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    val scale = remember { Animatable(1f) }
    val burst = remember { Animatable(0f) }
    var initialized by remember { mutableStateOf(false) }
    var prevKey by remember { mutableStateOf(itemKey) }
    var prevActive by remember { mutableStateOf(active) }

    LaunchedEffect(active, itemKey, reduce) {
        if (!initialized || prevKey != itemKey) {
            initialized = true
            prevKey = itemKey
            prevActive = active
            scale.snapTo(1f)
            burst.snapTo(0f)
            return@LaunchedEffect
        }
        if (prevActive == active) return@LaunchedEffect
        prevActive = active
        if (reduce) {
            scale.snapTo(1f)
            burst.snapTo(0f)
            return@LaunchedEffect
        }
        if (active) {
            launch {
                scale.animateTo(0.84f, tween(50, easing = FastOutLinearInEasing))
                scale.animateTo(
                    1f,
                    spring(dampingRatio = 0.48f, stiffness = 480f),
                    initialVelocity = 3.4f,
                )
            }
            launch {
                burst.snapTo(0f)
                burst.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
                burst.snapTo(0f)
            }
        } else {
            burst.snapTo(0f)
            scale.animateTo(0.87f, tween(65, easing = FastOutLinearInEasing))
            scale.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 550f))
        }
    }
    return TogglePopState(scale = scale.value, burst = burst.value, reduceMotion = reduce)
}

/** Animated Add -> Check badge for playlist/queue rows (SavedInSheet, AddSongsScreen). */
@Composable
fun AnimatedAddCheckIcon(
    added: Boolean,
    addedIcon: ImageVector,
    unaddedIcon: ImageVector,
    addedContentDescription: String?,
    unaddedContentDescription: String?,
    addedTint: Color,
    unaddedTint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    itemKey: Any? = null,
) {
    val pop = rememberTogglePop(active = added, itemKey = itemKey)
    val progress by animateFloatAsState(
        targetValue = if (added) 1f else 0f,
        animationSpec = if (pop.reduceMotion) androidx.compose.animation.core.snap()
        else if (added) spring(dampingRatio = 0.76f, stiffness = 620f)
        else tween(150),
        label = "addCheckProgress",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .graphicsLayer { scaleX = pop.scale; scaleY = pop.scale },
    ) {
        if (pop.burst > 0f && pop.burst < 1f) {
            Canvas(Modifier.size(size * 1.5f)) {
                val r = (size.toPx() * 0.44f) * (0.9f + 0.58f * pop.burst)
                val a = (1f - pop.burst) * 0.45f
                val sw = (2.dp.toPx() * (1f - 0.7f * pop.burst)).coerceAtLeast(0.5f)
                drawCircle(color = addedTint.copy(alpha = a), radius = r, style = Stroke(width = sw))
            }
        }
        val unaddedAlpha = (1f - progress * 2.4f).coerceIn(0f, 1f)
        if (unaddedAlpha > 0.01f) {
            val unaddedScale = 1f - 0.30f * progress
            Icon(
                unaddedIcon,
                contentDescription = if (!added) unaddedContentDescription else null,
                tint = unaddedTint,
                modifier = Modifier
                    .size(size)
                    .graphicsLayer { scaleX = unaddedScale; scaleY = unaddedScale; alpha = unaddedAlpha },
            )
        }
        val addedAlpha = ((progress - 0.14f) / 0.42f).coerceIn(0f, 1f)
        if (addedAlpha > 0.01f) {
            val addedScale = 0.52f + 0.48f * progress
            Icon(
                addedIcon,
                contentDescription = if (added) addedContentDescription else null,
                tint = addedTint,
                modifier = Modifier
                    .size(size)
                    .graphicsLayer { scaleX = addedScale; scaleY = addedScale; alpha = addedAlpha },
            )
        }
    }
}

/**
 * Connected segmented pill bar where the active pill smoothly slides and resizes between labels.
 * Works for both equal-width ([equalWidth] = true) and natural-width labels.
 */
@Composable
fun SlidingSegmentedTabs(
    selectedIndex: Int,
    count: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = com.music.spotui.ui.theme.tone(0xFF1E1E1E),
    indicatorColor: Color = com.music.spotui.ui.theme.AppAccent,
    innerPadding: Dp = 3.dp,
    equalWidth: Boolean = false,
    content: @Composable (index: Int, selected: Boolean) -> Unit,
) {
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val positions = androidx.compose.runtime.remember(count) {
        androidx.compose.runtime.mutableStateListOf<Pair<Float, Float>>().apply {
            repeat(count) { add(0f to 0f) }
        }
    }
    val safeIndex = selectedIndex.coerceIn(0, (count - 1).coerceAtLeast(0))
    val target = positions.getOrNull(safeIndex) ?: (0f to 0f)
    val measured = target.second > 0f
    val animX = androidx.compose.runtime.remember { Animatable(0f) }
    val animW = androidx.compose.runtime.remember { Animatable(0f) }
    var snapped by androidx.compose.runtime.remember { mutableStateOf(false) }
    LaunchedEffect(target.first, target.second, reduce) {
        if (target.second <= 0f) return@LaunchedEffect
        if (!snapped || reduce) {
            animX.snapTo(target.first)
            animW.snapTo(target.second)
            snapped = true
        } else {
            val spec = spring<Float>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
            launch { animX.animateTo(target.first, spec) }
            launch { animW.animateTo(target.second, spec) }
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(containerColor)
            .padding(innerPadding),
    ) {
        if (measured && animW.value > 0f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        translationX = animX.value
                    },
            ) {
                Box(
                    modifier = Modifier
                        .width(with(density) { animW.value.toDp() })
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(indicatorColor),
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (i in 0 until count) {
                val itemModifier = if (equalWidth) Modifier.weight(1f) else Modifier
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = itemModifier
                        .onGloballyPositioned { coords ->
                            val entry = coords.positionInParent().x to coords.size.width.toFloat()
                            if (i in positions.indices && positions[i] != entry) positions[i] = entry
                        }
                        .clip(RoundedCornerShape(50))
                        .clickable(
                            interactionSource = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                        ) { onSelect(i) },
                ) {
                    content(i, i == safeIndex)
                }
            }
        }
    }
}
