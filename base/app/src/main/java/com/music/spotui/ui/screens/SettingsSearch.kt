package com.music.spotui.ui.screens

import app.myspoti.engine.R

/** One row Settings' search finds: its title, its description (0: none) and where it is ([place]). */
internal class SettingsEntry(val title: Int, val detail: Int, val place: String)

/**
 * What the search button of Settings looks through: the rows of every tab, by
 * their title and description in the app's language. A hit opens the tab
 * (its index, or `transitions`, `wallpaper` or `themes` for those pages) it is on.
 * Kept by hand with the pages: a row added to a page is added here too.
 */
internal object SettingsSearch {
    /** Tabs: 0 = Playback, 1 = Sources, 2 = Lyrics, 3 = Downloads & Storage, 4 = Display, 5 = About, 6 = Account, 7 = Library. */
    val classic = listOf(
        SettingsEntry(R.string.settings_autoplay_title, R.string.settings_autoplay_detail, "0"),
        SettingsEntry(R.string.settings_release_notify, R.string.settings_release_notify_detail, "7"),
        SettingsEntry(R.string.myspoti_shuffle_title, R.string.myspoti_shuffle_detail, "0"),
        SettingsEntry(R.string.settings_smart_shuffle_title, R.string.settings_smart_shuffle_detail, "0"),
        SettingsEntry(R.string.settings_keep_playing_title, R.string.settings_keep_playing_detail, "0"),
        SettingsEntry(R.string.settings_native_audio_title, R.string.settings_native_audio_detail, "0"),
        SettingsEntry(R.string.music_during_calls_title, R.string.music_during_calls_detail, "0"),
        SettingsEntry(R.string.settings_headset_skip_title, R.string.settings_headset_skip_detail, "0"),
        SettingsEntry(R.string.settings_connect_mirror_title, R.string.settings_connect_mirror_detail, "6"),
        SettingsEntry(R.string.pass_send, R.string.pass_send_detail, "6"),
        SettingsEntry(R.string.pass_receive, R.string.pass_receive_detail, "6"),
        SettingsEntry(R.string.live_radio_settings_title, R.string.live_radio_settings_detail, "7"),
        SettingsEntry(R.string.live_radio_allow_http_title, R.string.live_radio_allow_http_detail, "7"),
        SettingsEntry(R.string.settings_ytm_sync_section, R.string.settings_ytm_connect_detail, "6"),
        SettingsEntry(R.string.settings_liked_sync_title, R.string.settings_liked_sync_detail, "6"),
        SettingsEntry(R.string.settings_local_files_shown, R.string.settings_local_files_shown_detail, "7"),
        SettingsEntry(R.string.hidden_songs_title, R.string.hidden_songs_detail, "7"),
        SettingsEntry(R.string.blocked_artists_heading, R.string.blocked_artists_detail, "7"),
        SettingsEntry(R.string.settings_music_transfer_title, R.string.settings_music_transfer_detail, "7"),
        SettingsEntry(R.string.settings_section_library, 0, "7"),
        SettingsEntry(R.string.energy_saver_title, R.string.energy_saver_summary, "0"),
        SettingsEntry(R.string.data_saver_title, R.string.data_saver_summary, "0"),
        SettingsEntry(R.string.background_playback_title, 0, "0"),
        SettingsEntry(R.string.settings_lyrics_animation_title, R.string.settings_lyrics_animation_detail, "2"),
        SettingsEntry(R.string.lyrics_word_sync_title, 0, "2"),
        SettingsEntry(R.string.lyrics_extra_title, R.string.lyrics_extra_summary, "2"),
        SettingsEntry(R.string.settings_genius_title, R.string.settings_genius_detail, "2"),
        SettingsEntry(R.string.settings_lyrics_keep_awake_title, R.string.settings_lyrics_keep_awake_detail, "2"),
        SettingsEntry(R.string.lyrics_romanization, R.string.settings_lyrics_romanization_detail, "2"),
        SettingsEntry(R.string.lyrics_show_translate_button, R.string.lyrics_button_detail, "2"),
        SettingsEntry(R.string.settings_download_lyrics_title, R.string.settings_download_lyrics_detail, "3"),
        SettingsEntry(R.string.settings_storage_clear_on_start, R.string.settings_storage_clear_on_start_detail, "3"),
        SettingsEntry(R.string.settings_storage_media_cache, R.string.settings_storage_media_cache_detail, "3"),
        SettingsEntry(R.string.settings_storage_clear_cache, R.string.settings_storage_clear_cache_detail, "3"),
        SettingsEntry(R.string.settings_amoled_theme, R.string.settings_amoled_theme_subtitle, "4"),
        SettingsEntry(R.string.settings_item_canvas_title, 0, "4"),
        SettingsEntry(R.string.canvas_wifi_only, R.string.canvas_wifi_only_detail, "4"),
        SettingsEntry(R.string.settings_music_video_title, R.string.settings_music_video_detail, "4"),
        SettingsEntry(R.string.settings_player_lyrics_card_title, R.string.settings_player_lyrics_card_detail, "4"),
        SettingsEntry(R.string.settings_player_mini_lyrics_title, R.string.settings_player_mini_lyrics_detail, "4"),
        SettingsEntry(R.string.settings_player_source_title, R.string.settings_player_source_detail, "4"),
        SettingsEntry(R.string.settings_cover_animation_title, R.string.settings_cover_animation_detail, "4"),
        SettingsEntry(R.string.settings_artist_video_title, R.string.settings_artist_video_detail, "4"),
        SettingsEntry(R.string.settings_artist_logo_title, R.string.settings_artist_logo_detail, "4"),
        SettingsEntry(R.string.settings_progress_album_color_title, R.string.settings_progress_album_color_detail, "4"),
        SettingsEntry(R.string.settings_solid_nav_title, R.string.settings_solid_nav_detail, "4"),
        SettingsEntry(R.string.settings_vibes_tab_title, R.string.settings_vibes_tab_detail, "4"),
        SettingsEntry(R.string.settings_vibes_visual_title, R.string.settings_vibes_visual_detail, "4"),
        SettingsEntry(R.string.settings_song_pip_title, R.string.settings_song_pip_detail, "4"),
        SettingsEntry(R.string.settings_hide_dj_title, R.string.settings_hide_dj_detail, "4"),
        SettingsEntry(R.string.settings_hide_podcasts_title, R.string.settings_hide_podcasts_detail, "4"),
        SettingsEntry(R.string.settings_hide_audiobooks_title, R.string.settings_hide_audiobooks_detail, "4"),
        SettingsEntry(R.string.settings_audiobooks_title, R.string.settings_audiobooks_detail, "4"),
        SettingsEntry(R.string.settings_dynamic_color_title, R.string.settings_dynamic_color_detail, "4"),
        SettingsEntry(R.string.settings_system_font_title, R.string.settings_system_font_detail, "4"),
        SettingsEntry(R.string.settings_auto_update_title, R.string.settings_auto_update_detail, "5"),
        SettingsEntry(R.string.about_donate_title, R.string.about_donate_detail, "5"),
        SettingsEntry(R.string.settings_section_playback, 0, "0"),
        SettingsEntry(R.string.volume_pause_zero_title, R.string.volume_pause_zero_detail, "0"),
        SettingsEntry(R.string.volume_resume_positive_title, R.string.volume_resume_positive_detail, "0"),
        SettingsEntry(R.string.settings_sources_tab, 0, "1"),
        SettingsEntry(R.string.extensions_title, 0, "1"),
        SettingsEntry(R.string.extensions_auto_update_title, R.string.extensions_auto_update_detail, "1"),
        SettingsEntry(R.string.settings_section_lyrics, 0, "2"),
        SettingsEntry(R.string.settings_section_downloads, 0, "3"),
        SettingsEntry(R.string.settings_section_storage, 0, "3"),
        SettingsEntry(R.string.settings_tab_appearance, 0, "4"),
        SettingsEntry(R.string.settings_section_display, 0, "4"),
        SettingsEntry(R.string.settings_rotation_title, 0, "4"),
        SettingsEntry(R.string.settings_item_app_language_title, 0, "4"),
        SettingsEntry(R.string.settings_tab_about, 0, "5"),
        SettingsEntry(R.string.settings_section_app, 0, "5"),
        SettingsEntry(R.string.settings_star_repo_title, R.string.settings_star_repo_detail, "5"),
        SettingsEntry(R.string.accounts_title, 0, "6"),
        SettingsEntry(R.string.account_page_title, R.string.account_page_detail, "6"),
        SettingsEntry(R.string.creator_biography_section_title, R.string.about_detail, "5"),
        SettingsEntry(R.string.settings_account_provider_title, R.string.settings_account_provider_detail, "6"),
        SettingsEntry(R.string.settings_transitions_title, 0, "transitions"),
        SettingsEntry(R.string.wallpaper_title, R.string.wallpaper_detail, "wallpaper"),
        SettingsEntry(R.string.themes_title, R.string.themes_detail, "themes"),
        SettingsEntry(R.string.settings_app_icon_title, R.string.settings_app_icon_detail, "4"),
        SettingsEntry(R.string.equalizer_title, 0, "0"),
        SettingsEntry(R.string.settings_section_data, 0, "0"),
        SettingsEntry(R.string.settings_automix_segue, R.string.settings_automix_segue_detail, "transitions"),
        SettingsEntry(R.string.settings_automix_session, R.string.settings_automix_session_detail, "transitions"),
        SettingsEntry(R.string.settings_automix_album_order, R.string.settings_automix_album_order_detail, "transitions"),
        SettingsEntry(R.string.settings_automix_podcasts, R.string.settings_automix_podcasts_detail, "transitions"),
        SettingsEntry(R.string.settings_automix_harmonic, R.string.settings_automix_harmonic_detail, "transitions"),
        SettingsEntry(R.string.settings_automix_eq, R.string.settings_automix_eq_detail, "transitions"),
        SettingsEntry(R.string.settings_automix_show, R.string.settings_automix_show_detail, "transitions"),
        SettingsEntry(R.string.settings_automix_mobile_data, R.string.settings_automix_mobile_data_detail, "transitions"),
        SettingsEntry(R.string.settings_automix_cache, 0, "transitions"),
    )

    /** Lower case, without accents, so "lecture" finds "Lecture" and "ecran" finds "écran". */
    fun normalize(text: String): String =
        java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    /** Every word of [query] is in the title or the description. */
    fun matches(query: String, title: String, detail: String): Boolean {
        val words = normalize(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return false
        val text = normalize("$title $detail")
        return words.all { it in text }
    }

    /** The entries [query] finds, titles first, each title once; [text] reads a string resource. */
    fun search(entries: List<SettingsEntry>, query: String, text: (Int) -> String): List<SettingsEntry> {
        val hits = entries.filter { matches(query, text(it.title), if (it.detail != 0) text(it.detail) else "") }
        val q = normalize(query.trim())
        return hits.sortedBy { if (normalize(text(it.title)).contains(q)) 0 else 1 }.distinctBy { text(it.title) }
    }
}
