package com.music.spotui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import app.myspoti.engine.R
import com.music.spotui.data.api.Api
import com.music.spotui.data.api.ScreenCache
import com.music.spotui.data.entity.HomeItem
import com.music.spotui.data.entity.providerUri
import com.music.spotui.di.SongPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Spotify-style responsive Home screen widget supporting 7 adaptable sizes:
 * 1) 2x1 tiny (cover, title/artist, logo)
 * 2) 3x1 small (cover, title/artist, play, logo)
 * 3) 4x1 strip (cover, title/artist, prev/play/next, logo)
 * 4) 2x2 square (large cover, logo, title/artist below)
 * 5) 3x2 compact card (cover, title/artist, play/next, logo + 3 quick shortcuts)
 * 6) 4x2 expanded card (cover, title/artist, prev/play/next, logo + 4 quick shortcuts)
 * 7) 4x3 full card (cover, title/artist, prev/play/next, logo + 2x4 labeled shortcuts)
 */
class NowPlayingWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        syncFromPlayerState()
        loadShortcutsAsync(context.applicationContext)
        render(context.applicationContext, manager, ids)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        syncFromPlayerState()
        render(context.applicationContext, appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_PREVIOUS -> SongPlayer.previous()
            ACTION_TOGGLE -> if (SongPlayer.isPlaying()) SongPlayer.pause(by = "widget") else SongPlayer.play(by = "widget")
            ACTION_NEXT -> SongPlayer.next()
            else -> super.onReceive(context, intent)
        }
    }

    companion object {
        private const val ACTION_PREVIOUS = "app.myspoti.widget.PREVIOUS"
        private const val ACTION_TOGGLE = "app.myspoti.widget.TOGGLE"
        private const val ACTION_NEXT = "app.myspoti.widget.NEXT"
        const val EXTRA_WIDGET_URI = "app.myspoti.widget.ROUTE_URI"
        const val LIKED_SONGS_URI = "spotify:collection:tracks"

        private const val DEFAULT_BG_COLOR = 0xFF70706A.toInt()
        private const val MAX_SHORTCUTS = 8
        private const val COVER_PX = 120
        private const val TILE_PX = 96

        private data class Shown(val title: String, val artist: String, val coverUrl: String?, val playing: Boolean)
        private data class ShortcutItem(val uri: String, val title: String, val coverUrl: String, val isArtist: Boolean)

        @Volatile private var shown = Shown("", "", null, false)
        @Volatile private var cover: Bitmap? = null
        @Volatile private var coverColor: Int = DEFAULT_BG_COLOR
        @Volatile private var coverUrl: String? = null
        @Volatile private var coverFetchJob: Job? = null
        @Volatile private var shortcuts: List<ShortcutItem> = emptyList()
        @Volatile private var likedTileBitmap: Bitmap? = null
        @Volatile private var likedCoverLoaded = false
        @Volatile private var cachedPlayIcon: Pair<Int, Bitmap>? = null
        @Volatile private var cachedPauseIcon: Pair<Int, Bitmap>? = null
        private val tileBitmaps = ConcurrentHashMap<String, Bitmap>()
        private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val http by lazy { OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build() }

        private fun syncFromPlayerState() {
            val snap = SongPlayer.widgetSnapshot() ?: return
            shown = Shown(snap.title, snap.artist, snap.coverUrl, snap.playing)
        }

        /** The track on screen changed (or its play state): redraw the widgets, if any. */
        fun show(context: Context, title: String, artist: String, coverUrl: String?, playing: Boolean) {
            val next = Shown(title, artist, coverUrl, playing)
            if (next == shown) return
            shown = next
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, NowPlayingWidget::class.java))
            if (ids.isEmpty()) return
            if (coverUrl.isNullOrBlank()) {
                coverFetchJob?.cancel()
                cover = null
                this.coverUrl = null
                coverColor = DEFAULT_BG_COLOR
            }
            if (shortcuts.isEmpty()) loadShortcutsAsync(app)
            render(app, manager, ids)
            if (!coverUrl.isNullOrBlank() && coverUrl != this.coverUrl) {
                coverFetchJob?.cancel()
                coverFetchJob = io.launch {
                    delay(200L)
                    if (SongPlayer.fastSkipping.value || shown.coverUrl != coverUrl) return@launch
                    val raw = fetchBitmap(coverUrl) ?: return@launch
                    val rounded = roundSquareBitmap(raw, COVER_PX, 16f)
                    val extracted = extractCardTint(raw)
                    if (raw !== rounded) raw.recycle()
                    if (shown.coverUrl != coverUrl) {
                        rounded.recycle()
                        return@launch
                    }
                    cover = rounded
                    coverColor = extracted
                    this@Companion.coverUrl = coverUrl
                    render(app, manager, ids)
                }
            }
        }

        /** Updates cached recent playlist/album/artist tiles when Home or Library refreshes. */
        fun refreshShortcuts(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, NowPlayingWidget::class.java))
            if (ids.isEmpty()) return
            loadShortcutsAsync(app)
        }

        private fun bitmapCacheKey(item: ShortcutItem): String =
            if (item.isArtist) "circle:${item.coverUrl}" else "square:${item.coverUrl}"

        private fun loadShortcutsAsync(app: Context) {
            io.launch {
                if (!likedCoverLoaded) {
                    fetchBitmap(Api.HomeCache.LIKED_COVER)?.let { raw ->
                        likedTileBitmap = roundSquareBitmap(raw, TILE_PX, 14f)
                        likedCoverLoaded = true
                        raw.recycle()
                    }
                }
                val resolved = readShortcutItems(app)
                val allReady = (!resolved.any { it.uri == LIKED_SONGS_URI } || likedCoverLoaded) && resolved.all {
                    it.uri == LIKED_SONGS_URI || it.coverUrl.isBlank() || tileBitmaps.containsKey(bitmapCacheKey(it))
                }
                if (resolved == shortcuts && allReady) {
                    return@launch
                }
                shortcuts = resolved
                for (item in resolved) {
                    if (item.uri == LIKED_SONGS_URI || item.coverUrl.isBlank()) continue
                    val key = bitmapCacheKey(item)
                    if (!tileBitmaps.containsKey(key)) {
                        fetchBitmap(item.coverUrl)?.let { raw ->
                            tileBitmaps[key] = if (item.isArtist) {
                                circleBitmap(raw, TILE_PX)
                            } else {
                                roundSquareBitmap(raw, TILE_PX, 14f)
                            }
                            raw.recycle()
                        }
                    }
                }
                val manager = AppWidgetManager.getInstance(app)
                val ids = manager.getAppWidgetIds(ComponentName(app, NowPlayingWidget::class.java))
                if (ids.isNotEmpty()) render(app, manager, ids)
            }
        }

        private fun readShortcutItems(app: Context): List<ShortcutItem> {
            val out = ArrayList<ShortcutItem>(MAX_SHORTCUTS)
            val seen = HashSet<String>()
            val likedTitle = app.getString(R.string.collection_liked_songs_title)

            fun push(uri: String, title: String, coverUrl: String, isArtist: Boolean) {
                if (out.size >= MAX_SHORTCUTS || uri.isBlank()) return
                val isLiked = uri == LIKED_SONGS_URI ||
                    uri.endsWith(":liked-songs") ||
                    uri.endsWith(":collection")
                val normalizedUri = if (isLiked) LIKED_SONGS_URI else uri
                val validType = isLiked ||
                    normalizedUri.startsWith("spotify:playlist:") ||
                    normalizedUri.startsWith("spotify:album:") ||
                    normalizedUri.startsWith("spotify:artist:")
                if (!validType || (!isLiked && coverUrl.isBlank()) || !seen.add(normalizedUri)) return
                out += ShortcutItem(
                    uri = normalizedUri,
                    title = if (isLiked) likedTitle else title.ifBlank { likedTitle },
                    coverUrl = if (isLiked) "" else coverUrl,
                    isArtist = isArtist && !isLiked,
                )
            }

            fun pushHomeItem(item: HomeItem) {
                when (item) {
                    is HomeItem.Artist -> push(item.providerUri(), item.name, item.imageUrl, isArtist = true)
                    is HomeItem.Playlist -> push(item.providerUri(), item.name, item.imageUrl, isArtist = false)
                    is HomeItem.Album -> push(item.providerUri(), item.name, item.imageUrl, isArtist = false)
                    else -> Unit
                }
            }

            val home = Api.HomeCache.home ?: runCatching { ScreenCache.home.read() }.getOrNull()
            if (home != null) {
                val leadGrid = home.sections.takeWhile {
                    it.title.isBlank() && it.headerTitle.isBlank() && it.headerImageUrl.isBlank()
                }
                for (section in leadGrid) {
                    for (item in section.items) {
                        pushHomeItem(item)
                        if (out.size >= MAX_SHORTCUTS) break
                    }
                    if (out.size >= MAX_SHORTCUTS) break
                }
                if (out.size < MAX_SHORTCUTS) {
                    for (section in home.sections.drop(leadGrid.size)) {
                        for (item in section.items) {
                            pushHomeItem(item)
                            if (out.size >= MAX_SHORTCUTS) break
                        }
                        if (out.size >= MAX_SHORTCUTS) break
                    }
                }
            }
            if (out.size < MAX_SHORTCUTS) {
                val lib = Api.HomeCache.libraryRoot ?: runCatching { ScreenCache.libraryRoot.read() }.getOrNull().orEmpty()
                for (entry in lib) {
                    if (entry.isFolder) continue
                    val isArtist = entry.uri.startsWith("spotify:artist:")
                    val u = entry.uri.ifBlank {
                        when {
                            entry.isPlaylist -> "spotify:playlist:${entry.spotifyId}"
                            else -> "spotify:album:${entry.spotifyId}"
                        }
                    }
                    push(u, entry.name, entry.coverUri, isArtist = isArtist)
                    if (out.size >= MAX_SHORTCUTS) break
                }
            }
            if (LIKED_SONGS_URI !in seen) {
                val liked = ShortcutItem(LIKED_SONGS_URI, likedTitle, "", isArtist = false)
                return (listOf(liked) + out).take(MAX_SHORTCUTS)
            }
            return out
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            if (ids.isEmpty()) return
            if (Build.VERSION.SDK_INT >= 31) {
                val responsive = RemoteViews(
                    mapOf(
                        SizeF(110f, 56f) to buildViews(context, R.layout.widget_spotify_tiny, tileSlots = 0),
                        SizeF(210f, 56f) to buildViews(context, R.layout.widget_spotify_small, tileSlots = 0),
                        SizeF(295f, 56f) to buildViews(context, R.layout.widget_spotify_strip, tileSlots = 0),
                        SizeF(110f, 155f) to buildViews(context, R.layout.widget_spotify_square, tileSlots = 0),
                        SizeF(210f, 155f) to buildViews(context, R.layout.widget_spotify_compact_card, tileSlots = 3),
                        SizeF(295f, 155f) to buildViews(context, R.layout.widget_spotify_expanded, tileSlots = 4),
                        SizeF(295f, 275f) to buildViews(context, R.layout.widget_spotify_full, tileSlots = 8),
                    ),
                )
                manager.updateAppWidget(ids, responsive)
            } else {
                for (id in ids) {
                    val opts = manager.getAppWidgetOptions(id)
                    val minW = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 300)
                    val minH = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 116)
                    val (layout, slots) = when {
                        minH >= 260 && minW >= 295 -> R.layout.widget_spotify_full to 8
                        minH >= 150 && minW >= 295 -> R.layout.widget_spotify_expanded to 4
                        minH >= 150 && minW >= 210 -> R.layout.widget_spotify_compact_card to 3
                        minH >= 150 -> R.layout.widget_spotify_square to 0
                        minW >= 295 -> R.layout.widget_spotify_strip to 0
                        minW >= 210 -> R.layout.widget_spotify_small to 0
                        else -> R.layout.widget_spotify_tiny to 0
                    }
                    manager.updateAppWidget(id, buildViews(context, layout, slots))
                }
            }
        }

        private fun buildViews(context: Context, layoutId: Int, tileSlots: Int): RemoteViews {
            val s = shown
            val activeCover = cover.takeIf { coverUrl == s.coverUrl }
            val bgTint = if (activeCover != null) coverColor else DEFAULT_BG_COLOR
            val drawerTint = ColorUtils.blendARGB(bgTint, 0xFF000000.toInt(), 0.16f)
            val iconTint = ColorUtils.blendARGB(bgTint, 0xFF000000.toInt(), 0.38f)

            val hasPlay = layoutId == R.layout.widget_spotify_small ||
                layoutId == R.layout.widget_spotify_strip ||
                layoutId == R.layout.widget_spotify_compact_card ||
                layoutId == R.layout.widget_spotify_expanded ||
                layoutId == R.layout.widget_spotify_full
            val hasPrev = layoutId == R.layout.widget_spotify_strip ||
                layoutId == R.layout.widget_spotify_expanded ||
                layoutId == R.layout.widget_spotify_full
            val hasNext = layoutId == R.layout.widget_spotify_strip ||
                layoutId == R.layout.widget_spotify_compact_card ||
                layoutId == R.layout.widget_spotify_expanded ||
                layoutId == R.layout.widget_spotify_full

            return RemoteViews(context.packageName, layoutId).apply {
                setInt(R.id.widget_bg, "setColorFilter", bgTint)
                if (tileSlots > 0) {
                    setInt(R.id.widget_drawer_bg, "setColorFilter", drawerTint)
                }
                setTextViewText(R.id.widget_title, s.title.ifBlank { context.getString(R.string.app_name) })
                setTextViewText(R.id.widget_artist, s.artist.ifBlank { context.getString(R.string.brand_name) })

                if (activeCover != null) {
                    setImageViewBitmap(R.id.widget_cover, activeCover)
                } else {
                    setImageViewResource(R.id.widget_cover, R.drawable.widget_cover_default)
                }

                if (hasPlay) {
                    setImageViewBitmap(R.id.widget_play, playPauseBitmap(s.playing, iconTint))
                    setOnClickPendingIntent(R.id.widget_play, action(context, ACTION_TOGGLE, 2))
                }
                if (hasPrev) {
                    setOnClickPendingIntent(R.id.widget_previous, action(context, ACTION_PREVIOUS, 1))
                }
                if (hasNext) {
                    setOnClickPendingIntent(R.id.widget_next, action(context, ACTION_NEXT, 3))
                }

                val openApp = context.packageManager.getLaunchIntentForPackage(context.packageName)
                    ?: Intent(Intent.ACTION_MAIN).setClassName(context, "app.myspoti.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val launchPi = PendingIntent.getActivity(
                    context, 4, openApp, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                setOnClickPendingIntent(R.id.widget_root, launchPi)
                setOnClickPendingIntent(R.id.widget_logo, launchPi)

                if (tileSlots > 0) {
                    val slots = listOf(
                        Triple(R.id.widget_tile_1, R.id.widget_tile_img_1, R.id.widget_tile_label_1),
                        Triple(R.id.widget_tile_2, R.id.widget_tile_img_2, R.id.widget_tile_label_2),
                        Triple(R.id.widget_tile_3, R.id.widget_tile_img_3, R.id.widget_tile_label_3),
                        Triple(R.id.widget_tile_4, R.id.widget_tile_img_4, R.id.widget_tile_label_4),
                        Triple(R.id.widget_tile_5, R.id.widget_tile_img_5, R.id.widget_tile_label_5),
                        Triple(R.id.widget_tile_6, R.id.widget_tile_img_6, R.id.widget_tile_label_6),
                        Triple(R.id.widget_tile_7, R.id.widget_tile_img_7, R.id.widget_tile_label_7),
                        Triple(R.id.widget_tile_8, R.id.widget_tile_img_8, R.id.widget_tile_label_8),
                    ).take(tileSlots)
                    val list = shortcuts.ifEmpty {
                        listOf(ShortcutItem(LIKED_SONGS_URI, context.getString(R.string.collection_liked_songs_title), "", isArtist = false))
                    }
                    val hasLabels = layoutId == R.layout.widget_spotify_full
                    slots.forEachIndexed { idx, (tileId, imgId, labelId) ->
                        val item = list.getOrNull(idx)
                        if (item != null) {
                            setViewVisibility(tileId, View.VISIBLE)
                            when {
                                item.uri == LIKED_SONGS_URI -> setImageViewBitmap(imgId, likedBitmap(context))
                                tileBitmaps[bitmapCacheKey(item)] != null -> setImageViewBitmap(imgId, tileBitmaps[bitmapCacheKey(item)])
                                else -> setImageViewResource(imgId, R.drawable.widget_tile_placeholder)
                            }
                            if (hasLabels) setTextViewText(labelId, item.title)
                            setOnClickPendingIntent(tileId, routeIntent(context, item.uri, 10 + idx))
                        } else {
                            setViewVisibility(tileId, View.INVISIBLE)
                        }
                    }
                }
            }
        }

        private fun fetchBitmap(url: String): Bitmap? = runCatching {
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) null else BitmapFactory.decodeStream(r.body.byteStream())
                    ?.takeIf { it.width > 0 && it.height > 0 }
            }
        }.getOrNull()

        /**
         * Renders play/pause straight to an ARGB_8888 bitmap so RemoteViews never applies
         * setColorFilter(PorterDuff.SRC_ATOP) on a VectorDrawable (which renders a solid square
         * on several Android 15/16 launchers).
         */
        private fun playPauseBitmap(playing: Boolean, tint: Int): Bitmap {
            val cached = if (playing) cachedPauseIcon else cachedPlayIcon
            if (cached != null && cached.first == tint && !cached.second.isRecycled) return cached.second
            val size = 96
            val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = tint
                style = Paint.Style.FILL
            }
            val s = size / 24f
            if (playing) {
                canvas.drawRoundRect(6.2f * s, 5.2f * s, 10.2f * s, 18.8f * s, 1.1f * s, 1.1f * s, paint)
                canvas.drawRoundRect(13.8f * s, 5.2f * s, 17.8f * s, 18.8f * s, 1.1f * s, 1.1f * s, paint)
                cachedPauseIcon = tint to out
            } else {
                val path = Path().apply {
                    moveTo(7.4f * s, 4.8f * s)
                    lineTo(19.2f * s, 12.0f * s)
                    lineTo(7.4f * s, 19.2f * s)
                    close()
                }
                canvas.drawPath(path, paint)
                cachedPlayIcon = tint to out
            }
            return out
        }

        private fun likedBitmap(context: Context): Bitmap {
            if (likedCoverLoaded) likedTileBitmap?.let { return it }
            likedTileBitmap?.let { return it }
            val out = Bitmap.createBitmap(TILE_PX, TILE_PX, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val rect = RectF(0f, 0f, TILE_PX.toFloat(), TILE_PX.toFloat())
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, TILE_PX.toFloat(), TILE_PX.toFloat(),
                    intArrayOf(0xFF450AF5.toInt(), 0xFF7B6DF6.toInt(), 0xFFC4EFD9.toInt()),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRoundRect(rect, 14f, 14f, bgPaint)
            ContextCompat.getDrawable(context, app.myspoti.host.android.R.drawable.msp_ic_liked)?.let { heart ->
                val inset = (TILE_PX * 0.28f).toInt()
                heart.setBounds(inset, inset, TILE_PX - inset, TILE_PX - inset)
                heart.setTint(0xFFFFFFFF.toInt())
                heart.draw(canvas)
            }
            // Keep fallback temporary until the original Liked Songs cover finishes loading.
            return out
        }

        private fun roundSquareBitmap(src: Bitmap, sizePx: Int, radiusPx: Float): Bitmap {
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val side = minOf(src.width, src.height)
            val left = (src.width - side) / 2
            val top = (src.height - side) / 2
            val srcRect = Rect(left, top, left + side, top + side)
            val dstRect = RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat())
            val path = Path().apply {
                addRoundRect(dstRect, radiusPx, radiusPx, Path.Direction.CW)
            }
            canvas.clipPath(path)
            canvas.drawBitmap(src, srcRect, dstRect, paint)
            return out
        }

        private fun circleBitmap(src: Bitmap, sizePx: Int): Bitmap {
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val side = minOf(src.width, src.height)
            val left = (src.width - side) / 2
            val top = (src.height - side) / 2
            val srcRect = Rect(left, top, left + side, top + side)
            val dstRect = RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat())
            val path = Path().apply {
                addOval(dstRect, Path.Direction.CW)
            }
            canvas.clipPath(path)
            canvas.drawBitmap(src, srcRect, dstRect, paint)
            return out
        }

        private fun extractCardTint(src: Bitmap): Int {
            val scaled = if (src.width > 64 || src.height > 64) Bitmap.createScaledBitmap(src, 64, 64, true) else src
            return try {
                val p = Palette.from(scaled).generate()
                val rgb = p.mutedSwatch?.rgb
                    ?: p.dominantSwatch?.rgb
                    ?: p.darkMutedSwatch?.rgb
                    ?: p.vibrantSwatch?.rgb
                    ?: return DEFAULT_BG_COLOR
                val lum = ColorUtils.calculateLuminance(rgb)
                when {
                    lum < 0.08 -> ColorUtils.blendARGB(rgb, DEFAULT_BG_COLOR, 0.58f)
                    lum > 0.36 -> ColorUtils.blendARGB(rgb, 0xFF1F1F1D.toInt(), 0.30f)
                    else -> ColorUtils.blendARGB(rgb, 0xFF282826.toInt(), 0.14f)
                }
            } finally {
                if (scaled !== src) scaled.recycle()
            }
        }

        private fun action(context: Context, action: String, code: Int) = PendingIntent.getBroadcast(
            context, code, Intent(context, NowPlayingWidget::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private fun routeIntent(context: Context, uri: String, code: Int): PendingIntent {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("potify://widget/$code"))
                .setClassName(context, "app.myspoti.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_WIDGET_URI, uri)
            return PendingIntent.getActivity(
                context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}
