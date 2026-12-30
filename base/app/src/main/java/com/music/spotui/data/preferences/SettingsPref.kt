package com.music.spotui.data.preferences

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

// Trimmed from Spotui: stream quality, YouTube and web-playback settings are gone (the Web
// Player engine streams Spotify's own audio). Crossfade is ours: a fade, not an overlap.

private const val PREF = "settings_prefs"
private const val KEY_LIBRARY_GRID = "library_grid_view"
private const val KEY_LYRIC_TRANSLATE_LANG = "lyric_translate_lang"
private const val KEY_LYRICS_EXTRA = "lyrics_extra_sources"
private const val KEY_CROSSFADE = "crossfade_seconds"

/** Extra lyrics sources (NetEase, Genius) when Spotify and LRCLIB have none. On by default: more songs have words. */
fun isLyricsExtraSources(c: Context): Boolean = prefs(c).getBoolean(KEY_LYRICS_EXTRA, true)
fun setLyricsExtraSources(c: Context, v: Boolean) = prefs(c).edit().putBoolean(KEY_LYRICS_EXTRA, v).apply()
/** The extra sources were turned off by hand (never touched: Genius is still the last resort). */
fun isLyricsExtraSourcesOff(c: Context): Boolean = prefs(c).let { it.contains(KEY_LYRICS_EXTRA) && !it.getBoolean(KEY_LYRICS_EXTRA, false) }

/** Lyrics timed word by word first (karaoke); off: line by line, Spotify's first. */
fun isLyricsWordSync(c: Context): Boolean = prefs(c).getBoolean("lyrics_word_sync", true)
fun setLyricsWordSync(c: Context, v: Boolean) = prefs(c).edit().putBoolean("lyrics_word_sync", v).apply()

private fun prefs(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

/**
 * Genius (on by default): what a song means and the notes on its lines, and Genius's plain-text
 * lyrics as a last resort. Off: nothing is asked of genius.com and the Genius parts (the light
 * bulb, the underlined lines, the "Meaning" row, Genius among the lyrics sources) are gone. Read as
 * state by both looks; read off the main thread by GeniusMeaning and LyricsApi (true before the
 * app is set up, in tests).
 */
object GeniusPref {
    private const val KEY = "genius"
    var on by androidx.compose.runtime.mutableStateOf(
        runCatching { prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, true) }.getOrDefault(true))
        private set

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
        if (!value) com.music.spotui.data.api.GeniusMeaning.forget()
        // Lyrics read from Genius before are not kept: the song is read again from the others.
        com.music.spotui.data.api.LyricsApi.forgetAll()
    }
}

/**
 * "Show romanization" under the lyrics' lines (the song in Latin letters), offered when the lyrics
 * carry one. Off by default; read as state by both looks, so the menu and the lines agree.
 */
object LyricsRomanizationPref {
    private const val KEY = "lyrics_romanization"
    var on by androidx.compose.runtime.mutableStateOf(prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, false))
        private set

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
    }
}

object LyricsTranslateButtonPref {
    private const val KEY = "lyrics_translate_button_visible"
    var on by androidx.compose.runtime.mutableStateOf(prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, true))
        private set

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
    }
}

/** The bottom bar: fading into the list (the default), or solid black. Read by the bar as state. */
object SolidNavBar {
    private const val KEY = "solid_nav_bar"
    var on by androidx.compose.runtime.mutableStateOf(prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, false))
        private set

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
    }
}

/** Best effort only: Android and the current audio route still control whether media is audible. */
object MusicDuringCallsPref {
    private const val KEY = "music_during_calls"
    var on by androidx.compose.runtime.mutableStateOf(prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, false))
        private set

    fun set(c: Context, value: Boolean) {
        if (on == value) return
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
        com.music.spotui.di.SongPlayer.refreshCallPolicy()
    }
}

/** "When your music ends, keep playing similar songs" (on by default). Read by the player. */
object AutoplayPref {
    private const val KEY = "autoplay_similar"
    var on by androidx.compose.runtime.mutableStateOf(prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, true))
        private set

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
    }
}

/**
 * "Myspoti shuffle" (on by default: Spotify's replayed songs before the end of the list, reported): with shuffle on, a list plays every one of its songs once, in
 * an order Myspoti draws, before it starts over, instead of Spotify's shuffle (see
 * [com.music.spotui.di.AppShuffle]). Off: Spotify shuffles, as before.
 */
object AppShufflePref {
    private const val KEY = "myspoti_shuffle"
    var on by androidx.compose.runtime.mutableStateOf(prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, true))
        private set

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
        if (!value) com.music.spotui.di.AppShuffle.forget()
    }
}

/**
 * "Smart shuffle" (on by default): allows the shuffle button in the player, playlists and queue to
 * cycle OFF → Shuffle → Smart shuffle → OFF, mixing Spotify recommendations into playlists and
 * Liked Songs. Off: the shuffle button toggles simply between OFF and Shuffle.
 */
object SmartShufflePref {
    private const val KEY = "smart_shuffle_enabled"
    var on by androidx.compose.runtime.mutableStateOf(prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, true))
        private set

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
        if (!value) com.music.spotui.ui.screens.SmartShuffle.on.value = null
    }
}

/**
 * "Count extension plays on your music account": a song an extension streams live is played by the
 * chosen account provider's web player too ([AccountProviderPref]: Spotify's Web Player, YouTube
 * Music's web app), unheard, so the provider counts it (and Spotify Connect sees and controls it; see
 * [com.music.spotui.di.AccountSync]). Off: the extension's stream alone. Off for a new install; an
 * install from before this default keeps what it had (on, the earlier default, when never changed),
 * and the value read the first time is stored so a later update keeps it. Downloads are never
 * synced (the earlier "Sync downloaded songs with Spotify" key, `download_spotify_sync`, is no
 * longer read).
 */
object ConnectMirrorPref {
    private const val KEY = "connect_mirror"
    var on by androidx.compose.runtime.mutableStateOf(initial(com.music.spotui.di.Graph.app))
        private set

    private fun initial(c: Context): Boolean {
        val p = prefs(c)
        if (p.contains(KEY)) return p.getBoolean(KEY, false)
        // Never set: an update of an older install or a TV had it on by default, a new phone install starts off.
        val updated = com.music.spotui.ui.tv.Tv.isTv(c) ||
            runCatching { c.packageManager.getPackageInfo(c.packageName, 0).let { it.lastUpdateTime > it.firstInstallTime } }
                .getOrDefault(false)
        p.edit().putBoolean(KEY, updated).apply()
        return updated
    }

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
        com.music.spotui.di.AccountSync.listen.refresh()
    }
}

/**
 * The automatic update check at launch (on by default: the app behaved that way before this
 * option existed). Off means no check when the app starts — a check asked for in Settings still
 * works, it reads the same release list.
 */
object AutoUpdateCheckPref {
    private const val KEY = "auto_update_check"
    var on by androidx.compose.runtime.mutableStateOf(prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, true))
        private set

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
    }
}

/** Screen rotation: portrait (the default), automatic (follows the system), or landscape. */
object OrientationPref {
    private const val KEY = "screen_orientation"
    const val PORTRAIT = "portrait"
    const val AUTO = "auto"
    const val LANDSCAPE = "landscape"
    var mode by androidx.compose.runtime.mutableStateOf(prefs(com.music.spotui.di.Graph.app).getString(KEY, PORTRAIT) ?: PORTRAIT)
        private set

    fun set(c: Context, value: String) {
        mode = value
        prefs(c).edit().putString(KEY, value).apply()
    }

    /** The [android.content.pm.ActivityInfo] value for the chosen mode. */
    fun requested(): Int = when (mode) {
        AUTO -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        LANDSCAPE -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }
}

/** Library layout: false = rows (default), true = Spotify-style 3-column grid. */
fun isLibraryGridView(c: Context): Boolean = prefs(c).getBoolean(KEY_LIBRARY_GRID, false)
fun setLibraryGridView(c: Context, v: Boolean) = prefs(c).edit().putBoolean(KEY_LIBRARY_GRID, v).apply()

/**
 * Crossfade length in seconds, 0 = off (the default: nothing changes unless asked for).
 *
 * It is a fade, not an overlap: the page plays one media element, so the next song cannot
 * start before this one ends. The song fades out over its last N seconds, the next one fades
 * in. The value is Compose state, so the settings row redraws when it changes.
 */
object CrossfadePref {
    const val MAX = 12
    var seconds by androidx.compose.runtime.mutableStateOf(
        prefs(com.music.spotui.di.Graph.app).getInt(KEY_CROSSFADE, 0).coerceIn(0, MAX),
    )
        private set

    /** Saves it and hands it to the player: the change applies to the song playing now. */
    fun set(c: Context, value: Int) {
        val v = value.coerceIn(0, MAX)
        seconds = v
        prefs(c).edit().putInt(KEY_CROSSFADE, v).apply()
        applyCrossfade(v)
    }
}

/**
 * How the local player's songs follow each other: one choice over [CrossfadePref] and AutoMix,
 * which never run together (AutoMix on, the crossfade's length is kept for later but unused).
 * Spotify songs, which AutoMix cannot mix (the app never has the Web Player's audio), then change
 * with a short fade of [SPOTIFY_FADE_SECONDS] rather than with that kept length (up to 12 s).
 */
object TransitionPref {
    enum class Mode { OFF, CROSSFADE, AUTOMIX }

    /** The Spotify songs' fade while AutoMix is on, seconds. */
    const val SPOTIFY_FADE_SECONDS = 3

    val mode: Mode get() = when {
        com.music.spotui.automix.AutoMix.on -> Mode.AUTOMIX
        CrossfadePref.seconds > 0 -> Mode.CROSSFADE
        else -> Mode.OFF
    }

    fun set(c: Context, mode: Mode) {
        val automix = mode == Mode.AUTOMIX
        if (automix != com.music.spotui.automix.AutoMix.on) {
            com.music.spotui.automix.AutoMix.set(automix)
            com.music.spotui.di.LocalPlayer.autoMixChanged(automix)
        }
        when (mode) {
            Mode.OFF -> CrossfadePref.set(c, 0)
            // Back to the crossfade: its last length, 6 s the first time.
            Mode.CROSSFADE -> if (CrossfadePref.seconds == 0) CrossfadePref.set(c, 6)
            Mode.AUTOMIX -> Unit
        }
    }
}

/**
 * "Music videos": the video button in the player, the lookup behind it and a clip that starts
 * by itself on the next song. On by default; off, the player is audio (and Canvas) only.
 */
object MusicVideoPref {
    private const val KEY = "music_video_enabled"
    var on by androidx.compose.runtime.mutableStateOf(prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, true))
        private set

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
        if (!value) com.music.spotui.video.MusicVideoController.setOn(false)
    }
}

/**
 * "Hide the DJ" on Home (off by default): Spotify's DJ, which comes in the home feed as a
 * playlist card, leaves the shelves. Read by both Home screens as state.
 */
object HideDjPref {
    private const val KEY = "hide_dj"
    var on by androidx.compose.runtime.mutableStateOf(prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, false))
        private set

    /** Hidden here or by an extension's look (`home.dj`). */
    val hidden: Boolean get() = on || com.music.spotui.extensions.ExtensionLook.hides(app.myspoti.extensions.UiPart.HOME_DJ)

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
    }
}

object HidePodcastsPref {
    private const val KEY = "hide_podcasts"
    var on by androidx.compose.runtime.mutableStateOf(
        runCatching { prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, false) }.getOrDefault(false)
    )
        private set

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
    }
}

object HideAudiobooksPref {
    private const val KEY = "hide_audiobooks_home"
    var on by androidx.compose.runtime.mutableStateOf(
        runCatching { prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, false) }.getOrDefault(false)
    )
        private set

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
    }
}

/** Whether to show only free audiobooks (default) or both free and paid audiobooks. */
object AudiobookModePref {
    enum class Mode { FREE_ONLY, FREE_AND_PAID }

    private const val KEY = "audiobook_mode"
    var mode by androidx.compose.runtime.mutableStateOf(
        runCatching {
            val raw = prefs(com.music.spotui.di.Graph.app).getString(KEY, Mode.FREE_ONLY.name)
            Mode.valueOf(raw ?: Mode.FREE_ONLY.name)
        }.getOrDefault(Mode.FREE_ONLY)
    )
        private set

    val freeOnly: Boolean get() = mode == Mode.FREE_ONLY

    fun set(c: Context, value: Mode) {
        mode = value
        prefs(c).edit().putString(KEY, value.name).apply()
    }
}

/** Cached count of saved episodes in Spotify's `listenlater` ("Your Episodes") collection. */
object SavedEpisodesPref {
    private const val KEY = "saved_episodes_count"
    var count by androidx.compose.runtime.mutableStateOf(
        runCatching { prefs(com.music.spotui.di.Graph.app).getInt(KEY, 0).coerceAtLeast(0) }.getOrDefault(0)
    )
        private set

    fun setCount(c: Context, value: Int) {
        val clamped = value.coerceAtLeast(0)
        count = clamped
        prefs(c).edit().putInt(KEY, clamped).apply()
    }

    fun adjust(c: Context, delta: Int) {
        setCount(c, count + delta)
    }
}

/** Whether the vertical Vibes discovery tab is shown in the bottom navigation bar. */
object VibesNavPref {
    private const val KEY = "show_vibes_tab"
    var shown by androidx.compose.runtime.mutableStateOf(
        runCatching { prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, true) }.getOrDefault(true)
    )
        private set

    fun set(c: Context, value: Boolean) {
        shown = value
        prefs(c).edit().putBoolean(KEY, value).apply()
    }
}

/** Visual priority mode for Clips: Canvas-first (default) or Video-first, falling back to animated cover then cover art. */
object VibesVisualModePref {
    enum class Mode(val id: String) {
        CANVAS("canvas"),
        VIDEO("video"),
        ;
        companion object {
            fun fromId(raw: String?): Mode = entries.firstOrNull { it.id == raw } ?: CANVAS
        }
    }

    private const val KEY = "vibes_visual_mode_v2"
    var mode by androidx.compose.runtime.mutableStateOf(
        Mode.fromId(runCatching { prefs(com.music.spotui.di.Graph.app).getString(KEY, null) }.getOrNull())
    )
        private set

    val useVideo: Boolean get() = mode == Mode.VIDEO

    fun set(c: Context, value: Mode) {
        mode = value
        prefs(c).edit().putString(KEY, value.id).apply()
    }
}

/** Tracks explicitly dismissed with "Not interested" in Vibes so they never reappear. */
object VibesDismissedStore {
    private const val KEY = "vibes_dismissed_ids"
    private const val MAX_IDS = 1_000

    fun ids(c: Context): Set<String> =
        prefs(c).getStringSet(KEY, emptySet()).orEmpty().toSet()

    fun dismiss(c: Context, trackId: String) {
        if (trackId.isBlank()) return
        val cur = ids(c).toMutableList()
        if (trackId !in cur) cur += trackId
        val keep = cur.takeLast(MAX_IDS).toSet()
        prefs(c).edit().putStringSet(KEY, keep).apply()
    }
}

fun getCrossfadeSeconds(c: Context): Int =
    prefs(c).getInt(KEY_CROSSFADE, 0).coerceIn(0, CrossfadePref.MAX)

/** Gives the saved length to the player (at start, and at every change); 0 stops a fade at once. */
fun applyCrossfade(seconds: Int) {
    // The local player: its audio offload is allowed only without a crossfade, its fade timer follows.
    com.music.spotui.di.LocalPlayer.crossfadeChanged()
    val runtime = app.myspoti.host.android.MyspotiRuntime
    if (!runtime.isStarted) return
    // AutoMix on: the crossfade length is only kept for later, the Spotify songs get a short fade.
    runtime.spotify.player.crossfadeSeconds = if (com.music.spotui.automix.AutoMix.on) TransitionPref.SPOTIFY_FADE_SECONDS else seconds
}

fun getLyricTranslateLang(c: Context): String =
    prefs(c).getString(KEY_LYRIC_TRANSLATE_LANG, "").orEmpty()

fun setLyricTranslateLang(c: Context, code: String) =
    prefs(c).edit().putString(KEY_LYRIC_TRANSLATE_LANG, code.trim()).apply()

/**
 * "Lyrics preview in the player" (Settings > Display): the lyrics card under the
 * player. On by default; off, the lyrics still open with a flick up on the cover.
 */
object PlayerLyricsCardPref {
    private const val KEY = "player_lyrics_card"
    var on by androidx.compose.runtime.mutableStateOf(prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, true))
        private set

    /** Shown: on here and not hidden by an extension's look (`player.lyrics-card`). */
    val shown: Boolean get() = on && !com.music.spotui.extensions.ExtensionLook.hides(app.myspoti.extensions.UiPart.PLAYER_LYRICS_CARD)

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
    }
}

object PlayerLyricsPreviewLinesPref {
    private const val KEY = "player_lyrics_preview_lines"
    var lines by androidx.compose.runtime.mutableIntStateOf(
        prefs(com.music.spotui.di.Graph.app).getInt(KEY, 1).coerceIn(1, 3)
    )
        private set

    fun set(c: Context, value: Int) {
        val clamped = value.coerceIn(1, 3)
        lines = clamped
        prefs(c).edit().putInt(KEY, clamped).apply()
    }
}

/**
 * "Source and quality in the player" (Settings > Display, both looks): the line that says what
 * plays and how (under the title in the Immersive look, under the device in the Classic one). On
 * by default; off, the player's menu has the Sound quality row (and Stats for nerds) instead.
 */
object ArtworkLoopPref {
    private const val KEY = "artwork_loop"
    var on by androidx.compose.runtime.mutableStateOf(prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, false))
        private set
    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
    }
}

/**
 * Full-screen synchronized lyrics animation style (Settings > Lyrics).
 * [Style.SPOTIFY]: smooth continuous sweep/highlight.
 * [Style.APPLE_MUSIC]: am-lyrics style word sweep with vertical lift, letter glow and depth blur.
 */
object LyricsAnimationPref {
    enum class Style(val id: String) {
        SPOTIFY("spotify"),
        APPLE_MUSIC("am_lyrics"),
        ;
        companion object {
            fun fromId(raw: String?): Style = entries.firstOrNull { it.id == raw } ?: SPOTIFY
        }
    }
    private const val KEY = "lyrics_animation_style"
    var style by androidx.compose.runtime.mutableStateOf(
        Style.fromId(runCatching { prefs(com.music.spotui.di.Graph.app).getString(KEY, null) }.getOrNull())
    )
        private set

    fun set(c: Context, value: Style) {
        style = value
        prefs(c).edit().putString(KEY, value.id).apply()
    }
}

object PlayerSourceLinePref {
    private const val KEY = "player_source_line"
    var on by androidx.compose.runtime.mutableStateOf(prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, true))
        private set

    /** Shown: on here and not hidden by an extension's look (`player.source`). */
    val shown: Boolean get() = on && !com.music.spotui.extensions.ExtensionLook.hides(app.myspoti.extensions.UiPart.PLAYER_SOURCE)

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
    }
}

/**
 * "Keep the screen on with lyrics" (Settings > Playback): while the lyrics are open
 * the screen does not go dark, so the lines can be followed, for 10 minutes after the last touch
 * (no limit while charging). On by default.
 */
object LyricsKeepAwakePref {
    private const val KEY = "lyrics_keep_screen_on"
    var on by androidx.compose.runtime.mutableStateOf(prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, true))
        private set

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
    }
}

/**
 * "Picture-in-picture" (Settings > Display, both looks): leaving the app while a song plays opens
 * a small window with its cover, the line being sung and previous, play/pause and next buttons
 * ([com.music.spotui.ui.components.SongPip]). Off by default: asked for on Discord, and "keep it
 * optional" there too. A music video keeps its own window whatever this says.
 */
object SongPipPref {
    private const val KEY = "song_pip"
    var on by androidx.compose.runtime.mutableStateOf(prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, false))
        private set

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
    }
}

/**
 * Album cover animation style (Settings > Appearance):
 * - [Mode.OFF]: static square cover.
 * - [Mode.APPLE_ANIMATED]: Apple Music animated editorial artwork (`.m3u8` / `.mp4`).
 */
object CoverAnimationPref {
    enum class Mode(val stored: Int) {
        OFF(0),
        APPLE_ANIMATED(2);

        companion object {
            fun fromStored(v: Int): Mode = when (v) {
                2 -> APPLE_ANIMATED
                else -> OFF
            }
        }
    }

    private const val KEY = "cover_animation_mode"
    var mode by androidx.compose.runtime.mutableStateOf(loadInitial())
        private set

    private fun loadInitial(): Mode {
        val p = prefs(com.music.spotui.di.Graph.app)
        if (!p.contains(KEY)) return Mode.APPLE_ANIMATED
        return Mode.fromStored(p.getInt(KEY, Mode.APPLE_ANIMATED.stored))
    }

    fun set(c: Context, value: Mode) {
        mode = value
        prefs(c).edit().putInt(KEY, value.stored).apply()
        ArtworkLoopPref.set(c, false)
    }
}

enum class LibraryPinsLayout { LIST, GRID, COMPACT }

/**
 * Library layout preferences shown by the "Library layout" sheet:
 * - [pinsSection]: show pinned entries in a separate shelf above the main list/grid.
 * - [pinsLayout]: presentation of the Pins shelf ([LibraryPinsLayout.LIST], [GRID], or [COMPACT]).
 */
object LibraryLayoutPref {
    private const val KEY_PINS_SECTION = "library_pins_section"
    private const val KEY_PINS_LAYOUT = "library_pins_layout"

    var pinsSection by androidx.compose.runtime.mutableStateOf(
        prefs(com.music.spotui.di.Graph.app).getBoolean(KEY_PINS_SECTION, true),
    )
        private set

    var pinsLayout by androidx.compose.runtime.mutableStateOf(
        runCatching {
            LibraryPinsLayout.valueOf(prefs(com.music.spotui.di.Graph.app).getString(KEY_PINS_LAYOUT, null) ?: "")
        }.getOrDefault(LibraryPinsLayout.COMPACT),
    )
        private set

    fun setPinsSection(c: Context, value: Boolean) {
        pinsSection = value
        prefs(c).edit().putBoolean(KEY_PINS_SECTION, value).apply()
    }

    fun setPinsLayout(c: Context, value: LibraryPinsLayout) {
        pinsLayout = value
        prefs(c).edit().putString(KEY_PINS_LAYOUT, value.name).apply()
    }
}

/**
 * Show Apple Music motion video in the Artist page header when available. On by default.
 */
object ArtistVideoPref {
    private const val KEY = "show_artist_video"
    var on by androidx.compose.runtime.mutableStateOf(
        runCatching { prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, true) }.getOrDefault(true),
    )
        private set

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
    }
}

/**
 * Welcome-guide preference controlling default audio source priority:
 * - true ("Yes"): Melzo Spotify Pro → Melzo JioSaavn → Qobuz → Spotify
 * - false ("No"): Spotify → Melzo Spotify Pro → Melzo JioSaavn → Qobuz
 */
object CacheSongsChoicePref {
    private const val KEY = "welcome_cache_songs_choice"
    var chosen by androidx.compose.runtime.mutableStateOf(
        runCatching { prefs(com.music.spotui.di.Graph.app).contains(KEY) }.getOrDefault(false),
    )
        private set

    var enabled by androidx.compose.runtime.mutableStateOf(
        runCatching { prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, true) }.getOrDefault(true),
    )
        private set

    fun set(c: Context, value: Boolean) {
        chosen = true
        enabled = value
        prefs(c).edit().putBoolean(KEY, value).apply()
    }
}

/**
 * Show Apple Music transparent artist logo (or signature fallback when available) in place of the
 * plain artist name text on Artist pages. Off by default.
 */
object ArtistLogoPref {
    private const val KEY = "show_artist_logo"
    var on by androidx.compose.runtime.mutableStateOf(
        runCatching { prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, false) }.getOrDefault(false),
    )
        private set

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
    }
}

/**
 * TV-only playback visual preferences (kept separate from mobile defaults so phone behavior is unchanged):
 * - [showVideo]: allow music video playback/button on TV Player & Clips (default OFF).
 * - [defaultVideo]: automatically start music video on TV tracks when [showVideo] is ON (default OFF).
 * - [defaultCanvas]: automatically play Spotify Canvas in the TV Player backdrop (default OFF).
 * Animated album covers use [CoverAnimationPref], which defaults to [CoverAnimationPref.Mode.APPLE_ANIMATED] (ON).
 */
object TvMediaPrefs {
    private const val KEY_SHOW_VIDEO = "tv_show_video"
    private const val KEY_DEFAULT_VIDEO = "tv_default_video"
    private const val KEY_DEFAULT_CANVAS = "tv_default_canvas"

    var showVideo by androidx.compose.runtime.mutableStateOf(
        runCatching { prefs(com.music.spotui.di.Graph.app).getBoolean(KEY_SHOW_VIDEO, false) }.getOrDefault(false),
    )
        private set

    var defaultVideo by androidx.compose.runtime.mutableStateOf(
        runCatching { prefs(com.music.spotui.di.Graph.app).getBoolean(KEY_DEFAULT_VIDEO, false) }.getOrDefault(false),
    )
        private set

    var defaultCanvas by androidx.compose.runtime.mutableStateOf(
        runCatching { prefs(com.music.spotui.di.Graph.app).getBoolean(KEY_DEFAULT_CANVAS, false) }.getOrDefault(false),
    )
        private set

    fun setShowVideo(c: Context, value: Boolean) {
        showVideo = value
        prefs(c).edit().putBoolean(KEY_SHOW_VIDEO, value).apply()
        if (!value && defaultVideo) setDefaultVideo(c, false)
    }

    fun setDefaultVideo(c: Context, value: Boolean) {
        defaultVideo = value
        prefs(c).edit().putBoolean(KEY_DEFAULT_VIDEO, value).apply()
    }

    fun setDefaultCanvas(c: Context, value: Boolean) {
        defaultCanvas = value
        prefs(c).edit().putBoolean(KEY_DEFAULT_CANVAS, value).apply()
    }
}

/**
 * Compact live lyric strip below the player artwork and above the song title.
 * Kept independent from [PlayerLyricsCardPref] so users can hide the mini strip while keeping
 * the full lyrics card underneath the playback controls active.
 */
object PlayerMiniLyricsPref {
    private const val KEY = "player_mini_lyrics"
    var on by androidx.compose.runtime.mutableStateOf(prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, true))
        private set

    val shown: Boolean get() = on && !com.music.spotui.extensions.ExtensionLook.hides(app.myspoti.extensions.UiPart.PLAYER_LYRICS_CARD)

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
    }
}

/**
 * Tints the mobile player seekbar with an opposite-contrast shade derived from the active album
 * palette so it remains highly visible against light or dark backdrops. Off by default.
 */
object ProgressAlbumColorPref {
    private const val KEY = "player_progress_album_color"
    var on by androidx.compose.runtime.mutableStateOf(
        runCatching { prefs(com.music.spotui.di.Graph.app).getBoolean(KEY, false) }.getOrDefault(false),
    )
        private set

    fun set(c: Context, value: Boolean) {
        on = value
        prefs(c).edit().putBoolean(KEY, value).apply()
    }

    /** Computes a shade keeping [albumColor]'s exact hue with opposite-luminance contrast against [bgColor]. */
    fun contrastColor(albumColor: androidx.compose.ui.graphics.Color, bgColor: androidx.compose.ui.graphics.Color): androidx.compose.ui.graphics.Color {
        val bgArgb = android.graphics.Color.rgb(
            (bgColor.red * 255).toInt().coerceIn(0, 255),
            (bgColor.green * 255).toInt().coerceIn(0, 255),
            (bgColor.blue * 255).toInt().coerceIn(0, 255),
        )
        val albumArgb = android.graphics.Color.rgb(
            (albumColor.red * 255).toInt().coerceIn(0, 255),
            (albumColor.green * 255).toInt().coerceIn(0, 255),
            (albumColor.blue * 255).toInt().coerceIn(0, 255),
        )
        val fgHsl = FloatArray(3)
        androidx.core.graphics.ColorUtils.colorToHSL(albumArgb, fgHsl)
        val bgLum = androidx.core.graphics.ColorUtils.calculateLuminance(bgArgb)
        // Preserve the album cover's exact hue; preserve neutral tint on monochrome covers.
        if (fgHsl[1] >= 0.12f) {
            fgHsl[1] = fgHsl[1].coerceIn(0.45f, 0.90f)
        } else {
            fgHsl[1] = fgHsl[1].coerceAtMost(0.10f)
        }
        val darkBg = bgLum < 0.35
        var l = if (darkBg) 0.72f else 0.28f
        repeat(8) {
            fgHsl[2] = l
            val cand = androidx.core.graphics.ColorUtils.HSLToColor(fgHsl)
            if (androidx.core.graphics.ColorUtils.calculateContrast(cand, bgArgb) >= 4.5) {
                return androidx.compose.ui.graphics.Color(cand)
            }
            l = if (darkBg) (l + 0.04f).coerceAtMost(0.96f) else (l - 0.04f).coerceAtLeast(0.06f)
        }
        return if (darkBg) androidx.compose.ui.graphics.Color.White else androidx.compose.ui.graphics.Color.Black
    }
}

/**
 * Tracks one-time "NEW" badges on recently added Settings options.
 * - **Brand-new install:** sees zero badges (OS `lastUpdateTime == firstInstallTime`).
 * - **APK update:** existing users (`lastUpdateTime > firstInstallTime` or stored version bump)
 *   see "NEW" during their first visit to Settings after updating, then badges clear on exit.
 */
object SettingsNewBadges {
    private const val PREFS = "settings_new_badges"
    private const val KEY_INITIALIZED = "initialized"
    private const val KEY_LAST_VERSION = "last_version_code"
    private const val KEY_ACTIVE = "active_keys"

    const val KEY_ARTIST_VIDEO = "show_artist_video"
    const val KEY_ARTIST_LOGO = "show_artist_logo"
    const val KEY_PROGRESS_COLOR = "player_progress_album_color"

    val RELEASE_NEW_KEYS: Set<String> = setOf(
        KEY_ARTIST_VIDEO,
        KEY_ARTIST_LOGO,
        KEY_PROGRESS_COLOR,
    )

    private fun badgePrefs(c: Context) = c.getSharedPreferences(PREFS, 0)

    private fun isApkUpdateInstall(c: Context): Boolean = runCatching {
        val info = c.packageManager.getPackageInfo(c.packageName, 0)
        info.lastUpdateTime > info.firstInstallTime
    }.getOrDefault(false)

    /** Returns badge keys active for this Settings visit (empty for brand-new installs). */
    fun loadForVisit(c: Context, currentVersionCode: Int = app.myspoti.engine.BuildConfig.VERSION_CODE): Set<String> {
        val sp = badgePrefs(c)
        val initialized = sp.getBoolean(KEY_INITIALIZED, false)
        val lastVer = sp.getInt(KEY_LAST_VERSION, -1)
        return when {
            !initialized -> {
                val seeded = if (isApkUpdateInstall(c)) RELEASE_NEW_KEYS else emptySet()
                sp.edit()
                    .putBoolean(KEY_INITIALIZED, true)
                    .putInt(KEY_LAST_VERSION, currentVersionCode)
                    .putStringSet(KEY_ACTIVE, seeded)
                    .apply()
                seeded
            }
            lastVer < currentVersionCode -> {
                sp.edit()
                    .putInt(KEY_LAST_VERSION, currentVersionCode)
                    .putStringSet(KEY_ACTIVE, RELEASE_NEW_KEYS)
                    .apply()
                RELEASE_NEW_KEYS
            }
            else -> sp.getStringSet(KEY_ACTIVE, emptySet())?.toSet().orEmpty()
        }
    }

    /** Clears all displayed badges after the user's first Settings visit post-update. */
    fun markSeen(c: Context) {
        badgePrefs(c).edit().putStringSet(KEY_ACTIVE, emptySet()).apply()
    }
}
