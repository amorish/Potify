/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.ui.navigation

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.myspoti.engine.R
import com.music.spotui.di.Graph
import com.music.spotui.ui.components.ProvideWindowSize
import com.music.spotui.ui.theme.SpotuiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port-xxhdpi", application = Application::class)
class BottomNavLiveRadioUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        Graph::class.java.getDeclaredField("app").apply { isAccessible = true }.set(null, app)
        com.music.spotui.data.preferences.AudioauraFilterPrefs.init(app)
        com.music.spotui.data.preferences.AudioauraFilterPrefs.setShowLiveRadioTab(app, true)
    }

    @Test
    fun liveRadioTabHasIconLabelAndRoutesToLiveRadio() {
        assertTrue(Routes.LiveRadio.icon != 0)
        assertTrue(Routes.LiveRadio.selectedIcon != 0)
        assertEquals(R.string.live_radio_title, Routes.LiveRadio.labelRes)
        assertTrue(Routes.LiveRadio in TabItems)

        lateinit var navController: NavHostController
        rule.setContent {
            SpotuiTheme {
                ProvideWindowSize {
                    navController = rememberNavController()
                    Scaffold(
                        bottomBar = { MainBottomNavigation(navController) },
                    ) { innerPadding ->
                        NavHost(navController, startDestination = Routes.Home.route, modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                            composable(Routes.Home.route) { Box(Modifier.fillMaxSize()) }
                            composable(Routes.Search.route) { Box(Modifier.fillMaxSize()) }
                            composable(Routes.Library.route) { Box(Modifier.fillMaxSize()) }
                            composable(Routes.LiveRadio.route) { Box(Modifier.fillMaxSize()) }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()

        val homeLabel = rule.activity.getString(R.string.navigationbar_musicappitems_home_title)
        val liveRadioLabel = rule.activity.getString(R.string.live_radio_title)
        val searchLabel = rule.activity.getString(R.string.navigationbar_musicappitems_search_title)

        rule.onNodeWithText(homeLabel).assertIsSelected()
        rule.onNodeWithText(liveRadioLabel).assertIsDisplayed().assertIsNotSelected().performClick()
        rule.waitForIdle()

        assertEquals(Routes.LiveRadio.route, navController.currentBackStackEntry?.destination?.route)
        rule.onNodeWithText(liveRadioLabel).assertIsSelected()
        rule.onNodeWithText(homeLabel).assertIsNotSelected()

        rule.onNodeWithText(searchLabel).assertIsDisplayed().performClick()
        rule.waitForIdle()

        assertEquals(Routes.Search.route, navController.currentBackStackEntry?.destination?.route)
        rule.onNodeWithText(searchLabel).assertIsSelected()
        rule.onNodeWithText(liveRadioLabel).assertIsNotSelected()
    }

    @Test
    fun hidingLiveRadioTabPersistsRedirectsActiveTabAndKeepsFallbackReachable() {
        val app = rule.activity.application
        com.music.spotui.data.preferences.AudioauraFilterPrefs.init(app)
        com.music.spotui.data.preferences.AudioauraFilterPrefs.setShowLiveRadioTab(app, true)
        assertTrue(Routes.LiveRadio in TabItems)

        lateinit var navController: NavHostController
        rule.setContent {
            SpotuiTheme {
                ProvideWindowSize {
                    navController = rememberNavController()
                    Scaffold(
                        bottomBar = { MainBottomNavigation(navController) },
                    ) { innerPadding ->
                        NavHost(navController, startDestination = Routes.Home.route, modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                            composable(Routes.Home.route) { Box(Modifier.fillMaxSize()) }
                            composable(Routes.Search.route) { Box(Modifier.fillMaxSize()) }
                            composable(Routes.Library.route) { Box(Modifier.fillMaxSize()) }
                            composable(Routes.LiveRadio.route) { Box(Modifier.fillMaxSize()) }
                            composable(Routes.Settings.route) { Box(Modifier.fillMaxSize()) }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()

        val homeLabel = rule.activity.getString(R.string.navigationbar_musicappitems_home_title)
        val searchLabel = rule.activity.getString(R.string.navigationbar_musicappitems_search_title)
        val libraryLabel = rule.activity.getString(R.string.navigationbar_musicappitems_yourlibrary_title)
        val liveRadioLabel = rule.activity.getString(R.string.live_radio_title)

        // Open Live Radio as the active root tab.
        rule.onNodeWithText(liveRadioLabel).assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals(Routes.LiveRadio.route, navController.currentBackStackEntry?.destination?.route)

        // Hiding the bottom tab removes the item, persists across reload, and redirects cleanly to Library.
        rule.runOnUiThread {
            com.music.spotui.data.preferences.AudioauraFilterPrefs.setShowLiveRadioTab(app, false)
        }
        rule.waitForIdle()

        assertEquals(false, com.music.spotui.data.preferences.AudioauraFilterPrefs.showLiveRadioTab)
        com.music.spotui.data.preferences.AudioauraFilterPrefs.init(app)
        assertEquals(false, com.music.spotui.data.preferences.AudioauraFilterPrefs.showLiveRadioTab)
        assertTrue(Routes.LiveRadio !in TabItems)
        rule.onNodeWithText(liveRadioLabel).assertDoesNotExist()
        rule.onNodeWithText(homeLabel).assertIsDisplayed()
        rule.onNodeWithText(searchLabel).assertIsDisplayed()
        rule.onNodeWithText(libraryLabel).assertIsDisplayed()
        assertEquals(Routes.Library.route, navController.currentBackStackEntry?.destination?.route)

        // Pushed fallback navigation from Settings still opens Live Radio while the tab is hidden.
        rule.runOnUiThread {
            navController.navigate(Routes.Settings.route)
            navController.navigate(Routes.LiveRadio.route)
        }
        rule.waitForIdle()
        assertEquals(Routes.LiveRadio.route, navController.currentBackStackEntry?.destination?.route)
        rule.onNodeWithText(liveRadioLabel).assertDoesNotExist()

        // Restore default so sibling tests start clean.
        rule.runOnUiThread {
            com.music.spotui.data.preferences.AudioauraFilterPrefs.setShowLiveRadioTab(app, true)
        }
        rule.waitForIdle()
        assertTrue(Routes.LiveRadio in TabItems)
    }

    @Test
    fun hidingLiveRadioTabFromSettingsRedirectsToRootTabOnBack() {
        val app = rule.activity.application
        com.music.spotui.data.preferences.AudioauraFilterPrefs.init(app)
        com.music.spotui.data.preferences.AudioauraFilterPrefs.setShowLiveRadioTab(app, true)

        lateinit var navController: NavHostController
        rule.setContent {
            SpotuiTheme {
                ProvideWindowSize {
                    navController = rememberNavController()
                    Scaffold(
                        bottomBar = { MainBottomNavigation(navController) },
                    ) { innerPadding ->
                        NavHost(navController, startDestination = Routes.Home.route, modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                            composable(Routes.Home.route) { Box(Modifier.fillMaxSize()) }
                            composable(Routes.Search.route) { Box(Modifier.fillMaxSize()) }
                            composable(Routes.Library.route) { Box(Modifier.fillMaxSize()) }
                            composable(Routes.LiveRadio.route) { Box(Modifier.fillMaxSize()) }
                            composable(Routes.Settings.route) { Box(Modifier.fillMaxSize()) }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()

        // Flow: Library -> LiveRadio (root tab) -> Settings -> toggle Live Radio OFF -> Back
        rule.runOnUiThread {
            navController.navigate(Routes.Library.route)
            navController.navigate(Routes.LiveRadio.route)
            navController.currentBackStackEntry?.savedStateHandle?.set(KEY_LIVE_RADIO_TAB_ORIGIN, true)
            navController.navigate(Routes.Settings.route)
            com.music.spotui.data.preferences.AudioauraFilterPrefs.setShowLiveRadioTab(app, false)
        }
        rule.waitForIdle()

        rule.runOnUiThread {
            navController.popBackStack()
        }
        rule.waitForIdle()

        val current = navController.currentBackStackEntry?.destination?.route
        assertTrue(current == Routes.Library.route || current == Routes.Home.route)

        // Restore default
        rule.runOnUiThread {
            com.music.spotui.data.preferences.AudioauraFilterPrefs.setShowLiveRadioTab(app, true)
        }
        rule.waitForIdle()
    }

    @Test
    fun shouldRedirectHiddenLiveRadioDistinguishesActiveTabFromPushedFallback() {
        assertTrue(
            shouldRedirectHiddenLiveRadio(
                wasRadioTabVisible = true,
                radioTabVisible = false,
                currentRoute = Routes.LiveRadio.route,
                hasPreviousBackStackEntry = true,
            ),
        )
        assertTrue(
            shouldRedirectHiddenLiveRadio(
                wasRadioTabVisible = false,
                radioTabVisible = false,
                currentRoute = Routes.LiveRadio.route,
                hasPreviousBackStackEntry = false,
            ),
        )
        assertEquals(
            false,
            shouldRedirectHiddenLiveRadio(
                wasRadioTabVisible = false,
                radioTabVisible = false,
                currentRoute = Routes.LiveRadio.route,
                hasPreviousBackStackEntry = true,
            ),
        )
        assertEquals(Routes.Library.route, fallbackTabRoute(hasLibraryRoute = true))
        assertEquals(Routes.Home.route, fallbackTabRoute(hasLibraryRoute = false))
    }
}
