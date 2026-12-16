package com.music.spotui.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavController
import app.myspoti.engine.R
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.integration.compose.placeholder
import com.music.spotui.data.local.LocalAlbum
import com.music.spotui.data.local.LocalArtist
import com.music.spotui.data.local.LocalAudiobook
import com.music.spotui.data.local.LocalAudiobookProgress
import com.music.spotui.data.local.LocalDeviceFolder
import com.music.spotui.data.local.LocalFolderCategory
import com.music.spotui.data.local.LocalFolderEntry
import com.music.spotui.data.local.LocalFolders
import com.music.spotui.data.local.LocalLibrary
import com.music.spotui.data.local.LocalMusic
import com.music.spotui.data.local.LocalPlaylist
import com.music.spotui.data.local.LocalPlaylistFolder
import com.music.spotui.data.local.LocalPlaylists
import com.music.spotui.data.local.LocalTrack
import com.music.spotui.di.LocalPlayer
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.components.FindInListEmpty
import com.music.spotui.ui.components.FindInListField
import com.music.spotui.ui.components.LookSheet
import com.music.spotui.ui.components.PlayPauseIcon
import com.music.spotui.ui.components.bottomBarsSpace
import com.music.spotui.ui.components.matchesFind
import com.music.spotui.ui.components.pressable
import com.music.spotui.ui.navigation.localAlbumRoute
import com.music.spotui.ui.navigation.localArtistRoute
import com.music.spotui.ui.navigation.localAudiobookRoute
import com.music.spotui.ui.navigation.localDeviceFolderRoute
import com.music.spotui.ui.navigation.localPlaylistFolderRoute
import com.music.spotui.ui.navigation.localPlaylistRoute
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppBackground
import com.music.spotui.ui.theme.AppDestructive
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.PageFade
import com.music.spotui.ui.theme.PageFill
import com.music.spotui.ui.theme.headerTint
import com.music.spotui.ui.theme.tone
import kotlinx.coroutines.launch

enum class LocalFilesTab {
    SONGS,
    ARTISTS,
    ALBUMS,
    PLAYLIST_FOLDERS,
    AUDIOBOOKS,
}

/** "Local Files": the device's own audio files, folders, playlists, and audiobooks, played by [LocalPlayer]. */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun LocalFilesScreen(navController: NavController) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(LocalMusic.hasPermission(context)) }
    var askedOnce by remember { mutableStateOf(false) }
    var tracks by remember { mutableStateOf<List<LocalTrack>?>(null) }
    var find by remember { mutableStateOf("") }
    var activeTab by rememberSaveable { mutableStateOf(LocalFilesTab.SONGS) }
    val hasSafFolders = remember { mutableStateOf(LocalFolders.safFolders(context).isNotEmpty()) }
    val hasOpenAudiobooks = remember { mutableStateOf(com.music.spotui.data.audiobooks.OpenAudiobookStore.savedBooks(context).isNotEmpty()) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok; askedOnce = true
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        granted = LocalMusic.hasPermission(context)
        hasSafFolders.value = LocalFolders.safFolders(context).isNotEmpty()
        hasOpenAudiobooks.value = com.music.spotui.data.audiobooks.OpenAudiobookStore.savedBooks(context).isNotEmpty()
    }
    LaunchedEffect(granted, hasSafFolders.value, hasOpenAudiobooks.value) {
        if (granted || hasSafFolders.value || hasOpenAudiobooks.value) {
            tracks = LocalMusic.tracks(context, refresh = true)
        }
    }

    val np by SongPlayer.nowPlaying
    val playingLocal = LocalPlayer.active.value
    var adding by remember { mutableStateOf<LocalTrack?>(null) }
    adding?.let { t -> AddLocalToPlaylistSheet(t, onDismiss = { adding = null }) }

    var choosingFolders by remember { mutableStateOf(false) }
    var creatingPlaylistFolder by remember { mutableStateOf(false) }
    var creatingPlaylist by remember { mutableStateOf(false) }
    var editingFolder by remember { mutableStateOf<LocalPlaylistFolder?>(null) }
    var renamingFolder by remember { mutableStateOf<LocalPlaylistFolder?>(null) }
    var editingPlaylist by remember { mutableStateOf<LocalPlaylist?>(null) }
    var renamingPlaylist by remember { mutableStateOf<LocalPlaylist?>(null) }
    var movingPlaylist by remember { mutableStateOf<LocalPlaylist?>(null) }

    val scope = rememberCoroutineScope()
    if (choosingFolders) LocalFoldersSheet(
        onChanged = {
            hasSafFolders.value = LocalFolders.safFolders(context).isNotEmpty()
            scope.launch { tracks = LocalMusic.tracks(context, refresh = true) }
        },
        onDismiss = { choosingFolders = false },
    )
    if (creatingPlaylistFolder) NameDialog(
        title = stringResource(R.string.local_new_folder),
        initial = stringResource(R.string.create_folder_name_suggested_folder_name),
        confirm = stringResource(R.string.create_playlist_create_button),
        onDismiss = { creatingPlaylistFolder = false },
    ) { name ->
        creatingPlaylistFolder = false
        LocalPlaylists.createFolder(name)
    }
    if (creatingPlaylist) NameDialog(
        title = stringResource(R.string.local_playlist_new),
        initial = context.getString(R.string.my_playlist),
        confirm = stringResource(R.string.create_playlist_create_button),
        onDismiss = { creatingPlaylist = false },
    ) { name ->
        creatingPlaylist = false
        val p = LocalPlaylists.create(name)
        navController.navigate(localPlaylistRoute(p.id))
    }

    editingFolder?.let { folder ->
        LocalPlaylistFolderMenuSheet(
            folder = folder,
            onRename = { editingFolder = null; renamingFolder = folder },
            onDelete = { editingFolder = null; LocalPlaylists.deleteFolder(folder.id) },
            onDismiss = { editingFolder = null },
        )
    }
    renamingFolder?.let { folder ->
        NameDialog(
            title = stringResource(R.string.context_menu_rename_folder),
            initial = folder.name,
            confirm = stringResource(R.string.local_rename),
            onDismiss = { renamingFolder = null },
        ) { newName ->
            renamingFolder = null
            LocalPlaylists.renameFolder(folder.id, newName)
        }
    }
    editingPlaylist?.let { playlist ->
        LocalPlaylistMenuSheet(
            playlist = playlist,
            onRename = { editingPlaylist = null; renamingPlaylist = playlist },
            onMove = { editingPlaylist = null; movingPlaylist = playlist },
            onDelete = { editingPlaylist = null; LocalPlaylists.delete(playlist.id) },
            onDismiss = { editingPlaylist = null },
        )
    }
    renamingPlaylist?.let { playlist ->
        NameDialog(
            title = stringResource(R.string.local_rename),
            initial = playlist.name,
            confirm = stringResource(R.string.local_rename),
            onDismiss = { renamingPlaylist = null },
        ) { newName ->
            renamingPlaylist = null
            LocalPlaylists.rename(playlist.id, newName)
        }
    }
    movingPlaylist?.let { playlist ->
        MoveLocalPlaylistSheet(
            playlist = playlist,
            onDismiss = { movingPlaylist = null },
        )
    }

    val unknownArtist = stringResource(R.string.local_unknown_artist)
    val unknownAlbum = stringResource(R.string.local_unknown_album)
    val unknownAuthor = stringResource(R.string.local_unknown_author)

    val allTracks = tracks.orEmpty()
    val songs = remember(allTracks) { LocalLibrary.songs(allTracks) }
    val artists = remember(songs, unknownArtist, unknownAlbum) { LocalLibrary.groupArtists(songs, unknownArtist, unknownAlbum) }
    val albums = remember(songs, unknownAlbum, unknownArtist) { LocalLibrary.groupAlbums(songs, unknownAlbum, unknownArtist) }
    val deviceFolders = remember(songs) { LocalLibrary.groupFolders(songs) }
    val audiobooks = remember(allTracks, unknownAuthor) { LocalLibrary.groupAudiobooks(allTracks, unknownAuthor) }
    val playlistFolders = LocalPlaylists.folderList()
    val rootPlaylists = LocalPlaylists.playlistsInFolder(null)

    Box(Modifier.fillMaxSize().background(PageFill)) {
        when {
            !granted && !hasSafFolders.value && !hasOpenAudiobooks.value -> EmptyState(
                title = stringResource(R.string.local_files_empty_section_title),
                subtitle = stringResource(R.string.local_files_empty_section_subtitle),
                button = stringResource(if (askedOnce) R.string.local_files_empty_section_button_go_to_settings else R.string.local_files_empty_section_dialog_permission_rationale_accept),
            ) {
                if (askedOnce) context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                else launcher.launch(LocalMusic.permission)
            }
            tracks?.isEmpty() == true && playlistFolders.isEmpty() && rootPlaylists.isEmpty() -> EmptyState(
                title = stringResource(R.string.local_files_empty_section_no_files_title),
                subtitle = stringResource(R.string.local_files_none_subtitle),
                button = stringResource(R.string.local_folders_button),
            ) { choosingFolders = true }
            else -> LazyColumn(Modifier.fillMaxSize()) {
                item(key = "header") {
                    Column(
                        Modifier.fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(headerTint(Color(0xFF202F72), 0f), PageFade)))
                            .statusBarsPadding().padding(horizontal = 16.dp),
                    ) {
                        Spacer(Modifier.height(56.dp))
                        Image(
                            painterResource(R.drawable.local_files_cover), null,
                            modifier = Modifier.align(Alignment.CenterHorizontally).size(188.dp).clip(RoundedCornerShape(6.dp)),
                        )
                        Text(
                            stringResource(R.string.local_files_title),
                            color = AppText, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 20.dp),
                        )
                        val countSummary = buildString {
                            val songCount = songs.size
                            append(pluralStringResource(R.plurals.local_files_count, songCount, songCount))
                            if (audiobooks.isNotEmpty()) {
                                append(" • ")
                                append(pluralStringResource(R.plurals.local_audiobooks_count, audiobooks.size, audiobooks.size))
                            }
                        }
                        Text(countSummary, color = AppMuted, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = { choosingFolders = true },
                                border = BorderStroke(1.dp, Color(0xFF7F7F7F)),
                            ) { Text(stringResource(R.string.local_folders_button), color = AppText, fontSize = 13.sp) }
                            Spacer(Modifier.weight(1f))
                            val headerPlayList = if (activeTab == LocalFilesTab.AUDIOBOOKS) {
                                audiobooks.firstOrNull()?.chapters.orEmpty()
                            } else {
                                songs
                            }
                            if (activeTab != LocalFilesTab.AUDIOBOOKS) {
                                Icon(
                                    painterResource(R.drawable.ic_player_shuffle),
                                    stringResource(R.string.play_mode_item_shuffle_title),
                                    tint = AppText,
                                    modifier = Modifier.size(28.dp).pressable {
                                        if (headerPlayList.isNotEmpty()) LocalPlayer.play(headerPlayList, headerPlayList.indices.random(), shuffle = true)
                                    },
                                )
                                Spacer(Modifier.width(20.dp))
                            }
                            val localBuffering = playingLocal && SongPlayer.isBuffering && !SongPlayer.adPlaying
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(56.dp)
                                    .pressable(0.92f) {
                                        when {
                                            playingLocal && (SongPlayer.isPlaying() || localBuffering) -> SongPlayer.pause()
                                            playingLocal -> SongPlayer.play()
                                            activeTab == LocalFilesTab.AUDIOBOOKS && audiobooks.isNotEmpty() -> {
                                                val book = audiobooks.first()
                                                val (idx, pos) = LocalAudiobookProgress.resolveResume(book)
                                                LocalPlayer.play(
                                                    book.chapters, idx,
                                                    context = book.title,
                                                    contextUri = "${LocalAudiobookProgress.CONTEXT_PREFIX}${book.id}",
                                                    startMs = pos,
                                                )
                                            }
                                            headerPlayList.isNotEmpty() -> LocalPlayer.play(headerPlayList, 0)
                                        }
                                    }
                                    .clip(CircleShape).background(AppAccent),
                            ) {
                                PlayPauseIcon(
                                    playingLocal && SongPlayer.isPlaying(),
                                    stringResource(R.string.content_description_play_button),
                                    tint = Color.Black, modifier = Modifier.size(26.dp), loading = localBuffering,
                                )
                            }
                        }
                    }
                }

                item(key = "tabs") {
                    LocalFilesCategoryRow(activeTab) { activeTab = it }
                }

                item(key = "find") {
                    FindInListField(
                        find, { find = it },
                        stringResource(R.string.local_files_find_hint),
                        Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }

                when (activeTab) {
                    LocalFilesTab.SONGS -> {
                        val shown = songs.filter { matchesFind(find, it.title, it.artist, it.album) }
                        if (songs.isEmpty()) {
                            item(key = "songs-empty") {
                                SectionEmptyNote(stringResource(R.string.local_songs_empty))
                            }
                        } else if (shown.isEmpty() && find.isNotBlank()) {
                            item(key = "find-empty") {
                                FindInListEmpty(stringResource(R.string.assisted_curation_search_empty_view_no_result_title, find.trim()))
                            }
                        } else {
                            itemsIndexed(shown, key = { _, t -> "song:${t.id}" }) { _, t ->
                                val current = playingLocal && np.uri == "local:${t.id}"
                                LocalTrackRow(
                                    track = t,
                                    current = current,
                                    onClick = { LocalPlayer.play(songs, songs.indexOf(t).coerceAtLeast(0)) },
                                    onAdd = { adding = t },
                                )
                            }
                        }
                    }

                    LocalFilesTab.ARTISTS -> {
                        val shown = artists.filter { matchesFind(find, it.name) }
                        if (artists.isEmpty()) {
                            item(key = "artists-empty") {
                                SectionEmptyNote(stringResource(R.string.local_artists_empty))
                            }
                        } else if (shown.isEmpty() && find.isNotBlank()) {
                            item(key = "find-empty") {
                                FindInListEmpty(stringResource(R.string.assisted_curation_search_empty_view_no_result_title, find.trim()))
                            }
                        } else {
                            items(shown, key = { "artist:${it.key}" }) { artist ->
                                LocalArtistRow(artist) { navController.navigate(localArtistRoute(artist.key)) }
                            }
                        }
                    }

                    LocalFilesTab.ALBUMS -> {
                        val shown = albums.filter { matchesFind(find, it.name, it.artist) }
                        if (albums.isEmpty()) {
                            item(key = "albums-empty") {
                                SectionEmptyNote(stringResource(R.string.local_albums_empty))
                            }
                        } else if (shown.isEmpty() && find.isNotBlank()) {
                            item(key = "find-empty") {
                                FindInListEmpty(stringResource(R.string.assisted_curation_search_empty_view_no_result_title, find.trim()))
                            }
                        } else {
                            items(shown, key = { "album:${it.key}" }) { album ->
                                LocalAlbumRow(album) { navController.navigate(localAlbumRoute(album.key)) }
                            }
                        }
                    }

                    LocalFilesTab.PLAYLIST_FOLDERS -> {
                        item(key = "pf-actions") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                ActionPillButton(
                                    icon = Icons.Outlined.CreateNewFolder,
                                    label = stringResource(R.string.local_new_folder),
                                    modifier = Modifier.weight(1f),
                                ) { creatingPlaylistFolder = true }
                                ActionPillButton(
                                    icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                                    label = stringResource(R.string.local_new_playlist),
                                    modifier = Modifier.weight(1f),
                                ) { creatingPlaylist = true }
                            }
                        }

                        val shownFolders = playlistFolders.filter { matchesFind(find, it.name) }
                        val shownPlaylists = rootPlaylists.filter { matchesFind(find, it.name) }
                        val shownDeviceFolders = deviceFolders.filter { matchesFind(find, it.name, it.path) }

                        if (shownFolders.isNotEmpty()) {
                            item(key = "hdr-pf") { SectionHeader(stringResource(R.string.local_playlist_folders_section)) }
                            items(shownFolders, key = { "pf:${it.id}" }) { folder ->
                                val count = LocalPlaylists.playlistsInFolder(folder.id).size
                                LocalPlaylistFolderRow(
                                    folder = folder,
                                    playlistCount = count,
                                    onClick = { navController.navigate(localPlaylistFolderRoute(folder.id)) },
                                    onMenu = { editingFolder = folder },
                                )
                            }
                        }

                        if (shownPlaylists.isNotEmpty()) {
                            item(key = "hdr-pl") { SectionHeader(stringResource(R.string.local_playlists_section)) }
                            items(shownPlaylists, key = { "pl:${it.id}" }) { playlist ->
                                LocalPlaylistItemRow(
                                    playlist = playlist,
                                    onClick = { navController.navigate(localPlaylistRoute(playlist.id)) },
                                    onMenu = { editingPlaylist = playlist },
                                )
                            }
                        }

                        if (shownDeviceFolders.isNotEmpty()) {
                            item(key = "hdr-df") { SectionHeader(stringResource(R.string.local_device_folders_section)) }
                            items(shownDeviceFolders, key = { "df:${it.path}" }) { df ->
                                LocalDeviceFolderRow(df) { navController.navigate(localDeviceFolderRoute(df.path)) }
                            }
                        }

                        if (shownFolders.isEmpty() && shownPlaylists.isEmpty() && shownDeviceFolders.isEmpty() && find.isNotBlank()) {
                            item(key = "find-empty") {
                                FindInListEmpty(stringResource(R.string.assisted_curation_search_empty_view_no_result_title, find.trim()))
                            }
                        }
                    }

                    LocalFilesTab.AUDIOBOOKS -> {
                        item(key = "book-folders-btn") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                            ) {
                                ActionPillButton(
                                    icon = Icons.Outlined.AutoStories,
                                    label = stringResource(R.string.local_audiobooks_manage_folders),
                                ) { choosingFolders = true }
                            }
                        }
                        val shownBooks = audiobooks.filter { matchesFind(find, it.title, it.author) }
                        if (audiobooks.isEmpty()) {
                            item(key = "books-empty") {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp)
                                        .clip(RoundedCornerShape(10.dp)).background(tone(0xFF242424))
                                        .padding(16.dp),
                                ) {
                                    Text(stringResource(R.string.local_audiobooks_empty_title), color = AppText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                    Text(stringResource(R.string.local_audiobooks_empty_detail), color = AppMuted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                                }
                            }
                        } else if (shownBooks.isEmpty() && find.isNotBlank()) {
                            item(key = "find-empty") {
                                FindInListEmpty(stringResource(R.string.assisted_curation_search_empty_view_no_result_title, find.trim()))
                            }
                        } else {
                            items(shownBooks, key = { "book:${it.id}" }) { book ->
                                LocalAudiobookRow(
                                    book = book,
                                    playingNow = playingLocal && LocalPlayer.contextUri == "${LocalAudiobookProgress.CONTEXT_PREFIX}${book.id}",
                                    onClick = { navController.navigate(localAudiobookRoute(book.id)) },
                                )
                            }
                        }
                    }
                }

                item(key = "bottom-space") { Spacer(Modifier.height(bottomBarsSpace())) }
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.statusBarsPadding().padding(12.dp).size(40.dp).clip(CircleShape)
                .background(AppBackground.copy(alpha = 0.4f)).pressable { navController.navigateUp() },
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.accessibility_navigate_back), tint = AppText)
        }
    }
}

@Composable
internal fun LocalFilesCategoryRow(selected: LocalFilesTab, onSelect: (LocalFilesTab) -> Unit) {
    val tabs = listOf(
        LocalFilesTab.SONGS to R.string.local_tab_songs,
        LocalFilesTab.ARTISTS to R.string.local_tab_artists,
        LocalFilesTab.ALBUMS to R.string.local_tab_albums,
        LocalFilesTab.AUDIOBOOKS to R.string.local_tab_audiobooks,
        LocalFilesTab.PLAYLIST_FOLDERS to R.string.local_tab_playlist_folders,
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        tabs.forEach { (tab, labelRes) ->
            val on = tab == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) AppAccent else tone(0xFF282828))
                    .clickable { onSelect(tab) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    stringResource(labelRes),
                    color = if (on) Color.Black else AppText,
                    fontSize = 13.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        title,
        color = AppText,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
    )
}

@Composable
private fun SectionEmptyNote(text: String) {
    Text(text, color = AppMuted, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp))
}

@Composable
private fun ActionPillButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(tone(0xFF262626))
            .pressable(0.97f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Icon(icon, null, tint = AppText, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = AppText, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun LocalArtistRow(artist: LocalArtist, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().pressable(0.97f, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        GlideImage(
            model = artist.artUri, contentDescription = null, contentScale = ContentScale.Crop,
            loading = placeholder(R.drawable.placeholder), failure = placeholder(R.drawable.local_files_cover),
            modifier = Modifier.size(52.dp).clip(CircleShape),
        )
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(artist.name, color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = pluralStringResource(R.plurals.local_albums_count, artist.albums.size, artist.albums.size) +
                " • " + pluralStringResource(R.plurals.local_files_count, artist.tracks.size, artist.tracks.size)
            Text(sub, color = AppMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun LocalAlbumRow(album: LocalAlbum, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().pressable(0.97f, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        GlideImage(
            model = album.artUri, contentDescription = null, contentScale = ContentScale.Crop,
            loading = placeholder(R.drawable.placeholder), failure = placeholder(R.drawable.local_files_cover),
            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(4.dp)),
        )
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(album.name, color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = album.artist + " • " + pluralStringResource(R.plurals.local_files_count, album.tracks.size, album.tracks.size)
            Text(sub, color = AppMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun LocalPlaylistFolderRow(
    folder: LocalPlaylistFolder,
    playlistCount: Int,
    onClick: () -> Unit,
    onMenu: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().pressable(0.97f, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Image(
            painterResource(R.drawable.folder_cover), null,
            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(4.dp)),
        )
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(folder.name, color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = stringResource(R.string.local_playlist_folder_subtitle) + " • " +
                pluralStringResource(R.plurals.add_to_playlist_folder_subtitle_playlists_count, playlistCount, playlistCount.toString())
            Text(sub, color = AppMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(
            Icons.Default.MoreVert,
            stringResource(R.string.content_description_context_menu),
            tint = AppMuted,
            modifier = Modifier.size(24.dp).pressable(0.92f, onClick = onMenu),
        )
    }
}

@Composable
internal fun LocalPlaylistItemRow(
    playlist: LocalPlaylist,
    onClick: () -> Unit,
    onMenu: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().pressable(0.97f, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Image(
            painterResource(R.drawable.local_files_cover), null,
            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(4.dp)),
        )
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(playlist.name, color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = stringResource(R.string.local_playlist_subtitle) + " • " +
                pluralStringResource(R.plurals.add_to_playlist_subtitle_songs_count, playlist.items.size, playlist.items.size.toString())
            Text(sub, color = AppMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(
            Icons.Default.MoreVert,
            stringResource(R.string.content_description_context_menu),
            tint = AppMuted,
            modifier = Modifier.size(24.dp).pressable(0.92f, onClick = onMenu),
        )
    }
}

@Composable
private fun LocalDeviceFolderRow(folder: LocalDeviceFolder, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().pressable(0.97f, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(4.dp)).background(tone(0xFF282828)),
        ) {
            Icon(Icons.Outlined.Folder, null, tint = AppText, modifier = Modifier.size(26.dp))
        }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(folder.name, color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val displayPath = folder.path.ifBlank { "/" }
            val sub = "$displayPath • " + pluralStringResource(R.plurals.local_files_count, folder.tracks.size, folder.tracks.size)
            Text(sub, color = AppMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun LocalAudiobookRow(
    book: LocalAudiobook,
    playingNow: Boolean,
    onClick: () -> Unit,
) {
    val saved = LocalAudiobookProgress.progress[book.id]
    val fraction = LocalAudiobookProgress.progressFraction(book, saved)
    val remaining = LocalAudiobookProgress.remainingMs(book, saved)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().pressable(0.97f, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        GlideImage(
            model = book.artUri, contentDescription = null, contentScale = ContentScale.Crop,
            loading = placeholder(R.drawable.placeholder), failure = placeholder(R.drawable.local_files_cover),
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(4.dp)),
        )
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(
                book.title,
                color = if (playingNow) AppAccent else AppText,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val statusText = when {
                saved?.finished == true -> stringResource(R.string.local_audiobook_finished)
                saved != null && remaining > 0L -> stringResource(R.string.local_audiobook_left, formatReadableDuration(remaining))
                else -> formatReadableDuration(book.totalDurationMs)
            }
            val chapText = pluralStringResource(R.plurals.local_audiobook_chapters_count, book.chapters.size, book.chapters.size)
            Text(
                "${book.author} • $chapText • $statusText",
                color = AppMuted,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (fraction > 0f) {
                Box(
                    Modifier.padding(top = 6.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x33FFFFFF)),
                ) {
                    Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(AppAccent))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocalPlaylistFolderMenuSheet(
    folder: LocalPlaylistFolder,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    LookSheet(onDismissRequest = onDismiss, containerColor = tone(0xFF282828)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(
                folder.name,
                color = AppText, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(20.dp, 0.dp, 20.dp, 8.dp),
            )
            LocalSheetOptionRow(Icons.Outlined.Edit, stringResource(R.string.local_rename), onClick = onRename)
            LocalSheetOptionRow(Icons.Outlined.Delete, stringResource(R.string.folder_delete), tint = AppDestructive, onClick = onDelete)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocalPlaylistMenuSheet(
    playlist: LocalPlaylist,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    LookSheet(onDismissRequest = onDismiss, containerColor = tone(0xFF282828)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(
                playlist.name,
                color = AppText, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(20.dp, 0.dp, 20.dp, 8.dp),
            )
            LocalSheetOptionRow(Icons.Outlined.Edit, stringResource(R.string.local_rename), onClick = onRename)
            LocalSheetOptionRow(Icons.AutoMirrored.Outlined.DriveFileMove, stringResource(R.string.library_move_to_folder), onClick = onMove)
            LocalSheetOptionRow(Icons.Outlined.Delete, stringResource(R.string.local_delete_playlist), tint = AppDestructive, onClick = onDelete)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MoveLocalPlaylistSheet(playlist: LocalPlaylist, onDismiss: () -> Unit) {
    val folders = LocalPlaylists.folderList()
    LookSheet(onDismissRequest = onDismiss, containerColor = tone(0xFF282828)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(
                stringResource(R.string.library_move_to_folder),
                color = AppText, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(20.dp, 0.dp, 20.dp, 8.dp),
            )
            LocalSheetOptionRow(
                icon = Icons.Outlined.Folder,
                label = stringResource(R.string.local_playlist_move_root),
                selected = playlist.folderId == null,
            ) {
                LocalPlaylists.moveToFolder(playlist.id, null)
                onDismiss()
            }
            folders.forEach { f ->
                LocalSheetOptionRow(
                    icon = Icons.Outlined.Folder,
                    label = f.name,
                    selected = playlist.folderId == f.id,
                ) {
                    LocalPlaylists.moveToFolder(playlist.id, f.id)
                    onDismiss()
                }
            }
        }
    }
}

@Composable
internal fun LocalSheetOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = AppText,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Icon(icon, null, tint = if (selected) AppAccent else tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(
            label,
            color = if (selected) AppAccent else tint,
            fontSize = 16.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun EmptyState(title: String, subtitle: String, button: String?, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
    ) {
        Image(painterResource(R.drawable.local_files_cover), null, modifier = Modifier.size(120.dp).clip(RoundedCornerShape(6.dp)))
        Text(
            title, color = AppText, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 24.dp),
        )
        Text(subtitle, color = AppMuted, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
        if (button != null) Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(top = 24.dp).height(48.dp).pressable(0.96f, onClick = onClick)
                .clip(RoundedCornerShape(50)).background(AppText).padding(horizontal = 28.dp),
        ) {
            Text(button, color = AppBackground, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** The phone's audio folders and user-added SAF folders, with Albums / Audiobooks category assignment. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocalFoldersSheet(onChanged: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var entries by remember { mutableStateOf<List<LocalFolderEntry>>(emptyList()) }
    var version by remember { mutableStateOf(0) }
    var pendingAddedFolder by remember { mutableStateOf<Pair<Uri, String>?>(null) }

    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val displayName = LocalFolders.safDisplayName(context, uri)
            pendingAddedFolder = uri to displayName
        }
    }

    LaunchedEffect(version) {
        entries = LocalMusic.folderEntries(context, refresh = version > 0)
    }

    pendingAddedFolder?.let { (uri, name) ->
        LocalFolderCategoryPromptDialog(
            folderName = name,
            onChoose = { chosenCategory ->
                pendingAddedFolder = null
                LocalFolders.addSafFolder(context, uri.toString(), name, chosenCategory)
                version++
                onChanged()
            },
            onDismiss = { pendingAddedFolder = null },
        )
    }

    LookSheet(onDismissRequest = onDismiss, containerColor = tone(0xFF282828)) {
        LocalFoldersSheetBody(
            entries = entries,
            onAddFolderClick = { treePicker.launch(null) },
            onToggleShown = { entry, shown ->
                LocalFolders.set(context, entry.pathOrUri, shown)
                version++
                onChanged()
            },
            onSelectCategory = { entry, category ->
                LocalFolders.setCategory(context, entry.pathOrUri, category)
                version++
                onChanged()
            },
            onRemoveSafFolder = { entry ->
                LocalFolders.removeSafFolder(context, entry.pathOrUri)
                version++
                onChanged()
            },
        )
    }
}

@Composable
internal fun LocalFoldersSheetBody(
    entries: List<LocalFolderEntry>,
    onAddFolderClick: () -> Unit,
    onToggleShown: (LocalFolderEntry, Boolean) -> Unit,
    onSelectCategory: (LocalFolderEntry, LocalFolderCategory) -> Unit,
    onRemoveSafFolder: (LocalFolderEntry) -> Unit,
) {
    Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        ) {
            Text(
                stringResource(R.string.local_folders_title),
                color = AppText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = onAddFolderClick,
                border = BorderStroke(1.dp, Color(0xFF7F7F7F)),
            ) {
                Icon(Icons.Outlined.CreateNewFolder, null, tint = AppText, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.local_folders_add), color = AppText, fontSize = 13.sp)
            }
        }
        Text(
            stringResource(R.string.local_folders_manage_detail),
            color = AppMuted,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        )
        LazyColumn {
            items(entries, key = { "${it.isSafUri}:${it.pathOrUri}" }) { entry ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(tone(0xFF1F1F1F))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            if (entry.category == LocalFolderCategory.AUDIOBOOKS) Icons.Outlined.AutoStories else Icons.Outlined.Folder,
                            null,
                            tint = if (entry.category == LocalFolderCategory.AUDIOBOOKS) AppAccent else AppText,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                entry.name,
                                color = AppText,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = if (entry.isSafUri) {
                                "${stringResource(R.string.local_folders_added_tag)} · ${pluralStringResource(R.plurals.local_files_count, entry.trackCount, entry.trackCount)}"
                            } else {
                                "${entry.subtitlePath} · ${pluralStringResource(R.plurals.local_files_count, entry.trackCount, entry.trackCount)}"
                            }
                            Text(
                                meta,
                                color = Color(0xFF9A9A9A),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (entry.isSafUri) {
                            IconButton(onClick = { onRemoveSafFolder(entry) }) {
                                Icon(
                                    Icons.Outlined.Delete,
                                    stringResource(R.string.local_folders_remove),
                                    tint = AppMuted,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        } else {
                            Switch(
                                checked = entry.shown,
                                onCheckedChange = { onToggleShown(entry, it) },
                                colors = SwitchDefaults.colors(checkedTrackColor = AppAccent),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    FolderCategorySegmentedToggle(
                        selected = entry.category,
                        onSelect = { chosen ->
                            if (chosen != entry.category) onSelectCategory(entry, chosen)
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun FolderCategorySegmentedToggle(
    selected: LocalFolderCategory,
    onSelect: (LocalFolderCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(tone(0xFF141414))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val options = listOf(
            LocalFolderCategory.ALBUMS to Pair(Icons.Outlined.Album, R.string.local_folder_type_albums),
            LocalFolderCategory.AUDIOBOOKS to Pair(Icons.Outlined.AutoStories, R.string.local_folder_type_audiobooks),
        )
        options.forEach { (category, iconAndLabel) ->
            val (icon, labelRes) = iconAndLabel
            val active = selected == category
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (active) AppAccent else Color.Transparent)
                    .semantics {
                        role = Role.RadioButton
                        this.selected = active
                    }
                    .clickable { onSelect(category) }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (active) Color.Black else AppMuted,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(labelRes),
                    color = if (active) Color.Black else AppText,
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun LocalFolderCategoryPromptDialog(
    folderName: String,
    onChoose: (LocalFolderCategory) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tone(0xFF282828),
        titleContentColor = AppText,
        textContentColor = AppMuted,
        title = {
            Text(
                stringResource(R.string.local_folders_add_category_title),
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.local_folders_add_category_detail, folderName),
                    color = AppMuted,
                    fontSize = 14.sp,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Button(
                        onClick = { onChoose(LocalFolderCategory.ALBUMS) },
                        colors = ButtonDefaults.buttonColors(containerColor = AppAccent, contentColor = Color.Black),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.local_folder_type_albums), fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onChoose(LocalFolderCategory.AUDIOBOOKS) },
                        border = BorderStroke(1.dp, AppAccent),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.local_folder_type_audiobooks), color = AppText, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), color = AppMuted)
            }
        },
    )
}
