/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.di

import app.myspoti.host.android.NowPlayingInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AutoBrowserTest {
    @Test
    fun resolvesSpotifyImageAndMosaicUris() {
        assertEquals(
            "https://i.scdn.co/image/ab67616d0000b2731234",
            ArtworkProvider.resolveSpotifyImageUrl("spotify:image:ab67616d0000b2731234"),
        )
        assertEquals(
            "https://mosaic.scdn.co/640/aaaabbbbccccdddd",
            ArtworkProvider.resolveSpotifyImageUrl("spotify:mosaic:aaaa:bbbb:cccc:dddd"),
        )
        assertTrue(ArtworkProvider.allowed("https://i.scdn.co/image/abc"))
        assertTrue(ArtworkProvider.allowed("https://mosaic.scdn.co/640/abc"))
    }

    @Test
    fun rejectsUnsafeArtworkUrls() {
        assertFalse(ArtworkProvider.allowed("file://i.scdn.co/data/data/app.potify.dev/files/secret"))
        assertFalse(ArtworkProvider.allowed("http://i.scdn.co/image/abc"))
        assertFalse(ArtworkProvider.allowed("https://evil.example/image.jpg"))
        assertNull(ArtworkProvider.uriFor("file://i.scdn.co/etc/passwd"))
        assertNull(ArtworkProvider.uriFor("https://evil.example/x.png"))
    }

    @Test
    fun mapsContextUrisToAutoNodes() {
        assertEquals("liked", AutoBrowser.nodeOf("spotify:collection:tracks"))
        assertEquals("pl:37i9dQZF1DXcBWIGoYBM5M", AutoBrowser.nodeOf("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M"))
        assertEquals("al:4aawyAB9vmqN3uQ7FjRGTy", AutoBrowser.nodeOf("spotify:album:4aawyAB9vmqN3uQ7FjRGTy"))
        assertNull(AutoBrowser.nodeOf("spotify:show:1234"))
    }

    @Test
    fun nowPlayingSameAsTracksRepeatAndSmartShuffle() {
        val base = NowPlayingInfo("id", "Song", "Artist", "Album", "https://i.scdn.co/image/x", 180_000, 0, true)
        assertTrue(base.sameAs(base.copy(positionMs = 15_000)))
        assertFalse(base.sameAs(base.copy(repeatMode = 1)))
        assertFalse(base.sameAs(base.copy(smartShuffle = true)))
    }
}
