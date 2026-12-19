package com.music.spotui.radio

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RadioFeaturePrefTest {

    @Test
    fun showInLibraryDefaultsTrueAndPersistsIndependently() {
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences("live_radio_prefs", Context.MODE_PRIVATE).edit().clear().commit()

        RadioFeaturePref.init(ctx)
        assertTrue(RadioFeaturePref.showInLibrary)
        assertFalse(RadioFeaturePref.on)

        RadioFeaturePref.setShowInLibrary(ctx, false)
        assertFalse(RadioFeaturePref.showInLibrary)

        RadioFeaturePref.init(ctx)
        assertFalse(RadioFeaturePref.showInLibrary)
        assertEquals(false, RadioFeaturePref.on)

        RadioFeaturePref.setShowInLibrary(ctx, true)
        RadioFeaturePref.init(ctx)
        assertTrue(RadioFeaturePref.showInLibrary)
    }
}
