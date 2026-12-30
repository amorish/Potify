package com.music.spotui.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.music.spotui.data.DataSaver
import com.music.spotui.data.preferences.ArtistLogoPref

/**
 * Displays a transparent artist logo (Apple Music `musicContentColorLogoTrimmed` first, then
 * signature fallback if present) in place of plain text when [ArtistLogoPref.on] is enabled.
 * Falls back seamlessly to [fallbackText] when disabled, under Data Saver, missing, or on load failure.
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun ArtistNameOrLogo(
    name: String,
    logoUrl: String?,
    logoAspect: Float = 3.5f,
    tintWhite: Boolean = false,
    maxHeight: Dp = 56.dp,
    maxWidth: Dp = 260.dp,
    modifier: Modifier = Modifier,
    fallbackText: @Composable () -> Unit,
) {
    val activeUrl = logoUrl?.takeIf { ArtistLogoPref.on && !DataSaver.active && it.isNotBlank() }
    if (activeUrl == null) {
        fallbackText()
        return
    }
    var failed by remember(activeUrl) { mutableStateOf(false) }
    var loaded by remember(activeUrl) { mutableStateOf(false) }
    if (failed) {
        fallbackText()
        return
    }
    // Keep wide wordmarks balanced so they never dominate vertically or clip horizontally.
    val height = if (logoAspect >= 3.2f) (maxHeight * 0.90f).coerceAtLeast(36.dp) else maxHeight
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier,
    ) {
        if (!loaded) fallbackText()
        GlideImage(
            model = activeUrl,
            contentDescription = name,
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            colorFilter = if (tintWhite) ColorFilter.tint(Color.White) else null,
            modifier = Modifier
                .widthIn(max = maxWidth)
                .height(height),
        ) { req ->
            req.listener(object : RequestListener<android.graphics.drawable.Drawable> {
                override fun onLoadFailed(
                    e: GlideException?,
                    model: Any?,
                    target: Target<android.graphics.drawable.Drawable>,
                    isFirstResource: Boolean,
                ): Boolean {
                    failed = true
                    return true
                }

                override fun onResourceReady(
                    resource: android.graphics.drawable.Drawable,
                    model: Any,
                    target: Target<android.graphics.drawable.Drawable>?,
                    dataSource: DataSource,
                    isFirstResource: Boolean,
                ): Boolean {
                    loaded = true
                    return false
                }
            })
        }
    }
}
