package com.music.spotui.ui.components

import com.music.spotui.ui.theme.tone
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.AppMuted

import androidx.compose.ui.res.stringResource

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.integration.compose.placeholder
import app.myspoti.engine.R
import androidx.compose.ui.res.pluralStringResource
import com.music.spotui.data.api.SpotifySync
import com.music.spotui.data.entity.SongsModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val SpotifyGreen: Color get() = com.music.spotui.ui.theme.AppAccent

/**
 * Spotify's "Saved in" sheet: Liked Songs plus every user playlist, each row
 * toggling the track in/out of it (mirrored to the real Spotify account), and a
 * stringResource(R.string.add_to_playlist_new_playlist_button_text) action that creates one on Spotify with the track in it.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalGlideComposeApi::class)
@Composable
fun SavedInSheet(
    song: SongsModel,
    context: Context,
    onDismiss: () -> Unit,
    onLikedChanged: (Boolean) -> Unit = {},
    knownLiked: Boolean? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isEpisode = remember(song.url, song.spotifyTrackId) {
        song.url.startsWith("episode:") ||
            song.url.startsWith("spotify:episode:") ||
            song.spotifyTrackId.startsWith("episode:")
    }
    val trackId = remember(song.spotifyTrackId, song.url, isEpisode) {
        if (isEpisode) ""
        else song.spotifyTrackId.ifBlank { song.url.takeIf { it.startsWith("spotify:track:") }.orEmpty() }
            .substringAfterLast(':')
            .trim()
    }
    val episodeId = remember(song.spotifyTrackId, song.url, isEpisode) {
        if (!isEpisode) ""
        else song.url.ifBlank { song.spotifyTrackId }.substringAfterLast(':').trim()
    }
    val trackUri = remember(trackId) { if (trackId.isNotBlank()) "spotify:track:$trackId" else "" }
    val episodeUri = remember(episodeId) { if (episodeId.isNotBlank()) "spotify:episode:$episodeId" else "" }
    val saveUri = if (isEpisode) episodeUri else trackUri
    val likedLabel = stringResource(R.string.collection_liked_songs_title)
    val episodesLabel = stringResource(R.string.your_episodes_title)
    var liked by remember(saveUri, knownLiked) {
        mutableStateOf(
            if (saveUri.isNotBlank()) com.music.spotui.di.SongPlayer.library[saveUri] ?: (knownLiked == true)
            else false,
        )
    }
    LaunchedEffect(saveUri) {
        if (saveUri.isNotBlank() && com.music.spotui.di.SongPlayer.library[saveUri] == null) {
            val saved = withContext(Dispatchers.IO) {
                com.music.spotui.di.SongPlayer.libraryContains(listOf(saveUri))
            }
            liked = saveUri in saved || (knownLiked == true && com.music.spotui.di.SongPlayer.library[saveUri] != false)
        } else if (saveUri.isNotBlank()) {
            liked = com.music.spotui.di.SongPlayer.library[saveUri] == true
        }
    }
    // playlistId → does it contain this track (filled lazily per row).
    val membership = remember { mutableStateMapOf<String, Boolean>() }
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    // Folders opened so far (uri to name); the last one is shown.
    val folders = remember { androidx.compose.runtime.mutableStateListOf<Pair<String, String>>() }
    val folder = folders.lastOrNull()
    val showLikedRow = !isEpisode && folder == null && trackUri.isNotBlank() && (query.isBlank() || matchesFind(query, likedLabel))
    val showEpisodesRow = isEpisode && folder == null && episodeUri.isNotBlank() && (query.isBlank() || matchesFind(query, episodesLabel))
    val listState = rememberLazyListState()
    val (pager, shown) = rememberPagedPlaylists(folderUri = folder?.first, flat = false, listState = listState, query = query)
    val playlists = pager.items
    androidx.activity.compose.BackHandler(enabled = folders.isNotEmpty()) {
        query = ""
        folders.removeAt(folders.lastIndex)
    }

    fun createNow() {
        val name = newName.trim().ifBlank { context.getString(R.string.my_playlist) }
        creating = false
        newName = ""
        SpotifySync.createPlaylistWithTrack(context, name, trackId, folderUri = folder?.first)
        onDismiss()
    }

    com.music.spotui.ui.components.LookSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = tone(0xFF1A1A1A),
    ) {
        Column(modifier = Modifier.navigationBarsPadding().imePadding()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp, 4.dp, 20.dp, 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f, fill = false)) {
                    if (folder != null) Icon(
                        Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = AppText,
                        modifier = Modifier.padding(end = 12.dp).size(24.dp).clickable {
                            query = ""
                            folders.removeAt(folders.lastIndex)
                        },
                    )
                    Text(folder?.second ?: stringResource(R.string.add_to_playlist_saved_in_section_header), color = AppText,
                        fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    stringResource(R.string.add_to_playlist_new_playlist_button_text),
                    color = SpotifyGreen,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { creating = true },
                )
            }

            if (creating) {
                TextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.playlist_name), color = Color.Gray) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { createNow() }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = tone(0xFF2A2A2A),
                        unfocusedContainerColor = tone(0xFF2A2A2A),
                        focusedTextColor = AppText,
                        unfocusedTextColor = AppText,
                        cursorColor = SpotifyGreen,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp, 0.dp, 20.dp, 8.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
                Row(modifier = Modifier.padding(20.dp, 0.dp, 20.dp, 8.dp)) {
                    Text(
                        stringResource(R.string.create_playlist_create_button),
                        color = SpotifyGreen,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { createNow() },
                    )
                    Spacer(Modifier.width(24.dp))
                    Text(
                        stringResource(R.string.add_to_playlist_button_cancel),
                        color = Color.Gray,
                        fontSize = 14.sp,
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { creating = false; newName = "" },
                    )
                }
            }

            FindInListField(
                query = query,
                onQuery = { query = it },
                hint = stringResource(R.string.add_to_playlist_search_hint),
                modifier = Modifier.padding(horizontal = 20.dp),
            )

            AnimatedContent(
                targetState = playlists == null,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "savedInLoading",
            ) { loading ->
                when {
                    loading && !showLikedRow && !showEpisodesRow -> PlaylistPickerSkeleton(rows = 5)
                    playlists.isNullOrEmpty() && !showLikedRow && !showEpisodesRow -> Text(
                        stringResource(R.string.add_to_playlist_empty),
                        color = Color.Gray, fontSize = 14.sp, modifier = Modifier.padding(20.dp, 12.dp),
                    )
                    shown.isEmpty() && !pager.hasMore && !showLikedRow && !showEpisodesRow -> Text(
                        stringResource(R.string.add_to_playlist_no_match, query.trim()),
                        color = Color.Gray, fontSize = 14.sp, modifier = Modifier.padding(20.dp, 12.dp),
                    )
                    else -> LazyColumn(state = listState, modifier = Modifier.heightIn(max = 420.dp).padding(top = 4.dp)) {
                    if (showEpisodesRow) {
                        item(key = "your-episodes-row") {
                            SavedInRow(
                                name = episodesLabel,
                                subtitle = "",
                                saved = liked,
                                cover = {
                                    androidx.compose.foundation.Image(
                                        painter = androidx.compose.ui.res.painterResource(R.drawable.episodes_cover),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(4.dp)),
                                    )
                                },
                            ) {
                                val next = !liked
                                liked = next
                                com.music.spotui.di.SongPlayer.setSaved(episodeUri, next)
                                onLikedChanged(next)
                                val text = if (next) context.getString(R.string.local_added_to, episodesLabel)
                                else context.getString(R.string.removed_from, episodesLabel)
                                android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    if (showLikedRow) {
                        item(key = "liked-songs-row") {
                            SavedInRow(
                                name = likedLabel,
                                subtitle = "",
                                saved = liked,
                                isLikedRow = true,
                                cover = {
                                    GlideImage(
                                        model = com.music.spotui.data.api.Api.HomeCache.LIKED_COVER,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        failure = placeholder(R.drawable.ic_liked_songs_s),
                                        loading = placeholder(R.drawable.ic_liked_songs_s),
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(4.dp)),
                                    )
                                },
                            ) {
                                val next = !liked
                                liked = next
                                com.music.spotui.di.SongPlayer.setSaved(trackUri, next)
                                onLikedChanged(next)
                                val text = if (next) context.getString(R.string.local_added_to, likedLabel)
                                else context.getString(R.string.removed_from, likedLabel)
                                android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    if (loading) {
                        item(key = "playlists-skeleton") { PlaylistPickerSkeleton(rows = 4) }
                    }
                    items(shown.size, key = { shown[it].folderUri ?: shown[it].id }) { i ->
                        val pl = shown[i]
                        if (pl.isFolder) {
                            FolderRow(pl.name, pluralStringResource(R.plurals.add_to_playlist_folder_subtitle_playlists_count, pl.trackCount, pl.trackCount.toString())) {
                                query = ""
                                folders.add(pl.folderUri!! to pl.name)
                            }
                            return@items
                        }
                        // Resolve membership lazily (cached per session in SpotifySync).
                        LaunchedEffect(pl.id, trackId) {
                            if (membership[pl.id] == null && trackId.isNotBlank()) {
                                membership[pl.id] = withContext(Dispatchers.IO) {
                                    SpotifySync.playlistTrackIds(context, pl.id).contains(trackId)
                                }
                            }
                        }
                        val saved = membership[pl.id] == true
                        SavedInRow(
                            name = pl.name,
                            subtitle = pluralStringResource(R.plurals.liked_songs_header_metadata_text, pl.trackCount, pl.trackCount),
                            saved = saved,
                            cover = {
                                GlideImage(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    model = pl.imageUrl,
                                    contentScale = ContentScale.Crop,
                                    failure = placeholder(R.drawable.placeholder),
                                    loading = placeholder(R.drawable.placeholder),
                                    contentDescription = "",
                                )
                            },
                        ) {
                            if (trackId.isBlank()) return@SavedInRow
                            membership[pl.id] = !saved
                            // Refused by Spotify: back to the real state, and say so.
                            // Done or refused: say it, so nobody has to open the playlist to check.
                            val done: (Boolean) -> Unit = { ok ->
                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                    if (!ok) membership[pl.id] = saved
                                    val text = when {
                                        !ok -> context.getString(R.string.playlist_change_refused)
                                        saved -> context.getString(R.string.removed_from, pl.name)
                                        else -> context.getString(R.string.local_added_to, pl.name)
                                    }
                                    android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                            if (saved) SpotifySync.removeTrackFromPlaylist(context, pl.id, trackId, done)
                            else SpotifySync.addTrackToPlaylist(context, pl.id, trackId, done)
                        }
                    }
                    item(key = "paging-footer") { PagingFooter(pager.loadingMore) }
                }
                }
            }
            // Spotify's own "Done": closes the sheet once the changes are made.
            Box(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.done),
                    color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(SpotifyGreen)
                        .clickable(onClick = onDismiss).padding(horizontal = 36.dp, vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun FolderRow(name: String, subtitle: String, onOpen: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)).background(tone(0xFF333333)),
        ) {
            Icon(Icons.Outlined.Folder, contentDescription = null, tint = AppMuted, modifier = Modifier.size(24.dp))
        }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(name, color = AppText, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = AppMuted, fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = AppMuted)
    }
}

@Composable
private fun SavedInRow(
    name: String,
    subtitle: String,
    saved: Boolean,
    isLikedRow: Boolean = false,
    cover: @Composable () -> Unit,
    onToggle: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onToggle() }
            .padding(20.dp, 8.dp),
    ) {
        cover()
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 14.dp, end = 8.dp),
        ) {
            Text(name, color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) {
                Text(subtitle, color = Color.Gray, fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
        if (isLikedRow) {
            com.music.spotui.ui.screens.LikeButton(
                liked = saved,
                size = 24.dp,
                trackKey = name,
                unlikedTint = AppMuted,
                onClick = onToggle,
            )
        } else {
            AnimatedAddCheckIcon(
                added = saved,
                addedIcon = Icons.Default.CheckCircle,
                unaddedIcon = Icons.Outlined.AddCircleOutline,
                addedContentDescription = stringResource(R.string.curation_button_saved_text),
                unaddedContentDescription = stringResource(R.string.add_to_playlist_new_playlist_button_text),
                addedTint = SpotifyGreen,
                unaddedTint = AppMuted,
                size = 26.dp,
                itemKey = name,
            )
        }
    }
}
