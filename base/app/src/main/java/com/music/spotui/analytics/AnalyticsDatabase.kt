/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.analytics

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.UUID

/**
 * SQLite Database Helper managing cross-source playback events, affinity scoring,
 * and contextual telemetry across Music and Audiobook listening.
 */
class AnalyticsDatabase(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DATABASE_NAME,
    null,
    DATABASE_VERSION
) {

    enum class MediaType { MUSIC, AUDIOBOOK }
    enum class ActionType { PLAY, PAUSE, SKIP, SEEK, COMPLETE, SNOOZE }
    enum class TimeOfDayBin { MORNING, AFTERNOON, EVENING, NIGHT }

    data class PlaybackEvent(
        val eventId: String = UUID.randomUUID().toString(),
        val mediaId: String,
        val mediaType: MediaType,
        val actionType: ActionType,
        val listenedDurationMs: Long,
        val totalDurationMs: Long,
        val timeOfDayBin: TimeOfDayBin,
        val deviceContext: String,
        val timestamp: Long = System.currentTimeMillis()
    )

    data class TrackAffinity(
        val mediaId: String,
        val playCount: Int,
        val skipCount: Int,
        val totalListenTimeMs: Long,
        val lastPlayedTimestamp: Long,
        val affinityScore: Float,
        val isLiked: Boolean = false,
        val isSnoozed: Boolean = false
    )

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS playback_events (
                event_id TEXT PRIMARY KEY NOT NULL,
                media_id TEXT NOT NULL,
                media_type TEXT NOT NULL,
                action_type TEXT NOT NULL,
                listened_duration_ms INTEGER NOT NULL,
                total_duration_ms INTEGER NOT NULL,
                time_of_day_bin TEXT NOT NULL,
                device_context TEXT NOT NULL,
                timestamp INTEGER NOT NULL
            );
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS track_affinity_stats (
                media_id TEXT PRIMARY KEY NOT NULL,
                play_count INTEGER NOT NULL DEFAULT 0,
                skip_count INTEGER NOT NULL DEFAULT 0,
                total_listen_time_ms INTEGER NOT NULL DEFAULT 0,
                last_played_timestamp INTEGER NOT NULL,
                affinity_score REAL NOT NULL DEFAULT 0.5,
                is_liked INTEGER NOT NULL DEFAULT 0,
                is_snoozed INTEGER NOT NULL DEFAULT 0
            );
            """.trimIndent()
        )

        db.execSQL("CREATE INDEX IF NOT EXISTS idx_events_media_id ON playback_events(media_id);")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_events_timestamp ON playback_events(timestamp);")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS playback_events")
        db.execSQL("DROP TABLE IF EXISTS track_affinity_stats")
        onCreate(db)
    }

    /** Logs a new playback event into the database. */
    fun logEvent(event: PlaybackEvent) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("event_id", event.eventId)
            put("media_id", event.mediaId)
            put("media_type", event.mediaType.name)
            put("action_type", event.actionType.name)
            put("listened_duration_ms", event.listenedDurationMs)
            put("total_duration_ms", event.totalDurationMs)
            put("time_of_day_bin", event.timeOfDayBin.name)
            put("device_context", event.deviceContext)
            put("timestamp", event.timestamp)
        }
        db.insert("playback_events", null, values)
    }

    /** Updates or inserts track affinity statistics and recalculates affinity score. */
    fun updateAffinity(mediaId: String, isCompletion: Boolean, isSkip: Boolean, listenTimeMs: Long) {
        val db = writableDatabase
        val existing = getAffinity(mediaId)
        val now = System.currentTimeMillis()

        val newPlayCount = (existing?.playCount ?: 0) + (if (isCompletion) 1 else 0)
        val newSkipCount = (existing?.skipCount ?: 0) + (if (isSkip) 1 else 0)
        val newTotalListenTime = (existing?.totalListenTimeMs ?: 0L) + listenTimeMs

        // Calculate affinity score (completion ratio vs skips)
        val totalInteractions = (newPlayCount + newSkipCount).coerceAtLeast(1)
        val score = (newPlayCount.toFloat() / totalInteractions.toFloat()).coerceIn(0.0f, 1.0f)

        val values = ContentValues().apply {
            put("media_id", mediaId)
            put("play_count", newPlayCount)
            put("skip_count", newSkipCount)
            put("total_listen_time_ms", newTotalListenTime)
            put("last_played_timestamp", now)
            put("affinity_score", score)
            put("is_liked", if (existing?.isLiked == true) 1 else 0)
            put("is_snoozed", if (existing?.isSnoozed == true) 1 else 0)
        }

        db.insertWithOnConflict("track_affinity_stats", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Retrieves affinity stats for a given media ID. */
    fun getAffinity(mediaId: String): TrackAffinity? {
        val db = readableDatabase
        val cursor = db.query(
            "track_affinity_stats",
            null,
            "media_id = ?",
            arrayOf(mediaId),
            null, null, null
        )

        return cursor.use { c ->
            if (c.moveToFirst()) {
                TrackAffinity(
                    mediaId = c.getString(c.getColumnIndexOrThrow("media_id")),
                    playCount = c.getInt(c.getColumnIndexOrThrow("play_count")),
                    skipCount = c.getInt(c.getColumnIndexOrThrow("skip_count")),
                    totalListenTimeMs = c.getLong(c.getColumnIndexOrThrow("total_listen_time_ms")),
                    lastPlayedTimestamp = c.getLong(c.getColumnIndexOrThrow("last_played_timestamp")),
                    affinityScore = c.getFloat(c.getColumnIndexOrThrow("affinity_score")),
                    isLiked = c.getInt(c.getColumnIndexOrThrow("is_liked")) == 1,
                    isSnoozed = c.getInt(c.getColumnIndexOrThrow("is_snoozed")) == 1
                )
            } else null
        }
    }

    /** Fetches the N most recent playback events. */
    fun getRecentEvents(limit: Int = 20): List<PlaybackEvent> {
        val db = readableDatabase
        val cursor = db.query(
            "playback_events",
            null, null, null, null, null,
            "timestamp DESC",
            limit.toString()
        )

        val list = mutableListOf<PlaybackEvent>()
        cursor.use { c ->
            while (c.moveToNext()) {
                list.add(
                    PlaybackEvent(
                        eventId = c.getString(c.getColumnIndexOrThrow("event_id")),
                        mediaId = c.getString(c.getColumnIndexOrThrow("media_id")),
                        mediaType = MediaType.valueOf(c.getString(c.getColumnIndexOrThrow("media_type"))),
                        actionType = ActionType.valueOf(c.getString(c.getColumnIndexOrThrow("action_type"))),
                        listenedDurationMs = c.getLong(c.getColumnIndexOrThrow("listened_duration_ms")),
                        totalDurationMs = c.getLong(c.getColumnIndexOrThrow("total_duration_ms")),
                        timeOfDayBin = TimeOfDayBin.valueOf(c.getString(c.getColumnIndexOrThrow("time_of_day_bin"))),
                        deviceContext = c.getString(c.getColumnIndexOrThrow("device_context")),
                        timestamp = c.getLong(c.getColumnIndexOrThrow("timestamp"))
                    )
                )
            }
        }
        return list
    }

    companion object {
        private const val DATABASE_NAME = "app_analytics.db"
        private const val DATABASE_VERSION = 1
    }
}
