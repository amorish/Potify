package com.music.spotui.radio.ui

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import com.bumptech.glide.Glide
import com.music.spotui.radio.RadioCoverGenerator
import com.music.spotui.radio.RadioCoverMetadataParser
import com.music.spotui.radio.RadioCoverPrefs
import com.music.spotui.radio.RadioStation
import com.music.spotui.ui.components.LookSheet
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppBorder
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppOnAccent
import com.music.spotui.ui.theme.AppSurface
import com.music.spotui.ui.theme.AppSurfaceElevated
import com.music.spotui.ui.theme.AppText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Displays a radio station cover with automatic fallback to a deterministic context-generated
 * bitmap when the favicon is missing, invalid, fails to load, or is smaller than 64×64 px.
 * Always honors user overrides (`localImageOverride`, `paletteOverride`, `motifSeedOffset`).
 */
@Composable
fun RadioStationCover(
    station: RadioStation,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val version = RadioCoverPrefs.overrideVersion
    val autoGen = RadioCoverPrefs.autoGenerate
    val localOverride = remember(station.stationUuid, version) {
        RadioCoverPrefs.localImageOverride(station.stationUuid)
    }

    var resolvedBitmap by remember(station.stationUuid, station.favicon, localOverride, version, compact, autoGen) {
        mutableStateOf<Bitmap?>(null)
    }

    LaunchedEffect(station.stationUuid, station.favicon, localOverride, version, compact, autoGen) {
        val bmp = withContext(Dispatchers.IO) {
            // 1. User local image override wins immediately.
            if (!localOverride.isNullOrBlank()) {
                runCatching {
                    Glide.with(context).asBitmap().load(Uri.parse(localOverride)).submit().get()
                }.getOrNull()?.let { return@withContext it }
            }
            // 2. Try station favicon when present and valid.
            val hasCandidateUrl = !RadioCoverMetadataParser.shouldUseGeneratedCover(
                favicon = station.favicon,
                autoGenerateEnabled = true,
            )
            if (hasCandidateUrl) {
                val fetched: Drawable? = runCatching {
                    Glide.with(context).asDrawable().load(station.favicon.trim()).submit().get()
                }.getOrNull()
                val rawBmp = (fetched as? BitmapDrawable)?.bitmap
                if (rawBmp != null &&
                    !RadioCoverMetadataParser.shouldUseGeneratedCover(
                        favicon = station.favicon,
                        widthPx = rawBmp.width,
                        heightPx = rawBmp.height,
                        loadFailed = false,
                        autoGenerateEnabled = autoGen,
                    )
                ) {
                    return@withContext rawBmp
                }
            }
            // 3. Fallback: deterministic context-generated bitmap (cached in memory + disk).
            if (autoGen) {
                RadioCoverGenerator.getOrRenderFile(context, station, compact = compact)
                RadioCoverGenerator.getOrRenderBitmap(context, station, compact = compact)
            } else {
                null
            }
        }
        resolvedBitmap = bmp
    }

    val bmp = resolvedBitmap
    if (bmp != null && !bmp.isRecycled) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = station.name,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        // Zero-frame placeholder matches station's deterministic palette so nothing flashes gray.
        val meta = remember(station.stationUuid, station.name, version) {
            RadioCoverMetadataParser.parse(
                station = station,
                paletteOverrideId = RadioCoverPrefs.paletteOverride(station.stationUuid),
                motifSeedOffset = RadioCoverPrefs.motifSeedOffset(station.stationUuid),
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier.background(
                Brush.linearGradient(listOf(Color(meta.palette.startArgb), Color(meta.palette.endArgb))),
            ),
        ) {
            Text(
                text = meta.monogram,
                color = Color.White.copy(alpha = 0.9f),
                fontSize = if (compact) 12.sp else 28.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

/** Per-station cover customization bottom sheet (palette preset, re-roll motif, local image, reset). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomizeRadioCoverSheet(
    station: RadioStation,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val version = RadioCoverPrefs.overrideVersion
    val activePalette = remember(station.stationUuid, version) {
        RadioCoverPrefs.paletteOverride(station.stationUuid)
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            RadioCoverPrefs.setLocalImageOverride(context, station.stationUuid, uri.toString())
        }
    }

    LookSheet(onDismissRequest = onDismiss, containerColor = AppSurface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                RadioStationCover(
                    station = station,
                    compact = false,
                    modifier = Modifier.size(72.dp).clip(RoundedCornerShape(10.dp)),
                )
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.aa_radio_cover_customize), color = AppText, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(station.name, color = AppMuted, fontSize = 13.sp, maxLines = 1)
                }
            }
            Text(stringResource(R.string.aa_radio_cover_palette), color = AppMuted, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            ) {
                RadioCoverMetadataParser.GenrePalette.entries.forEach { pal ->
                    val selected = activePalette == pal.id
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) AppSurfaceElevated else Color.Transparent)
                            .border(1.dp, if (selected) AppAccent else AppBorder, RoundedCornerShape(50))
                            .clickable {
                                RadioCoverPrefs.setLocalImageOverride(context, station.stationUuid, null)
                                RadioCoverPrefs.setPaletteOverride(context, station.stationUuid, pal.id)
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    ) {
                        Box(
                            Modifier
                                .size(14.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Brush.linearGradient(listOf(Color(pal.startArgb), Color(pal.endArgb)))),
                        )
                        Text(pal.displayName, color = AppText, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { RadioCoverPrefs.rerollMotif(context, station.stationUuid) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.aa_radio_cover_reroll), color = AppText, maxLines = 1)
                }
                OutlinedButton(
                    onClick = { pickImage.launch(arrayOf("image/*")) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.aa_radio_cover_pick_image), color = AppText, maxLines = 1)
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { RadioCoverPrefs.resetOverride(context, station.stationUuid) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.aa_radio_cover_reset), color = AppMuted)
                }
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = AppAccent, contentColor = AppOnAccent),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.aa_filter_done), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
