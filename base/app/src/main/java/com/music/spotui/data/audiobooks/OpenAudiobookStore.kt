/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.data.audiobooks

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.SnapshotStateMap
import com.music.spotui.data.local.LocalMusic
import com.music.spotui.data.local.LocalTrack
import com.music.spotui.data.writeTextSafely
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

data class OpenBookDownloadState(
    val bookId: String,
    val active: Boolean = true,
    val completedChapters: Int = 0,
    val totalChapters: Int = 0,
    val currentChapterTitle: String = "",
    val error: String? = null,
)

/**
 * Offline storage and chapter downloader for LibriVox & Internet Archive audiobooks.
 * Downloaded books live inside `filesDir/open_audiobooks/<bookDir>/` and automatically surface
 * inside **Local Files → Audiobooks** alongside user-selected audiobook folders.
 */
object OpenAudiobookStore {
    private const val DIR_NAME = "open_audiobooks"
    private const val INDEX_FILE = "book.json"
    private const val UA = "Audioaura/1.0 (Android; GPL-3.0)"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()

    val states: SnapshotStateMap<String, OpenBookDownloadState> = mutableStateMapOf()
    val savedIds: SnapshotStateMap<String, Boolean> = mutableStateMapOf()

    private fun rootDir(context: Context): File = File(context.filesDir, DIR_NAME)

    internal fun safeDirName(bookId: String): String =
        bookId.replace(Regex("""[^A-Za-z0-9._-]"""), "_")

    fun bookDir(context: Context, bookId: String): File =
        File(rootDir(context), safeDirName(bookId))

    fun canDownload(book: OpenAudiobook): Boolean =
        book.source != OpenAudiobookSource.YOUTUBE && book.chapters.isNotEmpty()

    fun isDownloaded(context: Context, bookId: String): Boolean {
        savedIds[bookId]?.let { if (it) return true }
        val meta = File(bookDir(context, bookId), INDEX_FILE)
        val ok = meta.isFile && savedBook(context, bookId)?.chapters?.any { it.localFilePath != null } == true
        savedIds[bookId] = ok
        return ok
    }

    fun savedBook(context: Context, bookId: String): OpenAudiobook? {
        val dir = bookDir(context, bookId)
        val file = File(dir, INDEX_FILE)
        if (!file.isFile) return null
        val parsed = runCatching { decodeBookJson(file.readText(), dir) }.getOrNull() ?: return null
        val present = parsed.chapters.any { it.localFilePath != null }
        savedIds[bookId] = present
        return parsed
    }

    fun savedBooks(context: Context): List<OpenAudiobook> {
        val root = rootDir(context)
        if (!root.isDirectory) return emptyList()
        val dirs = root.listFiles()?.filter { it.isDirectory }.orEmpty()
        return dirs.mapNotNull { dir ->
            val file = File(dir, INDEX_FILE)
            if (!file.isFile) return@mapNotNull null
            runCatching { decodeBookJson(file.readText(), dir) }.getOrNull()
                ?.takeIf { it.chapters.any { ch -> ch.localFilePath != null } }
        }
    }

    fun attachOfflinePaths(context: Context, book: OpenAudiobook): OpenAudiobook {
        val offline = savedBook(context, book.id) ?: return book
        val byIdx = offline.chapters.associateBy { it.index }
        val updated = book.chapters.map { ch ->
            val local = ch.localFilePath ?: byIdx[ch.index]?.localFilePath
            if (local != null && File(local).isFile) ch.copy(localFilePath = local) else ch
        }
        return book.copy(chapters = updated, chapterCount = updated.size)
    }

    fun localTracks(context: Context): List<LocalTrack> {
        val books = savedBooks(context)
        if (books.isEmpty()) return emptyList()
        val out = ArrayList<LocalTrack>()
        for (book in books) {
            out += toLocalTracks(book)
        }
        return out
    }

    internal fun toLocalTracks(book: OpenAudiobook): List<LocalTrack> {
        val coverUri = Uri.parse(book.coverUrl.ifBlank { "" })
        val folder = "Audioaura Audiobooks/${book.title}/"
        return book.chapters.mapNotNull { ch ->
            val path = ch.localFilePath ?: return@mapNotNull null
            val file = File(path)
            if (!file.isFile) return@mapNotNull null
            val uri = Uri.fromFile(file)
            LocalTrack(
                id = LocalMusic.safStableId("openbook:${book.id}:${ch.index}:$path"),
                uri = uri,
                title = ch.title.ifBlank { "Chapter ${ch.index + 1}" },
                artist = book.author,
                album = book.title,
                durationMs = ch.durationMs.coerceAtLeast(0L),
                artUri = coverUri,
                folder = folder,
                trackNo = ch.index + 1,
                speech = true,
                fileName = file.name,
                isAudiobook = true,
            )
        }
    }

    fun startDownload(context: Context, book: OpenAudiobook) {
        if (!canDownload(book)) return
        if (jobs[book.id]?.isActive == true) return
        val appCtx = context.applicationContext
        val dir = bookDir(appCtx, book.id)
        states[book.id] = OpenBookDownloadState(
            bookId = book.id,
            active = true,
            completedChapters = 0,
            totalChapters = book.chapters.size,
            currentChapterTitle = book.chapters.firstOrNull()?.title.orEmpty(),
        )
        val job = scope.launch {
            try {
                if (!dir.exists()) dir.mkdirs()
                val updatedChapters = ArrayList<OpenAudiobookChapter>(book.chapters.size)
                book.chapters.forEachIndexed { idx, ch ->
                    val ext = ch.streamUrl.substringAfterLast('/', "").substringBefore('?').substringAfterLast('.', "mp3")
                        .lowercase().takeIf { it in setOf("mp3", "m4b", "m4a", "ogg", "opus", "flac", "aac") } ?: "mp3"
                    val fileName = String.format(java.util.Locale.US, "ch_%04d.%s", idx + 1, ext)
                    val dest = File(dir, fileName)
                    states[book.id] = OpenBookDownloadState(
                        bookId = book.id,
                        active = true,
                        completedChapters = idx,
                        totalChapters = book.chapters.size,
                        currentChapterTitle = ch.title,
                    )
                    if (!dest.isFile || dest.length() == 0L) {
                        downloadFile(ch.streamUrl, dest)
                    }
                    updatedChapters += ch.copy(localFilePath = dest.absolutePath)
                    val snapshotBook = book.copy(chapters = updatedChapters + book.chapters.drop(updatedChapters.size), chapterCount = book.chapters.size)
                    writeTextSafely(File(dir, INDEX_FILE), encodeBookJson(snapshotBook, dir))
                }
                val finalBook = book.copy(chapters = updatedChapters, chapterCount = updatedChapters.size)
                writeTextSafely(File(dir, INDEX_FILE), encodeBookJson(finalBook, dir))
                OpenAudiobookClient.remember(finalBook)
                LocalMusic.clearCacheForTest()
                savedIds[book.id] = true
                states.remove(book.id)
            } catch (e: CancellationException) {
                states.remove(book.id)
                throw e
            } catch (e: Throwable) {
                states[book.id] = OpenBookDownloadState(
                    bookId = book.id,
                    active = false,
                    completedChapters = 0,
                    totalChapters = book.chapters.size,
                    error = e.message ?: e.javaClass.simpleName,
                )
            } finally {
                jobs.remove(book.id)
            }
        }
        jobs[book.id] = job
    }

    fun cancelDownload(bookId: String) {
        jobs.remove(bookId)?.cancel()
        states.remove(bookId)
    }

    fun deleteDownloaded(context: Context, bookId: String) {
        cancelDownload(bookId)
        bookDir(context, bookId).deleteRecursively()
        savedIds[bookId] = false
        LocalMusic.clearCacheForTest()
    }

    private fun downloadFile(url: String, dest: File) {
        val tmp = File(dest.parentFile, "${dest.name}.part")
        val req = Request.Builder().url(url).header("User-Agent", UA).build()
        OpenAudiobookClient.http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val body = resp.body ?: throw IOException("Empty body")
            body.byteStream().use { input ->
                tmp.outputStream().use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read < 0) break
                        output.write(buf, 0, read)
                    }
                }
            }
        }
        if (dest.exists()) dest.delete()
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
    }

    internal fun encodeBookJson(book: OpenAudiobook, dir: File): String {
        val chaptersArr = JSONArray()
        book.chapters.forEach { ch ->
            val relName = ch.localFilePath?.let { path ->
                val f = File(path)
                if (f.parentFile?.absolutePath == dir.absolutePath) f.name else path
            }.orEmpty()
            chaptersArr.put(
                JSONObject()
                    .put("index", ch.index)
                    .put("title", ch.title)
                    .put("streamUrl", ch.streamUrl)
                    .put("durationMs", ch.durationMs)
                    .put("startOffsetMs", ch.startOffsetMs)
                    .put("localFile", relName)
            )
        }
        return JSONObject()
            .put("id", book.id)
            .put("source", book.source.name)
            .put("sourceId", book.sourceId)
            .put("title", book.title)
            .put("author", book.author)
            .put("description", book.description)
            .put("coverUrl", book.coverUrl)
            .put("totalDurationMs", book.totalDurationMs)
            .put("webUrl", book.webUrl)
            .put("chapters", chaptersArr)
            .toString()
    }

    internal fun decodeBookJson(json: String, dir: File): OpenAudiobook {
        val o = JSONObject(json)
        val source = OpenAudiobookSource.entries.firstOrNull { it.name == o.optString("source") }
            ?: OpenAudiobookSource.LIBRIVOX
        val arr = o.optJSONArray("chapters") ?: JSONArray()
        val chapters = ArrayList<OpenAudiobookChapter>(arr.length())
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val localRaw = c.optString("localFile").trim()
            val localPath = if (localRaw.isNotBlank()) {
                val f = if (localRaw.contains('/') || localRaw.contains('\\')) File(localRaw) else File(dir, localRaw)
                if (f.isFile) f.absolutePath else null
            } else null
            chapters += OpenAudiobookChapter(
                index = c.optInt("index", i),
                title = c.optString("title"),
                streamUrl = c.optString("streamUrl"),
                durationMs = c.optLong("durationMs", 0L).coerceAtLeast(0L),
                startOffsetMs = c.optLong("startOffsetMs", -1L),
                localFilePath = localPath,
            )
        }
        return OpenAudiobook(
            id = o.getString("id"),
            source = source,
            sourceId = o.optString("sourceId"),
            title = o.optString("title"),
            author = o.optString("author"),
            description = o.optString("description"),
            coverUrl = o.optString("coverUrl"),
            totalDurationMs = o.optLong("totalDurationMs", 0L).coerceAtLeast(0L),
            chapterCount = chapters.size,
            chapters = chapters,
            webUrl = o.optString("webUrl"),
        )
    }
}
