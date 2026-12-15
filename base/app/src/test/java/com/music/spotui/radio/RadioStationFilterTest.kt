package com.music.spotui.radio

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioStationFilterTest {
    @Test fun httpAndHttpsStreamsPlayHlsOrNot() {
        assertTrue(RadioBrowserApi.playable("https://icecast.example.com/live.mp3"))
        assertTrue(RadioBrowserApi.playable("HTTPS://icecast.example.com:8443/stream"))
        assertTrue(RadioBrowserApi.playable("http://icecast.example.com/live.mp3"))
        assertTrue(RadioBrowserApi.playable("HTTP://icecast.example.com:8000/stream"))
        assertTrue(RadioBrowserApi.playable("https://cdn.example.com/live/index.m3u8"))
        assertTrue(RadioBrowserApi.playable("https://cdn.example.com/live/master.M3U8?token=1"))
        assertTrue(RadioBrowserApi.playable("http://cdn.example.com/live/index.m3u8"))
        assertTrue(RadioBrowserApi.looksHls("https://cdn.example.com/live/master.M3U8?token=1"))
        assertFalse(RadioBrowserApi.looksHls("https://cdn.example.com/live.mp3?f=.m3u8"))
        assertFalse(RadioBrowserApi.playable("rtsp://cdn.example.com/live"))
        assertFalse(RadioBrowserApi.playable("mms://cdn.example.com/live"))
        assertFalse(RadioBrowserApi.playable("https:///no-host"))
        assertFalse(RadioBrowserApi.playable("http:///no-host"))
        assertFalse(RadioBrowserApi.playable(""))
    }

    @Test fun theDirectoryListKeepsHttpAndHttpsStations() {
        val list = Json.parseToJsonElement(
            """
            [
              {"stationuuid": "a", "name": "A", "url": "http://a.example.com/raw", "url_resolved": "https://a.example.com/live", "hls": 0},
              {"stationuuid": "b", "name": "B", "url": "https://b.example.com/raw", "url_resolved": "http://b.example.com/live"},
              {"stationuuid": "c", "name": "C", "url": "https://c.example.com/live", "url_resolved": ""},
              {"stationuuid": "d", "name": "D", "url_resolved": "https://d.example.com/live", "hls": 1},
              {"stationuuid": "e", "name": "E", "url_resolved": "http://e.example.com/playlist.m3u8"},
              {"stationuuid": "f", "name": "F", "url_resolved": "rtsp://f.example.com/live"},
              "not a station"
            ]
            """,
        ).jsonArray
        val kept = RadioBrowserApi.stations(list)
        // All http/https progressive and HLS streams play; only non-http(s) ("f") stays out.
        assertEquals(listOf("a", "b", "c", "d", "e"), kept.map { it.stationUuid })
        assertEquals(listOf(false, false, false, true, true), kept.map { it.hls })
        assertEquals("https://a.example.com/live", kept[0].streamUrl)
        assertEquals("http://b.example.com/live", kept[1].streamUrl)
        val firstOne = RadioBrowserApi.results(list, limit = 1)
        assertEquals(listOf("a"), firstOne.stations.map { it.stationUuid })
        assertEquals(1, firstOne.unplayable)
    }

    @Test fun onlyAnAudioContentTypeCountsAsAStream() {
        assertTrue(RadioBrowserApi.audioContentType("audio/mpeg"))
        assertTrue(RadioBrowserApi.audioContentType("Audio/AAC; charset=utf-8"))
        assertTrue(RadioBrowserApi.audioContentType("application/vnd.apple.mpegurl"))
        assertTrue(RadioBrowserApi.audioContentType("application/ogg"))
        assertFalse(RadioBrowserApi.audioContentType("text/html"))
        assertFalse(RadioBrowserApi.audioContentType(null))
    }

    @Test fun onlyAUuidIsTakenForAStationId() {
        val id = "cf383460-c764-477e-a17b-33d1bff7a9aa"
        assertEquals(id, RadioBrowserApi.asStationUuid(id))
        assertEquals(id, RadioBrowserApi.asStationUuid("  $id  "))
        assertEquals(id.uppercase(), RadioBrowserApi.asStationUuid(id.uppercase()))
        assertEquals(null, RadioBrowserApi.asStationUuid("RDS"))
        assertEquals(null, RadioBrowserApi.asStationUuid("rds grandi successi"))
        assertEquals(null, RadioBrowserApi.asStationUuid(id.dropLast(1)))
        assertEquals(null, RadioBrowserApi.asStationUuid(""))
    }
}
