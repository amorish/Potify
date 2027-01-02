/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.ui.screens

import com.music.spotui.data.entity.LyricLine
import com.music.spotui.data.entity.LyricWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstrumentalGapTest {
    @Test
    fun detectsIntroGap() {
        val lines = listOf(LyricLine(8_000L, "Hello"))
        assertEquals(0L to 8_000L, instrumentalGapWindow(lines, -1, 3_000L))
        assertNull(instrumentalGapWindow(listOf(LyricLine(2_000L, "Hi")), -1, 1_000L))
    }

    @Test
    fun detectsPlaceholderAndWordAndLineTimedMiddleGaps() {
        val placeholder = listOf(LyricLine(0L, "First"), LyricLine(4_000L, "♪"), LyricLine(12_000L, "Next"))
        assertEquals(4_000L to 12_000L, instrumentalGapWindow(placeholder, 1, 7_000L))

        val wordTimed = listOf(
            LyricLine(0L, "Hi", words = listOf(LyricWord(startMs = 0L, text = "Hi", endMs = 1_000L))),
            LyricLine(10_000L, "Again"),
        )
        assertEquals(1_300L to 10_000L, instrumentalGapWindow(wordTimed, 0, 5_000L))
        assertNull(instrumentalGapWindow(wordTimed, 0, 900L))

        val lineTimedSolo = listOf(LyricLine(0L, "Short line"), LyricLine(15_000L, "Verse two"))
        assertEquals(2_200L to 15_000L, instrumentalGapWindow(lineTimedSolo, 0, 8_000L))
        // After the last line: no dots (avoid showing during trailing silence/outro).
        assertNull(instrumentalGapWindow(lineTimedSolo, 1, 18_000L))
    }
}
