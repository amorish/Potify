/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.data.audiobooks

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.music.spotui.data.DataSaver
import com.music.spotui.data.local.LocalAudiobookProgress
import com.music.spotui.data.local.LocalBookBookmark
import com.music.spotui.data.local.LocalMusic
import com.music.spotui.data.local.LocalTrack
import com.music.spotui.di.Graph
import com.music.spotui.di.LocalPlayer
import com.music.spotui.ui.navigation.PlayerSheet
import com.music.spotui.video.YouTubeStreamPlayback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Coordinates streaming & offline playback + resume tracking for YouTube, LibriVox,
 * and Internet Archive audiobooks through [LocalPlayer] (spoken-word speed/skip/bookmarks).
 */
object OpenAudiobookPlayback {
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun contextUri(bookId: String): String = "${LocalAudiobookProgress.CONTEXT_PREFIX}$bookId"

    fun playBook(
        context: Context,
        book: OpenAudiobook,
        startChapterIndex: Int? = null,
        startPositionMs: Long? = null,
        openPlayer: Boolean = true,
        onError: (() -> Unit)? = null,
    ) {
        val appCtx = context.applicationContext
        OpenAudiobookClient.remember(book)
        if (book.chapters.isEmpty() || (book.source == OpenAudiobookSource.YOUTUBE && startChapterIndex == null && book.chapters.size <= 1)) {
            scope.launch {
                val resolved = OpenAudiobookClient.fetchBook(book.id, appCtx) ?: book
                withContext(Dispatchers.Main) {
                    launchResolved(appCtx, resolved, startChapterIndex, startPositionMs, openPlayer, onError)
                }
            }
        } else {
            val attached = OpenAudiobookStore.attachOfflinePaths(appCtx, book)
            launchResolved(appCtx, attached, startChapterIndex, startPositionMs, openPlayer, onError)
        }
    }

    fun jumpToBookmark(context: Context, book: OpenAudiobook, bookmark: LocalBookBookmark, openPlayer: Boolean = true) {
        if (book.source == OpenAudiobookSource.YOUTUBE) {
            playBook(context, book, startChapterIndex = 0, startPositionMs = bookmark.positionMs, openPlayer = openPlayer)
            return
        }
        val idx = book.chapters.indexOfFirst { ch ->
            val localUri = ch.localFilePath?.let { Uri.fromFile(File(it)).toString() }
            ch.streamUrl == bookmark.chapterUri || localUri == bookmark.chapterUri
        }.coerceAtLeast(0)
        playBook(context, book, startChapterIndex = idx, startPositionMs = bookmark.positionMs, openPlayer = openPlayer)
    }

    private fun launchResolved(
        context: Context,
        book: OpenAudiobook,
        startChapterIndex: Int?,
        startPositionMs: Long?,
        openPlayer: Boolean,
        onError: (() -> Unit)?,
    ) {
        if (book.chapters.isEmpty()) {
            main.post {
                onError?.invoke() ?: Toast.makeText(Graph.app, app.myspoti.engine.R.string.open_audiobook_no_audio, Toast.LENGTH_SHORT).show()
            }
            return
        }

        val coverUri = Uri.parse(book.coverUrl)
        val ctxUri = contextUri(book.id)

        if (book.source == OpenAudiobookSource.YOUTUBE) {
            if (DataSaver.active) {
                main.post { Toast.makeText(Graph.app, app.myspoti.engine.R.string.data_saver_blocked, Toast.LENGTH_SHORT).show() }
                return
            }
            val videoId = book.sourceId
            val track = LocalTrack(
                id = YouTubeStreamPlayback.stableLocalId(videoId),
                uri = YouTubeStreamPlayback.uri(videoId, isVideo = false),
                title = book.title,
                artist = book.author,
                album = book.title,
                durationMs = book.totalDurationMs.coerceAtLeast(0L),
                artUri = coverUri,
                trackNo = 1,
                speech = true,
                isAudiobook = true,
            )
            val saved = LocalAudiobookProgress.get(book.id)
            val effectiveStart = when {
                startPositionMs != null -> startPositionMs.coerceAtLeast(0L)
                startChapterIndex != null -> book.chapters.getOrNull(startChapterIndex)?.startOffsetMs?.coerceAtLeast(0L) ?: 0L
                saved != null && !saved.finished -> saved.positionMs.coerceAtLeast(0L)
                else -> 0L
            }
            main.post {
                LocalPlayer.play(
                    list = listOf(track),
                    index = 0,
                    shuffle = false,
                    context = book.title,
                    contextUri = ctxUri,
                    startMs = effectiveStart,
                    bookChapters = book.chapters,
                )
                if (openPlayer) PlayerSheet.show()
            }
            return
        }

        val tracks = book.chapters.map { ch ->
            val localFile = ch.localFilePath?.let(::File)?.takeIf { it.isFile }
            val uri = if (localFile != null) Uri.fromFile(localFile) else Uri.parse(ch.streamUrl)
            LocalTrack(
                id = LocalMusic.safStableId("openbook:${book.id}:${ch.index}"),
                uri = uri,
                title = ch.title.ifBlank { "Chapter ${ch.index + 1}" },
                artist = book.author,
                album = book.title,
                durationMs = ch.durationMs.coerceAtLeast(0L),
                artUri = coverUri,
                folder = "Audioaura Audiobooks/${book.title}/",
                trackNo = ch.index + 1,
                speech = true,
                fileName = localFile?.name.orEmpty(),
                isAudiobook = true,
            )
        }
        val allOffline = tracks.all { it.uri.scheme == "file" }
        if (DataSaver.active && !allOffline) {
            main.post { Toast.makeText(Graph.app, app.myspoti.engine.R.string.data_saver_blocked, Toast.LENGTH_SHORT).show() }
            return
        }
        val saved = LocalAudiobookProgress.get(book.id)
        val (resumeIdx, resumePos) = LocalAudiobookProgress.resolveResumeChapters(
            chapterUris = tracks.map { it.uri.toString() },
            chapterTitles = tracks.map { it.title },
            chapterDurations = tracks.map { it.durationMs },
            saved = saved,
        )
        val targetIdx = (startChapterIndex ?: resumeIdx).coerceIn(0, tracks.lastIndex)
        val targetPos = (startPositionMs ?: if (startChapterIndex == null) resumePos else 0L).coerceAtLeast(0L)
        main.post {
            LocalPlayer.play(
                list = tracks,
                index = targetIdx,
                shuffle = false,
                context = book.title,
                contextUri = ctxUri,
                startMs = targetPos,
                bookChapters = book.chapters,
            )
            if (openPlayer) PlayerSheet.show()
        }
    }
}
