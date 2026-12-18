/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.video

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class YouTubeStreamPlaybackTest {

    @Test fun urlAndUriRoundTripPreservesVideoIdAndVideoFlag() {
        assertTrue(YouTubeStreamPlayback.isYouTubeUrl("ytstream:FGBhQbmPwH8"))
        assertTrue(YouTubeStreamPlayback.isYouTubeUrl("ytvideo:K0HSD_i2DvA"))
        assertFalse(YouTubeStreamPlayback.isYouTubeUrl("spotify:track:123"))

        assertEquals("FGBhQbmPwH8" to false, YouTubeStreamPlayback.parseUrl("ytstream:FGBhQbmPwH8"))
        assertEquals("K0HSD_i2DvA" to true, YouTubeStreamPlayback.parseUrl("ytvideo:K0HSD_i2DvA"))
        assertNull(YouTubeStreamPlayback.parseUrl("ytstream:"))

        val audioUri = YouTubeStreamPlayback.uri("FGBhQbmPwH8", isVideo = false)
        assertEquals(YouTubeStreamPlayback.SCHEME, audioUri.scheme)
        assertEquals("FGBhQbmPwH8", YouTubeStreamPlayback.videoIdOf(audioUri))
        assertFalse(YouTubeStreamPlayback.isVideoItem(audioUri))

        val videoUri = YouTubeStreamPlayback.uri("K0HSD_i2DvA", isVideo = true)
        assertEquals("K0HSD_i2DvA", YouTubeStreamPlayback.videoIdOf(videoUri))
        assertTrue(YouTubeStreamPlayback.isVideoItem(videoUri))
    }

    @Test fun stableLocalIdAvoidsRadioPlayerRangeAndIsNegative() {
        val id = YouTubeStreamPlayback.stableLocalId("K0HSD_i2DvA")
        assertTrue(id <= -2_000_000_000L)
        assertTrue(id > -3_000_000_000L)
    }

    @Test fun pickAudioStreamPrefersM4aOverOpusAndHighestBitrate() {
        val opusHigh = AudioStream.Builder()
            .setId("251")
            .setContent("https://example.com/opus.webm", true)
            .setMediaFormat(MediaFormat.WEBMA_OPUS)
            .setAverageBitrate(160)
            .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
            .build()
        val m4aLow = AudioStream.Builder()
            .setId("139")
            .setContent("https://example.com/low.m4a", true)
            .setMediaFormat(MediaFormat.M4A)
            .setAverageBitrate(48)
            .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
            .build()
        val m4aHigh = AudioStream.Builder()
            .setId("140")
            .setContent("https://example.com/high.m4a", true)
            .setMediaFormat(MediaFormat.M4A)
            .setAverageBitrate(128)
            .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
            .build()

        val picked = YouTubeStreamPlayback.pickAudioStream(listOf(opusHigh, m4aLow, m4aHigh))
        assertEquals("https://example.com/high.m4a", picked?.content)
    }

    private fun testSong(url: String, spotifyTrackId: String = "") = com.music.spotui.data.entity.SongsModel(
        id = 1,
        title = "Title",
        album = "Album",
        singer = "Artist",
        coverUri = "",
        url = url,
        spotifyTrackId = spotifyTrackId,
    )

    @Test fun videoIdFromSongResolvesYouTubeFormatsAndIgnoresSpotify() {
        val streamSong = testSong(url = "ytstream:5NV6Rdv1a3I")
        assertEquals("5NV6Rdv1a3I", YouTubeStreamPlayback.videoIdFromSong(streamSong))

        val videoSong = testSong(url = "ytvideo:K0HSD_i2DvA")
        assertEquals("K0HSD_i2DvA", YouTubeStreamPlayback.videoIdFromSong(videoSong))

        val localYtSong = testSong(url = "local:myspoti-yt://track/FGBhQbmPwH8?video=0")
        assertEquals("FGBhQbmPwH8", YouTubeStreamPlayback.videoIdFromSong(localYtSong))

        val catalogYtSong = testSong(url = "catalog:ytmusic:track:a5uQMwRMHcs")
        assertEquals("a5uQMwRMHcs", YouTubeStreamPlayback.videoIdFromSong(catalogYtSong))

        val fallbackSong = testSong(url = "local:999", spotifyTrackId = "")
        assertEquals("5NV6Rdv1a3I", YouTubeStreamPlayback.videoIdFromSong(fallbackSong, fallbackNowPlayingVideoId = "5NV6Rdv1a3I"))

        val spotifySong = testSong(url = "spotify:track:abc", spotifyTrackId = "abc")
        assertNull(YouTubeStreamPlayback.videoIdFromSong(spotifySong, fallbackNowPlayingVideoId = "5NV6Rdv1a3I"))
    }

    @Test fun deduplicateStationTracksPreventsSeenAndConsecutiveRepeats() {
        val a = YouTubeTrackItem("vidAAAAAAA1", "A", "Artist")
        val b = YouTubeTrackItem("vidBBBBBBB2", "B", "Artist")
        val c = YouTubeTrackItem("vidCCCCCCC3", "C", "Artist")
        val dupA = YouTubeTrackItem("vidAAAAAAA1", "A dup", "Artist")
        val dupB = YouTubeTrackItem("vidBBBBBBB2", "B dup", "Artist")

        val result = YouTubeStreamPlayback.deduplicateStationTracks(
            candidates = listOf(a, b, b, c, dupA, dupB),
            existingVideoIds = setOf("vidAAAAAAA1"),
            lastVideoId = "vidAAAAAAA1",
        )
        assertEquals(listOf("vidBBBBBBB2", "vidCCCCCCC3"), result.map { it.videoId })
    }

    @Test fun shouldFetchStationContinuationTriggersBelowThreeRemainingOnly() {
        assertTrue(YouTubeStreamPlayback.shouldFetchStationContinuation(remainingAfterCurrent = 0, continuationExhausted = false, isStationActive = true))
        assertTrue(YouTubeStreamPlayback.shouldFetchStationContinuation(remainingAfterCurrent = 1, continuationExhausted = false, isStationActive = true))
        assertTrue(YouTubeStreamPlayback.shouldFetchStationContinuation(remainingAfterCurrent = 2, continuationExhausted = false, isStationActive = true))
        assertFalse(YouTubeStreamPlayback.shouldFetchStationContinuation(remainingAfterCurrent = 3, continuationExhausted = false, isStationActive = true))
        assertFalse(YouTubeStreamPlayback.shouldFetchStationContinuation(remainingAfterCurrent = 1, continuationExhausted = true, isStationActive = true))
        assertFalse(YouTubeStreamPlayback.shouldFetchStationContinuation(remainingAfterCurrent = 0, continuationExhausted = false, isStationActive = false))
    }

    @Test fun trackStationContextUriDifferentiatesTrackRadio() {
        val trackUri = YouTubeStreamPlayback.trackStationContextUri("5NV6Rdv1a3I")
        assertTrue(trackUri.startsWith(YouTubeStreamPlayback.STATION_CONTEXT_PREFIX))
        assertTrue(YouTubeStreamPlayback.isTrackStationUri(trackUri))

        val artistUri = YouTubeStreamPlayback.stationContextUri("UC123", "RDEM123")
        assertTrue(artistUri.startsWith(YouTubeStreamPlayback.STATION_CONTEXT_PREFIX))
        assertFalse(YouTubeStreamPlayback.isTrackStationUri(artistUri))
    }

    @Test fun recentStationSeedsFiltersToYouTubeItemsFromPrefs() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        com.music.spotui.data.preferences.clearRecentItems(context)
        com.music.spotui.data.preferences.addRecentItem(
            context,
            com.music.spotui.data.preferences.RecentItem(
                type = "song",
                key = "sp1",
                name = "Spotify Track",
                singer = "Artist",
                songUrl = "spotify:track:sp1",
                spotifyTrackId = "sp1",
            ),
        )
        com.music.spotui.data.preferences.addRecentItem(
            context,
            com.music.spotui.data.preferences.RecentItem(
                type = "song",
                key = "ytstream:5NV6Rdv1a3I",
                name = "Get Lucky",
                singer = "Daft Punk",
                songUrl = "ytstream:5NV6Rdv1a3I",
                durationMs = 248_000,
            ),
        )

        val seeds = YouTubeStreamPlayback.recentStationSeeds(context, limit = 10)
        assertEquals(1, seeds.size)
        assertEquals("5NV6Rdv1a3I", seeds[0].videoId)
        assertEquals("Get Lucky", seeds[0].title)
        assertEquals("Daft Punk", seeds[0].artist)
        assertEquals(248_000L, seeds[0].durationMs)
    }
}
