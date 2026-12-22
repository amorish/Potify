/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.audiobook

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudiobookRecapManagerTest {

    @Test
    fun testInactivityThresholdTriggering() {
        val now = 1_000_000_000_000L
        val threshold = 24 * 60 * 60 * 1000L // 24 hours

        // 25 hours ago -> should trigger
        val twentyFiveHoursAgo = now - (25 * 60 * 60 * 1000L)
        assertTrue(AudiobookRecapManager.shouldTriggerRecap(twentyFiveHoursAgo, now, threshold))

        // 10 hours ago -> should not trigger
        val tenHoursAgo = now - (10 * 60 * 60 * 1000L)
        assertFalse(AudiobookRecapManager.shouldTriggerRecap(tenHoursAgo, now, threshold))

        // Invalid timestamp -> should not trigger
        assertFalse(AudiobookRecapManager.shouldTriggerRecap(0L, now, threshold))
    }

    @Test
    fun testSpoilerFreePromptBoundaryEnforcement() {
        val summaries = listOf(
            AudiobookRecapManager.ChapterSummary(1, "Beginning", "Hero leaves home", 300_000L),
            AudiobookRecapManager.ChapterSummary(2, "The Journey", "Hero meets allies", 400_000L),
            AudiobookRecapManager.ChapterSummary(3, "The Plot Twist", "Hero is betrayed by villain", 500_000L) // Future chapter
        )

        // Resuming at Chapter 2: Chapter 3 summary MUST NOT appear in prompt
        val prompt = AudiobookRecapManager.buildSpoilerFreePrompt(
            bookTitle = "The Epic Tale",
            author = "Jane Doe",
            currentChapterIndex = 2,
            currentChapterTitle = "The Journey",
            historicalSummaries = summaries
        )

        assertTrue(prompt.contains("Chapter 1 (Beginning): Hero leaves home"))
        assertTrue(prompt.contains("Chapter 2 (The Journey): Hero meets allies"))
        assertFalse(prompt.contains("The Plot Twist"))
        assertFalse(prompt.contains("betrayed by villain"))
    }
}
