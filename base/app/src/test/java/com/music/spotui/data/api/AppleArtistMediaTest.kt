package com.music.spotui.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppleArtistMediaTest {
    @Test
    fun parsesVideoAndTransparentPngLogo() {
        val json = """
            {
              "data": [{
                "id": "159260351",
                "type": "artists",
                "attributes": {
                  "name": "Taylor Swift",
                  "editorialArtwork": {
                    "musicContentColorLogoTrimmed": {
                      "width": 4826,
                      "height": 1264,
                      "url": "https://is1-ssl.mzstatic.com/image/thumb/lPXHgVOK2LRp_AkQZj_K8A/{w}x{h}bb.jpg"
                    }
                  },
                  "editorialVideo": {
                    "motionArtistWide16x9": {
                      "video": "https://mvod.itunes.apple.com/itunes-assets/HLSMusic211/master.m3u8"
                    }
                  }
                }
              }]
            }
        """.trimIndent()

        val media = AppleArtistMedia.parseArtistMedia(json)
        assertEquals("https://mvod.itunes.apple.com/itunes-assets/HLSMusic211/master.m3u8", media.videoUrl)
        assertTrue(media.logoUrl!!.endsWith(".png"))
        assertTrue(media.logoUrl!!.contains("800x"))
        assertEquals(media.logoUrl, media.preferredBadgeUrl)
        assertTrue(media.logoAspect in 3.7f..3.9f)
    }

    @Test
    fun picksExactNormalizedArtistMatch() {
        val json = """
            {
              "results": {
                "artists": {
                  "data": [
                    { "id": "1", "attributes": { "name": "Taylor Swift Tribute" } },
                    { "id": "159260351", "attributes": { "name": "Taylor Swift" } }
                  ]
                }
              }
            }
        """.trimIndent()

        assertEquals("159260351", AppleArtistMedia.pickMatchingArtistId(json, "taylor swift"))
        assertNull(AppleArtistMedia.pickMatchingArtistId(json, "Coldplay"))
    }

    @Test
    fun parsesWikidataSignatureOverLogoAndRewritesHttpsWidth() {
        val bothJson = """
            {
              "results": {
                "bindings": [{
                  "sig": { "value": "http://commons.wikimedia.org/wiki/Special:FilePath/Artist_sig.svg" },
                  "logo": { "value": "http://commons.wikimedia.org/wiki/Special:FilePath/Artist_logo.svg" }
                }]
              }
            }
        """.trimIndent()
        val sig = AppleArtistMedia.parseWikidataBadge(bothJson)
        assertEquals("https://commons.wikimedia.org/wiki/Special:FilePath/Artist_sig.svg?width=800", sig?.first)
        assertEquals(true, sig?.second)

        val logoOnlyJson = """
            {
              "results": {
                "bindings": [{
                  "logo": { "value": "http://commons.wikimedia.org/wiki/Special:FilePath/Band_logo.svg" }
                }]
              }
            }
        """.trimIndent()
        val logo = AppleArtistMedia.parseWikidataBadge(logoOnlyJson)
        assertEquals("https://commons.wikimedia.org/wiki/Special:FilePath/Band_logo.svg?width=800", logo?.first)
        assertEquals(false, logo?.second)

        val combined = AppleArtistMedia.ArtistMedia(signatureUrl = sig?.first, signatureIsMonochrome = true)
        assertEquals(sig?.first, combined.preferredBadgeUrl)
        assertEquals(true, combined.tintBadgeWhite)

        val withAppleLogo = combined.copy(logoUrl = "https://is1-ssl.mzstatic.com/logo.png")
        assertEquals("https://is1-ssl.mzstatic.com/logo.png", withAppleLogo.preferredBadgeUrl)
        assertEquals(false, withAppleLogo.tintBadgeWhite)
    }
}
