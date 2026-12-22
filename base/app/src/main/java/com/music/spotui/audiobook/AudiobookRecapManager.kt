/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.audiobook

/**
 * Manages contextual audiobook recap triggers and constructs spoiler-free prompt payloads
 * for AI synthesis when resuming listening sessions after a pause.
 */
object AudiobookRecapManager {
    /** Default threshold of inactivity before triggering a recap (24 hours). */
    const val DEFAULT_INACTIVITY_THRESHOLD_MS: Long = 24 * 60 * 60 * 1000L

    data class ChapterSummary(
        val chapterIndex: Int,
        val title: String,
        val summaryText: String,
        val durationMs: Long
    )

    /**
     * Determines whether a catch-up recap should be offered or pre-rolled based on
     * elapsed inactivity time since the user's last session.
     */
    fun shouldTriggerRecap(
        lastPlayedTimestampMs: Long,
        currentTimestampMs: Long = System.currentTimeMillis(),
        thresholdMs: Long = DEFAULT_INACTIVITY_THRESHOLD_MS
    ): Boolean {
        if (lastPlayedTimestampMs <= 0L) return false
        val elapsed = currentTimestampMs - lastPlayedTimestampMs
        return elapsed >= thresholdMs
    }

    /**
     * Constructs a spoiler-free prompt targeting an LLM / ML Kit GenAI model to generate
     * a 60-90 second narrative recap script.
     *
     * Strict Guardrail: Only includes historical chapter summaries whose index is less than
     * or equal to [currentChapterIndex].
     */
    fun buildSpoilerFreePrompt(
        bookTitle: String,
        author: String,
        currentChapterIndex: Int,
        currentChapterTitle: String,
        historicalSummaries: List<ChapterSummary>
    ): String {
        // Enforce spoiler-free boundary: filter out future chapters
        val validSummaries = historicalSummaries
            .filter { it.chapterIndex <= currentChapterIndex }
            .sortedBy { it.chapterIndex }

        val contextText = if (validSummaries.isEmpty()) {
            "No prior chapter summaries available."
        } else {
            validSummaries.joinToString("\n") { summary ->
                "- Chapter ${summary.chapterIndex} (${summary.title}): ${summary.summaryText}"
            }
        }

        return """
            You are an expert literary narrator providing a quick, engaging recap for a listener resuming an audiobook.
            
            BOOK INFO:
            - Title: $bookTitle
            - Author: $author
            - Current Position: Chapter $currentChapterIndex ($currentChapterTitle)
            
            HISTORICAL CHAPTER CONTEXT (strictly prior to current position):
            $contextText
            
            INSTRUCTIONS:
            1. SPOILER FREE GUARANTEE: Summarize ONLY events that occurred prior to Chapter $currentChapterIndex.
            2. DURATION & CONCISENESS: Limit the script to 120-180 words (approx 60-90 seconds spoken).
            3. TONE & STYLE: Conversational, immersive narration ("When we last left off...", "Recall that...").
            4. FORMATTING: Plain spoken text only. No markdown formatting, stage directions, or special characters.
        """.trimIndent()
    }
}
