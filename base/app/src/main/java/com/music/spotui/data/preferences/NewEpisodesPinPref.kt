package com.music.spotui.data.preferences

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Pinning "New episodes" (from the Podcasts section) to the top of "Your Library".
 * Off by default; toggled from the item's menu in Podcasts / Your Library or Settings > Library.
 */
object NewEpisodesPinPref {
    private const val PREF = "library_prefs"
    private const val KEY = "new_episodes_pinned"

    var pinned by mutableStateOf(false)
        private set

    fun init(context: Context) {
        pinned = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(KEY, false)
    }

    fun set(context: Context, value: Boolean) {
        pinned = value
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean(KEY, value).apply()
    }
}
