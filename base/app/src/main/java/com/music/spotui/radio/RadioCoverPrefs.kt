package com.music.spotui.radio

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Persisted settings and per-station overrides for Context-Generated Radio Covers.
 */
object RadioCoverPrefs {
    private const val PREF = "radio_cover_prefs"
    private const val K_AUTO_GEN = "auto_generate_covers"
    private const val K_SMART_LOOKUP = "smart_logo_lookup"
    private const val K_PALETTE = "palette:"
    private const val K_MOTIF_SEED = "motif_seed:"
    private const val K_LOCAL_IMG = "local_img:"

    @Volatile
    private var appContext: Context? = null
    private var loaded = false

    private fun prefs(c: Context? = appContext): android.content.SharedPreferences? {
        val ctx = c ?: runCatching { com.music.spotui.di.Graph.app }.getOrNull() ?: return null
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    }

    var autoGenerate by mutableStateOf(true)
        private set

    var smartLogoLookup by mutableStateOf(false)
        private set

    /** Bumped whenever any per-station override changes so UI recomposes immediately. */
    var overrideVersion by mutableIntStateOf(0)
        private set

    init {
        runCatching { com.music.spotui.di.Graph.app }.getOrNull()?.let { init(it) }
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        val p = prefs(appContext) ?: return
        autoGenerate = p.getBoolean(K_AUTO_GEN, true)
        smartLogoLookup = p.getBoolean(K_SMART_LOOKUP, false)
        loaded = true
    }

    private fun ensureLoaded() {
        if (!loaded) runCatching { com.music.spotui.di.Graph.app }.getOrNull()?.let { init(it) }
    }

    fun setAutoGenerate(context: Context, value: Boolean) {
        ensureLoaded()
        autoGenerate = value
        prefs(context)?.edit()?.putBoolean(K_AUTO_GEN, value)?.apply()
        overrideVersion++
    }

    fun setSmartLogoLookup(context: Context, value: Boolean) {
        ensureLoaded()
        smartLogoLookup = value
        prefs(context)?.edit()?.putBoolean(K_SMART_LOOKUP, value)?.apply()
    }

    fun paletteOverride(stationUuid: String): String? {
        ensureLoaded()
        return prefs()?.getString(K_PALETTE + stationUuid, null)?.takeIf { it.isNotBlank() }
    }

    fun setPaletteOverride(context: Context, stationUuid: String, paletteId: String?) {
        ensureLoaded()
        prefs(context)?.edit()?.apply {
            if (paletteId.isNullOrBlank()) remove(K_PALETTE + stationUuid)
            else putString(K_PALETTE + stationUuid, paletteId)
        }?.apply()
        overrideVersion++
    }

    fun motifSeedOffset(stationUuid: String): Int {
        ensureLoaded()
        return prefs()?.getInt(K_MOTIF_SEED + stationUuid, 0) ?: 0
    }

    fun rerollMotif(context: Context, stationUuid: String) {
        ensureLoaded()
        val next = motifSeedOffset(stationUuid) + 1
        prefs(context)?.edit()?.putInt(K_MOTIF_SEED + stationUuid, next)?.apply()
        overrideVersion++
    }

    fun localImageOverride(stationUuid: String): String? {
        ensureLoaded()
        return prefs()?.getString(K_LOCAL_IMG + stationUuid, null)?.takeIf { it.isNotBlank() }
    }

    fun setLocalImageOverride(context: Context, stationUuid: String, uri: String?) {
        ensureLoaded()
        prefs(context)?.edit()?.apply {
            if (uri.isNullOrBlank()) remove(K_LOCAL_IMG + stationUuid)
            else putString(K_LOCAL_IMG + stationUuid, uri)
        }?.apply()
        overrideVersion++
    }

    fun resetOverride(context: Context, stationUuid: String) {
        ensureLoaded()
        prefs(context)?.edit()
            ?.remove(K_PALETTE + stationUuid)
            ?.remove(K_MOTIF_SEED + stationUuid)
            ?.remove(K_LOCAL_IMG + stationUuid)
            ?.apply()
        overrideVersion++
    }
}
