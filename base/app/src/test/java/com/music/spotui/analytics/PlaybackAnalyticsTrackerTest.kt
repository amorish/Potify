/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.analytics

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackAnalyticsTrackerTest {

    @Test
    fun testTimeOfDayBinning() {
        // Mock tracker without real DB for pure unit testing of binning logic
        val tracker = PlaybackAnalyticsTracker()

        assertEquals(AnalyticsDatabase.TimeOfDayBin.MORNING, tracker.getCurrentTimeOfDayBin(8))
        assertEquals(AnalyticsDatabase.TimeOfDayBin.AFTERNOON, tracker.getCurrentTimeOfDayBin(14))
        assertEquals(AnalyticsDatabase.TimeOfDayBin.EVENING, tracker.getCurrentTimeOfDayBin(19))
        assertEquals(AnalyticsDatabase.TimeOfDayBin.NIGHT, tracker.getCurrentTimeOfDayBin(23))
        assertEquals(AnalyticsDatabase.TimeOfDayBin.NIGHT, tracker.getCurrentTimeOfDayBin(2))
    }
}
