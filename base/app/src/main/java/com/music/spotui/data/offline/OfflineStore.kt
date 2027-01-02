package com.music.spotui.data.offline
import app.myspoti.host.android.AppLog

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.data.local.LocalTrack
import com.music.spotui.data.preferences.isPublicDownloads
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A song kept for offline listening, in the app's private storage. */
data class OfflineTrack(
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: String,
    val durationMs: Long,
    val coverUrl: String,
    /** Audio file name in [OfflineStore]'s audio folder. */
    val file: String,
    /** Cover file name in the covers folder, empty when it could not be fetched. */
    val cover: String,
    /** Where the audio came from (the download-source extension's provider, or "podcast"). */
    val source: String,
    /** The extension found the file by the song's ISRC (older downloads: checked against a preview). */
    val verified: Boolean,
    val bytes: Long,
    val addedAt: Long,
    /**
     * Music or podcast episode. Entries written before this field existed are music, so an
     * older index stays valid (and its files are not swept as strays).
     */
    val kind: String = KIND_MUSIC,
    /**
     * The id of the download-source extension that supplied the file. Null when unknown: a
     * podcast episode, or a download made before this field existed.
     */
    val providerId: String? = null,
    /**
     * The download-source extension's own quality setting when the file was fetched
     * ("Quality: FLAC", manifest `role: quality`), for Stats for nerds; null without one.
     */
    val extensionQuality: String? = null,
    /**
     * The audio file lives in the phone's Download folder (Download/Orpheon), not the private store:
     * downloaded while "visible files" was on. Older entries are private (false).
     */
    val public: Boolean = false,
) {
    val isEpisode: Boolean get() = kind == KIND_PODCAST

    fun toJson(): JSONObject = JSONObject()
        .put("id", trackId).put("title", title).put("artist", artist).put("album", album)
        .put("albumId", albumId).put("duration", durationMs).put("coverUrl", coverUrl)
        .put("file", file).put("cover", cover).put("source", source).put("verified", verified)
        .put("bytes", bytes).put("added", addedAt).put("kind", kind)
        .put("public", public)
        .apply { providerId?.let { put("providerId", it) } }
        .apply { extensionQuality?.let { put("extQuality", it) } }

    companion object {
        const val KIND_MUSIC = "MUSIC"
        const val KIND_PODCAST = "PODCAST"

        fun fromJson(o: JSONObject) = OfflineTrack(
            trackId = o.getString("id"), title = o.optString("title"), artist = o.optString("artist"),
            album = o.optString("album"), albumId = o.optString("albumId"), durationMs = o.optLong("duration"),
            coverUrl = o.optString("coverUrl"), file = o.getString("file"), cover = o.optString("cover"),
            source = o.optString("source"), verified = o.optBoolean("verified"), bytes = o.optLong("bytes"),
            addedAt = o.optLong("added"),
            // Absent in an index written before podcasts: those entries are all music.
            kind = o.optString("kind").ifBlank { KIND_MUSIC },
            // Absent in an index written before it was kept: unknown.
            providerId = o.optString("providerId").ifBlank { null },
            extensionQuality = o.optString("extQuality").ifBlank { null },
            // Absent in an index written before visible files: those entries are all private.
            public = o.optBoolean("public"),
        )
    }
}

/** Where a download stands, for the badges and buttons. */
sealed interface OfflineStatus {
    data object Queued : OfflineStatus
    /** [progress] 0..1, or -1 while the source is looked up / checked. */
    data class Downloading(val progress: Float) : OfflineStatus
    data object Done : OfflineStatus
    /** No recording that matches the Spotify track was found. */
    data object Unavailable : OfflineStatus
    /** Network or storage error: can be tried again. */
    data object Failed : OfflineStatus
}

/**
 * Downloaded songs. Files live in the app's private storage (filesDir/offline), encrypted, so
 * only Potify plays them — unless "visible files" is on (see [isPublicAudio]): new songs are
 * then saved in plain in the phone's Download folder (Download/Potify), where the file manager and
 * other players see them. Each entry records where its own file is ([OfflineTrack.public]).
 */
object OfflineStore {
    private lateinit var root: File
    private val lock = Any()

    /** "Visible files" asked for in Settings (the effective state also needs All files access). */
    @Volatile private var publicPref = false

    /** Re-reads the "visible files" setting (Settings, and [init]). */
    fun refreshPublicMode(context: Context) { publicPref = isPublicDownloads(context) }

    /** Android's "All files access" for this app (API 30+): what lets it write to Download/. */
    private fun allFilesAccess(): Boolean =
        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R &&
            Environment.isExternalStorageManager()

    /** New songs go to the Download folder in plain files (else private, encrypted). */
    val isPublicAudio: Boolean get() = publicPref && allFilesAccess()

    private val publicSongDir: File
        @Suppress("DEPRECATION")
        get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Potify")

    private val legacyReveraDownloadDir: File
        @Suppress("DEPRECATION")
        get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Revera")

    private val legacyOrpheonDownloadDir: File
        @Suppress("DEPRECATION")
        get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Orpheon")

    private val legacyPublicSongDir: File
        @Suppress("DEPRECATION")
        get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Orpheon")

    val songAudioDir: File get() = if (isPublicAudio) publicSongDir else audioDir

    fun audioFile(t: OfflineTrack): File {
        if (!t.public) return File(audioDir, t.file)
        return File(publicSongDir, t.file).takeIf { it.isFile }
            ?: File(legacyReveraDownloadDir, t.file).takeIf { it.isFile }
            ?: File(legacyOrpheonDownloadDir, t.file).takeIf { it.isFile }
            ?: File(legacyPublicSongDir, t.file)
    }

    /** Downloaded songs by Spotify track id; every screen reads this. */
    val tracks: SnapshotStateMap<String, OfflineTrack> = mutableStateMapOf()
    /** Songs in the download queue, or whose last attempt did not succeed. */
    val status: SnapshotStateMap<String, OfflineStatus> = mutableStateMapOf()
    /** The download sources a [OfflineStatus.Failed] song waits for (not answering, inactive, still starting), by track id. */
    val notAnswering: SnapshotStateMap<String, String> = mutableStateMapOf()

    fun init(context: Context) {
        initNetworkWatch(context)
        if (::root.isInitialized) return
        refreshPublicMode(context)
        // Populate persisted index immediately so Downloads renders on frame 0 without waiting on file stats.
        val plain = load(File(context.filesDir, "offline"), verifyFiles = false).filter { it.parentFile == audioDir }
        // Verify files + sweep leftovers and encrypt older private downloads in the background.
        val start = moves
        Thread {
            synchronized(folderLock) {
                if (moves == start) verifyAndPruneLoaded(start)
            }
            if (!isPublicAudio && plain.isNotEmpty()) {
                for (f in plain) {
                    val done = synchronized(folderLock) {
                        if (moves != start) return@synchronized false
                        runCatching { OfflineCrypto.encryptInPlace(context.applicationContext, f) }
                            .onFailure { android.util.Log.w("Offline", "could not encrypt ${f.name}: ${it.message}") }
                        true
                    }
                    if (!done) break
                }
            }
        }.apply { name = "offline-verify-encrypt"; priority = Thread.MIN_PRIORITY }.start()
    }

    /** Held while a downloaded file is encrypted in place, and while the downloads folder is moved. */
    private val folderLock = Any()
    /** How many times the downloads folder was moved (see [moving]). */
    @Volatile private var moves = 0

    /** Runs [block], which moves the downloads folder (OfflineAccounts), never during a file's encryption. */
    internal fun <T> moving(block: () -> T): T = synchronized(folderLock) { moves++; block() }

    /** Reads the downloads folder again (main thread): another account's downloads were put in its place. */
    fun reopen(context: Context) {
        refreshPublicMode(context)
        status.clear()
        load(File(context.filesDir, "offline"))
    }

    /** Reads the downloads in [dir] into [tracks]; when [verifyFiles] is false, skips blocking file-stat pruning for instant startup. */
    internal fun load(dir: File, verifyFiles: Boolean = true): List<File> {
        root = dir
        tracks.clear()
        localIdIndex.clear()
        audioDir.mkdirs(); coverDir.mkdirs()
        // The index lists only finished files; anything else in the folders is a leftover.
        // An index that cannot be read fully is never trusted to delete anything: the last
        // good copy is used instead, and if that fails too the files are all kept. Only the
        // index itself, read in full, sweeps leftovers: the last good copy is older and lacks
        // the songs added since, so with it (or with no index) the files it does not list are
        // moved to the recovered folder, which nothing deletes, rather than swept by a later load.
        val read = readIndex(indexFile) ?: run {
            if (indexFile.exists()) {
                indexFile.copyTo(File(root, "index.corrupt-${System.currentTimeMillis()}.json"), overwrite = true)
                runCatching { android.util.Log.w("Offline", "download index unreadable; using the backup, no file deleted") }
            }
            readIndex(backupFile)
        }
        val list = read?.tracks.orEmpty()
        if (!verifyFiles) {
            lastReadComplete = read != null && read.complete && read.file == indexFile
            lastReadFromBackup = read != null && read.complete && read.file != indexFile
            list.forEach {
                tracks[it.trackId] = it
                localIdIndex[localIdOf(it.trackId)] = it
            }
            return list.map { audioFile(it) }
        }
        // A public file cannot be checked without All files access: the entry is kept rather
        // than dropped from the index (it comes back when access is granted again).
        val kept = list.filter { t -> (t.public && !isPublicAudio) || audioFile(t).isFile }
        kept.forEach {
            tracks[it.trackId] = it
            localIdIndex[localIdOf(it.trackId)] = it
        }
        val names = kept.filter { !it.public }.map { it.file }.toSet()
        val publicNames = kept.filter { it.public }.map { it.file }.toSet()
        val covers = kept.map { it.cover }.toSet()
        if (read != null && read.complete && read.file == indexFile) {
            if (kept.size != list.size) writeIndex()
            audioDir.listFiles()?.forEach { if (it.name !in names) it.delete() }
            if (isPublicAudio) publicSongDir.listFiles()?.forEach { if (it.name !in publicNames) it.delete() }
            coverDir.listFiles()?.forEach { if (it.name !in covers) it.delete() }
            val lyrics = kept.map { lyricsName(it.trackId) }.toSet()
            lyricsDir.listFiles()?.forEach { if (it.name !in lyrics) it.delete() }
        } else {
            val aside = keepAside(audioDir, names, File(recoveredDir, "audio")) +
                (if (isPublicAudio) keepAside(publicSongDir, publicNames, File(recoveredDir, "public-audio")) else 0) +
                keepAside(coverDir, covers, File(recoveredDir, "covers"))
            if (aside > 0) runCatching { AppLog.d("offline: download index not read in full; $aside files the index does not list kept in ${recoveredDir.name}/") }
            if (read != null && read.complete) writeIndex()
        }
        return kept.map { audioFile(it) }
    }

    @Volatile private var lastReadComplete = false
    @Volatile private var lastReadFromBackup = false

    private fun verifyAndPruneLoaded(expectedMove: Int) {
        if (moves != expectedMove) return
        val snapshot = tracks.values.toList()
        val missing = snapshot.filter { t -> !(t.public && !isPublicAudio) && !audioFile(t).isFile }
        if (missing.isNotEmpty()) {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (moves != expectedMove) return@post
                var changed = false
                for (t in missing) {
                    if (tracks[t.trackId]?.file == t.file && !audioFile(t).isFile) {
                        tracks.remove(t.trackId)
                        localIdIndex.remove(localIdOf(t.trackId))
                        changed = true
                    }
                }
                if (changed && lastReadComplete) writeIndex()
            }
        }
        val kept = snapshot.filter { t -> (t.public && !isPublicAudio) || audioFile(t).isFile }
        val names = kept.filter { !it.public }.map { it.file }.toSet()
        val publicNames = kept.filter { it.public }.map { it.file }.toSet()
        val covers = kept.map { it.cover }.toSet()
        if (moves != expectedMove) return
        if (lastReadComplete) {
            audioDir.listFiles()?.forEach { if (it.name !in names && tracks.values.none { t -> !t.public && t.file == it.name }) it.delete() }
            if (isPublicAudio) publicSongDir.listFiles()?.forEach { if (it.name !in publicNames && tracks.values.none { t -> t.public && t.file == it.name }) it.delete() }
            coverDir.listFiles()?.forEach { if (it.name !in covers && tracks.values.none { t -> t.cover == it.name }) it.delete() }
            val lyrics = kept.map { lyricsName(it.trackId) }.toSet()
            lyricsDir.listFiles()?.forEach { if (it.name !in lyrics && !tracks.containsKey(it.name.removeSuffix(".json"))) it.delete() }
        } else {
            keepAside(audioDir, names, File(recoveredDir, "audio"))
            if (isPublicAudio) keepAside(publicSongDir, publicNames, File(recoveredDir, "public-audio"))
            keepAside(coverDir, covers, File(recoveredDir, "covers"))
            if (lastReadFromBackup) writeIndex()
        }
    }

    /**
     * Moves the files of [from] not in [listed] to [to], under another name when one is in the way;
     * returns how many. A file that cannot be moved stays where it is.
     */
    private fun keepAside(from: File, listed: Set<String>, to: File): Int =
        from.listFiles()?.filter { it.name !in listed }?.count { f ->
            to.mkdirs()
            val target = File(to, f.name).takeUnless { it.exists() } ?: File(to, "${System.currentTimeMillis()}-${f.name}")
            f.renameTo(target)
        } ?: 0

    val audioDir: File get() = File(root, "audio")
    val coverDir: File get() = File(root, "covers")
    /** The lyrics kept with the downloaded songs (see LyricsApi.keepForOffline), one file each. */
    private val lyricsDir: File get() = File(root, "lyrics")
    private fun lyricsName(trackId: String) = "$trackId.json"

    /** Where [trackId]'s lyrics are kept with its download; null for no id, one unfit for a file name, or before [init]. */
    fun lyricsFile(trackId: String): File? =
        if (!::root.isInitialized || !trackId.matches(SAFE_ID)) null else File(lyricsDir, lyricsName(trackId))

    private val SAFE_ID = Regex("[A-Za-z0-9_-]{1,64}")
    private val indexFile: File get() = File(root, "index.json")
    /** The index before the last write, the fallback when [indexFile] is damaged. */
    private val backupFile: File get() = File(root, "index.json.bak")
    /** Files an index read only in part (or its older copy) did not list: kept, never swept. */
    internal val recoveredDir: File get() = File(root, "recovered")
    internal val pendingFile: File get() = File(root, "pending.json")
    /** The podcast queue: kept apart so a restart resumes episodes without touching music. */
    internal val podcastPendingFile: File get() = File(root, "podcasts-pending.json")
    val tmpDir: File get() = File(root, "tmp").apply { mkdirs() }

    fun isDownloaded(trackId: String) = trackId.isNotBlank() && tracks.containsKey(trackId)

    /** What the UI shows for a track: downloaded, in the queue, failed… or nothing. */
    fun statusOf(trackId: String): OfflineStatus? =
        if (isDownloaded(trackId)) OfflineStatus.Done else status[trackId]

    fun add(t: OfflineTrack) {
        synchronized(lock) {
            tracks[t.trackId] = t
            localIdIndex[localIdOf(t.trackId)] = t
            status.remove(t.trackId)
            writeIndex()
        }
    }

    fun remove(trackId: String) {
        synchronized(lock) {
            val t = tracks.remove(trackId) ?: return
            localIdIndex.remove(localIdOf(trackId))
            audioFile(t).delete()
            if (t.cover.isNotBlank()) File(coverDir, t.cover).delete()
            lyricsFile(trackId)?.delete()
            writeIndex()
            deleted(listOf(t))
        }
    }

    fun removeAll() {
        synchronized(lock) {
            val all = tracks.values.toList()
            tracks.clear()
            localIdIndex.clear()
            status.clear()
            audioDir.listFiles()?.forEach { it.delete() }
            // The indexed public files go even with the setting off; strays go when public mode is on.
            all.filter { it.public }.forEach { audioFile(it).delete() }
            if (isPublicAudio) publicSongDir.listFiles()?.forEach { it.delete() }
            coverDir.listFiles()?.forEach { it.delete() }
            lyricsDir.listFiles()?.forEach { it.delete() }
            writeIndex()
            deleted(all)
        }
    }

    /**
     * Downloads [gone] were deleted: the local player's queue stops pointing at their files (see
     * LocalPlayer.downloadsDeleted), on the main thread. Their file, and the song each one is.
     */
    private fun deleted(gone: List<OfflineTrack>) {
        if (gone.isEmpty()) return
        val songs = gone.associate { Uri.fromFile(audioFile(it)).toString() to toSong(it) }
        android.os.Handler(android.os.Looper.getMainLooper()).post { com.music.spotui.di.LocalPlayer.downloadsDeleted(songs) }
    }

    fun totalBytes(): Long = tracks.values.sumOf { it.bytes }

    /** Live reactive network connectivity (true when an active network has internet capability). */
    var networkOnline by mutableStateOf(true)
        private set

    /** True when the UI and feeds should behave as offline (no network or DataSaver active). */
    val isOfflineNow: Boolean
        get() = !networkOnline || com.music.spotui.data.DataSaver.active

    @Volatile private var networkWatched = false

    private fun initNetworkWatch(context: Context) {
        if (networkWatched) return
        networkWatched = true
        val app = context.applicationContext
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return
        fun check(caps: NetworkCapabilities?): Boolean =
            caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        networkOnline = cm.activeNetwork?.let { check(cm.getNetworkCapabilities(it)) } ?: false
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    networkOnline = check(cm.getNetworkCapabilities(network))
                }
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    networkOnline = check(caps)
                }
                override fun onLost(network: Network) {
                    networkOnline = cm.activeNetwork?.let { check(cm.getNetworkCapabilities(it)) } ?: false
                }
            })
        }
    }

    /** A working internet connection (else downloaded songs play from the phone). */
    fun isOnline(context: Context): Boolean {
        // The data saver on mobile data: the app behaves as offline.
        if (com.music.spotui.data.DataSaver.active) return false
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) } ?: return false
        // Not "validated" is not offline: some VPNs, private DNS and Wi-Fi networks never pass
        // Android's check, and treating them as offline played only the downloaded songs of a
        // list, skipping all the others (issue #10).
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Downloaded songs, newest first. */
    fun list(): List<OfflineTrack> = tracks.values.sortedByDescending { it.addedAt }

    fun coverFile(t: OfflineTrack): File? = t.cover.takeIf { it.isNotBlank() }?.let { File(coverDir, it) }?.takeIf { it.isFile }

    /** For the local player (player, mini player, notification…). */
    fun toLocalTrack(t: OfflineTrack) = LocalTrack(
        id = localIdOf(t.trackId),
        uri = Uri.fromFile(audioFile(t)),
        title = t.title,
        artist = t.artist,
        album = t.album,
        durationMs = t.durationMs,
        artUri = coverFile(t)?.let { Uri.fromFile(it) } ?: Uri.parse(app.myspoti.host.android.Covers.large(t.coverUrl)),
        speech = t.isEpisode,
    )

    fun toSong(t: OfflineTrack) = SongsModel(
        id = "track:${t.trackId}".hashCode() and 0x7fffffff,
        title = t.title, album = t.album, singer = t.artist,
        coverUri = coverFile(t)?.let { Uri.fromFile(it).toString() } ?: t.coverUrl,
        // An episode is keyed "episode:<id>" and must keep that url (playback, download state);
        // it has no Spotify track id, and giving it one would send it down the track paths.
        url = if (t.isEpisode) t.trackId else OfflineSongKey.ytmUri(t.trackId)?.let { "catalog:$it" } ?: "spotify:track:${t.trackId}",
        spotifyTrackId = if (t.isEpisode || OfflineSongKey.ytmUri(t.trackId) != null) "" else t.trackId,
        durationMs = t.durationMs.toInt(), albumId = t.albumId,
    )

    /** Negative, so it never collides with a MediaStore id (Local Files). */
    fun localIdOf(trackId: String): Long = -1L - (trackId.hashCode().toLong() and 0x7fffffffL)

    private val localIdIndex = java.util.concurrent.ConcurrentHashMap<Long, OfflineTrack>()

    /** The downloaded track a local id plays in O(1) time (never scans the whole store on the UI thread). */
    fun byLocalId(id: Long): OfflineTrack? =
        localIdIndex[id] ?: tracks.values.firstOrNull { localIdOf(it.trackId) == id }?.also { localIdIndex[id] = it }

    /** An index read from [file]; [complete] is false when some entries could not be read. */
    internal class IndexRead(val file: File, val tracks: List<OfflineTrack>, val complete: Boolean)

    /** [file] read, an empty index when it does not exist, null when it cannot be parsed. */
    internal fun readIndex(file: File): IndexRead? {
        if (!file.exists()) return if (file == indexFile && !backupFile.exists()) IndexRead(file, emptyList(), true) else null
        return runCatching {
            val a = JSONArray(file.readText())
            val all = (0 until a.length()).map { runCatching { OfflineTrack.fromJson(a.getJSONObject(it)) }.getOrNull() }
            IndexRead(file, all.filterNotNull(), all.none { it == null })
        }.getOrNull()
    }

    private fun writeIndex() {
        val a = JSONArray()
        tracks.values.forEach { a.put(it.toJson()) }
        if (indexFile.exists() && readIndex(indexFile)?.complete == true) indexFile.copyTo(backupFile, overwrite = true)
        // A failed write keeps the last good index (and its backup) rather than a half-moved one.
        runCatching { com.music.spotui.data.writeTextSafely(indexFile, a.toString()) }
            .onFailure { AppLog.d("offline: index not saved: ${it.message}") }
    }
}
