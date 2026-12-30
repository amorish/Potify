/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.ui.tv

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.myspoti.engine.R
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.music.spotui.data.api.ProfileCache
import com.music.spotui.data.preferences.VibesNavPref
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.theme.AppSans
import kotlinx.coroutines.delay

/** Primary TV destinations matching Spotify TV + Potify's Clips (BETA) and Settings. */
internal enum class TvTab { Home, Clips, Search, Library, Radio, NowPlaying, Settings, Extensions }

/** Applies a crisp focus border ONLY when [visible] (avoids Compose's 1 px hairline on `0.dp`). */
internal fun Modifier.tvConditionalBorder(
    visible: Boolean,
    shape: Shape,
    width: Dp = TvFocusBorder,
    color: Color = Color.White,
): Modifier = if (visible) this.border(width, color, shape) else this

/** Lightweight crisp focus look (2 dp white outline + gentle scale, zero multi-rect halo overdraw). */
@Composable
internal fun Modifier.tvFocusLook(
    focused: Boolean,
    shape: Shape,
    @Suppress("UNUSED_PARAMETER") corner: Dp = TvSpace.coverCorner,
    focusedScale: Float = 1.04f,
): Modifier {
    val f by animateFloatAsState(if (focused) 1f else 0f, tween(130), label = "cardFocus")
    return this
        .graphicsLayer {
            val s = 1f + (focusedScale - 1f) * f
            scaleX = s; scaleY = s
        }
        .tvConditionalBorder(f > 0.01f, shape, TvFocusBorder, Color.White.copy(alpha = f))
}

/** Focusable card surface with crisp border and gentle scale. */
@Composable
internal fun Modifier.tvCard(
    shape: RoundedCornerShape,
    corner: Dp = TvSpace.coverCorner,
    focusedScale: Float = 1.04f,
    onFocus: (Boolean) -> Unit = {},
    onClick: () -> Unit,
): Modifier {
    var focused by remember { mutableStateOf(false) }
    return this
        .tvFocusLook(focused, shape, corner, focusedScale)
        .clip(shape)
        .onFocusChanged { focused = it.isFocused || it.hasFocus; onFocus(focused) }
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
}

/** Focusable pill or round button with clean highlight fill. */
@Composable
internal fun Modifier.tvPill(
    shape: RoundedCornerShape = RoundedCornerShape(50),
    base: Color = Color.Transparent,
    focusedFill: Color = Color(0x33FFFFFF),
    focusedScale: Float = 1.06f,
    onClick: () -> Unit,
): Modifier {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) focusedScale else 1f, tween(130), label = "pillScale")
    val fill by animateColorAsState(if (focused) focusedFill else base, tween(130), label = "pillFill")
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clip(shape)
        .background(fill)
        .onFocusChanged { focused = it.isFocused }
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
}

/**
 * Spotify-TV-inspired top bar:
 * - Left: corner mini-player pill (or "Playing from <context>" on Now Playing).
 * - Center: Home, Clips (BETA), Search, Your Library using mobile Potify's exact icons.
 * - Right: compact Settings gear icon + circular Profile avatar (no Upgrade pill).
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun TvTopBar(
    selected: TvTab,
    labels: Map<TvTab, String>,
    onSelect: (TvTab) -> Unit,
    modifier: Modifier = Modifier,
    miniTitle: String = "",
    miniSubtitle: String = "",
    miniCoverUrl: String = "",
    miniPlaying: Boolean = false,
    miniContextLabel: String = "",
    onToggleMiniPlay: (() -> Unit)? = null,
    onOpenAccount: () -> Unit = {},
) {
    val showClips = VibesNavPref.shown
    val navTabs = remember(showClips) {
        buildList {
            add(TvTab.Home)
            if (showClips) add(TvTab.Clips)
            add(TvTab.Search)
            add(TvTab.Library)
            add(TvTab.Radio)
        }
    }
    var barFocused by remember { mutableStateOf(false) }
    val barAlpha by animateFloatAsState(
        if (selected == TvTab.Clips && !barFocused) 0.72f else 1f,
        tween(200),
        label = "tvBarAlpha",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(TvBarHeight)
            .onFocusChanged { barFocused = it.hasFocus }
            .graphicsLayer { alpha = barAlpha }
            .padding(horizontal = TvSpace.start),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Top-left: fixed-width cover-tinted corner mini-player pill (hidden on Clips or when nothing is active).
        Box(Modifier.width(TvMiniPlayerWidth), contentAlignment = Alignment.CenterStart) {
            if (selected != TvTab.Clips && miniTitle.isNotBlank()) {
                TvCornerMiniPlayer(
                    title = if (selected == TvTab.NowPlaying && miniContextLabel.isNotBlank()) miniContextLabel else miniTitle,
                    subtitle = if (selected == TvTab.NowPlaying) miniSubtitle.ifBlank { miniTitle } else miniSubtitle,
                    coverUrl = miniCoverUrl,
                    tintSeed = miniTitle,
                    playing = miniPlaying,
                    showContextMode = selected == TvTab.NowPlaying,
                    onClick = { if (selected != TvTab.NowPlaying) onSelect(TvTab.NowPlaying) },
                    onTogglePlay = onToggleMiniPlay,
                )
            }
        }

        // Center navigation row.
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            navTabs.forEach { tab ->
                val isSelected = tab == selected
                TvTopNavItem(
                    tab = tab,
                    label = labels[tab].orEmpty(),
                    selected = isSelected,
                    onClick = { onSelect(tab) },
                )
            }
        }

        // Top-right: Potify Settings gear + Profile avatar.
        Row(
            Modifier.width(88.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            var setFocused by remember { mutableStateOf(false) }
            val setBg by animateColorAsState(
                when {
                    setFocused -> TvOnSurface
                    selected == TvTab.Settings || selected == TvTab.Extensions -> Color(0x33FFFFFF)
                    else -> Color(0x14FFFFFF)
                },
                tween(130),
                label = "tvSetBg",
            )
            val setFg = when {
                setFocused -> TvInverseOnSurface
                selected == TvTab.Settings || selected == TvTab.Extensions -> Color.White
                else -> TvSubtle
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(setBg)
                    .onFocusChanged { setFocused = it.isFocused }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(TvTab.Settings) },
            ) {
                Icon(Icons.Outlined.Settings, contentDescription = labels[TvTab.Settings], tint = setFg, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(12.dp))
            var avFocused by remember { mutableStateOf(false) }
            val avatarUrl = ProfileCache.imageUrl.orEmpty()
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .tvConditionalBorder(avFocused, CircleShape, 2.dp, Color.White)
                    .background(TvCard)
                    .onFocusChanged { avFocused = it.isFocused }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpenAccount),
            ) {
                if (avatarUrl.isNotBlank()) {
                    GlideImage(model = avatarUrl, contentDescription = ProfileCache.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(Icons.Outlined.Person, contentDescription = ProfileCache.name, tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

private val TvMiniPlayerWidth = 220.dp
private val TvMiniPlayerHeight = 44.dp

@Composable
private fun TvCornerMiniPlayer(
    title: String,
    subtitle: String,
    coverUrl: String,
    tintSeed: String,
    playing: Boolean,
    showContextMode: Boolean,
    onClick: () -> Unit,
    onTogglePlay: (() -> Unit)?,
) {
    var focused by remember { mutableStateOf(false) }
    val rawTint = rememberTvTint(coverUrl, tintSeed)
    val baseBg = remember(rawTint, showContextMode) {
        if (showContextMode) lerp(rawTint, Color(0xFF181818), 0.64f).copy(alpha = 0.90f)
        else lerp(rawTint, Color(0xFF181818), 0.42f).copy(alpha = 0.95f)
    }
    val focusedBg = remember(rawTint) { lerp(rawTint, Color(0xFF282828), 0.24f) }
    val bg by animateColorAsState(if (focused) focusedBg else baseBg, tween(160), label = "miniBg")
    val shape = RoundedCornerShape(4.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .width(TvMiniPlayerWidth)
            .height(TvMiniPlayerHeight)
            .clip(shape)
            .background(bg)
            .tvConditionalBorder(focused, shape, 2.dp, Color.White)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(end = if (showContextMode) 10.dp else 8.dp),
    ) {
        TvCover(
            coverUrl,
            Modifier.size(TvMiniPlayerHeight),
            RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp),
            seed = tintSeed,
        )
        Column(Modifier.weight(1f).padding(start = 10.dp, end = 6.dp)) {
            Text(
                text = if (showContextMode) stringResource(R.string.now_playing_from_prefix) else title,
                color = if (showContextMode) Color.White.copy(alpha = 0.72f) else Color.White,
                fontFamily = AppSans,
                fontSize = if (showContextMode) 10.sp else 12.sp,
                fontWeight = if (showContextMode) FontWeight.Normal else FontWeight.SemiBold,
                lineHeight = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (showContextMode) title else subtitle,
                color = if (showContextMode) Color.White else Color.White.copy(alpha = 0.76f),
                fontFamily = AppSans,
                fontSize = if (showContextMode) 12.sp else 10.5.sp,
                fontWeight = if (showContextMode) FontWeight.Bold else FontWeight.Normal,
                lineHeight = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!showContextMode && onTogglePlay != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTogglePlay),
            ) {
                Icon(
                    painter = painterResource(if (playing) R.drawable.ic_bc_pause else R.drawable.ic_bc_play),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun TvTopNavItem(
    tab: TvTab,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val fg by animateColorAsState(
        when {
            focused -> Color.White
            selected -> Color.White
            else -> TvSubtle
        },
        tween(130),
        label = "navFg",
    )
    val bg by animateColorAsState(
        when {
            focused -> Color(0x33FFFFFF)
            else -> Color.Transparent
        },
        tween(130),
        label = "navBg",
    )
    val iconRes = when (tab) {
        TvTab.Home -> if (selected) R.drawable.ic_home_filled else R.drawable.ic_home_outline
        TvTab.Clips -> if (selected) R.drawable.ic_vibes_filled else R.drawable.ic_vibes_outline
        TvTab.Search -> if (selected) R.drawable.ic_search_filled else R.drawable.ic_search_big
        TvTab.Library -> if (selected) R.drawable.ic_library_filled else R.drawable.ic_library_big
        TvTab.Radio -> R.drawable.aa_ic_radio
        else -> R.drawable.ic_home_outline
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
    ) {
        Icon(painterResource(iconRes), contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(7.dp))
        Text(
            text = label,
            color = fg,
            fontFamily = AppSans,
            fontSize = 14.sp,
            fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
        if (tab == TvTab.Clips) {
            Spacer(Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.vibes_beta_label),
                color = TvAccent,
                fontFamily = AppSans,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
            )
        }
    }
}

/** Spotify-TV-style pill filter chip (`All`, `Music`, `Podcasts`, `Audiobooks`, etc.). */
@Composable
internal fun TvFilterChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        when {
            selected -> Color.White
            focused -> Color(0xFF3E3E3E)
            else -> TvCard
        },
        tween(130),
        label = "chipBg",
    )
    val fg by animateColorAsState(
        if (selected) Color.Black else Color.White,
        tween(130),
        label = "chipFg",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .tvConditionalBorder(focused && !selected, RoundedCornerShape(50), 2.dp, Color.White)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp),
    ) {
        Text(
            text = label,
            color = fg,
            fontFamily = AppSans,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/** Square or circular card matching Spotify TV proportions and 4-6 dp cover rounding. */
@Composable
internal fun TvAlbumCard(
    title: String,
    subtitle: String,
    coverUrl: String,
    size: Dp,
    round: Boolean = false,
    pinned: Boolean = false,
    modifier: Modifier = Modifier,
    onFocus: (Boolean) -> Unit = {},
    onClick: () -> Unit,
) {
    val shape: Shape = if (round) CircleShape else RoundedCornerShape(TvSpace.coverCorner)
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier
            .width(size)
            .onFocusChanged { focused = it.hasFocus; onFocus(focused) }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        TvCover(
            url = coverUrl,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f).tvFocusLook(focused, shape),
            shape = shape,
            seed = title,
        )
        Column(
            Modifier.padding(start = 2.dp, end = 2.dp, top = 8.dp),
            horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            Text(
                title,
                style = TvType.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (focused) Color.White else TvTitle.copy(alpha = 0.92f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank() || pinned) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    if (pinned) {
                        Icon(
                            Icons.Rounded.PushPin,
                            contentDescription = null,
                            tint = TvAccent,
                            modifier = Modifier.size(12.dp).padding(end = 3.dp),
                        )
                    }
                    if (subtitle.isNotBlank()) {
                        Text(subtitle, style = TvType.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Quick-pick horizontal tile matching Spotify TV's 2×4 Home grid. */
@Composable
internal fun TvQuickPickTile(
    title: String,
    coverUrl: String,
    modifier: Modifier = Modifier,
    onFocus: (Boolean) -> Unit = {},
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(if (focused) Color(0xFF333333) else Color(0xD9242424), tween(120), label = "qpBg")
    val shape = RoundedCornerShape(4.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(56.dp)
            .clip(shape)
            .background(bg)
            .tvConditionalBorder(focused, shape, 2.dp, Color.White)
            .onFocusChanged { focused = it.isFocused; onFocus(focused) }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        TvCover(coverUrl, Modifier.size(56.dp), RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp), seed = title)
        Text(
            text = title,
            color = Color.White,
            fontFamily = AppSans,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 16.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
        )
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun TvCover(
    url: String,
    modifier: Modifier,
    shape: Shape = RoundedCornerShape(TvSpace.coverCorner),
    seed: String = "",
) {
    val placeholder = url.isBlank() && seed.isNotEmpty()
    Box(
        modifier.clip(shape).background(if (placeholder) tvSeedBrush(seed) else SolidColor(TvCard)),
        contentAlignment = Alignment.Center,
    ) {
        if (url.isNotBlank()) {
            GlideImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Default.MusicNote, null, tint = Color.White.copy(alpha = if (placeholder) 0.45f else 0.25f), modifier = Modifier.size(28.dp))
        }
    }
}

@Composable
internal fun TvIconButton(
    icon: ImageVector,
    label: String,
    size: Dp = 42.dp,
    tint: Color = Color.White,
    base: Color = Color(0x22FFFFFF),
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) = TvIconButton(
    painter = rememberVectorPainter(icon),
    label = label,
    size = size,
    tint = tint,
    base = base,
    modifier = modifier,
    onClick = onClick,
)

@Composable
internal fun TvIconButton(
    painter: Painter,
    label: String,
    size: Dp = 42.dp,
    tint: Color = Color.White,
    base: Color = Color(0x22FFFFFF),
    iconFraction: Float = 0.50f,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, tween(130), label = "iconFocus")
    val focusedFill = if (base == Color.White || base == TvAccent) base else TvOnSurface
    val iconTint = when {
        !focused -> tint
        base == TvAccent -> Color.Black
        base == Color.White -> Color.Black
        tint == TvAccent -> TvAccent
        else -> TvInverseOnSurface
    }
    Box(
        modifier
            .size(size)
            .graphicsLayer { val s = 1f + 0.08f * f; scaleX = s; scaleY = s }
            .clip(CircleShape)
            .background(lerp(base, focusedFill, f))
            .then(if (focused && (base == Color.White || base == TvAccent)) Modifier.border(2.dp, Color.White, CircleShape) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painter, label, tint = iconTint, modifier = Modifier.size(size * iconFraction))
    }
}

/** Play / Shuffle / Follow pill matching Spotify TV's crisp buttons. */
@Composable
internal fun TvActionPill(
    icon: ImageVector?,
    label: String,
    selected: Boolean = false,
    filledAccent: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    if (icon != null) {
        TvActionPill(
            painter = rememberVectorPainter(icon),
            label = label,
            selected = selected,
            filledAccent = filledAccent,
            modifier = modifier,
            onClick = onClick,
        )
    } else {
        TvActionPillBody(
            painter = null,
            label = label,
            selected = selected,
            filledAccent = filledAccent,
            modifier = modifier,
            onClick = onClick,
        )
    }
}

@Composable
internal fun TvActionPill(
    painter: Painter,
    label: String,
    selected: Boolean = false,
    filledAccent: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) = TvActionPillBody(
    painter = painter,
    label = label,
    selected = selected,
    filledAccent = filledAccent,
    modifier = modifier,
    onClick = onClick,
)

@Composable
private fun TvActionPillBody(
    painter: Painter?,
    label: String,
    selected: Boolean = false,
    filledAccent: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        when {
            selected -> Color.White
            filledAccent -> TvAccent
            focused -> Color(0xFF3E3E3E)
            else -> Color(0xCC242424)
        },
        tween(130),
        label = "actPillBg",
    )
    val fg = when {
        selected || filledAccent -> Color.Black
        else -> Color.White
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .tvConditionalBorder(focused && !selected, RoundedCornerShape(50), 2.dp, Color.White)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp),
    ) {
        if (painter != null) {
            Icon(painter, null, tint = fg, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(
            text = label,
            color = fg,
            fontFamily = AppSans,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/** Exit confirmation dialog matching `popupbox_when_right_click.png`. */
@Composable
internal fun TvExitDialog(onCloseApp: () -> Unit, onDismiss: () -> Unit) {
    val stayFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { delay(80); stayFocus.requestFocus() } }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .width(420.dp)
                .clip(RoundedCornerShape(TvSpace.dialogCorner))
                .background(Color(0xFF0E0E0E))
                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(TvSpace.dialogCorner))
                .padding(horizontal = 32.dp, vertical = 36.dp),
        ) {
            Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.tv_exit_confirm_title),
                style = TvType.titleLarge,
                color = Color.White,
            )
            Spacer(Modifier.height(26.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TvActionPill(null, stringResource(R.string.tv_exit_close_app), onClick = onCloseApp)
                TvActionPill(null, stringResource(R.string.tv_exit_not_now), selected = true, modifier = Modifier.focusRequester(stayFocus), onClick = onDismiss)
            }
        }
    }
}

/** Profile switcher / account summary dialog matching `account.png` ("Who's listening?"). */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun TvAccountDialog(onOpenSettings: () -> Unit, onSignOut: () -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { delay(80); first.requestFocus() } }
    val name = ProfileCache.name.orEmpty().ifBlank { "Potify" }
    val avatar = ProfileCache.imageUrl.orEmpty()
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(420.dp)
                .clip(RoundedCornerShape(TvSpace.dialogCorner))
                .background(TvDialogBg)
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(TvSpace.dialogCorner))
                .padding(28.dp),
        ) {
            Text(stringResource(R.string.tv_whos_listening), style = TvType.headlineSmall, color = Color.White)
            Spacer(Modifier.height(22.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .focusRequester(first)
                    .tvPill(RoundedCornerShape(10.dp), base = TvCard, focusedFill = Color(0xFF333333), focusedScale = 1.02f) {
                        onDismiss(); onOpenSettings()
                    }
                    .padding(14.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(Color.Black),
                ) {
                    if (avatar.isNotBlank()) GlideImage(model = avatar, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else Icon(Icons.Outlined.Person, null, tint = Color.White, modifier = Modifier.size(24.dp))
                }
                Column(Modifier.padding(start = 16.dp).weight(1f)) {
                    Text(name, style = TvType.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(R.string.tv_tab_settings), style = TvType.bodySmall)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .tvPill(RoundedCornerShape(10.dp), base = Color.Transparent, focusedFill = Color(0xFF333333), focusedScale = 1.02f) {
                        onDismiss(); onSignOut()
                    }
                    .padding(14.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(Color(0xFF424242)),
                ) {
                    Icon(painterResource(R.drawable.ic_add), null, tint = Color.White, modifier = Modifier.size(22.dp))
                }
                Text(stringResource(R.string.tv_settings_sign_out), style = TvType.titleMedium, color = Color.White, modifier = Modifier.padding(start = 16.dp))
            }
        }
    }
}

/** Minimal shimmering skeleton matching Spotify TV's quick-pick grid + shelf layout. */
@Composable
internal fun TvShelfSkeleton(rows: Int = 2, hero: Boolean = false) {
    val t = rememberInfiniteTransition(label = "sk")
    val a by t.animateFloat(0.06f, 0.14f, infiniteRepeatable(tween(850, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    val bar = Color.White.copy(alpha = a)
    Column(Modifier.fillMaxSize().padding(horizontal = TvSpace.start, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        if (hero) {
            Box(Modifier.width(240.dp).height(34.dp).clip(RoundedCornerShape(6.dp)).background(bar))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(2) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(4) { Box(Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(4.dp)).background(bar)) }
                    }
                }
            }
        }
        repeat(rows) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.width(180.dp).height(20.dp).clip(RoundedCornerShape(5.dp)).background(bar))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(6) {
                        Column {
                            Box(Modifier.size(132.dp).clip(RoundedCornerShape(TvSpace.coverCorner)).background(bar))
                            Box(Modifier.padding(top = 8.dp).width(96.dp).height(11.dp).clip(RoundedCornerShape(4.dp)).background(bar))
                        }
                    }
                }
            }
        }
    }
}

/** Verified blue/green badge matching mobile Potify's artist badge. */
@Composable
internal fun TvVerifiedRow(modifier: Modifier = Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        Image(
            painter = painterResource(R.drawable.ic_verified_badge),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.verified_artist), style = TvType.bodySmall, color = Color.White, fontWeight = FontWeight.SemiBold)
    }
}

/** Crisp thin right-edge scroll indicator matching Spotify TV (`playlist.png`, `aritst_popular.png`). */
internal fun Modifier.tvScrollbar(state: LazyListState): Modifier = this.drawWithContent {
    drawContent()
    val info = state.layoutInfo
    val total = info.totalItemsCount
    val visible = info.visibleItemsInfo.size
    if (total <= 0 || visible <= 0 || visible >= total) return@drawWithContent
    val trackHeight = (size.height - 16.dp.toPx()).coerceAtLeast(1f)
    val thumbHeight = (trackHeight * visible.toFloat() / total.toFloat()).coerceIn(28.dp.toPx(), trackHeight)
    val first = state.firstVisibleItemIndex.toFloat()
    val maxScroll = (total - visible).coerceAtLeast(1).toFloat()
    val fraction = (first / maxScroll).coerceIn(0f, 1f)
    val top = 8.dp.toPx() + (trackHeight - thumbHeight) * fraction
    val w = 3.dp.toPx()
    val x = size.width - w - 2.dp.toPx()
    drawRoundRect(
        color = Color.White.copy(alpha = 0.72f),
        topLeft = Offset(x, top),
        size = Size(w, thumbHeight),
        cornerRadius = CornerRadius(w / 2f, w / 2f),
    )
}
