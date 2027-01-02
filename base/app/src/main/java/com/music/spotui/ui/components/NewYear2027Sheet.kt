/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.ui.components

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Build
import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.myspoti.engine.R
import com.music.spotui.ui.look.rememberReduceMotion
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppSans
import com.music.spotui.ui.theme.AppText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.NumberFormat
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Stores once-per-install visibility and cached GitHub milestones for the New Year 2027 overlay. */
object NewYear2027Pref {
    private const val PREFS = "myspoti_prefs"
    private const val KEY_SEEN = "seen_new_year_2027"
    private const val KEY_STARS = "ny2027_stars"
    private const val KEY_DOWNLOADS = "ny2027_downloads"

    // Verified live baselines from amorish/Potify when offline on first launch.
    const val DEFAULT_STARS = 122
    const val DEFAULT_DOWNLOADS = 6110

    fun shouldShow(context: Context): Boolean =
        !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SEEN, false)

    fun markSeen(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_SEEN, true).apply()
    }

    fun cachedStats(context: Context): Pair<Int, Int> {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stars = p.getInt(KEY_STARS, DEFAULT_STARS).coerceAtLeast(DEFAULT_STARS)
        val downloads = p.getInt(KEY_DOWNLOADS, DEFAULT_DOWNLOADS).coerceAtLeast(DEFAULT_DOWNLOADS)
        return stars to downloads
    }

    fun saveStats(context: Context, stars: Int, downloads: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_STARS, stars)
            .putInt(KEY_DOWNLOADS, downloads)
            .apply()
    }
}

private suspend fun fetchPotifyStats(): Pair<Int?, Int?> = withContext(Dispatchers.IO) {
    fun get(url: String): String? = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 4_000
            readTimeout = 4_000
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else null
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    val stars = get("https://api.github.com/repos/amorish/Potify")?.let { raw ->
        runCatching { JSONObject(raw).optInt("stargazers_count", -1).takeIf { it > 0 } }.getOrNull()
    }
    val downloads = get("https://raw.githubusercontent.com/amorish/Potify/badges/downloads.json")?.let { raw ->
        runCatching {
            JSONObject(raw).optString("message").replace(",", "").trim().toIntOrNull()?.takeIf { it > 0 }
        }.getOrNull()
    }
    stars to downloads
}

private val SheetSurface = Color(0xFF141414)
private val SkyTop = Color(0xFF0A1410)
private val SkyHorizon = Color(0xFF0F2018)
private val LedgerFill = Color(0xFF1B1B1B)
private val LedgerFooter = Color(0xFF171717)
private val Hairline = Color.White.copy(alpha = 0.08f)
private val SubtitleColor = Color(0xFFB3B3B3)
private val GoldSpark = Color(0xFFF3CF82)
private val IceSpark = Color(0xFFD8F6E6)

private class Rocket(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val targetY: Float,
    val color: Color,
)

private class Spark(
    val originX: Float,
    val originY: Float,
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
    val maxLife: Float,
    val color: Color,
    val radius: Float,
    val phase: Float,
    val inner: Boolean,
)

private class Bokeh(
    val x: Float,
    val y: Float,
    val radius: Float,
    val alpha: Float,
    val phase: Float,
)

/**
 * Lightweight, allocation-minimal fireworks engine sized strictly to its sky stage.
 * Renders rising trails, layered peony bursts with gravity droop, and calm ambient embers.
 */
internal class FireworkSim(private val accent: Color, seed: Long = System.nanoTime()) {
    private val rng = Random(seed)
    private val rockets = ArrayList<Rocket>(4)
    private val sparks = ArrayList<Spark>(220)
    private var nextLaunchIn = 0.12f
    private val bokeh = List(16) {
        Bokeh(
            x = rng.nextFloat() * 0.92f + 0.04f,
            y = rng.nextFloat() * 0.72f + 0.06f,
            radius = rng.nextFloat() * 1.6f + 0.9f,
            alpha = rng.nextFloat() * 0.22f + 0.08f,
            phase = rng.nextFloat() * 6.28f,
        )
    }
    private val palette = listOf(
        accent,
        GoldSpark,
        IceSpark,
        Color.White,
    )

    fun seedShow(steps: Int = 0) {
        // Start with two blooms already unfolding + one rising trail so frame 0 feels alive.
        explodeAt(x = 0.34f, y = 0.44f, color = accent, radiusScale = 1.15f)
        explodeAt(x = 0.70f, y = 0.52f, color = GoldSpark, radiusScale = 0.95f)
        launchAt(x = 0.52f, targetY = 0.34f, color = IceSpark)
        nextLaunchIn = 0.42f
        if (steps > 0) {
            repeat(steps) { step(1f / 60f) }
        }
    }

    private fun explodeAt(x: Float, y: Float, color: Color, radiusScale: Float = 1f) {
        val dummy = Rocket(x = x, y = y, vx = 0f, vy = 0f, targetY = y, color = color)
        explode(dummy, radiusScale = radiusScale)
    }

    private fun launchAt(x: Float, targetY: Float, color: Color) {
        val speed = rng.nextFloat() * 0.16f + 0.68f
        rockets += Rocket(
            x = x,
            y = 1.02f,
            vx = (rng.nextFloat() - 0.5f) * 0.06f,
            vy = -speed,
            targetY = targetY,
            color = color,
        )
    }

    private fun explode(r: Rocket, radiusScale: Float = 1f) {
        val outerCount = rng.nextInt(30, 38)
        val innerCount = 14
        val baseAngle = rng.nextFloat() * (Math.PI.toFloat() * 2f)
        for (i in 0 until outerCount) {
            val angle = baseAngle + (i.toFloat() / outerCount) * (Math.PI.toFloat() * 2f) + (rng.nextFloat() - 0.5f) * 0.10f
            val speed = (rng.nextFloat() * 0.12f + 0.28f) * radiusScale
            val life = rng.nextFloat() * 0.55f + 1.15f
            val c = when {
                i % 6 == 0 -> Color.White
                i % 4 == 0 -> lerp(r.color, GoldSpark, 0.35f)
                else -> r.color
            }
            sparks += Spark(
                originX = r.x,
                originY = r.y,
                x = r.x,
                y = r.y,
                vx = cos(angle) * speed,
                vy = sin(angle) * speed,
                life = life,
                maxLife = life,
                color = c,
                radius = rng.nextFloat() * 1.4f + 2.0f,
                phase = rng.nextFloat() * 6.28f,
                inner = false,
            )
        }
        val innerColor = lerp(r.color, Color.White, 0.60f)
        for (i in 0 until innerCount) {
            val angle = baseAngle + 0.22f + (i.toFloat() / innerCount) * (Math.PI.toFloat() * 2f)
            val speed = (rng.nextFloat() * 0.07f + 0.12f) * radiusScale
            val life = rng.nextFloat() * 0.40f + 0.85f
            sparks += Spark(
                originX = r.x,
                originY = r.y,
                x = r.x,
                y = r.y,
                vx = cos(angle) * speed,
                vy = sin(angle) * speed,
                life = life,
                maxLife = life,
                color = innerColor,
                radius = 1.7f,
                phase = rng.nextFloat() * 6.28f,
                inner = true,
            )
        }
    }

    fun step(dtSec: Float) {
        val dt = dtSec.coerceIn(0.001f, 0.045f)
        nextLaunchIn -= dt
        if (nextLaunchIn <= 0f && rockets.size < 2) {
            launchAt(
                x = rng.nextFloat() * 0.68f + 0.16f,
                targetY = rng.nextFloat() * 0.32f + 0.20f,
                color = palette[rng.nextInt(palette.size)],
            )
            nextLaunchIn = rng.nextFloat() * 0.55f + 0.62f
        }
        val rIt = rockets.iterator()
        while (rIt.hasNext()) {
            val r = rIt.next()
            r.x += r.vx * dt
            r.y += r.vy * dt
            r.vy *= (1f - 0.55f * dt)
            if (r.y <= r.targetY || r.vy > -0.14f) {
                explode(r)
                rIt.remove()
            }
        }
        val sIt = sparks.iterator()
        while (sIt.hasNext()) {
            val s = sIt.next()
            s.x += s.vx * dt
            s.y += s.vy * dt
            s.vx *= (1f - 1.85f * dt)
            s.vy = s.vy * (1f - 1.55f * dt) + 0.20f * dt
            s.life -= dt
            if (s.life <= 0f) sIt.remove()
        }
    }

    fun draw(scope: DrawScope, timeSec: Float) {
        val w = scope.size.width
        val h = scope.size.height
        // Distant calm stars twinkling across the sky.
        for (b in bokeh) {
            val tw = 0.55f + 0.45f * sin(timeSec * 1.9f + b.phase)
            scope.drawCircle(
                color = IceSpark.copy(alpha = b.alpha * tw),
                radius = b.radius * scope.density * 0.55f,
                center = Offset(b.x * w, b.y * h),
            )
        }
        // Store normalized center + physical-pixel-like offsets using `min(w, h)` so every burst stays circular on any aspect ratio.
        val unit = kotlin.math.min(w, h)
        // Rising rocket streaks.
        for (r in rockets) {
            val head = Offset(r.x * w, r.y * h)
            val tail = Offset(head.x - r.vx * 0.08f * unit, head.y - r.vy * 0.08f * unit)
            scope.drawLine(
                color = r.color.copy(alpha = 0.6f),
                start = tail,
                end = head,
                strokeWidth = 2.0f * scope.density * 0.55f,
                cap = StrokeCap.Round,
            )
            scope.drawCircle(
                color = Color.White.copy(alpha = 0.9f),
                radius = 2.0f * scope.density * 0.55f,
                center = head,
            )
        }
        // Layered bursts with soft halos + tapered luminous tails (perfect circles regardless of width/height).
        for (s in sparks) {
            val t = (s.life / s.maxLife).coerceIn(0f, 1f)
            val twinkle = 0.80f + 0.20f * sin(timeSec * 14f + s.phase)
            val alpha = (t * t * (if (s.inner) 0.92f else 0.86f) * twinkle).coerceIn(0f, 0.95f)
            val age = s.maxLife - s.life
            val drag = 1f - (age / s.maxLife) * 0.35f
            val ox = (s.x - s.originX) * w
            val oy = (s.y - s.originY) * h
            // Undo non-uniform [0..1] stretching so radius & tails are isotropic in dp/px.
            val cx = s.originX * w + (ox / w) * unit * 1.45f
            val cy = s.originY * h + (oy / h) * unit * 1.45f
            val cur = Offset(cx, cy)
            val tailScale = (if (s.inner) 0.095f else 0.145f) * drag * 1.45f
            val prev = Offset(cx - s.vx * tailScale * unit, cy - s.vy * tailScale * unit)
            val px = s.radius * scope.density * 0.50f
            // Soft outer glow halo.
            scope.drawCircle(
                color = s.color.copy(alpha = alpha * 0.22f),
                radius = px * 2.7f,
                center = cur,
            )
            scope.drawLine(
                color = s.color.copy(alpha = alpha * 0.68f),
                start = prev,
                end = cur,
                strokeWidth = px * 0.82f,
                cap = StrokeCap.Round,
            )
            scope.drawCircle(
                color = s.color.copy(alpha = alpha),
                radius = px * (0.45f + 0.50f * t),
                center = cur,
            )
        }
    }
}

@Composable
private fun rememberFireworkTick(sim: FireworkSim, reduceMotion: Boolean): Long {
    var frameTick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(sim, reduceMotion) {
        if (reduceMotion) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { ns ->
                if (lastNs != 0L) {
                    sim.step((ns - lastNs) / 1_000_000_000f)
                }
                lastNs = ns
                frameTick = ns
            }
        }
    }
    return frameTick
}

@Composable
private fun rememberStats(context: Context): Pair<Int, Int> {
    val initial = remember { NewYear2027Pref.cachedStats(context) }
    var stars by remember { mutableIntStateOf(initial.first) }
    var downloads by remember { mutableIntStateOf(initial.second) }
    LaunchedEffect(Unit) {
        val (liveStars, liveDownloads) = fetchPotifyStats()
        val nextStars = liveStars?.takeIf { it > stars } ?: stars
        val nextDownloads = liveDownloads?.takeIf { it > downloads } ?: downloads
        if (nextStars != stars || nextDownloads != downloads) {
            stars = nextStars
            downloads = nextDownloads
            NewYear2027Pref.saveStats(context, nextStars, nextDownloads)
        }
    }
    return stars to downloads
}

/** Shows the once-per-install redesigned New Year 2027 editorial sheet on phones/tablets with smooth slide-down dismiss. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewYear2027Host() {
    val context = LocalContext.current
    var visible by remember { mutableStateOf(NewYear2027Pref.shouldShow(context)) }
    if (!visible) return
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val smoothDismiss: () -> Unit = {
        if (!closing) {
            closing = true
            NewYear2027Pref.markSeen(context)
            scope.launch {
                try {
                    runCatching { sheetState.hide() }
                } finally {
                    visible = false
                }
            }
        }
    }
    val accent = AppAccent
    val reduceMotion = rememberReduceMotion()
    val (stars, downloads) = rememberStats(context)
    val sim = remember(accent) { FireworkSim(accent).apply { seedShow(steps = 18) } }
    val frameTick = rememberFireworkTick(sim, reduceMotion)

    ModalBottomSheet(
        onDismissRequest = {
            if (!closing) {
                NewYear2027Pref.markSeen(context)
                visible = false
            }
        },
        sheetState = sheetState,
        containerColor = SheetSurface,
        scrimColor = Color.Black.copy(alpha = 0.68f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = null,
    ) {
        NewYear2027SheetContent(
            stars = stars,
            downloads = downloads,
            accent = accent,
            reduceMotion = reduceMotion,
            sim = sim,
            timeSec = frameTick / 1_000_000_000f,
            animateNumbers = true,
            onDismiss = smoothDismiss,
        )
    }
}

/** Shows the once-per-install widescreen New Year 2027 celebration dialog on Android TV with smooth enter/exit fade & scale. */
@Composable
fun NewYear2027TvHost() {
    val context = LocalContext.current
    var visible by remember { mutableStateOf(NewYear2027Pref.shouldShow(context)) }
    if (!visible) return
    val scope = rememberCoroutineScope()
    var shown by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val reduceMotion = rememberReduceMotion()
    LaunchedEffect(Unit) { shown = true }
    val ease = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
    val alpha by animateFloatAsState(
        targetValue = if (shown && !closing) 1f else 0f,
        animationSpec = tween(if (reduceMotion) 0 else if (closing) 240 else 280, easing = ease),
        label = "tvNyAlpha",
    )
    val scale by animateFloatAsState(
        targetValue = if (shown && !closing) 1f else if (closing) 0.94f else 0.96f,
        animationSpec = tween(if (reduceMotion) 0 else if (closing) 240 else 280, easing = ease),
        label = "tvNyScale",
    )
    val smoothDismiss: () -> Unit = {
        if (!closing) {
            closing = true
            NewYear2027Pref.markSeen(context)
            scope.launch {
                if (!reduceMotion) delay(250)
                visible = false
            }
        }
    }
    val accent = AppAccent
    val (stars, downloads) = rememberStats(context)
    val sim = remember(accent) { FireworkSim(accent).apply { seedShow(steps = 18) } }
    val frameTick = rememberFireworkTick(sim, reduceMotion)
    val ctaFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { delay(120); ctaFocus.requestFocus() } }

    Dialog(
        onDismissRequest = smoothDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BackHandler(onBack = smoothDismiss)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.72f * alpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = smoothDismiss,
                )
                .padding(horizontal = 48.dp, vertical = 36.dp),
        ) {
            NewYear2027TvContent(
                stars = stars,
                downloads = downloads,
                accent = accent,
                reduceMotion = reduceMotion,
                sim = sim,
                timeSec = frameTick / 1_000_000_000f,
                animateNumbers = true,
                ctaFocus = ctaFocus,
                onDismiss = smoothDismiss,
                modifier = Modifier
                    .graphicsLayer {
                        this.alpha = alpha
                        scaleX = scale
                        scaleY = scale
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            )
        }
    }
}

/** Editorial Potify mobile sheet layout: dedicated top fireworks stage + left-aligned typography + unified ledger. */
@Composable
internal fun NewYear2027SheetContent(
    stars: Int,
    downloads: Int,
    accent: Color,
    reduceMotion: Boolean,
    sim: FireworkSim,
    timeSec: Float,
    animateNumbers: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(SheetSurface)
            .navigationBarsPadding(),
    ) {
        // Clean top header bar above artwork so masthead, year chip, and close button are always razor-sharp.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SheetSurface)
                .padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f)),
            )
            Spacer(Modifier.height(14.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.ic_potify_mark),
                        contentDescription = "Potify",
                        tint = accent,
                        modifier = Modifier.size(width = 22.dp, height = 14.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "POTIFY",
                        style = TextStyle(
                            fontFamily = AppSans,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.8.sp,
                            color = Color.White.copy(alpha = 0.90f),
                        ),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "2026 → 2027",
                            style = TextStyle(
                                fontFamily = AppSans,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.4.sp,
                                fontFeatureSettings = "tnum",
                                color = IceSpark,
                            ),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable(onClick = onDismiss),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = Color.White.copy(alpha = 0.80f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        // Full uncropped animated GIF stage with soft multi-stop fade on all sides (zero scale/position warping).
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(228.dp)
                .background(SheetSurface),
        ) {
            NewYear2027GifArtwork(
                reduceMotion = reduceMotion,
                horizontalFade = 0.22f,
                verticalFade = 0.18f,
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(837f / 833f),
            )
            if (!reduceMotion) {
                Canvas(Modifier.fillMaxSize()) {
                    sim.draw(this, timeSec)
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        // Left-aligned editorial content strictly on an 8/16/24.dp vertical rhythm.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            Text(
                text = "Happy New Year.",
                style = TextStyle(
                    fontFamily = AppSans,
                    fontSize = 30.sp,
                    lineHeight = 35.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.9).sp,
                    color = AppText,
                ),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Thank you for spending your year with Potify. Here's where the community stands going into 2027.",
                style = TextStyle(
                    fontFamily = AppSans,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Normal,
                    color = SubtitleColor,
                ),
            )
            Spacer(Modifier.height(20.dp))

            NewYear2027Ledger(
                stars = stars,
                downloads = downloads,
                accent = accent,
                animateNumbers = animateNumbers,
                compact = false,
            )

            Spacer(Modifier.height(20.dp))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(CircleShape)
                    .background(accent)
                    .clickable(onClick = onDismiss),
            ) {
                Text(
                    text = "Into 2027",
                    style = TextStyle(
                        fontFamily = AppSans,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.1.sp,
                        color = Color.Black,
                    ),
                )
            }
        }
    }
}

/** Widescreen 10-foot landscape New Year 2027 card designed specifically for Android TV. */
@Composable
internal fun NewYear2027TvContent(
    stars: Int,
    downloads: Int,
    accent: Color,
    reduceMotion: Boolean,
    sim: FireworkSim,
    timeSec: Float,
    animateNumbers: Boolean,
    ctaFocus: FocusRequester,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    var ctaFocused by remember { mutableStateOf(false) }
    val ctaScale by animateFloatAsState(
        targetValue = if (ctaFocused) 1.035f else 1f,
        animationSpec = tween(140, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
        label = "tvNyCtaScale",
    )

    Row(
        modifier = modifier
            .widthIn(max = 760.dp)
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(shape)
            .background(SheetSurface)
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape),
    ) {
        // Left showcase panel: unobstructed animated GIF softly feathered on all sides (zero scale/position warping).
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(0.46f)
                .fillMaxHeight()
                .background(SheetSurface)
                .padding(start = 12.dp),
        ) {
            NewYear2027GifArtwork(
                reduceMotion = reduceMotion,
                horizontalFade = 0.18f,
                verticalFade = 0.16f,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(837f / 833f),
            )
            if (!reduceMotion) {
                Canvas(Modifier.fillMaxSize()) {
                    sim.draw(this, timeSec)
                }
            }
            // Right-edge fade melts the showcase seamlessly into the right editorial panel.
            Box(
                Modifier
                    .fillMaxHeight()
                    .width(54.dp)
                    .align(Alignment.CenterEnd)
                    .background(
                        Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.55f to SheetSurface.copy(alpha = 0.55f),
                                1.0f to SheetSurface,
                            ),
                        ),
                    ),
            )
        }

        // Right editorial panel built for 10-foot viewing and crisp D-pad interaction.
        Column(
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .weight(0.54f)
                .fillMaxHeight()
                .padding(horizontal = 32.dp, vertical = 30.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_potify_mark),
                    contentDescription = "Potify",
                    tint = accent,
                    modifier = Modifier.size(width = 22.dp, height = 14.dp),
                )
                Text(
                    text = "POTIFY  ·  2026 → 2027",
                    style = TextStyle(
                        fontFamily = AppSans,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp,
                        fontFeatureSettings = "tnum",
                        color = accent,
                    ),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Happy New Year.",
                style = TextStyle(
                    fontFamily = AppSans,
                    fontSize = 30.sp,
                    lineHeight = 35.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.8).sp,
                    color = AppText,
                ),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Thank you for bringing Potify to your living room. Here's where the community stands going into 2027.",
                style = TextStyle(
                    fontFamily = AppSans,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = SubtitleColor,
                ),
            )
            Spacer(Modifier.height(22.dp))

            NewYear2027Ledger(
                stars = stars,
                downloads = downloads,
                accent = accent,
                animateNumbers = animateNumbers,
                compact = true,
            )

            Spacer(Modifier.height(24.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .graphicsLayer { scaleX = ctaScale; scaleY = ctaScale }
                        .height(44.dp)
                        .clip(CircleShape)
                        .background(if (ctaFocused) Color.White else accent)
                        .then(if (ctaFocused) Modifier.border(2.dp, accent, CircleShape) else Modifier)
                        .focusRequester(ctaFocus)
                        .onFocusChanged { ctaFocused = it.isFocused }
                        .focusable()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss,
                        )
                        .padding(horizontal = 28.dp),
                ) {
                    Text(
                        text = "Into 2027",
                        style = TextStyle(
                            fontFamily = AppSans,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.Black,
                        ),
                    )
                }
                Text(
                    text = "Press Back to dismiss",
                    style = TextStyle(
                        fontFamily = AppSans,
                        fontSize = 12.sp,
                        color = AppMuted,
                    ),
                )
            }
        }
    }
}

/** Unified two-column matte ledger with integrated Phone / TV / Watch strip (replaces twin icon cards). */
@Composable
private fun NewYear2027Ledger(
    stars: Int,
    downloads: Int,
    accent: Color,
    animateNumbers: Boolean,
    compact: Boolean,
) {
    val formatter = remember { NumberFormat.getIntegerInstance() }
    var started by remember { mutableStateOf(!animateNumbers) }
    LaunchedEffect(animateNumbers) {
        if (animateNumbers) started = true
    }
    val shownStars by animateIntAsState(
        targetValue = if (started) stars else (stars * 0.65f).toInt(),
        animationSpec = tween(720, easing = FastOutSlowInEasing),
        label = "nyStarsCount",
    )
    val shownDownloads by animateIntAsState(
        targetValue = if (started) downloads else (downloads * 0.65f).toInt(),
        animationSpec = tween(840, easing = FastOutSlowInEasing),
        label = "nyDownloadsCount",
    )
    val shape = RoundedCornerShape(14.dp)
    val cellPadV = if (compact) 14.dp else 16.dp
    val cellPadH = if (compact) 16.dp else 18.dp
    val numSize = if (compact) 24.sp else 27.sp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LedgerFill)
            .border(1.dp, Hairline, shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            LedgerMetric(
                icon = Icons.Rounded.StarOutline,
                microLabel = "STARS",
                value = "${formatter.format(shownStars)}+",
                subLabel = "GitHub repository",
                accent = accent,
                numSize = numSize,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = cellPadH, vertical = cellPadV),
            )
            Box(
                Modifier
                    .fillMaxHeight()
                    .width(1.dp)
                    .background(Hairline),
            )
            LedgerMetric(
                icon = Icons.Rounded.ArrowDownward,
                microLabel = "DOWNLOADS",
                value = "${formatter.format(shownDownloads)}+",
                subLabel = "Across all releases",
                accent = accent,
                numSize = numSize,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = cellPadH, vertical = cellPadV),
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Hairline),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .background(LedgerFooter)
                .padding(horizontal = cellPadH, vertical = 10.dp),
        ) {
            PlatformTag(Icons.Rounded.Smartphone, "Phone")
            PlatformTag(Icons.Rounded.Tv, "Android TV")
            PlatformTag(Icons.Rounded.Watch, "Wear OS")
        }
    }
}

@Composable
private fun LedgerMetric(
    icon: ImageVector,
    microLabel: String,
    value: String,
    subLabel: String,
    accent: Color,
    numSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = microLabel,
                tint = accent,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = microLabel,
                style = TextStyle(
                    fontFamily = AppSans,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    color = AppMuted,
                ),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = value,
            style = TextStyle(
                fontFamily = AppSans,
                fontSize = numSize,
                lineHeight = numSize * 1.1f,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.6).sp,
                fontFeatureSettings = "tnum",
                color = AppText,
            ),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = subLabel,
            style = TextStyle(
                fontFamily = AppSans,
                fontSize = 11.5.sp,
                color = AppMuted.copy(alpha = 0.85f),
            ),
        )
    }
}

@Composable
private fun PlatformTag(icon: ImageVector, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.62f),
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = TextStyle(
                fontFamily = AppSans,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.72f),
            ),
        )
    }
}

/**
 * Plays the real New Year ASCII GIF (`R.raw.ny2027_potify_art`) at a fixed position and size via
 * Android's native [ImageDecoder] + [AnimatedImageDrawable], with gradient edge fades melting all
 * four sides into [SheetSurface]. Falls back to the static frame when reduced motion is enabled,
 * inside layout previews / Robolectric, or if decoding ever fails.
 */
@Composable
private fun NewYear2027GifArtwork(
    reduceMotion: Boolean,
    horizontalFade: Float,
    verticalFade: Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isPreviewOrRobo = LocalInspectionMode.current ||
        Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
    val animatedDrawable = remember(context, reduceMotion, isPreviewOrRobo) {
        if (reduceMotion || isPreviewOrRobo) return@remember null
        runCatching {
            val source = ImageDecoder.createSource(context.resources, R.raw.ny2027_potify_art)
            ImageDecoder.decodeDrawable(source) as? AnimatedImageDrawable
        }.getOrNull()
    }
    androidx.compose.runtime.DisposableEffect(animatedDrawable) {
        animatedDrawable?.apply {
            repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
            start()
        }
        onDispose { animatedDrawable?.stop() }
    }
    Box(modifier = modifier) {
        if (animatedDrawable != null) {
            AndroidView(
                factory = { ctx ->
                    ImageView(ctx).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        contentDescription = "Potify 2027"
                        setImageDrawable(animatedDrawable)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Image(
                painter = painterResource(R.drawable.ny2027_potify_art),
                contentDescription = "Potify 2027",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Soft edge fades over the artwork so both sides and top/bottom dissolve into SheetSurface.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to SheetSurface,
                            horizontalFade to Color.Transparent,
                            1f - horizontalFade to Color.Transparent,
                            1.0f to SheetSurface,
                        ),
                    ),
                ),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to SheetSurface,
                            verticalFade to Color.Transparent,
                            1f - verticalFade to Color.Transparent,
                            1.0f to SheetSurface,
                        ),
                    ),
                ),
        )
    }
}
