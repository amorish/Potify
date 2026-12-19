package com.music.spotui.data.local

import com.music.spotui.data.entity.LibraryEntry
import com.music.spotui.data.entity.SongsModel

/**
 * Centralized classifier separating AUDIOBOOK / CHAPTER, PODCAST / EPISODE, RADIO, and MUSIC.
 * Ensures audiobooks and book chapters never leak into Podcasts, New Episodes, or podcast-only queues.
 */
object SpokenWordClassifier {

    private const val SPOTIFY_AUDIOBOOK_PREFIX = "spotify:audiobook:"
    private const val SPOTIFY_CHAPTER_PREFIX = "spotify:chapter:"
    private const val SPOTIFY_EPISODE_PREFIX = "spotify:episode:"
    private const val SPOTIFY_SHOW_PREFIX = "spotify:show:"
    private const val AUDIOBOOK_PREFIX = "audiobook:"
    private const val CHAPTER_PREFIX = "chapter:"
    private const val EPISODE_PREFIX = "episode:"
    private const val SHOW_PREFIX = "show:"
    private const val LOCAL_AUDIOBOOK_PREFIX = LibraryChips.LOCAL_AUDIOBOOK_PREFIX
    private const val CONTEXT_AUDIOBOOK_PREFIX = LocalAudiobookProgress.CONTEXT_PREFIX

    fun isAudiobook(
        uri: String = "",
        spotifyId: String = "",
        source: ListenHistory.Source? = null,
        isAudiobookFlag: Boolean = false,
    ): Boolean {
        if (isAudiobookFlag || source == ListenHistory.Source.AUDIOBOOK) return true
        val u = uri.trim()
        val id = spotifyId.trim()
        return u.startsWith(SPOTIFY_AUDIOBOOK_PREFIX) ||
            u.startsWith(SPOTIFY_CHAPTER_PREFIX) ||
            u.startsWith(CONTEXT_AUDIOBOOK_PREFIX) ||
            u.startsWith("audioaura:local-audiobook:") ||
            u.startsWith("audioaura:audiobook:") ||
            u.startsWith(AUDIOBOOK_PREFIX) ||
            u.startsWith(CHAPTER_PREFIX) ||
            u.startsWith("local_audiobook:") ||
            u.startsWith("local-audiobook:") ||
            id.startsWith(LOCAL_AUDIOBOOK_PREFIX) ||
            id.startsWith("audiobook:") ||
            id.startsWith("chapter:")
    }

    fun isAudiobook(entry: LibraryEntry): Boolean =
        isAudiobook(uri = entry.uri, spotifyId = entry.spotifyId)

    private val localAudiobookPathRegex = Regex(
        """(?i)(audiobooks?|audio ?books?|livres? audio|hörbücher|hörbuch|audiolibros?|audiolibri)"""
    )

    fun isLocalAudiobook(folder: String, fileName: String, isAudiobookFlag: Boolean = false): Boolean {
        if (isAudiobookFlag) return true
        if (fileName.endsWith(".m4b", ignoreCase = true)) return true
        return folder.split('/').any { seg ->
            val clean = seg.trim()
            clean.isNotEmpty() && localAudiobookPathRegex.matches(clean)
        }
    }

    fun isAudiobook(song: SongsModel): Boolean =
        song.isChapter || isAudiobook(
            uri = song.url,
            spotifyId = song.showId,
        )

    fun isRadio(
        uri: String = "",
        spotifyId: String = "",
        source: ListenHistory.Source? = null,
        isRadioFlag: Boolean = false,
    ): Boolean {
        if (isRadioFlag || source == ListenHistory.Source.RADIO) return true
        val u = uri.trim()
        val id = spotifyId.trim()
        return id == com.music.spotui.radio.RadioFeaturePref.LIBRARY_ENTRY_ID ||
            id.startsWith("radio:") ||
            id.startsWith("ytlive-") ||
            u.startsWith("radio:") ||
            u.startsWith("audioaura:radio:") ||
            u.startsWith("ytlive://") ||
            u.startsWith("local-radio:")
    }

    fun isRadio(entry: LibraryEntry): Boolean =
        isRadio(uri = entry.uri, spotifyId = entry.spotifyId)

    fun isPodcast(
        uri: String = "",
        spotifyId: String = "",
        source: ListenHistory.Source? = null,
        isPodcastFlag: Boolean = false,
        speechFlag: Boolean = false,
    ): Boolean {
        if (isAudiobook(uri, spotifyId, source) || isRadio(uri, spotifyId, source)) return false
        if (isPodcastFlag || speechFlag || source == ListenHistory.Source.PODCAST) return true
        val u = uri.trim()
        val id = spotifyId.trim()
        return u.startsWith(SPOTIFY_EPISODE_PREFIX) ||
            u.startsWith(EPISODE_PREFIX) ||
            u.startsWith(SPOTIFY_SHOW_PREFIX) ||
            u.startsWith(SHOW_PREFIX) ||
            id.startsWith(EPISODE_PREFIX) ||
            id.startsWith(SHOW_PREFIX)
    }

    fun isPodcast(entry: LibraryEntry): Boolean =
        isPodcast(uri = entry.uri, spotifyId = entry.spotifyId)

    fun isPodcast(song: SongsModel): Boolean =
        song.isEpisode || (
            !isAudiobook(song) && isPodcast(
                uri = song.url,
                spotifyId = song.showId,
            )
        )

    fun isPodcastShow(spotifyId: String, uri: String = ""): Boolean {
        if (isAudiobook(uri = uri, spotifyId = spotifyId) || isRadio(uri = uri, spotifyId = spotifyId)) return false
        val id = spotifyId.trim()
        val u = uri.trim()
        return id.startsWith(SHOW_PREFIX) || u.startsWith(SPOTIFY_SHOW_PREFIX)
    }

    fun isPodcastEpisode(song: SongsModel): Boolean {
        if (isAudiobook(song) || isRadio(uri = song.url)) return false
        val u = song.url.trim()
        return song.isEpisode || u.startsWith(EPISODE_PREFIX) || u.startsWith(SPOTIFY_EPISODE_PREFIX)
    }

    fun classify(
        source: ListenHistory.Source? = null,
        mediaKey: String = "",
        isAudiobookFlag: Boolean = false,
        isRadioFlag: Boolean = false,
        isPodcastFlag: Boolean = false,
        speechFlag: Boolean = false,
    ): ListenLedgerDb.MediaType = when {
        isRadio(uri = mediaKey, source = source, isRadioFlag = isRadioFlag) -> ListenLedgerDb.MediaType.RADIO
        isAudiobook(uri = mediaKey, source = source, isAudiobookFlag = isAudiobookFlag) -> ListenLedgerDb.MediaType.AUDIOBOOK
        isPodcast(uri = mediaKey, source = source, isPodcastFlag = isPodcastFlag, speechFlag = speechFlag) -> ListenLedgerDb.MediaType.PODCAST
        else -> ListenLedgerDb.MediaType.MUSIC
    }
}
