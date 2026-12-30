package com.music.spotui.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import app.myspoti.api.MediaCard
import app.myspoti.api.MediaKind
import app.myspoti.api.best
import app.myspoti.engine.R
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.integration.compose.placeholder
import com.music.spotui.data.api.CategoryBrowsePage
import com.music.spotui.data.api.CategoryShelf
import com.music.spotui.data.api.Response
import com.music.spotui.data.entity.LibraryEntry
import com.music.spotui.di.Palette
import com.music.spotui.ui.components.Loader
import com.music.spotui.ui.components.ShareTarget
import com.music.spotui.ui.components.Snackbar
import com.music.spotui.ui.components.SpotifyCode
import com.music.spotui.ui.components.pressable
import com.music.spotui.ui.components.spotifyImageUrl
import com.music.spotui.ui.navigation.albumRoute
import com.music.spotui.ui.navigation.artistRoute
import com.music.spotui.ui.navigation.categoryRoute
import com.music.spotui.ui.navigation.episodeRoute
import com.music.spotui.ui.navigation.playlistRoute
import com.music.spotui.ui.navigation.showRoute
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.PageFill
import com.music.spotui.ui.viewmodel.CategoryViewModel

private val GENRE_TILE_COLORS = listOf(
    Color(0xFF148A08),
    Color(0xFF8D67AB),
    Color(0xFFDC148C),
    Color(0xFF006450),
    Color(0xFFE8115B),
    Color(0xFF503750),
)

@Composable
fun CategoryScreen(navController: NavController, genre: String, title: String) {
    val viewModel: CategoryViewModel = viewModel()
    LaunchedEffect(genre) { viewModel.load(genre) }
    val state by viewModel.browsePage.collectAsState()
    val context = LocalContext.current
    val pageData = (state as? Response.Success)?.data
    val displayTitle = pageData?.title?.takeIf { it.isNotBlank() } ?: title

    val heroCover = remember(pageData) {
        pageData?.shelves
            ?.asSequence()
            ?.flatMap { it.items.asSequence() }
            ?.mapNotNull { spotifyImageUrl(it.images.best(300)?.url) }
            ?.firstOrNull()
            ?: pageData?.fallbackEntries?.firstOrNull()?.coverUri
    }.orEmpty()

    val headerTint by produceState(initialValue = Color(0xFF4B1D4A), heroCover) {
        if (heroCover.isNotBlank()) {
            Palette.firstColor(context, heroCover).let { c -> value = c }
        }
    }

    Box(Modifier.fillMaxSize().background(PageFill)) {
        when (state) {
            is Response.Loading -> {
                Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    CategoryTopBar(
                        title = displayTitle,
                        showTitle = true,
                        shareUri = null,
                        shareCover = "",
                        onBack = { navController.popBackStack() },
                    )
                    Loader()
                }
            }
            is Response.Success -> {
                val data = (state as Response.Success<CategoryBrowsePage>).data
                if (data.shelves.isNotEmpty()) {
                    CategoryShelvesFeed(
                        data = data,
                        title = displayTitle,
                        headerTint = headerTint,
                        navController = navController,
                    )
                } else {
                    Column(Modifier.fillMaxSize().statusBarsPadding()) {
                        CategoryTopBar(
                            title = displayTitle,
                            showTitle = true,
                            shareUri = data.uri,
                            shareCover = heroCover,
                            onBack = { navController.popBackStack() },
                        )
                        CategoryGrid(data.fallbackEntries, navController)
                    }
                }
            }
            else -> {
                Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    CategoryTopBar(
                        title = displayTitle,
                        showTitle = true,
                        shareUri = null,
                        shareCover = "",
                        onBack = { navController.popBackStack() },
                    )
                    Box(Modifier.padding(20.dp, 60.dp)) {
                        Snackbar(showMessage = stringResource(R.string.couldnt_load, displayTitle))
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryTopBar(
    title: String,
    showTitle: Boolean,
    shareUri: String?,
    shareCover: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(56.dp)
            .padding(horizontal = 4.dp),
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.accessibility_navigate_back),
                tint = AppText,
            )
        }
        Text(
            text = title,
            fontWeight = FontWeight.Bold,
            color = AppText,
            fontSize = 19.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp)
                .alpha(if (showTitle) 1f else 0f),
        )
        if (!shareUri.isNullOrBlank()) {
            IconButton(onClick = { SpotifyCode.show(ShareTarget(shareUri, title, coverUri = shareCover)) }) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = stringResource(R.string.action_share_label),
                    tint = AppText,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun CategoryShelvesFeed(
    data: CategoryBrowsePage,
    title: String,
    headerTint: Color,
    navController: NavController,
) {
    val listState = rememberLazyListState()
    val scrolledPastHeader by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 140 }
    }
    val heroCover = remember(data) {
        data.shelves
            .asSequence()
            .flatMap { it.items.asSequence() }
            .mapNotNull { spotifyImageUrl(it.images.best(300)?.url) }
            .firstOrNull()
            .orEmpty()
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = com.music.spotui.ui.components.bottomBarsSpace() + 16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(headerTint.copy(alpha = 0.7f), PageFill)))
                        .statusBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, top = 60.dp, bottom = 14.dp),
                ) {
                    Text(
                        text = title,
                        color = AppText,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            items(data.shelves.size, key = { idx -> "${idx}_${data.shelves[idx].title}" }) { idx ->
                val shelf = data.shelves[idx]
                CategoryShelfSection(shelf = shelf, navController = navController)
            }
        }

        CategoryTopBar(
            title = title,
            showTitle = scrolledPastHeader,
            shareUri = data.uri,
            shareCover = heroCover,
            onBack = { navController.popBackStack() },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .background(if (scrolledPastHeader) PageFill.copy(alpha = 0.96f) else Color.Transparent),
        )
    }
}

@Composable
private fun CategoryShelfSection(shelf: CategoryShelf, navController: NavController) {
    val allGenres = shelf.items.isNotEmpty() && shelf.items.all { it.kind == MediaKind.GENRE }
    val singleHighlight = shelf.items.size == 1 && shelf.title.isNotBlank() && shelf.items[0].kind != MediaKind.ARTIST && shelf.items[0].kind != MediaKind.GENRE

    Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
        if (shelf.title.isNotBlank()) {
            Text(
                text = shelf.title,
                color = AppText,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
            )
        }
        when {
            allGenres -> CategoryGenreSubGrid(shelf.items, navController)
            singleHighlight -> CategorySpotlightRow(shelf.items[0], navController)
            else -> {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(shelf.items, key = { it.uri }) { card ->
                        CategoryShelfCard(card) { navController.navigate(categoryCardRoute(card)) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun CategoryShelfCard(card: MediaCard, onClick: () -> Unit) {
    val isArtist = card.kind == MediaKind.ARTIST
    val coverUrl = spotifyImageUrl(card.images.best(300)?.url)
    val cleanSub = cleanBrowseCaption(card)
    val cardWidth = if (isArtist) 136.dp else 148.dp

    Column(
        horizontalAlignment = if (isArtist) Alignment.CenterHorizontally else Alignment.Start,
        modifier = Modifier
            .width(cardWidth)
            .pressable(
                0.96f,
                onPressHint = {
                    if (card.kind == MediaKind.PLAYLIST) ContextViewModel.prefetch("playlist", card.uri.substringAfterLast(':'))
                },
                onClick = onClick,
            ),
    ) {
        GlideImage(
            model = coverUrl,
            contentDescription = card.title,
            contentScale = ContentScale.Crop,
            loading = placeholder(R.drawable.placeholder),
            failure = placeholder(R.drawable.placeholder),
            modifier = Modifier
                .size(cardWidth)
                .clip(if (isArtist) CircleShape else RoundedCornerShape(4.dp)),
        )
        Spacer(Modifier.height(8.dp))
        if (isArtist) {
            Text(
                text = card.title,
                color = AppText,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Text(
                text = card.title,
                color = AppText,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 17.sp,
                maxLines = if (cleanSub.isNotBlank()) 1 else 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (cleanSub.isNotBlank()) {
                Text(
                    text = cleanSub,
                    color = AppMuted,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun CategorySpotlightRow(card: MediaCard, navController: NavController) {
    val coverUrl = spotifyImageUrl(card.images.best(300)?.url)
    val cleanSub = cleanBrowseCaption(card)
    val kindLabel = when (card.kind) {
        MediaKind.PLAYLIST -> stringResource(R.string.assisted_curation_search_playlist)
        MediaKind.ALBUM -> stringResource(R.string.album)
        MediaKind.SHOW -> stringResource(R.string.album_type_podcast)
        MediaKind.AUDIOBOOK -> stringResource(R.string.audiobooks_title)
        else -> ""
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF1A1A1A))
            .pressable(0.97f) { navController.navigate(categoryCardRoute(card)) }
            .padding(12.dp),
    ) {
        GlideImage(
            model = coverUrl,
            contentDescription = card.title,
            contentScale = ContentScale.Crop,
            loading = placeholder(R.drawable.placeholder),
            failure = placeholder(R.drawable.placeholder),
            modifier = Modifier.size(104.dp).clip(RoundedCornerShape(4.dp)),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            if (kindLabel.isNotBlank()) {
                Text(kindLabel, color = AppMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            Text(
                text = card.title,
                color = AppText,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (cleanSub.isNotBlank()) {
                Text(
                    text = cleanSub,
                    color = AppMuted,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun CategoryGenreSubGrid(items: List<MediaCard>, navController: NavController) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        items.chunked(2).forEachIndexed { rowIdx, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEachIndexed { colIdx, card ->
                    val tileColor = GENRE_TILE_COLORS[(rowIdx * 2 + colIdx) % GENRE_TILE_COLORS.size]
                    val art = spotifyImageUrl(card.images.best(160)?.url)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(88.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .clipToBounds()
                            .background(tileColor)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { navController.navigate(categoryCardRoute(card)) },
                    ) {
                        if (!art.isNullOrBlank()) {
                            GlideImage(
                                model = art,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .offset(x = 12.dp, y = 4.dp)
                                    .size(58.dp)
                                    .rotate(22f)
                                    .clip(RoundedCornerShape(4.dp)),
                            )
                        }
                        Text(
                            text = card.title,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 19.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .fillMaxWidth(0.72f)
                                .padding(12.dp),
                        )
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun CategoryGrid(entries: List<LibraryEntry>, navController: NavController) {
    if (entries.isEmpty()) {
        Box(modifier = Modifier.padding(20.dp, 40.dp)) { Snackbar(showMessage = stringResource(R.string.nothing_here)) }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(com.music.spotui.ui.components.windowSize().columns(2, 200.dp)),
        contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, com.music.spotui.ui.components.bottomBarsSpace()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(entries) { entry ->
            val cleanSub = entry.subtitle.trim().takeUnless { it.equals("Spotify", ignoreCase = true) }.orEmpty()
            Column(
                modifier = Modifier.pressable(0.96f, onPressHint = { if (entry.isPlaylist) ContextViewModel.prefetch("playlist", entry.spotifyId) }) {
                    navController.navigate(categoryEntryRoute(entry))
                },
            ) {
                GlideImage(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(4.dp)),
                    model = entry.coverUri,
                    contentScale = ContentScale.Crop,
                    failure = placeholder(R.drawable.placeholder),
                    loading = placeholder(R.drawable.placeholder),
                    contentDescription = "",
                )
                Text(
                    text = entry.name,
                    color = AppText,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 17.sp,
                    maxLines = if (cleanSub.isNotBlank()) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (cleanSub.isNotBlank()) {
                    Text(
                        text = cleanSub,
                        color = AppMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

private fun cleanBrowseCaption(card: MediaCard): String {
    val desc = card.description?.trim().takeUnless { it.isNullOrBlank() || it.equals("Spotify", ignoreCase = true) }
    val sub = card.subtitle?.trim().takeUnless { it.isNullOrBlank() || it.equals("Spotify", ignoreCase = true) }
    return desc ?: sub.orEmpty()
}

internal fun categoryCardRoute(card: MediaCard): String {
    val id = card.uri.substringAfterLast(':')
    return when (card.kind) {
        MediaKind.ARTIST -> artistRoute(card.title, id)
        MediaKind.ALBUM -> albumRoute(card.title, card.subtitle.orEmpty(), id)
        MediaKind.PLAYLIST -> playlistRoute(id, card.title)
        MediaKind.SHOW, MediaKind.AUDIOBOOK -> showRoute(card.uri, card.title)
        MediaKind.EPISODE, MediaKind.CHAPTER -> episodeRoute(card.uri, card.title)
        MediaKind.GENRE -> categoryRoute(card.uri, card.title)
        else -> playlistRoute(id, card.title)
    }
}

/** Where a card of a browse category opens, by the kind its uri says (both looks). */
internal fun categoryEntryRoute(entry: com.music.spotui.data.entity.LibraryEntry): String = when (entry.uri.substringBeforeLast(':')) {
    "spotify:artist" -> artistRoute(entry.name, entry.spotifyId)
    "spotify:show", "spotify:audiobook" -> showRoute(entry.uri, entry.name)
    "spotify:episode", "spotify:chapter" -> episodeRoute(entry.uri, entry.name)
    else -> if (entry.isPlaylist) playlistRoute(entry.spotifyId, entry.name) else albumRoute(entry.name, entry.subtitle, entry.spotifyId)
}
