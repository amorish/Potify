/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.automix

import kotlin.math.abs

/**
 * Camelot Wheel system representation for musical key harmonic matching during Automix transitions.
 * Values range from 1A..12A (Minor keys) and 1B..12B (Major keys).
 */
data class CamelotKey(
    val number: Int, // 1..12
    val letter: Char // 'A' (Minor) or 'B' (Major)
) {
    init {
        require(number in 1..12) { "Camelot number must be between 1 and 12, got $number" }
        require(letter == 'A' || letter == 'B') { "Camelot letter must be 'A' or 'B', got $letter" }
    }

    /**
     * Checks if this key is harmonically compatible with [other] according to Camelot Wheel rules:
     * 1. Exact match (same number and letter)
     * 2. Adjacent key on the wheel (+1 or -1 number, same letter)
     * 3. Relative Major/Minor key (same number, opposite letter)
     */
    fun isHarmonicallyCompatible(other: CamelotKey): Boolean {
        if (this == other) return true
        if (this.number == other.number && this.letter != other.letter) return true
        if (this.letter == other.letter) {
            val diff = abs(this.number - other.number)
            if (diff == 1 || diff == 11) return true
        }
        return false
    }

    /**
     * Returns a compatibility score between 0.0 and 1.0.
     */
    fun compatibilityScore(other: CamelotKey): Float {
        if (this == other) return 1.0f
        if (this.number == other.number && this.letter != other.letter) return 0.85f
        if (this.letter == other.letter) {
            val diff = abs(this.number - other.number)
            if (diff == 1 || diff == 11) return 0.90f
        }
        return 0.40f
    }

    override fun toString(): String = "$number$letter"

    companion object {
        private val PITCH_TO_CAMELOT_MINOR = mapOf(
            0 to CamelotKey(5, 'A'),  // C minor -> 5A
            1 to CamelotKey(12, 'A'), // C# minor -> 12A
            2 to CamelotKey(7, 'A'),  // D minor -> 7A
            3 to CamelotKey(2, 'A'),  // D# minor -> 2A
            4 to CamelotKey(9, 'A'),  // E minor -> 9A
            5 to CamelotKey(4, 'A'),  // F minor -> 4A
            6 to CamelotKey(11, 'A'), // F# minor -> 11A
            7 to CamelotKey(6, 'A'),  // G minor -> 6A
            8 to CamelotKey(1, 'A'),  // G# minor -> 1A
            9 to CamelotKey(8, 'A'),  // A minor -> 8A
            10 to CamelotKey(3, 'A'), // A# minor -> 3A
            11 to CamelotKey(10, 'A') // B minor -> 10A
        )

        private val PITCH_TO_CAMELOT_MAJOR = mapOf(
            0 to CamelotKey(8, 'B'),  // C major -> 8B
            1 to CamelotKey(3, 'B'),  // C# major -> 3B
            2 to CamelotKey(10, 'B'), // D major -> 10B
            3 to CamelotKey(5, 'B'),  // D# major -> 5B
            4 to CamelotKey(12, 'B'), // E major -> 12B
            5 to CamelotKey(7, 'B'),  // F major -> 7B
            6 to CamelotKey(2, 'B'),  // F# major -> 2B
            7 to CamelotKey(9, 'B'),  // G major -> 9B
            8 to CamelotKey(4, 'B'),  // G# major -> 4B
            9 to CamelotKey(11, 'B'), // A major -> 11B
            10 to CamelotKey(6, 'B'), // A# major -> 6B
            11 to CamelotKey(1, 'B')  // B major -> 1B
        )

        fun parse(value: String): CamelotKey? {
            val trimmed = value.trim().uppercase()
            if (trimmed.length < 2) return null
            val letter = trimmed.last()
            if (letter != 'A' && letter != 'B') return null
            val number = trimmed.dropLast(1).toIntOrNull() ?: return null
            return if (number in 1..12) CamelotKey(number, letter) else null
        }

        fun fromPitchAndMode(pitchClass: Int, mode: Int): CamelotKey? {
            val normalizedPitch = ((pitchClass % 12) + 12) % 12
            return if (mode == 1) {
                PITCH_TO_CAMELOT_MAJOR[normalizedPitch]
            } else {
                PITCH_TO_CAMELOT_MINOR[normalizedPitch]
            }
        }
    }
}
