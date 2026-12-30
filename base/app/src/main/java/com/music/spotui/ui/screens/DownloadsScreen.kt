package com.music.spotui.ui.screens

import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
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
import com.bumptech.glide.integration.compose.placeholder
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.offline.ArtistAvatarCache
import com.music.spotui.data.offline.OfflineDownloader
import com.music.spotui.data.offline.OfflineStatus
import com.music.spotui.data.offline.OfflineStore
import com.music.spotui.di.LocalPlayer
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.components.AddSongsToPlaylistSheet
import com.music.spotui.ui.components.CollectionExtrasReveal
import com.music.spotui.ui.components.CollectionFoldOut
import com.music.spotui.ui.components.CollectionGroup
import com.music.spotui.ui.components.CollectionGroupItem
import com.music.spotui.ui.components.CollectionSectionTabs
import com.music.spotui.ui.components.CollectionSort
import com.music.spotui.ui.components.CollectionSortButton
import com.music.spotui.ui.components.CollectionSortOrder
import com.music.spotui.ui.components.CollectionTab
import com.music.spotui.ui.components.CollectionUnfoldIn
import com.music.spotui.ui.components.CollectionViewModeToggle
import com.music.spotui.ui.components.CollectionViewPrefs
import com.music.spotui.ui.components.collectionGroupItems
import com.music.spotui.ui.components.groupCollectionByAlbum
import com.music.spotui.ui.components.groupCollectionByArtist
import com.music.spotui.ui.components.DownloadBadge
import com.music.spotui.ui.components.FindInListEmpty
import com.music.spotui.ui.components.FindInListField
import com.music.spotui.ui.components.FitText
import com.music.spotui.ui.components.LookAlertDialog
import com.music.spotui.ui.components.LookSheet
import com.music.spotui.ui.components.PlayPauseIcon
import com.music.spotui.ui.components.SongOptionsSheet
import com.music.spotui.ui.components.Motion
import com.music.spotui.ui.components.SwipeToRemove
import com.music.spotui.ui.components.animatedFilterRow
import com.music.spotui.ui.components.animatedRow
import com.music.spotui.ui.components.animatedTint
import com.music.spotui.ui.components.bottomBarsSpace
import com.music.spotui.ui.components.compareCollectionText
import com.music.spotui.ui.components.pressable
import com.music.spotui.ui.components.widePressable
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppDestructive
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.PageFade
import com.music.spotui.ui.theme.PageFill
import com.music.spotui.ui.theme.headerTint
import com.music.spotui.ui.theme.tone

/** "Downloaded": songs kept for offline listening, styled like Liked Songs. */
@OptIn(ExperimentalGlideComposeApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(navController: NavController) {
    val context = LocalContext.current
    val title = stringResource(R.string.collection_downloaded)
    var activeTab by remember { mutableStateOf(CollectionViewPrefs.tab(context, "downloads")) }
    var gridView by remember { mutableStateOf(CollectionViewPrefs.isGrid(context, "downloads")) }
    var songsSort by remember { mutableStateOf(CollectionSortOrder()) }
    var artistsSort by remember { mutableStateOf(CollectionSortOrder()) }
    var albumsSort by remember { mutableStateOf(CollectionSortOrder()) }
    var selectedGroup by remember { mutableStateOf<CollectionGroup?>(null) }
    val currentSort = when {
        selectedGroup != null -> songsSort
        activeTab == CollectionTab.ARTISTS -> artistsSort
        activeTab == CollectionTab.ALBUMS -> albumsSort
        else -> songsSort
    }
    fun setCurrentSort(next: CollectionSortOrder) {
        when {
            selectedGroup != null -> songsSort = next
            activeTab == CollectionTab.ARTISTS -> artistsSort = next
            activeTab == CollectionTab.ALBUMS -> albumsSort = next
            else -> songsSort = next
        }
    }
    androidx.activity.compose.BackHandler(enabled = selectedGroup != null) { selectedGroup = null }
    // Snapshot reads: the list follows downloads as they finish, ordered by the chosen sort.
    val tracks by remember(songsSort) {
        derivedStateOf {
            val all = OfflineStore.tracks.values.toList()
            val sorted = when (songsSort.sort) {
                CollectionSort.ADDED -> all.sortedByDescending { it.addedAt }
                CollectionSort.TITLE -> all.sortedWith { a, b -> compareCollectionText(a.title, b.title) }
                CollectionSort.ARTIST -> all.sortedWith { a, b ->
                    compareCollectionText(a.artist, b.artist).takeIf { it != 0 } ?: compareCollectionText(a.title, b.title)
                }
                CollectionSort.SIZE -> all.sortedByDescending { it.bytes }
                CollectionSort.SONG_COUNT -> all.sortedByDescending { it.addedAt }
            }
            if (songsSort.reversed) sorted.asReversed() else sorted
        }
    }
    val groupItems by remember(tracks) {
        derivedStateOf {
            tracks.map { t ->
                CollectionGroupItem(
                    trackId = t.trackId,
                    title = t.title,
                    artist = t.artist,
                    album = t.album,
                    albumId = t.albumId,
                    coverUrl = t.coverUrl,
                    localCoverPath = OfflineStore.coverFile(t)?.absolutePath,
                    bytes = t.bytes,
                    addedAt = t.addedAt,
                )
            }
        }
    }
    val artistGroups by remember(groupItems, artistsSort) {
        derivedStateOf { groupCollectionByArtist(groupItems, artistsSort) }
    }
    LaunchedEffect(Unit) { ArtistAvatarCache.seed(context) }
    LaunchedEffect(artistGroups) {
        if (artistGroups.isNotEmpty()) ArtistAvatarCache.resolveMissing(context, artistGroups.map { it.name })
    }
    val albumGroups by remember(groupItems, albumsSort) {
        derivedStateOf { groupCollectionByAlbum(groupItems, albumsSort) }
    }
    val groupTracks by remember(tracks, selectedGroup) {
        derivedStateOf {
            val grp = selectedGroup ?: return@derivedStateOf emptyList()
            val ids = grp.trackIds.toHashSet()
            tracks.filter { it.trackId in ids }
        }
    }
    // Shown by where they were downloaded from: each album or playlist downloaded as a whole is one
    // row (its songs are on its own page); songs downloaded on their own follow.
    val lists by remember(songsSort) {
        derivedStateOf {
            val grouped = com.music.spotui.data.offline.OfflineCollections.collections.values.mapNotNull { c ->
                val mine = tracks.filter { it.trackId in c.trackIds }
                if (mine.isEmpty()) null else c to mine
            }
            val sorted = when (songsSort.sort) {
                CollectionSort.ADDED -> grouped.sortedByDescending { (_, mine) -> mine.maxOf { it.addedAt } }
                CollectionSort.TITLE -> grouped.sortedWith { (a, _), (b, _) -> compareCollectionText(a.name, b.name) }
                CollectionSort.ARTIST -> grouped.sortedWith { (a, ma), (b, mb) ->
                    compareCollectionText(ma.first().artist, mb.first().artist).takeIf { it != 0 }
                        ?: compareCollectionText(a.name, b.name)
                }
                CollectionSort.SIZE -> grouped.sortedByDescending { (_, mine) -> mine.sumOf { it.bytes } }
                CollectionSort.SONG_COUNT -> grouped.sortedByDescending { (_, mine) -> mine.size }
            }
            if (songsSort.reversed) sorted.asReversed() else sorted
        }
    }
    val singles by remember {
        derivedStateOf {
            val inLists = lists.flatMapTo(HashSet()) { (_, mine) -> mine.map { it.trackId } }
            tracks.filter { it.trackId !in inLists }
        }
    }
    val waiting by remember { derivedStateOf { OfflineDownloader.requests.values.filter { !OfflineStore.isDownloaded(it.trackId) } } }
    // Only queued or running songs can be stopped; a failed one has nothing left to cancel.
    val stoppable by remember {
        derivedStateOf {
            waiting.count {
                val s = OfflineStore.status[it.trackId]
                s == OfflineStatus.Queued || s is OfflineStatus.Downloading
            }
        }
    }
    val np by SongPlayer.nowPlaying
    val playingHere = LocalPlayer.active.value && LocalPlayer.contextName == title
    var menuSong by remember { mutableStateOf<SongsModel?>(null) }
    var topMenuOpen by remember { mutableStateOf(false) }
    var addToPlaylistOpen by remember { mutableStateOf(false) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var extrasShown by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val revealPull = remember { CollectionExtrasReveal() }
    revealPull.enabled = !extrasShown && (tracks.isNotEmpty() || waiting.isNotEmpty())
    revealPull.onReveal = { extrasShown = true }
    val needle = searchQuery.trim().lowercase()
    val shownWaiting = remember(waiting, needle) {
        if (needle.isEmpty()) waiting else waiting.filter { it.title.lowercase().contains(needle) || it.artist.lowercase().contains(needle) }
    }
    val shownLists = remember(lists, needle) {
        if (needle.isEmpty()) lists else lists.filter { (c, mine) ->
            c.name.lowercase().contains(needle) || mine.any { it.title.lowercase().contains(needle) || it.artist.lowercase().contains(needle) }
        }
    }
    val shownSingles = remember(singles, needle) {
        if (needle.isEmpty()) singles else singles.filter { it.title.lowercase().contains(needle) || it.artist.lowercase().contains(needle) }
    }
    val shownArtists = remember(artistGroups, needle) {
        if (needle.isEmpty()) artistGroups else artistGroups.filter { it.name.lowercase().contains(needle) }
    }
    val shownAlbums = remember(albumGroups, needle) {
        if (needle.isEmpty()) albumGroups else albumGroups.filter {
            it.name.lowercase().contains(needle) || it.subtitle.lowercase().contains(needle)
        }
    }
    val shownGroupTracks = remember(groupTracks, needle) {
        if (needle.isEmpty()) groupTracks else groupTracks.filter {
            it.title.lowercase().contains(needle) || it.artist.lowercase().contains(needle) || it.album.lowercase().contains(needle)
        }
    }
    val activeTracks = if (selectedGroup != null) groupTracks else tracks
    val activeTitle = selectedGroup?.name ?: title
    val baseHeaderColor = Color(0xFF232B73)
    var groupHeaderColor by remember(selectedGroup?.key) { mutableStateOf(baseHeaderColor) }
    LaunchedEffect(selectedGroup?.key, selectedGroup?.localCoverPath, selectedGroup?.coverUrl, ArtistAvatarCache.urls[selectedGroup?.name?.trim()?.lowercase()]) {
        val grp = selectedGroup ?: run { groupHeaderColor = baseHeaderColor; return@LaunchedEffect }
        val isArtist = grp.key.startsWith("artist:")
        val coverSource: String? = if (isArtist) {
            ArtistAvatarCache.urls[grp.name.trim().lowercase()]?.takeIf { it.isNotBlank() }
                ?: grp.localCoverPath?.takeIf { it.isNotBlank() }
                ?: grp.coverUrl.takeIf { it.isNotBlank() }
        } else {
            grp.localCoverPath?.takeIf { it.isNotBlank() }
                ?: grp.coverUrl.takeIf { it.isNotBlank() }
        }
        if (coverSource != null) {
            val extracted = if (coverSource.startsWith("/") || coverSource.startsWith("file:")) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching {
                        val bmp = android.graphics.BitmapFactory.decodeFile(coverSource.removePrefix("file://"))
                            ?: return@runCatching null
                        val sw = androidx.palette.graphics.Palette.from(bmp).generate()
                        bmp.recycle()
                        val rgb = sw.getDarkVibrantColor(0).takeIf { it != 0 }
                            ?: sw.getVibrantColor(0).takeIf { it != 0 }
                            ?: sw.getMutedColor(0).takeIf { it != 0 }
                            ?: sw.getDominantColor(0)
                        if (rgb != 0) Color(rgb) else null
                    }.getOrNull()
                }
            } else {
                com.music.spotui.di.Palette.firstColor(context, coverSource)
            }
            groupHeaderColor = extracted ?: baseHeaderColor
        } else {
            groupHeaderColor = baseHeaderColor
        }
    }
    val activeHeaderColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (selectedGroup != null) groupHeaderColor else baseHeaderColor,
        animationSpec = androidx.compose.animation.core.tween(420),
        label = "downloadsHeaderColor",
    )
    val barAlpha = remember(listState) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f else {
                val h = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size?.toFloat() ?: return@derivedStateOf 0f
                ((listState.firstVisibleItemScrollOffset - h * 0.55f) / (h * 0.25f)).coerceIn(0f, 1f)
            }
        }
    }
    val barBgTint = headerTint(activeHeaderColor, 0.45f)

    menuSong?.let { sel ->
        SongOptionsSheet(song = sel, navController = navController, context = context, onDismiss = { menuSong = null })
    }
    if (addToPlaylistOpen) {
        AddSongsToPlaylistSheet(
            songs = tracks.map(OfflineStore::toSong),
            context = context,
            onDismiss = { addToPlaylistOpen = false },
        )
    }
    if (confirmDeleteAll) {
        LookAlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            containerColor = tone(0xFF282828),
            title = { Text(stringResource(R.string.downloads_delete_all_confirm), color = AppText) },
            text = { Text(stringResource(R.string.downloads_delete_all_detail), color = AppMuted) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteAll = false
                    OfflineDownloader.removeAll()
                }) { Text(stringResource(R.string.downloads_delete_all), color = AppDestructive) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAll = false }) {
                    Text(stringResource(R.string.cancel), color = AppText)
                }
            },
        )
    }

    if (topMenuOpen) {
        val size = Formatter.formatShortFileSize(context, OfflineStore.totalBytes())
        LookSheet(
            onDismissRequest = { topMenuOpen = false },
            containerColor = tone(0xFF1F1F1F),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    Image(
                        painterResource(R.drawable.downloads_cover),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)),
                    )
                    Column(Modifier.padding(start = 14.dp).weight(1f)) {
                        Text(title, color = AppText, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            pluralStringResource(R.plurals.local_files_count, tracks.size, tracks.size) + " · $size",
                            color = AppMuted,
                            fontSize = 13.sp,
                            maxLines = 1,
                        )
                    }
                }
                HorizontalDivider(color = AppText.copy(alpha = 0.08f), modifier = Modifier.padding(vertical = 6.dp))
                SheetActionRow(
                    icon = Icons.AutoMirrored.Outlined.QueueMusic,
                    label = stringResource(R.string.context_menu_add_to_queue),
                    tint = AppText,
                    enabled = tracks.isNotEmpty(),
                ) {
                    topMenuOpen = false
                    val app = context.applicationContext
                    SongPlayer.queueSongs(tracks.map(OfflineStore::toSong), next = false) { count ->
                        val msg = if (count == 0) app.getString(R.string.queue_list_none)
                        else app.resources.getQuantityString(R.plurals.queue_list_added, count, count)
                        Toast.makeText(app, msg, Toast.LENGTH_SHORT).show()
                    }
                }
                SheetActionRow(
                    icon = Icons.Outlined.AddCircleOutline,
                    label = stringResource(R.string.context_menu_add_to_another_playlist),
                    tint = AppText,
                    enabled = tracks.isNotEmpty(),
                ) {
                    topMenuOpen = false
                    addToPlaylistOpen = true
                }
                HorizontalDivider(color = AppText.copy(alpha = 0.08f), modifier = Modifier.padding(vertical = 6.dp))
                SheetActionRow(
                    icon = Icons.Outlined.DeleteOutline,
                    label = stringResource(R.string.downloads_delete_all),
                    tint = AppDestructive,
                ) {
                    topMenuOpen = false
                    confirmDeleteAll = true
                }
            }
        }
    }

    fun play(index: Int, shuffle: Boolean = false) {
        if (activeTracks.isEmpty()) return
        LocalPlayer.play(activeTracks.map(OfflineStore::toLocalTrack), index, shuffle = shuffle, context = activeTitle)
    }

    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    Box(Modifier.fillMaxSize().background(PageFill)) {
        androidx.compose.animation.Crossfade(
            targetState = tracks.isEmpty() && waiting.isEmpty(),
            animationSpec = if (reduce) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween(Motion.CONTENT_MS),
            label = "downloadsEmptyState",
        ) { empty ->
        if (empty) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
            ) {
                androidx.compose.foundation.Image(
                    painterResource(R.drawable.downloads_cover),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(120.dp).clip(RoundedCornerShape(4.dp)),
                )
                Text(
                    stringResource(R.string.downloads_empty_title),
                    color = AppText,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 24.dp),
                )
                Text(
                    stringResource(R.string.downloads_empty_subtitle),
                    color = AppMuted,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        } else {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize().nestedScroll(revealPull)) {
                item(key = "header") {
                    Column(
                        Modifier.fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(headerTint(activeHeaderColor, 0.25f), PageFade)))
                            .statusBarsPadding(),
                    ) {
                        Spacer(Modifier.height(64.dp))
                        Column(Modifier.padding(horizontal = 16.dp)) {
                            FitText(activeTitle, fontSize = 26.sp, minSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                            Spacer(Modifier.height(8.dp))
                            val n = activeTracks.size
                            val size = Formatter.formatShortFileSize(context, if (selectedGroup != null) activeTracks.sumOf { it.bytes } else OfflineStore.totalBytes())
                            Text(
                                pluralStringResource(R.plurals.local_files_count, n, n) + " · " + stringResource(R.string.downloads_size, size),
                                color = AppText.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                            )
                            if (selectedGroup == null) {
                                Text(
                                    stringResource(R.string.downloads_source),
                                    color = AppMuted,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                        if (selectedGroup == null) {
                            CollectionSectionTabs(
                                selected = activeTab,
                                onSelect = {
                                    activeTab = it
                                    CollectionViewPrefs.setTab(context, "downloads", it)
                                },
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp),
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 10.dp, bottom = 14.dp),
                        ) {
                            CollectionSortButton(
                                order = currentSort,
                                onOrder = ::setCurrentSort,
                                showSongCount = selectedGroup == null && activeTab != CollectionTab.SONGS,
                            )
                            CollectionViewModeToggle(
                                visible = selectedGroup == null && activeTab != CollectionTab.SONGS,
                                gridView = gridView,
                                onToggle = {
                                    val next = !gridView
                                    gridView = next
                                    CollectionViewPrefs.setGrid(context, "downloads", next)
                                },
                            )
                            Spacer(Modifier.weight(1f))
                            Icon(
                                painterResource(R.drawable.ic_player_shuffle),
                                stringResource(R.string.play_mode_item_shuffle_title),
                                tint = AppText.copy(alpha = 0.8f),
                                modifier = Modifier.size(32.dp).pressable { if (activeTracks.isNotEmpty()) play(activeTracks.indices.random(), shuffle = true) },
                            )
                            Spacer(Modifier.width(12.dp))
                            val downloadsBuffering = playingHere && SongPlayer.isBuffering && !SongPlayer.adPlaying
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(56.dp)
                                    .pressable(0.92f) {
                                        when {
                                            playingHere && (SongPlayer.isPlaying() || downloadsBuffering) -> SongPlayer.pause()
                                            playingHere -> SongPlayer.play()
                                            else -> play(0)
                                        }
                                    }
                                    .clip(CircleShape).background(AppAccent),
                            ) {
                                PlayPauseIcon(
                                    playingHere && SongPlayer.isPlaying(),
                                    stringResource(R.string.content_description_play_button),
                                    tint = Color.Black,
                                    modifier = Modifier.size(24.dp),
                                    loading = downloadsBuffering,
                                )
                            }
                        }
                    }
                }
                item(key = "find") {
                    AnimatedVisibility(
                        visible = extrasShown || searchQuery.isNotEmpty() || searchFocused,
                        enter = CollectionUnfoldIn,
                        exit = CollectionFoldOut,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                        ) {
                            FindInListField(
                                query = searchQuery,
                                onQuery = { searchQuery = it },
                                hint = stringResource(R.string.find_in_context_edit_text_playlist_hint),
                                modifier = Modifier.weight(1f),
                                onFocused = { searchFocused = it },
                            )
                        }
                    }
                }
                if (selectedGroup != null) {
                    if (shownGroupTracks.isEmpty() && searchQuery.isNotBlank()) {
                        item(key = "grp-find-empty") {
                            Box(animatedFilterRow()) {
                                FindInListEmpty(stringResource(R.string.assisted_curation_search_empty_view_no_result_title, searchQuery.trim()))
                            }
                        }
                    }
                    itemsIndexed(shownGroupTracks, key = { _, t -> "g:" + t.trackId }) { _, t ->
                        val i = groupTracks.indexOf(t).coerceAtLeast(0)
                        val current = LocalPlayer.active.value && np.uri == "spotify:track:${t.trackId}"
                        val titleColor = animatedTint(if (current) AppAccent else AppText, label = "downloadGrpTitleTint")
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = animatedFilterRow().fillMaxWidth().pressable(0.97f) { play(i) }.padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            GlideImage(
                                model = OfflineStore.coverFile(t) ?: t.coverUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                loading = placeholder(R.drawable.placeholder),
                                failure = placeholder(R.drawable.downloads_cover),
                                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)),
                            )
                            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                Text(t.title, color = titleColor, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    DownloadBadge(OfflineStatus.Done, size = 14.dp)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        listOfNotNull(
                                            t.artist.takeIf { it.isNotBlank() },
                                            Formatter.formatShortFileSize(context, t.bytes).takeIf { t.bytes > 0 },
                                        ).joinToString(" · "),
                                        color = AppMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Icon(
                                Icons.Default.MoreVert, stringResource(R.string.content_description_context_menu),
                                tint = AppText.copy(alpha = 0.7f),
                                modifier = Modifier.size(24.dp).pressable(0.96f) { menuSong = OfflineStore.toSong(t) },
                            )
                        }
                    }
                } else if (activeTab == CollectionTab.ARTISTS) {
                    if (shownArtists.isEmpty()) {
                        item(key = "artists-empty") {
                            if (searchQuery.isNotBlank()) FindInListEmpty(stringResource(R.string.assisted_curation_search_empty_view_no_result_title, searchQuery.trim()))
                            else Text(stringResource(R.string.downloads_empty_section), color = AppMuted, fontSize = 14.sp, modifier = Modifier.padding(24.dp))
                        }
                    } else {
                        collectionGroupItems(
                            shownArtists,
                            circular = true,
                            gridView = gridView,
                            fallbackRes = R.drawable.downloads_cover,
                            avatarUrls = ArtistAvatarCache.urls,
                        ) { selectedGroup = it }
                    }
                } else if (activeTab == CollectionTab.ALBUMS) {
                    if (shownAlbums.isEmpty()) {
                        item(key = "albums-empty") {
                            if (searchQuery.isNotBlank()) FindInListEmpty(stringResource(R.string.assisted_curation_search_empty_view_no_result_title, searchQuery.trim()))
                            else Text(stringResource(R.string.downloads_empty_section), color = AppMuted, fontSize = 14.sp, modifier = Modifier.padding(24.dp))
                        }
                    } else {
                        collectionGroupItems(shownAlbums, circular = false, gridView = gridView, fallbackRes = R.drawable.downloads_cover) { selectedGroup = it }
                    }
                } else {
                if (searchQuery.isNotBlank() && shownWaiting.isEmpty() && shownLists.isEmpty() && shownSingles.isEmpty()) {
                    item(key = "find-empty") {
                        Box(animatedFilterRow()) {
                            FindInListEmpty(stringResource(R.string.assisted_curation_search_empty_view_no_result_title, searchQuery.trim()))
                        }
                    }
                }
                // No extension gives download files: say it where downloads would fail.
                if (!com.music.spotui.extensions.Extensions.hasDownloadSource()) item(key = "source") {
                    Text(
                        stringResource(R.string.downloads_need_source),
                        color = AppText,
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        modifier = animatedFilterRow().padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp)).background(tone(0xFF2A2A2A))
                            .pressable(0.98f) { navController.navigate(com.music.spotui.ui.navigation.Routes.Extensions.route) }
                            .padding(14.dp),
                    )
                }
                // One tap empties the queue; the songs already downloaded stay untouched.
                if (stoppable > 0) item(key = "stop_all") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = animatedFilterRow().fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                            .clip(RoundedCornerShape(6.dp)).background(tone(0xFF2A2A2A))
                            .pressable(0.98f) { OfflineDownloader.stopAll() }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.downloads_stop_all_title), color = AppText, fontSize = 14.sp)
                            Text(stringResource(R.string.downloads_stop_all_detail), color = AppMuted, fontSize = 12.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Icon(
                            Icons.Default.Close,
                            stringResource(R.string.downloads_stop_all_title),
                            tint = AppText.copy(alpha = 0.7f),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                // Songs still on their way (or that could not be downloaded).
                items(shownWaiting, key = { "w:" + it.trackId }) { r ->
                    val status = OfflineStore.status[r.trackId]
                    val problem = status == OfflineStatus.Failed || status == OfflineStatus.Unavailable
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = animatedFilterRow().fillMaxWidth()
                            .pressable(0.97f) { if (status == OfflineStatus.Failed) OfflineDownloader.retry(r.trackId) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        GlideImage(
                            model = r.coverUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            loading = placeholder(R.drawable.placeholder),
                            failure = placeholder(R.drawable.placeholder),
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)),
                        )
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(r.title, color = AppText.copy(alpha = 0.6f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val line = when (status) {
                                OfflineStatus.Unavailable -> stringResource(R.string.download_unavailable)
                                OfflineStatus.Failed -> (OfflineStore.notAnswering[r.trackId]?.let { stringResource(R.string.download_source_not_answering, it) }
                                    ?: stringResource(R.string.download_badge_error_content_description)) + " · " + stringResource(R.string.download_retry)
                                else -> stringResource(R.string.download_notification_downloading)
                            }
                            Text(line, color = if (problem) AppDestructive else AppMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        DownloadBadge(status, size = 20.dp)
                        Spacer(Modifier.width(16.dp))
                        Icon(
                            Icons.Default.Close,
                            stringResource(R.string.download_cancel),
                            tint = AppText.copy(alpha = 0.7f),
                            modifier = Modifier.size(24.dp).pressable(0.96f) { OfflineDownloader.cancel(r.trackId) },
                        )
                    }
                }
                if (shownLists.isNotEmpty()) item(key = "lists_title") { SectionTitle(stringResource(R.string.downloads_lists)) }
                items(shownLists, key = { "l:" + it.first.uri }) { (c, mine) ->
                    val kind = when (c.type) {
                        "album" -> stringResource(R.string.downloads_kind_album)
                        "liked" -> stringResource(R.string.downloads_kind_liked)
                        else -> stringResource(R.string.downloads_kind_playlist)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = animatedFilterRow().fillMaxWidth().pressable(0.97f) {
                            val id = c.uri.substringAfterLast(":")
                            navController.navigate(when (c.type) {
                                "album" -> com.music.spotui.ui.navigation.albumRoute(c.name, mine.first().artist, id)
                                "liked" -> com.music.spotui.ui.navigation.Routes.Liked.route
                                else -> com.music.spotui.ui.navigation.playlistRoute(id, c.name)
                            })
                        }.padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        val first = mine.first()
                        GlideImage(
                            model = if (c.type == "album") OfflineStore.coverFile(first) ?: first.coverUrl else first.coverUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            loading = placeholder(R.drawable.placeholder),
                            failure = placeholder(R.drawable.downloads_cover),
                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(4.dp)),
                        )
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(c.name, color = AppText, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                DownloadBadge(OfflineStatus.Done, size = 14.dp)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    kind + " · " + pluralStringResource(R.plurals.local_files_count, mine.size, mine.size),
                                    color = AppMuted,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                if (shownLists.isNotEmpty() && shownSingles.isNotEmpty()) item(key = "singles_title") { SectionTitle(stringResource(R.string.downloads_singles)) }
                itemsIndexed(shownSingles, key = { _, t -> t.trackId }) { _, t ->
                    val i = tracks.indexOf(t).coerceAtLeast(0)
                    val current = LocalPlayer.active.value && np.uri == "spotify:track:${t.trackId}"
                    val titleColor = animatedTint(if (current) AppAccent else AppText, label = "downloadTitleTint")
                    Box(animatedFilterRow()) {
                    SwipeToRemove(t.trackId, onRemove = {
                        val gone = com.music.spotui.data.offline.OfflineCollections.removeSong(t.trackId)
                        Toast.makeText(
                            context,
                            if (gone) context.getString(R.string.toast_undownload) else com.music.spotui.data.offline.OfflineCollections.keptMessage(context, t.trackId),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().pressable(0.97f) { play(i) }.padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            GlideImage(
                                model = OfflineStore.coverFile(t) ?: t.coverUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                loading = placeholder(R.drawable.placeholder),
                                failure = placeholder(R.drawable.downloads_cover),
                                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)),
                            )
                            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                Text(
                                    t.title,
                                    color = titleColor,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    DownloadBadge(OfflineStatus.Done, size = 14.dp)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        listOfNotNull(
                                            t.artist.takeIf { it.isNotBlank() },
                                            Formatter.formatShortFileSize(context, t.bytes).takeIf { t.bytes > 0 },
                                        ).joinToString(" · "),
                                        color = AppMuted,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Icon(
                                Icons.Default.MoreVert,
                                stringResource(R.string.content_description_context_menu),
                                tint = AppText.copy(alpha = 0.7f),
                                modifier = Modifier.size(24.dp).pressable(0.96f) { menuSong = OfflineStore.toSong(t) },
                            )
                        }
                    }
                    }
                }
                }
                item(key = "bottom-space") { Spacer(Modifier.height(bottomBarsSpace())) }
            }
        }
        }
        // Top bar: translucent back + 3-dot buttons over the header, solidifying cleanly on scroll.
        val hasContent = tracks.isNotEmpty() || waiting.isNotEmpty()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = hasContent,
                enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(Motion.FADE_MS)),
                exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(Motion.FADE_MS)),
                modifier = Modifier.matchParentSize(),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = barAlpha.value }
                        .background(barBgTint),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 8.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 8.dp).widePressable {
                        if (selectedGroup != null) selectedGroup = null else navController.navigateUp()
                    }
                        .size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f * (1f - barAlpha.value))),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.accessibility_navigate_back), tint = AppText)
                }
                if (hasContent) {
                    Text(
                        activeTitle,
                        color = AppText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f).graphicsLayer { alpha = barAlpha.value },
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 8.dp).widePressable { topMenuOpen = true }
                            .size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f * (1f - barAlpha.value))),
                    ) {
                        Icon(Icons.Default.MoreVert, stringResource(R.string.content_description_context_menu), tint = AppText)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        color = AppText,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}
