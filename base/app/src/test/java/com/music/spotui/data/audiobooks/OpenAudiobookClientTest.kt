/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.data.audiobooks

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class OpenAudiobookClientTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun parseLibriVoxResponseParsesBooksAuthorsCoverAndSections() {
        val json = """
            {
              "books": [
                {
                  "id": "52",
                  "title": "Pride and Prejudice",
                  "description": "<p>Classic novel by Jane Austen.</p>",
                  "url_librivox": "https://librivox.org/pride-and-prejudice-by-jane-austen/",
                  "url_iarchive": "https://archive.org/details/pride_and_prejudice_librivox",
                  "totaltimesecs": 41200,
                  "authors": [
                    { "first_name": "Jane", "last_name": "Austen" }
                  ],
                  "sections": [
                    { "title": "Chapter 01", "listen_url": "https://archive.org/download/pride/01.mp3", "playtime": "720" },
                    { "title": "Chapter 02", "listen_url": "https://archive.org/download/pride/02.mp3", "playtime": "10:15" }
                  ]
                }
              ]
            }
        """.trimIndent()

        val books = OpenAudiobookClient.parseLibriVoxResponse(json)
        assertEquals(1, books.size)
        val b = books.first()
        assertEquals("lv:52", b.id)
        assertEquals(OpenAudiobookSource.LIBRIVOX, b.source)
        assertEquals("Pride and Prejudice", b.title)
        assertEquals("Jane Austen", b.author)
        assertEquals("Classic novel by Jane Austen.", b.description)
        assertEquals("https://archive.org/services/img/pride_and_prejudice_librivox", b.coverUrl)
        assertEquals(41_200_000L, b.totalDurationMs)
        assertEquals(2, b.chapters.size)
        assertEquals("https://archive.org/download/pride/01.mp3", b.chapters[0].streamUrl)
        assertEquals(720_000L, b.chapters[0].durationMs)
        assertEquals(615_000L, b.chapters[1].durationMs)
    }

    @Test
    fun parseLibriVoxResponseHandlesSingleObjectPayload() {
        val json = """
            {
              "books": {
                "id": "99",
                "title": "The Time Machine",
                "authors": [{ "first_name": "H. G.", "last_name": "Wells" }],
                "sections": []
              }
            }
        """.trimIndent()
        val books = OpenAudiobookClient.parseLibriVoxResponse(json)
        assertEquals(1, books.size)
        assertEquals("lv:99", books.first().id)
        assertEquals("H. G. Wells", books.first().author)
    }

    @Test
    fun parseArchiveSearchAndMetadataDeduplicateBitratesAndSortNaturally() {
        val searchJson = """
            {
              "response": {
                "docs": [
                  {
                    "identifier": "moby_dick_librivox",
                    "title": "Moby Dick",
                    "creator": ["Herman Melville", "LibriVox"],
                    "description": ["Whaling epic."]
                  }
                ]
              }
            }
        """.trimIndent()

        val hits = OpenAudiobookClient.parseArchiveSearchResponse(searchJson)
        assertEquals(1, hits.size)
        assertEquals("ia:moby_dick_librivox", hits[0].id)
        assertEquals("Herman Melville", hits[0].author)
        assertEquals("https://archive.org/services/img/moby_dick_librivox", hits[0].coverUrl)

        val metaJson = """
            {
              "metadata": {
                "title": "Moby Dick",
                "creator": "Herman Melville",
                "description": "Full unabridged edition"
              },
              "files": [
                { "name": "ch_10_sample.mp3", "format": "VBR MP3", "length": "30" },
                { "name": "mobydick_10_melville.mp3", "format": "VBR MP3", "track": "10", "title": "Chapter 10", "length": "900" },
                { "name": "mobydick_02_melville_64kb.mp3", "format": "64Kbps MP3", "track": "2", "title": "Chapter 2", "length": "800" },
                { "name": "mobydick_02_melville.mp3", "format": "VBR MP3", "track": "2", "title": "Chapter 2", "length": "800" },
                { "name": "mobydick_01_melville.mp3", "format": "128Kbps MP3", "track": "1", "title": "Chapter 1", "length": "12:00" }
              ]
            }
        """.trimIndent()

        val parsed = OpenAudiobookClient.parseArchiveMetadata("moby_dick_librivox", metaJson)
        assertEquals(3, parsed.chapters.size)
        assertEquals(listOf("Chapter 1", "Chapter 2", "Chapter 10"), parsed.chapters.map { it.title })
        assertTrue(parsed.chapters[1].streamUrl.endsWith("/mobydick_02_melville.mp3"))
        assertEquals((720 + 800 + 900) * 1000L, parsed.totalDurationMs)
    }

    @Test
    fun storeRoundTripsJsonAndBuildsSpeechLocalTracks() {
        val dir = temp.newFolder("ia_demo")
        val f1 = java.io.File(dir, "ch_0001.mp3").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val f2 = java.io.File(dir, "ch_0002.mp3").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val book = OpenAudiobook(
            id = "ia:demo",
            source = OpenAudiobookSource.ARCHIVE,
            sourceId = "demo",
            title = "Demo Book",
            author = "Ada Lovelace",
            description = "Notes",
            coverUrl = "https://archive.org/services/img/demo",
            totalDurationMs = 180_000L,
            chapterCount = 2,
            chapters = listOf(
                OpenAudiobookChapter(0, "Part 1", "https://archive.org/download/demo/1.mp3", 90_000L, localFilePath = f1.absolutePath),
                OpenAudiobookChapter(1, "Part 2", "https://archive.org/download/demo/2.mp3", 90_000L, localFilePath = f2.absolutePath),
            ),
        )

        val encoded = OpenAudiobookStore.encodeBookJson(book, dir)
        val decoded = OpenAudiobookStore.decodeBookJson(encoded, dir)
        assertEquals(book.id, decoded.id)
        assertEquals(2, decoded.chapters.size)
        assertEquals(f1.absolutePath, decoded.chapters[0].localFilePath)

        val localTracks = OpenAudiobookStore.toLocalTracks(decoded)
        assertEquals(2, localTracks.size)
        assertTrue(localTracks.all { it.speech && it.isAudiobook })
        assertEquals(listOf(1, 2), localTracks.map { it.trackNo })
        assertEquals("Audioaura Audiobooks/Demo Book/", localTracks[0].folder)
    }

    @Test
    fun buildSearchQueryStripsNoiseAndDetectsOpenIds() {
        assertEquals("Dune Frank Herbert", OpenAudiobookClient.buildSearchQuery("Dune (Unabridged) [Audiobook]", "Frank Herbert, Brian Herbert"))
        assertTrue(OpenAudiobookClient.isOpenBookId("lv:52"))
        assertTrue(OpenAudiobookClient.isOpenBookId("ia:moby"))
        assertTrue(OpenAudiobookClient.isOpenBookId("yt:dQw4w9WgXcQ"))
        assertFalse(OpenAudiobookClient.isOpenBookId("book:uuid-123"))
    }
}
