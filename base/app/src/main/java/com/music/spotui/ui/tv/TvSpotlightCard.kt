/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.ui.tv

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import com.music.spotui.data.entity.HomeItem
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.components.EqualizerBars
import com.music.spotui.ui.components.HomePlaylistPreview
import com.music.spotui.ui.theme.AppSans

/**
 * Single-row Spotify-TV preview box for playlists and podcasts (`img1` + mobile `HomePlaylistPreview`):
 * - Left: square cover art over a subtle cover-tinted horizontal gradient.
 * - Center: title, creator/publisher, spacing above description (up to 2 lines).
 * - Right center: animated Preview pill directly left of the circular Add / Saved button.
 */
@Composable
internal fun TvPlaylistSpotlightCard(
    item: HomeItem.Playlist,
    sectionKey: String,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
) {
    val context = LocalContext.current
    val playlistUri = if (item.id.contains(':')) item.id else "spotify:playlist:${item.id}"
    val cardKey = "$sectionKey|tv-playlist|$playlistUri"
    val previewState by HomePlaylistPreview.state.collectAsState()
    val isPreviewThis = previewState.cardKey == cardKey && (previewState.playing || previewState.loading)
    val isEndedThis = previewState.endedCardKey == cardKey

    DisposableEffect(cardKey) {
        onDispose { HomePlaylistPreview.stopIfMatch(cardKey) }
    }
    LaunchedEffect(playlistUri) {
        if (playlistUri.isNotBlank()) SongPlayer.requestSaved(playlistUri)
    }

    var resolvedMeta by remember(playlistUri) { mutableStateOf<Pair<Int, String>?>(null) }
    LaunchedEffect(playlistUri) {
        if (item.trackCount <= 0 || item.description.isBlank()) {
            val info = HomePlaylistPreview.loadLeadInfo(playlistUri)
            if (info != null) resolvedMeta = info.totalCount to info.artistsSummary
        }
    }

    val trackCount = item.trackCount.takeIf { it > 0 } ?: (resolvedMeta?.first ?: 0)
    val creator = item.owner
        .removePrefix(stringResource(R.string.assisted_curation_search_playlist) + " • ")
        .removePrefix("Playlist • ")
        .trim()
        .ifBlank { item.subtitle.takeIf { it.isNotBlank() && it != item.description }.orEmpty() }
    val descRaw = item.description.ifBlank { resolvedMeta?.second.orEmpty() }
    val description = when {
        trackCount > 0 && descRaw.isNotBlank() ->
            pluralStringResource(R.plurals.liked_songs_header_metadata_text, trackCount, trackCount) + " • $descRaw"
        descRaw.isNotBlank() -> descRaw
        trackCount > 0 -> pluralStringResource(R.plurals.liked_songs_header_metadata_text, trackCount, trackCount)
        else -> ""
    }

    val saved = SongPlayer.library[playlistUri] == true
    val activeLabel = if (isPreviewThis && previewState.label.isNotBlank()) previewState.label
        else stringResource(R.string.home_preview_playlist)

    TvSpotlightPreviewBox(
        title = item.name,
        creator = creator,
        description = description,
        coverUrl = item.imageUrl,
        previewLabel = activeLabel,
        isPreviewActive = isPreviewThis,
        isPreviewPlaying = previewState.playing,
        isPreviewEnded = isEndedThis,
        saved = saved,
        modifier = modifier,
        onOpen = {
            HomePlaylistPreview.stopIfMatch(cardKey)
            onOpen()
        },
        onTogglePreview = {
            HomePlaylistPreview.togglePlaylist(context, cardKey, playlistUri)
        },
        onToggleSave = {
            if (playlistUri.isNotBlank()) SongPlayer.setSaved(playlistUri, !saved)
        },
    )
}

@Composable
internal fun TvPodcastSpotlightCard(
    item: HomeItem.Show,
    sectionKey: String,
    modifier: Modifier = Modifier,
    isAudiobookHint: Boolean = false,
    onOpen: () -> Unit,
) {
    val context = LocalContext.current
    val targetUri = item.uri.ifBlank { if (item.isEpisode) "spotify:episode:${item.id}" else "spotify:show:${item.id}" }
    val isAudiobook = isAudiobookHint || targetUri.startsWith("spotify:audiobook:") || targetUri.startsWith("spotify:chapter:")
    val cardKey = "$sectionKey|tv-show|$targetUri"
    val previewState by HomePlaylistPreview.state.collectAsState()
    val isPreviewThis = previewState.cardKey == cardKey && (previewState.playing || previewState.loading)
    val isEndedThis = previewState.endedCardKey == cardKey

    DisposableEffect(cardKey) {
        onDispose { HomePlaylistPreview.stopIfMatch(cardKey) }
    }
    LaunchedEffect(targetUri) {
        if (targetUri.isNotBlank()) SongPlayer.requestSaved(targetUri)
    }

    val meta by produceState<HomePlaylistPreview.CachedShowMeta?>(initialValue = null, targetUri) {
        if (item.description.isBlank() || item.subtitle.isBlank()) {
            value = HomePlaylistPreview.loadShowMeta(
                uri = targetUri,
                isEpisode = item.isEpisode,
                fallbackSubtitle = item.subtitle,
                fallbackDescription = item.description,
                fallbackReleaseDate = item.releaseDate,
                fallbackDurationMs = item.durationMs,
                fallbackPreviewUrl = item.previewUrl,
                fallbackTitle = item.name,
                isAudiobookHint = isAudiobook,
            )
        }
    }

    val creator = meta?.publisherOrAuthor?.takeIf { it.isNotBlank() } ?: item.subtitle
    val description = meta?.description?.takeIf { it.isNotBlank() } ?: item.description
    val idleLabel = stringResource(if (isAudiobook) R.string.home_preview_audiobook else R.string.home_preview_episode)
    val activeLabel = if (isPreviewThis && (previewState.durationMs > 0L || previewState.positionMs > 0L)) {
        HomePlaylistPreview.formatCountdown(previewState.positionMs, previewState.durationMs)
    } else idleLabel
    val saved = SongPlayer.library[targetUri] == true

    TvSpotlightPreviewBox(
        title = item.name,
        creator = creator,
        description = description,
        coverUrl = item.imageUrl,
        previewLabel = activeLabel,
        isPreviewActive = isPreviewThis,
        isPreviewPlaying = previewState.playing,
        isPreviewEnded = isEndedThis,
        saved = saved,
        modifier = modifier,
        onOpen = {
            HomePlaylistPreview.stopIfMatch(cardKey)
            onOpen()
        },
        onTogglePreview = {
            HomePlaylistPreview.toggleShow(
                context = context,
                cardKey = cardKey,
                uri = targetUri,
                isEpisode = item.isEpisode,
                fallbackSubtitle = item.subtitle,
                fallbackDescription = item.description,
                fallbackReleaseDate = item.releaseDate,
                fallbackDurationMs = item.durationMs,
                fallbackPreviewUrl = item.previewUrl,
                fallbackTitle = item.name,
                isAudiobookHint = isAudiobook,
            )
        },
        onToggleSave = {
            if (targetUri.isNotBlank()) SongPlayer.setSaved(targetUri, !saved)
        },
    )
}

@Composable
internal fun TvSpotlightPreviewBox(
    title: String,
    creator: String,
    description: String,
    coverUrl: String,
    previewLabel: String,
    isPreviewActive: Boolean,
    isPreviewPlaying: Boolean,
    isPreviewEnded: Boolean,
    saved: Boolean,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onTogglePreview: () -> Unit,
    onToggleSave: () -> Unit,
) {
    val tint = rememberTvTint(coverUrl, title)
    val leftBg = lerp(Color(0xFF1E1E1E), tint, 0.50f)
    val rightBg = Color(0xFF161616)
    val shape = RoundedCornerShape(8.dp)
    var cardFocused by remember { mutableStateOf(false) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(leftBg, lerp(leftBg, rightBg, 0.65f), rightBg)))
            .tvConditionalBorder(cardFocused, shape, 2.dp, Color.White)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        // Clickable/focusable left area (cover + title + creator + description) opens the playlist/podcast.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(6.dp))
                .onFocusChanged { cardFocused = it.isFocused }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpen)
                .padding(end = 18.dp),
        ) {
            TvCover(
                url = coverUrl,
                modifier = Modifier.size(92.dp),
                shape = RoundedCornerShape(TvSpace.coverCorner),
                seed = title,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
            ) {
                Text(
                    text = title,
                    style = TvType.titleLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (creator.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = creator,
                        style = TvType.titleSmall,
                        color = TvSubtle,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (description.isNotBlank()) {
                    // Explicit spacing above description under creator name.
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = description,
                        style = TvType.bodySmall,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Right-center actions: Preview pill immediately left of the Add/Save circle icon.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TvSpotlightPreviewPill(
                label = previewLabel,
                isActive = isPreviewActive,
                isPlaying = isPreviewPlaying,
                isEnded = isPreviewEnded,
                onClick = onTogglePreview,
            )
            var saveFocused by remember { mutableStateOf(false) }
            val saveBg by animateColorAsState(
                when {
                    saveFocused -> Color.White
                    saved -> TvAccent.copy(alpha = 0.16f)
                    else -> Color(0xCC2A2A2A)
                },
                tween(130),
                label = "tvSaveBg",
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(saveBg)
                    .tvConditionalBorder(saveFocused, CircleShape, 2.dp, Color.White)
                    .onFocusChanged { saveFocused = it.isFocused }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onToggleSave),
            ) {
                Icon(
                    painter = if (saved) {
                        androidx.compose.ui.graphics.vector.rememberVectorPainter(Icons.Rounded.CheckCircle)
                    } else {
                        painterResource(R.drawable.ic_add)
                    },
                    contentDescription = stringResource(if (saved) R.string.tv_saved else R.string.tv_save),
                    tint = when {
                        saveFocused && saved -> TvAccent
                        saveFocused -> Color.Black
                        saved -> TvAccent
                        else -> Color.White
                    },
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun TvSpotlightPreviewPill(
    label: String,
    isActive: Boolean,
    isPlaying: Boolean,
    isEnded: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        when {
            focused -> Color.White
            isActive -> Color(0x99000000)
            else -> Color(0x66000000)
        },
        tween(130),
        label = "tvPrevBg",
    )
    val fg by animateColorAsState(if (focused) Color.Black else Color.White, tween(130), label = "tvPrevFg")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .animateContentSize(tween(220))
            .height(38.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .tvConditionalBorder(focused, RoundedCornerShape(50), 2.dp, Color.White)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp),
    ) {
        when {
            isActive -> EqualizerBars(
                active = isPlaying,
                tint = if (focused) Color.Black else TvAccent,
                modifier = Modifier.size(width = 16.dp, height = 14.dp),
            )
            isEnded -> Icon(
                imageVector = Icons.Rounded.Replay,
                contentDescription = stringResource(R.string.home_preview_replay),
                tint = fg,
                modifier = Modifier.size(16.dp),
            )
            else -> Icon(
                imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            color = fg,
            fontFamily = AppSans,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
