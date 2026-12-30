package com.music.spotui.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.integration.compose.placeholder
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.tone
import java.io.File
import java.text.Collator

internal val CollectionUnfoldIn = expandVertically(tween(280, easing = FastOutSlowInEasing)) +
    fadeIn(tween(220, delayMillis = 60))

internal val CollectionFoldOut = shrinkVertically(tween(220)) +
    fadeOut(tween(120))

/**
 * Swipe-down pull connection at the top of a local collection (Cached / Downloads)
 * that reveals the in-list search field, matching playlist and Liked Songs pages.
 */
internal class CollectionExtrasReveal : NestedScrollConnection {
    var enabled = false
    var onReveal: () -> Unit = {}
    private var swallowing = false

    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
        if (enabled && !swallowing) {
            swallowing = true
            onReveal()
        }
        return if (swallowing) available else Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (!swallowing) return Velocity.Zero
        swallowing = false
        return available
    }
}

/** Stepped 2-box album collection stack behind the front cover art (grid & list views). */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun AlbumStackArt(
    model: Any?,
    fallbackRes: Int,
    modifier: Modifier = Modifier,
    coverCorner: androidx.compose.ui.unit.Dp = 6.dp,
    backStep: androidx.compose.ui.unit.Dp = 4.dp,
) {
    val stackShape = RoundedCornerShape(topStart = coverCorner, topEnd = coverCorner)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        Box(
            Modifier
                .fillMaxWidth(0.76f)
                .height(backStep)
                .clip(stackShape)
                .background(AppText.copy(alpha = 0.14f)),
        )
        Box(
            Modifier
                .fillMaxWidth(0.88f)
                .height(backStep)
                .clip(stackShape)
                .background(AppText.copy(alpha = 0.24f)),
        )
        GlideImage(
            model = model,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            loading = placeholder(R.drawable.placeholder),
            failure = placeholder(fallbackRes),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(coverCorner)),
        )
    }
}

private val collectionCollator = ThreadLocal.withInitial {
    Collator.getInstance().apply { strength = Collator.PRIMARY }
}

internal fun compareCollectionText(a: String, b: String): Int =
    (collectionCollator.get() ?: Collator.getInstance()).compare(a, b)

internal enum class CollectionTab(val labelRes: Int) {
    SONGS(R.string.collection_tab_songs),
    ARTISTS(R.string.collection_tab_artists),
    ALBUMS(R.string.collection_tab_albums),
}

internal enum class CollectionSort(val label: Int) {
    ADDED(R.string.track_sort_added),
    TITLE(R.string.track_sort_title),
    ARTIST(R.string.track_sort_artist),
    SIZE(R.string.track_sort_size),
    SONG_COUNT(R.string.track_sort_song_count),
}

internal data class CollectionSortOrder(
    val sort: CollectionSort = CollectionSort.ADDED,
    val reversed: Boolean = false,
) {
    val isDefault get() = sort == CollectionSort.ADDED && !reversed
}

internal data class CollectionGroupItem(
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: String = "",
    val coverUrl: String = "",
    val localCoverPath: String? = null,
    val bytes: Long = 0L,
    val addedAt: Long = 0L,
)

internal data class CollectionGroup(
    val key: String,
    val name: String,
    val subtitle: String,
    val coverUrl: String,
    val localCoverPath: String?,
    val songCount: Int,
    val totalBytes: Long,
    val latestAt: Long,
    val trackIds: List<String>,
)

internal fun primaryArtistName(raw: String): String =
    raw.substringBefore(',').trim()

internal fun groupCollectionByArtist(
    items: List<CollectionGroupItem>,
    order: CollectionSortOrder,
    unknownLabel: String = "Unknown artist",
): List<CollectionGroup> {
    val grouped = LinkedHashMap<String, MutableList<CollectionGroupItem>>()
    for (item in items) {
        val name = primaryArtistName(item.artist).ifBlank { unknownLabel }
        val key = "artist:${name.lowercase()}"
        grouped.getOrPut(key) { ArrayList() }.add(item)
    }
    val list = grouped.map { (key, rows) ->
        val newest = rows.maxByOrNull { it.addedAt } ?: rows.first()
        val displayName = primaryArtistName(newest.artist).ifBlank { unknownLabel }
        CollectionGroup(
            key = key,
            name = displayName,
            subtitle = "",
            coverUrl = rows.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl.orEmpty(),
            localCoverPath = rows.firstOrNull { !it.localCoverPath.isNullOrBlank() }?.localCoverPath,
            songCount = rows.size,
            totalBytes = rows.sumOf { it.bytes },
            latestAt = rows.maxOf { it.addedAt },
            trackIds = rows.map { it.trackId },
        )
    }
    return sortCollectionGroups(list, order)
}

internal fun groupCollectionByAlbum(
    items: List<CollectionGroupItem>,
    order: CollectionSortOrder,
    unknownLabel: String = "Unknown album",
): List<CollectionGroup> {
    val grouped = LinkedHashMap<String, MutableList<CollectionGroupItem>>()
    for (item in items) {
        val albumName = item.album.trim().ifBlank { item.title.trim().ifBlank { unknownLabel } }
        val artistName = primaryArtistName(item.artist)
        val key = if (item.albumId.isNotBlank()) "album:${item.albumId}"
        else "album:${albumName.lowercase()}|${artistName.lowercase()}"
        grouped.getOrPut(key) { ArrayList() }.add(item)
    }
    val list = grouped.map { (key, rows) ->
        val newest = rows.maxByOrNull { it.addedAt } ?: rows.first()
        val albumName = newest.album.trim().ifBlank { newest.title.trim().ifBlank { unknownLabel } }
        val artistName = primaryArtistName(newest.artist)
        CollectionGroup(
            key = key,
            name = albumName,
            subtitle = artistName,
            coverUrl = rows.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl.orEmpty(),
            localCoverPath = rows.firstOrNull { !it.localCoverPath.isNullOrBlank() }?.localCoverPath,
            songCount = rows.size,
            totalBytes = rows.sumOf { it.bytes },
            latestAt = rows.maxOf { it.addedAt },
            trackIds = rows.map { it.trackId },
        )
    }
    return sortCollectionGroups(list, order)
}

internal fun sortCollectionGroups(
    groups: List<CollectionGroup>,
    order: CollectionSortOrder,
): List<CollectionGroup> {
    val sorted = when (order.sort) {
        CollectionSort.ADDED -> groups.sortedByDescending { it.latestAt }
        CollectionSort.TITLE -> groups.sortedWith { a, b -> compareCollectionText(a.name, b.name) }
        CollectionSort.ARTIST -> groups.sortedWith { a, b ->
            compareCollectionText(a.subtitle.ifBlank { a.name }, b.subtitle.ifBlank { b.name })
                .takeIf { it != 0 } ?: compareCollectionText(a.name, b.name)
        }
        CollectionSort.SIZE -> groups.sortedByDescending { it.totalBytes }
        CollectionSort.SONG_COUNT -> groups.sortedWith(
            compareByDescending<CollectionGroup> { it.songCount }
                .thenComparator { a, b -> compareCollectionText(a.name, b.name) },
        )
    }
    return if (order.reversed) sorted.asReversed() else sorted
}

/** Sliding capsule tabs ("Songs | Artists | Albums") matching Extensions' Store | Installed toggle. */
@Composable
internal fun CollectionSectionTabs(
    selected: CollectionTab,
    onSelect: (CollectionTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    SlidingSegmentedTabs(
        selectedIndex = selected.ordinal,
        count = CollectionTab.entries.size,
        onSelect = { onSelect(CollectionTab.entries[it]) },
        containerColor = tone(0xFF1E1E1E),
        indicatorColor = AppAccent,
        innerPadding = 2.dp,
        equalWidth = true,
        modifier = modifier.fillMaxWidth().height(44.dp),
    ) { idx, isSelected ->
        val tab = CollectionTab.entries[idx]
        val fg = animatedTint(
            if (isSelected) Color.Black else AppText.copy(alpha = 0.9f),
            durationMs = 180,
            label = "colTabFg",
        )
        Text(
            text = stringResource(tab.labelRes),
            color = fg,
            fontSize = 14.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = androidx.compose.ui.text.TextStyle(
                fontFamily = com.music.spotui.ui.theme.AppSans,
                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
            ),
            modifier = Modifier.padding(vertical = 9.dp),
        )
    }
}

/**
 * Persists Grid/List layout and active tab per local collection screen (Downloads / Cached)
 * so the user's chosen view stays locked across back navigation and restarts.
 */
internal object CollectionViewPrefs {
    private const val PREFS = "collection_view_prefs"

    fun isGrid(context: android.content.Context, key: String): Boolean =
        context.getSharedPreferences(PREFS, 0).getBoolean("${key}_grid", false)

    fun setGrid(context: android.content.Context, key: String, grid: Boolean) {
        context.getSharedPreferences(PREFS, 0).edit().putBoolean("${key}_grid", grid).apply()
    }

    fun tab(context: android.content.Context, key: String): CollectionTab {
        val name = context.getSharedPreferences(PREFS, 0).getString("${key}_tab", null)
        return CollectionTab.entries.firstOrNull { it.name == name } ?: CollectionTab.SONGS
    }

    fun setTab(context: android.content.Context, key: String, tab: CollectionTab) {
        context.getSharedPreferences(PREFS, 0).edit().putString("${key}_tab", tab.name).apply()
    }
}

/**
 * Pure fade reveal + toggle button for Grid/List view using Library's exact icons
 * (`ic_view_grid` / `ic_view_list`), sized optically to match Sort (`22.dp`).
 */
@Composable
internal fun CollectionViewModeToggle(
    visible: Boolean,
    gridView: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    val alpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (reduce) androidx.compose.animation.core.snap()
        else tween(if (visible) 180 else 140, easing = FastOutSlowInEasing),
        label = "colViewToggleAlpha",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(MinTouch)
            .graphicsLayer { this.alpha = alpha }
            .then(if (visible) Modifier.pressable(0.92f, onClick = onToggle) else Modifier),
    ) {
        androidx.compose.animation.Crossfade(
            targetState = gridView,
            animationSpec = if (reduce) androidx.compose.animation.core.snap()
            else tween(160, easing = FastOutSlowInEasing),
            label = "colViewIconFade",
        ) { isGrid ->
            Icon(
                painter = painterResource(if (isGrid) R.drawable.ic_view_list else R.drawable.ic_view_grid),
                contentDescription = stringResource(if (isGrid) R.string.list_view else R.string.grid_view),
                tint = AppText.copy(alpha = 0.85f),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
internal fun LazyListScope.collectionGroupItems(
    groups: List<CollectionGroup>,
    circular: Boolean,
    gridView: Boolean,
    fallbackRes: Int,
    avatarUrls: Map<String, String> = emptyMap(),
    onClick: (CollectionGroup) -> Unit,
) {
    if (gridView) {
        val rows = groups.chunked(2)
        items(count = rows.size, key = { "grp-row:${rows[it].joinToString("|") { g -> g.key }}" }) { rowIdx ->
            val pair = rows[rowIdx]
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = animatedFilterRow().fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                pair.forEach { g ->
                    val shape = if (circular) CircleShape else RoundedCornerShape(6.dp)
                    val avatarUrl = if (circular) avatarUrls[g.name.trim().lowercase()]?.takeIf { it.isNotBlank() } else null
                    val model: Any? = if (circular) avatarUrl else (g.localCoverPath?.let(::File)?.takeIf { it.isFile } ?: g.coverUrl)
                    Column(
                        horizontalAlignment = if (circular) Alignment.CenterHorizontally else Alignment.Start,
                        modifier = Modifier.weight(1f).pressable(0.96f) { onClick(g) },
                    ) {
                        if (circular && avatarUrl == null) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(CircleShape).background(tone(0xFF282828)),
                            ) {
                                Icon(
                                    androidx.compose.material.icons.Icons.Outlined.Person,
                                    contentDescription = null,
                                    tint = AppMuted,
                                    modifier = Modifier.size(44.dp),
                                )
                            }
                        } else if (!circular) {
                            AlbumStackArt(
                                model = model,
                                fallbackRes = fallbackRes,
                                modifier = Modifier.fillMaxWidth(),
                                coverCorner = 6.dp,
                                backStep = 5.dp,
                            )
                        } else {
                            GlideImage(
                                model = model,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                loading = placeholder(R.drawable.placeholder),
                                failure = placeholder(fallbackRes),
                                modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(shape),
                            )
                        }
                        Text(
                            g.name,
                            color = AppText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = if (circular) TextAlign.Center else TextAlign.Start,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        val countLabel = pluralStringResource(R.plurals.local_files_count, g.songCount, g.songCount)
                        val meta = if (g.subtitle.isNotBlank()) "${g.subtitle} · $countLabel" else countLabel
                        Text(
                            meta,
                            color = AppMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = if (circular) TextAlign.Center else TextAlign.Start,
                        )
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    } else {
        items(count = groups.size, key = { groups[it].key }) { idx ->
            val g = groups[idx]
            val shape = if (circular) CircleShape else RoundedCornerShape(4.dp)
            val avatarUrl = if (circular) avatarUrls[g.name.trim().lowercase()]?.takeIf { it.isNotBlank() } else null
            val model: Any? = if (circular) avatarUrl else (g.localCoverPath?.let(::File)?.takeIf { it.isFile } ?: g.coverUrl)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = animatedFilterRow()
                    .fillMaxWidth()
                    .pressable(0.97f) { onClick(g) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                if (circular && avatarUrl == null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(52.dp).clip(CircleShape).background(tone(0xFF282828)),
                    ) {
                        Icon(
                            androidx.compose.material.icons.Icons.Outlined.Person,
                            contentDescription = null,
                            tint = AppMuted,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                } else if (!circular) {
                    AlbumStackArt(
                        model = model,
                        fallbackRes = fallbackRes,
                        modifier = Modifier.size(52.dp),
                        coverCorner = 4.dp,
                        backStep = 3.dp,
                    )
                } else {
                    GlideImage(
                        model = model,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        loading = placeholder(R.drawable.placeholder),
                        failure = placeholder(fallbackRes),
                        modifier = Modifier.size(52.dp).clip(shape),
                    )
                }
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(
                        g.name,
                        color = AppText,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val countLabel = pluralStringResource(R.plurals.local_files_count, g.songCount, g.songCount)
                    val meta = if (g.subtitle.isNotBlank()) "${g.subtitle} · $countLabel" else countLabel
                    Text(
                        meta,
                        color = AppMuted,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun CollectionSortButton(
    order: CollectionSortOrder,
    onOrder: (CollectionSortOrder) -> Unit,
    showSongCount: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val options = remember(showSongCount) {
        if (showSongCount) CollectionSort.entries else CollectionSort.entries.filter { it != CollectionSort.SONG_COUNT }
    }
    Box(modifier) {
        Icon(
            painter = painterResource(R.drawable.ic_playlist_sort),
            contentDescription = stringResource(R.string.filter_and_sort_sort_section_title),
            tint = if (order.isDefault) AppText.copy(alpha = 0.8f) else AppAccent,
            modifier = Modifier
                .size(MinTouch)
                .pressable(0.9f) { open = true }
                .wrapContentSize()
                .size(22.dp),
        )
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = tone(0xFF1F1F1F),
        ) {
            Text(
                stringResource(R.string.filter_and_sort_sort_section_title),
                color = AppMuted,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
            options.forEach { option ->
                val selected = option == order.sort
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(option.label),
                            color = if (selected) AppAccent else AppText,
                        )
                    },
                    trailingIcon = if (selected) {
                        {
                            Icon(
                                if (order.reversed) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                                contentDescription = null,
                                tint = AppAccent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } else null,
                    onClick = {
                        open = false
                        onOrder(
                            if (selected) order.copy(reversed = !order.reversed)
                            else CollectionSortOrder(option),
                        )
                    },
                )
            }
        }
    }
}
