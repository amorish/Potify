package com.music.spotui.data.local

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ListenLedgerAndImportTest {
    private lateinit var ctx: Context

    @Before fun setUp() {
        ctx = RuntimeEnvironment.getApplication()
        ListenLedgerDb.resetForTest()
        ListenLedgerDb.init(ctx)
        ListenLedgerDb.setAccount("test_user")
        ListenLedgerDb.clearAll()
    }

    @org.junit.After fun tearDown() {
        ListenLedgerDb.resetForTest()
    }

    @Test fun parseSpotifyHistoryFiltersShortAndClassifiesTypes() {
        val json = """
            [
              {"ts":"2026-06-01T12:00:00Z","ms_played":185000,"master_metadata_track_name":"Song A","master_metadata_album_artist_name":"Artist A","master_metadata_album_album_name":"Album A","spotify_track_uri":"spotify:track:1"},
              {"ts":"2026-06-01T12:05:00Z","ms_played":5000,"master_metadata_track_name":"Skip","master_metadata_album_artist_name":"Artist B","spotify_track_uri":"spotify:track:2"},
              {"ts":"2026-06-01T12:10:00Z","ms_played":600000,"episode_name":"Ep 1","episode_show_name":"Pod 1","spotify_episode_uri":"spotify:episode:3"},
              {"ts":"2026-06-01T12:20:00Z","ms_played":900000,"audiobook_title":"Book 1","audiobook_chapter_title":"Ch 1","audiobook_chapter_uri":"spotify:chapter:4"}
            ]
        """.trimIndent()
        val parsed = ListenHistoryImportExport.parseSpotifyHistoryJson(json)
        assertEquals(3, parsed.size)
        assertEquals(ListenHistory.Source.SPOTIFY, parsed[0].source)
        assertEquals(ListenHistory.Source.PODCAST, parsed[1].source)
        assertEquals(ListenHistory.Source.AUDIOBOOK, parsed[2].source)
    }

    @Test fun parseYouTubeTakeoutFiltersToMusicEntries() {
        val json = """
            [
              {"header":"YouTube Music","title":"Watched Cool Track","titleUrl":"https://music.youtube.com/watch?v=abc123","subtitles":[{"name":"Band X - Topic"}],"time":"2026-07-10T08:00:00Z"},
              {"header":"YouTube","title":"Watched News Clip","titleUrl":"https://www.youtube.com/watch?v=xyz999","subtitles":[{"name":"News"}],"time":"2026-07-10T09:00:00Z"}
            ]
        """.trimIndent()
        val parsed = ListenHistoryImportExport.parseYouTubeTakeoutJson(json)
        assertEquals(1, parsed.size)
        assertEquals("Cool Track", parsed[0].title)
        assertEquals("Band X", parsed[0].artist)
        assertEquals(ListenHistory.Source.YOUTUBE, parsed[0].source)
    }

    @Test fun backupRoundTripAndLedgerDedupe() {
        val sample = listOf(
            ListenHistory.Listen(1_700_000_000_000L, "spotify:track:1", "Alpha", "One", "Alb", "", 200_000L, ListenHistory.Source.SPOTIFY),
            ListenHistory.Listen(1_700_000_120_000L, "ytmusic:xyz", "Beta", "Two", "", "", 180_000L, ListenHistory.Source.YOUTUBE),
        )
        val encoded = ListenHistoryImportExport.encodeBackupJson(sample)
        val decoded = ListenHistoryImportExport.parseBackupJson(encoded)
        assertEquals(2, decoded.size)

        val firstInsert = ListenLedgerDb.insertBatch(decoded, importedFrom = "test")
        val secondInsert = ListenLedgerDb.insertBatch(decoded, importedFrom = "test")
        assertEquals(2, firstInsert)
        assertEquals(0, secondInsert)
        assertEquals(2, ListenLedgerDb.count())
        assertEquals(1, ListenLedgerDb.query(source = ListenHistory.Source.YOUTUBE).size)

        val k1 = ListenLedgerDb.dedupeKey("u1", ListenHistory.Source.SPOTIFY, "Alpha", "One", 1_700_000_000_000L)
        val k2 = ListenLedgerDb.dedupeKey("u1", ListenHistory.Source.SPOTIFY, "Alpha", "One", 1_700_000_010_000L)
        val k3 = ListenLedgerDb.dedupeKey("u1", ListenHistory.Source.YOUTUBE, "Alpha", "One", 1_700_000_000_000L)
        assertEquals(k1, k2)
        assertNotEquals(k1, k3)
        assertTrue(ListenLedgerDb.mediaTypeOf(ListenHistory.Source.RADIO) == ListenLedgerDb.MediaType.RADIO)
    }
}
