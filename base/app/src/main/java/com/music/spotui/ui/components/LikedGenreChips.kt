/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import com.music.spotui.data.api.LikedGenre
import com.music.spotui.data.api.LikedGenres
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.tone

private val SpotifyFilterBlue = Color(0xFF2352B5)

data class LikedGenreState(val byArtist: Map<String, Set<LikedGenre>> = emptyMap(), val loading: Boolean = true)

@Composable
fun rememberLikedGenres(tracks: List<SongsModel>): LikedGenreState {
    val context = androidx.compose.ui.platform.LocalContext.current
    val loadKey = tracks.size
    val state by produceState(initialValue = LikedGenreState(loading = tracks.isNotEmpty()), loadKey) {
        if (tracks.isEmpty()) {
            value = LikedGenreState(loading = false)
            return@produceState
        }
        value = value.copy(loading = true)
        LikedGenres.load(context, tracks) { value = LikedGenreState(it, loading = true) }
        value = value.copy(loading = false)
    }
    return state
}

fun availableLikedGenres(tracks: List<SongsModel>, state: LikedGenreState): List<LikedGenre> {
    if (tracks.isEmpty() || state.byArtist.isEmpty()) return emptyList()
    val counts = LinkedHashMap<LikedGenre, Int>()
    for (song in tracks) {
        for (g in LikedGenres.songGenres(song, state.byArtist)) {
            counts[g] = (counts[g] ?: 0) + 1
        }
    }
    return counts.entries
        .sortedByDescending { it.value }
        .map { it.key }
}

/**
 * Spotify-style Filter pill shown below the Liked Songs header controls.
 * Tapping toggles the bottom floating music-type filter bar.
 */
@Composable
fun LikedFilterHeaderButton(
    active: Boolean,
    selected: LikedGenre?,
    loading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lit = active || selected != null
    val bg = animatedTint(if (lit) SpotifyFilterBlue else tone(0xFF292929), label = "likedFilterBtnBg")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier.size(14.dp),
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.Tune,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = if (selected != null) "${stringResource(R.string.liked_filter_button)} • ${stringResource(selected.label)}"
            else stringResource(R.string.liked_filter_button),
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/**
 * Spotify-style floating music-type filter pills pinned above the miniplayer on Liked Songs:
 * circular clear/close button (`X`), selected pill in white (`Color.White` / black text),
 * and unselected pills in Spotify blue (`#2352B5` / white text).
 */
@Composable
fun LikedGenreChips(
    available: List<LikedGenre>,
    loading: Boolean,
    selected: LikedGenre?,
    onSelect: (LikedGenre?) -> Unit,
    onDismissBar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (available.isEmpty() && selected == null && !loading) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(SpotifyFilterBlue)
                .clickable {
                    if (selected != null) onSelect(null) else onDismissBar()
                },
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(R.string.liked_genre_all),
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
        if (available.isEmpty() && loading) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(tone(0xFF292929))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.liked_filter_loading), color = AppText, fontSize = 13.sp)
            }
        }
        available.forEach { genre ->
            val isSelected = selected == genre
            val pillBg = animatedTint(if (isSelected) Color.White else SpotifyFilterBlue, label = "likedGenreBg")
            val pillFg = animatedTint(if (isSelected) Color.Black else Color.White, label = "likedGenreFg")
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(pillBg)
                    .clickable { onSelect(if (isSelected) null else genre) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = stringResource(genre.label),
                    color = pillFg,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
