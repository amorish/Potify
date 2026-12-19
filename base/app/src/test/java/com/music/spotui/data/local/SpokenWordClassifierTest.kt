package com.music.spotui.data.local

import com.music.spotui.data.entity.LibraryEntry
import com.music.spotui.data.entity.SongsModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpokenWordClassifierTest {

    @Test
    fun `test book chapters classify as audiobook`() {
        val chapterUri = "spotify:chapter:333"
        val rawChapterUrl = "chapter:333"
        val chapterSong = SongsModel(id = 1, title = "Chapter 1", album = "Book 1", singer = "Author", coverUri = "", url = rawChapterUrl)

        assertTrue(SpokenWordClassifier.isAudiobook(uri = chapterUri))
        assertTrue(SpokenWordClassifier.isAudiobook(song = chapterSong))
        assertFalse(SpokenWordClassifier.isPodcast(uri = chapterUri))
        assertFalse(SpokenWordClassifier.isPodcast(song = chapterSong))
        assertEquals(ListenLedgerDb.MediaType.AUDIOBOOK, SpokenWordClassifier.classify(mediaKey = chapterUri))
    }

    @Test
    fun `test local audiobook folders classify as audiobook`() {
        val localEntry = LibraryEntry(
            spotifyId = "local-audiobook-entry:folder_xyz",
            name = "Audiobook Folder",
            subtitle = "Author",
            coverUri = "",
            isPlaylist = true,
            uri = "audioaura:local-audiobook:folder_xyz",
        )

        assertTrue(SpokenWordClassifier.isAudiobook(localEntry))
        assertFalse(SpokenWordClassifier.isPodcast(localEntry))
        assertEquals(ListenLedgerDb.MediaType.AUDIOBOOK, SpokenWordClassifier.classify(mediaKey = localEntry.uri))
    }

    @Test
    fun `test spotify audiobooks classify as audiobook`() {
        val bookUri = "spotify:audiobook:777"
        val bookEntry = LibraryEntry(spotifyId = "audiobook:777", name = "The Great Gatsby", subtitle = "F. Scott Fitzgerald", coverUri = "", isPlaylist = false, uri = bookUri)

        assertTrue(SpokenWordClassifier.isAudiobook(bookEntry))
        assertFalse(SpokenWordClassifier.isPodcast(bookEntry))
        assertFalse(SpokenWordClassifier.isPodcastShow(bookEntry.spotifyId, bookEntry.uri))
        assertEquals(ListenLedgerDb.MediaType.AUDIOBOOK, SpokenWordClassifier.classify(mediaKey = bookUri))
    }

    @Test
    fun `test podcast episodes classify as podcast`() {
        val epUri = "spotify:episode:999"
        val epSong = SongsModel(id = 2, title = "Episode 10", album = "Tech Talk", singer = "Host", coverUri = "", url = "episode:999")

        assertTrue(SpokenWordClassifier.isPodcast(song = epSong))
        assertTrue(SpokenWordClassifier.isPodcastEpisode(epSong))
        assertFalse(SpokenWordClassifier.isAudiobook(song = epSong))
        assertEquals(ListenLedgerDb.MediaType.PODCAST, SpokenWordClassifier.classify(mediaKey = epUri))
    }

    @Test
    fun `test podcast shows classify as podcast show`() {
        val showId = "show:444"
        val showUri = "spotify:show:444"

        assertTrue(SpokenWordClassifier.isPodcastShow(showId, showUri))
        assertFalse(SpokenWordClassifier.isAudiobook(uri = showUri, spotifyId = showId))
    }

    @Test
    fun `test radio and music classification`() {
        val radioUri = "audioaura:radio:station123"
        val musicUri = "spotify:track:555"

        assertTrue(SpokenWordClassifier.isRadio(uri = radioUri))
        assertEquals(ListenLedgerDb.MediaType.RADIO, SpokenWordClassifier.classify(mediaKey = radioUri))

        assertFalse(SpokenWordClassifier.isAudiobook(uri = musicUri))
        assertFalse(SpokenWordClassifier.isPodcast(uri = musicUri))
        assertFalse(SpokenWordClassifier.isRadio(uri = musicUri))
        assertEquals(ListenLedgerDb.MediaType.MUSIC, SpokenWordClassifier.classify(mediaKey = musicUri))
    }
}
