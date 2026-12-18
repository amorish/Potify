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

    @Test fun audiobooksPillUnifiesSpotifyAndLocalAndExcludesFromOtherPills() {
        val spBook = LibraryEntry(
            spotifyId = "show:spbook1",
            name = "Dune",
            subtitle = "Audiobook • Frank Herbert",
            coverUri = "",
            isPlaylist = false,
            uri = "spotify:audiobook:spbook1",
            ownerUri = "spotify:user:me",
        )
        val localBook = LibraryEntry(
            spotifyId = LibraryChips.LOCAL_AUDIOBOOK_PREFIX + "book:local1",
            name = "Sherlock Holmes",
            subtitle = "Arthur Conan Doyle",
            coverUri = "",
            isPlaylist = false,
            uri = "local-audiobook:book:local1",
        )
        val podShow = LibraryEntry(
            spotifyId = "show:pod1",
            name = "Tech Podcast",
            subtitle = "Podcast",
            coverUri = "",
            isPlaylist = false,
            uri = "spotify:show:pod1",
        )
        val all = entries + spBook

        val books = LibraryChips.apply(
            LibraryChip.AUDIOBOOKS, all, artists, songIds,
            myId = "me",
            shows = listOf(podShow, spBook),
            audiobooks = listOf(spBook, localBook),
        ).first
        assertEquals(listOf("show:spbook1", LibraryChips.LOCAL_AUDIOBOOK_PREFIX + "book:local1"), books.map { it.spotifyId })

        assertEquals(emptyList<String>(), LibraryChips.apply(LibraryChip.PODCASTS, all, artists, songIds, shows = listOf(podShow, spBook), audiobooks = listOf(localBook)).first.filter { LibraryChips.isAudiobook(it) }.map { it.spotifyId })
        assertEquals(listOf("a1", "a2"), LibraryChips.apply(LibraryChip.ALBUMS, all, artists, songIds, shows = listOf(spBook), audiobooks = listOf(localBook)).first.map { it.spotifyId })
        assertEquals(listOf("p1", "f1", "p2"), LibraryChips.apply(LibraryChip.PLAYLISTS, all, artists, songIds, shows = listOf(spBook), audiobooks = listOf(localBook)).first.map { it.spotifyId })
        assertEquals(emptyList<String>(), LibraryChips.apply(LibraryChip.BY_ME, all, artists, songIds, myId = "me", shows = listOf(spBook), audiobooks = listOf(localBook)).first.map { it.spotifyId })
        assertEquals(emptyList<LibraryEntry>(), LibraryChips.apply(LibraryChip.ARTISTS, all, artists, songIds, shows = listOf(spBook), audiobooks = listOf(localBook)).first)
    }
}
