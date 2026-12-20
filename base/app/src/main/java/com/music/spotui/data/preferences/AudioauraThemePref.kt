package com.music.spotui.data.preferences

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Audioaura's multi-mode theme engine, persisted in `audioaura_theme_prefs`:
 * - [Mode.TIDAL_DARK] (default): matte monochrome charcoal/black with crisp white accent.
 * - [Mode.SPOTIFY_DARK]: classic matte Spotify dark surfaces (#121212 / #181818 / #282828).
 * - [Mode.LIQUID_GLASS]: restrained frosted translucency over artwork-reactive mesh backdrop,
 *   throttled automatically when `Cool down when hot` energy policy triggers.
 * - [Mode.CUSTOM]: 1–3 user-picked colors (Hex / RGB / swatch) generating harmonized,
 *   contrast-safe Light or Dark palettes.
 */
object AudioauraThemePref {
    enum class Mode { TIDAL_DARK, SPOTIFY_DARK, LIQUID_GLASS, CUSTOM }
    enum class Polarity { AMOLED_DARK, DARK, LIGHT }

    data class Tokens(
        val background: Long,
        val surface: Long,
        val surfaceElevated: Long,
        val border: Long,
        val accent: Long,
        val onAccent: Long,
        val text: Long,
        val muted: Long,
        val isLight: Boolean = false,
    )

    private const val PREF = "audioaura_theme_prefs"
    private const val K_MODE = "mode"
    private const val K_DARK = "dark_mode"
    private const val K_POLARITY = "polarity"
    private const val K_GLASS_TINT = "glass_tint"
    private const val K_CUSTOM_COUNT = "custom_count"
    private const val K_COLOR_PREFIX = "custom_color_"
    private const val K_SCRIM_DIM = "behind_video_scrim_dim"
    private const val K_FLOATING_PILL = "show_floating_media_pill"

    val PRESET_TIDAL_DARK = listOf("#FFFFFF", "#131316", "#38BDF8")
    val PRESET_SPOTIFY_DARK = listOf("#1ED760", "#181818", "#53E88B")

    const val DEFAULT_GLASS_TINT = 0.74f
    const val MIN_GLASS_TINT = 0.35f
    const val MAX_GLASS_TINT = 0.95f
    const val DEFAULT_SCRIM_DIM = 0.62f

    private val DEFAULT_COLORS = listOf("#FFFFFF", "#1D1D22", "#38BDF8")

    val TIDAL_DARK_TOKENS = Tokens(
        background = 0xFF0A0A0CL,
        surface = 0xFF131316L,
        surfaceElevated = 0xFF1D1D22L,
        border = 0x1FFFFFFFL,
        accent = 0xFFFFFFFFL,
        onAccent = 0xFF0A0A0CL,
        text = 0xFFF7F7F9L,
        muted = 0xFF9D9DA6L,
        isLight = false,
    )

    val SPOTIFY_DARK_TOKENS = Tokens(
        background = 0xFF121212L,
        surface = 0xFF181818L,
        surfaceElevated = 0xFF282828L,
        border = 0x1FFFFFFFL,
        accent = 0xFF1ED760L,
        onAccent = 0xFF000000L,
        text = 0xFFFFFFFFL,
        muted = 0xFFB3B3B3L,
        isLight = false,
    )

    val LIQUID_GLASS_TOKENS = Tokens(
        background = 0xFF090A0EL,
        surface = 0xFF14151BL,
        surfaceElevated = 0xFF20222CL,
        border = 0x2EFFFFFFL,
        accent = 0xFFFFFFFFL,
        onAccent = 0xFF0A0A0CL,
        text = 0xFFF8F8FAL,
        muted = 0xFFC2C4CCL,
        isLight = false,
    )

    @Volatile
    private var appContext: Context? = null
    private var loaded = false

    private fun prefs(c: Context? = appContext): android.content.SharedPreferences? {
        val ctx = c ?: runCatching { com.music.spotui.di.Graph.app }.getOrNull() ?: return null
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    }

    var mode by mutableStateOf(Mode.TIDAL_DARK)
        private set

    var darkMode by mutableStateOf(true)
        private set

    var polarity by mutableStateOf(Polarity.DARK)
        private set

    var glassTint by mutableFloatStateOf(DEFAULT_GLASS_TINT)
        private set

    var behindVideoScrimDim by mutableFloatStateOf(DEFAULT_SCRIM_DIM)
        private set

    var showFloatingMediaPill by mutableStateOf(false)
        private set

    var customColorCount by mutableIntStateOf(1)
        private set

    var customHexColors by mutableStateOf(DEFAULT_COLORS)
        private set

    init {
        runCatching { com.music.spotui.di.Graph.app }.getOrNull()?.let { init(it) }
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        val p = prefs(appContext) ?: return
        mode = p.getString(K_MODE, null)?.let { raw -> runCatching { Mode.valueOf(raw) }.getOrNull() } ?: Mode.TIDAL_DARK
        darkMode = p.getBoolean(K_DARK, true)
        polarity = p.getString(K_POLARITY, null)?.let { raw -> runCatching { Polarity.valueOf(raw) }.getOrNull() }
            ?: if (!darkMode) Polarity.LIGHT
            else if (runCatching { app.myspoti.power.EnergySettings.oledBlack }.getOrDefault(false)) Polarity.AMOLED_DARK
            else Polarity.DARK
        if (polarity == Polarity.LIGHT) darkMode = false
        glassTint = p.getFloat(K_GLASS_TINT, DEFAULT_GLASS_TINT).coerceIn(MIN_GLASS_TINT, MAX_GLASS_TINT)
        behindVideoScrimDim = p.getFloat(K_SCRIM_DIM, DEFAULT_SCRIM_DIM).coerceIn(0.25f, 0.90f)
        showFloatingMediaPill = p.getBoolean(K_FLOATING_PILL, false)
        customColorCount = p.getInt(K_CUSTOM_COUNT, 1).coerceIn(1, 3)
        customHexColors = (0 until 3).map { idx ->
            normalizeHex(p.getString("$K_COLOR_PREFIX$idx", null)) ?: DEFAULT_COLORS[idx]
        }
        loaded = true
    }

    private fun ensureLoaded() {
        if (!loaded) runCatching { com.music.spotui.di.Graph.app }.getOrNull()?.let { init(it) }
    }

    fun setMode(context: Context, newMode: Mode) {
        ensureLoaded()
        mode = newMode
        prefs(context)?.edit()?.putString(K_MODE, newMode.name)?.apply()
    }

    fun setPolarity(context: Context, newPolarity: Polarity) {
        ensureLoaded()
        polarity = newPolarity
        darkMode = newPolarity != Polarity.LIGHT
        prefs(context)?.edit()
            ?.putString(K_POLARITY, newPolarity.name)
            ?.putBoolean(K_DARK, darkMode)
            ?.apply()
        // Auto-disable AMOLED when switching to Light or standard Dark.
        runCatching { app.myspoti.power.EnergySettings.setBlackBackground(newPolarity == Polarity.AMOLED_DARK) }
    }

    fun setDarkMode(context: Context, dark: Boolean) {
        setPolarity(context, if (dark) Polarity.DARK else Polarity.LIGHT)
    }

    fun applyPreset(context: Context, presetColors: List<String>) {
        ensureLoaded()
        val normalized = (0 until 3).map { idx ->
            normalizeHex(presetColors.getOrNull(idx)) ?: DEFAULT_COLORS[idx]
        }
        customColorCount = 3
        customHexColors = normalized
        val editor = prefs(context)?.edit()?.putInt(K_CUSTOM_COUNT, 3)
        normalized.forEachIndexed { idx, hex -> editor?.putString("$K_COLOR_PREFIX$idx", hex) }
        editor?.apply()
    }

    fun setGlassTint(context: Context, value: Float) {
        ensureLoaded()
        val clamped = value.coerceIn(MIN_GLASS_TINT, MAX_GLASS_TINT)
        glassTint = clamped
        prefs(context)?.edit()?.putFloat(K_GLASS_TINT, clamped)?.apply()
    }

    fun setBehindVideoScrimDim(context: Context, value: Float) {
        ensureLoaded()
        val clamped = value.coerceIn(0.25f, 0.90f)
        behindVideoScrimDim = clamped
        prefs(context)?.edit()?.putFloat(K_SCRIM_DIM, clamped)?.apply()
    }

    fun setShowFloatingMediaPill(context: Context, enabled: Boolean) {
        ensureLoaded()
        showFloatingMediaPill = enabled
        prefs(context)?.edit()?.putBoolean(K_FLOATING_PILL, enabled)?.apply()
    }

    fun setCustomColorCount(context: Context, count: Int) {
        ensureLoaded()
        val clamped = count.coerceIn(1, 3)
        customColorCount = clamped
        prefs(context)?.edit()?.putInt(K_CUSTOM_COUNT, clamped)?.apply()
    }

    fun setCustomColorHex(context: Context, index: Int, hex: String): Boolean {
        ensureLoaded()
        if (index !in 0..2) return false
        val normalized = normalizeHex(hex) ?: return false
        val updated = customHexColors.toMutableList().apply { this[index] = normalized }
        customHexColors = updated
        prefs(context)?.edit()?.putString("$K_COLOR_PREFIX$index", normalized)?.apply()
        return true
    }

    fun setCustomColorRgb(context: Context, index: Int, r: Int, g: Int, b: Int): Boolean {
        val hex = rgbToHex(r, g, b)
        return setCustomColorHex(context, index, hex)
    }

    val isLiquidGlassActive: Boolean
        get() {
            ensureLoaded()
            return mode == Mode.LIQUID_GLASS
        }

    val isLightActive: Boolean
        get() {
            ensureLoaded()
            return mode == Mode.CUSTOM && !darkMode
        }

    fun activeTokens(): Tokens {
        ensureLoaded()
        return when (mode) {
            Mode.TIDAL_DARK -> TIDAL_DARK_TOKENS
            Mode.SPOTIFY_DARK -> SPOTIFY_DARK_TOKENS
            Mode.LIQUID_GLASS -> LIQUID_GLASS_TOKENS
            Mode.CUSTOM -> {
                val parsed = customHexColors.take(customColorCount).mapNotNull(::parseHexArgb)
                generatePalette(parsed.ifEmpty { listOf(0xFF38BDF8L) }, dark = darkMode)
            }
        }
    }

    /** Generates a harmonized, contrast-safe palette from 1–3 ARGB colors for Light or Dark mode. */
    fun generatePalette(colors: List<Long>, dark: Boolean): Tokens {
        val primary = (colors.getOrNull(0) ?: 0xFF38BDF8L) or 0xFF000000L
        val secondary = colors.getOrNull(1)?.let { it or 0xFF000000L }
        val tertiary = colors.getOrNull(2)?.let { it or 0xFF000000L }

        val seedBase = secondary ?: primary
        val accentRaw = primary
        val glow = tertiary ?: primary

        val bg = if (dark) {
            mix(0xFF09090BL, seedBase, if (secondary != null) 0.14f else 0.08f)
        } else {
            mix(0xFFF6F6F8L, seedBase, if (secondary != null) 0.10f else 0.05f)
        }
        val surface = if (dark) mix(bg, 0xFFFFFFFFL, 0.055f) else mix(bg, 0xFFFFFFFFL, 0.72f)
        val elevated = if (dark) {
            mix(mix(bg, 0xFFFFFFFFL, 0.10f), glow, if (tertiary != null) 0.12f else 0f)
        } else {
            mix(mix(bg, 0xFF000000L, 0.05f), glow, if (tertiary != null) 0.08f else 0f)
        }
        val border = if (dark) 0x24FFFFFFL else 0x1F000000L

        val targetText = if (dark) 0xFFF7F7F9L else 0xFF101114L
        val targetMuted = if (dark) 0xFFA4A6B0L else 0xFF565963L
        val text = ensureMinContrast(targetText, bg, 7.0)
        val muted = ensureMinContrast(targetMuted, bg, 4.5)

        val accent = ensureMinContrast(accentRaw, bg, 3.2)
        val onAccent = if (contrastRatio(0xFF0A0A0CL, accent) >= contrastRatio(0xFFFFFFFFL, accent)) {
            0xFF0A0A0CL
        } else {
            0xFFFFFFFFL
        }

        return Tokens(
            background = bg,
            surface = surface,
            surfaceElevated = elevated,
            border = border,
            accent = accent,
            onAccent = onAccent,
            text = text,
            muted = muted,
            isLight = !dark,
        )
    }

    /** Normalizes `#RGB`, `RGB`, `#RRGGBB`, or `RRGGBB` into uppercase `#RRGGBB`, else null. */
    fun normalizeHex(input: String?): String? {
        val cleaned = input?.trim()?.removePrefix("#")?.uppercase() ?: return null
        val six = when (cleaned.length) {
            3 -> buildString(6) { cleaned.forEach { append(it); append(it) } }
            6 -> cleaned
            else -> return null
        }
        if (six.any { it !in '0'..'9' && it !in 'A'..'F' }) return null
        return "#$six"
    }

    fun parseHexArgb(input: String?): Long? {
        val norm = normalizeHex(input) ?: return null
        val rgb = norm.removePrefix("#").toLongOrNull(16) ?: return null
        return 0xFF000000L or rgb
    }

    fun rgbOf(argb: Long): Triple<Int, Int, Int> = Triple(
        ((argb shr 16) and 0xFFL).toInt(),
        ((argb shr 8) and 0xFFL).toInt(),
        (argb and 0xFFL).toInt(),
    )

    fun rgbToHex(r: Int, g: Int, b: Int): String =
        "#%02X%02X%02X".format(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))

    fun parseRgb(text: String?): Triple<Int, Int, Int>? {
        val parts = text?.trim()?.split(Regex("[,\\s]+"))?.filter { it.isNotEmpty() } ?: return null
        if (parts.size != 3) return null
        val vals = parts.map { it.toIntOrNull() ?: return null }
        if (vals.any { it !in 0..255 }) return null
        return Triple(vals[0], vals[1], vals[2])
    }

    fun relativeLuminance(argb: Long): Double {
        fun ch(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        val (r, g, b) = rgbOf(argb)
        return 0.2126 * ch(r) + 0.7152 * ch(g) + 0.0722 * ch(b)
    }

    fun contrastRatio(a: Long, b: Long): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        val hi = max(la, lb)
        val lo = min(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun ensureMinContrast(fg: Long, bg: Long, minRatio: Double): Long {
        if (contrastRatio(fg, bg) >= minRatio) return fg or 0xFF000000L
        val target = if (relativeLuminance(bg) < 0.5) 0xFFFFFFFFL else 0xFF0A0A0CL
        var candidate = fg or 0xFF000000L
        for (step in 1..12) {
            candidate = mix(candidate, target, step / 12f)
            if (contrastRatio(candidate, bg) >= minRatio) return candidate
        }
        return target
    }

    private fun mix(a: Long, b: Long, t: Float): Long {
        val clamped = t.coerceIn(0f, 1f)
        val (ar, ag, ab) = rgbOf(a)
        val (br, bg, bb) = rgbOf(b)
        val r = (ar + (br - ar) * clamped).toInt().coerceIn(0, 255)
        val g = (ag + (bg - ag) * clamped).toInt().coerceIn(0, 255)
        val bl = (ab + (bb - ab) * clamped).toInt().coerceIn(0, 255)
        return 0xFF000000L or (r.toLong() shl 16) or (g.toLong() shl 8) or bl.toLong()
    }

    fun Color.toHexString(): String = rgbToHex(
        (red * 255f).toInt(),
        (green * 255f).toInt(),
        (blue * 255f).toInt(),
    )

    val PRESET_SWATCHES: List<String> = listOf(
        "#FFFFFF", "#1ED760", "#38BDF8", "#A78BFA", "#F43F5E",
        "#F59E0B", "#14B8A6", "#FB7185", "#60A5FA", "#EAB308",
        "#0F172A", "#18181B", "#1F2937", "#312E81", "#14532D",
    )
}
