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
}
