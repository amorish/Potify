/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.ui.navigation

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
                    ) { _ ->
                        NavHost(navController, startDestination = Routes.Home.route, modifier = Modifier.fillMaxSize()) {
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
}
