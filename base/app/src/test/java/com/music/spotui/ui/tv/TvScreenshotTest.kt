/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.ui.tv

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.spotui.data.entity.AlbumsModel
import com.music.spotui.data.entity.ArtistOverviewModel
import com.music.spotui.data.entity.ArtistTrackUi
import com.music.spotui.data.entity.ArtistsModel
import com.music.spotui.data.entity.ContextPageModel
import com.music.spotui.data.entity.HomeItem
import com.music.spotui.data.entity.HomeSection
import com.music.spotui.data.entity.LibraryEntry
import com.music.spotui.data.entity.SearchResults
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.look.MeshPalette
import com.music.spotui.ui.vibes.VibeCategory
import com.music.spotui.ui.vibes.VibeItem
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = Application::class)
class TvScreenshotTest {
    @get:Rule val rule = createComposeRule()

    @Before
    fun setupGraph() {
        com.music.spotui.di.Graph::class.java.getDeclaredField("app").apply { isAccessible = true }.set(null, RuntimeEnvironment.getApplication())
    }

    private fun shoot(name: String, act: (() -> Unit)? = null, content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent { RemoteMode(content) }
        rule.mainClock.advanceTimeBy(1_000)
        if (act != null) { act(); rule.mainClock.advanceTimeBy(600) }
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/tv-$name.png")
    }

    @Composable
    private fun RemoteMode(content: @Composable () -> Unit) {
        val inputMode = LocalInputModeManager.current
        LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard) }
        content()
    }

    private fun focus(text: String) { rule.onNode(hasText(text) and hasClickAction()).requestFocus() }

    private fun song(i: Int, title: String, artist: String) =
        SongsModel(i, title, "Album", artist, "", "spotify:track:$i", durationMs = 180_000 + i * 7_000)

    private val songs = listOf(
        song(1, "Midnight City", "M83"), song(2, "Breathe Deeper", "Tame Impala"), song(3, "Nightcall", "Kavinsky"),
        song(4, "Instant Crush", "Daft Punk, Julian Casablancas"), song(5, "Electric Feel", "MGMT"), song(6, "Redbone", "Childish Gambino"),
        song(7, "The Less I Know the Better", "Tame Impala"), song(8, "Kids", "MGMT"), song(9, "Genesis", "Justice"), song(10, "Odd Look", "Kavinsky, The Weeknd"),
    )

    private fun playlists(n: Int, prefix: String) =
        List(n) { HomeItem.Playlist("$prefix ${it + 1}", "", "Mix of the week", id = "pl$prefix$it") }

    private val sampleArtist = ArtistOverviewModel(
        id = "a1",
        name = "Fleetwood Mac",
        verified = true,
        monthlyListeners = 46_660_706,
        biography = "While most bands undergo a number of changes over the course of their careers, few experienced a more radical stylistic evolution.",
        topTracks = songs.map { ArtistTrackUi(it) },
        popularReleases = List(6) { AlbumsModel(it, "Fleetwood Mac", "", "Release ${it + 1}", "1977", spotifyId = "r$it") },
        appearsOn = List(6) { AlbumsModel(it, "Various", "", "Collection ${it + 1}", "2020", spotifyId = "ap$it") },
        relatedArtists = listOf("Billy Joel", "America", "Stevie Nicks", "The Police", "Billy Idol", "Prince").mapIndexed { i, n -> ArtistsModel(n, "", id = "ra$i") },
    )

    @Test fun home() = shoot("home") { homeContent() }

    @Test fun homeFocused() = shoot("home-focused", { focus("Daily Mix 2") }) { homeContent() }

    @Test fun tabsFocused() = shoot("tabs-focused", { focus("Library") }) { homeContent() }

    @Composable
    private fun homeContent() {
        TvFrame(
            tab = TvTab.Home,
            onSelect = {},
            miniTitle = "Out of Touch",
            miniSubtitle = "Daryl Hall & John Oates",
            miniPlaying = true,
        ) {
            TvHomeShelves(
                greeting = "Good evening",
                feedSections = listOf(
                    HomeSection("", playlists(8, "Daily Mix")),
                    HomeSection("Your top mixes", playlists(8, "Discover")),
                    HomeSection("Popular radio", playlists(8, "Radio")),
                ),
                onOpen = {},
            )
        }
    }

    @Test fun library() = shoot("library") {
        val entries = List(14) { i ->
            LibraryEntry("pl$i", if (i == 0) "Liked Songs" else "Playlist $i", "Playlist · Potify", "", isPlaylist = true, uri = if (i == 0) "spotify:collection:tracks" else "spotify:playlist:pl$i")
        }
        TvFrame(TvTab.Library, {}, miniTitle = "Out of Touch", miniSubtitle = "Daryl Hall & John Oates") {
            TvLibraryContent(entries, selectedFilter = 0, onFilter = {}, onClick = {})
        }
    }

    @Test fun list() = shoot("list") { listContent() }

    @Test fun listFocused() = shoot("list-focused", { focus("Nightcall") }) { listContent() }

    @Composable
    private fun listContent() {
        val entry = LibraryEntry("pl1", "Liked Songs", "Morish", "", isPlaylist = true, uri = "spotify:collection:tracks")
        TvFrame(TvTab.Library, {}) {
            TvSongsPage(entry, ContextPageModel("spotify:collection:tracks", "liked", "Liked Songs", "", ownerName = "Morish", tracks = songs), {}, {}, {})
        }
    }

    @Test fun searchBar() = shoot("search-bar") {
        TvFrame(TvTab.Search, {}) {
            androidx.compose.foundation.layout.Column(Modifier.padding(top = 10.dp)) {
                TvSearchBarField(
                    query = "",
                    onQuery = {},
                    onSubmit = {},
                    onClear = {},
                    barFocused = true,
                    onFocused = {},
                    modifier = Modifier.fillMaxWidth().padding(horizontal = TvSpace.start),
                )
            }
        }
    }

    @Test fun homeSpotlight() = shoot("home-spotlight") {
        TvFrame(
            tab = TvTab.Home,
            onSelect = {},
            miniTitle = "Out of Touch",
            miniSubtitle = "Daryl Hall & John Oates",
            miniPlaying = true,
        ) {
            TvHomeShelves(
                greeting = "Good evening",
                feedSections = listOf(
                    HomeSection("", playlists(4, "Daily Mix")),
                    HomeSection(
                        "Picked for you",
                        listOf(
                            HomeItem.Playlist(
                                name = "Angry Mix",
                                imageUrl = "",
                                subtitle = "Imagine Dragons, Róisín Murphy",
                                id = "pl_angry",
                                owner = "Potify",
                                description = "High-energy rock, indie anthems, and bold vocal hooks to power through.",
                                trackCount = 50,
                            ),
                        ),
                    ),
                    HomeSection(
                        "Podcasts",
                        listOf(
                            HomeItem.Show(
                                id = "pod1",
                                name = "Waveform: The MKBHD Podcast",
                                imageUrl = "",
                                subtitle = "Vox Media Podcast Network",
                                isEpisode = false,
                                uri = "spotify:show:pod1",
                                description = "A tech podcast for the gadget lovers and tech heads among us from Marques Brownlee.",
                            ),
                        ),
                    ),
                ),
                onOpen = {},
            )
        }
    }

    @Test fun search() = shoot("search") {
        TvFrame(TvTab.Search, {}) {
            TvSearchResults(SearchResults(
                songs = songs.take(8),
                artists = listOf("M83", "Tame Impala", "Kavinsky", "MGMT", "Justice", "Daft Punk", "Air").mapIndexed { i, n -> ArtistsModel(n, "", id = "a$i") },
                albums = List(8) { AlbumsModel(it, "M83", "", "Album ${it + 1}", "2011", spotifyId = "al$it") },
                shows = listOf(com.music.spotui.data.entity.PodcastModel("p1", "Waveform", "MKBHD", "")),
                audiobooks = listOf(com.music.spotui.data.entity.PodcastModel("b1", "Pride and Prejudice", "Jane Austen", "", audiobook = true)),
            ), onOpen = {}, onSong = {})
        }
    }

    @Test fun cardsFocused() = shoot("cards-focused", { focus("Album 2") }) {
        TvFrame(TvTab.Search, {}) {
            TvSearchResults(SearchResults(
                albums = List(8) { AlbumsModel(it, "M83", "", "Album ${it + 1}", "2011", spotifyId = "al$it") },
                artists = listOf("M83", "Tame Impala", "Kavinsky", "MGMT").mapIndexed { i, n -> ArtistsModel(n, "", id = "a$i") },
            ), onOpen = {}, onSong = {})
        }
    }

    @Test fun artist() = shoot("artist") {
        TvFrame(TvTab.Search, {}) { TvArtistPage(sampleArtist, {}, initialTab = 0) { _, _ -> } }
    }

    @Test fun artistFans() = shoot("artist-fans") {
        TvFrame(TvTab.Search, {}) { TvArtistPage(sampleArtist, {}, initialTab = 4) { _, _ -> } }
    }

    @Test fun artistDiscography() = shoot("artist-discography") {
        TvFrame(TvTab.Search, {}) { TvArtistPage(sampleArtist, {}, initialTab = 2) { _, _ -> } }
    }

    @Test fun player() = shoot("player") { playerContent(TvPlayerMode.NONE, idle = false) }

    @Test fun playerRadio() = shoot("player-radio") {
        TvFrame(TvTab.NowPlaying, {}, miniTitle = "Radio Paradise", miniSubtitle = "Eclectic Mix", miniPlaying = true) {
            TvPlayerScreen(
                state = TvPlayerState(
                    title = "Radio Paradise",
                    artist = "Eclectic Mix",
                    playing = true,
                    positionMs = { 128_000L },
                    durationMs = 0L,
                    liked = false,
                ),
                actions = TvPlayerActions(),
                palette = MeshPalette(listOf(Color(0xFF193C7A), Color(0xFF0E2144), Color(0xFF1F3B73), Color(0xFF112233))),
                initialMode = TvPlayerMode.NONE,
                isRadio = true,
                radioQualityLabel = "FLAC · 320 kbps · USA",
                onArtist = {},
                onDevices = {},
            ) { queue, modifier ->
                if (queue) FakeQueue(modifier) else FakeLyrics(modifier)
            }
        }
    }

    @Test fun playerEpisode() = shoot("player-episode") { podcastPlayerContent(TvPodcastPanel.NONE) }

    @Test fun playerPodcastChapters() = shoot("player-podcast-chapters") { podcastPlayerContent(TvPodcastPanel.CHAPTERS) }

    @Test fun playerPodcastAbout() = shoot("player-podcast-about") { podcastPlayerContent(TvPodcastPanel.ABOUT) }

    @Test fun showPodcast() = shoot("show-podcast") {
        val sp = com.music.spotui.data.entity.ShowPage(
            show = com.music.spotui.data.entity.PodcastModel(
                id = "p1",
                name = "Waveform: The MKBHD Podcast",
                publisher = "Vox Media Podcast Network",
                coverUri = "",
                description = "A tech podcast for gadget lovers and tech heads among us from Marques Brownlee.",
                rating = 4.8,
                ratingCount = 12450,
            ),
            items = listOf(
                SongsModel(1, "Episode 104: The Future of TV Audio", "Waveform", "Waveform", "", "episode:104", durationMs = 2_400_000, description = "We break down spatial audio on TVs, soundbars, and open-source clients.", releaseDate = "2026-12-20", playedPositionMs = 540_000),
                SongsModel(2, "Episode 103: Phones of the Year", "Waveform", "Waveform", "", "episode:103", durationMs = 3_120_000, description = "Camera tests, battery life wins, and our top picks.", releaseDate = "2026-12-13", played = true),
                SongsModel(3, "Episode 102: Smartwatches & Wear OS", "Waveform", "Waveform", "", "episode:102", durationMs = 2_700_000, description = "Round vs square screens and battery expectations.", releaseDate = "2026-12-06"),
            ),
            audiobook = false,
            contextUri = "spotify:show:p1",
        )
        TvFrame(TvTab.Home, {}) { TvShowPage(sp, canFollow = true, following = false) {} }
    }

    @Test fun showAudiobookAbout() = shoot("show-audiobook-about") {
        val book = com.music.spotui.data.entity.ShowPage(
            show = com.music.spotui.data.entity.PodcastModel(
                id = "lv:123",
                name = "Pride and Prejudice",
                publisher = "Jane Austen",
                coverUri = "",
                description = "Elizabeth Bennet navigates manners, upbringing, morality, and marriage in Regency England.",
                authors = listOf("Jane Austen"),
                narrators = listOf("Karen Savage"),
                audiobook = true,
                rating = 4.9,
                ratingCount = 8230,
                durationMs = 41_400_000L,
                accessLabel = "Free · LibriVox",
            ),
            items = listOf(
                SongsModel(1, "Chapter 1", "Pride and Prejudice", "Jane Austen", "", "lv:123:1", durationMs = 480_000),
                SongsModel(2, "Chapter 2", "Pride and Prejudice", "Jane Austen", "", "lv:123:2", durationMs = 420_000),
            ),
            audiobook = true,
            contextUri = "spotify:audiobook:lv:123",
        )
        TvFrame(TvTab.Home, {}) { TvShowPage(book, initialTab = 1) {} }
    }

    @Composable
    private fun podcastPlayerContent(panel: TvPodcastPanel) {
        val overlay = panel == TvPodcastPanel.CHAPTERS || panel == TvPodcastPanel.ABOUT || panel == TvPodcastPanel.QUEUE
        val sampleShow = com.music.spotui.data.entity.ShowPage(
            show = com.music.spotui.data.entity.PodcastModel(
                id = "p1",
                name = "Waveform",
                publisher = "Vox Media Podcast Network",
                coverUri = "",
                description = "A tech podcast for gadget lovers and tech heads among us.",
                authors = listOf("Marques Brownlee", "Andrew Manganelli"),
            ),
            items = listOf(
                SongsModel(1, "Episode 104: The Future of TV Audio", "Waveform", "Waveform", "", "episode:104", durationMs = 2_400_000, description = "Spatial audio, TV soundbars, and more.", playedPositionMs = 540_000),
                SongsModel(2, "Episode 103: Phones of the Year", "Waveform", "Waveform", "", "episode:103", durationMs = 3_120_000, description = "Our annual phone awards."),
                SongsModel(3, "Episode 102: Smartwatches", "Waveform", "Waveform", "", "episode:102", durationMs = 2_700_000, description = "Wear OS and battery life."),
            ),
            audiobook = false,
            contextUri = "spotify:show:p1",
        )
        TvFrame(TvTab.NowPlaying, {}, miniTitle = "Episode 104", miniSubtitle = "Waveform", miniContextLabel = "Waveform", miniPlaying = true, hideTopBar = overlay) {
            TvPodcastPlayerScreen(
                state = TvPlayerState(
                    title = "Episode 104: The Future of TV Audio",
                    artist = "Waveform",
                    contextName = "Waveform",
                    playing = true,
                    positionMs = { 540_000L },
                    durationMs = 2_400_000L,
                    isEpisode = true,
                ),
                actions = TvPlayerActions(),
                palette = MeshPalette(listOf(Color(0xFF1E3B42), Color(0xFF102026), Color(0xFF284850), Color(0xFF121A1D))),
                showPage = sampleShow,
                episodeUri = "spotify:episode:104",
                showUri = "spotify:show:p1",
                isAudiobook = false,
                speed = 1.2,
                initialPanel = panel,
                queuePanel = { FakeQueue(it) },
            )
        }
    }

    @Test fun playerLyrics() = shoot("player-lyrics") { playerContent(TvPlayerMode.LYRICS, idle = false) }

    @Test fun playerLyricsIdle() = shoot("player-lyrics-idle") { playerContent(TvPlayerMode.LYRICS, idle = true) }

    @Test fun playerQueue() = shoot("player-queue") { playerContent(TvPlayerMode.QUEUE, idle = false) }

    @Test fun playerAbout() = shoot("player-about") { playerContent(TvPlayerMode.ABOUT, idle = false) }

    @Test fun playerSeek() = shoot("player-seek") { playerContent(TvPlayerMode.NONE, idle = false) }

    @Composable
    private fun playerContent(mode: TvPlayerMode, idle: Boolean) {
        val hideBar = mode == TvPlayerMode.QUEUE || mode == TvPlayerMode.ABOUT || (idle && mode == TvPlayerMode.LYRICS)
        TvFrame(TvTab.NowPlaying, {}, miniTitle = "Out of Touch", miniSubtitle = "Daryl Hall & John Oates", miniContextLabel = "Liked Songs", miniPlaying = true, hideTopBar = hideBar) {
            TvPlayerScreen(
                state = TvPlayerState(
                    title = "Out of Touch",
                    artist = "Daryl Hall & John Oates",
                    contextName = "Liked Songs",
                    playing = true,
                    positionMs = { 74_000L },
                    durationMs = 249_000L,
                    shuffle = true,
                    smart = true,
                    isSmartPick = true,
                    repeatMode = TvRepeat.ALL,
                    liked = true,
                ),
                actions = TvPlayerActions(),
                palette = MeshPalette(listOf(Color(0xFF193C7A), Color(0xFF0E2144), Color(0xFF1F3B73), Color(0xFF112233))),
                artistOverview = sampleArtist.copy(name = "Daryl Hall & John Oates"),
                initialMode = mode,
                initialIdle = idle,
                onArtist = {},
                onDevices = {},
            ) { queue, modifier ->
                if (queue) FakeQueue(modifier) else FakeLyrics(modifier)
            }
        }
    }

    @Test fun clips() = shoot("clips") {
        TvFrame(TvTab.Clips, {}) {
            TvClipsContent(
                item = VibeItem(song(1, "No. 1 Party Anthem", "Arctic Monkeys"), VibeCategory.FOR_YOU),
                liked = false,
                muted = false,
                playing = true,
                progress = 0.38f,
                hasPrev = true,
                hasNext = true,
                onPrev = {},
                onNext = {},
                onToggleMute = {},
                onToggleLike = {},
                onPlayFull = {},
            )
        }
    }

    @Test fun radio() = shoot("radio") {
        val sampleStations = listOf(
            com.music.spotui.radio.RadioStation(
                stationUuid = "r1",
                name = "BBC Radio 6 Music",
                streamUrl = "https://example.com/6music.mp3",
                favicon = "",
                homepage = "",
                country = "United Kingdom",
                countryCode = "GB",
                language = "english",
                tags = listOf("alternative", "indie"),
                codec = "MP3",
                bitrateKbps = 128,
                hls = false,
                votes = 1200,
                clickCount = 5400,
                lastCheckOk = true,
            ),
            com.music.spotui.radio.RadioStation(
                stationUuid = "r2",
                name = "Lofi Girl Radio",
                streamUrl = "https://example.com/lofi.mp3",
                favicon = "",
                homepage = "",
                country = "France",
                countryCode = "FR",
                language = "english",
                tags = listOf("lofi", "chill"),
                codec = "MP3",
                bitrateKbps = 192,
                hls = false,
                votes = 980,
                clickCount = 4100,
                lastCheckOk = true,
            ),
            com.music.spotui.radio.RadioStation(
                stationUuid = "r3",
                name = "All India Radio Vivid Bharti",
                streamUrl = "https://example.com/air.m3u8",
                favicon = "",
                homepage = "",
                country = "India",
                countryCode = "IN",
                language = "hindi",
                tags = listOf("bollywood", "retro"),
                codec = "AAC",
                bitrateKbps = 96,
                hls = true,
                votes = 750,
                clickCount = 3200,
                lastCheckOk = true,
            ),
        )
        TvFrame(TvTab.Radio, {}, miniTitle = "Out of Touch", miniSubtitle = "Daryl Hall & John Oates", miniPlaying = true) {
            TvRadioContent(
                query = "",
                regionCode = "",
                genres = listOf("pop", "rock", "news", "jazz", "lofi", "chill"),
                selectedGenre = "",
                favorites = sampleStations.take(1),
                results = sampleStations,
                error = false,
                shuffling = false,
                onQuery = {},
                onClearQuery = {},
                onPickRegion = {},
                onPickGenre = {},
                onRefresh = {},
                onShuffle = {},
                onPlayStation = {},
                onToggleFavorite = {},
            )
        }
    }

    @Test fun settings() = shoot("settings") {
        TvFrame(TvTab.Settings, {}) { TvSettings(onOpenExtensions = {}, onBlackout = {}) }
    }

    @Test fun settingsPlayback() = shoot("settings-playback") {
        TvFrame(TvTab.Settings, {}) { TvSettings(initialCategory = 1, onOpenExtensions = {}, onBlackout = {}) }
    }

    @Test fun settingsDisplay() = shoot("settings-display") {
        TvFrame(TvTab.Settings, {}) { TvSettings(initialCategory = 2, onOpenExtensions = {}, onBlackout = {}) }
    }

    @Test fun homeLongMiniTitle() = shoot("home-long-mini") {
        TvFrame(
            tab = TvTab.Home,
            onSelect = {},
            miniTitle = "Bohemian Rhapsody - Remastered 2011 Extended Edition",
            miniSubtitle = "Queen, Royal Philharmonic Orchestra",
            miniPlaying = false,
        ) {
            TvHomeShelves(
                greeting = "Good evening",
                feedSections = listOf(
                    HomeSection("", playlists(8, "Daily Mix")),
                    HomeSection("Your top mixes", playlists(8, "Discover")),
                ),
                onOpen = {},
            )
        }
    }

    @Test fun showAudiobook() = shoot("show-audiobook") {
        val book = com.music.spotui.data.entity.ShowPage(
            show = com.music.spotui.data.entity.PodcastModel(
                id = "lv:123",
                name = "Pride and Prejudice",
                publisher = "Jane Austen",
                coverUri = "",
                description = "Public domain classic recording from LibriVox, playable directly for free on TV.",
                authors = listOf("Jane Austen"),
                audiobook = true,
                isPaid = false,
                accessLabel = "Free · LibriVox",
            ),
            items = List(6) { i -> song(i + 1, "Chapter ${i + 1}", "Jane Austen") },
            audiobook = true,
        )
        TvFrame(TvTab.Library, {}) { TvShowPage(book, paidLocked = false) {} }
    }

    @Test fun devices() = shoot("devices") {
        TvDevicesList(listOf(
            SongPlayer.ConnectDevice("1", "Salon TV", "TV", isSelf = true, isActive = false),
            SongPlayer.ConnectDevice("2", "Pixel 9", "SMARTPHONE", isSelf = false, isActive = true),
            SongPlayer.ConnectDevice("3", "Kitchen speaker", "CAST_AUDIO", isSelf = false, isActive = false),
        )) {}
    }

    @Composable
    private fun FakeLyrics(modifier: Modifier) {
        Column(modifier.padding(top = 12.dp)) {
            listOf("Shake it up is all that we know", "Using bodies up as we go", "I'm waking up to fantasy", "The shades all around are the colors we used to see", "Broken ice still melts in the sun")
                .forEachIndexed { i, line ->
                    Text(
                        line,
                        color = Color.White.copy(alpha = if (i == 2) 1f else 0.50f),
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
        }
    }

    @Composable
    private fun FakeQueue(modifier: Modifier) {
        Column(modifier) {
            songs.take(6).forEachIndexed { idx, s ->
                QueueRow(
                    title = s.title,
                    artist = s.singer,
                    cover = s.coverUri,
                    isCurrent = false,
                    explicit = s.explicit,
                    isSmartPick = idx == 1 || idx == 4,
                    onClick = {},
                )
            }
        }
    }
}
