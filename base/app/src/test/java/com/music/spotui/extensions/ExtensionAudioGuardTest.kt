package com.music.spotui.extensions

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionAudioGuardTest {
    @Test
    fun acceptsMatchingAndCloseMasterDurations() {
        assertTrue(ExtensionAudioGuard.isDurationPlausible(expectedMs = 210_000L, announcedMs = 210_000L))
        assertTrue(ExtensionAudioGuard.isDurationPlausible(expectedMs = 210_000L, announcedMs = 200_000L))
        assertTrue(ExtensionAudioGuard.isDurationPlausible(expectedMs = 210_000L, announcedMs = 225_000L))
        assertTrue(ExtensionAudioGuard.isDurationPlausible(expectedMs = 210_000L, announcedMs = null))
        assertTrue(ExtensionAudioGuard.isDurationPlausible(expectedMs = 210_000L, announcedMs = 0L))
        assertTrue(ExtensionAudioGuard.isDurationPlausible(expectedMs = 25_000L, announcedMs = 20_000L))
    }

    @Test
    fun rejectsPreviewsAndSpedUpOrExtendedMismatches() {
        assertFalse(ExtensionAudioGuard.isDurationPlausible(expectedMs = 210_000L, announcedMs = 30_000L))
        assertFalse(ExtensionAudioGuard.isDurationPlausible(expectedMs = 210_000L, announcedMs = 155_000L))
        assertFalse(ExtensionAudioGuard.isDurationPlausible(expectedMs = 210_000L, announcedMs = 340_000L))
        assertEquals(1_200L, HookDispatch.AUDIO_RACE_GRACE_MS)
        assertEquals(250L, HookDispatch.DEGRADED_RACE_GRACE_MS)
    }

    @Test
    fun scorePrefersExactDurationAndRecordingIdOverLooseTopSource() {
        val looseTop = ExtensionAudioGuard.scoreStream(
            expectedDurationMs = 210_000L,
            announcedDurationMs = 224_000L,
            codec = "flac",
            mimeType = "audio/flac",
            sourceLabel = null,
            bitDepth = 16,
            sampleRate = 44_100,
            hasRecordingId = false,
            priorityIndex = 0,
            candidateCount = 3,
        )
        val exactLower = ExtensionAudioGuard.scoreStream(
            expectedDurationMs = 210_000L,
            announcedDurationMs = 210_400L,
            codec = "flac",
            mimeType = "audio/flac",
            sourceLabel = null,
            bitDepth = 16,
            sampleRate = 44_100,
            hasRecordingId = true,
            priorityIndex = 2,
            candidateCount = 3,
        )
        assertTrue("Expected exact lower match ($exactLower) > loose top ($looseTop)", exactLower > looseTop)
    }

    @Test
    fun providerHealthTrackerShrinksGraceAfterRepeatedIssuesAndRecovers() {
        val tracker = ProviderHealthTracker()
        assertEquals(1_200L, tracker.effectiveGraceMs(listOf("flac")))
        tracker.recordIssue("flac")
        assertEquals(1_200L, tracker.effectiveGraceMs(listOf("flac")))
        tracker.recordIssue("flac")
        assertTrue(tracker.isDegraded("flac"))
        assertEquals(250L, tracker.effectiveGraceMs(listOf("flac")))
        tracker.recordSuccess("flac", latencyMs = 420L)
        assertFalse(tracker.isDegraded("flac"))
        assertEquals(1_200L, tracker.effectiveGraceMs(listOf("flac")))
    }

    @Test
    fun audioSourceRankedUsesShortGraceForDegradedSourceAndFavorsAccurateHit() = runTest {
        val tracker = ProviderHealthTracker()
        tracker.recordIssue("slow")
        tracker.recordIssue("slow")

        val raced = HookDispatch.audioSourceRanked(
            candidates = listOf("slow", "fast"),
            graceMsFor = tracker::effectiveGraceMs,
            score = { _, s -> if (s == "fast") 80 else 90 },
            isExactTopMatch = { true },
        ) { c ->
            if (c == "slow") { delay(700L); "slow" } else { delay(10L); "fast" }
        }
        assertEquals("fast" to "fast", raced)

        // When top source returns a loose match, wait briefly so a much tighter lower match wins.
        val accurate = HookDispatch.audioSourceRanked(
            candidates = listOf("loose", "exact"),
            graceMsFor = { 600L },
            score = { _, s -> if (s == "exact") 96 else 44 },
            isExactTopMatch = { it == "exact" },
        ) { c ->
            if (c == "loose") { delay(10L); "loose" } else { delay(150L); "exact" }
        }
        assertEquals("exact" to "exact", accurate)
    }

    @Test
    fun shouldDeferLyricsOnlyForExtensionsProvidingActiveAudio() {
        assertTrue(HookDispatch.shouldDeferLyrics(providesAudio = true, audioActive = true))
        assertFalse(HookDispatch.shouldDeferLyrics(providesAudio = false, audioActive = true))
        assertFalse(HookDispatch.shouldDeferLyrics(providesAudio = true, audioActive = false))
        assertFalse(HookDispatch.shouldDeferLyrics(providesAudio = false, audioActive = false))
    }
}
