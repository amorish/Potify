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
    val playbackSpeed: Float = 1.0f,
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

    fun spotifyBookId(showIdOrUri: String): String {
        val raw = showIdOrUri.trim().substringAfterLast(':')
        return if (raw.isBlank()) "" else "spotify:audiobook:$raw"
    }

    fun get(bookId: String): LocalBookProgress? = progress[bookId]

    fun save(
        bookId: String,
        chapterUri: String,
        chapterTitle: String,
        positionMs: Long,
        durationMs: Long,
        finished: Boolean = false,
        playbackSpeed: Float = getSpeed(bookId),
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
            playbackSpeed = playbackSpeed.coerceIn(0.25f, 4.0f),
        )
        update { progress[bookId] = entry }
    }

    fun saveSpeed(bookId: String, speed: Float) {
        if (bookId.isBlank()) return
        val clampedSpeed = speed.coerceIn(0.25f, 4.0f)
        update {
            val existing = progress[bookId]
            if (existing != null) {
                progress[bookId] = existing.copy(playbackSpeed = clampedSpeed)
            } else {
                progress[bookId] = LocalBookProgress(
                    bookId = bookId,
                    chapterUri = "",
                    chapterTitle = "",
                    positionMs = 0L,
                    durationMs = 0L,
                    updatedAt = System.currentTimeMillis(),
                    finished = false,
                    playbackSpeed = clampedSpeed,
                )
            }
        }
    }

    fun getSpeed(bookId: String): Float = progress[bookId]?.playbackSpeed ?: 1.0f

    fun markFinished(book: LocalAudiobook, finished: Boolean = true) {
        if (book.chapters.isEmpty()) return
        val last = book.chapters.last()
        markFinishedChapters(
            bookId = book.id,
            firstUri = book.chapters.first().uri.toString(),
            firstTitle = book.chapters.first().title,
            firstDurationMs = book.chapters.first().durationMs,
            lastUri = last.uri.toString(),
            lastTitle = last.title,
            lastDurationMs = last.durationMs,
            finished = finished,
        )
    }

    fun markFinishedChapters(
        bookId: String,
        firstUri: String,
        firstTitle: String,
        firstDurationMs: Long,
        lastUri: String,
        lastTitle: String,
        lastDurationMs: Long,
        finished: Boolean = true,
    ) {
        if (bookId.isBlank()) return
        val entry = if (finished) {
            LocalBookProgress(
                bookId = bookId,
                chapterUri = lastUri,
                chapterTitle = lastTitle,
                positionMs = lastDurationMs.coerceAtLeast(0L),
                durationMs = lastDurationMs.coerceAtLeast(0L),
                updatedAt = System.currentTimeMillis(),
                finished = true,
                playbackSpeed = getSpeed(bookId),
            )
        } else {
            LocalBookProgress(
                bookId = bookId,
                chapterUri = firstUri,
                chapterTitle = firstTitle,
                positionMs = 0L,
                durationMs = firstDurationMs.coerceAtLeast(0L),
                updatedAt = System.currentTimeMillis(),
                finished = false,
                playbackSpeed = getSpeed(bookId),
            )
        }
        update { progress[bookId] = entry }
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

    fun updateBookmarkNote(bookId: String, bookmarkId: String, note: String) {
        if (bookId.isBlank() || bookmarkId.isBlank()) return
        update {
            val existing = bookmarks[bookId].orEmpty()
            val next = existing.map { if (it.id == bookmarkId) it.copy(note = note.trim()) else it }
            if (next.isNotEmpty()) bookmarks[bookId] = next
        }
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

    /** Resolves `(chapterIndex, positionMs)` across any chapter list (local files, LibriVox, Archive, YouTube, Spotify). */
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
    fun remainingMs(book: LocalAudiobook, saved: LocalBookProgress? = progress[book.id]): Long =
        remainingChaptersMs(
            chapterUris = book.chapters.map { it.uri.toString() },
            chapterTitles = book.chapters.map { it.title },
            chapterDurations = book.chapters.map { it.durationMs },
            totalDurationMs = book.totalDurationMs,
            saved = saved,
        )

    /** Remaining listening time in ms across an arbitrary ordered chapter list. */
    fun remainingChaptersMs(
        chapterUris: List<String>,
        chapterTitles: List<String> = emptyList(),
        chapterDurations: List<Long>,
        totalDurationMs: Long = chapterDurations.sumOf { it.coerceAtLeast(0L) },
        saved: LocalBookProgress?,
    ): Long {
        if (chapterUris.isEmpty()) return 0L
        if (saved == null) return totalDurationMs
        if (saved.finished) return 0L
        val idx = resolveResumeChapters(chapterUris, chapterTitles, chapterDurations, saved).first
        var rawIdx = chapterUris.indexOfFirst { it == saved.chapterUri }
        if (rawIdx < 0 && saved.chapterTitle.isNotBlank()) {
            rawIdx = chapterTitles.indexOfFirst { it.equals(saved.chapterTitle, ignoreCase = true) }
        }
        if (rawIdx < 0 && chapterUris.size == 1) rawIdx = 0
        if (rawIdx < 0) return totalDurationMs
        val pos = if (idx != rawIdx) 0L else saved.positionMs.coerceAtLeast(0L)
        val curDur = (chapterDurations.getOrNull(idx) ?: 0L).coerceAtLeast(if (idx == rawIdx) saved.durationMs else 0L).coerceAtLeast(0L)
        val curLeft = (curDur - pos).coerceAtLeast(0L)
        val tail = chapterDurations.drop(idx + 1).sumOf { it.coerceAtLeast(0L) }
        return curLeft + tail
    }

    /** Fraction `[0f..1f]` listened across the entire [book]. */
    fun progressFraction(book: LocalAudiobook, saved: LocalBookProgress? = progress[book.id]): Float =
        overallProgressFraction(
            totalDurationMs = book.totalDurationMs,
            remainingMs = remainingMs(book, saved),
            finished = saved?.finished == true,
        )

    fun overallProgressFraction(
        totalDurationMs: Long,
        remainingMs: Long,
        finished: Boolean,
    ): Float {
        if (finished) return 1f
        if (totalDurationMs <= 0L) return 0f
        val listened = (totalDurationMs - remainingMs).coerceAtLeast(0L)
        return (listened.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
    }

    /** Progress fraction `[0f..1f]` for a single chapter row. */
    fun chapterProgressFraction(
        chapterUri: String,
        chapterDurationMs: Long,
        saved: LocalBookProgress?,
        chapterDone: Boolean,
        fallbackPosMs: Long = 0L,
    ): Float {
        if (chapterDone) return 1f
        if (chapterDurationMs <= 0L) return 0f
        val pos = when {
            saved != null && !saved.finished && saved.chapterUri == chapterUri -> saved.positionMs
            else -> fallbackPosMs
        }.coerceAtLeast(0L)
        if (pos <= 0L) return 0f
        return (pos.toFloat() / chapterDurationMs.toFloat()).coerceIn(0f, 1f)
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
