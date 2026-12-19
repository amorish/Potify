package com.music.spotui.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.myspoti.power.EnergySettings
import com.music.spotui.data.preferences.AudioauraThemePref
import com.music.spotui.di.Graph
import com.music.spotui.di.Palette
import com.music.spotui.ui.look.MeshGradientBackground
import com.music.spotui.ui.look.MeshPalette
import com.music.spotui.ui.theme.AppBackground

/**
 * Restrained Liquid Glass surface modifier for floating pills, mini-player capsule,
 * and modal sheet chrome. Uses crisp 1px specular border and obeys the Glass Tint slider.
 * Automatically reduces translucency overhead when thermal throttling / saver is active.
 */
@Composable
fun Modifier.liquidGlassChrome(
    shape: Shape = RoundedCornerShape(24.dp),
    baseTint: Color? = null,
    enabled: Boolean = AudioauraThemePref.isLiquidGlassActive,
): Modifier {
    if (!enabled) return this
    val energy by EnergySettings.state.collectAsState()
    val tintAlpha = if (energy.policy.lowPower) {
        AudioauraThemePref.glassTint.coerceAtLeast(0.86f)
    } else {
        AudioauraThemePref.glassTint
    }
    val fill = (baseTint ?: Color(0xFF14151B)).copy(alpha = tintAlpha)
    val rimTop = Color.White.copy(alpha = if (energy.policy.lowPower) 0.14f else 0.24f)
    val rimBottom = Color.White.copy(alpha = 0.06f)
    return this
        .clip(shape)
        .background(fill)
        .border(
            width = 1.dp,
            brush = Brush.verticalGradient(listOf(rimTop, rimBottom)),
            shape = shape,
        )
}

object LiquidGlassNavHolder {
    @Composable
    fun Modifier.glassNavPill(enabled: Boolean): Modifier =
        if (enabled) this.liquidGlassChrome(shape = RoundedCornerShape(30.dp), enabled = true) else this
}

/**
 * Lightweight artwork-reactive mesh backdrop used when Liquid Glass mode is enabled.
 * Falls back to a calm matte gradient when `Cool down when hot` or power saver triggers.
 */
@Composable
fun LiquidGlassBackdrop(modifier: Modifier = Modifier) {
    if (!AudioauraThemePref.isLiquidGlassActive) return
    val energy by EnergySettings.state.collectAsState()
    val context = LocalContext.current
    val coverUri by Graph.currentSongState.coverUri
    var primary by remember { mutableStateOf(Palette.cachedFirst(coverUri) ?: Color(0xFF1D2230)) }
    var secondary by remember { mutableStateOf(Palette.cachedSecond(coverUri) ?: Color(0xFF0E1016)) }

    LaunchedEffect(coverUri) {
        if (coverUri.isBlank()) {
            primary = Color(0xFF1D2230)
            secondary = Color(0xFF0E1016)
            return@LaunchedEffect
        }
        val (first, second) = Palette.warm(context, coverUri)
        primary = lerp(first, Color(0xFF090A0E), 0.42f)
        secondary = lerp(second ?: first, Color(0xFF090A0E), 0.65f)
    }

    if (energy.policy.lowPower) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to lerp(primary, AppBackground, 0.55f),
                        0.55f to AppBackground,
                        1f to AppBackground,
                    ),
                ),
        )
    } else {
        val meshPalette = remember(primary, secondary) {
            MeshPalette(
                colors = listOf(
                    Color(0xFF090A0E),
                    primary,
                    secondary,
                    lerp(primary, Color(0xFF282B36), 0.45f),
                ),
            )
        }
        Box(modifier = modifier.fillMaxSize()) {
            MeshGradientBackground(
                palette = meshPalette,
                modifier = Modifier.fillMaxSize(),
                trackKey = coverUri,
            )
            // Keep strong legibility scrim so text and album covers stay sharp.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xFF090A0E).copy(alpha = 0.52f)),
            )
        }
    }
}
