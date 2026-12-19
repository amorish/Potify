/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.data

import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset

/**
 * Pure watermark + dedupe state machine for upload / new-release / new-episode notifications.
 *
 * Guarantees:
 * - Silent baseline seed on first run, re-enable, account switch, or newly seen source/show.
 * - Per-source `(lastSeenItemId, lastSeenPublishedAtMs)` watermark plus bounded already-notified ID set.
 * - Strict `publishedAtMs > lastSeenPublishedAtMs` gate to prevent backlog storms & clock-skew bursts.
 * - Collapses bursts larger than [MAX_INDIVIDUAL_PER_POLL] into a single summary notification.
 */
internal object UploadNotificationTracker {
    const val MAX_INDIVIDUAL_PER_POLL = 3
    const val MAX_NOTIFIED_IDS = 400
    const val CLOCK_SKEW_GRACE_MS = 2 * 60_000L

    data class UploadItem(
        val id: String,
        val sourceId: String,
        val sourceName: String,
        val title: String,
        val publishedAtMs: Long?,
        val kind: Kind = Kind.ALBUM,
    ) {
        enum class Kind { ALBUM, EPISODE }
    }

    data class SourceWatermark(
        val lastSeenItemId: String,
        val lastSeenPublishedAtMs: Long,
    )

    data class TrackerState(
        val accountKey: String = "",
        val seeded: Boolean = false,
        val watermarks: Map<String, SourceWatermark> = emptyMap(),
        val notifiedIds: List<String> = emptyList(),
    )

    sealed class NotificationBatch {
        data object None : NotificationBatch()
        data class Individual(val items: List<UploadItem>) : NotificationBatch()
        data class Summary(val totalCount: Int, val items: List<UploadItem>) : NotificationBatch()
    }

    data class EvaluationResult(
        val nextState: TrackerState,
        val batch: NotificationBatch,
        val baselineSeeded: Boolean,
        val suppressedDuplicates: Int,
        val suppressedBacklog: Int,
    )

    fun parsePublishedAtMs(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        return runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { Instant.parse(iso).toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDate.parse(iso.take(10)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
    }

    fun evaluate(
        state: TrackerState,
        accountKey: String,
        feed: List<UploadItem>,
        nowMs: Long,
        reseed: Boolean = false,
    ): EvaluationResult {
        val cleanFeed = feed.filter { it.id.isNotBlank() && it.sourceId.isNotBlank() }.distinctBy { it.id }
        val skewCapMs = nowMs + CLOCK_SKEW_GRACE_MS

        if (!state.seeded || reseed || state.accountKey != accountKey) {
            val seededWatermarks = LinkedHashMap<String, SourceWatermark>()
            for (item in cleanFeed) {
                val effectiveTs = clampTimestamp(item.publishedAtMs, skewCapMs)
                val existing = seededWatermarks[item.sourceId]
                if (existing == null || effectiveTs > existing.lastSeenPublishedAtMs) {
                    seededWatermarks[item.sourceId] = SourceWatermark(
                        lastSeenItemId = item.id,
                        lastSeenPublishedAtMs = effectiveTs,
                    )
                }
            }
            return EvaluationResult(
                nextState = TrackerState(
                    accountKey = accountKey,
                    seeded = true,
                    watermarks = seededWatermarks,
                    notifiedIds = cleanFeed.map { it.id }.take(MAX_NOTIFIED_IDS),
                ),
                batch = NotificationBatch.None,
                baselineSeeded = true,
                suppressedDuplicates = 0,
                suppressedBacklog = cleanFeed.size,
            )
        }

        val updatedWatermarks = LinkedHashMap(state.watermarks)
        val notifiedSet = state.notifiedIds.toHashSet()
        val newlySeenSourceIds = LinkedHashSet<String>()
        val fresh = ArrayList<UploadItem>()
        var duplicates = 0
        var backlog = 0

        // First identify any source appearing for the first time (newly followed show/artist):
        // seed it silently so its existing backlog never triggers a storm.
        val grouped = cleanFeed.groupBy { it.sourceId }
        for ((sourceId, items) in grouped) {
            if (sourceId !in updatedWatermarks) {
                newlySeenSourceIds += sourceId
                var newestItem = items.first()
                var newestTs = clampTimestamp(newestItem.publishedAtMs, skewCapMs)
                for (candidate in items.drop(1)) {
                    val ts = clampTimestamp(candidate.publishedAtMs, skewCapMs)
                    if (ts > newestTs) {
                        newestTs = ts
                        newestItem = candidate
                    }
                }
                updatedWatermarks[sourceId] = SourceWatermark(newestItem.id, newestTs)
                backlog += items.size
                continue
            }

            val wm = updatedWatermarks.getValue(sourceId)
            var nextWm = wm
            for (item in items) {
                if (item.id in notifiedSet || item.id == wm.lastSeenItemId) {
                    duplicates++
                    continue
                }
                val itemTs = item.publishedAtMs?.let { clampTimestamp(it, skewCapMs) }
                val isAfterWatermark = when {
                    itemTs != null && wm.lastSeenPublishedAtMs > 0L -> itemTs > wm.lastSeenPublishedAtMs
                    else -> true
                }
                if (!isAfterWatermark) {
                    backlog++
                    continue
                }
                fresh += item
                if (itemTs != null && itemTs > nextWm.lastSeenPublishedAtMs) {
                    nextWm = SourceWatermark(item.id, itemTs)
                } else if (nextWm.lastSeenPublishedAtMs == 0L) {
                    nextWm = SourceWatermark(item.id, 0L)
                }
            }
            updatedWatermarks[sourceId] = nextWm
        }

        val mergedNotified = (cleanFeed.map { it.id } + state.notifiedIds)
            .distinct()
            .take(MAX_NOTIFIED_IDS)

        val batch = when {
            fresh.isEmpty() -> NotificationBatch.None
            fresh.size <= MAX_INDIVIDUAL_PER_POLL -> NotificationBatch.Individual(fresh)
            else -> NotificationBatch.Summary(fresh.size, fresh)
        }

        return EvaluationResult(
            nextState = TrackerState(
                accountKey = accountKey,
                seeded = true,
                watermarks = updatedWatermarks,
                notifiedIds = mergedNotified,
            ),
            batch = batch,
            baselineSeeded = false,
            suppressedDuplicates = duplicates,
            suppressedBacklog = backlog,
        )
    }

    private fun clampTimestamp(publishedAtMs: Long?, skewCapMs: Long): Long =
        (publishedAtMs ?: 0L).coerceIn(0L, skewCapMs.coerceAtLeast(0L))
}
