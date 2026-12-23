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
    val liveStations: List<com.music.spotui.radio.RadioStation> = emptyList(),
) {
    fun isEmpty(): Boolean = songs.isEmpty() && artists.isEmpty() && videos.isEmpty() && liveStations.isEmpty()
}

class SearchViewModel constructor(
    private val repository: AppRepository = Graph.repository,
    private val currentSongState: CurrentSongState = Graph.currentSongState,
) : ViewModel() {

    companion object {
        @Volatile private var pendingQuery: String? = null

        @JvmStatic
        fun requestQuery(q: String) {
            val clean = q.trim()
            if (clean.isNotEmpty()) pendingQuery = clean
        }

        @JvmStatic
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
            val liveStationsDef = async { runCatching { com.music.spotui.radio.YouTubeLiveStations.searchLiveStations(trimmed, limit = 10) }.getOrDefault(emptyList()) }
            YouTubeSearchResults(
                songs = songsDef.await(),
                artists = artistsDef.await(),
                videos = videosDef.await(),
                liveStations = liveStationsDef.await(),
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
    var source by androidx.compose.runtime.mutableStateOf(SearchSource.Both)
        private set

    init {
        source = loadSavedSource()
    }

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
        }
    }

    fun onQueryTextChange(newText: String) {
        query = newText
        if (newText.trim().isEmpty()) {
            searchJob?.cancel()
            ytSearchJob?.cancel()
            radioSearchJob?.cancel()
            openAudiobooksJob?.cancel()
            localAudiobooksJob?.cancel()
            audiobookCatalogJob?.cancel()
            audiobookLoadMoreJob?.cancel()

            _songs.value = Response.Loading()
            _results.value = Response.Success(SearchResults())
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
            return
        }
        runSearch(newText, immediate = false)
    }

    fun retrySearch() {
        if (query.trim().isNotEmpty()) {
            runSearch(query, immediate = true)
        }
    }

    fun retryAudiobooks() {
        val q = query.trim()
        if (q.isNotEmpty()) {
            triggerOpenAudiobookSearch(q, immediate = true)
            triggerSpotifyAudiobookSearch(q, immediate = true)
        }
    }

    fun retryRadio() {
        val q = query.trim()
        if (q.isNotEmpty()) {
            triggerRadioSearch(q, immediate = true)
        }
    }

    fun loadMoreAudiobooks() {
        val q = query.trim()
        val next = _audiobookNextOffset.value
        if (q.isEmpty() || next == null || _audiobookLoadingMore.value || _audiobookCatalogLoading.value) return
        _audiobookLoadingMore.value = true
        val gen = searchGeneration.get()
        audiobookLoadMoreJob?.cancel()
        audiobookLoadMoreJob = viewModelScope.launch(Dispatchers.IO) {
            spotifyAudiobookSearchProvider(q, next, AUDIOBOOK_PAGE_LIMIT).collect { res ->
                if (searchGeneration.get() != gen) return@collect
                when (res) {
                    is Response.Success -> {
                        val page = res.data
                        val combined = (_audiobookCatalog.value + page.items).distinctBy { it.id }
                        val sorted = sortSpotifyAudiobooks(combined)
                        if (searchGeneration.get() == gen) {
                            RecentAudiobookTabSearches.put(q, page.copy(items = sorted))
                            _audiobookCatalog.value = sorted
                            _audiobookNextOffset.value = page.nextOffset
                            _audiobookLoadingMore.value = false
                        }
                    }
                    is Response.Error -> {
                        if (searchGeneration.get() == gen) {
                            _audiobookLoadingMore.value = false
                        }
                    }
                    is Response.Loading -> {}
                }
            }
        }
    }

    private fun runSearch(rawQuery: String, immediate: Boolean) {
        val q = rawQuery.trim()
        if (q.isEmpty()) return
        val gen = searchGeneration.incrementAndGet()

        if (source == SearchSource.Radio) {
            triggerRadioSearch(q, immediate, gen)
            return
        }

        if (source == SearchSource.YouTube) {
            triggerYtSearch(q, immediate, gen)
            return
        }

        if (source == SearchSource.Audiobooks) {
            triggerAudiobooksSearch(q, immediate, gen)
            return
        }

        triggerSpotifySearch(q, immediate, gen)
        triggerYtSearch(q, immediate, gen)
    }

    private fun triggerRadioSearch(q: String, immediate: Boolean, gen: Long = searchGeneration.get()) {
        radioSearchJob?.cancel()
        _radioError.value = false
        val cached = RecentRadioSearches.get(q)
        if (cached != null) {
            _radioResults.value = cached
            _radioLoading.value = false
            return
        }
        _radioLoading.value = true
        radioSearchJob = viewModelScope.launch(Dispatchers.IO) {
            if (!immediate) delay(280)
            val hits = runCatching {
                if (radioLiveStationsOnly) {
                    ytLiveSearchProvider(q)
                } else {
                    radioSearchProvider(q)
                }
            }.getOrElse {
                if (searchGeneration.get() == gen) {
                    _radioLoading.value = false
                    _radioError.value = true
                }
                return@launch
            }
            if (searchGeneration.get() != gen) return@launch
            RecentRadioSearches.put(q, hits)
            _radioResults.value = hits
            _radioLoading.value = false
            _radioError.value = false
        }
    }

    private fun triggerAudiobooksSearch(q: String, immediate: Boolean, gen: Long = searchGeneration.get()) {
        triggerOpenAudiobookSearch(q, immediate, gen)
        triggerLocalAudiobooksSearch(q, gen)
        triggerSpotifyAudiobookSearch(q, immediate, gen)
    }

    private fun triggerLocalAudiobooksSearch(q: String, gen: Long = searchGeneration.get()) {
        localAudiobooksJob?.cancel()
        localAudiobooksJob = viewModelScope.launch(Dispatchers.IO) {
            val allLocal = runCatching { localAudiobooksProvider() }.getOrDefault(emptyList())
            if (searchGeneration.get() != gen) return@launch
            val hits = filterLocalAudiobooks(allLocal, q)
            _localAudiobooks.value = hits
        }
    }

    private fun triggerSpotifyAudiobookSearch(q: String, immediate: Boolean, gen: Long = searchGeneration.get()) {
        audiobookCatalogJob?.cancel()
        audiobookLoadMoreJob?.cancel()
        _audiobookCatalogError.value = false
        val cached = RecentAudiobookTabSearches.get(q)
        if (cached != null) {
            _audiobookCatalog.value = cached.items
            _audiobookNextOffset.value = cached.nextOffset
            _audiobookCatalogLoading.value = false
            return
        }
        _audiobookCatalogLoading.value = true
        audiobookCatalogJob = viewModelScope.launch(Dispatchers.IO) {
            if (!immediate) delay(280)
            spotifyAudiobookSearchProvider(q, 0, AUDIOBOOK_PAGE_LIMIT).collect { res ->
                if (searchGeneration.get() != gen) return@collect
                when (res) {
                    is Response.Success -> {
                        val page = res.data
                        val sorted = sortSpotifyAudiobooks(page.items)
                        if (searchGeneration.get() == gen) {
                            RecentAudiobookTabSearches.put(q, page.copy(items = sorted))
                            _audiobookCatalog.value = sorted
                            _audiobookNextOffset.value = page.nextOffset
                            _audiobookCatalogLoading.value = false
                            _audiobookCatalogError.value = false
                        }
                    }
                    is Response.Error -> {
                        if (searchGeneration.get() == gen) {
                            _audiobookCatalogLoading.value = false
                            _audiobookCatalogError.value = true
                        }
                    }
                    is Response.Loading -> {}
                }
            }
        }
    }

    private fun triggerYtSearch(q: String, immediate: Boolean, gen: Long = searchGeneration.get()) {
        ytSearchJob?.cancel()
        val cached = RecentYtSearches.get(q)
        if (cached != null) {
            _ytResults.value = cached
            _ytLoading.value = false
            return
        }
        _ytLoading.value = true
        ytSearchJob = viewModelScope.launch(Dispatchers.IO) {
            if (!immediate) delay(280)
            val res = runCatching { ytSearchProvider(q) }.getOrDefault(YouTubeSearchResults())
            if (searchGeneration.get() != gen) return@launch
            RecentYtSearches.put(q, res)
            _ytResults.value = res
            _ytLoading.value = false
        }
    }

    private fun triggerSpotifySearch(q: String, immediate: Boolean, gen: Long = searchGeneration.get()) {
        searchJob?.cancel()
        val cached = RecentSearches.get(q)
        if (cached != null) {
            _results.value = Response.Success(cached)
            _songs.value = Response.Success(cached.songs)
            return
        }

        _results.value = Response.Loading()
        _songs.value = Response.Loading()

        searchJob = viewModelScope.launch(Dispatchers.IO) {
            if (!immediate) delay(280)

            var last: SearchResults? = null
            repository.searchEverything(q).collect { result ->
                if (searchGeneration.get() != gen) return@collect

                _results.value = result
                if (result is Response.Success) {
                    last = result.data
                }

                _songs.value = when (result) {
                    is Response.Success<SearchResults> -> Response.Success(result.data.songs)
                    is Response.Error<SearchResults> -> Response.Error(result.error)
                    is Response.Loading<SearchResults> -> Response.Loading()
                }
            }
            if (searchGeneration.get() == gen) {
                last?.let { RecentSearches.put(q, it) }
            }
        }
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
}
