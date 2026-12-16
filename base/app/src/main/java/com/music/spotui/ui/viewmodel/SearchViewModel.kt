/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.ui.viewmodel

import android.content.Context
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.spotui.data.api.Response
import com.music.spotui.data.audiobooks.OpenAudiobook
import com.music.spotui.data.audiobooks.OpenAudiobookClient
import com.music.spotui.data.entity.SearchResults
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.local.LocalAudiobook
import com.music.spotui.data.local.LocalLibrary
import com.music.spotui.data.local.LocalMusic
import com.music.spotui.di.CurrentSongState
import com.music.spotui.di.Graph
import com.music.spotui.radio.RadioBrowserApi
import com.music.spotui.radio.RadioStation
import com.music.spotui.ui.repository.AppRepository
import com.music.spotui.ui.screens.SearchFilter
import com.music.spotui.ui.screens.SearchSource
import com.music.spotui.video.YouTubeArtistRef
import com.music.spotui.video.YouTubeTrackItem
import com.music.spotui.video.YtMusicArtistClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class YouTubeSearchResults(
    val songs: List<YouTubeTrackItem> = emptyList(),
    val artists: List<YouTubeArtistRef> = emptyList(),
    val videos: List<YouTubeTrackItem> = emptyList(),
) {
    fun isEmpty(): Boolean = songs.isEmpty() && artists.isEmpty() && videos.isEmpty()
}

class SearchViewModel constructor(
    private val repository: AppRepository = Graph.repository,
    private val currentSongState: CurrentSongState = Graph.currentSongState,
) : ViewModel() {

    private val _songs: MutableStateFlow<Response<List<SongsModel>>> = MutableStateFlow(Response.Loading())
    val songs: StateFlow<Response<List<SongsModel>>> = _songs

    private val _results: MutableStateFlow<Response<SearchResults>> = MutableStateFlow(Response.Success(SearchResults()))
    val results: StateFlow<Response<SearchResults>> = _results

    private val _ytResults = MutableStateFlow(YouTubeSearchResults())
    val ytResults: StateFlow<YouTubeSearchResults> = _ytResults

    private val _ytLoading = MutableStateFlow(false)
    val ytLoading: StateFlow<Boolean> = _ytLoading

    private val _radioResults = MutableStateFlow<List<RadioStation>>(emptyList())
    val radioResults: StateFlow<List<RadioStation>> = _radioResults

    private val _radioLoading = MutableStateFlow(false)
    val radioLoading: StateFlow<Boolean> = _radioLoading

    private val _radioError = MutableStateFlow(false)
    val radioError: StateFlow<Boolean> = _radioError

    private val _openAudiobooks = MutableStateFlow<List<OpenAudiobook>>(emptyList())
    val openAudiobooks: StateFlow<List<OpenAudiobook>> = _openAudiobooks

    private val _openAudiobooksLoading = MutableStateFlow(false)
    val openAudiobooksLoading: StateFlow<Boolean> = _openAudiobooksLoading

    private val _localAudiobooks = MutableStateFlow<List<LocalAudiobook>>(emptyList())
    val localAudiobooks: StateFlow<List<LocalAudiobook>> = _localAudiobooks

    internal var radioSearchProvider: suspend (String) -> List<RadioStation> = { trimmed ->
        val uuid = RadioBrowserApi.asStationUuid(trimmed)
        val byUuid = uuid?.let { RadioBrowserApi.byUuid(it).stations.takeIf { hits -> hits.isNotEmpty() } }
        byUuid ?: RadioBrowserApi.search(query = trimmed, limit = 40).stations
    }

    internal var localAudiobooksProvider: suspend () -> List<LocalAudiobook> = {
        val ctx = Graph.app
        val tracks = LocalMusic.tracks(ctx)
        LocalLibrary.groupAudiobooks(tracks, ctx.getString(app.myspoti.engine.R.string.local_unknown_artist))
    }

    internal var ytSearchProvider: suspend (String) -> YouTubeSearchResults = { trimmed ->
        coroutineScope {
            val songsDef = async { runCatching { YtMusicArtistClient.searchSongs(trimmed, limit = 15) }.getOrDefault(emptyList()) }
            val artistsDef = async { runCatching { YtMusicArtistClient.searchArtists(trimmed, limit = 10) }.getOrDefault(emptyList()) }
            val videosDef = async { runCatching { YtMusicArtistClient.searchVideos(trimmed, limit = 20) }.getOrDefault(emptyList()) }
            YouTubeSearchResults(
                songs = songsDef.await(),
                artists = artistsDef.await(),
                videos = videosDef.await(),
            )
        }
    }

    val likeState = currentSongState.likeState

    val currentSongId: State<Int> get() = currentSongState.songId

    fun updateLikeState(likeState: Boolean) {
        currentSongState.updateLikeState(likeState)
    }

    private var searchJob: Job? = null
    private var ytSearchJob: Job? = null
    private var radioSearchJob: Job? = null
    private var openAudiobooksJob: Job? = null
    private var localAudiobooksJob: Job? = null

    /** What is typed, the active source, and the chip picked: kept here so they are still there back from a result. */
    var query by androidx.compose.runtime.mutableStateOf("")
    var filter by androidx.compose.runtime.mutableStateOf(SearchFilter.Top)
    var source by androidx.compose.runtime.mutableStateOf(loadSavedSource())
        private set

    fun selectFilter(newFilter: SearchFilter) {
        filter = newFilter
        if (newFilter == SearchFilter.Audiobooks && query.isNotBlank() && source != SearchSource.Radio) {
            triggerOpenAudiobookSearch(query, immediate = true)
        }
    }

    fun selectSource(newSource: SearchSource) {
        if (source == newSource) return
        source = newSource
        saveSource(newSource)
        filter = when {
            newSource == SearchSource.Spotify && filter == SearchFilter.Videos -> SearchFilter.Top
            newSource == SearchSource.YouTube && filter !in setOf(
                SearchFilter.Top,
                SearchFilter.Songs,
                SearchFilter.Artists,
                SearchFilter.Videos,
                SearchFilter.Audiobooks,
            ) -> SearchFilter.Top
            else -> filter
        }
        if (query.isNotBlank()) {
            runSearch(query, immediate = true)
        } else {
            cancelAllJobs()
            _results.value = Response.Success(SearchResults())
            _songs.value = Response.Success(emptyList())
            _ytResults.value = YouTubeSearchResults()
            _ytLoading.value = false
            _radioResults.value = emptyList()
            _radioLoading.value = false
            _radioError.value = false
            _openAudiobooks.value = emptyList()
            _openAudiobooksLoading.value = false
            _localAudiobooks.value = emptyList()
        }
    }

    /** Runs the last search again (after an error). */
    fun retry() = runSearch(query, immediate = true)

    init {
        // Start empty — results come from live searches, not the rate-limited
        // personalized top-tracks feed (which returned 429 and blanked the screen).
        _songs.value = Response.Success(emptyList())
    }

    fun updateQueue(songs: List<SongsModel>) = currentSongState.updateQueue(songs)

    /**
     * Start playback of a single search result as a *radio*, the way Spotify does:
     * the queue becomes just this track, then Spotify-recommended tracks (seeded from
     * it) are appended as they load — instead of queuing the rest of the search list
     * (which made playback "just go down the search results"). The append is skipped
     * if the user has since started something else.
     */
    fun startRadioFromSong(song: SongsModel) {
        currentSongState.updateQueue(listOf(song))
        val seed = song.spotifyTrackId
        if (seed.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val recs = repository.provideRecommendations(listOf(seed))
            val current = currentSongState.queue.value
            // Only extend if this radio is still the active queue (user didn't tap away).
            if (current.size == 1 && current.first().id == song.id) {
                val fresh = recs.filter { it.id != song.id }
                if (fresh.isNotEmpty()) currentSongState.updateQueue(current + fresh)
            }
        }
    }

    fun search(query: String) = runSearch(query, immediate = false)

    private fun cancelAllJobs() {
        searchJob?.cancel()
        ytSearchJob?.cancel()
        radioSearchJob?.cancel()
        openAudiobooksJob?.cancel()
        localAudiobooksJob?.cancel()
    }

    private fun runSearch(query: String, immediate: Boolean) {
        this.query = query
        cancelAllJobs()

        if (source == SearchSource.Radio) {
            _results.value = Response.Success(SearchResults())
            _songs.value = Response.Success(emptyList())
            _ytResults.value = YouTubeSearchResults()
            _ytLoading.value = false
            _openAudiobooks.value = emptyList()
            _openAudiobooksLoading.value = false
            _localAudiobooks.value = emptyList()

            if (query.isBlank()) {
                _radioResults.value = emptyList()
                _radioLoading.value = false
                _radioError.value = false
                return
            }
            val cachedRadio = RecentRadioSearches.get(query)
            if (cachedRadio != null) {
                _radioResults.value = cachedRadio
                _radioLoading.value = false
                _radioError.value = false
                return
            }
            _radioLoading.value = true
            _radioError.value = false
            radioSearchJob = viewModelScope.launch(Dispatchers.IO) {
                if (!immediate) delay(320)
                val trimmed = query.trim()
                try {
                    val hits = radioSearchProvider(trimmed)
                    if (hits.isNotEmpty()) RecentRadioSearches.put(query, hits)
                    _radioResults.value = hits
                    _radioError.value = false
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _radioResults.value = emptyList()
                    _radioError.value = true
                } finally {
                    _radioLoading.value = false
                }
            }
            return
        }

        _radioResults.value = emptyList()
        _radioLoading.value = false
        _radioError.value = false

        if (query.isBlank()) {
            _openAudiobooks.value = emptyList()
            _openAudiobooksLoading.value = false
        } else if (filter == SearchFilter.Audiobooks) {
            triggerOpenAudiobookSearch(query, immediate = immediate)
        }

        val searchYouTube = source == SearchSource.YouTube || source == SearchSource.Both
        val searchSpotify = source == SearchSource.Spotify || source == SearchSource.Both

        if (!searchSpotify || query.isBlank()) {
            _localAudiobooks.value = emptyList()
        } else {
            localAudiobooksJob = viewModelScope.launch(Dispatchers.IO) {
                if (!immediate) delay(150)
                val allBooks = runCatching { localAudiobooksProvider() }.getOrDefault(emptyList())
                _localAudiobooks.value = filterLocalAudiobooks(allBooks, query)
            }
        }

        if (!searchYouTube || query.isBlank()) {
            _ytResults.value = YouTubeSearchResults()
            _ytLoading.value = false
        } else {
            val cachedYt = RecentYtSearches.get(query)
            if (cachedYt != null) {
                _ytResults.value = cachedYt
                _ytLoading.value = false
            } else {
                _ytLoading.value = true
                ytSearchJob = viewModelScope.launch(Dispatchers.IO) {
                    if (!immediate) delay(320)
                    val trimmed = query.trim()
                    val bundle = ytSearchProvider(trimmed)
                    if (!bundle.isEmpty()) RecentYtSearches.put(query, bundle)
                    _ytResults.value = bundle
                    _ytLoading.value = false
                }
            }
        }

        if (!searchSpotify || query.isBlank()) {
            _results.value = Response.Success(SearchResults())
            _songs.value = Response.Success(emptyList())
            return
        }

        // Typed again lately (back to a shorter text, a retyped word): the results of then, at once.
        RecentSearches.get(query)?.let { cached ->
            _results.value = Response.Success(cached)
            _songs.value = Response.Success(cached.songs)
            return
        }
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            if (!immediate) delay(300) // the debounce: a result per pause in typing, not per letter
            var last: SearchResults? = null
            repository.searchEverything(query).collect { result ->
                // While the next results load, the last ones stay on screen.
                val keep = result is Response.Loading && (_results.value as? Response.Success)?.data?.let { it != SearchResults() } == true
                if (!keep) _results.value = result
                if (result is Response.Success) last = result.data
                // Keep the legacy songs flow in sync for any remaining consumers.
                _songs.value = when (result) {
                    is Response.Success -> Response.Success(result.data.songs)
                    is Response.Error -> Response.Error(result.error)
                    is Response.Loading -> Response.Loading()
                }
            }
            // Only a search that ran to its end (not one cut by the next letter, nor an error) is remembered.
            last?.let { RecentSearches.put(query, it) }
        }
    }

    private fun loadSavedSource(): SearchSource {
        val raw = runCatching {
            Graph.app.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getString(PREF_KEY_SOURCE, null)
        }.getOrNull()
        return SearchSource.entries.firstOrNull { it.name == raw } ?: SearchSource.Both
    }

    private fun saveSource(value: SearchSource) {
        runCatching {
            Graph.app.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(PREF_KEY_SOURCE, value.name)
                .apply()
        }
    }

    companion object {
        private const val PREF_NAME = "myspoti_prefs"
        private const val PREF_KEY_SOURCE = "search_source"

        internal fun filterLocalAudiobooks(books: List<LocalAudiobook>, query: String): List<LocalAudiobook> {
            val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (tokens.isEmpty()) return emptyList()
            return books.filter { book ->
                val haystack = "${book.title} ${book.author}".lowercase()
                tokens.all { it in haystack }
            }
        }
    }

    /** The last searches by their text, for a few minutes; shared by every instance. */
    private object RecentSearches {
        private const val KEEP = 20
        private const val FRESH_MS = 3 * 60_000L
        private val map = object : LinkedHashMap<String, Pair<Long, SearchResults>>(24, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, SearchResults>>) = size > KEEP
        }

        @Synchronized fun get(query: String): SearchResults? =
            map[key(query)]?.takeIf { System.currentTimeMillis() - it.first < FRESH_MS }?.second

        @Synchronized fun put(query: String, results: SearchResults) {
            if (results != SearchResults()) map[key(query)] = System.currentTimeMillis() to results
        }

        private fun key(query: String) = query.trim().lowercase()
    }

    private object RecentYtSearches {
        private const val KEEP = 20
        private const val FRESH_MS = 5 * 60_000L
        private val map = object : LinkedHashMap<String, Pair<Long, YouTubeSearchResults>>(24, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, YouTubeSearchResults>>) = size > KEEP
        }

        @Synchronized fun get(query: String): YouTubeSearchResults? =
            map[key(query)]?.takeIf { System.currentTimeMillis() - it.first < FRESH_MS }?.second

        @Synchronized fun put(query: String, results: YouTubeSearchResults) {
            if (!results.isEmpty()) map[key(query)] = System.currentTimeMillis() to results
        }

        private fun key(query: String) = query.trim().lowercase()
    }

    private object RecentRadioSearches {
        private const val KEEP = 20
        private const val FRESH_MS = 5 * 60_000L
        private val map = object : LinkedHashMap<String, Pair<Long, List<RadioStation>>>(24, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, List<RadioStation>>>) = size > KEEP
        }

        @Synchronized fun get(query: String): List<RadioStation>? =
            map[key(query)]?.takeIf { System.currentTimeMillis() - it.first < FRESH_MS }?.second

        @Synchronized fun put(query: String, results: List<RadioStation>) {
            if (results.isNotEmpty()) map[key(query)] = System.currentTimeMillis() to results
        }

        private fun key(query: String) = query.trim().lowercase()
    }

    private fun triggerOpenAudiobookSearch(q: String, immediate: Boolean = false) {
        openAudiobooksJob?.cancel()
        val cached = RecentOpenBookSearches.get(q)
        if (cached != null) {
            _openAudiobooks.value = cached
            _openAudiobooksLoading.value = false
            return
        }
        _openAudiobooksLoading.value = true
        openAudiobooksJob = viewModelScope.launch(Dispatchers.IO) {
            if (!immediate) delay(280)
            val hits = runCatching { OpenAudiobookClient.searchAll(q.trim()) }.getOrDefault(emptyList())
            if (hits.isNotEmpty()) RecentOpenBookSearches.put(q, hits)
            _openAudiobooks.value = hits
            _openAudiobooksLoading.value = false
        }
    }

    private object RecentOpenBookSearches {
        private const val KEEP = 20
        private const val FRESH_MS = 5 * 60_000L
        private val map = object : LinkedHashMap<String, Pair<Long, List<OpenAudiobook>>>(24, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, List<OpenAudiobook>>>) = size > KEEP
        }

        @Synchronized fun get(query: String): List<OpenAudiobook>? =
            map[key(query)]?.takeIf { System.currentTimeMillis() - it.first < FRESH_MS }?.second

        @Synchronized fun put(query: String, results: List<OpenAudiobook>) {
            if (results.isNotEmpty()) map[key(query)] = System.currentTimeMillis() to results
        }

        private fun key(query: String) = query.trim().lowercase()
    }
}
