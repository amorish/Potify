/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.analytics

import java.util.Calendar

/**
 * Higher-level tracker mapping player events to contextual analytics signals and database persistence.
 */
class PlaybackAnalyticsTracker(private val database: AnalyticsDatabase? = null) {

    /** Determines current time-of-day bin based on local system clock. */
    fun getCurrentTimeOfDayBin(hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): AnalyticsDatabase.TimeOfDayBin {
        return when (hourOfDay) {
            in 5..11 -> AnalyticsDatabase.TimeOfDayBin.MORNING
            in 12..16 -> AnalyticsDatabase.TimeOfDayBin.AFTERNOON
            in 17..21 -> AnalyticsDatabase.TimeOfDayBin.EVENING
            else -> AnalyticsDatabase.TimeOfDayBin.NIGHT
        }
    }

    /** Tracks track playback start. */
    fun trackPlay(
        mediaId: String,
        mediaType: AnalyticsDatabase.MediaType,
        totalDurationMs: Long,
        deviceContext: String = "SPEAKER"
    ) {
        val event = AnalyticsDatabase.PlaybackEvent(
            mediaId = mediaId,
            mediaType = mediaType,
            actionType = AnalyticsDatabase.ActionType.PLAY,
            listenedDurationMs = 0L,
            totalDurationMs = totalDurationMs,
            timeOfDayBin = getCurrentTimeOfDayBin(),
            deviceContext = deviceContext
        )
        database?.logEvent(event)
    }

    /** Tracks track skip action. */
    fun trackSkip(
        mediaId: String,
        mediaType: AnalyticsDatabase.MediaType,
        listenedDurationMs: Long,
        totalDurationMs: Long,
        deviceContext: String = "SPEAKER"
    ) {
        val event = AnalyticsDatabase.PlaybackEvent(
            mediaId = mediaId,
            mediaType = mediaType,
            actionType = AnalyticsDatabase.ActionType.SKIP,
            listenedDurationMs = listenedDurationMs,
            totalDurationMs = totalDurationMs,
            timeOfDayBin = getCurrentTimeOfDayBin(),
            deviceContext = deviceContext
        )
        database?.logEvent(event)
        database?.updateAffinity(mediaId, isCompletion = false, isSkip = true, listenTimeMs = listenedDurationMs)
    }

    /** Tracks full track completion. */
    fun trackComplete(
        mediaId: String,
        mediaType: AnalyticsDatabase.MediaType,
        totalDurationMs: Long,
        deviceContext: String = "SPEAKER"
    ) {
        val event = AnalyticsDatabase.PlaybackEvent(
            mediaId = mediaId,
            mediaType = mediaType,
            actionType = AnalyticsDatabase.ActionType.COMPLETE,
            listenedDurationMs = totalDurationMs,
            totalDurationMs = totalDurationMs,
            timeOfDayBin = getCurrentTimeOfDayBin(),
            deviceContext = deviceContext
        )
        database?.logEvent(event)
        database?.updateAffinity(mediaId, isCompletion = true, isSkip = false, listenTimeMs = totalDurationMs)
    }
}
