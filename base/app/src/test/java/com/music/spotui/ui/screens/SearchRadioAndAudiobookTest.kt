/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.ui.screens

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.myspoti.api.Image
import app.myspoti.api.MediaCard
import app.myspoti.api.MediaKind
import app.myspoti.api.MyspotiApi
import app.myspoti.api.Page
import app.myspoti.api.Search
import app.myspoti.api.SearchResults as ApiSearchResults
import app.myspoti.engine.R
import app.myspoti.host.android.MyspotiRuntime
import com.music.spotui.data.api.Api
import com.music.spotui.data.api.Response
import com.music.spotui.data.entity.PodcastModel
import com.music.spotui.data.entity.SearchResults
import com.music.spotui.data.local.LocalAudiobook
import com.music.spotui.data.local.LocalTrack
import com.music.spotui.di.CurrentSongState
import com.music.spotui.di.Graph
import com.music.spotui.radio.RadioFavoritesStore
import com.music.spotui.radio.RadioStation
import com.music.spotui.ui.components.ProvideWindowSize
import com.music.spotui.ui.navigation.Routes
import com.music.spotui.ui.repository.AppRepository
import com.music.spotui.ui.theme.SpotuiTheme
import com.music.spotui.ui.viewmodel.SearchViewModel
import com.music.spotui.ui.viewmodel.YouTubeSearchResults
import com.music.spotui.video.YouTubeTrackItem
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port-xxhdpi", application = Application::class)
class SearchRadioAndAudiobookTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var app: Application

    @Before fun setUp() {
        app = RuntimeEnvironment.getApplication()
        Graph::class.java.getDeclaredField("app").apply { isAccessible = true }.set(null, app)
        app.getSharedPreferences("myspoti_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        RadioFavoritesStore.init(app)
        MyspotiRuntime.useApi(stub(MyspotiApi::class.java))
        SearchViewModel.clearCachesForTest()
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> stub(type: Class<T>): T = java.lang.reflect.Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, m, args ->
        val r = m.returnType
        when {
            m.name == "toString" -> "stub(${type.simpleName})"
            m.name == "hashCode" -> System.identityHashCode(proxy)
            m.name == "equals" -> proxy === args?.get(0)
            args?.lastOrNull() is kotlin.coroutines.Continuation<*> -> kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
            r == java.lang.Boolean.TYPE -> false
            r == Integer.TYPE -> 0
            r == java.lang.Long.TYPE -> 0L
            r == String::class.java -> ""
            List::class.java.isAssignableFrom(r) -> emptyList<Any>()
            Map::class.java.isAssignableFrom(r) -> emptyMap<Any, Any>()
            r.isInterface -> stub(r)
            else -> null
        }
    } as T

    private fun testStation(uuid: String = "uuid-fip-1", name: String = "FIP Paris", tag: String = "eclectic") = RadioStation(
        stationUuid = uuid,
        name = name,
        streamUrl = "https://icecast.radiofrance.fr/fip-midfi.mp3",
        homepage = "https://www.radiofrance.fr/fip",
        favicon = "",
        tags = listOf(tag, "jazz"),
        country = "France",
        countryCode = "FR",
        language = "french",
        codec = "MP3",
        bitrateKbps = 128,
        votes = 999,
        clickCount = 5000,
        lastCheckOk = true,
    )

    private fun testLocalBook() = LocalAudiobook(
        id = "book:local-1",
        title = "Project Hail Mary",
        author = "Andy Weir",
        chapters = listOf(
            LocalTrack(
                id = 101L,
                uri = Uri.parse("content://media/external/audio/media/101"),
                title = "Chapter 1",
                artist = "Andy Weir",
                album = "Project Hail Mary",
                durationMs = 60_000L,
                artUri = Uri.EMPTY,
                isAudiobook = true,
            ),
        ),
        artUri = Uri.EMPTY,
        totalDurationMs = 60_000L,
    )

    private fun <T> emptyPage(): Page<T> = Page(emptyList(), 0, 0, null)

    private fun apiWithAudiobook(): MyspotiApi {
        val searchApi = object : Search {
            override suspend fun all(query: String, limit: Int) = ApiSearchResults(
                tracks = emptyPage(),
                artists = emptyPage(),
                albums = emptyPage(),
                playlists = emptyPage(),
            )
            override suspend fun tracks(query: String, offset: Int, limit: Int) = emptyPage<app.myspoti.api.Track>()
            override suspend fun artists(query: String, offset: Int, limit: Int) = emptyPage<app.myspoti.api.Artist>()
            override suspend fun albums(query: String, offset: Int, limit: Int) = emptyPage<app.myspoti.api.Album>()
            override suspend fun playlists(query: String, offset: Int, limit: Int) = emptyPage<app.myspoti.api.Playlist>()
            override suspend fun shows(query: String, offset: Int, limit: Int) = emptyPage<MediaCard>()
            override suspend fun episodes(query: String, offset: Int, limit: Int) = emptyPage<app.myspoti.api.Episode>()
            override suspend fun audiobooks(query: String, offset: Int, limit: Int) = Page(
                items = listOf(
                    MediaCard(
                        uri = "spotify:audiobook:ab123",
                        kind = MediaKind.AUDIOBOOK,
                        title = "Dune",
                        subtitle = "Frank Herbert",
                        images = listOf(Image("https://img/dune.jpg", null, null)),
                    ),
                ),
                offset = 0,
                total = 1,
                nextOffset = null,
            )
            override suspend fun users(query: String, offset: Int, limit: Int) = emptyPage<MediaCard>()
            override suspend fun genres(query: String, offset: Int, limit: Int) = emptyPage<MediaCard>()
            override suspend fun suggestions(query: String, limit: Int) = emptyList<String>()
            override suspend fun recent() = emptyList<MediaCard>()
            override suspend fun clearRecent() = Unit
        }
        val readyFlow = kotlinx.coroutines.flow.MutableStateFlow(true)
        val base = stub(MyspotiApi::class.java)
        return java.lang.reflect.Proxy.newProxyInstance(MyspotiApi::class.java.classLoader, arrayOf(MyspotiApi::class.java)) { _, m, args ->
            when (m.name) {
                "getSearch" -> searchApi
                "getReady" -> readyFlow
                else -> m.invoke(base, *(args ?: emptyArray()))
            }
        } as MyspotiApi
    }

    @Test fun apiSearchEverythingIncludesSpotifyAudiobooks() = runBlocking {
        val fakeApi = apiWithAudiobook()
        MyspotiRuntime.useApi(fakeApi)
        val emissions = Api(app).searchEverything("dune").toList()
        val lastSuccess = emissions.filterIsInstance<Response.Success<SearchResults>>().last().data
        assertEquals(1, lastSuccess.audiobooks.size)
        assertEquals("spotify:audiobook:ab123", lastSuccess.audiobooks.first().id)
        assertEquals("Dune", lastSuccess.audiobooks.first().name)
        assertEquals("Frank Herbert", lastSuccess.audiobooks.first().publisher)
    }

    @Test fun radioPillIsDisplayedAndSwitchingToRadioSearchesOnlyRadioImmediately() {
        val fakeApi = apiWithAudiobook()
        MyspotiRuntime.useApi(fakeApi)
        val vm = SearchViewModel(AppRepository(Api(app)), CurrentSongState())

        val radioQueries = mutableListOf<String>()
        var ytCalls = 0
        val station = testStation(uuid = "uuid-fip-immediate", name = "FIP Electro", tag = "electro")
        vm.radioSearchProvider = { q ->
            radioQueries += q
            listOf(station)
        }
        vm.ytSearchProvider = {
            ytCalls++
            YouTubeSearchResults(songs = listOf(YouTubeTrackItem(videoId = "yt123456789", title = "YT Track", artist = "Artist", durationMs = 120_000L)))
        }
        vm.localAudiobooksProvider = { listOf(testLocalBook()) }

        // Put text in the search bar and switch to Radio -> immediate radio search, skipping YouTube/Spotify.
        vm.query = "fip"
        vm.selectSource(SearchSource.Radio)

        val deadline = System.currentTimeMillis() + 2_000L
        while (vm.radioResults.value.isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(25)
        }

        assertEquals(listOf("fip"), radioQueries)
        assertEquals(0, ytCalls)
        assertEquals(listOf(station), vm.radioResults.value)

        // Switching to YouTube with text already present must immediately query YouTube and clear radio results.
        vm.selectSource(SearchSource.YouTube)
        val ytDeadline = System.currentTimeMillis() + 2_000L
        while (vm.ytResults.value.songs.isEmpty() && System.currentTimeMillis() < ytDeadline) {
            Thread.sleep(25)
        }
        assertEquals(1, ytCalls)
        assertTrue(vm.radioResults.value.isEmpty())
        assertFalse(vm.ytResults.value.isEmpty())
    }

    @Test fun radioResultsRowShowsStationNameAndGenreTagInSearchScreen() {
        val vm = SearchViewModel(AppRepository(Api(app)), CurrentSongState())
        val station = testStation(uuid = "uuid-soma", name = "SomaFM Groove Salad", tag = "ambient")
        vm.radioSearchProvider = { listOf(station) }

        rule.setContent {
            SpotuiTheme {
                ProvideWindowSize {
                    SumUpSearchScreen(
                        navController = rememberNavController(),
                        results = SearchResults(),
                        searchViewModel = vm,
                    )
                }
            }
        }

        val bothText = rule.activity.getString(R.string.search_source_both)
        val spotifyText = rule.activity.getString(R.string.search_source_spotify)
        val youtubeText = rule.activity.getString(R.string.search_source_youtube)
        val radioText = rule.activity.getString(R.string.search_source_radio)

        rule.onNodeWithText(bothText).assertIsDisplayed()
        rule.onNodeWithText(spotifyText).assertIsDisplayed()
        rule.onNodeWithText(youtubeText).assertIsDisplayed()
        rule.onNodeWithText(radioText).assertIsDisplayed()

        vm.query = "groove"
        rule.onNodeWithText(radioText).performClick()

        val deadline = System.currentTimeMillis() + 2_000L
        while (vm.radioResults.value.isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(25)
        }
        rule.waitForIdle()

        rule.onNodeWithText("SomaFM Groove Salad").assertIsDisplayed()
        rule.onNodeWithText("France · ambient · 128 kbps").assertIsDisplayed()
    }

    @Test fun audiobooksAppearInMainSearchTopAndFilterAndNavigateToDetail() {
        val fakeApi = apiWithAudiobook()
        MyspotiRuntime.useApi(fakeApi)
        val vm = SearchViewModel(AppRepository(Api(app)), CurrentSongState())
        val localBook = testLocalBook()
        vm.localAudiobooksProvider = { listOf(localBook) }
        vm.openAudiobooksProvider = { emptyList() }

        val results = SearchResults(
            audiobooks = listOf(PodcastModel("spotify:audiobook:ab123", "Dune", "Frank Herbert", "")),
        )
        vm.query = "project"
        vm.selectSource(SearchSource.Spotify)

        val deadline = System.currentTimeMillis() + 2_000L
        while (vm.localAudiobooks.value.isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(25)
        }

        var navigatedToShow = ""
        var navigatedToLocalBook = ""
        rule.setContent {
            SpotuiTheme {
                ProvideWindowSize {
                    val nav = rememberNavController()
                    NavHost(navController = nav, startDestination = Routes.Search.route) {
                        composable(Routes.Search.route) {
                            SumUpSearchScreen(
                                navController = nav,
                                results = results,
                                searchViewModel = vm,
                            )
                        }
                        composable("${Routes.Show.route}/{sId}?name={name}") { backStack ->
                            navigatedToShow = backStack.arguments?.getString("sId").orEmpty()
                        }
                        composable("${Routes.LocalAudiobook.route}/{id}") { backStack ->
                            navigatedToLocalBook = backStack.arguments?.getString("id").orEmpty()
                        }
                    }
                }
            }
        }
        rule.waitForIdle()

        val audiobooksHeading = rule.activity.getString(R.string.search_filter_audiobooks)
        rule.onAllNodesWithText(audiobooksHeading).assertCountEquals(3)
        rule.onNodeWithText("Dune").assertIsDisplayed()
        rule.onNodeWithText("Audiobook • Frank Herbert").assertIsDisplayed()
        rule.onNodeWithText("Project Hail Mary").assertIsDisplayed()
        rule.onNodeWithText("Local Audiobook • Andy Weir").assertIsDisplayed()

        // Tap Spotify audiobook -> ShowScreen audiobook route
        rule.onNodeWithText("Dune").performClick()
        rule.waitForIdle()
        assertEquals("spotify:audiobook:ab123", navigatedToShow)
    }

    @Test fun audiobooksFilterChipShowsBothSpotifyAndLocalAudiobooksAndOpensLocalDetail() {
        val fakeApi = apiWithAudiobook()
        MyspotiRuntime.useApi(fakeApi)
        val vm = SearchViewModel(AppRepository(Api(app)), CurrentSongState())
        val localBook = testLocalBook()
        vm.localAudiobooksProvider = { listOf(localBook) }
        vm.openAudiobooksProvider = { emptyList() }

        val results = SearchResults(
            audiobooks = listOf(PodcastModel("spotify:audiobook:ab123", "Dune", "Frank Herbert", "")),
        )
        vm.query = "project"
        vm.selectSource(SearchSource.Spotify)

        val deadline = System.currentTimeMillis() + 2_000L
        while (vm.localAudiobooks.value.isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(25)
        }

        var navigatedToLocalBook = ""
        rule.setContent {
            SpotuiTheme {
                ProvideWindowSize {
                    val nav = rememberNavController()
                    NavHost(navController = nav, startDestination = Routes.Search.route) {
                        composable(Routes.Search.route) {
                            SumUpSearchScreen(
                                navController = nav,
                                results = results,
                                searchViewModel = vm,
                            )
                        }
                        composable("${Routes.LocalAudiobook.route}/{id}") { backStack ->
                            navigatedToLocalBook = backStack.arguments?.getString("id").orEmpty()
                        }
                    }
                }
            }
        }
        rule.waitForIdle()

        val audiobooksHeading = rule.activity.getString(R.string.search_filter_audiobooks)
        rule.onAllNodesWithText(audiobooksHeading)[1].performClick()
        rule.waitForIdle()

        rule.onNodeWithText("Project Hail Mary").assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals("book:local-1", navigatedToLocalBook)
    }

    @Test fun filterLocalAudiobooksMatchesTitleAuthorAndFolderNameTokensCaseInsensitively() {
        val books = listOf(
            testLocalBook(),
            testLocalBook().copy(
                id = "book:local-2",
                title = "Foundation",
                author = "Isaac Asimov",
                chapters = listOf(
                    LocalTrack(
                        id = 202L,
                        uri = Uri.parse("content://media/external/audio/media/202"),
                        title = "Part 1",
                        artist = "Isaac Asimov",
                        album = "Foundation",
                        durationMs = 90_000L,
                        artUri = Uri.EMPTY,
                        folder = "Audiobooks/SciFi Classics/",
                        isAudiobook = true,
                    ),
                ),
            ),
        )
        assertEquals(1, SearchViewModel.filterLocalAudiobooks(books, "andy hail").size)
        assertEquals("Foundation", SearchViewModel.filterLocalAudiobooks(books, "asimov").single().title)
        assertEquals("Foundation", SearchViewModel.filterLocalAudiobooks(books, "scifi classics").single().title)
        assertTrue(SearchViewModel.filterLocalAudiobooks(books, "tolkien").isEmpty())
    }

    @Test fun audiobooksPillSkipsYouTubeAndRadioOrdersLocalSavedCatalogOpenAndPaginates() {
        val vm = SearchViewModel(AppRepository(Api(app)), CurrentSongState())
        var ytCalls = 0
        var radioCalls = 0
        val offsetsRequested = mutableListOf<Int>()

        vm.ytSearchProvider = { ytCalls++; YouTubeSearchResults() }
        vm.radioSearchProvider = { radioCalls++; emptyList() }
        vm.localAudiobooksProvider = { listOf(testLocalBook()) }
        vm.openAudiobooksProvider = {
            listOf(
                com.music.spotui.data.audiobooks.OpenAudiobook(
                    id = "lv:100",
                    source = com.music.spotui.data.audiobooks.OpenAudiobookSource.LIBRIVOX,
                    sourceId = "100",
                    title = "Project Gutenberg Audio",
                    author = "Classic Author",
                    description = "",
                    coverUrl = "",
                    totalDurationMs = 120_000L,
                    chapterCount = 2,
                ),
            )
        }
        vm.spotifyAudiobookSearchProvider = { _, offset, _ ->
            offsetsRequested += offset
            kotlinx.coroutines.flow.flow {
                if (offset == 0) {
                    emit(
                        Response.Success(
                            com.music.spotui.data.api.AudiobookSearchPage(
                                items = listOf(
                                    PodcastModel("spotify:audiobook:cat1", "Dune Catalog", "Frank Herbert", "", saved = false, authors = listOf("Frank Herbert"), audiobook = true),
                                    PodcastModel("spotify:audiobook:sav1", "Dune Saved", "Frank Herbert", "", saved = true, authors = listOf("Frank Herbert"), audiobook = true),
                                ),
                                offset = 0,
                                total = 3,
                                nextOffset = 2,
                            ),
                        ),
                    )
                } else {
                    emit(
                        Response.Success(
                            com.music.spotui.data.api.AudiobookSearchPage(
                                items = listOf(
                                    PodcastModel("spotify:audiobook:cat2", "Dune Page 2", "Frank Herbert", "", saved = false, authors = listOf("Frank Herbert"), audiobook = true),
                                ),
                                offset = 2,
                                total = 3,
                                nextOffset = null,
                            ),
                        ),
                    )
                }
            }
        }

        rule.setContent {
            SpotuiTheme {
                ProvideWindowSize {
                    SumUpSearchScreen(
                        navController = rememberNavController(),
                        results = SearchResults(),
                        searchViewModel = vm,
                    )
                }
            }
        }

        val audiobooksPillText = rule.activity.getString(R.string.search_source_audiobooks)
        vm.query = "project"
        rule.onAllNodesWithText(audiobooksPillText)[0].performClick()

        val deadline = System.currentTimeMillis() + 2_000L
        while ((vm.audiobookCatalog.value.isEmpty() || vm.openAudiobooks.value.isEmpty()) && System.currentTimeMillis() < deadline) {
            Thread.sleep(25)
        }
        rule.waitForIdle()

        assertEquals(0, ytCalls)
        assertEquals(0, radioCalls)
        assertEquals(listOf(0), offsetsRequested)
        // Saved Spotify audiobook is sorted ahead of unsaved Spotify catalog audiobook
        assertEquals(listOf("spotify:audiobook:sav1", "spotify:audiobook:cat1"), vm.audiobookCatalog.value.map { it.id })

        val verticalList = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        rule.onNodeWithText("Project Hail Mary").assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.search_audiobook_badge_local)).assertIsDisplayed()
        rule.onNodeWithText("Dune Saved").assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.audiobook_library_saved)).assertIsDisplayed()
        rule.onNodeWithText("Dune Catalog").assertIsDisplayed()
        rule.onNode(verticalList).performScrollToNode(hasText("Project Gutenberg Audio"))
        rule.onNodeWithText("Project Gutenberg Audio").assertIsDisplayed()

        // Pagination via "Load more audiobooks" button
        val loadMoreText = rule.activity.getString(R.string.search_audiobooks_load_more)
        rule.onNode(verticalList).performScrollToNode(hasText(loadMoreText))
        rule.onNodeWithText(loadMoreText).assertIsDisplayed().performClick()
        val deadline2 = System.currentTimeMillis() + 2_000L
        while (vm.audiobookCatalog.value.size < 3 && System.currentTimeMillis() < deadline2) {
            Thread.sleep(25)
        }
        rule.waitForIdle()

        assertEquals(listOf(0, 2), offsetsRequested)
        rule.onNode(verticalList).performScrollToNode(hasText("Dune Page 2"))
        rule.onNodeWithText("Dune Page 2").assertIsDisplayed()
    }

    @Test fun audiobooksEmptyStateShowsDedicatedNoAudiobooksMessage() {
        val vm = SearchViewModel(AppRepository(Api(app)), CurrentSongState())
        vm.localAudiobooksProvider = { emptyList() }
        vm.openAudiobooksProvider = { emptyList() }
        vm.spotifyAudiobookSearchProvider = { _, _, _ ->
            kotlinx.coroutines.flow.flow {
                emit(Response.Success(com.music.spotui.data.api.AudiobookSearchPage(emptyList(), 0, 0, null)))
            }
        }
        vm.query = "nonexistentbook"
        vm.selectSource(SearchSource.Audiobooks)

        val deadline = System.currentTimeMillis() + 2_000L
        while (vm.audiobookCatalogLoading.value && System.currentTimeMillis() < deadline) {
            Thread.sleep(25)
        }

        rule.setContent {
            SpotuiTheme {
                ProvideWindowSize {
                    SumUpSearchScreen(
                        navController = rememberNavController(),
                        results = SearchResults(),
                        searchViewModel = vm,
                    )
                }
            }
        }
        rule.waitForIdle()

        val emptyText = rule.activity.getString(R.string.search_audiobooks_empty, "nonexistentbook")
        rule.onNodeWithText(emptyText).assertIsDisplayed()
    }
}
