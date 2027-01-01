package com.music.spotui.ui.vibes

import android.content.Context
import android.util.Log
import app.myspoti.host.android.MyspotiRuntime
import com.music.spotui.data.DataSaver
import com.music.spotui.data.api.Api
import com.music.spotui.data.api.AppleAnimatedArtwork
import com.music.spotui.data.api.LyricsApi
import com.music.spotui.data.api.PlaylistMembership
import com.music.spotui.data.api.ScreenCache
import com.music.spotui.data.entity.HomeItem
import com.music.spotui.data.entity.Lyrics
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.entity.providerUri
import com.music.spotui.data.local.LocalPlaylists
import com.music.spotui.data.preferences.HiddenSongs
import com.music.spotui.data.preferences.VibesDismissedStore
import com.music.spotui.di.Graph
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.components.HomePlaylistPreview
import com.music.spotui.video.YouTubeSource
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.VideoStream
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

/** Resolved fast-streaming music video source for a Clips card. */
data class VibeVideoSource(
    val trackId: String,
    val sourcePageUrl: String,
    val videoStream: VideoStream,
    val audioStream: AudioStream?,
    val durationSec: Long,
    val isMuxed: Boolean,
    val preferredStartMs: Long? = null,
)

/**
 * Data source for Clips discovery:
 * - Balanced 20-track cycle (50% taste-matched): 30% For your taste, 20% You may know, 20% Trending, 20% Deep cuts, 10% Explore.
 * - Daily rotating feed: automatically refreshes whenever the calendar day flips OR liked-taste
 *   changes, mixing recent likes with older liked tracks and tracking recently seen IDs & canonical keys across days.
 * - Excludes Liked Songs & user playlists by BOTH track ID AND canonical title+artist key so
 *   20th Anniversary re-releases, remasters, remixes, slowed/lofi/speed-up edits, and deluxe editions never appear.
 * - Reliably resolves official music videos while blocking static-cover ATV tracks, lyrics, covers & karaoke.
 */
object VibesRepository {
    private const val TAG = "Vibes"
    private const val PREF_EXCLUDED = "vibes_excluded_cache"
    private const val KEY_EXCLUDED_IDS = "ids"
    private const val KEY_EXCLUDED_CANON = "canonical_keys"
    private const val KEY_EXCLUDED_AT = "updated_at"
    private const val KEY_FEED_DAY = "feed_day"
    private const val KEY_TASTE_FP = "taste_fp"
    private const val KEY_DAILY_SEEN = "daily_seen_ids"
    private const val KEY_DAILY_SEEN_CANON = "daily_seen_canon"
    private const val EXCLUDED_TTL_MS = 15 * 60_000L
    private const val EXCLUDED_IDS_FILE = "vibes_excluded_ids.txt"
    private const val EXCLUDED_CANON_FILE = "vibes_excluded_canon.txt"
    private const val SEEN_HISTORY_FILE = "vibes_seen_history.txt"
    private const val TRENDING_HISTORY_FILE = "vibes_trending_history.txt"
    private const val MAX_LIKED_SCAN = 20_000
    private const val SEEN_COOLDOWN_DAYS = 14L
    private const val TRENDING_COOLDOWN_DAYS = 10L
    private const val MAX_SEEN_ENTRIES = 4_000

    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fileLock = Any()

    // Curated editorial discovery playlists (rotated daily for fresh Explore picks).
    private val explorePlaylists = listOf(
        "Chill Hits",
        "Mood Booster",
        "All Out 2010s",
        "Indie Mix",
        "Feel Good Hits",
        "Pop Mix",
        "R&B Right Now",
        "Viral 50 - Global",
        "Acoustic Hits",
        "Soul Lounge",
        "Afro Hits",
        "Alternative Hits",
        "Soft Rock Classics",
        "Late Night Vibes",
        "Fresh Finds",
        "Retro Pop",
        "Dreamy Vibes",
        "Hot Rhythmic",
    )

    // Wide pool of trending/chart/new-release playlists so Trending never loops the same tracks.
    private val trendingQueries = listOf(
        "Today's Top Hits",
        "Top 50 - Global",
        "Global Top 50",
        "Viral 50 - Global",
        "Viral Hits",
        "Pop Rising",
        "New Music Friday",
        "Hot Hits",
        "All New Indie",
        "Trending Now",
        "RapCaviar",
        "Rock This",
        "Are & Be",
        "Fresh Finds",
        "Mint",
        "Global Viral",
    )

    @Volatile private var cachedExcludedIds: Set<String> = emptySet()
    @Volatile private var cachedExcludedCanonical: Set<String> = emptySet()
    @Volatile private var excludedBuiltAtMs = 0L
    @Volatile private var seenIdsByDay: Map<String, Long>? = null
    @Volatile private var seenCanonByDay: Map<String, Long>? = null
    @Volatile private var trendingIdsByDay: Map<String, Long>? = null
    @Volatile private var trendingCanonByDay: Map<String, Long>? = null
    private var trendingCursor = ((LocalDate.now().toEpochDay() * 3L) % trendingQueries.size).toInt().coerceAtLeast(0)
    private val refreshingExcluded = AtomicBoolean(false)

    @Volatile private var sessionFeed: List<VibeItem> = emptyList()
    @Volatile private var sessionFeedDay: String = ""
    @Volatile private var sessionTasteFp: String = ""

    private val canvasCache = ConcurrentHashMap<String, String>()
    private val noCanvasSet = ConcurrentHashMap.newKeySet<String>()
    private val videoCache = ConcurrentHashMap<String, VibeVideoSource>()
    private val noVideoSet = ConcurrentHashMap.newKeySet<String>()
    private val animatedCoverCache = ConcurrentHashMap<String, String>()
    private val noAnimatedCoverSet = ConcurrentHashMap.newKeySet<String>()
    private val audioFallbackCache = ConcurrentHashMap<String, String>()
    private val noAudioFallbackSet = ConcurrentHashMap.newKeySet<String>()
    private val lyricsCache = ConcurrentHashMap<String, Lyrics>()
    private val noLyricsSet = ConcurrentHashMap.newKeySet<String>()
    private val heatPeakCache = ConcurrentHashMap<String, Long>()
    private var exploreCursor = ((LocalDate.now().toEpochDay() % explorePlaylists.size).toInt()).coerceAtLeast(0)

    /** Returns the cached BitChord-style Best Part hint (YouTube heatmap peak -> lyrics chorus -> 32% fallback). */
    fun bestStartHintMs(song: SongsModel, lyrics: Lyrics? = null): Long? {
        val id = song.spotifyTrackId
        val dur = song.durationMs.toLong()
        val heatPeak = heatPeakCache[id]
        val chorusMs = lyrics?.takeIf { it.synced }?.let { VibesBestPart.pickFromLyrics(it.lines, dur) }
            ?: lyricsCache[id]?.takeIf { it.synced }?.let { VibesBestPart.pickFromLyrics(it.lines, dur) }
        if (heatPeak == null && chorusMs == null) return null
        return VibesBestPart.chooseBestStartMs(dur, heatmapPeakMs = heatPeak, chorusStartMs = chorusMs)
    }

    private fun todayKey(): String = LocalDate.now().toString()
    private fun todayEpoch(): Long = LocalDate.now().toEpochDay()

    fun resetSession() {
        sessionFeed = emptyList()
        sessionFeedDay = ""
        excludedBuiltAtMs = 0L
    }

    private fun readHistoryMaps(file: File, maxAgeDays: Long): Pair<MutableMap<String, Long>, MutableMap<String, Long>> {
        val today = todayEpoch()
        val ids = HashMap<String, Long>()
        val canon = HashMap<String, Long>()
        if (file.isFile) {
            runCatching {
                file.forEachLine { line ->
                    val parts = line.split('\t')
                    if (parts.size >= 2) {
                        val id = parts[0]
                        val day = parts[1].toLongOrNull() ?: return@forEachLine
                        val c = parts.getOrNull(2).orEmpty()
                        if (id.isNotBlank()) ids[id] = maxOf(ids[id] ?: Long.MIN_VALUE, day)
                        if (c.isNotBlank()) canon[c] = maxOf(canon[c] ?: Long.MIN_VALUE, day)
                    }
                }
            }
        }
        return VibesFeedLogic.pruneCooldownMap(ids, today, maxAgeDays, MAX_SEEN_ENTRIES).toMutableMap() to
            VibesFeedLogic.pruneCooldownMap(canon, today, maxAgeDays, MAX_SEEN_ENTRIES).toMutableMap()
    }

    private fun writeHistoryMaps(file: File, ids: Map<String, Long>, canon: Map<String, Long>) = synchronized(fileLock) {
        runCatching {
            file.parentFile?.mkdirs()
            val sb = StringBuilder()
            ids.forEach { (id, day) -> sb.append(id).append('\t').append(day).append('\n') }
            // Store canonical-only keys on lines with empty id slot so both reload cleanly.
            canon.forEach { (c, day) -> sb.append('\t').append(day).append('\t').append(c).append('\n') }
            file.writeText(sb.toString())
        }
    }

    private fun ensureSeenLoaded(context: Context) {
        if (seenIdsByDay != null && seenCanonByDay != null && trendingIdsByDay != null && trendingCanonByDay != null) return
        val dir = context.applicationContext.filesDir
        synchronized(fileLock) {
            if (seenIdsByDay == null || seenCanonByDay == null) {
                val (sIds, sCanon) = readHistoryMaps(File(dir, SEEN_HISTORY_FILE), SEEN_COOLDOWN_DAYS)
                // Migrate any existing same-day prefs entries so nothing repeats during upgrade.
                val p = context.applicationContext.getSharedPreferences(PREF_EXCLUDED, Context.MODE_PRIVATE)
                val today = todayEpoch()
                if (p.getString(KEY_FEED_DAY, "") == todayKey()) {
                    p.getStringSet(KEY_DAILY_SEEN, emptySet()).orEmpty().forEach { sIds.putIfAbsent(it, today) }
                    p.getStringSet(KEY_DAILY_SEEN_CANON, emptySet()).orEmpty().forEach { sCanon.putIfAbsent(it, today) }
                }
                seenIdsByDay = sIds
                seenCanonByDay = sCanon
            }
            if (trendingIdsByDay == null || trendingCanonByDay == null) {
                val (tIds, tCanon) = readHistoryMaps(File(dir, TRENDING_HISTORY_FILE), TRENDING_COOLDOWN_DAYS)
                trendingIdsByDay = tIds
                trendingCanonByDay = tCanon
            }
        }
    }

    private fun loadCooldownSets(context: Context): Pair<Set<String>, Set<String>> {
        ensureSeenLoaded(context)
        val today = todayEpoch()
        val ids = VibesFeedLogic.activeCooldownKeys(seenIdsByDay.orEmpty(), today, SEEN_COOLDOWN_DAYS) +
            VibesFeedLogic.activeCooldownKeys(trendingIdsByDay.orEmpty(), today, TRENDING_COOLDOWN_DAYS)
        val canon = VibesFeedLogic.activeCooldownKeys(seenCanonByDay.orEmpty(), today, SEEN_COOLDOWN_DAYS) +
            VibesFeedLogic.activeCooldownKeys(trendingCanonByDay.orEmpty(), today, TRENDING_COOLDOWN_DAYS)
        return ids to canon
    }

    /** Records a card the user actually landed on so it stays suppressed for [SEEN_COOLDOWN_DAYS]. */
    fun recordViewed(context: Context, item: VibeItem) {
        val song = item.song
        val id = song.spotifyTrackId
        if (id.isBlank()) return
        val app = context.applicationContext
        val canon = VibesFeedLogic.canonicalTrackKey(song.title, song.singer)
        val today = todayEpoch()
        bgScope.launch {
            ensureSeenLoaded(app)
            val nextIds = HashMap(seenIdsByDay.orEmpty()).apply { put(id, today) }
            val nextCanon = HashMap(seenCanonByDay.orEmpty()).apply { if (canon.isNotEmpty()) put(canon, today) }
            val pIds = VibesFeedLogic.pruneCooldownMap(nextIds, today, SEEN_COOLDOWN_DAYS, MAX_SEEN_ENTRIES)
            val pCanon = VibesFeedLogic.pruneCooldownMap(nextCanon, today, SEEN_COOLDOWN_DAYS, MAX_SEEN_ENTRIES)
            seenIdsByDay = pIds
            seenCanonByDay = pCanon
            writeHistoryMaps(File(app.filesDir, SEEN_HISTORY_FILE), pIds, pCanon)
            if (item.category == VibeCategory.TRENDING) {
                recordTrendingSeen(app, listOf(song))
            }
        }
    }

    private fun recordTrendingSeen(context: Context, songs: Collection<SongsModel>) {
        if (songs.isEmpty()) return
        ensureSeenLoaded(context)
        val today = todayEpoch()
        val nextIds = HashMap(trendingIdsByDay.orEmpty())
        val nextCanon = HashMap(trendingCanonByDay.orEmpty())
        songs.forEach { s ->
            val id = s.spotifyTrackId
            if (id.isNotBlank()) nextIds[id] = today
            val c = VibesFeedLogic.canonicalTrackKey(s.title, s.singer)
            if (c.isNotEmpty()) nextCanon[c] = today
        }
        val pIds = VibesFeedLogic.pruneCooldownMap(nextIds, today, TRENDING_COOLDOWN_DAYS, MAX_SEEN_ENTRIES)
        val pCanon = VibesFeedLogic.pruneCooldownMap(nextCanon, today, TRENDING_COOLDOWN_DAYS, MAX_SEEN_ENTRIES)
        trendingIdsByDay = pIds
        trendingCanonByDay = pCanon
        writeHistoryMaps(File(context.applicationContext.filesDir, TRENDING_HISTORY_FILE), pIds, pCanon)
    }

    private fun recordDailySeen(context: Context, items: Collection<VibeItem>) {
        if (items.isEmpty()) return
        ensureSeenLoaded(context)
        val today = todayEpoch()
        val nextIds = HashMap(seenIdsByDay.orEmpty())
        val nextCanon = HashMap(seenCanonByDay.orEmpty())
        val trendingSongs = ArrayList<SongsModel>()
        items.forEach { v ->
            val id = v.song.spotifyTrackId
            if (id.isNotBlank()) nextIds[id] = today
            val c = VibesFeedLogic.canonicalTrackKey(v.song.title, v.song.singer)
            if (c.isNotEmpty()) nextCanon[c] = today
            if (v.category == VibeCategory.TRENDING) trendingSongs += v.song
        }
        val pIds = VibesFeedLogic.pruneCooldownMap(nextIds, today, SEEN_COOLDOWN_DAYS, MAX_SEEN_ENTRIES)
        val pCanon = VibesFeedLogic.pruneCooldownMap(nextCanon, today, SEEN_COOLDOWN_DAYS, MAX_SEEN_ENTRIES)
        seenIdsByDay = pIds
        seenCanonByDay = pCanon
        writeHistoryMaps(File(context.applicationContext.filesDir, SEEN_HISTORY_FILE), pIds, pCanon)
        if (trendingSongs.isNotEmpty()) recordTrendingSeen(context, trendingSongs)
    }

    /** Immediately excludes a track the user just liked or added to a playlist from future Clips. */
    fun recordExcluded(context: Context, trackId: String, title: String = "", artist: String = "") {
        if (trackId.isBlank()) return
        val app = context.applicationContext
        val canon = if (title.isNotBlank()) VibesFeedLogic.canonicalTrackKey(title, artist) else ""
        cachedExcludedIds = cachedExcludedIds + trackId
        if (canon.isNotEmpty()) cachedExcludedCanonical = cachedExcludedCanonical + canon
        bgScope.launch {
            savePersistedExcluded(app, cachedExcludedIds, cachedExcludedCanonical)
        }
    }

    private fun currentExcluded(context: Context): Pair<Set<String>, Set<String>> {
        val (persistedIds, persistedCanon) = loadPersistedExcluded(context)
        val outIds = HashSet<String>(persistedIds)
        val outCanon = HashSet<String>(persistedCanon)
        outIds += VibesDismissedStore.ids(context)
        outIds += PlaylistMembership.addedIds.value
        outCanon += PlaylistMembership.addedCanonical.value
        SongPlayer.library.entries.forEach { (uri, saved) ->
            if (saved && uri.startsWith("spotify:track:")) {
                outIds += uri.removePrefix("spotify:track:")
            }
        }
        Api.LikedCache.tracks?.forEach { s ->
            if (s.spotifyTrackId.isNotBlank()) outIds += s.spotifyTrackId
            val c = VibesFeedLogic.canonicalTrackKey(s.title, s.singer)
            if (c.isNotEmpty()) outCanon += c
        }
        runCatching {
            LocalPlaylists.playlists.values.forEach { pl ->
                pl.items.forEach { item ->
                    val c = VibesFeedLogic.canonicalTrackKey(item.title, item.artist)
                    if (c.isNotEmpty()) outCanon += c
                }
            }
            LocalPlaylists.additions.values.forEach { list ->
                list.forEach { item ->
                    val c = VibesFeedLogic.canonicalTrackKey(item.title, item.artist)
                    if (c.isNotEmpty()) outCanon += c
                }
            }
        }
        return outIds to outCanon
    }

    fun cachedSessionFeed(context: Context): List<VibeItem> {
        val today = todayKey()
        val p = context.applicationContext.getSharedPreferences(PREF_EXCLUDED, Context.MODE_PRIVATE)
        val savedFp = p.getString(KEY_TASTE_FP, "").orEmpty()
        if (sessionFeed.isEmpty() || sessionFeedDay != today || (savedFp.isNotEmpty() && sessionTasteFp != savedFp)) {
            return emptyList()
        }
        val (blocked, blockedCanon) = currentExcluded(context)
        val seenIds = HashSet<String>()
        val seenCanon = HashSet<String>(blockedCanon)
        return sessionFeed.filter { item ->
            val song = item.song
            val id = song.spotifyTrackId
            if (!VibesFeedLogic.isQualityClipCandidate(song) || id in blocked) return@filter false
            if (com.music.spotui.data.preferences.BlockedArtists.isBlockedCredit(song.singer)) return@filter false
            val canon = VibesFeedLogic.canonicalTrackKey(song.title, song.singer)
            if (canon.isNotEmpty() && canon in seenCanon) return@filter false
            if (!seenIds.add(id)) return@filter false
            if (canon.isNotEmpty()) seenCanon.add(canon)
            true
        }
    }

    fun rememberSessionFeed(items: List<VibeItem>) {
        if (items.isNotEmpty()) {
            sessionFeed = items.take(60)
            sessionFeedDay = todayKey()
        }
    }

    private fun loadPersistedExcluded(context: Context): Pair<Set<String>, Set<String>> {
        if (cachedExcludedIds.isNotEmpty() || cachedExcludedCanonical.isNotEmpty()) {
            return cachedExcludedIds to cachedExcludedCanonical
        }
        val app = context.applicationContext
        val dir = app.filesDir
        val p = app.getSharedPreferences(PREF_EXCLUDED, Context.MODE_PRIVATE)
        val idsFile = File(dir, EXCLUDED_IDS_FILE)
        val canonFile = File(dir, EXCLUDED_CANON_FILE)
        val savedIds = synchronized(fileLock) {
            if (idsFile.isFile) idsFile.readLines().filter { it.isNotBlank() }.toSet()
            else p.getStringSet(KEY_EXCLUDED_IDS, emptySet()).orEmpty().toSet()
        }
        val savedCanon = synchronized(fileLock) {
            if (canonFile.isFile) canonFile.readLines().filter { it.isNotBlank() }.toSet()
            else p.getStringSet(KEY_EXCLUDED_CANON, emptySet()).orEmpty().toSet()
        }
        // If upgrading from a cache that only stored IDs, force an immediate full rebuild.
        excludedBuiltAtMs = if (savedCanon.isEmpty() && savedIds.isNotEmpty()) 0L else p.getLong(KEY_EXCLUDED_AT, 0L)
        if (savedIds.isNotEmpty()) cachedExcludedIds = savedIds
        if (savedCanon.isNotEmpty()) cachedExcludedCanonical = savedCanon
        return savedIds to savedCanon
    }

    private fun savePersistedExcluded(context: Context, ids: Set<String>, canonical: Set<String>) {
        val app = context.applicationContext
        val dir = app.filesDir
        cachedExcludedIds = ids
        cachedExcludedCanonical = canonical
        val now = System.currentTimeMillis()
        excludedBuiltAtMs = now
        synchronized(fileLock) {
            runCatching {
                dir.mkdirs()
                File(dir, EXCLUDED_IDS_FILE).writeText(ids.joinToString("\n"))
                File(dir, EXCLUDED_CANON_FILE).writeText(canonical.joinToString("\n"))
            }
        }
        app.getSharedPreferences(PREF_EXCLUDED, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_EXCLUDED_AT, now)
            .apply()
    }

    private suspend fun waitUntilReadable(timeoutMs: Long = 6_000L): Boolean {
        if (!MyspotiRuntime.isStarted) return false
        val api = MyspotiRuntime.api
        if (api.ready.value) return true
        if (runCatching { MyspotiRuntime.spotify.http.hasToken() }.getOrDefault(false)) return true
        return withTimeoutOrNull(timeoutMs) { api.ready.first { it } } == true ||
            runCatching { MyspotiRuntime.spotify.http.hasToken() }.getOrDefault(false)
    }

    suspend fun loadBatch(
        context: Context,
        alreadyShownIds: Set<String>,
        batchSeed: Long = System.currentTimeMillis() xor (todayEpoch() * 7919L),
        onExclusionsRefreshed: (() -> Unit)? = null,
    ): List<VibeItem> = withContext(Dispatchers.IO) {
        if (!waitUntilReadable()) {
            Log.w(TAG, "loadBatch: runtime/token not ready yet")
            return@withContext emptyList()
        }
        val api = MyspotiRuntime.api
        val daySeed = todayEpoch()
        val rng = Random(batchSeed)
        val dayRng = Random(daySeed * 31L + exploreCursor)

        val (baseExcluded, baseExcludedCanon) = currentExcluded(context)
        val excluded = HashSet<String>(baseExcluded)
        val excludedCanon = HashSet<String>(baseExcludedCanon)
        // Always honor rolling multi-day cooldowns (both trending & recently viewed) across sessions & pages.
        val (cooldownIds, cooldownCanon) = loadCooldownSets(context)
        val combinedShown = alreadyShownIds + cooldownIds
        val combinedShownCanon = cooldownCanon

        val explorePlaylist = explorePlaylists[exploreCursor % explorePlaylists.size]
        exploreCursor = (exploreCursor + 1) % explorePlaylists.size

        // Sample newest likes + a day-rotated slice of older likes so the daily feed evolves over time.
        val olderLikedOffset = ((daySeed * 17L) % 150L).toInt().coerceAtLeast(50)
        val (likedFirstPage, likedOlderPage, trendingTracks, exploreRaw) = coroutineScope {
            val likedJob = async {
                runCatching { api.library.likedTracks(offset = 0, limit = 50).items }
                    .onFailure { Log.w(TAG, "likedTracks(0,50) failed: ${it.message}") }
                    .getOrDefault(emptyList())
            }
            val olderJob = async {
                runCatching { api.library.likedTracks(offset = olderLikedOffset, limit = 25).items }
                    .getOrDefault(emptyList())
            }
            val trendingJob = async { fetchTrendingTracks(rng, excluded + combinedShown, excludedCanon + combinedShownCanon) }
            val exploreJob = async { fetchCuratedPlaylistTracks(explorePlaylist, dayRng, maxOffset = 30) }
            arrayOf(likedJob.await(), olderJob.await(), trendingJob.await(), exploreJob.await())
        }

        @Suppress("UNCHECKED_CAST")
        val newestLikes = likedFirstPage as List<app.myspoti.api.SavedTrack>
        @Suppress("UNCHECKED_CAST")
        val olderLikes = likedOlderPage as List<app.myspoti.api.SavedTrack>
        @Suppress("UNCHECKED_CAST")
        val trendingList = trendingTracks as List<SongsModel>
        @Suppress("UNCHECKED_CAST")
        val exploreList = exploreRaw as List<SongsModel>

        val allSeedLikes = newestLikes + olderLikes
        val tasteFp = "${newestLikes.size}:${newestLikes.take(5).joinToString(",") { it.track.uri.substringAfterLast(':') }}"
        sessionTasteFp = tasteFp
        context.applicationContext.getSharedPreferences(PREF_EXCLUDED, Context.MODE_PRIVATE)
            .edit().putString(KEY_TASTE_FP, tasteFp).apply()

        val seedIds = LinkedHashSet<String>()
        val seedArtists = LinkedHashSet<String>()
        val seedArtistIds = LinkedHashSet<String>()
        allSeedLikes.forEach { saved ->
            val id = saved.track.uri.substringAfterLast(':')
            if (id.isNotBlank()) {
                seedIds += id
                excluded += id
            }
            val primaryAr = saved.track.artists.firstOrNull()?.name.orEmpty()
            val canon = VibesFeedLogic.canonicalTrackKey(saved.track.name, primaryAr)
            if (canon.isNotEmpty()) excludedCanon += canon
            saved.track.artists.firstOrNull()?.let { ar ->
                ar.name.takeIf { it.isNotBlank() }?.let(seedArtists::add)
                ar.uri.takeIf { it.startsWith("spotify:artist:") }?.let(seedArtistIds::add)
            }
        }

        val now = System.currentTimeMillis()
        if (cachedExcludedIds.isEmpty() || cachedExcludedCanonical.isEmpty() || now - excludedBuiltAtMs >= EXCLUDED_TTL_MS) {
            scheduleBackgroundExclusionRefresh(context.applicationContext, excluded.toSet(), excludedCanon.toSet(), onExclusionsRefreshed)
        }

        if (seedIds.isEmpty()) {
            SongPlayer.nowPlaying.value.uri
                .takeIf { it.startsWith("spotify:track:") }
                ?.removePrefix("spotify:track:")
                ?.takeIf { it.isNotBlank() }
                ?.let(seedIds::add)
        }

        val pickedRadioSeeds = seedIds.toList().shuffled(rng).take(3)
        val shuffledArtistUris = seedArtistIds.toList().shuffled(rng)
        val pickedArtistUri = shuffledArtistUris.firstOrNull()
        val secondArtistUri = shuffledArtistUris.getOrNull(1)
        val pickedArtistName = seedArtists.toList().shuffled(rng).firstOrNull()
        val lowerTasteArtists = seedArtists.map { it.lowercase(Locale.ROOT) }.toSet()

        val (forYouRaw, youMayKnowRaw, nicheRaw) = coroutineScope {
            val forYouJob = async {
                val r1 = pickedRadioSeeds.getOrNull(0)?.let { fetchRadioTracks(it) }.orEmpty()
                val r2 = pickedRadioSeeds.getOrNull(2)?.let { fetchRadioTracks(it) }.orEmpty()
                r1 + r2
            }
            val youMayKnowJob = async {
                val topFromUri = if (!pickedArtistUri.isNullOrBlank()) {
                    runCatching { api.catalog.artistTopTracks(pickedArtistUri).map(Graph.api::songOf) }
                        .getOrDefault(emptyList())
                } else emptyList()
                val fromSearch = if (topFromUri.isEmpty() && !pickedArtistName.isNullOrBlank()) {
                    searchTracksSafe(pickedArtistName, offset = 0, limit = 15)
                } else emptyList()
                topFromUri + fromSearch
            }
            val nicheJob = async {
                val radio2 = pickedRadioSeeds.getOrNull(1)?.let { fetchRadioTracks(it) }.orEmpty()
                val artist2Top = if (!secondArtistUri.isNullOrBlank()) {
                    runCatching { api.catalog.artistTopTracks(secondArtistUri).map(Graph.api::songOf) }
                        .getOrDefault(emptyList())
                } else emptyList()
                (radio2 + artist2Top).ifEmpty {
                    fetchCuratedPlaylistTracks("Indie Mix", dayRng)
                }
            }
            Triple(forYouJob.await(), youMayKnowJob.await(), nicheJob.await())
        }

        val cleanForYou = forYouRaw.filter { !HiddenSongs.isHidden(it.spotifyTrackId) }
        val cleanKnow = youMayKnowRaw.filter { !HiddenSongs.isHidden(it.spotifyTrackId) }
        val cleanTrending = trendingList.filter { !HiddenSongs.isHidden(it.spotifyTrackId) }
        val cleanNiche = nicheRaw.filter { !HiddenSongs.isHidden(it.spotifyTrackId) }
        val cleanExplore = exploreList.filter { s ->
            !HiddenSongs.isHidden(s.spotifyTrackId) &&
                VibesFeedLogic.primaryArtist(s.singer) !in lowerTasteArtists
        }

        var items = VibesFeedLogic.interleaveCategories(
            forYou = cleanForYou,
            youMayKnow = cleanKnow,
            trending = cleanTrending,
            niche = cleanNiche,
            explore = cleanExplore,
            excludedIds = excluded,
            alreadyShownIds = combinedShown,
            excludedCanonicalKeys = excludedCanon,
            alreadyShownCanonicalKeys = combinedShownCanon,
            seed = batchSeed,
        )

        if (items.isEmpty()) {
            val backup = (loadHomeFallbackTracks() + searchTracksSafe("top hits", offset = rng.nextInt(5, 35), limit = 30))
                .filter { !HiddenSongs.isHidden(it.spotifyTrackId) }
            items = VibesFeedLogic.interleaveCategories(
                forYou = emptyList(),
                youMayKnow = emptyList(),
                trending = backup,
                niche = emptyList(),
                explore = emptyList(),
                excludedIds = excluded,
                alreadyShownIds = combinedShown,
                excludedCanonicalKeys = excludedCanon,
                alreadyShownCanonicalKeys = combinedShownCanon,
                seed = batchSeed + 17,
            )
        }

        if (items.isNotEmpty()) {
            recordDailySeen(context, items)
        }

        Log.i(
            TAG,
            "loadBatch(day=${todayKey()}): forYou=${cleanForYou.size} know=${cleanKnow.size} trending=${cleanTrending.size} " +
                "niche=${cleanNiche.size} explore=${cleanExplore.size} excluded=${excluded.size} canon=${excludedCanon.size} out=${items.size}",
        )
        items
    }

    private suspend fun fetchTrendingTracks(
        rng: Random,
        blockedIds: Set<String>,
        blockedCanon: Set<String>,
    ): List<SongsModel> {
        val collected = ArrayList<SongsModel>()
        val seen = HashSet<String>()
        var attempts = 0
        while (attempts < 3 && collected.size < 18) {
            val query = trendingQueries[trendingCursor % trendingQueries.size]
            trendingCursor = (trendingCursor + 1) % trendingQueries.size
            attempts++
            val batch = fetchCuratedPlaylistTracks(query, rng, maxOffset = 45)
            for (s in batch) {
                val id = s.spotifyTrackId
                if (id in blockedIds || !seen.add(id)) continue
                val canon = VibesFeedLogic.canonicalTrackKey(s.title, s.singer)
                if (canon.isNotEmpty() && canon in blockedCanon) continue
                collected += s
            }
        }
        if (collected.isNotEmpty()) return collected

        return loadHomeFallbackTracks().ifEmpty {
            searchTracksSafe("popular hits", offset = rng.nextInt(5, 40), limit = 25)
        }
    }

    private suspend fun fetchCuratedPlaylistTracks(query: String, rng: Random, maxOffset: Int = 14): List<SongsModel> {
        val api = MyspotiRuntime.api
        val fromPlaylist = runCatching {
            val candidates = api.search.playlists(query, offset = 0, limit = 6).items
            val picked = candidates.filter { pl ->
                val name = pl.name.lowercase(Locale.ROOT)
                "karaoke" !in name && "instrumental" !in name && "sleep" !in name && "lullaby" !in name
            }.let { good ->
                if (good.isNotEmpty()) good[rng.nextInt(good.size)] else candidates.firstOrNull()
            } ?: return@runCatching emptyList()
            val offset = if (maxOffset > 0) rng.nextInt(0, maxOffset) else 0
            api.playlists.tracks(picked.uri, offset = offset, limit = 28).items
                .map(Graph.api::songOf)
                .ifEmpty {
                    if (offset > 0) api.playlists.tracks(picked.uri, offset = 0, limit = 28).items.map(Graph.api::songOf)
                    else emptyList()
                }
        }.onFailure {
            Log.w(TAG, "curated playlist ($query) failed: ${it.message}")
        }.getOrDefault(emptyList())
        return fromPlaylist.filter { VibesFeedLogic.isQualityClipCandidate(it) }
    }

    private fun scheduleBackgroundExclusionRefresh(
        appContext: Context,
        seedLikedIds: Set<String>,
        seedLikedCanon: Set<String>,
        onUpdated: (() -> Unit)?,
    ) {
        if (!refreshingExcluded.compareAndSet(false, true)) return
        bgScope.launch {
            try {
                val api = MyspotiRuntime.api
                val outIds = HashSet<String>(seedLikedIds)
                val outCanon = HashSet<String>(seedLikedCanon)
                runCatching {
                    var offset = 0
                    while (offset < MAX_LIKED_SCAN) {
                        val page = api.library.likedTracks(offset = offset, limit = 50)
                        page.items.forEach { saved ->
                            saved.track.uri.substringAfterLast(':').takeIf { it.isNotBlank() }?.let(outIds::add)
                            val c = VibesFeedLogic.canonicalTrackKey(saved.track.name, saved.track.artists.firstOrNull()?.name.orEmpty())
                            if (c.isNotEmpty()) outCanon += c
                        }
                        val next = page.nextOffset ?: break
                        if (next <= offset) break
                        offset = next
                    }
                }
                val (plIds, plCanon) = PlaylistMembership.refreshBlocking(appContext)
                outIds += plIds
                outCanon += plCanon
                outIds += VibesDismissedStore.ids(appContext)
                savePersistedExcluded(appContext, outIds, outCanon)
                onUpdated?.invoke()
            } catch (e: Exception) {
                Log.w(TAG, "background exclusion refresh failed: ${e.message}")
            } finally {
                refreshingExcluded.set(false)
            }
        }
    }

    private suspend fun fetchRadioTracks(seedTrackId: String): List<SongsModel> {
        val api = MyspotiRuntime.api
        return runCatching {
            val radio = api.extras.radio("spotify:track:$seedTrackId") ?: return emptyList()
            api.playlists.tracks(radio, 0, 35).items
                .map(Graph.api::songOf)
                .filter { it.spotifyTrackId != seedTrackId }
        }.onFailure {
            Log.w(TAG, "radio($seedTrackId) failed: ${it.message}")
        }.getOrDefault(emptyList())
    }

    private suspend fun searchTracksSafe(query: String, offset: Int, limit: Int): List<SongsModel> {
        val api = MyspotiRuntime.api
        return runCatching {
            api.search.tracks(query, offset = offset, limit = limit).items.map(Graph.api::songOf)
        }.onFailure {
            Log.w(TAG, "search.tracks($query, off=$offset) failed: ${it.message}")
        }.getOrDefault(emptyList())
    }

    private suspend fun loadHomeFallbackTracks(): List<SongsModel> {
        val api = MyspotiRuntime.api
        val home = Api.HomeCache.home ?: runCatching { ScreenCache.home.read() }.getOrNull() ?: return emptyList()
        val playlistUris = home.sections
            .flatMap { it.items }
            .filterIsInstance<HomeItem.Playlist>()
            .map { it.providerUri() }
            .filter { it.startsWith("spotify:playlist:") }
            .distinct()
            .take(2)
        val out = ArrayList<SongsModel>()
        for (uri in playlistUris) {
            runCatching { api.playlists.tracks(uri, 0, 25).items.map(Graph.api::songOf) }
                .onSuccess { out += it }
        }
        return out
    }

    fun isExcluded(trackId: String): Boolean = trackId in cachedExcludedIds

    fun isExcludedSong(song: SongsModel): Boolean {
        val id = song.spotifyTrackId
        if (id in cachedExcludedIds || id in PlaylistMembership.addedIds.value) return true
        if (id.isNotBlank() && SongPlayer.library["spotify:track:$id"] == true) return true
        if (com.music.spotui.data.preferences.BlockedArtists.isBlockedCredit(song.singer)) return true
        val canon = VibesFeedLogic.canonicalTrackKey(song.title, song.singer)
        return canon.isNotEmpty() && (canon in cachedExcludedCanonical || PlaylistMembership.isLocalOrCanonical(song.title, song.singer))
    }

    suspend fun resolveCanvasUrl(trackId: String): String? = withContext(Dispatchers.IO) {
        if (trackId.isBlank() || DataSaver.active || trackId in noCanvasSet) return@withContext null
        canvasCache[trackId]?.let { return@withContext it }
        Graph.api.knownCanvas(trackId)?.getOrNull()?.takeIf { it.isNotBlank() }?.also {
            canvasCache[trackId] = it
            return@withContext it
        }
        val fetched = runCatching { Graph.api.getCanvasUrl(trackId) }.getOrNull()?.takeIf { it.isNotBlank() }
        if (fetched != null) canvasCache[trackId] = fetched else noCanvasSet.add(trackId)
        fetched
    }

    /** Resolves track lyrics for Clips (prefers synced lines). */
    suspend fun resolveLyrics(song: SongsModel): Lyrics? = withContext(Dispatchers.IO) {
        val id = song.spotifyTrackId
        if (id.isBlank() || id in noLyricsSet) return@withContext null
        lyricsCache[id]?.let { return@withContext it }
        val req = LyricsApi.Track(
            trackId = id,
            title = song.title,
            artist = song.singer,
            album = song.album,
            durationMs = song.durationMs.toLong(),
            coverUrl = song.coverUri,
        )
        val cached = LyricsApi.known(req)?.takeIf { it.lines.size >= 3 }
        if (cached != null) {
            lyricsCache[id] = cached
            return@withContext cached
        }
        val fetched = runCatching { withTimeoutOrNull(4_500L) { LyricsApi.fetch(req) } }
            .getOrNull()
            ?.takeIf { !it.isEmpty && it.lines.size >= 3 }
        if (fetched != null) lyricsCache[id] = fetched else noLyricsSet.add(id)
        fetched
    }

    /** Resolves Apple Music looping animated editorial artwork (`preferTall = true` for vertical Clips). */
    suspend fun resolveAnimatedCoverUrl(song: SongsModel): String? = withContext(Dispatchers.IO) {
        val id = song.spotifyTrackId
        if (id.isBlank() || DataSaver.active || id in noAnimatedCoverSet) return@withContext null
        animatedCoverCache[id]?.let { return@withContext it }
        AppleAnimatedArtwork.cached(song.title, song.singer, song.album, preferTall = true)?.let { (_, url) ->
            if (!url.isNullOrBlank()) {
                animatedCoverCache[id] = url
                return@withContext url
            } else {
                noAnimatedCoverSet.add(id)
                return@withContext null
            }
        }
        val fetched = runCatching {
            AppleAnimatedArtwork.resolve(song.title, song.singer, song.album, preferTall = true)
        }.getOrNull()?.takeIf { it.isNotBlank() }
        if (fetched != null) {
            animatedCoverCache[id] = fetched
            Log.i(TAG, "Apple animated cover hit for ${song.title}: ${fetched.take(64)}")
        } else {
            noAnimatedCoverSet.add(id)
        }
        fetched
    }

    private val rejectedClipWords = Regex("""(?i)\b(lyrics?|paroles|lyric video|official audio|audio officiel|karaok[eé]|cover|reaction|slowed|sped ?up|nightcore|8d|tutorial|piano|guitar|live session|acoustic cover)\b""")

    /**
     * Resolves an official music video for Clips:
     * - Reliably checks ranked videoCandidates + clean official-music-video search fallback.
     * - Rejects static-cover ATV tracks, lyric/audio/cover/karaoke uploads, and still-image storyboards.
     * - Accepts OMV tracks, trusted artist/VEVO/verified clips, or matching-duration artist channel uploads.
     */
    suspend fun resolveVideoStream(song: SongsModel, fresh: Boolean = false): VibeVideoSource? = withContext(Dispatchers.IO) {
        val id = song.spotifyTrackId
        if (id.isBlank() || DataSaver.active) return@withContext null
        if (!fresh) {
            if (id in noVideoSet) return@withContext null
            videoCache[id]?.let { return@withContext it }
        }
        runCatching {
            val mainArtist = song.singer.substringBefore(',').trim()
            val ranked = YouTubeSource.videoCandidates(song.title, song.singer, song.durationMs.toLong())
            val candidates = if (ranked.isNotEmpty()) ranked.take(5) else {
                runCatching { YouTubeSource.searchVideos("${song.title} $mainArtist official music video").take(5) }
                    .getOrDefault(emptyList())
            }
            if (candidates.isEmpty()) {
                Log.i(TAG, "video: no candidates for '${song.title}' by $mainArtist")
                noVideoSet.add(id)
                return@withContext null
            }
            val songDurSec = (song.durationMs.toLong() / 1_000L).coerceAtLeast(0L)
            for (cand in candidates) {
                if (rejectedClipWords.containsMatchIn(cand.name)) continue
                val mvType = YouTubeSource.musicVideoType(cand.url)
                if (mvType == "MUSIC_VIDEO_TYPE_ATV") {
                    Log.d(TAG, "video skip ATV for ${song.title}: ${cand.name}")
                    continue
                }
                val info = runCatching { YouTubeSource.info(cand.url, fresh = fresh) }.getOrNull() ?: continue
                val infoName = info.name.orEmpty()
                if (rejectedClipWords.containsMatchIn(infoName)) continue
                val hit = YouTubeSource.Hit(info.url, infoName, info.uploaderName.orEmpty(), info.duration)
                val durClose = songDurSec <= 0L || info.duration <= 0L || kotlin.math.abs(info.duration - songDurSec) <= 25L
                val accepted = mvType == "MUSIC_VIDEO_TYPE_OMV" ||
                    YouTubeSource.isTrustedClip(info, song.singer, spotifyHasVideo = false) ||
                    (YouTubeSource.sameArtist(hit, song.singer) && durClose) ||
                    (YouTubeSource.looksLikeClip(infoName) && durClose)
                if (!accepted) {
                    Log.d(TAG, "video skip unverified for ${song.title}: '$infoName' by '${info.uploaderName}' mv=$mvType dur=${info.duration}s")
                    continue
                }
                if (YouTubeSource.isStatic(info) == true) {
                    Log.d(TAG, "video skip static for ${song.title}: '$infoName'")
                    continue
                }
                val chosen = pickVibeStreams(info) ?: continue
                val durSec = info.duration.coerceAtLeast(cand.durationSec)
                val durMs = (durSec * 1_000L).takeIf { it > 0L } ?: song.durationMs.toLong()
                val heatMarkers = runCatching { withTimeoutOrNull(2_000L) { YouTubeSource.heatMarkers(cand.url) } }
                    .getOrNull().orEmpty()
                val heatPeak = VibesBestPart.pickFromHeatmap(heatMarkers, durMs)
                if (heatPeak != null) heatPeakCache[id] = heatPeak
                val bestStart = VibesBestPart.chooseBestStartMs(
                    durationMs = durMs,
                    heatmapPeakMs = heatPeak,
                    chorusStartMs = lyricsCache[id]?.takeIf { it.synced }?.let { VibesBestPart.pickFromLyrics(it.lines, durMs) },
                ).takeIf { it > 0L }
                val source = VibeVideoSource(
                    trackId = id,
                    sourcePageUrl = cand.url,
                    videoStream = chosen.first,
                    audioStream = chosen.second,
                    durationSec = durSec,
                    isMuxed = chosen.third,
                    preferredStartMs = bestStart,
                )
                videoCache[id] = source
                noVideoSet.remove(id)
                Log.i(TAG, "video HIT for '${song.title}': '$infoName' (${info.uploaderName}, mv=$mvType, mux=${chosen.third})")
                return@withContext source
            }
            Log.i(TAG, "video: rejected all ${candidates.size} candidates for '${song.title}'")
            noVideoSet.add(id)
            null
        }.onFailure {
            Log.w(TAG, "resolveVideoStream($id) failed: ${it.message}")
        }.getOrNull()
    }

    private fun pickVibeStreams(info: StreamInfo): Triple<VideoStream, AudioStream?, Boolean>? {
        val maxH = if (DataSaver.metered) 480 else 720
        val videoOnly = info.videoOnlyStreams.filter { it.height in 240..maxH }
        val preferredVideo = videoOnly
            .filter { it.format == MediaFormat.MPEG_4 && it.codec.orEmpty().startsWith("avc") }
            .maxByOrNull { it.height }
            ?: videoOnly.maxByOrNull { it.height }
        val audio = info.audioStreams
            .filter { it.format == MediaFormat.M4A }
            .ifEmpty { info.audioStreams }
            .let { list -> list.filter { it.averageBitrate in 1..128 }.maxByOrNull { it.averageBitrate } ?: list.minByOrNull { it.averageBitrate } }
        if (preferredVideo != null && audio != null) {
            return Triple(preferredVideo, audio, false)
        }
        val muxed = info.videoStreams
            .filter { it.height in 240..maxH && it.format == MediaFormat.MPEG_4 }
            .maxByOrNull { it.height }
            ?: info.videoStreams.maxByOrNull { it.height }
        if (muxed != null) {
            return Triple(muxed, null, true)
        }
        return null
    }

    suspend fun resolvePreviewUrl(song: SongsModel): String? = withContext(Dispatchers.IO) {
        val uri = song.url.ifBlank { "spotify:track:${song.spotifyTrackId}" }
        HomePlaylistPreview.resolveSongPreviewUrl(uri, song.title, song.singer)
    }

    suspend fun resolveAudioFallbackUrl(song: SongsModel): String? = withContext(Dispatchers.IO) {
        val id = song.spotifyTrackId
        if (id.isBlank() || DataSaver.active || id in noAudioFallbackSet) return@withContext null
        audioFallbackCache[id]?.let { return@withContext it }
        val url = runCatching {
            val dur = song.durationMs.toLong()
            val hit = YouTubeSource.findSong(song.title, song.singer, dur)
                ?: YouTubeSource.findAudio(song.title, song.singer, dur)
                ?: return@runCatching null
            val info = YouTubeSource.info(hit.url)
            val stream = info.audioStreams
                .filter { it.format == MediaFormat.M4A }
                .ifEmpty { info.audioStreams }
                .let { list -> list.filter { it.averageBitrate in 1..160 }.maxByOrNull { it.averageBitrate } ?: list.minByOrNull { it.averageBitrate } }
                ?: return@runCatching null
            val effDur = (info.duration * 1_000L).takeIf { it > 0L } ?: dur
            if (!heatPeakCache.containsKey(id)) {
                val markers = runCatching { withTimeoutOrNull(2_000L) { YouTubeSource.heatMarkers(hit.url) } }
                    .getOrNull().orEmpty()
                VibesBestPart.pickFromHeatmap(markers, effDur)?.let { heatPeakCache[id] = it }
            }
            stream.content.takeIf { it.startsWith("http") }
        }.onFailure {
            Log.w(TAG, "resolveAudioFallbackUrl($id) failed: ${it.message}")
        }.getOrNull()
        if (url != null) audioFallbackCache[id] = url else noAudioFallbackSet.add(id)
        url
    }
}
