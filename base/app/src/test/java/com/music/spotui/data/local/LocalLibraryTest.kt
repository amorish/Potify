package com.music.spotui.data.local

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class LocalLibraryTest {
    private fun track(
        id: Long,
        title: String,
        artist: String = "",
        album: String = "",
        albumId: Long = 0L,
        folder: String = "Music/",
        fileName: String = "$title.mp3",
        trackNo: Int = 0,
        durationMs: Long = 180_000L,
        isAudiobook: Boolean = false,
    ) = LocalTrack(
        id = id,
        uri = Uri.parse("content://media/external/audio/media/$id"),
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        artUri = Uri.parse("content://media/external/audio/albumart/$albumId"),
        folder = folder,
        trackNo = trackNo,
        speech = isAudiobook,
        albumId = albumId,
        fileName = fileName,
        isAudiobook = isAudiobook,
    )

    @Test
    fun detectsAudiobooksByFlagExtensionAndFolderName() {
        assertTrue(LocalMusic.isAudiobookFile("Music/", "song.mp3", isAudiobookFlag = true))
        assertTrue(LocalMusic.isAudiobookFile("Download/", "The Hobbit.M4B", isAudiobookFlag = false))
        assertTrue(LocalMusic.isAudiobookFile("Audiobooks/SciFi/", "ch1.mp3", isAudiobookFlag = false))
        assertTrue(LocalMusic.isAudiobookFile("Media/Audio Books/", "ch1.mp3", isAudiobookFlag = false))
        assertFalse(LocalMusic.isAudiobookFile("Music/Daft Punk/", "Random Access Memories.flac", isAudiobookFlag = false))
    }

    @Test
    fun groupsArtistsCaseInsensitivelyAndPutsUnknownLast() {
        val tracks = listOf(
            track(1, "Around the World", artist = "Daft Punk", album = "Homework", albumId = 10),
            track(2, "One More Time", artist = "daft punk", album = "Discovery", albumId = 11),
            track(3, "Mystery", artist = "", album = "Demos", albumId = 12),
        )
        val artists = LocalLibrary.groupArtists(tracks, unknownArtist = "Unknown artist", unknownAlbum = "Unknown album")
        assertEquals(2, artists.size)
        assertEquals("daft punk", artists[0].key)
        assertEquals(2, artists[0].tracks.size)
        assertEquals(2, artists[0].albums.size)
        assertEquals("__unknown__", artists[1].key)
        assertEquals("Unknown artist", artists[1].name)
    }

    @Test
    fun groupsAlbumsByAlbumIdAndSortsTracksByTrackNumber() {
        val tracks = listOf(
            track(1, "Track Ten", artist = "Artist A", album = "Compilation", albumId = 99L, trackNo = 10),
            track(2, "Intro", artist = "Artist B", album = "Compilation", albumId = 99L, trackNo = 1),
            track(3, "Track Two", artist = "Artist A", album = "Compilation", albumId = 99L, trackNo = 2),
        )
        val albums = LocalLibrary.groupAlbums(tracks, unknownAlbum = "Unknown album", unknownArtist = "Unknown artist")
        assertEquals(1, albums.size)
        assertEquals(listOf("Intro", "Track Two", "Track Ten"), albums[0].tracks.map { it.title })
        assertEquals("Artist A", albums[0].artist)
    }

    @Test
    fun groupsFoldersWithNaturalFileOrdering() {
        val tracks = listOf(
            track(1, "Part 10", folder = "Music/Live/", fileName = "10 - Encore.mp3"),
            track(2, "Part 2", folder = "Music/Live/", fileName = "2 - Second.mp3"),
            track(3, "Other", folder = "Download/", fileName = "other.mp3"),
        )
        val folders = LocalLibrary.groupFolders(tracks)
        assertEquals(listOf("Download", "Live"), folders.map { it.name })
        assertEquals(listOf("Part 2", "Part 10"), folders[1].tracks.map { it.title })
    }

    @Test
    fun groupsMultiChapterSubfolderAudiobooksAndKeepsStandaloneM4bSeparate() {
        val tracks = listOf(
            track(1, "Chapter 10", artist = "Frank Herbert", album = "Dune", folder = "Audiobooks/Dune/", fileName = "Chapter 10.mp3", isAudiobook = true),
            track(2, "Chapter 2", artist = "Frank Herbert", album = "Dune", folder = "Audiobooks/Dune/", fileName = "Chapter 2.mp3", isAudiobook = true),
            track(3, "Chapter 1", artist = "Frank Herbert", album = "Dune", folder = "Audiobooks/Dune/", fileName = "Chapter 1.mp3", isAudiobook = true),
            track(4, "Project Hail Mary", artist = "Andy Weir", album = "", folder = "Audiobooks/", fileName = "Project Hail Mary.m4b", isAudiobook = true),
            track(5, "The Martian", artist = "Andy Weir", album = "", folder = "Audiobooks/", fileName = "The Martian.m4b", isAudiobook = true),
            track(6, "Normal Song", artist = "Artist", album = "Album", folder = "Music/", isAudiobook = false),
        )
        val books = LocalLibrary.groupAudiobooks(tracks, unknownAuthor = "Unknown author")
        assertEquals(listOf("Dune", "Project Hail Mary", "The Martian"), books.map { it.title })
        assertEquals(listOf("Chapter 1", "Chapter 2", "Chapter 10"), books[0].chapters.map { it.title })
        assertEquals(540_000L, books[0].totalDurationMs)
        assertEquals(1, books[1].chapters.size)
        assertEquals(1, books[2].chapters.size)
        // Deterministic IDs across calls
        val booksAgain = LocalLibrary.groupAudiobooks(tracks.reversed(), unknownAuthor = "Unknown author")
        assertEquals(books.map { it.id }, booksAgain.map { it.id })
    }

    @Test
    fun userCanMarkAndUnmarkAudiobookFolders() {
        val ctx = RuntimeEnvironment.getApplication()
        assertFalse(LocalAudiobookFolders.isAudiobookFolder(ctx, "Download/Books/", autoDetected = false))
        LocalAudiobookFolders.set(ctx, "Download/Books/", true)
        assertTrue(LocalAudiobookFolders.isAudiobookFolder(ctx, "Download/Books/", autoDetected = false))
        LocalAudiobookFolders.set(ctx, "Audiobooks/Misclassified/", false)
        assertFalse(LocalAudiobookFolders.isAudiobookFolder(ctx, "Audiobooks/Misclassified/", autoDetected = true))
    }
}
