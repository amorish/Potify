package com.music.spotui.data.api

import com.music.spotui.data.entity.SongsModel
import com.music.spotui.ui.vibes.VibesFeedLogic

/**
 * Pure JVM duplicate detector for playlists: groups either exact track-ID duplicates or
 * canonical title + primary-artist duplicates (remasters, deluxe/anniversary editions, etc.),
 * picking the cleanest preferred copy to keep by default.
 */
object PlaylistDuplicates {
    data class Item(val index: Int, val song: SongsModel, val isExactDuplicate: Boolean)

    data class Group(
        val key: String,
        val exact: Boolean,
        val items: List<Item>,
        val defaultKeepIndex: Int,
    )

    private val variantPenaltyRegex = Regex(
        """\b(?:remaster(?:ed)?|deluxe|expanded|anniversary|re-?release|bonus|special edition|slowed|sped up|super speed|nightcore|daycore|radio edit|demo|karaoke|instrumental)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun scan(
        tracks: List<SongsModel>,
        exactOnly: Boolean = false,
        likedIds: Set<String> = emptySet(),
    ): List<Group> {
        val buckets = LinkedHashMap<String, MutableList<Pair<Int, SongsModel>>>()
        tracks.forEachIndexed { idx, song ->
            val id = song.spotifyTrackId
            val key = if (exactOnly) {
                if (id.isBlank()) return@forEachIndexed
                "id:$id"
            } else {
                val canon = VibesFeedLogic.canonicalTrackKey(song.title, song.singer)
                when {
                    canon.isNotBlank() -> "canon:$canon"
                    id.isNotBlank() -> "id:$id"
                    else -> return@forEachIndexed
                }
            }
            buckets.getOrPut(key) { ArrayList() }.add(idx to song)
        }
        return buckets.entries.mapNotNull { (key, entries) ->
            if (entries.size < 2) return@mapNotNull null
            val allSameId = entries.map { it.second.spotifyTrackId }.distinct().size == 1
            val stableKey = if (allSameId && entries.first().second.spotifyTrackId.isNotBlank()) "id:${entries.first().second.spotifyTrackId}" else key
            val keepPos = entries.minByOrNull { (idx, s) -> keepScore(idx, s, likedIds) }?.first ?: entries.first().first
            val idCounts = entries.groupingBy { it.second.spotifyTrackId }.eachCount()
            val items = entries.map { (idx, s) ->
                Item(index = idx, song = s, isExactDuplicate = (idCounts[s.spotifyTrackId] ?: 0) > 1 && s.spotifyTrackId.isNotBlank())
            }
            Group(key = stableKey, exact = allSameId, items = items, defaultKeepIndex = keepPos)
        }
    }

    /** Lower score wins as the copy to keep. */
    private fun keepScore(index: Int, song: SongsModel, likedIds: Set<String>): Long {
        val likedPenalty = if (song.spotifyTrackId in likedIds) 0L else 1_000_000L
        val variantPenalty = if (variantPenaltyRegex.containsMatchIn(song.title)) 100_000L else 0L
        val lengthPenalty = song.title.length.coerceAtMost(200) * 10L
        return likedPenalty + variantPenalty + lengthPenalty + index
    }
}
