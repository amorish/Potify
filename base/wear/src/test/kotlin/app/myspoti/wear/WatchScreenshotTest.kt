/* SPDX-License-Identifier: GPL-3.0-only */
package app.myspoti.wear

import android.app.Application
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.google.android.horologist.audio.ui.VolumeUiState
import com.google.android.horologist.images.base.paintable.BitmapPaintable
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class WatchScreenshotTest(private val size: String) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun glance() = capture("glance", page = 0)
    @Test fun welcome() = capture("welcome", page = 1, welcomeStep = 0)
    @Test fun welcomeConnect() = capture("welcome-connect", page = 1, welcomeStep = 1)
    @Test fun wifiPair() = capture("wifi-pair", page = 1, showWifiPair = true)
    @Test fun player() = capture("player", page = 1)
    @Test fun episodePlayer() = capture("episode-player", page = 1, episode = true)
    @Test fun lyrics() = capture("lyrics", page = 2)
    @Test fun library() = capture("library", page = 3)
    @Test fun playlist() = capture("playlist", page = 3, showPlaylist = true)
    @Test fun settings() = capture("settings", page = 4)
    @Test fun queue() = capture("queue", page = 1, showQueue = true)
    @Test fun idlePlayer() = capture("idle-player", page = 1, idle = true)
    @Test fun idleLibrary() = capture("idle-library", page = 3, idle = true)

    private fun capture(
        name: String,
        page: Int,
        idle: Boolean = false,
        showQueue: Boolean = false,
        showPlaylist: Boolean = false,
        episode: Boolean = false,
        welcomeStep: Int? = null,
        showWifiPair: Boolean = false,
    ) {
        val playing = WatchPlaying(
            name = if (episode) "Deep Dive Into Wear UI" else "Happier Than Ever",
            artists = if (episode) "Potify Studio" else "Billie Eilish",
            playing = true,
            source = if (episode) "Podcast" else "Melzo · FLAC",
            cover = null,
            positionMs = 95_000,
            durationMs = 250_000,
            atElapsedMs = SystemClock.elapsedRealtime(),
            uri = if (episode) "spotify:episode:ep1" else "spotify:track:sample1",
            album = "Happier Than Ever",
        )
        val sampleLyrics = WatchLyrics(
            synced = true,
            provider = "LRCLIB",
            lines = listOf(
                WatchLyricLine(70_000, "When I'm away from you"),
                WatchLyricLine(82_000, "I'm happier than ever"),
                WatchLyricLine(
                    92_000,
                    "Wish I could explain it better",
                    words = listOf(
                        WatchLyricWord(92_000, 93_000, "Wish "),
                        WatchLyricWord(93_000, 94_000, "I "),
                        WatchLyricWord(94_000, 95_600, "could "),
                        WatchLyricWord(95_600, 97_200, "explain "),
                        WatchLyricWord(97_200, 98_200, "it "),
                        WatchLyricWord(98_200, 100_000, "better"),
                    ),
                ),
                WatchLyricLine(104_000, "I wish it wasn't true"),
                WatchLyricLine(116_000, "Give me a day or two"),
                WatchLyricLine(126_000, "To think of something clever"),
            ),
        )
        val radar = WatchList("spotify:playlist:1", "Release Radar", "Made for you")
        val lists = listOf(
            WatchList("spotify:collection:tracks", "Liked Songs", "1,198 songs"),
            WatchList("spotify:collection:episodes", "Your Episodes", "6 episodes"),
            radar,
            WatchList("spotify:playlist:2", "Soothing Songs", "48 songs"),
        )
        val queue = listOf(
            WatchTrack("spotify:track:q1", "Fuiste Tú", listOf("Benyamin"), "Single", 200_000L, null),
            WatchTrack("spotify:track:q2", "Green Light", listOf("Lorde"), "Melodrama", 234_000L, null),
            WatchTrack("spotify:track:q3", "Nightcall", listOf("Kavinsky"), "OutRun", 258_000L, null),
        )
        rule.mainClock.autoAdvance = false
        rule.setContent {
            WatchTheme {
                Box(Modifier.background(Color.Black)) {
                    WatchPager(
                        playing = playing.takeUnless { idle },
                        error = if (idle) "no audio for this song" else null,
                        onPrevious = {},
                        onToggle = {},
                        onNext = {},
                        volume = WatchVolumeUi({ VolumeUiState(6, 10) }, kotlinx.coroutines.flow.emptyFlow(), {}, {}),
                        lists = if (idle) Result.failure(IllegalStateException("no phone")) else Result.success(lists),
                        onPlay = {},
                        onRetry = {},
                        extensionsNote = if (idle) "0 on the watch" else "2 on · 2 audio · 1 lyrics",
                        aboutSummary = if (idle) "Potify Wear · Not paired" else "Potify Wear · Connected (192.168.31.12)",
                        onSyncExtensions = {},
                        saved = !idle,
                        queue = if (idle) emptyList() else queue,
                        shuffle = !idle && showQueue,
                        repeatMode = if (!idle && showQueue) WatchLocal.REPEAT_ONE else WatchLocal.REPEAT_OFF,
                        sleepMode = if (!idle && showQueue) 15 else WatchSleepTimer.OFF,
                        sleepEndsAtMs = if (!idle && showQueue) System.currentTimeMillis() + 15 * 60_000L else null,
                        lyrics = if (idle) null else sampleLyrics,
                        openPlaylist = if (showPlaylist) radar else null,
                        playlistTracks = if (showPlaylist) queue else null,
                        loadingUri = if (!idle && page == 3 && !showPlaylist) "spotify:playlist:1" else null,
                        initialPage = page,
                        initialShowQueue = showQueue,
                        welcomeStep = welcomeStep,
                        showWifiPair = showWifiPair,
                        wifiInitialHost = "192.168.31.12",
                        clockText = "10:28",
                        artwork = if (idle) null else BitmapPaintable(cover()),
                        coverBitmap = if (idle) null else cover(),
                    )
                }
            }
        }
        rule.mainClock.advanceTimeBy(1_500)
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/watch-$name-$size.png")
    }

    private fun cover(): ImageBitmap = ImageBitmap(300, 300).also { image ->
        Canvas(image).drawRect(0f, 0f, 300f, 300f, Paint().apply {
            Brush.linearGradient(listOf(Color(0xFFC8A57E), Color(0xFF7B573B), Color(0xFF231710)), Offset.Zero, Offset(300f, 300f))
                .applyTo(androidx.compose.ui.geometry.Size(300f, 300f), this, 1f)
        })
    }
}

@Config(sdk = [35], qualifiers = "w192dp-h192dp-round-watch-xhdpi", application = Application::class)
class WatchScreenshotTestRound192 : WatchScreenshotTest("round192")

@Config(sdk = [35], qualifiers = "w227dp-h227dp-round-watch-xhdpi", application = Application::class)
class WatchScreenshotTestRound227 : WatchScreenshotTest("round227")

@Config(sdk = [35], qualifiers = "w200dp-h200dp-notround-watch-xhdpi", application = Application::class)
class WatchScreenshotTestSquare200 : WatchScreenshotTest("square200")
