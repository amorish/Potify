package com.music.spotui.data.preferences

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import app.myspoti.engine.R

/**
 * Runtime launcher app-icon switcher backed by AndroidManifest `<activity-alias>` entries.
 * Only one launcher alias stays enabled at a time so users can customize their home screen icon
 * without recreating broken shortcuts.
 */
object AppIconPref {
    private const val MANIFEST_NAMESPACE = "app.myspoti.engine"
    private const val PREFS_NAME = "app_icon_pref"
    private const val KEY_SELECTED = "selected_icon"

    enum class Variant(
        val aliasSuffix: String,
        val labelRes: Int,
        val previewRes: Int,
        val isVectorFg: Boolean = false,
    ) {
        DEFAULT(".ui.LauncherGreen", R.string.app_icon_default, R.drawable.ic_launcher_foreground, isVectorFg = true),
        OG(".ui.LauncherOg", R.string.app_icon_og, R.drawable.ic_icon_preview_og),
        MINIMALISTIC(".ui.LauncherMinimalistic", R.string.app_icon_minimalistic, R.drawable.ic_icon_preview_minimalistic),
        BLUE(".ui.LauncherBlue", R.string.app_icon_blue, R.drawable.ic_launcher_foreground_blue, isVectorFg = true),
        ORANGE(".ui.LauncherOrange", R.string.app_icon_orange, R.drawable.ic_launcher_foreground_orange, isVectorFg = true),
        PINK(".ui.LauncherPink", R.string.app_icon_pink, R.drawable.ic_launcher_foreground_pink, isVectorFg = true),
        PURPLE(".ui.LauncherPurple", R.string.app_icon_purple, R.drawable.ic_launcher_foreground_purple, isVectorFg = true),
    }

    private fun component(context: Context, variant: Variant): ComponentName =
        ComponentName(context.packageName, MANIFEST_NAMESPACE + variant.aliasSuffix)

    fun current(context: Context): Variant {
        val app = context.applicationContext
        val pm = app.packageManager
        for (v in Variant.entries) {
            val state = runCatching { pm.getComponentEnabledSetting(component(app, v)) }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) return v
        }
        val saved = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SELECTED, null)
            ?.let { key -> Variant.entries.firstOrNull { it.name == key } }
        return saved ?: Variant.DEFAULT
    }

    fun apply(context: Context, chosen: Variant) {
        val app = context.applicationContext
        val pm = app.packageManager
        val target = component(app, chosen)
        if (runCatching { pm.getComponentEnabledSetting(target) }.getOrNull() != PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
            pm.setComponentEnabledSetting(
                target,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
        for (v in Variant.entries) {
            if (v == chosen) continue
            val comp = component(app, v)
            val state = runCatching { pm.getComponentEnabledSetting(comp) }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            val shouldDisable = state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                (v == Variant.DEFAULT && state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            if (shouldDisable) {
                pm.setComponentEnabledSetting(
                    comp,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SELECTED, chosen.name)
            .apply()
    }

    fun restartApp(context: Context, variant: Variant) {
        val app = context.applicationContext
        apply(app, variant)
        val launch = Intent.makeRestartActivityTask(component(app, variant))
        val started = runCatching { context.startActivity(launch) }.isSuccess
        if (!started) {
            val fallback = app.packageManager.getLaunchIntentForPackage(app.packageName)
                ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK) }
            fallback?.let { runCatching { context.startActivity(it) } }
        }
        (context as? Activity)?.finishAffinity()
    }
}
