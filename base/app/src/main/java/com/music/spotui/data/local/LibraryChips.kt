package com.music.spotui.data.local

import com.music.spotui.data.entity.ArtistsModel
import com.music.spotui.data.entity.LibraryEntry

/**
 * The chips under "Your Library" (Playlists, By me, Artists, Albums, Podcasts, Songs), like the
 * official app's filter row: one at a time, tapping the chosen one again shows everything.
 */
enum class LibraryChip { ALL, PLAYLISTS, BY_ME, ARTISTS, ALBUMS, PODCASTS, SONGS }

object LibraryChips {
    /** Filters backed by the selected account's implemented library reads. */
    fun supported(chip: LibraryChip, podcasts: Boolean): Boolean =
        chip != LibraryChip.PODCASTS || podcasts

    /** True for Spotify's "Your Episodes" collection row (by id or title). */
    fun isYourEpisodes(entry: LibraryEntry, podcastIds: Set<String> = emptySet()): Boolean =
        entry.spotifyId in podcastIds || (entry.isPlaylist && entry.name.equals("Your Episodes", ignoreCase = true))

    /**
     * [songIds]: the library ids of the rows that hold songs rather than a playlist (Liked Songs,
     * Local Files, Downloaded, Cached). [otherIds]: utility entries (e.g. Live Radio) shown only
     * under ALL. Folders count as playlists, as they sit among them in Spotify.
     * Artists are a separate list, so only the Artists chip keeps them. [myId]: the signed-in
     * account's Spotify user id; "By me" keeps the playlists it owns (a folder is not owned by
     * anyone, so it is left out). Podcasts keeps the rows of [podcastIds] (Your Episodes) and
     * then every followed show of [shows], which are read apart from the library list.
     * [showEpisodes]: hides "Your Episodes" when no episode is saved.
     */
    fun apply(
        chip: LibraryChip,
        entries: List<LibraryEntry>,
        artists: List<ArtistsModel>,
        songIds: Set<String>,
        myId: String? = null,
        shows: List<LibraryEntry> = emptyList(),
        podcastIds: Set<String> = emptySet(),
        podcastsShown: Boolean = true,
        showEpisodes: Boolean = true,
        otherIds: Set<String> = emptySet(),
    ): Pair<List<LibraryEntry>, List<ArtistsModel>> {
        val normMyId = myId?.substringAfterLast(':')?.trim().orEmpty()
        val visibleEntries = entries.filter { e ->
            if (!podcastsShown && (e.spotifyId in podcastIds || e.spotifyId.startsWith("show:"))) return@filter false
            if (!showEpisodes && isYourEpisodes(e, podcastIds)) return@filter false
            true
        }
        return when (chip) {
            LibraryChip.ALL -> visibleEntries to artists
            LibraryChip.ARTISTS -> emptyList<LibraryEntry>() to artists
            LibraryChip.SONGS -> visibleEntries.filter { it.spotifyId in songIds && it.spotifyId !in otherIds } to emptyList()
            LibraryChip.PLAYLISTS -> visibleEntries.filter {
                it.spotifyId !in songIds && it.spotifyId !in otherIds &&
                    !isYourEpisodes(it, podcastIds) &&
                    (it.isPlaylist || it.isFolder)
            } to emptyList()
            LibraryChip.BY_ME -> visibleEntries.filter { e ->
                if (normMyId.isEmpty() || e.isFolder || e.spotifyId in songIds || e.spotifyId in otherIds || isYourEpisodes(e, podcastIds)) return@filter false
                val owner = e.ownerUri.trim()
                owner.equals("spotify:user:$normMyId", ignoreCase = true) ||
                    owner.equals(normMyId, ignoreCase = true)
            } to emptyList()
            LibraryChip.PODCASTS -> if (!podcastsShown) emptyList<LibraryEntry>() to emptyList()
                else (visibleEntries.filter { isYourEpisodes(it, podcastIds) } + shows)
                    .distinctBy { it.spotifyId } to emptyList()
            LibraryChip.ALBUMS -> visibleEntries.filter {
                it.spotifyId !in songIds && it.spotifyId !in otherIds &&
                    !it.isPlaylist && !it.isFolder &&
                    !isYourEpisodes(it, podcastIds) &&
                    !it.spotifyId.startsWith("show:")
            } to emptyList()
        }
    }

    /** A tap on [tapped] while [current] is chosen. */
    fun toggle(current: LibraryChip, tapped: LibraryChip): LibraryChip = if (current == tapped) LibraryChip.ALL else tapped
}
