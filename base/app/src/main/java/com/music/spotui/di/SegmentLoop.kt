/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.di

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Repeats a chosen segment (start -> end) of the currently playing track until cleared
 * or the track changes.
 */
object SegmentLoop {
    private const val MIN_SPAN_MS = 1_500L

    var trackId by mutableStateOf("")
        private set
    var startMs by mutableLongStateOf(-1L)
        private set
    var endMs by mutableLongStateOf(-1L)
        private set

    fun isActiveFor(id: String): Boolean = id.isNotBlank() && trackId == id && startMs >= 0L && endMs > startMs

    fun hasStartFor(id: String): Boolean = id.isNotBlank() && trackId == id && startMs >= 0L && endMs < 0L

    fun labelFor(id: String): String = when {
        isActiveFor(id) -> "Looping ${clock(startMs)}–${clock(endMs)} · Clear"
        hasStartFor(id) -> "Set loop end (from ${clock(startMs)})"
        else -> "Loop segment"
    }

    /** Cycles: unset -> mark start -> mark end -> clear. */
    fun cycleAt(id: String, positionMs: Long): String {
        val pos = positionMs.coerceAtLeast(0L)
        if (id.isBlank()) return ""
        return when {
            trackId != id || startMs < 0L -> {
                trackId = id; startMs = pos; endMs = -1L
                "Loop start set at ${clock(pos)}"
            }
            endMs < 0L -> {
                if (pos >= startMs + MIN_SPAN_MS) {
                    endMs = pos
                    "Looping ${clock(startMs)}–${clock(pos)}"
                } else {
                    clear()
                    "Segment too short — loop cleared"
                }
            }
            else -> {
                clear()
                "Segment loop cleared"
            }
        }
    }

    fun clear() {
        trackId = ""
        startMs = -1L
        endMs = -1L
    }

    /** Returns the seek target when playback crosses [endMs], or null otherwise. */
    fun seekBackIfNeeded(id: String, positionMs: Long): Long? {
        if (!isActiveFor(id)) return null
        return if (positionMs >= endMs) startMs else null
    }

    internal fun clock(ms: Long): String {
        val totalSec = (ms / 1_000L).coerceAtLeast(0L)
        return "%d:%02d".format(totalSec / 60L, totalSec % 60L)
    }
}
