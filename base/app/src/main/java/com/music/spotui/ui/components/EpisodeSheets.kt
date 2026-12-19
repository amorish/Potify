package com.music.spotui.ui.components

import com.music.spotui.ui.theme.tone
import com.music.spotui.ui.theme.AppText

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowCircleDown
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Done
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Podcasts
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.offline.OfflineStatus
import com.music.spotui.data.offline.OfflineStore
import com.music.spotui.data.offline.PodcastDownloader
import com.music.spotui.data.offline.episodeKeyOf
import com.music.spotui.di.SongPlayer

private val Accent: Color get() = com.music.spotui.ui.theme.AppAccent
private val Sheet: Color get() = tone(0xFF1F1F1F)

/** "episode:<id>" — an episode has no track id; the downloader and the library key on this. */
val SongsModel.episodeKey: String? get() = episodeKeyOf(this)

/** Spotify's episode uri, as the page's own menu hands it around. */
val SongsModel.spotifyUri: String get() = if (url.startsWith("spotify:")) url else "spotify:$url"

/**
 * The row's download control: outlined arrow, progress ring, green disc when kept. A tap
 * downloads, cancels or removes — as the button in the official row does.
 */
@Composable
fun EpisodeDownloadButton(song: SongsModel, size: Dp = 26.dp) {
    val context = LocalContext.current
    val key = song.episodeKey ?: return
    val status = OfflineStore.statusOf(key)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size + 14.dp).clip(CircleShape).clickable {
            when (status) {
                OfflineStatus.Done -> {
                    PodcastDownloader.remove(key)
                    Toast.makeText(context, context.getString(R.string.toast_undownload), Toast.LENGTH_SHORT).show()
                }
                OfflineStatus.Queued, is OfflineStatus.Downloading -> PodcastDownloader.cancel(key)
                else -> PodcastDownloader.enqueue(song)
            }
        },
    ) {
        when (status) {
            null -> Icon(Icons.Outlined.Download, stringResource(R.string.episode_download), tint = AppText.copy(alpha = 0.85f), modifier = Modifier.size(size))
            else -> DownloadBadge(status, size = size)
        }
    }
}

/** The episode's own "…" menu matching Spotify's episode action bottom sheet. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalGlideComposeApi::class)
@Composable
fun EpisodeOptionsSheet(
    song: SongsModel,
    finished: Boolean,
    onPlay: () -> Unit = {},
    onMarkFinished: (Boolean) -> Unit,
    publisher: String = song.publisher,
    onAddToPlaylist: (() -> Unit)? = null,
    onGoToQueue: (() -> Unit)? = null,
    onGoToPodcast: (() -> Unit)? = null,
    /** The episode page: shown only where there is a page to open. */
    onOpen: (() -> Unit)? = null,
    onAddBookmark: (() -> Unit)? = null,
    onViewBookmarks: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    @Suppress("UNUSED_PARAMETER") val unused = onPlay
    val context = LocalContext.current
    val key = song.episodeKey
    val status = key?.let { OfflineStore.statusOf(it) }
    // The + / ✓ follows Spotify's library: ask once for this episode's saved state.
    androidx.compose.runtime.LaunchedEffect(song.url) { SongPlayer.requestSaved(song.spotifyUri) }
    val saved = SongPlayer.library[song.spotifyUri] == true
    val subtitleText = remember(song.singer, publisher) {
        listOf(song.singer.trim(), publisher.trim())
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" • ")
    }
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    com.music.spotui.ui.components.LookSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Sheet,
    ) {
        Column(
            Modifier
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(20.dp, 4.dp, 20.dp, 16.dp)) {
                GlideImage(
                    model = song.coverUri,
                    contentDescription = "",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(4.dp)),
                )
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(song.title, color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (subtitleText.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(subtitleText, color = AppText.copy(alpha = 0.65f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            SheetAction(Icons.Outlined.Share, stringResource(R.string.a11y_share)) {
                onDismiss()
                shareEpisode(context, song)
            }
            SheetAction(
                if (saved) Icons.Default.Check else Icons.Outlined.Add,
                stringResource(if (saved) R.string.episode_unsave else R.string.episode_save),
            ) {
                SongPlayer.setSaved(song.spotifyUri, !saved)
                onDismiss()
            }
            if (onAddToPlaylist != null) {
                SheetAction(Icons.AutoMirrored.Outlined.PlaylistAdd, stringResource(R.string.context_menu_add_to_playlist)) {
                    onDismiss()
                    onAddToPlaylist()
                }
            }
            if (!song.isChapter) when {
                status == OfflineStatus.Done -> SheetAction(Icons.Outlined.DeleteOutline, stringResource(R.string.episode_download_remove)) {
                    key?.let { PodcastDownloader.remove(it) }
                    Toast.makeText(context, context.getString(R.string.toast_undownload), Toast.LENGTH_SHORT).show()
                    onDismiss()
                }
                status == OfflineStatus.Queued || status is OfflineStatus.Downloading ->
                    SheetAction(Icons.Outlined.ArrowCircleDown, stringResource(R.string.download_cancel)) {
                        key?.let { PodcastDownloader.cancel(it) }
                        onDismiss()
                    }
                else -> SheetAction(Icons.Outlined.ArrowCircleDown, stringResource(R.string.episode_download)) {
                    PodcastDownloader.enqueue(song)
                    onDismiss()
                }
            }
            if (finished) {
                SheetAction(Icons.Outlined.Undo, stringResource(R.string.episode_mark_unplayed)) {
                    onMarkFinished(false)
                    Toast.makeText(context, context.getString(R.string.episode_marked_unplayed), Toast.LENGTH_SHORT).show()
                    onDismiss()
                }
            } else {
                SheetAction(Icons.Outlined.Done, stringResource(R.string.episode_mark_played)) {
                    onMarkFinished(true)
                    Toast.makeText(context, context.getString(R.string.episode_marked_played), Toast.LENGTH_SHORT).show()
                    onDismiss()
                }
            }
            SheetAction(Icons.AutoMirrored.Outlined.PlaylistPlay, stringResource(R.string.episode_play_next)) {
                if (SongPlayer.playNextEpisode(song)) {
                    Toast.makeText(context, context.getString(R.string.episode_playing_next), Toast.LENGTH_SHORT).show()
                }
                onDismiss()
            }
            SheetAction(Icons.AutoMirrored.Outlined.QueueMusic, stringResource(R.string.episode_add_queue)) {
                SongPlayer.addEpisodeToQueue(song)
                Toast.makeText(context, context.getString(R.string.episode_added_to_queue), Toast.LENGTH_SHORT).show()
                onDismiss()
            }
            if (onGoToQueue != null) {
                SheetAction(Icons.AutoMirrored.Outlined.PlaylistPlay, stringResource(R.string.episode_go_to_queue)) {
                    onDismiss()
                    onGoToQueue()
                }
            }
            if (onGoToPodcast != null) {
                SheetAction(Icons.Outlined.Podcasts, stringResource(R.string.episode_go_to_podcast)) {
                    onDismiss()
                    onGoToPodcast()
                }
            }
            if (onAddBookmark != null) {
                SheetAction(Icons.Outlined.BookmarkAdd, stringResource(R.string.open_audiobook_add_bookmark)) {
                    onDismiss()
                    onAddBookmark()
                }
            }
            if (onViewBookmarks != null) {
                SheetAction(Icons.Outlined.Bookmarks, stringResource(R.string.open_audiobook_chapters_and_bookmarks)) {
                    onDismiss()
                    onViewBookmarks()
                }
            }
            if (onOpen != null) {
                SheetAction(Icons.Outlined.Info, stringResource(R.string.episode_go_to_episode)) {
                    onDismiss()
                    onOpen()
                }
            }
        }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = AppText.copy(alpha = 0.9f), modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, color = AppText, fontSize = 15.sp)
    }
}

/** Shares the episode's title and link via Android's share sheet. */
fun shareEpisode(context: Context, song: SongsModel) {
    val id = song.url.substringAfter(':')
    val kind = if (song.isChapter) "chapter" else "episode"
    val link = "https://open.spotify.com/$kind/$id"
    val body = if (song.title.isNotBlank()) "${song.title}\n$link" else link
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        if (song.title.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, song.title)
        putExtra(Intent.EXTRA_TEXT, body)
    }
    runCatching { context.startActivity(Intent.createChooser(send, context.getString(R.string.a11y_share))) }
}

private val HTML_TAG_REGEX = Regex("<[^>]*>")
private val WHITESPACE_REGEX = Regex("\\s+")

/** Strips HTML markup and collapses extra line breaks/spaces for 2-line card previews. */
fun cleanEpisodeDescription(raw: String): String {
    if (raw.isBlank()) return ""
    val noTags = raw
        .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("</p\\s*>", RegexOption.IGNORE_CASE), " ")
        .replace(HTML_TAG_REGEX, " ")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&#x27;", "'")
    return noTags.replace(WHITESPACE_REGEX, " ").trim()
}

/** "Today", "Yesterday", or "1 Oct" (with year if older than this year) from Spotify's ISO date. */
fun episodeRelativeDateLabel(
    iso: String,
    todayLabel: String,
    yesterdayLabel: String,
    today: java.time.LocalDate = java.time.LocalDate.now(),
): String {
    if (iso.isBlank()) return ""
    return runCatching {
        val date = java.time.LocalDate.parse(iso.take(10))
        when (date) {
            today -> todayLabel
            today.minusDays(1) -> yesterdayLabel
            else -> {
                val pattern = if (date.year == today.year) "d MMM" else "d MMM yyyy"
                date.format(java.time.format.DateTimeFormatter.ofPattern(pattern, java.util.Locale.getDefault()))
            }
        }
    }.getOrDefault("")
}

@Composable
fun rememberRelativeEpisodeDate(iso: String): String {
    val todayLabel = stringResource(R.string.episode_date_today)
    val yesterdayLabel = stringResource(R.string.episode_date_yesterday)
    return remember(iso, todayLabel, yesterdayLabel) {
        episodeRelativeDateLabel(iso, todayLabel, yesterdayLabel)
    }
}

/** "24 juil." from Spotify's ISO date; "" when the date is missing. */
fun episodeDateLabel(iso: String): String {
    if (iso.isBlank()) return ""
    return runCatching {
        val date = java.time.LocalDate.parse(iso.take(10))
        date.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.getDefault()))
    }.getOrDefault("")
}

/** Compact episode duration: "1h 10min" or "13min". */
@Composable
fun episodeDurationCompact(durationMs: Int): String {
    val totalMin = ((durationMs + 30_000L) / 60_000L).coerceAtLeast(1L).toInt()
    val hours = totalMin / 60
    val mins = totalMin % 60
    return if (hours > 0) stringResource(R.string.episode_duration_hours_minutes, hours, mins)
    else stringResource(R.string.episode_duration_minutes_compact, mins)
}

/** Compact remaining time: "1h 12min left" or "12min left". */
@Composable
fun episodeTimeLeftCompact(remainingMs: Long): String {
    val totalMin = ((remainingMs.coerceAtLeast(0L) + 30_000L) / 60_000L).coerceAtLeast(1L).toInt()
    val hours = totalMin / 60
    val mins = totalMin % 60
    return if (hours > 0) stringResource(R.string.episode_time_left_hours_minutes, hours, mins)
    else stringResource(R.string.episode_time_left_minutes, mins)
}

/** "12 min" for EpisodeScreen meta line. */
@Composable
fun episodeMinutes(durationMs: Int): String = episodeDurationCompact(durationMs)

/** "m:ss" for the player's clocks. */
fun episodeClock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(java.util.Locale.US, "%d:%02d", m, s)
}

/** "1", "1,2", "1,5"… as the speed sheet shows them, in the phone's language. */
fun speedLabel(speed: Double): String =
    if (speed == Math.floor(speed)) speed.toInt().toString()
    else String.format(java.util.Locale.getDefault(), "%.2f", speed).trimEnd('0').trimEnd('.')

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PodcastSpeedSheet(onDismiss: () -> Unit) {
    val current = SongPlayer.speed.value
    com.music.spotui.ui.components.LookSheet(onDismissRequest = onDismiss, containerColor = Sheet) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 20.dp)) {
            Text(
                stringResource(R.string.playback_speed),
                color = AppText, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            Text(
                text = stringResource(R.string.player_speed_chip, speedLabel(current)),
                color = Accent, fontSize = 40.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            androidx.compose.material3.Slider(
                value = current.toFloat().coerceIn(0.5f, 3.0f),
                onValueChange = { v ->
                    val stepped = kotlin.math.round(v * 10f) / 10.0
                    if (kotlin.math.abs(stepped - current) >= 0.04) {
                        com.music.spotui.di.Haptics.tick()
                        SongPlayer.setSpeed(stepped)
                    }
                },
                valueRange = 0.5f..3.0f,
                steps = 24,
                colors = androidx.compose.material3.SliderDefaults.colors(
                    thumbColor = Accent,
                    activeTrackColor = Accent,
                    inactiveTrackColor = AppText.copy(alpha = 0.18f),
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                listOf(0.8, 1.0, 1.2, 1.5, 2.0, 3.0).forEach { speed ->
                    val selected = kotlin.math.abs(current - speed) < 0.03
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(CircleShape)
                            .background(if (selected) AppText else AppText.copy(alpha = 0.12f))
                            .clickable {
                                com.music.spotui.di.Haptics.click()
                                SongPlayer.setSpeed(speed)
                                onDismiss()
                            },
                    ) {
                        Text(
                            text = speedLabel(speed),
                            color = if (selected) Color.Black else AppText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}
