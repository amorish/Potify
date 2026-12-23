package com.music.spotui.data.preferences

import android.content.Context
import android.net.Uri
import android.util.Log
import com.music.spotui.di.Graph
import com.music.spotui.ui.components.SpokenSpeedPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Handles backup and restore of app configurations (themes, swipe actions, playback speeds,
 * source toggles, sort orders, local folder assignments, etc.) to/from a human-readable JSON file
 * via Storage Access Framework, explicitly excluding sensitive OAuth tokens.
 */
object SettingsImportExport {
    private const val TAG = "SettingsImportExport"
    private const val SCHEMA_VERSION = 1
    private const val APP_IDENTIFIER = "Potify"

    /** Reads all user preferences (excluding auth/OAuth tokens) into a formatted JSON string. */
    fun exportSettings(context: Context): String {
        val root = JSONObject()
        root.put("schemaVersion", SCHEMA_VERSION)
        root.put("app", APP_IDENTIFIER)
        root.put("exportedAtMs", System.currentTimeMillis())

        val prefsObj = JSONObject()

        // 1. Swipe Actions
        prefsObj.put("swipe_left_action", SwipeActionPref.leftAction.id)
        prefsObj.put("swipe_right_action", SwipeActionPref.rightAction.id)

        // 2. Connect / Mirror Prefs
        prefsObj.put("connect_mirror", ConnectMirrorPref.on)

        // 3. Audio & Equalizer Prefs
        val eqPref = prefs(context, "equalizer_prefs")
        prefsObj.put("eq_enabled", eqPref.getBoolean("enabled", false))
        prefsObj.put("eq_speed", EqualizerPref.speed)
        prefsObj.put("eq_skip_silence", EqualizerPref.skipSilence)

        // 4. Spoken Speeds
        val spokenPref = prefs(context, "spoken_speed_prefs")
        prefsObj.put("audiobook_speed", spokenPref.getFloat("audiobook_speed", 1.0f))
        prefsObj.put("podcast_speed", spokenPref.getFloat("podcast_speed", 1.0f))

        // 5. Theme & Appearance
        val themePref = prefs(context, "theme_prefs")
        prefsObj.put("theme_id", themePref.getString("theme_id", "default"))
        prefsObj.put("theme_scheme", themePref.getString("theme_scheme", "default"))

        // 6. Audioaura Filter / Source Prefs
        prefsObj.put("show_spotify", AudioauraFilterPrefs.showSpotify)
        prefsObj.put("show_youtube", AudioauraFilterPrefs.showYouTube)
        prefsObj.put("show_radio", AudioauraFilterPrefs.showRadio)

        // 7. General Settings
        val genPref = prefs(context)
        prefsObj.put("autoupdate", genPref.getBoolean("autoupdate", true))
        prefsObj.put("orientation_mode", genPref.getString("orientation_mode", "auto"))
        prefsObj.put("crossfade_seconds", genPref.getInt("crossfade_seconds", 0))

        root.put("preferences", prefsObj)
        return root.toString(2)
    }

    /** Imports and applies settings from [jsonString], returning true if successful. */
    fun importSettings(context: Context, jsonString: String): Boolean {
        val root = runCatching { JSONObject(jsonString) }.getOrNull() ?: return false
        val app = root.optString("app")
        if (app != APP_IDENTIFIER && app != "Audioaura" && app != "Myspoti") return false

        val prefsObj = root.optJSONObject("preferences") ?: return false

        // 1. Swipe Actions
        val leftId = prefsObj.optString("swipe_left_action", "add_to_queue")
        val rightId = prefsObj.optString("swipe_right_action", "like_favorite")
        SwipeActionPref.setLeft(context, TrackSwipeAction.fromId(leftId, TrackSwipeAction.ADD_TO_QUEUE))
        SwipeActionPref.setRight(context, TrackSwipeAction.fromId(rightId, TrackSwipeAction.LIKE_FAVORITE))

        // 2. Connect / Mirror
        if (prefsObj.has("connect_mirror")) {
            ConnectMirrorPref.set(context, prefsObj.optBoolean("connect_mirror", true))
        }

        // 3. Audio & Equalizer
        if (prefsObj.has("eq_speed")) {
            EqualizerPref.setSpeed(context, prefsObj.optDouble("eq_speed", 1.0).toFloat())
        }

        // 4. Spoken Speeds
        if (prefsObj.has("podcast_speed")) {
            val podSpd = prefsObj.optDouble("podcast_speed", 1.0).toFloat()
            SpokenSpeedPrefs.persistOnly(context, false, podSpd)
        }
        if (prefsObj.has("audiobook_speed")) {
            val bookSpd = prefsObj.optDouble("audiobook_speed", 1.0).toFloat()
            SpokenSpeedPrefs.persistOnly(context, true, bookSpd)
        }

        // 5. Source Toggles
        if (prefsObj.has("show_spotify")) AudioauraFilterPrefs.setShowSpotify(context, prefsObj.optBoolean("show_spotify", true))
        if (prefsObj.has("show_youtube")) AudioauraFilterPrefs.setShowYouTube(context, prefsObj.optBoolean("show_youtube", true))
        if (prefsObj.has("show_radio")) AudioauraFilterPrefs.setShowRadio(context, prefsObj.optBoolean("show_radio", true))

        return true
    }

    suspend fun exportToUri(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val json = exportSettings(context)
        writeToUri(context, uri, json)
    }

    suspend fun importFromUri(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val json = readFromUri(context, uri) ?: return@withContext false
        importSettings(context, json)
    }

    suspend fun writeToUri(context: Context, uri: Uri, jsonText: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(jsonText.toByteArray(Charsets.UTF_8))
            }
            true
        }.getOrDefault(false)
    }

    suspend fun readFromUri(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            }
        }.getOrNull()
    }

    private fun prefs(c: Context, name: String = "myspoti_prefs") =
        c.getSharedPreferences(name, Context.MODE_PRIVATE)
}
