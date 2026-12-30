package com.music.spotui.ui.components

import app.myspoti.api.ArtistRef
import app.myspoti.api.CreditRole
import app.myspoti.api.Credits
import org.junit.Assert.assertEquals
import org.junit.Test

class TrackCreditsTest {
    @Test
    fun mergesDuplicateContributorsAcrossRoles() {
        val credits = Credits(
            listOf(
                CreditRole("Main Artist", listOf(ArtistRef("spotify:artist:1", "Taylor Swift"))),
                CreditRole("Composer", listOf(ArtistRef("spotify:artist:1", "Taylor Swift"), ArtistRef("spotify:artist:2", "Jack Antonoff"))),
                CreditRole("Producer", listOf(ArtistRef("spotify:artist:1", "Taylor Swift"), ArtistRef("", "Joe Alwyn"))),
            ),
        )
        val grouped = groupTrackCredits(credits)
        assertEquals(3, grouped.size)
        assertEquals("Taylor Swift", grouped[0].name)
        assertEquals("Main Artist • Composer • Producer", grouped[0].rolesLine)
        assertEquals("Jack Antonoff", grouped[1].name)
        assertEquals("Composer", grouped[1].rolesLine)
        assertEquals("Joe Alwyn", grouped[2].name)
        assertEquals("Producer", grouped[2].rolesLine)
        assertEquals(0, primaryFollowableCreditIndex(grouped, "Taylor Swift, Jack Antonoff"))
    }

    @Test
    fun handlesEmptyCreditsAndFallbackArtistIndex() {
        assertEquals(emptyList<GroupedCredit>(), groupTrackCredits(null))
        val grouped = listOf(
            GroupedCredit("Unknown Writer", "", listOf("Writer")),
            GroupedCredit("Secondary Artist", "spotify:artist:99", listOf("Featured")),
        )
        assertEquals(1, primaryFollowableCreditIndex(grouped, "Missing Artist"))
    }

    @Test
    fun groupsIntoSpotifySectionsAndPreservesSources() {
        val credits = Credits(
            roles = listOf(
                CreditRole("Main Artist", listOf(ArtistRef("spotify:artist:1", "Taylor Swift")), group = "Artist"),
                CreditRole("Composer", listOf(ArtistRef("spotify:artist:2", "Jack Antonoff"), ArtistRef("spotify:artist:1", "Taylor Swift")), group = "Composition and lyrics"),
                CreditRole("Lyricist", listOf(ArtistRef("spotify:artist:2", "Jack Antonoff"), ArtistRef("spotify:artist:1", "Taylor Swift")), group = "Composition and lyrics"),
                CreditRole("Producer", listOf(ArtistRef("spotify:artist:2", "Jack Antonoff"), ArtistRef("", "Joe Alwyn")), group = "Production & Engineering"),
                CreditRole("Recording Engineer", listOf(ArtistRef("spotify:artist:2", "Jack Antonoff")), group = "Production & Engineering"),
                CreditRole("Strings", listOf(ArtistRef("", "Bobby Hawk"))),
            ),
            sources = listOf("Taylor Swift"),
        )
        val sections = groupTrackCreditSections(credits)
        assertEquals(
            listOf(
                CreditSectionKind.ARTIST,
                CreditSectionKind.COMPOSITION,
                CreditSectionKind.PRODUCTION,
                CreditSectionKind.PERFORMERS,
                CreditSectionKind.SOURCES,
            ),
            sections.map { it.kind },
        )
        assertEquals("Composer • Lyricist", sections[1].items.first().rolesLine)
        assertEquals("Producer • Recording Engineer", sections[2].items.first().rolesLine)
        assertEquals("Strings", sections[3].items.first().rolesLine)
        assertEquals("Taylor Swift", sections[4].items.first().name)
    }
}
