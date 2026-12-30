package com.music.spotui.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import app.myspoti.engine.R
import com.bumptech.glide.Glide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Renders 1080px share cards ("Song" story card and "Lyrics" quote card) matching the
 * redesigned Spotify-style share sheet, writes to `cache/shared/`, and opens Android's share sheet.
 */
object ShareCard {
    private const val W = 1080
    private const val H_STORY = 1920
    private const val H_LYRICS = 1350

    suspend fun share(
        context: Context,
        title: String,
        artist: String,
        coverUri: String,
        chooserTitle: String,
        shareText: String? = null,
    ) {
        shareSongCard(
            context = context,
            title = title,
            artist = artist,
            coverUri = coverUri,
            bgMode = 0,
            primaryArgb = Color.rgb(42, 42, 42),
            vibrantArgb = Color.rgb(184, 34, 98),
            customPhotoUri = null,
            chooserTitle = chooserTitle,
            shareText = shareText,
        )
    }

    suspend fun shareSongCard(
        context: Context,
        title: String,
        artist: String,
        coverUri: String,
        bgMode: Int,
        primaryArgb: Int,
        vibrantArgb: Int,
        customPhotoUri: Uri?,
        chooserTitle: String,
        shareText: String? = null,
    ) {
        val file = withContext(Dispatchers.IO) {
            runCatching {
                val cover = loadCover(context, coverUri)
                val customPhoto = if (bgMode == 3 && customPhotoUri != null) loadLocalUri(context, customPhotoUri) else null
                val card = renderSong(context, title, artist, cover, bgMode, primaryArgb, vibrantArgb, customPhoto)
                writeSharedPng(context, card, "potify_song_card.png")
            }.getOrNull()
        }
        if (file != null) {
            dispatchSharePng(context, file, chooserTitle, shareText)
        } else if (!shareText.isNullOrBlank()) {
            withContext(Dispatchers.Main) {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText)
                val chooser = Intent.createChooser(send, chooserTitle).apply {
                    if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }
        }
    }

    suspend fun shareLyricsCard(
        context: Context,
        title: String,
        artist: String,
        coverUri: String,
        lines: List<String>,
        topArgb: Int,
        bottomArgb: Int,
        chooserTitle: String,
    ) {
        val cleanLines = lines.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanLines.isEmpty()) return
        val file = withContext(Dispatchers.IO) {
            runCatching {
                val cover = loadCover(context, coverUri)
                val card = renderLyrics(context, title, artist, cover, cleanLines, topArgb, bottomArgb)
                writeSharedPng(context, card, "potify_lyrics_card.png")
            }.getOrNull()
        } ?: return
        dispatchSharePng(context, file, chooserTitle)
    }

    private fun writeSharedPng(context: Context, bmp: Bitmap, filename: String): File {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        return File(dir, filename).also { f ->
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private suspend fun dispatchSharePng(context: Context, file: File, chooserTitle: String, shareText: String? = null) = withContext(Dispatchers.Main) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            if (!shareText.isNullOrBlank()) putExtra(Intent.EXTRA_TEXT, shareText)
            clipData = android.content.ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, chooserTitle).apply {
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun loadCover(context: Context, uri: String): Bitmap? {
        if (uri.isBlank()) return null
        val bmp = if (uri.startsWith("android.resource://")) {
            val resName = uri.substringAfterLast('/')
            val resId = context.resources.getIdentifier(resName, "drawable", context.packageName)
            if (resId != 0) ContextCompat.getDrawable(context, resId)?.let { d ->
                Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888).also { out ->
                    val canvas = Canvas(out)
                    d.setBounds(0, 0, canvas.width, canvas.height)
                    d.draw(canvas)
                }
            } else null
        } else {
            runCatching {
                Glide.with(context.applicationContext)
                    .asBitmap()
                    .load(app.myspoti.host.android.Covers.large(uri))
                    .submit(1000, 1000)
                    .get()
            }.getOrNull()
        } ?: return null
        return if (bmp.config == Bitmap.Config.HARDWARE) bmp.copy(Bitmap.Config.ARGB_8888, false) else bmp
    }

    private fun loadLocalUri(context: Context, uri: Uri): Bitmap? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream)
        }
    }.getOrNull()

    private fun renderSong(
        context: Context,
        title: String,
        artist: String,
        cover: Bitmap?,
        bgMode: Int,
        primaryArgb: Int,
        vibrantArgb: Int,
        customPhoto: Bitmap?,
    ): Bitmap {
        val out = Bitmap.createBitmap(W, H_STORY, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        when (bgMode) {
            1 -> c.drawColor(vibrantArgb)
            2 -> {
                paint.shader = LinearGradient(
                    0f, 0f, 0f, H_STORY.toFloat(),
                    intArrayOf(primaryArgb, darkenColor(primaryArgb, 0.35f), Color.rgb(16, 16, 18)),
                    null,
                    Shader.TileMode.CLAMP,
                )
                c.drawRect(0f, 0f, W.toFloat(), H_STORY.toFloat(), paint)
                paint.shader = null
            }
            3 if customPhoto != null -> {
                drawCenterCrop(c, customPhoto, W, H_STORY, paint)
                paint.color = Color.argb(65, 0, 0, 0)
                c.drawRect(0f, 0f, W.toFloat(), H_STORY.toFloat(), paint)
            }
            else -> {
                c.drawColor(Color.rgb(18, 18, 18))
                if (cover != null) {
                    val tiny = Bitmap.createScaledBitmap(cover, 18, 18, true)
                    c.drawBitmap(tiny, null, RectF(-180f, -180f, W + 180f, H_STORY + 180f), paint)
                }
                paint.shader = LinearGradient(
                    0f, 0f, 0f, H_STORY.toFloat(),
                    intArrayOf(Color.argb(80, 0, 0, 0), Color.argb(135, 0, 0, 0), Color.argb(190, 0, 0, 0)),
                    null,
                    Shader.TileMode.CLAMP,
                )
                c.drawRect(0f, 0f, W.toFloat(), H_STORY.toFloat(), paint)
                paint.shader = null
            }
        }

        // Centered translucent floating card (Image 5 layout).
        val cardW = 820f
        val pad = 54f
        val artSide = cardW - pad * 2f
        val left = (W - cardW) / 2f

        val textW = artSide.toInt()
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 48f
            typeface = appTypeface(context, 700)
        }
        val titleLayout = StaticLayout.Builder.obtain(title, 0, title.length, titlePaint, textW)
            .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).build()

        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(184, 184, 184)
            textSize = 36f
            typeface = appTypeface(context, 400)
        }
        val artistLayout = StaticLayout.Builder.obtain(artist, 0, artist.length, artistPaint, textW)
            .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).build()

        val cardH = pad + artSide + 42f + titleLayout.height + 16f + artistLayout.height + 44f + 46f + pad
        val top = (H_STORY - cardH) / 2f
        val cardRect = RectF(left, top, left + cardW, top + cardH)

        paint.color = Color.argb(224, 24, 24, 24)
        c.drawRoundRect(cardRect, 40f, 40f, paint)

        val artBox = RectF(left + pad, top + pad, left + pad + artSide, top + pad + artSide)
        drawRoundedBitmap(c, cover, artBox, 22f, paint)

        var y = artBox.bottom + 42f
        c.save(); c.translate(left + pad, y); titleLayout.draw(c); c.restore()
        y += titleLayout.height + 16f
        c.save(); c.translate(left + pad, y); artistLayout.draw(c); c.restore()
        y += artistLayout.height + 44f

        drawPotifyWordmark(context, c, left + pad, y, 44f)
        return out
    }

    private fun renderLyrics(
        context: Context,
        title: String,
        artist: String,
        cover: Bitmap?,
        lines: List<String>,
        topArgb: Int,
        bottomArgb: Int,
    ): Bitmap {
        val out = Bitmap.createBitmap(W, H_LYRICS, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        paint.shader = LinearGradient(
            0f, 0f, 0f, H_LYRICS.toFloat(),
            intArrayOf(topArgb, bottomArgb),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRect(0f, 0f, W.toFloat(), H_LYRICS.toFloat(), paint)
        paint.shader = null

        val pad = 80f
        val artSide = 128f
        val artBox = RectF(pad, pad, pad + artSide, pad + artSide)
        drawRoundedBitmap(c, cover, artBox, 18f, paint)

        val metaX = pad + artSide + 34f
        val metaW = (W - metaX - pad).toInt()
        val headTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 38f
            typeface = appTypeface(context, 700)
        }
        val headTitleLayout = StaticLayout.Builder.obtain(title, 0, title.length, headTitlePaint, metaW)
            .setMaxLines(1).setEllipsize(TextUtils.TruncateAt.END).build()
        val headSub = context.getString(R.string.share_tab_song) + " • " + artist
        val headSubPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(210, 255, 255, 255)
            textSize = 32f
            typeface = appTypeface(context, 400)
        }
        val headSubLayout = StaticLayout.Builder.obtain(headSub, 0, headSub.length, headSubPaint, metaW)
            .setMaxLines(1).setEllipsize(TextUtils.TruncateAt.END).build()

        val headBlockH = headTitleLayout.height + 10f + headSubLayout.height
        val headY = pad + (artSide - headBlockH) / 2f
        c.save(); c.translate(metaX, headY); headTitleLayout.draw(c); c.restore()
        c.save(); c.translate(metaX, headY + headTitleLayout.height + 10f); headSubLayout.draw(c); c.restore()

        val joined = lines.joinToString("\n")
        val availTop = artBox.bottom + 72f
        val availBottom = H_LYRICS - pad - 60f
        val maxTextH = (availBottom - availTop) * 0.88f
        var lyricSize = when {
            lines.size == 1 && joined.length <= 45 -> 112f
            lines.size <= 2 && joined.length <= 70 -> 96f
            lines.size <= 3 && joined.length <= 105 -> 84f
            lines.size <= 4 && joined.length <= 145 -> 74f
            lines.size <= 6 && joined.length <= 210 -> 64f
            else -> 56f
        }
        val lyricPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = lyricSize
            typeface = appTypeface(context, 700)
        }
        val textW = (W - pad * 2).toInt()
        var lyricLayout = StaticLayout.Builder.obtain(joined, 0, joined.length, lyricPaint, textW)
            .setLineSpacing(12f, 1.08f)
            .build()
        while (lyricLayout.height > maxTextH && lyricSize > 38f) {
            lyricSize -= 4f
            lyricPaint.textSize = lyricSize
            lyricLayout = StaticLayout.Builder.obtain(joined, 0, joined.length, lyricPaint, textW)
                .setLineSpacing(10f, 1.06f)
                .build()
        }

        val lyricY = (availTop + ((availBottom - availTop - lyricLayout.height) / 2f)).coerceAtLeast(availTop)
        c.save(); c.translate(pad, lyricY); lyricLayout.draw(c); c.restore()

        drawPotifyWordmark(context, c, pad, H_LYRICS - pad - 48f, 48f)
        return out
    }

    private fun drawRoundedBitmap(c: Canvas, bmp: Bitmap?, box: RectF, radius: Float, paint: Paint) {
        if (bmp != null) {
            val layer = c.saveLayer(box, null)
            paint.color = Color.BLACK
            c.drawRoundRect(box, radius, radius, paint)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            c.drawBitmap(bmp, null, box, paint)
            paint.xfermode = null
            c.restoreToCount(layer)
        } else {
            paint.color = Color.rgb(42, 42, 42)
            c.drawRoundRect(box, radius, radius, paint)
        }
    }

    private fun drawCenterCrop(c: Canvas, src: Bitmap, dstW: Int, dstH: Int, paint: Paint) {
        val srcRatio = src.width.toFloat() / src.height.coerceAtLeast(1)
        val dstRatio = dstW.toFloat() / dstH
        val srcRect = if (srcRatio > dstRatio) {
            val w = (src.height * dstRatio).toInt()
            val x = (src.width - w) / 2
            Rect(x, 0, x + w, src.height)
        } else {
            val h = (src.width / dstRatio).toInt()
            val y = (src.height - h) / 2
            Rect(0, y, src.width, y + h)
        }
        c.drawBitmap(src, srcRect, RectF(0f, 0f, dstW.toFloat(), dstH.toFloat()), paint)
    }

    private fun drawPotifyWordmark(context: Context, c: Canvas, x: Float, y: Float, heightPx: Float) {
        val iconSize = heightPx.toInt()
        ContextCompat.getDrawable(context, R.drawable.ic_potify_widget_logo)?.mutate()?.let { d ->
            d.setBounds(x.toInt(), y.toInt(), x.toInt() + iconSize, y.toInt() + iconSize)
            d.colorFilter = PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
            d.draw(c)
        }
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = heightPx * 0.78f
            typeface = appTypeface(context, 700)
        }
        val fm = textPaint.fontMetrics
        val baseline = y + heightPx / 2f - (fm.ascent + fm.descent) / 2f
        c.drawText("Potify", x + heightPx + 14f, baseline, textPaint)
    }

    private fun darkenColor(argb: Int, factor: Float): Int {
        val r = (Color.red(argb) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(argb) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(argb) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }
}
