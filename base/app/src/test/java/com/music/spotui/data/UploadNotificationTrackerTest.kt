/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.data

import com.music.spotui.data.UploadNotificationTracker.NotificationBatch
import com.music.spotui.data.UploadNotificationTracker.TrackerState
import com.music.spotui.data.UploadNotificationTracker.UploadItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UploadNotificationTrackerTest {
    private val t0 = 1_765_000_000_000L

    private fun item(
        id: String,
        sourceId: String,
        publishedAtMs: Long?,
        title: String = "Upload $id",
        kind: UploadItem.Kind = UploadItem.Kind.ALBUM,
    ) = UploadItem(
        id = id,
        sourceId = sourceId,
        sourceName = "Source $sourceId",
        title = title,
        publishedAtMs = publishedAtMs,
        kind = kind,
    )

    @Test
    fun initialBaselineSeedIsSilentAndCapturesWatermarks() {
        val backlog = listOf(
            item("a1", "artistA", t0 - 1_000L),
            item("a2", "artistA", t0 - 86_400_000L),
            item("e1", "showB", t0 - 3_600_000L, kind = UploadItem.Kind.EPISODE),
        )
        val result = UploadNotificationTracker.evaluate(
            state = TrackerState(),
            accountKey = "acct1",
            feed = backlog,
            nowMs = t0,
        )
        assertTrue(result.baselineSeeded)
        assertEquals(NotificationBatch.None, result.batch)
        assertEquals(3, result.suppressedBacklog)
        assertEquals("a1", result.nextState.watermarks["artistA"]?.lastSeenItemId)
        assertEquals(t0 - 1_000L, result.nextState.watermarks["artistA"]?.lastSeenPublishedAtMs)
        assertEquals("e1", result.nextState.watermarks["showB"]?.lastSeenItemId)
    }

    @Test
    fun singleNewUploadFiresOnceAndDuplicateRepollIsSuppressed() {
        val baseline = UploadNotificationTracker.evaluate(
            state = TrackerState(),
            accountKey = "acct1",
            feed = listOf(item("a1", "artistA", t0 - 10_000L)),
            nowMs = t0,
        ).nextState

        val freshFeed = listOf(
            item("a2", "artistA", t0 + 5_000L),
            item("a1", "artistA", t0 - 10_000L),
            item("a0", "artistA", t0 - 90_000L), // older backlog item arriving later
        )
        val firstPoll = UploadNotificationTracker.evaluate(
            state = baseline,
            accountKey = "acct1",
            feed = freshFeed,
            nowMs = t0 + 10_000L,
        )
        assertFalse(firstPoll.baselineSeeded)
        val individual = firstPoll.batch as NotificationBatch.Individual
        assertEquals(listOf("a2"), individual.items.map { it.id })
        assertEquals(1, firstPoll.suppressedDuplicates)
        assertEquals(1, firstPoll.suppressedBacklog)

        // Exact re-poll of the same feed produces no notifications.
        val secondPoll = UploadNotificationTracker.evaluate(
            state = firstPoll.nextState,
            accountKey = "acct1",
            feed = freshFeed,
            nowMs = t0 + 20_000L,
        )
        assertEquals(NotificationBatch.None, secondPoll.batch)
        assertEquals(3, secondPoll.suppressedDuplicates)
    }

    @Test
    fun burstOfFiveNewUploadsCollapsesIntoSingleSummaryNotification() {
        val seededFeed = (1..5).map { idx -> item("old_$idx", "src_$idx", t0 - 60_000L) }
        val baseline = UploadNotificationTracker.evaluate(
            state = TrackerState(),
            accountKey = "acct1",
            feed = seededFeed,
            nowMs = t0,
        ).nextState

        val burst = (1..5).map { idx -> item("new_$idx", "src_$idx", t0 + idx * 1_000L) }
        val result = UploadNotificationTracker.evaluate(
            state = baseline,
            accountKey = "acct1",
            feed = burst + seededFeed,
            nowMs = t0 + 10_000L,
        )
        val summary = result.batch as NotificationBatch.Summary
        assertEquals(5, summary.totalCount)
        assertEquals(5, summary.items.size)

        // Re-polling after the summary suppresses all 5.
        val repoll = UploadNotificationTracker.evaluate(
            state = result.nextState,
            accountKey = "acct1",
            feed = burst + seededFeed,
            nowMs = t0 + 20_000L,
        )
        assertEquals(NotificationBatch.None, repoll.batch)
    }

    @Test
    fun newlyFollowedSourceAccountSwitchAndReseedAreSilent() {
        val baseline = UploadNotificationTracker.evaluate(
            state = TrackerState(),
            accountKey = "acct1",
            feed = listOf(item("a1", "artistA", t0 - 5_000L)),
            nowMs = t0,
        ).nextState

        // Newly followed show with 3 backlog episodes seeds silently without notifying.
        val withNewShow = listOf(
            item("a1", "artistA", t0 - 5_000L),
            item("s1", "newShow", t0 - 1_000L, kind = UploadItem.Kind.EPISODE),
            item("s2", "newShow", t0 - 86_400_000L, kind = UploadItem.Kind.EPISODE),
            item("s3", "newShow", t0 - 172_800_000L, kind = UploadItem.Kind.EPISODE),
        )
        val newShowResult = UploadNotificationTracker.evaluate(
            state = baseline,
            accountKey = "acct1",
            feed = withNewShow,
            nowMs = t0 + 10_000L,
        )
        assertEquals(NotificationBatch.None, newShowResult.batch)
        assertTrue("newShow" in newShowResult.nextState.watermarks)

        // Account switch re-seeds silently.
        val accountSwitch = UploadNotificationTracker.evaluate(
            state = newShowResult.nextState,
            accountKey = "acct2",
            feed = listOf(item("b1", "artistB", t0 + 50_000L)),
            nowMs = t0 + 60_000L,
        )
        assertTrue(accountSwitch.baselineSeeded)
        assertEquals(NotificationBatch.None, accountSwitch.batch)

        // Explicit reseed (e.g., after re-enabling notifications) also seeds silently.
        val reseeded = UploadNotificationTracker.evaluate(
            state = accountSwitch.nextState,
            accountKey = "acct2",
            feed = listOf(item("b2", "artistB", t0 + 90_000L)),
            nowMs = t0 + 100_000L,
            reseed = true,
        )
        assertTrue(reseeded.baselineSeeded)
        assertEquals(NotificationBatch.None, reseeded.batch)
    }

    @Test
    fun futureClockSkewTimestampDoesNotPoisonSubsequentRealUploads() {
        val baseline = UploadNotificationTracker.evaluate(
            state = TrackerState(),
            accountKey = "acct1",
            feed = listOf(item("a1", "artistA", t0 + 86_400_000L)), // bogus 1 day in future
            nowMs = t0,
        ).nextState

        // Stored watermark was clamped near nowMs + CLOCK_SKEW_GRACE_MS.
        assertEquals(
            t0 + UploadNotificationTracker.CLOCK_SKEW_GRACE_MS,
            baseline.watermarks["artistA"]?.lastSeenPublishedAtMs,
        )

        val laterUpload = UploadNotificationTracker.evaluate(
            state = baseline,
            accountKey = "acct1",
            feed = listOf(item("a2", "artistA", t0 + UploadNotificationTracker.CLOCK_SKEW_GRACE_MS + 60_000L)),
            nowMs = t0 + 10 * 60_000L,
        )
        val individual = laterUpload.batch as NotificationBatch.Individual
        assertEquals(listOf("a2"), individual.items.map { it.id })
    }

    @Test
    fun parsePublishedAtMsHandlesVariousFormats() {
        assertNull(UploadNotificationTracker.parsePublishedAtMs(null))
        assertNull(UploadNotificationTracker.parsePublishedAtMs(""))
        assertNull(UploadNotificationTracker.parsePublishedAtMs("   "))
        assertNotNull(UploadNotificationTracker.parsePublishedAtMs("2026-03-30T12:00:00Z"))
        assertNotNull(UploadNotificationTracker.parsePublishedAtMs("2026-03-30"))
    }
}
