/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.ui.tv

import android.os.SystemClock
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.BuildConfig
import app.myspoti.engine.R
import app.myspoti.power.EnergySettings
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.music.spotui.data.AppStorage
import com.music.spotui.data.DataSaver
import com.music.spotui.data.api.ProfileCache
import com.music.spotui.data.preferences.AppShufflePref
import com.music.spotui.data.preferences.ArtistLogoPref
import com.music.spotui.data.preferences.AudiobookModePref
import com.music.spotui.data.preferences.AutoplayPref
import com.music.spotui.data.preferences.ConnectMirrorPref
import com.music.spotui.data.preferences.CoverAnimationPref
import com.music.spotui.data.preferences.CrossfadePref
import com.music.spotui.data.preferences.HideAudiobooksPref
import com.music.spotui.data.preferences.HidePodcastsPref
import com.music.spotui.data.preferences.LyricsRomanizationPref
import com.music.spotui.data.preferences.SmartShufflePref
import com.music.spotui.data.preferences.StreamingQuality
import com.music.spotui.data.preferences.TvMediaPrefs
import com.music.spotui.data.preferences.VibesNavPref
import com.music.spotui.data.preferences.VibesVisualModePref
import com.music.spotui.data.preferences.getStreamingQuality
import com.music.spotui.data.preferences.setStreamingQuality
import com.music.spotui.di.Graph
import com.music.spotui.di.SessionActions
import com.music.spotui.di.SongPlayer
import com.music.spotui.extensions.Extensions
import com.music.spotui.ui.theme.AppSans
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Potify-exclusive Spotify-TV-styled Settings screen (lean options tailored for TV):
 * - Left rail: Account, Playback, Display & content, Extensions, Storage & about.
 * - Right column: dark `#181818` cards matching Spotify TV typography and Potify green toggles.
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun TvSettings(
    initialCategory: Int = 0,
    onOpenExtensions: () -> Unit = {},
    onBlackout: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    val energy by EnergySettings.state.collectAsState()
    val sleepEndsAt by SongPlayer.sleepEndsAt
    var selectedCat by remember { mutableIntStateOf(initialCategory) }
    var showDevices by remember { mutableStateOf(false) }
    var streamingQuality by remember { mutableStateOf(getStreamingQuality(context)) }
    var cacheBytes by remember { mutableStateOf<Long?>(null) }
    var installingDefaults by remember { mutableStateOf(false) }
    var installingName by remember { mutableStateOf("") }
    var extCount by remember {
        mutableIntStateOf(if (Extensions.isReady) Extensions.registry.value.extensions.size else 0)
    }

    LaunchedEffect(Unit) { runCatching { delay(80); first.requestFocus() } }
    LaunchedEffect(selectedCat) {
        if (selectedCat == 4) {
            cacheBytes = runCatching { AppStorage.usage(context).caches }.getOrNull()
        }
        if (selectedCat == 3 && Extensions.isReady) {
            extCount = Extensions.registry.value.extensions.size
        }
    }

    if (showDevices) TvDevicesDialog { showDevices = false }

    val cats = listOf(
        Triple(Icons.Outlined.Person, stringResource(R.string.tv_settings_cat_account), 0),
        Triple(Icons.Outlined.PlayCircle, stringResource(R.string.tv_settings_cat_playback), 1),
        Triple(Icons.Outlined.Tune, stringResource(R.string.tv_settings_cat_display), 2),
        Triple(Icons.Outlined.Extension, stringResource(R.string.tv_settings_cat_extensions), 3),
        Triple(Icons.Outlined.Storage, stringResource(R.string.tv_settings_cat_storage), 4),
    )

    Row(
        Modifier
            .fillMaxSize()
            .background(TvBg)
            .padding(horizontal = TvSpace.start, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        // Left category rail.
        Column(Modifier.width(232.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.tv_tab_settings), style = TvType.headlineLarge, modifier = Modifier.padding(bottom = 12.dp))
            cats.forEachIndexed { idx, (icon, label, id) ->
                TvSettingsCategoryRow(
                    icon = icon,
                    label = label,
                    selected = selectedCat == id,
                    modifier = if (idx == 0) Modifier.focusRequester(first) else Modifier,
                ) { selectedCat = id }
            }
            Spacer(Modifier.weight(1f))
            Text("Potify ${BuildConfig.VERSION_NAME}", style = TvType.bodySmall)
        }

        // Right detail cards.
        LazyColumn(
            Modifier.weight(1f).fillMaxHeight(),
            contentPadding = PaddingValues(top = 46.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (selectedCat) {
                0 -> {
                    item("profile") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(TvSurface)
                                .padding(18.dp),
                        ) {
                            val avatar = ProfileCache.imageUrl.orEmpty()
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(54.dp).clip(CircleShape).background(TvCard),
                            ) {
                                if (avatar.isNotBlank()) GlideImage(model = avatar, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                else Icon(Icons.Outlined.Person, null, tint = Color.White, modifier = Modifier.size(26.dp))
                            }
                            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                                Text(ProfileCache.name.orEmpty().ifBlank { "Potify" }, style = TvType.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Potify ${BuildConfig.VERSION_NAME}", style = TvType.bodySmall)
                            }
                        }
                    }
                    item("devices") {
                        TvSettingsActionRow(
                            title = stringResource(R.string.tv_connected_devices_title),
                            subtitle = stringResource(R.string.tv_connected_devices_summary),
                            value = SongPlayer.activeDevice.value?.name.orEmpty(),
                            onClick = { showDevices = true },
                        )
                    }
                    item("signout") {
                        TvSettingsActionRow(
                            title = stringResource(R.string.tv_settings_sign_out),
                            subtitle = stringResource(R.string.tv_whos_listening),
                            value = "",
                            onClick = { SessionActions.logout(Graph.app) },
                        )
                    }
                }
                1 -> {
                    item("quality") {
                        TvSettingsActionRow(
                            title = stringResource(R.string.tv_streaming_quality_title),
                            subtitle = stringResource(R.string.tv_streaming_quality_summary),
                            value = tvQualityLabel(streamingQuality),
                            onClick = {
                                val all = StreamingQuality.entries
                                val next = all[(all.indexOf(streamingQuality) + 1) % all.size]
                                streamingQuality = next
                                setStreamingQuality(context, next)
                            },
                        )
                    }
                    item("connect") {
                        TvSettingsToggleRow(
                            title = stringResource(R.string.tv_settings_connect_title),
                            subtitle = stringResource(R.string.tv_settings_connect_summary),
                            checked = ConnectMirrorPref.on,
                            onToggle = { ConnectMirrorPref.set(context, !ConnectMirrorPref.on) },
                        )
                    }
                    item("autoplay") {
                        TvSettingsToggleRow(
                            title = stringResource(R.string.tv_settings_autoplay_title),
                            subtitle = stringResource(R.string.tv_settings_autoplay_summary),
                            checked = AutoplayPref.on,
                            onToggle = { AutoplayPref.set(context, !AutoplayPref.on) },
                        )
                    }
                    item("even_shuffle") {
                        TvSettingsToggleRow(
                            title = stringResource(R.string.tv_even_shuffle_title),
                            subtitle = stringResource(R.string.tv_even_shuffle_summary),
                            checked = AppShufflePref.on,
                            onToggle = { AppShufflePref.set(context, !AppShufflePref.on) },
                        )
                    }
                    item("smart") {
                        TvSettingsToggleRow(
                            title = stringResource(R.string.tv_smart_shuffle_title),
                            subtitle = stringResource(R.string.tv_smart_shuffle_summary),
                            checked = SmartShufflePref.on,
                            onToggle = { SmartShufflePref.set(context, !SmartShufflePref.on) },
                        )
                    }
                    item("show_video") {
                        TvSettingsToggleRow(
                            title = stringResource(R.string.tv_show_video_title),
                            subtitle = stringResource(R.string.tv_show_video_summary),
                            checked = TvMediaPrefs.showVideo,
                            onToggle = { TvMediaPrefs.setShowVideo(context, !TvMediaPrefs.showVideo) },
                        )
                    }
                    item("default_video") {
                        TvSettingsToggleRow(
                            title = stringResource(R.string.tv_default_video_title),
                            subtitle = stringResource(R.string.tv_default_video_summary),
                            checked = TvMediaPrefs.defaultVideo && TvMediaPrefs.showVideo,
                            onToggle = {
                                val next = !(TvMediaPrefs.defaultVideo && TvMediaPrefs.showVideo)
                                if (next && !TvMediaPrefs.showVideo) TvMediaPrefs.setShowVideo(context, true)
                                TvMediaPrefs.setDefaultVideo(context, next)
                            },
                        )
                    }
                    item("default_canvas") {
                        TvSettingsToggleRow(
                            title = stringResource(R.string.tv_default_canvas_title),
                            subtitle = stringResource(R.string.tv_default_canvas_summary),
                            checked = TvMediaPrefs.defaultCanvas,
                            onToggle = { TvMediaPrefs.setDefaultCanvas(context, !TvMediaPrefs.defaultCanvas) },
                        )
                    }
                    item("crossfade") {
                        val secs = CrossfadePref.seconds
                        TvSettingsActionRow(
                            title = stringResource(R.string.tv_crossfade_title),
                            subtitle = stringResource(R.string.tv_crossfade_summary),
                            value = if (secs == 0) stringResource(R.string.tv_sleep_off) else "${secs}s",
                            onClick = {
                                val next = when (secs) {
                                    0 -> 3
                                    3 -> 6
                                    6 -> 9
                                    9 -> 12
                                    else -> 0
                                }
                                CrossfadePref.set(context, next)
                            },
                        )
                    }
                    item("sleep") {
                        TvSettingsActionRow(
                            title = stringResource(R.string.tv_sleep_timer),
                            subtitle = "",
                            value = tvSleepLabel(sleepEndsAt),
                            onClick = { cycleTvSleepTimer(sleepEndsAt) },
                        )
                    }
                }
                2 -> {
                    item("animated") {
                        val animOn = CoverAnimationPref.mode == CoverAnimationPref.Mode.APPLE_ANIMATED
                        TvSettingsToggleRow(
                            title = stringResource(R.string.tv_animated_covers_title),
                            subtitle = stringResource(R.string.tv_animated_covers_summary),
                            checked = animOn,
                            onToggle = {
                                CoverAnimationPref.set(
                                    context,
                                    if (animOn) CoverAnimationPref.Mode.OFF else CoverAnimationPref.Mode.APPLE_ANIMATED,
                                )
                            },
                        )
                    }
                    item("artist_logo") {
                        TvSettingsToggleRow(
                            title = stringResource(R.string.settings_artist_logo_title),
                            subtitle = stringResource(R.string.settings_artist_logo_detail),
                            checked = ArtistLogoPref.on,
                            onToggle = { ArtistLogoPref.set(context, !ArtistLogoPref.on) },
                        )
                    }
                    item("clips") {
                        TvSettingsToggleRow(
                            title = stringResource(R.string.tv_clips_nav_title),
                            subtitle = stringResource(R.string.tv_clips_nav_summary),
                            checked = VibesNavPref.shown,
                            onToggle = { VibesNavPref.set(context, !VibesNavPref.shown) },
                        )
                    }
                    item("clips_mode") {
                        val video = VibesVisualModePref.useVideo
                        TvSettingsActionRow(
                            title = stringResource(R.string.tv_clips_mode_title),
                            subtitle = "",
                            value = stringResource(if (video) R.string.tv_clips_mode_video else R.string.tv_clips_mode_canvas),
                            onClick = {
                                VibesVisualModePref.set(
                                    context,
                                    if (video) VibesVisualModePref.Mode.CANVAS else VibesVisualModePref.Mode.VIDEO,
                                )
                            },
                        )
                    }
                    item("show_podcasts") {
                        val shown = !HidePodcastsPref.on
                        TvSettingsToggleRow(
                            title = stringResource(R.string.tv_show_podcasts_title),
                            subtitle = stringResource(R.string.tv_show_podcasts_summary),
                            checked = shown,
                            onToggle = { HidePodcastsPref.set(context, shown) },
                        )
                    }
                    item("show_audiobooks") {
                        val shown = !HideAudiobooksPref.on
                        TvSettingsToggleRow(
                            title = stringResource(R.string.tv_show_audiobooks_title),
                            subtitle = stringResource(R.string.tv_show_audiobooks_summary),
                            checked = shown,
                            onToggle = { HideAudiobooksPref.set(context, shown) },
                        )
                    }
                    if (!HideAudiobooksPref.on) {
                        item("audiobook_mode") {
                            val freeOnly = AudiobookModePref.freeOnly
                            TvSettingsActionRow(
                                title = stringResource(R.string.tv_audiobooks_mode_title),
                                subtitle = "",
                                value = stringResource(if (freeOnly) R.string.tv_audiobooks_free_only else R.string.tv_audiobooks_free_paid),
                                onClick = {
                                    AudiobookModePref.set(
                                        context,
                                        if (freeOnly) AudiobookModePref.Mode.FREE_AND_PAID else AudiobookModePref.Mode.FREE_ONLY,
                                    )
                                },
                            )
                        }
                    }
                    item("romanization") {
                        TvSettingsToggleRow(
                            title = stringResource(R.string.tv_lyrics_romanization_title),
                            subtitle = stringResource(R.string.tv_lyrics_romanization_summary),
                            checked = LyricsRomanizationPref.on,
                            onToggle = { LyricsRomanizationPref.set(context, !LyricsRomanizationPref.on) },
                        )
                    }
                    item("data") {
                        TvSettingsToggleRow(
                            title = stringResource(R.string.tv_data_saver_title),
                            subtitle = stringResource(R.string.tv_data_saver_summary),
                            checked = DataSaver.enabled,
                            onToggle = { DataSaver.set(!DataSaver.enabled) },
                        )
                    }
                    item("energy") {
                        TvSettingsToggleRow(
                            title = stringResource(R.string.energy_saver_title),
                            subtitle = stringResource(R.string.energy_saver_summary),
                            checked = energy.manualSaver,
                            onToggle = { EnergySettings.setSaver(!energy.manualSaver) },
                        )
                    }
                    item("dark") {
                        TvSettingsActionRow(
                            title = stringResource(R.string.tv_dark_mode),
                            subtitle = stringResource(R.string.tv_blackout_summary),
                            value = "",
                            onClick = onBlackout,
                        )
                    }
                }
                3 -> {
                    item("ext") {
                        TvSettingsActionRow(
                            title = stringResource(R.string.tv_open_extensions),
                            subtitle = stringResource(R.string.tv_open_extensions_summary),
                            value = stringResource(R.string.tv_ext_count, extCount),
                            onClick = onOpenExtensions,
                        )
                    }
                    val missing = if (Extensions.isReady) Extensions.missingDefaultExtensions(includeUninstalled = true) else emptyList()
                    item("install_defaults") {
                        TvSettingsActionRow(
                            title = stringResource(R.string.tv_install_defaults_title),
                            subtitle = when {
                                installingDefaults && installingName.isNotBlank() -> stringResource(R.string.tv_install_defaults_installing, installingName)
                                missing.isEmpty() -> stringResource(R.string.tv_install_defaults_done)
                                else -> stringResource(R.string.tv_install_defaults_summary, missing.joinToString(", ") { it.name })
                            },
                            value = if (installingDefaults) "…" else if (missing.isEmpty()) stringResource(R.string.tv_saved) else "${missing.size}",
                            onClick = {
                                if (!installingDefaults && Extensions.isReady && missing.isNotEmpty()) {
                                    installingDefaults = true
                                    scope.launch {
                                        val added = Extensions.installDefaultBundle(force = true) { installingName = it }
                                        installingDefaults = false
                                        installingName = ""
                                        extCount = Extensions.registry.value.extensions.size
                                        val msg = if (added > 0) context.getString(R.string.tv_ext_count, extCount)
                                        else context.getString(R.string.page_load_failed)
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                        )
                    }
                }
                else -> {
                    item("clear_cache") {
                        val sizeLabel = cacheBytes?.let { Formatter.formatShortFileSize(context, it) }.orEmpty()
                        TvSettingsActionRow(
                            title = stringResource(R.string.tv_clear_cache_title),
                            subtitle = stringResource(R.string.tv_clear_cache_summary),
                            value = sizeLabel,
                            onClick = {
                                scope.launch {
                                    AppStorage.clearCaches(context)
                                    cacheBytes = runCatching { AppStorage.usage(context).caches }.getOrNull()
                                    Toast.makeText(context, context.getString(R.string.tv_cache_cleared), Toast.LENGTH_SHORT).show()
                                }
                            },
                        )
                    }
                    item("about") {
                        TvSettingsActionRow(
                            title = "Potify for Android TV",
                            subtitle = stringResource(R.string.tv_open_extensions_summary),
                            value = "v${BuildConfig.VERSION_NAME}",
                            onClick = {},
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun tvQualityLabel(q: StreamingQuality): String = stringResource(
    when (q) {
        StreamingQuality.AUTO -> R.string.tv_quality_auto
        StreamingQuality.LOW -> R.string.tv_quality_low
        StreamingQuality.NORMAL -> R.string.tv_quality_normal
        StreamingQuality.HIGH -> R.string.tv_quality_high
        StreamingQuality.VERY_HIGH -> R.string.tv_quality_very_high
    },
)

@Composable
private fun TvSettingsCategoryRow(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        when {
            focused -> TvCardRaised
            selected -> TvSurface
            else -> Color.Transparent
        },
        tween(120),
        label = "setCatBg",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .tvConditionalBorder(focused, RoundedCornerShape(8.dp), 2.dp, Color.White)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(icon, null, tint = if (selected || focused) TvAccent else TvSubtle, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            color = if (selected || focused) Color.White else TvSubtle,
            fontFamily = AppSans,
            fontSize = 14.sp,
            fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
internal fun tvSleepLabel(sleepEndsAt: Long?): String = when {
    sleepEndsAt == null -> stringResource(R.string.tv_sleep_off)
    sleepEndsAt < 0L -> stringResource(R.string.tv_sleep_end_of_track)
    else -> {
        val mins = ((sleepEndsAt - SystemClock.elapsedRealtime() + 59_999L) / 60_000L).coerceAtLeast(1L).toInt()
        stringResource(R.string.tv_sleep_minutes, mins)
    }
}

internal fun cycleTvSleepTimer(current: Long?) {
    val next = when {
        current == null -> 15
        current < 0L -> null
        else -> {
            val mins = (current - SystemClock.elapsedRealtime()) / 60_000L
            when {
                mins <= 15L -> 30
                mins <= 30L -> 60
                else -> 0
            }
        }
    }
    SongPlayer.setSleepTimer(next)
}

@Composable
private fun TvSettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(if (focused) TvCardRaised else TvSurface, tween(120), label = "setTogBg")
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .tvConditionalBorder(focused, RoundedCornerShape(10.dp), 2.dp, Color.White)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onToggle)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = TvType.titleMedium, color = Color.White)
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = TvType.bodySmall)
            }
        }
        Spacer(Modifier.width(16.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = TvAccent,
                uncheckedThumbColor = Color(0xFFB3B3B3),
                uncheckedTrackColor = Color(0xFF3E3E3E),
            ),
        )
    }
}

@Composable
private fun TvSettingsActionRow(
    title: String,
    subtitle: String,
    value: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(if (focused) TvCardRaised else TvSurface, tween(120), label = "setActBg")
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .tvConditionalBorder(focused, RoundedCornerShape(10.dp), 2.dp, Color.White)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = TvType.titleMedium, color = Color.White)
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = TvType.bodySmall)
            }
        }
        if (value.isNotBlank()) {
            Spacer(Modifier.width(16.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (focused) TvAccent else TvCard)
                    .padding(horizontal = 14.dp, vertical = 5.dp),
            ) {
                Text(value, fontFamily = AppSans, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (focused) Color.Black else Color.White)
            }
        }
    }
}
