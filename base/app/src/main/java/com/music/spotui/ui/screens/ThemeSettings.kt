package com.music.spotui.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import app.myspoti.power.EnergySettings
import com.music.spotui.data.preferences.AudioauraThemePref
import com.music.spotui.data.preferences.ThemePref
import com.music.spotui.ui.components.ThemeDots
import com.music.spotui.ui.components.ThemeLinkField
import com.music.spotui.ui.components.rememberThemeFilePicker
import com.music.spotui.ui.components.themeDetail
import com.music.spotui.ui.components.themeValue
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppBorder
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppOnAccent
import com.music.spotui.ui.theme.AppSurfaceElevated
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.tone
import kotlin.math.roundToInt

/** The row in the Appearance tab: the active mode & picked theme in one line. */
@Composable
internal fun ThemesLink(onOpen: () -> Unit) {
    val modeLabel = when (AudioauraThemePref.mode) {
        AudioauraThemePref.Mode.TIDAL_DARK -> stringResource(R.string.aa_theme_tidal_dark)
        AudioauraThemePref.Mode.SPOTIFY_DARK -> stringResource(R.string.aa_theme_spotify_dark)
        AudioauraThemePref.Mode.LIQUID_GLASS -> stringResource(R.string.aa_theme_liquid_glass)
        AudioauraThemePref.Mode.CUSTOM -> stringResource(R.string.aa_theme_custom)
    }
    val sub = if (ThemePref.current != null) "$modeLabel · ${themeValue()}" else modeLabel
    SettingsNavRow(
        title = stringResource(R.string.themes_title),
        detail = stringResource(R.string.themes_detail),
        value = sub,
        onClick = onOpen,
    )
}

/** The Themes page: mode engine, Liquid Glass tint, Custom 1–3 Color Builder, and Spicetify themes. */
@Composable
internal fun ThemesPage() {
    val ctx = LocalContext.current
    val pickFile = rememberThemeFilePicker()
    val current = ThemePref.current
    val energy by EnergySettings.state.collectAsState()
    val activeMode = AudioauraThemePref.mode

    Section(R.string.aa_theme_section_mode)
    SettingsCard {
        val modes = listOf(
            Triple(AudioauraThemePref.Mode.TIDAL_DARK, R.string.aa_theme_tidal_dark, R.string.aa_theme_tidal_dark_detail),
            Triple(AudioauraThemePref.Mode.SPOTIFY_DARK, R.string.aa_theme_spotify_dark, R.string.aa_theme_spotify_dark_detail),
            Triple(AudioauraThemePref.Mode.LIQUID_GLASS, R.string.aa_theme_liquid_glass, R.string.aa_theme_liquid_glass_detail),
            Triple(AudioauraThemePref.Mode.CUSTOM, R.string.aa_theme_custom, R.string.aa_theme_custom_detail),
        )
        modes.forEachIndexed { idx, (mode, titleRes, detailRes) ->
            ModeRow(
                title = stringResource(titleRes),
                detail = stringResource(detailRes),
                swatches = when (mode) {
                    AudioauraThemePref.Mode.TIDAL_DARK -> listOf(Color(0xFF0A0A0C), Color(0xFF1D1D22), Color(0xFFFFFFFF))
                    AudioauraThemePref.Mode.SPOTIFY_DARK -> listOf(Color(0xFF121212), Color(0xFF282828), Color(0xFF1ED760))
                    AudioauraThemePref.Mode.LIQUID_GLASS -> listOf(Color(0xFF090A0E), Color(0xFF38BDF8), Color(0xFFE2E8F0))
                    AudioauraThemePref.Mode.CUSTOM -> {
                        val t = AudioauraThemePref.generatePalette(
                            AudioauraThemePref.customHexColors.take(AudioauraThemePref.customColorCount)
                                .mapNotNull(AudioauraThemePref::parseHexArgb),
                            AudioauraThemePref.darkMode,
                        )
                        listOf(Color(t.background), Color(t.surfaceElevated), Color(t.accent))
                    }
                },
                selected = activeMode == mode,
                onClick = { AudioauraThemePref.setMode(ctx, mode) },
            )
            if (idx < modes.lastIndex) SettingsCardDivider()
        }
    }

    SettingsCard {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.settings_amoled_theme),
                color = AppText,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
            val activePolarity = when {
                !AudioauraThemePref.darkMode && activeMode == AudioauraThemePref.Mode.CUSTOM -> AudioauraThemePref.Polarity.LIGHT
                energy.blackPreference -> AudioauraThemePref.Polarity.AMOLED_DARK
                else -> AudioauraThemePref.Polarity.DARK
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            ) {
                ChoicePill(stringResource(R.string.aa_theme_appearance_amoled), selected = activePolarity == AudioauraThemePref.Polarity.AMOLED_DARK) {
                    AudioauraThemePref.setPolarity(ctx, AudioauraThemePref.Polarity.AMOLED_DARK)
                }
                ChoicePill(stringResource(R.string.aa_theme_appearance_dark), selected = activePolarity == AudioauraThemePref.Polarity.DARK) {
                    AudioauraThemePref.setPolarity(ctx, AudioauraThemePref.Polarity.DARK)
                }
                ChoicePill(stringResource(R.string.aa_theme_appearance_light), selected = activePolarity == AudioauraThemePref.Polarity.LIGHT) {
                    AudioauraThemePref.setMode(ctx, AudioauraThemePref.Mode.CUSTOM)
                    AudioauraThemePref.setPolarity(ctx, AudioauraThemePref.Polarity.LIGHT)
                }
            }
        }
    }

    AnimatedVisibility(
        visible = activeMode == AudioauraThemePref.Mode.LIQUID_GLASS,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        Column {
            Spacer(Modifier.height(8.dp))
            SettingsCard {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    val pct = (AudioauraThemePref.glassTint * 100f).roundToInt()
                    Text(
                        text = stringResource(R.string.aa_theme_glass_tint),
                        color = AppText,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.aa_theme_glass_tint_detail, pct),
                        color = AppMuted,
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    Slider(
                        value = AudioauraThemePref.glassTint,
                        onValueChange = { AudioauraThemePref.setGlassTint(ctx, it) },
                        valueRange = AudioauraThemePref.MIN_GLASS_TINT..AudioauraThemePref.MAX_GLASS_TINT,
                        colors = SliderDefaults.colors(thumbColor = AppAccent, activeTrackColor = AppAccent),
                    )
                    if (energy.policy.lowPower) {
                        Text(
                            text = stringResource(R.string.aa_theme_glass_throttled),
                            color = AppMuted,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
    }

    AnimatedVisibility(
        visible = activeMode == AudioauraThemePref.Mode.CUSTOM,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        Column {
            Section(R.string.aa_theme_custom_builder)
            CustomColorBuilderCard()
        }
    }

    Section(R.string.settings_app_icon_title)
    SettingsCard {
        AppIconRow()
    }

    Spacer(Modifier.height(8.dp))
    SettingsCard {
        OptionRow(
            label = stringResource(R.string.themes_match),
            detail = stringResource(
                if (com.music.spotui.data.preferences.WallpaperPref.chosen == null) R.string.themes_match_none
                else R.string.themes_match_detail,
            ),
            checked = com.music.spotui.data.preferences.WallpaperTheme.match,
            onChecked = { com.music.spotui.data.preferences.WallpaperTheme.setMatch(ctx, it) },
        )
    }

    Section(R.string.themes_section_pick)
    SettingsCard {
        ThemeRow(
            title = stringResource(R.string.themes_default),
            detail = stringResource(R.string.themes_default_detail),
            selected = current == null,
            dots = { ThemeDots(null, null) },
        ) { ThemePref.select(ctx, null) }
        for (e in ThemePref.entries) {
            SettingsCardDivider()
            ThemeRow(
                title = e.spec.name,
                detail = themeDetail(e),
                selected = current?.id == e.id,
                dots = { ThemeDots(e.spec, e.spec.schemeName(if (current?.id == e.id) ThemePref.schemeWanted else null)) },
            ) { ThemePref.select(ctx, e.id) }
        }
    }

    if (current != null && current.spec.schemes.size > 1) {
        Section(R.string.themes_section_scheme)
        SettingsCard {
            val schemes = current.spec.schemes.keys.toList()
            schemes.forEachIndexed { idx, name ->
                ThemeRow(title = name, detail = "", selected = ThemePref.scheme == name, dots = { ThemeDots(current.spec, name) }) {
                    ThemePref.selectScheme(ctx, name)
                }
                if (idx < schemes.lastIndex) SettingsCardDivider()
            }
        }
    }

    Section(R.string.themes_section_add)
    SettingsCard {
        SettingsNavRow(
            title = stringResource(R.string.themes_file),
            detail = stringResource(R.string.themes_file_detail),
            onClick = pickFile,
        )
        SettingsCardDivider()
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(stringResource(R.string.themes_link), color = AppText, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.themes_link_detail), color = AppMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
            ThemeLinkField(text = AppText, muted = AppMuted, accent = AppAccent, border = AppBorder) { label, onClick ->
                Text(
                    label, color = AppText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(AppSurfaceElevated).clickable(onClick = onClick)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        if (current != null && !current.builtIn) {
            SettingsCardDivider()
            SettingsNavRow(
                title = stringResource(R.string.themes_remove),
                detail = null,
                destructive = true,
                onClick = { ThemePref.remove(ctx, current.id) },
            )
        }
    }
    Text(stringResource(R.string.themes_note), color = AppMuted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
}

@Composable
private fun CustomColorBuilderCard() {
    val ctx = LocalContext.current
    var selectedSlot by remember { mutableIntStateOf(0) }
    val count = AudioauraThemePref.customColorCount
    val activeHex = AudioauraThemePref.customHexColors.getOrElse(selectedSlot.coerceAtMost(count - 1)) { "#38BDF8" }
    var hexInput by remember(selectedSlot, activeHex) { mutableStateOf(activeHex) }
    var rgbInput by remember(selectedSlot, activeHex) {
        val argb = AudioauraThemePref.parseHexArgb(activeHex) ?: 0xFF38BDF8L
        val (r, g, b) = AudioauraThemePref.rgbOf(argb)
        mutableStateOf("$r, $g, $b")
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val invalidLabel = stringResource(R.string.aa_theme_invalid_color)

    SettingsCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Presets: Tidal Dark & Spotify Dark
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            ) {
                Text(
                    text = stringResource(R.string.aa_theme_presets_label),
                    color = AppMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                ChoicePill(stringResource(R.string.aa_theme_preset_tidal), selected = false) {
                    AudioauraThemePref.applyPreset(ctx, AudioauraThemePref.PRESET_TIDAL_DARK)
                }
                ChoicePill(stringResource(R.string.aa_theme_preset_spotify), selected = false) {
                    AudioauraThemePref.applyPreset(ctx, AudioauraThemePref.PRESET_SPOTIFY_DARK)
                }
            }
            // 1 / 2 / 3 color count selector
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    1 to R.string.aa_theme_color_count_1,
                    2 to R.string.aa_theme_color_count_2,
                    3 to R.string.aa_theme_color_count_3,
                ).forEach { (n, labelRes) ->
                    ChoicePill(stringResource(labelRes), selected = count == n) {
                        AudioauraThemePref.setCustomColorCount(ctx, n)
                        if (selectedSlot >= n) selectedSlot = n - 1
                    }
                }
            }
            // Active color role slots (descriptive UI role titles instead of Color 1/2/3)
            val roleLabels = listOf(
                R.string.aa_theme_role_primary,
                R.string.aa_theme_role_surface,
                R.string.aa_theme_role_highlight,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            ) {
                for (i in 0 until count) {
                    val slotHex = AudioauraThemePref.customHexColors[i]
                    val slotColor = Color(AudioauraThemePref.parseHexArgb(slotHex) ?: 0xFF38BDF8L)
                    val isSel = i == selectedSlot
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (isSel) AppSurfaceElevated else Color.Transparent)
                            .border(1.dp, if (isSel) AppAccent else AppBorder, RoundedCornerShape(50))
                            .clickable { selectedSlot = i }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Box(Modifier.size(16.dp).clip(CircleShape).background(slotColor).border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(roleLabels[i]), color = AppText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            // Swatch picker
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            ) {
                AudioauraThemePref.PRESET_SWATCHES.forEach { swatchHex ->
                    val swatchColor = Color(AudioauraThemePref.parseHexArgb(swatchHex) ?: 0xFFFFFFFFL)
                    val active = swatchHex.equals(activeHex, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
                            .border(if (active) 2.dp else 1.dp, if (active) AppAccent else Color.White.copy(alpha = 0.25f), CircleShape)
                            .clickable {
                                errorMsg = null
                                AudioauraThemePref.setCustomColorHex(ctx, selectedSlot, swatchHex)
                            },
                    )
                }
            }
            // Exact Hex input
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { hexInput = it; errorMsg = null },
                    label = { Text(stringResource(R.string.aa_theme_hex_label), fontSize = 12.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = AppText,
                        unfocusedTextColor = AppText,
                        focusedBorderColor = AppAccent,
                        unfocusedBorderColor = AppBorder,
                        cursorColor = AppAccent,
                    ),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        if (!AudioauraThemePref.setCustomColorHex(ctx, selectedSlot, hexInput)) errorMsg = invalidLabel
                        else errorMsg = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AppAccent, contentColor = AppOnAccent),
                ) {
                    Text(stringResource(R.string.aa_theme_apply), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            // Exact RGB input
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = rgbInput,
                    onValueChange = { rgbInput = it; errorMsg = null },
                    label = { Text(stringResource(R.string.aa_theme_rgb_label), fontSize = 12.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = AppText,
                        unfocusedTextColor = AppText,
                        focusedBorderColor = AppAccent,
                        unfocusedBorderColor = AppBorder,
                        cursorColor = AppAccent,
                    ),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        val rgb = AudioauraThemePref.parseRgb(rgbInput)
                        if (rgb == null) errorMsg = invalidLabel
                        else {
                            AudioauraThemePref.setCustomColorRgb(ctx, selectedSlot, rgb.first, rgb.second, rgb.third)
                            errorMsg = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AppSurfaceElevated, contentColor = AppText),
                ) {
                    Text(stringResource(R.string.aa_theme_apply), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            errorMsg?.let { Text(it, color = Color(0xFFF15E6C), fontSize = 12.sp) }

            // Live palette preview card
            val preview = AudioauraThemePref.activeTokens()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(preview.background))
                    .border(1.dp, Color(preview.border), RoundedCornerShape(12.dp))
                    .padding(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(preview.accent)),
                )
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(
                        stringResource(R.string.aa_theme_preview_title),
                        color = Color(preview.text),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        stringResource(R.string.aa_theme_preview_sub),
                        color = Color(preview.muted),
                        fontSize = 11.5.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChoicePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        color = if (selected) AppOnAccent else AppText,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) AppAccent else AppSurfaceElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
    )
}

@Composable
private fun ModeRow(
    title: String,
    detail: String,
    swatches: List<Color>,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
            swatches.forEach { c ->
                Box(Modifier.size(18.dp).clip(CircleShape).background(c).border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape))
            }
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(title, color = AppText, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
            if (detail.isNotBlank()) Text(detail, color = AppMuted, fontSize = 12.5.sp)
        }
        if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = AppAccent)
    }
}

@Composable
private fun ThemeRow(title: String, detail: String, selected: Boolean, dots: @Composable () -> Unit, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        dots()
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(title, color = AppText, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
            if (detail.isNotBlank()) Text(detail, color = AppMuted, fontSize = 12.5.sp)
        }
        if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = AppAccent)
    }
}
