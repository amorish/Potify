package com.music.spotui.ui.screens

import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import app.myspoti.engine.R
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.di.Graph
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.components.AddToPlaylistSheet
import com.music.spotui.ui.components.DevicesSheet
import com.music.spotui.ui.components.EpisodeOptionsSheet
import com.music.spotui.ui.components.PodcastSpeedSheet
import com.music.spotui.ui.components.QueueSheet
import com.music.spotui.ui.components.SleepTimerSheet
import com.music.spotui.ui.components.episodeClock
import com.music.spotui.ui.components.pressable
import com.music.spotui.ui.components.pullToDismiss
import com.music.spotui.ui.components.speedLabel
import com.music.spotui.ui.components.titleMarquee
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppBackground
import kotlinx.coroutines.launch

/**
 * The seek bar and the two clocks, with their own ticker: the position moves every half second,
 * and only this part of the player follows it (as [ElapsedLabel] does for the music player).
 */
@Composable
private fun PodcastProgress(playing: Boolean, uri: String, duration: Long) {
    // Tapping the time flips it, as in the official player (it opens on what is left).
    var showRemaining by remember { mutableStateOf(true) }
    var drag by remember { mutableStateOf<Float?>(null) }
    var position by remember { mutableStateOf(SongPlayer.getCurrentPosition()) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    // On screen only: the background has no slider to move.
    LaunchedEffect(playing, uri, lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                position = SongPlayer.getCurrentPosition()
                if (!playing) break
                kotlinx.coroutines.delay(500)
            }
        }
    }
    val fraction = when {
        drag != null -> drag!!
        duration > 0 -> (position.toFloat() / duration).coerceIn(0f, 1f)
        else -> 0f
    }
    val shown = drag?.let { (it * duration).toLong() } ?: position
    SpotifySeekBar(
        fraction = { fraction },
        onDrag = { f -> drag = f },
        onRelease = {
            val f = drag ?: return@SpotifySeekBar
            drag = null
            if (duration > 0) {
                position = (f * duration).toLong()
                SongPlayer.seekTo(position)
            }
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
    ) {
        Text(episodeClock(shown), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
        // The stock player's right-hand clock is a button: elapsed <-> remaining.
        Text(
            text = if (showRemaining) episodeClock((duration - shown).coerceAtLeast(0)) else episodeClock(shown),
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 12.sp,
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { showRemaining = !showRemaining },
        )
    }
}

/**
 * The player, when a podcast episode plays: Spotify gives it its own controls — ±15 s instead
 * of previous / next, a speed selector, a sleep timer and no shuffle or repeat. Music keeps
 * the music player ([PlayerScreen]).
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun PodcastPlayerScreen(navController: NavController) {
    val context = LocalContext.current
    val state = Graph.currentSongState
    val np by SongPlayer.nowPlaying
    val title = state.title.value
    val showName = state.singer.value.ifBlank { np.contextName }
    val cover = state.coverUri.value
    val playing = state.playingState.value
    val uri = np.uri
    val isAudiobookContext = np.contextUri.startsWith(com.music.spotui.data.local.LocalAudiobookProgress.CONTEXT_PREFIX)
    val bookId = if (isAudiobookContext) np.contextUri.removePrefix(com.music.spotui.data.local.LocalAudiobookProgress.CONTEXT_PREFIX) else ""
    val isAudiobook = isAudiobookContext ||
        uri.startsWith("spotify:chapter:") ||
        np.contextUri.startsWith("spotify:audiobook:") ||
        (com.music.spotui.di.LocalPlayer.active.value && com.music.spotui.di.LocalPlayer.current()?.isAudiobook == true)
    val activeBookId = SongPlayer.audiobookBookIdForNowPlaying().orEmpty().ifBlank { bookId }
    val isLocalSpeech = !SongPlayer.isEpisode && com.music.spotui.di.LocalPlayer.active.value
    val saved = SongPlayer.library[uri] == true
    androidx.compose.runtime.LaunchedEffect(uri, SongPlayer.canLike) {
        if (SongPlayer.canLike) SongPlayer.requestSaved(uri)
    }

    var showSpeed by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showDevices by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var addToPlaylistSong by remember { mutableStateOf<SongsModel?>(null) }
    var showChaptersAndBookmarks by remember { mutableStateOf(false) }
    var pendingBookmarkPosMs by remember { mutableStateOf<Long?>(null) }
    var sleepRemainingText by remember { mutableStateOf("") }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    LaunchedEffect(SongPlayer.sleepEndsAt.value) {
        while (SongPlayer.sleepEndsAt.value != null) {
            sleepRemainingText = when {
                SongPlayer.sleepTimerIsEndOfChapter -> context.getString(R.string.sleep_timer_end_of_chapter)
                else -> SongPlayer.sleepRemainingMs()?.let { episodeClock(it) }.orEmpty()
            }
            kotlinx.coroutines.delay(1_000)
        }
        sleepRemainingText = ""
    }

    val duration = SongPlayer.getDuration()
    val song = SongsModel(
        id = ("uri:$uri").hashCode() and 0x7fffffff,
        title = title,
        album = showName,
        singer = showName,
        coverUri = cover,
        url = uri.removePrefix("spotify:"),
        durationMs = duration.toInt(),
    )

    fun saveCurrentBookmark(posMs: Long, note: String) {
        if (activeBookId.isBlank()) return
        val currentTrack = com.music.spotui.di.LocalPlayer.current()
        val chUri = if (isAudiobookContext && currentTrack != null) {
            currentTrack.uri.toString()
        } else {
            com.music.spotui.data.preferences.PodcastPrefs.normalizedEpisodeUrl(uri)
        }
        val chTitle = currentTrack?.title?.ifBlank { title } ?: title
        com.music.spotui.data.local.LocalAudiobookProgress.addBookmark(
            bookId = activeBookId,
            chapterUri = chUri,
            chapterTitle = chTitle,
            positionMs = posMs,
            note = note,
        )
        android.widget.Toast.makeText(
            context,
            context.getString(R.string.open_audiobook_bookmark_added, episodeClock(posMs)),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }

    if (showSpeed) PodcastSpeedSheet { showSpeed = false }
    if (showSleep) SleepTimerSheet { showSleep = false }
    if (showDevices) DevicesSheet { showDevices = false }
    if (showQueue) QueueSheet(contextName = showName) { showQueue = false }
    if (showChaptersAndBookmarks && activeBookId.isNotBlank()) {
        AudiobookChaptersAndBookmarksSheet(
            bookId = activeBookId,
            spotifyContextUri = np.contextUri.takeIf { it.startsWith("spotify:audiobook:") },
            onDismiss = { showChaptersAndBookmarks = false },
        )
    }
    pendingBookmarkPosMs?.let { bmPos ->
        BookmarkNoteSheet(
            positionMs = bmPos,
            chapterTitle = title,
            onSave = { note ->
                saveCurrentBookmark(bmPos, note)
                pendingBookmarkPosMs = null
            },
            onDismiss = { pendingBookmarkPosMs = null },
        )
    }
    addToPlaylistSong?.let { target ->
        AddToPlaylistSheet(
            song = target,
            context = context,
            onDismiss = { addToPlaylistSong = null },
        )
    }
    if (showMenu) {
        if (isLocalSpeech) {
            LocalAudiobookPlayerMenuSheet(
                title = title,
                canBookmark = activeBookId.isNotBlank(),
                canOpenBook = activeBookId.isNotBlank(),
                onBookmark = { showMenu = false; pendingBookmarkPosMs = SongPlayer.getCurrentPosition() },
                onChaptersAndBookmarks = { showMenu = false; showChaptersAndBookmarks = true },
                onSpeed = { showMenu = false; showSpeed = true },
                onSleep = { showMenu = false; showSleep = true },
                onOpenBook = {
                    showMenu = false
                    openEpisodeShow(navController, np.contextUri, np.uri, showName)
                },
                onDismiss = { showMenu = false },
            )
        } else {
            val isFinished = com.music.spotui.data.preferences.PodcastPrefs.isFinished(song)
            EpisodeOptionsSheet(
                song = song,
                finished = isFinished,
                onPlay = { SongPlayer.play() },
                onMarkFinished = { played ->
                    com.music.spotui.data.preferences.PodcastPrefs.setEpisodeFinished(uri, played)
                    scope.launch {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            runCatching { Graph.api.setEpisodePlayed(uri, played) }
                        }
                    }
                },
                onAddToPlaylist = { addToPlaylistSong = song },
                onGoToQueue = {
                    com.music.spotui.ui.navigation.PlayerSheet.close()
                    navController.navigate(com.music.spotui.ui.navigation.Routes.Queue.route)
                },
                onGoToPodcast = {
                    com.music.spotui.ui.navigation.PlayerSheet.close()
                    openEpisodeShow(navController, np.contextUri, np.uri, showName)
                },
                onOpen = {
                    com.music.spotui.ui.navigation.PlayerSheet.close()
                    navController.navigate(com.music.spotui.ui.navigation.episodeRoute(uri, title))
                },
                onAddBookmark = if (activeBookId.isNotBlank()) {
                    { pendingBookmarkPosMs = SongPlayer.getCurrentPosition() }
                } else null,
                onViewBookmarks = if (activeBookId.isNotBlank()) {
                    { showChaptersAndBookmarks = true }
                } else null,
                onDismiss = { showMenu = false },
            )
        }
    }

    // The background takes the cover's colour like the music player, cross-faded on change.
    var coverColor by remember { mutableStateOf(com.music.spotui.di.Palette.cachedSecond(cover) ?: Color(0xFF3A3630)) }
    LaunchedEffect(cover) {
        if (cover.isNotBlank()) com.music.spotui.di.Palette.secondColor(context, cover)?.let { coverColor = it }
    }
    val tint by androidx.compose.animation.animateColorAsState(coverColor, androidx.compose.animation.core.tween(450), label = "cover")

    // Pulled down anywhere, the player closes, as the music player does from the top of its list.
    val pullToClose = com.music.spotui.ui.components.rememberPullToDismiss(com.music.spotui.ui.navigation.PlayerSheet.open.value) { com.music.spotui.ui.navigation.PlayerSheet.close() }
    Box(
        Modifier
            .fillMaxSize()
            .pullToDismiss(pullToClose)
            .graphicsLayer { translationY = pullToClose.offset }
            .background(Brush.verticalGradient(listOf(tint, AppBackground))),
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            // Top bar: down chevron, "playing from the podcast", the episode's own menu.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_down),
                    contentDescription = stringResource(R.string.a11y_close_player),
                    tint = Color.White,
                    modifier = Modifier.size(26.dp).clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { com.music.spotui.ui.navigation.PlayerSheet.close() },
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            openEpisodeShow(navController, np.contextUri, np.uri, showName)
                        },
                ) {
                Text(
                    stringResource(if (isAudiobook || isLocalSpeech) R.string.local_audiobook_playing_from else R.string.podcast_playing_from),
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    showName,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.titleMarquee(iterations = 3),
                )
            }
            Icon(
                Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.episode_options),
                tint = Color.White,
                modifier = Modifier.size(24.dp).pressable(0.9f) { showMenu = true },
            )
        }

        Spacer(Modifier.weight(1f))
        GlideImage(
            model = cover,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .aspectRatio(1f)
                .align(Alignment.CenterHorizontally)
                .clip(RoundedCornerShape(8.dp)),
        )
        Spacer(Modifier.weight(1f))

        // Episode title and the show it comes from.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = showName,
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        openEpisodeShow(navController, np.contextUri, np.uri, showName)
                    }.titleMarquee(iterations = 3),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (activeBookId.isNotBlank()) {
                    Icon(
                        Icons.Outlined.Bookmarks,
                        contentDescription = stringResource(R.string.open_audiobook_chapters_and_bookmarks),
                        tint = Color.White,
                        modifier = Modifier.size(24.dp).pressable(0.9f) { showChaptersAndBookmarks = true },
                    )
                    Icon(
                        Icons.Outlined.BookmarkAdd,
                        contentDescription = stringResource(R.string.open_audiobook_add_bookmark),
                        tint = AppAccent,
                        modifier = Modifier.size(26.dp).pressable(0.9f) {
                            pendingBookmarkPosMs = SongPlayer.getCurrentPosition()
                        },
                    )
                }
                if (SongPlayer.canLike) {
                    LikeButton(liked = saved, size = 26.dp) { SongPlayer.setSaved(uri, !saved) }
                }
            }
        }

        PodcastProgress(playing = playing, uri = np.uri, duration = duration)

        // Spoken-word transport: speed, -15s, play/pause, +30s (audiobooks) or +15s (podcasts), sleep timer.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).height(64.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(width = 44.dp, height = 28.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .pressable(0.92f) { showSpeed = true },
            ) {
                Text(
                    stringResource(R.string.player_speed_chip, speedLabel(SongPlayer.speed.value)),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            SkipIcon(back = true, seconds = 15)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .pressable(0.92f) {
                        if (playing) SongPlayer.pause() else SongPlayer.play()
                    },
            ) {
                com.music.spotui.ui.components.PlayPauseIcon(
                    playing = playing,
                    contentDescription = stringResource(if (playing) R.string.notif_action_pause else R.string.notif_action_play),
                    tint = Color.Black,
                    modifier = Modifier.size(30.dp),
                )
            }
            SkipIcon(back = false, seconds = if (isAudiobook) 30 else 15)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.pressable(0.9f) { showSleep = true },
            ) {
                Icon(
                    Icons.Outlined.Timer,
                    contentDescription = stringResource(R.string.player_sleep_timer),
                    tint = if (SongPlayer.sleepEndsAt.value != null) AppAccent else Color.White,
                    modifier = Modifier.size(26.dp),
                )
                if (sleepRemainingText.isNotBlank()) {
                    Text(
                        text = sleepRemainingText,
                        color = AppAccent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }

        PlayerConnectRow(
            context = context,
            title = title,
            artist = showName,
            coverUri = cover,
            onDevices = { showDevices = true },
            onQueue = { showQueue = true },
        )
        Spacer(Modifier.height(16.dp))
    }
}
}

/** ±15 s / +30 s: the circular arrow with the number inside. */
@Composable
private fun SkipIcon(back: Boolean, seconds: Int = 15) {
Box(contentAlignment = Alignment.Center, modifier = Modifier.size(40.dp).pressable(0.9f) {
    SongPlayer.skipBy(if (back) -(seconds * 1_000L) else (seconds * 1_000L))
}) {
    Icon(
        imageVector = if (back) Icons.Default.RotateLeft else Icons.Default.RotateRight,
        contentDescription = stringResource(
            when {
                back -> R.string.player_back_15
                seconds == 30 -> R.string.player_forward_30
                else -> R.string.player_forward_15
            },
        ),
        tint = Color.White,
        modifier = Modifier.size(34.dp),
    )
    Text(
        text = seconds.toString(),
        color = Color.White,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
    )
}
}

/** The show / book id carried by the played context, "" when there is none. */
internal fun episodeShowId(contextUri: String): String = when {
    contextUri.startsWith("spotify:show:") -> contextUri.removePrefix("spotify:show:")
    contextUri.startsWith("spotify:audiobook:") -> contextUri.removePrefix("spotify:audiobook:")
    contextUri.startsWith(com.music.spotui.data.local.LocalAudiobookProgress.CONTEXT_PREFIX) ->
        contextUri.removePrefix(com.music.spotui.data.local.LocalAudiobookProgress.CONTEXT_PREFIX)
    else -> ""
}

/**
 * Opens the page of the show / audiobook the playing item belongs to.
 */
internal fun openEpisodeShow(navController: androidx.navigation.NavController, contextUri: String, episodeUri: String, showName: String) {
    if (contextUri.startsWith(com.music.spotui.data.local.LocalAudiobookProgress.CONTEXT_PREFIX)) {
        val id = contextUri.removePrefix(com.music.spotui.data.local.LocalAudiobookProgress.CONTEXT_PREFIX)
        if (id.isNotBlank()) {
            val route = if (com.music.spotui.data.audiobooks.OpenAudiobookClient.isOpenBookId(id)) {
                com.music.spotui.ui.navigation.openAudiobookRoute(id)
            } else {
                com.music.spotui.ui.navigation.localAudiobookRoute(id)
            }
            navController.navigate(route)
        }
        return
    }
    val known = episodeShowId(contextUri)
    if (known.isNotBlank()) { navController.navigate(com.music.spotui.ui.navigation.showRoute(contextUri, showName)); return }
    if (!episodeUri.startsWith("spotify:episode:") && !episodeUri.startsWith("spotify:chapter:")) return
    kotlinx.coroutines.MainScope().launch {
        val show = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { app.myspoti.host.android.MyspotiRuntime.api.podcasts.episode(episodeUri).show }.getOrNull()
        } ?: return@launch
        if (show.uri.substringAfterLast(':').isBlank()) return@launch
        runCatching { navController.navigate(com.music.spotui.ui.navigation.showRoute(show.uri, show.name.ifBlank { showName })) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocalAudiobookPlayerMenuSheet(
    title: String,
    canBookmark: Boolean,
    canOpenBook: Boolean,
    onBookmark: () -> Unit,
    onChaptersAndBookmarks: () -> Unit,
    onSpeed: () -> Unit,
    onSleep: () -> Unit,
    onOpenBook: () -> Unit,
    onDismiss: () -> Unit,
) {
    com.music.spotui.ui.components.LookSheet(
        onDismissRequest = onDismiss,
        containerColor = com.music.spotui.ui.theme.tone(0xFF282828),
    ) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(
                title,
                color = com.music.spotui.ui.theme.AppText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(20.dp, 0.dp, 20.dp, 8.dp),
            )
            if (canBookmark) {
                LocalSheetOptionRow(Icons.Outlined.BookmarkAdd, stringResource(R.string.open_audiobook_add_bookmark), onClick = onBookmark)
                LocalSheetOptionRow(Icons.Outlined.Bookmarks, stringResource(R.string.open_audiobook_chapters_and_bookmarks), onClick = onChaptersAndBookmarks)
            }
            LocalSheetOptionRow(Icons.Outlined.Speed, stringResource(R.string.playback_speed), onClick = onSpeed)
            LocalSheetOptionRow(Icons.Outlined.Timer, stringResource(R.string.player_sleep_timer), onClick = onSleep)
            if (canOpenBook) {
                LocalSheetOptionRow(Icons.AutoMirrored.Outlined.MenuBook, stringResource(R.string.open_audiobook_open_page), onClick = onOpenBook)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookmarkNoteSheet(
    positionMs: Long,
    chapterTitle: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var note by remember { mutableStateOf("") }
    com.music.spotui.ui.components.LookSheet(
        onDismissRequest = onDismiss,
        containerColor = com.music.spotui.ui.theme.tone(0xFF1F1F1F),
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(
                stringResource(R.string.open_audiobook_add_bookmark),
                color = com.music.spotui.ui.theme.AppText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "$chapterTitle • ${episodeClock(positionMs)}",
                color = AppAccent,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))
            androidx.compose.material3.OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = { Text(stringResource(R.string.audiobook_bookmark_note_hint)) },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            ) {
                androidx.compose.material3.OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.audiobook_cancel), color = com.music.spotui.ui.theme.AppText)
                }
                androidx.compose.material3.Button(
                    onClick = { onSave(note) },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = AppAccent,
                        contentColor = Color.Black,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.audiobook_save_bookmark), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudiobookChaptersAndBookmarksSheet(
    bookId: String,
    spotifyContextUri: String? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val chapters = com.music.spotui.di.LocalPlayer.activeBookChapters.value
    val bookmarks = com.music.spotui.data.local.LocalAudiobookProgress.bookmarks[bookId].orEmpty()
    val queueTracks = com.music.spotui.di.LocalPlayer.trackListSnapshot()
    com.music.spotui.ui.components.LookSheet(
        onDismissRequest = onDismiss,
        containerColor = com.music.spotui.ui.theme.tone(0xFF1F1F1F),
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(
                stringResource(R.string.open_audiobook_chapters_and_bookmarks),
                color = com.music.spotui.ui.theme.AppText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(20.dp, 4.dp, 20.dp, 8.dp),
            )
            LazyColumn(modifier = Modifier.fillMaxWidth().height(360.dp)) {
                if (bookmarks.isNotEmpty()) {
                    item(key = "bm-title") {
                        Text(
                            stringResource(R.string.open_audiobook_bookmarks),
                            color = AppAccent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                        )
                    }
                    items(bookmarks, key = { "bm:${it.id}" }) { bm ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (spotifyContextUri != null || bm.chapterUri.startsWith("chapter:")) {
                                        SongPlayer.playSong(
                                            song = bm.chapterUri,
                                            context = context,
                                            contextUri = spotifyContextUri ?: bookId,
                                            positionMs = bm.positionMs,
                                        )
                                    } else {
                                        val idx = queueTracks.indexOfFirst { it.uri.toString() == bm.chapterUri }
                                        if (idx >= 0 && idx != queueTracks.indexOf(com.music.spotui.di.LocalPlayer.current())) {
                                            com.music.spotui.di.LocalPlayer.skipTo(idx)
                                        }
                                        com.music.spotui.di.LocalPlayer.seekTo(bm.positionMs)
                                    }
                                    onDismiss()
                                }
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(bm.chapterTitle.ifBlank { episodeClock(bm.positionMs) }, color = com.music.spotui.ui.theme.AppText, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val sub = if (bm.note.isNotBlank()) "${episodeClock(bm.positionMs)} • ${bm.note}" else episodeClock(bm.positionMs)
                                Text(sub, color = AppAccent, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { com.music.spotui.data.local.LocalAudiobookProgress.removeBookmark(bookId, bm.id) }) {
                                Icon(Icons.Outlined.Delete, stringResource(R.string.open_audiobook_delete_bookmark), tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                val hasTimestampChapters = chapters.isNotEmpty()
                if (hasTimestampChapters || queueTracks.size > 1) {
                    item(key = "ch-title") {
                        Text(
                            stringResource(R.string.local_audiobook_chapters_header),
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                        )
                    }
                }
                if (hasTimestampChapters) {
                    itemsIndexed(chapters, key = { idx, _ -> "ch:$idx" }) { idx, ch ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    com.music.spotui.di.LocalPlayer.jumpToChapter(ch)
                                    onDismiss()
                                }
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                        ) {
                            Text("${idx + 1}", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.width(28.dp))
                            Column(Modifier.weight(1f)) {
                                Text(ch.title, color = com.music.spotui.ui.theme.AppText, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (ch.startOffsetMs >= 0L) {
                                    Text(episodeClock(ch.startOffsetMs), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
                                }
                            }
                        }
                    }
                } else if (queueTracks.size > 1) {
                    itemsIndexed(queueTracks.toList(), key = { idx, t -> "qt:$idx:${t.id}" }) { idx, track ->
                        val active = track === com.music.spotui.di.LocalPlayer.current()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    com.music.spotui.di.LocalPlayer.skipTo(idx)
                                    onDismiss()
                                }
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                        ) {
                            Text("${idx + 1}", color = if (active) AppAccent else Color.White.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.width(28.dp))
                            Text(track.title, color = if (active) AppAccent else com.music.spotui.ui.theme.AppText, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
