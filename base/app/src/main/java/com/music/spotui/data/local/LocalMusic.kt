package com.music.spotui.data.local

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Category assigned to a local folder: music/albums or audiobooks. */
enum class LocalFolderCategory {
    ALBUMS,
    AUDIOBOOKS;

    companion object {
        fun fromStored(value: String?): LocalFolderCategory = when (value?.uppercase()) {
            "AUDIOBOOKS" -> AUDIOBOOKS
            else -> ALBUMS
        }
    }
}

/** A user-saved folder (either an added SAF tree URI or a tracked folder path) with its category. */
data class SavedLocalFolder(
    val pathOrUri: String,
    val name: String,
    val category: LocalFolderCategory = LocalFolderCategory.ALBUMS,
    val isSafUri: Boolean = false,
)

/** Folder summary row displayed inside the Local Files "Folders" sheet. */
data class LocalFolderEntry(
    val pathOrUri: String,
    val name: String,
    val subtitlePath: String,
    val trackCount: Int,
    val category: LocalFolderCategory,
    val isSafUri: Boolean,
    val shown: Boolean,
)

/** An audio file on this device (MediaStore or SAF folder), played by [com.music.spotui.di.LocalPlayer]. */
data class LocalTrack(
    val id: Long,
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artUri: Uri,
    /** The file's folder on the phone, e.g. "Music/Album/" (MediaStore relative path). */
    val folder: String = "",
    /**
     * A Live Radio station (radio/ module) wrapped as a one-item "queue", not a file on this
     * phone: [id] is below both MediaStore's ids and the downloads' (see RadioPlayer.stableId)
     * and [uri] is the stream's address. This is how Radio shows in the mini player,
     * the full player, the notification and the lock screen exactly as a Local Files song does,
     * with no separate player or session of its own.
     */
    val isRadio: Boolean = false,
    /** MediaStore's track number (disc × 1000 + track), 0 unknown (streams and downloads have none). */
    val trackNo: Int = 0,
    /** A podcast episode or an audiobook (spoken word): AutoMix leaves it whole unless asked. */
    val speech: Boolean = false,
    /** The stream's MIME type when its address does not tell it (an HLS radio station), null otherwise. */
    val mimeType: String? = null,
    /** MediaStore album id (0 when unknown or not from MediaStore). */
    val albumId: Long = 0L,
    /** Display file name on the device (used for .m4b detection and natural chapter sorting). */
    val fileName: String = "",
    /** True when the track is a local audiobook file or lives in a folder marked as audiobooks. */
    val isAudiobook: Boolean = false,
    /** Persisted folder key when sourced from a SAF document tree URI (empty for MediaStore). */
    val folderKey: String = "",
)

/** The device's music files, read through MediaStore and added SAF folders. */
object LocalMusic {
    /** Audio read permission for this Android version. */
    val permission: String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    fun hasPermission(context: Context) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    @Volatile private var cache: List<LocalTrack>? = null
    @Volatile private var safCache: Pair<String, List<LocalTrack>>? = null

    private val audiobookPathRegex = Regex(
        """(?i)(audiobooks?|audio ?books?|livres? audio|hörbücher|hörbuch|audiolibros?|audiolibri)"""
    )

    private val audioExtensions = setOf(
        "mp3", "m4a", "m4b", "flac", "ogg", "opus", "wav", "aac", "wma", "alac", "aiff", "aif", "webm", "3gp", "amr",
    )

    internal fun clearCacheForTest() {
        cache = null
        safCache = null
    }

    internal fun isAudiobookFile(folder: String, fileName: String, isAudiobookFlag: Boolean): Boolean {
        if (isAudiobookFlag) return true
        if (fileName.endsWith(".m4b", ignoreCase = true)) return true
        return folder.split('/').any { seg ->
            val clean = seg.trim()
            clean.isNotEmpty() && audiobookPathRegex.matches(clean)
        }
    }

    internal fun folderKeyOf(track: LocalTrack): String = track.folderKey.ifBlank { track.folder }

    internal fun parseTrackNumber(trackTag: String?, discTag: String?): Int {
        val track = trackTag?.substringBefore('/')?.trim()?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        if (track <= 0) return 0
        val disc = discTag?.substringBefore('/')?.trim()?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        return if (disc > 0) disc * 1000 + track else track
    }

    internal fun safStableId(docUri: String): Long {
        val hi = docUri.hashCode().toLong() and 0x7FFFFFFFL
        val lo = docUri.reversed().hashCode().toLong() and 0xFFL
        return -(1L shl 40) - ((hi shl 8) or lo) - 1L
    }

    internal fun safTreeRelativePrefix(treeUriStr: String): String? {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(treeUriStr)) }.getOrNull() ?: return null
        if (!docId.startsWith("primary:", ignoreCase = true)) return null
        val rel = docId.substringAfter(':').trim('/')
        return if (rel.isEmpty()) "" else "$rel/"
    }

    /**
     * Pure strict separation & category resolver used by [tracks].
     * Any folder explicitly tagged [LocalFolderCategory.ALBUMS] forces `isAudiobook = false`;
     * any folder explicitly tagged [LocalFolderCategory.AUDIOBOOKS] forces `isAudiobook = true`.
     */
    internal fun applyFolderCategories(
        tracks: List<LocalTrack>,
        explicitCategories: Map<String, LocalFolderCategory>,
        safRelativePrefixes: List<Pair<String, LocalFolderCategory>> = emptyList(),
    ): List<LocalTrack> {
        if (tracks.isEmpty()) return tracks
        return tracks.map { t ->
            val key = folderKeyOf(t)
            val category = explicitCategories[key]
                ?: explicitCategories[t.folder]
                ?: safRelativePrefixes.firstOrNull { (prefix, _) ->
                    prefix.isNotEmpty() && (t.folder.equals(prefix, ignoreCase = true) || t.folder.startsWith(prefix, ignoreCase = true))
                }?.second
            when (category) {
                LocalFolderCategory.AUDIOBOOKS -> {
                    if (t.isAudiobook && t.speech) t
                    else t.copy(isAudiobook = true, speech = true)
                }
                LocalFolderCategory.ALBUMS -> {
                    if (!t.isAudiobook) t
                    else t.copy(isAudiobook = false, speech = false)
                }
                null -> t
            }
        }
    }

    /** The tracks shown in Local Files: MediaStore + SAF folders, excluding hidden folders and enforcing folder categories. */
    suspend fun tracks(context: Context, refresh: Boolean = false): List<LocalTrack> {
        val mediaStoreAll = allTracks(context, refresh)
        val out = LocalFolders.excluded(context, mediaStoreAll.map { it.folder }.toSet())
        val visibleMediaStore = if (out.isEmpty()) mediaStoreAll else mediaStoreAll.filter { it.folder !in out }

        val safFolders = LocalFolders.safFolders(context)
        val safAll = allSafTracks(context, safFolders, refresh)

        // Avoid duplicate rows when a user picks a primary-storage folder that MediaStore also indexed:
        // map the SAF folder's category onto matching MediaStore tracks and only keep unindexed SAF tracks.
        val safPrefixes = safFolders.mapNotNull { sf ->
            safTreeRelativePrefix(sf.pathOrUri)?.let { prefix -> prefix to sf.category }
        }
        val mediaStoreKeys = visibleMediaStore.mapTo(HashSet()) {
            "${it.folder.trimEnd('/').lowercase()}/${it.fileName.lowercase()}"
        }
        val extraSaf = safAll.filter { sfTrack ->
            val treePrefix = safTreeRelativePrefix(sfTrack.folderKey)
            if (treePrefix == null) true
            else {
                val sub = sfTrack.folder.substringAfter('/', missingDelimiterValue = "").trimEnd('/')
                val relFolder = if (sub.isEmpty()) treePrefix.trimEnd('/') else "${treePrefix.trimEnd('/')}/$sub"
                val key = "${relFolder.lowercase()}/${sfTrack.fileName.lowercase()}"
                key !in mediaStoreKeys
            }
        }

        val combined = visibleMediaStore + extraSaf
        val explicit = LocalFolders.resolvedExplicitCategories(context)
        val categorized = applyFolderCategories(combined, explicit, safPrefixes)
        val downloadedOpenBooks = com.music.spotui.data.audiobooks.OpenAudiobookStore.localTracks(context)
        return if (downloadedOpenBooks.isEmpty()) categorized else categorized + downloadedOpenBooks
    }

    /** Every folder holding audio files, with its number of tracks, by name. */
    suspend fun folders(context: Context): List<Pair<String, Int>> =
        allTracks(context).groupingBy { it.folder }.eachCount().toList().sortedBy { it.first.lowercase() }

    /** Combined list of added SAF folders and MediaStore device folders for the Folders sheet. */
    suspend fun folderEntries(context: Context, refresh: Boolean = false): List<LocalFolderEntry> {
        val msAll = allTracks(context, refresh)
        // Ensure first-seen auto-exclusion rules run consistently.
        LocalFolders.excluded(context, msAll.map { it.folder }.toSet())
        val explicit = LocalFolders.resolvedExplicitCategories(context)
        val safFolders = LocalFolders.safFolders(context)
        val safAll = allSafTracks(context, safFolders, refresh)
        val safCounts = safAll.groupingBy { it.folderKey }.eachCount()
        val msCounts = msAll.groupBy { it.folder }

        val entries = ArrayList<LocalFolderEntry>(safFolders.size + msCounts.size)
        for (sf in safFolders) {
            val prefix = safTreeRelativePrefix(sf.pathOrUri)
            val msCount = if (prefix != null && prefix.isNotEmpty()) {
                msAll.count { it.folder.equals(prefix, ignoreCase = true) || it.folder.startsWith(prefix, ignoreCase = true) }
            } else 0
            val count = maxOf(safCounts[sf.pathOrUri] ?: 0, msCount)
            entries += LocalFolderEntry(
                pathOrUri = sf.pathOrUri,
                name = sf.name,
                subtitlePath = sf.name,
                trackCount = count,
                category = explicit[sf.pathOrUri] ?: sf.category,
                isSafUri = true,
                shown = true,
            )
        }
        for ((folder, list) in msCounts) {
            val autoBook = list.any { it.isAudiobook }
            val cat = explicit[folder] ?: if (autoBook) LocalFolderCategory.AUDIOBOOKS else LocalFolderCategory.ALBUMS
            entries += LocalFolderEntry(
                pathOrUri = folder,
                name = LocalLibrary.folderDisplayName(folder),
                subtitlePath = folder.ifBlank { "/" },
                trackCount = list.size,
                category = cat,
                isSafUri = false,
                shown = !LocalFolders.isExcluded(context, folder),
            )
        }
        return entries.sortedWith(
            compareByDescending<LocalFolderEntry> { it.isSafUri }
                .thenBy { it.name.lowercase() }
                .thenBy { it.pathOrUri.lowercase() },
        )
    }

    private suspend fun allSafTracks(
        context: Context,
        safFolders: List<SavedLocalFolder>,
        refresh: Boolean,
    ): List<LocalTrack> = withContext(Dispatchers.IO) {
        if (safFolders.isEmpty()) {
            safCache = null
            return@withContext emptyList()
        }
        val signature = safFolders.joinToString("|") { "${it.pathOrUri}:${it.category.name}" }
        if (!refresh) {
            safCache?.takeIf { it.first == signature }?.let { return@withContext it.second }
        }
        val out = ArrayList<LocalTrack>()
        for (sf in safFolders) {
            out += scanSafFolder(context, sf)
        }
        safCache = signature to out
        out
    }

    private fun scanSafFolder(context: Context, folder: SavedLocalFolder): List<LocalTrack> {
        val treeUri = runCatching { Uri.parse(folder.pathOrUri) }.getOrNull() ?: return emptyList()
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return emptyList()
        val out = ArrayList<LocalTrack>()
        val visited = HashSet<String>()
        val queue = ArrayDeque<Pair<String, String>>()
        queue.add(rootDocId to "")

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )

        var depthGuard = 0
        while (queue.isNotEmpty() && depthGuard++ < 512) {
            val (docId, subPath) = queue.removeFirst()
            if (!visited.add(docId)) continue
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            runCatching {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
                    val iId = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val iName = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val iMime = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    if (iId < 0) return@use
                    while (c.moveToNext()) {
                        val childId = c.getString(iId) ?: continue
                        val name = (if (iName >= 0) c.getString(iName) else null).orEmpty()
                        val mime = (if (iMime >= 0) c.getString(iMime) else null).orEmpty()
                        if (name.startsWith(".")) continue
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            val nextSub = if (subPath.isEmpty()) name else "$subPath/$name"
                            queue.add(childId to nextSub)
                            continue
                        }
                        if (!isAudioFile(name, mime)) continue
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                        val relFolder = if (subPath.isEmpty()) "${folder.name}/" else "${folder.name}/$subPath/"
                        out += readSafTrackMetadata(context, docUri, name, relFolder, folder)
                    }
                }
            }
        }
        return out
    }

    private fun isAudioFile(name: String, mime: String): Boolean {
        if (mime.startsWith("audio/", ignoreCase = true)) return true
        val ext = name.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        return ext in audioExtensions
    }

    private fun readSafTrackMetadata(
        context: Context,
        docUri: Uri,
        fileName: String,
        relFolder: String,
        rootFolder: SavedLocalFolder,
    ): LocalTrack {
        var title = ""
        var artist = ""
        var album = ""
        var durationMs = 0L
        var trackNo = 0
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(context, docUri)
            title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().trim()
            artist = (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)).orEmpty().trim()
            album = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty().trim()
            durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            trackNo = parseTrackNumber(
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER),
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER),
            )
        } catch (_: Throwable) {
            // Fall back to display file name when MediaMetadataRetriever cannot read tags (or in tests).
        } finally {
            runCatching { mmr.release() }
        }
        val cleanTitle = title.ifBlank { fileName.substringBeforeLast('.').ifBlank { fileName } }
        val isBook = rootFolder.category == LocalFolderCategory.AUDIOBOOKS
        return LocalTrack(
            id = safStableId(docUri.toString()),
            uri = docUri,
            title = cleanTitle,
            artist = artist,
            album = album,
            durationMs = durationMs,
            artUri = Uri.EMPTY,
            folder = relFolder,
            trackNo = trackNo,
            speech = isBook,
            albumId = 0L,
            fileName = fileName,
            isAudiobook = isBook,
            folderKey = rootFolder.pathOrUri,
        )
    }

    private suspend fun allTracks(context: Context, refresh: Boolean = false): List<LocalTrack> = withContext(Dispatchers.IO) {
        if (!hasPermission(context)) return@withContext emptyList()
        cache?.takeIf { !refresh }?.let { return@withContext it }
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.RELATIVE_PATH, MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.IS_PODCAST, MediaStore.Audio.Media.IS_AUDIOBOOK,
            MediaStore.Audio.Media.DISPLAY_NAME,
        )
        val out = ArrayList<LocalTrack>()
        // Android's index decides what is "music": a phone full of recorded or downloaded audio can
        // come back empty while another player lists those very files (reported: 29 tracks with a
        // third-party player, none here). Anything long enough to be a song is therefore listed too,
        // minus the system folders whose sounds are not music.
        val notSystem = listOf("Ringtones", "Notifications", "Alarms", "Android")
            .joinToString(" AND ") { "${MediaStore.Audio.Media.RELATIVE_PATH} NOT LIKE '$it/%'" }
        val selection = "(${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 30000)" +
            " OR (${MediaStore.Audio.Media.IS_AUDIOBOOK} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 5000)" +
            " OR (${MediaStore.Audio.Media.DURATION} >= 20000" +
            " AND ${MediaStore.Audio.Media.RELATIVE_PATH} IS NOT NULL AND $notSystem)"
        context.contentResolver.query(
            collection, projection,
            selection,
            null, "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC",
        )?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val iDur = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val iAlbumId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val iPath = c.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            val iTrack = c.getColumnIndex(MediaStore.Audio.Media.TRACK)
            val iPodcast = c.getColumnIndex(MediaStore.Audio.Media.IS_PODCAST)
            val iBook = c.getColumnIndex(MediaStore.Audio.Media.IS_AUDIOBOOK)
            val iDisplay = c.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val albumId = c.getLong(iAlbumId)
                val artist = c.getString(iArtist)?.takeIf { it != MediaStore.UNKNOWN_STRING }.orEmpty()
                val folder = if (iPath >= 0) c.getString(iPath).orEmpty() else ""
                val fileName = if (iDisplay >= 0) c.getString(iDisplay).orEmpty() else ""
                val isPodcast = iPodcast >= 0 && c.getInt(iPodcast) != 0
                val isBookFlag = iBook >= 0 && c.getInt(iBook) != 0
                val isBook = isAudiobookFile(folder, fileName, isBookFlag)
                out += LocalTrack(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    title = c.getString(iTitle).orEmpty(),
                    artist = artist,
                    album = c.getString(iAlbum).orEmpty(),
                    durationMs = c.getLong(iDur),
                    artUri = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId),
                    folder = folder,
                    trackNo = if (iTrack >= 0 && !c.isNull(iTrack)) c.getInt(iTrack).coerceAtLeast(0) else 0,
                    speech = isPodcast || isBook,
                    albumId = albumId,
                    fileName = fileName,
                    isAudiobook = isBook,
                )
            }
        }
        cache = out
        out
    }
}


/**
 * Folders shown in Local Files, their visibility (WhatsApp voice notes, recordings…),
 * added SAF folders, and each folder's assigned category ([LocalFolderCategory.ALBUMS] or
 * [LocalFolderCategory.AUDIOBOOKS]).
 */
object LocalFolders {
    private const val PREFS = "local_folders"
    private const val KEY_OUT = "excluded"
    private const val KEY_SEEN = "seen"
    private const val KEY_RULES = "rules"
    private const val KEY_CATEGORIES = "categories"
    private const val KEY_SAF_FOLDERS = "saf_folders"

    /**
     * Messaging, recorder and system-sound folders, matched on a whole folder name: matched
     * anywhere in the path, "call", "voice" or "signal" also hid music folders ("Calling You",
     * "Voices", "Signal Fire" — tester report after beta.9).
     */
    private val defaultOut = Regex("""(?i)whatsapp.*|telegram.*|signal|messenger|recordings?|enregistrements|voice ?(notes|recorder|memos|recordings?)?|notifications|ringtones|alarms|call ?(recordings?|recorder)?|callrecord(ing|ings)?""")
    /** The earlier rule, kept only to take back what it hid on its own. */
    private val oldDefaultOut = Regex("""(?i)whatsapp|telegram|signal|messenger|recordings?|enregistrements|voice|notifications|ringtones|alarms|call""")

    private fun autoOut(folder: String) = folder.split('/').any { defaultOut.matches(it.trim()) }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The folders left out; new messaging / recording folders are added the first time they are seen. */
    fun excluded(context: Context, known: Set<String>): Set<String> {
        val p = prefs(context)
        val out = p.getStringSet(KEY_OUT, emptySet()).orEmpty().toMutableSet()
        // Once: the folders the old rule hid on its own and the new one would not are shown again.
        if (p.getInt(KEY_RULES, 1) < 2) {
            out.removeAll { oldDefaultOut.containsMatchIn(it) && !autoOut(it) }
            p.edit().putStringSet(KEY_OUT, out).putInt(KEY_RULES, 2).apply()
        }
        val seen = p.getStringSet(KEY_SEEN, emptySet()).orEmpty()
        val fresh = known - seen
        if (fresh.isNotEmpty()) {
            out += fresh.filter { autoOut(it) }
            p.edit().putStringSet(KEY_OUT, out).putStringSet(KEY_SEEN, seen + fresh).apply()
        }
        return out
    }

    fun isExcluded(context: Context, folder: String) = folder in prefs(context).getStringSet(KEY_OUT, emptySet()).orEmpty()

    fun set(context: Context, folder: String, shown: Boolean) {
        val p = prefs(context)
        val out = p.getStringSet(KEY_OUT, emptySet()).orEmpty().toMutableSet()
        if (shown) out -= folder else out += folder
        p.edit().putStringSet(KEY_OUT, out).apply()
    }

    /** Explicit category mapping saved in [KEY_CATEGORIES] (defaults empty). */
    fun savedCategories(context: Context): Map<String, LocalFolderCategory> {
        val raw = prefs(context).getString(KEY_CATEGORIES, null).orEmpty()
        if (raw.isBlank()) return emptyMap()
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
        val out = LinkedHashMap<String, LocalFolderCategory>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = LocalFolderCategory.fromStored(obj.optString(k))
        }
        return out
    }

    /** Combined explicit category overrides from [LocalFolders] and legacy [LocalAudiobookFolders]. */
    internal fun resolvedExplicitCategories(context: Context): Map<String, LocalFolderCategory> {
        val out = LinkedHashMap<String, LocalFolderCategory>()
        // Legacy audiobook folder overrides first so newer explicit category choices take precedence.
        LocalAudiobookFolders.excluded(context).forEach { out[it] = LocalFolderCategory.ALBUMS }
        LocalAudiobookFolders.included(context).forEach { out[it] = LocalFolderCategory.AUDIOBOOKS }
        safFolders(context).forEach { out[it.pathOrUri] = it.category }
        out.putAll(savedCategories(context))
        return out
    }

    fun category(
        context: Context,
        folderOrUri: String,
        autoDetectedAudiobook: Boolean = false,
    ): LocalFolderCategory {
        resolvedExplicitCategories(context)[folderOrUri]?.let { return it }
        return if (autoDetectedAudiobook) LocalFolderCategory.AUDIOBOOKS else LocalFolderCategory.ALBUMS
    }

    fun setCategory(context: Context, folderOrUri: String, category: LocalFolderCategory) {
        val p = prefs(context)
        val obj = runCatching { JSONObject(p.getString(KEY_CATEGORIES, null).orEmpty()) }.getOrElse { JSONObject() }
        obj.put(folderOrUri, category.name)

        // Keep SAF folder record aligned if this entry is a SAF URI.
        val safList = safFolders(context).map { sf ->
            if (sf.pathOrUri == folderOrUri) sf.copy(category = category) else sf
        }
        val editor = p.edit().putString(KEY_CATEGORIES, obj.toString())
        if (safList.any { it.pathOrUri == folderOrUri }) {
            editor.putString(KEY_SAF_FOLDERS, encodeSafFolders(safList))
        }
        editor.apply()

        // Keep legacy LocalAudiobookFolders in sync so existing callers/tests stay consistent.
        LocalAudiobookFolders.writeDirect(context, folderOrUri, category == LocalFolderCategory.AUDIOBOOKS)
    }

    /** SAF folders explicitly added by the user; any legacy entries without category default to [LocalFolderCategory.ALBUMS]. */
    fun safFolders(context: Context): List<SavedLocalFolder> {
        val raw = prefs(context).getString(KEY_SAF_FOLDERS, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<SavedLocalFolder>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val uri = o.optString("uri").trim()
            if (uri.isEmpty()) continue
            val name = o.optString("name").ifBlank { LocalLibrary.folderDisplayName(uri) }
            val category = LocalFolderCategory.fromStored(o.optString("category", LocalFolderCategory.ALBUMS.name))
            out += SavedLocalFolder(pathOrUri = uri, name = name, category = category, isSafUri = true)
        }
        return out
    }

    fun addSafFolder(
        context: Context,
        uri: String,
        name: String,
        category: LocalFolderCategory = LocalFolderCategory.ALBUMS,
    ) {
        val cleanName = name.trim().ifBlank { LocalLibrary.folderDisplayName(uri) }
        val current = safFolders(context).filterNot { it.pathOrUri == uri }.toMutableList()
        current += SavedLocalFolder(pathOrUri = uri, name = cleanName, category = category, isSafUri = true)

        val p = prefs(context)
        val cats = runCatching { JSONObject(p.getString(KEY_CATEGORIES, null).orEmpty()) }.getOrElse { JSONObject() }
        cats.put(uri, category.name)
        p.edit()
            .putString(KEY_SAF_FOLDERS, encodeSafFolders(current))
            .putString(KEY_CATEGORIES, cats.toString())
            .apply()
        LocalAudiobookFolders.writeDirect(context, uri, category == LocalFolderCategory.AUDIOBOOKS)
    }

    fun removeSafFolder(context: Context, uri: String) {
        val current = safFolders(context).filterNot { it.pathOrUri == uri }
        val p = prefs(context)
        val cats = runCatching { JSONObject(p.getString(KEY_CATEGORIES, null).orEmpty()) }.getOrElse { JSONObject() }
        cats.remove(uri)
        p.edit()
            .putString(KEY_SAF_FOLDERS, encodeSafFolders(current))
            .putString(KEY_CATEGORIES, cats.toString())
            .apply()
        LocalAudiobookFolders.clearDirect(context, uri)
    }

    fun safDisplayName(context: Context, treeUri: Uri): String {
        runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            context.contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getString(0)?.trim().orEmpty()
                    if (n.isNotEmpty()) return n
                }
            }
        }
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
        return docId.substringAfter(':', docId).trim('/').substringAfterLast('/').ifBlank {
            LocalLibrary.folderDisplayName(treeUri.toString())
        }
    }

    private fun encodeSafFolders(list: List<SavedLocalFolder>): String {
        val arr = JSONArray()
        list.forEach { sf ->
            arr.put(
                JSONObject()
                    .put("uri", sf.pathOrUri)
                    .put("name", sf.name)
                    .put("category", sf.category.name),
            )
        }
        return arr.toString()
    }
}

/**
 * Folders explicitly marked (or unmarked) as local audiobooks by the user, complementing
 * automatic metadata/path detection ([LocalMusic.isAudiobookFile]).
 */
object LocalAudiobookFolders {
    private const val PREFS = "local_audiobook_folders"
    private const val KEY_IN = "included"
    private const val KEY_OUT = "excluded"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun included(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_IN, emptySet()).orEmpty()

    fun excluded(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_OUT, emptySet()).orEmpty()

    fun isAudiobookFolder(context: Context, folder: String, autoDetected: Boolean = false): Boolean = when (folder) {
        in included(context) -> true
        in excluded(context) -> false
        else -> LocalFolders.savedCategories(context)[folder]?.let { it == LocalFolderCategory.AUDIOBOOKS } ?: autoDetected
    }

    fun set(context: Context, folder: String, audiobook: Boolean) {
        LocalFolders.setCategory(
            context,
            folder,
            if (audiobook) LocalFolderCategory.AUDIOBOOKS else LocalFolderCategory.ALBUMS,
        )
    }

    internal fun writeDirect(context: Context, folder: String, audiobook: Boolean) {
        val p = prefs(context)
        val inc = p.getStringSet(KEY_IN, emptySet()).orEmpty().toMutableSet()
        val exc = p.getStringSet(KEY_OUT, emptySet()).orEmpty().toMutableSet()
        if (audiobook) {
            inc += folder
            exc -= folder
        } else {
            inc -= folder
            exc += folder
        }
        p.edit().putStringSet(KEY_IN, inc).putStringSet(KEY_OUT, exc).apply()
    }

    internal fun clearDirect(context: Context, folder: String) {
        val p = prefs(context)
        val inc = p.getStringSet(KEY_IN, emptySet()).orEmpty().toMutableSet()
        val exc = p.getStringSet(KEY_OUT, emptySet()).orEmpty().toMutableSet()
        inc -= folder
        exc -= folder
        p.edit().putStringSet(KEY_IN, inc).putStringSet(KEY_OUT, exc).apply()
    }
}
