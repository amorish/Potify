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

    @Test
    fun folderCategoriesPersistAndDefaultLegacyAddedFoldersToAlbums() {
        val ctx = RuntimeEnvironment.getApplication()
        // Simulate a previously saved SAF folder JSON without a "category" field.
        val prefs = ctx.getSharedPreferences("local_folders", android.content.Context.MODE_PRIVATE)
        prefs.edit().clear().putString(
            "saf_folders",
            """[{"uri":"content://tree/legacy","name":"Legacy Music"}]""",
        ).commit()

        val loaded = LocalFolders.safFolders(ctx)
        assertEquals(1, loaded.size)
        assertEquals(LocalFolderCategory.ALBUMS, loaded[0].category)
        assertEquals(LocalFolderCategory.ALBUMS, LocalFolders.category(ctx, "content://tree/legacy"))

        // Add a new folder as AUDIOBOOKS and switch another folder between ALBUMS and AUDIOBOOKS.
        LocalFolders.addSafFolder(ctx, "content://tree/books", "Spoken Books", LocalFolderCategory.AUDIOBOOKS)
        assertEquals(LocalFolderCategory.AUDIOBOOKS, LocalFolders.category(ctx, "content://tree/books"))
        assertEquals(LocalFolderCategory.AUDIOBOOKS, LocalFolders.safFolders(ctx).first { it.pathOrUri == "content://tree/books" }.category)

        LocalFolders.setCategory(ctx, "content://tree/legacy", LocalFolderCategory.AUDIOBOOKS)
        assertEquals(LocalFolderCategory.AUDIOBOOKS, LocalFolders.category(ctx, "content://tree/legacy"))
        assertEquals(LocalFolderCategory.AUDIOBOOKS, LocalFolders.safFolders(ctx).first { it.pathOrUri == "content://tree/legacy" }.category)

        LocalFolders.setCategory(ctx, "content://tree/books", LocalFolderCategory.ALBUMS)
        assertEquals(LocalFolderCategory.ALBUMS, LocalFolders.category(ctx, "content://tree/books"))

        LocalFolders.removeSafFolder(ctx, "content://tree/legacy")
        assertFalse(LocalFolders.safFolders(ctx).any { it.pathOrUri == "content://tree/legacy" })
    }

    @Test
    fun strictSeparationExcludesAudiobookFoldersFromMusicAndAlbumsFromAudiobooks() {
        val bookFolderTrack = track(
            id = 1,
            title = "Lecture 01",
            artist = "Prof Smith",
            album = "Physics",
            folder = "Download/Lectures/",
            fileName = "01.mp3",
            isAudiobook = false,
        )
        val musicInAudiobooksDir = track(
            id = 2,
            title = "Synthwave Beat",
            artist = "Neon",
            album = "Night Drive",
            folder = "Audiobooks/MusicInDisguise/",
            fileName = "01 - Beat.m4b",
            isAudiobook = true,
        )

        val categorized = LocalMusic.applyFolderCategories(
            tracks = listOf(bookFolderTrack, musicInAudiobooksDir),
            explicitCategories = mapOf(
                "Download/Lectures/" to LocalFolderCategory.AUDIOBOOKS,
                "Audiobooks/MusicInDisguise/" to LocalFolderCategory.ALBUMS,
            ),
        )

        val songs = LocalLibrary.songs(categorized)
        val artists = LocalLibrary.groupArtists(songs, "Unknown artist", "Unknown album")
        val albums = LocalLibrary.groupAlbums(songs, "Unknown album", "Unknown artist")
        val folders = LocalLibrary.groupFolders(songs)
        val books = LocalLibrary.groupAudiobooks(categorized, "Unknown author")

        assertEquals(listOf("Synthwave Beat"), songs.map { it.title })
        assertEquals(listOf("Neon"), artists.map { it.name })
        assertEquals(listOf("Night Drive"), albums.map { it.name })
        assertEquals(listOf("MusicInDisguise"), folders.map { it.name })

        assertEquals(listOf("Physics"), books.map { it.title })
        assertEquals(listOf("Lecture 01"), books[0].chapters.map { it.title })
    }

    @Test
    fun groupsAlbumsStrictlyByFolderAndAlbumTagAndSortsByTrackNumber() {
        val tracks = listOf(
            // Same album name and even same MediaStore albumId, but two distinct folders -> MUST NOT merge.
            track(1, "Zebra", artist = "Artist A", album = "Greatest Hits", albumId = 55L, folder = "Music/Set A/", trackNo = 2),
            track(2, "Alpha", artist = "Artist A", album = "Greatest Hits", albumId = 55L, folder = "Music/Set A/", trackNo = 10),
            track(3, "Intro", artist = "Artist A", album = "Greatest Hits", albumId = 55L, folder = "Music/Set A/", trackNo = 1),
            track(4, "Encore", artist = "Artist B", album = "Greatest Hits", albumId = 55L, folder = "Music/Set B/", trackNo = 1),
            // Two folders with untagged albums stay separated by folder.
            track(5, "Demo 2", folder = "Music/Mix 1/", fileName = "02 - Demo.mp3", trackNo = 2),
            track(6, "Demo 1", folder = "Music/Mix 1/", fileName = "01 - Demo.mp3", trackNo = 1),
            track(7, "Other", folder = "Music/Mix 2/", fileName = "other.mp3", trackNo = 1),
        )

        val albums = LocalLibrary.groupAlbums(tracks, unknownAlbum = "Unknown album", unknownArtist = "Unknown artist")
        assertEquals(4, albums.size)

        val setA = albums.first { it.key.startsWith("dir:music/set a|") }
        val setB = albums.first { it.key.startsWith("dir:music/set b|") }
        val mix1 = albums.first { it.key.startsWith("dir:music/mix 1|") }
        val mix2 = albums.first { it.key.startsWith("dir:music/mix 2|") }

        // Sorted strictly by trackNo (Intro=1, Zebra=2, Alpha=10 — NOT alphabetical Alpha, Intro, Zebra!)
        assertEquals(listOf("Intro", "Zebra", "Alpha"), setA.tracks.map { it.title })
        assertEquals(listOf("Encore"), setB.tracks.map { it.title })
        assertEquals("Mix 1", mix1.name)
        assertEquals(listOf("Demo 1", "Demo 2"), mix1.tracks.map { it.title })
        assertEquals("Mix 2", mix2.name)
    }
}
