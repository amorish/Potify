package com.music.spotui.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

class ListenHistoryArtistsTest {
    @Test
    fun splitsOnlyWhenNamesAndIdsAgree() {
        assertEquals(listOf("A", "B"), ListenHistory.artistsOf("A, B", listOf("1", "2")))
        assertEquals(listOf("Tyler, The Creator"), ListenHistory.artistsOf("Tyler, The Creator", listOf("1")))
        assertEquals(listOf("A, B"), ListenHistory.artistsOf("A, B", emptyList()))
    }

    @Test
    fun everyCreditedArtistCountsTheListen() {
        fun l(artists: List<String>) = ListenHistory.Listen(0, "k", "t", artists.joinToString(", "), "", "", 60_000, ListenHistory.Source.SPOTIFY, artists)
        val top = ListenHistory.rankArtists(listOf(l(listOf("A", "B")), l(listOf("B")), l(listOf("C"))))
        assertEquals("B", top.first().name)
        assertEquals(2, top.first().count)
        assertEquals(setOf("A", "B", "C"), top.map { it.name }.toSet())
    }

    @Test
    fun mergeWithRemoteDeduplicatesSameDayLocalSpotifyPlaysAndCountsRemotePlays() {
        val zone = java.util.TimeZone.getTimeZone("UTC")
        val dayMidnight = 1_765_584_000_000L // 2025-12-13 00:00:00 UTC
        val local = listOf(
            ListenHistory.Listen(dayMidnight + 3_600_000L, "spotify:track:1", "Babydoll", "Dominic Fike", "", "", 180_000L, ListenHistory.Source.SPOTIFY, listOf("Dominic Fike")),
        )
        val remote = listOf(
            // Duplicate of same-day local Spotify play -> should NOT be double-counted
            ListenHistory.RemotePlay(dayMidnight, "spotify:track:1", "Babydoll", "Dominic Fike", "", 180_000L),
            // Play heard on another device -> SHOULD be added
            ListenHistory.RemotePlay(dayMidnight, "spotify:track:2", "Am I Dreaming", "Metro Boomin", "", 240_000L),
        )
        val merged = ListenHistory.mergeWithRemote(local, remote, nowMs = dayMidnight + 50_000_000L, zone = zone)
        assertEquals(2, merged.size)
        val recap = ListenHistory.recapBetweenFor(merged, dayMidnight, dayMidnight + 86_400_000L, limit = 10)
        assertEquals(7L, recap.minutes)
        assertEquals(2, recap.listens)
    }

    @Test
    fun clipsDurationCountsTowardMinutesWithoutPollutingTopLists() {
        val dayMidnight = 1_765_584_000_000L
        val listens = listOf(
            ListenHistory.Listen(dayMidnight + 1_000L, "spotify:track:1", "Song One", "Artist A", "Album A", "", 180_000L, ListenHistory.Source.SPOTIFY, listOf("Artist A")),
            ListenHistory.Listen(dayMidnight + 2_000L, ListenHistory.CLIPS_KEY, "", "", "", "", 120_000L, ListenHistory.Source.CLIPS, emptyList()),
        )
        val recap = ListenHistory.recapBetweenFor(listens, dayMidnight, dayMidnight + 86_400_000L, limit = 10)
        assertEquals(5L, recap.minutes)
        assertEquals(1, recap.listens)
        assertEquals(1, recap.topTracks.size)
        assertEquals(1, recap.topArtists.size)
        assertEquals(1, recap.uniqueTracks)
        assertEquals(1, recap.uniqueArtists)
    }

    @Test
    fun backupRoundTripValidatesChecksumAndSalvagesCorruptOrJsonl() {
        val dayMidnight = 1_765_584_000_000L
        val acctA = listOf(
            ListenHistory.Listen(dayMidnight + 1_000L, "spotify:track:1", "Track One", "Artist A", "Album A", "", 180_000L, ListenHistory.Source.SPOTIFY, listOf("Artist A")),
            ListenHistory.Listen(dayMidnight + 2_000L, ListenHistory.CLIPS_KEY, "", "", "", "", 90_000L, ListenHistory.Source.CLIPS, emptyList()),
        )
        val encoded = ListenHistory.encodeBackupJson(mapOf("acct-a" to acctA), exportedAtMs = dayMidnight + 5_000L)
        val decoded = ListenHistory.decodeBackupJson(encoded)
        assertEquals(true, decoded.checksumValid)
        assertEquals(false, decoded.unsupportedVersion)
        assertEquals(2, decoded.totalCount)
        assertEquals(2, decoded.accounts["acct-a"]?.size)

        // Newer version must be rejected safely without overwriting.
        val future = """{"format":"${ListenHistory.BACKUP_FORMAT}","version":${ListenHistory.BACKUP_VERSION + 1},"accounts":{}}"""
        assertEquals(true, ListenHistory.decodeBackupJson(future).unsupportedVersion)

        // Corrupt JSONL with a truncated tail still salvages valid lines.
        val partialJsonl = """
            {"at":${dayMidnight + 10_000L},"key":"spotify:track:9","title":"Good Song","artist":"Singer","album":"Alb","cover":"","ms":120000,"src":"SPOTIFY","artists":["Singer"]}
            {"at":123,"broken":
        """.trimIndent()
        val salvaged = ListenHistory.decodeBackupJson(partialJsonl)
        assertEquals(true, salvaged.salvaged)
        assertEquals(1, salvaged.totalCount)
        assertEquals("Good Song", salvaged.accounts[ListenHistory.DEFAULT_ACCOUNT_KEY]?.first()?.title)
    }
}
