package com.music.spotui.data.local

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.music.spotui.data.entity.ArtistsModel
import com.music.spotui.data.entity.LibraryEntry
import java.text.Collator

/**
 * How "Your Library" is sorted, with an independent persisted sort order per [LibraryChip]
 * (plus a dedicated key for Liked Songs via [LIKED_SONGS_SORT_KEY]).
 * Custom drag order is kept on the phone, one list per level (the root, or a folder's uri).
 * Pinned entries always stay on top.
 */
object LibraryOrder {
    enum class Sort { CUSTOM, RECENTS, RECENTLY_ADDED, RECENTLY_UPDATED, ALPHABETICAL, CREATOR }

    const val ROOT = "root"
    const val LIKED_SONGS_SORT_KEY = "LIKED_SONGS"
    private const val PREFS = "library_order"
    private const val LEGACY_KEY_SORT = "sort"
    private const val CHIP_KEY_PREFIX = "sort:"
    private const val SEP = "\u001F"

    private val chipSorts = mutableStateMapOf<LibraryChip, Sort>()

    /** Root / unfiltered sort (kept for existing folder callers). */
    val sort: Sort
        get() = sortFor(LibraryChip.ALL)

    /** Bumped on every change, so screens re-arrange. */
    var version by mutableStateOf(0)
        private set
    private var context: Context? = null

    fun defaultSort(chip: LibraryChip): Sort = when (chip) {
        LibraryChip.PODCASTS, LibraryChip.AUDIOBOOKS -> Sort.RECENTS
        LibraryChip.ARTISTS, LibraryChip.ALBUMS -> Sort.ALPHABETICAL
        LibraryChip.ALL, LibraryChip.PLAYLISTS, LibraryChip.BY_ME, LibraryChip.SONGS, LibraryChip.RADIO -> Sort.CUSTOM
    }

    fun availableSorts(chip: LibraryChip): List<Sort> = when (chip) {
        LibraryChip.AUDIOBOOKS -> listOf(Sort.RECENTS, Sort.RECENTLY_ADDED, Sort.RECENTLY_UPDATED, Sort.ALPHABETICAL, Sort.CREATOR)
        LibraryChip.RADIO -> listOf(Sort.CUSTOM, Sort.RECENTS, Sort.RECENTLY_ADDED, Sort.RECENTLY_UPDATED, Sort.ALPHABETICAL)
        else -> Sort.entries
    }

    fun init(c: Context) {
        context = c.applicationContext
        val p = prefs()
        val legacySort = p?.getString(LEGACY_KEY_SORT, null)?.let(::parseSort)
        chipSorts.clear()
        for (chip in LibraryChip.entries) {
            val savedChip = p?.getString(CHIP_KEY_PREFIX + chip.name, null)?.let(::parseSort)
            val resolved = when {
                savedChip != null -> savedChip
                legacySort != null && legacySort in availableSorts(chip) -> legacySort
                else -> defaultSort(chip)
            }
            chipSorts[chip] = resolved
        }
        version++
    }

    private fun parseSort(raw: String): Sort? =
        runCatching { Sort.valueOf(raw) }.getOrNull()

    private fun prefs() = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun sortFor(chip: LibraryChip): Sort {
        chipSorts[chip]?.let { return it }
        val p = prefs()
        val savedChip = p?.getString(CHIP_KEY_PREFIX + chip.name, null)?.let(::parseSort)
        val legacySort = p?.getString(LEGACY_KEY_SORT, null)?.let(::parseSort)
        val resolved = when {
            savedChip != null -> savedChip
            legacySort != null && legacySort in availableSorts(chip) -> legacySort
            else -> defaultSort(chip)
        }
        chipSorts[chip] = resolved
        return resolved
    }

    /** Independent saved sort order for Liked Songs view. */
    fun sortForLikedSongs(): Sort {
        val raw = prefs()?.getString(CHIP_KEY_PREFIX + LIKED_SONGS_SORT_KEY, null)
        return raw?.let(::parseSort) ?: Sort.RECENTLY_ADDED
    }

    fun chooseLikedSongs(s: Sort) {
        prefs()?.edit()?.putString(CHIP_KEY_PREFIX + LIKED_SONGS_SORT_KEY, s.name)?.apply()
        version++
    }

    fun choose(s: Sort) = choose(LibraryChip.ALL, s)

    fun choose(chip: LibraryChip, s: Sort) {
        val allowed = availableSorts(chip)
        val effective = if (s in allowed) s else defaultSort(chip)
        chipSorts[chip] = effective
        prefs()?.edit()?.putString(CHIP_KEY_PREFIX + chip.name, effective.name)?.apply()
        version++
    }

    fun custom(level: String): List<String> =
        prefs()?.getString("order:$level", null)?.split(SEP)?.filter { it.isNotEmpty() } ?: emptyList()

    /** The user moved something: [keys] is the level's new order, and the root sort becomes custom. */
    fun saveCustom(level: String, keys: List<String>) {
        prefs()?.edit()?.putString("order:$level", keys.joinToString(SEP))?.apply()
        if (sortFor(LibraryChip.ALL) != Sort.CUSTOM) choose(LibraryChip.ALL, Sort.CUSTOM) else version++
    }

    /** Back to default order, everywhere. */
    fun reset() {
        val p = prefs() ?: return
        p.edit().apply { p.all.keys.filter { it.startsWith("order:") }.forEach { remove(it) } }.apply()
        choose(LibraryChip.ALL, Sort.CUSTOM)
    }

    fun key(e: LibraryEntry): String = e.folderUri.ifBlank { e.spotifyId }

    /** Who made it: the owner of a playlist, the artists/author of an album or book; folders have none. */
    fun creator(e: LibraryEntry): String = when {
        e.isFolder -> ""
        !e.isPlaylist -> e.artists.ifBlank { e.subtitle.substringAfter(" • ", "") }
        else -> e.subtitle.substringAfter(" • ", "")
    }

    fun arrange(
        entries: List<LibraryEntry>,
        sort: Sort,
        saved: List<String>,
        pinned: Int,
        recentsByKey: Map<String, Long> = emptyMap(),
        updatedByKey: Map<String, Long> = emptyMap(),
    ): List<LibraryEntry> {
        val head = entries.take(pinned)
        val rest = entries.drop(pinned)
        val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
        val sorted = when (sort) {
            Sort.CUSTOM -> {
                if (saved.isEmpty()) rest
                else {
                    val at = saved.withIndex().associate { it.value to it.index }
                    rest.withIndex().sortedWith(compareBy({ at[key(it.value)] ?: -1 }, { it.index })).map { it.value }
                }
            }
            Sort.RECENTS -> {
                if (recentsByKey.isEmpty()) rest
                else rest.withIndex().sortedWith(
                    compareBy<IndexedValue<LibraryEntry>> { (recentsByKey[key(it.value)] ?: 0L) <= 0L }
                        .thenByDescending { recentsByKey[key(it.value)] ?: 0L }
                        .thenBy { it.index },
                ).map { it.value }
            }
            Sort.RECENTLY_ADDED -> rest.withIndex().sortedWith(
                compareBy<IndexedValue<LibraryEntry>> { it.value.addedAt.isBlank() }
                    .thenByDescending { it.value.addedAt }
                    .thenBy { it.index },
            ).map { it.value }
            Sort.RECENTLY_UPDATED -> rest.withIndex().sortedWith(
                compareBy<IndexedValue<LibraryEntry>> {
                    (updatedByKey[key(it.value)] ?: 0L) <= 0L && it.value.addedAt.isBlank()
                }
                    .thenByDescending { updatedByKey[key(it.value)] ?: 0L }
                    .thenByDescending { it.value.addedAt }
                    .thenBy { it.index },
            ).map { it.value }
            Sort.ALPHABETICAL -> rest.sortedWith { a, b -> collator.compare(a.name, b.name) }
            Sort.CREATOR -> rest.sortedWith(
                compareBy<LibraryEntry> { !it.isFolder }
                    .then { a, b -> collator.compare(creator(a), creator(b)) }
                    .then { a, b -> collator.compare(a.name, b.name) },
            )
        }
        return head + sorted.sortedBy { !it.pinned }
    }

    fun arrangeArtists(artists: List<ArtistsModel>, sort: Sort): List<ArtistsModel> = when (sort) {
        Sort.ALPHABETICAL, Sort.CREATOR -> {
            val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
            artists.sortedWith { a, b -> collator.compare(a.name, b.name) }
        }
        Sort.RECENTLY_ADDED, Sort.RECENTLY_UPDATED ->
            artists.sortedWith(compareBy<ArtistsModel> { it.addedAt.isBlank() }.thenByDescending { it.addedAt })
        else -> artists
    }
}
