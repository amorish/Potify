/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.ui.screens

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import app.myspoti.engine.R
import com.music.spotui.data.local.LocalFolderCategory
import com.music.spotui.data.local.LocalFolderEntry
import com.music.spotui.ui.theme.SpotuiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port-xxhdpi", application = Application::class)
class LocalFilesFoldersUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun audiobookHeaderPluralsUseSingularAndPluralGrammar() {
        val res = rule.activity.resources
        assertEquals("1 audiobook", res.getQuantityString(R.plurals.local_audiobooks_count, 1, 1))
        assertEquals("2 audiobooks", res.getQuantityString(R.plurals.local_audiobooks_count, 2, 2))
    }

    @Test
    fun categoryRowShowsChipsInExpectedOrderIncludingAudiobooks() {
        var selected = LocalFilesTab.SONGS
        rule.setContent {
            SpotuiTheme {
                LocalFilesCategoryRow(selected = selected, onSelect = { selected = it })
            }
        }
        val songs = rule.activity.getString(R.string.local_tab_songs)
        val artists = rule.activity.getString(R.string.local_tab_artists)
        val albums = rule.activity.getString(R.string.local_tab_albums)
        val audiobooks = rule.activity.getString(R.string.local_tab_audiobooks)
        val playlistFolders = rule.activity.getString(R.string.local_tab_playlist_folders)

        val songsX = rule.onNodeWithText(songs).fetchSemanticsNode().boundsInRoot.left
        val artistsX = rule.onNodeWithText(artists).fetchSemanticsNode().boundsInRoot.left
        val albumsX = rule.onNodeWithText(albums).fetchSemanticsNode().boundsInRoot.left
        val audiobooksX = rule.onNodeWithText(audiobooks).fetchSemanticsNode().boundsInRoot.left
        val pfX = rule.onNodeWithText(playlistFolders).fetchSemanticsNode().boundsInRoot.left

        assertTrue(songsX < artistsX)
        assertTrue(artistsX < albumsX)
        assertTrue(albumsX < audiobooksX)
        assertTrue(audiobooksX < pfX)

        rule.onNodeWithText(audiobooks).performClick()
        assertEquals(LocalFilesTab.AUDIOBOOKS, selected)
    }

    @Test
    fun foldersSheetShowsCategoryToggleAndAddFolderAction() {
        var addedClicked = false
        var updatedCategory: Pair<String, LocalFolderCategory>? = null
        val entries = listOf(
            LocalFolderEntry(
                pathOrUri = "Music/Albums/",
                name = "Albums",
                subtitlePath = "Music/Albums/",
                trackCount = 12,
                category = LocalFolderCategory.ALBUMS,
                isSafUri = false,
                shown = true,
            ),
            LocalFolderEntry(
                pathOrUri = "content://tree/books",
                name = "Spoken Library",
                subtitlePath = "Spoken Library",
                trackCount = 3,
                category = LocalFolderCategory.AUDIOBOOKS,
                isSafUri = true,
                shown = true,
            ),
        )

        rule.setContent {
            SpotuiTheme {
                LocalFoldersSheetBody(
                    entries = entries,
                    onAddFolderClick = { addedClicked = true },
                    onToggleShown = { _, _ -> },
                    onSelectCategory = { entry, cat -> updatedCategory = entry.pathOrUri to cat },
                    onRemoveSafFolder = {},
                )
            }
        }

        val addLabel = rule.activity.getString(R.string.local_folders_add)
        val audiobooksLabel = rule.activity.getString(R.string.local_folder_type_audiobooks)
        rule.onNodeWithText(addLabel).assertIsDisplayed().performClick()
        assertTrue(addedClicked)

        // Toggle the first entry (currently ALBUMS) to AUDIOBOOKS.
        rule.onAllNodesWithText(audiobooksLabel)[0].performClick()
        assertEquals("Music/Albums/" to LocalFolderCategory.AUDIOBOOKS, updatedCategory)
    }

    @Test
    fun addFolderPromptLetsUserPickAlbumsOrAudiobooksImmediately() {
        var chosen: LocalFolderCategory? = null
        rule.setContent {
            SpotuiTheme {
                LocalFolderCategoryPromptDialog(
                    folderName = "Dune Audio",
                    onChoose = { chosen = it },
                    onDismiss = {},
                )
            }
        }
        val audiobooksLabel = rule.activity.getString(R.string.local_folder_type_audiobooks)
        rule.onNodeWithText(rule.activity.getString(R.string.local_folders_add_category_title)).assertIsDisplayed()
        rule.onNode(hasText(audiobooksLabel) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(LocalFolderCategory.AUDIOBOOKS, chosen)
    }
}
