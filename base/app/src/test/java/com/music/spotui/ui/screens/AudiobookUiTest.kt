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
}
