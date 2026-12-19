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
import com.music.spotui.data.api.AudiobookSearchPage
import com.music.spotui.data.api.Response
import com.music.spotui.data.audiobooks.OpenAudiobook
import com.music.spotui.data.audiobooks.OpenAudiobookClient
import com.music.spotui.data.entity.PodcastModel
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
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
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

    private val _audiobookCatalog = MutableStateFlow<List<PodcastModel>>(emptyList())
    val audiobookCatalog: StateFlow<List<PodcastModel>> = _audiobookCatalog

    private val _audiobookCatalogLoading = MutableStateFlow(false)
    val audiobookCatalogLoading: StateFlow<Boolean> = _audiobookCatalogLoading

    private val _audiobookCatalogError = MutableStateFlow(false)
    val audiobookCatalogError: StateFlow<Boolean> = _audiobookCatalogError

    private val _audiobookNextOffset = MutableStateFlow<Int?>(null)
    val audiobookNextOffset: StateFlow<Int?> = _audiobookNextOffset

    private val _audiobookLoadingMore = MutableStateFlow(false)
    val audiobookLoadingMore: StateFlow<Boolean> = _audiobookLoadingMore

    /** When true in Radio search mode, filters discovery to 24/7 YouTube Live broadcasts. */
    var radioLiveStationsOnly by androidx.compose.runtime.mutableStateOf(false)
        private set

    fun toggleRadioLiveStationsOnly() {
        radioLiveStationsOnly = !radioLiveStationsOnly
        if (source == SearchSource.Radio && query.isNotBlank()) {
            runSearch(query, immediate = true)
        }
    }

    internal var ytLiveSearchProvider: suspend (String) -> List<RadioStation> = { trimmed ->
        com.music.spotui.radio.YouTubeLiveStations.searchLiveStations(trimmed, limit = 25)
    }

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

    internal var openAudiobooksProvider: suspend (String) -> List<OpenAudiobook> = { trimmed ->
        OpenAudiobookClient.searchAll(trimmed)
    }

    internal var spotifyAudiobookSearchProvider: suspend (String, Int, Int) -> Flow<Response<AudiobookSearchPage>> = { trimmed, offset, limit ->
        repository.searchAudiobooks(trimmed, offset = offset, limit = limit)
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

    private val searchGeneration = AtomicLong(0L)
    private var searchJob: Job? = null
    private var ytSearchJob: Job? = null
    private var radioSearchJob: Job? = null
    private var openAudiobooksJob: Job? = null
    private var localAudiobooksJob: Job? = null
    private var audiobookCatalogJob: Job? = null
    private var audiobookLoadMoreJob: Job? = null

    /** What is typed, the active source, and the chip picked: kept here so they are still there back from a result. */
    var query by androidx.compose.runtime.mutableStateOf("")
    var filter by androidx.compose.runtime.mutableStateOf(SearchFilter.Top)
    var source by androidx.compose.runtime.mutableStateOf(loadSavedSource())
        private set

    fun selectFilter(newFilter: SearchFilter) {
        filter = newFilter
        if (newFilter == SearchFilter.Audiobooks && query.isNotBlank() &&
            source != SearchSource.Radio && source != SearchSource.YouTube
        ) {
            triggerOpenAudiobookSearch(query, immediate = true, gen = searchGeneration.get())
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
            ) -> SearchFilter.Top
            else -> filter
        }
        if (query.isNotBlank()) {
            runSearch(query, immediate = true)
        } else {
            searchGeneration.incrementAndGet()
            cancelAllJobs()
            clearAllResults()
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

    fun loadMoreAudiobooks() {
        if (source != SearchSource.Audiobooks) return
        val nextOffset = _audiobookNextOffset.value ?: return
        if (_audiobookLoadingMore.value || _audiobookCatalogLoading.value) return
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        val gen = searchGeneration.get()
        audiobookLoadMoreJob?.cancel()
        _audiobookLoadingMore.value = true
        audiobookLoadMoreJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                spotifyAudiobookSearchProvider(trimmed, nextOffset, AUDIOBOOK_PAGE_LIMIT).collect { resp ->
                    if (searchGeneration.get() != gen) return@collect
                    when (resp) {
                        is Response.Success -> {
                            val merged = sortSpotifyAudiobooks((_audiobookCatalog.value + resp.data.items).distinctBy { it.id })
                            _audiobookCatalog.value = merged
                            _audiobookNextOffset.value = resp.data.nextOffset
                            _audiobookLoadingMore.value = false
                            RecentAudiobookTabSearches.put(trimmed, AudiobookSearchPage(merged, 0, resp.data.total, resp.data.nextOffset))
                        }
                        is Response.Error -> {
                            _audiobookLoadingMore.value = false
                        }
                        is Response.Loading -> Unit
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (searchGeneration.get() == gen) _audiobookLoadingMore.value = false
            }
        }
    }

    private fun cancelAllJobs() {
        searchJob?.cancel()
        ytSearchJob?.cancel()
        radioSearchJob?.cancel()
        openAudiobooksJob?.cancel()
        localAudiobooksJob?.cancel()
        audiobookCatalogJob?.cancel()
        audiobookLoadMoreJob?.cancel()
    }

    private fun clearAllResults() {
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
        _audiobookCatalog.value = emptyList()
        _audiobookCatalogLoading.value = false
        _audiobookCatalogError.value = false
        _audiobookNextOffset.value = null
        _audiobookLoadingMore.value = false
    }

    private fun runSearch(query: String, immediate: Boolean) {
        this.query = query
        val gen = searchGeneration.incrementAndGet()
        cancelAllJobs()

        if (source == SearchSource.Radio) {
            _results.value = Response.Success(SearchResults())
            _songs.value = Response.Success(emptyList())
            _ytResults.value = YouTubeSearchResults()
            _ytLoading.value = false
            _openAudiobooks.value = emptyList()
            _openAudiobooksLoading.value = false
            _localAudiobooks.value = emptyList()
            _audiobookCatalog.value = emptyList()
            _audiobookCatalogLoading.value = false
            _audiobookCatalogError.value = false
            _audiobookNextOffset.value = null
            _audiobookLoadingMore.value = false

            if (query.isBlank()) {
                _radioResults.value = emptyList()
                _radioLoading.value = false
                _radioError.value = false
                return
            }
            val cachedRadio = if (!radioLiveStationsOnly) RecentRadioSearches.get(query) else null
            if (cachedRadio != null) {
                _radioResults.value = cachedRadio
                _radioLoading.value = false
                _radioError.value = false
                return
            }
            val liveOnly = radioLiveStationsOnly
            _radioLoading.value = true
            _radioError.value = false
            radioSearchJob = viewModelScope.launch(Dispatchers.IO) {
                if (!immediate) delay(320)
                val trimmed = query.trim()
                try {
                    val hits = if (liveOnly) ytLiveSearchProvider(trimmed) else radioSearchProvider(trimmed)
                    if (searchGeneration.get() != gen) return@launch
                    if (!liveOnly && hits.isNotEmpty()) RecentRadioSearches.put(query, hits)
                    _radioResults.value = hits
                    _radioError.value = false
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (searchGeneration.get() == gen) {
                        _radioResults.value = emptyList()
                        _radioError.value = true
                    }
                } finally {
                    if (searchGeneration.get() == gen) _radioLoading.value = false
                }
            }
            return
        }

        _radioResults.value = emptyList()
        _radioLoading.value = false
        _radioError.value = false

        if (source == SearchSource.Audiobooks) {
            _results.value = Response.Success(SearchResults())
            _songs.value = Response.Success(emptyList())
            _ytResults.value = YouTubeSearchResults()
            _ytLoading.value = false
            _audiobookLoadingMore.value = false

            if (query.isBlank()) {
                _localAudiobooks.value = emptyList()
                _openAudiobooks.value = emptyList()
                _openAudiobooksLoading.value = false
                _audiobookCatalog.value = emptyList()
                _audiobookCatalogLoading.value = false
                _audiobookCatalogError.value = false
                _audiobookNextOffset.value = null
                return
            }

            localAudiobooksJob = viewModelScope.launch(Dispatchers.IO) {
                if (!immediate) delay(120)
                val allBooks = runCatching { localAudiobooksProvider() }.getOrDefault(emptyList())
                if (searchGeneration.get() == gen) {
                    _localAudiobooks.value = filterLocalAudiobooks(allBooks, query)
                }
            }

            triggerOpenAudiobookSearch(query, immediate = immediate, gen = gen)

            val cachedBooks = RecentAudiobookTabSearches.get(query)
            if (cachedBooks != null) {
                _audiobookCatalog.value = sortSpotifyAudiobooks(cachedBooks.items)
                _audiobookNextOffset.value = cachedBooks.nextOffset
                _audiobookCatalogLoading.value = false
                _audiobookCatalogError.value = false
                return
            }

            _audiobookCatalogLoading.value = true
            _audiobookCatalogError.value = false
            _audiobookNextOffset.value = null
            audiobookCatalogJob = viewModelScope.launch(Dispatchers.IO) {
                if (!immediate) delay(280)
                val trimmed = query.trim()
                try {
                    spotifyAudiobookSearchProvider(trimmed, 0, AUDIOBOOK_PAGE_LIMIT).collect { resp ->
                        if (searchGeneration.get() != gen) return@collect
                        when (resp) {
                            is Response.Loading -> {
                                if (_audiobookCatalog.value.isEmpty()) _audiobookCatalogLoading.value = true
                            }
                            is Response.Success -> {
                                val sorted = sortSpotifyAudiobooks(resp.data.items.distinctBy { it.id })
                                val page = resp.data.copy(items = sorted)
                                _audiobookCatalog.value = sorted
                                _audiobookNextOffset.value = page.nextOffset
                                _audiobookCatalogLoading.value = false
                                _audiobookCatalogError.value = false
                                if (sorted.isNotEmpty()) RecentAudiobookTabSearches.put(trimmed, page)
                            }
                            is Response.Error -> {
                                _audiobookCatalogLoading.value = false
                                _audiobookCatalogError.value = true
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (searchGeneration.get() == gen) {
                        _audiobookCatalogLoading.value = false
                        _audiobookCatalogError.value = true
                    }
                }
            }
            return
        }

        _audiobookCatalog.value = emptyList()
        _audiobookCatalogLoading.value = false
        _audiobookCatalogError.value = false
        _audiobookNextOffset.value = null
        _audiobookLoadingMore.value = false

        if (query.isBlank() || source == SearchSource.YouTube) {
            _openAudiobooks.value = emptyList()
            _openAudiobooksLoading.value = false
        } else if (filter == SearchFilter.Audiobooks) {
            triggerOpenAudiobookSearch(query, immediate = immediate, gen = gen)
        }

        val searchYouTube = source == SearchSource.YouTube || source == SearchSource.Both
        val searchSpotify = source == SearchSource.Spotify || source == SearchSource.Both

        if (!searchSpotify || query.isBlank()) {
            _localAudiobooks.value = emptyList()
        } else {
            localAudiobooksJob = viewModelScope.launch(Dispatchers.IO) {
                if (!immediate) delay(150)
                val allBooks = runCatching { localAudiobooksProvider() }.getOrDefault(emptyList())
                if (searchGeneration.get() == gen) {
                    _localAudiobooks.value = filterLocalAudiobooks(allBooks, query)
                }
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
                    if (searchGeneration.get() != gen) return@launch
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
                if (searchGeneration.get() != gen) return@collect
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
            if (searchGeneration.get() == gen) {
                last?.let { RecentSearches.put(query, it) }
            }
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
        @Volatile private var pendingQuery: String? = null

        fun requestQuery(q: String) {
            val clean = q.trim()
            if (clean.isNotEmpty()) pendingQuery = clean
        }

        fun consumePendingQuery(): String? {
            val q = pendingQuery
            pendingQuery = null
            return q
        }

        private const val PREF_NAME = "myspoti_prefs"
        private const val PREF_KEY_SOURCE = "search_source"
        internal const val AUDIOBOOK_PAGE_LIMIT = 20

        internal fun sortSpotifyAudiobooks(books: List<PodcastModel>): List<PodcastModel> =
            books.filter { it.saved } + books.filterNot { it.saved }

        internal fun filterLocalAudiobooks(books: List<LocalAudiobook>, query: String): List<LocalAudiobook> {
            val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (tokens.isEmpty()) return emptyList()
            return books.filter { book ->
                val folders = book.chapters.mapNotNull { ch ->
                    ch.folder.takeIf { it.isNotBlank() }?.let { path ->
                        "$path ${LocalLibrary.folderDisplayName(path)}"
                    }
                }.distinct().joinToString(" ")
                val haystack = "${book.title} ${book.author} $folders".lowercase()
                tokens.all { it in haystack }
            }
        }

        internal fun clearCachesForTest() {
            RecentSearches.clear()
            RecentYtSearches.clear()
            RecentRadioSearches.clear()
            RecentAudiobookTabSearches.clear()
            RecentOpenBookSearches.clear()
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

        @Synchronized fun clear() = map.clear()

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

        @Synchronized fun clear() = map.clear()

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

        @Synchronized fun clear() = map.clear()

        private fun key(query: String) = query.trim().lowercase()
    }

    private object RecentAudiobookTabSearches {
        private const val KEEP = 20
        private const val FRESH_MS = 5 * 60_000L
        private val map = object : LinkedHashMap<String, Pair<Long, AudiobookSearchPage>>(24, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, AudiobookSearchPage>>) = size > KEEP
        }

        @Synchronized fun get(query: String): AudiobookSearchPage? =
            map[key(query)]?.takeIf { System.currentTimeMillis() - it.first < FRESH_MS }?.second

        @Synchronized fun put(query: String, page: AudiobookSearchPage) {
            if (page.items.isNotEmpty()) map[key(query)] = System.currentTimeMillis() to page
        }

        @Synchronized fun clear() = map.clear()

        private fun key(query: String) = query.trim().lowercase()
    }

    private fun triggerOpenAudiobookSearch(q: String, immediate: Boolean = false, gen: Long = searchGeneration.get()) {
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
            val hits = runCatching { openAudiobooksProvider(q.trim()) }.getOrDefault(emptyList())
            if (searchGeneration.get() != gen) return@launch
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

        @Synchronized fun clear() = map.clear()

        private fun key(query: String) = query.trim().lowercase()
    }
}
