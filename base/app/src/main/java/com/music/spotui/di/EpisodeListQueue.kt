/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.di

import com.music.spotui.data.entity.SongsModel

internal class EpisodeQueuePlan(
    val contextUri: String,
    val contextName: String,
    episodes: List<SongsModel>,
    initialIndex: Int,
) {
    private val entries = episodes.toMutableList()

    var index: Int = initialIndex.coerceIn(0, (entries.size - 1).coerceAtLeast(0))
        private set

    fun items(): List<SongsModel> = entries.toList()

    fun current(): SongsModel? = entries.getOrNull(index)

    fun prevSong(): SongsModel? = entries.getOrNull(index - 1)

    fun nextSong(): SongsModel? = entries.getOrNull(index + 1)

    fun upcoming(): List<SongsModel> =
        if (index + 1 < entries.size) entries.subList(index + 1, entries.size).toList() else emptyList()

    fun stepForward(repeatMode: Int): SongsModel? {
        if (entries.isEmpty()) return null
        val next = when {
            index + 1 < entries.size -> index + 1
            repeatMode == 1 -> 0
            else -> return null
        }
        index = next
        return entries[index]
    }

    fun stepBackward(repeatMode: Int): SongsModel? {
        if (entries.isEmpty()) return null
        val prev = when {
            index > 0 -> index - 1
            repeatMode == 1 -> entries.lastIndex
            else -> return null
        }
        index = prev
        return entries[index]
    }

    fun jumpTo(targetIndex: Int): SongsModel? {
        if (targetIndex !in entries.indices) return null
        index = targetIndex
        return entries[index]
    }

    fun removeAt(targetIndex: Int): Boolean {
        if (targetIndex !in entries.indices || targetIndex == index) return false
        entries.removeAt(targetIndex)
        if (targetIndex < index) index--
        return true
    }

    fun reorderUpcoming(fromIndex: Int, targetIndex: Int, after: Boolean): Boolean {
        if (fromIndex <= index || targetIndex <= index) return false
        if (fromIndex !in entries.indices || targetIndex !in entries.indices || fromIndex == targetIndex) return false
        val moved = entries.removeAt(fromIndex)
        val adjustedTarget = if (fromIndex < targetIndex) targetIndex - 1 else targetIndex
        val insertAt = (if (after) adjustedTarget + 1 else adjustedTarget).coerceIn(index + 1, entries.size)
        entries.add(insertAt, moved)
        return true
    }

    fun insertNext(episode: SongsModel) {
        if (entries.isEmpty()) {
            entries.add(episode)
            index = 0
        } else {
            entries.add((index + 1).coerceAtMost(entries.size), episode)
        }
    }

    fun append(episode: SongsModel) {
        entries.add(episode)
    }
}

object EpisodeListQueue {
    const val UID_PREFIX = "eplist:"
    const val NEW_EPISODES_CONTEXT_URI = "spotify:collection:new-episodes"

    @Volatile private var plan: EpisodeQueuePlan? = null
    @Volatile internal var dispatching: Boolean = false
    @Volatile private var expectedUri: String = ""
    @Volatile private var sawPlayingCurrent: Boolean = false
    @Volatile private var lastAdvancedKey: String = ""
    internal var playStarter: (String, List<SongsModel>) -> Unit = { arg, items ->
        SongPlayer.playSong(
            arg,
            songs = items,
            askExtensions = false,
            alone = true,
        )
    }

    val active: Boolean get() = plan != null

    internal fun currentPlan(): EpisodeQueuePlan? = plan

    fun start(
        episodes: List<SongsModel>,
        startIndex: Int,
        contextName: String,
        contextUri: String = NEW_EPISODES_CONTEXT_URI,
        excludePlayed: ((SongsModel) -> Boolean)? = null,
    ) {
        val picked = episodes.getOrNull(startIndex) ?: return
        val playable = episodes.filterIndexed { idx, item ->
            item.url.isNotBlank() &&
                (excludePlayed == null || idx == startIndex || !excludePlayed(item))
        }
        if (playable.isEmpty()) return
        val pickedArg = playArgOf(picked)
        val resolvedStart = playable.indexOfFirst { playArgOf(it) == pickedArg }.let {
            if (it >= 0) it else playable.indexOfFirst { item -> item.id == picked.id }.coerceAtLeast(0)
        }
        MixedPlaylistQueue.clear()
        val nextPlan = EpisodeQueuePlan(contextUri, contextName, playable, resolvedStart)
        plan = nextPlan
        lastAdvancedKey = ""
        playCurrent(nextPlan)
    }

    fun clear() {
        if (dispatching) return
        plan = null
        expectedUri = ""
        sawPlayingCurrent = false
        lastAdvancedKey = ""
    }

    fun toEngineQueue(): SongPlayer.EngineQueue? {
        val p = plan ?: return null
        val cur = p.current() ?: return null
        val nextItems = p.upcoming().mapIndexed { offset, s ->
            SongPlayer.QueueItem(s, spotifyUriOf(s), "$UID_PREFIX${p.index + 1 + offset}", "")
        }
        return SongPlayer.EngineQueue(
            current = cur,
            queued = emptyList(),
            nextUp = nextItems,
            nextUpLabel = p.contextName,
        )
    }

    fun patchNowPlaying(np: SongPlayer.NowPlaying): SongPlayer.NowPlaying {
        val p = plan ?: return np
        return np.copy(
            contextUri = p.contextUri,
            contextName = p.contextName,
            prev = p.prevSong(),
            next = p.nextSong(),
        )
    }

    fun step(forward: Boolean): Boolean {
        val p = plan ?: return false
        val repeatMode = SongPlayer.repeatMode.value
        val next = if (forward) p.stepForward(repeatMode) else p.stepBackward(repeatMode)
        if (next == null) {
            clear()
            return false
        }
        lastAdvancedKey = ""
        playCurrent(p)
        return true
    }

    fun jumpToQueueItem(uid: String): Boolean {
        val p = plan ?: return false
        if (!uid.startsWith(UID_PREFIX)) return false
        val target = uid.removePrefix(UID_PREFIX).toIntOrNull() ?: return false
        if (p.jumpTo(target) == null) return false
        lastAdvancedKey = ""
        playCurrent(p)
        return true
    }

    fun removeQueueItem(uid: String): Boolean {
        val p = plan ?: return false
        if (!uid.startsWith(UID_PREFIX)) return false
        val target = uid.removePrefix(UID_PREFIX).toIntOrNull() ?: return false
        if (!p.removeAt(target)) return false
        Graph.currentSongState.updateQueue(p.items())
        SongPlayer.publishEpisodeQueue()
        return true
    }

    fun reorderQueueItem(itemUid: String, targetUid: String, after: Boolean): Boolean {
        val p = plan ?: return false
        if (!itemUid.startsWith(UID_PREFIX) || !targetUid.startsWith(UID_PREFIX)) return false
        val from = itemUid.removePrefix(UID_PREFIX).toIntOrNull() ?: return false
        val to = targetUid.removePrefix(UID_PREFIX).toIntOrNull() ?: return false
        if (!p.reorderUpcoming(from, to, after)) return false
        Graph.currentSongState.updateQueue(p.items())
        SongPlayer.publishEpisodeQueue()
        return true
    }

    fun playNext(episode: SongsModel): Boolean {
        val p = plan ?: return false
        if (episode.url.isBlank()) return false
        p.insertNext(episode)
        Graph.currentSongState.updateQueue(p.items())
        SongPlayer.publishEpisodeQueue()
        return true
    }

    fun enqueue(episode: SongsModel): Boolean {
        val p = plan ?: return false
        if (episode.url.isBlank()) return false
        p.append(episode)
        Graph.currentSongState.updateQueue(p.items())
        SongPlayer.publishEpisodeQueue()
        return true
    }

    fun onNativeContextEnded(endedUri: String): Boolean {
        val p = plan ?: return false
        if (dispatching || LocalPlayer.active.value) return false
        val target = expectedUri
        if (target.isNotBlank() && endedUri.isNotBlank() && endedUri != target) return false
        SongPlayer.postMain {
            val activePlan = plan
            if (activePlan === p && !dispatching && !LocalPlayer.active.value) {
                advanceAfterEnd(activePlan, "native_end:${activePlan.index}:$endedUri")
            }
        }
        return true
    }

    fun onSpotifyState(
        uri: String,
        isPaused: Boolean,
        wasPlaying: Boolean,
        positionMs: Long,
        predictedMs: Long,
        durationMs: Long,
    ) {
        val p = plan ?: return
        if (dispatching || LocalPlayer.active.value) return
        val target = expectedUri.ifBlank { return }
        if (uri == target) {
            if (!isPaused) {
                sawPlayingCurrent = true
            }
            val endedAtTail = sawPlayingCurrent &&
                wasPlaying &&
                isPaused &&
                ((durationMs > 0L && predictedMs >= durationMs - 2_500L) || (positionMs == 0L && predictedMs > 5_000L))
            if (endedAtTail) {
                advanceAfterEnd(p, "end:${p.index}:$uri")
            }
            return
        }
        if (sawPlayingCurrent && uri.isNotBlank() && uri != target) {
            advanceAfterEnd(p, "rollover:${p.index}:$uri")
        }
    }

    private fun advanceAfterEnd(p: EpisodeQueuePlan, key: String) {
        if (lastAdvancedKey == key) return
        lastAdvancedKey = key
        val next = p.stepForward(SongPlayer.repeatMode.value)
        if (next == null) {
            clear()
            return
        }
        playCurrent(p)
    }

    private fun playCurrent(p: EpisodeQueuePlan) {
        val entry = p.current() ?: return
        expectedUri = spotifyUriOf(entry)
        sawPlayingCurrent = false
        com.music.spotui.data.preferences.PodcastPrefs.recordEpisodeProgress(entry)
        dispatching = true
        try {
            Graph.currentSongState.updateQueue(p.items())
            Graph.currentSongState.updateSongState(
                coverUri = entry.coverUri,
                title = entry.title,
                singer = entry.singer,
                playingState = true,
                songId = entry.id,
                songIndex = p.index,
                album = entry.album,
            )
            playStarter(playArgOf(entry), p.items())
            SongPlayer.publishEpisodeQueue()
        } finally {
            dispatching = false
        }
    }

    internal fun spotifyUriOf(song: SongsModel): String = when {
        song.url.startsWith("spotify:") -> song.url
        song.url.startsWith("episode:") || song.url.startsWith("chapter:") -> "spotify:${song.url}"
        else -> "spotify:episode:${song.url.substringAfterLast(':')}"
    }

    internal fun playArgOf(song: SongsModel): String = when {
        song.url.startsWith("episode:") || song.url.startsWith("chapter:") -> song.url
        song.url.startsWith("spotify:chapter:") -> "chapter:${song.url.substringAfterLast(':')}"
        else -> "episode:${song.url.substringAfterLast(':')}"
    }
}
