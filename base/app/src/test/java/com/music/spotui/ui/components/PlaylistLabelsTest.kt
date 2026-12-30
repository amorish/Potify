package com.music.spotui.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistLabelsTest {
    @Test
    fun detectsMadeForYouDistinctFromEditorialSpotify() {
        assertTrue(PlaylistLabels.isSpotifyMadeForYou("Fleetwood Mac Mix", "Spotify"))
        assertTrue(PlaylistLabels.isSpotifyMadeForYou("Fleetwood Mac Radio", "Spotify"))
        assertTrue(PlaylistLabels.isSpotifyMadeForYou("Discover Weekly", "Made for you"))
        assertTrue(PlaylistLabels.isSpotifyMadeForYou("Daily Mix 1", "Spotify"))
        assertFalse(PlaylistLabels.isSpotifyMadeForYou("This Is Fleetwood Mac", "Spotify"))
        assertFalse(PlaylistLabels.isSpotifyMadeForYou("Viral Hits", "Spotify"))
        assertFalse(PlaylistLabels.isSpotifyMadeForYou("My Rock Mix", "Alice"))
    }

    @Test
    fun stripsDuplicatePlaylistPrefixAndFormatsSubtitles() {
        assertEquals(
            "Playlist • Spotify • Made for you",
            PlaylistLabels.searchSubtitle("Playlist • Spotify", "Fleetwood Mac Mix", "Playlist", "Made for you"),
        )
        assertEquals(
            "Playlist • Spotify",
            PlaylistLabels.searchSubtitle("Playlist • Playlist • Spotify", "This Is Fleetwood Mac", "Playlist", "Made for you"),
        )
        assertEquals(
            "Playlist • Umut",
            PlaylistLabels.searchSubtitle("Playlist • Umut", "UNIQUE!", "Playlist", "Made for you"),
        )
        assertEquals(
            "Playlist",
            PlaylistLabels.searchSubtitle("Playlist", "Greatest Hits", "Playlist", "Made for you"),
        )
    }
}
