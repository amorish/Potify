package com.music.spotui.ui.screens

import androidx.compose.ui.graphics.drawscope.clipPath

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import app.myspoti.engine.R
import com.music.spotui.data.preferences.EqPreset
import com.music.spotui.data.preferences.EqualizerPref
import com.music.spotui.di.EqBands
import com.music.spotui.di.Spatial
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.tone
import kotlin.math.abs
import kotlin.math.ln

/** Spotify-style 6 visual control points mapped onto the engine's 10-band EQ in log-frequency space. */
internal val EQ_CONTROL_FREQS = floatArrayOf(60f, 150f, 400f, 1_000f, 2_400f, 15_000f)
private val EQ_CONTROL_LABELS = listOf("60 Hz", "150 Hz", "400 Hz", "1 kHz", "2.4 kHz", "15 kHz")

private fun interpolateLogFreq(xs: FloatArray, ys: FloatArray, targetFreq: Float): Float {
    val n = xs.size
    if (n == 0) return 0f
    val lx = ln(targetFreq.toDouble()).toFloat()
    val lxs = FloatArray(n) { ln(xs[it].toDouble()).toFloat() }
    if (lx <= lxs.first()) return ys.first()
    if (lx >= lxs.last()) return ys.last()
    if (n == 2) {
        val t = (lx - lxs[0]) / (lxs[1] - lxs[0])
        return ys[0] + (ys[1] - ys[0]) * t
    }
    // Fritsch-Carlson monotone cubic Hermite interpolation in log-frequency space:
    // matches the smooth curve drawn on screen with zero overshoot.
    val h = FloatArray(n - 1) { lxs[it + 1] - lxs[it] }
    val m = FloatArray(n - 1) { (ys[it + 1] - ys[it]) / h[it] }
    val d = FloatArray(n)
    d[0] = m[0]
    d[n - 1] = m[n - 2]
    for (i in 1 until n - 1) {
        d[i] = if (m[i - 1] * m[i] <= 0f) 0f else (m[i - 1] + m[i]) * 0.5f
    }
    for (i in 0 until n - 1) {
        if (m[i] == 0f) { d[i] = 0f; d[i + 1] = 0f }
        else {
            val a = d[i] / m[i]; val b = d[i + 1] / m[i]
            val s = a * a + b * b
            if (s > 9f) {
                val tau = 3f / kotlin.math.sqrt(s)
                d[i] = tau * a * m[i]; d[i + 1] = tau * b * m[i]
            }
        }
    }
    for (i in 0 until n - 1) {
        if (lx in lxs[i]..lxs[i + 1]) {
            val t = (lx - lxs[i]) / h[i]
            val t2 = t * t; val t3 = t2 * t
            val h00 = 2 * t3 - 3 * t2 + 1
            val h10 = t3 - 2 * t2 + t
            val h01 = -2 * t3 + 3 * t2
            val h11 = t3 - t2
            return h00 * ys[i] + h10 * h[i] * d[i] + h01 * ys[i + 1] + h11 * h[i] * d[i + 1]
        }
    }
    return ys.last()
}

internal fun tenBandsToControlPoints(tenBands: FloatArray): FloatArray =
    FloatArray(EQ_CONTROL_FREQS.size) { i ->
        interpolateLogFreq(EqBands.FREQUENCIES, tenBands, EQ_CONTROL_FREQS[i])
            .coerceIn(EqBands.MIN_DB, EqBands.MAX_DB)
    }

internal fun controlPointsToTenBands(points: FloatArray): FloatArray =
    FloatArray(EqBands.COUNT) { i ->
        interpolateLogFreq(EQ_CONTROL_FREQS, points, EqBands.FREQUENCIES[i])
            .coerceIn(EqBands.MIN_DB, EqBands.MAX_DB)
    }

/**
 * Spotify-style Equalizer screen: interactive 6-node draggable curve graph with green gradient fill,
 * main Equalizer toggle, vertical preset list, and preamp / spatial / playback controls underneath.
 */
@Composable
fun EqualizerScreen(navController: NavController) {
    val ctx = LocalContext.current
    val pref = EqualizerPref
    val gains = pref.gains
    val controlPoints = remember(gains) { tenBandsToControlPoints(gains) }
    val presets = remember {
        listOf(
            EqPreset.FLAT,
            EqPreset.ACOUSTIC,
            EqPreset.BASS_BOOST,
            EqPreset.BASS_CUT,
            EqPreset.CLASSICAL,
            EqPreset.ELECTRONIC,
            EqPreset.HIP_HOP,
            EqPreset.JAZZ,
            EqPreset.POP,
            EqPreset.ROCK,
            EqPreset.SPOKEN_WORD,
            EqPreset.TREBLE_BOOST,
            EqPreset.TREBLE_CUT,
            EqPreset.VOCAL,
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A0A))
            .statusBarsPadding(),
    ) {
        // Header with dark circular back button and centered Equalizer title.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(tone(0xFF282828))
                    .clickable { navController.popBackStack() },
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.accessibility_navigate_back),
                    tint = AppText,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                stringResource(R.string.equalizer_title),
                color = AppText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            EqCurveGraph(
                points = controlPoints,
                enabled = pref.enabled,
                onPointChange = { index, db, save ->
                    val updated = controlPoints.copyOf()
                    updated[index] = (Math.round(db * 2f) / 2f).coerceIn(EqBands.MIN_DB, EqBands.MAX_DB)
                    pref.setGains(ctx, controlPointsToTenBands(updated), save = save)
                    if (!pref.enabled) pref.setEnabled(ctx, true)
                },
                onDragFinished = { pref.save(ctx) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            )

            // Main Equalizer toggle row right under the curve (Spotify layout).
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { pref.setEnabled(ctx, !pref.enabled) }
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        stringResource(R.string.equalizer_title),
                        color = AppText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        stringResource(R.string.equalizer_scope),
                        color = AppMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                androidx.compose.material3.Switch(
                    checked = pref.enabled,
                    onCheckedChange = { pref.setEnabled(ctx, it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = AppAccent,
                        uncheckedThumbColor = Color.White.copy(alpha = 0.9f),
                        uncheckedTrackColor = tone(0xFF3A3A3A),
                    ),
                )
            }

            // Preset list cleanly stacked underneath just like Spotify.
            val rowAlpha = androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (pref.enabled) 1f else 0.55f,
                animationSpec = androidx.compose.animation.core.tween(com.music.spotui.ui.components.Motion.FADE_MS),
                label = "eqRowAlpha",
            ).value
            presets.forEach { preset ->
                val selected = pref.preset == preset
                val textColor = com.music.spotui.ui.components.animatedTint(
                    if (selected && pref.enabled) AppAccent else AppText,
                    label = "eqPresetText",
                )
                val checkTint = com.music.spotui.ui.components.animatedTint(
                    if (pref.enabled) AppAccent else AppMuted,
                    label = "eqPresetCheck",
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(rowAlpha)
                        .clickable {
                            pref.setPreset(ctx, preset)
                            if (!pref.enabled) pref.setEnabled(ctx, true)
                        }
                        .padding(horizontal = 20.dp, vertical = 15.dp),
                ) {
                    Text(
                        stringResource(eqPresetLabel(preset)),
                        color = textColor,
                        fontSize = 16.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.weight(1f),
                    )
                    androidx.compose.animation.AnimatedVisibility(
                        visible = selected,
                        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(150)) +
                            androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(150), initialScale = 0.7f),
                        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)) +
                            androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(120), targetScale = 0.7f),
                    ) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = null,
                            tint = checkTint,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = pref.preset == EqPreset.CUSTOM,
                enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)) +
                    androidx.compose.animation.expandVertically(androidx.compose.animation.core.tween(180)),
                exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140)) +
                    androidx.compose.animation.shrinkVertically(androidx.compose.animation.core.tween(140)),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 15.dp),
                ) {
                    Text(
                        stringResource(R.string.eq_preset_custom),
                        color = if (pref.enabled) AppAccent else AppMuted,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        Icons.Default.Check,
                        contentDescription = null,
                        tint = if (pref.enabled) AppAccent else AppMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            HorizontalDivider(
                color = Color.White.copy(alpha = 0.08f),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )

            // Secondary tuning controls kept cleanly below the main Spotify EQ view.
            DbSlider(
                stringResource(R.string.equalizer_preamp),
                pref.preamp,
                EqBands.PREAMP_MIN_DB..EqBands.PREAMP_MAX_DB,
                pref.enabled,
                onChange = { pref.setPreamp(ctx, it, save = false) },
                onDone = { pref.save(ctx) },
            )
            Text(
                stringResource(R.string.equalizer_preamp_detail),
                color = AppMuted,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Text(
                stringResource(R.string.equalizer_reset),
                color = if (pref.enabled) AppAccent else AppMuted,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable(enabled = pref.enabled) { pref.setPreset(ctx, EqPreset.FLAT) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )

            Section(R.string.spatial_title)
            OptionRow(
                label = stringResource(R.string.spatial_enable),
                detail = stringResource(R.string.spatial_detail),
                checked = pref.spatial,
                onChecked = { pref.setSpatial(ctx, it) },
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                Text(stringResource(R.string.spatial_width), color = if (pref.spatial) AppText else AppMuted, fontSize = 13.sp, modifier = Modifier.width(64.dp))
                Slider(
                    value = pref.spatialWidth,
                    onValueChange = { pref.setSpatialWidth(ctx, widthStep(it), save = false) },
                    onValueChangeFinished = { pref.setSpatialWidth(ctx, pref.spatialWidth) },
                    valueRange = Spatial.MIN_WIDTH..Spatial.MAX_WIDTH,
                    enabled = pref.spatial,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = AppAccent, activeTrackColor = AppAccent, inactiveTrackColor = tone(0xFF3A3A3A)),
                )
                Text(widthText(pref.spatialWidth), color = AppMuted, fontSize = 12.sp, modifier = Modifier.width(64.dp).padding(start = 8.dp))
            }

            Section(R.string.equalizer_section_playback)
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                Text(stringResource(R.string.equalizer_speed), color = AppText, fontSize = 16.sp)
                Text(stringResource(R.string.equalizer_speed_detail), color = AppMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            }
            Chips(EqualizerPref.SPEEDS, { it == pref.speed }, { speedText(it) }) { pref.setSpeed(ctx, it) }
            OptionRow(
                label = stringResource(R.string.equalizer_skip_silence),
                detail = stringResource(R.string.equalizer_skip_silence_detail),
                checked = pref.skipSilence,
                onChecked = { pref.setSkipSilence(ctx, it) },
            )
        }
    }
}

@Composable
private fun EqCurveGraph(
    points: FloatArray,
    enabled: Boolean,
    onPointChange: (index: Int, db: Float, save: Boolean) -> Unit,
    onDragFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    var activeNode by remember { mutableIntStateOf(-1) }
    var isDragging by remember { mutableStateOf(false) }

    val currentPoints by rememberUpdatedState(points)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnPointChange by rememberUpdatedState(onPointChange)
    val currentOnDragFinished by rememberUpdatedState(onDragFinished)

    // Instant tracking while dragging, smooth restrained transition on preset switches & taps.
    val displayed = List(EQ_CONTROL_FREQS.size) { i ->
        animateFloatAsState(
            targetValue = points.getOrElse(i) { 0f },
            animationSpec = tween(
                durationMillis = if (isDragging && i == activeNode) 0 else 210,
                easing = FastOutSlowInEasing,
            ),
            label = "eqBand$i",
        ).value
    }

    val accent = com.music.spotui.ui.components.animatedTint(
        if (enabled) AppAccent else Color(0xFF6B6B6B),
        durationMs = 200,
        label = "eqCurveAccent",
    )
    Column(modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(216.dp)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val pts = currentPoints
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val padX = 20.dp.toPx()
                        val topPad = 24.dp.toPx()
                        val botPad = 18.dp.toPx()
                        val usableW = (w - padX * 2).coerceAtLeast(1f)
                        val usableH = (h - topPad - botPad).coerceAtLeast(1f)
                        val step = usableW / (pts.size - 1)

                        fun yToDb(y: Float): Float {
                            val norm = 1f - ((y - topPad) / usableH).coerceIn(0f, 1f)
                            val raw = EqBands.MIN_DB + norm * (EqBands.MAX_DB - EqBands.MIN_DB)
                            // Gentle magnetic detent at 0 dB for effortless flat resetting.
                            return if (abs(raw) <= 0.45f) 0f else raw
                        }

                        var best = 0
                        var bestDist = Float.MAX_VALUE
                        for (i in pts.indices) {
                            val d = abs(down.position.x - (padX + step * i))
                            if (d < bestDist) { bestDist = d; best = i }
                        }

                        activeNode = best
                        isDragging = false
                        var lastWasZero = abs(pts[best]) < 0.01f
                        var moved = false
                        down.consume()

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                val db = yToDb(change.position.y)
                                if (!moved && currentEnabled) {
                                    currentOnPointChange(best, db, true)
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                } else if (!moved) {
                                    currentOnPointChange(best, db, true)
                                } else {
                                    currentOnDragFinished()
                                }
                                change.consume()
                                break
                            }
                            val delta = change.position - down.position
                            if (!moved && delta.getDistance() > viewConfiguration.touchSlop * 0.45f) {
                                moved = true
                                isDragging = true
                            }
                            if (moved) {
                                change.consume()
                                val db = yToDb(change.position.y)
                                val nowZero = abs(db) < 0.01f
                                if (nowZero && !lastWasZero) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                lastWasZero = nowZero
                                currentOnPointChange(best, db, false)
                            }
                        }
                        isDragging = false
                        activeNode = -1
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val padX = 20.dp.toPx()
                val topPad = 24.dp.toPx()
                val botPad = 18.dp.toPx()
                val usableW = (size.width - padX * 2).coerceAtLeast(1f)
                val usableH = (size.height - topPad - botPad).coerceAtLeast(1f)
                val step = usableW / (displayed.size - 1)
                val baseY = size.height - botPad
                val zeroNorm = ((0f - EqBands.MIN_DB) / (EqBands.MAX_DB - EqBands.MIN_DB)).coerceIn(0f, 1f)
                val zeroY = topPad + (1f - zeroNorm) * usableH

                fun nodeOffset(i: Int): Offset {
                    val norm = ((displayed[i] - EqBands.MIN_DB) / (EqBands.MAX_DB - EqBands.MIN_DB)).coerceIn(0f, 1f)
                    val x = padX + step * i
                    val y = topPad + (1f - norm) * usableH
                    return Offset(x, y)
                }

                // Hairline 0 dB center reference.
                drawLine(
                    color = Color.White.copy(alpha = 0.12f),
                    start = Offset(padX, zeroY),
                    end = Offset(size.width - padX, zeroY),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f)),
                )

                // Subtle vertical frequency guide lines.
                for (i in displayed.indices) {
                    val x = padX + step * i
                    drawLine(
                        color = Color.White.copy(alpha = if (i == activeNode) 0.18f else 0.06f),
                        start = Offset(x, topPad * 0.5f),
                        end = Offset(x, baseY),
                        strokeWidth = 1.dp.toPx(),
                    )
                }

                val coords = displayed.indices.map(::nodeOffset)
                val linePath = buildMonotoneCurve(coords)
                val fillPath = Path().apply {
                    addPath(linePath)
                    lineTo(coords.last().x, baseY)
                    lineTo(coords.first().x, baseY)
                    close()
                }

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        0f to accent.copy(alpha = if (enabled) 0.42f else 0.14f),
                        0.75f to accent.copy(alpha = if (enabled) 0.12f else 0.04f),
                        1f to Color.Transparent,
                        startY = topPad,
                        endY = baseY,
                    ),
                )
                drawPath(
                    path = linePath,
                    color = accent,
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                coords.forEachIndexed { idx, pt ->
                    val active = idx == activeNode
                    val r = if (active) 8.dp.toPx() else 6.dp.toPx()
                    drawCircle(
                        color = Color(0xFF0A0A0A),
                        radius = r + 1.5.dp.toPx(),
                        center = pt,
                    )
                    drawCircle(
                        color = if (enabled) Color.White else Color(0xFFB8B8B8),
                        radius = r,
                        center = pt,
                    )
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        ) {
            EQ_CONTROL_LABELS.forEachIndexed { idx, freq ->
                Text(
                    text = freq,
                    color = if (idx == activeNode) Color.White else Color.White.copy(alpha = 0.68f),
                    fontSize = 11.5.sp,
                    fontWeight = if (idx == activeNode) FontWeight.SemiBold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(44.dp),
                )
            }
        }
    }
}

/** Fritsch-Carlson monotone cubic spline: smooth without overshooting flat bands. */
private fun buildMonotoneCurve(pts: List<Offset>): Path {
    val path = Path()
    if (pts.isEmpty()) return path
    path.moveTo(pts.first().x, pts.first().y)
    if (pts.size == 1) return path
    if (pts.size == 2) {
        path.lineTo(pts[1].x, pts[1].y)
        return path
    }
    val n = pts.size
    val dx = FloatArray(n - 1) { pts[it + 1].x - pts[it].x }
    val m = FloatArray(n - 1) { if (dx[it] != 0f) (pts[it + 1].y - pts[it].y) / dx[it] else 0f }
    val t = FloatArray(n)
    t[0] = m[0]
    t[n - 1] = m[n - 2]
    for (i in 1 until n - 1) {
        t[i] = if (m[i - 1] * m[i] <= 0f) 0f else (m[i - 1] + m[i]) * 0.5f
    }
    for (i in 0 until n - 1) {
        if (m[i] == 0f) {
            t[i] = 0f
            t[i + 1] = 0f
        } else {
            val a = t[i] / m[i]
            val b = t[i + 1] / m[i]
            val s = a * a + b * b
            if (s > 9f) {
                val scale = 3f / kotlin.math.sqrt(s)
                t[i] = scale * a * m[i]
                t[i + 1] = scale * b * m[i]
            }
        }
    }
    for (i in 0 until n - 1) {
        val h = dx[i]
        val c1 = Offset(pts[i].x + h / 3f, pts[i].y + t[i] * h / 3f)
        val c2 = Offset(pts[i + 1].x - h / 3f, pts[i + 1].y - t[i + 1] * h / 3f)
        path.cubicTo(c1.x, c1.y, c2.x, c2.y, pts[i + 1].x, pts[i + 1].y)
    }
    return path
}

/** A row of choices as the crossfade's, scrolling sideways when they do not fit. */
@Composable
private fun <T> Chips(items: List<T>, selected: (T) -> Boolean, label: @Composable (T) -> String, enabled: Boolean = true, onPick: (T) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        for (item in items) {
            val on = selected(item)
            val fg = com.music.spotui.ui.components.animatedTint(
                if (on) Color.Black else if (enabled) AppText else AppMuted,
                label = "eqChipFg",
            )
            val bg = com.music.spotui.ui.components.animatedTint(
                if (on && enabled) AppAccent else if (on) AppMuted else tone(0xFF2A2A2A),
                label = "eqChipBg",
            )
            Text(
                label(item),
                color = fg,
                fontSize = 14.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(bg)
                    .clickable(enabled = enabled) { onPick(item) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

/** One band (or the preamp): its name, a slider in 0.5 dB steps and its gain. */
@Composable
private fun DbSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Text(label, color = if (enabled) AppText else AppMuted, fontSize = 13.sp, modifier = Modifier.width(64.dp))
        Slider(
            value = value,
            onValueChange = { onChange((it * 2).let(Math::round) / 2f) },
            onValueChangeFinished = onDone,
            valueRange = range,
            enabled = enabled,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = AppAccent, activeTrackColor = AppAccent, inactiveTrackColor = tone(0xFF3A3A3A)),
        )
        Text(stringResource(R.string.equalizer_db, dbText(value)), color = AppMuted, fontSize = 12.sp, modifier = Modifier.width(64.dp).padding(start = 8.dp))
    }
}

/** "+3", "0", "-1.5": a gain as both looks show it. */
internal fun dbText(db: Float): String {
    val v = Math.round(db * 2) / 2f
    val s = if (v == Math.floor(v.toDouble()).toFloat()) v.toInt().toString() else String.format(java.util.Locale.getDefault(), "%.1f", v)
    return if (v > 0) "+$s" else s
}

/** The spatial width in steps of 5 %. */
internal fun widthStep(width: Float): Float = Math.round(width * 20) / 20f

/** "160 %", "160%": the spatial width as a percentage, in the phone's language. */
internal fun widthText(width: Float): String =
    java.text.NumberFormat.getPercentInstance(java.util.Locale.getDefault()).format(widthStep(width).toDouble())

/** "1×", "1,25×" in the phone's language. */
internal fun speedText(speed: Float): String = com.music.spotui.ui.components.speedLabel(speed.toDouble()) + "×"

/** "31 Hz", "1 kHz", "16 kHz". */
@Composable
internal fun eqBandLabel(band: Int): String {
    val hz = EqBands.FREQUENCIES[band]
    return if (hz >= 1000f) stringResource(R.string.equalizer_khz, com.music.spotui.ui.components.speedLabel(hz / 1000.0))
    else stringResource(R.string.equalizer_hz, hz.toInt().toString())
}

internal fun eqPresetLabel(p: EqPreset): Int = when (p) {
    EqPreset.FLAT -> R.string.eq_preset_flat
    EqPreset.BASS_BOOST -> R.string.eq_preset_bass_boost
    EqPreset.BASS_CUT -> R.string.eq_preset_bass_cut
    EqPreset.TREBLE_BOOST -> R.string.eq_preset_treble_boost
    EqPreset.TREBLE_CUT -> R.string.eq_preset_treble_cut
    EqPreset.VOCAL -> R.string.eq_preset_vocal
    EqPreset.ROCK -> R.string.eq_preset_rock
    EqPreset.POP -> R.string.eq_preset_pop
    EqPreset.JAZZ -> R.string.eq_preset_jazz
    EqPreset.CLASSICAL -> R.string.eq_preset_classical
    EqPreset.ELECTRONIC -> R.string.eq_preset_electronic
    EqPreset.HIP_HOP -> R.string.eq_preset_hip_hop
    EqPreset.ACOUSTIC -> R.string.eq_preset_acoustic
    EqPreset.SPOKEN_WORD -> R.string.eq_preset_spoken_word
    EqPreset.CUSTOM -> R.string.eq_preset_custom
}
