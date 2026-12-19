package com.music.spotui.data.preferences

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Shared persisted filter, view-mode, and Live Radio tab visibility preferences for Audioaura.
 * Used across Home, Your Library, Unified Search, Bottom Navigation, and Settings.
 */
object AudioauraFilterPrefs {
    enum class LibraryViewMode { GRID, LIST, COMPACT }
    enum class MediaSource { SPOTIFY, YOUTUBE, RADIO, LOCAL }
    enum class HomeFilter { NONE, MUSIC, PODCASTS, AUDIOBOOKS, RADIO }

    private const val PREF = "audioaura_filter_prefs"
    private const val K_SPOTIFY = "src_spotify"
    private const val K_YOUTUBE = "src_youtube"
    private const val K_RADIO = "src_radio"
    private const val K_OFFLINE = "offline_only"
    private const val K_VIEW_MODE = "library_view_mode"
    private const val K_LIVE_RADIO_TAB = "show_live_radio_tab"
    private const val K_HOME_FILTER = "home_filter"

    @Volatile
    private var appContext: Context? = null
    private var loaded = false

    private fun prefs(c: Context? = appContext): android.content.SharedPreferences? {
        val ctx = c ?: runCatching { com.music.spotui.di.Graph.app }.getOrNull() ?: return null
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    }

    var showSpotify by mutableStateOf(true)
        private set
    var showYouTube by mutableStateOf(true)
        private set
    var showRadio by mutableStateOf(true)
        private set
    var offlineOnly by mutableStateOf(false)
        private set
    var libraryViewMode by mutableStateOf(LibraryViewMode.LIST)
        private set
    var showLiveRadioTab by mutableStateOf(true)
        private set
    var homeFilter by mutableStateOf(HomeFilter.NONE)
        private set

    init {
        runCatching { com.music.spotui.di.Graph.app }.getOrNull()?.let { init(it) }
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        val p = prefs(appContext) ?: return
        showSpotify = p.getBoolean(K_SPOTIFY, true)
        showYouTube = p.getBoolean(K_YOUTUBE, true)
        showRadio = p.getBoolean(K_RADIO, true)
        offlineOnly = p.getBoolean(K_OFFLINE, false)
        val savedView = p.getString(K_VIEW_MODE, null)?.let { raw ->
            runCatching { LibraryViewMode.valueOf(raw) }.getOrNull()
        }
        libraryViewMode = savedView ?: if (runCatching { isLibraryGridView(appContext!!) }.getOrDefault(false)) {
            LibraryViewMode.GRID
        } else {
            LibraryViewMode.LIST
        }
        showLiveRadioTab = p.getBoolean(K_LIVE_RADIO_TAB, true)
        homeFilter = p.getString(K_HOME_FILTER, null)?.let { raw ->
            runCatching { HomeFilter.valueOf(raw) }.getOrNull()
        } ?: HomeFilter.NONE
        loaded = true
    }

    private fun ensureLoaded() {
        if (!loaded) runCatching { com.music.spotui.di.Graph.app }.getOrNull()?.let { init(it) }
    }

    /** Number of active source/offline constraints for the `[sliders]` badge. */
    val activeFilterCount: Int
        get() {
            ensureLoaded()
            var n = 0
            if (!showSpotify) n++
            if (!showYouTube) n++
            if (!showRadio) n++
            if (offlineOnly) n++
            return n
        }

    val hasActiveSourceFilter: Boolean get() = activeFilterCount > 0

    fun setShowSpotify(context: Context, value: Boolean) {
        ensureLoaded()
        showSpotify = value
        prefs(context)?.edit()?.putBoolean(K_SPOTIFY, value)?.apply()
    }

    fun setShowYouTube(context: Context, value: Boolean) {
        ensureLoaded()
        showYouTube = value
        prefs(context)?.edit()?.putBoolean(K_YOUTUBE, value)?.apply()
    }

    fun setShowRadio(context: Context, value: Boolean) {
        ensureLoaded()
        showRadio = value
        prefs(context)?.edit()?.putBoolean(K_RADIO, value)?.apply()
    }

    fun setOfflineOnly(context: Context, value: Boolean) {
        ensureLoaded()
        offlineOnly = value
        prefs(context)?.edit()?.putBoolean(K_OFFLINE, value)?.apply()
    }

    fun resetSourceFilters(context: Context) {
        ensureLoaded()
        showSpotify = true
        showYouTube = true
        showRadio = true
        offlineOnly = false
        prefs(context)?.edit()
            ?.putBoolean(K_SPOTIFY, true)
            ?.putBoolean(K_YOUTUBE, true)
            ?.putBoolean(K_RADIO, true)
            ?.putBoolean(K_OFFLINE, false)
            ?.apply()
    }

    fun setLibraryViewMode(context: Context, mode: LibraryViewMode) {
        ensureLoaded()
        libraryViewMode = mode
        prefs(context)?.edit()?.putString(K_VIEW_MODE, mode.name)?.apply()
        runCatching { setLibraryGridView(context, mode == LibraryViewMode.GRID) }
    }

    fun cycleLibraryViewMode(context: Context): LibraryViewMode {
        val next = when (libraryViewMode) {
            LibraryViewMode.GRID -> LibraryViewMode.LIST
            LibraryViewMode.LIST -> LibraryViewMode.COMPACT
            LibraryViewMode.COMPACT -> LibraryViewMode.GRID
        }
        setLibraryViewMode(context, next)
        return next
    }

    /**
     * Synced Live Radio bottom tab visibility toggle (Settings + Library `⋮`).
     * Turning it off also stops any active radio station and guards radio shuffle.
     */
    fun setShowLiveRadioTab(context: Context, visible: Boolean) {
        ensureLoaded()
        showLiveRadioTab = visible
        prefs(context)?.edit()?.putBoolean(K_LIVE_RADIO_TAB, visible)?.apply()
        com.music.spotui.radio.RadioFeaturePref.setShowInLibrary(context, visible)
        if (!visible) {
            runCatching { com.music.spotui.radio.RadioPlayer.stop() }
            if (homeFilter == HomeFilter.RADIO) setHomeFilter(context, HomeFilter.NONE)
        }
    }

    fun toggleHomeFilter(context: Context, tapped: HomeFilter): HomeFilter {
        ensureLoaded()
        val next = if (homeFilter == tapped) HomeFilter.NONE else tapped
        setHomeFilter(context, next)
        return next
    }

    fun setHomeFilter(context: Context, value: HomeFilter) {
        ensureLoaded()
        homeFilter = value
        prefs(context)?.edit()?.putString(K_HOME_FILTER, value.name)?.apply()
    }

    /** Pure filter helper for unit tests and Library / Search filtering. */
    fun allows(
        source: MediaSource,
        isOfflineOrDownloaded: Boolean,
        spotifyOn: Boolean = showSpotify,
        youtubeOn: Boolean = showYouTube,
        radioOn: Boolean = showRadio,
        onlyOffline: Boolean = offlineOnly,
    ): Boolean {
        if (onlyOffline && !isOfflineOrDownloaded && source != MediaSource.LOCAL) return false
        return when (source) {
            MediaSource.SPOTIFY -> spotifyOn
            MediaSource.YOUTUBE -> youtubeOn
            MediaSource.RADIO -> radioOn
            MediaSource.LOCAL -> true
        }
    }
}
