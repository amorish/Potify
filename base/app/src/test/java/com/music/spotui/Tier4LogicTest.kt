package com.music.spotui

import android.net.Uri
import com.music.spotui.data.api.GeniusMeaning
import com.music.spotui.data.local.LocalTrack
import com.music.spotui.data.local.SpokenWordClassifier
import com.music.spotui.di.LocalPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Tier4LogicTest {

    @Test
    fun localAudiobookClassifierMatchesPathsExtensionsAndFlags() {
        assertTrue(SpokenWordClassifier.isLocalAudiobook("Audiobooks/SciFi/", "ch01.mp3"))
        assertTrue(SpokenWordClassifier.isLocalAudiobook("Download/", "Book.M4B"))
        assertTrue(SpokenWordClassifier.isLocalAudiobook("Music/", "track.mp3", isAudiobookFlag = true))
        assertFalse(SpokenWordClassifier.isLocalAudiobook("Music/Daft Punk/", "Discovery.flac"))
    }

    @Test
    fun geniusCacheRoundTripsBackstoryAndNotes() {
        val original = mapOf(
            "Title|Artist" to GeniusMeaning.Meaning(
                url = "https://genius.com/song",
                title = "Title",
                artist = "Artist",
                about = "Backstory text",
                notes = listOf(GeniusMeaning.Note("lyric line", "annotation", votes = 42, url = "https://genius.com/n")),
            ),
        )
        val encoded = GeniusMeaning.encodeCacheJson(original)
        val decoded = GeniusMeaning.decodeCacheJson(encoded)
        assertEquals(1, decoded.size)
        val restored = decoded.getValue("Title|Artist")
        assertEquals("Backstory text", restored.about)
        assertEquals(1, restored.notes.size)
        assertEquals(42, restored.notes.first().votes)
    }

    @Test
    fun crossfadeBypassesSpokenWordAudiobooksAndLiveRadio() {
        val music = LocalTrack(1L, Uri.parse("content://media/external/audio/media/1"), "Song", "Artist", "Album", 180_000L, Uri.EMPTY)
        val book = music.copy(id = 2L, isAudiobook = true, speech = true)
        val podcast = music.copy(id = 3L, speech = true)
        val radio = music.copy(id = 4L, isRadio = true, uri = Uri.parse("https://stream.example/radio.mp3"))

        assertFalse(LocalPlayer.shouldBypassCrossfade(music))
        assertTrue(LocalPlayer.shouldBypassCrossfade(book))
        assertTrue(LocalPlayer.shouldBypassCrossfade(podcast))
        assertTrue(LocalPlayer.shouldBypassCrossfade(radio))
    }
}
