package com.music.spotui.data

import com.music.spotui.data.entity.ArtistsModel
import com.music.spotui.data.entity.LibraryEntry
import com.music.spotui.data.local.LibraryChip
import com.music.spotui.data.local.LibraryChips
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryChipsTest {
    private fun playlist(id: String) = LibraryEntry(spotifyId = id, name = id, subtitle = "", coverUri = "", isPlaylist = true)
    private fun album(id: String) = LibraryEntry(spotifyId = id, name = id, subtitle = "", coverUri = "", isPlaylist = false)
    private fun folder(id: String) = LibraryEntry(spotifyId = id, name = id, subtitle = "", coverUri = "", isPlaylist = false, folderUri = id)

    private val liked = playlist("liked")
    private val local = playlist("local")
    private val songIds = setOf("liked", "local")
    private val entries = listOf(liked, local, playlist("p1"), album("a1"), folder("f1"), playlist("p2"), album("a2"))
    private val artists = listOf(ArtistsModel("Adele", "", "1"), ArtistsModel("Zaz", "", "2"))

    private fun ids(chip: LibraryChip) = LibraryChips.apply(chip, entries, artists, songIds).first.map { it.spotifyId }

    @Test fun allKeepsEverything() {
        val (e, a) = LibraryChips.apply(LibraryChip.ALL, entries, artists, songIds)
        assertEquals(entries, e)
        assertEquals(artists, a)
    }

    @Test fun playlistsKeepPlaylistsAndFoldersButNotTheSongRows() =
        assertEquals(listOf("p1", "f1", "p2"), ids(LibraryChip.PLAYLISTS))

    @Test fun albumsKeepOnlyAlbums() = assertEquals(listOf("a1", "a2"), ids(LibraryChip.ALBUMS))

    @Test fun songsKeepLikedAndPhoneRows() = assertEquals(listOf("liked", "local"), ids(LibraryChip.SONGS))

    @Test fun artistsKeepOnlyTheArtists() {
        val (e, a) = LibraryChips.apply(LibraryChip.ARTISTS, entries, artists, songIds)
        assertEquals(emptyList<LibraryEntry>(), e)
        assertEquals(artists, a)
        assertEquals(emptyList<ArtistsModel>(), LibraryChips.apply(LibraryChip.ALBUMS, entries, artists, songIds).second)
    }

    @Test fun tappingTheChosenChipAgainShowsEverything() {
        assertEquals(LibraryChip.ALBUMS, LibraryChips.toggle(LibraryChip.ALL, LibraryChip.ALBUMS))
        assertEquals(LibraryChip.ARTISTS, LibraryChips.toggle(LibraryChip.ALBUMS, LibraryChip.ARTISTS))
        assertEquals(LibraryChip.ALL, LibraryChips.toggle(LibraryChip.ARTISTS, LibraryChip.ARTISTS))
    }

    @Test fun pinnedNewEpisodesIsNotDuplicatedInPodcastsOrLeakedIntoPlaylists() {
        val newEpRoot = playlist("new-episodes")
        val yourEp = playlist("your-episodes")
        val newEpShow = playlist("new-episodes").copy(coverUri = "https://img/show.jpg", pinned = true)
        val show1 = album("show:1")
        val podcastIds = setOf("your-episodes", "new-episodes")
        val all = entries + newEpRoot + yourEp

        val podcasts = LibraryChips.apply(
            LibraryChip.PODCASTS, all, artists, songIds,
            shows = listOf(newEpShow, show1), podcastIds = podcastIds, podcastsShown = true,
        ).first
        assertEquals(listOf("your-episodes", "new-episodes", "show:1"), podcasts.map { it.spotifyId })
        assertEquals("https://img/show.jpg", podcasts[1].coverUri)

        val playlists = LibraryChips.apply(
            LibraryChip.PLAYLISTS, all, artists, songIds,
            shows = listOf(newEpShow, show1), podcastIds = podcastIds, podcastsShown = true,
        ).first
        assertEquals(listOf("p1", "f1", "p2"), playlists.map { it.spotifyId })
    }
}
