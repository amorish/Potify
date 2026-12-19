package com.music.spotui.data.preferences

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persisted Android Auto configuration (4th root tab override + Quick Picks composition)
 * plus live car-connection state used to enforce audio-only playback while driving.
 */
object AndroidAutoPrefs {
    private const val PREFS = "audioaura_android_auto_prefs"
    private const val K_FOURTH_TAB = "fourth_tab"
    private const val K_QP_RADIO = "qp_radio"
    private const val K_QP_BOOKS = "qp_audiobooks"

    enum class FourthTab(val key: String) {
        OFFLINE("offline"),
        RADIO("radio"),
        AUDIOBOOKS("audiobooks"),
        PODCASTS("podcasts"),
        ;

        companion object {
            fun fromKey(raw: String?): FourthTab =
                entries.firstOrNull { it.key == raw } ?: OFFLINE
        }
    }

    var fourthTab by mutableStateOf(FourthTab.OFFLINE)
        private set
    var includeRadioInQuickPicks by mutableStateOf(true)
        private set
    var includeAudiobooksInQuickPicks by mutableStateOf(true)
        private set

    private val _carConnected = MutableStateFlow(false)
    /** True while an Android Auto head unit / projection controller is connected. */
    val carConnected: StateFlow<Boolean> = _carConnected.asStateFlow()

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        fourthTab = FourthTab.fromKey(p.getString(K_FOURTH_TAB, FourthTab.OFFLINE.key))
        includeRadioInQuickPicks = p.getBoolean(K_QP_RADIO, true)
        includeAudiobooksInQuickPicks = p.getBoolean(K_QP_BOOKS, true)
    }

    fun setFourthTab(context: Context, tab: FourthTab) {
        fourthTab = tab
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(K_FOURTH_TAB, tab.key)
            .apply()
    }

    fun setIncludeRadioInQuickPicks(context: Context, on: Boolean) {
        includeRadioInQuickPicks = on
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(K_QP_RADIO, on)
            .apply()
    }

    fun setIncludeAudiobooksInQuickPicks(context: Context, on: Boolean) {
        includeAudiobooksInQuickPicks = on
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(K_QP_BOOKS, on)
            .apply()
    }

    fun setCarConnected(connected: Boolean) {
        _carConnected.value = connected
    }

    /** Exact root tab IDs (4 tabs max): Quick Picks, Playlists, Albums, and configured 4th tab. */
    fun rootTabIds(tab: FourthTab = fourthTab): List<String> = listOf(
        "quick_picks",
        "playlists",
        "albums",
        tab.key,
    )
}
