package com.music.spotui.ui.vibes

import com.music.spotui.data.entity.SongsModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VibesFeedLogicTest {
    private fun song(id: String, artist: String, title: String = "Track $id") = SongsModel(
        id = id.hashCode() and 0x7fffffff,
        title = title,
        album = "Album",
        singer = artist,
        coverUri = "",
        url = "spotify:track:$id",
        spotifyTrackId = id,
        durationMs = 180_000,
    )

    @Test fun excludesLikedPlaylistVersionsAndBalances20SlotCycle() {
        val forYou = (1..10).map { song("f$it", "ForYouArtist$it") }
        val youMayKnow = (1..8).map { song("k$it", "KnowArtist$it") }
        val trending = (1..8).map { song("tr$it", "TrendArtist$it") }
        val niche = (1..8).map { song("n$it", "NicheArtist$it") }
        val explore = (1..8).map { song("e$it", "ExploreArtist$it") }
        val excluded = setOf("f1", "e1")
        val shown = setOf("tr1")
        val out = VibesFeedLogic.interleaveCategories(
            forYou = forYou,
            youMayKnow = youMayKnow,
            trending = trending,
            niche = niche,
            explore = explore,
            excludedIds = excluded,
            alreadyShownIds = shown,
        )

        val ids = out.map { it.song.spotifyTrackId }
        assertFalse("f1" in ids)
        assertFalse("tr1" in ids)
        assertFalse("e1" in ids)

        val first20 = out.take(20)
        // Exact 20-slot split (50% taste-matched): FOR_YOU=30% (6), YOU_MAY_KNOW=20% (4), TRENDING=20% (4), NICHE=20% (4), EXPLORE=10% (2).
        assertEquals(6, first20.count { it.category == VibeCategory.FOR_YOU })
        assertEquals(4, first20.count { it.category == VibeCategory.YOU_MAY_KNOW })
        assertEquals(4, first20.count { it.category == VibeCategory.TRENDING })
        assertEquals(4, first20.count { it.category == VibeCategory.NICHE })
        assertEquals(2, first20.count { it.category == VibeCategory.EXPLORE })
    }

    @Test fun excludesDifferentAlbumRereleasesRemastersAndEditsByCanonicalKey() {
        val likedKey = VibesFeedLogic.canonicalTrackKey("Hybrid Song", "Linkin Park")
        assertEquals(likedKey, VibesFeedLogic.canonicalTrackKey("Hybrid Song (20th Anniversary Re-release)", "Linkin Park"))
        assertEquals(likedKey, VibesFeedLogic.canonicalTrackKey("Hybrid Song - 2020 Remaster", "Linkin Park"))
        assertEquals(likedKey, VibesFeedLogic.canonicalTrackKey("Hybrid Song [Deluxe Edition]", "Linkin Park, Guest"))
        assertEquals(likedKey, VibesFeedLogic.canonicalTrackKey("Hybrid Song - Slowed + Reverb", "Linkin Park"))
        assertEquals(likedKey, VibesFeedLogic.canonicalTrackKey("Hybrid Song (Lofi Remix)", "Linkin Park"))
        assertEquals(likedKey, VibesFeedLogic.canonicalTrackKey("Hybrid Song Super Speed", "Linkin Park"))

        val dupRerelease = song("dup1", "Linkin Park", title = "Hybrid Song (20th Anniversary Re-release)")
        val dupRemix = song("dup2", "Linkin Park", title = "Hybrid Song - Club Remix")
        val dupShown = song("dup3", "Other Artist", title = "Already Seen (Radio Edit)")
        val other = song("ok1", "Linkin Park", title = "Fresh Track")
        val out = VibesFeedLogic.interleaveCategories(
            forYou = listOf(dupRerelease, dupRemix, dupShown, other),
            youMayKnow = emptyList(),
            trending = emptyList(),
            niche = emptyList(),
            explore = emptyList(),
            excludedIds = emptySet(),
            excludedCanonicalKeys = setOf(likedKey),
            alreadyShownCanonicalKeys = setOf(VibesFeedLogic.canonicalTrackKey("Already Seen", "Other Artist")),
        )
        assertEquals(listOf("ok1"), out.map { it.song.spotifyTrackId })
    }

    @Test fun avoidsConsecutiveSameArtistWhenAlternativesExist() {
        val taste = listOf(
            song("a1", "Alpha"),
            song("a2", "Alpha"),
            song("b1", "Beta"),
            song("c1", "Gamma"),
        )
        val out = VibesFeedLogic.interleave(taste, emptyList(), emptySet())
        for (i in 0 until out.lastIndex) {
            val prev = VibesFeedLogic.primaryArtist(out[i].song.singer)
            val next = VibesFeedLogic.primaryArtist(out[i + 1].song.singer)
            assertTrue("Expected distinct consecutive artists at $i: $prev vs $next", prev != next)
        }
    }

    @Test fun bestStartAndFadeEnvelope() {
        assertEquals(0L, VibesFeedLogic.pickBestStartMs(30_000L))
        assertEquals(64_000L, VibesFeedLogic.pickBestStartMs(200_000L))
        assertEquals(0f, VibesFeedLogic.computeFadeGain(10_000L, 28_000L, muted = true), 0.001f)
        assertEquals(0.5f, VibesFeedLogic.computeFadeGain(600L, 28_000L, muted = false), 0.01f)
        assertEquals(1f, VibesFeedLogic.computeFadeGain(10_000L, 28_000L, muted = false), 0.001f)
        assertEquals(0.5f, VibesFeedLogic.computeFadeGain(27_250L, 28_000L, muted = false), 0.01f)
    }

    @Test fun filtersVariantEditionsWithoutBlockingOrdinaryTitles() {
        val okTitles = listOf("Midnight City", "Alive", "Delivery", "Demons", "Faster", "Cover Me", "Forever")
        okTitles.forEachIndexed { idx, t ->
            assertTrue("Should keep '$t'", VibesFeedLogic.isQualityClipCandidate(song("ok$idx", "Real Artist", title = t)))
        }

        val blocked = listOf(
            song("b1", "Party Band", title = "Midnight City (Karaoke Version)"),
            song("b2", "Ambient", title = "Soft Rain Sounds for Sleep"),
            song("b3", "TikTok Edit", title = "Track (Sped Up)"),
            song("b4", "Artist", title = "Song - 2011 Remaster"),
            song("b5", "Artist", title = "Song (20th Anniversary Edition)"),
            song("b6", "Artist", title = "Song (Remix)"),
            song("b7", "Artist", title = "Song - Slowed + Reverb"),
            song("b8", "Artist", title = "Song Lo-Fi"),
            song("b9", "Artist", title = "Song Lofi Chill"),
            song("b10", "Artist", title = "Song (Super Speed)"),
            song("b11", "Artist", title = "Song - Deluxe"),
            song("b12", "Artist", title = "Song (Live at Wembley)"),
            song("b13", "Artist", title = "Song (Acoustic)"),
            song("b14", "Intro", title = "Intro").copy(durationMs = 45_000),
        )
        blocked.forEach { s ->
            assertFalse("Should block '${s.title}'", VibesFeedLogic.isQualityClipCandidate(s))
        }
    }

    @Test fun rollingCooldownSuppressesRecentTrendingAndPrunesExpired() {
        val today = 20_500L
        val raw = mapOf(
            "recent" to (today - 2L),
            "border" to (today - 10L),
            "expired" to (today - 11L),
        )
        val pruned = VibesFeedLogic.pruneCooldownMap(raw, todayEpoch = today, maxAgeDays = 10L)
        assertEquals(setOf("recent", "border"), pruned.keys)
        val active = VibesFeedLogic.activeCooldownKeys(raw, todayEpoch = today, maxAgeDays = 10L)
        assertEquals(setOf("recent", "border"), active)
        assertFalse("expired" in active)
    }
}
