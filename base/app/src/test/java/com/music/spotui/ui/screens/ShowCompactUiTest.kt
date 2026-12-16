/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.ui.screens

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.navigation.compose.rememberNavController
import app.myspoti.api.MyspotiApi
import app.myspoti.engine.R
import app.myspoti.host.android.MyspotiRuntime
import com.music.spotui.data.entity.PodcastModel
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.preferences.PodcastPrefs
import com.music.spotui.di.Graph
import com.music.spotui.ui.theme.SpotuiTheme
import org.junit.After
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
        PodcastPrefs.finishedOverrides.clear()
        MyspotiRuntime.useApi(stub(MyspotiApi::class.java))
    }

    @After
    fun tearDown() {
        PodcastPrefs.finishedOverrides.clear()
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> stub(type: Class<T>): T = java.lang.reflect.Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, m, args ->
        val r = m.returnType
        when {
            m.name == "toString" -> "stub(${type.simpleName})"
            m.name == "hashCode" -> System.identityHashCode(proxy)
            m.name == "equals" -> proxy === args?.get(0)
            args?.lastOrNull() is kotlin.coroutines.Continuation<*> -> kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
            r == java.lang.Boolean.TYPE -> false
            r == Integer.TYPE -> 0
            r == java.lang.Long.TYPE -> 0L
            r == String::class.java -> ""
            m.name == "getReady" -> kotlinx.coroutines.flow.MutableStateFlow(false)
            kotlinx.coroutines.flow.StateFlow::class.java.isAssignableFrom(r) -> kotlinx.coroutines.flow.MutableStateFlow<Any?>(null)
            List::class.java.isAssignableFrom(r) -> emptyList<Any>()
            Map::class.java.isAssignableFrom(r) -> emptyMap<Any, Any>()
            r.isInterface -> stub(r)
            else -> null
        }
    } as T

    @Test
    fun podcastHeaderAndSpotifyEpisodeCardRenderAndTriggerControls() {
        var played = 0
        var opened = 0
        var menuOpened = 0
        var finishedToggled: Boolean? = null

        val show = PodcastModel(
            id = "show1",
            name = "Science Weekly",
            publisher = "Science Network",
            description = "Deep dives into science.",
            coverUri = "",
            rating = 4.8,
        )
        val htmlDescription = "<p>First paragraph.</p><br/><p>Second paragraph &amp; more details that keep going cleanly.</p>"
        val episode = SongsModel(
            id = 1,
            title = "How Quantum Clocks Measure Time",
            singer = "Science Weekly",
            album = "Science Weekly",
            url = "episode:ep1",
            coverUri = "",
            durationMs = 2_400_000,
            playedPositionMs = 600_000L,
            releaseDate = java.time.LocalDate.now().toString(),
            description = htmlDescription,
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
                            onToggleFinished = { finishedToggled = it },
                        )
                    }
                }
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText("Science Network").assertIsDisplayed()
        rule.onNodeWithText("How Quantum Clocks Measure Time").assertIsDisplayed()
        rule.onNodeWithText("First paragraph. Second paragraph & more details that keep going cleanly.").assertIsDisplayed()
        rule.onNodeWithText("Today • 30min left").assertIsDisplayed()

        val headerBounds = rule.onNodeWithTag("header").getUnclippedBoundsInRoot()
        assertTrue("Expected compact header height <= 230dp, was ${headerBounds.height}", headerBounds.height <= 230.dp)

        rule.onNodeWithContentDescription(rule.activity.getString(R.string.episode_play)).performClick()
        assertEquals(1, played)

        rule.onNodeWithContentDescription(rule.activity.getString(R.string.episode_options)).performClick()
        assertEquals(1, menuOpened)

        rule.onNodeWithContentDescription(rule.activity.getString(R.string.episode_mark_played)).performClick()
        assertEquals(true, finishedToggled)

        rule.onNodeWithText("How Quantum Clocks Measure Time").performClick()
        assertEquals(1, opened)
    }
}
