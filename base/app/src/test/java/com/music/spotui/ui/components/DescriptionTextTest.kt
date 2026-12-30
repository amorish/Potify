package com.music.spotui.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class DescriptionTextTest {
    @Test
    fun preservesArtistAndPlaylistLinks() {
        val html = """<a href="spotify:artist:3WrFJ7ztbogyGnTHbHJFl2">Elton John</a>, <a href="spotify:artist:5NGO30tJxFlKixkPSgXcFE">The Police</a> and <a href='spotify:playlist:37i9dQZF1DXcBWIGoYBM5M'>Today&#39;s Top Hits</a>"""
        val result = DescriptionText.preserveHtmlLinks(html)
        assertEquals(
            "[Elton John](spotify:artist:3WrFJ7ztbogyGnTHbHJFl2), [The Police](spotify:artist:5NGO30tJxFlKixkPSgXcFE) and [Today's Top Hits](spotify:playlist:37i9dQZF1DXcBWIGoYBM5M)",
            result,
        )
    }

    @Test
    fun stripsFormattingTagsAndDecodesEntities() {
        val html = """<b>Viral</b> &amp; trending &mdash; listen now.<br/>Fresh picks."""
        assertEquals("Viral & trending — listen now.\nFresh picks.", DescriptionText.preserveHtmlLinks(html))
    }

    @Test
    fun dropsUnsafeAnchorSchemes() {
        val html = """<a href="javascript:alert(1)">Click here</a>"""
        assertEquals("Click here", DescriptionText.preserveHtmlLinks(html))
    }

    @Test
    fun blankAndNullReturnEmpty() {
        assertEquals("", DescriptionText.preserveHtmlLinks(null))
        assertEquals("", DescriptionText.preserveHtmlLinks("   "))
    }
}
