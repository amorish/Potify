package com.music.spotui.ui.screens

import com.music.spotui.ui.components.wideClickable
import com.music.spotui.ui.theme.headerTint
import com.music.spotui.ui.theme.AppText

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import app.myspoti.engine.R
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.integration.compose.placeholder
import com.music.spotui.data.api.Response
import com.music.spotui.data.entity.PodcastModel
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.local.LocalAudiobookProgress
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.components.EpisodeDownloadButton
import com.music.spotui.ui.components.EpisodeOptionsSheet
import com.music.spotui.ui.components.Loader
import com.music.spotui.ui.components.LookSheet
import com.music.spotui.ui.components.PlayPauseIcon
import com.music.spotui.ui.components.episodeClock
import com.music.spotui.ui.components.episodeDateLabel
import com.music.spotui.ui.components.episodeMinutes
import com.music.spotui.ui.components.pressable
import com.music.spotui.ui.navigation.episodeRoute
import com.music.spotui.data.preferences.EpisodeFilter
import com.music.spotui.data.preferences.PodcastPrefs
import com.music.spotui.ui.components.EpisodeProgressBar
import com.music.spotui.ui.components.episodeFilterLabel
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppBackground
import com.music.spotui.ui.theme.AppDestructive
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.PageFade
import com.music.spotui.ui.theme.tone
import com.music.spotui.ui.viewmodel.AudiobookResumeState
import com.music.spotui.ui.viewmodel.ShowViewModel

/**
 * A show page, laid out like the official app: cover and name, follow, the episodes (or the
 * chapters of a book) with their own play / download / "…" controls, and an About tab.
 */
@OptIn(ExperimentalGlideComposeApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ShowScreen(navController: NavController, showId: String, showName: String = "") {
    val vm: ShowViewModel = viewModel()
    val context = LocalContext.current
    LaunchedEffect(showId) { vm.loadShow(showId) }

    val pageState by vm.page.collectAsState()
    val page = (pageState as? Response.Success)?.data
    val show = page?.show
    val audiobook = page?.audiobook == true || showId.startsWith("spotify:audiobook:")
    val items = page?.items.orEmpty()

    var tab by remember { mutableStateOf(0) }
    var oldestFirst by remember { mutableStateOf(false) }
    var menuSong by remember { mutableStateOf<SongsModel?>(null) }
    var addToPlaylistSong by remember { mutableStateOf<SongsModel?>(null) }
    var showAlternatives by remember { mutableStateOf(false) }
    var bookMenu by remember { mutableStateOf(false) }
    val np by SongPlayer.nowPlaying

    val fallbackContextUri = if (audiobook) {
        "spotify:audiobook:${showId.substringAfterLast(':')}"
    } else {
        "spotify:show:${showId.substringAfterLast(':')}"
    }
    val resolvedContextUri = page?.contextUri?.ifBlank { null } ?: fallbackContextUri
    val resumeState = if (audiobook && page != null) vm.audiobookResumeState(page) else null
    val bookId = resumeState?.bookId ?: LocalAudiobookProgress.spotifyBookId(showId)
    // Observe progress/bookmarks map updates reactively
    val storedProgress = LocalAudiobookProgress.progress[bookId]
    val bookBookmarks = LocalAudiobookProgress.bookmarks[bookId].orEmpty()
    val effectiveResumeState = if (audiobook && page != null) {
        remember(page, storedProgress, vm.finished.toMap()) { vm.audiobookResumeState(page) }
    } else resumeState
    val playingThisBook = audiobook && items.any { np.uri == "spotify:${it.url}" }

    if (showAlternatives) {
        val bookTitle = show?.name?.takeIf { it.isNotBlank() } ?: showName
        val bookAuthor = show?.authors?.firstOrNull().orEmpty().ifBlank { show?.publisher.orEmpty() }
        AudiobookAlternativesSheet(
            title = bookTitle,
            author = bookAuthor,
            onOpenBook = { book ->
                com.music.spotui.data.audiobooks.OpenAudiobookClient.remember(book)
                navController.navigate(com.music.spotui.ui.navigation.openAudiobookRoute(book.id))
            },
            onDismiss = { showAlternatives = false },
        )
    }

    fun playAt(index: Int, positionMs: Long? = null) {
        val song = items.getOrNull(index) ?: return
        if (audiobook && !song.playable) {
            val nextPlayable = ((index + 1) until items.size).firstOrNull { items[it].playable }
            if (nextPlayable != null) {
                android.widget.Toast.makeText(
                    context,
                    context.getString(R.string.play_refused_chapter_skipped),
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
                val next = items[nextPlayable]
                vm.updateQueue(items)
                SongPlayer.playSong(next.url, context, contextUri = resolvedContextUri, positionMs = 0L, songs = items)
                vm.updateSongState(next.coverUri, next.title, next.singer, true, next.id, nextPlayable, next.album)
            } else {
                val reason = song.unplayableReason.takeIf { it.isNotBlank() }
                val msg = if (reason != null) context.getString(R.string.play_refused_chapter_unavailable_reason, reason)
                else context.getString(R.string.play_refused_chapter_unavailable)
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
            }
            return
        }
        vm.updateQueue(items)
        SongPlayer.playSong(song.url, context, contextUri = resolvedContextUri, positionMs = positionMs, songs = items)
        vm.updateSongState(song.coverUri, song.title, song.singer, true, song.id, index, song.album)
    }

    if (bookMenu && audiobook && page != null && effectiveResumeState != null) {
        LookSheet(onDismissRequest = { bookMenu = false }, containerColor = tone(0xFF282828)) {
            Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
                Text(
                    show?.name?.takeIf { it.isNotBlank() } ?: showName,
                    color = AppText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(20.dp, 0.dp, 20.dp, 8.dp),
                )
                LocalSheetOptionRow(
                    Icons.AutoMirrored.Outlined.PlaylistAddCheck,
                    stringResource(if (effectiveResumeState.finished) R.string.local_audiobook_mark_unstarted else R.string.local_audiobook_mark_finished),
                ) {
                    bookMenu = false
                    vm.markBookFinished(page, !effectiveResumeState.finished)
                }
                if (effectiveResumeState.saved != null) {
                    LocalSheetOptionRow(Icons.Outlined.RestartAlt, stringResource(R.string.local_audiobook_reset_progress)) {
                        bookMenu = false
                        vm.resetBookProgress(page)
                    }
                }
            }
        }
    }

    val filter = vm.filter.value
    val rows by remember(items, oldestFirst, filter, audiobook) {
        derivedStateOf {
            if (audiobook) items
            else filter.apply(if (oldestFirst) items.reversed() else items) { vm.isFinished(it) }
        }
    }

    menuSong?.let { sel ->
        EpisodeOptionsSheet(
            song = sel,
            finished = vm.isFinished(sel),
            publisher = sel.publisher.ifBlank { show?.publisher.orEmpty() },
            onPlay = {
                val index = items.indexOfFirst { it.url == sel.url }
                if (index >= 0) playAt(index)
            },
            onMarkFinished = { vm.setFinished(sel, it) },
            onAddToPlaylist = { addToPlaylistSong = sel },
            onGoToQueue = { navController.navigate(com.music.spotui.ui.navigation.Routes.Queue.route) },
            onGoToPodcast = {
                val targetId = sel.showId.ifBlank { showId }
                val targetName = sel.singer.ifBlank { show?.name?.ifBlank { showName } ?: showName }
                navController.navigate(com.music.spotui.ui.navigation.showRoute(targetId, targetName)) {
                    launchSingleTop = true
                }
            },
            onOpen = { navController.navigate(episodeRoute(sel.url, sel.title)) },
            onDismiss = { menuSong = null },
        )
    }
    addToPlaylistSong?.let { sel ->
        com.music.spotui.ui.components.AddToPlaylistSheet(
            song = sel,
            context = context,
            onDismiss = { addToPlaylistSong = null },
        )
    }

    Box(Modifier.fillMaxSize().background(com.music.spotui.ui.theme.PageFill)) {
        LazyColumn(
            contentPadding = PaddingValues(bottom = com.music.spotui.ui.components.bottomBarsSpace()),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                val resumeChapterLabel = effectiveResumeState?.let { rs ->
                    items.getOrNull(rs.resumeIndex)?.title?.ifBlank {
                        stringResource(R.string.local_audiobook_chapter_index, rs.resumeIndex + 1)
                    }.orEmpty()
                }.orEmpty()
                Header(
                    navController = navController,
                    show = show,
                    fallbackName = showName,
                    cover = page?.coverUri.orEmpty(),
                    audiobook = audiobook,
                    following = vm.following.value,
                    onFollow = { vm.setFollow(showId, it) },
                    onFindFreeStream = if (audiobook && (show?.name?.isNotBlank() == true || showName.isNotBlank())) {
                        { showAlternatives = true }
                    } else null,
                    chapterCount = items.size,
                    resumeState = effectiveResumeState,
                    resumeChapterLabel = resumeChapterLabel,
                    isPlayingThisBook = playingThisBook,
                    onResumeOrPlay = if (audiobook && items.isNotEmpty() && effectiveResumeState != null) {
                        {
                            when {
                                playingThisBook && SongPlayer.isPlaying() -> SongPlayer.pause()
                                playingThisBook -> SongPlayer.play()
                                effectiveResumeState.hasStarted -> playAt(effectiveResumeState.resumeIndex, effectiveResumeState.resumePositionMs)
                                else -> playAt(0, 0L)
                            }
                        }
                    } else null,
                    onRestart = if (audiobook && items.isNotEmpty() && page != null && (effectiveResumeState?.hasStarted == true || effectiveResumeState?.finished == true)) {
                        {
                            vm.resetBookProgress(page)
                            playAt(0, 0L)
                        }
                    } else null,
                    onOverflowMenu = if (audiobook && page != null) ({ bookMenu = true }) else null,
                )
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TabLabel(
                        text = stringResource(if (audiobook) R.string.show_tab_chapters else R.string.show_tab_episodes),
                        selected = tab == 0,
                        modifier = Modifier.weight(1f),
                    ) { tab = 0 }
                    if (audiobook) {
                        val bmLabel = if (bookBookmarks.isNotEmpty()) {
                            "${stringResource(R.string.open_audiobook_bookmarks)} (${bookBookmarks.size})"
                        } else {
                            stringResource(R.string.open_audiobook_bookmarks)
                        }
                        TabLabel(bmLabel, selected = tab == 1, modifier = Modifier.weight(1f)) { tab = 1 }
                        TabLabel(stringResource(R.string.show_tab_about), selected = tab == 2, modifier = Modifier.weight(1f)) { tab = 2 }
                    } else {
                        TabLabel(stringResource(R.string.show_tab_about), selected = tab == 1, modifier = Modifier.weight(1f)) { tab = 1 }
                    }
                }
            }
            if (!audiobook && tab == 0 && items.isNotEmpty()) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { oldestFirst = !oldestFirst }
                                .padding(vertical = 8.dp),
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = null, tint = AppText.copy(alpha = 0.8f), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(if (oldestFirst) R.string.show_sort_oldest else R.string.show_sort_newest),
                                color = AppText.copy(alpha = 0.8f),
                                fontSize = 13.sp,
                            )
                        }
                        Text(
                            text = stringResource(episodeFilterLabel(filter)),
                            color = if (filter == EpisodeFilter.ALL) AppText.copy(alpha = 0.8f) else AppAccent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { vm.setFilter(showId, filter.next()) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
            }
            if (pageState is Response.Loading && page == null) item { Loader() }
            if (pageState is Response.Error && items.isEmpty()) item {
                com.music.spotui.ui.components.ErrorRetry(stringResource(R.string.page_load_failed)) { vm.loadShow(showId) }
            }
            if ((!audiobook && tab == 1) || (audiobook && tab == 2)) item { About(show) }
            if (audiobook && tab == 1) {
                if (bookBookmarks.isEmpty()) {
                    item(key = "bm-empty") {
                        Text(
                            stringResource(R.string.open_audiobook_bookmarks_empty),
                            color = AppMuted,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    }
                } else {
                    items(bookBookmarks, key = { "bm:${it.id}" }) { bm ->
                        AudiobookBookmarkRow(
                            bookmark = bm,
                            onJump = {
                                val targetIdx = items.indexOfFirst {
                                    PodcastPrefs.normalizedEpisodeUrl(it.url) == PodcastPrefs.normalizedEpisodeUrl(bm.chapterUri) ||
                                        it.title.equals(bm.chapterTitle, ignoreCase = true)
                                }
                                if (targetIdx >= 0) {
                                    playAt(targetIdx, positionMs = bm.positionMs)
                                } else {
                                    SongPlayer.playSong(
                                        bm.chapterUri,
                                        context,
                                        contextUri = resolvedContextUri,
                                        positionMs = bm.positionMs,
                                    )
                                }
                            },
                            onDelete = { LocalAudiobookProgress.removeBookmark(bookId, bm.id) },
                        )
                    }
                }
            }
            if (tab == 0 && items.isNotEmpty() && rows.isEmpty()) item {
                Text(
                    stringResource(R.string.show_filter_all_played),
                    color = AppText.copy(alpha = 0.6f),
                    fontSize = 14.sp,
                    modifier = Modifier.padding(16.dp),
                )
            }
            if (tab == 0 && page != null && items.isEmpty() && pageState !is Response.Loading) {
                item(key = "chapter-error-fallback") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(com.music.spotui.ui.theme.AppSurfaceElevated)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = stringResource(
                                if (audiobook) R.string.aa_chapters_load_error
                                else R.string.show_empty,
                            ),
                            color = AppMuted,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f).padding(end = 10.dp),
                        )
                        Text(
                            text = stringResource(R.string.aa_retry),
                            color = AppAccent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.pressable(0.92f) { vm.loadShow(showId) },
                        )
                    }
                }
                if (audiobook && show != null && (show.description.isNotBlank() || show.authors.isNotEmpty() || show.narrators.isNotEmpty())) {
                    item { About(show) }
                }
            }
            if (tab == 0) itemsIndexed(rows, key = { _, it -> it.url }) { index, ep ->
                val playing = np.uri == "spotify:${ep.url}" && SongPlayer.isPlaying()
                if (audiobook) {
                    val isCurrent = playingThisBook && np.uri == "spotify:${ep.url}"
                    val isResumeTarget = !playingThisBook && effectiveResumeState?.hasStarted == true && index == effectiveResumeState.resumeIndex
                    val isDone = effectiveResumeState?.finished == true ||
                        vm.isFinished(ep) ||
                        (effectiveResumeState?.hasStarted == true && index < effectiveResumeState.resumeIndex)
                    val chFraction = LocalAudiobookProgress.chapterProgressFraction(
                        chapterUri = PodcastPrefs.normalizedEpisodeUrl(ep.url),
                        chapterDurationMs = ep.durationMs.toLong(),
                        saved = effectiveResumeState?.saved,
                        chapterDone = isDone,
                        fallbackPosMs = PodcastPrefs.effectivePositionMs(ep),
                    )
                    val resumeOffset = if (isResumeTarget) effectiveResumeState?.resumePositionMs ?: 0L else PodcastPrefs.effectivePositionMs(ep)
                    AudiobookChapterRow(
                        index = index,
                        chapter = ep,
                        current = isCurrent,
                        isResumeTarget = isResumeTarget,
                        finished = isDone,
                        progressFraction = chFraction,
                        resumeOffsetMs = resumeOffset,
                        onPlay = {
                            if (playing) SongPlayer.pause() else playAt(index, positionMs = 0L)
                        },
                        onMenu = { menuSong = ep },
                    )
                } else {
                    EpisodeRow(
                        episode = ep,
                        playing = playing,
                        finished = vm.isFinished(ep),
                        isNew = vm.isNew(ep),
                        showDivider = index < rows.lastIndex,
                        onPlay = {
                            if (playing) {
                                SongPlayer.pause()
                            } else {
                                val itemIdx = items.indexOfFirst { it.url == ep.url }
                                if (itemIdx >= 0) playAt(itemIdx)
                            }
                        },
                        onOpen = { navController.navigate(episodeRoute(ep.url, ep.title)) },
                        onMenu = { menuSong = ep },
                        onToggleFinished = { vm.setFinished(ep, it) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun Header(
    navController: NavController,
    show: PodcastModel?,
    fallbackName: String,
    cover: String,
    audiobook: Boolean,
    following: Boolean,
    onFollow: (Boolean) -> Unit,
    onFindFreeStream: (() -> Unit)? = null,
    chapterCount: Int = 0,
    resumeState: AudiobookResumeState? = null,
    resumeChapterLabel: String = "",
    isPlayingThisBook: Boolean = false,
    onResumeOrPlay: (() -> Unit)? = null,
    onRestart: (() -> Unit)? = null,
    onOverflowMenu: (() -> Unit)? = null,
) {
    if (audiobook) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(headerTint(Color(0xFF422C1D), 0f), PageFade)))
                .statusBarsPadding()
                .padding(horizontal = 16.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(top = 8.dp, bottom = 6.dp)
                    .wideClickable { navController.navigateUp() }
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.35f)),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.accessibility_navigate_back), tint = Color.White)
            }
            GlideImage(
                model = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                failure = placeholder(R.drawable.placeholder),
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(192.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
            Text(
                text = show?.name?.takeIf { it.isNotBlank() } ?: fallbackName,
                color = AppText,
                fontSize = 24.sp,
                lineHeight = 29.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 18.dp),
            )
            val authors = show?.authors.orEmpty().joinToString(", ").ifBlank { show?.publisher.orEmpty() }
            val narrators = show?.narrators.orEmpty().joinToString(", ")
            if (authors.isNotBlank()) {
                Text(
                    text = authors,
                    color = AppText.copy(alpha = 0.85f),
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (narrators.isNotBlank()) {
                Text(
                    text = stringResource(R.string.show_narrators, narrators),
                    color = AppMuted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            val metaParts = buildList {
                if (chapterCount > 0) {
                    add(pluralStringResource(R.plurals.local_audiobook_chapters_count, chapterCount, chapterCount))
                }
                if (resumeState != null && resumeState.totalDurationMs > 0L) {
                    add(
                        when {
                            resumeState.finished -> stringResource(R.string.local_audiobook_finished)
                            resumeState.hasStarted -> stringResource(
                                R.string.local_audiobook_left,
                                formatReadableDuration(resumeState.remainingDurationMs),
                            )
                            else -> formatReadableDuration(resumeState.totalDurationMs)
                        },
                    )
                }
            }
            if (metaParts.isNotEmpty()) {
                Text(
                    text = metaParts.joinToString(" • "),
                    color = AppMuted,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (resumeState != null && resumeState.progressFraction > 0f) {
                Box(
                    Modifier
                        .padding(top = 10.dp)
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0x33FFFFFF)),
                ) {
                    Box(Modifier.fillMaxWidth(resumeState.progressFraction).fillMaxHeight().background(AppAccent))
                }
            }
            if (resumeState?.hasStarted == true && resumeChapterLabel.isNotBlank()) {
                Text(
                    stringResource(
                        R.string.local_audiobook_resume_at,
                        "$resumeChapterLabel (${formatClockTime(resumeState.resumePositionMs)})",
                    ),
                    color = AppAccent,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            if (onResumeOrPlay != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp),
                ) {
                    Button(
                        onClick = onResumeOrPlay,
                        colors = ButtonDefaults.buttonColors(containerColor = AppAccent, contentColor = Color.Black),
                        modifier = Modifier.weight(1f).height(46.dp),
                    ) {
                        PlayPauseIcon(
                            isPlayingThisBook && SongPlayer.isPlaying(),
                            null,
                            tint = Color.Black,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        val ctaLabel = when {
                            isPlayingThisBook && SongPlayer.isPlaying() -> stringResource(R.string.content_description_pause_button)
                            resumeState?.hasStarted == true -> stringResource(R.string.local_audiobook_resume)
                            resumeState?.finished == true -> stringResource(R.string.local_audiobook_play_again)
                            else -> stringResource(R.string.episode_play)
                        }
                        Text(ctaLabel, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                    if (onRestart != null) {
                        OutlinedButton(
                            onClick = onRestart,
                            border = BorderStroke(1.dp, Color(0xFF7F7F7F)),
                            modifier = Modifier.height(46.dp),
                        ) {
                            Text(stringResource(R.string.local_audiobook_restart), color = AppText, fontSize = 14.sp)
                        }
                    }
                    if (onOverflowMenu != null) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(44.dp).clip(CircleShape).pressable { onOverflowMenu() },
                        ) {
                            Icon(Icons.Default.MoreVert, stringResource(R.string.content_description_context_menu), tint = AppText)
                        }
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            ) {
                FollowPill(following) { onFollow(!following) }
                if (onFindFreeStream != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(AppAccent.copy(alpha = 0.18f))
                            .pressable(0.96f, onClick = onFindFreeStream)
                            .padding(horizontal = 12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Search, contentDescription = null, tint = AppAccent, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = stringResource(R.string.audiobook_find_free_stream),
                                color = AppAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
        return
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(headerTint(Color(0xFF33322F), 0f), com.music.spotui.ui.theme.PageFade)))
            .statusBarsPadding(),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(start = 12.dp, top = 4.dp, end = 12.dp, bottom = 4.dp)
                .wideClickable { navController.navigateUp() }
                .size(34.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.35f)),
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.accessibility_navigate_back), tint = Color.White)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
        ) {
            GlideImage(
                model = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                failure = placeholder(R.drawable.placeholder),
                modifier = Modifier
                    .size(76.dp)
                    .clip(RoundedCornerShape(6.dp)),
            )
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    text = show?.name?.takeIf { it.isNotBlank() } ?: fallbackName,
                    color = AppText,
                    fontSize = 19.sp,
                    lineHeight = 23.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val authors = show?.authors.orEmpty().joinToString(", ")
                val narrators = show?.narrators.orEmpty().joinToString(", ")
                if (authors.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.show_authors, authors), color = AppText.copy(alpha = 0.8f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (narrators.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(stringResource(R.string.show_narrators, narrators), color = AppText.copy(alpha = 0.65f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (authors.isBlank() && show != null && show.publisher.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(show.publisher, color = AppText.copy(alpha = 0.8f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        // Rating, as the official header shows it under the cover.
        val rating = show?.rating ?: 0.0
        if (rating > 0.0) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp),
            ) {
                Icon(Icons.Default.Star, contentDescription = null, tint = AppText.copy(alpha = 0.8f), modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    text = String.format(androidx.compose.ui.platform.LocalLocale.current.platformLocale, "%.1f", rating),
                    color = AppText.copy(alpha = 0.8f),
                    fontSize = 12.sp,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            FollowPill(following) { onFollow(!following) }
            if (onFindFreeStream != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(AppAccent.copy(alpha = 0.18f))
                        .pressable(0.96f, onClick = onFindFreeStream)
                        .padding(horizontal = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Search, contentDescription = null, tint = AppAccent, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = stringResource(R.string.audiobook_find_free_stream),
                            color = AppAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FollowPill(following: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(if (following) AppText.copy(alpha = 0.12f) else Color.Transparent)
            .pressable(0.96f, onClick = onClick)
            .padding(horizontal = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (following) {
                Icon(Icons.Default.Check, contentDescription = null, tint = AppText, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = stringResource(if (following) R.string.show_following else R.string.show_follow),
                color = AppText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
internal fun TabLabel(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.clickable(onClick = onClick).padding(vertical = 8.dp),
    ) {
        Text(
            text = text,
            color = if (selected) AppText else AppText.copy(alpha = 0.6f),
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .height(2.dp)
                .width(if (selected) 40.dp else 0.dp)
                .background(AppAccent),
        )
    }
}

@Composable
private fun About(show: PodcastModel?) {
    val authors = show?.authors.orEmpty().joinToString(", ")
    val narrators = show?.narrators.orEmpty().joinToString(", ")
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(
            text = com.music.spotui.ui.components.rememberLinkedText(show?.description.orEmpty(), AppAccent),
            color = AppText.copy(alpha = 0.75f),
            fontSize = 14.sp,
        )
        if (authors.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.show_authors, authors), color = AppText.copy(alpha = 0.6f), fontSize = 13.sp)
        }
        if (narrators.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.show_narrators, narrators), color = AppText.copy(alpha = 0.6f), fontSize = 13.sp)
        }
    }
}

/** One episode (or chapter) card using the shared Spotify-style episode card layout. */
@Composable
internal fun EpisodeRow(
    episode: SongsModel,
    playing: Boolean,
    finished: Boolean,
    isNew: Boolean,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
    onMenu: () -> Unit,
    showDivider: Boolean = true,
    onToggleFinished: (Boolean) -> Unit = {},
) {
    com.music.spotui.ui.components.PodcastEpisodeCard(
        episode = episode,
        playing = playing,
        finished = finished,
        isNew = isNew,
        showDivider = showDivider,
        onCardClick = onOpen,
        onPlayClick = onPlay,
        onMenuClick = onMenu,
        onToggleFinished = onToggleFinished,
    )
}

@Composable
internal fun AudiobookChapterRow(
    index: Int,
    chapter: SongsModel,
    current: Boolean,
    isResumeTarget: Boolean,
    finished: Boolean,
    progressFraction: Float,
    resumeOffsetMs: Long,
    onPlay: () -> Unit,
    onMenu: () -> Unit,
) {
    val active = current || isResumeTarget
    val unavailable = !chapter.playable
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .pressable(0.97f, onClick = onPlay)
            .padding(start = 16.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
    ) {
        Text(
            text = (index + 1).toString(),
            color = when {
                unavailable -> AppMuted.copy(alpha = 0.45f)
                active -> AppAccent
                else -> AppMuted
            },
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.width(30.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = chapter.title.ifBlank { stringResource(R.string.local_audiobook_chapter_index, index + 1) },
                color = when {
                    unavailable -> AppMuted.copy(alpha = 0.6f)
                    active -> AppAccent
                    else -> AppText
                },
                fontSize = 15.sp,
                fontWeight = if (active && !unavailable) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val durationMs = chapter.durationMs.toLong()
            val timeLabel = when {
                unavailable -> {
                    val badge = stringResource(R.string.chapter_unavailable_badge)
                    val reason = chapter.unplayableReason.takeIf { it.isNotBlank() }
                    if (reason != null) "$badge · $reason" else badge
                }
                isResumeTarget && resumeOffsetMs > 0L && durationMs > 0L ->
                    "${formatClockTime(resumeOffsetMs)} / ${formatClockTime(durationMs)}"
                isResumeTarget && resumeOffsetMs > 0L ->
                    formatClockTime(resumeOffsetMs)
                durationMs > 0L -> formatClockTime(durationMs)
                else -> ""
            }
            if (timeLabel.isNotBlank()) {
                Text(
                    text = timeLabel,
                    color = when {
                        unavailable -> AppMuted.copy(alpha = 0.55f)
                        active -> AppAccent
                        else -> AppMuted
                    },
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (!finished && progressFraction in 0.01f..0.99f) {
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0x33FFFFFF)),
                ) {
                    Box(Modifier.fillMaxWidth(progressFraction).fillMaxHeight().background(AppAccent))
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        if (finished) {
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = stringResource(R.string.local_audiobook_finished),
                tint = AppAccent,
                modifier = Modifier.size(18.dp),
            )
        } else if (isResumeTarget) {
            Icon(
                Icons.Outlined.CheckCircle,
                contentDescription = null,
                tint = AppAccent.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
            )
        }
        IconButton(onClick = onMenu) {
            Icon(
                Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.content_description_context_menu),
                tint = AppMuted,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
internal fun AudiobookBookmarkRow(
    bookmark: com.music.spotui.data.local.LocalBookBookmark,
    onJump: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .pressable(0.97f, onClick = onJump)
            .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Icon(Icons.Outlined.Bookmark, contentDescription = null, tint = AppAccent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = bookmark.chapterTitle.ifBlank { formatClockTime(bookmark.positionMs) },
                color = AppText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formatClockTime(bookmark.positionMs) + if (bookmark.note.isNotBlank()) " • ${bookmark.note}" else "",
                color = AppAccent,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                Icons.Outlined.Delete,
                contentDescription = stringResource(R.string.open_audiobook_delete_bookmark),
                tint = AppMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
