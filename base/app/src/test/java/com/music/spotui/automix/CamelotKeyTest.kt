/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.automix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CamelotKeyTest {

    @Test
    fun parseValidCamelotKeys() {
        val key8A = CamelotKey.parse("8A")
        assertNotNull(key8A)
        assertEquals(8, key8A?.number)
        assertEquals('A', key8A?.letter)

        val key12B = CamelotKey.parse("12b")
        assertNotNull(key12B)
        assertEquals(12, key12B?.number)
        assertEquals('B', key12B?.letter)
    }

    @Test
    fun parseInvalidCamelotKeys() {
        assertNull(CamelotKey.parse(""))
        assertNull(CamelotKey.parse("0A"))
        assertNull(CamelotKey.parse("13B"))
        assertNull(CamelotKey.parse("8C"))
    }

    @Test
    fun pitchAndModeMapping() {
        // Pitch 9 (A), Mode 0 (Minor) -> 8A
        val aMinor = CamelotKey.fromPitchAndMode(9, 0)
        assertEquals(CamelotKey(8, 'A'), aMinor)

        // Pitch 0 (C), Mode 1 (Major) -> 8B
        val cMajor = CamelotKey.fromPitchAndMode(0, 1)
        assertEquals(CamelotKey(8, 'B'), cMajor)
    }

    @Test
    fun harmonicCompatibilityRules() {
        val key8A = CamelotKey(8, 'A')

        // Exact match
        assertTrue(key8A.isHarmonicallyCompatible(CamelotKey(8, 'A')))

        // Adjacent key on wheel (+1, -1)
        assertTrue(key8A.isHarmonicallyCompatible(CamelotKey(7, 'A')))
        assertTrue(key8A.isHarmonicallyCompatible(CamelotKey(9, 'A')))

        // Wrap around boundary (12A <-> 1A)
        val key12A = CamelotKey(12, 'A')
        assertTrue(key12A.isHarmonicallyCompatible(CamelotKey(1, 'A')))

        // Relative Major/Minor (same number, opposite letter)
        assertTrue(key8A.isHarmonicallyCompatible(CamelotKey(8, 'B')))

        // Incompatible keys
        assertFalse(key8A.isHarmonicallyCompatible(CamelotKey(5, 'A')))
        assertFalse(key8A.isHarmonicallyCompatible(CamelotKey(3, 'B')))
    }

    @Test
    fun compatibilityScores() {
        val key8A = CamelotKey(8, 'A')
        assertEquals(1.0f, key8A.compatibilityScore(CamelotKey(8, 'A')), 0.01f)
        assertEquals(0.90f, key8A.compatibilityScore(CamelotKey(9, 'A')), 0.01f)
        assertEquals(0.85f, key8A.compatibilityScore(CamelotKey(8, 'B')), 0.01f)
        assertEquals(0.40f, key8A.compatibilityScore(CamelotKey(2, 'B')), 0.01f)
    }
}
