package com.music.spotui.ui.vibes

import com.music.spotui.data.entity.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VibesBestPartTest {
    @Test
    fun parsesHeatMarkersInEitherKeyOrder() {
        val json = """
            {"markers":[
              {"startMillis":"0","durationMillis":"20000","intensityScoreNormalized":0.2},
              {"intensityScoreNormalized":0.4,"startMillis":"20000","durationMillis":"20000"},
              {"durationMillis":"20000","startMillis":"40000","intensityScoreNormalized":0.95},
              {"startMillis":"60000","durationMillis":"20000","intensityScoreNormalized":0.85},
              {"startMillis":"80000","durationMillis":"20000","intensityScoreNormalized":0.3}
            ]}
        """.trimIndent()
        val markers = VibesBestPart.parseHeatMarkers(json)
        assertEquals(5, markers.size)
        val picked = VibesBestPart.pickFromHeatmap(markers, durationMs = 180_000L, snippetMs = 28_000L)
        assertEquals(40_000L, picked)
    }

    @Test
    fun picksRepeatedChorusFromSyncedLyrics() {
        val lines = listOf(
            LyricLine(2_000L, "soft piano intro line here"),
            LyricLine(12_000L, "walking down the quiet avenue"),
            LyricLine(20_000L, "waiting for the summer rain"),
            LyricLine(38_000L, "we are golden in the midnight glow"),
            LyricLine(43_000L, "dancing underneath the city lights"),
            LyricLine(70_000L, "second verse takes a different turn"),
            LyricLine(92_000L, "we are golden in the midnight glow"),
            LyricLine(97_000L, "dancing underneath the city lights"),
        )
        val chorus = VibesBestPart.pickFromLyrics(lines, durationMs = 180_000L)
        assertEquals(38_000L, chorus)
    }

    @Test
    fun respectsPriorityAndShortPreviewAndSponsorSkip() {
        assertEquals(0L, VibesBestPart.chooseBestStartMs(durationMs = 30_000L, heatmapPeakMs = 12_000L))
        // Heatmap beats chorus.
        assertEquals(60_000L, VibesBestPart.chooseBestStartMs(durationMs = 200_000L, heatmapPeakMs = 60_000L, chorusStartMs = 42_000L))
        // Chorus beats fallback.
        assertEquals(42_000L, VibesBestPart.chooseBestStartMs(durationMs = 200_000L, heatmapPeakMs = null, chorusStartMs = 42_000L))
        // Skips sponsor/intro segment covering fallback (64_000 ms for 200 s track).
        assertEquals(
            80_000L,
            VibesBestPart.chooseBestStartMs(
                durationMs = 200_000L,
                skipRanges = listOf(SkipRange(50_000L, 80_000L)),
            ),
        )
        assertNull(VibesBestPart.pickFromHeatmap(emptyList(), durationMs = 200_000L))
        assertTrue(VibesBestPart.isLikelyShortPreviewUrl("https://p.scdn.co/mp3-preview/abc123"))
    }
}
