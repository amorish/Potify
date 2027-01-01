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
    enum class Source { SPOTIFY, DOWNLOAD, LOCAL, CLIPS }
    const val CLIPS_KEY = "__clips__"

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
    const val DEFAULT_ACCOUNT_KEY = "default"
    const val BACKUP_FORMAT = "potify-listen-history"
    const val BACKUP_VERSION = 1

    /** Invoked off the main path whenever local listen history grows or switches accounts. */
    @Volatile var onChanged: (() -> Unit)? = null

    private var file: File? = null
    private val lock = Any()

    fun init(context: Context) {
        file = File(context.filesDir, "listen_history.jsonl")
    }

    private fun listenToJson(listen: Listen): JSONObject = JSONObject()
        .put("at", listen.atMs)
        .put("key", listen.key)
        .put("title", listen.title)
        .put("artist", listen.artist)
        .put("album", listen.album)
        .put("cover", listen.cover)
        .put("ms", listen.playedMs)
        .put("src", listen.source.name)
        .put("artists", org.json.JSONArray(listen.artists))

    private fun listenFromJson(o: JSONObject): Listen? = runCatching {
        val srcName = o.optString("src", "SPOTIFY")
        val source = runCatching { Source.valueOf(srcName) }.getOrDefault(Source.SPOTIFY)
        val artist = o.optString("artist")
        val artists = o.optJSONArray("artists")
            ?.let { a -> List(a.length()) { idx -> a.optString(idx) } }
            ?.filter { it.isNotBlank() }
        Listen(
            atMs = o.getLong("at"),
            key = o.optString("key"),
            title = o.optString("title"),
            artist = artist,
            album = o.optString("album"),
            cover = o.optString("cover"),
            playedMs = o.getLong("ms"),
            source = source,
            artists = artists?.ifEmpty { null }
                ?: if (source == Source.CLIPS) emptyList()
                else listOf(artist.substringBefore(",").trim()).filter { it.isNotEmpty() },
        )
    }.getOrNull()

    private fun dedupKey(l: Listen): Triple<Long, String, String> =
        if (l.source == Source.CLIPS) {
            Triple(l.atMs / 1000L, CLIPS_KEY, l.playedMs.toString())
        } else {
            Triple(
                l.atMs / 1000L,
                l.title.trim().lowercase(java.util.Locale.ROOT),
                l.artist.trim().lowercase(java.util.Locale.ROOT),
            )
        }

    private fun isValidForStorage(l: Listen): Boolean =
        if (l.source == Source.CLIPS) l.playedMs >= 1_000L
        else l.playedMs >= MIN_PLAYED_MS && l.title.isNotBlank()

    private fun readListensFromFile(target: File): List<Listen> {
        if (!target.isFile) return emptyList()
        return runCatching {
            target.readLines().mapNotNull { line ->
                if (line.isBlank()) null
                else runCatching { listenFromJson(JSONObject(line)) }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    fun record(listen: Listen) {
        if (listen.playedMs < MIN_PLAYED_MS || listen.title.isBlank()) return
        val f = file ?: return
        val line = listenToJson(listen).toString()
        synchronized(lock) {
            f.parentFile?.mkdirs()
            f.appendText(line + "\n")
            loaded?.let { loaded = it + listen }
        }
        onChanged?.invoke()
    }

    /**
     * Records Clips playback duration strictly toward "On this phone" listening minutes
     * (total minutes & weekly/monthly/yearly bar charts) without adding tracks to Recents
     * or polluting Top Songs / Top Artists / listen counts.
     */
    fun recordClips(playedMs: Long, atMs: Long = System.currentTimeMillis()) {
        if (playedMs < 1_000L) return
        val f = file ?: return
        val entry = Listen(
            atMs = atMs,
            key = CLIPS_KEY,
            title = "",
            artist = "",
            album = "",
            cover = "",
            playedMs = playedMs,
            source = Source.CLIPS,
            artists = emptyList(),
        )
        val line = listenToJson(entry).toString()
        synchronized(lock) {
            f.parentFile?.mkdirs()
            f.appendText(line + "\n")
            loaded?.let { loaded = it + entry }
        }
        onChanged?.invoke()
    }

    /** The history as last read, kept while the file only grows by [record]: not read again for every screen. */
    private var loaded: List<Listen>? = null

    fun all(): List<Listen> = synchronized(lock) {
        loaded?.let { return it }
        val f = file?.takeIf { it.exists() } ?: return emptyList()
        val list = readListensFromFile(f)
        loaded = list
        list
    }

    /** Returns the active account key or [DEFAULT_ACCOUNT_KEY] when single/unclaimed. */
    fun currentOwnerKey(): String = synchronized(lock) { ownerKey() ?: DEFAULT_ACCOUNT_KEY }

    /** Snapshots every account's listens (active + parked) for persistent local backup. */
    fun allAccountsSnapshot(): Map<String, List<Listen>> = synchronized(lock) {
        val out = linkedMapOf<String, List<Listen>>()
        val activeKey = ownerKey() ?: DEFAULT_ACCOUNT_KEY
        val activeList = all()
        if (activeList.isNotEmpty()) out[activeKey] = activeList
        val dir = file?.parentFile?.let { File(it, "listen-history") }
        if (dir != null && dir.isDirectory) {
            dir.listFiles()?.filter { it.isFile && it.extension == "jsonl" }?.forEach { pf ->
                val key = pf.nameWithoutExtension.ifBlank { return@forEach }
                val list = readListensFromFile(pf)
                if (list.isNotEmpty()) {
                    val existing = out[key].orEmpty()
                    out[key] = if (existing.isEmpty()) list else mergeDeduplicated(existing, list).first
                }
            }
        }
        out
    }

    private fun mergeDeduplicated(existing: List<Listen>, incoming: List<Listen>): Pair<List<Listen>, List<Listen>> {
        val seen = HashSet<Triple<Long, String, String>>(existing.size + incoming.size)
        for (l in existing) seen += dedupKey(l)
        val added = ArrayList<Listen>()
        for (l in incoming) {
            if (!isValidForStorage(l)) continue
            if (seen.add(dedupKey(l))) added += l
        }
        return if (added.isEmpty()) existing to emptyList()
        else (existing + added).sortedBy { it.atMs } to added
    }

    private fun sha256Hex(text: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** Encodes all account histories into a versioned JSON backup envelope with SHA-256 integrity checksum. */
    fun encodeBackupJson(
        accounts: Map<String, List<Listen>>,
        exportedAtMs: Long = System.currentTimeMillis(),
    ): String {
        val accountsObj = JSONObject()
        var total = 0
        accounts.toSortedMap().forEach { (acctKey, listens) ->
            val arr = org.json.JSONArray()
            listens.sortedBy { it.atMs }.forEach { l ->
                if (isValidForStorage(l)) {
                    arr.put(listenToJson(l))
                    total++
                }
            }
            if (arr.length() > 0) accountsObj.put(acctKey, arr)
        }
        val payload = accountsObj.toString()
        return JSONObject()
            .put("format", BACKUP_FORMAT)
            .put("version", BACKUP_VERSION)
            .put("exportedAtMs", exportedAtMs)
            .put("count", total)
            .put("checksum", sha256Hex(payload))
            .put("accounts", accountsObj)
            .toString()
    }

    data class BackupDecodeResult(
        val accounts: Map<String, List<Listen>>,
        val version: Int = BACKUP_VERSION,
        val checksumValid: Boolean = true,
        val unsupportedVersion: Boolean = false,
        val salvaged: Boolean = false,
    ) {
        val totalCount: Int get() = accounts.values.sumOf { it.size }
    }

    /**
     * Decodes a Potify backup envelope (with checksum check), a Spotify export JSON array,
     * or raw `.jsonl` lines (partial-file salvage).
     */
    fun decodeBackupJson(rawText: String): BackupDecodeResult {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return BackupDecodeResult(emptyMap())
        if (trimmed.startsWith("[")) {
            val parsed = parseSpotifyExportJson(trimmed)
            return BackupDecodeResult(
                accounts = if (parsed.isEmpty()) emptyMap() else mapOf(DEFAULT_ACCOUNT_KEY to parsed),
            )
        }
        if (trimmed.startsWith("{")) {
            val envelope = runCatching { JSONObject(trimmed) }.getOrNull()
            if (envelope != null && envelope.optString("format") == BACKUP_FORMAT) {
                val version = envelope.optInt("version", 1)
                if (version > BACKUP_VERSION) {
                    return BackupDecodeResult(emptyMap(), version = version, unsupportedVersion = true)
                }
                val accountsObj = envelope.optJSONObject("accounts") ?: JSONObject()
                val expectedHash = envelope.optString("checksum")
                val hashOk = expectedHash.isBlank() || sha256Hex(accountsObj.toString()).equals(expectedHash, ignoreCase = true)
                val out = linkedMapOf<String, List<Listen>>()
                val keys = accountsObj.keys()
                while (keys.hasNext()) {
                    val acctKey = keys.next()
                    val arr = accountsObj.optJSONArray(acctKey) ?: continue
                    val list = ArrayList<Listen>(arr.length())
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        listenFromJson(o)?.takeIf(::isValidForStorage)?.let(list::add)
                    }
                    if (list.isNotEmpty()) out[acctKey] = list
                }
                return BackupDecodeResult(out, version = version, checksumValid = hashOk, salvaged = !hashOk)
            }
        }
        // Fallback: line-by-line JSONL salvage if truncated or raw JSONL backup.
        val salvaged = rawText.lineSequence().mapNotNull { line ->
            val l = line.trim()
            if (!l.startsWith("{")) null
            else runCatching { listenFromJson(JSONObject(l)) }.getOrNull()?.takeIf(::isValidForStorage)
        }.toList()
        return BackupDecodeResult(
            accounts = if (salvaged.isEmpty()) emptyMap() else mapOf(DEFAULT_ACCOUNT_KEY to salvaged),
            checksumValid = false,
            salvaged = salvaged.isNotEmpty(),
        )
    }

    /** Merges [incoming] listens into [accountKey] (active or parked) without shrinking existing history. */
    fun mergeAccountSnapshot(accountKey: String, incoming: List<Listen>): Int {
        if (incoming.isEmpty()) return 0
        val f = file ?: return 0
        var addedCount = 0
        synchronized(lock) {
            val activeOwner = ownerKey()
            val targetActive = activeOwner == null || accountKey == activeOwner || accountKey == DEFAULT_ACCOUNT_KEY
            if (targetActive) {
                val existing = all()
                val (merged, added) = mergeDeduplicated(existing, incoming)
                if (added.isNotEmpty()) {
                    f.parentFile?.mkdirs()
                    val sb = StringBuilder()
                    added.forEach { sb.append(listenToJson(it)).append('\n') }
                    f.appendText(sb.toString())
                    loaded = merged
                    addedCount = added.size
                }
            } else {
                val pf = parked(accountKey) ?: return 0
                val existing = readListensFromFile(pf)
                val (_, added) = mergeDeduplicated(existing, incoming)
                if (added.isNotEmpty()) {
                    pf.parentFile?.mkdirs()
                    val sb = StringBuilder()
                    added.forEach { sb.append(listenToJson(it)).append('\n') }
                    pf.appendText(sb.toString())
                    addedCount = added.size
                }
            }
        }
        if (addedCount > 0) onChanged?.invoke()
        return addedCount
    }

    /**
     * Parses Spotify Extended Streaming History (`ts`, `ms_played`, `master_metadata_*`) or
     * Account Data 1-year history (`endTime`, `msPlayed`, `trackName`, `artistName`) JSON.
     * Drops listens under [MIN_PLAYED_MS] and non-track rows (podcasts/audiobooks).
     */
    fun parseSpotifyExportJson(rawJson: String): List<Listen> {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("[")) return emptyList()
        val arr = runCatching { org.json.JSONArray(trimmed) }.getOrNull() ?: return emptyList()
        val shortFmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        val out = ArrayList<Listen>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val isExtended = o.has("ms_played") || o.has("master_metadata_track_name")
            if (isExtended) {
                val playedMs = o.optLong("ms_played", 0L)
                if (playedMs < MIN_PLAYED_MS) continue
                val title = o.optString("master_metadata_track_name").takeIf { !o.isNull("master_metadata_track_name") && it.isNotBlank() } ?: continue
                val artist = o.optString("master_metadata_album_artist_name").takeIf { !o.isNull("master_metadata_album_artist_name") }.orEmpty()
                val album = o.optString("master_metadata_album_album_name").takeIf { !o.isNull("master_metadata_album_album_name") }.orEmpty()
                val uri = o.optString("spotify_track_uri").takeIf { !o.isNull("spotify_track_uri") && it.isNotBlank() }
                    ?: "import:${title.lowercase(java.util.Locale.ROOT)}:${artist.lowercase(java.util.Locale.ROOT)}"
                val ts = o.optString("ts").takeIf { it.isNotBlank() } ?: continue
                val atMs = runCatching { java.time.Instant.parse(ts).toEpochMilli() }.getOrNull() ?: continue
                out += Listen(
                    atMs = atMs,
                    key = uri,
                    title = title,
                    artist = artist,
                    album = album,
                    cover = "",
                    playedMs = playedMs,
                    source = Source.SPOTIFY,
                    artists = if (artist.isNotBlank()) listOf(artist) else emptyList(),
                )
            } else {
                val playedMs = o.optLong("msPlayed", 0L)
                if (playedMs < MIN_PLAYED_MS) continue
                val title = o.optString("trackName").takeIf { !o.isNull("trackName") && it.isNotBlank() } ?: continue
                val artist = o.optString("artistName").takeIf { !o.isNull("artistName") }.orEmpty()
                val endTime = o.optString("endTime").takeIf { it.isNotBlank() } ?: continue
                val atMs = runCatching { synchronized(shortFmt) { shortFmt.parse(endTime)?.time } }.getOrNull() ?: continue
                out += Listen(
                    atMs = atMs,
                    key = "import:${title.lowercase(java.util.Locale.ROOT)}:${artist.lowercase(java.util.Locale.ROOT)}",
                    title = title,
                    artist = artist,
                    album = "",
                    cover = "",
                    playedMs = playedMs,
                    source = Source.SPOTIFY,
                    artists = if (artist.isNotBlank()) listOf(artist) else emptyList(),
                )
            }
        }
        return out
    }

    /**
     * Imports [incoming] listens into [file], skipping duplicates already stored (by second-level
     * timestamp + lowercase title + lowercase artist). Returns the number of newly added listens.
     */
    fun importListens(incoming: List<Listen>): Int {
        if (incoming.isEmpty()) return 0
        val f = file ?: return 0
        val addedCount = synchronized(lock) {
            val existing = all()
            val (merged, added) = mergeDeduplicated(existing, incoming)
            if (added.isNotEmpty()) {
                f.parentFile?.mkdirs()
                val sb = StringBuilder()
                added.forEach { sb.append(listenToJson(it)).append('\n') }
                f.appendText(sb.toString())
                loaded = merged
            }
            added.size
        }
        if (addedCount > 0) onChanged?.invoke()
        return addedCount
    }

    fun clear() = synchronized(lock) { loaded = null; file?.delete(); owner()?.delete() }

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
        loaded = null
    }

    /** The account [key] is signed in: its own history is the one shown; one with no owner yet becomes its own. */
    fun claim(key: String) = synchronized(lock) {
        val f = file ?: return@synchronized
        val owner = ownerKey()
        if (owner == key) return@synchronized
        runCatching {
            if (owner != null && f.exists()) moveInto(f, parked(owner)!!)
            parked(key)?.takeIf { it.exists() }?.let { moveInto(it, f) }
            owner()?.writeText(key)
        }
        loaded = null
        onChanged?.invoke()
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

    /** Midnight at the start of the current locale calendar week containing [nowMs]. */
    fun currentWeekStart(
        nowMs: Long = System.currentTimeMillis(),
        zone: java.util.TimeZone = java.util.TimeZone.getDefault(),
        firstDayOfWeek: Int = java.util.Calendar.getInstance().firstDayOfWeek,
    ): Long = java.util.Calendar.getInstance(zone).apply {
        this.firstDayOfWeek = firstDayOfWeek
        timeInMillis = nowMs
        set(java.util.Calendar.HOUR_OF_DAY, 0)
        set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0)
        set(java.util.Calendar.MILLISECOND, 0)
        while (get(java.util.Calendar.DAY_OF_WEEK) != firstDayOfWeek) add(java.util.Calendar.DAY_OF_MONTH, -1)
    }.timeInMillis

    /** Minutes per week over the last [weeks] calendar weeks, oldest first, the current week last. */
    fun weekly(weeks: Int = 8, nowMs: Long = System.currentTimeMillis()): List<Week> = weekly(all(), weeks, nowMs)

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
        val listens = all()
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
        val listens = all().filter { it.atMs <= nowMs }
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
    ): List<WeekSummary> = pastWeekSummariesFor(all(), count, nowMs, zone)

    internal fun pastWeekSummariesFor(
        list: List<Listen>,
        count: Int = 4,
        nowMs: Long = System.currentTimeMillis(),
        zone: java.util.TimeZone = java.util.TimeZone.getDefault(),
        firstDayOfWeek: Int = java.util.Calendar.getInstance(zone).firstDayOfWeek,
    ): List<WeekSummary> {
        val cal = java.util.Calendar.getInstance(zone).apply {
            this.firstDayOfWeek = firstDayOfWeek
            timeInMillis = nowMs
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
            while (get(java.util.Calendar.DAY_OF_WEEK) != firstDayOfWeek) add(java.util.Calendar.DAY_OF_MONTH, -1)
        }
        val summaries = ArrayList<WeekSummary>(count)
        for (i in 1..count) {
            val endInclusive = cal.timeInMillis - 1L
            val endExclusive = cal.timeInMillis
            cal.add(java.util.Calendar.WEEK_OF_YEAR, -1)
            val start = cal.timeInMillis
            val slice = list.filter { it.atMs >= start && it.atMs < endExclusive }
            val tracksOnly = slice.filter { it.source != Source.CLIPS && it.title.isNotBlank() }
            val topTrack = tracksOnly.groupBy { it.title + "\u0000" + it.artist }
                .filterKeys { !it.startsWith("\u0000") }
                .map { (k, l) -> Ranked(k.substringBefore('\u0000'), l.first().artist, l.first().cover, l.size, l.sumOf { it.playedMs } / 60_000) }
                .maxWithOrNull(compareBy<Ranked> { it.count }.thenBy { it.minutes })
            val topArtist = rankArtists(tracksOnly, limit = 1).firstOrNull()
            val uniqueArtists = tracksOnly.flatMap { it.artists }.filter { it.isNotBlank() }.distinct().size
            val uniqueTracks = tracksOnly.map { it.title + "\u0000" + it.artist }.filter { !it.startsWith("\u0000") }.distinct().size
            summaries += WeekSummary(
                startMs = start,
                endMs = endInclusive,
                minutes = slice.sumOf { it.playedMs } / 60_000,
                listens = tracksOnly.size,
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
            val dayStart = dayBucket(r.playedDayMs)
            // Keep exact timestamps inside their own day/week; only place day-only midnight buckets at noon.
            val atMs = if (r.playedDayMs == dayStart) minOf(dayStart + 43_200_000L, nowMs) else minOf(r.playedDayMs, nowMs)
            val artists = r.artist.split(", ").map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { emptyList() }
            extra += Listen(
                atMs = atMs,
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
        recapBetweenFor(all(), sinceMs, untilMs, limit)

    internal fun recapBetweenFor(
        sourceList: List<Listen>,
        sinceMs: Long,
        untilMs: Long = Long.MAX_VALUE,
        limit: Int = 50,
    ): Recap {
        val list = sourceList.filter { it.atMs >= sinceMs && it.atMs < untilMs }
        val trackListens = list.filter { it.source != Source.CLIPS && it.title.isNotBlank() }
        fun rank(group: (Listen) -> String, subtitle: (Listen) -> String): Pair<List<Ranked>, Int> {
            val grouped = trackListens.groupBy(group).filterKeys { it.isNotBlank() && it != "\u0000" }
            val ranked = grouped
                .map { (name, l) -> Ranked(name, subtitle(l.first()), l.first().cover, l.size, l.sumOf { it.playedMs } / 60_000) }
                .sortedWith(compareByDescending<Ranked> { it.count }.thenByDescending { it.minutes })
                .take(limit)
            return ranked to grouped.size
        }
        val (tracks, trackTotal) = rank({ it.title + "\u0000" + it.artist }, { it.artist })
        val artistGrouped = trackListens
            .flatMap { l -> l.artists.filter { it.isNotBlank() }.map { it to l } }
            .groupBy({ it.first }, { it.second })
        val topArtists = rankArtists(trackListens, limit = limit)
        val (albums, _) = rank({ it.album }, { it.artist })
        return Recap(
            listens = trackListens.size,
            minutes = list.sumOf { it.playedMs } / 60_000,
            bySource = list.groupBy { it.source }.mapValues { (_, l) -> l.sumOf { it.playedMs } / 60_000 },
            topTracks = tracks.map { it.copy(name = it.name.substringBefore('\u0000')) },
            topArtists = topArtists,
            topAlbums = albums,
            uniqueArtists = artistGrouped.size,
            uniqueTracks = trackTotal,
        )
    }
}
