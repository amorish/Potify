package com.music.spotui.ui.components

import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.api.Credits
import app.myspoti.engine.R
import com.music.spotui.di.Haptics
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.tone

/**
 * Spotify-style sectioned Credits modal sheet (`Artist`, `Composition and lyrics`,
 * `Production & Engineering`, `Performers`, `Sources`) with centered song title/artist header
 * and no "Report error" button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpotifyCreditsSheet(
    title: String,
    artist: String,
    credits: Credits?,
    onOpenArtist: ((name: String, id: String) -> Unit)? = null,
    onDismiss: () -> Unit,
    extraContent: (@Composable () -> Unit)? = null,
) {
    val sections = remember(credits) { groupTrackCreditSections(credits) }
    val artistItems = sections.firstOrNull { it.kind == CreditSectionKind.ARTIST }?.items.orEmpty()
    val primaryFollowIdx = remember(artistItems, artist) { primaryFollowableCreditIndex(artistItems, artist) }
    val primaryArtistUri = artistItems.getOrNull(primaryFollowIdx)?.uri?.takeIf { it.startsWith("spotify:artist:") }
    var following by remember(primaryArtistUri) { mutableStateOf(false) }

    LaunchedEffect(primaryArtistUri) {
        val uri = primaryArtistUri ?: return@LaunchedEffect
        SongPlayer.library[uri]?.let { following = it } ?: run {
            runCatching { SongPlayer.libraryContains(listOf(uri)) }
                .onSuccess { res -> following = uri in res }
        }
    }

    val isFollowing = primaryArtistUri?.let { SongPlayer.library[it] ?: following } ?: false

    LookSheet(
        onDismissRequest = onDismiss,
        containerColor = tone(0xFF1F1F1F),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            // Centered song title & primary artist header matching Spotify's credits sheet.
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 4.dp),
            ) {
                Text(
                    text = title.ifBlank { stringResource(R.string.track_credits) },
                    color = AppText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                if (artist.isNotBlank()) {
                    Text(
                        text = artist,
                        color = AppMuted,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

            if (credits == null) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                )
            } else if (sections.isEmpty()) {
                Text(
                    text = stringResource(R.string.track_credits),
                    color = AppMuted,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(20.dp),
                )
            } else {
                sections.forEach { section ->
                    val heading = when (section.kind) {
                        CreditSectionKind.ARTIST -> stringResource(R.string.credits_section_artist)
                        CreditSectionKind.COMPOSITION -> stringResource(R.string.credits_section_composition)
                        CreditSectionKind.PRODUCTION -> stringResource(R.string.credits_section_production)
                        CreditSectionKind.PERFORMERS -> stringResource(R.string.credits_section_performers)
                        CreditSectionKind.SOURCES -> stringResource(R.string.credits_section_sources)
                    }
                    Text(
                        text = heading,
                        color = AppText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
                    )
                    section.items.forEachIndexed { idx, credit ->
                        val artistId = credit.uri.takeIf { it.startsWith("spotify:artist:") }?.substringAfterLast(':')
                        val canOpen = onOpenArtist != null && !artistId.isNullOrBlank()
                        val showFollow = section.kind == CreditSectionKind.ARTIST && idx == primaryFollowIdx && primaryArtistUri != null
                        val showChevron = canOpen && section.kind == CreditSectionKind.COMPOSITION
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (canOpen) {
                                        Modifier.clickable {
                                            onDismiss()
                                            onOpenArtist.invoke(credit.name, artistId)
                                        }
                                    } else Modifier,
                                )
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = if (showFollow || showChevron) 12.dp else 0.dp),
                            ) {
                                Text(
                                    text = credit.name,
                                    color = AppText,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (credit.rolesLine.isNotBlank()) {
                                    Text(
                                        text = credit.rolesLine,
                                        color = AppMuted,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                            }
                            when {
                                showFollow -> {
                                    Box(
                                        modifier = Modifier
                                            .pressable(0.96f) {
                                                val next = !isFollowing
                                                following = next
                                                Haptics.toggle(next)
                                                SongPlayer.setSaved(primaryArtistUri, next)
                                            }
                                            .clip(RoundedCornerShape(50))
                                            .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(50))
                                            .padding(horizontal = 18.dp, vertical = 7.dp),
                                    ) {
                                        Text(
                                            text = stringResource(
                                                if (isFollowing) R.string.curation_button_following_state_text
                                                else R.string.curation_button_follow_state_text,
                                            ),
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                                showChevron -> {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = AppMuted,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (extraContent != null) {
                Spacer(Modifier.width(1.dp))
                extraContent()
            }
        }
    }
}
