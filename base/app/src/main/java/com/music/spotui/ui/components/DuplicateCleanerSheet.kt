package com.music.spotui.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import app.myspoti.host.android.MyspotiRuntime
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.music.spotui.data.api.Api
import com.music.spotui.data.api.PlaylistDuplicates
import com.music.spotui.data.entity.ContextPageModel
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppDestructive
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Duplicate Cleaner sheet for own/editable playlists: finds both exact track-ID duplicates and
 * remaster/deluxe/alternate-release matches via [PlaylistDuplicates], lets the user pick which
 * copy to keep per group, and removes the rest in one batch.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalGlideComposeApi::class)
@Composable
fun DuplicateCleanerSheet(
    page: ContextPageModel,
    onDismiss: () -> Unit,
    onRemoved: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exactOnly by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }

    val likedIds = remember(SongPlayer.library.size) {
        SongPlayer.library.entries
            .filter { it.value && it.key.startsWith("spotify:track:") }
            .map { it.key.removePrefix("spotify:track:") }
            .toSet()
    }
    val groups = remember(page.tracks, exactOnly, likedIds) {
        PlaylistDuplicates.scan(page.tracks, exactOnly = exactOnly, likedIds = likedIds)
    }
    val chosenKeep = remember(groups) {
        mutableStateMapOf<String, Int>().apply {
            groups.forEach { put(it.key, it.defaultKeepIndex) }
        }
    }
    val rowsToRemove = remember(groups, chosenKeep.toMap()) {
        groups.flatMap { g ->
            val keep = chosenKeep[g.key] ?: g.defaultKeepIndex
            g.items.filter { it.index != keep }.map { it.song }
        }
    }

    LookSheet(
        onDismissRequest = { if (!removing) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = tone(0xFF1F1F1F),
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.86f).navigationBarsPadding()) {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = stringResource(R.string.dup_cleaner_title),
                    color = AppText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (groups.isEmpty()) stringResource(R.string.dup_cleaner_none)
                    else stringResource(R.string.dup_cleaner_summary, rowsToRemove.size, groups.size),
                    color = AppMuted,
                    fontSize = 13.sp,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChipPill(
                        label = stringResource(R.string.dup_cleaner_all),
                        selected = !exactOnly,
                    ) { exactOnly = false }
                    FilterChipPill(
                        label = stringResource(R.string.dup_cleaner_exact_only),
                        selected = exactOnly,
                    ) { exactOnly = true }
                }
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = AppText.copy(alpha = 0.08f))

            if (groups.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.dup_cleaner_none_detail),
                        color = AppMuted,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            } else {
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(groups, key = { it.key }) { g ->
                        val keepIdx = chosenKeep[g.key] ?: g.defaultKeepIndex
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Text(
                                text = stringResource(
                                    if (g.exact) R.string.dup_cleaner_group_exact else R.string.dup_cleaner_group_variant,
                                    g.items.size,
                                ),
                                color = AppMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                            )
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(AppText.copy(alpha = 0.05f)),
                            ) {
                                g.items.forEachIndexed { i, item ->
                                    val kept = item.index == keepIdx
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !removing) { chosenKeep[g.key] = item.index }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                    ) {
                                        GlideImage(
                                            model = item.song.coverUri,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(4.dp)),
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                item.song.title,
                                                color = if (kept) AppText else AppMuted,
                                                fontSize = 14.sp,
                                                fontWeight = if (kept) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            val sub = listOf(item.song.singer, item.song.album)
                                                .filter { it.isNotBlank() }.joinToString(" • ")
                                            if (sub.isNotBlank()) Text(
                                                sub,
                                                color = AppMuted.copy(alpha = 0.8f),
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        if (kept) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(AppAccent.copy(alpha = 0.16f))
                                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                            ) {
                                                Icon(
                                                    Icons.Filled.CheckCircle,
                                                    contentDescription = null,
                                                    tint = AppAccent,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    stringResource(R.string.dup_cleaner_keep),
                                                    color = AppAccent,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                        } else {
                                            Icon(
                                                Icons.Outlined.Delete,
                                                contentDescription = stringResource(R.string.dup_cleaner_remove_tag),
                                                tint = AppDestructive.copy(alpha = 0.85f),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    if (i < g.items.lastIndex) HorizontalDivider(color = AppText.copy(alpha = 0.06f))
                                }
                            }
                        }
                    }
                }
            }

            if (groups.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Button(
                        onClick = {
                            if (removing || rowsToRemove.isEmpty()) return@Button
                            removing = true
                            val targetUids = rowsToRemove.mapNotNull { it.rowUid.takeIf(String::isNotBlank) }
                            val targetIds = rowsToRemove.map { it.spotifyTrackId }.toSet()
                            val playlistId = page.uri.substringAfterLast(':')
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val uids = if (targetUids.size == rowsToRemove.size) {
                                            targetUids
                                        } else {
                                            // Fall back to reading live row UIDs when cached rows lacked uids.
                                            val live = ArrayList<app.myspoti.api.Track>()
                                            var offset = 0
                                            while (true) {
                                                val p = MyspotiRuntime.api.playlists.tracks(page.uri, offset, 100)
                                                live += p.items
                                                offset = p.nextOffset ?: break
                                            }
                                            val dropCounts = rowsToRemove.groupingBy { it.spotifyTrackId }.eachCount().toMutableMap()
                                            val out = ArrayList<String>()
                                            for (t in live.asReversed()) {
                                                val id = t.uri.substringAfterLast(':')
                                                val left = dropCounts[id] ?: 0
                                                val uid = t.uid
                                                if (left > 0 && id in targetIds && !uid.isNullOrBlank()) {
                                                    out += uid
                                                    dropCounts[id] = left - 1
                                                }
                                            }
                                            out
                                        }
                                        check(uids.isNotEmpty()) { "no row uids" }
                                        uids.chunked(50).forEach { chunk ->
                                            MyspotiRuntime.api.playlists.removeTracks(page.uri, chunk)
                                        }
                                        Api.invalidatePlaylist(playlistId)
                                    }.isSuccess
                                }
                                removing = false
                                if (ok) {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.dup_cleaner_removed, rowsToRemove.size),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                    onRemoved()
                                    onDismiss()
                                } else {
                                    Toast.makeText(context, R.string.playlist_change_refused, Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        enabled = !removing && rowsToRemove.isNotEmpty(),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = AppAccent, contentColor = Color.Black),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        if (removing) {
                            CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        } else {
                            Text(
                                stringResource(R.string.dup_cleaner_action, rowsToRemove.size),
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChipPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) AppAccent else AppText.copy(alpha = 0.1f))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            color = if (selected) Color.Black else AppText,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}
