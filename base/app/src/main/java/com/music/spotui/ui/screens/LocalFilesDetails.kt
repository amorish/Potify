package com.music.spotui.ui.screens

import android.widget.Toast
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
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.PlaylistAddCheck
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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
import com.music.spotui.data.local.LocalAudiobookProgress
import com.music.spotui.data.local.LocalLibrary
import com.music.spotui.data.local.LocalMusic
import com.music.spotui.data.local.LocalPlaylist
import com.music.spotui.data.local.LocalPlaylists
import com.music.spotui.data.local.LocalTrack
import com.music.spotui.di.LocalPlayer
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.components.LookSheet
import com.music.spotui.ui.components.PlayPauseIcon
import com.music.spotui.ui.components.bottomBarsSpace
import com.music.spotui.ui.components.pressable
import com.music.spotui.ui.navigation.localAlbumRoute
import com.music.spotui.ui.navigation.localArtistRoute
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

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun LocalTrackRow(
    track: LocalTrack,
    current: Boolean,
    leadingNumber: Int? = null,
    subtitle: String? = null,
    onClick: () -> Unit,
    onAdd: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().pressable(0.97f, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        if (leadingNumber != null) {
            Text(
                leadingNumber.toString(),
                color = if (current) AppAccent else AppMuted,
                fontSize = 14.sp,
                modifier = Modifier.width(28.dp),
            )
        } else {
            GlideImage(
                model = track.artUri, contentDescription = null, contentScale = ContentScale.Crop,
                loading = placeholder(R.drawable.placeholder), failure = placeholder(R.drawable.local_files_cover),
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)),
            )
        }
        Column(Modifier.padding(start = if (leadingNumber != null) 4.dp else 12.dp).weight(1f)) {
            Text(
                track.title,
                color = if (current) AppAccent else AppText,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = subtitle ?: track.artist
            if (sub.isNotBlank()) Text(sub, color = AppMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (track.durationMs > 0L) {
            Text(
                formatClockTime(track.durationMs),
                color = AppMuted,
                fontSize = 12.sp,
                modifier = Modifier.padding(end = 12.dp),
            )
        }
        Icon(
            painterResource(R.drawable.ic_add),
            stringResource(R.string.context_menu_add_to_playlist),
            tint = AppText,
            modifier = Modifier.size(24.dp).pressable(0.92f, onClick = onAdd),
        )
    }
}

internal fun formatReadableDuration(ms: Long): String {
    val totalMin = (ms.coerceAtLeast(0L) / 60_000L).toInt()
    val hrs = totalMin / 60
    val mins = totalMin % 60
    return when {
        hrs > 0 && mins > 0 -> "${hrs} hr ${mins} min"
        hrs > 0 -> "${hrs} hr"
        totalMin > 0 -> "${totalMin} min"
        else -> "${((ms.coerceAtLeast(0L) + 500L) / 1000L).toInt().coerceAtLeast(0)} sec"
    }
}

internal fun formatClockTime(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val hrs = totalSec / 3600
    val mins = (totalSec % 3600) / 60
    val secs = totalSec % 60
    return if (hrs > 0) "%d:%02d:%02d".format(hrs, mins, secs) else "%d:%02d".format(mins, secs)
}

@Composable
private fun FloatingBackButton(navController: NavController) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.statusBarsPadding().padding(12.dp).size(40.dp).clip(CircleShape)
            .background(AppBackground.copy(alpha = 0.4f)).pressable { navController.navigateUp() },
    ) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.accessibility_navigate_back), tint = AppText)
    }
}

/** Local artist detail screen: albums and songs by this local artist. */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun LocalArtistScreen(navController: NavController, artistKey: String) {
    val context = LocalContext.current
    var tracks by remember { mutableStateOf<List<LocalTrack>?>(null) }
    LaunchedEffect(Unit) { tracks = LocalMusic.tracks(context) }

    val unknownArtist = stringResource(R.string.local_unknown_artist)
    val unknownAlbum = stringResource(R.string.local_unknown_album)
    val songs = remember(tracks) { LocalLibrary.songs(tracks.orEmpty()) }
    val artist = remember(songs, artistKey, unknownArtist, unknownAlbum) {
        LocalLibrary.groupArtists(songs, unknownArtist, unknownAlbum).firstOrNull { it.key == artistKey }
    }

    val np by SongPlayer.nowPlaying
    val playingLocal = LocalPlayer.active.value
    var adding by remember { mutableStateOf<LocalTrack?>(null) }
    adding?.let { t -> AddLocalToPlaylistSheet(t, onDismiss = { adding = null }) }

    Box(Modifier.fillMaxSize().background(PageFill)) {
        if (tracks != null && artist == null) {
            Text(stringResource(R.string.artist_not_found), color = AppMuted, fontSize = 15.sp, modifier = Modifier.align(Alignment.Center))
        } else if (artist != null) {
            val ctxUri = "local-artist:${artist.key}"
            val playingHere = playingLocal && LocalPlayer.contextUri == ctxUri
            val bufferingHere = playingHere && SongPlayer.isBuffering && !SongPlayer.adPlaying
            LazyColumn(
                contentPadding = PaddingValues(bottom = bottomBarsSpace()),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "hdr") {
                    Column(
                        Modifier.fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(headerTint(Color(0xFF33425E), 0f), PageFade)))
                            .statusBarsPadding().padding(horizontal = 16.dp),
                    ) {
                        Spacer(Modifier.height(56.dp))
                        GlideImage(
                            model = artist.artUri, contentDescription = null, contentScale = ContentScale.Crop,
                            loading = placeholder(R.drawable.placeholder), failure = placeholder(R.drawable.local_files_cover),
                            modifier = Modifier.align(Alignment.CenterHorizontally).size(180.dp).clip(CircleShape),
                        )
                        Text(artist.name, color = AppText, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 20.dp))
                        val sub = pluralStringResource(R.plurals.local_albums_count, artist.albums.size, artist.albums.size) +
                            " • " + pluralStringResource(R.plurals.local_files_count, artist.tracks.size, artist.tracks.size)
                        Text(sub, color = AppMuted, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.weight(1f))
                            Icon(
                                painterResource(R.drawable.ic_player_shuffle), stringResource(R.string.play_mode_item_shuffle_title),
                                tint = AppText,
                                modifier = Modifier.size(28.dp).pressable {
                                    if (artist.tracks.isNotEmpty()) {
                                        LocalPlayer.play(artist.tracks, artist.tracks.indices.random(), shuffle = true, context = artist.name, contextUri = ctxUri)
                                    }
                                },
                            )
                            Spacer(Modifier.width(20.dp))
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(56.dp).pressable(0.92f) {
                                    when {
                                        playingHere && (SongPlayer.isPlaying() || bufferingHere) -> SongPlayer.pause()
                                        playingHere -> SongPlayer.play()
                                        else -> LocalPlayer.play(artist.tracks, 0, context = artist.name, contextUri = ctxUri)
                                    }
                                }.clip(CircleShape).background(AppAccent),
                            ) {
                                PlayPauseIcon(playingHere && SongPlayer.isPlaying(), stringResource(R.string.content_description_play_button), tint = Color.Black, modifier = Modifier.size(26.dp), loading = bufferingHere)
                            }
                        }
                    }
                }
                if (artist.albums.isNotEmpty()) {
                    item(key = "albums-hdr") {
                        Text(stringResource(R.string.local_tab_albums), color = AppText, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp, 8.dp))
                    }
                    items(artist.albums, key = { "alb:${it.key}" }) { album ->
                        LocalAlbumRow(album) { navController.navigate(localAlbumRoute(album.key)) }
                    }
                }
                item(key = "songs-hdr") {
                    Text(stringResource(R.string.local_tab_songs), color = AppText, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp, 14.dp, 16.dp, 6.dp))
                }
                itemsIndexed(artist.tracks, key = { _, t -> "tr:${t.id}" }) { index, t ->
                    LocalTrackRow(
                        track = t,
                        current = playingLocal && np.uri == "local:${t.id}",
                        subtitle = t.album,
                        onClick = { LocalPlayer.play(artist.tracks, index, context = artist.name, contextUri = ctxUri) },
                        onAdd = { adding = t },
                    )
                }
            }
        }
        FloatingBackButton(navController)
    }
}

/** Local album detail screen: tracks ordered by track number. */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun LocalAlbumScreen(navController: NavController, albumKey: String) {
    val context = LocalContext.current
    var tracks by remember { mutableStateOf<List<LocalTrack>?>(null) }
    LaunchedEffect(Unit) { tracks = LocalMusic.tracks(context) }

    val unknownArtist = stringResource(R.string.local_unknown_artist)
    val unknownAlbum = stringResource(R.string.local_unknown_album)
    val songs = remember(tracks) { LocalLibrary.songs(tracks.orEmpty()) }
    val album = remember(songs, albumKey, unknownAlbum, unknownArtist) {
        LocalLibrary.groupAlbums(songs, unknownAlbum, unknownArtist).firstOrNull { it.key == albumKey }
    }
    val artistKey = remember(songs, album, unknownArtist, unknownAlbum) {
        album?.let { alb ->
            LocalLibrary.groupArtists(songs, unknownArtist, unknownAlbum).firstOrNull { it.name == alb.artist }?.key
        }
    }

    val np by SongPlayer.nowPlaying
    val playingLocal = LocalPlayer.active.value
    var adding by remember { mutableStateOf<LocalTrack?>(null) }
    adding?.let { t -> AddLocalToPlaylistSheet(t, onDismiss = { adding = null }) }

    Box(Modifier.fillMaxSize().background(PageFill)) {
        if (tracks != null && album == null) {
            Text(stringResource(R.string.album_not_found), color = AppMuted, fontSize = 15.sp, modifier = Modifier.align(Alignment.Center))
        } else if (album != null) {
            val ctxUri = "local-album:${album.key}"
            val playingHere = playingLocal && LocalPlayer.contextUri == ctxUri
            val bufferingHere = playingHere && SongPlayer.isBuffering && !SongPlayer.adPlaying
            LazyColumn(
                contentPadding = PaddingValues(bottom = bottomBarsSpace()),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "hdr") {
                    Column(
                        Modifier.fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(headerTint(Color(0xFF3E3524), 0f), PageFade)))
                            .statusBarsPadding().padding(horizontal = 16.dp),
                    ) {
                        Spacer(Modifier.height(56.dp))
                        GlideImage(
                            model = album.artUri, contentDescription = null, contentScale = ContentScale.Crop,
                            loading = placeholder(R.drawable.placeholder), failure = placeholder(R.drawable.local_files_cover),
                            modifier = Modifier.align(Alignment.CenterHorizontally).size(196.dp).clip(RoundedCornerShape(6.dp)),
                        )
                        Text(album.name, color = AppText, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 20.dp))
                        Text(
                            album.artist,
                            color = AppText.copy(alpha = 0.9f),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(top = 4.dp).clickable(enabled = artistKey != null) {
                                artistKey?.let { navController.navigate(localArtistRoute(it)) }
                            },
                        )
                        val totalMs = album.tracks.sumOf { it.durationMs.coerceAtLeast(0L) }
                        val sub = pluralStringResource(R.plurals.local_files_count, album.tracks.size, album.tracks.size) +
                            " • " + formatReadableDuration(totalMs)
                        Text(sub, color = AppMuted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.weight(1f))
                            Icon(
                                painterResource(R.drawable.ic_player_shuffle), stringResource(R.string.play_mode_item_shuffle_title),
                                tint = AppText,
                                modifier = Modifier.size(28.dp).pressable {
                                    if (album.tracks.isNotEmpty()) {
                                        LocalPlayer.play(album.tracks, album.tracks.indices.random(), shuffle = true, context = album.name, contextUri = ctxUri)
                                    }
                                },
                            )
                            Spacer(Modifier.width(20.dp))
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(56.dp).pressable(0.92f) {
                                    when {
                                        playingHere && (SongPlayer.isPlaying() || bufferingHere) -> SongPlayer.pause()
                                        playingHere -> SongPlayer.play()
                                        else -> LocalPlayer.play(album.tracks, 0, context = album.name, contextUri = ctxUri)
                                    }
                                }.clip(CircleShape).background(AppAccent),
                            ) {
                                PlayPauseIcon(playingHere && SongPlayer.isPlaying(), stringResource(R.string.content_description_play_button), tint = Color.Black, modifier = Modifier.size(26.dp), loading = bufferingHere)
                            }
                        }
                    }
                }
                itemsIndexed(album.tracks, key = { _, t -> "albtr:${t.id}" }) { index, t ->
                    val trackNum = (t.trackNo % 1000).takeIf { it > 0 } ?: (index + 1)
                    LocalTrackRow(
                        track = t,
                        current = playingLocal && np.uri == "local:${t.id}",
                        leadingNumber = trackNum,
                        onClick = { LocalPlayer.play(album.tracks, index, context = album.name, contextUri = ctxUri) },
                        onAdd = { adding = t },
                    )
                }
            }
        }
        FloatingBackButton(navController)
    }
}

/** Device folder detail screen: browse, play, shuffle, or save a folder's audio files as a local playlist. */
@Composable
fun LocalDeviceFolderScreen(navController: NavController, path: String) {
    val context = LocalContext.current
    var tracks by remember { mutableStateOf<List<LocalTrack>?>(null) }
    LaunchedEffect(Unit) { tracks = LocalMusic.tracks(context) }

    val songs = remember(tracks) { LocalLibrary.songs(tracks.orEmpty()) }
    val folder = remember(songs, path) {
        LocalLibrary.groupFolders(songs).firstOrNull { it.path == path }
    }

    val np by SongPlayer.nowPlaying
    val playingLocal = LocalPlayer.active.value
    var adding by remember { mutableStateOf<LocalTrack?>(null) }
    adding?.let { t -> AddLocalToPlaylistSheet(t, onDismiss = { adding = null }) }

    var savingAsPlaylist by remember { mutableStateOf(false) }
    if (savingAsPlaylist && folder != null) {
        NameDialog(
            title = stringResource(R.string.local_save_as_playlist),
            initial = folder.name,
            confirm = stringResource(R.string.create_playlist_create_button),
            onDismiss = { savingAsPlaylist = false },
        ) { name ->
            savingAsPlaylist = false
            val p = LocalPlaylists.create(name)
            LocalPlaylists.addAll(p.id, folder.tracks)
            Toast.makeText(context, context.getString(R.string.local_saved_as_playlist, p.name), Toast.LENGTH_SHORT).show()
            navController.navigate(localPlaylistRoute(p.id))
        }
    }

    Box(Modifier.fillMaxSize().background(PageFill)) {
        if (folder != null) {
            val ctxUri = "local-folder:${folder.path}"
            val playingHere = playingLocal && LocalPlayer.contextUri == ctxUri
            val bufferingHere = playingHere && SongPlayer.isBuffering && !SongPlayer.adPlaying
            LazyColumn(
                contentPadding = PaddingValues(bottom = bottomBarsSpace()),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "hdr") {
                    Column(
                        Modifier.fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(headerTint(Color(0xFF28423A), 0f), PageFade)))
                            .statusBarsPadding().padding(horizontal = 16.dp),
                    ) {
                        Spacer(Modifier.height(56.dp))
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.align(Alignment.CenterHorizontally).size(152.dp).clip(RoundedCornerShape(12.dp)).background(tone(0xFF282828)),
                        ) {
                            Icon(Icons.Outlined.Folder, null, tint = AppText, modifier = Modifier.size(72.dp))
                        }
                        Text(folder.name, color = AppText, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 20.dp))
                        Text(
                            "${folder.path.ifBlank { "/" }} • " + pluralStringResource(R.plurals.local_files_count, folder.tracks.size, folder.tracks.size),
                            color = AppMuted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp),
                        )
                        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = { savingAsPlaylist = true },
                                border = BorderStroke(1.dp, Color(0xFF7F7F7F)),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, tint = AppText, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.local_save_as_playlist), color = AppText, fontSize = 13.sp)
                            }
                            Spacer(Modifier.weight(1f))
                            Icon(
                                painterResource(R.drawable.ic_player_shuffle), stringResource(R.string.play_mode_item_shuffle_title),
                                tint = AppText,
                                modifier = Modifier.size(28.dp).pressable {
                                    if (folder.tracks.isNotEmpty()) {
                                        LocalPlayer.play(folder.tracks, folder.tracks.indices.random(), shuffle = true, context = folder.name, contextUri = ctxUri)
                                    }
                                },
                            )
                            Spacer(Modifier.width(20.dp))
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(56.dp).pressable(0.92f) {
                                    when {
                                        playingHere && (SongPlayer.isPlaying() || bufferingHere) -> SongPlayer.pause()
                                        playingHere -> SongPlayer.play()
                                        else -> LocalPlayer.play(folder.tracks, 0, context = folder.name, contextUri = ctxUri)
                                    }
                                }.clip(CircleShape).background(AppAccent),
                            ) {
                                PlayPauseIcon(playingHere && SongPlayer.isPlaying(), stringResource(R.string.content_description_play_button), tint = Color.Black, modifier = Modifier.size(26.dp), loading = bufferingHere)
                            }
                        }
                    }
                }
                itemsIndexed(folder.tracks, key = { _, t -> "ftr:${t.id}" }) { index, t ->
                    LocalTrackRow(
                        track = t,
                        current = playingLocal && np.uri == "local:${t.id}",
                        onClick = { LocalPlayer.play(folder.tracks, index, context = folder.name, contextUri = ctxUri) },
                        onAdd = { adding = t },
                    )
                }
            }
        }
        FloatingBackButton(navController)
    }
}

/** User-created local playlist folder screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalPlaylistFolderScreen(navController: NavController, folderId: String) {
    val context = LocalContext.current
    val folder = LocalPlaylists.folders[folderId]
    if (folder == null) {
        LaunchedEffect(Unit) { navController.navigateUp() }
        return
    }
    val playlists = LocalPlaylists.playlistsInFolder(folderId)
    var menu by remember { mutableStateOf(false) }
    var renamingFolder by remember { mutableStateOf(false) }
    var creatingPlaylist by remember { mutableStateOf(false) }
    var editingPlaylist by remember { mutableStateOf<LocalPlaylist?>(null) }
    var renamingPlaylist by remember { mutableStateOf<LocalPlaylist?>(null) }
    var movingPlaylist by remember { mutableStateOf<LocalPlaylist?>(null) }

    if (menu) LookSheet(onDismissRequest = { menu = false }, containerColor = tone(0xFF282828)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            LocalSheetOptionRow(Icons.AutoMirrored.Filled.PlaylistAdd, stringResource(R.string.local_new_playlist)) {
                menu = false; creatingPlaylist = true
            }
            LocalSheetOptionRow(Icons.Outlined.Edit, stringResource(R.string.context_menu_rename_folder)) {
                menu = false; renamingFolder = true
            }
            LocalSheetOptionRow(Icons.Outlined.Delete, stringResource(R.string.folder_delete), tint = AppDestructive) {
                menu = false
                navController.navigateUp()
                LocalPlaylists.deleteFolder(folderId)
            }
        }
    }
    if (renamingFolder) NameDialog(
        title = stringResource(R.string.context_menu_rename_folder),
        initial = folder.name,
        confirm = stringResource(R.string.local_rename),
        onDismiss = { renamingFolder = false },
    ) { newName ->
        renamingFolder = false
        LocalPlaylists.renameFolder(folderId, newName)
    }
    if (creatingPlaylist) NameDialog(
        title = stringResource(R.string.local_playlist_new),
        initial = context.getString(R.string.my_playlist),
        confirm = stringResource(R.string.create_playlist_create_button),
        onDismiss = { creatingPlaylist = false },
    ) { name ->
        creatingPlaylist = false
        val p = LocalPlaylists.create(name, folderId = folderId)
        navController.navigate(localPlaylistRoute(p.id))
    }

    editingPlaylist?.let { p ->
        LocalPlaylistMenuSheet(
            playlist = p,
            onRename = { editingPlaylist = null; renamingPlaylist = p },
            onMove = { editingPlaylist = null; movingPlaylist = p },
            onDelete = { editingPlaylist = null; LocalPlaylists.delete(p.id) },
            onDismiss = { editingPlaylist = null },
        )
    }
    renamingPlaylist?.let { p ->
        NameDialog(
            title = stringResource(R.string.local_rename),
            initial = p.name,
            confirm = stringResource(R.string.local_rename),
            onDismiss = { renamingPlaylist = null },
        ) { newName ->
            renamingPlaylist = null
            LocalPlaylists.rename(p.id, newName)
        }
    }
    movingPlaylist?.let { p ->
        MoveLocalPlaylistSheet(playlist = p, onDismiss = { movingPlaylist = null })
    }

    Column(Modifier.fillMaxSize().background(PageFill)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp, 8.dp, 8.dp, 4.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp).clip(CircleShape).pressable { navController.navigateUp() },
            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.accessibility_navigate_back), tint = AppText) }
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(folder.name, color = AppText, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(R.string.local_playlist_folder_subtitle) + " • " +
                        pluralStringResource(R.plurals.add_to_playlist_folder_subtitle_playlists_count, playlists.size, playlists.size.toString()),
                    color = AppMuted, fontSize = 13.sp,
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp).clip(CircleShape).pressable { menu = true },
            ) { Icon(Icons.Default.MoreVert, stringResource(R.string.content_description_context_menu), tint = AppText) }
        }

        if (playlists.isEmpty()) {
            Column(Modifier.padding(20.dp)) {
                Text(stringResource(R.string.local_playlist_folder_empty), color = AppMuted, fontSize = 14.sp)
                Spacer(Modifier.height(14.dp))
                OutlinedButton(
                    onClick = { creatingPlaylist = true },
                    border = BorderStroke(1.dp, Color(0xFF7F7F7F)),
                ) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, tint = AppText, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.local_new_playlist), color = AppText, fontSize = 13.sp)
                }
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = bottomBarsSpace()), modifier = Modifier.fillMaxSize()) {
                items(playlists, key = { it.id }) { playlist ->
                    LocalPlaylistItemRow(
                        playlist = playlist,
                        onClick = { navController.navigate(localPlaylistRoute(playlist.id)) },
                        onMenu = { editingPlaylist = playlist },
                    )
                }
            }
        }
    }
}

/** Local audiobook detail screen: resume/restart playback, chapter list, and finished/reset actions. */
@OptIn(ExperimentalGlideComposeApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LocalAudiobookScreen(navController: NavController, bookId: String) {
    val context = LocalContext.current
    var tracks by remember { mutableStateOf<List<LocalTrack>?>(null) }
    LaunchedEffect(Unit) { tracks = LocalMusic.tracks(context) }

    val unknownAuthor = stringResource(R.string.local_unknown_author)
    val book = remember(tracks, bookId, unknownAuthor) {
        LocalLibrary.groupAudiobooks(tracks.orEmpty(), unknownAuthor).firstOrNull { it.id == bookId }
    }

    val np by SongPlayer.nowPlaying
    val playingLocal = LocalPlayer.active.value
    val ctxUri = "${LocalAudiobookProgress.CONTEXT_PREFIX}$bookId"
    val playingThisBook = playingLocal && LocalPlayer.contextUri == ctxUri
    val bufferingHere = playingThisBook && SongPlayer.isBuffering && !SongPlayer.adPlaying
    var menu by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    if (showSleep) com.music.spotui.ui.components.SleepTimerSheet { showSleep = false }

    if (menu && book != null) {
        val saved = LocalAudiobookProgress.progress[book.id]
        val isFinished = saved?.finished == true
        LookSheet(onDismissRequest = { menu = false }, containerColor = tone(0xFF282828)) {
            Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
                Text(book.title, color = AppText, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(20.dp, 0.dp, 20.dp, 8.dp))
                LocalSheetOptionRow(
                    Icons.AutoMirrored.Outlined.PlaylistAddCheck,
                    stringResource(if (isFinished) R.string.local_audiobook_mark_unstarted else R.string.local_audiobook_mark_finished),
                ) {
                    menu = false
                    LocalAudiobookProgress.markFinished(book, !isFinished)
                }
                if (saved != null) {
                    LocalSheetOptionRow(Icons.Outlined.RestartAlt, stringResource(R.string.local_audiobook_reset_progress)) {
                        menu = false
                        LocalAudiobookProgress.reset(book.id)
                    }
                }
            }
        }
    }

    Box(Modifier.fillMaxSize().background(PageFill)) {
        if (book != null) {
            val saved = LocalAudiobookProgress.progress[book.id]
            val bookmarks = LocalAudiobookProgress.bookmarks[book.id].orEmpty()
            val (resumeIdx, resumePos) = LocalAudiobookProgress.resolveResume(book, saved)
            val fraction = LocalAudiobookProgress.progressFraction(book, saved)
            val remaining = LocalAudiobookProgress.remainingMs(book, saved)
            val hasStarted = saved != null && !saved.finished && (resumeIdx > 0 || resumePos > 0L)
            var tab by remember { mutableStateOf(0) }

            LazyColumn(
                contentPadding = PaddingValues(bottom = bottomBarsSpace()),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "hdr") {
                    Column(
                        Modifier.fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(headerTint(Color(0xFF422C1D), 0f), PageFade)))
                            .statusBarsPadding().padding(horizontal = 16.dp),
                    ) {
                        Spacer(Modifier.height(56.dp))
                        GlideImage(
                            model = book.artUri, contentDescription = null, contentScale = ContentScale.Crop,
                            loading = placeholder(R.drawable.placeholder), failure = placeholder(R.drawable.local_files_cover),
                            modifier = Modifier.align(Alignment.CenterHorizontally).size(192.dp).clip(RoundedCornerShape(8.dp)),
                        )
                        Text(book.title, color = AppText, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 20.dp))
                        Text(book.author, color = AppText.copy(alpha = 0.85f), fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
                        val chapCount = pluralStringResource(R.plurals.local_audiobook_chapters_count, book.chapters.size, book.chapters.size)
                        val timeText = when {
                            saved?.finished == true -> stringResource(R.string.local_audiobook_finished)
                            hasStarted -> stringResource(R.string.local_audiobook_left, formatReadableDuration(remaining))
                            else -> formatReadableDuration(book.totalDurationMs)
                        }
                        Text("$chapCount • $timeText", color = AppMuted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                        if (fraction > 0f) {
                            Box(
                                Modifier.padding(top = 10.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x33FFFFFF)),
                            ) {
                                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(AppAccent))
                            }
                        }
                        if (hasStarted) {
                            val chLabel = book.chapters.getOrNull(resumeIdx)?.title?.ifBlank {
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
                                        hasStarted -> LocalPlayer.play(book.chapters, resumeIdx, context = book.title, contextUri = ctxUri, startMs = resumePos)
                                        else -> LocalPlayer.play(book.chapters, 0, context = book.title, contextUri = ctxUri, startMs = 0L)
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
                                        LocalAudiobookProgress.reset(book.id)
                                        LocalPlayer.play(book.chapters, 0, context = book.title, contextUri = ctxUri, startMs = 0L)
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
                                    .clickable { showSleep = true }
                                    .padding(horizontal = 11.dp, vertical = 5.dp),
                            ) {
                                Icon(Icons.Outlined.Bedtime, null, tint = AppText, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(stringResource(R.string.aa_book_sleep_timer), color = AppText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            if (book.chapters.isNotEmpty()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(tone(0xFF282828))
                                        .clickable {
                                            val ch = book.chapters.getOrElse(resumeIdx) { book.chapters.first() }
                                            val pos = if (playingThisBook) SongPlayer.getCurrentPosition().coerceAtLeast(0L) else resumePos
                                            LocalAudiobookProgress.addBookmark(book.id, ch.uri.toString(), ch.title, pos)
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
                    }
                }
                item(key = "tabs") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TabLabel(
                            text = stringResource(R.string.show_tab_chapters),
                            selected = tab == 0,
                            modifier = Modifier.weight(1f),
                        ) { tab = 0 }
                        val bmLabel = if (bookmarks.isNotEmpty()) {
                            "${stringResource(R.string.open_audiobook_bookmarks)} (${bookmarks.size})"
                        } else {
                            stringResource(R.string.open_audiobook_bookmarks)
                        }
                        TabLabel(
                            text = bmLabel,
                            selected = tab == 1,
                            modifier = Modifier.weight(1f),
                        ) { tab = 1 }
                    }
                }
                if (tab == 1) {
                    if (bookmarks.isEmpty()) {
                        item(key = "bm-empty") {
                            Text(
                                stringResource(R.string.open_audiobook_bookmarks_empty),
                                color = AppMuted,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            )
                        }
                    } else {
                        items(bookmarks, key = { "bm:${it.id}" }) { bm ->
                            AudiobookBookmarkRow(
                                bookmark = bm,
                                onJump = {
                                    val targetIdx = book.chapters.indexOfFirst { ch ->
                                        "local:${ch.id}" == bm.chapterUri ||
                                            ch.uri.toString() == bm.chapterUri ||
                                            ch.title.equals(bm.chapterTitle, ignoreCase = true)
                                    }.coerceAtLeast(0)
                                    LocalPlayer.play(
                                        book.chapters,
                                        targetIdx,
                                        context = book.title,
                                        contextUri = ctxUri,
                                        startMs = bm.positionMs,
                                    )
                                },
                                onDelete = { LocalAudiobookProgress.removeBookmark(book.id, bm.id) },
                            )
                        }
                    }
                } else {
                    itemsIndexed(book.chapters, key = { _, ch -> "ch:${ch.id}" }) { index, ch ->
                        val current = playingThisBook && np.uri == "local:${ch.id}"
                        val isResumeTarget = !playingThisBook && hasStarted && index == resumeIdx
                        val isChapterDone = saved?.finished == true || (hasStarted && index < resumeIdx)
                        val chFraction = LocalAudiobookProgress.chapterProgressFraction(
                            chapterUri = ch.uri.toString(),
                            chapterDurationMs = ch.durationMs,
                            saved = saved,
                            chapterDone = isChapterDone,
                        ).let { frac ->
                            if (frac > 0f) frac
                            else LocalAudiobookProgress.chapterProgressFraction(
                                chapterUri = "local:${ch.id}",
                                chapterDurationMs = ch.durationMs,
                                saved = saved,
                                chapterDone = isChapterDone,
                            )
                        }
                        val active = current || isResumeTarget
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().pressable(0.97f) {
                                LocalPlayer.play(book.chapters, index, context = book.title, contextUri = ctxUri, startMs = 0L)
                            }.padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Text(
                                (index + 1).toString(),
                                color = if (active) AppAccent else AppMuted,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.width(30.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    ch.title.ifBlank { stringResource(R.string.local_audiobook_chapter_index, index + 1) },
                                    color = if (active) AppAccent else AppText,
                                    fontSize = 15.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (isResumeTarget && resumePos > 0L) {
                                    Text(
                                        formatClockTime(resumePos) + " / " + formatClockTime(ch.durationMs),
                                        color = AppAccent,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                } else if (ch.durationMs > 0L) {
                                    Text(
                                        formatClockTime(ch.durationMs),
                                        color = AppMuted,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                                if (!isChapterDone && chFraction in 0.01f..0.99f) {
                                    Box(
                                        Modifier
                                            .padding(top = 6.dp)
                                            .fillMaxWidth()
                                            .height(3.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(Color(0x33FFFFFF)),
                                    ) {
                                        Box(Modifier.fillMaxWidth(chFraction).fillMaxHeight().background(AppAccent))
                                    }
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            if (isChapterDone) {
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
                        }
                    }
                }
            }
        }
        FloatingBackButton(navController)
    }
}
