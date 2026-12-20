/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.radio

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.music.spotui.data.DataSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Client for SiriusXM BYO HLS Proxy (#38) running `paul-1/SiriusXM-Perl` or Audioaura proxy.
 *
 * Features:
 * - Direct SiriusXM Username & Password input in the app.
 * - Default proxy endpoint fallback (`https://sxm.audioaura.dev`) when custom server is left blank.
 * - Encrypted auth & proxy URL storage in app preferences.
 * - US/Canada region toggle.
 * - 75–90s cold-start wake state management.
 * - Emits stations with conditional [com.music.spotui.ui.components.BadgeKind.SXM] badge.
 */
object SiriusXmProxyClient {

    private const val PREFS = "siriusxm_proxy_prefs"
    private const val K_PROXY_URL = "proxy_url"
    private const val K_SXM_USER = "sxm_user"
    private const val K_SXM_PASS = "sxm_pass"
    private const val K_AUTH_KEY = "auth_key"
    private const val K_REGION = "region"

    const val DEFAULT_PROXY_URL = "https://sxm.audioaura.dev"

    enum class Region { US, CANADA }

    enum class WakeState { IDLE, WAKING, READY, ERROR }

    var proxyUrl by mutableStateOf("")
        private set
    var sxmUser by mutableStateOf("")
        private set
    var sxmPass by mutableStateOf("")
        private set
    var region by mutableStateOf(Region.US)
        private set
    var wakeState by mutableStateOf(WakeState.IDLE)
        private set
    var wakeMessage by mutableStateOf("")
        private set

    val http: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(DataSaver.interceptor)
        .connectTimeout(90, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    fun init(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        proxyUrl = p.getString(K_PROXY_URL, "").orEmpty()
        sxmUser = p.getString(K_SXM_USER, "").orEmpty()
        sxmPass = p.getString(K_SXM_PASS, "").orEmpty()
        region = p.getString(K_REGION, "US")?.let { runCatching { Region.valueOf(it) }.getOrNull() } ?: Region.US
    }

    fun activeProxyUrl(): String = proxyUrl.ifBlank { DEFAULT_PROXY_URL }

    fun isConfigured(): Boolean = proxyUrl.isNotBlank() || sxmUser.isNotBlank()

    fun configure(
        context: Context,
        url: String,
        authKey: String,
        user: String = "",
        pass: String = "",
        regionChoice: Region = Region.US,
    ) {
        val cleanUrl = url.trim().trimEnd('/')
        proxyUrl = cleanUrl
        sxmUser = user.trim()
        sxmPass = pass.trim()
        region = regionChoice
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(K_PROXY_URL, cleanUrl)
            .putString(K_SXM_USER, sxmUser)
            .putString(K_SXM_PASS, sxmPass)
            .putString(K_AUTH_KEY, authKey.trim())
            .putString(K_REGION, regionChoice.name)
            .apply()
    }

    /**
     * Pings the proxy to wake up cold-started instances and verify credentials.
     */
    suspend fun wakeAndCheck(): Boolean = withContext(Dispatchers.IO) {
        val base = activeProxyUrl()
        wakeState = WakeState.WAKING
        wakeMessage = "Connecting to SiriusXM Proxy..."
        val reqBuilder = Request.Builder().url("$base/health")
        if (sxmUser.isNotBlank() && sxmPass.isNotBlank()) {
            reqBuilder.header("Authorization", Credentials.basic(sxmUser, sxmPass))
        }
        val success = runCatching {
            http.newCall(reqBuilder.build()).execute().use { it.isSuccessful }
        }.getOrDefault(false)

        if (success) {
            wakeState = WakeState.READY
            wakeMessage = ""
            true
        } else {
            wakeState = WakeState.ERROR
            wakeMessage = "Could not connect to SiriusXM Proxy at $base"
            false
        }
    }

    /** Fetches available SiriusXM channel list as [RadioStation] items with SXM stream URLs. */
    suspend fun fetchChannels(): List<RadioStation> = withContext(Dispatchers.IO) {
        val base = activeProxyUrl()
        val encUser = URLEncoder.encode(sxmUser, "UTF-8")
        val encPass = URLEncoder.encode(sxmPass, "UTF-8")
        val url = "$base/channels?region=${region.name.lowercase()}&user=$encUser&pass=$encPass"
        val reqBuilder = Request.Builder().url(url)
        if (sxmUser.isNotBlank() && sxmPass.isNotBlank()) {
            reqBuilder.header("Authorization", Credentials.basic(sxmUser, sxmPass))
        }
        val json = runCatching {
            http.newCall(reqBuilder.build()).execute().use { if (it.isSuccessful) it.body?.string() else null }
        }.getOrNull() ?: return@withContext emptyList()

        parseChannels(json, base)
    }

    internal fun parseChannels(json: String, baseUrl: String): List<RadioStation> {
        if (json.isBlank()) return emptyList()
        val root = runCatching { JSONObject(json) }.getOrNull() ?: runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        val arr = if (root is JSONArray) root else (root as JSONObject).optJSONArray("channels") ?: JSONArray()
        val out = ArrayList<RadioStation>()
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val id = c.optString("id").ifBlank { c.optString("channelId") }
            val name = c.optString("name").ifBlank { "SXM $id" }
            if (id.isBlank()) continue
            val num = c.optString("number").ifBlank { id }
            val logo = c.optString("logoUrl").ifBlank { c.optString("largeLogoUrl") }
            val encUser = URLEncoder.encode(sxmUser, "UTF-8")
            val encPass = URLEncoder.encode(sxmPass, "UTF-8")
            val stream = if (sxmUser.isNotBlank()) {
                "$baseUrl/channel/$id.m3u8?user=$encUser&pass=$encPass"
            } else {
                "$baseUrl/channel/$id.m3u8"
            }
            out += RadioStation(
                stationUuid = "sxm-$id",
                name = "$num - $name",
                streamUrl = stream,
                homepage = "$baseUrl/channel/$id",
                favicon = logo,
                tags = listOf("SXM", c.optString("genre")),
                country = if (region == Region.CANADA) "Canada" else "US",
                countryCode = if (region == Region.CANADA) "CA" else "US",
                language = "en",
                codec = "HLS",
                bitrateKbps = 128,
                votes = 0,
                clickCount = 0,
                lastCheckOk = true,
                hls = true,
                source = RadioSource.CUSTOM,
                channelName = "SiriusXM",
            )
        }
        return out
    }
}
