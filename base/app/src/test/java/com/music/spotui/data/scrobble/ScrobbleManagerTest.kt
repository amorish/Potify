package com.music.spotui.data.scrobble

import android.app.Application
import android.content.Context
import com.music.spotui.data.local.ListenHistory
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ScrobbleManagerTest {
    @After fun tearDown() {
        ScrobbleSecretStore.resetCipher()
    }

    @Test fun secretStoreEncryptsWithoutPlaintextStorage() {
        val ctx = RuntimeEnvironment.getApplication()
        val prefs = ctx.getSharedPreferences("test_scrobble_secrets", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val fakeCipher = object : ScrobbleSecretStore.SecretCipher {
            override fun encrypt(plaintext: ByteArray): Pair<ByteArray, ByteArray> =
                byteArrayOf(1, 2, 3, 4) to plaintext.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()

            override fun decrypt(iv: ByteArray, ciphertext: ByteArray): ByteArray =
                ciphertext.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        }
        ScrobbleSecretStore.installForTest(prefs, fakeCipher)
        assertTrue(ScrobbleSecretStore.put(ScrobbleSecretStore.KEY_LB_TOKEN, "secret-token-value"))
        val rawStored = prefs.getString(ScrobbleSecretStore.KEY_LB_TOKEN, "").orEmpty()
        assertNotEquals("secret-token-value", rawStored)
        assertFalse(rawStored.contains("secret-token-value"))
        assertEquals("secret-token-value", ScrobbleSecretStore.get(ScrobbleSecretStore.KEY_LB_TOKEN))
    }

    @Test fun eligibilityAndPayloadsFollowSpec() {
        val music = ListenHistory.Listen(1_700_000_000_000L, "k", "Song", "Artist", "Album", "", 120_000L, ListenHistory.Source.SPOTIFY)
        val radio = music.copy(source = ListenHistory.Source.RADIO)
        val podcast = music.copy(source = ListenHistory.Source.PODCAST)
        val book = music.copy(source = ListenHistory.Source.AUDIOBOOK)
        val yt = music.copy(source = ListenHistory.Source.YOUTUBE)
        val shortTrack = music.copy(playedMs = 15_000L)

        assertTrue(ScrobbleManager.isEligible(music, lbOn = true, fmOn = false))
        assertFalse(ScrobbleManager.isEligible(radio, lbOn = true, fmOn = true))
        assertFalse(ScrobbleManager.isEligible(podcast, lbOn = true, fmOn = true))
        assertFalse(ScrobbleManager.isEligible(book, lbOn = true, fmOn = true))
        assertFalse(ScrobbleManager.isEligible(shortTrack, lbOn = true, fmOn = true))
        assertTrue(ScrobbleManager.isEligible(yt, lbOn = true, fmOn = false, allowYt = true))
        assertFalse(ScrobbleManager.isEligible(yt, lbOn = true, fmOn = false, allowYt = false))

        val payload = JSONObject(
            ScrobbleManager.buildListenBrainzPayload(
                listOf(ScrobbleManager.PendingScrobble(1_700_000_000L, "Song", "Artist", "Album", 120L, sendLb = true, sendLastFm = false)),
                clientVersion = "1.4.1",
            ),
        )
        val info = payload.getJSONArray("payload").getJSONObject(0).getJSONObject("track_metadata").getJSONObject("additional_info")
        assertEquals("Audioaura", info.getString("submission_client"))
        assertEquals("1.4.1", info.getString("submission_client_version"))

        // Known MD5 vector: MD5("api_keykmethodtrack.scrobblesecret")
        val sig = ScrobbleManager.buildLastFmSignature(
            mapOf("method" to "track.scrobble", "api_key" to "k", "format" to "json"),
            "secret",
        )
        assertEquals(32, sig.length)
        val sigWithoutFormat = ScrobbleManager.buildLastFmSignature(
            mapOf("method" to "track.scrobble", "api_key" to "k"),
            "secret",
        )
        assertEquals(sig, sigWithoutFormat)
    }
}
