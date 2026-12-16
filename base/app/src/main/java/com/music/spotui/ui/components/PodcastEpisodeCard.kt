/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.integration.compose.placeholder
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.preferences.PodcastPrefs
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.tone

/**
 * Shared Spotify-style multi-row podcast episode card used in New Episodes, Podcast/Show profiles,
 * and Your Episodes:
 * 1. Top row: square cover + bold episode title (max 2 lines) + show name below.
 * 2. Description row: full-width 2-line cleaned description preview.
 * 3. Metadata row: relative publish date + duration or remaining time alongside a thin progress bar.
 * 4. Bottom action bar: overflow (`⋮`), mark finished (`✓`), download (`↓`), save (`+`/`✓`) on the
 *    left, and a solid circular white Play/Pause button on the right.
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun PodcastEpisodeCard(
    episode: SongsModel,
    playing: Boolean,
    finished: Boolean,
    isNew: Boolean = false,
    showDivider: Boolean = true,
    onCardClick: () -> Unit,
    onPlayClick: () -> Unit,
    onMenuClick: () -> Unit,
    onToggleFinished: (Boolean) -> Unit,
) {
    val date = rememberRelativeEpisodeDate(episode.releaseDate)
    val effectivePos = PodcastPrefs.effectivePositionMs(episode)
    val started = effectivePos > 0L && !finished && episode.durationMs > 0
    val durationOrRemaining = when {
        started -> episodeTimeLeftCompact((episode.durationMs - effectivePos).coerceAtLeast(1L))
        episode.durationMs > 0 -> episodeDurationCompact(episode.durationMs)
        else -> ""
    }
    val metaLine = remember(date, durationOrRemaining) {
        listOf(date, durationOrRemaining).filter { it.isNotBlank() }.joinToString(" • ")
    }
    val cleanDescription = remember(episode.description) {
        cleanEpisodeDescription(episode.description)
    }

    if (!episode.isChapter) {
        LaunchedEffect(episode.url) { SongPlayer.requestSaved(episode.spotifyUri) }
    }
    val saved = SongPlayer.library[episode.spotifyUri] == true

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCardClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            // Top Row: Square cover art + bold title + show name
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                GlideImage(
                    model = episode.coverUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    failure = placeholder(R.drawable.placeholder),
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(6.dp)),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp),
                ) {
                    Text(
                        text = episode.title,
                        color = if (playing) AppAccent else AppText,
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (episode.singer.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = episode.singer,
                            color = AppText.copy(alpha = 0.65f),
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Description Row: full-width 2-line preview
            if (cleanDescription.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = cleanDescription,
                    color = AppText.copy(alpha = 0.72f),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Metadata Row: relative date + duration/time left + thin progress bar when partially played
            if (isNew || metaLine.isNotBlank() || finished || started) {
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isNew) {
                        Text(
                            text = stringResource(R.string.episode_new),
                            color = AppAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        if (metaLine.isNotBlank()) {
                            Spacer(Modifier.width(6.dp))
                            Text("•", color = AppText.copy(alpha = 0.45f), fontSize = 12.sp)
                            Spacer(Modifier.width(6.dp))
                        }
                    }
                    if (metaLine.isNotBlank()) {
                        Text(
                            text = metaLine,
                            color = if (started) AppAccent else AppText.copy(alpha = 0.65f),
                            fontSize = 12.sp,
                            fontWeight = if (started) FontWeight.Medium else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (started) {
                        Spacer(Modifier.width(10.dp))
                        EpisodeProgressBar(
                            positionMs = effectivePos,
                            durationMs = episode.durationMs,
                            color = AppAccent,
                            track = AppText.copy(alpha = 0.18f),
                            modifier = Modifier.width(72.dp),
                        )
                    } else if (finished) {
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = AppAccent,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.episode_marked_played),
                            color = AppAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Bottom Action Bar: ⋮, ✓, ↓, + on the left; white circular Play/Pause on the right
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .pressable(0.9f, onClick = onMenuClick),
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.episode_options),
                            tint = AppText.copy(alpha = 0.85f),
                            modifier = Modifier.size(21.dp),
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .pressable(0.9f) { onToggleFinished(!finished) },
                    ) {
                        Icon(
                            imageVector = if (finished) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle,
                            contentDescription = stringResource(if (finished) R.string.episode_mark_unplayed else R.string.episode_mark_played),
                            tint = if (finished) AppAccent else AppText.copy(alpha = 0.85f),
                            modifier = Modifier.size(21.dp),
                        )
                    }
                    if (!episode.isChapter) {
                        EpisodeDownloadButton(episode, size = 21.dp)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .pressable(0.9f) { SongPlayer.setSaved(episode.spotifyUri, !saved) },
                        ) {
                            Icon(
                                imageVector = if (saved) Icons.Filled.CheckCircle else Icons.Outlined.AddCircleOutline,
                                contentDescription = stringResource(if (saved) R.string.episode_unsave else R.string.episode_save),
                                tint = if (saved) AppAccent else AppText.copy(alpha = 0.85f),
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .pressable(0.92f, onClick = onPlayClick),
                ) {
                    PlayPauseIcon(
                        playing = playing,
                        contentDescription = stringResource(R.string.episode_play),
                        tint = Color.Black,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        if (showDivider) {
            HorizontalDivider(
                color = AppText.copy(alpha = 0.08f),
                thickness = 0.75.dp,
            )
        }
    }
}

/**
 * "Continue listening" header card at the top of the New Episodes screen when the user has an
 * in-progress or recently played episode.
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun ContinueListeningCard(
    episode: SongsModel,
    playing: Boolean,
    onOpenOrPlay: () -> Unit,
    onMarkFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val date = rememberRelativeEpisodeDate(episode.releaseDate)
    val effectivePos = PodcastPrefs.effectivePositionMs(episode)
    val durationOrLeft = when {
        effectivePos > 0L && episode.durationMs > 0 ->
            episodeTimeLeftCompact((episode.durationMs - effectivePos).coerceAtLeast(1L))
        episode.durationMs > 0 ->
            episodeDurationCompact(episode.durationMs)
        else -> ""
    }
    val subtitle = remember(date, durationOrLeft) {
        listOf(date, durationOrLeft).filter { it.isNotBlank() }.joinToString(" • ")
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = stringResource(R.string.new_episodes_continue_listening),
            color = AppText,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 10.dp),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(tone(0xFF1F1F1F))
                .clickable(onClick = onOpenOrPlay)
                .padding(12.dp),
        ) {
            GlideImage(
                model = episode.coverUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                failure = placeholder(R.drawable.placeholder),
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(6.dp)),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            ) {
                Text(
                    text = episode.title,
                    color = if (playing) AppAccent else AppText,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = subtitle,
                        color = AppText.copy(alpha = 0.7f),
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (effectivePos > 0L && episode.durationMs > 0) {
                    Spacer(Modifier.height(6.dp))
                    EpisodeProgressBar(
                        positionMs = effectivePos,
                        durationMs = episode.durationMs,
                        color = AppAccent,
                        track = AppText.copy(alpha = 0.18f),
                    )
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .pressable(0.9f, onClick = onMarkFinished),
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = stringResource(R.string.episode_mark_played),
                    tint = AppText.copy(alpha = 0.85f),
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}
