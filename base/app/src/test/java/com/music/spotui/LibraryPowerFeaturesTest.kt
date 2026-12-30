package com.music.spotui

import com.music.spotui.data.api.PlaylistDuplicates
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.preferences.BlockedArtistMatcher
import com.music.spotui.di.LocalQueueOrder
import com.music.spotui.di.ShuffleOrder
import com.music.spotui.extensions.AudioRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryPowerFeaturesTest {
    private fun song(
        id: Int,
        title: String,
        singer: String,
        trackId: String = "t$id",
        album: String = "Album",
        rowUid: String = "r$id",
    ) = SongsModel(
        id = id,
        title = title,
        album = album,
        singer = singer,
        coverUri = "",
        url = "spotify:track:$trackId",
        spotifyTrackId = trackId,
        rowUid = rowUid,
    )

    @Test
    fun blockedArtistMatcherHandlesCreditsDiacriticsAndNoFalseSubstringMatch() {
        val blocked = setOf(BlockedArtistMatcher.normalize("Rosalía"), BlockedArtistMatcher.normalize("Al"))
        assertTrue(BlockedArtistMatcher.matches("Rosalia", blocked))
        assertTrue(BlockedArtistMatcher.matches("The Weeknd, Rosalía", blocked))
        assertTrue(BlockedArtistMatcher.matches("Drake feat. Rosalía", blocked))
        assertTrue(BlockedArtistMatcher.matches("Artist One & Al", blocked))
        assertFalse(BlockedArtistMatcher.matches("Alicia Keys", blocked))
    }

    @Test
    fun spaceByArtistPreservesAllTracksAndSeparatesConsecutiveSameArtists() {
        val songs = listOf(
            song(1, "A1", "Artist A"),
            song(2, "A2", "Artist A"),
            song(3, "A3", "Artist A"),
            song(4, "B1", "Artist B"),
            song(5, "B2", "Artist B"),
            song(6, "C1", "Artist C"),
            song(7, "D1", "Artist D"),
        )
        val spaced = ShuffleOrder.spaceByArtist(songs, { ShuffleOrder.primaryArtistKey(it.singer) }, keepFirst = true)
        assertEquals(songs.size, spaced.size)
        assertEquals(songs.map { it.id }.toSet(), spaced.map { it.id }.toSet())
        assertEquals(1, spaced.first().id)
        for (i in 1 until spaced.size) {
            assertTrue(
                "Expected no back-to-back same artist at index $i: $spaced",
                ShuffleOrder.primaryArtistKey(spaced[i - 1].singer) != ShuffleOrder.primaryArtistKey(spaced[i].singer),
            )
        }
    }

    @Test
    fun spaceByArtistHandlesDominantArtistSafely() {
        val songs = listOf(
            song(1, "A1", "Artist A"),
            song(2, "A2", "Artist A"),
            song(3, "A3", "Artist A"),
            song(4, "B1", "Artist B"),
        )
        val spaced = ShuffleOrder.spaceByArtist(songs, { ShuffleOrder.primaryArtistKey(it.singer) }, keepFirst = true)
        assertEquals(4, spaced.size)
        assertEquals(songs.map { it.id }.toSet(), spaced.map { it.id }.toSet())
        assertEquals("Artist B", spaced[1].singer)
    }

    @Test
    fun localQueueOrderShuffledWholeKeepsCurrentAndQueuedAndSpacesRest() {
        val s0 = song(0, "Start", "Artist Z")
        val q1 = song(1, "Queued", "Artist Z")
        val a1 = song(2, "A1", "Artist A")
        val a2 = song(3, "A2", "Artist A")
        val b1 = song(4, "B1", "Artist B")
        val c1 = song(5, "C1", "Artist C")
        val queuedSet = setOf(q1)
        val out = LocalQueueOrder.shuffledWhole(
            order = listOf(s0, q1, a1, a2, b1, c1),
            cur = 0,
            isQueued = { it in queuedSet },
            artistKey = { ShuffleOrder.primaryArtistKey(it.singer) },
            shuffle = { it },
        )
        assertEquals(s0, out[0])
        assertEquals(q1, out[1])
        val rest = out.drop(2)
        assertEquals(4, rest.size)
        assertTrue(ShuffleOrder.primaryArtistKey(rest[0].singer) != ShuffleOrder.primaryArtistKey(rest[1].singer))
    }

    @Test
    fun duplicateCleanerGroupsExactAndVariantCopiesAndPicksBestKeep() {
        val tracks = listOf(
            song(1, "Dreams - 2004 Remaster", "Fleetwood Mac", trackId = "d_remaster"),
            song(2, "Dreams", "Fleetwood Mac", trackId = "d_orig"),
            song(3, "Yellow", "Coldplay", trackId = "y_1"),
            song(4, "Yellow", "Coldplay", trackId = "y_1"),
            song(5, "Unique Song", "Artist X", trackId = "u_1"),
        )
        val allGroups = PlaylistDuplicates.scan(tracks, exactOnly = false, likedIds = setOf("d_orig"))
        assertEquals(2, allGroups.size)
        val dreamsGroup = allGroups.first { !it.exact }
        assertEquals(1, dreamsGroup.defaultKeepIndex) // Prefers liked original over remaster.

        val yellowGroup = allGroups.first { it.exact }
        assertEquals(2, yellowGroup.defaultKeepIndex)

        val exactOnlyGroups = PlaylistDuplicates.scan(tracks, exactOnly = true)
        assertEquals(1, exactOnlyGroups.size)
        assertEquals(yellowGroup.key, exactOnlyGroups.single().key)
    }

    @Test
    fun continuationRespectsBlockedArtistPredicate() {
        val radio = listOf(
            song(1, "Allowed", "Good Artist", trackId = "g1"),
            song(2, "Blocked", "Bad Artist", trackId = "b1"),
        )
        val filtered = AudioRoute.continuation(radio, queued = emptyList()) { it.singer == "Bad Artist" }
        assertEquals(listOf("g1"), filtered.map { it.spotifyTrackId })
    }

    @Test
    fun smartShuffleFilterExcludesPlaylistQueueVariantsAndBlockedArtists() {
        val recs = listOf(
            song(1, "In Queue", "Artist Q", trackId = "q1"),
            song(2, "Dreams - 2004 Remaster", "Fleetwood Mac", trackId = "d_rem"),
            song(3, "Blocked Track", "Bad Artist", trackId = "b1"),
            song(4, "Fresh Discovery", "New Artist", trackId = "fresh1"),
            song(5, "Fresh Discovery - Deluxe", "New Artist", trackId = "fresh1_deluxe"),
        )
        val out = com.music.spotui.ui.screens.SmartShuffle.filterOutsideQueue(
            recs = recs,
            excludedIds = setOf("p1", "q1"),
            excludedCanonicalKeys = setOf(com.music.spotui.ui.vibes.VibesFeedLogic.canonicalTrackKey("Dreams", "Fleetwood Mac")),
            isBlockedArtist = { it.singer == "Bad Artist" },
        )
        assertEquals(listOf("fresh1"), out.map { it.spotifyTrackId })
    }

    @Test
    fun libraryChipsFilterEpisodesRadioShowsAndByMeAccurately() {
        val entries = listOf(
            com.music.spotui.data.entity.LibraryEntry("liked", "Liked Songs", "", "", isPlaylist = true),
            com.music.spotui.data.entity.LibraryEntry("live radio", "Live Radio", "", "", isPlaylist = true),
            com.music.spotui.data.entity.LibraryEntry("episodes", "Your Episodes", "", "", isPlaylist = true),
            com.music.spotui.data.entity.LibraryEntry("pl1", "My Mix", "", "", isPlaylist = true, ownerUri = "spotify:user:Alice"),
            com.music.spotui.data.entity.LibraryEntry("pl2", "Other Mix", "", "", isPlaylist = true, ownerUri = "spotify:user:bob"),
            com.music.spotui.data.entity.LibraryEntry("pl3", "Username Only", "", "", isPlaylist = true, ownerUri = "alice"),
            com.music.spotui.data.entity.LibraryEntry("alb1", "Rumours", "", "", isPlaylist = false),
            com.music.spotui.data.entity.LibraryEntry("show:123", "Some Show", "", "", isPlaylist = false),
        )
        val songIds = setOf("liked")
        val otherIds = setOf("live radio")
        val podcastIds = setOf("episodes")

        val playlists = com.music.spotui.data.local.LibraryChips.apply(
            com.music.spotui.data.local.LibraryChip.PLAYLISTS, entries, emptyList(), songIds,
            myId = "alice", podcastIds = podcastIds, otherIds = otherIds,
        ).first.map { it.spotifyId }
        assertEquals(listOf("pl1", "pl2", "pl3"), playlists)

        val songs = com.music.spotui.data.local.LibraryChips.apply(
            com.music.spotui.data.local.LibraryChip.SONGS, entries, emptyList(), songIds,
            myId = "alice", podcastIds = podcastIds, otherIds = otherIds,
        ).first.map { it.spotifyId }
        assertEquals(listOf("liked"), songs)

        val byMe = com.music.spotui.data.local.LibraryChips.apply(
            com.music.spotui.data.local.LibraryChip.BY_ME, entries, emptyList(), songIds,
            myId = "alice", podcastIds = podcastIds, otherIds = otherIds,
        ).first.map { it.spotifyId }
        assertEquals(listOf("pl1", "pl3"), byMe)

        val albums = com.music.spotui.data.local.LibraryChips.apply(
            com.music.spotui.data.local.LibraryChip.ALBUMS, entries, emptyList(), songIds,
            myId = "alice", podcastIds = podcastIds, otherIds = otherIds,
        ).first.map { it.spotifyId }
        assertEquals(listOf("alb1"), albums)
    }

    @Test
    fun collectionGroupingAndSongCountSortWorkAccurately() {
        val items = listOf(
            com.music.spotui.ui.components.CollectionGroupItem("t1", "Song 1", "Alpha, Guest", "Alb X", albumId = "ax", bytes = 100, addedAt = 1),
            com.music.spotui.ui.components.CollectionGroupItem("t2", "Song 2", "Alpha", "Alb X", albumId = "ax", bytes = 200, addedAt = 2),
            com.music.spotui.ui.components.CollectionGroupItem("t3", "Song 3", "Beta", "Alb Y", albumId = "ay", bytes = 500, addedAt = 3),
        )
        val byArtistCount = com.music.spotui.ui.components.groupCollectionByArtist(
            items,
            com.music.spotui.ui.components.CollectionSortOrder(com.music.spotui.ui.components.CollectionSort.SONG_COUNT),
        )
        assertEquals(listOf("Alpha", "Beta"), byArtistCount.map { it.name })
        assertEquals(listOf(2, 1), byArtistCount.map { it.songCount })

        val byAlbumReversed = com.music.spotui.ui.components.groupCollectionByAlbum(
            items,
            com.music.spotui.ui.components.CollectionSortOrder(com.music.spotui.ui.components.CollectionSort.SONG_COUNT, reversed = true),
        )
        assertEquals(listOf("Alb Y", "Alb X"), byAlbumReversed.map { it.name })
    }

    @Test
    fun smartShuffleInterleaveSpansLongPlaylistAndTracksOnlyInsertedIds() {
        val ordered = (1..90).map { song(it, "Song $it", "Artist $it", trackId = "p$it") }
        val recs = (1..40).map { song(100 + it, "Rec $it", "RecArtist $it", trackId = "r$it") }
        val (mixed, inserted) = com.music.spotui.ui.screens.SmartShuffle.interleaveSmartShuffle(ordered, recs, every = 3)
        // 90 tracks / 3 = 30 slots filled across the full playlist, leaving 10 unused tail recs out.
        assertEquals(120, mixed.size)
        assertEquals(30, inserted.size)
        assertEquals((1..30).map { "r$it" }.toSet(), inserted)
        assertEquals("r1", mixed[3].spotifyTrackId)
        assertEquals("r30", mixed[119].spotifyTrackId)
    }
}
