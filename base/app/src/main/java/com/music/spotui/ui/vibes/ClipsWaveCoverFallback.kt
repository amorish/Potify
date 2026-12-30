package com.music.spotui.ui.vibes

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.myspoti.engine.R
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.integration.compose.placeholder
import com.music.spotui.di.Palette
import com.music.spotui.ui.look.rememberReduceMotion
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * Clips fallback & loading view tinted dynamically from the song cover:
 * - Shows a crisp centered square cover immediately.
 * - After a short grace window (skipped entirely when Canvas/Video loads fast), smoothly fades in
 *   sharp-cornered concentric contour wires that flow continuously outward with zero loop seam,
 *   fading gently down to fully transparent toward the screen edges.
 * - Animation phase is read strictly inside `Canvas` draw scope so there is zero per-frame recomposition.
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun ClipsWaveCoverFallback(
    coverUri: String,
    trackId: String,
    playing: Boolean,
    showWaves: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val reduceMotion = rememberReduceMotion()
    var rawTint by remember(coverUri) {
        mutableStateOf(Palette.cachedSecond(coverUri) ?: Color(0xFF4F7C8C))
    }
    LaunchedEffect(coverUri) {
        if (coverUri.isNotBlank()) {
            Palette.secondColor(context, coverUri)?.let { rawTint = it }
        }
    }
    val tint by animateColorAsState(
        targetValue = rawTint,
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "clipsWaveTint",
    )
    val bgCenter = remember(tint) { lerp(Color(0xFF060809), tint, 0.28f) }
    val bgEdge = remember(tint) { lerp(Color(0xFF040506), tint, 0.08f) }
    val wireCore = remember(tint) { lerp(tint, Color.White, 0.45f) }
    val borderColor = remember(tint) { lerp(tint, Color.White, 0.34f).copy(alpha = 0.72f) }

    val waveVisibility by animateFloatAsState(
        targetValue = if (showWaves) 1f else 0f,
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "clipsWaveVisibility",
    )

    // Seamless infinite phase read strictly inside Canvas draw lambda (zero recomposition per frame).
    val phaseState = remember(trackId) { mutableFloatStateOf(0f) }
    LaunchedEffect(trackId, playing, reduceMotion, showWaves) {
        if (reduceMotion || !showWaves) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { nowNs ->
                if (lastNs != 0L && playing) {
                    val dtSec = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    // 0.16 cycles/sec => each ring glides smoothly outward without hurry.
                    phaseState.floatValue = (phaseState.floatValue + dtSec * 0.16f) % 1f
                }
                lastNs = nowNs
            }
        }
    }

    val wirePath = remember { Path() }
    val coverShape = RoundedCornerShape(0.dp)

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(colors = listOf(bgCenter, bgEdge)),
            ),
    ) {
        val coverSideDp = minOf(maxWidth * 0.62f, 256.dp)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = waveVisibility },
        ) {
            if (waveVisibility <= 0.005f) return@Canvas
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            val cx = w / 2f
            val cy = h / 2f
            val coverSide = coverSideDp.toPx()
            val startHalf = coverSide * 0.50f
            val maxHalf = hypot(cx, cy) * 1.05f
            val span = (maxHalf - startHalf).coerceAtLeast(1f)
            val phase = phaseState.floatValue

            // Subtle ambient cover glow behind the square cover.
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(wireCore.copy(alpha = 0.24f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = coverSide * 0.92f,
                ),
                radius = coverSide * 0.92f,
                center = Offset(cx, cy),
            )

            val ringCount = 18
            val edgeSegments = 22
            val piF = PI.toFloat()

            for (i in 0 until ringCount) {
                // Every single ring attribute depends STRICTLY on `p` (never on raw `phase`),
                // so when phase wraps 1.0 -> 0.0 ring i lands pixel-for-pixel on ring i+1 (100% seamless!).
                val p = ((i + phase) / ringCount).coerceIn(0f, 1f)
                val eased = p.pow(1.16f)
                val half = startHalf + span * eased

                // Smooth fade-in right behind cover border, fading all the way to transparent outward.
                val fadeIn = (p / 0.10f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
                val fadeOut = (1f - p).pow(1.75f)
                val alpha = (fadeIn * fadeOut * 0.72f).coerceIn(0f, 0.72f)
                if (alpha <= 0.008f) continue

                // Gentle wave along each straight edge, pinned to 0 at all 4 corners -> razor-sharp 90° corners!
                val waveAmp = half * (0.012f + 0.055f * p)
                val waveShift = p * 9.0f

                wirePath.reset()
                // Top edge: left -> right (outward normal = -y)
                for (s in 0..edgeSegments) {
                    val t = s.toFloat() / edgeSegments
                    val env = sin(t * piF)
                    val disp = env * (sin(t * 2f * piF - waveShift) * waveAmp * 0.7f + sin(waveShift * 0.8f) * waveAmp * 0.3f)
                    val px = cx - half + (2f * half * t)
                    val py = cy - half - disp
                    if (s == 0) wirePath.moveTo(px, py) else wirePath.lineTo(px, py)
                }
                // Right edge: top -> bottom (outward normal = +x)
                for (s in 1..edgeSegments) {
                    val t = s.toFloat() / edgeSegments
                    val env = sin(t * piF)
                    val disp = env * (sin(t * 2f * piF - waveShift) * waveAmp * 0.7f + sin(waveShift * 0.8f) * waveAmp * 0.3f)
                    val px = cx + half + disp
                    val py = cy - half + (2f * half * t)
                    wirePath.lineTo(px, py)
                }
                // Bottom edge: right -> left (outward normal = +y)
                for (s in 1..edgeSegments) {
                    val t = s.toFloat() / edgeSegments
                    val env = sin(t * piF)
                    val disp = env * (sin(t * 2f * piF - waveShift) * waveAmp * 0.7f + sin(waveShift * 0.8f) * waveAmp * 0.3f)
                    val px = cx + half - (2f * half * t)
                    val py = cy + half + disp
                    wirePath.lineTo(px, py)
                }
                // Left edge: bottom -> top (outward normal = -x)
                for (s in 1 until edgeSegments) {
                    val t = s.toFloat() / edgeSegments
                    val env = sin(t * piF)
                    val disp = env * (sin(t * 2f * piF - waveShift) * waveAmp * 0.7f + sin(waveShift * 0.8f) * waveAmp * 0.3f)
                    val px = cx - half - disp
                    val py = cy + half - (2f * half * t)
                    wirePath.lineTo(px, py)
                }
                wirePath.close()

                val strokeColor = lerp(tint, wireCore, (1f - p) * 0.68f).copy(alpha = alpha)
                val strokeWidth = (1.5f - 0.7f * p).dp.toPx()
                drawPath(
                    path = wirePath,
                    color = strokeColor,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Square, join = StrokeJoin.Miter),
                )
            }
        }

        // Sharp-cornered centered cover framed cleanly to match the outward contour wires.
        Box(
            modifier = Modifier
                .size(coverSideDp)
                .shadow(20.dp, coverShape, ambientColor = tint.copy(alpha = 0.50f), spotColor = tint.copy(alpha = 0.50f))
                .clip(coverShape)
                .border(1.5.dp, borderColor, coverShape)
                .background(Color(0xFF0A0D0F)),
        ) {
            GlideImage(
                model = coverUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                failure = placeholder(R.drawable.placeholder),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
