package com.music.spotui.data.local

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * Every listen on this phone, whatever the source (Spotify, downloads, local files), for the
 * in-app recap. Stays on the phone; nothing is reported to Spotify or anyone else.
 * A listen counts after 30 s, like most services.
 */
object ListenHistory {
    enum class Source { SPOTIFY, YOUTUBE, RADIO, AUDIOBOOK, PODCAST, DOWNLOAD, LOCAL }

    /** Optional listener notified after a qualified listen is recorded (used by ScrobbleManager). */
    @Volatile var onListenRecorded: ((Listen) -> Unit)? = null

    data class Listen(
        val atMs: Long,
        val key: String,
        val title: String,
        val artist: String,
        val album: String,
        val cover: String,
        val playedMs: Long,
        val source: Source,
        /** Each credited artist on its own, for the top artists; just the line's first one for older listens. */
        val artists: List<String> = listOf(artist.substringBefore(",").trim()),
    )

    /**
     * The artists of a song credited as [line] ("A, B") with [ids] artist ids: split only when the
     * names and the ids agree in number, so a name with a comma in it ("Tyler, The Creator", one id)
     * stays whole.
     */
    fun artistsOf(line: String, ids: List<String>): List<String> {
        val names = line.split(", ").map { it.trim() }.filter { it.isNotEmpty() }
        return if (ids.size > 1 && names.size == ids.size) names else listOf(line.trim()).filter { it.isNotEmpty() }
    }

    const val MIN_PLAYED_MS = 30_000L
    private var file: File? = null
    private val lock = Any()
    @Volatile private var lastRecordedBucket: String = ""

    private fun dedupeBucketOf(listen: Listen): String =
        "${listen.source.name}|${listen.title.trim().lowercase(java.util.Locale.ROOT)}|${listen.artist.trim().lowercase(java.util.Locale.ROOT)}|${listen.atMs / 60_000L}"

    fun init(context: Context) {
        file = File(context.filesDir, "listen_history.jsonl")
        ListenLedgerDb.init(context)
        ListenLedgerDb.migrateLegacyIfNeeded { all() }
    }

    fun record(listen: Listen, notifyScrobbler: Boolean = true) {
        if (listen.playedMs < MIN_PLAYED_MS || listen.title.isBlank()) return
        val bucket = dedupeBucketOf(listen)
        val f = file
        val isNew: Boolean
        synchronized(lock) {
            val existingIdx = loaded?.indexOfLast { dedupeBucketOf(it) == bucket } ?: -1
            val duplicate = (bucket == lastRecordedBucket) || existingIdx >= 0
            isNew = !duplicate
            if (isNew) {
                lastRecordedBucket = bucket
                if (f != null) {
                    val line = JSONObject()
                        .put("at", listen.atMs).put("key", listen.key).put("title", listen.title).put("artist", listen.artist)
                        .put("album", listen.album).put("cover", listen.cover).put("ms", listen.playedMs).put("src", listen.source.name)
                        .put("artists", org.json.JSONArray(listen.artists))
                        .toString()
                    f.appendText(line + "\n")
                }
                loaded?.let { loaded = it + listen }
            } else if (existingIdx >= 0) {
                loaded?.let { list ->
                    val prev = list[existingIdx]
                    if (listen.playedMs > prev.playedMs) {
                        loaded = list.toMutableList().apply { this[existingIdx] = prev.copy(playedMs = listen.playedMs) }
                    }
                }
            }
        }
        ListenLedgerDb.insert(listen)
        if (isNew && notifyScrobbler) onListenRecorded?.invoke(listen)
    }

    /** Unified read backed by the local SQLite ledger, falling back to legacy JSONL when uninitialized. */
    fun allUnified(
        sinceMs: Long = 0L,
        untilMs: Long = Long.MAX_VALUE,
        source: Source? = null,
    ): List<Listen> {
        val dbRows = ListenLedgerDb.query(sinceMs = sinceMs, untilMs = untilMs, source = source)
        if (dbRows.isNotEmpty() || ListenLedgerDb.count() > 0) return dbRows
        return all().filter {
            it.atMs >= sinceMs && it.atMs < untilMs && (source == null || it.source == source)
        }
    }

    /** The history as last read, kept while the file only grows by [record]: not read again for every screen. */
    private var loaded: List<Listen>? = null

    fun all(): List<Listen> = synchronized(lock) {
        loaded?.let { return it }
        val f = file?.takeIf { it.exists() } ?: return emptyList()
        val list = f.readLines().mapNotNull { line ->
            runCatching {
                val o = JSONObject(line)
                val artist = o.optString("artist")
                val artists = o.optJSONArray("artists")?.let { a -> List(a.length()) { a.getString(it) } }?.filter { it.isNotBlank() }
                Listen(o.getLong("at"), o.getString("key"), o.getString("title"), artist, o.optString("album"),
                    o.optString("cover"), o.getLong("ms"), Source.valueOf(o.optString("src", "SPOTIFY")),
                    artists?.ifEmpty { null } ?: listOf(artist.substringBefore(",").trim()))
            }.getOrNull()
        }
        loaded = list
        list
    }

    fun clear() = synchronized(lock) {
        loaded = null
        lastRecordedBucket = ""
        file?.delete()
        owner()?.delete()
        ListenLedgerDb.clearAccount()
    }

    /*
     * The history belongs to the account it was heard on, as the downloads do (OfflineAccounts): on an
     * account switch it is put aside under that account's key (`listen-history/<key>.jsonl`) and the
     * next account's comes back. A history from before has no owner and goes to the first account read.
     */
    private fun owner(): File? = file?.let { File(it.parentFile, "listen_history.owner") }
    private fun parked(key: String): File? = file?.let { File(it.parentFile, "listen-history/$key.jsonl") }
    private fun ownerKey(): String? = owner()?.takeIf { it.isFile }?.let { runCatching { it.readText().trim() }.getOrNull() }?.ifBlank { null }

    /** [from] is put after what [to] already holds (a copy left by an earlier move that went wrong), then removed. */
    private fun moveInto(from: File, to: File) {
        to.parentFile?.mkdirs()
        if (!to.exists() && from.renameTo(to)) return
        to.appendText(from.readText())
        from.delete()
    }

    /** Leaving the account [key] (its stamp wins): its history goes aside, the next account starts with none. */
    fun park(key: String?) = synchronized(lock) {
        val f = file ?: return@synchronized
        val owner = ownerKey() ?: key ?: "unclaimed-${System.currentTimeMillis()}"
        runCatching { if (f.exists()) moveInto(f, parked(owner)!!) }
        owner()?.delete()
        ListenLedgerDb.setAccount("default")
        loaded = null
        lastRecordedBucket = ""
    }

    /** The account [key] is signed in: its own history is the one shown; one with no owner yet becomes its own. */
    fun claim(key: String) = synchronized(lock) {
        val f = file ?: return@synchronized
        val owner = ownerKey()
        ListenLedgerDb.setAccount(key)
        if (owner == key) {
            ListenLedgerDb.migrateLegacyIfNeeded { all() }
            return@synchronized
        }
        runCatching {
            if (owner != null && f.exists()) moveInto(f, parked(owner)!!)
            parked(key)?.takeIf { it.exists() }?.let { moveInto(it, f) }
            owner()?.writeText(key)
        }
        loaded = null
        lastRecordedBucket = ""
        ListenLedgerDb.migrateLegacyIfNeeded { all() }
    }

    /** The account [key] is removed from the phone: its history put aside goes with it. */
    fun forget(key: String) = synchronized(lock) { parked(key)?.delete(); Unit }

    data class Ranked(
        val name: String,
        val subtitle: String,
        val cover: String,
        val count: Int,
        val minutes: Long,
        val weeksInTop10: Int = 0,
        val rankDelta: Int = 0,
    )

    data class Recap(
        val listens: Int,
        val minutes: Long,
        val bySource: Map<Source, Long>,
        val topTracks: List<Ranked>,
        val topArtists: List<Ranked>,
        val topAlbums: List<Ranked>,
        val topPodcasts: List<Ranked> = emptyList(),
        val topRadioStations: List<Ranked> = emptyList(),
        val uniqueArtists: Int = topArtists.size,
        val uniqueTracks: Int = topTracks.size,
    )

    /** One calendar week of listening: its first day (local midnight, epoch ms) and the minutes played in it. */
    data class Week(val startMs: Long, val minutes: Long)

    /** One calendar month of listening: its 1st day (local midnight, epoch ms) and minutes played in it. */
    data class Month(val startMs: Long, val minutes: Long)

    /** One calendar year of listening: the year number and minutes played in it. */
    data class Year(val year: Int, val startMs: Long, val minutes: Long)

    /** Summary of one completed/current calendar week for "Past weeks" rows. */
    data class WeekSummary(
        val startMs: Long,
        val endMs: Long,
        val minutes: Long,
        val listens: Int,
        val topTrack: Ranked?,
        val topArtist: Ranked?,
        val uniqueArtists: Int,
        val uniqueTracks: Int,
    )

    /** Minutes per week over the last [weeks] calendar weeks, oldest first, the current week last. */
    fun weekly(weeks: Int = 8, nowMs: Long = System.currentTimeMillis()): List<Week> = weekly(allUnified(), weeks, nowMs)

    /**
     * Groups [listens] by calendar week (weeks start on the locale's first day, in [zone]); the
     * current, unfinished week is last. Weeks without listens count 0.
     */
    fun weekly(
        listens: List<Listen>,
        weeks: Int,
        nowMs: Long,
        zone: java.util.TimeZone = java.util.TimeZone.getDefault(),
        firstDayOfWeek: Int = java.util.Calendar.getInstance().firstDayOfWeek,
    ): List<Week> {
        val cal = java.util.Calendar.getInstance(zone).apply {
            this.firstDayOfWeek = firstDayOfWeek
            timeInMillis = nowMs
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
            while (get(java.util.Calendar.DAY_OF_WEEK) != firstDayOfWeek) add(java.util.Calendar.DAY_OF_MONTH, -1)
        }
        // Week starts, newest first; calendar arithmetic keeps daylight-saving weeks right.
        val starts = (0 until weeks).map { i ->
            if (i > 0) cal.add(java.util.Calendar.WEEK_OF_YEAR, -1)
            cal.timeInMillis
        }.reversed()
        val ends = starts.drop(1) + Long.MAX_VALUE
        return starts.indices.map { i ->
            val ms = listens.filter { it.atMs >= starts[i] && it.atMs < ends[i] && it.atMs <= nowMs }.sumOf { it.playedMs }
            Week(starts[i], ms / 60_000)
        }
    }

    /** Minutes per calendar month over the last [months] months, oldest first, current month last. */
    fun monthly(
        months: Int = 12,
        nowMs: Long = System.currentTimeMillis(),
        zone: java.util.TimeZone = java.util.TimeZone.getDefault(),
    ): List<Month> {
        val listens = allUnified()
        val cal = java.util.Calendar.getInstance(zone).apply {
            timeInMillis = nowMs
            set(java.util.Calendar.DAY_OF_MONTH, 1)
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }
        val starts = (0 until months).map { i ->
            if (i > 0) cal.add(java.util.Calendar.MONTH, -1)
            cal.timeInMillis
        }.reversed()
        val ends = starts.drop(1) + Long.MAX_VALUE
        return starts.indices.map { i ->
            val ms = listens.filter { it.atMs >= starts[i] && it.atMs < ends[i] && it.atMs <= nowMs }.sumOf { it.playedMs }
            Month(starts[i], ms / 60_000)
        }
    }

    /** Minutes per calendar year over recorded listens (up to [maxYears]), oldest first, current year last. */
    fun yearly(
        maxYears: Int = 6,
        nowMs: Long = System.currentTimeMillis(),
        zone: java.util.TimeZone = java.util.TimeZone.getDefault(),
    ): List<Year> {
        val listens = allUnified().filter { it.atMs <= nowMs }
        val cal = java.util.Calendar.getInstance(zone).apply { timeInMillis = nowMs }
        val currentYear = cal.get(java.util.Calendar.YEAR)
        val yearsPresent = listens.map { l ->
            cal.timeInMillis = l.atMs
            cal.get(java.util.Calendar.YEAR)
        }.distinct().sorted()
        val minYear = (yearsPresent.firstOrNull() ?: currentYear).coerceAtLeast(currentYear - maxYears + 1)
        val range = (minYear..currentYear).toList()
        return range.map { yr ->
            val start = java.util.Calendar.getInstance(zone).apply {
                set(yr, java.util.Calendar.JANUARY, 1, 0, 0, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }.timeInMillis
            val end = java.util.Calendar.getInstance(zone).apply {
                set(yr + 1, java.util.Calendar.JANUARY, 1, 0, 0, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }.timeInMillis
            val ms = listens.filter { it.atMs >= start && it.atMs < end }.sumOf { it.playedMs }
            Year(yr, start, ms / 60_000)
        }
    }

    /** Completed recent weeks (newest first, excluding current week) for the "Past weeks" breakdown. */
    fun pastWeekSummaries(
        count: Int = 4,
        nowMs: Long = System.currentTimeMillis(),
        zone: java.util.TimeZone = java.util.TimeZone.getDefault(),
    ): List<WeekSummary> = pastWeekSummariesFor(allUnified(), count, nowMs, zone)

    internal fun pastWeekSummariesFor(
        list: List<Listen>,
        count: Int = 4,
        nowMs: Long = System.currentTimeMillis(),
        zone: java.util.TimeZone = java.util.TimeZone.getDefault(),
    ): List<WeekSummary> {
        val firstDay = java.util.Calendar.getInstance(zone).firstDayOfWeek
        val cal = java.util.Calendar.getInstance(zone).apply {
            this.firstDayOfWeek = firstDay
            timeInMillis = nowMs
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
            while (get(java.util.Calendar.DAY_OF_WEEK) != firstDay) add(java.util.Calendar.DAY_OF_MONTH, -1)
        }
        val summaries = ArrayList<WeekSummary>(count)
        for (i in 1..count) {
            val endInclusive = cal.timeInMillis - 1L
            val endExclusive = cal.timeInMillis
            cal.add(java.util.Calendar.WEEK_OF_YEAR, -1)
            val start = cal.timeInMillis
            val slice = list.filter { it.atMs >= start && it.atMs < endExclusive }
            val topTrack = slice.groupBy { it.title + "\u0000" + it.artist }
                .filterKeys { !it.startsWith("\u0000") }
                .map { (k, l) -> Ranked(k.substringBefore('\u0000'), l.first().artist, l.first().cover, l.size, l.sumOf { it.playedMs } / 60_000) }
                .maxWithOrNull(compareBy<Ranked> { it.count }.thenBy { it.minutes })
            val topArtist = rankArtists(slice, limit = 1).firstOrNull()
            val uniqueArtists = slice.flatMap { it.artists }.filter { it.isNotBlank() }.distinct().size
            val uniqueTracks = slice.map { it.title + "\u0000" + it.artist }.filter { !it.startsWith("\u0000") }.distinct().size
            summaries += WeekSummary(
                startMs = start,
                endMs = endInclusive,
                minutes = slice.sumOf { it.playedMs } / 60_000,
                listens = slice.size,
                topTrack = topTrack,
                topArtist = topArtist,
                uniqueArtists = uniqueArtists,
                uniqueTracks = uniqueTracks,
            )
        }
        return summaries
    }

    /** Remote play metadata (e.g. Spotify Recently Played) merged into in-memory stats without duplicating phone listens. */
    data class RemotePlay(
        val playedDayMs: Long,
        val key: String,
        val title: String,
        val artist: String,
        val cover: String,
        val durationMs: Long,
    )

    internal fun mergeWithRemote(
        local: List<Listen>,
        remote: List<RemotePlay>,
        nowMs: Long = System.currentTimeMillis(),
        zone: java.util.TimeZone = java.util.TimeZone.getDefault(),
    ): List<Listen> {
        if (remote.isEmpty()) return local
        fun dayBucket(ms: Long): Long {
            val cal = java.util.Calendar.getInstance(zone).apply {
                timeInMillis = ms
                set(java.util.Calendar.HOUR_OF_DAY, 0)
                set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }
            return cal.timeInMillis
        }
        val remainingLocal = HashMap<Pair<Long, String>, Int>()
        for (l in local) {
            if (l.source != Source.SPOTIFY) continue
            val k = dayBucket(l.atMs) to l.title.trim().lowercase(java.util.Locale.ROOT)
            remainingLocal[k] = (remainingLocal[k] ?: 0) + 1
        }
        val extra = ArrayList<Listen>(remote.size)
        for (r in remote) {
            if (r.title.isBlank() || r.durationMs < MIN_PLAYED_MS || r.playedDayMs <= 0L) continue
            val k = dayBucket(r.playedDayMs) to r.title.trim().lowercase(java.util.Locale.ROOT)
            val seen = remainingLocal[k] ?: 0
            if (seen > 0) {
                remainingLocal[k] = seen - 1
                continue
            }
            val noonClamped = minOf(r.playedDayMs + 43_200_000L, nowMs)
            val artists = r.artist.split(", ").map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { emptyList() }
            extra += Listen(
                atMs = noonClamped,
                key = r.key,
                title = r.title,
                artist = r.artist,
                album = "",
                cover = r.cover,
                playedMs = r.durationMs,
                source = Source.SPOTIFY,
                artists = artists,
            )
        }
        return if (extra.isEmpty()) local else local + extra
    }

    /** Every credited artist of a listen counts it, not only the first one on the line. */
    internal fun rankArtists(list: List<Listen>, limit: Int = 10): List<Ranked> = list
        .flatMap { l -> l.artists.filter { it.isNotBlank() }.map { it to l } }
        .groupBy({ it.first }, { it.second })
        .map { (name, l) -> Ranked(name, "", l.first().cover, l.size, l.sumOf { it.playedMs } / 60_000) }
        .sortedWith(compareByDescending<Ranked> { it.count }.thenByDescending { it.minutes })
        .take(limit)

    /** Totals and top lists for listens since [sinceMs]. */
    fun recap(sinceMs: Long): Recap = recapBetween(sinceMs, Long.MAX_VALUE, limit = 10)

    /** Totals and extended top lists (up to [limit] items + unique counts) between [sinceMs] and [untilMs]. */
    fun recapBetween(sinceMs: Long, untilMs: Long = Long.MAX_VALUE, limit: Int = 50): Recap =
        recapBetweenFor(allUnified(sinceMs = sinceMs, untilMs = untilMs), sinceMs, untilMs, limit)

    internal fun recapBetweenFor(
        sourceList: List<Listen>,
        sinceMs: Long,
        untilMs: Long = Long.MAX_VALUE,
        limit: Int = 50,
    ): Recap {
        val list = sourceList.filter { it.atMs >= sinceMs && it.atMs < untilMs }

        val radioList = list.filter {
            SpokenWordClassifier.isRadio(uri = it.key, source = it.source)
        }
        val podcastList = list.filter {
            !SpokenWordClassifier.isRadio(uri = it.key, source = it.source) &&
                SpokenWordClassifier.isPodcast(uri = it.key, source = it.source)
        }
        val musicList = list.filterNot {
            SpokenWordClassifier.isRadio(uri = it.key, source = it.source) ||
                SpokenWordClassifier.isPodcast(uri = it.key, source = it.source) ||
                SpokenWordClassifier.isAudiobook(uri = it.key, source = it.source)
        }

        fun rankSlice(slice: List<Listen>, group: (Listen) -> String, subtitle: (Listen) -> String): Pair<List<Ranked>, Int> {
            val grouped = slice.groupBy(group).filterKeys { it.isNotBlank() }
            val ranked = grouped
                .map { (name, l) -> Ranked(name, subtitle(l.first()), l.first().cover, l.size, l.sumOf { it.playedMs } / 60_000) }
                .sortedWith(compareByDescending<Ranked> { it.count }.thenByDescending { it.minutes })
                .take(limit)
            return ranked to grouped.size
        }

        val (musicTracks, musicTrackTotal) = rankSlice(musicList, { it.title + "\u0000" + it.artist }, { it.artist })
        val (topPodcasts, _) = rankSlice(podcastList, { it.album.ifBlank { it.title } }, { it.artist.ifBlank { "Podcast" } })
        val (topRadioStations, _) = rankSlice(radioList, { it.title }, { it.artist.ifBlank { "Live Radio" } })
        val (albums, _) = rankSlice(musicList.filter { it.album.isNotBlank() }, { it.album }, { it.artist })

        val artistGrouped = (musicList + podcastList)
            .flatMap { l -> l.artists.filter { it.isNotBlank() }.map { it to l } }
            .groupBy({ it.first }, { it.second })
        val topArtists = rankArtists(musicList + podcastList, limit = limit)

        return Recap(
            listens = list.size,
            minutes = list.sumOf { it.playedMs } / 60_000,
            bySource = list.groupBy { it.source }.mapValues { (_, l) -> l.sumOf { it.playedMs } / 60_000 },
            topTracks = musicTracks.map { it.copy(name = it.name.substringBefore('\u0000')) },
            topArtists = topArtists,
            topAlbums = albums,
            topPodcasts = topPodcasts,
            topRadioStations = topRadioStations,
            uniqueArtists = artistGrouped.size,
            uniqueTracks = musicTrackTotal,
        )
    }
}
