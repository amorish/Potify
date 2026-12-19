package com.music.spotui.data.local

import android.app.Application
import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SplitStatsAndRadioLoggingTest {

    private lateinit var ctx: Context

    @Before
    fun setUp() {
        ctx = RuntimeEnvironment.getApplication()
        ListenLedgerDb.resetForTest()
        ListenLedgerDb.init(ctx)
        ListenLedgerDb.setAccount("test_user")
        ListenLedgerDb.clearAll()
    }

    @After
    fun tearDown() {
        ListenLedgerDb.resetForTest()
    }

    @Test
    fun `test radio logging and duration update without duplicates`() {
        val now = 1_700_000_000_000L
        val radioListen = ListenHistory.Listen(
            atMs = now,
            key = "audioaura:radio:station1",
            title = "Smooth Jazz FM",
            artist = "Jazz",
            album = "Live Radio",
            cover = "",
            playedMs = 30_000L,
            source = ListenHistory.Source.RADIO,
        )

        // First heartbeat insert at 30s
        assertTrue(ListenLedgerDb.insert(radioListen))
        assertEquals(1, ListenLedgerDb.count())

        // Next heartbeat update at 120s with same session time/dedupe key
        val updatedRadioListen = radioListen.copy(playedMs = 120_000L)
        assertTrue(ListenLedgerDb.insert(updatedRadioListen))
        assertEquals(1, ListenLedgerDb.count())

        val queried = ListenLedgerDb.query(source = ListenHistory.Source.RADIO)
        assertEquals(1, queried.size)
        assertEquals("Smooth Jazz FM", queried[0].title)
        assertEquals(120_000L, queried[0].playedMs)
    }

    @Test
    fun `test stats recap splits radio, podcasts, tracks, and albums correctly`() {
        val now = 1_700_000_000_000L
        val listens = listOf(
            // Music track 1
            ListenHistory.Listen(now, "spotify:track:1", "Song A", "Artist 1", "Album Alpha", "", 180_000L, ListenHistory.Source.SPOTIFY),
            // Music track 2
            ListenHistory.Listen(now + 200_000, "spotify:track:2", "Song B", "Artist 2", "Album Beta", "", 200_000L, ListenHistory.Source.SPOTIFY),
            // Podcast episode
            ListenHistory.Listen(now + 400_000, "spotify:episode:p1", "Ep 1", "Podcaster", "The Daily Show", "", 600_000L, ListenHistory.Source.PODCAST),
            // Live Radio station
            ListenHistory.Listen(now + 600_000, "audioaura:radio:r1", "Radio One", "Pop", "Live Radio", "", 300_000L, ListenHistory.Source.RADIO),
        )

        val recap = ListenHistory.recapBetweenFor(listens, sinceMs = 0L)

        // Top Tracks should contain only music songs
        assertEquals(2, recap.topTracks.size)
        assertTrue(recap.topTracks.any { it.name == "Song A" })
        assertTrue(recap.topTracks.any { it.name == "Song B" })
        assertTrue(recap.topTracks.none { it.name == "Ep 1" || it.name == "Radio One" })

        // Top Podcasts should contain podcast show/episodes
        assertEquals(1, recap.topPodcasts.size)
        assertEquals("The Daily Show", recap.topPodcasts[0].name)

        // Top Radio Stations should contain radio stations
        assertEquals(1, recap.topRadioStations.size)
        assertEquals("Radio One", recap.topRadioStations[0].name)

        // Top Albums should contain music albums only, excluding podcasts and live radio
        assertEquals(2, recap.topAlbums.size)
        assertTrue(recap.topAlbums.any { it.name == "Album Alpha" })
        assertTrue(recap.topAlbums.any { it.name == "Album Beta" })
        assertTrue(recap.topAlbums.none { it.name == "The Daily Show" || it.name == "Live Radio" })
    }

    @Test
    fun `test ListenHistory record dedupes heartbeats without scrobble or jsonl spam`() {
        val prevCb = ListenHistory.onListenRecorded
        val recordedCallbacks = mutableListOf<ListenHistory.Listen>()
        ListenHistory.init(ctx)
        ListenHistory.clear()
        ListenHistory.onListenRecorded = { recordedCallbacks += it }
        try {
            val start = 1_700_000_000_000L
            val song = ListenHistory.Listen(
                atMs = start,
                key = "spotify:track:hb1",
                title = "Heartbeat Song",
                artist = "Test Artist",
                album = "Test Album",
                cover = "",
                playedMs = 30_000L,
                source = ListenHistory.Source.SPOTIFY,
            )
            ListenHistory.record(song)
            ListenHistory.record(song.copy(playedMs = 60_000L))
            ListenHistory.record(song.copy(playedMs = 120_000L))

            assertEquals(1, recordedCallbacks.size)
            assertEquals(1, ListenLedgerDb.count())
            val unified = ListenHistory.allUnified()
            assertEquals(1, unified.size)
            assertEquals(120_000L, unified[0].playedMs)
            assertEquals(1, ListenHistory.all().size)

            // A different track within the same minute must still record and notify.
            val song2 = song.copy(key = "spotify:track:hb2", title = "Second Song", playedMs = 45_000L)
            ListenHistory.record(song2)
            assertEquals(2, recordedCallbacks.size)
            assertEquals(2, ListenLedgerDb.count())
        } finally {
            ListenHistory.onListenRecorded = prevCb
            ListenHistory.clear()
        }
    }
}
