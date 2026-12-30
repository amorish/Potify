package com.music.spotui.data.preferences

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/** A locally blocked artist ("Don't play this artist"), kept on this phone and enforced immediately. */
data class BlockedArtist(val id: String, val name: String, val imageUri: String = "")

/** Pure JVM matching logic so every credited artist (comma, feat, &, x) is checked consistently. */
object BlockedArtistMatcher {
    private val diacriticsRegex = Regex("""\p{M}+""")
    private val splitRegex = Regex("""\s*(?:,|&|\b(?:feat|ft)(?:\.|\b)|\bfeaturing\b|\bwith\b|\bx\b|\u00d7)\s*""", RegexOption.IGNORE_CASE)
    private val spaceRegex = Regex("""\s+""")

    fun normalize(name: String): String =
        spaceRegex.replace(
            diacriticsRegex.replace(Normalizer.normalize(name, Normalizer.Form.NFD), "").lowercase(Locale.ROOT).trim(),
            " ",
        )

    fun credits(singer: String): List<String> =
        if (singer.isBlank()) emptyList()
        else splitRegex.split(singer).map(::normalize).filter { it.isNotBlank() }

    fun matches(singer: String, blockedNames: Set<String>): Boolean {
        if (blockedNames.isEmpty() || singer.isBlank()) return false
        val full = normalize(singer)
        if (full in blockedNames) return true
        return credits(singer).any { it in blockedNames }
    }
}

/**
 * Locally blocked artists, complementing Spotify's server-side `setArtistBanned`:
 * skipped in local/extension playback ([com.music.spotui.di.LocalPlayer]), filtered out of
 * Smart Shuffle recommendations, autoplay/playlist radio, and the Clips discovery feed.
 * Managed alongside Hidden songs in Settings > Library.
 */
object BlockedArtists {
    private const val PREF = "BlockedArtists"
    private const val KEY = "artists"

    var artists by mutableStateOf(load(com.music.spotui.di.Graph.app))
        private set
    private var ids by mutableStateOf(artists.mapNotNull { it.id.takeIf(String::isNotBlank) }.toSet())
    private var names by mutableStateOf(artists.mapNotNull { BlockedArtistMatcher.normalize(it.name).takeIf(String::isNotBlank) }.toSet())

    fun isBlockedId(artistId: String): Boolean =
        artistId.isNotBlank() && artistId.substringAfterLast(':') in ids

    fun isBlockedCredit(singer: String, artistId: String = ""): Boolean {
        if (artistId.isNotBlank() && isBlockedId(artistId)) return true
        return BlockedArtistMatcher.matches(singer, names)
    }

    fun blockedNames(): Set<String> = names

    fun block(context: Context, artistId: String, name: String, imageUri: String = "") {
        val cleanId = artistId.substringAfterLast(':').trim()
        val cleanName = name.trim()
        if (cleanId.isBlank() && cleanName.isBlank()) return
        if (cleanId.isNotBlank() && cleanId in ids) return
        val normName = BlockedArtistMatcher.normalize(cleanName)
        if (cleanId.isBlank() && normName in names) return
        val entry = BlockedArtist(cleanId, cleanName.ifBlank { cleanId }, imageUri)
        val filtered = artists.filterNot {
            (cleanId.isNotBlank() && it.id == cleanId) ||
                (normName.isNotBlank() && BlockedArtistMatcher.normalize(it.name) == normName)
        }
        set(context, listOf(entry) + filtered)
    }

    fun unblock(context: Context, artistId: String = "", name: String = "") {
        val cleanId = artistId.substringAfterLast(':').trim()
        val normName = BlockedArtistMatcher.normalize(name)
        set(
            context,
            artists.filterNot {
                (cleanId.isNotBlank() && it.id == cleanId) ||
                    (normName.isNotBlank() && BlockedArtistMatcher.normalize(it.name) == normName)
            },
        )
    }

    private fun set(context: Context, list: List<BlockedArtist>) {
        artists = list
        ids = list.mapNotNull { it.id.takeIf(String::isNotBlank) }.toSet()
        names = list.mapNotNull { BlockedArtistMatcher.normalize(it.name).takeIf(String::isNotBlank) }.toSet()
        val arr = JSONArray().also { a ->
            list.forEach {
                a.put(
                    JSONObject()
                        .put("id", it.id)
                        .put("name", it.name)
                        .put("image", it.imageUri),
                )
            }
        }
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    private fun load(context: Context): List<BlockedArtist> {
        val raw = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                BlockedArtist(o.optString("id"), o.optString("name"), o.optString("image"))
            }
        }.getOrDefault(emptyList())
    }
}
