package com.music.spotui.data.local

import com.music.spotui.data.entity.ArtistsModel
import com.music.spotui.data.entity.LibraryEntry

/**
 * The chips under "Your Library" (Playlists, By me, Artists, Albums, Podcasts, Audiobooks, Songs),
 * one at a time; tapping the chosen one again shows everything.
 */
enum class LibraryChip { ALL, PLAYLISTS, BY_ME, ARTISTS, ALBUMS, PODCASTS, AUDIOBOOKS, SONGS }

object LibraryChips {
    /** Sentinel id prefix for local audiobook rows displayed inside the Audiobooks Library chip. */
    const val LOCAL_AUDIOBOOK_PREFIX = "local-audiobook-entry:"

    fun isAudiobook(entry: LibraryEntry): Boolean =
        entry.uri.startsWith("spotify:audiobook:") ||
            entry.spotifyId.startsWith(LOCAL_AUDIOBOOK_PREFIX) ||
            entry.uri.startsWith(LocalAudiobookProgress.CONTEXT_PREFIX)

    /** Filters backed by the selected account's implemented library reads. */
    fun supported(chip: LibraryChip, podcasts: Boolean): Boolean =
        chip != LibraryChip.PODCASTS || podcasts

    /**
     * [songIds]: the library ids of the rows that hold songs rather than a playlist (Liked Songs,
     * Local Files, Downloaded). Folders count as playlists. Artists are a separate list, so only
     * the Artists chip keeps them. [myId]: the signed-in account's Spotify user id; "By me" keeps
     * the playlists it owns. Podcasts keeps [podcastIds] and non-audiobook [shows]. Audiobooks
     * keeps unified Spotify + local [audiobooks] (plus any `spotify:audiobook:` entries found in
     * [entries]/[shows]), and keeps audiobooks out of every other specialized filter pill.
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
        audiobooks: List<LibraryEntry> = emptyList(),
    ): Pair<List<LibraryEntry>, List<ArtistsModel>> {
        val visibleEntries = if (podcastsShown) entries else entries.filter {
            (it.spotifyId !in podcastIds && !it.spotifyId.startsWith("show:")) || isAudiobook(it)
        }
        return when (chip) {
            LibraryChip.ALL -> visibleEntries to artists
            LibraryChip.ARTISTS -> emptyList<LibraryEntry>() to artists
            LibraryChip.SONGS -> visibleEntries.filter { it.spotifyId in songIds } to emptyList()
            LibraryChip.PLAYLISTS -> visibleEntries.filter {
                it.spotifyId !in songIds && it.spotifyId !in podcastIds && !isAudiobook(it) && (it.isPlaylist || it.isFolder)
            } to emptyList()
            LibraryChip.BY_ME -> visibleEntries.filter {
                !isAudiobook(it) && myId != null && it.ownerUri == "spotify:user:$myId"
            } to emptyList()
            LibraryChip.PODCASTS -> if (!podcastsShown) emptyList<LibraryEntry>() to emptyList() else {
                val podcastShows = shows.filterNot(::isAudiobook)
                val showIds = podcastShows.mapTo(HashSet()) { it.spotifyId }
                (entries.filter { it.spotifyId in podcastIds && it.spotifyId !in showIds && !isAudiobook(it) } + podcastShows) to emptyList()
            }
            LibraryChip.AUDIOBOOKS -> {
                val fromSources = (audiobooks + shows.filter(::isAudiobook) + entries.filter(::isAudiobook))
                    .distinctBy { it.uri.ifBlank { it.spotifyId } }
                fromSources to emptyList()
            }
            LibraryChip.ALBUMS -> visibleEntries.filter {
                it.spotifyId !in songIds && !isAudiobook(it) && !it.isPlaylist && !it.isFolder
            } to emptyList()
        }
    }

    /** A tap on [tapped] while [current] is chosen. */
    fun toggle(current: LibraryChip, tapped: LibraryChip): LibraryChip = if (current == tapped) LibraryChip.ALL else tapped
}
