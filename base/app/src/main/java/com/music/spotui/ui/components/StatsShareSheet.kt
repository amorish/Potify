package com.music.spotui.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import app.myspoti.engine.R
import com.bumptech.glide.Glide
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.music.spotui.data.preferences.AppFontPref
import com.music.spotui.di.Palette
import com.music.spotui.ui.theme.AppSans
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class StatsShareArtist(
    val rank: Int,
    val name: String,
    val imageUrl: String,
    val playCount: Int? = null,
)

data class StatsShareSong(
    val rank: Int,
    val title: String,
    val imageUrl: String,
    val playCount: Int? = null,
    val subtitle: String = "",
)

data class StatsShareAlbum(
    val rank: Int,
    val title: String,
    val subtitle: String,
    val imageUrl: String,
    val playCount: Int? = null,
)

data class StatsSharePayload(
    val dateLabel: String,
    val artists: List<StatsShareArtist>,
    val songs: List<StatsShareSong>,
    val summaryText: String,
    val albums: List<StatsShareAlbum> = emptyList(),
)

private val SummaryCardBg = Color(0xFF2B2B2B)
private val DefaultSongsCardBg = Color(0xFF4A231E)
private val DefaultArtistsCardBg = Color(0xFF1A1B1C)
private val DefaultAlbumsCardBg = Color(0xFF23303B)
private const val CardAspectRatio = 9f / 15.5f

/**
 * Warm geometric modernist sans (Futura Bold / Avant Garde style — Jost, SIL OFL)
 * for headings, "PAST 4 WEEKS", and "MY LISTENING STATS" on the share cards.
 */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun jostFont(weight: Int) = Font(
    R.font.jost_var,
    weight = FontWeight(weight),
    variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(
        androidx.compose.ui.text.font.FontVariation.weight(weight.coerceIn(100, 900)),
    ),
)

private val JostDisplay = FontFamily(
    jostFont(600),
    jostFont(700),
    jostFont(800),
)

/** Condensed uppercase display style paired with Jost Bold for the bold recap headlines. */
private val BarlowCondensed = FontFamily(
    Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_condensed_bold, FontWeight.Bold),
    Font(R.font.barlow_condensed_extrabold, FontWeight.ExtraBold),
)

/**
 * Swipeable 3-card Listening Stats share sheet matching Spotify's mobile recap cards:
 * 0 = Summary card (charcoal, #1 artist circle + Top artists, bold date, Top songs + tilted #1 cover)
 * 1 = Top songs card (dominant #1 cover tint, big #1 hero + rows 2..5 with square covers)
 * 2 = Top artists card (dark tint, big #1 hero + rows 2..5 with circular avatars)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsShareSheet(
    payload: StatsSharePayload,
    initialPage: Int = 0,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val hasAlbums = payload.albums.isNotEmpty()
    val totalPages = if (hasAlbums) 4 else 3
    val pagerState = rememberPagerState(initialPage = initialPage.coerceIn(0, totalPages - 1), pageCount = { totalPages })
    val dateUpper = remember(payload.dateLabel) { payload.dateLabel.uppercase(Locale.getDefault()) }
    val topSongCover = payload.songs.firstOrNull()?.imageUrl.orEmpty()
    val topArtistCover = payload.artists.firstOrNull()?.imageUrl.orEmpty()
    val topAlbumCover = payload.albums.firstOrNull()?.imageUrl.orEmpty()
    var songCardBg by remember(topSongCover) {
        mutableStateOf(Palette.cachedFirst(topSongCover)?.let { darkenTint(it, 0.56f) } ?: DefaultSongsCardBg)
    }
    var artistCardBg by remember(topArtistCover) {
        mutableStateOf(DefaultArtistsCardBg)
    }
    var albumCardBg by remember(topAlbumCover) {
        mutableStateOf(Palette.cachedFirst(topAlbumCover)?.let { darkenTint(it, 0.52f) } ?: DefaultAlbumsCardBg)
    }
    LaunchedEffect(topSongCover) {
        if (topSongCover.isBlank()) return@LaunchedEffect
        val (first, _) = Palette.warm(context, topSongCover)
        songCardBg = darkenTint(first, 0.56f)
    }
    LaunchedEffect(topArtistCover) {
        if (topArtistCover.isBlank()) return@LaunchedEffect
        val (first, _) = Palette.warm(context, topArtistCover)
        artistCardBg = darkenTint(first, 0.24f)
    }
    LaunchedEffect(topAlbumCover) {
        if (topAlbumCover.isBlank()) return@LaunchedEffect
        val (first, _) = Palette.warm(context, topAlbumCover)
        albumCardBg = darkenTint(first, 0.52f)
    }

    val footerText = stringResource(R.string.stats_share_my_stats)
    val chooserTitle = stringResource(R.string.a11y_share)
    val copiedToast = stringResource(R.string.stats_copied)
    var busy by remember { mutableStateOf(false) }

    LookSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = tone(0xFF1F1F1F),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                // Match Spotify's compact preview card width (~56% of sheet width) so cards fit naturally with clean side peeks.
                val cardWidth = (maxWidth * 0.56f).coerceIn(208.dp, 264.dp)
                val sidePadding = ((maxWidth - cardWidth) / 2).coerceAtLeast(24.dp)
                HorizontalPager(
                    state = pagerState,
                    contentPadding = PaddingValues(horizontal = sidePadding),
                    pageSpacing = 12.dp,
                    beyondViewportPageCount = 2,
                    overscrollEffect = null,
                    flingBehavior = PagerDefaults.flingBehavior(
                        state = pagerState,
                        snapPositionalThreshold = 0.35f,
                        snapAnimationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) { page ->
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        when (page) {
                            0 -> StatsSummaryCard(dateUpper, payload.artists.take(5), payload.songs.take(5), footerText)
                            1 -> StatsTopSongsCard(dateUpper, payload.songs.take(5), songCardBg, footerText)
                            2 -> StatsTopArtistsCard(dateUpper, payload.artists.take(5), artistCardBg, footerText)
                            else -> StatsTopAlbumsCard(dateUpper, payload.albums.take(5), albumCardBg, footerText)
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Subtle page indicator dots.
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(totalPages) { idx ->
                    val active = pagerState.currentPage == idx
                    Box(
                        Modifier
                            .size(width = if (active) 16.dp else 6.dp, height = 6.dp)
                            .clip(CircleShape)
                            .background(if (active) Color.White else Color.White.copy(alpha = 0.28f)),
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                StatsShareAction(Icons.Outlined.ContentCopy, stringResource(R.string.stats_share_copy)) {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("Listening stats", payload.summaryText.ifBlank { payload.dateLabel }))
                    Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
                }
                StatsShareAction(Icons.Outlined.Image, stringResource(R.string.stats_share_image)) {
                    if (busy) return@StatsShareAction
                    busy = true
                    val currentPage = pagerState.currentPage
                    val bgArgb = when (currentPage) {
                        1 -> songCardBg
                        2 -> artistCardBg
                        3 -> albumCardBg
                        else -> SummaryCardBg
                    }.toArgb()
                    scope.launch {
                        try {
                            shareStatsCardPng(context, payload, currentPage, dateUpper, bgArgb, footerText, chooserTitle)
                        } finally {
                            busy = false
                        }
                    }
                }
                StatsShareAction(Icons.Outlined.Share, stringResource(R.string.stats_share_text)) {
                    val send = Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, payload.summaryText.ifBlank { payload.dateLabel })
                    context.startActivity(Intent.createChooser(send, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
    }
}

private fun darkenTint(color: Color, factor: Float): Color = Color(
    red = (color.red * factor).coerceIn(0f, 1f),
    green = (color.green * factor).coerceIn(0f, 1f),
    blue = (color.blue * factor).coerceIn(0f, 1f),
    alpha = 1f,
)

@Composable
private fun StatsShareAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(50.dp).clip(CircleShape).background(tone(0xFF2D2D2D)),
        ) {
            Icon(icon, contentDescription = label, tint = AppText, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            color = AppText,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
private fun StatsCardFooter(label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Image(
            painter = painterResource(R.drawable.ic_potify_widget_logo),
            contentDescription = null,
            colorFilter = ColorFilter.tint(Color.White),
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = label.uppercase(Locale.getDefault()),
            color = Color.White.copy(alpha = 0.94f),
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 10.sp,
            letterSpacing = 0.35.sp,
        )
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun StatsSummaryCard(
    dateUpper: String,
    artists: List<StatsShareArtist>,
    songs: List<StatsShareSong>,
    footerText: String,
) {
    val leadArtistUrl = artists.firstOrNull()?.imageUrl.orEmpty()
    val leadSongUrl = songs.firstOrNull()?.imageUrl.orEmpty()
    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(CardAspectRatio)
            .clip(RoundedCornerShape(18.dp))
            .clipToBounds()
            .background(SummaryCardBg)
            .padding(horizontal = 16.dp, vertical = 16.dp),
    ) {
        // Top half: circular #1 artist avatar (or concentric vinyl disc fallback) left + Top artists 1..5 right
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(86.dp)
                    .graphicsLayer { translationX = -26.dp.toPx() }
                    .clip(CircleShape)
                    .background(Color(0xFF454545)),
            ) {
                if (leadArtistUrl.isNotBlank()) {
                    GlideImage(
                        model = leadArtistUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                        val r = size.minDimension / 2f
                        drawCircle(Color(0xFF545454), r)
                        drawCircle(Color(0xFF494949), r * 0.80f)
                        drawCircle(Color(0xFF535353), r * 0.66f)
                        drawCircle(Color(0xFF484848), r * 0.52f)
                        drawCircle(Color(0xFF1E1E1E), r * 0.31f)
                        drawCircle(Color(0xFF666666), r * 0.08f)
                    }
                }
            }
            Column(Modifier.weight(1f).graphicsLayer { translationX = -8.dp.toPx() }) {
                Text(
                    stringResource(R.string.stats_top_artists_screen),
                    color = Color.White,
                    fontFamily = JostDisplay,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.5.sp,
                    letterSpacing = (-0.25).sp,
                )
                Spacer(Modifier.height(4.dp))
                artists.forEachIndexed { idx, a ->
                    val lead = idx == 0
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${idx + 1}",
                            color = if (lead) Color.White else Color.White.copy(alpha = 0.84f),
                            style = TextStyle(
                                fontFamily = AppSans,
                                fontWeight = if (lead) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 9.5.sp,
                                lineHeight = 13.5.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            modifier = Modifier.width(12.dp),
                        )
                        Text(
                            text = a.name,
                            color = if (lead) Color.White else Color.White.copy(alpha = 0.84f),
                            style = TextStyle(
                                fontFamily = AppSans,
                                fontWeight = if (lead) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 9.5.sp,
                                lineHeight = 13.5.sp,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Bold geometric uppercase center headline ("PAST 4 WEEKS")
        Text(
            text = dateUpper,
            color = Color.White,
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 33.sp,
            letterSpacing = (-0.5).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        )

        // Bottom half: Top songs 1..5 left + subtly tilted rounded square cover right
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.weight(1f).padding(end = 6.dp)) {
                Text(
                    stringResource(R.string.stats_top_songs_screen),
                    color = Color.White,
                    fontFamily = JostDisplay,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.5.sp,
                    letterSpacing = (-0.25).sp,
                )
                Spacer(Modifier.height(4.dp))
                songs.forEachIndexed { idx, s ->
                    val lead = idx == 0
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${idx + 1}",
                            color = if (lead) Color.White else Color.White.copy(alpha = 0.84f),
                            style = TextStyle(
                                fontFamily = AppSans,
                                fontWeight = if (lead) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 9.5.sp,
                                lineHeight = 13.5.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            modifier = Modifier.width(12.dp),
                        )
                        Text(
                            text = s.title,
                            color = if (lead) Color.White else Color.White.copy(alpha = 0.84f),
                            style = TextStyle(
                                fontFamily = AppSans,
                                fontWeight = if (lead) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 9.5.sp,
                                lineHeight = 13.5.sp,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .size(74.dp)
                    .graphicsLayer {
                        rotationZ = 4.5f
                        translationX = 18.dp.toPx()
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF4B4B4B)),
            ) {
                if (leadSongUrl.isNotBlank()) {
                    GlideImage(
                        model = leadSongUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        StatsCardFooter(footerText)
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun StatsTopSongsCard(
    dateUpper: String,
    songs: List<StatsShareSong>,
    bgColor: Color,
    footerText: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(CardAspectRatio)
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        Text(
            text = "$dateUpper · ${stringResource(R.string.stats_top_songs_screen)}",
            color = Color.White,
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            letterSpacing = (-0.32).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 10.dp),
        )

        Column(
            verticalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            songs.forEachIndexed { idx, s ->
                if (idx == 0) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "1",
                            color = Color.White.copy(alpha = 0.9f),
                            style = TextStyle(
                                fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            modifier = Modifier.width(12.dp),
                        )
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                s.title,
                                color = Color.White,
                                fontFamily = AppSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                lineHeight = 19.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (s.subtitle.isNotBlank()) {
                                Text(
                                    s.subtitle,
                                    color = Color.White.copy(alpha = 0.8f),
                                    style = TextStyle(
                                        fontFamily = AppSans,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 10.sp,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            s.playCount?.takeIf { it > 0 }?.let { c ->
                                Text(
                                    stringResource(R.string.recap_plays, c),
                                    color = Color.White.copy(alpha = 0.72f),
                                    style = TextStyle(
                                        fontFamily = AppSans,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 8.5.sp,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    modifier = Modifier.padding(top = 1.dp),
                                )
                            }
                        }
                        Box(
                            Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color.Black.copy(alpha = 0.25f)),
                        ) {
                            if (s.imageUrl.isNotBlank()) {
                                GlideImage(
                                    model = s.imageUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "${idx + 1}",
                            color = Color.White.copy(alpha = 0.9f),
                            style = TextStyle(
                                fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            modifier = Modifier.width(12.dp),
                        )
                        Column(Modifier.weight(1f).padding(end = 6.dp)) {
                            Text(
                                s.title,
                                color = Color.White,
                                fontFamily = AppSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                lineHeight = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (s.subtitle.isNotBlank()) {
                                Text(
                                    s.subtitle,
                                    color = Color.White.copy(alpha = 0.78f),
                                    style = TextStyle(
                                        fontFamily = AppSans,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 9.sp,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            s.playCount?.takeIf { it > 0 }?.let { c ->
                                Text(
                                    stringResource(R.string.recap_plays, c),
                                    color = Color.White.copy(alpha = 0.68f),
                                    style = TextStyle(
                                        fontFamily = AppSans,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 8.sp,
                                        fontFeatureSettings = "tnum",
                                    ),
                                )
                            }
                        }
                        Box(
                            Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.25f)),
                        ) {
                            if (s.imageUrl.isNotBlank()) {
                                GlideImage(
                                    model = s.imageUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        StatsCardFooter(footerText)
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun StatsTopArtistsCard(
    dateUpper: String,
    artists: List<StatsShareArtist>,
    bgColor: Color,
    footerText: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(CardAspectRatio)
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        Text(
            text = "$dateUpper · ${stringResource(R.string.stats_top_artists_screen)}",
            color = Color.White,
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            letterSpacing = (-0.32).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 10.dp),
        )

        Column(
            verticalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            artists.forEachIndexed { idx, a ->
                if (idx == 0) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "1",
                            color = Color.White.copy(alpha = 0.9f),
                            style = TextStyle(
                                fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            modifier = Modifier.width(12.dp),
                        )
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                a.name,
                                color = Color.White,
                                fontFamily = AppSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                lineHeight = 19.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            a.playCount?.takeIf { it > 0 }?.let { c ->
                                Text(
                                    stringResource(R.string.recap_plays, c),
                                    color = Color.White.copy(alpha = 0.78f),
                                    style = TextStyle(
                                        fontFamily = AppSans,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 9.5.sp,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                        }
                        Box(
                            Modifier
                                .size(70.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f)),
                        ) {
                            if (a.imageUrl.isNotBlank()) {
                                GlideImage(
                                    model = a.imageUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "${idx + 1}",
                            color = Color.White.copy(alpha = 0.9f),
                            style = TextStyle(
                                fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            modifier = Modifier.width(12.dp),
                        )
                        Column(Modifier.weight(1f).padding(end = 6.dp)) {
                            Text(
                                a.name,
                                color = Color.White,
                                fontFamily = AppSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                lineHeight = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            a.playCount?.takeIf { it > 0 }?.let { c ->
                                Text(
                                    stringResource(R.string.recap_plays, c),
                                    color = Color.White.copy(alpha = 0.72f),
                                    style = TextStyle(
                                        fontFamily = AppSans,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 8.5.sp,
                                        fontFeatureSettings = "tnum",
                                    ),
                                )
                            }
                        }
                        Box(
                            Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f)),
                        ) {
                            if (a.imageUrl.isNotBlank()) {
                                GlideImage(
                                    model = a.imageUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        StatsCardFooter(footerText)
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun StatsTopAlbumsCard(
    dateUpper: String,
    albums: List<StatsShareAlbum>,
    bgColor: Color,
    footerText: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(CardAspectRatio)
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        Text(
            text = "$dateUpper · ${stringResource(R.string.stats_top_albums_screen)}",
            color = Color.White,
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            letterSpacing = (-0.32).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 10.dp),
        )

        Column(
            verticalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            albums.forEachIndexed { idx, alb ->
                if (idx == 0) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "1",
                            color = Color.White.copy(alpha = 0.9f),
                            style = TextStyle(
                                fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            modifier = Modifier.width(12.dp),
                        )
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                alb.title,
                                color = Color.White,
                                fontFamily = AppSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                lineHeight = 19.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (alb.subtitle.isNotBlank()) {
                                Text(
                                    alb.subtitle,
                                    color = Color.White.copy(alpha = 0.8f),
                                    style = TextStyle(fontFamily = AppSans, fontWeight = FontWeight.Normal, fontSize = 10.sp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            alb.playCount?.takeIf { it > 0 }?.let { c ->
                                Text(
                                    stringResource(R.string.recap_plays, c),
                                    color = Color.White.copy(alpha = 0.72f),
                                    style = TextStyle(fontFamily = AppSans, fontWeight = FontWeight.Normal, fontSize = 8.5.sp, fontFeatureSettings = "tnum"),
                                    modifier = Modifier.padding(top = 1.dp),
                                )
                            }
                        }
                        Box(
                            Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color.Black.copy(alpha = 0.25f)),
                        ) {
                            if (alb.imageUrl.isNotBlank()) {
                                GlideImage(
                                    model = alb.imageUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "${idx + 1}",
                            color = Color.White.copy(alpha = 0.9f),
                            style = TextStyle(
                                fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            modifier = Modifier.width(12.dp),
                        )
                        Column(Modifier.weight(1f).padding(end = 6.dp)) {
                            Text(
                                alb.title,
                                color = Color.White,
                                fontFamily = AppSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                lineHeight = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (alb.subtitle.isNotBlank()) {
                                Text(
                                    alb.subtitle,
                                    color = Color.White.copy(alpha = 0.78f),
                                    style = TextStyle(fontFamily = AppSans, fontWeight = FontWeight.Normal, fontSize = 9.sp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            alb.playCount?.takeIf { it > 0 }?.let { c ->
                                Text(
                                    stringResource(R.string.recap_plays, c),
                                    color = Color.White.copy(alpha = 0.68f),
                                    style = TextStyle(fontFamily = AppSans, fontWeight = FontWeight.Normal, fontSize = 8.sp, fontFeatureSettings = "tnum"),
                                )
                            }
                        }
                        Box(
                            Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.25f)),
                        ) {
                            if (alb.imageUrl.isNotBlank()) {
                                GlideImage(
                                    model = alb.imageUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        StatsCardFooter(footerText)
    }
}

private suspend fun loadBitmap(context: Context, url: String, sizePx: Int): Bitmap? {
    if (url.isBlank()) return null
    return runCatching {
        val raw = Glide.with(context.applicationContext).asBitmap().load(url).submit(sizePx, sizePx).get()
        if (raw.config == Bitmap.Config.HARDWARE) raw.copy(Bitmap.Config.ARGB_8888, false) else raw
    }.getOrNull()
}

private fun drawRoundedBitmap(canvas: Canvas, bmp: Bitmap, dst: RectF, radius: Float) {
    val path = Path().apply { addRoundRect(dst, radius, radius, Path.Direction.CW) }
    canvas.save()
    canvas.clipPath(path)
    canvas.drawBitmap(bmp, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    canvas.restore()
}

private fun drawCircleBitmap(canvas: Canvas, bmp: Bitmap, cx: Float, cy: Float, radius: Float) {
    val scaled = Bitmap.createScaledBitmap(bmp, (radius * 2).toInt().coerceAtLeast(1), (radius * 2).toInt().coerceAtLeast(1), true)
    val shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    val matrix = android.graphics.Matrix().apply { setTranslate(cx - radius, cy - radius) }
    shader.setLocalMatrix(matrix)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }
    canvas.drawCircle(cx, cy, radius, paint)
}

private fun drawFooterOnCanvas(
    canvas: Canvas,
    context: Context,
    w: Int,
    h: Int,
    pad: Float,
    footerText: String,
    condensedSemiBold: Typeface,
) {
    val logoSize = 64f
    val footerY = h - pad - logoSize / 2f
    ContextCompat.getDrawable(context, R.drawable.ic_potify_widget_logo)?.let { d ->
        d.setTint(android.graphics.Color.WHITE)
        d.setBounds(pad.toInt(), (footerY - logoSize / 2f).toInt(), (pad + logoSize).toInt(), (footerY + logoSize / 2f).toInt())
        d.draw(canvas)
    }
    val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(235, 255, 255, 255)
        textSize = 40f
        typeface = condensedSemiBold
        textAlign = Paint.Align.RIGHT
        letterSpacing = 0.02f
    }
    canvas.drawText(footerText.uppercase(Locale.getDefault()), w - pad, footerY + 14f, fp)
}

internal fun appTypeface(context: Context, weight: Int): Typeface {
    if (AppFontPref.system) {
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            Typeface.create(Typeface.DEFAULT, weight, false)
        } else {
            Typeface.create(Typeface.DEFAULT, if (weight >= 600) Typeface.BOLD else Typeface.NORMAL)
        }
    }
    val base = ResourcesCompat.getFont(context, R.font.app_sans) ?: Typeface.SANS_SERIF
    return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
        Typeface.create(base, weight, false)
    } else {
        Typeface.create(base, if (weight >= 600) Typeface.BOLD else Typeface.NORMAL)
    }
}

private suspend fun shareStatsCardPng(
    context: Context,
    payload: StatsSharePayload,
    page: Int,
    dateUpper: String,
    bgArgb: Int,
    footerText: String,
    chooserTitle: String,
) {
    val file = withContext(Dispatchers.IO) {
        runCatching {
            val w = 1080
            val h = 1860
            val pad = 58f
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            val rect = RectF(0f, 0f, w.toFloat(), h.toFloat())
            val clipPath = Path().apply { addRoundRect(rect, 64f, 64f, Path.Direction.CW) }
            c.clipPath(clipPath)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgArgb }
            c.drawRoundRect(rect, 64f, 64f, bgPaint)

            val condensedSemiBold = ResourcesCompat.getFont(context, R.font.barlow_condensed_semibold)
                ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            val condensedBold = ResourcesCompat.getFont(context, R.font.barlow_condensed_bold)
                ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            val condensedExtraBold = ResourcesCompat.getFont(context, R.font.barlow_condensed_extrabold)
                ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            val jostBold = run {
                val base = ResourcesCompat.getFont(context, R.font.jost_var) ?: condensedBold
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    Typeface.create(base, 800, false)
                } else {
                    Typeface.create(base, Typeface.BOLD)
                }
            }
            val appBold = appTypeface(context, 700)
            val appRegular = appTypeface(context, 400)
            val artists = payload.artists.take(5)
            val songs = payload.songs.take(5)
            val topArtistsTitle = context.getString(R.string.stats_top_artists_screen)
            val topSongsTitle = context.getString(R.string.stats_top_songs_screen)

            when (page) {
                0 -> {
                    val artistBmp = artists.firstOrNull()?.imageUrl?.let { loadBitmap(context, it, 560) }
                    val songBmp = songs.firstOrNull()?.imageUrl?.let { loadBitmap(context, it, 560) }
                    val circleR = 230f
                    if (artistBmp != null) {
                        drawCircleBitmap(c, artistBmp, 118f, 385f, circleR)
                    } else {
                        c.drawCircle(118f, 385f, circleR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF545454.toInt() })
                        c.drawCircle(118f, 385f, circleR * 0.80f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF494949.toInt() })
                        c.drawCircle(118f, 385f, circleR * 0.66f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF535353.toInt() })
                        c.drawCircle(118f, 385f, circleR * 0.52f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF484848.toInt() })
                        c.drawCircle(118f, 385f, circleR * 0.31f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1E1E1E.toInt() })
                        c.drawCircle(118f, 385f, circleR * 0.08f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF666666.toInt() })
                    }

                    val listX = 398f
                    c.drawText(topArtistsTitle, listX, 244f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.WHITE
                        textSize = 62f
                        typeface = jostBold
                        letterSpacing = -0.02f
                    })
                    artists.forEachIndexed { i, a ->
                        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = if (i == 0) android.graphics.Color.WHITE else 0xFFDADADA.toInt()
                            textSize = 44f
                            typeface = if (i == 0) appBold else appRegular
                            fontFeatureSettings = "tnum"
                        }
                        c.drawText("${i + 1}", listX, 318f + i * 64f, p)
                        val line = android.text.TextUtils.ellipsize(a.name, TextPaint(p), w - pad - (listX + 46f), android.text.TextUtils.TruncateAt.END).toString()
                        c.drawText(line, listX + 46f, 318f + i * 64f, p)
                    }

                    val dp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.WHITE
                        textSize = 158f
                        typeface = condensedExtraBold
                        letterSpacing = -0.02f
                    }
                    val dateLine = android.text.TextUtils.ellipsize(dateUpper, dp, w - pad * 2, android.text.TextUtils.TruncateAt.END).toString()
                    c.drawText(dateLine, pad, 955f, dp)

                    c.drawText(topSongsTitle, pad, 1210f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.WHITE
                        textSize = 62f
                        typeface = jostBold
                        letterSpacing = -0.02f
                    })
                    songs.forEachIndexed { i, s ->
                        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = if (i == 0) android.graphics.Color.WHITE else 0xFFDADADA.toInt()
                            textSize = 44f
                            typeface = if (i == 0) appBold else appRegular
                            fontFeatureSettings = "tnum"
                        }
                        c.drawText("${i + 1}", pad, 1284f + i * 64f, p)
                        val line = android.text.TextUtils.ellipsize(s.title, TextPaint(p), 548f, android.text.TextUtils.TruncateAt.END).toString()
                        c.drawText(line, pad + 46f, 1284f + i * 64f, p)
                    }
                    c.save()
                    val coverRect = RectF(692f, 1185f, 1080f, 1573f)
                    c.rotate(4.5f, coverRect.centerX(), coverRect.centerY())
                    if (songBmp != null) drawRoundedBitmap(c, songBmp, coverRect, 48f)
                    else c.drawRoundRect(coverRect, 48f, 48f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF4B4B4B.toInt() })
                    c.restore()
                }
                1 -> {
                    val header = "$dateUpper · $topSongsTitle"
                    val hp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.WHITE
                        textSize = 78f
                        typeface = condensedBold
                        letterSpacing = -0.02f
                    }
                    c.drawText(android.text.TextUtils.ellipsize(header, hp, w - pad * 2, android.text.TextUtils.TruncateAt.END).toString(), pad, 154f, hp)
                    var y = 278f
                    songs.forEachIndexed { i, s ->
                        val bmp = loadBitmap(context, s.imageUrl, if (i == 0) 400 else 220)
                        if (i == 0) {
                            val rowH = 340f
                            val midY = y + rowH / 2f
                            val rp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.WHITE
                                textSize = 54f
                                typeface = condensedSemiBold
                                fontFeatureSettings = "tnum"
                            }
                            c.drawText("1", pad, midY - (rp.ascent() + rp.descent()) / 2f, rp)
                            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.WHITE
                                textSize = 78f
                                typeface = appBold
                            }
                            val layout = StaticLayout.Builder.obtain(s.title, 0, s.title.length, tp, 520)
                                .setMaxLines(2).setEllipsize(android.text.TextUtils.TruncateAt.END)
                                .setLineSpacing(0f, 1.05f)
                                .setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
                            val hasSub = s.subtitle.isNotBlank()
                            val hasPlays = (s.playCount ?: 0) > 0
                            val blockH = layout.height + (if (hasSub) 54f else 0f) + (if (hasPlays) 50f else 0f)
                            val blockTop = midY - blockH / 2f
                            c.save()
                            c.translate(pad + 60f, blockTop)
                            layout.draw(c)
                            c.restore()
                            var nextY = blockTop + layout.height
                            if (hasSub) {
                                val sp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                                    color = 0xDDEEEEEE.toInt()
                                    textSize = 44f
                                    typeface = appRegular
                                }
                                c.drawText(android.text.TextUtils.ellipsize(s.subtitle, sp, 520f, android.text.TextUtils.TruncateAt.END).toString(), pad + 60f, nextY + 46f, sp)
                                nextY += 54f
                            }
                            s.playCount?.takeIf { it > 0 }?.let { cnt ->
                                c.drawText(
                                    context.getString(R.string.recap_plays, cnt),
                                    pad + 60f,
                                    nextY + 42f,
                                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                        color = 0xFFD0D0D0.toInt()
                                        textSize = 38f
                                        typeface = appRegular
                                        fontFeatureSettings = "tnum"
                                    },
                                )
                            }
                            val dst = RectF(w - pad - rowH, y, w - pad, y + rowH)
                            if (bmp != null) drawRoundedBitmap(c, bmp, dst, 22f)
                            else c.drawRoundRect(dst, 22f, 22f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x44000000 })
                            y += rowH + 92f
                        } else {
                            val artSize = 186f
                            val midY = y + artSize / 2f
                            val rp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.WHITE
                                textSize = 54f
                                typeface = condensedSemiBold
                                fontFeatureSettings = "tnum"
                            }
                            c.drawText("${i + 1}", pad, midY - (rp.ascent() + rp.descent()) / 2f, rp)
                            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.WHITE
                                textSize = 54f
                                typeface = appBold
                            }
                            val hasSub = s.subtitle.isNotBlank()
                            val hasPlays = (s.playCount ?: 0) > 0
                            val titleY = when {
                                hasSub && hasPlays -> midY - 30f
                                hasSub || hasPlays -> midY - 12f
                                else -> midY - (tp.ascent() + tp.descent()) / 2f
                            }
                            val titleLine = android.text.TextUtils.ellipsize(s.title, tp, 668f, android.text.TextUtils.TruncateAt.END).toString()
                            c.drawText(titleLine, pad + 64f, titleY, tp)
                            var subY = titleY + 46f
                            if (hasSub) {
                                val sp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                                    color = 0xDDEEEEEE.toInt()
                                    textSize = 40f
                                    typeface = appRegular
                                }
                                c.drawText(android.text.TextUtils.ellipsize(s.subtitle, sp, 668f, android.text.TextUtils.TruncateAt.END).toString(), pad + 64f, subY, sp)
                                subY += 44f
                            }
                            s.playCount?.takeIf { it > 0 }?.let { cnt ->
                                c.drawText(
                                    context.getString(R.string.recap_plays, cnt),
                                    pad + 64f,
                                    subY,
                                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                        color = 0xFFD0D0D0.toInt()
                                        textSize = 36f
                                        typeface = appRegular
                                        fontFeatureSettings = "tnum"
                                    },
                                )
                            }
                            val dst = RectF(w - pad - artSize, y, w - pad, y + artSize)
                            if (bmp != null) drawRoundedBitmap(c, bmp, dst, 18f)
                            else c.drawRoundRect(dst, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x44000000 })
                            y += artSize + 64f
                        }
                    }
                }
                2 -> {
                    val header = "$dateUpper · $topArtistsTitle"
                    val hp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.WHITE
                        textSize = 78f
                        typeface = condensedBold
                        letterSpacing = -0.02f
                    }
                    c.drawText(android.text.TextUtils.ellipsize(header, hp, w - pad * 2, android.text.TextUtils.TruncateAt.END).toString(), pad, 154f, hp)
                    var y = 278f
                    artists.forEachIndexed { i, a ->
                        val bmp = loadBitmap(context, a.imageUrl, if (i == 0) 400 else 220)
                        if (i == 0) {
                            val rowH = 344f
                            val midY = y + rowH / 2f
                            val rp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.WHITE
                                textSize = 54f
                                typeface = condensedSemiBold
                                fontFeatureSettings = "tnum"
                            }
                            c.drawText("1", pad, midY - (rp.ascent() + rp.descent()) / 2f, rp)
                            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.WHITE
                                textSize = 78f
                                typeface = appBold
                            }
                            val layout = StaticLayout.Builder.obtain(a.name, 0, a.name.length, tp, 520)
                                .setMaxLines(2).setEllipsize(android.text.TextUtils.TruncateAt.END)
                                .setLineSpacing(0f, 1.05f)
                                .setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
                            val hasPlays = (a.playCount ?: 0) > 0
                            val blockH = layout.height + if (hasPlays) 56f else 0f
                            val blockTop = midY - blockH / 2f
                            c.save()
                            c.translate(pad + 60f, blockTop)
                            layout.draw(c)
                            c.restore()
                            a.playCount?.takeIf { it > 0 }?.let { cnt ->
                                c.drawText(
                                    context.getString(R.string.recap_plays, cnt),
                                    pad + 60f,
                                    blockTop + layout.height + 46f,
                                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                        color = 0xFFD0D0D0.toInt()
                                        textSize = 40f
                                        typeface = appRegular
                                        fontFeatureSettings = "tnum"
                                    },
                                )
                            }
                            val cx = w - pad - rowH / 2f
                            if (bmp != null) drawCircleBitmap(c, bmp, cx, midY, rowH / 2f)
                            else c.drawCircle(cx, midY, rowH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x22FFFFFF })
                            y += rowH + 88f
                        } else {
                            val artSize = 186f
                            val midY = y + artSize / 2f
                            val rp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.WHITE
                                textSize = 54f
                                typeface = condensedSemiBold
                                fontFeatureSettings = "tnum"
                            }
                            c.drawText("${i + 1}", pad, midY - (rp.ascent() + rp.descent()) / 2f, rp)
                            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.WHITE
                                textSize = 54f
                                typeface = appBold
                            }
                            val hasPlays = (a.playCount ?: 0) > 0
                            val nameLine = android.text.TextUtils.ellipsize(a.name, tp, 668f, android.text.TextUtils.TruncateAt.END).toString()
                            c.drawText(nameLine, pad + 64f, if (hasPlays) midY - 10f else midY - (tp.ascent() + tp.descent()) / 2f, tp)
                            a.playCount?.takeIf { it > 0 }?.let { cnt ->
                                c.drawText(
                                    context.getString(R.string.recap_plays, cnt),
                                    pad + 64f,
                                    midY + 42f,
                                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                        color = 0xFFD0D0D0.toInt()
                                        textSize = 38f
                                        typeface = appRegular
                                        fontFeatureSettings = "tnum"
                                    },
                                )
                            }
                            val cx = w - pad - artSize / 2f
                            if (bmp != null) drawCircleBitmap(c, bmp, cx, midY, artSize / 2f)
                            else c.drawCircle(cx, midY, artSize / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x22FFFFFF })
                            y += artSize + 64f
                        }
                    }
                }
                else -> {
                    val topAlbumsTitle = context.getString(R.string.stats_top_albums_screen)
                    val albums = payload.albums.take(5)
                    val header = "$dateUpper · $topAlbumsTitle"
                    val hp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.WHITE
                        textSize = 78f
                        typeface = condensedBold
                        letterSpacing = -0.02f
                    }
                    c.drawText(android.text.TextUtils.ellipsize(header, hp, w - pad * 2, android.text.TextUtils.TruncateAt.END).toString(), pad, 154f, hp)
                    var y = 278f
                    albums.forEachIndexed { i, alb ->
                        val bmp = loadBitmap(context, alb.imageUrl, if (i == 0) 400 else 220)
                        if (i == 0) {
                            val rowH = 340f
                            val midY = y + rowH / 2f
                            val rp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.WHITE
                                textSize = 54f
                                typeface = condensedSemiBold
                                fontFeatureSettings = "tnum"
                            }
                            c.drawText("1", pad, midY - (rp.ascent() + rp.descent()) / 2f, rp)
                            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.WHITE
                                textSize = 78f
                                typeface = appBold
                            }
                            val layout = StaticLayout.Builder.obtain(alb.title, 0, alb.title.length, tp, 520)
                                .setMaxLines(2).setEllipsize(android.text.TextUtils.TruncateAt.END)
                                .setLineSpacing(0f, 1.05f)
                                .setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
                            val hasSub = alb.subtitle.isNotBlank()
                            val hasPlays = (alb.playCount ?: 0) > 0
                            val blockH = layout.height + (if (hasSub) 54f else 0f) + (if (hasPlays) 50f else 0f)
                            val blockTop = midY - blockH / 2f
                            c.save()
                            c.translate(pad + 60f, blockTop)
                            layout.draw(c)
                            c.restore()
                            var nextY = blockTop + layout.height
                            if (hasSub) {
                                val sp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                                    color = 0xDDEEEEEE.toInt()
                                    textSize = 44f
                                    typeface = appRegular
                                }
                                c.drawText(android.text.TextUtils.ellipsize(alb.subtitle, sp, 520f, android.text.TextUtils.TruncateAt.END).toString(), pad + 60f, nextY + 46f, sp)
                                nextY += 54f
                            }
                            alb.playCount?.takeIf { it > 0 }?.let { cnt ->
                                c.drawText(
                                    context.getString(R.string.recap_plays, cnt),
                                    pad + 60f,
                                    nextY + 42f,
                                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                        color = 0xFFD0D0D0.toInt()
                                        textSize = 38f
                                        typeface = appRegular
                                        fontFeatureSettings = "tnum"
                                    },
                                )
                            }
                            val dst = RectF(w - pad - rowH, y, w - pad, y + rowH)
                            if (bmp != null) drawRoundedBitmap(c, bmp, dst, 22f)
                            else c.drawRoundRect(dst, 22f, 22f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x44000000 })
                            y += rowH + 92f
                        } else {
                            val artSize = 186f
                            val midY = y + artSize / 2f
                            val rp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.WHITE
                                textSize = 54f
                                typeface = condensedSemiBold
                                fontFeatureSettings = "tnum"
                            }
                            c.drawText("${i + 1}", pad, midY - (rp.ascent() + rp.descent()) / 2f, rp)
                            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.WHITE
                                textSize = 54f
                                typeface = appBold
                            }
                            val hasSub = alb.subtitle.isNotBlank()
                            val hasPlays = (alb.playCount ?: 0) > 0
                            val titleY = when {
                                hasSub && hasPlays -> midY - 30f
                                hasSub || hasPlays -> midY - 12f
                                else -> midY - (tp.ascent() + tp.descent()) / 2f
                            }
                            val titleLine = android.text.TextUtils.ellipsize(alb.title, tp, 668f, android.text.TextUtils.TruncateAt.END).toString()
                            c.drawText(titleLine, pad + 64f, titleY, tp)
                            var subY = titleY + 46f
                            if (hasSub) {
                                val sp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                                    color = 0xDDEEEEEE.toInt()
                                    textSize = 40f
                                    typeface = appRegular
                                }
                                c.drawText(android.text.TextUtils.ellipsize(alb.subtitle, sp, 668f, android.text.TextUtils.TruncateAt.END).toString(), pad + 64f, subY, sp)
                                subY += 44f
                            }
                            alb.playCount?.takeIf { it > 0 }?.let { cnt ->
                                c.drawText(
                                    context.getString(R.string.recap_plays, cnt),
                                    pad + 64f,
                                    subY,
                                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                        color = 0xFFD0D0D0.toInt()
                                        textSize = 36f
                                        typeface = appRegular
                                        fontFeatureSettings = "tnum"
                                    },
                                )
                            }
                            val dst = RectF(w - pad - artSize, y, w - pad, y + artSize)
                            if (bmp != null) drawRoundedBitmap(c, bmp, dst, 18f)
                            else c.drawRoundRect(dst, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x44000000 })
                            y += artSize + 64f
                        }
                    }
                }
            }

            drawFooterOnCanvas(c, context, w, h, pad, footerText, condensedSemiBold)

            val dir = File(context.cacheDir, "shared").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            File(dir, "listening_stats_$page.png").also { f ->
                f.outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }.getOrNull()
    } ?: return
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("image/png")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_TEXT, payload.summaryText.ifBlank { payload.dateLabel })
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
