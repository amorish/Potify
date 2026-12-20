package com.music.spotui.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import com.music.spotui.data.preferences.AudioauraFilterPrefs
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppBorder
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppOnAccent
import com.music.spotui.ui.theme.AppSurface
import com.music.spotui.ui.theme.AppSurfaceElevated
import com.music.spotui.ui.theme.AppText

/**
 * Compact `[sliders]` icon button sitting at the leading edge of Home / Library / Search pill rows.
 * Shows an indicator badge only when at least one source is filtered off or `Offline Only` is active.
 */
@Composable
fun SourceFilterButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = AudioauraFilterPrefs.activeFilterCount
    Box(modifier = modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(if (count > 0) AppAccent else AppSurfaceElevated)
                .border(1.dp, if (count > 0) Color.Transparent else AppBorder, CircleShape)
                .clickable(onClick = onClick),
        ) {
            Icon(
                imageVector = Icons.Outlined.Tune,
                contentDescription = stringResource(R.string.aa_filter_sources_title),
                tint = if (count > 0) AppOnAccent else AppText,
                modifier = Modifier.size(18.dp),
            )
        }
        if (count > 0) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(15.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFEF4444))
                    .border(1.dp, Color.Black, CircleShape),
            ) {
                Text(
                    text = count.toString(),
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 9.sp,
                )
            }
        }
    }
}

/**
 * Lightweight bottom sheet controlling multi-select source toggles (Spotify, YouTube, Radio)
 * plus Offline Only mode. Shared across Home, Library, and Unified Search.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceFilterBottomSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    LookSheet(onDismissRequest = onDismiss, containerColor = AppSurface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.aa_filter_sources_title),
                        color = AppText,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.aa_filter_sources_detail),
                        color = AppMuted,
                        fontSize = 12.5.sp,
                    )
                }
                if (AudioauraFilterPrefs.hasActiveSourceFilter) {
                    TextButton(onClick = { AudioauraFilterPrefs.resetSourceFilters(ctx) }) {
                        Text(stringResource(R.string.aa_filter_clear), color = AppAccent, fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            SourceToggleRow(
                label = stringResource(R.string.aa_filter_source_spotify),
                badgeColor = Color(0xFF1ED760),
                checked = AudioauraFilterPrefs.showSpotify,
                onCheckedChange = { AudioauraFilterPrefs.setShowSpotify(ctx, it) },
            )
            SourceToggleRow(
                label = stringResource(R.string.aa_filter_source_youtube),
                badgeColor = Color(0xFFEF4444),
                checked = AudioauraFilterPrefs.showYouTube,
                onCheckedChange = { AudioauraFilterPrefs.setShowYouTube(ctx, it) },
            )
            SourceToggleRow(
                label = stringResource(R.string.aa_filter_source_radio),
                badgeColor = Color(0xFF38BDF8),
                checked = AudioauraFilterPrefs.showRadio,
                onCheckedChange = { AudioauraFilterPrefs.setShowRadio(ctx, it) },
            )
            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(AppSurfaceElevated)
                    .clickable { AudioauraFilterPrefs.setOfflineOnly(ctx, !AudioauraFilterPrefs.offlineOnly) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.aa_filter_offline_only),
                        color = AppText,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.aa_filter_offline_only_detail),
                        color = AppMuted,
                        fontSize = 12.sp,
                    )
                }
                Switch(
                    checked = AudioauraFilterPrefs.offlineOnly,
                    onCheckedChange = { AudioauraFilterPrefs.setOfflineOnly(ctx, it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = AppAccent, checkedThumbColor = AppOnAccent),
                )
            }
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = AppAccent, contentColor = AppOnAccent),
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.aa_filter_done), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SourceToggleRow(
    label: String,
    badgeColor: Color,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(badgeColor),
        )
        Text(
            text = label,
            color = AppText,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f).padding(start = 12.dp),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = AppAccent, checkedThumbColor = AppOnAccent),
        )
    }
}

enum class BadgeKind { SPOTIFY, YOUTUBE, LIVE_RADIO, YT_LIVE, LIBRIVOX, LIT2GO, LOYAL_BOOKS, SXM, LOCAL, OFFLINE }

/** Compact uppercase pill distinguishing Spotify, YouTube, Live Radio, YT Live, LibriVox, Lit2Go, Loyal Books, SXM, Local File, and Offline/Cached. */
@Composable
fun CompactSourceBadge(
    kind: BadgeKind,
    modifier: Modifier = Modifier,
) {
    val (labelText, fg, borderColor) = when (kind) {
        BadgeKind.SPOTIFY -> Triple(stringResource(R.string.aa_badge_spotify), Color(0xFF86EFAC), Color(0x4D22C55E))
        BadgeKind.YOUTUBE -> Triple(stringResource(R.string.aa_badge_youtube), Color(0xFFFCA5A5), Color(0x4DEF4444))
        BadgeKind.LIVE_RADIO -> Triple(stringResource(R.string.aa_badge_live_radio), Color(0xFF7DD3FC), Color(0x5738BDF8))
        BadgeKind.YT_LIVE -> Triple(stringResource(R.string.aa_badge_yt_live), Color(0xFFFCA5A5), Color(0x73EF4444))
        BadgeKind.LIBRIVOX -> Triple(stringResource(R.string.aa_badge_librivox), Color(0xFFA7F3D0), Color(0x4D10B981))
        BadgeKind.LIT2GO -> Triple("Lit2Go", Color(0xFFFDE68A), Color(0x4DF59E0B))
        BadgeKind.LOYAL_BOOKS -> Triple("Loyal Books", Color(0xFFE9D5FF), Color(0x4DA855F7))
        BadgeKind.SXM -> Triple("SXM", Color(0xFF93C5FD), Color(0x4D3B82F6))
        BadgeKind.LOCAL -> Triple(stringResource(R.string.aa_badge_local), Color(0xFFFCD34D), Color(0x4DF59E0B))
        BadgeKind.OFFLINE -> Triple(stringResource(R.string.aa_badge_offline), Color(0xFFC4B5FD), Color(0x47C4B5FD))
    }
    Text(
        text = labelText.uppercase(),
        color = fg,
        fontSize = 9.sp,
        lineHeight = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.2.sp,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(AppSurfaceElevated)
            .border(0.75.dp, borderColor, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}
