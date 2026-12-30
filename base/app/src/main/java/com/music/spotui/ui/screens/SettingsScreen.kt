package com.music.spotui.ui.screens

import com.music.spotui.ui.components.verticalScrollbar

import com.music.spotui.data.preferences.TransitionPref.Mode as TransitionMode
import com.music.spotui.ui.theme.tone
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppMuted
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.style.TextOverflow

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.ArrowCircleDown
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import app.myspoti.engine.R
import kotlinx.coroutines.launch
import com.music.spotui.ui.components.DownloadQualityPicker
import com.music.spotui.ui.components.StreamingQualityPicker
import com.music.spotui.ui.theme.AppBackground

private class SettingsHighlightState(
    val token: Long,
    val target: String?,
    val onDone: (Long) -> Unit,
) {
    private var claimed = false
    fun claim(): Boolean {
        if (claimed || target.isNullOrBlank()) return false
        claimed = true
        return true
    }
}

private val LocalSettingsHighlight = androidx.compose.runtime.compositionLocalOf<SettingsHighlightState?> { null }

@Composable
private fun Modifier.settingsHighlight(label: String): Modifier {
    val state = LocalSettingsHighlight.current ?: return this
    val target = state.target ?: return this
    val matched = label.equals(target, ignoreCase = true)
    if (!matched) return this
    val bring = remember(state.token) { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val alpha = remember(state.token) { androidx.compose.animation.core.Animatable(0f) }
    var rowSize by remember(state.token) { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val extraBottom = com.music.spotui.ui.components.bottomBarsSpace() + 40.dp
    androidx.compose.runtime.LaunchedEffect(state.token) {
        if (!state.claim()) return@LaunchedEffect
        try {
            kotlinx.coroutines.delay(90L)
            val topPad = with(density) { 24.dp.toPx() }
            val bottomPad = with(density) { extraBottom.toPx() }
            val w = rowSize.width.toFloat().coerceAtLeast(1f)
            val h = rowSize.height.toFloat().coerceAtLeast(1f)
            runCatching { bring.bringIntoView(androidx.compose.ui.geometry.Rect(0f, -topPad, w, h + bottomPad)) }
            alpha.animateTo(0.22f, androidx.compose.animation.core.tween(220))
            kotlinx.coroutines.delay(950L)
            alpha.animateTo(0f, androidx.compose.animation.core.tween(700))
        } finally {
            state.onDone(state.token)
        }
    }
    return this
        .onSizeChanged { rowSize = it }
        .bringIntoViewRequester(bring)
        .background(Color.White.copy(alpha = alpha.value), RoundedCornerShape(10.dp))
}

/**
 * Settings, on one page: sound quality (streaming and downloads), the download source,
 * data and battery, display, language, and the player's own repair tools.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(navController: NavController, initialCategory: Int? = null) {
    val energy by app.myspoti.power.EnergySettings.state.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var passSend by remember { mutableStateOf(false) }
    var passReceive by remember { mutableStateOf(false) }
    var watchPair by remember { mutableStateOf(false) }
    if (passSend) com.music.spotui.pass.PassSendFlow { passSend = false }
    if (passReceive) com.music.spotui.pass.PassReceiveDialog { passReceive = false }
    if (watchPair) com.music.spotui.wear.WatchPairDialog { watchPair = false }
    // A page inside Settings (Transitions, Wallpaper, Themes) returns to its category on Back.
    var sub by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    // Null shows Spotify-style Settings category list; non-null shows that category's settings.
    var activeCategory by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Int?>(initialCategory) }
    // Settings' search: null while closed.
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    // One-shot highlight request (token + title) from Settings search; cleared on navigation/back/re-search.
    var highlightToken by remember { mutableStateOf(0L) }
    var highlightRequest by remember { mutableStateOf<Pair<Long, String>?>(null) }
    val clearHighlight: () -> Unit = { highlightRequest = null }
    val highlightState = remember(highlightRequest) {
        SettingsHighlightState(highlightRequest?.first ?: 0L, highlightRequest?.second) { doneToken ->
            if (highlightRequest?.first == doneToken) highlightRequest = null
        }
    }
    // One-time "NEW" badges shown only for update users on their first Settings visit after updating.
    val newBadges = remember(ctx) { com.music.spotui.data.preferences.SettingsNewBadges.loadForVisit(ctx) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            highlightRequest = null
            if (newBadges.isNotEmpty()) com.music.spotui.data.preferences.SettingsNewBadges.markSeen(ctx)
        }
    }
    androidx.activity.compose.BackHandler(enabled = query != null || sub != null || activeCategory != null) {
        clearHighlight()
        when {
            query != null -> query = null
            sub != null -> sub = null
            activeCategory != null -> activeCategory = null
        }
    }
    val categoryTitles = remember {
        mapOf(
            0 to R.string.settings_section_playback,
            TAB_SOURCES to R.string.settings_sources_tab,
            TAB_LYRICS to R.string.settings_section_lyrics,
            TAB_DOWNLOADS to R.string.settings_section_downloads,
            TAB_LOOK to R.string.settings_tab_appearance,
            5 to R.string.settings_tab_about,
            TAB_ACCOUNT to R.string.accounts_title,
            TAB_LIBRARY to R.string.settings_section_library,
        )
    }
    val headerTitleRes = when {
        sub == SUB_TRANSITIONS -> R.string.settings_transitions_title
        sub == SUB_WALLPAPER -> R.string.wallpaper_title
        sub == SUB_THEMES -> R.string.themes_title
        activeCategory != null -> categoryTitles[activeCategory] ?: R.string.settings_title
        else -> R.string.settings_title
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalSettingsHighlight provides highlightState) {
    Column(Modifier.fillMaxSize().background(com.music.spotui.ui.theme.PageFill)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (com.music.spotui.data.preferences.WallpaperPref.active) tone(0xFF242424).copy(alpha = 0.90f)
                    else tone(0xFF242424),
                )
                .statusBarsPadding()
                .height(56.dp)
                .padding(horizontal = 4.dp),
        ) {
            IconButton(
                onClick = {
                    clearHighlight()
                    when {
                        sub != null -> sub = null
                        activeCategory != null -> activeCategory = null
                        else -> navController.popBackStack()
                    }
                },
                modifier = Modifier.align(Alignment.CenterStart),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.accessibility_navigate_back), tint = AppText)
            }
            Text(
                text = stringResource(headerTitleRes),
                color = AppText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 52.dp),
            )
            if (sub == null) {
                IconButton(
                    onClick = {
                        clearHighlight()
                        query = if (query == null) "" else null
                    },
                    modifier = Modifier.align(Alignment.CenterEnd),
                ) {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(id = R.drawable.ic_search_big),
                        contentDescription = stringResource(R.string.settings_search),
                        tint = AppText,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
        // The search button: matches the Search screen bar without any green outline.
        query?.let { q ->
            val focus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .height(52.dp)
                    .background(tone(0xFF2A2A2A))
                    .padding(horizontal = 12.dp),
            ) {
                Icon(
                    androidx.compose.ui.res.painterResource(id = R.drawable.ic_search_big),
                    contentDescription = null,
                    tint = AppText,
                )
                androidx.compose.material3.TextField(
                    value = q,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle.Default.copy(
                        fontSize = 16.sp,
                        color = AppText,
                        fontWeight = FontWeight(500),
                        fontFamily = com.music.spotui.ui.theme.AppSans,
                    ),
                    placeholder = {
                        Text(
                            text = stringResource(R.string.settings_search_hint),
                            color = AppMuted,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    },
                    trailingIcon = if (q.isEmpty()) null else {
                        { com.music.spotui.ui.components.SearchClearButton(focus, AppText) { query = "" } }
                    },
                    colors = androidx.compose.material3.TextFieldDefaults.colors(
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedTextColor = AppText,
                        unfocusedTextColor = AppText,
                        cursorColor = AppText,
                    ),
                    modifier = Modifier.weight(1f).focusRequester(focus),
                )
            }
            androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            if (q.isNotBlank()) {
                val hits = SettingsSearch.search(SettingsSearch.classic, q) { ctx.getString(it) }
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
                    if (hits.isEmpty()) Text(stringResource(R.string.settings_search_empty), color = AppMuted, fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp))
                    if (hits.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        SettingsCard {
                            hits.forEachIndexed { idx, h ->
                                SettingsNavRow(
                                    title = stringResource(h.title),
                                    detail = if (h.detail != 0) stringResource(h.detail) else null,
                                    onClick = {
                                        val nextToken = ++highlightToken
                                        highlightRequest = nextToken to ctx.getString(h.title)
                                        query = null
                                        when (h.place) {
                                            SUB_TRANSITIONS -> { activeCategory = 0; sub = SUB_TRANSITIONS }
                                            SUB_WALLPAPER -> { activeCategory = TAB_LOOK; sub = SUB_WALLPAPER }
                                            SUB_THEMES -> { activeCategory = TAB_LOOK; sub = SUB_THEMES }
                                            else -> { sub = null; activeCategory = h.place.toInt() }
                                        }
                                    },
                                )
                                if (idx < hits.lastIndex) SettingsCardDivider()
                            }
                        }
                    }
                    Spacer(Modifier.height(com.music.spotui.ui.components.bottomBarsSpace()))
                }
                return@Column
            }
        }
        if (sub == SUB_TRANSITIONS) {
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
                TransitionsRow()
                Spacer(Modifier.height(com.music.spotui.ui.components.bottomBarsSpace()))
            }
            return@Column
        }
        if (sub == SUB_THEMES) {
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
                ThemesPage()
                Spacer(Modifier.height(com.music.spotui.ui.components.bottomBarsSpace()))
            }
            return@Column
        }
        if (sub == SUB_WALLPAPER) {
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
                WallpaperPage()
                Spacer(Modifier.height(com.music.spotui.ui.components.bottomBarsSpace()))
            }
            return@Column
        }
        val tab = activeCategory
        if (tab == null) {
            remember { com.music.spotui.data.api.ProfileCache.seed(ctx); true }
            val profileName = com.music.spotui.data.api.ProfileCache.name
            val accountSummaryBase = stringResource(R.string.settings_cat_account_summary)
            val accountSummary = if (!profileName.isNullOrBlank()) "$profileName • $accountSummaryBase" else accountSummaryBase
            val dataSaverOn = com.music.spotui.data.DataSaver.enabled
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(tone(0xFF171717))
                        .border(
                            width = 1.dp,
                            color = if (dataSaverOn) com.music.spotui.ui.theme.AppAccent.copy(alpha = 0.6f) else tone(0xFF262626),
                            shape = RoundedCornerShape(14.dp),
                        )
                        .clickable { com.music.spotui.data.DataSaver.set(!dataSaverOn) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Equalizer,
                            contentDescription = null,
                            tint = if (dataSaverOn) com.music.spotui.ui.theme.AppAccent else AppText,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.data_saver_title),
                            color = if (dataSaverOn) com.music.spotui.ui.theme.AppAccent else AppText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(if (dataSaverOn) R.string.data_saver_state_on else R.string.data_saver_state_off),
                            color = AppMuted,
                            fontSize = 12.sp,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                SettingsCategoryRow(
                    icon = Icons.Outlined.AccountCircle,
                    title = stringResource(R.string.accounts_title),
                    subtitle = accountSummary,
                    onClick = { activeCategory = TAB_ACCOUNT },
                )
                SettingsCategoryRow(
                    icon = Icons.AutoMirrored.Outlined.QueueMusic,
                    title = stringResource(R.string.settings_sources_tab),
                    subtitle = stringResource(R.string.settings_cat_sources_summary),
                    onClick = { activeCategory = TAB_SOURCES },
                )
                SettingsCategoryRow(
                    icon = Icons.Outlined.PlayCircle,
                    title = stringResource(R.string.settings_section_playback),
                    subtitle = stringResource(R.string.settings_cat_playback_summary),
                    onClick = { activeCategory = 0 },
                )
                SettingsCategoryRow(
                    icon = Icons.Outlined.Brush,
                    title = stringResource(R.string.settings_tab_appearance),
                    subtitle = stringResource(R.string.settings_cat_appearance_summary),
                    showNew = newBadges.isNotEmpty(),
                    onClick = { activeCategory = TAB_LOOK },
                )
                SettingsCategoryRow(
                    iconRes = R.drawable.ic_lyrics,
                    title = stringResource(R.string.settings_section_lyrics),
                    subtitle = stringResource(R.string.settings_cat_lyrics_summary),
                    onClick = { activeCategory = TAB_LYRICS },
                )
                SettingsCategoryRow(
                    iconRes = R.drawable.ic_download,
                    title = stringResource(R.string.settings_section_downloads),
                    subtitle = stringResource(R.string.settings_cat_downloads_summary),
                    onClick = { activeCategory = TAB_DOWNLOADS },
                )
                SettingsCategoryRow(
                    iconRes = R.drawable.ic_library_big,
                    title = stringResource(R.string.settings_section_library),
                    subtitle = stringResource(R.string.settings_cat_library_summary),
                    onClick = { activeCategory = TAB_LIBRARY },
                )
                SettingsCategoryRow(
                    icon = Icons.Outlined.Info,
                    title = stringResource(R.string.settings_tab_about),
                    subtitle = stringResource(R.string.settings_cat_about_summary, app.myspoti.engine.BuildConfig.VERSION_NAME),
                    onClick = { activeCategory = 5 },
                )
                Spacer(Modifier.height(com.music.spotui.ui.components.bottomBarsSpace()))
            }
            return@Column
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            // The first source of each order, when it is an extension announcing settings in that tab.
            val registry by com.music.spotui.extensions.Extensions.registry.collectAsStateWithLifecycle()
            // A source picked in the player for this session leads too ([com.music.spotui.extensions.SessionSource]).
            val session by com.music.spotui.extensions.Extensions.sessionSource.collectAsStateWithLifecycle()
            if (tab == 0) {
            Section(R.string.settings_section_playback)
            SettingsCard {
                OptionRow(
                    label = stringResource(R.string.volume_pause_zero_title),
                    detail = stringResource(R.string.volume_pause_zero_detail),
                    checked = com.music.spotui.di.VolumePlayback.pauseAtZero,
                    onChecked = { com.music.spotui.di.VolumePlayback.setPause(it) },
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.volume_resume_positive_title),
                    detail = stringResource(R.string.volume_resume_positive_detail),
                    checked = com.music.spotui.di.VolumePlayback.resumeAboveZero,
                    onChecked = { com.music.spotui.di.VolumePlayback.setResume(it) },
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.settings_autoplay_title),
                    detail = stringResource(R.string.settings_autoplay_detail),
                    checked = com.music.spotui.data.preferences.AutoplayPref.on,
                    onChecked = { com.music.spotui.data.preferences.AutoplayPref.set(ctx, it) },
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.music_during_calls_title),
                    detail = stringResource(R.string.music_during_calls_detail),
                    checked = com.music.spotui.data.preferences.MusicDuringCallsPref.on,
                    onChecked = { com.music.spotui.data.preferences.MusicDuringCallsPref.set(ctx, it) },
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.myspoti_shuffle_title),
                    detail = stringResource(R.string.myspoti_shuffle_detail),
                    checked = com.music.spotui.data.preferences.AppShufflePref.on,
                    onChecked = { com.music.spotui.data.preferences.AppShufflePref.set(ctx, it) },
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.settings_smart_shuffle_title),
                    detail = stringResource(R.string.settings_smart_shuffle_detail),
                    checked = com.music.spotui.data.preferences.SmartShufflePref.on,
                    onChecked = { com.music.spotui.data.preferences.SmartShufflePref.set(ctx, it) },
                )
            }
            // An extension above Spotify: its settings, and Spotify's quality (kept, still used for what Spotify plays) leaves.
            val ext = remember(registry, session) { com.music.spotui.extensions.Extensions.sectionPlacement(app.myspoti.extensions.SettingSection.PLAYBACK) }
            ext?.let {
                Spacer(Modifier.height(14.dp))
                SettingsCard { ExtensionSectionSettings(it) }
            }
            if (ext?.hidesAppQuality != true) {
                StreamingQualityPicker(title = R.string.quality_streaming_wifi_title, cardContainer = true)
                StreamingQualityPicker(cellular = true, title = R.string.quality_streaming_cell_title, cardContainer = true)
            }
            Text(
                text = stringResource(R.string.settings_playback_transitions_heading).uppercase(),
                color = AppText,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 6.dp),
            )
            SettingsCard {
                TransitionsLink(onOpen = { sub = SUB_TRANSITIONS })
                SettingsCardDivider()
                // The local player's equalizer, speed and silence skipping (never Spotify's own songs).
                SettingsNavRow(
                    title = stringResource(R.string.equalizer_title),
                    detail = stringResource(R.string.equalizer_settings_detail),
                    onClick = { navController.navigate(com.music.spotui.ui.navigation.Routes.Equalizer.route) },
                )
            }
            // What keeps the music going and what the headset buttons do.
            Section(R.string.settings_section_controls)
            SettingsCard {
                // The native engine plays the account's songs instead of the hidden page (on by default).
                var nativeAudio by remember { mutableStateOf(com.music.spotui.di.NativeAudio.enabled) }
                OptionRow(
                    label = stringResource(R.string.settings_native_audio_title),
                    detail = stringResource(R.string.settings_native_audio_detail),
                    checked = nativeAudio,
                    onChecked = { nativeAudio = it; com.music.spotui.di.NativeAudio.set(ctx, it) },
                )
                SettingsCardDivider()
                var keepPlaying by remember { mutableStateOf(app.myspoti.host.android.PlaybackService.keepsPlayingOnClose(ctx)) }
                OptionRow(
                    label = stringResource(R.string.settings_keep_playing_title),
                    detail = stringResource(R.string.settings_keep_playing_detail),
                    checked = keepPlaying,
                    onChecked = { keepPlaying = it; app.myspoti.host.android.PlaybackService.setKeepsPlayingOnClose(ctx, it) },
                )
                SettingsCardDivider()
                var headsetSkip by remember { mutableStateOf(app.myspoti.host.android.PlaybackService.skipsOnEpisodes(ctx)) }
                OptionRow(
                    label = stringResource(R.string.settings_headset_skip_title),
                    detail = stringResource(R.string.settings_headset_skip_detail),
                    checked = headsetSkip,
                    onChecked = { headsetSkip = it; app.myspoti.host.android.PlaybackService.setSkipsOnEpisodes(ctx, it) },
                )
            }
            Section(R.string.settings_section_data)
            SettingsCard {
                OptionRow(
                    label = stringResource(R.string.energy_saver_title),
                    detail = stringResource(R.string.energy_saver_summary),
                    checked = energy.manualSaver,
                    onChecked = app.myspoti.power.EnergySettings::setSaver,
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.smooth_display_title),
                    detail = stringResource(R.string.smooth_display_summary),
                    checked = energy.smoothDisplay,
                    onChecked = app.myspoti.power.EnergySettings::setSmoothDisplay,
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.thermal_guard_title),
                    detail = stringResource(if (energy.policy.thermalLimited) R.string.thermal_guard_active else R.string.thermal_guard_summary),
                    checked = energy.thermalGuard,
                    onChecked = app.myspoti.power.EnergySettings::setThermalGuard,
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.data_saver_title),
                    detail = stringResource(R.string.data_saver_summary),
                    checked = com.music.spotui.data.DataSaver.enabled,
                    onChecked = com.music.spotui.data.DataSaver::set,
                )
                SettingsCardDivider()
                // Battery optimization off = music and Connect keep going with the screen off.
                var exempt by remember { androidx.compose.runtime.mutableStateOf(app.myspoti.power.BatteryExemption.isExempt(ctx)) }
                androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                    exempt = app.myspoti.power.BatteryExemption.isExempt(ctx)
                }
                OptionRow(
                    label = stringResource(R.string.background_playback_title),
                    detail = stringResource(if (exempt) R.string.background_playback_on else R.string.background_playback_off),
                    checked = exempt,
                    onChecked = {
                        if (exempt) ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        else app.myspoti.power.BatteryExemption.request(ctx)
                    },
                )
                // Samsung's "Sleeping apps" is a second list: the app has to be in Never sleeping apps too.
                if (app.myspoti.power.BatteryExemption.isSamsung()) {
                    SettingsCardDivider()
                    SettingsNavRow(
                        title = stringResource(R.string.background_playback_open),
                        detail = stringResource(R.string.background_playback_samsung),
                        onClick = { app.myspoti.power.BatteryExemption.openAppSettings(ctx) },
                    )
                }
            }
            }
            if (tab == TAB_LIBRARY) {
            // What the library shows and what it tells about.
            Section(R.string.settings_section_library)
            SettingsCard {
                OptionRow(
                    label = stringResource(R.string.settings_release_notify),
                    detail = stringResource(R.string.settings_release_notify_detail),
                    checked = com.music.spotui.data.NewReleaseNotifier.on,
                    onChecked = { com.music.spotui.data.NewReleaseNotifier.setOn(ctx, it) },
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.settings_local_files_shown),
                    detail = stringResource(R.string.settings_local_files_shown_detail),
                    checked = com.music.spotui.data.preferences.LocalFilesPref.shown,
                    onChecked = { com.music.spotui.data.preferences.LocalFilesPref.set(ctx, it) },
                )
                SettingsCardDivider()
                // Live Radio: adds the pinned Library row under Local Files (see com.music.spotui.radio).
                OptionRow(
                    label = stringResource(R.string.live_radio_settings_title),
                    detail = stringResource(R.string.live_radio_settings_detail),
                    checked = com.music.spotui.radio.RadioFeaturePref.on,
                    onChecked = { com.music.spotui.radio.RadioFeaturePref.set(ctx, it) },
                )
                if (com.music.spotui.radio.RadioFeaturePref.on) {
                    SettingsCardDivider()
                    OptionRow(
                        label = stringResource(R.string.live_radio_allow_http_title),
                        detail = stringResource(R.string.live_radio_allow_http_detail),
                        checked = com.music.spotui.radio.RadioFeaturePref.allowHttp,
                        onChecked = { com.music.spotui.radio.RadioFeaturePref.setAllowHttp(ctx, it) },
                    )
                }
                SettingsCardDivider()
                // Songs marked "Not interested": skipped by lists, listed here to be shown again.
                SettingsNavRow(
                    title = stringResource(R.string.hidden_songs_title),
                    detail = stringResource(R.string.hidden_songs_detail),
                    onClick = { navController.navigate(com.music.spotui.ui.navigation.Routes.HiddenSongs.route) },
                )
                SettingsCardDivider()
                SettingsNavRow(
                    title = stringResource(R.string.settings_music_transfer_title),
                    detail = stringResource(R.string.settings_music_transfer_detail),
                    onClick = {
                        runCatching {
                            ctx.startActivity(
                                android.content.Intent(
                                    android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse("https://www.tunemymusic.com/features/transfer"),
                                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                )
            }
            // Podcasts: SponsorBlock (SponsorBlockSettings.kt).
            SponsorBlockSettings()
            }
            if (tab == TAB_LYRICS) {
            // Lyrics: starts straight with animation style pills, then toggles, translation and appearance.
            Spacer(Modifier.height(10.dp))
            SettingsCard {
                LyricsAnimationRow()
                SettingsCardDivider()
                var wordSync by remember { mutableStateOf(com.music.spotui.data.preferences.isLyricsWordSync(ctx)) }
                OptionRow(
                    label = stringResource(R.string.lyrics_word_sync_title),
                    detail = stringResource(if (wordSync) R.string.lyrics_word_sync_on else R.string.lyrics_word_sync_off),
                    checked = wordSync,
                    onChecked = {
                        wordSync = it
                        com.music.spotui.data.preferences.setLyricsWordSync(ctx, it)
                        com.music.spotui.data.api.LyricsApi.wordSync = it
                        com.music.spotui.data.api.LyricsApi.forgetAll()
                        com.music.spotui.data.api.LyricsApi.bumpSources()
                    },
                )
                SettingsCardDivider()
                // NetEase and Genius after Spotify and LRCLIB (also in the lyrics' own menu).
                var lyricsExtra by remember { mutableStateOf(com.music.spotui.data.preferences.isLyricsExtraSources(ctx)) }
                OptionRow(
                    label = stringResource(R.string.lyrics_extra_title),
                    detail = stringResource(R.string.lyrics_extra_summary),
                    checked = lyricsExtra,
                    onChecked = {
                        lyricsExtra = it
                        com.music.spotui.data.preferences.setLyricsExtraSources(ctx, it)
                        com.music.spotui.data.api.LyricsApi.extraSources = it
                        com.music.spotui.data.api.LyricsApi.extraSourcesOff = !it
                        com.music.spotui.data.api.LyricsApi.forgetAll()
                        com.music.spotui.data.api.LyricsApi.bumpSources()
                    },
                )
                SettingsCardDivider()
                // Genius: the meaning of songs and the notes on their lines, and its lyrics as a last resort.
                OptionRow(
                    label = stringResource(R.string.settings_genius_title),
                    detail = stringResource(R.string.settings_genius_detail),
                    checked = com.music.spotui.data.preferences.GeniusPref.on,
                    onChecked = {
                        com.music.spotui.data.preferences.GeniusPref.set(ctx, it)
                        com.music.spotui.data.api.LyricsApi.forgetAll()
                        com.music.spotui.data.api.LyricsApi.bumpSources()
                    },
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.settings_lyrics_keep_awake_title),
                    detail = stringResource(R.string.settings_lyrics_keep_awake_detail),
                    checked = com.music.spotui.data.preferences.LyricsKeepAwakePref.on,
                    onChecked = { com.music.spotui.data.preferences.LyricsKeepAwakePref.set(ctx, it) },
                )
                SettingsCardDivider()
                // The song in Latin letters under its lines, when the lyrics carry one (as in the lyrics' menu).
                OptionRow(
                    label = stringResource(R.string.lyrics_romanization),
                    detail = stringResource(R.string.settings_lyrics_romanization_detail),
                    checked = com.music.spotui.data.preferences.LyricsRomanizationPref.on,
                    onChecked = { com.music.spotui.data.preferences.LyricsRomanizationPref.set(ctx, it) },
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.lyrics_show_translate_button),
                    detail = stringResource(R.string.lyrics_button_detail),
                    checked = com.music.spotui.data.preferences.LyricsTranslateButtonPref.on,
                    onChecked = { com.music.spotui.data.preferences.LyricsTranslateButtonPref.set(ctx, it) },
                )
                SettingsCardDivider()
                LyricsTranslationRow()
            }
            com.music.spotui.ui.components.LyricsAppearanceControls()
            }
            if (tab == TAB_DOWNLOADS) {
            // Its role quality takes the place of the app's (kept, and still passed to every extension as `quality`).
            val ext = remember(registry) { com.music.spotui.extensions.Extensions.sectionPlacement(app.myspoti.extensions.SettingSection.DOWNLOADS) }
            if (ext?.hidesAppQuality != true) DownloadQualityPicker(cardContainer = true)
            ext?.let {
                SettingsCard { ExtensionSectionSettings(it) }
            }
            SettingsCard {
                // Where downloads come from: the download-source extensions, in the order they are asked.
                if (com.music.spotui.extensions.Extensions.sources(app.myspoti.extensions.Action.DOWNLOAD_SOURCE).isNotEmpty()) {
                    SettingsNavRow(
                        title = stringResource(R.string.sources_download_title),
                        detail = sourceLineSummary(app.myspoti.extensions.Action.DOWNLOAD_SOURCE).orEmpty(),
                        onClick = { activeCategory = TAB_SOURCES },
                    )
                } else {
                    SettingsNavRow(
                        title = stringResource(R.string.downloads_source_row_title),
                        detail = stringResource(
                            if (com.music.spotui.extensions.Extensions.hasDownloadSource()) R.string.downloads_source_row_on
                            else R.string.downloads_source_row_off,
                        ),
                        onClick = { navController.navigate(com.music.spotui.ui.navigation.Routes.Extensions.route) },
                    )
                }
                SettingsCardDivider()
                // A downloaded song's lyrics kept with it, shown without a connection.
                OptionRow(
                    label = stringResource(R.string.settings_download_lyrics_title),
                    detail = stringResource(R.string.settings_download_lyrics_detail),
                    checked = com.music.spotui.data.preferences.LyricsOfflinePref.on,
                    onChecked = { com.music.spotui.data.preferences.LyricsOfflinePref.set(ctx, it) },
                )
                SettingsCardDivider()
                // Songs as plain files in the phone's Download folder, visible in the file manager.
                val publicDownloads = com.music.spotui.data.preferences.isPublicDownloads(ctx)
                val allFilesGranted = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R &&
                    android.os.Environment.isExternalStorageManager()
                OptionRow(
                    label = stringResource(R.string.settings_download_public_title),
                    detail = stringResource(if (publicDownloads && !allFilesGranted) R.string.settings_download_public_needs_access else R.string.settings_download_public_detail),
                    checked = publicDownloads,
                    onChecked = {
                        com.music.spotui.data.preferences.setPublicDownloads(ctx, it)
                        com.music.spotui.data.offline.OfflineStore.refreshPublicMode(ctx)
                        // All files access exists only on Android 11+: on older phones the
                        // toggle simply stays without effect (the store falls back to private).
                        if (it && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R && !allFilesGranted) {
                            ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                                data = android.net.Uri.fromParts("package", ctx.packageName, null)
                                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            })
                        }
                    },
                )
            }
            HorizontalDivider(color = tone(0xFF252525), modifier = Modifier.padding(vertical = 8.dp))
            // What the app keeps on the phone: the caches (emptied here) and the downloads.
            SettingsCard {
                StorageRows()
                if (com.music.spotui.data.offline.OfflineStore.tracks.isNotEmpty()) {
                    SettingsCardDivider()
                    RemoveDownloadsRow()
                }
            }
            }
            if (tab == TAB_LOOK) {
            Section(R.string.settings_section_display)
            SettingsCard {
                OptionRow(
                    label = stringResource(R.string.settings_amoled_theme),
                    detail = stringResource(R.string.settings_amoled_theme_subtitle),
                    checked = energy.blackPreference,
                    onChecked = app.myspoti.power.EnergySettings::setBlackBackground,
                )
                SettingsCardDivider()
                val saverActive = com.music.spotui.data.DataSaver.active
                val canvasBlocked = energy.policy.saverEnabled || saverActive
                OptionRow(
                    label = stringResource(R.string.settings_item_canvas_title),
                    detail = stringResource(
                        when {
                            saverActive -> R.string.data_saver_disabled_note
                            energy.policy.saverEnabled -> R.string.energy_saver_summary
                            else -> R.string.video_settings_canvas_subtitle
                        },
                    ),
                    checked = energy.canvasEnabled && !canvasBlocked,
                    enabled = !canvasBlocked,
                    onChecked = app.myspoti.power.EnergySettings::setCanvasEnabled,
                )
                SettingsCardDivider()
                var canvasWifiOnly by remember { mutableStateOf(com.music.spotui.data.preferences.isCanvasWifiOnly(ctx)) }
                OptionRow(
                    label = stringResource(R.string.canvas_wifi_only),
                    detail = stringResource(if (saverActive) R.string.data_saver_disabled_note else R.string.canvas_wifi_only_detail),
                    checked = canvasWifiOnly,
                    enabled = !saverActive,
                    onChecked = { canvasWifiOnly = it; com.music.spotui.data.preferences.setCanvasWifiOnly(ctx, it) },
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.settings_music_video_title),
                    detail = stringResource(if (saverActive) R.string.data_saver_disabled_note else R.string.settings_music_video_detail),
                    checked = com.music.spotui.data.preferences.MusicVideoPref.on && !saverActive,
                    enabled = !saverActive,
                    onChecked = { com.music.spotui.data.preferences.MusicVideoPref.set(ctx, it) },
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.settings_player_lyrics_card_title),
                    detail = stringResource(R.string.settings_player_lyrics_card_detail),
                    checked = com.music.spotui.data.preferences.PlayerLyricsCardPref.on,
                    onChecked = { com.music.spotui.data.preferences.PlayerLyricsCardPref.set(ctx, it) },
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.settings_player_mini_lyrics_title),
                    detail = stringResource(R.string.settings_player_mini_lyrics_detail),
                    checked = !com.music.spotui.data.preferences.PlayerMiniLyricsPref.on,
                    onChecked = { com.music.spotui.data.preferences.PlayerMiniLyricsPref.set(ctx, !it) },
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.settings_player_source_title),
                    detail = stringResource(R.string.settings_player_source_detail),
                    checked = com.music.spotui.data.preferences.PlayerSourceLinePref.on,
                    onChecked = { com.music.spotui.data.preferences.PlayerSourceLinePref.set(ctx, it) },
                )
                SettingsCardDivider()
                CoverAnimationRow()
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.settings_artist_video_title),
                    detail = stringResource(
                        if (com.music.spotui.data.DataSaver.active) R.string.data_saver_disabled_note
                        else R.string.settings_artist_video_detail,
                    ),
                    checked = com.music.spotui.data.preferences.ArtistVideoPref.on && !com.music.spotui.data.DataSaver.active,
                    enabled = !com.music.spotui.data.DataSaver.active,
                    isNew = com.music.spotui.data.preferences.SettingsNewBadges.KEY_ARTIST_VIDEO in newBadges,
                    onChecked = { com.music.spotui.data.preferences.ArtistVideoPref.set(ctx, it) },
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.settings_artist_logo_title),
                    detail = stringResource(
                        if (com.music.spotui.data.DataSaver.active) R.string.data_saver_disabled_note
                        else R.string.settings_artist_logo_detail,
                    ),
                    checked = com.music.spotui.data.preferences.ArtistLogoPref.on && !com.music.spotui.data.DataSaver.active,
                    enabled = !com.music.spotui.data.DataSaver.active,
                    isNew = com.music.spotui.data.preferences.SettingsNewBadges.KEY_ARTIST_LOGO in newBadges,
                    onChecked = { com.music.spotui.data.preferences.ArtistLogoPref.set(ctx, it) },
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.settings_progress_album_color_title),
                    detail = stringResource(R.string.settings_progress_album_color_detail),
                    checked = com.music.spotui.data.preferences.ProgressAlbumColorPref.on,
                    isNew = com.music.spotui.data.preferences.SettingsNewBadges.KEY_PROGRESS_COLOR in newBadges,
                    onChecked = { com.music.spotui.data.preferences.ProgressAlbumColorPref.set(ctx, it) },
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.settings_solid_nav_title),
                    detail = stringResource(R.string.settings_solid_nav_detail),
                    checked = com.music.spotui.data.preferences.SolidNavBar.on,
                    onChecked = { com.music.spotui.data.preferences.SolidNavBar.set(ctx, it) },
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.settings_vibes_tab_title),
                    detail = stringResource(R.string.settings_vibes_tab_detail),
                    checked = com.music.spotui.data.preferences.VibesNavPref.shown,
                    onChecked = { com.music.spotui.data.preferences.VibesNavPref.set(ctx, it) },
                )
                SettingsCardDivider()
                VibesVisualModeRow()
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.settings_song_pip_title),
                    detail = stringResource(R.string.settings_song_pip_detail),
                    checked = com.music.spotui.data.preferences.SongPipPref.on,
                    onChecked = { com.music.spotui.data.preferences.SongPipPref.set(ctx, it) },
                )
            }
            Section(R.string.settings_section_home_content)
            SettingsCard {
                OptionRow(
                    label = stringResource(R.string.settings_hide_dj_title),
                    detail = stringResource(R.string.settings_hide_dj_detail),
                    checked = com.music.spotui.data.preferences.HideDjPref.on,
                    onChecked = { com.music.spotui.data.preferences.HideDjPref.set(ctx, it) },
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.settings_hide_podcasts_title),
                    detail = stringResource(R.string.settings_hide_podcasts_detail),
                    checked = com.music.spotui.data.preferences.HidePodcastsPref.on,
                    onChecked = { com.music.spotui.data.preferences.HidePodcastsPref.set(ctx, it) },
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.settings_hide_audiobooks_title),
                    detail = stringResource(R.string.settings_hide_audiobooks_detail),
                    checked = com.music.spotui.data.preferences.HideAudiobooksPref.on,
                    onChecked = { com.music.spotui.data.preferences.HideAudiobooksPref.set(ctx, it) },
                )
                if (!com.music.spotui.data.preferences.HideAudiobooksPref.on) {
                    SettingsCardDivider()
                    val bookMode = com.music.spotui.data.preferences.AudiobookModePref.mode
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(
                            stringResource(R.string.settings_audiobooks_title),
                            color = AppText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            stringResource(R.string.settings_audiobooks_detail),
                            color = AppMuted,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                com.music.spotui.data.preferences.AudiobookModePref.Mode.FREE_ONLY to R.string.settings_audiobooks_free,
                                com.music.spotui.data.preferences.AudiobookModePref.Mode.FREE_AND_PAID to R.string.settings_audiobooks_free_paid,
                            ).forEach { (mode, labelRes) ->
                                val selected = bookMode == mode
                                Text(
                                    stringResource(labelRes),
                                    color = if (selected) Color.Black else AppText,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (selected) AppAccent else tone(0xFF2E2E2E))
                                        .clickable { com.music.spotui.data.preferences.AudiobookModePref.set(ctx, mode) }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
            Section(R.string.settings_section_color_theme)
            SettingsCard {
                // Material You: the wallpaper's accent (Android 12+), in place of the one picked below.
                if (com.music.spotui.data.preferences.DynamicColorPref.available) {
                    OptionRow(
                        label = stringResource(R.string.settings_dynamic_color_title),
                        detail = stringResource(R.string.settings_dynamic_color_detail),
                        checked = com.music.spotui.data.preferences.DynamicColorPref.on,
                        onChecked = { com.music.spotui.data.preferences.DynamicColorPref.set(ctx, it) },
                    )
                    SettingsCardDivider()
                }
                OptionRow(
                    label = stringResource(R.string.settings_system_font_title),
                    detail = stringResource(R.string.settings_system_font_detail),
                    checked = com.music.spotui.data.preferences.AppFontPref.system,
                    onChecked = { com.music.spotui.data.preferences.AppFontPref.set(ctx, it) },
                )
                SettingsCardDivider()
                WallpaperLink(onOpen = { sub = SUB_WALLPAPER })
                SettingsCardDivider()
                ThemesLink(onOpen = { sub = SUB_THEMES })
                SettingsCardDivider()
                AppIconRow()
            }
            Section(R.string.settings_section_system_display)
            SettingsCard {
                OrientationRow()
                SettingsCardDivider()
                LanguageRow()
            }
            }
            if (tab == TAB_SOURCES) {
            val anySource = com.music.spotui.extensions.Extensions.sources(app.myspoti.extensions.Action.AUDIO_SOURCE).isNotEmpty() ||
                com.music.spotui.extensions.Extensions.sources(app.myspoti.extensions.Action.DOWNLOAD_SOURCE).isNotEmpty()
            if (!anySource) {
                Spacer(Modifier.height(12.dp))
                SettingsCard {
                    Text(stringResource(R.string.settings_sources_none), color = AppMuted, fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp))
                }
            }
            if (com.music.spotui.extensions.Extensions.sources(app.myspoti.extensions.Action.AUDIO_SOURCE).isNotEmpty())
                SourcesBlock(app.myspoti.extensions.Action.AUDIO_SOURCE, navController)
            if (com.music.spotui.extensions.Extensions.sources(app.myspoti.extensions.Action.DOWNLOAD_SOURCE).isNotEmpty())
                SourcesBlock(app.myspoti.extensions.Action.DOWNLOAD_SOURCE, navController)
            // Where searches, albums and artists come from: the metadata providers, in their order.
            Section(R.string.metadata_title)
            SettingsCard {
                MetadataOrderList(SourceLook.Classic, rowPadding = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
            }
            Text(stringResource(R.string.metadata_footer), color = AppMuted, fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            ExtensionSettingsRows(navController)
            // Third-party extensions: lyrics, a song's audio, scripts reacting to the music.
            Spacer(Modifier.height(12.dp))
            SettingsCard {
                SettingsNavRow(
                    title = stringResource(R.string.extensions_title),
                    detail = stringResource(R.string.extensions_row_detail),
                    onClick = { navController.navigate(com.music.spotui.ui.navigation.Routes.Extensions.route) },
                )
                SettingsCardDivider()
                OptionRow(
                    label = stringResource(R.string.extensions_auto_update_title),
                    detail = stringResource(R.string.extensions_auto_update_detail),
                    checked = com.music.spotui.extensions.ExtensionUpdates.autoUpdate,
                    onChecked = { com.music.spotui.extensions.ExtensionUpdates.setAutoUpdate(ctx, it) },
                )
            }
            }
            if (tab == 5) {
            Section(R.string.settings_section_app)
            SettingsCard {
                AboutRow()
                SettingsCardDivider()
                // A18: the launch check can be turned off; the manual check below keeps working.
                OptionRow(
                    label = stringResource(R.string.settings_auto_update_title),
                    detail = stringResource(R.string.settings_auto_update_detail),
                    checked = com.music.spotui.data.preferences.AutoUpdateCheckPref.on,
                    onChecked = { com.music.spotui.data.preferences.AutoUpdateCheckPref.set(ctx, it) },
                )
                SettingsCardDivider()
                SettingsNavRow(
                    title = stringResource(R.string.settings_star_repo_title),
                    detail = stringResource(R.string.settings_star_repo_detail),
                    onClick = {
                        val repoUrl = app.myspoti.engine.BuildConfig.PROJECT_URL.ifBlank { "https://github.com/amorish/Potify" }
                        runCatching {
                            ctx.startActivity(
                                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(repoUrl))
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                )
                SettingsCardDivider()
                SettingsNavRow(
                    title = stringResource(R.string.about_donate_title),
                    detail = stringResource(R.string.about_donate_detail),
                    onClick = {
                        runCatching {
                            ctx.startActivity(
                                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://buymeacoffee.com/amorish"))
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                )
                SettingsCardDivider()
                // The hidden Web Player stuck or crashed: rebuild it without leaving the app.
                SettingsNavRow(
                    title = stringResource(R.string.restart_player_title),
                    detail = stringResource(R.string.restart_player_detail),
                    onClick = {
                        app.myspoti.host.android.MyspotiRuntime.host.reload()
                        // Reported: nothing said the restart happened.
                        android.widget.Toast.makeText(ctx, ctx.getString(R.string.restart_player_done), android.widget.Toast.LENGTH_SHORT).show()
                    },
                )
                SettingsCardDivider()
                // The report a tester hands us. The engine's log is otherwise reachable only through
                // adb logcat, which the person reporting the bug cannot run.
                SettingsNavRow(
                    title = stringResource(R.string.diagnostic_export_title),
                    detail = stringResource(R.string.diagnostic_export_detail),
                    onClick = {
                        val file = runCatching { app.myspoti.host.android.DiagnosticReport.export(ctx) }.getOrNull()
                        if (file != null) shareDiagnosticReport(ctx, file)
                        else android.widget.Toast.makeText(ctx, ctx.getString(R.string.diagnostic_export_failed), android.widget.Toast.LENGTH_SHORT).show()
                    },
                )
            }
            }
            if (tab == 6) {
            // The account provider: where the library is read from and extension plays are counted (one at a time),
            // with the counting itself right under it.
            SettingsCard {
                AccountProviderRows()
                if (com.music.spotui.data.preferences.AccountProviderPref.id != app.myspoti.api.account.AccountProviders.NONE) {
                    SettingsCardDivider()
                    OptionRow(
                        label = stringResource(R.string.settings_connect_mirror_title),
                        detail = stringResource(R.string.settings_connect_mirror_detail),
                        checked = com.music.spotui.data.preferences.ConnectMirrorPref.on,
                        onChecked = { com.music.spotui.data.preferences.ConnectMirrorPref.set(ctx, it) },
                    )
                }
            }
            // The Spotify accounts kept on the phone: switch, add, remove; Spotify account page; and signing this one out.
            Section(R.string.accounts_title)
            SettingsCard {
                com.music.spotui.ui.components.AccountsList(horizontalPadding = 16.dp)
                SettingsCardDivider()
                SettingsNavRow(
                    title = stringResource(R.string.account_page_title),
                    detail = stringResource(R.string.account_page_detail),
                    onClick = { AccountBrowser.open(ctx, AccountBrowser.ACCOUNT_URL) },
                )
                SettingsCardDivider()
                SettingsNavRow(
                    title = stringResource(R.string.connect_device_menu_logout),
                    detail = null,
                    destructive = true,
                    onClick = { com.music.spotui.di.SessionActions.logout(com.music.spotui.di.Graph.app) },
                )
            }
            // Organized YouTube Music two-way Liked Music sync section inside Accounts.
            YouTubeMusicSyncAccountSection()
            // The setup and the session passed to or from another of the user's devices (a QR code, the same Wi-Fi).
            Section(R.string.pass_section)
            SettingsCard {
                SettingsNavRow(
                    title = stringResource(R.string.pass_send),
                    detail = stringResource(R.string.pass_send_detail),
                    onClick = { passSend = true },
                )
                SettingsCardDivider()
                SettingsNavRow(
                    title = stringResource(R.string.pass_receive),
                    detail = stringResource(R.string.pass_receive_detail),
                    onClick = { passReceive = true },
                )
                SettingsCardDivider()
                SettingsNavRow(
                    title = "Pair watch",
                    detail = "Show a 6-digit code to connect Potify Wear over Wi-Fi",
                    onClick = { watchPair = true },
                )
            }
            // Built-in Last.fm removed per user request.
            }
            // Clear of the mini player and the navigation bar, as every other page (96 dp left the
            // last rows, "Restart the player" among them, under the mini player).
            Spacer(Modifier.height(com.music.spotui.ui.components.bottomBarsSpace()))
        }
    }
    }
}

/**
 * Organized YouTube Music connection & two-way Liked Music sync section inside Settings -> Accounts.
 * Disconnect completely signs out of the isolated WebView profile and flips straight into Connect.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun YouTubeMusicSyncAccountSection() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val syncScope = androidx.compose.runtime.rememberCoroutineScope()
    val syncEnabled by com.music.spotui.data.sync.LikedMusicSync.enabled.collectAsStateWithLifecycle()
    val syncBusy by com.music.spotui.data.sync.LikedMusicSync.busy.collectAsStateWithLifecycle()
    val syncStatus by com.music.spotui.data.sync.LikedMusicSync.status.collectAsStateWithLifecycle()
    val unmatchedSpotify by com.music.spotui.data.sync.LikedMusicSync.unmatchedSpotify.collectAsStateWithLifecycle()
    val unmatchedYtm by com.music.spotui.data.sync.LikedMusicSync.unmatchedYtm.collectAsStateWithLifecycle()
    var ytmSignedIn by remember { mutableStateOf(false) }
    var ytmProfile by remember { mutableStateOf(com.music.spotui.data.sync.YtMusicSyncClient.cachedProfile(ctx)) }
    var enableAfterSignIn by remember { mutableStateOf(false) }
    var authBusy by remember { mutableStateOf(false) }
    var showUnmatchedSheet by remember { mutableStateOf(false) }
    val totalUnmatched = unmatchedSpotify.size + unmatchedYtm.size

    androidx.compose.runtime.LaunchedEffect(syncEnabled) {
        val signed = com.music.spotui.data.sync.YtMusicSyncClient.isSignedIn(ctx)
        ytmSignedIn = signed
        if (signed) {
            if (ytmProfile == null) {
                ytmProfile = com.music.spotui.data.sync.YtMusicSyncClient.cachedProfile(ctx)
            }
            com.music.spotui.data.sync.YtMusicSyncClient.fetchAccountProfile(ctx)?.let { ytmProfile = it }
        } else {
            ytmProfile = null
        }
    }

    val ytmLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        val shouldEnable = enableAfterSignIn
        enableAfterSignIn = false
        syncScope.launch {
            authBusy = true
            try {
                val signed = res.resultCode == android.app.Activity.RESULT_OK &&
                    com.music.spotui.data.sync.YtMusicSyncClient.isSignedIn(ctx)
                ytmSignedIn = signed
                if (signed) {
                    ytmProfile = com.music.spotui.data.sync.YtMusicSyncClient.fetchAccountProfile(ctx)
                        ?: com.music.spotui.data.sync.YtMusicSyncClient.cachedProfile(ctx)
                    if (shouldEnable) {
                        val baseline = com.music.spotui.data.sync.LikedMusicSync.enableWithBaseline(ctx)
                        if (baseline.isFailure) {
                            android.widget.Toast.makeText(ctx, R.string.settings_liked_sync_failed, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                } else {
                    ytmProfile = null
                }
            } finally {
                authBusy = false
            }
        }
    }

    if (showUnmatchedSheet) {
        com.music.spotui.ui.components.LookSheet(
            onDismissRequest = { showUnmatchedSheet = false },
            containerColor = tone(0xFF1F1F1F),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    stringResource(R.string.settings_liked_sync_unmatched_title, totalUnmatched),
                    color = AppText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    stringResource(R.string.settings_liked_sync_unmatched_subtitle),
                    color = AppMuted,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
                )
                val unmatchedScroll = rememberScrollState()
                com.music.spotui.ui.components.ScrollCueOverlay(
                    state = unmatchedScroll,
                    fadeColor = tone(0xFF1F1F1F),
                    hint = "Scroll to see all unmatched songs",
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 340.dp)
                            .verticalScrollbar(unmatchedScroll)
                            .verticalScroll(unmatchedScroll)
                            .padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (unmatchedSpotify.isNotEmpty()) {
                            Text(stringResource(R.string.settings_liked_sync_unmatched_spotify), color = AppAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            unmatchedSpotify.forEach { t ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(tone(0xFF282828))
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                ) {
                                    Text(t.title, color = AppText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (t.artist.isNotBlank()) Text(t.artist, color = AppMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        if (unmatchedYtm.isNotEmpty()) {
                            Text(
                                stringResource(R.string.settings_liked_sync_unmatched_ytm),
                                color = AppAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = if (unmatchedSpotify.isNotEmpty()) 6.dp else 0.dp),
                            )
                            unmatchedYtm.forEach { t ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(tone(0xFF282828))
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                ) {
                                    Text(t.title, color = AppText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (t.artist.isNotBlank()) Text(t.artist, color = AppMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(50))
                        .background(AppAccent)
                        .clickable {
                            showUnmatchedSheet = false
                            if (!syncBusy) com.music.spotui.data.sync.LikedMusicSync.scheduleSync(force = true)
                        }
                        .padding(vertical = 12.dp),
                ) {
                    Text(
                        stringResource(R.string.settings_liked_sync_unmatched_retry),
                        color = Color.Black,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }

    val likedSyncDetail = stringResource(
        when {
            syncBusy -> R.string.settings_liked_sync_busy
            syncEnabled && !ytmSignedIn -> R.string.settings_liked_sync_reconnect
            else -> R.string.settings_liked_sync_detail
        },
    )

    val toggleLikedSync: (Boolean) -> Unit = toggle@{ want ->
        // Always let the user turn sync OFF even if a previous sync is still running.
        if (!want) {
            com.music.spotui.data.sync.LikedMusicSync.disable(ctx)
            return@toggle
        }
        if (syncBusy || authBusy) return@toggle
        syncScope.launch {
            val signed = com.music.spotui.data.sync.YtMusicSyncClient.isSignedIn(ctx)
            ytmSignedIn = signed
            if (!signed) {
                enableAfterSignIn = true
                ytmLauncher.launch(com.music.spotui.data.sync.YtMusicSignInActivity.intent(ctx))
            } else {
                val baseline = com.music.spotui.data.sync.LikedMusicSync.enableWithBaseline(ctx)
                if (baseline.isFailure) {
                    android.widget.Toast.makeText(ctx, R.string.settings_liked_sync_failed, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Section(R.string.settings_ytm_sync_section)
    SettingsCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .settingsHighlight(stringResource(R.string.settings_ytm_sync_section))
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            if (ytmSignedIn) {
                com.music.spotui.ui.components.ProfileAvatar(
                    url = ytmProfile?.avatarUrl?.takeIf { it.isNotBlank() },
                    name = ytmProfile?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.settings_ytm_account_title),
                    size = 44.dp,
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    if (ytmSignedIn && !ytmProfile?.name.isNullOrBlank()) ytmProfile!!.name
                    else stringResource(R.string.settings_ytm_account_title),
                    color = AppText,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = if (ytmSignedIn) {
                    listOfNotNull(
                        ytmProfile?.handle?.takeIf { it.isNotBlank() },
                        stringResource(R.string.settings_ytm_connected_detail),
                    ).joinToString(" · ")
                } else {
                    stringResource(R.string.settings_ytm_connect_detail)
                }
                Text(
                    subtitle,
                    color = if (ytmSignedIn) AppAccent else AppMuted,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (authBusy) {
                androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = AppAccent,
                    strokeWidth = 2.dp,
                )
            } else if (ytmSignedIn) {
                Text(
                    stringResource(R.string.settings_ytm_disconnect),
                    color = Color(0xFFFF6B6B),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .border(1.dp, Color(0xFFFF6B6B).copy(alpha = 0.55f), RoundedCornerShape(50))
                        .clickable {
                            syncScope.launch {
                                authBusy = true
                                try {
                                    com.music.spotui.data.sync.LikedMusicSync.disable(ctx)
                                    com.music.spotui.data.sync.YtMusicSyncClient.signOut(ctx)
                                    ytmSignedIn = false
                                    ytmProfile = null
                                    android.widget.Toast.makeText(ctx, R.string.settings_ytm_disconnected_toast, android.widget.Toast.LENGTH_SHORT).show()
                                } finally {
                                    authBusy = false
                                }
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                )
            } else {
                Text(
                    stringResource(R.string.settings_ytm_connect),
                    color = Color.Black,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(AppAccent)
                        .clickable {
                            enableAfterSignIn = false
                            ytmLauncher.launch(com.music.spotui.data.sync.YtMusicSignInActivity.intent(ctx))
                        }
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                )
            }
        }
        SettingsCardDivider()
        OptionRow(
            label = stringResource(R.string.settings_liked_sync_title),
            detail = likedSyncDetail,
            checked = syncEnabled,
            onChecked = toggleLikedSync,
        )
        if (syncEnabled && ytmSignedIn) {
            SettingsCardDivider()
            SettingsNavRow(
                title = stringResource(R.string.settings_liked_sync_now),
                detail = syncStatus ?: stringResource(R.string.settings_liked_sync_now_detail),
                onClick = {
                    if (totalUnmatched > 0) showUnmatchedSheet = true
                    else if (!syncBusy) com.music.spotui.data.sync.LikedMusicSync.scheduleSync(force = true)
                },
            )
        }
    }
}

/**
 * The installed extensions that declare settings (manifest `settings`), each one opening its page,
 * where they are edited. Nothing when none has any.
 */
@Composable
private fun ExtensionSettingsRows(navController: NavController) {
    val registry by com.music.spotui.extensions.Extensions.registry.collectAsStateWithLifecycle()
    val withSettings = registry.extensions.mapNotNull { e ->
        com.music.spotui.extensions.Extensions.manifest(e.id)?.settings?.takeIf { it.isNotEmpty() }?.let { e to it }
    }
    if (withSettings.isEmpty()) return
    Section(R.string.extensions_title)
    SettingsCard {
        withSettings.forEachIndexed { idx, (e, settings) ->
            SettingsNavRow(
                title = e.name,
                detail = settings.joinToString { it.label },
                onClick = { navController.navigate(installedRoute(e.id)) },
            )
            if (idx < withSettings.lastIndex) SettingsCardDivider()
        }
    }
}

/** The order a source action asks extensions in ([SourceOrderList]); nothing without any such extension. */
@Composable
private fun SourcesBlock(action: app.myspoti.extensions.Action, navController: NavController) {
    val registry by com.music.spotui.extensions.Extensions.registry.collectAsStateWithLifecycle()
    val audio = action == app.myspoti.extensions.Action.AUDIO_SOURCE
    if (remember(registry) { com.music.spotui.extensions.Extensions.sources(action).isEmpty() }) return
    Section(if (audio) R.string.sources_audio_title else R.string.sources_download_title)
    SettingsCard {
        SourceOrderList(
            action,
            withAccount = audio,
            look = SourceLook.Classic,
            onOpen = { navController.navigate(installedRoute(it)) },
            rowPadding = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
    Text(stringResource(if (audio) R.string.sources_audio_footer else R.string.sources_download_footer), color = AppMuted, fontSize = 12.sp,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
}

@Composable
internal fun Section(title: Int) {
    val label = stringResource(title)
    Text(
        text = label,
        color = AppText,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .fillMaxWidth()
            .settingsHighlight(label)
            .padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 6.dp),
    )
}

@Composable
internal fun SettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        content = content,
    )
}

@Composable
internal fun SettingsCardDivider() {
    Spacer(Modifier.height(2.dp))
}

@Composable
internal fun SettingsNavRow(
    title: String,
    detail: String?,
    value: String? = null,
    valueColor: Color = com.music.spotui.ui.theme.AppAccent,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .settingsHighlight(title)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                title,
                color = if (destructive) com.music.spotui.ui.theme.AppDestructive else AppText,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (!detail.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    detail,
                    color = AppMuted,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
        if (!value.isNullOrBlank()) {
            Text(
                value,
                color = valueColor,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 6.dp),
            )
        }
        if (!destructive) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = AppMuted,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun SettingsChoiceChip(label: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        label,
        color = when {
            !enabled -> AppMuted.copy(alpha = 0.5f)
            selected -> Color.Black
            else -> AppText
        },
        fontSize = 13.5.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected && enabled) com.music.spotui.ui.theme.AppAccent else tone(0xFF181818))
            .then(if (selected && enabled) Modifier else Modifier.border(1.dp, tone(0xFF3E3E3E).copy(alpha = if (enabled) 1f else 0.5f), RoundedCornerShape(50)))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/**
 * "Crossfade": the length of the fade at the end of a song. The label says what it is: the two
 * songs never overlap (the page plays one media element), so this is a fade, not a true
 * crossfade. The default is 0: off, as before.
 */
private const val SUB_TRANSITIONS = "transitions"
private const val SUB_WALLPAPER = "wallpaper"
private const val SUB_THEMES = "themes"
private const val TAB_SOURCES = 1
private const val TAB_LYRICS = 2
private const val TAB_DOWNLOADS = 3
private const val TAB_LOOK = 4
private const val TAB_ACCOUNT = 6
private const val TAB_LIBRARY = 7

@Composable
private fun SettingsCategoryRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    iconRes: Int = 0,
    title: String,
    subtitle: String,
    showNew: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = AppText, modifier = Modifier.size(24.dp))
        } else if (iconRes != 0) {
            Icon(androidx.compose.ui.res.painterResource(iconRes), contentDescription = null, tint = AppText, modifier = Modifier.size(24.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = AppText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (showNew) {
                    Spacer(Modifier.width(8.dp))
                    SettingsNewTag()
                }
            }
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    color = AppMuted,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = AppMuted, modifier = Modifier.size(22.dp))
    }
}

/** Transitions in the Playback tab: what is on, one line; its choices and AutoMix's options on their own page. */
@Composable
private fun TransitionsLink(onOpen: () -> Unit) {
    val seconds = com.music.spotui.data.preferences.CrossfadePref.seconds
    SettingsNavRow(
        title = stringResource(R.string.settings_transitions_title),
        detail = stringResource(R.string.settings_transitions_detail),
        value = when (com.music.spotui.data.preferences.TransitionPref.mode) {
            TransitionMode.AUTOMIX -> stringResource(R.string.settings_automix_title)
            TransitionMode.CROSSFADE -> stringResource(R.string.settings_transition_crossfade_value, seconds)
            TransitionMode.OFF -> stringResource(R.string.settings_crossfade_off)
        },
        valueColor = AppText.copy(alpha = 0.85f),
        onClick = onOpen,
    )
}

/**
 * Transitions: off, a crossfade (its length under it) or AutoMix (its options under it), with
 * what the choice does in one line.
 */
@Composable
private fun TransitionsRow() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val transition = com.music.spotui.data.preferences.TransitionPref
    val automix = com.music.spotui.automix.AutoMix
    val mode = transition.mode
    var intro by remember { mutableStateOf(false) }
    Spacer(Modifier.height(10.dp))
    SettingsCard {
        androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(stringResource(R.string.settings_transitions_title), color = AppText, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.settings_transitions_detail),
                color = AppMuted, fontSize = 12.5.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
            Row(
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 12.dp),
            ) {
                SettingsChoiceChip(stringResource(R.string.settings_crossfade_off), mode == TransitionMode.OFF) { transition.set(ctx, TransitionMode.OFF) }
                SettingsChoiceChip(stringResource(R.string.settings_crossfade_title), mode == TransitionMode.CROSSFADE) { transition.set(ctx, TransitionMode.CROSSFADE) }
                SettingsChoiceChip(stringResource(R.string.settings_automix_title), mode == TransitionMode.AUTOMIX) {
                    transition.set(ctx, TransitionMode.AUTOMIX)
                    if (!com.music.spotui.ui.components.AutoMixIntro.seen) intro = true
                }
            }
            Text(
                stringResource(when (mode) {
                    TransitionMode.OFF -> R.string.settings_transition_off_detail
                    TransitionMode.CROSSFADE -> R.string.settings_transition_crossfade_detail
                    TransitionMode.AUTOMIX -> R.string.settings_transition_automix_detail
                }),
                color = AppMuted, fontSize = 12.5.sp, lineHeight = 17.sp,
                modifier = Modifier.padding(top = 10.dp),
            )
            // The long explanation of AutoMix, as the Immersive page gives it under the choice.
            if (mode == TransitionMode.AUTOMIX) Text(
                stringResource(R.string.settings_automix_detail),
                color = AppMuted, fontSize = 12.5.sp, lineHeight = 17.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
            // Why the song playing will not mix into the next one, while that is so.
            if (mode == TransitionMode.AUTOMIX) com.music.spotui.ui.components.autoMixReasonText(automix.whyNot())?.let {
                Text(stringResource(it), color = com.music.spotui.ui.theme.AppAccent, fontSize = 12.5.sp, modifier = Modifier.padding(top = 8.dp))
            }
            // Any length from 1 to 12 s on a slider (it was four fixed choices).
            if (mode == TransitionMode.CROSSFADE) com.music.spotui.ui.components.CrossfadeSlider(
                com.music.spotui.ui.theme.AppAccent, AppText, AppMuted, Modifier.padding(top = 12.dp))
        }
    }
    if (mode == TransitionMode.AUTOMIX) {
        Spacer(Modifier.height(14.dp))
        SettingsCard {
            // The data-plan transitions are the blend's own engine; the session DJ steers only the older planner.
            if (automix.style == 0) {
                OptionRow(stringResource(R.string.settings_automix_segue), stringResource(R.string.settings_automix_segue_detail),
                    checked = automix.segue, onChecked = automix::changeSegue)
                SettingsCardDivider()
            }
            if (!automix.segueActive) {
                OptionRow(stringResource(R.string.settings_automix_session), stringResource(R.string.settings_automix_session_detail),
                    checked = automix.sessionDj, onChecked = automix::changeSessionDj)
                SettingsCardDivider()
            }
            // The planner: Orpheon by default, the earlier one as a way back.
            OptionRow(stringResource(R.string.settings_automix_orpheon), stringResource(R.string.settings_automix_orpheon_detail),
                checked = automix.orpheon, onChecked = automix::changeOrpheon)
            // Each Orpheon idea on its own switch, only in the Mix Lab build, so their text is not translated.
            if (app.myspoti.engine.BuildConfig.APPLICATION_ID == "app.myspoti.automixlab") {
                for (idea in app.myspoti.automix.segue.MixIdea.values()) {
                    SettingsCardDivider()
                    OptionRow(idea.title, idea.detail,
                        checked = automix.hasIdea(idea), enabled = automix.orpheon, onChecked = { automix.changeIdea(idea, it) })
                }
            }
            SettingsCardDivider()
            OptionRow(stringResource(R.string.settings_automix_album_order), stringResource(R.string.settings_automix_album_order_detail),
                checked = automix.albumOrder, onChecked = automix::changeAlbumOrder)
            SettingsCardDivider()
            OptionRow(stringResource(R.string.settings_automix_podcasts), stringResource(R.string.settings_automix_podcasts_detail),
                checked = automix.mixPodcasts, onChecked = automix::changeMixPodcasts)
            SettingsCardDivider()
            OptionRow(stringResource(R.string.settings_automix_harmonic), stringResource(R.string.settings_automix_harmonic_detail),
                checked = automix.harmonic, onChecked = automix::changeHarmonic)
            SettingsCardDivider()
            OptionRow(stringResource(R.string.settings_automix_eq), stringResource(R.string.settings_automix_eq_detail),
                checked = automix.djEq, onChecked = automix::changeDjEq)
            SettingsCardDivider()
            OptionRow(stringResource(R.string.settings_automix_show), stringResource(R.string.settings_automix_show_detail),
                checked = automix.showInPlayer, onChecked = automix::changeShowInPlayer)
            SettingsCardDivider()
            OptionRow(stringResource(R.string.settings_automix_mobile_data), stringResource(R.string.settings_automix_mobile_data_detail),
                checked = automix.analyzeOnMobileData, onChecked = automix::changeAnalyzeOnMobileData)
        }
        // Chips wrap: the style's labels do not fit one line in every language.
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        @Composable
        fun Choices(title: Int, detail: Int?, labels: List<Int>, selected: Int, pick: (Int) -> Unit) =
            androidx.compose.foundation.layout.Column(
        Modifier
            .fillMaxWidth()
            .settingsHighlight(stringResource(title))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
                Text(stringResource(title), color = AppText, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                detail?.let { Text(stringResource(it), color = AppMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp)) }
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
                    labels.forEachIndexed { i, l -> SettingsChoiceChip(stringResource(l), selected == i) { pick(i) } }
                }
            }
        Spacer(Modifier.height(14.dp))
        SettingsCard {
            Choices(R.string.settings_automix_on_next, R.string.settings_automix_on_next_detail,
                listOf(R.string.settings_automix_next_cut, R.string.settings_automix_next_quick, R.string.settings_automix_next_full),
                automix.nextStyle, automix::changeNextStyle)
            SettingsCardDivider()
            Choices(R.string.settings_automix_style, R.string.settings_automix_style_detail,
                listOf(R.string.settings_automix_style_blend, R.string.settings_automix_style_cut, R.string.settings_automix_style_fade),
                automix.style, automix::changeStyle)
            SettingsCardDivider()
            Choices(R.string.settings_automix_length, R.string.settings_automix_length_detail,
                listOf(R.string.settings_automix_length_short, R.string.settings_automix_length_auto, R.string.settings_automix_length_long),
                automix.mixLength, automix::changeMixLength)
            SettingsCardDivider()
            AutoMixDurationBoundsRow()
            SettingsCardDivider()
            OptionRow(stringResource(R.string.settings_automix_performance), stringResource(R.string.settings_automix_performance_detail),
                checked = automix.performancePriority, onChecked = automix::changePerformancePriority)
            SettingsCardDivider()
            Choices(R.string.settings_automix_tempo, R.string.settings_automix_tempo_detail,
                listOf(R.string.settings_automix_tempo_strict, R.string.settings_automix_tempo_normal, R.string.settings_automix_tempo_wide),
                automix.tempoRange, automix::changeTempoRange)
            if (automix.showInPlayer) {
                SettingsCardDivider()
                Choices(R.string.settings_automix_pulse, null,
                    listOf(R.string.settings_crossfade_off, R.string.settings_automix_pulse_subtle, R.string.settings_automix_pulse_strong),
                    automix.pulseLevel, automix::changePulseLevel)
            }
        }
        Spacer(Modifier.height(14.dp))
        SettingsCard {
            AutoMixDiagnosticsPanel()
            SettingsCardDivider()
            AutoMixCacheRow()
        }
    }
    if (intro) androidx.compose.material3.AlertDialog(
        onDismissRequest = { intro = false; com.music.spotui.ui.components.AutoMixIntro.markSeen() },
        containerColor = tone(0xFF282828),
        title = { Text(stringResource(R.string.settings_automix_intro_title), color = AppText) },
        text = { Text(stringResource(R.string.settings_automix_intro_text), color = AppMuted) },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { intro = false; com.music.spotui.ui.components.AutoMixIntro.markSeen() }) {
                Text(stringResource(R.string.settings_automix_intro_ok), color = com.music.spotui.ui.theme.AppAccent)
            }
        },
    )
}

@Composable
private fun AutoMixDurationBoundsRow() {
    val automix = com.music.spotui.automix.AutoMix
    var minText by androidx.compose.runtime.remember(automix.minDurationSeconds) { androidx.compose.runtime.mutableStateOf(automix.minDurationSeconds.toString()) }
    var maxText by androidx.compose.runtime.remember(automix.maxDurationSeconds) { androidx.compose.runtime.mutableStateOf(automix.maxDurationSeconds.toString()) }
    val minValue = minText.toIntOrNull()?.takeIf { it in 0..90 }
    val maxValue = maxText.toIntOrNull()?.takeIf { it in 0..90 }
    val valid = minValue != null && maxValue != null && (maxValue == 0 || minValue <= maxValue)
    androidx.compose.foundation.layout.Column(
        Modifier
            .fillMaxWidth()
            .settingsHighlight(stringResource(R.string.settings_automix_duration))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(stringResource(R.string.settings_automix_duration), color = AppText, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.settings_automix_duration_detail), color = AppMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp))
        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
            androidx.compose.material3.OutlinedTextField(minText, { minText = it.filter(Char::isDigit).take(2) }, label = { Text(stringResource(R.string.settings_automix_duration_min)) },
                singleLine = true, isError = minValue == null || (maxValue != null && maxValue > 0 && minValue != null && minValue > maxValue),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number), modifier = Modifier.weight(1f))
            androidx.compose.material3.OutlinedTextField(maxText, { maxText = it.filter(Char::isDigit).take(2) }, label = { Text(stringResource(R.string.settings_automix_duration_max)) },
                singleLine = true, isError = maxValue == null || (minValue != null && maxValue != 0 && minValue > maxValue),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number), modifier = Modifier.weight(1f))
        }
        if (!valid) Text(stringResource(R.string.settings_automix_duration_error), color = com.music.spotui.ui.theme.AppAccent, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        else if (minValue != automix.minDurationSeconds || maxValue != automix.maxDurationSeconds) {
            androidx.compose.material3.TextButton(onClick = { automix.changeDurationBounds(minValue!!, maxValue!!) }, modifier = Modifier.align(androidx.compose.ui.Alignment.End)) {
                Text(stringResource(R.string.settings_automix_duration_apply))
            }
        }
    }
}

/** Event-driven status and recent AutoMix events; copied text is redacted before leaving the app. */
@Composable
private fun AutoMixDiagnosticsPanel() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val expandedState = remember { mutableStateOf(false) }
    val expanded = expandedState.value
    val events = com.music.spotui.automix.AutoMix.journalSnapshot
    val cue by com.music.spotui.di.LocalPlayer.mixCue
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_automix_diagnostics), color = AppText, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(if (cue == null) R.string.settings_automix_diagnostics_no_plan else
                        if (cue?.mixing == true) R.string.settings_automix_diagnostics_running else R.string.settings_automix_diagnostics_planned),
                    color = AppMuted, fontSize = 12.sp,
                )
            }
            androidx.compose.material3.TextButton(onClick = {
                val reason = com.music.spotui.ui.components.autoMixReasonText(com.music.spotui.automix.AutoMix.whyNot())
                    ?.let(context.resources::getString).orEmpty()
                val cueLine = cue?.let {
                    "${if (it.mixing) "running" else "planned"} ${it.style}, A ${it.exitMs}-${it.endMs} ms, B ${it.entryMs}-${it.resumeMs} ms"
                } ?: "no transition planned"
                val safeEvents = com.music.spotui.automix.AutoMixDiagnostics.safeJournal(events.takeLast(20))
                val report = buildString {
                    appendLine("AutoMix diagnostics")
                    appendLine("Enabled: ${com.music.spotui.automix.AutoMix.on}")
                    appendLine("Transition: $cueLine")
                    if (reason.isNotBlank()) appendLine("Reason: $reason")
                    appendLine("Recent events:")
                    safeEvents.forEach { appendLine(it) }
                }
                clipboard.setText(androidx.compose.ui.text.AnnotatedString(report))
            }) { Text(stringResource(R.string.settings_automix_diagnostics_copy), color = com.music.spotui.ui.theme.AppAccent) }
            androidx.compose.material3.TextButton(onClick = { expandedState.value = !expanded }) {
                Text(stringResource(if (expanded) R.string.settings_automix_diagnostics_hide else R.string.settings_automix_diagnostics_show), color = com.music.spotui.ui.theme.AppAccent)
            }
        }
        if (expanded) {
            cue?.let {
                Text(
                    stringResource(R.string.settings_automix_diagnostics_cue,
                        stringResource(if (it.mixing) R.string.settings_automix_diagnostics_running_short else R.string.settings_automix_diagnostics_planned_short),
                        it.style.name, it.exitMs, it.endMs, it.entryMs, it.resumeMs),
                    color = AppMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
                )
            }
            com.music.spotui.ui.components.autoMixReasonText(com.music.spotui.automix.AutoMix.whyNot())?.let {
                Text(stringResource(it), color = AppMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
            val visible = events.takeLast(12)
            if (visible.isEmpty()) Text(stringResource(R.string.settings_automix_diagnostics_empty), color = AppMuted, fontSize = 12.sp)
            else visible.forEach { Text(it, color = AppMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp)) }
            Text(stringResource(R.string.settings_automix_diagnostics_privacy), color = AppMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** The AutoMix analyses kept on the phone: their space, and a button that drops them (analysed again when played). */
@Composable
private fun AutoMixCacheRow() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var refresh by remember { mutableStateOf(0) }
    val bytes by androidx.compose.runtime.produceState<Long?>(null, refresh) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.music.spotui.automix.AutoMix.cacheBytes() }
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)) {
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_automix_cache), color = AppText, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
            Text(
                bytes?.let { stringResource(R.string.settings_automix_cache_detail, android.text.format.Formatter.formatShortFileSize(ctx, it)) }.orEmpty(),
                color = AppMuted, fontSize = 12.sp,
            )
        }
        androidx.compose.material3.TextButton(
            enabled = (bytes ?: 0L) > 0L,
            onClick = {
                scope.launch {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.music.spotui.automix.AutoMix.clearCache() }
                    refresh++
                }
            },
        ) { Text(stringResource(R.string.settings_automix_cache_clear), color = com.music.spotui.ui.theme.AppAccent) }
    }
}

/**
 * "Music account": Spotify or none, as chips.
 */
@Composable
private fun AccountProviderRows() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val pref = com.music.spotui.data.preferences.AccountProviderPref
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 10.dp)) {
        Text(stringResource(R.string.settings_account_provider_title), color = AppText, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.settings_account_provider_detail), color = AppMuted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 2.dp))
        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 12.dp)) {
            for (id in app.myspoti.api.account.AccountProviders.OFFERED) {
                val selected = pref.id == id
                SettingsChoiceChip(com.music.spotui.ui.components.accountProviderLabel(id), selected) {
                    pref.set(ctx, id)
                    if (id == app.myspoti.api.account.AccountProviders.SPOTIFY &&
                        !ctx.getSharedPreferences("myspoti_prefs", android.content.Context.MODE_PRIVATE).getBoolean("LoggedIn", false)
                    ) {
                        com.music.spotui.di.SessionActions.openSpotifyLogin(ctx)
                    }
                }
            }
        }
    }
}

/** Screen rotation: portrait (default), automatic or landscape. */
@Composable
private fun OrientationRow() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val pref = com.music.spotui.data.preferences.OrientationPref
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(stringResource(R.string.settings_rotation_title), color = AppText, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
            for ((value, label) in listOf(
                pref.PORTRAIT to R.string.settings_rotation_portrait,
                pref.AUTO to R.string.settings_rotation_auto,
                pref.LANDSCAPE to R.string.settings_rotation_landscape,
            )) {
                SettingsChoiceChip(stringResource(label), pref.mode == value) { pref.set(ctx, value) }
            }
        }
    }
}

/** Synchronized lyrics animation style: Classic Spotify or Apple Music (am-lyrics). */
@Composable
private fun LyricsAnimationRow() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val pref = com.music.spotui.data.preferences.LyricsAnimationPref
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(stringResource(R.string.settings_lyrics_animation_title), color = AppText, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.settings_lyrics_animation_detail), color = AppMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp))
        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
            for ((value, label) in listOf(
                com.music.spotui.data.preferences.LyricsAnimationPref.Style.SPOTIFY to R.string.settings_lyrics_animation_classic,
                com.music.spotui.data.preferences.LyricsAnimationPref.Style.APPLE_MUSIC to R.string.settings_lyrics_animation_am,
            )) {
                SettingsChoiceChip(stringResource(label), pref.style == value) { pref.set(ctx, value) }
            }
        }
    }
}

@Composable
private fun AppIconRow() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var selected by remember { mutableStateOf(com.music.spotui.data.preferences.AppIconPref.current(ctx)) }
    var restartPrompt by remember { mutableStateOf<com.music.spotui.data.preferences.AppIconPref.Variant?>(null) }

    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Text(
            stringResource(R.string.settings_app_icon_title),
            color = AppText,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Text(
            stringResource(R.string.settings_app_icon_detail),
            color = AppMuted,
            fontSize = 12.5.sp,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 12.dp),
        )
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
        ) {
            items(com.music.spotui.data.preferences.AppIconPref.Variant.entries.size) { idx ->
                val variant = com.music.spotui.data.preferences.AppIconPref.Variant.entries[idx]
                val isSelected = selected == variant
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            if (selected != variant) {
                                com.music.spotui.data.preferences.AppIconPref.apply(ctx, variant)
                                selected = variant
                                restartPrompt = variant
                            }
                        }
                        .padding(vertical = 4.dp, horizontal = 2.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(62.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF121212))
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) com.music.spotui.ui.theme.AppAccent else tone(0xFF3E3E3E),
                                shape = RoundedCornerShape(16.dp),
                            ),
                    ) {
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(variant.previewRes),
                            contentDescription = stringResource(variant.labelRes),
                            contentScale = if (variant.isVectorFg) androidx.compose.ui.layout.ContentScale.Fit else androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(15.dp)),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(variant.labelRes),
                        color = if (isSelected) com.music.spotui.ui.theme.AppAccent else AppMuted,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                    )
                }
            }
        }
    }

    restartPrompt?.let { chosen ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { restartPrompt = null },
            containerColor = tone(0xFF282828),
            title = { Text(stringResource(R.string.restart_app_icon_title), color = AppText) },
            text = { Text(stringResource(R.string.restart_app_icon_message), color = AppMuted) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    restartPrompt = null
                    com.music.spotui.data.preferences.AppIconPref.restartApp(ctx, chosen)
                }) {
                    Text(stringResource(R.string.restart_app_action), color = com.music.spotui.ui.theme.AppAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { restartPrompt = null }) {
                    Text(stringResource(R.string.cancel), color = AppMuted)
                }
            },
        )
    }
}

/** Vibes visual mode: Music Video (default) or looping Spotify Canvas. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun VibesVisualModeRow() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val pref = com.music.spotui.data.preferences.VibesVisualModePref
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(stringResource(R.string.settings_vibes_visual_title), color = AppText, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.settings_vibes_visual_detail), color = AppMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp))
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 10.dp),
        ) {
            for ((value, label) in listOf(
                com.music.spotui.data.preferences.VibesVisualModePref.Mode.CANVAS to R.string.settings_vibes_visual_canvas,
                com.music.spotui.data.preferences.VibesVisualModePref.Mode.VIDEO to R.string.settings_vibes_visual_video,
            )) {
                SettingsChoiceChip(stringResource(label), pref.mode == value) { pref.set(ctx, value) }
            }
        }
    }
}

/** Album cover animation mode: Off or Apple Animated Artwork. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CoverAnimationRow() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val pref = com.music.spotui.data.preferences.CoverAnimationPref
    val saverActive = com.music.spotui.data.DataSaver.active
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(
            stringResource(R.string.settings_cover_animation_title),
            color = if (saverActive) AppMuted else AppText,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            stringResource(if (saverActive) R.string.data_saver_disabled_note else R.string.settings_cover_animation_detail),
            color = AppMuted,
            fontSize = 12.5.sp,
            modifier = Modifier.padding(top = 2.dp),
        )
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 10.dp),
        ) {
            for ((value, label) in listOf(
                com.music.spotui.data.preferences.CoverAnimationPref.Mode.OFF to R.string.settings_cover_animation_off,
                com.music.spotui.data.preferences.CoverAnimationPref.Mode.APPLE_ANIMATED to R.string.settings_cover_animation_apple,
            )) {
                val selected = if (saverActive) value == com.music.spotui.data.preferences.CoverAnimationPref.Mode.OFF else pref.mode == value
                val chipEnabled = !saverActive || value == com.music.spotui.data.preferences.CoverAnimationPref.Mode.OFF
                SettingsChoiceChip(stringResource(label), selected, enabled = chipEnabled) { pref.set(ctx, value) }
            }
        }
    }
}

/** "App language": follow the phone, or any language the app has strings for. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun LanguageRow() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val current = remember { com.music.spotui.data.AppLanguage.current(ctx) }
    var picking by remember { androidx.compose.runtime.mutableStateOf(false) }
    val auto = stringResource(R.string.language_auto)
    fun label(tag: String) = if (tag == com.music.spotui.data.AppLanguage.SYSTEM) auto else com.music.spotui.data.AppLanguage.nativeName(tag)
    SettingsNavRow(
        title = stringResource(R.string.settings_item_app_language_title),
        detail = null,
        value = label(current),
        onClick = { picking = true },
    )
    if (picking) androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = { picking = false },
        containerColor = tone(0xFF282828),
    ) {
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            item {
                Text(stringResource(R.string.settings_item_app_language_title), color = AppText, fontSize = 18.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                Text(stringResource(R.string.language_partial_note), color = AppMuted, fontSize = 12.sp,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp))
            }
            items(com.music.spotui.data.AppLanguage.AVAILABLE.size) { i ->
                val tag = com.music.spotui.data.AppLanguage.AVAILABLE[i]
                val selected = tag == current
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable {
                        picking = false
                        if (!selected) {
                            com.music.spotui.data.AppLanguage.apply(ctx, tag)
                            // Screens take the new language when the activity is rebuilt.
                            generateSequence(ctx) { (it as? android.content.ContextWrapper)?.baseContext }
                                .filterIsInstance<android.app.Activity>().firstOrNull()?.recreate()
                        }
                    }.padding(horizontal = 20.dp, vertical = 8.dp),
                ) {
                    androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                        Text(label(tag), color = if (selected) com.music.spotui.ui.theme.AppAccent else AppText, fontSize = 16.sp)
                        if (tag == com.music.spotui.data.AppLanguage.SYSTEM)
                            Text(stringResource(R.string.language_auto_detail), color = AppMuted, fontSize = 12.sp)
                    }
                    if (selected) androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Default.Check, null, tint = com.music.spotui.ui.theme.AppAccent)
                }
            }
        }
    }
}

/**
 * "Translation language": the language lyrics are translated into, picked from the app's languages
 * (the same list and names as "App language"); Automatic is the phone's language.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun LyricsTranslationRow() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var current by remember { mutableStateOf(com.music.spotui.data.preferences.getLyricTranslateLang(ctx)) }
    var picking by remember { androidx.compose.runtime.mutableStateOf(false) }
    val auto = stringResource(R.string.language_auto)
    fun label(tag: String) = if (tag == com.music.spotui.data.AppLanguage.SYSTEM) auto else com.music.spotui.data.AppLanguage.nativeName(tag)
    SettingsNavRow(
        title = stringResource(R.string.lyrics_translation_title),
        detail = null,
        value = label(current),
        onClick = { picking = true },
    )
    if (picking) androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = { picking = false },
        containerColor = tone(0xFF282828),
    ) {
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            item {
                Text(stringResource(R.string.lyrics_translation_title), color = AppText, fontSize = 18.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                Text(stringResource(R.string.lyrics_translation_detail), color = AppMuted, fontSize = 12.sp,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp))
            }
            items(com.music.spotui.data.AppLanguage.AVAILABLE.size) { i ->
                val tag = com.music.spotui.data.AppLanguage.AVAILABLE[i]
                val selected = tag == current
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable {
                        picking = false
                        if (!selected) {
                            current = tag
                            com.music.spotui.data.preferences.setLyricTranslateLang(ctx, tag)
                        }
                    }.padding(horizontal = 20.dp, vertical = 8.dp),
                ) {
                    Text(label(tag), color = if (selected) com.music.spotui.ui.theme.AppAccent else AppText, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    if (selected) androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Default.Check, null, tint = com.music.spotui.ui.theme.AppAccent)
                }
            }
        }
    }
}

/** A size in MB as the storage rows show it ("256 MB", "1 GB"). */
@Composable
internal fun cacheSizeLabel(mb: Int): String =
    if (mb >= 1024) stringResource(R.string.settings_storage_gb, mb / 1024) else stringResource(R.string.settings_storage_mb, mb)

/** Storage: the media cache's size (applied when the app starts again) and the caches' space, with a button that empties them. */
@Composable
internal fun StorageRows() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val storage = com.music.spotui.data.AppStorage
    var refresh by remember { mutableStateOf(0) }
    var clearing by remember { mutableStateOf(false) }
    val usage by androidx.compose.runtime.produceState<com.music.spotui.data.AppStorage.Usage?>(null, refresh) { value = storage.usage(ctx) }
    OptionRow(
        label = stringResource(R.string.settings_storage_clear_on_start),
        detail = stringResource(R.string.settings_storage_clear_on_start_detail),
        checked = storage.clearMediaOnNewSession,
        onChecked = storage::chooseClearMediaOnNewSession,
    )
    SettingsCardDivider()
    androidx.compose.foundation.layout.Column(
        Modifier
            .fillMaxWidth()
            .settingsHighlight(stringResource(R.string.settings_storage_media_cache))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(stringResource(R.string.settings_storage_media_cache), color = AppText, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
        val open = storage.mediaCacheMbOpen
        val effective = storage.effectiveMediaCacheMb()
        val detail = when {
            open != null && open != effective -> stringResource(R.string.settings_storage_media_cache_restart)
            storage.mediaCacheMb == storage.AUTO_MB -> stringResource(R.string.settings_storage_auto_detail, cacheSizeLabel(effective))
            else -> stringResource(R.string.settings_storage_media_cache_detail)
        }
        Text(detail, color = AppMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp))
        Row(
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 10.dp),
        ) {
            for (mb in storage.MEDIA_CACHE_CHOICES) {
                val label = if (mb == storage.AUTO_MB) stringResource(R.string.settings_storage_auto) else cacheSizeLabel(mb)
                SettingsChoiceChip(label, storage.mediaCacheMb == mb) { storage.chooseMediaCacheMb(mb) }
            }
        }
    }
    SettingsCardDivider()
    SettingsNavRow(
        title = stringResource(R.string.settings_storage_clear_cache),
        detail = usage?.let { stringResource(R.string.settings_storage_clear_cache_detail, android.text.format.Formatter.formatShortFileSize(ctx, it.caches)) }.orEmpty(),
        onClick = {
            if (!clearing) {
                clearing = true
                scope.launch {
                    storage.clearCaches(ctx)
                    clearing = false
                    refresh++
                    android.widget.Toast.makeText(ctx, ctx.getString(R.string.settings_storage_cleared), android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        },
    )
}

/** "Remove all downloads", with the space they take; asks first, like the official app. */
@Composable
private fun RemoveDownloadsRow() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var ask by remember { androidx.compose.runtime.mutableStateOf(false) }
    val size = android.text.format.Formatter.formatShortFileSize(ctx, com.music.spotui.data.offline.OfflineStore.totalBytes())
    SettingsNavRow(
        title = stringResource(R.string.settings_item_remove_downloads_title),
        detail = stringResource(R.string.downloads_size, size),
        destructive = true,
        onClick = { ask = true },
    )
    if (ask) androidx.compose.material3.AlertDialog(
        onDismissRequest = { ask = false },
        containerColor = tone(0xFF282828),
        title = { Text(stringResource(R.string.settings_storage_remove_downloads_dialog_title), color = AppText) },
        text = { Text(stringResource(R.string.playlist_entity_remove_download_dialog_description), color = AppMuted) },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                ask = false
                com.music.spotui.data.offline.OfflineDownloader.removeAll()
            }) { Text(stringResource(R.string.playlist_entity_remove_download_dialog_positive_button), color = com.music.spotui.ui.theme.AppAccent) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = { ask = false }) {
                Text(stringResource(R.string.add_to_playlist_button_cancel), color = AppText)
            }
        },
    )
}

@Composable
private fun SettingsNewTag() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(com.music.spotui.ui.theme.AppAccent)
            .padding(horizontal = 4.dp, vertical = 1.dp),
    ) {
        Text(
            text = stringResource(R.string.settings_new_badge),
            color = Color.Black,
            fontSize = 8.sp,
            lineHeight = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.25.sp,
            style = androidx.compose.ui.text.TextStyle(
                fontFamily = com.music.spotui.ui.theme.AppSans,
                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
            ),
        )
    }
}

@Composable
internal fun OptionRow(label: String, detail: String, checked: Boolean,
    enabled: Boolean = true, isNew: Boolean = false, onChecked: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)
            .settingsHighlight(label)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChecked)
            .padding(horizontal = 16.dp, vertical = 12.dp)) {
        androidx.compose.foundation.layout.Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    color = if (enabled) AppText else AppMuted,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isNew) {
                    Spacer(Modifier.width(8.dp))
                    SettingsNewTag()
                }
            }
            if (detail.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(detail, color = AppMuted, fontSize = 12.5.sp, lineHeight = 17.sp)
            }
        }
        androidx.compose.material3.Switch(checked = checked, enabled = enabled, onCheckedChange = null)
    }
}

/**
 * The installed version with a refresh button: it asks GitHub right now (no cache), shows the
 * answer and the time of the last check. A newer release opens the update card on tap.
 */
@Composable
private fun AboutRow() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val check = com.music.spotui.data.api.rememberUpdateCheckState(ctx)
    // Also what "Later" put aside: the card in the app offers it again from here.
    val live = com.music.spotui.updateRelease.value
    val known = live ?: remember { com.music.spotui.data.api.UpdateChecker.known(ctx) }
    Row(
        Modifier.fillMaxWidth()
            .then(if (known != null) Modifier.clickable { com.music.spotui.updateRelease.value = known } else Modifier)
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_about_version, app.myspoti.engine.BuildConfig.VERSION_NAME), color = AppText, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
            if (known != null) {
                Text(
                    stringResource(R.string.settings_update_available, known.version),
                    color = Color.Black,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(com.music.spotui.ui.theme.AppAccent)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                )
                Text(stringResource(R.string.settings_update_available_detail), color = AppMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
            check.message?.takeIf { known == null || check.isError }?.let {
                Text(it, color = if (check.isError) androidx.compose.material3.MaterialTheme.colorScheme.error else AppText, fontSize = 12.5.sp, modifier = Modifier.padding(top = 4.dp))
            }
            Text(check.lastCheckedText, color = AppMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }
        if (check.checking) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp, color = AppMuted)
        } else {
            androidx.compose.material3.IconButton(onClick = { scope.launch { check.run() } }) {
                androidx.compose.material3.Icon(Icons.Default.Refresh, stringResource(R.string.settings_update_refresh), tint = AppMuted)
            }
        }
    }
}

/**
 * Hands the exported report to the share sheet. The file goes through the app's FileProvider;
 * if the provider refuses the path (external storage absent), the report's own path is shared
 * instead, so the tester still has something to send.
 */
internal fun shareDiagnosticReport(context: android.content.Context, file: java.io.File) {
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_SUBJECT, "Potify diagnostic report")
    }
    val uri = runCatching {
        androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrNull()
    if (uri != null) {
        send.type = "application/octet-stream"
        send.putExtra(android.content.Intent.EXTRA_STREAM, uri)
        send.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } else {
        send.putExtra(android.content.Intent.EXTRA_TEXT, "Potify diagnostic report: ${file.absolutePath}")
    }
    context.startActivity(android.content.Intent.createChooser(send, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
}
