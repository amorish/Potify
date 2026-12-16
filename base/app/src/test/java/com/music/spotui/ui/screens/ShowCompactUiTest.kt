/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.ui.screens

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.navigation.compose.rememberNavController
import app.myspoti.engine.R
import com.music.spotui.data.entity.PodcastModel
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.di.Graph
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
class ShowCompactUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        Graph::class.java.getDeclaredField("app").apply { isAccessible = true }.set(null, app)
    }

    @Test
    fun podcastHeaderAndEpisodeRowRenderCompactlyWithClampedDescription() {
        var played = 0
        var opened = 0
        var menuOpened = 0

        val show = PodcastModel(
            id = "show1",
            name = "Science Weekly",
            publisher = "Science Network",
            description = "Deep dives into science.",
            coverUri = "",
            rating = 4.8,
        )
        val longDescription = "First paragraph.\n\nSecond paragraph that keeps going for a very long time so it exceeds two lines easily and gets ellipsized cleanly."
        val episode = SongsModel(
            id = 1,
            title = "How Quantum Clocks Measure Time",
            singer = "Science Weekly",
            album = "Science Weekly",
            url = "episode:ep1",
            coverUri = "",
            durationMs = 2_400_000,
            playedPositionMs = 600_000L,
            releaseDate = "2025-10-01",
            description = longDescription,
        )

        rule.setContent {
            SpotuiTheme {
                val nav = rememberNavController()
                Column {
                    Column(Modifier.testTag("header")) {
                        Header(
                            navController = nav,
                            show = show,
                            fallbackName = "Science Weekly",
                            cover = "",
                            audiobook = false,
                            following = false,
                            onFollow = {},
                        )
                    }
                    Column(Modifier.testTag("episode")) {
                        EpisodeRow(
                            episode = episode,
                            playing = false,
                            finished = false,
                            isNew = true,
                            onPlay = { played++ },
                            onOpen = { opened++ },
                            onMenu = { menuOpened++ },
                        )
                    }
                }
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText("Science Weekly").assertIsDisplayed()
        rule.onNodeWithText("Science Network").assertIsDisplayed()
        rule.onNodeWithText("How Quantum Clocks Measure Time").assertIsDisplayed()

        val collapsedDesc = longDescription.replace(Regex("\\s+"), " ").trim()
        rule.onNodeWithText(collapsedDesc).assertIsDisplayed()

        val headerBounds = rule.onNodeWithTag("header").getUnclippedBoundsInRoot()
        val episodeBounds = rule.onNodeWithTag("episode").getUnclippedBoundsInRoot()
        assertTrue("Expected compact header height <= 230dp, was ${headerBounds.height}", headerBounds.height <= 230.dp)
        assertTrue("Expected compact episode row height <= 140dp, was ${episodeBounds.height}", episodeBounds.height <= 140.dp)

        rule.onNodeWithContentDescription(rule.activity.getString(R.string.episode_play)).performClick()
        assertEquals(1, played)

        rule.onNodeWithContentDescription(rule.activity.getString(R.string.episode_options)).performClick()
        assertEquals(1, menuOpened)

        rule.onNodeWithText("How Quantum Clocks Measure Time").performClick()
        assertEquals(1, opened)
    }
}
