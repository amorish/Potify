package com.music.spotui.data.preferences

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AudioauraThemePrefTest {

    @Test
    fun parsesHexAndRgbInputsCleanly() {
        assertEquals("#AABBCC", AudioauraThemePref.normalizeHex("#abc"))
        assertEquals("#38BDF8", AudioauraThemePref.normalizeHex("38bdf8"))
        assertNull(AudioauraThemePref.normalizeHex("#zzzzzz"))
        assertNull(AudioauraThemePref.normalizeHex("12"))
        assertEquals(Triple(255, 128, 0), AudioauraThemePref.parseRgb("255, 128, 0"))
        assertEquals(Triple(10, 20, 30), AudioauraThemePref.parseRgb("10 20 30"))
        assertNull(AudioauraThemePref.parseRgb("300, 0, 0"))
        assertNull(AudioauraThemePref.parseRgb("bad input"))
    }

    @Test
    fun generatesContrastSafeLightAndDarkPalettes() {
        val dark = AudioauraThemePref.generatePalette(listOf(0xFF001122L, 0xFF112233L, 0xFF123456L), dark = true)
        assertFalse(dark.isLight)
        assertTrue(AudioauraThemePref.contrastRatio(dark.text, dark.background) >= 7.0)
        assertTrue(AudioauraThemePref.contrastRatio(dark.muted, dark.background) >= 4.5)

        val light = AudioauraThemePref.generatePalette(listOf(0xFFE0E7FFL, 0xFFF5F5F5L, 0xFFFFEE00L), dark = false)
        assertTrue(light.isLight)
        assertTrue(AudioauraThemePref.contrastRatio(light.text, light.background) >= 7.0)
        assertTrue(AudioauraThemePref.contrastRatio(light.muted, light.background) >= 4.5)
    }

    @Test
    fun defaultsToTidalDarkAndPersistsAllThemePreferences() {
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences("audioaura_theme_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        AudioauraThemePref.init(ctx)
        assertEquals(AudioauraThemePref.Mode.TIDAL_DARK, AudioauraThemePref.mode)
        assertTrue(AudioauraThemePref.darkMode)

        AudioauraThemePref.setMode(ctx, AudioauraThemePref.Mode.CUSTOM)
        AudioauraThemePref.setDarkMode(ctx, false)
        AudioauraThemePref.setGlassTint(ctx, 0.55f)
        AudioauraThemePref.setBehindVideoScrimDim(ctx, 0.72f)
        AudioauraThemePref.setCustomColorCount(ctx, 3)
        assertTrue(AudioauraThemePref.setCustomColorHex(ctx, 0, "#38bdf8"))
        assertTrue(AudioauraThemePref.setCustomColorRgb(ctx, 1, 15, 23, 42))

        AudioauraThemePref.init(ctx)
        assertEquals(AudioauraThemePref.Mode.CUSTOM, AudioauraThemePref.mode)
        assertFalse(AudioauraThemePref.darkMode)
        assertEquals(0.55f, AudioauraThemePref.glassTint, 0.001f)
        assertEquals(0.72f, AudioauraThemePref.behindVideoScrimDim, 0.001f)
        assertEquals(3, AudioauraThemePref.customColorCount)
        assertEquals("#38BDF8", AudioauraThemePref.customHexColors[0])
        assertEquals("#0F172A", AudioauraThemePref.customHexColors[1])
    }

    @Test
    fun supportsThreeWayPolarityAndNamedPresets() {
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences("audioaura_theme_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        AudioauraThemePref.init(ctx)

        AudioauraThemePref.setPolarity(ctx, AudioauraThemePref.Polarity.AMOLED_DARK)
        assertEquals(AudioauraThemePref.Polarity.AMOLED_DARK, AudioauraThemePref.polarity)
        assertTrue(AudioauraThemePref.darkMode)

        AudioauraThemePref.setPolarity(ctx, AudioauraThemePref.Polarity.LIGHT)
        assertEquals(AudioauraThemePref.Polarity.LIGHT, AudioauraThemePref.polarity)
        assertFalse(AudioauraThemePref.darkMode)

        AudioauraThemePref.applyPreset(ctx, AudioauraThemePref.PRESET_SPOTIFY_DARK)
        assertEquals(3, AudioauraThemePref.customColorCount)
        assertEquals("#1ED760", AudioauraThemePref.customHexColors[0])
        assertEquals("#181818", AudioauraThemePref.customHexColors[1])
        assertEquals("#53E88B", AudioauraThemePref.customHexColors[2])

        val spotifyTokens = AudioauraThemePref.generatePalette(
            AudioauraThemePref.PRESET_SPOTIFY_DARK.mapNotNull(AudioauraThemePref::parseHexArgb),
            dark = true,
        )
        assertTrue(AudioauraThemePref.contrastRatio(spotifyTokens.text, spotifyTokens.background) >= 7.0)
        assertTrue(AudioauraThemePref.contrastRatio(spotifyTokens.muted, spotifyTokens.background) >= 4.5)
    }
}
