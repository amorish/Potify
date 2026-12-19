package com.music.spotui.ui.screens

import app.myspoti.engine.R

/** One row Settings' search finds: its title, its description (0: none), where it is ([place]), and optional extra keywords. */
internal class SettingsEntry(val title: Int, val detail: Int, val place: String, val keywords: Int = 0)

/**
 * What the search button of Settings looks through: the rows of every tab, by
 * their title and description in the app's language. A hit opens the tab
 * (its index, `transitions`, `wallpaper`, `themes`, or `route:<name>` for direct pages) it is on.
 * Kept by hand with the pages: a row added to a page is added here too.
 */
internal object SettingsSearch {
    /** Tabs: 0 = Playback, 1 = Sources, 2 = Lyrics, 3 = Downloads & Storage, 4 = Display, 5 = About, 6 = Account, 7 = Library. */
    val classic = listOf(
        SettingsEntry(R.string.settings_autoplay_title, R.string.settings_autoplay_detail, "0"),
        SettingsEntry(R.string.settings_release_notify, R.string.settings_release_notify_detail, "7"),
        SettingsEntry(R.string.myspoti_shuffle_title, R.string.myspoti_shuffle_detail, "0"),
        SettingsEntry(R.string.settings_keep_playing_title, R.string.settings_keep_playing_detail, "0"),
        SettingsEntry(R.string.settings_native_audio_title, R.string.settings_native_audio_detail, "0"),
        SettingsEntry(R.string.music_during_calls_title, R.string.music_during_calls_detail, "0"),
        SettingsEntry(R.string.settings_headset_skip_title, R.string.settings_headset_skip_detail, "0"),
        SettingsEntry(R.string.aa_filter_sources_title, R.string.aa_settings_source_filters_detail, "0", R.string.aa_kw_sources),
        SettingsEntry(R.string.settings_connect_mirror_title, R.string.settings_connect_mirror_detail, "6"),
        SettingsEntry(R.string.pass_send, R.string.pass_send_detail, "6"),
        SettingsEntry(R.string.pass_receive, R.string.pass_receive_detail, "6"),
        SettingsEntry(R.string.stats_listening_stats, R.string.recap_private_note, "route:recap", R.string.aa_kw_stats),
        SettingsEntry(R.string.aa_stats_settings_title, R.string.aa_stats_settings_summary, "8", R.string.aa_kw_stats),
        SettingsEntry(R.string.aa_scrobble_lb_title, R.string.aa_scrobble_lb_detail, "8", R.string.aa_kw_stats),
        SettingsEntry(R.string.aa_scrobble_lastfm_title, R.string.aa_scrobble_lastfm_detail, "8", R.string.aa_kw_stats),
        SettingsEntry(R.string.aa_stats_import_spotify, R.string.aa_stats_import_spotify_detail, "8", R.string.aa_kw_stats),
        SettingsEntry(R.string.aa_stats_import_youtube, R.string.aa_stats_import_youtube_detail, "8", R.string.aa_kw_stats),
        SettingsEntry(R.string.aa_stats_export_backup, R.string.aa_stats_export_backup_detail, "8", R.string.aa_kw_stats),
        SettingsEntry(R.string.aa_settings_title, R.string.aa_settings_summary, "9", R.string.aa_kw_android_auto),
        SettingsEntry(R.string.aa_settings_fourth_tab, R.string.aa_settings_fourth_tab_detail, "9", R.string.aa_kw_android_auto),
        SettingsEntry(R.string.aa_settings_open_live_radio, R.string.aa_settings_open_live_radio_detail, "route:liveradio", R.string.aa_kw_live_radio),
        SettingsEntry(R.string.aa_live_radio_tab_title, R.string.aa_live_radio_tab_detail, "7", R.string.aa_kw_live_radio),
        SettingsEntry(R.string.live_radio_settings_title, R.string.live_radio_settings_detail, "7", R.string.aa_kw_live_radio),
        SettingsEntry(R.string.aa_radio_cover_autogen_title, R.string.aa_radio_cover_autogen_detail, "7", R.string.aa_radio_cover_keywords),
        SettingsEntry(R.string.aa_radio_cover_smart_title, R.string.aa_radio_cover_smart_detail, "7", R.string.aa_radio_cover_keywords),
        SettingsEntry(R.string.aa_theme_section_mode, R.string.aa_theme_liquid_glass_detail, "themes", R.string.aa_kw_theme),
        SettingsEntry(R.string.aa_theme_custom_builder, R.string.aa_theme_custom_detail, "themes", R.string.aa_kw_theme),
        SettingsEntry(R.string.settings_liked_sync_title, R.string.settings_liked_sync_detail, "7", R.string.aa_kw_youtube),
        SettingsEntry(R.string.settings_local_files_shown, R.string.settings_local_files_shown_detail, "7"),
        SettingsEntry(R.string.hidden_songs_title, R.string.hidden_songs_detail, "7"),
        SettingsEntry(R.string.settings_music_transfer_title, R.string.settings_music_transfer_detail, "7"),
        SettingsEntry(R.string.settings_section_library, 0, "7"),
        SettingsEntry(R.string.energy_saver_title, R.string.energy_saver_summary, "0"),
        SettingsEntry(R.string.data_saver_title, R.string.data_saver_summary, "0"),
        SettingsEntry(R.string.background_playback_title, 0, "0"),
        SettingsEntry(R.string.settings_lyrics_animation_title, R.string.settings_lyrics_animation_detail, "2"),
        SettingsEntry(R.string.lyrics_word_sync_title, 0, "2"),
        SettingsEntry(R.string.lyrics_extra_title, R.string.lyrics_extra_summary, "2"),
        SettingsEntry(R.string.settings_genius_title, R.string.settings_genius_detail, "2"),
        SettingsEntry(R.string.aa_genius_token_title, R.string.aa_genius_token_hint, "2"),
        SettingsEntry(R.string.settings_lyrics_keep_awake_title, R.string.settings_lyrics_keep_awake_detail, "2"),
        SettingsEntry(R.string.lyrics_romanization, R.string.settings_lyrics_romanization_detail, "2"),
        SettingsEntry(R.string.settings_download_lyrics_title, R.string.settings_download_lyrics_detail, "3"),
        SettingsEntry(R.string.settings_amoled_theme, R.string.settings_amoled_theme_subtitle, "themes", R.string.aa_kw_theme),
        SettingsEntry(R.string.settings_item_canvas_title, 0, "4"),
        SettingsEntry(R.string.canvas_wifi_only, R.string.canvas_wifi_only_detail, "4"),
        SettingsEntry(R.string.settings_music_video_title, R.string.settings_music_video_detail, "4"),
        SettingsEntry(R.string.settings_player_lyrics_card_title, R.string.settings_player_lyrics_card_detail, "4"),
        SettingsEntry(R.string.settings_player_source_title, R.string.settings_player_source_detail, "4"),
        SettingsEntry(R.string.settings_cover_animation_title, R.string.settings_cover_animation_detail, "4"),
        SettingsEntry(R.string.settings_solid_nav_title, R.string.settings_solid_nav_detail, "4"),
        SettingsEntry(R.string.settings_song_pip_title, R.string.settings_song_pip_detail, "4"),
        SettingsEntry(R.string.settings_hide_dj_title, R.string.settings_hide_dj_detail, "4"),
        SettingsEntry(R.string.settings_hide_podcasts_title, R.string.settings_hide_podcasts_detail, "4"),
        SettingsEntry(R.string.settings_dynamic_color_title, R.string.settings_dynamic_color_detail, "4", R.string.aa_kw_theme),
        SettingsEntry(R.string.settings_system_font_title, R.string.settings_system_font_detail, "4"),
        SettingsEntry(R.string.settings_auto_update_title, R.string.settings_auto_update_detail, "5"),
        SettingsEntry(R.string.settings_section_playback, 0, "0"),
        SettingsEntry(R.string.volume_pause_zero_title, R.string.volume_pause_zero_detail, "0"),
        SettingsEntry(R.string.volume_resume_positive_title, R.string.volume_resume_positive_detail, "0"),
        SettingsEntry(R.string.settings_sources_tab, 0, "1", R.string.aa_kw_sources),
        SettingsEntry(R.string.extensions_title, 0, "1"),
        SettingsEntry(R.string.settings_section_lyrics, 0, "2"),
        SettingsEntry(R.string.settings_section_downloads, 0, "3"),
        SettingsEntry(R.string.settings_section_storage, 0, "3"),
        SettingsEntry(R.string.settings_tab_appearance, 0, "4", R.string.aa_kw_theme),
        SettingsEntry(R.string.settings_section_display, 0, "4"),
        SettingsEntry(R.string.settings_rotation_title, 0, "4"),
        SettingsEntry(R.string.settings_item_app_language_title, 0, "4"),
        SettingsEntry(R.string.settings_tab_about, 0, "5"),
        SettingsEntry(R.string.settings_section_app, 0, "5"),
        SettingsEntry(R.string.settings_star_repo_title, R.string.settings_star_repo_detail, "5"),
        SettingsEntry(R.string.accounts_title, 0, "6", R.string.aa_kw_youtube),
        SettingsEntry(R.string.accounts_ytm_title, R.string.accounts_ytm_sign_in, "6", R.string.aa_kw_youtube),
        SettingsEntry(R.string.account_page_title, R.string.account_page_detail, "6"),
        SettingsEntry(R.string.creator_biography_section_title, R.string.about_detail, "5"),
        SettingsEntry(R.string.settings_account_provider_title, R.string.settings_account_provider_detail, "6"),
        SettingsEntry(R.string.settings_transitions_title, 0, "transitions"),
        SettingsEntry(R.string.wallpaper_title, R.string.wallpaper_detail, "wallpaper", R.string.aa_kw_theme),
        SettingsEntry(R.string.themes_title, R.string.themes_detail, "themes", R.string.aa_kw_theme),
        SettingsEntry(R.string.settings_app_icon_title, R.string.settings_app_icon_detail, "themes", R.string.aa_kw_icon),
        SettingsEntry(R.string.equalizer_title, 0, "0"),
        SettingsEntry(R.string.settings_section_data, 0, "0"),
        SettingsEntry(R.string.aa_spotify_automix_handoff_title, R.string.aa_spotify_automix_handoff_detail, "transitions", R.string.aa_kw_automix_handoff),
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

    /** Every word of [query] is in the title, description, or extra keywords. */
    fun matches(query: String, title: String, detail: String, keywords: String = ""): Boolean {
        val words = normalize(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return false
        val text = normalize("$title $detail $keywords")
        return words.all { it in text }
    }

    /** The entries [query] finds, titles first, each title once; [text] reads a string resource. */
    fun search(entries: List<SettingsEntry>, query: String, text: (Int) -> String): List<SettingsEntry> {
        val hits = entries.filter {
            matches(
                query,
                text(it.title),
                if (it.detail != 0) text(it.detail) else "",
                if (it.keywords != 0) text(it.keywords) else "",
            )
        }
        val q = normalize(query.trim())
        return hits.sortedBy { if (normalize(text(it.title)).contains(q)) 0 else 1 }.distinctBy { text(it.title) }
    }
}
