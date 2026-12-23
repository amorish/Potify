package com.music.spotui.ui.components

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.integration.compose.placeholder
import com.music.spotui.data.api.EditablePlaylist
import com.music.spotui.data.api.SpotifySync
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.local.LocalPlaylists
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Intuitive "Add to Playlist" bottom sheet with:
 * - "+ New Playlist" action button at top.
 * - Multi-select checkboxes showing existing playlist membership.
 * - Instant add/remove toggles with feedback toast and Undo option.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalGlideComposeApi::class)
@Composable
fun AddToPlaylistSheet(
    song: SongsModel,
    context: Context,
    onDismiss: () -> Unit,
    excludePlaylistId: String? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    var creatingPlaylist by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    // Membership state: playlistId -> inPlaylist (Boolean)
    val membership = remember { mutableStateMapOf<String, Boolean>() }

    val (pager, shown) = rememberPagedPlaylists(
        flat = true,
        listState = listState,
        query = query,
        exclude = { it.id == excludePlaylistId },
    )
    val playlists = pager.items

    // Query initial membership for visible playlists
    LaunchedEffect(playlists, song.spotifyTrackId) {
        if (playlists.isNullOrEmpty() || song.spotifyTrackId.isBlank()) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            for (pl in playlists) {
                if (pl.id !in membership) {
                    val ids = SpotifySync.playlistTrackIds(context, pl.id)
                    val contains = ids.contains(song.spotifyTrackId)
                    withContext(Dispatchers.Main) { membership[pl.id] = contains }
                }
            }
        }
    }

    fun togglePlaylist(playlist: EditablePlaylist) {
        val currentlyIn = membership[playlist.id] == true
        val targetIn = !currentlyIn
        membership[playlist.id] = targetIn

        val trackId = song.spotifyTrackId
        val cb: (Boolean) -> Unit = { ok ->
            Handler(Looper.getMainLooper()).post {
                if (!ok) {
                    membership[playlist.id] = currentlyIn
                    Toast.makeText(context, context.getString(R.string.playlist_change_refused), Toast.LENGTH_SHORT).show()
                } else {
                    val msg = if (targetIn) {
                        context.getString(R.string.local_added_to, playlist.name)
                    } else {
                        context.getString(R.string.context_menu_remove_from_playlist)
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
        }

        if (targetIn) {
            SpotifySync.addTrackToPlaylist(context, playlist.id, trackId, cb)
        } else {
            SpotifySync.removeTrackFromPlaylist(context, playlist.id, trackId, cb)
        }
    }

    fun createNewPlaylistAndAdd(name: String) {
        if (name.isBlank()) return
        creatingPlaylist = false
        val p = LocalPlaylists.create(name.trim())
        val track = com.music.spotui.data.local.LocalTrack(
            id = song.id.toLong(),
            uri = android.net.Uri.parse(song.url),
            title = song.title,
            artist = song.singer,
            album = song.album,
            durationMs = song.durationMs.toLong(),
            artUri = android.net.Uri.parse(song.coverUri),
        )
        LocalPlaylists.add(p.id, track)
        Toast.makeText(context, context.getString(R.string.local_added_to, p.name), Toast.LENGTH_SHORT).show()
    }

    com.music.spotui.ui.components.LookSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = tone(0xFF1A1A1A),
    ) {
        Column(modifier = Modifier.navigationBarsPadding().imePadding()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Text(
                    stringResource(R.string.context_menu_add_to_another_playlist),
                    color = AppText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }

            if (creatingPlaylist) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                ) {
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        placeholder = { Text(stringResource(R.string.local_new_playlist), color = AppMuted) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { createNewPlaylistAndAdd(newPlaylistName) }),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.playlist_save),
                        color = AppAccent,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable { createNewPlaylistAndAdd(newPlaylistName) }
                            .padding(8.dp),
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { creatingPlaylist = true; newPlaylistName = "" }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = null,
                        tint = AppAccent,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    Text(
                        stringResource(R.string.local_new_playlist),
                        color = AppAccent,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            FindInListField(
                query = query,
                onQuery = { query = it },
                hint = stringResource(R.string.add_to_playlist_search_hint),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )

            val list = playlists
            AnimatedContent(
                targetState = list == null,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "addToPlaylistLoading",
            ) { loading ->
                when {
                    loading -> PlaylistPickerSkeleton(rows = 5)
                    shown.isEmpty() && !pager.hasMore -> Text(
                        stringResource(if (list.isNullOrEmpty()) R.string.add_to_playlist_empty else R.string.add_to_playlist_no_match, query.trim()),
                        color = androidx.compose.ui.graphics.Color.Gray, fontSize = 14.sp,
                        modifier = Modifier.padding(20.dp, 12.dp),
                    )
                    else -> LazyColumn(state = listState, modifier = Modifier.heightIn(max = 400.dp).padding(top = 4.dp)) {
                        items(shown.size, key = { shown[it].id }) { i ->
                            val pl = shown[i]
                            val isChecked = membership[pl.id] == true
                            PickRowWithCheckbox(
                                playlist = pl,
                                isChecked = isChecked,
                                onToggle = { togglePlaylist(pl) },
                            )
                        }
                        item(key = "paging-footer") { PagingFooter(pager.loadingMore) }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun PickRowWithCheckbox(
    playlist: EditablePlaylist,
    isChecked: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        GlideImage(
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)),
            model = playlist.imageUrl,
            contentScale = ContentScale.Crop,
            failure = placeholder(R.drawable.placeholder),
            loading = placeholder(R.drawable.placeholder),
            contentDescription = "",
        )
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(
                playlist.name,
                color = AppText,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                pluralStringResource(R.plurals.liked_songs_header_metadata_text, playlist.trackCount, playlist.trackCount),
                color = androidx.compose.ui.graphics.Color.Gray,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Checkbox(
            checked = isChecked,
            onCheckedChange = { onToggle() },
            colors = CheckboxDefaults.colors(
                checkedColor = AppAccent,
                uncheckedColor = AppMuted,
            ),
        )
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun PickRow(
    playlist: EditablePlaylist,
    onClick: () -> Unit,
) {
    PickRow(
        name = playlist.name,
        detail = pluralStringResource(R.plurals.liked_songs_header_metadata_text, playlist.trackCount, playlist.trackCount),
        cover = playlist.imageUrl,
        onClick = onClick,
    )
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun PickRow(
    name: String,
    detail: String,
    cover: String?,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        GlideImage(
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)),
            model = cover,
            contentScale = ContentScale.Crop,
            failure = placeholder(R.drawable.placeholder),
            loading = placeholder(R.drawable.placeholder),
            contentDescription = "",
        )
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(
                name,
                color = AppText,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                detail,
                color = Color.Gray,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
