package com.music.spotui.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Speaker
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import app.myspoti.host.android.MyspotiRuntime
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.music.spotui.data.api.GeniusMeaning
import com.music.spotui.data.api.WikipediaArtistClient
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.preferences.AudioauraThemePref
import com.music.spotui.di.SongPlayer
import com.music.spotui.radio.RadioPlayer
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppBorder
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppOnAccent
import com.music.spotui.ui.theme.AppSurface
import com.music.spotui.ui.theme.AppSurfaceElevated
import com.music.spotui.ui.theme.AppText
import com.music.spotui.video.MusicVideoController
import com.music.spotui.video.YouTubeStreamPlayback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** 3-mode media switcher for items that have an associated video. */
enum class NowPlayingMediaMode { ART, BEHIND, VIDEO }

/**
 * Independent persisted playback speeds for Audiobooks vs. Podcasts.
 * Music always stays locked at `1.0x`.
 */
object SpokenSpeedPrefs {
    private const val PREF = "spoken_speed_prefs"
    private const val K_AUDIOBOOK = "audiobook_speed"
    private const val K_PODCAST = "podcast_speed"

    val CHOICES = listOf(0.8f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f)

    var audiobookSpeed by mutableFloatStateOf(1.0f)
        private set
    var podcastSpeed by mutableFloatStateOf(1.0f)
        private set

    fun init(context: Context) {
        val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        audiobookSpeed = p.getFloat(K_AUDIOBOOK, 1.0f).coerceIn(0.5f, 3.5f)
        podcastSpeed = p.getFloat(K_PODCAST, 1.0f).coerceIn(0.5f, 3.5f)
    }

    fun get(isAudiobook: Boolean): Float = if (isAudiobook) audiobookSpeed else podcastSpeed

    fun persistOnly(context: Context, isAudiobook: Boolean, value: Float): Float {
        val clamped = value.coerceIn(0.5f, 3.5f)
        if (isAudiobook) audiobookSpeed = clamped else podcastSpeed = clamped
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putFloat(if (isAudiobook) K_AUDIOBOOK else K_PODCAST, clamped)
            .apply()
        return clamped
    }

    fun set(context: Context, isAudiobook: Boolean, value: Float) {
        val clamped = persistOnly(context, isAudiobook, value)
        SongPlayer.setSpeed(clamped.toDouble())
    }

    fun format(speed: Float): String =
        if (speed == speed.toInt().toFloat()) speed.toInt().toString()
        else String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.')
}

/** Compact 3-mode `Art | Behind | Video` pill switcher. */
@Composable
fun MediaModeSwitcher(
    mode: NowPlayingMediaMode,
    onSelect: (NowPlayingMediaMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .liquidGlassPill(active = false)
            .padding(3.dp),
    ) {
        listOf(
            NowPlayingMediaMode.ART to R.string.aa_np_mode_art,
            NowPlayingMediaMode.BEHIND to R.string.aa_np_mode_behind,
            NowPlayingMediaMode.VIDEO to R.string.aa_np_mode_video,
        ).forEach { (item, labelRes) ->
            val active = item == mode
            Text(
                text = stringResource(labelRes),
                color = if (active) Color.White else Color.White.copy(alpha = 0.85f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier
                    .liquidGlassPill(active = active)
                    .clickable { onSelect(item) }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}

/** Compact Scrim Dim slider bar displayed while `Behind` full-bleed video mode is active. */
@Composable
fun BehindVideoScrimBar(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0C0C10).copy(alpha = 0.72f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Text(
            text = stringResource(R.string.aa_np_scrim_dim),
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Slider(
            value = AudioauraThemePref.behindVideoScrimDim,
            onValueChange = { AudioauraThemePref.setBehindVideoScrimDim(ctx, it) },
            valueRange = 0.25f..0.90f,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White),
            modifier = Modifier.weight(1f).padding(start = 8.dp),
        )
    }
}

/** Full-bleed dark readability gradient scrim drawn over the behind-screen video layer. */
@Composable
fun BehindVideoScrimOverlay(modifier: Modifier = Modifier) {
    val dim = AudioauraThemePref.behindVideoScrimDim
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.0f to Color(0xFF060608).copy(alpha = dim),
                    0.55f to Color(0xFF060608).copy(alpha = (dim + 0.12f).coerceAtMost(0.92f)),
                    1.0f to Color(0xFF060608).copy(alpha = 0.94f),
                ),
            ),
    )
}

/** Compact tappable chip beneath the Now Playing title (`Spotify`, `YouTube`, `HLS • 128k`, etc.). */
@Composable
fun SourceQualityChip(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val radio = RadioPlayer.current()
    val npUri = SongPlayer.nowPlaying.value.uri
    val isYt = YouTubeStreamPlayback.isYouTubeUrl(npUri)
    val label = when {
        radio != null && radio.isYouTubeLive -> "YT Live"
        radio != null && radio.hls && radio.bitrateKbps > 0 -> "HLS • ${radio.bitrateKbps}k"
        radio != null && radio.hls -> "HLS • Live"
        radio != null && radio.bitrateKbps > 0 -> "Live Radio • ${radio.bitrateKbps}k"
        radio != null -> "Live Radio"
        isYt -> "YouTube"
        else -> "Spotify"
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.12f))
            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Icon(Icons.Outlined.GraphicEq, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/** Tappable Source Switcher, Stream Stats, and Output Device bottom sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceSwitcherSheet(
    title: String,
    artist: String,
    onOpenStats: () -> Unit,
    onOpenDevices: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val radio = RadioPlayer.current()
    val npUri = SongPlayer.nowPlaying.value.uri
    val isYt = YouTubeStreamPlayback.isYouTubeUrl(npUri)
    LookSheet(onDismissRequest = onDismiss, containerColor = AppSurface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp),
        ) {
            Text(
                text = stringResource(R.string.aa_np_source_sheet_title),
                color = AppText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 10.dp),
            )
            if (radio == null && title.isNotBlank()) {
                SheetActionRow(
                    icon = Icons.Outlined.SwapHoriz,
                    label = stringResource(if (isYt) R.string.aa_np_switch_to_spotify else R.string.aa_np_switch_to_youtube),
                ) {
                    onDismiss()
                    val pos = SongPlayer.getCurrentPosition()
                    if (!isYt) {
                        scope.launch {
                            Toast.makeText(ctx, "Switching to YouTube Music...", Toast.LENGTH_SHORT).show()
                            val match = withContext(Dispatchers.IO) {
                                runCatching {
                                    val ytHits = com.music.spotui.video.YtMusicArtistClient.searchSongs("$title $artist", limit = 5)
                                    ytHits.firstOrNull()
                                }.getOrNull()
                            }
                            if (match != null && match.videoId.isNotBlank()) {
                                YouTubeStreamPlayback.playSingle(
                                    videoId = match.videoId,
                                    title = title,
                                    artist = artist,
                                    thumbnailUrl = match.thumbnailUrl.ifBlank { com.music.spotui.di.Graph.currentSongState.coverUri.value },
                                    durationMs = match.durationMs.takeIf { it > 0 } ?: SongPlayer.getDuration(),
                                )
                                if (pos > 0) {
                                    com.music.spotui.di.LocalPlayer.seekTo(pos)
                                }
                            } else {
                                Toast.makeText(ctx, R.string.live_radio_no_results, Toast.LENGTH_SHORT).show()
                            }
                        }
                    } else {
                        val spotifyTrackId = SongPlayer.currentTrackId
                        if (spotifyTrackId.isNotBlank()) {
                            SongPlayer.playSong("spotify:track:$spotifyTrackId", positionMs = pos)
                            Toast.makeText(ctx, "Switched to Spotify", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(ctx, R.string.aa_np_switch_to_spotify, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            SheetActionRow(Icons.Outlined.GraphicEq, stringResource(R.string.aa_np_stats_action)) {
                onDismiss()
                onOpenStats()
            }
            SheetActionRow(Icons.Outlined.Speaker, stringResource(R.string.aa_np_output_action)) {
                onDismiss()
                onOpenDevices()
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 13.dp),
    ) {
        Icon(icon, contentDescription = null, tint = AppText, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            color = AppText,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 14.dp),
        )
    }
}

/** Inline Tidal-style hyperlinked liner-note credits overlay flipped over the album art. */
@Composable
fun InlineCreditsOverlay(
    visible: Boolean,
    trackId: String,
    artist: String,
    onPersonTap: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        val credits by produceState<app.myspoti.api.Credits?>(null, trackId, visible) {
            if (!visible || trackId.isBlank()) return@produceState
            value = withContext(Dispatchers.IO) {
                runCatching { MyspotiRuntime.api.extras.credits("spotify:track:$trackId") }
                    .getOrDefault(app.myspoti.api.Credits(emptyList()))
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF101014).copy(alpha = 0.94f))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.track_credits),
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = stringResource(android.R.string.cancel),
                    tint = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.size(22.dp).clickable(onClick = onClose),
                )
            }
            Spacer(Modifier.height(10.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val roles = credits?.roles.orEmpty()
                if (roles.isEmpty()) {
                    HyperlinkedCreditRow("Artist", artist.split(",").map { it.trim() }.filter { it.isNotBlank() }, onPersonTap)
                } else {
                    roles.forEach { role ->
                        HyperlinkedCreditRow(role.role, role.artists.map { it.name }, onPersonTap)
                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    }
                }
            }
        }
    }
}

@Composable
private fun HyperlinkedCreditRow(
    role: String,
    names: List<String>,
    onPersonTap: (String) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
    ) {
        Text(role, color = Color.White.copy(alpha = 0.58f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(end = 12.dp))
        Column(horizontalAlignment = Alignment.End) {
            names.forEach { person ->
                Text(
                    text = person,
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier.clickable { onPersonTap(person) }.padding(vertical = 1.dp),
                )
            }
        }
    }
}

/** Quick speed chip for Audiobooks & Podcasts inside Now Playing (separate persisted speeds). */
@Composable
fun SpokenSpeedChip(
    isAudiobook: Boolean,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val speed = SpokenSpeedPrefs.get(isAudiobook)
    Text(
        text = stringResource(R.string.aa_np_speed_chip, SpokenSpeedPrefs.format(speed)),
        color = Color.White,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.14f))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(50))
            .clickable {
                val list = SpokenSpeedPrefs.CHOICES
                val idx = list.indexOfFirst { kotlin.math.abs(it - speed) < 0.05f }
                val next = list[(idx + 1) % list.size]
                SpokenSpeedPrefs.set(ctx, isAudiobook, next)
            }
            .padding(horizontal = 11.dp, vertical = 5.dp),
    )
}

/** Scrollable "About This Song" + "About the Artist (Wikipedia)" cards inside Now Playing. */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun NowPlayingInfoCards(
    trackId: String,
    title: String,
    artist: String,
    album: String,
    durationMs: Long,
    onCreditTap: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (title.isBlank()) return
    val ctx = LocalContext.current
    val cachedGenius = remember(ctx, title, artist) { GeniusMeaning.cachedResult(ctx, title, artist) }
    val meaning = remember(trackId, cachedGenius) { GeniusMeaning.currentFor(trackId) ?: cachedGenius?.meaning }
    val geniusFreshness = remember(trackId, title, artist, meaning) {
        if (meaning != null) GeniusMeaning.freshnessFor(title, artist) ?: GeniusMeaning.Freshness.CACHED else null
    }
    val songWiki by produceState<WikipediaArtistClient.WikiSummary?>(null, title, artist) {
        value = WikipediaArtistClient.fetchSongSummary(ctx, title, artist)
    }
    val wikiSongUrl = songWiki?.pageUrl?.takeIf { it.isNotBlank() }
    var wikiRetryTick by remember(artist) { mutableStateOf(0) }
    val artistWiki by produceState<WikipediaArtistClient.WikiSummary?>(
        initialValue = WikipediaArtistClient.cached(ctx, artist),
        artist,
        wikiRetryTick,
    ) {
        value = WikipediaArtistClient.fetchArtist(ctx, artist, forceLive = wikiRetryTick > 0)
    }
    var bioExpanded by remember(artist) { mutableStateOf(false) }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        // About This Song card (Genius backstory/annotations + Wikipedia REST v1 song summary)
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF141418).copy(alpha = 0.86f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.aa_np_about_song),
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                val songBadge = when {
                    geniusFreshness == GeniusMeaning.Freshness.LIVE || songWiki?.source == WikipediaArtistClient.Source.LIVE ->
                        stringResource(R.string.aa_np_wiki_live) to Color(0xFF86EFAC)
                    geniusFreshness == GeniusMeaning.Freshness.CACHED || songWiki?.source == WikipediaArtistClient.Source.CACHED ->
                        stringResource(R.string.aa_np_wiki_cached) to Color(0xFFFCD34D)
                    else -> stringResource(R.string.aa_np_wiki_offline) to Color.White.copy(alpha = 0.7f)
                }
                if (meaning != null || songWiki != null) {
                    Text(
                        text = songBadge.first.uppercase(),
                        color = songBadge.second,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.08f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (album.isNotBlank()) MetaCell(stringResource(R.string.aa_np_meta_album), album, Modifier.weight(1f))
                if (durationMs > 0L) MetaCell(stringResource(R.string.aa_np_meta_duration), formatMmSs(durationMs), Modifier.weight(0.55f))
            }
            val songStory = meaning?.about?.takeIf { it.isNotBlank() } ?: songWiki?.extract?.takeIf { it.isNotBlank() }
            if (songStory != null) {
                Text(stringResource(R.string.aa_np_song_story), color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = songStory,
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val topNote = meaning?.notes?.maxByOrNull { it.votes }
            if (topNote != null) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "\"${topNote.fragment}\"",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = topNote.explanation,
                        color = Color.White.copy(alpha = 0.86f),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            wikiSongUrl?.let { url ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    },
                ) {
                    Icon(Icons.Outlined.OpenInNew, null, tint = Color(0xFF7DD3FC), modifier = Modifier.size(14.dp))
                    Text(
                        stringResource(R.string.aa_np_open_wikipedia),
                        color = Color(0xFF7DD3FC),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 5.dp),
                    )
                }
            }
            HyperlinkedCreditRow("Artist", artist.split(",").map { it.trim() }.filter { it.isNotBlank() }, onCreditTap)
        }

        // About the Artist card (Wikipedia REST summary + local cache)
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF141418).copy(alpha = 0.86f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.aa_np_about_artist),
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                val badgeText = when (artistWiki?.source) {
                    WikipediaArtistClient.Source.LIVE -> stringResource(R.string.aa_np_wiki_live)
                    WikipediaArtistClient.Source.CACHED -> stringResource(R.string.aa_np_wiki_cached)
                    WikipediaArtistClient.Source.OFFLINE_PREVIEW -> stringResource(R.string.aa_np_wiki_offline)
                    null -> stringResource(R.string.aa_np_wiki_offline)
                }
                val badgeColor = when (artistWiki?.source) {
                    WikipediaArtistClient.Source.LIVE -> Color(0xFF86EFAC)
                    WikipediaArtistClient.Source.CACHED -> Color(0xFFFCD34D)
                    else -> Color.White.copy(alpha = 0.7f)
                }
                Text(
                    text = badgeText,
                    color = badgeColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, badgeColor.copy(alpha = 0.35f), RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }

            val wiki = artistWiki
            if (wiki != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                    if (wiki.thumbnailUrl.isNotBlank()) {
                        GlideImage(
                            model = wiki.thumbnailUrl,
                            contentDescription = wiki.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)),
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(wiki.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        if (wiki.quickFacts.isNotEmpty()) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            ) {
                                wiki.quickFacts.forEach { fact ->
                                    Text(
                                        text = fact,
                                        color = Color.White.copy(alpha = 0.8f),
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(Color.White.copy(alpha = 0.08f))
                                            .padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                Text(
                    text = wiki.extract,
                    color = Color.White.copy(alpha = 0.82f),
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    maxLines = if (bioExpanded) Int.MAX_VALUE else 4,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(if (bioExpanded) R.string.aa_np_collapse_bio else R.string.aa_np_expand_bio),
                        color = AppAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { bioExpanded = !bioExpanded },
                    )
                    if (wiki.pageUrl.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable {
                                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(wiki.pageUrl))) }
                            },
                        ) {
                            Icon(Icons.Outlined.OpenInNew, null, tint = Color(0xFF7DD3FC), modifier = Modifier.size(13.dp))
                            Text(
                                stringResource(R.string.aa_np_open_wikipedia),
                                color = Color(0xFF7DD3FC),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                    }
                }
            } else {
                Text(stringResource(R.string.aa_np_wiki_unavailable), color = Color.White.copy(alpha = 0.65f), fontSize = 12.5.sp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.12f))
                        .clickable { wikiRetryTick++ }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(Icons.Outlined.Refresh, null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Text(
                        stringResource(R.string.aa_np_wiki_retry),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MetaCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(8.dp))
            .padding(horizontal = 9.dp, vertical = 6.dp),
    ) {
        Text(label.uppercase(), color = Color.White.copy(alpha = 0.52f), fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
        Text(value, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun formatMmSs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(totalSec / 60L, totalSec % 60L)
}
