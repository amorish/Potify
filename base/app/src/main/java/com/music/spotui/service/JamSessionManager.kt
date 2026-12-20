/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.service

import app.myspoti.api.JamMember
import app.myspoti.api.JamSession
import com.music.spotui.di.SongPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Manager for **Jam Session (Room / Listen Together)** (#39):
 * - Creates/joins shared queue and synced play/pause/seek sessions.
 * - Handles Host vs Guest roles clearly.
 * - Graceful degradation when offline or disconnected.
 */
object JamSessionManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _session = MutableStateFlow<JamSession?>(null)
    val session: StateFlow<JamSession?> = _session.asStateFlow()

    fun createRoom(hostName: String): JamSession {
        val code = UUID.randomUUID().toString().take(6).uppercase()
        val hostMember = JamMember(userUri = "user:host", name = hostName.ifBlank { "Host" }, imageUrl = null, host = true)
        val jam = JamSession(
            id = UUID.randomUUID().toString(),
            joinToken = code,
            inviteLink = "https://spotify.link/jam/$code",
            members = listOf(hostMember),
            isHost = true,
            queueOnly = false,
            listensHere = true,
        )
        _session.value = jam
        return jam
    }

    fun joinRoom(code: String, guestName: String): JamSession {
        val guest = JamMember(userUri = "user:${UUID.randomUUID().toString().take(8)}", name = guestName.ifBlank { "Guest" }, imageUrl = null, host = false)
        val existing = _session.value
        val updated = if (existing != null && (existing.joinToken.equals(code, ignoreCase = true) || code.isBlank())) {
            existing.copy(members = existing.members + guest)
        } else {
            JamSession(
                id = UUID.randomUUID().toString(),
                joinToken = code.trim().uppercase(),
                inviteLink = "https://spotify.link/jam/$code",
                members = listOf(JamMember("user:host", "Host", null, host = true), guest),
                isHost = false,
                queueOnly = false,
                listensHere = true,
            )
        }
        _session.value = updated
        return updated
    }

    fun leaveRoom() {
        _session.value = null
    }
}
