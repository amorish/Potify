/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.di

import android.app.Application
import com.music.spotui.data.entity.SongsModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class EpisodeListQueueTest {

    private fun episode(index: Int) = SongsModel(
        id = 1000 + index,
        title = "Episode $index",
        album = "Show $index",
        singer = "Podcast $index",
        coverUri = "https://img/$index.jpg",
        url = "episode:ep$index",
        showId = "show$index",
        durationMs = 600_000,
    )

    private val feed = listOf(episode(0), episode(1), episode(2), episode(3))

    @Before fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        Graph::class.java.getDeclaredField("app").apply { isAccessible = true }.set(null, app)
        EpisodeListQueue.clear()
    }

    @After fun tearDown() {
        EpisodeListQueue.clear()
        EpisodeListQueue.playStarter = { arg, items ->
            SongPlayer.playSong(
                arg,
                songs = items,
                askExtensions = false,
                alone = true,
            )
        }
    }

    @Test fun planQueuesSubsequentEpisodesInOrderAndSupportsNextPrevJumpRemoveReorder() {
        val plan = EpisodeQueuePlan(
            contextUri = EpisodeListQueue.NEW_EPISODES_CONTEXT_URI,
            contextName = "New episodes",
            episodes = feed,
            initialIndex = 1,
        )

        assertEquals("episode:ep1", plan.current()?.url)
        assertEquals("episode:ep0", plan.prevSong()?.url)
        assertEquals("episode:ep2", plan.nextSong()?.url)
        assertEquals(listOf("episode:ep2", "episode:ep3"), plan.upcoming().map { it.url })

        // Next moves cleanly to episode 2 and updates upcoming
        assertEquals("episode:ep2", plan.stepForward(repeatMode = 0)?.url)
        assertEquals(listOf("episode:ep3"), plan.upcoming().map { it.url })

        // Re-stepping backward returns to episode 1
        assertEquals("episode:ep1", plan.stepBackward(repeatMode = 0)?.url)
        assertEquals(listOf("episode:ep2", "episode:ep3"), plan.upcoming().map { it.url })

        // Jumping to episode 3 leaves nothing upcoming; end stops when repeatMode = 0, wraps when repeatMode = 1
        assertEquals("episode:ep3", plan.jumpTo(3)?.url)
        assertTrue(plan.upcoming().isEmpty())
        assertNull(plan.stepForward(repeatMode = 0))
        assertEquals("episode:ep3", plan.current()?.url)
        assertEquals("episode:ep0", plan.stepForward(repeatMode = 1)?.url)

        // Reordering upcoming moves ep3 before ep2
        assertTrue(plan.reorderUpcoming(fromIndex = 3, targetIndex = 2, after = false))
        assertEquals(listOf("episode:ep1", "episode:ep3", "episode:ep2"), plan.upcoming().map { it.url })

        // Removing an upcoming episode updates the remaining upcoming queue
        assertTrue(plan.removeAt(2))
        assertEquals(listOf("episode:ep1", "episode:ep2"), plan.upcoming().map { it.url })
        assertFalse(plan.removeAt(plan.index))
    }

    @Test fun engineQueueAndNowPlayingReflectQueuedNewEpisodes() {
        val plan = EpisodeQueuePlan(
            contextUri = EpisodeListQueue.NEW_EPISODES_CONTEXT_URI,
            contextName = "New episodes",
            episodes = feed,
            initialIndex = 1,
        )
        val field = EpisodeListQueue::class.java.getDeclaredField("plan").apply { isAccessible = true }
        field.set(EpisodeListQueue, plan)

        val eq = EpisodeListQueue.toEngineQueue()
        assertNotNull(eq)
        assertEquals("Episode 1", eq!!.current?.title)
        assertEquals("New episodes", eq.nextUpLabel)
        assertEquals(listOf("Episode 2", "Episode 3"), eq.nextUp.map { it.song.title })
        assertEquals(
            listOf("spotify:episode:ep2", "spotify:episode:ep3"),
            eq.nextUp.map { it.uri },
        )
        assertEquals(
            listOf("${EpisodeListQueue.UID_PREFIX}3", "${EpisodeListQueue.UID_PREFIX}4"),
            eq.nextUp.map { it.uid },
        )

        val np = EpisodeListQueue.patchNowPlaying(SongPlayer.NowPlaying(uri = "spotify:episode:ep1"))
        assertEquals(EpisodeListQueue.NEW_EPISODES_CONTEXT_URI, np.contextUri)
        assertEquals("New episodes", np.contextName)
        assertEquals("Episode 0", np.prev?.title)
        assertEquals("Episode 2", np.next?.title)
    }

    @Test fun spotifyUriAndPlayArgHelpersNormalizeEpisodeUrls() {
        val ep = episode(5)
        assertEquals("spotify:episode:ep5", EpisodeListQueue.spotifyUriOf(ep))
        assertEquals("episode:ep5", EpisodeListQueue.playArgOf(ep))

        val alreadyPrefixed = ep.copy(url = "spotify:episode:ep6")
        assertEquals("spotify:episode:ep6", EpisodeListQueue.spotifyUriOf(alreadyPrefixed))
        assertEquals("episode:ep6", EpisodeListQueue.playArgOf(alreadyPrefixed))
    }

    @Test fun queueControlsAndAutoAdvanceWorkAcrossQueuedNewEpisodes() {
        val started = mutableListOf<String>()
        EpisodeListQueue.playStarter = { arg, _ -> started += arg }

        EpisodeListQueue.start(feed, startIndex = 0, contextName = "New episodes")
        assertEquals(listOf("episode:ep0"), started)
        assertEquals(listOf("Episode 1", "Episode 2", "Episode 3"), SongPlayer.engineQueue.value.nextUp.map { it.song.title })

        // Next via SongPlayer advances to ep1
        SongPlayer.next()
        assertEquals("episode:ep1", started.last())
        assertEquals("Episode 1", SongPlayer.engineQueue.value.current?.title)
        assertEquals(listOf("Episode 2", "Episode 3"), SongPlayer.engineQueue.value.nextUp.map { it.song.title })

        // Reorder upcoming via SongPlayer moves ep3 before ep2
        val items = SongPlayer.engineQueue.value.nextUp
        SongPlayer.reorder(items[1], items[0], after = false)
        assertEquals(listOf("Episode 3", "Episode 2"), SongPlayer.engineQueue.value.nextUp.map { it.song.title })

        // Remove upcoming via SongPlayer removes ep3
        val reordered = SongPlayer.engineQueue.value.nextUp
        SongPlayer.removeFromQueue(reordered[0])
        assertEquals(listOf("Episode 2"), SongPlayer.engineQueue.value.nextUp.map { it.song.title })

        // Auto-advance when ep1 finishes (native context ended)
        assertTrue(EpisodeListQueue.onNativeContextEnded("spotify:episode:ep1"))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals("episode:ep2", started.last())
        assertEquals("Episode 2", SongPlayer.engineQueue.value.current?.title)
        assertTrue(SongPlayer.engineQueue.value.nextUp.isEmpty())

        // Previous via swipe returns to ep1
        SongPlayer.swipePrevious()
        assertEquals("episode:ep1", started.last())
        assertEquals("Episode 1", SongPlayer.engineQueue.value.current?.title)

        // Jump to ep2 via SongPlayer.skipTo
        SongPlayer.skipTo(SongPlayer.engineQueue.value.nextUp.first())
        assertEquals("episode:ep2", started.last())
        assertEquals("Episode 2", SongPlayer.engineQueue.value.current?.title)

        // Auto-advance via Spotify tail state at the end of ep2 clears when nothing remains
        EpisodeListQueue.onSpotifyState(
            uri = "spotify:episode:ep2",
            isPaused = false,
            wasPlaying = false,
            positionMs = 10_000L,
            predictedMs = 10_000L,
            durationMs = 600_000L,
        )
        EpisodeListQueue.onSpotifyState(
            uri = "spotify:episode:ep2",
            isPaused = true,
            wasPlaying = true,
            positionMs = 0L,
            predictedMs = 599_000L,
            durationMs = 600_000L,
        )
        assertFalse(EpisodeListQueue.active)
    }

    @Test fun startFromIndexExcludesPlayedAndSupportsManualPlayNextAndAddToQueue() {
        val started = mutableListOf<String>()
        EpisodeListQueue.playStarter = { arg, _ -> started += arg }

        val mixed = listOf(
            episode(0),
            episode(1),
            episode(2).copy(played = true),
            episode(3),
            episode(4),
        )

        // Start from index 1: queues ep1 immediately, then ep3 and ep4 (excluding played ep2).
        EpisodeListQueue.start(
            episodes = mixed,
            startIndex = 1,
            contextName = "New episodes",
            excludePlayed = { it.played },
        )
        assertEquals(listOf("episode:ep1"), started)
        assertEquals(
            listOf("episode:ep3", "episode:ep4"),
            EpisodeListQueue.currentPlan()?.upcoming()?.map { it.url },
        )

        // Manual Play Next inserts right after ep1 without dropping ep3 or ep4.
        val nextManual = episode(99)
        assertTrue(EpisodeListQueue.playNext(nextManual))
        assertEquals(
            listOf("episode:ep99", "episode:ep3", "episode:ep4"),
            EpisodeListQueue.currentPlan()?.upcoming()?.map { it.url },
        )

        // Manual Add to Queue appends after ep4 without reordering earlier entries.
        val tailManual = episode(100)
        assertTrue(EpisodeListQueue.enqueue(tailManual))
        assertEquals(
            listOf("episode:ep99", "episode:ep3", "episode:ep4", "episode:ep100"),
            EpisodeListQueue.currentPlan()?.upcoming()?.map { it.url },
        )
        assertEquals(
            listOf("Episode 99", "Episode 3", "Episode 4", "Episode 100"),
            SongPlayer.engineQueue.value.nextUp.map { it.song.title },
        )
    }

    @Test fun duplicateFinishedEpisodeUrlsAndNormalizedUrlMatchingWork() {
        val started = mutableListOf<String>()
        EpisodeListQueue.playStarter = { arg, _ -> started += arg }

        val list = listOf(
            episode(1).copy(url = "spotify:episode:ep1", played = true),
            episode(1).copy(url = "episode:ep1", played = true),
            episode(2).copy(url = "episode:ep2"),
        )

        EpisodeListQueue.start(
            episodes = list,
            startIndex = 2,
            contextName = "Normalized",
            excludePlayed = { it.played },
        )
        assertEquals(listOf("episode:ep2"), started)
        assertEquals("episode:ep2", EpisodeListQueue.currentPlan()?.current()?.url)
    }

    @Test fun audiobookAtStartIndexDoesNotPlayDifferentEpisode() {
        val started = mutableListOf<String>()
        EpisodeListQueue.playStarter = { arg, _ -> started += arg }

        val bookChapter = episode(10).copy(url = "spotify:chapter:ch10")
        val ep = episode(1).copy(url = "episode:ep1")

        EpisodeListQueue.start(
            episodes = listOf(bookChapter, ep),
            startIndex = 0,
            contextName = "Mixed",
        )
        assertTrue(started.isEmpty())
        assertFalse(EpisodeListQueue.active)

        EpisodeListQueue.start(
            episodes = listOf(bookChapter, ep),
            startIndex = 1,
            contextName = "Mixed",
        )
        assertEquals(listOf("episode:ep1"), started)
        assertEquals(1, EpisodeListQueue.currentPlan()?.items()?.size)
    }
}
