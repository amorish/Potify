package app.myspoti.spotify

import app.myspoti.api.Repeat
import app.myspoti.spotify.bridge.AdSchedule
import app.myspoti.spotify.bridge.Bridge
import app.myspoti.spotify.bridge.BridgeHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.CopyOnWriteArrayList

/**
 * What the player does after the page did something the user did not ask for: a pause at the end
 * of an ad break, a repeat mode forgotten by a play, a WebView without Widevine.
 */
class PlaybackFollowUpTest {
    private class FakeHost : BridgeHost {
        override val messages = MutableSharedFlow<String>(extraBufferCapacity = 64)
        val calls = CopyOnWriteArrayList<Pair<String, String>>()
        override suspend fun evaluate(script: String) {
            val m = Regex("""Myspoti\.call\((\d+), "([^"]+)", (.*)\)\.catch""", RegexOption.DOT_MATCHES_ALL).find(script) ?: return
            calls += m.groupValues[2] to m.groupValues[3]
            // The page's media element: standing still, this phone the active device (or not).
            val value = if (m.groupValues[2] == "media.state") """{"paused":${mediaPaused},"muted":false,"level":1,"own":1,"time":0,"active":${mediaActive}}""" else "null"
            messages.emit("""{"type":"result","id":${m.groupValues[1]},"ok":true,"value":$value}""")
        }
        suspend fun post(json: String) = messages.emit(json)
        @Volatile var mediaActive = true
        @Volatile var mediaPaused = false
    }

    private val time = VirtualTime()
    private lateinit var scope: CoroutineScope
    private lateinit var host: FakeHost
    private lateinit var player: SpotifyPlayer
    private lateinit var bridge: Bridge

    @BeforeEach fun up() {
        AdSchedule.clear()
        scope = time.scope
        host = FakeHost()
        bridge = Bridge(host, scope, time::now)
        player = SpotifyPlayer(bridge, scope)
    }

    @AfterEach fun down() {
        AdSchedule.clear()
        scope.cancel()
    }

    private fun track(name: String) =
        """{"kind":"track","uri":"spotify:track:$name","uid":"u$name","name":"$name","durationMs":200000}"""

    private fun state(item: String, paused: Boolean = false, repeat: Int = 0) =
        """{"type":"state","state":{"track":$item,"contextUri":"spotify:playlist:C","next":${track("N")},"isPaused":$paused,"isBuffering":false,
            |"repeat":$repeat,"positionMs":0,"timestamp":${time.now()},"restrictions":{}}}""".trimMargin()

    private val ad = """{"kind":"ad","uri":"spotify:ad:1","name":"ad","durationMs":30000}"""

    private suspend fun waitFor(what: String, ms: Long = 4_000, cond: () -> Boolean) = time.waitFor(what, ms, cond)

    private fun called(method: String) = host.calls.count { it.first == method }

    @Test fun `a song left paused by the page after an ad break is resumed`() = time.test {
        host.post("""{"type":"ready"}""")
        host.post(state(track("A")))
        host.post(state(ad))
        waitFor("ad flag") { player.adPlaying.value }
        host.post(state(track("B"), paused = true))
        waitFor("resumed") { called("player.resume") > 0 }
    }

    @Test fun `a pause by the user during the ad break is left alone`() = time.test {
        host.post("""{"type":"ready"}""")
        host.post(state(track("A")))
        host.post(state(ad))
        waitFor("ad flag") { player.adPlaying.value }
        runCatching { player.pause() }
        val before = called("player.resume")
        host.post(state(track("B"), paused = true))
        delay(SpotifyPlayer.AD_END_SETTLE_MS + 500)
        assertEquals(before, called("player.resume"), "the user's pause holds")
    }

    @Test fun `the repeat mode the user chose is set again when a play leaves the page on another`() = time.test {
        host.post("""{"type":"ready"}""")
        host.post(state(track("A"), repeat = 1))
        player.setRepeat(Repeat.CONTEXT)
        val sent = called("player.setRepeat")
        player.play("spotify:playlist:C", trackUri = "spotify:track:P")
        host.post(state(track("P"), repeat = 0))
        waitFor("repeat set again") { called("player.setRepeat") == sent + 1 }
        // Set again once, not on every state until the page agrees.
        host.post(state(track("P"), repeat = 0))
        delay(300)
        assertEquals(sent + 1, called("player.setRepeat"))
    }

    @Test fun `while playback is held, each song the page moves on to by itself is paused once`() = time.test {
        player.playbackHeld = { true }
        host.post("""{"type":"ready"}""")
        host.post(state(track("A")))
        waitFor("A paused") { called("player.pause") == 1 }
        // The same song again (the user played it on): left alone.
        host.post(state(track("A")))
        delay(300)
        assertEquals(1, called("player.pause"))
        // The page skipped on by itself to a song it has no licence for: paused too.
        host.post(state(track("B")))
        waitFor("B paused") { called("player.pause") == 2 }
        player.playbackHeld = { false }
        host.post(state(track("C")))
        delay(300)
        assertEquals(2, called("player.pause"), "no hold, no pause")
    }

    @Test fun `a reload waits for the new page, not the old page still ready`() = time.test {
        host.post("""{"type":"ready"}""")
        waitFor("ready") { bridge.ready.value }
        // The host only asks for the load: the old page stays ready until the new one starts.
        player.reloadHost = { }
        val reloaded = async { player.reloadPage() }
        delay(2_500)
        assertFalse(reloaded.isCompleted, "still the old page")
        bridge.pageGone()
        host.post("""{"type":"ready"}""")
        assertTrue(reloaded.await())
    }

    @Test fun `the repeat mode of an earlier run is set again on the first song`() = time.test {
        player.restoreRepeat(Repeat.CONTEXT)
        host.post("""{"type":"ready"}""")
        host.post(state(track("A"), repeat = 0))
        // Sent once the watcher read the element (this phone the one playing, not another device):
        // at its first tick, up to WATCH_IDLE_TICK_MS after it started.
        waitFor("repeat set again", ms = 10_000) { called("player.setRepeat") == 1 }
        assertEquals("{\"mode\":1}", host.calls.last { it.first == "player.setRepeat" }.second)
    }

    @Test fun `two kinds of command refused stop the fallbacks, reload the page once and tell the user`() = time.test {
        host.post("""{"type":"ready"}""")
        host.post(state(track("A")))
        var reloads = 0
        player.reloadHost = {
            reloads++
            bridge.pageGone()
            host.post("""{"type":"ready"}""")
        }
        var told = 0
        val watch = scope.launch { player.refusedAll.collect { told++ } }
        player.play("spotify:playlist:C", trackUri = "spotify:track:P")
        val plays = called("player.play")
        // The play refused: the first fallback (the list without the song) runs.
        host.post("""{"type":"refused","status":402,"kind":"play"}""")
        waitFor("first fallback") { called("player.play") == plays + 1 }
        // Its transfer refused too: no more fallbacks, one reload, the song asked again there.
        host.post("""{"type":"refused","status":402,"kind":"transfer"}""")
        waitFor("reloaded and asked again") { reloads == 1 && called("player.play") == plays + 2 }
        waitFor("told") { told == 1 }
        host.post("""{"type":"refused","status":402,"kind":"seek_to"}""")
        delay(2_000)
        assertEquals(1, reloads, "reloaded once only")
        assertEquals(plays + 2, called("player.play"), "no fallback play: ${host.calls.map { it.first }}")
        assertFalse(host.calls.any { "pullToLocalDevice" in it.second }, "no transfer fallback")
        watch.cancel()
    }

    @Test fun `a webview without widevine is reported`() = time.test {
        assertFalse(player.drmMissing.value)
        host.post("""{"type":"drm","ok":true}""")
        delay(100)
        assertFalse(player.drmMissing.value)
        host.post("""{"type":"drm","ok":false,"error":"no EME in this WebView"}""")
        waitFor("drm flag") { player.drmMissing.value }
        assertTrue(player.drmMissing.value)
    }

    // Asked at boot in 2.0.2-beta.1, the probe ran beside the player's own EME set-up and the page
    // never registered its device: it is asked only once a play has gone wrong.
    @Test fun `widevine is probed after a refusal, not at boot`() = time.test {
        host.post("""{"type":"ready","version":"t"}""")
        delay(300)
        assertEquals(0, host.calls.count { it.first == "drm.probe" })
        host.post("""{"type":"refused","status":402}""")
        waitFor("drm probe") { host.calls.any { it.first == "drm.probe" } }
    }

    @Test fun `a refusal told late is dropped while another device plays`() = time.test {
        host.mediaActive = false
        host.mediaPaused = true
        host.post("""{"type":"ready"}""")
        host.post(state(track("A")))
        player.play("spotify:playlist:C", trackUri = "spotify:track:P")
        // The watcher, idle until a song plays, reads the element at its first tick (up to
        // WATCH_IDLE_TICK_MS after it started, 4 s): the wait is a bound, not a sleep. The read
        // must also be taken in (the call alone is not): another device is known to be active.
        waitFor("another device seen", ms = 10_000) { player.remoteActive }
        host.post("""{"type":"refused","status":402,"late":true}""")
        delay(300)
        assertEquals(1, host.calls.count { it.first == "player.play" }, "no fallback play on another device: ${host.calls.map { it.first }}")
    }

    @Test fun `chapter refusal retries inside parent audiobook context then emits accurate detail`() = time.test {
        host.post("""{"type":"ready"}""")
        host.post(state(track("A")))
        var reloads = 0
        player.reloadHost = {
            reloads++
            bridge.pageGone()
            host.post("""{"type":"ready"}""")
        }
        player.chapterParentLookup = { uri ->
            if (uri == "spotify:chapter:CH1") "spotify:audiobook:BOOK1" else null
        }
        val details = mutableListOf<RefusalDetail>()
        var accountRefused = 0
        val w1 = scope.launch { player.refusedDetail.collect { details += it } }
        val w2 = scope.launch { player.refused.collect { accountRefused++ } }

        // Standalone chapter play fails with 402 and no account-tier message.
        player.play("spotify:chapter:CH1", positionMs = 12_345L)
        waitFor("initial chapter play") { called("player.play") == 1 }

        host.post("""{"type":"refused","status":402,"kind":"play","contextUri":"spotify:chapter:CH1","itemUri":"spotify:chapter:CH1","errorType":"COMMAND_FAILED"}""")
        waitFor("parent audiobook retry") { called("player.play") == 2 }
        val retry1 = host.calls.filter { it.first == "player.play" }[1].second
        assertTrue("spotify:audiobook:BOOK1" in retry1, "retry 1 should use parent audiobook context: $retry1")
        assertTrue("spotify:chapter:CH1" in retry1, "retry 1 should target chapter uri: $retry1")
        assertTrue("12345" in retry1, "retry 1 should preserve position offset: $retry1")

        // Second refusal triggers refresh/retry #2 (bounded at MAX_CHAPTER_RETRIES = 2).
        host.post("""{"type":"refused","status":503,"kind":"play","contextUri":"spotify:audiobook:BOOK1","itemUri":"spotify:chapter:CH1","errorMessage":"temporarily unavailable"}""")
        waitFor("second chapter retry with reload") { reloads == 1 && called("player.play") == 3 }

        // Third refusal stops retrying and emits accurate detail without triggering free-account toast.
        host.post("""{"type":"refused","status":402,"kind":"play","contextUri":"spotify:audiobook:BOOK1","itemUri":"spotify:chapter:CH1","errorType":"COMMAND_FAILED"}""")
        waitFor("detail emitted") { details.isNotEmpty() }
        delay(800)
        assertEquals(3, called("player.play"), "should stop after 2 retries")
        assertEquals(0, accountRefused, "should not emit generic free-account refusal for chapter")
        assertEquals(RefusalCategory.PLAYBACK_TEMPORARY, details.last().category)
        assertEquals("spotify:chapter:CH1", details.last().itemUri)
        w1.cancel(); w2.cancel()
    }

    @Test fun `unplayable chapter metadata skips retry and reports unavailable`() = time.test {
        host.post("""{"type":"ready"}""")
        player.chapterMetaLookup = { uri ->
            if (uri == "spotify:chapter:BAD") false to "COUNTRY_RESTRICTED" else null
        }
        val details = mutableListOf<RefusalDetail>()
        val w = scope.launch { player.refusedDetail.collect { details += it } }

        player.play("spotify:audiobook:BOOK1", trackUri = "spotify:chapter:BAD")
        waitFor("initial play") { called("player.play") == 1 }
        host.post("""{"type":"refused","status":403,"kind":"play","contextUri":"spotify:audiobook:BOOK1","itemUri":"spotify:chapter:BAD"}""")
        waitFor("unavailable detail") { details.isNotEmpty() }
        delay(500)
        assertEquals(1, called("player.play"), "unplayable chapter should not retry")
        assertEquals(RefusalCategory.UNAVAILABLE_CHAPTER, details.single().category)
        assertEquals(false, details.single().isPlayable)
        assertEquals("COUNTRY_RESTRICTED", details.single().restrictionsReason)
        w.cancel()
    }

    @Test fun `refusal detail classifies account tier, drm, timeout, and unavailable accurately`() {
        AccountPlan.set(false)
        try {
            assertEquals(
                RefusalCategory.ACCOUNT_OR_REGION,
                RefusalDetail(status = 402, kind = "play", contextUri = "spotify:playlist:P", itemUri = "spotify:track:T").category,
            )
            assertEquals(
                RefusalCategory.ACCOUNT_OR_REGION,
                RefusalDetail(status = 403, contextUri = "spotify:audiobook:B", itemUri = "spotify:chapter:C", errorReason = "audiobook_hours_exhausted").category,
            )
            assertEquals(
                RefusalCategory.DRM,
                RefusalDetail(status = 403, contextUri = "spotify:audiobook:B", itemUri = "spotify:chapter:C", drmError = "Widevine L3 rejected").category,
            )
            assertEquals(
                RefusalCategory.NETWORK_OR_TIMEOUT,
                RefusalDetail(status = 402, late = true, contextUri = "spotify:audiobook:B", itemUri = "spotify:chapter:C").category,
            )
            assertEquals(
                RefusalCategory.UNAVAILABLE_CHAPTER,
                RefusalDetail(status = 404, contextUri = "spotify:audiobook:B", itemUri = "spotify:chapter:C").category,
            )
        } finally {
            AccountPlan.set(null)
        }
    }
}
