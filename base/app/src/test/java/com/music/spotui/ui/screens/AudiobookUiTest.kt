/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.ui.screens

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.rememberNavController
import app.myspoti.engine.R
import com.music.spotui.data.audiobooks.OpenAudiobook
import com.music.spotui.data.audiobooks.OpenAudiobookChapter
import com.music.spotui.data.audiobooks.OpenAudiobookClient
import com.music.spotui.data.audiobooks.OpenAudiobookSource
import com.music.spotui.data.local.LocalAudiobookProgress
import com.music.spotui.ui.theme.SpotuiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port-xxhdpi", application = Application::class)
class AudiobookUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setup() {
        com.music.spotui.di.Graph::class.java.getDeclaredField("app").apply { isAccessible = true }
            .set(null, org.robolectric.RuntimeEnvironment.getApplication())
        LocalAudiobookProgress.resetForTest()
    }

    @Test
    fun showHeaderShowsFindFreeStreamButtonOnlyForAudiobooks() {
        var clicked = 0
        var audiobook by mutableStateOf(true)
        val findFreeLabel = rule.activity.getString(R.string.audiobook_find_free_stream)

        rule.setContent {
            SpotuiTheme {
                val nav = rememberNavController()
                Header(
                    navController = nav,
                    show = null,
                    fallbackName = "Pride and Prejudice",
                    cover = "",
                    audiobook = audiobook,
                    following = false,
                    onFollow = {},
                    onFindFreeStream = if (audiobook) ({ clicked++ }) else null,
                )
            }
        }

        rule.onNodeWithText(findFreeLabel).assertIsDisplayed().performClick()
        assertEquals(1, clicked)

        audiobook = false
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText(findFreeLabel).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun openAudiobookScreenDisplaysChaptersBookmarksResumeAndDownloadCta() {
        val book = OpenAudiobook(
            id = "lv:52",
            source = OpenAudiobookSource.LIBRIVOX,
            sourceId = "52",
            title = "Pride and Prejudice",
            author = "Jane Austen",
            description = "Public domain classic.",
            coverUrl = "",
            totalDurationMs = 1_200_000L,
            chapterCount = 2,
            chapters = listOf(
                OpenAudiobookChapter(0, "Chapter 1", "https://archive.org/download/pride/01.mp3", 600_000L),
                OpenAudiobookChapter(1, "Chapter 2", "https://archive.org/download/pride/02.mp3", 600_000L),
            ),
        )
        OpenAudiobookClient.remember(book)
        LocalAudiobookProgress.save(
            bookId = book.id,
            chapterUri = "https://archive.org/download/pride/02.mp3",
            chapterTitle = "Chapter 2",
            positionMs = 125_000L,
            durationMs = 600_000L,
        )
        LocalAudiobookProgress.addBookmark(
            bookId = book.id,
            chapterUri = "https://archive.org/download/pride/01.mp3",
            chapterTitle = "Chapter 1",
            positionMs = 45_000L,
        )

        rule.setContent {
            SpotuiTheme {
                val nav = rememberNavController()
                OpenAudiobookScreen(navController = nav, bookId = book.id)
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText("Pride and Prejudice").assertIsDisplayed()
        rule.onNodeWithText("LibriVox").assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.local_audiobook_resume)).assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.open_audiobook_download)).assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.open_audiobook_bookmarks)).assertIsDisplayed()
    }

    @Test
    fun audiobookHeaderShowsRemainingTimeAndResumeButtonAndChapterRowJumps() {
        var resumed = 0
        var chapterTapped = 0
        val resumeState = com.music.spotui.ui.viewmodel.AudiobookResumeState(
            bookId = "spotify:audiobook:dune",
            resumeIndex = 1,
            resumePositionMs = 300_000L,
            hasStarted = true,
            finished = false,
            totalDurationMs = 7_200_000L,
            remainingDurationMs = 5_400_000L,
            progressFraction = 0.25f,
            saved = null,
        )
        val chapter = com.music.spotui.data.entity.SongsModel(
            id = 1,
            title = "Chapter 2: Arrakis",
            album = "Dune",
            singer = "Frank Herbert",
            coverUri = "",
            url = "chapter:ch2",
            durationMs = 1_800_000,
        )

        rule.setContent {
            SpotuiTheme {
                androidx.compose.foundation.layout.Column {
                    Header(
                        navController = rememberNavController(),
                        show = com.music.spotui.data.entity.PodcastModel(
                            id = "dune",
                            name = "Dune",
                            publisher = "Frank Herbert",
                            coverUri = "",
                            authors = listOf("Frank Herbert"),
                            narrators = listOf("Simon Vance"),
                            audiobook = true,
                        ),
                        fallbackName = "Dune",
                        cover = "",
                        audiobook = true,
                        following = false,
                        onFollow = {},
                        chapterCount = 10,
                        resumeState = resumeState,
                        resumeChapterLabel = "Chapter 2: Arrakis",
                        isPlayingThisBook = false,
                        onResumeOrPlay = { resumed++ },
                    )
                    AudiobookChapterRow(
                        index = 1,
                        chapter = chapter,
                        current = false,
                        isResumeTarget = true,
                        finished = false,
                        progressFraction = 0.3f,
                        resumeOffsetMs = 300_000L,
                        onPlay = { chapterTapped++ },
                        onMenu = {},
                    )
                }
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText("Dune").assertIsDisplayed()
        rule.onNodeWithText("Frank Herbert").assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.local_audiobook_resume)).assertIsDisplayed().performClick()
        assertEquals(1, resumed)

        rule.onNodeWithText("Chapter 2: Arrakis").assertIsDisplayed().performClick()
        assertEquals(1, chapterTapped)
    }

    @Test
    fun sleepTimerSheetDisplaysAudiobookPresetsAndEndOfChapterOption() {
        var pickedMinutes: Int? = -99
        rule.setContent {
            SpotuiTheme {
                com.music.spotui.ui.components.SleepTimerSheetContent(
                    active = true,
                    isSpeech = true,
                    isAudiobook = true,
                    waitingEndOfChapter = false,
                    remainingMs = 420_000L,
                    onPickMinutes = { pickedMinutes = it },
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText(rule.activity.getString(R.string.mute_chat_duration_one_hour)).assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.context_menu_sleep_timer_turn_off)).assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.sleep_timer_end_of_chapter)).assertIsDisplayed().performClick()
        assertEquals(0, pickedMinutes)
    }
}
