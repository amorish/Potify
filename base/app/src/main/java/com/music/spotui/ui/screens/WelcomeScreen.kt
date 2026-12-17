package com.music.spotui.ui.screens

import com.music.spotui.ui.theme.tone
import com.music.spotui.ui.theme.AppText

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import com.bumptech.glide.Glide
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.music.spotui.ui.components.pressable
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppSans
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

private val WelcomeBg = Color(0xFF080A08)

/**
 * First screen of an app with no account in place: shows Potify over a dynamic angled album
 * wall, a concentric Jitter-style ripple emblem around [R.drawable.glass_logo], rotating value
 * highlights, and smooth spring entrance into onboarding ([onLogin]).
 */
@Composable
fun WelcomeScreen(
    onLogin: () -> Unit,
    onYouTubeContinue: () -> Unit = {},
    initialYouTubeSignedIn: Boolean? = null,
    onLaunchYouTubeSignIn: (() -> Unit)? = null,
) {
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    val logoAnim = remember { Animatable(if (reduce) 1f else 0f) }
    val copyAnim = remember { Animatable(if (reduce) 1f else 0f) }
    val ctaAnim = remember { Animatable(if (reduce) 1f else 0f) }

    LaunchedEffect(reduce) {
        if (reduce) {
            logoAnim.snapTo(1f)
            copyAnim.snapTo(1f)
            ctaAnim.snapTo(1f)
            return@LaunchedEffect
        }
        launch {
            delay(40L)
            logoAnim.animateTo(1f, spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow))
        }
        launch {
            delay(130L)
            copyAnim.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))
        }
        launch {
            delay(200L)
            ctaAnim.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow))
        }
    }

    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val tv = remember { com.music.spotui.ui.tv.Tv.isTv(ctx) }
    var ytSignedIn by remember(initialYouTubeSignedIn) { mutableStateOf(initialYouTubeSignedIn ?: false) }
    if (initialYouTubeSignedIn == null) {
        LaunchedEffect(Unit) {
            ytSignedIn = runCatching { com.music.spotui.data.sync.YtMusicSyncClient.isSignedIn(ctx) }.getOrDefault(false)
        }
    }
    val ytmLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        scope.launch {
            val signed = runCatching { com.music.spotui.data.sync.YtMusicSyncClient.isSignedIn(ctx) }.getOrDefault(false)
            ytSignedIn = signed || (res.resultCode == android.app.Activity.RESULT_OK &&
                runCatching { com.music.spotui.data.sync.YtMusicSyncClient.isSignedIn(ctx) }.getOrDefault(false))
        }
    }

    Box(Modifier.fillMaxSize().background(WelcomeBg)) {
        WelcomeMosaicBackdrop(Modifier.fillMaxSize())
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    WelcomeRippleEmblem(
                        entrance = logoAnim.value,
                        reduceMotion = reduce,
                        modifier = Modifier.size(160.dp),
                    )
                    Spacer(Modifier.height(6.dp))
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.graphicsLayer {
                            val v = copyAnim.value
                            alpha = v
                            translationY = (1f - v) * 14.dp.toPx()
                        },
                    ) {
                        Text(
                            stringResource(R.string.brand_name),
                            color = AppText,
                            fontFamily = AppSans,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 38.sp,
                            letterSpacing = (-0.8).sp,
                        )
                        Spacer(Modifier.height(14.dp))
                        Features()
                    }
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val v = ctaAnim.value
                        alpha = v
                        translationY = (1f - v) * 18.dp.toPx()
                    },
            ) {
                val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                var focused by remember { mutableStateOf(false) }
                if (tv) LaunchedEffect(Unit) { delay(300); runCatching { focus.requestFocus() } }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .then(if (tv) Modifier.focusRequester(focus).onFocusChanged { focused = it.isFocused } else Modifier)
                        .pressable(0.96f, onClick = onLogin)
                        .clip(RoundedCornerShape(50))
                        .then(if (focused) Modifier.border(3.dp, Color.White, RoundedCornerShape(50)) else Modifier)
                        .background(AppAccent),
                ) {
                    Text(
                        stringResource(R.string.welcome_login),
                        color = Color.Black,
                        fontFamily = AppSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                    )
                }
                if (!tv) {
                    var ytFocused by remember { mutableStateOf(false) }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .fillMaxWidth()
                            .height(52.dp)
                            .onFocusChanged { ytFocused = it.isFocused }
                            .pressable(0.96f, onClick = {
                                if (onLaunchYouTubeSignIn != null) onLaunchYouTubeSignIn()
                                else ytmLauncher.launch(com.music.spotui.data.sync.YtMusicSignInActivity.intent(ctx))
                            })
                            .clip(RoundedCornerShape(50))
                            .background(tone(0xFF131513))
                            .border(
                                width = if (ytFocused) 2.dp else 1.dp,
                                color = when {
                                    ytFocused -> Color.White
                                    ytSignedIn -> AppAccent
                                    else -> tone(0xFF2F342F)
                                },
                                shape = RoundedCornerShape(50),
                            )
                            .padding(horizontal = 20.dp),
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_yt_music_logo),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            stringResource(if (ytSignedIn) R.string.welcome_youtube_connected else R.string.welcome_youtube_login),
                            color = AppText,
                            fontFamily = AppSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                        )
                        if (ytSignedIn) {
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                tint = AppAccent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (ytSignedIn) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .padding(top = 12.dp)
                                .fillMaxWidth()
                                .height(52.dp)
                                .pressable(0.96f, onClick = onYouTubeContinue)
                                .clip(RoundedCornerShape(50))
                                .background(Color.White),
                        ) {
                            Text(
                                stringResource(R.string.setup_continue),
                                color = Color.Black,
                                fontFamily = AppSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                            )
                        }
                    }
                }
                var passing by remember { mutableStateOf(false) }
                var passFocused by remember { mutableStateOf(false) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .fillMaxWidth()
                        .height(52.dp)
                        .onFocusChanged { passFocused = it.isFocused }
                        .pressable(0.96f, onClick = { passing = true })
                        .clip(RoundedCornerShape(50))
                        .background(tone(0xFF131513))
                        .border(
                            width = if (passFocused) 2.dp else 1.dp,
                            color = if (passFocused) Color.White else tone(0xFF2F342F),
                            shape = RoundedCornerShape(50),
                        )
                        .padding(horizontal = 20.dp),
                ) {
                    Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = AppText, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        stringResource(R.string.pass_sign_in_with_device),
                        color = AppText,
                        fontFamily = AppSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                    )
                }
                if (passing) com.music.spotui.pass.PassReceiveDialog(onDismiss = { passing = false })
                Text(
                    stringResource(R.string.welcome_privacy),
                    color = AppMuted,
                    fontFamily = AppSans,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 14.dp),
                )
            }
        }
    }
}

/**
 * Expanding concentric ripples inspired by Jitter's ripple template, paired with a soft static
 * spotlight behind [R.drawable.glass_logo] (no drifting gradient background).
 */
@Composable
private fun WelcomeRippleEmblem(
    entrance: Float,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val phase = if (reduceMotion) {
        0.35f
    } else {
        rememberInfiniteTransition(label = "welcomeRipple").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(3_200, easing = LinearEasing), RepeatMode.Restart),
            label = "ripplePhase",
        ).value
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.graphicsLayer {
            alpha = entrance
            val scale = 0.90f + 0.10f * entrance
            scaleX = scale
            scaleY = scale
        },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.minDimension * 0.22f
            val maxRadius = size.minDimension * 0.49f

            // Subtle stationary backdrop contrast behind the glass mark (not an animated gradient).
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(AppAccent.copy(alpha = 0.14f), Color.Transparent),
                    center = center,
                    radius = size.minDimension * 0.44f,
                ),
                radius = size.minDimension * 0.44f,
                center = center,
            )

            val waves = 3
            for (i in 0 until waves) {
                val p = (phase + i.toFloat() / waves) % 1f
                // Exponential ease-out curve for crisp fluid outward propagation.
                val eased = 1f - (1f - p).pow(3f)
                val radius = baseRadius + (maxRadius - baseRadius) * eased
                val waveAlpha = (sin(p * PI).toFloat().coerceAtLeast(0f) * (1f - p * 0.65f))
                if (waveAlpha > 0.01f) {
                    // Soft inner ripple sheen + tapered crisp circular crest.
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.72f to Color.Transparent,
                            0.94f to AppAccent.copy(alpha = 0.09f * waveAlpha),
                            1f to Color.Transparent,
                            center = center,
                            radius = radius,
                        ),
                        radius = radius,
                        center = center,
                    )
                    drawCircle(
                        color = AppAccent.copy(alpha = 0.34f * waveAlpha),
                        radius = radius,
                        center = center,
                        style = Stroke(width = (1.9f - 1.2f * eased).coerceAtLeast(0.6f).dp.toPx()),
                    )
                }
            }
        }
        Image(
            painter = painterResource(R.drawable.glass_logo),
            contentDescription = stringResource(R.string.brand_name),
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(96.dp),
        )
    }
}

private const val WELCOME_COVERS_PREF = "welcome_covers_cache"
private const val WELCOME_COVERS_KEY = "urls"

@Volatile private var cachedWelcomeCovers: List<String> = emptyList()

@Composable
private fun rememberTopMusicAlbumCovers(): List<String> {
    val context = LocalContext.current.applicationContext
    val covers by produceState(
        initialValue = cachedWelcomeCovers.ifEmpty {
            runCatching {
                context.getSharedPreferences(WELCOME_COVERS_PREF, android.content.Context.MODE_PRIVATE)
                    .getString(WELCOME_COVERS_KEY, null)
                    ?.split('\n')
                    ?.map(::shrinkCoverUrl)
                    ?.filter { it.isNotBlank() }
                    .orEmpty()
                    .also { if (it.isNotEmpty()) cachedWelcomeCovers = it }
            }.getOrDefault(emptyList())
        }
    ) {
        // 1. Seed immediately from disk prefs and local home cache (0 network wait).
        val localSeed = withContext(Dispatchers.IO) {
            if (cachedWelcomeCovers.isNotEmpty()) return@withContext cachedWelcomeCovers
            val prefsUrls = context.getSharedPreferences(WELCOME_COVERS_PREF, android.content.Context.MODE_PRIVATE)
                .getString(WELCOME_COVERS_KEY, null)
                ?.split('\n')
                ?.map { shrinkCoverUrl(it) }
                ?.filter { it.isNotBlank() }
                .orEmpty()
            val homeUrls = if (prefsUrls.size >= 24) emptyList() else runCatching {
                com.music.spotui.data.api.ScreenCache.home.read()?.sections
                    ?.flatMap { it.items }
                    ?.mapNotNull { it.imageUrl.takeIf { url -> url.isNotBlank() }?.let(::shrinkCoverUrl) }
                    .orEmpty()
            }.getOrDefault(emptyList())
            (prefsUrls + homeUrls).distinct().take(24).also {
                if (it.isNotEmpty()) cachedWelcomeCovers = it
            }
        }
        if (localSeed.isNotEmpty()) {
            value = localSeed
            localSeed.forEach { url ->
                runCatching { Glide.with(context).load(url).preload() }
            }
        }
        if (localSeed.size >= 24) return@produceState

        // 2. Fetch compact JPEG thumbnails from both charts so each of the 4 columns stays unique even on first install.
        withContext(Dispatchers.IO) {
            var current = localSeed
            suspend fun mergeAndEmit(fresh: List<String>) {
                if (fresh.isEmpty()) return
                val merged = (current + fresh).distinct().take(24)
                if (merged == current) return
                current = merged
                cachedWelcomeCovers = merged
                withContext(Dispatchers.Main) {
                    value = merged
                    merged.forEach { url ->
                        runCatching { Glide.with(context).load(url).preload() }
                    }
                }
                context.getSharedPreferences(WELCOME_COVERS_PREF, android.content.Context.MODE_PRIVATE)
                    .edit()
                    .putString(WELCOME_COVERS_KEY, merged.joinToString("\n"))
                    .apply()
            }
            val ch = kotlinx.coroutines.channels.Channel<List<String>>(2)
            coroutineScope {
                launch { ch.send(fetchDeezerTopAlbumCovers()) }
                launch { ch.send(fetchItunesTopAlbumCovers()) }
                repeat(2) { mergeAndEmit(ch.receive()) }
            }
        }
    }
    return covers
}

private fun shrinkCoverUrl(url: String): String =
    url.trim().replace(Regex("/\\d+x\\d+bb[^/]*$"), "/100x100bb.jpg")

private fun httpGetWelcomeJson(url: String): String? = runCatching {
    val req = okhttp3.Request.Builder()
        .url(url)
        .header("Accept", "application/json")
        .header("User-Agent", "Mozilla/5.0")
        .build()
    com.music.spotui.data.api.AppHttp.client(timeoutMs = 5_000L).newCall(req).execute().use { r ->
        if (r.isSuccessful) r.body.string() else null
    }
}.getOrNull()

private fun fetchItunesTopAlbumCovers(): List<String> {
    val body = httpGetWelcomeJson("https://itunes.apple.com/us/rss/topalbums/limit=24/json") ?: return emptyList()
    return runCatching {
        val entries = org.json.JSONObject(body).optJSONObject("feed")?.optJSONArray("entry") ?: return emptyList()
        buildList {
            for (i in 0 until entries.length()) {
                val imgs = entries.optJSONObject(i)?.optJSONArray("im:image") ?: continue
                val url = imgs.optJSONObject(0)?.optString("label")
                    ?.ifBlank { imgs.optJSONObject(imgs.length() - 1)?.optString("label").orEmpty() }
                    .orEmpty()
                if (url.isNotBlank()) add(shrinkCoverUrl(url))
            }
        }.distinct()
    }.getOrDefault(emptyList())
}

private fun fetchDeezerTopAlbumCovers(): List<String> {
    val body = httpGetWelcomeJson("https://api.deezer.com/chart/0/albums?limit=24") ?: return emptyList()
    return runCatching {
        val data = org.json.JSONObject(body).optJSONArray("data") ?: return emptyList()
        buildList {
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val url = item.optString("cover_medium").ifBlank { item.optString("cover_small") }
                if (url.isNotBlank()) add(url)
            }
        }.distinct()
    }.getOrDefault(emptyList())
}

@Composable
private fun rememberWelcomeActive(): Boolean {
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    var active by remember(lifecycle) {
        mutableStateOf(lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
    }
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ ->
            active = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return active
}

/**
 * Tilted seamlessly looping album columns: each column renders 4 identical cycles so continuous
 * upward/downward drift loops end-to-start smoothly with zero empty top/bottom gaps.
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun WelcomeMosaicBackdrop(modifier: Modifier = Modifier) {
    val covers = rememberTopMusicAlbumCovers()
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    val active = rememberWelcomeActive()
    val drift = if (reduce || !active) {
        0f
    } else {
        rememberInfiniteTransition(label = "welcomeMosaicDrift").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(18_000, easing = LinearEasing), RepeatMode.Restart),
            label = "mosaicDrift",
        ).value
    }
    val wallAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (covers.isEmpty()) 0.40f else 1f,
        animationSpec = tween(400, easing = FastOutSlowInEasing),
        label = "wallAlpha",
    )

    BoxWithConstraints(modifier.alpha(wallAlpha)) {
        val cols = 4
        val gap = 10.dp
        val tile = (maxWidth - gap * (cols + 1)) / cols
        val rowsPerCycle = 4
        val wallShape = RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(maxHeight * 0.56f)
                .clip(wallShape)
                .background(Color(0xFF0E130F)),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(gap),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        rotationZ = -8f
                        scaleX = 1.24f
                        scaleY = 1.24f
                    }
                    .padding(horizontal = gap),
            ) {
                for (c in 0 until cols) {
                    val scrollsUp = (c % 2 == 0)
                    // Disjoint album slice per column so all 4 columns display different albums.
                    val colCovers = remember(covers, c) {
                        covers.filterIndexed { index, _ -> index % cols == c }
                    }
                    val colRows = colCovers.size.coerceAtLeast(rowsPerCycle)
                    val stagger = (c * 0.23f)
                    val colDrift = (drift + stagger) % 1f
                    Column(
                        verticalArrangement = Arrangement.spacedBy(gap),
                        modifier = Modifier
                            .weight(1f)
                            .wrapContentHeight(align = Alignment.Top, unbounded = true)
                            .graphicsLayer {
                                val stepPx = (tile + gap).toPx()
                                val cyclePx = stepPx * colRows
                                // Keep >= 1 cycle above y=0 and >= 2 cycles below y=0 so end-to-start loop never exposes an empty tile.
                                translationY = if (scrollsUp) -cyclePx - colDrift * cyclePx else -2f * cyclePx + colDrift * cyclePx
                            },
                    ) {
                        // Repeat 4 identical cycles with unbounded height so tiles never clamp or disappear at screen edges.
                        for (r in 0 until colRows * 4) {
                            val cycleRow = r % colRows
                            val coverUrl = if (colCovers.isNotEmpty()) {
                                colCovers[cycleRow % colCovers.size]
                            } else null
                            Box(
                                modifier = Modifier
                                    .size(tile)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF141815))
                                    .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(14.dp)),
                            ) {
                                if (coverUrl != null) {
                                    GlideImage(
                                        model = coverUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        requestBuilderTransform = {
                                            it.override(240, 240).diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.ALL)
                                        },
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .alpha(0.86f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            // Subtle inner dark vignette that preserves the crisp rounded bottom corners of the mosaic panel.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to WelcomeBg.copy(alpha = 0.14f),
                            0.55f to WelcomeBg.copy(alpha = 0.34f),
                            0.84f to WelcomeBg.copy(alpha = 0.62f),
                            1f to WelcomeBg.copy(alpha = 0.80f),
                        ),
                    ),
            )
        }
    }
}

/** Soft flowing green aurora glow used on Setup screens. */
@Composable
internal fun Glow(modifier: Modifier = Modifier, alpha: Float = 0.30f) {
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    val active = rememberWelcomeActive()
    val phase1: Float
    val phase2: Float
    val pulse: Float
    if (reduce || !active) {
        phase1 = 0f
        phase2 = 0f
        pulse = 0f
    } else {
        val t = rememberInfiniteTransition(label = "glow")
        phase1 = t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(9_000, easing = LinearEasing)), label = "phase1").value
        phase2 = t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(13_000, easing = LinearEasing)), label = "phase2").value
        pulse = t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(6_500, easing = LinearEasing)), label = "pulse").value
    }
    Canvas(modifier) {
        val w = size.width
        val h = size.height

        val c1 = Offset(w * (0.50f + 0.28f * sin(phase1)), h * (0.28f + 0.13f * cos(phase1 * 0.9f)))
        val r1 = w * (0.78f + 0.10f * sin(pulse))
        val a1 = (alpha * (0.95f + 0.18f * cos(pulse))).coerceIn(0f, 1f)
        drawCircle(
            Brush.radialGradient(
                listOf(AppAccent.copy(alpha = a1), AppAccent.copy(alpha = a1 * 0.40f), Color.Transparent),
                center = c1,
                radius = r1,
            ),
            radius = r1,
            center = c1,
        )

        val c2 = Offset(w * (0.50f - 0.32f * cos(phase2)), h * (0.22f + 0.16f * sin(phase2 * 0.85f)))
        val r2 = w * (0.72f + 0.08f * cos(pulse * 1.2f))
        val a2 = (alpha * 0.85f).coerceIn(0f, 1f)
        val mint = Color(0xFF00C982)
        drawCircle(
            Brush.radialGradient(
                listOf(mint.copy(alpha = a2), mint.copy(alpha = a2 * 0.38f), Color.Transparent),
                center = c2,
                radius = r2,
            ),
            radius = r2,
            center = c2,
        )

        val c3 = Offset(w * (0.50f + 0.24f * sin(phase2 * 1.3f + 1.2f)), h * (0.40f + 0.10f * cos(phase1)))
        val r3 = w * 0.88f
        val a3 = (alpha * 0.90f).coerceIn(0f, 1f)
        val deep = Color(0xFF0F8F46)
        drawCircle(
            Brush.radialGradient(
                listOf(deep.copy(alpha = a3), deep.copy(alpha = a3 * 0.35f), Color.Transparent),
                center = c3,
                radius = r3,
            ),
            radius = r3,
            center = c3,
        )
    }
}

/** "Your music," then what Myspoti adds to it, one feature after the other. */
@Composable
private fun Features() {
    val features = listOf(
        stringResource(R.string.welcome_rotate_sources),
        stringResource(R.string.welcome_rotate_lyrics),
        stringResource(R.string.welcome_rotate_mix),
        stringResource(R.string.welcome_rotate_offline),
    )
    var index by remember { mutableIntStateOf(0) }
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    LaunchedEffect(Unit) {
        delay(1_500)
        while (true) { delay(2_900); index = (index + 1) % features.size }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            stringResource(R.string.welcome_lead),
            color = AppText.copy(alpha = 0.72f),
            fontFamily = AppSans,
            fontSize = 17.sp,
            textAlign = TextAlign.Center,
        )
        val easeOut = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
        val shiftPx = with(LocalDensity.current) { 10.dp.roundToPx() }
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(top = 4.dp),
        ) {
            AnimatedContent(
                targetState = index,
                contentAlignment = Alignment.TopCenter,
                transitionSpec = {
                    if (reduce) {
                        (EnterTransition.None togetherWith ExitTransition.None)
                            .using(SizeTransform(clip = false))
                    } else {
                        val enter = fadeIn(tween(340, delayMillis = 100, easing = easeOut)) +
                            slideInVertically(tween(380, delayMillis = 100, easing = easeOut)) { shiftPx } +
                            scaleIn(initialScale = 0.98f, animationSpec = tween(360, delayMillis = 100, easing = easeOut))
                        val exit = fadeOut(tween(180, easing = FastOutLinearInEasing)) +
                            slideOutVertically(tween(200, easing = FastOutLinearInEasing)) { -shiftPx }
                        (enter togetherWith exit).using(SizeTransform(clip = false))
                    }
                },
                label = "feature",
            ) { i ->
                Text(
                    features[i],
                    color = AppText,
                    fontFamily = AppSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    lineHeight = 24.sp,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
