package com.music.spotui.data.local

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class LocalAudiobookProgressTest {
    private fun chapter(id: Long, title: String, durMs: Long) = LocalTrack(
        id = id,
        uri = Uri.parse("content://media/external/audio/media/$id"),
        title = title,
        artist = "Author",
        album = "Book",
        durationMs = durMs,
        artUri = Uri.EMPTY,
        folder = "Audiobooks/Book/",
        speech = true,
        isAudiobook = true,
    )

    private fun book(): LocalAudiobook {
        val chapters = listOf(
            chapter(1, "Ch 1", 60_000L),
            chapter(2, "Ch 2", 120_000L),
            chapter(3, "Ch 3", 60_000L),
        )
        return LocalAudiobook(
            id = "book:test",
            title = "Book",
            author = "Author",
            chapters = chapters,
            artUri = Uri.EMPTY,
            totalDurationMs = 240_000L,
        )
    }

    @Before
    fun setup() {
        LocalAudiobookProgress.resetForTest()
    }

    @Test
    fun savesResolvesRemainingAndRoundTripsJson() {
        val book = book()
        assertEquals(0 to 0L, LocalAudiobookProgress.resolveResume(book))
        assertEquals(240_000L, LocalAudiobookProgress.remainingMs(book))
        assertEquals(0f, LocalAudiobookProgress.progressFraction(book), 0.001f)

        LocalAudiobookProgress.save(
            bookId = book.id,
            chapterUri = book.chapters[1].uri.toString(),
            chapterTitle = "Ch 2",
            positionMs = 60_000L,
            durationMs = 120_000L,
        )

        assertEquals(1 to 60_000L, LocalAudiobookProgress.resolveResume(book))
        // Remaining: 60s left in Ch 2 + 60s in Ch 3 = 120s out of 240s => 0.5 progress
        assertEquals(120_000L, LocalAudiobookProgress.remainingMs(book))
        assertEquals(0.5f, LocalAudiobookProgress.progressFraction(book), 0.001f)

        val serialized = LocalAudiobookProgress.write()
        LocalAudiobookProgress.resetForTest()
        assertNull(LocalAudiobookProgress.get(book.id))

        LocalAudiobookProgress.read(serialized)
        assertEquals(1 to 60_000L, LocalAudiobookProgress.resolveResume(book))
        assertFalse(LocalAudiobookProgress.get(book.id)?.finished == true)
    }

    @Test
    fun advancesToNextChapterNearEndAndSupportsMarkFinishedAndReset() {
        val book = book()
        LocalAudiobookProgress.save(
            bookId = book.id,
            chapterUri = book.chapters[0].uri.toString(),
            chapterTitle = "Ch 1",
            positionMs = 59_200L,
            durationMs = 60_000L,
        )
        assertEquals(1 to 0L, LocalAudiobookProgress.resolveResume(book))

        LocalAudiobookProgress.markFinished(book, true)
        assertTrue(LocalAudiobookProgress.get(book.id)?.finished == true)
        assertEquals(0L, LocalAudiobookProgress.remainingMs(book))
        assertEquals(1f, LocalAudiobookProgress.progressFraction(book), 0.001f)
        assertEquals(0 to 0L, LocalAudiobookProgress.resolveResume(book))

        LocalAudiobookProgress.reset(book.id)
        assertNull(LocalAudiobookProgress.get(book.id))
        assertEquals(240_000L, LocalAudiobookProgress.remainingMs(book))
    }

    @Test
    fun savesBookmarksRoundTripsJsonAndResolvesTitleOrSingleStreamFallback() {
        val bookId = "ia:moby_dick_librivox"
        val bm1 = LocalAudiobookProgress.addBookmark(
            bookId = bookId,
            chapterUri = "https://archive.org/download/moby_dick/ch1.mp3",
            chapterTitle = "Chapter 1 - Loomings",
            positionMs = 42_500L,
            note = "Call me Ishmael",
        )
        val bm2 = LocalAudiobookProgress.addBookmark(
            bookId = bookId,
            chapterUri = "https://archive.org/download/moby_dick/ch2.mp3",
            chapterTitle = "Chapter 2 - The Carpet-Bag",
            positionMs = 10_000L,
        )
        assertEquals(2, LocalAudiobookProgress.bookmarksFor(bookId).size)

        val serialized = LocalAudiobookProgress.write()
        LocalAudiobookProgress.resetForTest()
        LocalAudiobookProgress.read(serialized)

        val restored = LocalAudiobookProgress.bookmarksFor(bookId)
        assertEquals(2, restored.size)
        assertEquals("Call me Ishmael", restored.first { it.id == bm1?.id }.note)

        LocalAudiobookProgress.removeBookmark(bookId, bm2!!.id)
        assertEquals(1, LocalAudiobookProgress.bookmarksFor(bookId).size)

        // When downloaded offline, chapter URI becomes file://... while saved chapterUri was https://...
        // Matching by chapter title keeps resume spot seamlessly.
        LocalAudiobookProgress.save(
            bookId = bookId,
            chapterUri = "https://archive.org/download/moby_dick/ch2.mp3",
            chapterTitle = "Chapter 2 - The Carpet-Bag",
            positionMs = 33_000L,
            durationMs = 100_000L,
        )
        val offlineResume = LocalAudiobookProgress.resolveResumeChapters(
            chapterUris = listOf("file:///data/ch_0001.mp3", "file:///data/ch_0002.mp3"),
            chapterTitles = listOf("Chapter 1 - Loomings", "Chapter 2 - The Carpet-Bag"),
            chapterDurations = listOf(80_000L, 100_000L),
            saved = LocalAudiobookProgress.get(bookId),
        )
        assertEquals(1 to 33_000L, offlineResume)
    }

    @Test
    fun spotifyBookIdChapterProgressAndBookmarkNoteUpdateWork() {
        val spotifyId = LocalAudiobookProgress.spotifyBookId("spotify:audiobook:abc123")
        assertEquals("spotify:audiobook:abc123", spotifyId)
        assertEquals("spotify:audiobook:abc123", LocalAudiobookProgress.spotifyBookId("abc123"))

        val uris = listOf("episode:c1", "episode:c2", "episode:c3")
        val titles = listOf("Part 1", "Part 2", "Part 3")
        val durs = listOf(100_000L, 200_000L, 100_000L)

        LocalAudiobookProgress.save(
            bookId = spotifyId,
            chapterUri = "episode:c2",
            chapterTitle = "Part 2",
            positionMs = 50_000L,
            durationMs = 200_000L,
        )
        val saved = LocalAudiobookProgress.get(spotifyId)
        // Remaining: (200k - 50k) + 100k = 250k out of 400k
        val remaining = LocalAudiobookProgress.remainingChaptersMs(uris, titles, durs, saved = saved)
        assertEquals(250_000L, remaining)
        assertEquals(0.375f, LocalAudiobookProgress.overallProgressFraction(durs.sum(), remaining, finished = false), 0.001f)
        assertEquals(0.25f, LocalAudiobookProgress.chapterProgressFraction("episode:c2", 200_000L, saved, chapterDone = false), 0.001f)
        assertEquals(1f, LocalAudiobookProgress.chapterProgressFraction("episode:c1", 100_000L, saved, chapterDone = true), 0.001f)

        val bm = LocalAudiobookProgress.addBookmark(spotifyId, "episode:c2", "Part 2", 50_000L, "First")!!
        LocalAudiobookProgress.updateBookmarkNote(spotifyId, bm.id, "Updated note")
        assertEquals("Updated note", LocalAudiobookProgress.bookmarksFor(spotifyId).single().note)

        LocalAudiobookProgress.markFinishedChapters(
            bookId = spotifyId,
            firstUri = uris.first(),
            firstTitle = titles.first(),
            firstDurationMs = durs.first(),
            lastUri = uris.last(),
            lastTitle = titles.last(),
            lastDurationMs = durs.last(),
            finished = true,
        )
        assertTrue(LocalAudiobookProgress.get(spotifyId)?.finished == true)
        assertEquals(0L, LocalAudiobookProgress.remainingChaptersMs(uris, titles, durs, saved = LocalAudiobookProgress.get(spotifyId)))
    }
}
