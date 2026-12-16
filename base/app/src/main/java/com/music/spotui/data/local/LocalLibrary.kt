package com.music.spotui.data.local

import android.net.Uri
import java.util.UUID

/** Grouped local artist built from device music tracks. */
data class LocalArtist(
    val key: String,
    val name: String,
    val tracks: List<LocalTrack>,
    val albums: List<LocalAlbum>,
    val artUri: Uri,
)

/** Grouped local album built from device music tracks. */
data class LocalAlbum(
    val key: String,
    val name: String,
    val artist: String,
    val tracks: List<LocalTrack>,
    val artUri: Uri,
)

/** A device storage folder containing local audio files. */
data class LocalDeviceFolder(
    val path: String,
    val name: String,
    val tracks: List<LocalTrack>,
    val artUri: Uri,
)

/** A local audiobook (either a single .m4b or a folder/album of chapters). */
data class LocalAudiobook(
    val id: String,
    val title: String,
    val author: String,
    val chapters: List<LocalTrack>,
    val artUri: Uri,
    val totalDurationMs: Long,
)

/**
 * Pure grouping, sorting, and audiobook-collection helpers for Local Files.
 */
object LocalLibrary {
    private val ROOT_BOOK_DIRS = setOf("audiobooks", "audiobook", "books", "download", "downloads", "music", "")

    fun songs(tracks: List<LocalTrack>): List<LocalTrack> = tracks.filterNot { it.isAudiobook }

    fun audiobookTracks(tracks: List<LocalTrack>): List<LocalTrack> = tracks.filter { it.isAudiobook }

    fun folderDisplayName(folder: String): String =
        folder.trimEnd('/').substringAfterLast('/').ifBlank { folder.ifBlank { "/" } }

    fun groupArtists(tracks: List<LocalTrack>, unknownArtist: String, unknownAlbum: String): List<LocalArtist> {
        val grouped = LinkedHashMap<String, MutableList<LocalTrack>>()
        for (t in tracks) {
            val clean = t.artist.trim()
            val key = if (clean.isEmpty()) "__unknown__" else clean.lowercase()
            grouped.getOrPut(key) { ArrayList() }.add(t)
        }
        return grouped.entries.map { (key, list) ->
            val displayName = if (key == "__unknown__") unknownArtist
            else list.groupingBy { it.artist.trim() }.eachCount().maxByOrNull { it.value }?.key ?: unknownArtist
            val sortedTracks = list.sortedWith { a, b -> naturalCompare(a.title, b.title) }
            val albums = groupAlbums(sortedTracks, unknownAlbum, displayName)
            LocalArtist(
                key = key,
                name = displayName,
                tracks = sortedTracks,
                albums = albums,
                artUri = sortedTracks.first().artUri,
            )
        }.sortedWith { a, b ->
            when {
                a.key == "__unknown__" && b.key != "__unknown__" -> 1
                b.key == "__unknown__" && a.key != "__unknown__" -> -1
                else -> naturalCompare(a.name, b.name)
            }
        }
    }

    private val GENERIC_ALBUM_DIRS = setOf("music", "download", "downloads", "")

    fun groupAlbums(tracks: List<LocalTrack>, unknownAlbum: String, unknownArtist: String): List<LocalAlbum> {
        val grouped = LinkedHashMap<String, MutableList<LocalTrack>>()
        for (t in tracks) {
            val cleanAlbum = t.album.trim()
            val folderNorm = t.folder.trim().trimEnd('/').lowercase()
            val key = when {
                cleanAlbum.isNotEmpty() -> "dir:${folderNorm}|alb:${cleanAlbum.lowercase()}"
                folderNorm.isNotEmpty() -> "dir:${folderNorm}|__unknown__"
                else -> "__unknown__"
            }
            grouped.getOrPut(key) { ArrayList() }.add(t)
        }
        return grouped.entries.map { (key, list) ->
            val taggedAlbum = list.firstNotNullOfOrNull { it.album.trim().takeIf(String::isNotEmpty) }
            val folderLabel = list.firstOrNull()?.folder?.let { folderDisplayName(it) }
                ?.takeIf { it.isNotBlank() && it.lowercase() !in GENERIC_ALBUM_DIRS }
            val displayAlbum = when {
                taggedAlbum != null -> taggedAlbum
                key == "__unknown__" -> unknownAlbum
                else -> folderLabel ?: unknownAlbum
            }
            val artistCounts = list.map { it.artist.trim() }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount()
            val displayArtist = artistCounts.maxByOrNull { it.value }?.key ?: unknownArtist
            val sorted = list.sortedWith { a, b ->
                when {
                    a.trackNo > 0 && b.trackNo > 0 && a.trackNo != b.trackNo -> a.trackNo.compareTo(b.trackNo)
                    a.trackNo > 0 && b.trackNo <= 0 -> -1
                    b.trackNo > 0 && a.trackNo <= 0 -> 1
                    else -> {
                        val fileCmp = naturalCompare(a.fileName.ifBlank { a.title }, b.fileName.ifBlank { b.title })
                        if (fileCmp != 0) fileCmp else naturalCompare(a.title, b.title)
                    }
                }
            }
            LocalAlbum(
                key = key,
                name = displayAlbum,
                artist = displayArtist,
                tracks = sorted,
                artUri = sorted.first().artUri,
            )
        }.sortedWith { a, b ->
            when {
                a.key == "__unknown__" && b.key != "__unknown__" -> 1
                b.key == "__unknown__" && a.key != "__unknown__" -> -1
                else -> {
                    val byName = naturalCompare(a.name, b.name)
                    if (byName != 0) byName else naturalCompare(a.key, b.key)
                }
            }
        }
    }

    fun groupFolders(tracks: List<LocalTrack>): List<LocalDeviceFolder> {
        return tracks.groupBy { it.folder }.entries.map { (path, list) ->
            val sorted = list.sortedWith { a, b ->
                val ka = a.fileName.ifBlank { a.title }
                val kb = b.fileName.ifBlank { b.title }
                naturalCompare(ka, kb)
            }
            LocalDeviceFolder(
                path = path,
                name = folderDisplayName(path),
                tracks = sorted,
                artUri = sorted.first().artUri,
            )
        }.sortedWith { a, b ->
            val byName = naturalCompare(a.name, b.name)
            if (byName != 0) byName else naturalCompare(a.path, b.path)
        }
    }

    fun groupAudiobooks(tracks: List<LocalTrack>, unknownAuthor: String): List<LocalAudiobook> {
        val booksOnly = audiobookTracks(tracks)
        if (booksOnly.isEmpty()) return emptyList()

        // Precompute per-folder distinct albums and .m4b counts so multi-book root directories keep
        // separate standalone .m4b books apart while multi-chapter subfolders merge cleanly.
        val byFolder = booksOnly.groupBy { it.folder.lowercase() }
        val distinctAlbumsPerFolder = byFolder.mapValues { (_, list) ->
            list.mapNotNull { meaningfulAlbum(it) }.map { it.lowercase() }.toSet().size
        }
        val m4bByFolderAndAlbum = booksOnly
            .filter { it.fileName.endsWith(".m4b", ignoreCase = true) }
            .groupingBy { "${it.folder.lowercase()}|${meaningfulAlbum(it)?.lowercase().orEmpty()}" }
            .eachCount()

        val grouped = LinkedHashMap<String, MutableList<LocalTrack>>()
        val titles = HashMap<String, String>()

        for (t in booksOnly) {
            val folderLower = t.folder.lowercase()
            val cleanAlbum = meaningfulAlbum(t)
            val isM4b = t.fileName.endsWith(".m4b", ignoreCase = true)
            val m4bKey = "$folderLower|${cleanAlbum?.lowercase().orEmpty()}"
            val standaloneM4b = isM4b && (cleanAlbum == null || (m4bByFolderAndAlbum[m4bKey] ?: 0) <= 1)
            val rootDir = isRootBookDir(t.folder)
            val multiAlbumSubdir = (distinctAlbumsPerFolder[folderLower] ?: 0) > 1

            val groupKey: String
            val title: String
            when {
                standaloneM4b -> {
                    groupKey = "file:${t.uri}"
                    title = t.title.ifBlank { cleanAlbum ?: t.fileName.substringBeforeLast('.').ifBlank { folderDisplayName(t.folder) } }
                }
                !rootDir && !multiAlbumSubdir -> {
                    groupKey = "dir:$folderLower"
                    title = cleanAlbum ?: folderDisplayName(t.folder).ifBlank { t.title }
                }
                !rootDir -> {
                    groupKey = "dir:$folderLower|album:${cleanAlbum?.lowercase().orEmpty()}"
                    title = cleanAlbum ?: folderDisplayName(t.folder).ifBlank { t.title }
                }
                cleanAlbum != null -> {
                    groupKey = "root:$folderLower|album:${cleanAlbum.lowercase()}"
                    title = cleanAlbum
                }
                else -> {
                    groupKey = "file:${t.uri}"
                    title = t.title.ifBlank { t.fileName.substringBeforeLast('.') }
                }
            }
            grouped.getOrPut(groupKey) { ArrayList() }.add(t)
            titles.putIfAbsent(groupKey, title)
        }

        return grouped.entries.map { (groupKey, list) ->
            val chapters = list.sortedWith { a, b ->
                when {
                    a.trackNo > 0 && b.trackNo > 0 && a.trackNo != b.trackNo -> a.trackNo.compareTo(b.trackNo)
                    a.trackNo > 0 && b.trackNo <= 0 -> -1
                    b.trackNo > 0 && a.trackNo <= 0 -> 1
                    else -> naturalCompare(a.fileName.ifBlank { a.title }, b.fileName.ifBlank { b.title })
                }
            }
            val authorCounts = chapters.map { it.artist.trim() }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount()
            val author = authorCounts.maxByOrNull { it.value }?.key ?: unknownAuthor
            val bookId = "book:" + UUID.nameUUIDFromBytes(groupKey.toByteArray()).toString()
            LocalAudiobook(
                id = bookId,
                title = titles[groupKey] ?: chapters.first().title,
                author = author,
                chapters = chapters,
                artUri = chapters.first().artUri,
                totalDurationMs = chapters.sumOf { it.durationMs.coerceAtLeast(0L) },
            )
        }.sortedWith { a, b -> naturalCompare(a.title, b.title) }
    }

    private fun isRootBookDir(folder: String): Boolean {
        val parts = folder.trim('/').split('/').filter { it.isNotBlank() }
        if (parts.isEmpty()) return true
        return parts.size == 1 && parts[0].lowercase() in ROOT_BOOK_DIRS
    }

    private fun meaningfulAlbum(t: LocalTrack): String? {
        val clean = t.album.trim()
        if (clean.isEmpty()) return null
        val lower = clean.lowercase()
        val dirName = t.folder.trim('/').substringAfterLast('/').lowercase()
        if (lower in ROOT_BOOK_DIRS && lower == dirName) return null
        return clean
    }

    /** Natural case-insensitive comparison so "Chapter 2" precedes "Chapter 10". */
    fun naturalCompare(a: String, b: String): Int {
        var ia = 0
        var ib = 0
        while (ia < a.length && ib < b.length) {
            val ca = a[ia]
            val cb = b[ib]
            if (ca.isDigit() && cb.isDigit()) {
                val sa = ia
                while (ia < a.length && a[ia].isDigit()) ia++
                val sb = ib
                while (ib < b.length && b[ib].isDigit()) ib++
                val na = a.substring(sa, ia).trimStart('0')
                val nb = b.substring(sb, ib).trimStart('0')
                if (na.length != nb.length) return na.length.compareTo(nb.length)
                val numCmp = na.compareTo(nb)
                if (numCmp != 0) return numCmp
                // Equal numeric value: shorter leading-zero string first, e.g. "2" before "02"
                val rawLenCmp = (ia - sa).compareTo(ib - sb)
                if (rawLenCmp != 0) return rawLenCmp
            } else {
                val cmp = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (cmp != 0) return cmp
                ia++
                ib++
            }
        }
        return a.length.compareTo(b.length)
    }
}
