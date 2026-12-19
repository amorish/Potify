package com.music.spotui.data.scrobble

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores user-supplied scrobbling secrets (ListenBrainz token, Last.fm API key / secret / session key)
 * strictly encrypted with an Android Keystore AES-256-GCM key. Never writes plaintext secrets to disk
 * and contains no hardcoded keys or tokens.
 */
object ScrobbleSecretStore {
    private const val PREFS = "audioaura_scrobble_secrets"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "audioaura_scrobble_aes_gcm_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    const val KEY_LB_TOKEN = "lb_token"
    const val KEY_LASTFM_API_KEY = "lastfm_api_key"
    const val KEY_LASTFM_API_SECRET = "lastfm_api_secret"
    const val KEY_LASTFM_SESSION_KEY = "lastfm_session_key"
    const val KEY_LASTFM_USERNAME = "lastfm_username"
    /** Optional user-supplied Genius API token (never hardcoded; keyless fallback when empty). */
    const val KEY_GENIUS_TOKEN = "genius_api_token"

    interface SecretCipher {
        fun encrypt(plaintext: ByteArray): Pair<ByteArray, ByteArray>
        fun decrypt(iv: ByteArray, ciphertext: ByteArray): ByteArray
    }

    @Volatile private var prefs: SharedPreferences? = null
    @Volatile private var cipher: SecretCipher = AndroidKeystoreCipher

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    internal fun installForTest(prefs: SharedPreferences, testCipher: SecretCipher) {
        this.prefs = prefs
        this.cipher = testCipher
    }

    internal fun resetCipher() {
        this.cipher = AndroidKeystoreCipher
    }

    fun put(key: String, value: String?): Boolean {
        val p = prefs ?: return false
        val trimmed = value?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            p.edit().remove(key).apply()
            return true
        }
        return runCatching {
            val (iv, ct) = cipher.encrypt(trimmed.toByteArray(Charsets.UTF_8))
            val encoded = Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
            p.edit().putString(key, encoded).apply()
            true
        }.getOrDefault(false)
    }

    fun get(key: String): String {
        val p = prefs ?: return ""
        val raw = p.getString(key, null) ?: return ""
        val parts = raw.split(":", limit = 2)
        if (parts.size != 2) return ""
        return runCatching {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ct = Base64.decode(parts[1], Base64.NO_WRAP)
            String(cipher.decrypt(iv, ct), Charsets.UTF_8)
        }.getOrDefault("")
    }

    fun has(key: String): Boolean = get(key).isNotBlank()

    fun clear(key: String) {
        prefs?.edit()?.remove(key)?.apply()
    }

    fun clearAll() {
        prefs?.edit()?.clear()?.apply()
    }

    private object AndroidKeystoreCipher : SecretCipher {
        private fun getOrCreateKey(): SecretKey {
            val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            gen.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            return gen.generateKey()
        }

        override fun encrypt(plaintext: ByteArray): Pair<ByteArray, ByteArray> {
            val c = Cipher.getInstance(TRANSFORMATION)
            c.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            return c.iv to c.doFinal(plaintext)
        }

        override fun decrypt(iv: ByteArray, ciphertext: ByteArray): ByteArray {
            val c = Cipher.getInstance(TRANSFORMATION)
            c.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            return c.doFinal(ciphertext)
        }
    }
}
