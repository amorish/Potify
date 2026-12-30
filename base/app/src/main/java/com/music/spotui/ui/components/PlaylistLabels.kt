package com.music.spotui.ui.components

import java.util.Locale

/**
 * Pure JVM helpers ensuring "Made for you" playlists are labeled distinctly from plain editorial
 * "Spotify" playlists and preventing duplicate "Playlist • Playlist • Spotify" strings.
 */
object PlaylistLabels {
    /** True when a Spotify-owned playlist is a personalized "Made for you" mix / radio / daylist. */
    fun isSpotifyMadeForYou(name: String, owner: String = "", ownerUri: String = ""): Boolean {
        val normOwner = owner.trim()
        val spotifyOwned = ownerUri.equals("spotify:user:spotify", ignoreCase = true) ||
            normOwner.equals("Spotify", ignoreCase = true) ||
            normOwner.equals("Made for you", ignoreCase = true) ||
            normOwner.startsWith("Made for ", ignoreCase = true) ||
            (ownerUri.isBlank() && normOwner.isBlank())
        if (!spotifyOwned) return false
        val n = name.trim().lowercase(Locale.ROOT)
        if (n.isEmpty()) return false
        return n.endsWith(" mix") ||
            n.contains("daily mix") ||
            n.contains("discover weekly") ||
            n.contains("release radar") ||
            n.contains("daylist") ||
            n.contains("on repeat") ||
            n.contains("repeat rewind") ||
            n.contains("time capsule") ||
            n.startsWith("made for ") ||
            n.endsWith(" radio")
    }

    /** Strips duplicated leading `"Playlist • "` / `"Playlist"` prefixes and returns the creator/owner only. */
    fun extractOwner(rawSubtitle: String, playlistWord: String): String {
        var s = rawSubtitle.trim()
        val prefixes = listOf(playlistWord, "Playlist")
        var stripped = true
        while (stripped && s.isNotEmpty()) {
            stripped = false
            for (p in prefixes) {
                when {
                    s.equals(p, ignoreCase = true) -> { s = ""; stripped = true }
                    s.startsWith("$p • ", ignoreCase = true) -> { s = s.substring(p.length + 3).trim(); stripped = true }
                    s.startsWith("$p · ", ignoreCase = true) -> { s = s.substring(p.length + 3).trim(); stripped = true }
                }
            }
        }
        return s
    }

    /** Builds clean Spotify-style playlist row subtitle (`Playlist`, `Playlist • Spotify`, `Playlist • Spotify • Made for you`). */
    fun searchSubtitle(
        rawSubtitle: String,
        playlistName: String,
        playlistWord: String,
        madeForYouWord: String,
    ): String {
        val owner = extractOwner(rawSubtitle, playlistWord)
        val madeForYou = isSpotifyMadeForYou(playlistName, owner)
        return when {
            madeForYou && (owner.isBlank() || owner.equals("Spotify", ignoreCase = true) || owner.equals(madeForYouWord, ignoreCase = true)) ->
                "$playlistWord • Spotify • $madeForYouWord"
            madeForYou -> "$playlistWord • $owner • $madeForYouWord"
            owner.isNotBlank() -> "$playlistWord • $owner"
            else -> playlistWord
        }
    }
}
