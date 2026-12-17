package com.music.spotui.ui.repository

import com.music.spotui.data.api.Api
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.di.Graph
import com.music.spotui.video.YouTubeStreamPlayback
import com.music.spotui.video.YouTubeTrackItem
import com.music.spotui.video.YtMusicArtistClient

data class YouTubeStationResult(
    val songs: List<SongsModel>,
    val items: List<YouTubeTrackItem>,
    val continuationToken: String? = null,
    val playlistId: String? = null,
)

class AppRepository constructor(private val api: Api = Graph.api) {

    suspend fun provideHomeFeed(facet: String = "") = api.getHomeFeed(facet)

    suspend fun searchEverything(query: String) = api.searchEverything(query)

    suspend fun searchAudiobooks(query: String, offset: Int = 0, limit: Int = 20) =
        api.searchAudiobooks(query, offset = offset, limit = limit)

    suspend fun provideArtistOverview(artistName: String, artistId: String = "") = api.getArtistOverview(artistName, artistId)

    /** Show (or book) page: header plus episodes / chapters in one flow. */
    suspend fun provideShowPage(showId: String) = api.getShowPage(showId)

    /** One episode by raw id, for the episode page. */
    suspend fun provideEpisode(episodeId: String) = api.getEpisode(episodeId)

    suspend fun provideLibrary() = api.getLibraryRoot()
    suspend fun provideLibraryFolder(uri: String) = api.getLibraryFolder(uri)

    suspend fun provideFollowedArtists() = api.getFollowedArtists()

    suspend fun provideCategoryPlaylists(genre: String) = api.getCategoryPlaylists(genre)

    suspend fun provideCategoryBrowse(genre: String) = api.getCategoryBrowse(genre)

    suspend fun provideRecommendations(seedTrackIds: List<String>) = api.getRecommendations(seedTrackIds)

    suspend fun provideAccount() = api.getAccount()

    suspend fun provideCanvasUrl(trackId: String) = api.getCanvasUrl(trackId)
    fun knownCanvas(trackId: String) = api.knownCanvas(trackId)

    /** Fetches a YouTube Music radio station mix via InnerTube `/next` (`RDAMVM<videoId>` or continuation). */
    suspend fun fetchYouTubeStation(
        videoId: String? = null,
        playlistId: String? = null,
        continuation: String? = null,
        excludeVideoIds: Set<String> = emptySet(),
    ): Result<YouTubeStationResult> {
        val pageResult = YtMusicArtistClient.fetchStationPage(
            videoId = videoId,
            playlistId = playlistId,
            continuation = continuation,
            excludeVideoIds = excludeVideoIds,
        )
        return pageResult.map { page ->
            YouTubeStationResult(
                songs = page.tracks.map { YouTubeStreamPlayback.toSongsModel(it, asVideo = false) },
                items = page.tracks,
                continuationToken = page.continuationToken,
                playlistId = page.playlistId,
            )
        }
    }
}