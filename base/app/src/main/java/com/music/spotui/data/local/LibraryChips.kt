package com.music.spotui.data.local

import com.music.spotui.data.entity.ArtistsModel
import com.music.spotui.data.entity.LibraryEntry

/**
 * The mutually exclusive filter pills under "Your Library".
 * Tapping an active pill deselects it back to [ALL] (no permanent `All` pill).
 */
enum class LibraryChip { ALL, PLAYLISTS, BY_ME, ARTISTS, ALBUMS, PODCASTS, AUDIOBOOKS, RADIO, SONGS }

object LibraryChips {
    /** Sentinel id prefix for local audiobook rows displayed inside the Audiobooks Library chip. */
    const val LOCAL_AUDIOBOOK_PREFIX = "local-audiobook-entry:"

    fun isAudiobook(entry: LibraryEntry): Boolean =
        entry.uri.startsWith("spotify:audiobook:") ||
            entry.spotifyId.startsWith(LOCAL_AUDIOBOOK_PREFIX) ||
            entry.uri.startsWith(LocalAudiobookProgress.CONTEXT_PREFIX)

    fun isRadio(entry: LibraryEntry): Boolean =
        entry.spotifyId == com.music.spotui.radio.RadioFeaturePref.LIBRARY_ENTRY_ID ||
            entry.spotifyId.startsWith("radio:") ||
            entry.uri.startsWith("audioaura:radio:")

    /** Filters backed by the selected account's implemented library reads. */
    fun supported(chip: LibraryChip, podcasts: Boolean): Boolean =
        chip != LibraryChip.PODCASTS || podcasts

    /**
     * [songIds]: library ids holding songs (Liked Songs, Local Files, Downloaded).
     * Folders count as playlists. Audiobooks is strictly scoped to Spotify + local Audiobook items
     * (never mixing in YouTube videos or live radio streams). Radio keeps only live radio items.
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
        radioEntries: List<LibraryEntry> = emptyList(),
    ): Pair<List<LibraryEntry>, List<ArtistsModel>> {
        val visibleEntries = if (podcastsShown) entries else entries.filter {
            (it.spotifyId !in podcastIds && !it.spotifyId.startsWith("show:")) || isAudiobook(it)
        }
        return when (chip) {
            LibraryChip.ALL -> visibleEntries to artists
            LibraryChip.ARTISTS -> emptyList<LibraryEntry>() to artists
            LibraryChip.SONGS -> visibleEntries.filter { it.spotifyId in songIds && !isRadio(it) } to emptyList()
            LibraryChip.PLAYLISTS -> visibleEntries.filter {
                it.spotifyId !in songIds && it.spotifyId !in podcastIds && !isAudiobook(it) && !isRadio(it) &&
                    (it.isPlaylist || it.isFolder)
            } to emptyList()
            LibraryChip.BY_ME -> visibleEntries.filter {
                !isAudiobook(it) && !isRadio(it) && myId != null && it.ownerUri == "spotify:user:$myId"
            } to emptyList()
            LibraryChip.PODCASTS -> if (!podcastsShown) emptyList<LibraryEntry>() to emptyList() else {
                val podcastShows = shows.filterNot { isAudiobook(it) || isRadio(it) }
                val showIds = podcastShows.mapTo(HashSet()) { it.spotifyId }
                (entries.filter {
                    it.spotifyId in podcastIds && it.spotifyId !in showIds && !isAudiobook(it) && !isRadio(it)
                } + podcastShows) to emptyList()
            }
            LibraryChip.AUDIOBOOKS -> {
                val fromSources = (audiobooks + shows.filter(::isAudiobook) + entries.filter(::isAudiobook))
                    .filterNot { isRadio(it) || it.uri.startsWith("audioaura:yt:") || it.uri.startsWith("youtube:") }
                    .distinctBy { it.uri.ifBlank { it.spotifyId } }
                fromSources to emptyList()
            }
            LibraryChip.RADIO -> {
                val combined = (radioEntries + entries.filter(::isRadio))
                    .distinctBy { it.uri.ifBlank { it.spotifyId } }
                combined to emptyList()
            }
            LibraryChip.ALBUMS -> visibleEntries.filter {
                it.spotifyId !in songIds && !isAudiobook(it) && !isRadio(it) && !it.isPlaylist && !it.isFolder
            } to emptyList()
        }
    }

    /** A tap on [tapped] while [current] is chosen. */
    fun toggle(current: LibraryChip, tapped: LibraryChip): LibraryChip =
        if (current == tapped) LibraryChip.ALL else tapped
}
