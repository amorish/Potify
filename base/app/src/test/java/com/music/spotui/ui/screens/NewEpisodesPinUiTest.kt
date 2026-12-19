/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.ui.screens

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.rememberNavController
import app.myspoti.api.MyspotiApi
import app.myspoti.engine.R
import app.myspoti.host.android.MyspotiRuntime
import com.music.spotui.data.api.Api
import com.music.spotui.data.entity.LibraryEntry
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.preferences.NewEpisodesPinPref
import com.music.spotui.data.preferences.PodcastPrefs
import com.music.spotui.di.Graph
import com.music.spotui.ui.components.ProvideWindowSize
import com.music.spotui.ui.components.cleanEpisodeDescription
import com.music.spotui.ui.components.episodeRelativeDateLabel
import com.music.spotui.ui.theme.SpotuiTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class NewEpisodesPinUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        Graph::class.java.getDeclaredField("app").apply { isAccessible = true }.set(null, app)
        NewEpisodesPinPref.init(app)
        NewEpisodesPinPref.set(app, false)
        PodcastPrefs.finishedOverrides.clear()
        app.getSharedPreferences("podcast_state", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        MyspotiRuntime.useApi(stub(MyspotiApi::class.java))
    }

    @After fun tearDown() {
        com.music.spotui.di.EpisodeListQueue.clear()
        PodcastPrefs.finishedOverrides.clear()
        val app = RuntimeEnvironment.getApplication()
        app.getSharedPreferences("podcast_state", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        NewEpisodesPinPref.set(app, false)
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

    private fun newEpisodesEntry() = LibraryEntry(
        spotifyId = Api.HomeCache.NEW_EPISODES_ID,
        name = "New episodes",
        subtitle = "From the shows you follow",
        coverUri = "",
        isPlaylist = true,
    )

    private fun openThreeDotsAndPin() {
        val menuDesc = rule.activity.getString(R.string.content_description_context_menu)
        val pinLabel = rule.activity.getString(R.string.library_pin)
        rule.onNodeWithContentDescription(menuDesc).assertIsDisplayed().performClick()
        rule.onNodeWithText(pinLabel).assertIsDisplayed()
        // ModalBottomSheet renders in a separate Dialog window; invoke its click semantics directly under Robolectric.
        rule.onNode(hasText(pinLabel) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertTrue(NewEpisodesPinPref.pinned)
    }

    @Test fun newEpisodesHasMenuWithoutSpotifyUri() {
        assertTrue(libraryEntryHasMenu(newEpisodesEntry()))
        assertTrue(libraryEntryHasMenu(LibraryEntry("pl1", "Playlist", "", "", isPlaylist = true, uri = "spotify:playlist:pl1")))
        assertFalse(libraryEntryHasMenu(LibraryEntry(Api.HomeCache.LOCAL_FILES_ID, "Local Files", "", "", isPlaylist = true)))
        assertFalse(libraryEntryHasMenu(LibraryEntry(Api.HomeCache.DOWNLOADS_ID, "Downloads", "", "", isPlaylist = true)))
    }

    @Test fun libraryGridShowsThreeDotsOnNewEpisodesAndPinsToLibrary() {
        val entry = newEpisodesEntry()
        rule.setContent {
            SpotuiTheme {
                ProvideWindowSize {
                    LibraryGridScreen(PaddingValues(0.dp), listOf(entry), emptyList(), rememberNavController())
                }
            }
        }
        openThreeDotsAndPin()
    }

    @Test fun libraryListShowsThreeDotsOnNewEpisodesAndPinsToLibrary() {
        val entry = newEpisodesEntry()
        rule.setContent {
            SpotuiTheme {
                ProvideWindowSize {
                    SumUpLibraryScreen(PaddingValues(0.dp), listOf(entry), emptyList(), rememberNavController())
                }
            }
        }
        openThreeDotsAndPin()
    }

    @Test fun newEpisodesScreenShowsThreeDotsInHeaderAndPinsToLibrary() {
        rule.setContent {
            SpotuiTheme {
                ProvideWindowSize {
                    NewEpisodesScreen(rememberNavController())
                }
            }
        }
        openThreeDotsAndPin()
    }

    @Test fun tappingEpisodeInNewEpisodesStartsPlaybackAndQueuesFollowingEpisodesInOrder() {
        val feed = listOf(
            SongsModel(id = 10, title = "Ep Zero", album = "Show A", singer = "Host A", coverUri = "", url = "episode:ep0"),
            SongsModel(id = 11, title = "Ep One", album = "Show B", singer = "Host B", coverUri = "", url = "episode:ep1"),
            SongsModel(id = 12, title = "Ep Two", album = "Show C", singer = "Host C", coverUri = "", url = "episode:ep2"),
            SongsModel(id = 13, title = "Ep Three", album = "Show D", singer = "Host D", coverUri = "", url = "episode:ep3"),
        )
        rule.setContent {
            SpotuiTheme {
                ProvideWindowSize {
                    NewEpisodesScreen(rememberNavController(), episodesOverride = feed)
                }
            }
        }
        rule.onNodeWithText("Ep One").assertIsDisplayed().performClick()
        rule.waitForIdle()

        assertTrue(com.music.spotui.di.EpisodeListQueue.active)
        assertEquals("Ep One", Graph.currentSongState.title.value)
        val q = com.music.spotui.di.SongPlayer.engineQueue.value
        assertEquals("Ep One", q.current?.title)
        assertEquals(listOf("Ep Two", "Ep Three"), q.nextUp.map { it.song.title })
    }

    @Test fun tappingPlayButtonInNewEpisodesQueuesFollowingEpisodesInOrder() {
        val feed = listOf(
            SongsModel(id = 20, title = "Ep Alpha", album = "Show A", singer = "Host A", coverUri = "", url = "episode:epa"),
            SongsModel(id = 21, title = "Ep Beta", album = "Show B", singer = "Host B", coverUri = "", url = "episode:epb"),
            SongsModel(id = 22, title = "Ep Gamma", album = "Show C", singer = "Host C", coverUri = "", url = "episode:epc"),
        )
        rule.setContent {
            SpotuiTheme {
                ProvideWindowSize {
                    NewEpisodesScreen(rememberNavController(), episodesOverride = feed)
                }
            }
        }
        rule.onAllNodesWithContentDescription(rule.activity.getString(R.string.episode_play))[0].performClick()
        rule.waitForIdle()

        assertTrue(com.music.spotui.di.EpisodeListQueue.active)
        assertEquals("Ep Alpha", Graph.currentSongState.title.value)
        val q = com.music.spotui.di.SongPlayer.engineQueue.value
        assertEquals(listOf("Ep Beta", "Ep Gamma"), q.nextUp.map { it.song.title })
    }

    @Test fun continueListeningCardDisplaysTimeLeftAndMarksFinished() {
        val yesterday = java.time.LocalDate.now().minusDays(1).toString()
        val inProgress = SongsModel(
            id = 30,
            title = "In Progress Episode",
            album = "Show Resume",
            singer = "Show Resume",
            url = "episode:resume1",
            coverUri = "",
            durationMs = 4_920_000, // 82 min total
            playedPositionMs = 600_000L, // 10 min played -> 1h 12min left
            releaseDate = yesterday,
        )
        val other = SongsModel(
            id = 31,
            title = "Fresh Feed Episode",
            album = "Another Show",
            singer = "Another Show",
            url = "episode:fresh1",
            coverUri = "",
            durationMs = 780_000,
            releaseDate = yesterday,
        )
        rule.setContent {
            SpotuiTheme {
                ProvideWindowSize {
                    NewEpisodesScreen(
                        rememberNavController(),
                        episodesOverride = listOf(other),
                        continueEpisodeOverride = inProgress,
                    )
                }
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText(rule.activity.getString(R.string.new_episodes_continue_listening)).assertIsDisplayed()
        rule.onNodeWithText("Yesterday • 1h 12min left").assertIsDisplayed()

        // Mark finished from the Continue listening card checkmark (first Checkmark in screen).
        rule.onAllNodesWithContentDescription(rule.activity.getString(R.string.episode_mark_played))[0].performClick()
        rule.waitForIdle()

        assertTrue(PodcastPrefs.isFinished(inProgress))
        rule.onNodeWithText(rule.activity.getString(R.string.new_episodes_continue_listening)).assertDoesNotExist()
    }

    @Test fun overflowMenuOpensSpotifyEpisodeActionSheet() {
        val ep = SongsModel(
            id = 40,
            title = "Deep Dive Episode",
            album = "Tech Talk",
            singer = "Tech Talk",
            publisher = "Audio Studio",
            showId = "show40",
            url = "episode:ep40",
            coverUri = "",
            durationMs = 780_000, // 13 min
            releaseDate = java.time.LocalDate.now().toString(),
            description = "<p>Clean <b>summary</b> text</p>",
        )
        rule.setContent {
            SpotuiTheme {
                ProvideWindowSize {
                    NewEpisodesScreen(rememberNavController(), episodesOverride = listOf(ep))
                }
            }
        }
        rule.onNodeWithText("Today • 13min").assertIsDisplayed()
        rule.onNodeWithText("Clean summary text").assertIsDisplayed()

        rule.onAllNodesWithContentDescription(rule.activity.getString(R.string.episode_options))[0].performClick()
        rule.waitForIdle()

        rule.onNodeWithText("Tech Talk • Audio Studio").assertIsDisplayed()
        rule.onNode(hasText(rule.activity.getString(R.string.a11y_share)) and hasClickAction()).assertIsDisplayed()
        rule.onNode(hasText(rule.activity.getString(R.string.episode_save)) and hasClickAction()).assertIsDisplayed()
        rule.onNode(hasText(rule.activity.getString(R.string.context_menu_add_to_playlist)) and hasClickAction()).assertIsDisplayed()
        rule.onNode(hasText(rule.activity.getString(R.string.episode_download)) and hasClickAction()).assertIsDisplayed()
        rule.onNode(hasText(rule.activity.getString(R.string.episode_mark_played)) and hasClickAction()).assertIsDisplayed()
        rule.onNode(hasText(rule.activity.getString(R.string.episode_play_next)) and hasClickAction()).assertIsDisplayed()
        rule.onNode(hasText(rule.activity.getString(R.string.episode_add_queue)) and hasClickAction()).assertIsDisplayed()
        rule.onNode(hasText(rule.activity.getString(R.string.episode_go_to_queue)) and hasClickAction()).assertIsDisplayed()
        rule.onNode(hasText(rule.activity.getString(R.string.episode_go_to_podcast)) and hasClickAction()).assertIsDisplayed()
        rule.onNode(hasText(rule.activity.getString(R.string.episode_go_to_episode)) and hasClickAction()).assertIsDisplayed()
    }

    @Test fun helperFormatsStripHtmlAndComputeRelativeDates() {
        assertEquals("Hello & world 'test'", cleanEpisodeDescription("<p>Hello &amp; <b>world</b></p><br/>\n&#39;test&#39;"))
        val today = java.time.LocalDate.of(2026, 12, 16)
        assertEquals("Today", episodeRelativeDateLabel("2026-12-16T08:00:00Z", "Today", "Yesterday", today))
        assertEquals("Yesterday", episodeRelativeDateLabel("2026-12-15", "Today", "Yesterday", today))
    }
}
