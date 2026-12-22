/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.data.audiobooks

import android.content.Context
import android.content.Intent
import android.net.Uri
import app.myspoti.api.best
import app.myspoti.host.android.MyspotiRuntime
import com.music.spotui.data.local.LocalAudiobookProgress
import com.music.spotui.di.Graph
import com.music.spotui.di.LocalPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONObject

data class SpotifyAudiobookState(
    val isMirrorActive: Boolean = false,
    val isPlaying: Boolean = false,
    val audiobookId: String = "",
    val chapterUri: String = "",
    val chapterTitle: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val coverUrl: String = "",
    val author: String = "",
    val audiobookTitle: String = "",
)

/**
 * Controller for mirroring official Spotify Premium audiobook playback via
 * Spotify Web API (`/v1/me/audiobooks`, `/v1/audiobooks/{id}`, `/v1/audiobooks/{id}/chapters`)
 * and Spotify Connect / App Remote SDK loopback controls.
 */
object SpotifyAudiobookMirror {
    private const val TAG = "SpotifyAudiobookMirror"
    private const val SPOTIFY_PACKAGE = "com.spotify.music"
    private const val BASE_WEB_API = "https://api.spotify.com/v1"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var syncJob: Job? = null

    private val _state = MutableStateFlow(SpotifyAudiobookState())
    val state: StateFlow<SpotifyAudiobookState> = _state.asStateFlow()

    fun isSpotifyBookUri(uriOrId: String): Boolean =
        uriOrId.startsWith("spotify:audiobook:") || uriOrId.startsWith("spotify:chapter:") ||
            uriOrId.startsWith("sp:") || uriOrId.startsWith("spotify-audiobook:")

    fun cleanBookId(uriOrId: String): String =
        uriOrId.removePrefix("spotify:audiobook:").removePrefix("sp:").removePrefix("spotify-audiobook:").trim()

    /**
     * Fetches saved audiobooks for the current Spotify Premium account (`GET /v1/me/audiobooks`).
     */
    suspend fun fetchSavedAudiobooks(): List<OpenAudiobook> = withContext(Dispatchers.IO) {
        val webApiUrl = "$BASE_WEB_API/me/audiobooks?limit=50"
        val jsonStr = runCatching {
            val api = MyspotiRuntime.api as? app.myspoti.spotify.SpotifyApi
            api?.http?.getJson(webApiUrl)?.toString()
        }.getOrNull()

        if (!jsonStr.isNullOrBlank()) {
            val parsed = parseWebAudiobooksList(jsonStr)
            if (parsed.isNotEmpty()) return@withContext parsed
        }

        // Fallback: load audiobooks via SpotifyApi home/catalog
        runCatching {
            val res = Graph.api.searchAudiobooks("audiobook", offset = 0, limit = 30).first()
            val page = (res as? com.music.spotui.data.api.Response.Success)?.data
            page?.items.orEmpty().map { card ->
                OpenAudiobook(
                    id = "spotify:audiobook:${card.id}",
                    source = OpenAudiobookSource.SPOTIFY,
                    sourceId = card.id,
                    title = card.name,
                    author = card.authors.joinToString(", ").ifBlank { card.publisher },
                    description = card.description,
                    coverUrl = card.coverUri,
                    totalDurationMs = card.durationMs,
                    chapterCount = card.chapterCount,
                    webUrl = "https://open.spotify.com/audiobook/${card.id}",
                )
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Fetches full audiobook detail & chapters from Spotify Web API (`GET /v1/audiobooks/{id}`).
     */
    suspend fun fetchSpotifyAudiobook(bookId: String): OpenAudiobook? = withContext(Dispatchers.IO) {
        val rawId = cleanBookId(bookId)
        if (rawId.isBlank()) return@withContext null

        val webUrl = "$BASE_WEB_API/audiobooks/$rawId"
        val jsonStr = runCatching {
            val api = MyspotiRuntime.api as? app.myspoti.spotify.SpotifyApi
            api?.http?.getJson(webUrl)?.toString()
        }.getOrNull()

        if (!jsonStr.isNullOrBlank()) {
            val parsed = parseWebAudiobookDetail(rawId, jsonStr)
            if (parsed != null) {
                OpenAudiobookClient.remember(parsed)
                return@withContext parsed
            }
        }

        // Fallback to GQL audiobook metadata query via SpotifyApi
        runCatching {
            val uri = "spotify:audiobook:$rawId"
            val api = MyspotiRuntime.api
            val ab = api.podcasts.audiobook(uri)
            val chaptersPage = runCatching { api.podcasts.chapters(uri, 0, 50) }.getOrNull()
            val chapters = chaptersPage?.items.orEmpty().mapIndexed { idx, ep ->
                OpenAudiobookChapter(
                    index = idx,
                    title = ep.name,
                    streamUrl = ep.uri,
                    durationMs = ep.durationMs.toLong(),
                )
            }
            OpenAudiobook(
                id = uri,
                source = OpenAudiobookSource.SPOTIFY,
                sourceId = rawId,
                title = ab.name,
                author = ab.authors.joinToString(", "),
                description = ab.description.orEmpty(),
                coverUrl = ab.images.best(300)?.url.orEmpty(),
                totalDurationMs = chapters.sumOf { it.durationMs },
                chapterCount = chapters.size,
                chapters = chapters,
                webUrl = "https://open.spotify.com/audiobook/$rawId",
            ).also { OpenAudiobookClient.remember(it) }
        }.getOrNull()
    }

    /**
     * Starts mirroring Spotify Audiobook playback through official Spotify App Remote / Connect Web API.
     */
    fun playAudiobook(
        context: Context,
        book: OpenAudiobook,
        startChapterIndex: Int = 0,
        startPositionMs: Long = 0L,
    ) {
        val rawId = cleanBookId(book.id)
        val targetChapter = book.chapters.getOrNull(startChapterIndex.coerceIn(0, book.chapters.lastIndex))
        val chapterUri = targetChapter?.streamUrl ?: "spotify:audiobook:$rawId"

        // Step 1: Cleanly pause local ExoPlayer playback
        LocalPlayer.pause()

        // Step 2: Issue play command to Spotify Connect / Web API
        scope.launch {
            val contextUri = "spotify:audiobook:$rawId"
            val success = sendSpotifyPlayCommand(contextUri, chapterUri, startPositionMs)

            if (!success) {
                // Fallback: Launch official Spotify app via Intent with audiobook URI
                withContext(Dispatchers.Main) {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(contextUri)).apply {
                        setPackage(SPOTIFY_PACKAGE)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(intent) }.onFailure {
                        // Fallback open Spotify in browser / play via web player
                        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com/audiobook/$rawId")).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { context.startActivity(webIntent) }
                    }
                }
            }

            // Step 3: Update local state & start bi-directional state sync
            val speed = LocalAudiobookProgress.getSpeed(book.id)
            _state.value = SpotifyAudiobookState(
                isMirrorActive = true,
                isPlaying = true,
                audiobookId = book.id,
                chapterUri = chapterUri,
                chapterTitle = targetChapter?.title ?: book.title,
                positionMs = startPositionMs,
                durationMs = targetChapter?.durationMs ?: 0L,
                playbackSpeed = speed,
                coverUrl = book.coverUrl,
                author = book.author,
                audiobookTitle = book.title,
            )

            LocalAudiobookProgress.save(
                bookId = book.id,
                chapterUri = chapterUri,
                chapterTitle = targetChapter?.title ?: book.title,
                positionMs = startPositionMs,
                durationMs = targetChapter?.durationMs ?: 0L,
                finished = false,
                playbackSpeed = speed,
            )

            startStateSync(book.id)
        }
    }

    /**
     * Sends `PUT /v1/me/player/play` targeting the active Spotify Connect device / Spotify app.
     */
    private suspend fun sendSpotifyPlayCommand(
        contextUri: String,
        chapterUri: String?,
        positionMs: Long,
    ): Boolean = withContext(Dispatchers.IO) {
        val api = MyspotiRuntime.api as? app.myspoti.spotify.SpotifyApi ?: return@withContext false
        val playPayload = JSONObject().apply {
            put("context_uri", contextUri)
            if (!chapterUri.isNullOrBlank() && chapterUri.startsWith("spotify:chapter:")) {
                put("offset", JSONObject().put("uri", chapterUri))
            }
            if (positionMs > 0L) {
                put("position_ms", positionMs)
            }
        }

        val success = runCatching {
            val res = api.http.sendRaw(
                "PUT",
                "$BASE_WEB_API/me/player/play",
                playPayload.toString().toByteArray(Charsets.UTF_8),
                mapOf("Content-Type" to "application/json"),
            )
            res != null
        }.getOrDefault(false)

        if (!success) {
            // Try triggering via SpotifyPlayer bridge
            runCatching {
                api.player.play(
                    contextUri = contextUri,
                    trackUri = chapterUri,
                    positionMs = positionMs,
                )
                true
            }.getOrDefault(false)
        } else {
            true
        }
    }

    /**
     * Cleanly pauses official Spotify playback (used when ExoPlayer or another source starts).
     */
    fun pauseSpotifyPlayback() {
        if (!_state.value.isMirrorActive && !_state.value.isPlaying) return
        _state.value = _state.value.copy(isPlaying = false)
        scope.launch {
            runCatching {
                val api = MyspotiRuntime.api as? app.myspoti.spotify.SpotifyApi
                api?.http?.sendRaw("PUT", "$BASE_WEB_API/me/player/pause", null, emptyMap())
                    ?: api?.player?.pause()
            }
        }
    }

    /**
     * Resumes mirrored Spotify playback.
     */
    fun resumeSpotifyPlayback() {
        LocalPlayer.pause()
        _state.value = _state.value.copy(isPlaying = true)
        scope.launch {
            runCatching {
                val api = MyspotiRuntime.api as? app.myspoti.spotify.SpotifyApi
                api?.http?.sendRaw("PUT", "$BASE_WEB_API/me/player/play", null, emptyMap())
                    ?: api?.player?.resume()
            }
        }
    }

    /**
     * Periodically polls Spotify active player state to maintain bi-directional sync.
     */
    private fun startStateSync(bookId: String) {
        syncJob?.cancel()
        syncJob = scope.launch {
            while (_state.value.isMirrorActive) {
                delay(1500L)
                val api = MyspotiRuntime.api as? app.myspoti.spotify.SpotifyApi ?: continue
                val curState = api.player.state.value ?: continue
                val isPlay = !curState.isPaused
                val pos = curState.positionMs
                val dur = curState.item?.durationMs ?: _state.value.durationMs

                _state.value = _state.value.copy(
                    isPlaying = isPlay,
                    positionMs = pos,
                    durationMs = dur,
                )

                if (pos > 0L) {
                    LocalAudiobookProgress.save(
                        bookId = bookId,
                        chapterUri = _state.value.chapterUri,
                        chapterTitle = _state.value.chapterTitle,
                        positionMs = pos,
                        durationMs = dur,
                        finished = false,
                        playbackSpeed = _state.value.playbackSpeed,
                    )
                }
            }
        }
    }

    fun stopMirror() {
        syncJob?.cancel()
        _state.value = SpotifyAudiobookState()
    }

    // ── Pure JSON Parsers ──

    internal fun parseWebAudiobooksList(json: String): List<OpenAudiobook> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val items = root.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<OpenAudiobook>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val id = item.optString("id", "")
            val title = item.optString("name", "")
            if (id.isBlank() || title.isBlank()) continue
            val authorsArr = item.optJSONArray("authors")
            val authorsList = ArrayList<String>()
            if (authorsArr != null) {
                for (j in 0 until authorsArr.length()) {
                    authorsArr.optJSONObject(j)?.optString("name")?.let { if (it.isNotBlank()) authorsList.add(it) }
                }
            }
            val images = item.optJSONArray("images")
            val cover = images?.optJSONObject(0)?.optString("url", "").orEmpty()

            out.add(
                OpenAudiobook(
                    id = "spotify:audiobook:$id",
                    source = OpenAudiobookSource.SPOTIFY,
                    sourceId = id,
                    title = title,
                    author = authorsList.joinToString(", "),
                    description = item.optString("html_description", "").ifBlank { item.optString("description", "") },
                    coverUrl = cover,
                    totalDurationMs = 0L,
                    chapterCount = item.optInt("total_chapters", 0),
                    webUrl = "https://open.spotify.com/audiobook/$id",
                )
            )
        }
        return out
    }

    internal fun parseWebAudiobookDetail(rawId: String, json: String): OpenAudiobook? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val id = root.optString("id", rawId).ifBlank { rawId }
        val title = root.optString("name", "")
        if (title.isBlank()) return null

        val authorsArr = root.optJSONArray("authors")
        val authorsList = ArrayList<String>()
        if (authorsArr != null) {
            for (j in 0 until authorsArr.length()) {
                authorsArr.optJSONObject(j)?.optString("name")?.let { if (it.isNotBlank()) authorsList.add(it) }
            }
        }
        val images = root.optJSONArray("images")
        val cover = images?.optJSONObject(0)?.optString("url", "").orEmpty()

        val chaptersObj = root.optJSONObject("chapters")
        val items = chaptersObj?.optJSONArray("items")
        val chaptersList = ArrayList<OpenAudiobookChapter>()

        if (items != null) {
            for (i in 0 until items.length()) {
                val ch = items.optJSONObject(i) ?: continue
                val chId = ch.optString("id", "")
                val chTitle = ch.optString("name", "Chapter ${i + 1}")
                val durMs = ch.optLong("duration_ms", 0L)
                chaptersList.add(
                    OpenAudiobookChapter(
                        index = i,
                        title = chTitle,
                        streamUrl = if (chId.isNotBlank()) "spotify:chapter:$chId" else "spotify:audiobook:$id",
                        durationMs = durMs,
                    )
                )
            }
        }

        return OpenAudiobook(
            id = "spotify:audiobook:$id",
            source = OpenAudiobookSource.SPOTIFY,
            sourceId = id,
            title = title,
            author = authorsList.joinToString(", "),
            description = root.optString("html_description", "").ifBlank { root.optString("description", "") },
            coverUrl = cover,
            totalDurationMs = chaptersList.sumOf { it.durationMs },
            chapterCount = chaptersList.size,
            chapters = chaptersList,
            webUrl = "https://open.spotify.com/audiobook/$id",
        )
    }
}
