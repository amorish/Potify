package com.music.spotui.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import com.music.spotui.data.local.ListenHistory
import com.music.spotui.data.scrobble.ScrobbleManager
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppOnAccent
import com.music.spotui.ui.theme.AppSans
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Compact `stats.fm`-inspired Listening Stats Snapshot Card shown directly on the user's own
 * Profile screen. Reads from the unified local SQLite ledger (`All Sources` default).
 */
@Composable
fun ProfileListeningStatsCard(
    onOpenStats: () -> Unit,
    onOpenStatsSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!ScrobbleManager.profileStatsVisible) return
    var range by rememberSaveable { mutableIntStateOf(0) } // 0 = Week, 1 = Month, 2 = All Time
    val recap by produceState<ListenHistory.Recap?>(null, range) {
        value = withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val since = when (range) {
                0 -> now - 7L * 86_400_000L
                1 -> now - 30L * 86_400_000L
                else -> 0L
            }
            ListenHistory.recapBetweenFor(ListenHistory.allUnified(sinceMs = since), since, limit = 5)
        }
    }
    val data = recap
    val scrobbleActive = ScrobbleManager.listenBrainzEnabled || ScrobbleManager.lastFmEnabled

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(tone(0xFF161616))
            .border(1.dp, tone(0xFF282828), RoundedCornerShape(14.dp))
            .clickable { onOpenStats() }
            .padding(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ShowChart,
                contentDescription = null,
                tint = AppAccent,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.aa_profile_stats_title),
                color = AppText,
                fontFamily = AppSans,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (scrobbleActive) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(AppAccent),
                )
                Spacer(Modifier.width(8.dp))
            }
            Icon(
                imageVector = Icons.Outlined.Tune,
                contentDescription = stringResource(R.string.aa_stats_settings_title),
                tint = AppMuted,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onOpenStatsSettings() }
                    .padding(4.dp)
                    .size(18.dp),
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = AppMuted,
                modifier = Modifier.size(18.dp),
            )
        }

        Spacer(Modifier.height(10.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            listOf(
                R.string.aa_stats_range_week,
                R.string.recap_month,
                R.string.recap_all,
            ).forEachIndexed { idx, resId ->
                val selected = range == idx
                Text(
                    text = stringResource(resId),
                    color = if (selected) AppOnAccent else AppText.copy(alpha = 0.85f),
                    fontFamily = AppSans,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) AppAccent else tone(0xFF242424))
                        .clickable { range = idx }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                Text(
                    text = "${data?.minutes ?: 0}",
                    color = AppText,
                    fontFamily = AppSans,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.aa_profile_stats_minutes),
                    color = AppMuted,
                    fontFamily = AppSans,
                    fontSize = 11.5.sp,
                )
            }
            Column {
                Text(
                    text = "${data?.listens ?: 0}",
                    color = AppText,
                    fontFamily = AppSans,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.aa_profile_stats_plays),
                    color = AppMuted,
                    fontFamily = AppSans,
                    fontSize = 11.5.sp,
                )
            }
            Column(Modifier.weight(1f)) {
                val topArtist = data?.topArtists?.firstOrNull()?.name
                val topTrack = data?.topTracks?.firstOrNull()?.name
                Text(
                    text = topArtist ?: stringResource(R.string.aa_profile_stats_empty_short),
                    color = if (topArtist != null) AppText else AppMuted,
                    fontFamily = AppSans,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!topTrack.isNullOrBlank()) {
                    Text(
                        text = topTrack,
                        color = AppMuted,
                        fontFamily = AppSans,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        val src = data?.bySource.orEmpty()
        if (src.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            val spotifyMin = src[ListenHistory.Source.SPOTIFY] ?: 0L
            val ytMin = src[ListenHistory.Source.YOUTUBE] ?: 0L
            val radioMin = src[ListenHistory.Source.RADIO] ?: 0L
            val localMin = (src[ListenHistory.Source.DOWNLOAD] ?: 0L) + (src[ListenHistory.Source.LOCAL] ?: 0L)
            Text(
                text = buildString {
                    append(stringResource(R.string.aa_stats_source_all))
                    append(": Spotify ${spotifyMin}m")
                    if (ytMin > 0) append(" • YT ${ytMin}m")
                    if (radioMin > 0) append(" • Radio ${radioMin}m")
                    if (localMin > 0) append(" • Local ${localMin}m")
                },
                color = AppMuted,
                fontFamily = AppSans,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
