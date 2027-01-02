package com.music.spotui.data.local

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException

/**
 * Automatic, uninstall-surviving local backup & restore for [ListenHistory]:
 *
 * - Keeps `potify_listen_history_backup.json` in `Downloads/Potify` (plus an optional user-chosen
 *   SAF folder via `OpenDocumentTree` with persistable read/write permission).
 * - Always **merges before writing** whenever an existing backup is readable, so listening to one
 *   song on a fresh reinstall can never wipe years of backed-up history.
 * - Updates the exact saved `MediaStore.Downloads` URI (`"rwt"`) instead of inserting duplicate
 *   `backup (1).json` rows on every save.
 * - On direct file access (`MANAGE_EXTERNAL_STORAGE` or Android 10 legacy storage), writes
 *   atomically via `.tmp` + `.bak` rotation and auto-restores silently on startup/reinstall.
 * - Without All files access on Android 11+, Scoped Storage hides the old install's MediaStore row
 *   after uninstall; users can restore in one tap via the file picker or pick an auto-backup folder
 *   once for permission-free continuous sync & restore.
 */
object ListenHistoryBackup {
    private const val TAG = "ListenHistoryBackup"
    private const val PREFS = "listen_history_backup_prefs"
    private const val KEY_ENABLED = "auto_backup_enabled"
    private const val KEY_MEDIASTORE_URI = "mediastore_uri"
    private const val KEY_SAF_TREE_URI = "saf_tree_uri"
    private const val KEY_LAST_BACKUP_MS = "last_backup_ms"
    private const val KEY_LAST_BACKUP_COUNT = "last_backup_count"
    private const val KEY_LAST_RESTORE_MS = "last_restore_ms"

    const val BACKUP_FILE_NAME = "potify_listen_history_backup.json"
    private const val BACKUP_BAK_NAME = "potify_listen_history_backup.bak"
    private const val BACKUP_TMP_NAME = "potify_listen_history_backup.tmp"
    private const val BACKUP_SUBDIR = "Potify"
    private const val DEBOUNCE_MS = 30_000L
    private const val MAX_READ_BYTES = 25 * 1024 * 1024 // 25 MB safety cap

    data class Status(
        val enabled: Boolean = true,
        val lastBackupAtMs: Long = 0L,
        val lastBackupCount: Int = 0,
        val lastRestoredCount: Int = 0,
        val hasSafFolder: Boolean = false,
        val canAutoRestore: Boolean = false,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ioLock = Mutex()
    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    @Volatile private var appContext: Context? = null
    @Volatile private var dirty = false
    private var debounceJob: Job? = null

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        refreshStatus(app)
        ListenHistory.onChanged = {
            dirty = true
            scheduleSync()
        }
        scope.launch {
            autoRestoreIfPossible(app)
            if (isEnabled(app)) {
                val localCount = ListenHistory.allAccountsSnapshot().values.sumOf { it.size }
                if (localCount > 0 && lastBackupCount(app) != localCount) {
                    backupNow(app)
                }
            }
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
        refreshStatus(context)
        if (enabled) scope.launch { backupNow(context.applicationContext) }
    }

    private fun lastBackupCount(context: Context): Int = prefs(context).getInt(KEY_LAST_BACKUP_COUNT, 0)

    private fun canUseDirectDownloads(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        } else {
            false
        }

    private fun directDir(): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), BACKUP_SUBDIR)

    private fun safTreeUri(context: Context): Uri? =
        prefs(context).getString(KEY_SAF_TREE_URI, null)?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }

    fun refreshStatus(context: Context) {
        val p = prefs(context)
        val hasSaf = safTreeUri(context) != null
        _status.value = _status.value.copy(
            enabled = p.getBoolean(KEY_ENABLED, true),
            lastBackupAtMs = p.getLong(KEY_LAST_BACKUP_MS, 0L),
            lastBackupCount = p.getInt(KEY_LAST_BACKUP_COUNT, 0),
            hasSafFolder = hasSaf,
            canAutoRestore = canUseDirectDownloads() || hasSaf,
        )
    }

    fun scheduleSync() {
        val app = appContext ?: return
        if (!isEnabled(app)) return
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(DEBOUNCE_MS)
            if (dirty) backupNow(app)
        }
    }

    fun flushIfDirty() {
        val app = appContext ?: return
        if (!dirty || !isEnabled(app)) return
        debounceJob?.cancel()
        scope.launch { backupNow(app) }
    }

    /** Saves a persistable SAF folder URI, merges any existing backup inside it, then syncs immediately. */
    suspend fun setSafFolder(context: Context, treeUri: Uri): Int {
        val app = context.applicationContext
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { app.contentResolver.takePersistableUriPermission(treeUri, flags) }
        prefs(app).edit().putString(KEY_SAF_TREE_URI, treeUri.toString()).apply()
        refreshStatus(app)
        val restored = autoRestoreIfPossible(app)
        backupNow(app)
        return restored
    }

    /** Attempts to auto-restore backups from direct `Downloads/Potify` and/or configured SAF folder. */
    suspend fun autoRestoreIfPossible(context: Context): Int = ioLock.withLock {
        val app = context.applicationContext
        var restored = 0
        if (canUseDirectDownloads()) {
            restored += mergeFromDirectDownloads()
        }
        safTreeUri(app)?.let { tree ->
            restored += mergeFromSafTree(app, tree)
        }
        if (restored > 0) {
            prefs(app).edit().putLong(KEY_LAST_RESTORE_MS, System.currentTimeMillis()).apply()
            _status.value = _status.value.copy(lastRestoredCount = restored)
            Log.i(TAG, "Auto-restored $restored listens from backup")
        }
        restored
    }

    /** Restores from a user-selected document URI (`OpenDocument`), returning newly merged listens count (-1 on error). */
    suspend fun restoreFromUri(context: Context, uri: Uri): Int = ioLock.withLock {
        val app = context.applicationContext
        val text = readUriCapped(app, uri) ?: return@withLock -1
        val decoded = ListenHistory.decodeBackupJson(text)
        if (decoded.unsupportedVersion) return@withLock -1
        if (decoded.totalCount == 0) return@withLock 0
        var added = 0
        decoded.accounts.forEach { (acctKey, listens) ->
            added += ListenHistory.mergeAccountSnapshot(acctKey, listens)
        }
        if (added > 0) {
            prefs(app).edit().putLong(KEY_LAST_RESTORE_MS, System.currentTimeMillis()).apply()
            _status.value = _status.value.copy(lastRestoredCount = added)
            if (isEnabled(app)) writeBackupInternal(app)
        }
        added
    }

    /** Writes a fresh deduplicated backup across all available targets, merging readable backups first. */
    suspend fun backupNow(context: Context): Int = ioLock.withLock {
        writeBackupInternal(context.applicationContext)
    }

    private fun writeBackupInternal(app: Context): Int {
        // Critical regression guard: merge any readable backup before writing so a fresh install
        // with 1 listen can NEVER overwrite years of older history.
        if (canUseDirectDownloads()) mergeFromDirectDownloads()
        safTreeUri(app)?.let { tree -> mergeFromSafTree(app, tree) }

        val snapshot = ListenHistory.allAccountsSnapshot()
        val total = snapshot.values.sumOf { it.size }
        if (total == 0) {
            dirty = false
            return 0
        }
        val json = ListenHistory.encodeBackupJson(snapshot)
        var wroteAny = false

        if (canUseDirectDownloads()) {
            wroteAny = writeDirectAtomic(json, expectedCount = total) || wroteAny
        }
        safTreeUri(app)?.let { tree ->
            wroteAny = writeSafTree(app, tree, json) || wroteAny
        }
        if (!canUseDirectDownloads()) {
            wroteAny = writeMediaStoreDownloads(app, json) || wroteAny
        }

        if (wroteAny) {
            dirty = false
            val now = System.currentTimeMillis()
            prefs(app).edit()
                .putLong(KEY_LAST_BACKUP_MS, now)
                .putInt(KEY_LAST_BACKUP_COUNT, total)
                .apply()
            _status.value = _status.value.copy(lastBackupAtMs = now, lastBackupCount = total)
            Log.d(TAG, "Backup written ($total listens)")
            return total
        }
        return -1
    }

    private fun mergeFromDirectDownloads(): Int {
        val dir = directDir()
        if (!dir.isDirectory) return 0
        val candidates = dir.listFiles().orEmpty()
            .filter {
                it.isFile && (
                    it.name.startsWith("potify_listen_history_backup") &&
                        (it.extension.equals("json", true) || it.extension.equals("bak", true))
                    )
            }
            .sortedBy { it.name }
        var added = 0
        for (f in candidates) {
            val text = readFileCapped(f) ?: continue
            val decoded = ListenHistory.decodeBackupJson(text)
            if (decoded.unsupportedVersion) continue
            decoded.accounts.forEach { (acctKey, listens) ->
                added += ListenHistory.mergeAccountSnapshot(acctKey, listens)
            }
        }
        return added
    }

    private fun writeDirectAtomic(json: String, expectedCount: Int): Boolean = runCatching {
        val dir = directDir()
        if (!dir.exists() && !dir.mkdirs()) return false
        val target = File(dir, BACKUP_FILE_NAME)
        val tmp = File(dir, BACKUP_TMP_NAME)
        val bak = File(dir, BACKUP_BAK_NAME)
        // Refuse to overwrite a newer schema backup.
        if (target.isFile) {
            val existingText = readFileCapped(target)
            if (existingText != null) {
                val existingDecoded = ListenHistory.decodeBackupJson(existingText)
                if (existingDecoded.unsupportedVersion) return false
                if (existingDecoded.totalCount > expectedCount) {
                    Log.w(TAG, "Refusing to shrink backup (${existingDecoded.totalCount} > $expectedCount)")
                    return false
                }
            }
        }
        tmp.writeText(json, Charsets.UTF_8)
        val verify = ListenHistory.decodeBackupJson(tmp.readText(Charsets.UTF_8))
        if (!verify.checksumValid || verify.totalCount < expectedCount) {
            tmp.delete()
            return false
        }
        if (target.isFile) {
            runCatching { target.copyTo(bak, overwrite = true) }
        }
        if (!tmp.renameTo(target)) {
            target.writeText(json, Charsets.UTF_8)
            tmp.delete()
        }
        true
    }.onFailure {
        Log.w(TAG, "Direct atomic backup failed: ${it.message}")
    }.getOrDefault(false)

    private fun findDocInTree(app: Context, treeUri: Uri, displayName: String): Uri? = runCatching {
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
        app.contentResolver.query(
            childrenUri,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { c ->
            val idIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            while (c.moveToNext()) {
                if (idIdx >= 0 && nameIdx >= 0 && c.getString(nameIdx) == displayName) {
                    return@runCatching DocumentsContract.buildDocumentUriUsingTree(treeUri, c.getString(idIdx))
                }
            }
        }
        null
    }.getOrNull()

    private fun mergeFromSafTree(app: Context, treeUri: Uri): Int {
        val docUri = findDocInTree(app, treeUri, BACKUP_FILE_NAME) ?: return 0
        val text = readUriCapped(app, docUri) ?: return 0
        val decoded = ListenHistory.decodeBackupJson(text)
        if (decoded.unsupportedVersion) return 0
        var added = 0
        decoded.accounts.forEach { (acctKey, listens) ->
            added += ListenHistory.mergeAccountSnapshot(acctKey, listens)
        }
        return added
    }

    private fun writeSafTree(app: Context, treeUri: Uri, json: String): Boolean = runCatching {
        val existing = findDocInTree(app, treeUri, BACKUP_FILE_NAME)
        if (existing != null) {
            val prevText = readUriCapped(app, existing)
            if (prevText != null && ListenHistory.decodeBackupJson(prevText).unsupportedVersion) return false
        }
        val docUri = existing ?: run {
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            DocumentsContract.createDocument(app.contentResolver, parentUri, "application/json", BACKUP_FILE_NAME)
        } ?: return false
        app.contentResolver.openOutputStream(docUri, "rwt")?.use { out ->
            out.write(json.toByteArray(Charsets.UTF_8))
            out.flush()
        } ?: return false
        true
    }.onFailure {
        Log.w(TAG, "SAF backup failed: ${it.message}")
    }.getOrDefault(false)

    private fun writeMediaStoreDownloads(app: Context, json: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val resolver = app.contentResolver
        val p = prefs(app)
        val bytes = json.toByteArray(Charsets.UTF_8)
        // Reuse the exact saved MediaStore row so we overwrite in place instead of spawning backup (1).json.
        val savedUri = p.getString(KEY_MEDIASTORE_URI, null)?.let { Uri.parse(it) }
        if (savedUri != null) {
            val updated = try {
                resolver.openOutputStream(savedUri, "rwt")?.use { out ->
                    out.write(bytes)
                    out.flush()
                    true
                } ?: false
            } catch (_: FileNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            } catch (e: Exception) {
                Log.w(TAG, "MediaStore update failed: ${e.message}")
                false
            }
            if (updated) return true
            p.edit().remove(KEY_MEDIASTORE_URI).apply()
        }
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, BACKUP_FILE_NAME)
                put(MediaStore.Downloads.MIME_TYPE, "application/json")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$BACKUP_SUBDIR")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
            resolver.openOutputStream(uri, "rwt")?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: run {
                resolver.delete(uri, null, null)
                return false
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            p.edit().putString(KEY_MEDIASTORE_URI, uri.toString()).apply()
            true
        }.onFailure {
            Log.w(TAG, "MediaStore insert failed: ${it.message}")
        }.getOrDefault(false)
    }

    private fun readFileCapped(f: File): String? {
        if (!f.isFile || f.length() > MAX_READ_BYTES) return null
        return runCatching { f.readText(Charsets.UTF_8) }.getOrNull()
    }

    private fun readUriCapped(app: Context, uri: Uri): String? = runCatching {
        app.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(8192)
            val out = ByteArrayOutputStream()
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > MAX_READ_BYTES) return@runCatching null
                out.write(buf, 0, n)
            }
            out.toString(Charsets.UTF_8.name())
        }
    }.getOrNull()

    /** Best-effort initial folder hint pointing document pickers at `Downloads/Potify`. */
    fun downloadsPotifyHintUri(): Uri? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents",
                    "primary:${Environment.DIRECTORY_DOWNLOADS}/$BACKUP_SUBDIR",
                )
            }.getOrNull()
        } else null
}
