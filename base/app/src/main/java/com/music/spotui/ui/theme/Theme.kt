package com.music.spotui.ui.theme

import android.app.Activity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.spotui.data.preferences.AudioauraThemePref

private fun audioauraColorScheme(accent: Color): ColorScheme {
    val tokens = AudioauraThemePref.activeTokens()
    val isLight = IsLightTheme
    val bg = AppBackground
    val surface = AppSurface
    val elevated = AppSurfaceElevated
    val text = AppText
    val muted = AppMuted
    val onAccent = AppOnAccent
    return if (isLight) {
        lightColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = accent,
            onPrimaryContainer = onAccent,
            secondary = text,
            onSecondary = bg,
            secondaryContainer = elevated,
            onSecondaryContainer = text,
            tertiary = accent,
            onTertiary = onAccent,
            background = bg,
            onBackground = text,
            surface = bg,
            onSurface = text,
            surfaceVariant = elevated,
            onSurfaceVariant = muted,
            surfaceTint = Color.Transparent,
            surfaceDim = elevated,
            surfaceBright = surface,
            surfaceContainerLowest = surface,
            surfaceContainerLow = surface,
            surfaceContainer = elevated,
            surfaceContainerHigh = elevated,
            surfaceContainerHighest = Color(0xFFDADCE2),
            inverseSurface = Color(0xFF131316),
            inverseOnSurface = Color(0xFFF7F7F9),
            inversePrimary = accent,
            outline = Color(0xFF9EA2AD),
            outlineVariant = Color(0xFFD0D3DC),
            error = Color(0xFFDC2626),
            onError = Color.White,
            scrim = Color.Black,
        )
    } else {
        darkColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = accent,
            onPrimaryContainer = onAccent,
            secondary = text,
            onSecondary = bg,
            secondaryContainer = elevated,
            onSecondaryContainer = text,
            tertiary = accent,
            onTertiary = onAccent,
            background = bg,
            onBackground = text,
            surface = bg,
            onSurface = text,
            surfaceVariant = elevated,
            onSurfaceVariant = muted,
            surfaceTint = Color.Transparent,
            surfaceDim = bg,
            surfaceBright = elevated,
            surfaceContainerLowest = bg,
            surfaceContainerLow = surface,
            surfaceContainer = elevated,
            surfaceContainerHigh = elevated,
            surfaceContainerHighest = Color(tokens.surfaceElevated),
            inverseSurface = Color.White,
            inverseOnSurface = Color.Black,
            inversePrimary = accent,
            outline = Color(0xFF727272),
            outlineVariant = Color(0xFF3E3E3E),
            error = Color(0xFFF3727F),
            onError = Color.Black,
            scrim = Color.Black,
        )
    }
}

@Composable
fun SpotuiTheme(
    content: @Composable () -> Unit
) {
    val energy by app.myspoti.power.EnergySettings.state.collectAsStateWithLifecycle()
    val policy = energy.policy
    androidx.compose.runtime.LaunchedEffect(policy.videoMaxHeight, policy.allowBackgroundLookups) {
        com.music.spotui.video.MusicVideoController.onEnergyPolicyChanged()
    }
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    androidx.compose.runtime.remember(configuration) { com.music.spotui.data.preferences.DynamicColorPref.refresh(); true }
    val visualScheme: ColorScheme = audioauraColorScheme(AppAccent)
    val light = IsLightTheme
    val bgArgb = AppBackground.toArgb()
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            val display = view.display
            val modeId = if (display == null) 0 else {
                val m = display.mode
                app.myspoti.power.DisplayModes.pick(
                    display.supportedModes.map { app.myspoti.power.DisplayModeInfo(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate) },
                    app.myspoti.power.DisplayModeInfo(m.modeId, m.physicalWidth, m.physicalHeight, m.refreshRate),
                    policy.displayRefreshCap, policy.preferHighRefresh,
                )
            }
            val attrs = window.attributes
            if (attrs.preferredRefreshRate != policy.displayRefreshCap || attrs.preferredDisplayModeId != modeId) {
                window.attributes = attrs.apply { preferredRefreshRate = policy.displayRefreshCap; preferredDisplayModeId = modeId }
            }
            window.statusBarColor = Color.Transparent.toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = light
            window.navigationBarColor = Color.Transparent.toArgb()
            window.isNavigationBarContrastEnforced = false
            controller.isAppearanceLightNavigationBars = light
            window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(bgArgb))
        }
    }

    MaterialTheme(
        colorScheme = visualScheme,
        typography = Typography,
    ) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val scale = com.music.spotui.extensions.ExtensionLook.textScale
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides
                if (scale == 1f) density else androidx.compose.ui.unit.Density(density.density, density.fontScale * scale),
        ) {
            androidx.compose.material3.ProvideTextStyle(
                value = androidx.compose.material3.LocalTextStyle.current.copy(
                    fontFamily = AppSans,
                    letterSpacing = (-0.15).sp,
                ),
                content = content,
            )
        }
    }
}
