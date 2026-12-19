/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.PlaylistAddCheck
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import app.myspoti.engine.R
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.integration.compose.placeholder
import com.music.spotui.data.audiobooks.OpenAudiobook
import com.music.spotui.data.audiobooks.OpenAudiobookClient
import com.music.spotui.data.audiobooks.OpenAudiobookPlayback
import com.music.spotui.data.audiobooks.OpenAudiobookSource
import com.music.spotui.data.audiobooks.OpenAudiobookStore
import com.music.spotui.data.local.LocalAudiobookProgress
import com.music.spotui.di.LocalPlayer
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.components.Loader
import com.music.spotui.ui.components.LookSheet
import com.music.spotui.ui.components.PlayPauseIcon
import com.music.spotui.ui.components.bottomBarsSpace
import com.music.spotui.ui.components.pressable
import com.music.spotui.ui.components.wideClickable
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppDestructive
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.PageFade
import com.music.spotui.ui.theme.PageFill
import com.music.spotui.ui.theme.headerTint
import com.music.spotui.ui.theme.tone
import kotlinx.coroutines.launch

@OptIn(ExperimentalGlideComposeApi::class, ExperimentalMaterial3Api::class)
@Composable
fun OpenAudiobookScreen(navController: NavController, bookId: String) {
    val context = LocalContext.current
    var book by remember(bookId) {
        mutableStateOf(
            OpenAudiobookClient.cached(bookId) ?: OpenAudiobookStore.savedBook(context, bookId)
        )
    }
    var loading by remember(bookId) { mutableStateOf(book?.chapters.isNullOrEmpty()) }
    var failed by remember(bookId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun reload() {
        loading = true
        failed = false
        scope.launch {
            val loaded = OpenAudiobookClient.fetchBook(bookId, context)
            if (loaded != null) book = loaded else if (book == null) failed = true
            loading = false
        }
    }

    LaunchedEffect(bookId) {
        reload()
    }

    val np by SongPlayer.nowPlaying
    val playingLocal = LocalPlayer.active.value
    val ctxUri = OpenAudiobookPlayback.contextUri(bookId)
    val playingThisBook = playingLocal && LocalPlayer.contextUri == ctxUri
    val bufferingHere = playingThisBook && SongPlayer.isBuffering && !SongPlayer.adPlaying
    var menu by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    if (showSleep) com.music.spotui.ui.components.SleepTimerSheet { showSleep = false }

    val downloadState = OpenAudiobookStore.states[bookId]
    val isDownloaded = OpenAudiobookStore.savedIds[bookId] == true ||
        remember(book, downloadState) { OpenAudiobookStore.isDownloaded(context, bookId) }
    val saved = LocalAudiobookProgress.progress[bookId]
    val bookmarks = LocalAudiobookProgress.bookmarks[bookId].orEmpty()

    if (menu && book != null) {
        val currentBook = book!!
        val isFinished = saved?.finished == true
        LookSheet(onDismissRequest = { menu = false }, containerColor = tone(0xFF282828)) {
            Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
                Text(
                    currentBook.title,
                    color = AppText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(20.dp, 0.dp, 20.dp, 8.dp),
                )
                val lastCh = currentBook.chapters.lastOrNull()
                if (lastCh != null) {
                    LocalSheetOptionRow(
                        Icons.AutoMirrored.Outlined.PlaylistAddCheck,
                        stringResource(if (isFinished) R.string.local_audiobook_mark_unstarted else R.string.local_audiobook_mark_finished),
                    ) {
                        menu = false
                        LocalAudiobookProgress.save(
                            bookId = currentBook.id,
                            chapterUri = if (!isFinished) lastCh.streamUrl else currentBook.chapters.first().streamUrl,
                            chapterTitle = if (!isFinished) lastCh.title else currentBook.chapters.first().title,
                            positionMs = if (!isFinished) lastCh.durationMs else 0L,
                            durationMs = if (!isFinished) lastCh.durationMs else currentBook.chapters.first().durationMs,
                            finished = !isFinished,
                        )
                    }
                }
                if (saved != null) {
                    LocalSheetOptionRow(Icons.Outlined.RestartAlt, stringResource(R.string.local_audiobook_reset_progress)) {
                        menu = false
                        LocalAudiobookProgress.reset(currentBook.id)
                    }
                }
                if (isDownloaded) {
                    LocalSheetOptionRow(Icons.Outlined.Delete, stringResource(R.string.open_audiobook_remove_download)) {
                        menu = false
                        OpenAudiobookStore.deleteDownloaded(context, currentBook.id)
                        reload()
                    }
                }
                val clipboard = androidx.compose.ui.platform.LocalClipboard.current
                val coroutineScope = rememberCoroutineScope()
                LocalSheetOptionRow(Icons.Outlined.OpenInNew, "Open in Libby") {
                    menu = false
                    com.music.spotui.util.LibraryHandoff.openLibby(context, clipboard, coroutineScope, currentBook.title, currentBook.author)
                }
                LocalSheetOptionRow(Icons.Outlined.OpenInNew, "Open in Hoopla") {
                    menu = false
                    com.music.spotui.util.LibraryHandoff.openHoopla(context, clipboard, coroutineScope, currentBook.title, currentBook.author)
                }
            }
        }
    }

    Box(Modifier.fillMaxSize().background(PageFill)) {
        val currentBook = book
        if (currentBook == null && loading) {
            Loader()
        } else if (currentBook == null && failed) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                com.music.spotui.ui.components.ErrorRetry(stringResource(R.string.page_load_failed)) { reload() }
            }
        } else if (currentBook != null) {
            val (resumeIdx, resumePos) = remember(currentBook, saved) {
                if (currentBook.source == OpenAudiobookSource.YOUTUBE) {
                    val pos = if (saved != null && !saved.finished) saved.positionMs else 0L
                    val chIdx = currentBook.chapters.indexOfLast { it.startOffsetMs in 0L..pos }.coerceAtLeast(0)
                    chIdx to pos
                } else {
                    LocalAudiobookProgress.resolveResumeChapters(
                        chapterUris = currentBook.chapters.map { ch ->
                            ch.localFilePath?.let { android.net.Uri.fromFile(java.io.File(it)).toString() } ?: ch.streamUrl
                        },
                        chapterTitles = currentBook.chapters.map { it.title },
                        chapterDurations = currentBook.chapters.map { it.durationMs },
                        saved = saved,
                    )
                }
            }
            val hasStarted = saved != null && !saved.finished && (resumeIdx > 0 || resumePos > 0L)
            val totalMs = currentBook.totalDurationMs.takeIf { it > 0L }
                ?: currentBook.chapters.sumOf { it.durationMs }
            val fraction = when {
                saved?.finished == true -> 1f
                totalMs <= 0L -> 0f
                currentBook.source == OpenAudiobookSource.YOUTUBE -> (resumePos.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
                else -> {
                    val before = currentBook.chapters.take(resumeIdx).sumOf { it.durationMs }
                    ((before + resumePos).toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(bottom = bottomBarsSpace()),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "hdr") {
                    Column(
                        Modifier.fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(headerTint(Color(0xFF283949), 0f), PageFade)))
                            .statusBarsPadding().padding(horizontal = 16.dp),
                    ) {
                        Spacer(Modifier.height(56.dp))
                        GlideImage(
                            model = currentBook.coverUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            loading = placeholder(R.drawable.placeholder),
                            failure = placeholder(R.drawable.local_files_cover),
                            modifier = Modifier.align(Alignment.CenterHorizontally).size(192.dp).clip(RoundedCornerShape(8.dp)),
                        )
                        Spacer(Modifier.height(14.dp))
                        SourceChip(currentBook.source, isDownloaded)
                        Text(currentBook.title, color = AppText, fontSize = 23.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                        Text(currentBook.author, color = AppText.copy(alpha = 0.85f), fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
                        val chapCount = currentBook.chapters.size.coerceAtLeast(currentBook.chapterCount)
                        val infoLine = buildString {
                            if (chapCount > 0) {
                                append(pluralStringResource(R.plurals.local_audiobook_chapters_count, chapCount, chapCount))
                            }
                            if (totalMs > 0L) {
                                if (isNotEmpty()) append(" • ")
                                append(
                                    when {
                                        saved?.finished == true -> stringResource(R.string.local_audiobook_finished)
                                        hasStarted -> stringResource(R.string.local_audiobook_left, formatReadableDuration((totalMs - (fraction * totalMs).toLong()).coerceAtLeast(0L)))
                                        else -> formatReadableDuration(totalMs)
                                    },
                                )
                            }
                        }
                        if (infoLine.isNotBlank()) {
                            Text(infoLine, color = AppMuted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                        if (fraction > 0f) {
                            Box(
                                Modifier.padding(top = 10.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x33FFFFFF)),
                            ) {
                                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(AppAccent))
                            }
                        }
                        if (hasStarted) {
                            val chLabel = currentBook.chapters.getOrNull(resumeIdx)?.title?.ifBlank {
                                stringResource(R.string.local_audiobook_chapter_index, resumeIdx + 1)
                            }.orEmpty()
                            Text(
                                stringResource(R.string.local_audiobook_resume_at, "$chLabel (${formatClockTime(resumePos)})"),
                                color = AppAccent,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                        ) {
                            Button(
                                onClick = {
                                    when {
                                        playingThisBook && (SongPlayer.isPlaying() || bufferingHere) -> SongPlayer.pause()
                                        playingThisBook -> SongPlayer.play()
                                        else -> OpenAudiobookPlayback.playBook(context, currentBook)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AppAccent, contentColor = Color.Black),
                                modifier = Modifier.weight(1f).height(46.dp),
                            ) {
                                PlayPauseIcon(
                                    playingThisBook && SongPlayer.isPlaying(),
                                    null, tint = Color.Black, modifier = Modifier.size(20.dp), loading = bufferingHere,
                                )
                                Spacer(Modifier.width(8.dp))
                                val ctaLabel = when {
                                    playingThisBook && SongPlayer.isPlaying() -> stringResource(R.string.content_description_pause_button)
                                    hasStarted -> stringResource(R.string.local_audiobook_resume)
                                    saved?.finished == true -> stringResource(R.string.local_audiobook_play_again)
                                    else -> stringResource(R.string.episode_play)
                                }
                                Text(ctaLabel, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            }
                            if (hasStarted || saved?.finished == true) {
                                OutlinedButton(
                                    onClick = {
                                        LocalAudiobookProgress.reset(currentBook.id)
                                        OpenAudiobookPlayback.playBook(context, currentBook, startChapterIndex = 0, startPositionMs = 0L)
                                    },
                                    border = BorderStroke(1.dp, Color(0xFF7F7F7F)),
                                    modifier = Modifier.height(46.dp),
                                ) {
                                    Text(stringResource(R.string.local_audiobook_restart), color = AppText, fontSize = 14.sp)
                                }
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(44.dp).clip(CircleShape).pressable { menu = true },
                            ) {
                                Icon(Icons.Default.MoreVert, stringResource(R.string.content_description_context_menu), tint = AppText)
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        ) {
                            com.music.spotui.ui.components.SpokenSpeedChip(isAudiobook = true)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(tone(0xFF282828))
                                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                                    .clickable { showSleep = true }
                                    .padding(horizontal = 11.dp, vertical = 5.dp),
                            ) {
                                Icon(Icons.Outlined.Bedtime, null, tint = AppText, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(stringResource(R.string.aa_book_sleep_timer), color = AppText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            if (currentBook.chapters.isNotEmpty()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(tone(0xFF282828))
                                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                                        .clickable {
                                            val ch = currentBook.chapters.getOrElse(resumeIdx) { currentBook.chapters.first() }
                                            val pos = if (playingThisBook) SongPlayer.getCurrentPosition().coerceAtLeast(0L) else resumePos
                                            val uri = ch.localFilePath?.let { android.net.Uri.fromFile(java.io.File(it)).toString() } ?: ch.streamUrl
                                            LocalAudiobookProgress.addBookmark(currentBook.id, uri, ch.title, pos)
                                            android.widget.Toast.makeText(
                                                context,
                                                context.getString(R.string.aa_book_bookmark_added, formatClockTime(pos)),
                                                android.widget.Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                        .padding(horizontal = 11.dp, vertical = 5.dp),
                                ) {
                                    Icon(Icons.Outlined.BookmarkAdd, null, tint = AppAccent, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(stringResource(R.string.aa_book_add_bookmark), color = AppText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        if (OpenAudiobookStore.canDownload(currentBook)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            ) {
                                when {
                                    downloadState?.active == true -> {
                                        OutlinedButton(
                                            onClick = { OpenAudiobookStore.cancelDownload(currentBook.id) },
                                            border = BorderStroke(1.dp, AppAccent.copy(alpha = 0.6f)),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = AppAccent,
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                stringResource(
                                                    R.string.open_audiobook_downloading,
                                                    downloadState.completedChapters,
                                                    downloadState.totalChapters,
                                                ),
                                                color = AppText,
                                                fontSize = 13.sp,
                                            )
                                        }
                                    }
                                    isDownloaded -> {
                                        OutlinedButton(
                                            onClick = { OpenAudiobookStore.deleteDownloaded(context, currentBook.id); reload() },
                                            border = BorderStroke(1.dp, AppAccent.copy(alpha = 0.5f)),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Icon(Icons.Outlined.DownloadDone, null, tint = AppAccent, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(stringResource(R.string.open_audiobook_downloaded), color = AppAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    else -> {
                                        OutlinedButton(
                                            onClick = { OpenAudiobookStore.startDownload(context, currentBook) },
                                            border = BorderStroke(1.dp, Color(0xFF7F7F7F)),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Icon(Icons.Outlined.Download, null, tint = AppText, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(stringResource(R.string.open_audiobook_download), color = AppText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                            if (downloadState?.error != null) {
                                Text(
                                    downloadState.error,
                                    color = AppDestructive,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(bottom = 8.dp),
                                )
                            }
                        }
                    }
                }

                if (bookmarks.isNotEmpty()) {
                    item(key = "bm-hdr") {
                        Text(
                            stringResource(R.string.open_audiobook_bookmarks),
                            color = AppText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    items(bookmarks, key = { "bm:${it.id}" }) { bm ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                                .pressable(0.97f) { OpenAudiobookPlayback.jumpToBookmark(context, currentBook, bm) }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            Icon(Icons.Outlined.Bookmark, null, tint = AppAccent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    bm.chapterTitle.ifBlank { currentBook.title },
                                    color = AppText,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    formatClockTime(bm.positionMs) + if (bm.note.isNotBlank()) " • ${bm.note}" else "",
                                    color = AppAccent,
                                    fontSize = 12.sp,
                                )
                            }
                            IconButton(onClick = { LocalAudiobookProgress.removeBookmark(currentBook.id, bm.id) }) {
                                Icon(Icons.Outlined.Delete, stringResource(R.string.open_audiobook_delete_bookmark), tint = AppMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                if (loading && currentBook.chapters.isEmpty()) {
                    item(key = "loading-ch") { Loader() }
                } else if (currentBook.chapters.isEmpty()) {
                    item(key = "empty-ch-retry") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(tone(0xFF1F1F24))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.aa_chapters_load_error),
                                color = AppMuted,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f).padding(end = 10.dp),
                            )
                            Text(
                                text = stringResource(R.string.aa_retry),
                                color = AppAccent,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.pressable(0.92f) { reload() },
                            )
                        }
                    }
                } else if (currentBook.chapters.isNotEmpty()) {
                    item(key = "ch-hdr") {
                        Text(
                            stringResource(R.string.local_audiobook_chapters_header),
                            color = AppText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    itemsIndexed(currentBook.chapters, key = { idx, _ -> "ch:$idx" }) { index, ch ->
                        val isYtCurrent = currentBook.source == OpenAudiobookSource.YOUTUBE && playingThisBook && index == resumeIdx
                        val isTrackCurrent = currentBook.source != OpenAudiobookSource.YOUTUBE && playingThisBook && LocalPlayer.current()?.title == ch.title
                        val activeRow = isYtCurrent || isTrackCurrent
                        val isResumeTarget = !playingThisBook && hasStarted && index == resumeIdx
                        val isDone = saved?.finished == true || (hasStarted && index < resumeIdx)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().pressable(0.97f) {
                                val startOffset = if (currentBook.source == OpenAudiobookSource.YOUTUBE) ch.startOffsetMs.coerceAtLeast(0L) else 0L
                                OpenAudiobookPlayback.playBook(
                                    context = context,
                                    book = currentBook,
                                    startChapterIndex = index,
                                    startPositionMs = startOffset,
                                )
                            }.padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Text(
                                (index + 1).toString(),
                                color = if (activeRow || isResumeTarget) AppAccent else AppMuted,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.width(30.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    ch.title.ifBlank { stringResource(R.string.local_audiobook_chapter_index, index + 1) },
                                    color = if (activeRow || isResumeTarget) AppAccent else AppText,
                                    fontSize = 15.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val subtitle = buildString {
                                    if (ch.startOffsetMs >= 0L) {
                                        append(formatClockTime(ch.startOffsetMs))
                                    }
                                    if (ch.durationMs > 0L) {
                                        if (isNotEmpty()) append(" • ")
                                        append(formatClockTime(ch.durationMs))
                                    }
                                    if (ch.localFilePath != null) {
                                        if (isNotEmpty()) append(" • ")
                                        append(stringResource(R.string.open_audiobook_downloaded))
                                    }
                                }
                                if (subtitle.isNotBlank()) {
                                    Text(
                                        subtitle,
                                        color = if (isResumeTarget) AppAccent else AppMuted,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                            }
                            if (isDone) {
                                Icon(Icons.Filled.CheckCircle, stringResource(R.string.local_audiobook_finished), tint = AppAccent, modifier = Modifier.size(18.dp))
                            } else if (isResumeTarget) {
                                Icon(Icons.Outlined.CheckCircle, null, tint = AppAccent.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                if (currentBook.description.isNotBlank()) {
                    item(key = "about") {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                            Text(
                                stringResource(R.string.open_audiobook_about),
                                color = AppText,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                            Text(
                                currentBook.description,
                                color = AppText.copy(alpha = 0.8f),
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                            )
                        }
                    }
                }
            }
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .statusBarsPadding()
                .padding(12.dp)
                .wideClickable { navController.navigateUp() }
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.38f)),
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.accessibility_navigate_back), tint = Color.White)
        }
    }
}

@Composable
private fun SourceChip(source: OpenAudiobookSource, downloaded: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val isLibriVox = source == OpenAudiobookSource.LIBRIVOX
        val chipShape = if (isLibriVox) RoundedCornerShape(6.dp) else RoundedCornerShape(50)
        Box(
            modifier = Modifier
                .clip(chipShape)
                .background(if (isLibriVox) Color(0xFF1A2A24) else Color(0x26FFFFFF))
                .border(
                    width = if (isLibriVox) 0.75.dp else 0.dp,
                    color = if (isLibriVox) Color(0x4D10B981) else Color.Transparent,
                    shape = chipShape,
                )
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                source.label,
                color = if (isLibriVox) Color(0xFFA7F3D0) else AppText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (downloaded) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(AppAccent.copy(alpha = 0.2f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(stringResource(R.string.open_audiobook_downloaded), color = AppAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/**
 * Modal bottom sheet launched from Spotify Audiobook pages ("Find free stream") that searches
 * YouTube, Internet Archive, and LibriVox by title + author.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalGlideComposeApi::class)
@Composable
fun AudiobookAlternativesSheet(
    title: String,
    author: String,
    onOpenBook: (OpenAudiobook) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var loading by remember(title, author) { mutableStateOf(true) }
    var results by remember(title, author) { mutableStateOf<List<OpenAudiobook>>(emptyList()) }
    var filterSource by remember { mutableStateOf<OpenAudiobookSource?>(null) }

    LaunchedEffect(title, author) {
        loading = true
        results = OpenAudiobookClient.searchForSpotifyBook(title, author)
        loading = false
    }

    val shown = remember(results, filterSource) {
        val f = filterSource
        if (f == null) results else results.filter { it.source == f }
    }

    LookSheet(onDismissRequest = onDismiss, containerColor = tone(0xFF1F1F1F)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.audiobook_alternatives_title),
                        color = AppText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        stringResource(R.string.audiobook_alternatives_subtitle, title),
                        color = AppMuted,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = null, tint = AppMuted)
                }
            }

            val clipboard = androidx.compose.ui.platform.LocalClipboard.current
            val coroutineScope = rememberCoroutineScope()
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        com.music.spotui.util.LibraryHandoff.openLibby(context, clipboard, coroutineScope, title, author)
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Open in Libby", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        com.music.spotui.util.LibraryHandoff.openHoopla(context, clipboard, coroutineScope, title, author)
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Open in Hoopla", maxLines = 1)
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                val options: List<Pair<OpenAudiobookSource?, String>> = listOf(
                    null to stringResource(R.string.assisted_curation_search_filter_top),
                    OpenAudiobookSource.LIBRIVOX to OpenAudiobookSource.LIBRIVOX.label,
                    OpenAudiobookSource.ARCHIVE to OpenAudiobookSource.ARCHIVE.label,
                    OpenAudiobookSource.YOUTUBE to OpenAudiobookSource.YOUTUBE.label,
                )
                options.forEach { (src, label) ->
                    val on = filterSource == src
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(if (on) AppAccent else tone(0xFF2D2D2D))
                            .pressable(0.96f) { filterSource = src }
                            .padding(horizontal = 12.dp),
                    ) {
                        Text(
                            label,
                            color = if (on) Color.Black else AppText,
                            fontSize = 12.sp,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        )
                    }
                }
            }

            when {
                loading -> Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AppAccent)
                }
                shown.isEmpty() -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.audiobook_alternatives_empty, title),
                        color = AppMuted,
                        fontSize = 14.sp,
                    )
                }
                else -> LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(360.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    items(shown, key = { it.id }) { book ->
                        OpenAudiobookSearchRow(
                            book = book,
                            onOpen = {
                                onDismiss()
                                onOpenBook(book)
                            },
                            onQuickPlay = {
                                onDismiss()
                                OpenAudiobookPlayback.playBook(context, book)
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun OpenAudiobookSearchRow(
    book: OpenAudiobook,
    onOpen: () -> Unit,
    onQuickPlay: () -> Unit,
) {
    val context = LocalContext.current
    val downloaded = OpenAudiobookStore.savedIds[book.id] == true ||
        remember(book.id) { OpenAudiobookStore.isDownloaded(context, book.id) }
    val saved = LocalAudiobookProgress.progress[book.id]
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        GlideImage(
            model = book.coverUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            loading = placeholder(R.drawable.placeholder),
            failure = placeholder(R.drawable.local_files_cover),
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(6.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(book.title, color = AppText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = buildString {
                append(book.source.label)
                if (book.author.isNotBlank()) append(" • ").append(book.author)
                if (book.totalDurationMs > 0L) append(" • ").append(formatReadableDuration(book.totalDurationMs))
                if (downloaded) append(" • ").append(stringResource(R.string.open_audiobook_downloaded))
            }
            Text(meta, color = if (saved != null && !saved.finished) AppAccent else AppMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onQuickPlay) {
            Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.episode_play), tint = AppText)
        }
    }
}
