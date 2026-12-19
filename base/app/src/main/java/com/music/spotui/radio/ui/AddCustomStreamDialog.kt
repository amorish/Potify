package com.music.spotui.radio.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import com.music.spotui.radio.RadioCustomStreams
import com.music.spotui.radio.RadioFavoritesStore
import com.music.spotui.radio.RadioPlayer
import com.music.spotui.radio.YouTubeLiveStations
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppBorder
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppOnAccent
import com.music.spotui.ui.theme.AppSurface
import com.music.spotui.ui.theme.AppSurfaceElevated
import com.music.spotui.ui.theme.AppText
import kotlinx.coroutines.launch

private enum class AddStreamTab { STREAM_URL, YOUTUBE_LIVE }

/**
 * Modal for adding custom MP3/AAC streams, `.m3u8` / HLS playlists, HTTP cleartext URLs,
 * or 24/7 **YouTube Live Stations** (single live URL or playlist import).
 * Pasting a YouTube URL into the Stream URL field automatically switches to the YouTube Live tab.
 */
@Composable
fun AddCustomStreamDialog(
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(AddStreamTab.STREAM_URL) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("") }
    var country by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = AppText,
        unfocusedTextColor = AppText,
        focusedBorderColor = AppAccent,
        unfocusedBorderColor = AppBorder,
        cursorColor = AppAccent,
    )

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = AppSurface,
        title = {
            Text(stringResource(R.string.aa_radio_custom_title), color = AppText, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                // Tab switcher: Stream URL | YouTube Live
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(AppSurfaceElevated)
                        .padding(4.dp),
                ) {
                    listOf(
                        AddStreamTab.STREAM_URL to R.string.aa_yt_live_tab_stream,
                        AddStreamTab.YOUTUBE_LIVE to R.string.aa_yt_live_tab_youtube,
                    ).forEach { (item, labelRes) ->
                        val selected = tab == item
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (selected) AppAccent else Color.Transparent)
                                .clickable(enabled = !busy) {
                                    tab = item
                                    errorMessage = null
                                }
                                .padding(vertical = 7.dp),
                        ) {
                            Text(
                                text = stringResource(labelRes),
                                color = if (selected) AppOnAccent else AppText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                }

                if (tab == AddStreamTab.STREAM_URL) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.aa_radio_custom_name), fontSize = 12.sp) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { next ->
                            url = next
                            errorMessage = null
                            if (YouTubeLiveStations.isYouTubeUrl(next)) {
                                tab = AddStreamTab.YOUTUBE_LIVE
                            }
                        },
                        label = { Text(stringResource(R.string.aa_radio_custom_url), fontSize = 12.sp) },
                        placeholder = { Text("http:// or https://... (.m3u8 / .mp3)", fontSize = 12.sp, color = AppMuted) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        isError = errorMessage != null,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = genre,
                            onValueChange = { genre = it },
                            label = { Text(stringResource(R.string.aa_radio_custom_genre), fontSize = 11.5.sp) },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = country,
                            onValueChange = { country = it.take(3) },
                            label = { Text(stringResource(R.string.aa_radio_custom_country), fontSize = 11.5.sp) },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.weight(0.75f),
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it; errorMessage = null },
                        label = { Text(stringResource(R.string.aa_yt_live_url_label), fontSize = 12.sp) },
                        placeholder = { Text(stringResource(R.string.aa_yt_live_url_hint), fontSize = 11.sp, color = AppMuted) },
                        singleLine = true,
                        enabled = !busy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        isError = errorMessage != null,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.aa_yt_live_name_optional), fontSize = 12.sp) },
                        singleLine = true,
                        enabled = !busy,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (busy) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(Modifier.size(16.dp), color = AppAccent, strokeWidth = 2.dp)
                            Text(stringResource(R.string.aa_yt_live_checking), color = AppMuted, fontSize = 12.sp)
                        }
                    }
                }

                errorMessage?.let { msg ->
                    Text(msg, color = Color(0xFFF15E6C), fontSize = 12.sp)
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel), color = AppMuted)
            }
        },
        confirmButton = {
            Button(
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = AppAccent, contentColor = AppOnAccent),
                onClick = {
                    if (tab == AddStreamTab.STREAM_URL) {
                        val created = RadioCustomStreams.add(
                            name = name,
                            streamUrl = url,
                            genre = genre,
                            countryCode = country,
                        )
                        if (created == null) {
                            errorMessage = context.getString(R.string.aa_radio_custom_invalid)
                        } else {
                            Toast.makeText(context, R.string.aa_radio_custom_added, Toast.LENGTH_SHORT).show()
                            RadioPlayer.play(created)
                            onDismiss()
                        }
                    } else {
                        val trimmed = url.trim()
                        val playlistId = YouTubeLiveStations.parsePlaylistId(trimmed)
                        val videoId = YouTubeLiveStations.parseVideoId(trimmed)
                        if (playlistId == null && videoId == null) {
                            errorMessage = context.getString(R.string.aa_yt_live_invalid_url)
                            return@Button
                        }
                        busy = true
                        errorMessage = null
                        scope.launch {
                            if (playlistId != null) {
                                val res = YouTubeLiveStations.importPlaylist(trimmed)
                                busy = false
                                if (res.error != null) {
                                    errorMessage = context.getString(YouTubeLiveStations.userMessageRes(res.error))
                                } else if (res.saved.isEmpty()) {
                                    errorMessage = context.getString(
                                        R.string.aa_yt_live_playlist_none,
                                        res.skippedVod,
                                        res.skippedUnavailable,
                                    )
                                } else {
                                    res.saved.forEach { RadioFavoritesStore.add(it) }
                                    Toast.makeText(
                                        context,
                                        context.getString(
                                            R.string.aa_yt_live_playlist_summary,
                                            res.saved.size,
                                            res.skippedVod,
                                            res.skippedUnavailable,
                                        ),
                                        Toast.LENGTH_LONG,
                                    ).show()
                                    onDismiss()
                                }
                            } else if (videoId != null) {
                                when (val check = YouTubeLiveStations.resolveLive(videoId, fresh = true)) {
                                    is YouTubeLiveStations.LiveCheckResult.Live -> {
                                        val withName = if (name.isNotBlank()) check.station.copy(name = name.trim()) else check.station
                                        val saved = RadioCustomStreams.addYouTubeLive(withName)
                                        busy = false
                                        if (saved != null) {
                                            RadioFavoritesStore.add(saved)
                                            Toast.makeText(context, R.string.aa_yt_live_saved, Toast.LENGTH_SHORT).show()
                                            RadioPlayer.play(saved)
                                            onDismiss()
                                        } else {
                                            errorMessage = context.getString(R.string.aa_yt_live_invalid_url)
                                        }
                                    }
                                    is YouTubeLiveStations.LiveCheckResult.NotLiveVod -> {
                                        busy = false
                                        errorMessage = context.getString(R.string.aa_yt_live_not_live_vod)
                                    }
                                    is YouTubeLiveStations.LiveCheckResult.Failed -> {
                                        busy = false
                                        errorMessage = context.getString(YouTubeLiveStations.userMessageRes(check.kind))
                                    }
                                }
                            }
                        }
                    }
                },
            ) {
                Text(
                    stringResource(if (tab == AddStreamTab.YOUTUBE_LIVE) R.string.aa_yt_live_check_and_save else R.string.aa_theme_apply),
                    fontWeight = FontWeight.Bold,
                )
            }
        },
    )
}
