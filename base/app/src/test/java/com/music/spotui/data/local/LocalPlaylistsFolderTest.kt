package com.music.spotui.data.local

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class LocalPlaylistsFolderTest {
    @Before
    fun setup() {
        LocalPlaylists.resetForTest()
    }

    @Test
    fun folderLifecycleAndMovingPlaylistsPreservesPlaylistsOnFolderDelete() {
        val gym = LocalPlaylists.createFolder("Gym")
        val chill = LocalPlaylists.createFolder("Chill")
        val p1 = LocalPlaylists.create("Workout", folderId = gym.id)
        val p2 = LocalPlaylists.create("Running")

        assertEquals(listOf("Chill", "Gym"), LocalPlaylists.folderList().map { it.name })
        assertEquals(listOf(p1.id), LocalPlaylists.playlistsInFolder(gym.id).map { it.id })
        assertEquals(listOf(p2.id), LocalPlaylists.playlistsInFolder(null).map { it.id })

        LocalPlaylists.moveToFolder(p2.id, chill.id)
        assertEquals(listOf(p2.id), LocalPlaylists.playlistsInFolder(chill.id).map { it.id })
        assertEquals(emptyList<String>(), LocalPlaylists.playlistsInFolder(null).map { it.id })

        LocalPlaylists.renameFolder(gym.id, "Training")
        assertEquals("Training", LocalPlaylists.folders[gym.id]?.name)

        // Deleting a folder moves its playlists back to top level rather than deleting them
        LocalPlaylists.deleteFolder(gym.id)
        assertNull(LocalPlaylists.folders[gym.id])
        assertNull(LocalPlaylists.playlists[p1.id]?.folderId)
        assertEquals(listOf(p1.id), LocalPlaylists.playlistsInFolder(null).map { it.id })
    }

    @Test
    fun serializesFoldersAndReadsLegacyJsonWithoutFolders() {
        val folder = LocalPlaylists.createFolder("Roadtrip")
        val playlist = LocalPlaylists.create("Highway", folderId = folder.id)
        val json = LocalPlaylists.write()

        LocalPlaylists.resetForTest()
        LocalPlaylists.read(json)
        assertEquals("Roadtrip", LocalPlaylists.folders[folder.id]?.name)
        assertEquals(folder.id, LocalPlaylists.playlists[playlist.id]?.folderId)

        // Legacy version 1 payload without "folders" or "folderId"
        val legacy = JSONObject()
            .put("version", 1)
            .put(
                "playlists",
                JSONArray().put(
                    JSONObject()
                        .put("id", "legacy-1")
                        .put("name", "Old Mix")
                        .put("created", 1234L)
                        .put("items", JSONArray())
                )
            )
            .put("additions", JSONObject())
            .toString()

        LocalPlaylists.resetForTest()
        LocalPlaylists.read(legacy)
        assertEquals("Old Mix", LocalPlaylists.playlists["legacy-1"]?.name)
        assertNull(LocalPlaylists.playlists["legacy-1"]?.folderId)
        assertEquals(0, LocalPlaylists.folders.size)
    }
}
