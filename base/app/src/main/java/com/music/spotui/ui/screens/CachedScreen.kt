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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.music.spotui.data.AppStorage
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.offline.ArtistAvatarCache
import com.music.spotui.data.offline.CachedSongsStore
import com.music.spotui.data.offline.CachedTrack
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
import com.music.spotui.ui.components.GlyphSwap
import com.music.spotui.ui.components.Motion
import com.music.spotui.ui.components.SkeletonList
import com.music.spotui.ui.components.SwipeToRemove
import com.music.spotui.ui.components.animatedFilterRow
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Cached": songs streamed or prefetched into the media cache, styled like Liked Songs. */
@OptIn(ExperimentalGlideComposeApi::class, ExperimentalMaterial3Api::class)
@Composable
fun CachedScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.collection_cached)
    val version = CachedSongsStore.version
    val rawTracks by produceState<List<CachedTrack>?>(initialValue = null, version) {
        value = withContext(Dispatchers.IO) { CachedSongsStore.snapshot(context) }
    }
    var activeTab by remember { mutableStateOf(CollectionViewPrefs.tab(context, "cached")) }
    var gridView by remember { mutableStateOf(CollectionViewPrefs.isGrid(context, "cached")) }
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
    val tracks = remember(rawTracks, songsSort) {
        val all = rawTracks.orEmpty()
        val sorted = when (songsSort.sort) {
            CollectionSort.ADDED -> all.sortedByDescending { it.cachedAt }
            CollectionSort.TITLE -> all.sortedWith { a, b -> compareCollectionText(a.title, b.title) }
            CollectionSort.ARTIST -> all.sortedWith { a, b ->
                compareCollectionText(a.artist, b.artist).takeIf { it != 0 } ?: compareCollectionText(a.title, b.title)
            }
            CollectionSort.SIZE -> all.sortedByDescending { it.cachedBytes }
            CollectionSort.SONG_COUNT -> all.sortedByDescending { it.cachedAt }
        }
        if (songsSort.reversed) sorted.asReversed() else sorted
    }
    val groupItems = remember(tracks) {
        tracks.map { t ->
            CollectionGroupItem(
                trackId = t.trackId,
                title = t.title,
                artist = t.artist,
                album = t.album,
                coverUrl = t.coverUrl,
                bytes = t.cachedBytes,
                addedAt = t.cachedAt,
            )
        }
    }
    val artistGroups = remember(groupItems, artistsSort) { groupCollectionByArtist(groupItems, artistsSort) }
    LaunchedEffect(Unit) { ArtistAvatarCache.seed(context) }
    LaunchedEffect(artistGroups) {
        if (artistGroups.isNotEmpty()) ArtistAvatarCache.resolveMissing(context, artistGroups.map { it.name })
    }
    val albumGroups = remember(groupItems, albumsSort) { groupCollectionByAlbum(groupItems, albumsSort) }
    val groupTracks = remember(tracks, selectedGroup) {
        val grp = selectedGroup ?: return@remember emptyList()
        val ids = grp.trackIds.toHashSet()
        tracks.filter { it.trackId in ids }
    }
    val np by SongPlayer.nowPlaying
    val playingHere = LocalPlayer.active.value && LocalPlayer.contextName == (selectedGroup?.name ?: title)
    var menuCached by remember { mutableStateOf<CachedTrack?>(null) }
    var topMenuOpen by remember { mutableStateOf(false) }
    var addToPlaylistOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var extrasShown by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val revealPull = remember { CollectionExtrasReveal() }
    revealPull.enabled = !extrasShown && tracks.isNotEmpty()
    revealPull.onReveal = { extrasShown = true }
    val needle = searchQuery.trim().lowercase()
    val activeTracks = if (selectedGroup != null) groupTracks else tracks
    val activeTitle = selectedGroup?.name ?: title
    val baseHeaderColor = Color(0xFF154E5A)
    var groupHeaderColor by remember(selectedGroup?.key) { mutableStateOf(baseHeaderColor) }
    LaunchedEffect(selectedGroup?.key, selectedGroup?.coverUrl, ArtistAvatarCache.urls[selectedGroup?.name?.trim()?.lowercase()]) {
        val grp = selectedGroup ?: run { groupHeaderColor = baseHeaderColor; return@LaunchedEffect }
        val isArtist = grp.key.startsWith("artist:")
        val coverSource: String? = if (isArtist) {
            ArtistAvatarCache.urls[grp.name.trim().lowercase()]?.takeIf { it.isNotBlank() }
                ?: grp.coverUrl.takeIf { it.isNotBlank() }
        } else {
            grp.coverUrl.takeIf { it.isNotBlank() }
        }
        groupHeaderColor = if (coverSource != null) {
            com.music.spotui.di.Palette.firstColor(context, coverSource)
        } else baseHeaderColor
    }
    val activeHeaderColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (selectedGroup != null) groupHeaderColor else baseHeaderColor,
        animationSpec = androidx.compose.animation.core.tween(420),
        label = "cachedHeaderColor",
    )
    val shownTracks = remember(activeTracks, needle) {
        if (needle.isEmpty()) activeTracks else activeTracks.filter {
            it.title.lowercase().contains(needle) || it.artist.lowercase().contains(needle) || it.album.lowercase().contains(needle)
        }
    }
    val shownArtists = remember(artistGroups, needle) {
        if (needle.isEmpty()) artistGroups else artistGroups.filter { it.name.lowercase().contains(needle) }
    }
    val shownAlbums = remember(albumGroups, needle) {
        if (needle.isEmpty()) albumGroups else albumGroups.filter {
            it.name.lowercase().contains(needle) || it.subtitle.lowercase().contains(needle)
        }
    }
    val totalBytes = remember(activeTracks) { activeTracks.sumOf { it.cachedBytes } }
    val barAlpha = remember(listState) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f else {
                val h = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size?.toFloat() ?: return@derivedStateOf 0f
                ((listState.firstVisibleItemScrollOffset - h * 0.55f) / (h * 0.25f)).coerceIn(0f, 1f)
            }
        }
    }
    val barBgTint = headerTint(activeHeaderColor, 0.45f)

    menuCached?.let { sel ->
        val selSong = CachedSongsStore.toSong(sel)
        val completeAction: (() -> Unit)? = if (!sel.isComplete) {
            {
                Toast.makeText(context, context.getString(R.string.cached_complete_started), Toast.LENGTH_SHORT).show()
                scope.launch(Dispatchers.IO) {
                    val ok = com.music.spotui.data.offline.ExtStreamCache.completeCache(context, selSong)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            context,
                            context.getString(if (ok) R.string.cached_complete_done else R.string.cached_complete_failed),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
        } else null
        SongOptionsSheet(
            song = selSong,
            navController = navController,
            context = context,
            onDismiss = { menuCached = null },
            onCompleteCache = completeAction,
        )
    }
    if (addToPlaylistOpen) {
        AddSongsToPlaylistSheet(
            songs = tracks.map(CachedSongsStore::toSong),
            context = context,
            onDismiss = { addToPlaylistOpen = false },
        )
    }
    if (confirmClear) {
        val size = Formatter.formatShortFileSize(context, totalBytes)
        LookAlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = tone(0xFF282828),
            title = { Text(stringResource(R.string.cached_clear_dialog_title), color = AppText) },
            text = { Text(stringResource(R.string.settings_storage_clear_cache_detail, size), color = AppMuted) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    scope.launch {
                        AppStorage.clearCaches(context)
                        Toast.makeText(context, context.getString(R.string.settings_storage_cleared), Toast.LENGTH_SHORT).show()
                    }
                }) { Text(stringResource(R.string.settings_storage_clear_cache), color = AppDestructive) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(stringResource(R.string.cancel), color = AppText)
                }
            },
        )
    }

    if (topMenuOpen) {
        val size = Formatter.formatShortFileSize(context, totalBytes)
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
                        painterResource(R.drawable.cached_cover),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)),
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
                    icon = null,
                    iconRes = R.drawable.ic_download,
                    label = stringResource(R.string.cached_download_all),
                    tint = AppText,
                ) {
                    topMenuOpen = false
                    val pendingSongs = tracks.filterNot { OfflineStore.isDownloaded(it.trackId) }.map(CachedSongsStore::toSong)
                    if (pendingSongs.isNotEmpty()) {
                        OfflineDownloader.enqueueCached(pendingSongs)
                        Toast.makeText(context, context.getString(R.string.cached_download_all_started, pendingSongs.size), Toast.LENGTH_SHORT).show()
                    }
                }
                SheetActionRow(
                    icon = Icons.AutoMirrored.Outlined.QueueMusic,
                    label = stringResource(R.string.context_menu_add_to_queue),
                    tint = AppText,
                ) {
                    topMenuOpen = false
                    val app = context.applicationContext
                    SongPlayer.queueSongs(tracks.map(CachedSongsStore::toSong), next = false) { count ->
                        val msg = if (count == 0) app.getString(R.string.queue_list_none)
                        else app.resources.getQuantityString(R.plurals.queue_list_added, count, count)
                        Toast.makeText(app, msg, Toast.LENGTH_SHORT).show()
                    }
                }
                SheetActionRow(
                    icon = Icons.Outlined.AddCircleOutline,
                    label = stringResource(R.string.context_menu_add_to_another_playlist),
                    tint = AppText,
                ) {
                    topMenuOpen = false
                    addToPlaylistOpen = true
                }
                HorizontalDivider(color = AppText.copy(alpha = 0.08f), modifier = Modifier.padding(vertical = 6.dp))
                SheetActionRow(
                    icon = Icons.Outlined.DeleteOutline,
                    label = stringResource(R.string.settings_storage_clear_cache),
                    tint = AppDestructive,
                ) {
                    topMenuOpen = false
                    confirmClear = true
                }
            }
        }
    }

    fun play(index: Int, shuffle: Boolean = false) {
        if (activeTracks.isEmpty()) return
        LocalPlayer.play(activeTracks.map(CachedSongsStore::toLocalTrack), index, shuffle = shuffle, context = activeTitle)
    }

    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    Box(Modifier.fillMaxSize().background(PageFill)) {
        val cachedState = when {
            rawTracks == null -> 0
            tracks.isEmpty() -> 1
            else -> 2
        }
        androidx.compose.animation.Crossfade(
            targetState = cachedState,
            animationSpec = if (reduce) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween(Motion.CONTENT_MS),
            label = "cachedScreenState",
        ) { view ->
        when (view) {
            0 -> Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = 64.dp)) { SkeletonList(count = 8) }
            1 -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
            ) {
                androidx.compose.foundation.Image(
                    painterResource(R.drawable.cached_cover),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(120.dp).clip(RoundedCornerShape(6.dp)),
                )
                Text(
                    stringResource(R.string.cached_empty_title),
                    color = AppText,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 24.dp),
                )
                Text(
                    stringResource(R.string.cached_empty_subtitle),
                    color = AppMuted,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            else -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize().nestedScroll(revealPull)) {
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
                            val size = Formatter.formatShortFileSize(context, totalBytes)
                            val effectiveMb = AppStorage.effectiveMediaCacheMb()
                            val limit = if (effectiveMb >= 1024) {
                                stringResource(R.string.settings_storage_gb, effectiveMb / 1024)
                            } else {
                                stringResource(R.string.settings_storage_mb, effectiveMb)
                            }
                            Text(
                                if (selectedGroup == null) pluralStringResource(R.plurals.local_files_count, activeTracks.size, activeTracks.size) + " · $size / $limit"
                                else pluralStringResource(R.plurals.local_files_count, activeTracks.size, activeTracks.size) + " · $size",
                                color = AppText.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                            )
                            if (selectedGroup == null) {
                                Text(
                                    stringResource(R.string.cached_subtitle),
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
                                    CollectionViewPrefs.setTab(context, "cached", it)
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
                                    CollectionViewPrefs.setGrid(context, "cached", next)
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
                            val buffering = playingHere && SongPlayer.isBuffering && !SongPlayer.adPlaying
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(56.dp)
                                    .pressable(0.92f) {
                                        when {
                                            playingHere && (SongPlayer.isPlaying() || buffering) -> SongPlayer.pause()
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
                                    loading = buffering,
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
                if (selectedGroup == null && activeTab == CollectionTab.ARTISTS) {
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
                            fallbackRes = R.drawable.cached_cover,
                            avatarUrls = ArtistAvatarCache.urls,
                        ) { selectedGroup = it }
                    }
                } else if (selectedGroup == null && activeTab == CollectionTab.ALBUMS) {
                    if (shownAlbums.isEmpty()) {
                        item(key = "albums-empty") {
                            if (searchQuery.isNotBlank()) FindInListEmpty(stringResource(R.string.assisted_curation_search_empty_view_no_result_title, searchQuery.trim()))
                            else Text(stringResource(R.string.downloads_empty_section), color = AppMuted, fontSize = 14.sp, modifier = Modifier.padding(24.dp))
                        }
                    } else {
                        collectionGroupItems(shownAlbums, circular = false, gridView = gridView, fallbackRes = R.drawable.cached_cover) { selectedGroup = it }
                    }
                } else {
                if (shownTracks.isEmpty() && searchQuery.isNotBlank()) {
                    item(key = "find-empty") {
                        Box(animatedFilterRow()) {
                            FindInListEmpty(stringResource(R.string.assisted_curation_search_empty_view_no_result_title, searchQuery.trim()))
                        }
                    }
                }
                itemsIndexed(shownTracks, key = { _, t -> t.trackId }) { _, t ->
                    val realIdx = activeTracks.indexOf(t).coerceAtLeast(0)
                    val current = LocalPlayer.active.value && np.uri == "spotify:track:${t.trackId}"
                    val titleColor = animatedTint(if (current) AppAccent else AppText, label = "cachedTitleTint")
                    val partialTag = stringResource(R.string.cached_partial_tag)
                    Box(animatedFilterRow()) {
                    SwipeToRemove(
                        t.trackId,
                        onRemove = {
                            scope.launch(Dispatchers.IO) { CachedSongsStore.remove(context, t.trackId) }
                        },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                                .pressable(0.97f) { play(realIdx) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            GlideImage(
                                model = t.coverUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                loading = placeholder(R.drawable.placeholder),
                                failure = placeholder(R.drawable.cached_cover),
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
                                Text(
                                    listOfNotNull(
                                        t.artist.takeIf { it.isNotBlank() },
                                        Formatter.formatShortFileSize(context, t.cachedBytes).takeIf { t.cachedBytes > 0 },
                                        partialTag.takeIf { !t.isComplete },
                                    ).joinToString(" · "),
                                    color = AppMuted,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            val dlStatus = OfflineStore.status[t.trackId]
                            val downloaded = OfflineStore.isDownloaded(t.trackId)
                            GlyphSwap(target = downloaded || dlStatus != null, modifier = Modifier.padding(end = 12.dp)) { hasBadge ->
                                if (hasBadge) {
                                    DownloadBadge(if (downloaded) OfflineStatus.Done else dlStatus, size = 20.dp)
                                } else {
                                    Icon(
                                        painter = androidx.compose.ui.res.painterResource(R.drawable.ic_download),
                                        contentDescription = stringResource(R.string.cached_download_action),
                                        tint = AppText.copy(alpha = 0.72f),
                                        modifier = Modifier
                                            .size(22.dp)
                                            .pressable(0.92f) {
                                                OfflineDownloader.enqueueCached(listOf(CachedSongsStore.toSong(t)))
                                                Toast.makeText(context, context.getString(R.string.cached_download_started), Toast.LENGTH_SHORT).show()
                                            },
                                    )
                                }
                            }
                            Icon(
                                Icons.Default.MoreVert,
                                stringResource(R.string.content_description_context_menu),
                                tint = AppText.copy(alpha = 0.7f),
                                modifier = Modifier.size(24.dp).pressable(0.96f) { menuCached = t },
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
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = tracks.isNotEmpty(),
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
                if (tracks.isNotEmpty()) {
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
internal fun SheetActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    label: String,
    tint: Color,
    enabled: Boolean = true,
    iconRes: Int = 0,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .let { if (enabled) it.pressable(0.98f, onClick = onClick) else it }
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        val iconTint = if (enabled) tint else AppMuted
        if (iconRes != 0) Icon(androidx.compose.ui.res.painterResource(iconRes), contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
        else if (icon != null) Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Text(
            label,
            color = if (enabled) tint else AppMuted,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
