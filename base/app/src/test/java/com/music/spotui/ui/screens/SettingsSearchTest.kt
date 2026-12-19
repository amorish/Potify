package com.music.spotui.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    @Test fun wordsMatchWithoutCaseOrAccents() {
        assertTrue(SettingsSearch.matches("ecran", "Garder l'écran allumé", ""))
        assertTrue(SettingsSearch.matches("image  IMAGE", "Image dans l'image", "Quitter l'app"))
        assertTrue(SettingsSearch.matches("pip window", "Picture-in-picture", "keeps it in a small window, pip"))
        assertFalse(SettingsSearch.matches("lyrics video", "Music videos", "Clips in the player"))
        assertFalse(SettingsSearch.matches("   ", "Anything", ""))
    }

    @Test fun titlesComeFirstAndOnce() {
        val text = mapOf(1 to "Lyrics", 2 to "Shows the words", 3 to "Video", 4 to "No lyrics while a video plays", 5 to "Lyrics")
        val entries = listOf(SettingsEntry(3, 4, "Display"), SettingsEntry(1, 2, "Lyrics"), SettingsEntry(5, 0, "Root"))
        val hits = SettingsSearch.search(entries, "lyrics") { text.getValue(it) }
        assertEquals(listOf(1, 3), hits.map { it.title })
    }

    @Test fun everyPlaceIsReachable() {
        assertTrue(
            SettingsSearch.classic.all {
                it.place == "transitions" ||
                    it.place == "wallpaper" ||
                    it.place == "themes" ||
                    it.place == "route:recap" ||
                    it.place == "route:liveradio" ||
                    it.place.toIntOrNull() in 0..9
            },
        )
    }

    @Test fun musicDuringCallsIsIndexedUnderPlayback() {
        val title = app.myspoti.engine.R.string.music_during_calls_title
        val detail = app.myspoti.engine.R.string.music_during_calls_detail
        val classic = SettingsSearch.classic.single { it.title == title }
        assertEquals(detail, classic.detail)
        assertEquals("0", classic.place)
    }

    /** The listen sync and the passing to another device sit with the music account, the library rows on their own. */
    @Test fun rowsSitWithWhatTheyAreAbout() {
        fun place(list: List<SettingsEntry>, title: Int) = list.first { it.title == title }.place
        assertEquals("6", place(SettingsSearch.classic, app.myspoti.engine.R.string.settings_connect_mirror_title))
        assertEquals("6", place(SettingsSearch.classic, app.myspoti.engine.R.string.pass_receive))
        assertEquals("7", place(SettingsSearch.classic, app.myspoti.engine.R.string.live_radio_settings_title))
        assertEquals("8", place(SettingsSearch.classic, app.myspoti.engine.R.string.aa_stats_settings_title))
        assertEquals("9", place(SettingsSearch.classic, app.myspoti.engine.R.string.aa_settings_title))
        assertEquals("route:recap", place(SettingsSearch.classic, app.myspoti.engine.R.string.stats_listening_stats))
        assertEquals("route:liveradio", place(SettingsSearch.classic, app.myspoti.engine.R.string.aa_settings_open_live_radio))
    }

    @Test fun audioauraKeywordsMatchExpectedEntries() {
        assertTrue(SettingsSearch.matches("liquid glass", "Theme Mode", "", "theme liquid glass tidal spotify"))
        assertTrue(SettingsSearch.matches("stats.fm", "Listening stats", "", "stats stats.fm weekly monthly yearly all time"))
        assertTrue(SettingsSearch.matches("listenbrainz", "Listening Stats & Scrobbling", "", "scrobble listenbrainz last.fm"))
        assertTrue(SettingsSearch.matches("android auto", "Android Auto", "", "android auto car head unit quick picks"))
        assertTrue(SettingsSearch.matches("m3u8", "Open Live Radio", "", "live radio tab hide custom stream hls m3u8 http url"))
        assertTrue(SettingsSearch.matches("bottom nav", "Show Live Radio tab", "", "live radio tab radio tab hide radio show radio bottom nav tab bar"))
        assertTrue(SettingsSearch.matches("hide radio", "Show Live Radio tab", "", "live radio tab radio tab hide radio show radio bottom nav tab bar"))
        assertTrue(SettingsSearch.matches("youtube sign in", "YouTube Music", "Sign in", "youtube sign in login account liked sync stations music"))
        assertTrue(SettingsSearch.matches("youtube login", "YouTube Music", "Sign in", "youtube sign in login account liked sync stations music"))
        assertEquals("6", SettingsSearch.classic.first { it.title == app.myspoti.engine.R.string.accounts_ytm_title }.place)
        assertEquals("7", SettingsSearch.classic.first { it.title == app.myspoti.engine.R.string.aa_live_radio_tab_title }.place)
        assertEquals("themes", SettingsSearch.classic.first { it.title == app.myspoti.engine.R.string.settings_amoled_theme }.place)
        assertEquals("themes", SettingsSearch.classic.first { it.title == app.myspoti.engine.R.string.settings_app_icon_title }.place)
        assertEquals("2", SettingsSearch.classic.first { it.title == app.myspoti.engine.R.string.aa_genius_token_title }.place)
        assertEquals("transitions", SettingsSearch.classic.first { it.title == app.myspoti.engine.R.string.aa_spotify_automix_handoff_title }.place)
    }
}
