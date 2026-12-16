package com.music.spotui.data.local

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.SnapshotStateMap
import app.myspoti.host.android.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Saved listening progress for a single [LocalAudiobook] or [com.music.spotui.data.audiobooks.OpenAudiobook]. */
data class LocalBookProgress(
    val bookId: String,
    val chapterUri: String,
    val chapterTitle: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    val finished: Boolean = false,
)

/** A user bookmark inside an audiobook chapter or timestamped stream. */
data class LocalBookBookmark(
    val id: String,
    val bookId: String,
    val chapterUri: String,
    val chapterTitle: String,
    val positionMs: Long,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

/**
 * Persists resume position, completion state, and bookmarks for local, YouTube, LibriVox,
 * and Internet Archive audiobooks across app restarts.
 */
object LocalAudiobookProgress {
    const val CONTEXT_PREFIX = "local-audiobook:"
    private const val VERSION = 1
    private lateinit var file: File
    private val lock = Any()

    val progress: SnapshotStateMap<String, LocalBookProgress> = mutableStateMapOf()
    val bookmarks: SnapshotStateMap<String, List<LocalBookBookmark>> = mutableStateMapOf()

    @Volatile private var loaded = false

    fun init(context: Context) {
        if (::file.isInitialized) return
        file = File(context.filesDir, "local_audiobook_progress.json")
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { ensureLoaded() }
    }

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            if (loaded || !::file.isInitialized) return
            loaded = true
            runCatching { read(file.readText()) }
        }
    }

    fun get(bookId: String): LocalBookProgress? = progress[bookId]

    fun save(
        bookId: String,
        chapterUri: String,
        chapterTitle: String,
        positionMs: Long,
        durationMs: Long,
        finished: Boolean = false,
    ) {
        if (bookId.isBlank()) return
        val clampedPos = positionMs.coerceAtLeast(0L)
        val clampedDur = durationMs.coerceAtLeast(0L)
        val entry = LocalBookProgress(
            bookId = bookId,
            chapterUri = chapterUri,
            chapterTitle = chapterTitle,
            positionMs = if (finished) clampedDur else clampedPos,
            durationMs = clampedDur,
            updatedAt = System.currentTimeMillis(),
            finished = finished,
        )
        update { progress[bookId] = entry }
    }

    fun markFinished(book: LocalAudiobook, finished: Boolean = true) {
        if (book.chapters.isEmpty()) return
        val last = book.chapters.last()
        val entry = if (finished) {
            LocalBookProgress(
                bookId = book.id,
                chapterUri = last.uri.toString(),
                chapterTitle = last.title,
                positionMs = last.durationMs.coerceAtLeast(0L),
                durationMs = last.durationMs.coerceAtLeast(0L),
                updatedAt = System.currentTimeMillis(),
                finished = true,
            )
        } else {
            val first = book.chapters.first()
            LocalBookProgress(
                bookId = book.id,
                chapterUri = first.uri.toString(),
                chapterTitle = first.title,
                positionMs = 0L,
                durationMs = first.durationMs.coerceAtLeast(0L),
                updatedAt = System.currentTimeMillis(),
                finished = false,
            )
        }
        update { progress[book.id] = entry }
    }

    fun reset(bookId: String) {
        update { progress.remove(bookId) }
    }

    fun bookmarksFor(bookId: String): List<LocalBookBookmark> = bookmarks[bookId].orEmpty()

    fun addBookmark(
        bookId: String,
        chapterUri: String,
        chapterTitle: String,
        positionMs: Long,
        note: String = "",
    ): LocalBookBookmark? {
        if (bookId.isBlank()) return null
        val entry = LocalBookBookmark(
            id = UUID.randomUUID().toString(),
            bookId = bookId,
            chapterUri = chapterUri,
            chapterTitle = chapterTitle,
            positionMs = positionMs.coerceAtLeast(0L),
            note = note.trim(),
            createdAt = System.currentTimeMillis(),
        )
        update {
            val next = (bookmarks[bookId].orEmpty() + entry)
                .sortedWith(compareBy<LocalBookBookmark> { it.chapterUri }.thenBy { it.positionMs })
            bookmarks[bookId] = next
        }
        return entry
    }

    fun removeBookmark(bookId: String, bookmarkId: String) {
        update {
            val next = bookmarks[bookId].orEmpty().filterNot { it.id == bookmarkId }
            if (next.isEmpty()) bookmarks.remove(bookId) else bookmarks[bookId] = next
        }
    }

    /** Returns `(chapterIndex, positionMs)` to resume [book] from. */
    fun resolveResume(book: LocalAudiobook, saved: LocalBookProgress? = progress[book.id]): Pair<Int, Long> =
        resolveResumeChapters(
            chapterUris = book.chapters.map { it.uri.toString() },
            chapterTitles = book.chapters.map { it.title },
            chapterDurations = book.chapters.map { it.durationMs },
            saved = saved,
        )

    /** Resolves `(chapterIndex, positionMs)` across any chapter list (local files, LibriVox, Archive, YouTube). */
    fun resolveResumeChapters(
        chapterUris: List<String>,
        chapterTitles: List<String> = emptyList(),
        chapterDurations: List<Long> = emptyList(),
        saved: LocalBookProgress?,
    ): Pair<Int, Long> {
        if (chapterUris.isEmpty() || saved == null || saved.finished) return 0 to 0L
        var idx = chapterUris.indexOfFirst { it == saved.chapterUri }
        if (idx < 0 && saved.chapterTitle.isNotBlank()) {
            idx = chapterTitles.indexOfFirst { it.equals(saved.chapterTitle, ignoreCase = true) }
        }
        if (idx < 0 && chapterUris.size == 1) idx = 0
        if (idx < 0) return 0 to 0L
        val chapterDur = (chapterDurations.getOrNull(idx) ?: 0L).coerceAtLeast(saved.durationMs)
        val pos = saved.positionMs.coerceAtLeast(0L)
        if (chapterDur > 0L && pos >= (chapterDur - 1_500L).coerceAtLeast(0L)) {
            return if (idx + 1 < chapterUris.size) (idx + 1) to 0L else 0 to 0L
        }
        return idx to pos
    }

    /** Remaining listening time in ms for [book]. */
    fun remainingMs(book: LocalAudiobook, saved: LocalBookProgress? = progress[book.id]): Long {
        if (book.chapters.isEmpty()) return 0L
        if (saved == null) return book.totalDurationMs
        if (saved.finished) return 0L
        val idx = book.chapters.indexOfFirst { it.uri.toString() == saved.chapterUri }
        if (idx < 0) return book.totalDurationMs
        val curDur = book.chapters[idx].durationMs.coerceAtLeast(saved.durationMs).coerceAtLeast(0L)
        val curLeft = (curDur - saved.positionMs.coerceAtLeast(0L)).coerceAtLeast(0L)
        val tail = book.chapters.drop(idx + 1).sumOf { it.durationMs.coerceAtLeast(0L) }
        return curLeft + tail
    }

    /** Fraction `[0f..1f]` listened across the entire [book]. */
    fun progressFraction(book: LocalAudiobook, saved: LocalBookProgress? = progress[book.id]): Float {
        if (saved == null) return 0f
        if (saved.finished) return 1f
        val total = book.totalDurationMs
        if (total <= 0L) return 0f
        val listened = (total - remainingMs(book, saved)).coerceAtLeast(0L)
        return (listened.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    private fun update(change: () -> Unit) {
        synchronized(lock) {
            ensureLoaded()
            change()
            if (::file.isInitialized) {
                runCatching { com.music.spotui.data.writeTextSafely(file, write()) }
                    .onFailure { AppLog.d("audiobook progress not saved: ${it.message}") }
            }
        }
    }

    internal fun write(): String {
        val arr = JSONArray()
        progress.values.forEach { p ->
            arr.put(
                JSONObject()
                    .put("bookId", p.bookId)
                    .put("chapterUri", p.chapterUri)
                    .put("chapterTitle", p.chapterTitle)
                    .put("positionMs", p.positionMs)
                    .put("durationMs", p.durationMs)
                    .put("updatedAt", p.updatedAt)
                    .put("finished", p.finished)
            )
        }
        val bArr = JSONArray()
        bookmarks.values.flatten().forEach { b ->
            bArr.put(
                JSONObject()
                    .put("id", b.id)
                    .put("bookId", b.bookId)
                    .put("chapterUri", b.chapterUri)
                    .put("chapterTitle", b.chapterTitle)
                    .put("positionMs", b.positionMs)
                    .put("note", b.note)
                    .put("createdAt", b.createdAt)
            )
        }
        return JSONObject().put("version", VERSION).put("items", arr).put("bookmarks", bArr).toString()
    }

    internal fun read(text: String) {
        val o = JSONObject(text)
        if (o.optInt("version") != VERSION) return
        progress.clear()
        bookmarks.clear()
        val arr = o.optJSONArray("items") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val bookId = item.optString("bookId").takeIf { it.isNotBlank() } ?: continue
            progress[bookId] = LocalBookProgress(
                bookId = bookId,
                chapterUri = item.optString("chapterUri"),
                chapterTitle = item.optString("chapterTitle"),
                positionMs = item.optLong("positionMs", 0L).coerceAtLeast(0L),
                durationMs = item.optLong("durationMs", 0L).coerceAtLeast(0L),
                updatedAt = item.optLong("updatedAt", 0L),
                finished = item.optBoolean("finished", false),
            )
        }
        val bArr = o.optJSONArray("bookmarks") ?: JSONArray()
        val grouped = LinkedHashMap<String, MutableList<LocalBookBookmark>>()
        for (i in 0 until bArr.length()) {
            val item = bArr.optJSONObject(i) ?: continue
            val bookId = item.optString("bookId").takeIf { it.isNotBlank() } ?: continue
            val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
            grouped.getOrPut(bookId) { ArrayList() }.add(
                LocalBookBookmark(
                    id = id,
                    bookId = bookId,
                    chapterUri = item.optString("chapterUri"),
                    chapterTitle = item.optString("chapterTitle"),
                    positionMs = item.optLong("positionMs", 0L).coerceAtLeast(0L),
                    note = item.optString("note"),
                    createdAt = item.optLong("createdAt", 0L),
                )
            )
        }
        grouped.forEach { (k, v) -> bookmarks[k] = v }
    }

    internal fun resetForTest() {
        progress.clear()
        bookmarks.clear()
        loaded = true
    }
}
