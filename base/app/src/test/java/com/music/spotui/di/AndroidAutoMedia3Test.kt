package com.music.spotui.di

import android.app.Application
import android.net.Uri
import app.myspoti.engine.BuildConfig
import app.myspoti.host.android.AutoMediaType
import app.myspoti.host.android.PlaybackService
import com.music.spotui.data.preferences.AndroidAutoPrefs
import com.music.spotui.radio.RadioStation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AndroidAutoMedia3Test {
    @Test fun rootTabsAlwaysExactFourAndDefaultOffline() {
        val ctx = RuntimeEnvironment.getApplication()
        AndroidAutoPrefs.setFourthTab(ctx, AndroidAutoPrefs.FourthTab.OFFLINE)
        assertEquals(
            listOf("quick_picks", "playlists", "albums", "offline"),
            AndroidAutoPrefs.rootTabIds(),
        )
        AndroidAutoPrefs.setFourthTab(ctx, AndroidAutoPrefs.FourthTab.RADIO)
        assertEquals(
            listOf("quick_picks", "playlists", "albums", "radio"),
            AndroidAutoPrefs.rootTabIds(),
        )
        AndroidAutoPrefs.setFourthTab(ctx, AndroidAutoPrefs.FourthTab.OFFLINE)
    }

    @Test fun dynamicCommandButtonSlotsFollowMediaType() {
        assertEquals(
            listOf(PlaybackService.ACTION_SHUFFLE, PlaybackService.ACTION_LIKE, PlaybackService.ACTION_REPEAT),
            PlaybackService.customActionOrder(AutoMediaType.MUSIC),
        )
        assertEquals(
            listOf(
                PlaybackService.ACTION_BACK_15,
                PlaybackService.ACTION_FORWARD_30,
                PlaybackService.ACTION_SPEED,
                PlaybackService.ACTION_BOOKMARK,
            ),
            PlaybackService.customActionOrder(AutoMediaType.AUDIOBOOK),
        )
        assertEquals(
            PlaybackService.customActionOrder(AutoMediaType.AUDIOBOOK),
            PlaybackService.customActionOrder(AutoMediaType.PODCAST),
        )
        assertEquals(
            listOf(PlaybackService.ACTION_LIKE, PlaybackService.ACTION_RADIO_RETRY),
            PlaybackService.customActionOrder(AutoMediaType.LIVE_RADIO),
        )
        assertTrue(PlaybackService.isAutoController("com.google.android.projection.gearhead"))
        assertFalse(PlaybackService.isAutoController("com.example.random"))
    }

    @Test fun artworkProviderUsesContentAuthorityAndBlocksWritesAndTraversal() {
        val station = RadioStation(
            stationUuid = "uuid-123",
            name = "Test FM",
            streamUrl = "https://stream.example/live.mp3",
            homepage = "",
            favicon = "",
            tags = listOf("jazz"),
            country = "US",
            countryCode = "US",
            language = "english",
            codec = "MP3",
            bitrateKbps = 128,
            votes = 1,
            clickCount = 1,
            lastCheckOk = true,
            hls = false,
        )
        val uri = ArtworkProvider.uriForRadioCover(station)
        assertEquals("content", uri.scheme)
        assertEquals("${BuildConfig.APPLICATION_ID}.artwork", uri.authority)
        assertEquals("radio", uri.lastPathSegment)

        val provider = ArtworkProvider()
        val writeRejected = runCatching {
            provider.openFile(uri, "w")
        }.exceptionOrNull()
        assertTrue(writeRejected is SecurityException)

        assertNull(provider.openFile(Uri.parse("content://${BuildConfig.APPLICATION_ID}.artwork/cover?f=../../secret"), "r"))
    }
}
