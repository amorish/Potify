package com.music.spotui.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioCoverMetadataParserTest {

    @Test
    fun extractsAmFmAndChannelFrequencies() {
        assertEquals("AM 820", RadioCoverMetadataParser.extractFrequency("KGNW AM 820 Seattle"))
        assertEquals("FM 98.5", RadioCoverMetadataParser.extractFrequency("Classic Rock 98.5 FM"))
        assertEquals("FM 104.3", RadioCoverMetadataParser.extractFrequency("Q104.3 New York"))
        assertEquals("Ch. 24", RadioCoverMetadataParser.extractFrequency("SiriusXM Ch. 24 Pop"))
        assertEquals("DAB+", RadioCoverMetadataParser.extractFrequency("BBC 6 Music DAB+"))
        assertNull(RadioCoverMetadataParser.extractFrequency("Midnight Ambient Stream"))
    }

    @Test
    fun extractsCallSignsAndKnownNetworksFirst() {
        assertEquals("WVSG", RadioCoverMetadataParser.extractMonogram("St. Gabriel Radio WVSG 820 AM"))
        assertEquals("KEXP", RadioCoverMetadataParser.extractMonogram("KEXP 90.3 FM Seattle"))
        assertEquals("BBC", RadioCoverMetadataParser.extractMonogram("The BBC Radio 4 Live"))
        assertEquals("NPR", RadioCoverMetadataParser.extractMonogram("NPR News Now"))
        assertEquals("WABC", RadioCoverMetadataParser.extractMonogram("WABC-FM Classic Hits"))
    }

    @Test
    fun stripsLeadingFillersForMonogram() {
        assertEquals("MJ", RadioCoverMetadataParser.extractMonogram("The Midnight Jazz"))
        assertEquals("PAR", RadioCoverMetadataParser.extractMonogram("Radio Live Online Paradise"))
        assertEquals("SCL", RadioCoverMetadataParser.extractMonogram("The Official Smooth Chill Lounge"))
    }

    @Test
    fun filtersSpamTagsAndBuildsCleanSubtitle() {
        val tag = RadioCoverMetadataParser.extractPrimaryTag(
            listOf("mp3", "128k", "hits", "http://example.com", "radio", "classic rock"),
        )
        assertEquals("classic rock", tag)

        val meta = RadioCoverMetadataParser.parse(
            stationUuid = "uuid-1",
            name = "Q104.3 Classic Rock FM",
            streamUrl = "https://example.com/stream.mp3",
            tags = listOf("mp3", "hits", "classic rock", "128k"),
            countryCode = "us",
        )
        assertEquals("US • CLASSIC ROCK", meta.subtitleLine)
        assertEquals("FM 104.3", meta.frequencyBadge)
        assertEquals(RadioCoverMetadataParser.GenrePalette.ROCK, meta.palette)
    }

    @Test
    fun detectsGenrePalettesAndHashesDeterministically() {
        val jazz = RadioCoverMetadataParser.parse("a", "Smooth Jazz Collective", "https://j.example", listOf("jazz"))
        assertEquals(RadioCoverMetadataParser.GenrePalette.JAZZ, jazz.palette)

        val elec = RadioCoverMetadataParser.parse("b", "Synthwave Radio", "https://e.example", listOf("electronic"))
        assertEquals(RadioCoverMetadataParser.GenrePalette.ELECTRONIC, elec.palette)

        val news = RadioCoverMetadataParser.parse("c", "Metro News Talk", "https://n.example", listOf("news", "talk"))
        assertEquals(RadioCoverMetadataParser.GenrePalette.NEWS_TALK, news.palette)

        val first = RadioCoverMetadataParser.parse("stable-uuid", "Unusual Station", "https://u.example", emptyList())
        val second = RadioCoverMetadataParser.parse("stable-uuid", "Unusual Station", "https://u.example", emptyList())
        assertEquals(first.palette, second.palette)
        assertEquals(first.seed, second.seed)
        assertNotNull(first.monogram)
    }

    @Test
    fun triggersFallbackForMissingBrokenOrSmallFavicons() {
        assertTrue(RadioCoverMetadataParser.shouldUseGeneratedCover(null))
        assertTrue(RadioCoverMetadataParser.shouldUseGeneratedCover(""))
        assertTrue(RadioCoverMetadataParser.shouldUseGeneratedCover("ftp://invalid/logo.png"))
        assertTrue(RadioCoverMetadataParser.shouldUseGeneratedCover("https://ok.example/logo.png", loadFailed = true))
        assertTrue(RadioCoverMetadataParser.shouldUseGeneratedCover("https://ok.example/logo.png", widthPx = 32, heightPx = 32))
        assertTrue(RadioCoverMetadataParser.shouldUseGeneratedCover("https://ok.example/logo.png", widthPx = 63, heightPx = 128))
        assertFalse(RadioCoverMetadataParser.shouldUseGeneratedCover("https://ok.example/logo.png", widthPx = 64, heightPx = 64))
        assertFalse(RadioCoverMetadataParser.shouldUseGeneratedCover("https://ok.example/logo.png", widthPx = 256, heightPx = 256))
        assertFalse(RadioCoverMetadataParser.shouldUseGeneratedCover(null, autoGenerateEnabled = false))
    }
}
