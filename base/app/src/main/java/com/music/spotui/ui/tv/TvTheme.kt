/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.ui.tv

import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.power.EnergySettings
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.music.spotui.data.DataSaver
import com.music.spotui.data.api.AppleAnimatedArtwork
import com.music.spotui.data.preferences.CoverAnimationPref
import com.music.spotui.ui.components.AnimatedCoverPlayer
import com.music.spotui.ui.components.AnimatedCoverVideo
import com.music.spotui.ui.look.rememberArtworkColors
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppSans

/**
 * Spacing and geometry tokens for Spotify-TV-inspired Potify TV screens.
 * Refined corner radii (4-6 dp covers, pills for actions, 12 dp dialogs) keep the UI crisp on 720p/1080p TVs.
 */
internal object TvSpace {
    val start = 40.dp
    val detailStart = 48.dp
    val tiny = 4.dp
    val small = 8.dp
    val default = 14.dp
    val medium = 18.dp
    val large = 28.dp
    val section = 26.dp
    val item = 14.dp
    val twoColumn = 44.dp
    val cardLarge = 220.dp
    val cardMedium = 160.dp
    val cardSmall = 128.dp
    val thumbnail = 184.dp
    val coverCorner = 6.dp
    val dialogCorner = 12.dp
}

/** Typography matching mobile Potify (`AppSans`) tuned for 10-foot viewing distance. */
internal object TvType {
    private val base: TextStyle get() = TextStyle(fontFamily = AppSans, color = TvTitle)
    val displayMedium: TextStyle get() = base.copy(fontSize = 36.sp, lineHeight = 42.sp, letterSpacing = (-0.6).sp, fontWeight = FontWeight.Bold)
    val headlineLarge: TextStyle get() = base.copy(fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp, fontWeight = FontWeight.Bold)
    val headlineSmall: TextStyle get() = base.copy(fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.3).sp, fontWeight = FontWeight.Bold)
    val titleLarge: TextStyle get() = base.copy(fontSize = 18.sp, lineHeight = 23.sp, letterSpacing = (-0.2).sp, fontWeight = FontWeight.Bold)
    val titleMedium: TextStyle get() = base.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
    val titleSmall: TextStyle get() = base.copy(fontSize = 13.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
    val bodyLarge: TextStyle get() = base.copy(fontSize = 15.sp, lineHeight = 20.sp)
    val bodyMedium: TextStyle get() = base.copy(fontSize = 13.sp, lineHeight = 18.sp)
    val bodySmall: TextStyle get() = base.copy(fontSize = 12.sp, lineHeight = 16.sp, color = TvSubtle)
}

internal val TvBg = Color(0xFF121212)
internal val TvSurface = Color(0xFF181818)
internal val TvCard = Color(0xFF242424)
internal val TvCardRaised = Color(0xFF2A2A2A)
internal val TvDialogBg = Color(0xFF1F1F1F)
internal val TvAccent: Color get() = AppAccent
internal val TvTitle = Color(0xFFFFFFFF)
internal val TvSubtle = Color(0xFFB3B3B3)
internal val TvOnSurface = Color(0xFFFFFFFF)
internal val TvInverseOnSurface = Color(0xFF000000)
internal val TvFocusBorder = 2.dp

/** Subtle dark fallback pairs for missing covers (lighter GPU cost than bright multi-orb washes). */
private val FallbackPairs = listOf(
    Color(0xFF2B3A4A) to Color(0xFF14181F),
    Color(0xFF3E2D45) to Color(0xFF16131A),
    Color(0xFF234237) to Color(0xFF101916),
    Color(0xFF4A3128) to Color(0xFF191311),
    Color(0xFF2E3552) to Color(0xFF12151F),
    Color(0xFF433827) to Color(0xFF171410),
    Color(0xFF1E4046) to Color(0xFF10181A),
    Color(0xFF422936) to Color(0xFF181115),
)

internal fun tvSeedColors(seed: String): Pair<Color, Color> =
    FallbackPairs[(seed.hashCode() and 0x7fffffff) % FallbackPairs.size]

internal fun tvSeedBrush(seed: String): Brush {
    val (a, b) = tvSeedColors(seed)
    return Brush.linearGradient(listOf(a, b))
}

@Composable
internal fun rememberTvTint(url: String, seed: String): Color {
    val palette = rememberArtworkColors(url.ifBlank { null })
    return if (url.isBlank()) tvSeedColors(seed).first else palette.colors.firstOrNull() ?: TvSurface
}

/**
 * Lightweight Spotify-TV backdrop: dimmed full-bleed photo anchored to the right/top-right
 * fading smoothly left and down into `#121212`. Avoids heavy continuous GPU blur/mesh passes.
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun TvHeroBackdrop(
    imageUrl: String,
    seed: String,
    modifier: Modifier = Modifier,
    rightWeighted: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val energy by EnergySettings.state.collectAsState()
    val tint = rememberTvTint(imageUrl, seed)
    Box(modifier) {
        Box(Modifier.fillMaxSize().bleedUp(TvBarHeight).background(TvBg)) {
            if (imageUrl.isNotBlank() && !DataSaver.active) {
                GlideImage(
                    model = imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (rightWeighted) 0.56f else 0.42f)
                        .then(if (Build.VERSION.SDK_INT >= 31 && !energy.policy.lowPower) Modifier.blur(2.dp) else Modifier),
                )
            } else {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.radialGradient(
                            colors = listOf(lerp(tint, TvBg, 0.45f), TvBg),
                            center = Offset(1200f, 120f),
                            radius = 900f,
                        ),
                    ),
                )
            }
            Box(
                Modifier.fillMaxSize().drawWithCache {
                    val horiz = if (rightWeighted) {
                        Brush.horizontalGradient(
                            0f to TvBg,
                            0.36f to TvBg.copy(alpha = 0.88f),
                            0.68f to TvBg.copy(alpha = 0.30f),
                            1f to TvBg.copy(alpha = 0.18f),
                        )
                    } else {
                        Brush.horizontalGradient(
                            0f to TvBg.copy(alpha = 0.82f),
                            0.55f to TvBg.copy(alpha = 0.58f),
                            1f to TvBg.copy(alpha = 0.42f),
                        )
                    }
                    val vert = Brush.verticalGradient(
                        0f to TvBg.copy(alpha = 0.32f),
                        0.45f to Color.Transparent,
                        0.82f to TvBg.copy(alpha = 0.84f),
                        1f to TvBg,
                    )
                    onDrawBehind {
                        drawRect(horiz)
                        drawRect(vert)
                    }
                },
            )
        }
        content()
    }
}

/** Back-compatible alias for detail pages. */
@Composable
internal fun TvBackdrop(imageUrl: String, seed: String, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) =
    TvHeroBackdrop(imageUrl, seed, modifier, rightWeighted = true, content = content)

/**
 * Top-left artist hero anchored directly above the artist name (`artist.png`),
 * fading smoothly at both its right and bottom edges into solid [TvBg].
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun TvArtistHero(
    imageUrl: String,
    seed: String,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val tint = rememberTvTint(imageUrl, seed)
    Box(modifier.background(TvBg)) {
        Box(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth(0.46f)
                .fillMaxHeight(0.60f)
                .bleedUp(TvBarHeight),
        ) {
            if (imageUrl.isNotBlank() && !DataSaver.active) {
                GlideImage(
                    model = imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize().alpha(0.92f),
                )
            } else {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.radialGradient(
                            colors = listOf(lerp(tint, TvBg, 0.25f), lerp(tint, TvBg, 0.65f), TvBg),
                            center = Offset(180f, 120f),
                            radius = 520f,
                        ),
                    ),
                )
            }
            // Right-edge + bottom-edge + soft top-corner fades into solid #121212.
            Box(
                Modifier.fillMaxSize().drawWithCache {
                    val rightFade = Brush.horizontalGradient(
                        0.00f to Color.Transparent,
                        0.46f to Color.Transparent,
                        0.76f to TvBg.copy(alpha = 0.72f),
                        1.00f to TvBg,
                    )
                    val bottomFade = Brush.verticalGradient(
                        0.00f to TvBg.copy(alpha = 0.20f),
                        0.16f to Color.Transparent,
                        0.48f to Color.Transparent,
                        0.78f to TvBg.copy(alpha = 0.78f),
                        1.00f to TvBg,
                    )
                    onDrawBehind {
                        drawRect(rightFade)
                        drawRect(bottomFade)
                    }
                },
            )
        }
        content()
    }
}

/** Static low-RAM album cover, optionally layered with Apple Music animated artwork when enabled.
 *  The video TextureView sits underneath at full `alpha = 1f` so SurfaceTexture allocates cleanly
 *  on Android TV GPUs; the static cover crossfades out once the first frame renders.
 */
@Composable
internal fun TvAnimatedCover(
    coverUrl: String,
    title: String,
    artist: String,
    album: String,
    playing: Boolean,
    modifier: Modifier,
    shape: Shape = RoundedCornerShape(TvSpace.coverCorner),
) {
    val energy by EnergySettings.state.collectAsState()
    val cleanArtist = artist.removePrefix("Album • ").substringBefore(" •").trim()
    val allowAnimated = CoverAnimationPref.mode == CoverAnimationPref.Mode.APPLE_ANIMATED &&
        !DataSaver.active &&
        !energy.policy.lowPower &&
        !Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
    var videoUrl by remember(title, cleanArtist, album, allowAnimated) {
        mutableStateOf(
            if (allowAnimated && (title.isNotBlank() || album.isNotBlank()) && cleanArtist.isNotBlank()) {
                AppleAnimatedArtwork.cached(title, cleanArtist, album)?.second
            } else null,
        )
    }
    LaunchedEffect(title, cleanArtist, album, allowAnimated) {
        if (!allowAnimated || (title.isBlank() && album.isBlank()) || cleanArtist.isBlank()) {
            videoUrl = null
            return@LaunchedEffect
        }
        if (videoUrl == null) {
            videoUrl = AppleAnimatedArtwork.resolve(title, cleanArtist, album)
        }
    }
    var videoReady by remember(videoUrl) {
        mutableStateOf(videoUrl != null && AnimatedCoverPlayer.isReady(videoUrl!!))
    }
    var videoFailed by remember(videoUrl) {
        mutableStateOf(videoUrl != null && AnimatedCoverPlayer.isFailed(videoUrl!!))
    }
    val coverAlpha by animateFloatAsState(
        targetValue = if (videoReady && !videoFailed) 0f else 1f,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "tvAnimCoverFade",
    )
    DisposableEffect(videoUrl) {
        onDispose { videoReady = false }
    }
    Box(modifier) {
        val activeUrl = videoUrl
        if (allowAnimated && activeUrl != null && !videoFailed) {
            AnimatedCoverVideo(
                url = activeUrl,
                playing = playing,
                onFirstFrame = { videoReady = true },
                onError = { videoFailed = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (coverAlpha > 0.01f) {
            TvCover(
                url = coverUrl,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = coverAlpha },
                shape = shape,
                seed = title.ifBlank { album },
            )
        }
    }
}

/** Compact top navigation bar height. */
internal val TvBarHeight = 64.dp

/** Laid out [extra] taller, reaching up by [extra] above its place. */
private fun Modifier.bleedUp(extra: Dp): Modifier = layout { measurable, constraints ->
    val px = extra.roundToPx()
    val tall = if (constraints.hasBoundedHeight) constraints.copy(minHeight = constraints.minHeight + px, maxHeight = constraints.maxHeight + px) else constraints
    val placeable = measurable.measure(tall)
    layout(placeable.width, (placeable.height - px).coerceAtLeast(0)) { placeable.place(0, -px) }
}
