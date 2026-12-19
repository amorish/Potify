package com.music.spotui.data.preferences

import android.app.Application
import android.content.Context
import com.music.spotui.radio.RadioFeaturePref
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
class AudioauraFilterPrefsTest {

    @Test
    fun cyclesViewModesAndPersistsSourceFilters() {
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences("audioaura_filter_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        ctx.getSharedPreferences("live_radio_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        RadioFeaturePref.init(ctx)
        AudioauraFilterPrefs.init(ctx)

        assertEquals(0, AudioauraFilterPrefs.activeFilterCount)
        assertEquals(AudioauraFilterPrefs.LibraryViewMode.LIST, AudioauraFilterPrefs.libraryViewMode)
        assertEquals(AudioauraFilterPrefs.LibraryViewMode.COMPACT, AudioauraFilterPrefs.cycleLibraryViewMode(ctx))
        assertEquals(AudioauraFilterPrefs.LibraryViewMode.GRID, AudioauraFilterPrefs.cycleLibraryViewMode(ctx))
        assertEquals(AudioauraFilterPrefs.LibraryViewMode.LIST, AudioauraFilterPrefs.cycleLibraryViewMode(ctx))

        AudioauraFilterPrefs.setShowYouTube(ctx, false)
        AudioauraFilterPrefs.setOfflineOnly(ctx, true)
        assertEquals(2, AudioauraFilterPrefs.activeFilterCount)
        assertFalse(AudioauraFilterPrefs.allows(AudioauraFilterPrefs.MediaSource.YOUTUBE, isOfflineOrDownloaded = true))
        assertFalse(AudioauraFilterPrefs.allows(AudioauraFilterPrefs.MediaSource.SPOTIFY, isOfflineOrDownloaded = false))
        assertTrue(AudioauraFilterPrefs.allows(AudioauraFilterPrefs.MediaSource.SPOTIFY, isOfflineOrDownloaded = true))
        assertTrue(AudioauraFilterPrefs.allows(AudioauraFilterPrefs.MediaSource.LOCAL, isOfflineOrDownloaded = false))

        AudioauraFilterPrefs.setHomeFilter(ctx, AudioauraFilterPrefs.HomeFilter.RADIO)
        AudioauraFilterPrefs.setShowLiveRadioTab(ctx, false)
        assertFalse(AudioauraFilterPrefs.showLiveRadioTab)
        // Hiding the bottom tab leaves Library's Radio shortcut intact for fallback reachability.
        assertTrue(RadioFeaturePref.showInLibrary)
        assertEquals(AudioauraFilterPrefs.HomeFilter.NONE, AudioauraFilterPrefs.homeFilter)

        // Restore defaults so sibling tests sharing this Robolectric JVM start clean.
        AudioauraFilterPrefs.resetSourceFilters(ctx)
        AudioauraFilterPrefs.setShowLiveRadioTab(ctx, true)
        AudioauraFilterPrefs.setLibraryViewMode(ctx, AudioauraFilterPrefs.LibraryViewMode.LIST)
    }
}
