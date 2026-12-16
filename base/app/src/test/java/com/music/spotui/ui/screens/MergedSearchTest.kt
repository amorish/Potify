/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.ui.screens

import com.music.spotui.data.entity.AlbumsModel
import com.music.spotui.data.entity.ArtistsModel
import com.music.spotui.data.entity.LibraryEntry
import com.music.spotui.data.entity.SearchResults
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.ui.viewmodel.YouTubeSearchResults
import com.music.spotui.video.YouTubeArtistRef
import com.music.spotui.video.YouTubeTrackItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MergedSearchTest {

    private fun song(id: Int, title: String) = SongsModel(
        id = id,
        title = title,
        album = "Album",
        singer = "Artist",
        coverUri = "",
        url = "track:$id",
    )

    private fun artist(id: String, name: String) = ArtistsModel(
        name = name,
        coverUri = "",
        id = id,
    )

    private fun album(id: Int, name: String) = AlbumsModel(
        id = id,
        artists = "Artist",
        coverUri = "",
        name = name,
        time = "2024",
    )

    private fun playlist(id: String, name: String) = LibraryEntry(
        spotifyId = id,
        name = name,
        subtitle = "Spotify",
        coverUri = "",
        isPlaylist = true,
    )

    private fun ytTrack(id: String, title: String, isVideo: Boolean = false) = YouTubeTrackItem(
        videoId = id,
        title = title,
        artist = "YT Artist",
        durationMs = 180_000L,
        isVideo = isVideo,
    )

    private val sampleSpotify = SearchResults(
        songs = listOf(song(1, "Sp Song 1"), song(2, "Sp Song 2"), song(3, "Sp Song 3")),
        artists = listOf(artist("sp1", "Daft Punk"), artist("sp2", "Justice")),
        albums = listOf(album(10, "Discovery")),
        playlists = (1..7).map { playlist("pl$it", "Playlist $it") },
    )

    private val sampleYt = YouTubeSearchResults(
        songs = listOf(ytTrack("ytS11111111", "YT Song 1"), ytTrack("ytS22222222", "YT Song 2")),
        artists = listOf(
            YouTubeArtistRef("UC_daft", "  daft punk  "),
            YouTubeArtistRef("UC_kavinsky", "Kavinsky"),
        ),
        videos = (1..7).map { ytTrack("ytV0000000$it", "YT Video $it", isVideo = true) },
    )

    @Test fun spotifySourceExcludesAllYouTubeRows() {
        val top = mergeSearchRows(sampleSpotify, sampleYt, SearchSource.Spotify, SearchFilter.Top)
        assertTrue(top.none { it is SearchRow.YtSong || it is SearchRow.YtArtist || it is SearchRow.YtVideo })
        assertTrue(top.any { it is SearchRow.Song })
        assertTrue(top.any { it is SearchRow.Artist })
        assertTrue(top.any { it is SearchRow.Album })
        assertEquals(5, top.count { it is SearchRow.Playlist })

        assertTrue(mergeSearchRows(sampleSpotify, sampleYt, SearchSource.Spotify, SearchFilter.Videos).isEmpty())
    }

    @Test fun youtubeSourceExcludesAllSpotifyRowsAndMapsEachFilter() {
        val top = mergeSearchRows(sampleSpotify, sampleYt, SearchSource.YouTube, SearchFilter.Top)
        assertTrue(top.all { it is SearchRow.YtSong || it is SearchRow.YtArtist || it is SearchRow.YtVideo })
        assertEquals(2, top.count { it is SearchRow.YtSong })
        assertEquals(2, top.count { it is SearchRow.YtArtist })
        assertEquals(7, top.count { it is SearchRow.YtVideo })

        val songs = mergeSearchRows(sampleSpotify, sampleYt, SearchSource.YouTube, SearchFilter.Songs)
        assertEquals(listOf("YT Song 1", "YT Song 2"), songs.map { (it as SearchRow.YtSong).item.title })
        assertEquals(listOf(0, 1), songs.map { (it as SearchRow.YtSong).indexInYtSongs })

        val artists = mergeSearchRows(sampleSpotify, sampleYt, SearchSource.YouTube, SearchFilter.Artists)
        assertEquals(2, artists.size)

        val videos = mergeSearchRows(sampleSpotify, sampleYt, SearchSource.YouTube, SearchFilter.Videos)
        assertEquals(7, videos.size)
        assertEquals((0..6).toList(), videos.map { (it as SearchRow.YtVideo).indexInYtVideos })

        assertTrue(mergeSearchRows(sampleSpotify, sampleYt, SearchSource.YouTube, SearchFilter.Albums).isEmpty())
    }

    @Test fun bothSourceInterleavesDedupesArtistsAndCapsTopVideos() {
        val top = mergeSearchRows(sampleSpotify, sampleYt, SearchSource.Both, SearchFilter.Top)

        // First cycle: 2 Spotify songs, 1 YT song, 1 Spotify artist, 1 deduped YT artist, 1 album, 1 video, 1 playlist
        assertTrue(top[0] is SearchRow.Song)
        assertTrue(top[1] is SearchRow.Song)
        assertTrue(top[2] is SearchRow.YtSong)
        assertTrue(top[3] is SearchRow.Artist)
        assertTrue(top[4] is SearchRow.YtArtist)

        // "  daft punk  " matches Spotify's "Daft Punk" -> deduped, leaving only "Kavinsky"
        val ytArtists = top.filterIsInstance<SearchRow.YtArtist>()
        assertEquals(listOf("Kavinsky"), ytArtists.map { it.artist.name })

        // Videos capped at 5 in Top, all 7 shown under Videos filter
        assertEquals(5, top.count { it is SearchRow.YtVideo })
        val videosOnly = mergeSearchRows(sampleSpotify, sampleYt, SearchSource.Both, SearchFilter.Videos)
        assertEquals(7, videosOnly.size)

        // Songs filter interleaves 2 Spotify songs per 1 YT song
        val songs = mergeSearchRows(sampleSpotify, sampleYt, SearchSource.Both, SearchFilter.Songs)
        assertEquals(5, songs.size)
        assertTrue(songs[0] is SearchRow.Song)
        assertTrue(songs[1] is SearchRow.Song)
        assertTrue(songs[2] is SearchRow.YtSong)
        assertTrue(songs[3] is SearchRow.Song)
        assertTrue(songs[4] is SearchRow.YtSong)

        // Artists filter lists Spotify artists first, then extra non-duplicate YouTube artists
        val artists = mergeSearchRows(sampleSpotify, sampleYt, SearchSource.Both, SearchFilter.Artists)
        assertEquals(3, artists.size)
        assertEquals("Daft Punk", (artists[0] as SearchRow.Artist).artist.name)
        assertEquals("Justice", (artists[1] as SearchRow.Artist).artist.name)
        assertEquals("Kavinsky", (artists[2] as SearchRow.YtArtist).artist.name)
    }

    @Test fun youtubeSearchResultsIsEmptyReflectsAllThreeBuckets() {
        assertTrue(YouTubeSearchResults().isEmpty())
        assertFalse(YouTubeSearchResults(songs = listOf(ytTrack("ytS11111111", "S"))).isEmpty())
        assertFalse(YouTubeSearchResults(artists = listOf(YouTubeArtistRef("UC1", "A"))).isEmpty())
        assertFalse(YouTubeSearchResults(videos = listOf(ytTrack("ytV11111111", "V", isVideo = true))).isEmpty())
    }

    @Test fun radioSourceExcludesSpotifyAndYouTubeRowsAcrossAllFilters() {
        for (filter in SearchFilter.entries) {
            assertTrue(mergeSearchRows(sampleSpotify, sampleYt, SearchSource.Radio, filter).isEmpty())
        }
    }
}
