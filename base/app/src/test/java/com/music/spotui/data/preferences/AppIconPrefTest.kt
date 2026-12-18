package com.music.spotui.data.preferences

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppIconPrefTest {
    @Test
    fun switchesAliasesAndTracksSelection() {
        val ctx: Context = RuntimeEnvironment.getApplication()
        val pm = ctx.packageManager

        // Every launcher alias referenced by AppIconPref must resolve in the merged manifest.
        for (variant in AppIconPref.Variant.entries) {
            val comp = ComponentName(ctx.packageName, "app.myspoti.engine" + variant.aliasSuffix)
            val info = pm.getActivityInfo(comp, PackageManager.MATCH_DISABLED_COMPONENTS)
            assertNotNull(info)
        }

        assertEquals(AppIconPref.Variant.DEFAULT, AppIconPref.current(ctx))

        AppIconPref.apply(ctx, AppIconPref.Variant.OG)
        assertEquals(AppIconPref.Variant.OG, AppIconPref.current(ctx))
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            pm.getComponentEnabledSetting(ComponentName(ctx.packageName, "app.myspoti.engine.ui.LauncherOg")),
        )

        AppIconPref.apply(ctx, AppIconPref.Variant.MINIMALISTIC)
        assertEquals(AppIconPref.Variant.MINIMALISTIC, AppIconPref.current(ctx))
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            pm.getComponentEnabledSetting(ComponentName(ctx.packageName, "app.myspoti.engine.ui.LauncherMinimalistic")),
        )
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            pm.getComponentEnabledSetting(ComponentName(ctx.packageName, "app.myspoti.engine.ui.LauncherGreen")),
        )

        AppIconPref.apply(ctx, AppIconPref.Variant.DEFAULT)
        assertEquals(AppIconPref.Variant.DEFAULT, AppIconPref.current(ctx))
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            pm.getComponentEnabledSetting(ComponentName(ctx.packageName, "app.myspoti.engine.ui.LauncherGreen")),
        )
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            pm.getComponentEnabledSetting(ComponentName(ctx.packageName, "app.myspoti.engine.ui.LauncherMinimalistic")),
        )
    }

    @Test
    fun removedSavedIconFallsBackToDefault() {
        val ctx: Context = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences("app_icon_pref", Context.MODE_PRIVATE)
            .edit()
            .putString("selected_icon", "SPOTIFY")
            .commit()
        assertEquals(AppIconPref.Variant.DEFAULT, AppIconPref.current(ctx))
    }
}
