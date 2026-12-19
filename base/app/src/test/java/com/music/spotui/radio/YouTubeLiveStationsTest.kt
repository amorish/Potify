/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.radio

import android.app.Application
import android.content.Context
import com.music.spotui.data.local.ListenHistory
import com.music.spotui.data.local.ListenLedgerDb
import com.music.spotui.data.scrobble.ScrobbleManager
import com.music.spotui.ui.components.BadgeKind
import com.music.spotui.video.YouTubeUrlKey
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
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.File
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class YouTubeLiveStationsTest {

    private lateinit var ctx: Context
    private lateinit var tmpDir: File

    @Before
    fun setUp() {
        ctx = RuntimeEnvironment.getApplication()
        tmpDir = File(ctx.cacheDir, "yt_live_test_${System.nanoTime()}").apply { mkdirs() }
        ListenLedgerDb.resetForTest()
        ListenLedgerDb.init(ctx)
        ListenLedgerDb.setAccount("yt_live_test")
        ListenLedgerDb.clearAll()
        RadioCustomStreams.load(File(tmpDir, "custom.json"))
        RadioFavoritesStore.load(File(tmpDir, "favs.json"))
    }

    @After
    fun tearDown() {
        ListenLedgerDb.resetForTest()
        tmpDir.deleteRecursively()
    }

    @Test
    fun parsesYouTubeLiveVideoIdsAndPlaylistUrls() {
        val id = "jfKfPfyJRdk"
        assertEquals(id, YouTubeLiveStations.parseVideoId("https://www.youtube.com/watch?v=$id"))
        assertEquals(id, YouTubeLiveStations.parseVideoId("https://www.youtube.com/live/$id"))
        assertEquals(id, YouTubeLiveStations.parseVideoId("https://www.youtube.com/live/$id?si=abc123"))
        assertEquals(id, YouTubeLiveStations.parseVideoId("https://m.youtube.com/live/$id/"))
        assertEquals(id, YouTubeLiveStations.parseVideoId("https://youtu.be/$id?t=30"))
        assertEquals(id, YouTubeLiveStations.parseVideoId("https://music.youtube.com/watch?v=$id"))
        assertEquals(id, YouTubeLiveStations.parseVideoId(id))
        assertEquals(id, YouTubeUrlKey.videoId("https://www.youtube.com/live/$id"))
        assertNull(YouTubeLiveStations.parseVideoId("https://example.com/stream.m3u8"))
        assertNull(YouTubeLiveStations.parseVideoId("https://www.youtube.com/watch?v=short"))

        assertEquals(
            "PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf",
            YouTubeLiveStations.parsePlaylistId("https://www.youtube.com/playlist?list=PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf"),
        )
        // Watch URL with algorithmic mix RD... must stay a single URL, not a playlist import.
        assertNull(
            YouTubeLiveStations.parsePlaylistId("https://www.youtube.com/watch?v=$id&list=RDEM1234567890"),
        )
        assertEquals("https://www.youtube.com/watch?v=$id", YouTubeLiveStations.canonicalWatchUrl(id))
    }

    @Test
    fun classifiesVodVsLiveVsEndedStreamTypes() {
        assertTrue(YouTubeLiveStations.isLiveStreamType(StreamType.LIVE_STREAM))
        assertTrue(YouTubeLiveStations.isLiveStreamType(StreamType.AUDIO_LIVE_STREAM))
        assertFalse(YouTubeLiveStations.isLiveStreamType(StreamType.VIDEO_STREAM))
        assertFalse(YouTubeLiveStations.isLiveStreamType(StreamType.AUDIO_STREAM))
        assertFalse(YouTubeLiveStations.isLiveStreamType(StreamType.POST_LIVE_STREAM))

        assertTrue(YouTubeLiveStations.isVodStreamType(StreamType.VIDEO_STREAM))
        assertTrue(YouTubeLiveStations.isVodStreamType(StreamType.AUDIO_STREAM))
        assertTrue(YouTubeLiveStations.isEndedStreamType(StreamType.POST_LIVE_STREAM))
        assertTrue(YouTubeLiveStations.isEndedStreamType(StreamType.POST_LIVE_AUDIO_STREAM))
    }

    @Test
    fun filtersPlaylistEntriesKeepingOnlyUniqueLiveStreams() {
        val entries = listOf(
            YouTubeLiveStations.PlaylistEntryCandidate("aaaaaaaaaaa", "Billy Joel: The Station", "Billy Joel", "", StreamType.LIVE_STREAM),
            YouTubeLiveStations.PlaylistEntryCandidate("bbbbbbbbbbb", "Regular Music Video", "Artist", "", StreamType.VIDEO_STREAM),
            YouTubeLiveStations.PlaylistEntryCandidate("ccccccccccc", "Audio Live Stream", "Jazz Radio", "", StreamType.AUDIO_LIVE_STREAM),
            YouTubeLiveStations.PlaylistEntryCandidate("ddddddddddd", "Deleted Video", "", "", StreamType.NONE, unavailable = true),
            YouTubeLiveStations.PlaylistEntryCandidate("eeeeeeeeeee", "Ended Stream", "News", "", StreamType.POST_LIVE_STREAM),
            YouTubeLiveStations.PlaylistEntryCandidate("fffffffffff", "Already Saved Live", "Ch", "", StreamType.LIVE_STREAM),
        )

        val result = YouTubeLiveStations.filterPlaylistEntries(entries, existingVideoIds = setOf("fffffffffff"))
        assertEquals(2, result.live.size)
        assertEquals(listOf("aaaaaaaaaaa", "ccccccccccc"), result.live.map { it.youtubeVideoId })
        assertEquals(1, result.skippedVod)
        assertEquals(2, result.skippedUnavailable)
        assertEquals(1, result.skippedDuplicate)
    }

    @Test
    fun persistsCanonicalVideoIdOnlyNeverEphemeralManifestUrl() {
        val ephemeral = "https://manifest.googlevideo.com/api/manifest/hls_variant/expire/1700000000/playlist.m3u8"
        val stationWithEphemeral = YouTubeLiveStations.buildStation(
            videoId = "jfKfPfyJRdk",
            title = "Lofi Girl Radio",
            channelName = "Lofi Girl",
        ).copy(streamUrl = ephemeral)

        val savedCustom = RadioCustomStreams.addYouTubeLive(stationWithEphemeral)
        assertNotNull(savedCustom)
        val customJson = RadioCustomStreams.write()
        assertFalse("Ephemeral manifest URL must never be persisted", customJson.contains("googlevideo.com"))
        val customEntry = org.json.JSONObject(customJson).getJSONArray("streams").getJSONObject(0)
        assertEquals("ytlive://jfKfPfyJRdk", customEntry.getString("url"))
        assertEquals("https://www.youtube.com/watch?v=jfKfPfyJRdk", savedCustom!!.canonicalShareUrl)

        RadioFavoritesStore.add(stationWithEphemeral)
        val favJson = RadioFavoritesStore.write()
        assertFalse("Ephemeral manifest URL must never be persisted in favorites", favJson.contains("googlevideo.com"))
        val favEntry = org.json.JSONObject(favJson).getJSONArray("favorites").getJSONObject(0)
        assertEquals("ytlive://jfKfPfyJRdk", favEntry.getString("url"))

        // Reload from disk and verify round-trip fields
        val reloadCustom = File(tmpDir, "reload_custom.json").apply { writeText(customJson) }
        RadioCustomStreams.load(reloadCustom)
        val reloaded = RadioCustomStreams.list().single()
        assertEquals(RadioSource.YOUTUBE, reloaded.source)
        assertEquals("jfKfPfyJRdk", reloaded.youtubeVideoId)
        assertEquals("Lofi Girl", reloaded.channelName)
        assertEquals("ytlive://jfKfPfyJRdk", reloaded.streamUrl)
        assertEquals(BadgeKind.YT_LIVE, YouTubeLiveStations.classifyBadge(reloaded))
    }

    @Test
    fun reResolveUsesSingleRetryCapAndClassifiesErrors() {
        assertTrue(YouTubeLiveStations.shouldAutoReResolve(alreadyRetried = false, YouTubeLiveStations.ErrorKind.EXPIRED_MANIFEST))
        assertFalse(YouTubeLiveStations.shouldAutoReResolve(alreadyRetried = true, YouTubeLiveStations.ErrorKind.EXPIRED_MANIFEST))
        assertFalse(YouTubeLiveStations.shouldAutoReResolve(alreadyRetried = false, YouTubeLiveStations.ErrorKind.STREAM_ENDED))
        assertFalse(YouTubeLiveStations.shouldAutoReResolve(alreadyRetried = false, YouTubeLiveStations.ErrorKind.GEO_BLOCKED))
        assertFalse(YouTubeLiveStations.shouldAutoReResolve(alreadyRetried = false, YouTubeLiveStations.ErrorKind.AGE_OR_MEMBER_RESTRICTED))
        assertFalse(YouTubeLiveStations.shouldAutoReResolve(alreadyRetried = false, YouTubeLiveStations.ErrorKind.OFFLINE))

        assertEquals(YouTubeLiveStations.ErrorKind.EXPIRED_MANIFEST, YouTubeLiveStations.classifyError(null, httpStatus = 403))
        assertEquals(YouTubeLiveStations.ErrorKind.EXPIRED_MANIFEST, YouTubeLiveStations.classifyError(null, httpStatus = 410))
        assertEquals(YouTubeLiveStations.ErrorKind.GEO_BLOCKED, YouTubeLiveStations.classifyError(GeographicRestrictionException("geo")))
        assertEquals(YouTubeLiveStations.ErrorKind.AGE_OR_MEMBER_RESTRICTED, YouTubeLiveStations.classifyError(AgeRestrictedContentException("age")))
        assertEquals(YouTubeLiveStations.ErrorKind.AGE_OR_MEMBER_RESTRICTED, YouTubeLiveStations.classifyError(PaidContentException("members")))
        assertEquals(YouTubeLiveStations.ErrorKind.AGE_OR_MEMBER_RESTRICTED, YouTubeLiveStations.classifyError(PrivateContentException("private")))
        assertEquals(YouTubeLiveStations.ErrorKind.OFFLINE, YouTubeLiveStations.classifyError(UnknownHostException("offline")))
        assertEquals(
            YouTubeLiveStations.ErrorKind.STREAM_ENDED,
            YouTubeLiveStations.classifyError(ContentNotAvailableException("This live stream has ended")),
        )
    }

    @Test
    fun classifiesYtLiveBadgeSeparatelyFromRadioBrowser() {
        val ytStation = YouTubeLiveStations.buildStation(
            videoId = "jfKfPfyJRdk",
            title = "Billy Joel: The Station",
            channelName = "Billy Joel",
        )
        val radioBrowserStation = RadioStation(
            stationUuid = "rb-1234",
            name = "KEXP",
            streamUrl = "https://kexp.streamguys1.com/kexp128.mp3",
            homepage = "",
            favicon = "",
            tags = listOf("indie"),
            country = "US",
            countryCode = "US",
            language = "en",
            codec = "MP3",
            bitrateKbps = 128,
            votes = 10,
            clickCount = 100,
            lastCheckOk = true,
            hls = false,
            source = RadioSource.RADIO_BROWSER,
        )
        assertEquals(BadgeKind.YT_LIVE, YouTubeLiveStations.classifyBadge(ytStation))
        assertEquals(BadgeKind.LIVE_RADIO, YouTubeLiveStations.classifyBadge(radioBrowserStation))
    }

    @Test
    fun logsListeningMinutesToListenLedgerDbWithZeroScrobbleSubmissions() {
        val key = YouTubeLiveStations.listenKeyFor("jfKfPfyJRdk")
        val now = 1_700_000_000_000L
        val listen = ListenHistory.Listen(
            atMs = now,
            key = key,
            title = "Billy Joel: The Station",
            artist = "Billy Joel",
            album = "Live Radio",
            cover = "https://i.ytimg.com/vi/jfKfPfyJRdk/hqdefault.jpg",
            playedMs = 180_000L,
            source = ListenHistory.Source.RADIO,
        )
        assertEquals(ListenLedgerDb.MediaType.RADIO, ListenLedgerDb.mediaTypeOf(listen.source, listen.key))
        assertEquals(ListenLedgerDb.MediaType.RADIO, ListenLedgerDb.mediaTypeOf(ListenHistory.Source.YOUTUBE, key))
        assertTrue(ListenLedgerDb.insert(listen))
        val rows = ListenLedgerDb.query(source = ListenHistory.Source.RADIO)
        assertEquals(1, rows.size)
        assertEquals(180_000L, rows.single().playedMs)
        assertEquals("Billy Joel: The Station", rows.single().title)

        // Neither RADIO nor YOUTUBE-with-ytlive-key may ever be submitted to ScrobbleManager.
        assertFalse(ScrobbleManager.isEligible(listen, lbOn = true, fmOn = true, allowYt = true, allowOffline = true))
        assertFalse(
            ScrobbleManager.isEligible(
                listen.copy(source = ListenHistory.Source.YOUTUBE),
                lbOn = true,
                fmOn = true,
                allowYt = true,
                allowOffline = true,
            ),
        )
    }
}
