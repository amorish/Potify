/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.di

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmentLoopTest {
    @After
    fun reset() = SegmentLoop.clear()

    @Test
    fun cyclesStartEndAndClears() {
        assertFalse(SegmentLoop.isActiveFor("t1"))
        SegmentLoop.cycleAt("t1", 42_000L)
        assertTrue(SegmentLoop.hasStartFor("t1"))
        assertEquals("Set loop end (from 0:42)", SegmentLoop.labelFor("t1"))
        assertNull(SegmentLoop.seekBackIfNeeded("t1", 45_000L))

        SegmentLoop.cycleAt("t1", 78_000L)
        assertTrue(SegmentLoop.isActiveFor("t1"))
        assertNull(SegmentLoop.seekBackIfNeeded("t1", 77_999L))
        assertEquals(42_000L, SegmentLoop.seekBackIfNeeded("t1", 78_000L))
        assertNull(SegmentLoop.seekBackIfNeeded("other", 90_000L))

        SegmentLoop.cycleAt("t1", 50_000L)
        assertFalse(SegmentLoop.isActiveFor("t1"))
        assertFalse(SegmentLoop.hasStartFor("t1"))
    }

    @Test
    fun clearsTooShortSegment() {
        SegmentLoop.cycleAt("t1", 10_000L)
        SegmentLoop.cycleAt("t1", 10_500L)
        assertFalse(SegmentLoop.isActiveFor("t1"))
        assertFalse(SegmentLoop.hasStartFor("t1"))
    }
}
