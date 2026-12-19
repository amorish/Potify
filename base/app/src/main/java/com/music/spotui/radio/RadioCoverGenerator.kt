package com.music.spotui.radio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import com.music.spotui.data.preferences.AppFontPref
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Off-main-thread deterministic Android Canvas generator for context-rich radio station covers.
 * Caches rendered `512×512` (full detail) and `128×128` (compact thumbnail) bitmaps in memory
 * and disk (`cacheDir/radio_covers`) keyed by station UUID, metadata hash, override, and font style.
 */
object RadioCoverGenerator {
    private const val STYLE_VERSION = 1
    const val FULL_SIZE_PX = 512
    const val COMPACT_SIZE_PX = 128

    private val memoryCache = object : LruCache<String, Bitmap>(48) {}

    private fun cacheDir(context: Context): File =
        File(context.cacheDir, "radio_covers").apply { if (!exists()) mkdirs() }

    fun cacheKey(station: RadioStation, compact: Boolean): String {
        val pal = RadioCoverPrefs.paletteOverride(station.stationUuid).orEmpty()
        val seedOff = RadioCoverPrefs.motifSeedOffset(station.stationUuid)
        val sysFont = if (AppFontPref.system) "sys" else "app"
        val raw = "v$STYLE_VERSION|${station.stationUuid}|${station.name}|${station.tags.joinToString(",")}|${station.countryCode}|$pal|$seedOff|$sysFont|${if (compact) "s" else "l"}"
        return "rc_${RadioCoverMetadataParser.deterministicHash(raw).toString(16)}_${if (compact) "s" else "l"}"
    }

    fun cachedFileIfExists(context: Context, station: RadioStation, compact: Boolean = false): File? {
        val key = cacheKey(station, compact)
        val file = File(cacheDir(context), "$key.png")
        return file.takeIf { it.isFile && it.length() > 0L }
    }

    fun getOrRenderFile(context: Context, station: RadioStation, compact: Boolean = false): File {
        val key = cacheKey(station, compact)
        val file = File(cacheDir(context), "$key.png")
        if (file.isFile && file.length() > 0L) return file
        val bmp = getOrRenderBitmap(context, station, compact)
        runCatching {
            FileOutputStream(file).use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        }
        return file
    }

    suspend fun getOrRenderUriAsync(context: Context, station: RadioStation, compact: Boolean = false): Uri =
        withContext(Dispatchers.IO) {
            RadioCoverPrefs.localImageOverride(station.stationUuid)?.let { return@withContext Uri.parse(it) }
            Uri.fromFile(getOrRenderFile(context, station, compact))
        }

    fun getOrRenderBitmap(context: Context, station: RadioStation, compact: Boolean = false): Bitmap {
        val key = cacheKey(station, compact)
        memoryCache.get(key)?.let { if (!it.isRecycled) return it }
        val file = File(cacheDir(context), "$key.png")
        if (file.isFile && file.length() > 0L) {
            android.graphics.BitmapFactory.decodeFile(file.absolutePath)?.let { decoded ->
                memoryCache.put(key, decoded)
                return decoded
            }
        }
        val meta = RadioCoverMetadataParser.parse(
            station = station,
            paletteOverrideId = RadioCoverPrefs.paletteOverride(station.stationUuid),
            motifSeedOffset = RadioCoverPrefs.motifSeedOffset(station.stationUuid),
        )
        val size = if (compact) COMPACT_SIZE_PX else FULL_SIZE_PX
        val bmp = render(meta, sizePx = size, compact = compact, useSystemFont = AppFontPref.system)
        memoryCache.put(key, bmp)
        return bmp
    }

    /**
     * Renders a square radio cover into an ARGB_8888 Bitmap.
     * - [compact] (`<= 64 dp` rows/mini-player): gradient + subtle motif + centered monogram/freq only.
     * - full (`512×512`): subtle motif + top-left frequency pill + bold monogram + wrapped station name + `COUNTRY • GENRE`.
     */
    fun render(
        meta: RadioCoverMetadataParser.ParsedCoverMeta,
        sizePx: Int = FULL_SIZE_PX,
        compact: Boolean = false,
        useSystemFont: Boolean = false,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val w = sizePx.toFloat()
        val h = sizePx.toFloat()

        // 1. Muted Tidal-friendly two-stop gradient background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w, h,
                meta.palette.startArgb.toInt(),
                meta.palette.endArgb.toInt(),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // 2. Subtle geometric vector motif (thin lines at ~10–14% opacity)
        drawMotif(canvas, w, h, meta.motif, meta.palette.accentArgb.toInt())

        // 3. Soft vignette border for crisp separation on dark matte surfaces
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (w * 0.008f).coerceAtLeast(1f)
            color = Color.argb(34, 255, 255, 255)
        }
        val inset = rimPaint.strokeWidth / 2f
        canvas.drawRect(inset, inset, w - inset, h - inset, rimPaint)

        val boldFace = if (useSystemFont) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        else Typeface.create("sans-serif", Typeface.BOLD)
        val medFace = if (useSystemFont) Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        else Typeface.create("sans-serif-medium", Typeface.NORMAL)

        if (compact) {
            val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(245, 248, 248, 250)
                typeface = boldFace
                textAlign = Paint.Align.CENTER
                textSize = if (meta.monogram.length >= 4) w * 0.25f else w * 0.34f
            }
            val fm = monoPaint.fontMetrics
            val baselineY = h * (if (meta.frequencyBadge != null) 0.48f else 0.52f) - (fm.ascent + fm.descent) / 2f
            canvas.drawText(meta.monogram, w / 2f, baselineY, monoPaint)

            meta.frequencyBadge?.let { badge ->
                val fPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = meta.palette.accentArgb.toInt()
                    typeface = medFace
                    textAlign = Paint.Align.CENTER
                    textSize = w * 0.135f
                }
                canvas.drawText(badge, w / 2f, h * 0.78f, fPaint)
            }
            return bitmap
        }

        val pad = w * 0.075f
        val accentInt = meta.palette.accentArgb.toInt()

        // Top-left frequency/channel pill
        meta.frequencyBadge?.let { freq ->
            val pillText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentInt
                typeface = boldFace
                textSize = w * 0.048f
            }
            val tw = pillText.measureText(freq)
            val ph = w * 0.088f
            val rect = RectF(pad, pad, pad + tw + w * 0.056f, pad + ph)
            val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(46, 0, 0, 0)
            }
            val pillBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = w * 0.004f
                color = Color.argb(95, Color.red(accentInt), Color.green(accentInt), Color.blue(accentInt))
            }
            canvas.drawRoundRect(rect, ph / 2f, ph / 2f, pillBg)
            canvas.drawRoundRect(rect, ph / 2f, ph / 2f, pillBorder)
            val fm = pillText.fontMetrics
            canvas.drawText(freq, rect.left + w * 0.028f, rect.centerY() - (fm.ascent + fm.descent) / 2f, pillText)
        }

        // Centered bold call sign / monogram
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(245, 250, 250, 252)
            typeface = boldFace
            textAlign = Paint.Align.LEFT
            textSize = if (meta.monogram.length >= 4) w * 0.21f else w * 0.255f
            letterSpacing = -0.02f
        }
        canvas.drawText(meta.monogram, pad, h * 0.50f, monoPaint)

        // Subtle accent divider bar
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentInt }
        canvas.drawRoundRect(RectF(pad, h * 0.555f, pad + w * 0.14f, h * 0.568f), 6f, 6f, barPaint)

        // Wrapped station name (max 2 lines)
        val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(238, 245, 245, 248)
            typeface = boldFace
            textSize = w * 0.068f
        }
        val maxTextWidth = (w - pad * 2f).toInt()
        val layout = StaticLayout.Builder.obtain(
            meta.displayName,
            0,
            meta.displayName.length,
            namePaint,
            maxTextWidth,
        )
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(2)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .setIncludePad(false)
            .build()
        canvas.save()
        canvas.translate(pad, h * 0.61f)
        layout.draw(canvas)
        canvas.restore()

        // Bottom context line: COUNTRY • GENRE
        if (meta.subtitleLine.isNotBlank()) {
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(190, 232, 234, 240)
                typeface = medFace
                textSize = w * 0.041f
                letterSpacing = 0.07f
            }
            val clipped = if (subPaint.measureText(meta.subtitleLine) > maxTextWidth) {
                meta.subtitleLine.take(26) + "…"
            } else {
                meta.subtitleLine
            }
            canvas.drawText(clipped, pad, h - pad, subPaint)
        }
        return bitmap
    }

    private fun drawMotif(
        canvas: Canvas,
        w: Float,
        h: Float,
        motif: RadioCoverMetadataParser.Motif,
        accentArgb: Int,
    ) {
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (w * 0.006f).coerceAtLeast(1.2f)
            color = Color.argb(30, Color.red(accentArgb), Color.green(accentArgb), Color.blue(accentArgb))
        }
        val softFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(24, Color.red(accentArgb), Color.green(accentArgb), Color.blue(accentArgb))
        }
        when (motif) {
            RadioCoverMetadataParser.Motif.DIAGONAL_VINYL -> {
                for (i in 0..5) {
                    val r = w * (0.28f + i * 0.10f)
                    canvas.drawCircle(w * 0.96f, h * 0.14f, r, stroke)
                }
                for (i in -1..4) {
                    val offset = i * w * 0.19f
                    canvas.drawLine(offset, h, offset + w * 0.48f, 0f, stroke)
                }
            }
            RadioCoverMetadataParser.Motif.CURVED_RINGS -> {
                for (i in 0..4) {
                    val r = w * (0.22f + i * 0.12f)
                    canvas.drawCircle(w * 0.85f, h * 0.82f, r, stroke)
                }
            }
            RadioCoverMetadataParser.Motif.EQUALIZER_BARS -> {
                val count = 10
                val bw = w * 0.042f
                val gap = w * 0.032f
                val startX = w - (count * (bw + gap)) - w * 0.04f
                val heights = floatArrayOf(0.28f, 0.50f, 0.34f, 0.66f, 0.44f, 0.72f, 0.38f, 0.56f, 0.30f, 0.42f)
                for (i in 0 until count) {
                    val x = startX + i * (bw + gap)
                    val top = h * (0.94f - heights[i] * 0.65f)
                    canvas.drawRoundRect(RectF(x, top, x + bw, h * 0.96f), bw / 2f, bw / 2f, softFill)
                }
            }
            RadioCoverMetadataParser.Motif.CONCENTRIC_RIPPLES -> {
                val cx = w * 0.82f
                val cy = h * 0.24f
                for (i in 1..6) {
                    canvas.drawCircle(cx, cy, w * i * 0.13f, stroke)
                }
            }
            RadioCoverMetadataParser.Motif.BROADCAST_ARCS -> {
                val cx = w * 0.90f
                val cy = h * 0.22f
                for (i in 1..5) {
                    val r = w * i * 0.12f
                    canvas.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), 120f, 120f, false, stroke)
                }
            }
            RadioCoverMetadataParser.Motif.HORIZON_ARC -> {
                val r = w * 0.95f
                for (i in 0..3) {
                    val dy = i * w * 0.075f
                    canvas.drawArc(RectF(w * 0.5f - r, h * 0.58f + dy, w * 0.5f + r, h * 0.58f + r * 2f + dy), 205f, 130f, false, stroke)
                }
            }
            RadioCoverMetadataParser.Motif.RADIAL_RAYS -> {
                val cx = w * 0.85f
                val cy = h * 0.15f
                val maxR = min(w, h) * 1.1f
                for (deg in 105..245 step 14) {
                    val rad = Math.toRadians(deg.toDouble())
                    canvas.drawLine(cx, cy, cx + (cos(rad) * maxR).toFloat(), cy + (sin(rad) * maxR).toFloat(), stroke)
                }
            }
            RadioCoverMetadataParser.Motif.HASH_DEFAULT -> {
                for (i in 1..5) {
                    canvas.drawCircle(w * 0.78f, h * 0.22f, w * i * 0.14f, stroke)
                }
            }
        }
    }
}
