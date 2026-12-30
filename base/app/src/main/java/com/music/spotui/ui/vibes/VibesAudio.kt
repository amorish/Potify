package com.music.spotui.ui.vibes

import android.content.Context
import android.graphics.Matrix
import android.net.Uri
import android.util.Log
import android.view.TextureView
import android.view.View
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.music.spotui.di.SongPlayer
import com.music.spotui.video.MusicVideoController
import org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubeProgressiveDashManifestCreator

private const val VIBES_LOG_TAG = "Vibes"

/**
 * Applies a true undistorted CENTER_CROP matrix transform to a [TextureView] so Canvas (9:16),
 * Music Videos (16:9 / 4:3 / 9:16), and Animated Album Covers (1:1 / 3:4) all fill the device
 * screen edge-to-edge without letterboxing or stretching.
 */
internal fun applyCenterCropTransform(
    view: TextureView,
    videoWidth: Int,
    videoHeight: Int,
    pixelWidthHeightRatio: Float = 1f,
) {
    val vw = view.width.toFloat()
    val vh = view.height.toFloat()
    if (vw <= 0f || vh <= 0f || videoWidth <= 0 || videoHeight <= 0) return
    val ratio = if (pixelWidthHeightRatio > 0f && pixelWidthHeightRatio.isFinite()) pixelWidthHeightRatio else 1f
    val videoAspect = (videoWidth.toFloat() * ratio) / videoHeight.toFloat()
    val viewAspect = vw / vh
    val scaleX: Float
    val scaleY: Float
    if (videoAspect > viewAspect) {
        scaleX = videoAspect / viewAspect
        scaleY = 1f
    } else {
        scaleX = 1f
        scaleY = viewAspect / videoAspect
    }
    val matrix = Matrix()
    matrix.setScale(scaleX, scaleY, vw / 2f, vh / 2f)
    view.setTransform(matrix)
}

/** Fast-start, low-waste buffer profile so rapid swipes never download full tracks/videos. */
@OptIn(UnstableApi::class)
private fun buildVibesLoadControl(): DefaultLoadControl = DefaultLoadControl.Builder()
    .setBufferDurationsMs(
        /* minBufferMs = */ 2_500,
        /* maxBufferMs = */ 8_000,
        /* bufferForPlaybackMs = */ 350,
        /* bufferForPlaybackAfterRebufferMs = */ 800,
    )
    .setBackBuffer(2_000, false)
    .build()

/**
 * Isolated ExoPlayer driving Vibes' best-part audio snippets with smooth fade-in/out looping
 * (used in Canvas mode or as fallback when a track has no music video).
 * Completely separate from [SongPlayer] / [LocalPlayer] / ListenHistory so previews NEVER pollute Recents.
 */
@OptIn(UnstableApi::class)
class VibesPreviewPlayer(private val appContext: Context) {
    private var exo: ExoPlayer? = null
    private var currentTrackId: String? = null
    private var currentUrl: String? = null
    private var startOffsetMs = 0L
    private var requestedStartMs: Long? = null
    private var expectedDurationMs = 0L
    private var awaitingInitialSeek = false
    private var pendingSeekTargetMs = -1L
    private var snippetEndMs = VibesFeedLogic.SNIPPET_MS
    private var muted = false
    private var wantsPlay = false
    private var readyForProgress = false
    private var fullStream = false
    var onError: ((String) -> Unit)? = null
    var onStateChanged: ((trackId: String?, playing: Boolean, buffering: Boolean) -> Unit)? = null

    val isWantingPlay: Boolean get() = wantsPlay
    val activeTrackId: String? get() = currentTrackId
    val isFullStream: Boolean get() = fullStream
    val isReadyAndPlaying: Boolean get() = exo?.isPlaying == true && !awaitingInitialSeek && readyForProgress
    fun currentPositionMs(): Long = exo?.currentPosition?.coerceAtLeast(0L) ?: 0L
    fun currentElapsedSnippetMs(): Long = exo?.let { (it.currentPosition - startOffsetMs).coerceAtLeast(0L) } ?: 0L
    fun durationMs(): Long = exo?.duration?.takeIf { it > 0L } ?: 0L

    private fun ensure(): ExoPlayer = exo ?: ExoPlayer.Builder(appContext)
        .setLoadControl(buildVibesLoadControl())
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
            repeatMode = Player.REPEAT_MODE_OFF
            addListener(object : Player.Listener {
                private fun tryReleaseInitialGate(player: Player) {
                    if (!awaitingInitialSeek) return
                    val dur = player.duration.takeIf { it > 0L } ?: expectedDurationMs
                    if (pendingSeekTargetMs > 0L) {
                        if (dur in 1L..40_000L) {
                            // Server served a short ~30s preview despite expectations: restart cleanly from 0.
                            pendingSeekTargetMs = -1L
                            startOffsetMs = 0L
                            snippetEndMs = minOf(dur, VibesFeedLogic.SNIPPET_MS)
                            fullStream = false
                            awaitingInitialSeek = false
                            readyForProgress = true
                            player.seekTo(0L)
                            player.playWhenReady = wantsPlay
                            updateFade()
                            return
                        }
                        if (player.currentPosition < pendingSeekTargetMs - 1_500L) {
                            // Async HTTP range seek has not landed yet: keep silent & paused (zero 0:00 leak).
                            player.volume = 0f
                            player.playWhenReady = false
                            return
                        }
                        startOffsetMs = pendingSeekTargetMs
                        pendingSeekTargetMs = -1L
                        snippetEndMs = if (dur > 0L) minOf(dur, startOffsetMs + VibesFeedLogic.SNIPPET_MS) else startOffsetMs + VibesFeedLogic.SNIPPET_MS
                        awaitingInitialSeek = false
                        readyForProgress = true
                        player.playWhenReady = wantsPlay
                        updateFade()
                        return
                    }
                    val best = if (fullStream && requestedStartMs != null) {
                        requestedStartMs!!.coerceIn(0L, (dur - 15_000L).coerceAtLeast(0L))
                    } else if (currentUrl?.let(VibesBestPart::isLikelyShortPreviewUrl) == true) {
                        0L
                    } else {
                        VibesBestPart.chooseBestStartMs(dur, chorusStartMs = requestedStartMs)
                    }
                    if (best > 0L && player.currentPosition < best - 1_500L) {
                        startOffsetMs = best
                        pendingSeekTargetMs = best
                        snippetEndMs = if (dur > 0L) minOf(dur, best + VibesFeedLogic.SNIPPET_MS) else best + VibesFeedLogic.SNIPPET_MS
                        player.volume = 0f
                        player.playWhenReady = false
                        player.seekTo(best)
                        return
                    }
                    startOffsetMs = best
                    snippetEndMs = if (dur > 0L) minOf(dur, best + VibesFeedLogic.SNIPPET_MS) else VibesFeedLogic.SNIPPET_MS
                    awaitingInitialSeek = false
                    readyForProgress = true
                    player.playWhenReady = wantsPlay
                    updateFade()
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    if (awaitingInitialSeek && playbackState == Player.STATE_READY) {
                        tryReleaseInitialGate(this@apply)
                        onStateChanged?.invoke(
                            currentTrackId,
                            isPlaying && !awaitingInitialSeek && readyForProgress && currentTrackId != null,
                            (playbackState == Player.STATE_BUFFERING || awaitingInitialSeek) && wantsPlay,
                        )
                    }
                }

                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY) {
                        val dur = duration.takeIf { it > 0L } ?: expectedDurationMs
                        fullStream = dur > 40_000L && currentUrl?.let(VibesBestPart::isLikelyShortPreviewUrl) != true
                        if (awaitingInitialSeek) {
                            tryReleaseInitialGate(this@apply)
                            if (awaitingInitialSeek) {
                                onStateChanged?.invoke(currentTrackId, false, wantsPlay)
                                return
                            }
                        } else {
                            if (dur > 0L) snippetEndMs = minOf(dur, startOffsetMs + VibesFeedLogic.SNIPPET_MS)
                            readyForProgress = true
                            if (playWhenReady != wantsPlay) playWhenReady = wantsPlay
                            updateFade()
                        }
                    } else if (state == Player.STATE_ENDED && wantsPlay) {
                        seekTo(startOffsetMs)
                        playWhenReady = true
                    }
                    onStateChanged?.invoke(
                        currentTrackId,
                        isPlaying && !awaitingInitialSeek && readyForProgress && currentTrackId != null,
                        (state == Player.STATE_BUFFERING || awaitingInitialSeek) && wantsPlay,
                    )
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    onStateChanged?.invoke(
                        currentTrackId,
                        isPlaying && !awaitingInitialSeek && readyForProgress && currentTrackId != null,
                        (playbackState == Player.STATE_BUFFERING || awaitingInitialSeek) && wantsPlay,
                    )
                }

                override fun onPlayerError(error: PlaybackException) {
                    Log.w(VIBES_LOG_TAG, "preview error: ${error.message}")
                    val failedId = currentTrackId
                    failedId?.let { onError?.invoke(it) }
                    onStateChanged?.invoke(failedId, false, false)
                }
            })
        }.also { exo = it }

    fun loadAndPlay(
        trackId: String,
        url: String,
        isMuted: Boolean,
        preferredStartMs: Long? = null,
        expectedDurationMs: Long = 0L,
    ) {
        muted = isMuted
        wantsPlay = true
        requestedStartMs = preferredStartMs
        this.expectedDurationMs = expectedDurationMs.coerceAtLeast(0L)
        if (!isMuted && SongPlayer.isPlaying()) {
            SongPlayer.pause(by = "vibes")
        }
        val p = ensure()
        if (currentTrackId == trackId && currentUrl == url) {
            if (!awaitingInitialSeek) {
                p.playWhenReady = true
                updateFade()
            }
            return
        }
        val likelyPreview = VibesBestPart.isLikelyShortPreviewUrl(url)
        val plannedStart = when {
            likelyPreview -> 0L
            preferredStartMs != null && preferredStartMs > 0L ->
                if (expectedDurationMs > 40_000L) preferredStartMs.coerceIn(0L, (expectedDurationMs - 15_000L).coerceAtLeast(0L))
                else preferredStartMs
            expectedDurationMs > 40_000L -> VibesBestPart.chooseBestStartMs(expectedDurationMs)
            else -> 0L
        }
        currentTrackId = trackId
        currentUrl = url
        startOffsetMs = plannedStart
        pendingSeekTargetMs = if (plannedStart > 0L) plannedStart else -1L
        snippetEndMs = if (expectedDurationMs > 0L) minOf(expectedDurationMs, plannedStart + VibesFeedLogic.SNIPPET_MS) else plannedStart + VibesFeedLogic.SNIPPET_MS
        awaitingInitialSeek = true
        readyForProgress = false
        fullStream = !likelyPreview && (expectedDurationMs > 40_000L || plannedStart > 0L)
        // Open stream directly at plannedStart via HTTP Range request and stay muted/paused until confirmed (zero 0:00 leak).
        p.volume = 0f
        p.playWhenReady = false
        onStateChanged?.invoke(trackId, false, true)
        p.setMediaItem(MediaItem.fromUri(url), plannedStart)
        p.prepare()
    }

    fun setMuted(value: Boolean) {
        muted = value
        if (!value && wantsPlay && SongPlayer.isPlaying()) {
            SongPlayer.pause(by = "vibes")
        }
        updateFade()
    }

    /** Explicitly sets playing state for the loaded preview track only. */
    fun setPlaying(play: Boolean, expectedTrackId: String? = null) {
        if (expectedTrackId != null && currentTrackId != expectedTrackId) return
        if (currentTrackId == null || currentUrl == null) return
        wantsPlay = play
        val p = exo ?: return
        if (play && !muted && SongPlayer.isPlaying()) {
            SongPlayer.pause(by = "vibes")
        }
        p.playWhenReady = play
        onStateChanged?.invoke(
            currentTrackId,
            play && p.isPlaying && !awaitingInitialSeek && readyForProgress,
            play && (p.playbackState == Player.STATE_BUFFERING || awaitingInitialSeek || !p.isPlaying),
        )
    }

    /** Toggles play/pause ONLY if [expectedTrackId] matches the loaded track; prevents stale audio leaks. */
    fun togglePause(expectedTrackId: String? = null): Boolean {
        if (expectedTrackId != null && currentTrackId != expectedTrackId) return false
        if (currentTrackId == null || currentUrl == null) return false
        val next = !wantsPlay
        setPlaying(next, expectedTrackId)
        return next
    }

    fun pause() {
        wantsPlay = false
        exo?.playWhenReady = false
        onStateChanged?.invoke(currentTrackId, false, false)
    }

    fun stopIfNot(trackId: String?) {
        if (currentTrackId != trackId) stop()
    }

    fun seekToFraction(fraction: Float, expectedTrackId: String? = null) {
        if (expectedTrackId != null && currentTrackId != expectedTrackId) return
        val p = exo ?: return
        val total = (snippetEndMs - startOffsetMs).coerceAtLeast(1_000L)
        val target = startOffsetMs + (total * fraction.coerceIn(0f, 1f)).toLong()
        p.seekTo(target)
        readyForProgress = true
    }

    fun stop() {
        wantsPlay = false
        readyForProgress = false
        fullStream = false
        exo?.let {
            it.playWhenReady = false
            if (it.playbackState != Player.STATE_IDLE) it.stop()
            it.clearMediaItems()
        }
        currentTrackId = null
        currentUrl = null
        requestedStartMs = null
        expectedDurationMs = 0L
        pendingSeekTargetMs = -1L
        awaitingInitialSeek = false
        onStateChanged?.invoke(null, false, false)
    }

    /** Returns snippet progress (0f..1f) and updates smooth fade-in/out envelope. */
    fun tickAndProgress(): Float {
        val p = exo ?: return 0f
        if (!readyForProgress) return 0f
        if (!wantsPlay) return currentProgress(p)
        val total = (snippetEndMs - startOffsetMs).coerceAtLeast(1_000L)
        val pos = (p.currentPosition - startOffsetMs).coerceAtLeast(0L)
        if (p.playbackState == Player.STATE_READY && pos >= total) {
            p.seekTo(startOffsetMs)
            p.playWhenReady = true
            p.volume = 0f
            return 0f
        }
        p.volume = VibesFeedLogic.computeFadeGain(pos, total, muted)
        return (pos.toFloat() / total).coerceIn(0f, 1f)
    }

    private fun currentProgress(p: ExoPlayer): Float {
        val total = (snippetEndMs - startOffsetMs).coerceAtLeast(1_000L)
        return ((p.currentPosition - startOffsetMs).toFloat() / total).coerceIn(0f, 1f)
    }

    private fun updateFade() {
        val p = exo ?: return
        val total = (snippetEndMs - startOffsetMs).coerceAtLeast(1_000L)
        val pos = (p.currentPosition - startOffsetMs).coerceAtLeast(0L)
        p.volume = VibesFeedLogic.computeFadeGain(pos, total, muted)
    }

    fun release() {
        wantsPlay = false
        exo?.release()
        exo = null
        currentTrackId = null
        currentUrl = null
    }
}

/**
 * Single reusable ExoPlayer driving music video + synced audio inside Vibes (default mode).
 * Uses ranged DASH/Progressive streaming with fast-start buffers and NEVER writes to Recents.
 */
@OptIn(UnstableApi::class)
class VibesVideoController(private val appContext: Context) {
    private var exo: ExoPlayer? = null
    private var activeTrackId: String? = null
    private var attachedView: TextureView? = null
    private var lastVideoW = 0
    private var lastVideoH = 0
    private var lastPixelRatio = 1f
    private val layoutListener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
        (v as? TextureView)?.let { applyCenterCropTransform(it, lastVideoW, lastVideoH, lastPixelRatio) }
    }
    private var startOffsetMs = 0L
    private var requestedStartMs: Long? = null
    private var pendingSeekTargetMs = -1L
    private var awaitingInitialSeek = false
    private var snippetEndMs = VibesFeedLogic.SNIPPET_MS
    private var muted = false
    private var wantsPlay = false
    private var pendingSeekApplied = false
    private var firstFrameTrackId: String? = null

    var onFirstFrame: ((String) -> Unit)? = null
    var onVideoAspect: ((String, Float) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var onStateChanged: ((trackId: String?, playing: Boolean, buffering: Boolean) -> Unit)? = null

    val isWantingPlay: Boolean get() = wantsPlay
    val currentTrackId: String? get() = activeTrackId
    fun hasFirstFrame(trackId: String): Boolean = activeTrackId == trackId && firstFrameTrackId == trackId
    fun currentPositionMs(): Long = exo?.currentPosition?.coerceAtLeast(0L) ?: 0L

    private fun ensure(): ExoPlayer = exo ?: ExoPlayer.Builder(appContext)
        .setLoadControl(buildVibesLoadControl())
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
            repeatMode = Player.REPEAT_MODE_OFF
            addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    activeTrackId?.let {
                        firstFrameTrackId = it
                        onFirstFrame?.invoke(it)
                    }
                }

                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (videoSize.width > 0 && videoSize.height > 0) {
                        lastVideoW = videoSize.width
                        lastVideoH = videoSize.height
                        lastPixelRatio = videoSize.pixelWidthHeightRatio
                        attachedView?.let { applyCenterCropTransform(it, lastVideoW, lastVideoH, lastPixelRatio) }
                        val ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                        activeTrackId?.let { onVideoAspect?.invoke(it, ratio) }
                    }
                }

                private fun tryReleaseVideoGate(player: Player) {
                    if (pendingSeekApplied) return
                    val dur = player.duration.takeIf { it > 0L } ?: 0L
                    if (pendingSeekTargetMs > 0L) {
                        if (dur in 1L..40_000L) {
                            pendingSeekTargetMs = -1L
                            startOffsetMs = 0L
                            snippetEndMs = minOf(dur, VibesFeedLogic.SNIPPET_MS)
                            pendingSeekApplied = true
                            player.seekTo(0L)
                            player.playWhenReady = wantsPlay
                            updateFade()
                            return
                        }
                        if (player.currentPosition < pendingSeekTargetMs - 1_500L) {
                            player.volume = 0f
                            player.playWhenReady = false
                            return
                        }
                        startOffsetMs = pendingSeekTargetMs
                        pendingSeekTargetMs = -1L
                        snippetEndMs = if (dur > 0L) minOf(dur, startOffsetMs + VibesFeedLogic.SNIPPET_MS) else startOffsetMs + VibesFeedLogic.SNIPPET_MS
                        pendingSeekApplied = true
                        player.playWhenReady = wantsPlay
                        updateFade()
                        return
                    }
                    val best = requestedStartMs?.takeIf { it > 0L }?.let {
                        if (dur > 0L) it.coerceIn(0L, (dur - 15_000L).coerceAtLeast(0L)) else it
                    } ?: VibesBestPart.chooseBestStartMs(dur)
                    if (best > 0L && player.currentPosition < best - 1_500L) {
                        startOffsetMs = best
                        pendingSeekTargetMs = best
                        snippetEndMs = if (dur > 0L) minOf(dur, best + VibesFeedLogic.SNIPPET_MS) else best + VibesFeedLogic.SNIPPET_MS
                        player.volume = 0f
                        player.playWhenReady = false
                        player.seekTo(best)
                        return
                    }
                    startOffsetMs = best
                    snippetEndMs = if (dur > 0L) minOf(dur, best + VibesFeedLogic.SNIPPET_MS) else best + VibesFeedLogic.SNIPPET_MS
                    pendingSeekApplied = true
                    player.playWhenReady = wantsPlay
                    updateFade()
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    if (!pendingSeekApplied && playbackState == Player.STATE_READY) {
                        tryReleaseVideoGate(this@apply)
                        onStateChanged?.invoke(
                            activeTrackId,
                            isPlaying && pendingSeekApplied && activeTrackId != null,
                            (playbackState == Player.STATE_BUFFERING || !pendingSeekApplied) && wantsPlay,
                        )
                    }
                }

                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY) {
                        if (!pendingSeekApplied) {
                            tryReleaseVideoGate(this@apply)
                            if (!pendingSeekApplied) {
                                onStateChanged?.invoke(activeTrackId, false, wantsPlay)
                                return
                            }
                        } else {
                            if (playWhenReady != wantsPlay) playWhenReady = wantsPlay
                            updateFade()
                        }
                    } else if (state == Player.STATE_ENDED && wantsPlay) {
                        seekTo(startOffsetMs)
                        playWhenReady = true
                    }
                    onStateChanged?.invoke(
                        activeTrackId,
                        isPlaying && pendingSeekApplied && activeTrackId != null,
                        (state == Player.STATE_BUFFERING || !pendingSeekApplied) && wantsPlay,
                    )
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    onStateChanged?.invoke(
                        activeTrackId,
                        isPlaying && pendingSeekApplied && activeTrackId != null,
                        (playbackState == Player.STATE_BUFFERING || !pendingSeekApplied) && wantsPlay,
                    )
                }

                override fun onPlayerError(error: PlaybackException) {
                    Log.w(VIBES_LOG_TAG, "video error ($activeTrackId): ${error.message}")
                    val failedId = activeTrackId
                    failedId?.let { onError?.invoke(it) }
                    onStateChanged?.invoke(failedId, false, false)
                }
            })
        }.also { exo = it }

    private fun buildDashOrProgressive(url: String, durationSec: Long, makeMpd: () -> String): MediaSource {
        val headers = MusicVideoController.streamHeaders(url)
        val httpFactory = DefaultHttpDataSource.Factory()
            .apply { headers["User-Agent"]?.let { setUserAgent(it) } }
            .setDefaultRequestProperties(headers - "User-Agent")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(10_000)
        return if (durationSec > 0L) {
            runCatching {
                val manifest = DashManifestParser().parse(Uri.parse(url), makeMpd().byteInputStream())
                DashMediaSource.Factory(httpFactory).createMediaSource(manifest, MediaItem.fromUri(url))
            }.getOrElse {
                ProgressiveMediaSource.Factory(httpFactory).createMediaSource(MediaItem.fromUri(url))
            }
        } else {
            ProgressiveMediaSource.Factory(httpFactory).createMediaSource(MediaItem.fromUri(url))
        }
    }

    private fun buildVideoStreamSource(stream: org.schabi.newpipe.extractor.stream.VideoStream, durationSec: Long): MediaSource {
        val item = stream.itagItem
        return if (item != null) {
            buildDashOrProgressive(stream.content, durationSec) {
                YoutubeProgressiveDashManifestCreator.fromProgressiveStreamingUrl(stream.content, item, durationSec)
            }
        } else {
            buildDashOrProgressive(stream.content, 0L) { "" }
        }
    }

    private fun buildAudioStreamSource(stream: org.schabi.newpipe.extractor.stream.AudioStream, durationSec: Long): MediaSource {
        val item = stream.itagItem
        return if (item != null) {
            buildDashOrProgressive(stream.content, durationSec) {
                YoutubeProgressiveDashManifestCreator.fromProgressiveStreamingUrl(stream.content, item, durationSec)
            }
        } else {
            buildDashOrProgressive(stream.content, 0L) { "" }
        }
    }

    fun play(
        source: VibeVideoSource,
        view: TextureView,
        isMuted: Boolean,
        autoPlay: Boolean = true,
        resumeAtMs: Long? = null,
        resumeElapsedMs: Long = 0L,
    ) {
        muted = isMuted
        val p = ensure()
        if (attachedView !== view) {
            attachedView?.removeOnLayoutChangeListener(layoutListener)
            attachedView?.let { p.clearVideoTextureView(it) }
            p.setVideoTextureView(view)
            view.addOnLayoutChangeListener(layoutListener)
            attachedView = view
            applyCenterCropTransform(view, lastVideoW, lastVideoH, lastPixelRatio)
        }
        if (activeTrackId != source.trackId) {
            lastVideoW = 0
            lastVideoH = 0
            lastPixelRatio = 1f
            firstFrameTrackId = null
            wantsPlay = autoPlay
            if (autoPlay && !isMuted && SongPlayer.isPlaying()) {
                SongPlayer.pause(by = "vibes")
            }
            val durMs = source.durationSec * 1_000L
            val baseBest = source.preferredStartMs?.takeIf { it > 0L }?.let {
                if (durMs > 0L) it.coerceIn(0L, (durMs - 15_000L).coerceAtLeast(0L)) else it
            } ?: VibesBestPart.chooseBestStartMs(durMs)
            // When audio already started playing before video finished loading, continue seamlessly from its exact position.
            val plannedStart = when {
                resumeAtMs != null && resumeAtMs > 0L ->
                    if (durMs > 0L) resumeAtMs.coerceIn(0L, (durMs - 5_000L).coerceAtLeast(0L)) else resumeAtMs
                resumeElapsedMs > 0L ->
                    if (durMs > 0L) (baseBest + resumeElapsedMs).coerceIn(0L, (durMs - 5_000L).coerceAtLeast(0L)) else baseBest + resumeElapsedMs
                else -> baseBest
            }
            val progressAnchor = (plannedStart - resumeElapsedMs.coerceAtLeast(0L)).coerceAtLeast(0L)
            activeTrackId = source.trackId
            requestedStartMs = source.preferredStartMs
            startOffsetMs = progressAnchor
            pendingSeekTargetMs = if (plannedStart > 0L) plannedStart else -1L
            snippetEndMs = if (durMs > 0L) minOf(durMs, progressAnchor + VibesFeedLogic.SNIPPET_MS) else progressAnchor + VibesFeedLogic.SNIPPET_MS
            pendingSeekApplied = false
            p.volume = 0f
            val mediaSource = if (source.isMuxed || source.audioStream == null) {
                buildVideoStreamSource(source.videoStream, source.durationSec)
            } else {
                val vSrc = buildVideoStreamSource(source.videoStream, source.durationSec)
                val aSrc = buildAudioStreamSource(source.audioStream, source.durationSec)
                MergingMediaSource(true, vSrc, aSrc)
            }
            // Start DASH/progressive range request directly at the best part; stay muted/paused until confirmed.
            p.setMediaSource(mediaSource, plannedStart)
            p.playWhenReady = false
            onStateChanged?.invoke(source.trackId, false, autoPlay)
            p.prepare()
        } else {
            if (p.playbackState == Player.STATE_IDLE) {
                p.prepare()
            }
            if (wantsPlay != autoPlay) {
                wantsPlay = autoPlay
                if (autoPlay && !isMuted && SongPlayer.isPlaying()) {
                    SongPlayer.pause(by = "vibes")
                }
                p.playWhenReady = autoPlay
                onStateChanged?.invoke(
                    activeTrackId,
                    autoPlay && p.isPlaying && pendingSeekApplied,
                    autoPlay && (p.playbackState == Player.STATE_BUFFERING || !pendingSeekApplied || !p.isPlaying),
                )
            }
            if (firstFrameTrackId == source.trackId) {
                onFirstFrame?.invoke(source.trackId)
            }
            updateFade()
        }
    }

    fun setMuted(value: Boolean) {
        muted = value
        if (!value && wantsPlay && SongPlayer.isPlaying()) {
            SongPlayer.pause(by = "vibes")
        }
        updateFade()
    }

    /** Explicitly sets playing state ONLY if [expectedTrackId] matches the loaded video. */
    fun setPlaying(play: Boolean, expectedTrackId: String? = null) {
        if (expectedTrackId != null && activeTrackId != expectedTrackId) return
        if (activeTrackId == null) return
        wantsPlay = play
        val p = exo ?: return
        if (play && !muted && SongPlayer.isPlaying()) {
            SongPlayer.pause(by = "vibes")
        }
        p.playWhenReady = play
        onStateChanged?.invoke(
            activeTrackId,
            play && p.isPlaying && pendingSeekApplied,
            play && (p.playbackState == Player.STATE_BUFFERING || !pendingSeekApplied || !p.isPlaying),
        )
    }

    /** Toggles play/pause ONLY if [expectedTrackId] matches the loaded video. */
    fun togglePause(expectedTrackId: String? = null): Boolean {
        if (expectedTrackId != null && activeTrackId != expectedTrackId) return false
        if (activeTrackId == null) return false
        val next = !wantsPlay
        setPlaying(next, expectedTrackId)
        return next
    }

    fun pause() {
        wantsPlay = false
        exo?.playWhenReady = false
        onStateChanged?.invoke(activeTrackId, false, false)
    }

    fun stopIfNot(trackId: String?) {
        if (activeTrackId != trackId) stop()
    }

    fun seekToFraction(fraction: Float, expectedTrackId: String? = null) {
        if (expectedTrackId != null && activeTrackId != expectedTrackId) return
        val p = exo ?: return
        val total = (snippetEndMs - startOffsetMs).coerceAtLeast(1_000L)
        val target = startOffsetMs + (total * fraction.coerceIn(0f, 1f)).toLong()
        p.seekTo(target)
        pendingSeekApplied = true
    }

    fun stop() {
        wantsPlay = false
        exo?.let {
            it.playWhenReady = false
            if (it.playbackState != Player.STATE_IDLE) it.stop()
            it.clearMediaItems()
        }
        activeTrackId = null
        firstFrameTrackId = null
        lastVideoW = 0
        lastVideoH = 0
        pendingSeekApplied = false
        requestedStartMs = null
        pendingSeekTargetMs = -1L
        onStateChanged?.invoke(null, false, false)
    }

    fun tickAndProgress(): Float {
        val p = exo ?: return 0f
        if (!pendingSeekApplied) return 0f
        if (!wantsPlay) return currentProgress(p)
        val total = (snippetEndMs - startOffsetMs).coerceAtLeast(1_000L)
        val pos = (p.currentPosition - startOffsetMs).coerceAtLeast(0L)
        if (p.playbackState == Player.STATE_READY && pendingSeekApplied && pos >= total) {
            p.seekTo(startOffsetMs)
            p.playWhenReady = true
            p.volume = 0f
            return 0f
        }
        p.volume = VibesFeedLogic.computeFadeGain(pos, total, muted)
        return (pos.toFloat() / total).coerceIn(0f, 1f)
    }

    private fun currentProgress(p: ExoPlayer): Float {
        val total = (snippetEndMs - startOffsetMs).coerceAtLeast(1_000L)
        return ((p.currentPosition - startOffsetMs).toFloat() / total).coerceIn(0f, 1f)
    }

    private fun updateFade() {
        val p = exo ?: return
        val total = (snippetEndMs - startOffsetMs).coerceAtLeast(1_000L)
        val pos = (p.currentPosition - startOffsetMs).coerceAtLeast(0L)
        p.volume = VibesFeedLogic.computeFadeGain(pos, total, muted)
    }

    fun release() {
        wantsPlay = false
        attachedView?.removeOnLayoutChangeListener(layoutListener)
        attachedView?.let { exo?.clearVideoTextureView(it) }
        attachedView = null
        exo?.release()
        exo = null
        activeTrackId = null
        lastVideoW = 0
        lastVideoH = 0
        pendingSeekApplied = false
    }
}

/** Dedicated muted looping portrait Canvas video player scoped strictly to [VibesScreen]. */
@OptIn(UnstableApi::class)
class VibesCanvasController(private val appContext: Context) {
    private val httpFactory = DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(8_000)
        .setReadTimeoutMs(8_000)
    private var exo: ExoPlayer? = null
    private var activeUrl: String? = null
    private var attachedView: TextureView? = null
    private var lastVideoW = 0
    private var lastVideoH = 0
    private var lastPixelRatio = 1f
    private var firstFrameUrl: String? = null
    private val layoutListener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
        (v as? TextureView)?.let { applyCenterCropTransform(it, lastVideoW, lastVideoH, lastPixelRatio) }
    }
    var onFirstFrame: ((String) -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    fun currentUrl(): String? = activeUrl
    fun hasFirstFrame(url: String): Boolean = activeUrl == url && firstFrameUrl == url

    private fun ensure(): ExoPlayer = exo ?: ExoPlayer.Builder(appContext)
        .setLoadControl(buildVibesLoadControl())
        .build()
        .apply {
            repeatMode = Player.REPEAT_MODE_ALL
            volume = 0f
            addListener(object : Player.Listener {
                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (videoSize.width > 0 && videoSize.height > 0) {
                        lastVideoW = videoSize.width
                        lastVideoH = videoSize.height
                        lastPixelRatio = videoSize.pixelWidthHeightRatio
                        attachedView?.let { applyCenterCropTransform(it, lastVideoW, lastVideoH, lastPixelRatio) }
                    }
                }

                override fun onRenderedFirstFrame() {
                    activeUrl?.let {
                        firstFrameUrl = it
                        onFirstFrame?.invoke(it)
                    }
                }

                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY && lastVideoW > 0) {
                        activeUrl?.takeIf { firstFrameUrl == it }?.let { onFirstFrame?.invoke(it) }
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    activeUrl?.let { onError?.invoke(it) }
                }
            })
        }.also { exo = it }

    fun play(url: String, view: TextureView, autoPlay: Boolean = true) {
        val p = ensure()
        if (attachedView !== view) {
            attachedView?.removeOnLayoutChangeListener(layoutListener)
            attachedView?.let { p.clearVideoTextureView(it) }
            p.setVideoTextureView(view)
            view.addOnLayoutChangeListener(layoutListener)
            attachedView = view
            applyCenterCropTransform(view, lastVideoW, lastVideoH, lastPixelRatio)
        }
        if (activeUrl != url) {
            lastVideoW = 0
            lastVideoH = 0
            lastPixelRatio = 1f
            firstFrameUrl = null
            activeUrl = url
            val item = MediaItem.Builder()
                .setUri(url)
                .apply { if (url.contains(".m3u8", ignoreCase = true)) setMimeType(MimeTypes.APPLICATION_M3U8) }
                .build()
            val src = if (url.contains(".m3u8", ignoreCase = true)) {
                HlsMediaSource.Factory(httpFactory).setAllowChunklessPreparation(true).createMediaSource(item)
            } else {
                DefaultMediaSourceFactory(httpFactory).createMediaSource(item)
            }
            p.setMediaSource(src)
            p.prepare()
            p.playWhenReady = autoPlay
        } else {
            if (p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED) {
                if (p.playbackState == Player.STATE_ENDED) p.seekTo(0L)
                p.prepare()
            }
            if (p.playWhenReady != autoPlay) {
                p.playWhenReady = autoPlay
            }
            if (firstFrameUrl == url) {
                onFirstFrame?.invoke(url)
            }
        }
    }

    fun setPlaying(play: Boolean) {
        val p = exo ?: return
        if (activeUrl == null) return
        if (play && (p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED)) {
            if (p.playbackState == Player.STATE_ENDED) p.seekTo(0L)
            p.prepare()
        }
        p.playWhenReady = play
    }

    fun pause() {
        exo?.playWhenReady = false
    }

    fun stopIfNot(url: String?) {
        if (activeUrl != url) stop()
    }

    fun stop() {
        exo?.let {
            it.playWhenReady = false
            if (it.playbackState != Player.STATE_IDLE) it.stop()
            it.clearMediaItems()
        }
        activeUrl = null
        firstFrameUrl = null
        lastVideoW = 0
        lastVideoH = 0
    }

    fun release() {
        attachedView?.removeOnLayoutChangeListener(layoutListener)
        attachedView?.let { exo?.clearVideoTextureView(it) }
        attachedView = null
        exo?.release()
        exo = null
        activeUrl = null
        firstFrameUrl = null
        lastVideoW = 0
        lastVideoH = 0
    }
}
