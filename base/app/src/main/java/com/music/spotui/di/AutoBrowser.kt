package com.music.spotui.di

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import app.myspoti.api.MediaKind
import app.myspoti.api.best
import app.myspoti.api.groupRecents
import app.myspoti.engine.R
import app.myspoti.host.android.MyspotiRuntime
import com.music.spotui.data.DataSaver
import com.music.spotui.data.api.Response
import com.music.spotui.data.entity.ContextPageModel
import com.music.spotui.data.entity.HomeItem
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.local.LocalLibrary
import com.music.spotui.data.local.LocalMusic
import com.music.spotui.data.offline.LocalPlayPlan
import com.music.spotui.data.offline.OfflineCollections
import com.music.spotui.data.offline.OfflineStore
import com.music.spotui.data.offline.OfflineTrack
import com.music.spotui.data.preferences.AndroidAutoPrefs
import com.music.spotui.radio.RadioCoverGenerator
import com.music.spotui.radio.RadioCustomStreams
import com.music.spotui.radio.RadioFavoritesStore
import com.music.spotui.radio.RadioPlayer
import com.music.spotui.radio.RadioStation
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class AudioNotReady(what: String) : IllegalStateException("player not ready: $what")

/**
 * Android Auto Media3 browse & voice search tree.
 *
 * Exposes **exact 4 root tabs** (defaulting to):
 * 1. `quick_picks` (`Quick Picks` — 2×3 grid mixing Live Radio, Unified Audiobooks, New Episodes, Liked & Recents)
 * 2. `playlists` (`Playlists` — alphabetical A–Z list)
 * 3. `albums` (`Albums` — grid)
 * 4. Configured 4th tab (`Settings > Android Auto`, default `offline` = `Offline` local downloads/files/audiobooks)
 *
 * Legacy media IDs (`home`, `library`, `podcasts`, `downloads`) remain resolvable for compatibility.
 * Every artwork URI uses `content://${applicationId}.artwork/...` or `android.resource://...` (never raw `https://`).
 */
@UnstableApi
object AutoBrowser {
    const val ROOT = "root"
    private const val TIMEOUT_MS = 15_000L
    private const val MAX_ITEMS = 300
    private const val READY_WAIT_MS = 25_000L
    private const val HOME_RECENTS = 6
    private const val HOME_SHELVES = 4
    private const val HOME_PER_SHELF = 6
    private const val MAX_PAGES = 30
    private const val FULL_LIST_MS = 120_000L
    private const val LIKED_URI = "spotify:collection:tracks"
    private const val SHOW = "show"

    private val pages: MutableMap<String, ContextPageModel> = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, ContextPageModel>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ContextPageModel>) = size > MAX_PAGES
        },
    )
    private val ytSearchItems = java.util.concurrent.ConcurrentHashMap<String, com.music.spotui.video.YouTubeTrackItem>()
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    fun clearSession() {
        pages.clear()
        ytSearchItems.clear()
    }

    suspend fun children(context: Context, parentId: String): List<MediaItem> {
        when {
            parentId == ROOT -> return rootTabs(context)
            parentId == "offline" || parentId == "downloads" -> return offlineTab(context)
            parentId == "radio" -> return radioTab(context)
            parentId == "audiobooks" -> return audiobooksTab(context)
            parentId == "library" -> return libraryTab(context)
            parentId == "dsongs" -> return downloadedSongs("")
            parentId.startsWith("dl:") -> return downloadedSongs(parentId.removePrefix("dl:"))
            parentId == "lbooks" -> return localAudiobookItems(context)
            parentId.startsWith("lbook:") -> return localBookChapters(context, parentId.removePrefix("lbook:"))
        }
        if (!OfflineStore.isOnline(context)) offlineContext(parentId)?.let { return it }
        if (parentId == "quick_picks") {
            return quickPicksTab(context)
        }
        if (!awaitPlayer()) throw AudioNotReady("browse $parentId")
        return when {
            parentId == "home" -> homeTab(context)
            parentId == "playlists" -> playlistsAlphabetical()
            parentId == "albums" -> albumsList()
            parentId == "artists" -> Graph.api.getFollowedArtists().filter { it.id.isNotBlank() }.take(MAX_ITEMS).map { a ->
                browsable("ar:${a.id}|${a.name}", a.name, art(a.coverUri))
            }
            parentId == "podcasts" -> podcastsTab(context)
            parentId == "newep" -> Graph.api.getNewEpisodes().take(MAX_ITEMS).map { playable("", it) }
            parentId.startsWith("sh:") -> showEpisodes(parentId.removePrefix("sh:"))
            parentId.startsWith("ab:") -> bookChapters(parentId.removePrefix("ab:"))
            parentId == "liked" || parentId.startsWith("pl:") || parentId.startsWith("al:") -> tracksOf(context, contextPage(parentId))
            parentId.startsWith("ar:") -> artistFolder(context, parentId.removePrefix("ar:"))
            else -> emptyList()
        }
    }

    suspend fun item(context: Context, mediaId: String): MediaItem? = when {
        mediaId == ROOT -> browsable(ROOT, "Audioaura", null, grid = false)
        mediaId.startsWith("rad|") -> {
            val uuid = mediaId.removePrefix("rad|")
            findRadioStation(uuid)?.let { radioStationItem(context, it, group = null) }
        }
        else -> null
    }

    // ── Exact 4 Root Tabs ──

    private fun rootTabs(context: Context): List<MediaItem> {
        val fourth = AndroidAutoPrefs.fourthTab
        val fourthItem = when (fourth) {
            AndroidAutoPrefs.FourthTab.OFFLINE ->
                tab(context, "offline", R.string.aa_tab_offline, "aa_ic_downloads", grid = false)
            AndroidAutoPrefs.FourthTab.RADIO ->
                tab(context, "radio", R.string.aa_tab_radio, "aa_ic_radio", grid = true)
            AndroidAutoPrefs.FourthTab.AUDIOBOOKS ->
                tab(context, "audiobooks", R.string.aa_tab_audiobooks, "aa_ic_library", grid = true)
            AndroidAutoPrefs.FourthTab.PODCASTS ->
                tab(context, "podcasts", R.string.aa_tab_podcasts, "aa_ic_podcasts", grid = false)
        }
        return listOf(
            tab(context, "quick_picks", R.string.aa_tab_quick_picks, "aa_ic_home", grid = true),
            tab(context, "playlists", R.string.aa_playlists, "aa_ic_playlists", grid = false),
            tab(context, "albums", R.string.aa_albums, "aa_ic_albums", grid = true),
            fourthItem,
        )
    }

    private fun tab(context: Context, id: String, title: Int, icon: String, grid: Boolean): MediaItem {
        val style = if (grid) MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
        else MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
        val md = MediaMetadata.Builder()
            .setTitle(context.getString(title))
            .setArtworkUri(resource(context, icon))
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setExtras(
                Bundle().apply {
                    putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, style)
                    putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, style)
                },
            )
            .build()
        return MediaItem.Builder().setMediaId(id).setMediaMetadata(md).build()
    }

    // ── Quick Picks (2×3 playable/compact grid) ──

    private suspend fun quickPicksTab(context: Context): List<MediaItem> = kotlinx.coroutines.coroutineScope {
        val out = ArrayList<MediaItem>()
        val qpGroup = context.getString(R.string.aa_group_quick_picks)

        // Zero-latency tiles first (work even before Web Player comes up)
        out += browsable("liked", context.getString(R.string.collection_liked_songs_title), resource(context, "aa_ic_liked"), grid = true, group = qpGroup)
        if (AndroidAutoPrefs.includeRadioInQuickPicks) {
            val stations = (RadioFavoritesStore.list() + RadioCustomStreams.list()).distinctBy { it.stationUuid }.take(2)
            val radioGroup = context.getString(R.string.aa_group_live_radio)
            stations.forEach { st ->
                out += radioStationItem(context, st, group = radioGroup, grid = true)
            }
            if (stations.isEmpty()) {
                out += browsable("radio", context.getString(R.string.aa_tab_radio), resource(context, "aa_ic_radio"), grid = true, group = radioGroup)
            }
        }
        if (AndroidAutoPrefs.includeAudiobooksInQuickPicks) {
            val books = localAudiobooks(context).take(2)
            val booksGroup = context.getString(R.string.aa_group_audiobooks)
            books.forEach { b ->
                out += browsable("lbook:${b.id}", b.title, artLocal(b.artUri), subtitle = b.author, grid = true, group = booksGroup)
            }
        }
        if (com.music.spotui.data.api.Features.PODCASTS) {
            out += browsable("newep", context.getString(R.string.new_episodes_title), resource(context, "new_episodes_cover"), grid = true, group = qpGroup)
        }
        // Online recents / YT mixes if connected and player is ready
        if (OfflineStore.isOnline(context) && awaitPlayer()) {
            val recents = async { runCatching { recentItems(context) }.getOrDefault(emptyList()) }
            val feed = async { runCatching { firstResult { Graph.api.getHomeFeed() } }.getOrNull() }
            out += recents.await().take(HOME_RECENTS)
            feed.await()?.sections?.take(HOME_SHELVES)?.forEach { section ->
                val title = section.title.ifBlank { qpGroup }
                section.items.mapNotNull { homeItem(it, title) }.take(HOME_PER_SHELF).let(out::addAll)
            }
        }
        out
    }

    // ── Playlists (alphabetical A–Z list) & Albums (grid) ──

    private suspend fun playlistsAlphabetical(): List<MediaItem> {
        val remoteEntries = (firstResult { Graph.api.getLibrary() } ?: emptyList())
            .filter { it.isPlaylist && it.spotifyId != com.music.spotui.data.api.Api.HomeCache.LIKED_SONGS_ID }
        val localEntries = com.music.spotui.data.local.LocalPlaylists.list().map { pl ->
            com.music.spotui.data.entity.LibraryEntry(
                spotifyId = "local:${pl.id}",
                name = pl.name,
                coverUri = pl.items.firstOrNull()?.artUri.orEmpty(),
                subtitle = "${pl.items.size} tracks",
                isPlaylist = true,
            )
        }
        val combined = (remoteEntries + localEntries).sortedBy { it.name.lowercase() }
        return combined.take(MAX_ITEMS).map { e ->
            val mediaId = if (e.spotifyId.startsWith("local:")) "lpl:${e.spotifyId.removePrefix("local:")}" else "pl:${e.spotifyId}"
            browsable(mediaId, e.name, art(e.coverUri), subtitle = e.subtitle, grid = false)
        }
    }

    private suspend fun albumsList(): List<MediaItem> {
        val entries = (firstResult { Graph.api.getLibrary() } ?: emptyList())
            .filter { !it.isPlaylist && it.spotifyId != com.music.spotui.data.api.Api.HomeCache.LIKED_SONGS_ID }
            .sortedBy { it.name.lowercase() }
        return entries.take(MAX_ITEMS).map { e ->
            browsable("al:${e.spotifyId}", e.name, art(e.coverUri), subtitle = e.subtitle.ifBlank { e.artists }, grid = true)
        }
    }

    private suspend fun radioTab(context: Context): List<MediaItem> {
        val out = ArrayList<MediaItem>()
        val customs = RadioCustomStreams.list()
        val favs = RadioFavoritesStore.list()
        val customGroup = context.getString(R.string.aa_radio_custom_section)
        val favGroup = context.getString(R.string.aa_group_live_radio)
        customs.forEach { out += radioStationItem(context, it, group = customGroup, grid = true) }
        favs.forEach { out += radioStationItem(context, it, group = favGroup, grid = true) }
        return out
    }

    private suspend fun audiobooksTab(context: Context): List<MediaItem> {
        val out = ArrayList<MediaItem>()
        val localGroup = context.getString(R.string.aa_group_audiobooks)
        out += localAudiobookItems(context, group = localGroup)
        if (OfflineStore.isOnline(context) && awaitPlayer()) {
            val entries = Graph.api.followedShows().getOrNull().orEmpty()
                .filter { com.music.spotui.data.local.SpokenWordClassifier.isAudiobook(it) }
            entries.take(MAX_ITEMS).forEach { e ->
                val rawId = e.spotifyId.removePrefix(com.music.spotui.data.api.Api.SHOW_PREFIX)
                out += browsable("ab:$rawId", e.name, art(e.coverUri), subtitle = e.subtitle, grid = true, group = localGroup)
            }
        }
        return out
    }

    private suspend fun offlineTab(context: Context): List<MediaItem> {
        val out = ArrayList<MediaItem>()
        val songs = OfflineStore.list()
        if (songs.isNotEmpty()) {
            out += browsable(
                "dsongs",
                context.getString(R.string.aa_downloaded_songs),
                downloadedCover(songs.first()),
                subtitle = songs.size.toString(),
                grid = false,
            )
        }
        val books = localAudiobooks(context)
        if (books.isNotEmpty()) {
            val booksGroup = context.getString(R.string.aa_group_audiobooks)
            books.take(MAX_ITEMS).forEach { b ->
                out += browsable("lbook:${b.id}", b.title, artLocal(b.artUri), subtitle = b.author, grid = false, group = booksGroup)
            }
        }
        val lists = context.getString(R.string.aa_downloaded_lists)
        OfflineCollections.collections.values.sortedBy { it.name.lowercase() }.take(MAX_ITEMS).forEach { c ->
            val first = c.trackIds.firstNotNullOfOrNull { OfflineStore.tracks[it] }
            out += browsable("dl:${c.uri}", c.name, first?.let(::downloadedCover), group = lists)
        }
        return out
    }

    private fun libraryTab(context: Context): List<MediaItem> = buildList {
        add(browsable("liked", context.getString(R.string.collection_liked_songs_title), resource(context, "aa_ic_liked"), grid = false))
        if (com.music.spotui.data.api.Features.PODCASTS && com.music.spotui.data.preferences.NewEpisodesPinPref.pinned) {
            add(browsable("newep", context.getString(R.string.new_episodes_title), resource(context, "new_episodes_cover"),
                subtitle = context.getString(R.string.new_episodes_subtitle), grid = false))
        }
        add(browsable("playlists", context.getString(R.string.aa_playlists), resource(context, "aa_ic_playlists"), grid = false))
        add(browsable("albums", context.getString(R.string.aa_albums), resource(context, "aa_ic_albums"), grid = false))
        add(browsable("artists", context.getString(R.string.aa_artists), resource(context, "aa_ic_artists"), grid = false))
    }

    private suspend fun podcastsTab(context: Context): List<MediaItem> {
        val entries = Graph.api.followedShows().getOrElse { throw AudioNotReady("podcasts: ${it.message}") }
        val shows = context.getString(R.string.recents_filter_podcasts)
        val books = context.getString(R.string.audiobooks_title)
        return entries.take(MAX_ITEMS).mapNotNull { e ->
            val showPrefix = com.music.spotui.data.api.Api.SHOW_PREFIX
            when {
                e.spotifyId == com.music.spotui.data.api.Api.NEW_EPISODES_ID ->
                    browsable("newep", e.name, art(e.coverUri), subtitle = e.subtitle, grid = false)
                e.spotifyId.startsWith(showPrefix) && com.music.spotui.data.local.SpokenWordClassifier.isAudiobook(e) ->
                    browsable("ab:" + e.spotifyId.removePrefix(showPrefix), e.name, art(e.coverUri), subtitle = e.subtitle, grid = false, group = books)
                e.spotifyId.startsWith(showPrefix) ->
                    browsable("sh:" + e.spotifyId.removePrefix(showPrefix), e.name, art(e.coverUri), subtitle = e.subtitle, grid = false, group = shows)
                else -> null
            }
        }
    }

    private suspend fun showEpisodes(showId: String): List<MediaItem> {
        val episodes = firstResult { Graph.api.getShowEpisodes(showId) }.orEmpty()
        if (episodes.isEmpty()) return bookChapters(showId)
        val page = ContextPageModel(
            uri = "spotify:show:$showId",
            type = SHOW,
            name = episodes.first().album,
            coverUri = episodes.first().coverUri,
            tracks = episodes.take(MAX_ITEMS),
        )
        pages[page.uri] = page
        return page.tracks.map { playable(page.uri, it) }
    }

    private suspend fun bookChapters(bookId: String): List<MediaItem> {
        val showPage = firstResult { Graph.api.getShowPage("spotify:audiobook:$bookId") } ?: return emptyList()
        if (showPage.items.isEmpty()) return emptyList()
        val first = showPage.items.first()
        val page = ContextPageModel(
            uri = showPage.contextUri.ifBlank { "spotify:audiobook:$bookId" },
            type = SHOW,
            name = showPage.show.name.ifBlank { first.album },
            coverUri = showPage.coverUri.ifBlank { first.coverUri },
            tracks = showPage.items.take(MAX_ITEMS),
        )
        pages[page.uri] = page
        return page.tracks.map { playable(page.uri, it) }
    }

    private suspend fun localAudiobooks(context: Context): List<com.music.spotui.data.local.LocalAudiobook> {
        if (!LocalMusic.hasPermission(context)) return emptyList()
        val tracks = runCatching { LocalMusic.tracks(context, refresh = false) }.getOrDefault(emptyList())
        return LocalLibrary.groupAudiobooks(
            LocalLibrary.audiobookTracks(tracks),
            context.getString(R.string.local_unknown_artist),
        )
    }

    private suspend fun localAudiobookItems(context: Context, group: String? = null): List<MediaItem> =
        localAudiobooks(context).take(MAX_ITEMS).map { b ->
            browsable("lbook:${b.id}", b.title, artLocal(b.artUri), subtitle = b.author, grid = false, group = group)
        }

    private suspend fun localBookChapters(context: Context, bookId: String): List<MediaItem> {
        val book = localAudiobooks(context).firstOrNull { it.id == bookId } ?: return emptyList()
        return book.chapters.take(MAX_ITEMS).mapIndexed { idx, ch ->
            val md = MediaMetadata.Builder()
                .setTitle(ch.title)
                .setArtist(ch.artist)
                .setAlbumTitle(book.title)
                .setArtworkUri(artLocal(ch.artUri))
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .build()
            MediaItem.Builder().setMediaId("lbookplay|$bookId|$idx").setMediaMetadata(md).build()
        }
    }

    private suspend fun artistFolder(context: Context, raw: String): List<MediaItem> {
        val (id, name) = raw.split("|", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        val overview = firstResult { Graph.api.getArtistOverview(name, id) }
        val songs = context.getString(R.string.aa_songs)
        val out = ArrayList<MediaItem>()
        if (id.isNotBlank() && !id.contains(':')) out += radioItem(context, "spotify:artist:$id", "", name)
        if (name.isNotBlank() || id.isNotBlank()) out += ytRadioItem(context, id, name)
        if (overview != null) {
            out += overview.topTracks.map { playable("spotify:artist:$id", it.song, songs) }
            out += overview.popularReleases.filter { it.spotifyId.isNotBlank() }.take(12).map {
                browsable("al:${it.spotifyId}", it.name, art(it.coverUri), subtitle = it.year, group = context.getString(R.string.aa_albums))
            }
        }
        return out
    }

    private suspend fun homeTab(context: Context): List<MediaItem> = kotlinx.coroutines.coroutineScope {
        val recents = async { runCatching { recentItems(context) }.getOrDefault(emptyList()) }
        val feed = async { runCatching { firstResult { Graph.api.getHomeFeed() } }.getOrNull() }
        val out = ArrayList<MediaItem>(recents.await())
        feed.await()?.sections?.take(HOME_SHELVES)?.forEach { section ->
            val title = section.title.ifBlank { context.getString(R.string.aa_home) }
            section.items.mapNotNull { homeItem(it, title) }.take(HOME_PER_SHELF).let(out::addAll)
        }
        out
    }

    private fun homeItem(item: HomeItem, group: String): MediaItem? = when (item) {
        is HomeItem.Playlist -> browsable(
            if (item.id == com.music.spotui.data.api.Api.HomeCache.LIKED_SONGS_ID) "liked" else "pl:${item.id}",
            item.name, art(item.imageUrl), group = group,
        ).takeIf { item.id.isNotBlank() }
        is HomeItem.Album -> browsable("al:${item.id}", item.name, art(item.imageUrl), subtitle = item.artists, group = group).takeIf { item.id.isNotBlank() }
        is HomeItem.Artist -> browsable("ar:${item.id}|${item.name}", item.name, art(item.imageUrl), group = group).takeIf { item.id.isNotBlank() }
        else -> null
    }

    private suspend fun recentItems(context: Context): List<MediaItem> {
        val entries = withTimeoutOrNull(TIMEOUT_MS) { MyspotiRuntime.api.recents.recentEntries(0, 50).items } ?: return emptyList()
        val title = context.getString(R.string.aa_recent)
        val seen = HashSet<String>()
        return groupRecents(entries).flatMap { it.groups }.filter { it.music }.mapNotNull { g ->
            val c = g.context
            val id = c.uri.substringAfterLast(':')
            val mediaId = when {
                c.kind == MediaKind.PLAYLIST -> "pl:$id"
                c.kind == MediaKind.ALBUM -> "al:$id"
                c.kind == MediaKind.ARTIST -> "ar:$id|${c.title}"
                c.kind == MediaKind.COLLECTION && c.uri == LIKED_URI -> "liked"
                else -> return@mapNotNull null
            }
            if (id.isBlank() || !seen.add(mediaId)) return@mapNotNull null
            browsable(mediaId, c.title, art(c.images.best(300)?.url), subtitle = c.subtitle.orEmpty(), group = title)
        }.take(HOME_RECENTS)
    }

    private fun downloadedSongs(listUri: String): List<MediaItem> =
        downloadedIds(listUri).take(MAX_ITEMS).mapNotNull { OfflineStore.tracks[it] }.map { t ->
            val md = MediaMetadata.Builder()
                .setTitle(t.title)
                .setArtist(t.artist)
                .setArtworkUri(ArtworkProvider.uriForDownloaded(t))
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setExtras(hints(MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM, null))
                .build()
            MediaItem.Builder().setMediaId("d|$listUri|${t.trackId}").setMediaMetadata(md).build()
        }

    private fun downloadedIds(listUri: String): List<String> {
        if (listUri.isBlank()) return OfflineStore.list().map { it.trackId }
        val c = OfflineCollections.collections[listUri] ?: return emptyList()
        val ordered = OfflineCollections.offlinePage(listUri)?.tracks?.map { it.spotifyTrackId.ifBlank { it.url } }.orEmpty()
        return (ordered + c.trackIds).distinct().filter(OfflineStore::isDownloaded)
    }

    private fun downloadedCover(t: OfflineTrack): Uri? = ArtworkProvider.uriForDownloaded(t)

    private fun offlineContext(parentId: String): List<MediaItem>? {
        val uri = when {
            parentId == "liked" -> LIKED_URI
            parentId.startsWith("pl:") -> "spotify:playlist:${parentId.removePrefix("pl:")}"
            parentId.startsWith("al:") -> "spotify:album:${parentId.removePrefix("al:")}"
            else -> return null
        }
        if (!OfflineCollections.isDownloaded(uri)) return null
        return downloadedSongs(uri)
    }

    // ── Search & Voice Queries ──

    suspend fun search(query: String): List<MediaItem> = kotlinx.coroutines.coroutineScope {
        val context = Graph.app
        val qLower = query.trim().lowercase()
        val out = ArrayList<MediaItem>()

        // Always match saved/custom Live Radio + local audiobooks immediately (even offline)
        val radioMatches = (RadioCustomStreams.list() + RadioFavoritesStore.list())
            .distinctBy { it.stationUuid }
            .filter {
                it.name.lowercase().contains(qLower) || it.tags.any { tag -> tag.lowercase().contains(qLower) }
            }
            .take(5)
        if (radioMatches.isNotEmpty()) {
            val rGroup = context.getString(R.string.aa_group_live_radio)
            radioMatches.forEach { out += radioStationItem(context, it, group = rGroup) }
        }
        val bookMatches = localAudiobooks(context)
            .filter { it.title.lowercase().contains(qLower) || it.author.lowercase().contains(qLower) }
            .take(5)
        if (bookMatches.isNotEmpty()) {
            val bGroup = context.getString(R.string.aa_group_audiobooks)
            bookMatches.forEach { b ->
                out += browsable("lbook:${b.id}", b.title, artLocal(b.artUri), subtitle = b.author, grid = false, group = bGroup)
            }
        }
        val offlineMatches = OfflineStore.list()
            .filter { it.title.lowercase().contains(qLower) || it.artist.lowercase().contains(qLower) }
            .take(5)
        if (offlineMatches.isNotEmpty() && !OfflineStore.isOnline(context)) {
            val dlGroup = context.getString(R.string.aa_downloaded_songs)
            offlineMatches.forEach { t ->
                out += MediaItem.Builder()
                    .setMediaId("d||${t.trackId}")
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(t.title)
                            .setArtist(t.artist)
                            .setArtworkUri(ArtworkProvider.uriForDownloaded(t))
                            .setIsBrowsable(false)
                            .setIsPlayable(true)
                            .setExtras(hints(MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM, dlGroup))
                            .build(),
                    )
                    .build()
            }
            return@coroutineScope out
        }

        if (!awaitPlayer()) return@coroutineScope out
        val ytDeferred = async {
            runCatching { com.music.spotui.video.YtMusicArtistClient.searchVideos(query, 6) }.getOrDefault(emptyList())
        }
        val r = lastResult { Graph.api.searchEverything(query) }
        if (r != null) {
            val songs = r.songs.take(10)
            songs.firstOrNull()?.let { out += radioItem(context, it.url, it.url, it.title) }
            val songsTitle = context.getString(R.string.aa_songs)
            songs.forEach { out += playable("", it, songsTitle) }
            val playlists = context.getString(R.string.aa_playlists)
            r.playlists.filter { it.spotifyId.isNotBlank() && !it.isFolder }.take(8).forEach {
                out += browsable("pl:${it.spotifyId}", it.name, art(it.coverUri), subtitle = it.subtitle, group = playlists)
            }
            val albums = context.getString(R.string.aa_albums)
            r.albums.filter { it.spotifyId.isNotBlank() }.take(8).forEach {
                out += browsable("al:${it.spotifyId}", it.name, art(it.coverUri), subtitle = it.artists, group = albums)
            }
            val artists = context.getString(R.string.aa_artists)
            r.artists.filter { it.id.isNotBlank() }.take(8).forEach {
                out += browsable("ar:${it.id}|${it.name}", it.name, art(it.coverUri), group = artists)
            }
            val podcasts = context.getString(R.string.recents_filter_podcasts)
            r.shows.filter { it.id.isNotBlank() }.take(8).forEach {
                out += browsable("sh:${it.id}", it.name, art(it.coverUri), subtitle = it.publisher, group = podcasts)
            }
            val episodes = context.getString(R.string.show_tab_episodes)
            r.episodes.take(8).forEach { out += playable("", it, episodes) }
        }
        val ytHits = ytDeferred.await()
        if (ytHits.isNotEmpty()) {
            val ytGroup = context.getString(R.string.youtube_videos_section_title)
            ytHits.forEach { item ->
                ytSearchItems[item.videoId] = item
                out += ytPlayable(item, ytGroup)
            }
        }
        out
    }

    suspend fun playFromSearch(query: String): Boolean {
        val qLower = query.trim().lowercase()
        (RadioCustomStreams.list() + RadioFavoritesStore.list())
            .firstOrNull { it.name.lowercase().contains(qLower) }
            ?.let {
                onMain { RadioPlayer.play(it) }
                return true
            }
        if (!awaitPlayer()) {
            android.util.Log.w("Audioaura", "voice search dropped: the player page is not ready")
            return false
        }
        val song = (firstResult { Graph.api.searchEverything(query) })?.songs?.firstOrNull()
        if (song != null) {
            play("t||${song.url}")
            return true
        }
        val ytHit = runCatching { com.music.spotui.video.YtMusicArtistClient.searchVideos(query, 1) }.getOrNull()?.firstOrNull()
            ?: return false
        com.music.spotui.video.YouTubeStreamPlayback.playSingle(
            videoId = ytHit.videoId,
            title = ytHit.title,
            artist = ytHit.artist,
            thumbnailUrl = ytHit.thumbnailUrl,
            durationMs = ytHit.durationMs,
            asVideo = false,
        )
        return true
    }

    private suspend fun awaitPlayer(): Boolean =
        MyspotiRuntime.api.ready.value ||
            withTimeoutOrNull(READY_WAIT_MS) { MyspotiRuntime.api.ready.first { it } } != null

    // ── Playing ──

    fun play(mediaId: String) {
        val parts = mediaId.split("|", limit = 3)
        when (parts[0]) {
            "rad" -> parts.getOrNull(1)?.let { uuid ->
                findRadioStation(uuid)?.let { st -> onMain { RadioPlayer.play(st) } }
            }
            "lbookplay" -> if (parts.size >= 3) {
                val bookId = parts[1]
                val idx = parts[2].toIntOrNull() ?: 0
                scope.launch {
                    val book = localAudiobooks(Graph.app).firstOrNull { it.id == bookId } ?: return@launch
                    onMain {
                        LocalPlayer.play(
                            book.chapters,
                            idx.coerceIn(0, (book.chapters.size - 1).coerceAtLeast(0)),
                            shuffle = false,
                            context = book.title,
                            contextUri = com.music.spotui.data.local.LocalAudiobookProgress.CONTEXT_PREFIX + book.id,
                        )
                    }
                }
            }
            "t" -> if (parts.size >= 3) playTrack(parts[1].ifBlank { null }, parts[2])
            "d" -> if (parts.size >= 3) playDownloaded(parts[1], parts[2])
            "radio" -> if (parts.size >= 3) startRadio(parts[1], parts[2])
            "ytradio" -> if (parts.size >= 3) com.music.spotui.video.YouTubeStreamPlayback.startArtistStation(parts[2], parts[1])
            "ytvid" -> if (parts.size >= 2) ytSearchItems[parts[1]]?.let { item ->
                com.music.spotui.video.YouTubeStreamPlayback.playSingle(
                    videoId = item.videoId,
                    title = item.title,
                    artist = item.artist,
                    thumbnailUrl = item.thumbnailUrl,
                    durationMs = item.durationMs,
                    asVideo = false,
                )
            }
        }
    }

    internal fun findRadioStation(uuid: String): RadioStation? =
        RadioFavoritesStore.favorites[uuid]?.station
            ?: RadioCustomStreams.list().firstOrNull { it.stationUuid == uuid }

    private fun onMain(block: () -> Unit) {
        android.os.Handler(android.os.Looper.getMainLooper()).post(block)
    }

    private fun playTrack(contextUri: String?, key: String, reread: Boolean = true) {
        val page = contextUri?.let { pages[it] }
        val node = contextUri?.takeIf { page == null && reread }?.let(::nodeOf)
        if (node != null) {
            scope.launch {
                contextPage(node)?.let { pages[it.uri] = it }
                onMain { playTrack(contextUri, key, reread = false) }
            }
            return
        }
        val song = page?.tracks?.firstOrNull { it.url == key }
        val store = OfflineStore
        val id = song?.spotifyTrackId?.ifBlank { null } ?: key.removePrefix("spotify:track:")
        val ids = if (page != null) LocalPlayPlan.localIds(
            page.tracks.map { it.spotifyTrackId.ifBlank { it.url } },
            id,
            page.complete,
            offline = !store.isOnline(Graph.app),
            dataSaver = DataSaver.active,
            isDownloaded = store::isDownloaded,
        ) else if (store.isDownloaded(id)) listOf(id) else null
        if (ids != null) {
            val local = ids.mapNotNull { store.tracks[it] }
            val at = local.indexOfFirst { it.trackId == id }
            if (at >= 0) {
                onMain {
                    LocalPlayer.play(
                        local.map(store::toLocalTrack),
                        at,
                        shuffle = Graph.currentSongState.shuffle.value,
                        context = page?.name ?: local[at].title,
                        contextUri = page?.uri.orEmpty(),
                    )
                }
                return
            }
        }
        if (page != null) {
            Graph.currentSongState.updateQueue(page.tracks)
            SongPlayer.registerContextName(page.uri, page.name)
            if (page.type == "liked") SongPlayer.registerLikedSongs(page.tracks.map { it.url })
        }
        SongPlayer.playSong(key, contextUri = contextUri, songs = page?.tracks?.takeIf { page.type != SHOW })
        song?.let { Graph.currentSongState.updateSongState(it.coverUri, it.title, it.singer, true, it.id, 0, it.album) }
    }

    private fun playDownloaded(listUri: String, trackId: String) {
        val store = OfflineStore
        val local = downloadedIds(listUri).mapNotNull { store.tracks[it] }
        val at = local.indexOfFirst { it.trackId == trackId }
        if (at < 0) return
        val name = OfflineCollections.collections[listUri]?.name ?: Graph.app.getString(R.string.aa_downloaded_songs)
        onMain {
            LocalPlayer.play(
                local.map(store::toLocalTrack),
                at,
                shuffle = Graph.currentSongState.shuffle.value,
                context = name,
                contextUri = listUri,
            )
        }
    }

    private fun startRadio(seed: String, fallbackSong: String) {
        scope.launch {
            val id = Graph.api.radioPlaylistId(seed)
                ?: fallbackSong.takeIf { it.startsWith("spotify:track:") }?.let { Graph.api.radioPlaylistId(it) }
                ?: return@launch
            val page = contextPage("pl:$id")?.takeIf { it.tracks.isNotEmpty() } ?: return@launch
            pages[page.uri] = page
            play("t|${page.uri}|${page.tracks.first().url}")
        }
    }

    private fun tracksOf(context: Context, page: ContextPageModel?): List<MediaItem> {
        page ?: return emptyList()
        pages[page.uri] = page
        val first = page.tracks.firstOrNull()
        val songs = context.getString(R.string.aa_songs)
        val radio = if (first == null) emptyList()
        else listOf(radioItem(context, page.uri.takeIf { page.type != "liked" } ?: first.url, first.url, page.name))
        return radio + page.tracks.take(MAX_ITEMS).map { playable(page.uri, it, songs) }
    }

    private suspend fun <T> lastResult(load: suspend () -> kotlinx.coroutines.flow.Flow<Response<T>>): T? {
        var last: T? = null
        withTimeoutOrNull(TIMEOUT_MS) {
            load().collect { if (it is Response.Success) last = it.data }
        }
        return last
    }

    private suspend fun contextPage(node: String): ContextPageModel? {
        val load: suspend () -> kotlinx.coroutines.flow.Flow<Response<ContextPageModel>> = when {
            node == "liked" -> { { Graph.api.getLikedPage() } }
            node.startsWith("pl:") -> { { Graph.api.getPlaylistPage(node.removePrefix("pl:")) } }
            node.startsWith("al:") -> { { Graph.api.getAlbumPage(node.removePrefix("al:")) } }
            else -> return null
        }
        val first = kotlinx.coroutines.CompletableDeferred<ContextPageModel?>()
        scope.launch {
            withTimeoutOrNull(FULL_LIST_MS) {
                load().collect { r ->
                    when {
                        r is Response.Success && !first.isCompleted -> first.complete(r.data)
                        r is Response.Success -> pages[r.data.uri] = r.data
                        r is Response.Error && !first.isCompleted -> first.complete(null)
                    }
                }
            }
            first.complete(null)
        }
        return withTimeoutOrNull(TIMEOUT_MS) { first.await() }
    }

    internal fun nodeOf(contextUri: String): String? = when {
        contextUri == LIKED_URI -> "liked"
        contextUri.startsWith("spotify:playlist:") -> "pl:" + contextUri.removePrefix("spotify:playlist:")
        contextUri.startsWith("spotify:album:") -> "al:" + contextUri.removePrefix("spotify:album:")
        else -> null
    }

    private suspend fun <T> firstResult(load: suspend () -> kotlinx.coroutines.flow.Flow<Response<T>>): T? =
        withTimeoutOrNull(TIMEOUT_MS) {
            (load().first { it !is Response.Loading } as? Response.Success)?.data
        }

    private fun art(url: String?): Uri? = ArtworkProvider.uriFor(url)

    private fun artLocal(uri: Uri?): Uri? =
        uri?.takeIf { it.scheme == "content" || it.scheme == "android.resource" }

    private fun resource(context: Context, name: String): Uri =
        "android.resource://${context.packageName}/drawable/$name".toUri()

    private fun hints(style: Int, group: String?) = Bundle().apply {
        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, style)
        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
        if (group != null) putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, group)
    }

    private fun browsable(id: String, title: String, icon: Uri?, subtitle: String = "", grid: Boolean = true, group: String? = null): MediaItem {
        val style = if (grid) MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
        else MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
        val md = MediaMetadata.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setArtworkUri(icon)
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setExtras(hints(style, group))
            .build()
        return MediaItem.Builder().setMediaId(id).setMediaMetadata(md).build()
    }

    private fun playable(contextUri: String, s: SongsModel, group: String? = null): MediaItem {
        val md = MediaMetadata.Builder()
            .setTitle(s.title)
            .setArtist(s.singer)
            .setArtworkUri(art(s.coverUri))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setExtras(hints(MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM, group))
            .build()
        return MediaItem.Builder().setMediaId("t|$contextUri|${s.url}").setMediaMetadata(md).build()
    }

    private fun radioStationItem(context: Context, station: RadioStation, group: String? = null, grid: Boolean = false): MediaItem {
        val style = if (grid) MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
        else MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
        val md = MediaMetadata.Builder()
            .setTitle(station.name)
            .setArtist(station.tags.firstOrNull()?.ifBlank { null } ?: station.country)
            .setAlbumTitle(context.getString(R.string.live_radio_title))
            .setArtworkUri(ArtworkProvider.uriForRadioCover(station))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
            .setExtras(hints(style, group))
            .build()
        return MediaItem.Builder()
            .setMediaId("rad|${station.stationUuid}")
            .setUri(Uri.parse(station.streamUrl.ifBlank { "http://localhost" }))
            .setMediaMetadata(md)
            .build()
    }

    private fun radioItem(context: Context, seed: String, fallbackSong: String, name: String): MediaItem {
        val md = MediaMetadata.Builder()
            .setTitle(context.getString(R.string.aa_start_radio))
            .setSubtitle(name)
            .setArtworkUri(resource(context, "aa_ic_radio"))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setExtras(hints(MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM, null))
            .build()
        return MediaItem.Builder().setMediaId("radio|$seed|$fallbackSong").setMediaMetadata(md).build()
    }

    private fun ytRadioItem(context: Context, artistId: String, name: String): MediaItem {
        val md = MediaMetadata.Builder()
            .setTitle(context.getString(R.string.aa_youtube_station))
            .setSubtitle(name)
            .setArtworkUri(resource(context, "aa_ic_radio"))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setExtras(hints(MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM, null))
            .build()
        return MediaItem.Builder().setMediaId("ytradio|$artistId|$name").setMediaMetadata(md).build()
    }

    private fun ytPlayable(item: com.music.spotui.video.YouTubeTrackItem, group: String): MediaItem {
        val md = MediaMetadata.Builder()
            .setTitle(item.title)
            .setArtist(item.artist)
            .setArtworkUri(art(item.thumbnailUrl))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setExtras(hints(MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM, group))
            .build()
        return MediaItem.Builder().setMediaId("ytvid|${item.videoId}|").setMediaMetadata(md).build()
    }
}

/**
 * Local disk-cached artwork provider for Android Auto (`content://${applicationId}.artwork/...`).
 * Serves square (`512×512`) generated radio covers (`/radio`), validated offline covers (`/cover`),
 * and allowlisted Spotify/YouTube CDN images through Glide's disk cache (`/img`).
 */
class ArtworkProvider : android.content.ContentProvider() {
    companion object {
        private val AUTHORITY = app.myspoti.engine.BuildConfig.APPLICATION_ID + ".artwork"
        private val allowedHosts = setOf(
            "i.scdn.co", "mosaic.scdn.co", "image-cdn-ak.spotifycdn.com", "image-cdn-fa.spotifycdn.com",
            "thisis-images.spotifycdn.com", "seeded-session-images.scdn.co", "pickasso.spotifycdn.com",
            "i.ytimg.com", "yt3.ggpht.com", "lh3.googleusercontent.com",
        )

        fun uriForDownloaded(t: OfflineTrack): Uri? {
            if (t.cover.isNotBlank() && java.io.File(OfflineStore.coverDir, t.cover).isFile) {
                return Uri.Builder().scheme("content").authority(AUTHORITY).appendPath("cover")
                    .appendQueryParameter("f", t.cover).build()
            }
            return uriFor(t.coverUrl)
        }

        fun uriForRadioCover(station: RadioStation): Uri =
            Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath("radio")
                .appendQueryParameter("id", station.stationUuid)
                .build()

        fun uriFor(url: String?): Uri? {
            if (url.isNullOrBlank() || !allowed(url)) return null
            return Uri.Builder().scheme("content").authority(AUTHORITY).appendPath("img")
                .appendQueryParameter("u", url).build()
        }

        private fun allowed(url: String): Boolean {
            val u = url.toUri()
            return u.scheme == "https" && u.host in allowedHosts
        }
    }

    override fun openFile(uri: Uri, mode: String): android.os.ParcelFileDescriptor? {
        if (mode != "r" && mode != "rt") {
            throw SecurityException("ArtworkProvider is read-only (mode=$mode)")
        }
        val ctx = context ?: return null
        // 1. Offline downloaded cover: validated strictly inside coverDir.
        uri.getQueryParameter("f")?.let { name ->
            if (name.contains('/') || name.contains('\\') || name.contains("..")) return null
            val file = OfflineStore.tracks.values.firstOrNull { it.cover == name }
                ?.let(OfflineStore::coverFile) ?: return null
            val coverRoot = OfflineStore.coverDir.canonicalFile
            val canonical = file.canonicalFile
            if (!canonical.isFile || !canonical.path.startsWith(coverRoot.path + java.io.File.separator)) return null
            return android.os.ParcelFileDescriptor.open(canonical, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
        }
        // 2. 512×512 radio cover: YT Live thumbnail (scaled to 512×512 PNG, rejecting tiny/broken) or generated cover.
        if (uri.lastPathSegment == "radio") {
            val id = uri.getQueryParameter("id")?.takeIf { it.isNotBlank() } ?: return null
            val station = RadioFavoritesStore.favorites[id]?.station
                ?: RadioCustomStreams.list().firstOrNull { it.stationUuid == id }
                ?: return null
            val root = java.io.File(ctx.cacheDir, "radio_covers").apply { if (!exists()) mkdirs() }.canonicalFile
            if (station.isYouTubeLive && station.favicon.isNotBlank() && allowed(station.favicon)) {
                val ytFile = java.io.File(root, "yt_${station.youtubeVideoId}.png")
                if (!ytFile.isFile || ytFile.length() == 0L) {
                    runCatching {
                        val bmp = com.bumptech.glide.Glide.with(ctx).asBitmap()
                            .load(station.favicon.trim())
                            .submit()
                            .get(10, java.util.concurrent.TimeUnit.SECONDS)
                        if (bmp.width >= com.music.spotui.radio.RadioCoverMetadataParser.MIN_VALID_IMAGE_PX &&
                            bmp.height >= com.music.spotui.radio.RadioCoverMetadataParser.MIN_VALID_IMAGE_PX
                        ) {
                            val side = minOf(bmp.width, bmp.height)
                            val x = (bmp.width - side) / 2
                            val y = (bmp.height - side) / 2
                            val sq = android.graphics.Bitmap.createBitmap(bmp, x, y, side, side)
                            val scaled = if (side == 512) sq else android.graphics.Bitmap.createScaledBitmap(sq, 512, 512, true)
                            java.io.FileOutputStream(ytFile).use { out ->
                                scaled.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                            }
                            if (scaled !== sq) scaled.recycle()
                            if (sq !== bmp) sq.recycle()
                        }
                    }
                }
                if (ytFile.isFile && ytFile.length() > 0L) {
                    val canonicalYt = ytFile.canonicalFile
                    if (canonicalYt.path.startsWith(root.path + java.io.File.separator)) {
                        return android.os.ParcelFileDescriptor.open(canonicalYt, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
                    }
                }
            }
            val rendered = runCatching { RadioCoverGenerator.getOrRenderFile(ctx, station, compact = false) }.getOrNull()
                ?: return null
            val canonical = rendered.canonicalFile
            if (!canonical.isFile || !canonical.path.startsWith(root.path + java.io.File.separator)) return null
            return android.os.ParcelFileDescriptor.open(canonical, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
        }
        // 3. Allowlisted HTTPS CDN image cached via Glide.
        val url = uri.getQueryParameter("u") ?: return null
        if (!allowed(url)) return null
        val file = runCatching {
            com.bumptech.glide.Glide.with(ctx).asFile().load(url).submit()
                .get(15, java.util.concurrent.TimeUnit.SECONDS)
        }.getOrNull() ?: return null
        return android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri) = if (uri.lastPathSegment == "radio") "image/png" else "image/jpeg"
    override fun onCreate() = true
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) = null
    override fun insert(uri: Uri, values: android.content.ContentValues?) = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: android.content.ContentValues?, s: String?, a: Array<out String>?) = 0
}
