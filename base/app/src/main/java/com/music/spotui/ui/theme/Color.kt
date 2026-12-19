package com.music.spotui.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.music.spotui.data.preferences.AudioauraThemePref

private fun modeTokens(): AudioauraThemePref.Tokens = AudioauraThemePref.activeTokens()

/** True when the active theme is a Light palette (Custom 1–3 Color Builder in Light mode). */
val IsLightTheme: Boolean
    get() = !app.myspoti.power.EnergySettings.oledBlack && AudioauraThemePref.isLightActive

/** The page: black with AMOLED, else active theme / extension look / wallpaper. */
val AppBackground: Color get() =
    if (app.myspoti.power.EnergySettings.oledBlack) Color.Black
    else com.music.spotui.extensions.ExtensionLook.color(app.myspoti.extensions.UiStyle.BACKGROUND)
        ?: Color(modeTokens().background)

/**
 * What a page paints behind itself: [AppBackground], or nothing while the wallpaper or Liquid Glass
 * mesh backdrop shows so it comes through. Only for whole-page fills.
 */
val PageFill: Color get() =
    if (com.music.spotui.data.preferences.WallpaperPref.active || AudioauraThemePref.isLiquidGlassActive) {
        Color.Transparent
    } else AppBackground

/** The far end of a header's fade into the page. */
val PageFade: Color get() =
    if (com.music.spotui.data.preferences.WallpaperPref.active || AudioauraThemePref.isLiquidGlassActive) {
        AppBackground.copy(alpha = 0f)
    } else AppBackground

val AppSurface: Color get() =
    com.music.spotui.extensions.ExtensionLook.color(app.myspoti.extensions.UiStyle.SURFACE)
        ?: Color(modeTokens().surface)

val AppSurfaceElevated: Color get() = Color(modeTokens().surfaceElevated)

val AppBorder: Color get() = Color(modeTokens().border)

val GridBackground: Color get() = AppSurfaceElevated

/** The accent: extension look, Material You (when enabled), SupportReminder custom accent, or active theme mode. */
val AppPalette: Color get() = AppAccent
val AppAccent: Color get() =
    com.music.spotui.extensions.ExtensionLook.color(app.myspoti.extensions.UiStyle.ACCENT)
        ?: com.music.spotui.data.preferences.DynamicColorPref.accent()
        ?: if (AudioauraThemePref.mode == AudioauraThemePref.Mode.SPOTIFY_DARK) {
            com.music.spotui.data.api.SupportReminder.accentColor
        } else {
            Color(modeTokens().accent)
        }

val AppOnAccent: Color get() {
    val accent = AppAccent
    val argb = (accent.red * 255f).toLong().shl(16) or
        (accent.green * 255f).toLong().shl(8) or
        (accent.blue * 255f).toLong() or 0xFF000000L
    return if (AudioauraThemePref.contrastRatio(0xFF0A0A0CL, argb) >=
        AudioauraThemePref.contrastRatio(0xFFFFFFFFL, argb)
    ) Color(0xFF0A0A0CL) else Color.White
}

/** Primary text and icons. */
val AppText: Color get() =
    com.music.spotui.extensions.ExtensionLook.themeColor("text") ?: Color(modeTokens().text)

/** Secondary text and icons. */
val AppMuted: Color get() =
    com.music.spotui.extensions.ExtensionLook.themeColor("muted") ?: Color(modeTokens().muted)

/** Destructive actions (delete, leave, block) and failures shown as text. */
val AppDestructive = Color(0xFFF15E6C)

/** What a tint is mixed with to make a header / bar base. */
val AppShade: Color get() = if (IsLightTheme) Color(0xFFECEEF2) else Color.Black

/**
 * One of the palette's raised greys (#181818 ... #3E3E3E). Automatically maps dark neutral
 * surfaces onto subtle elevated light surfaces when Custom Light Mode is active.
 */
fun tone(argb: Long): Color {
    val t = modeTokens()
    if (!t.isLight) return Color(argb)
    val c = Color(argb)
    val lum = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
    if (c.alpha < 0.99f || lum > 0.35f) return c
    val factor = ((lum - 0.07f) / 0.22f).coerceIn(0f, 1f)
    return lerp(Color(t.surface), Color(t.surfaceElevated), factor).copy(alpha = c.alpha)
}

/** The cover's colour as a page header: darkened toward black (or lightened slightly in Light mode). */
fun headerTint(tint: Color, amount: Float): Color =
    if (IsLightTheme) lerp(tint, AppBackground, amount.coerceIn(0f, 1f))
    else lerp(tint, Color.Black, amount)
