package com.music.spotui.ui.screens

import android.content.Context
import android.content.Intent
import android.os.Build
import com.music.spotui.ui.theme.AppDestructive
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.tone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import app.myspoti.api.UserProfile
import app.myspoti.api.best
import app.myspoti.engine.R
import app.myspoti.host.android.MyspotiRuntime
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.integration.compose.placeholder
import com.music.spotui.ui.components.pressable
import com.music.spotui.ui.components.spotifyImageUrl
import com.music.spotui.ui.navigation.Routes
import com.music.spotui.ui.navigation.playlistRoute
import com.music.spotui.ui.theme.PageFill
import kotlinx.coroutines.launch

/**
 * A Spotify user's profile, as the Web Player shows it: picture, name, followers and
 * following, a Follow button (not on your own profile) and the public playlists.
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun ProfileScreen(navController: NavController, userId: String, userName: String = "") {
    val uri = "spotify:user:$userId"
    var profile by remember(userId) { mutableStateOf<UserProfile?>(null) }
    var failed by remember(userId) { mutableStateOf(false) }
    var following by remember(userId) { mutableStateOf<Boolean?>(null) }
    var blocked by remember(userId) { mutableStateOf<Boolean?>(null) }
    var blockAsk by remember(userId) { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val me = com.music.spotui.data.api.ProfileCache.id == userId
    val scope = rememberCoroutineScope()
    var attempt by remember(userId) { mutableStateOf(0) }
    LaunchedEffect(userId, attempt) {
        failed = false
        runCatching { MyspotiRuntime.api.users.profile(uri) }
            .onSuccess { profile = it }
            .onFailure {
                if (me) {
                    val account = runCatching { MyspotiRuntime.api.users.me() }.getOrNull()
                    val mine = runCatching { MyspotiRuntime.api.playlists.mine() }.getOrDefault(emptyList())
                        .filter { pl ->
                            val ownerId = pl.ownerUri?.substringAfterLast(':')
                            ownerId == userId || (account != null && (pl.owner == account.name || pl.owner == account.username))
                        }
                    if (account != null || com.music.spotui.data.api.ProfileCache.name != null) {
                        profile = UserProfile(
                            uri = account?.uri?.takeIf { it.isNotBlank() } ?: uri,
                            name = account?.name?.takeIf { it.isNotBlank() }
                                ?: com.music.spotui.data.api.ProfileCache.name
                                ?: userName.ifEmpty { userId },
                            images = account?.images?.takeIf { it.isNotEmpty() }
                                ?: listOfNotNull(com.music.spotui.data.api.ProfileCache.imageUrl?.let { app.myspoti.api.Image(it) }),
                            followers = null,
                            following = null,
                            publicPlaylists = mine,
                        )
                    } else {
                        failed = true
                    }
                } else {
                    failed = true
                }
            }
        if (!me) following = runCatching { MyspotiRuntime.api.users.isFollowing(listOf(uri)).single() }.getOrNull()
        if (!me) blocked = runCatching { MyspotiRuntime.api.users.isBlocked(uri) }.getOrNull()
    }
    val p = profile
    var showAllPlaylists by remember(userId) { mutableStateOf(false) }
    val avatarUrl = spotifyImageUrl(p?.images?.best(300)?.url ?: if (me) com.music.spotui.data.api.ProfileCache.imageUrl else null)
    val pageBg = PageFill
    if (blockAsk) {
        val name = p?.name ?: userName.ifEmpty { userId }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { blockAsk = false },
            containerColor = tone(0xFF282828),
            title = { Text(stringResource(R.string.profile_block_title, name), color = AppText) },
            text = { Text(stringResource(R.string.profile_block_confirm, name), color = AppMuted) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    blockAsk = false
                    com.music.spotui.di.Haptics.confirm()
                    scope.launch {
                        runCatching { MyspotiRuntime.api.users.blockUser(uri) }
                            .onSuccess { blocked = true; following = false }
                            .onFailure { android.widget.Toast.makeText(context, R.string.profile_block_failed, android.widget.Toast.LENGTH_SHORT).show() }
                    }
                }) { Text(stringResource(R.string.profile_block), color = AppDestructive) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { blockAsk = false }) { Text(stringResource(R.string.cancel), color = AppText) } },
        )
    }
    LazyColumn(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = com.music.spotui.ui.components.bottomBarsSpace()),
        modifier = Modifier.fillMaxSize().background(pageBg),
    ) {
        item {
            Box(Modifier.fillMaxWidth().clipToBounds()) {
                if (avatarUrl != null) {
                    GlideImage(
                        model = avatarUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .matchParentSize()
                            .then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(12.dp) else Modifier)
                            .alpha(0.5f),
                    )
                    Box(
                        Modifier.matchParentSize().background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.25f),
                                    pageBg.copy(alpha = 0.6f),
                                    pageBg,
                                ),
                            ),
                        ),
                    )
                }
                Column(Modifier.fillMaxWidth().statusBarsPadding()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            stringResource(R.string.accessibility_navigate_back),
                            tint = AppText,
                            modifier = Modifier
                                .clip(CircleShape)
                                .pressable(0.96f) { navController.navigateUp() }
                                .padding(12.dp)
                                .size(24.dp),
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp),
                    ) {
                        com.music.spotui.ui.components.ProfileAvatar(
                            url = avatarUrl,
                            name = p?.name ?: userName,
                            size = 104.dp,
                        )
                        Spacer(Modifier.width(18.dp))
                        Column(Modifier.weight(1f)) {
                            com.music.spotui.ui.components.FitText(
                                p?.name ?: userName,
                                fontSize = 28.sp,
                                minSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                            )
                            if (p != null) {
                                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    p.followers?.let {
                                        Text(
                                            pluralStringResource(R.plurals.profile_followers, it, it),
                                            color = AppText.copy(alpha = 0.85f),
                                            fontSize = 13.5.sp,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .pressable(0.96f) { navController.navigate(followListRoute(userId, followers = true)) }
                                                .padding(vertical = 3.dp),
                                        )
                                    }
                                    if (p.followers != null && p.following != null) {
                                        Text("  •  ", color = AppMuted, fontSize = 13.5.sp)
                                    }
                                    p.following?.let {
                                        Text(
                                            stringResource(R.string.profile_following_count, it),
                                            color = AppText.copy(alpha = 0.85f),
                                            fontSize = 13.5.sp,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .pressable(0.96f) { navController.navigate(followListRoute(userId, followers = false)) }
                                                .padding(vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (me) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
                            .padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 14.dp),
                    ) {
                        if (me) {
                            ProfilePillButton(stringResource(R.string.stats_listening_stats)) {
                                navController.navigate(Routes.Recap.route)
                            }
                            ProfilePillButton(stringResource(R.string.extensions_title)) {
                                navController.navigate(Routes.Extensions.route)
                            }
                            Icon(
                                Icons.Outlined.Settings,
                                stringResource(R.string.settings_title),
                                tint = AppText.copy(alpha = 0.85f),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .pressable(0.95f) { navController.navigate(Routes.Settings.route) }
                                    .padding(8.dp)
                                    .size(22.dp),
                            )
                            Icon(
                                Icons.Outlined.Share,
                                stringResource(R.string.share_link),
                                tint = AppText.copy(alpha = 0.85f),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .pressable(0.95f) { shareProfileLink(context, "https://open.spotify.com/user/$userId") }
                                    .padding(8.dp)
                                    .size(22.dp),
                            )
                        } else {
                            val f = following
                            if (f != null && blocked != true) {
                                ProfilePillButton(
                                    label = stringResource(
                                        if (f) R.string.curation_button_following_state_text
                                        else R.string.curation_button_follow_state_text,
                                    ),
                                    borderColor = if (f) AppText else AppMuted.copy(alpha = 0.55f),
                                ) {
                                    com.music.spotui.di.Haptics.confirm()
                                    following = !f
                                    scope.launch {
                                        runCatching {
                                            if (f) MyspotiRuntime.api.users.unfollow(listOf(uri))
                                            else MyspotiRuntime.api.users.follow(listOf(uri))
                                        }.onFailure { following = f }
                                    }
                                }
                            }
                            val b = blocked
                            var otherMenu by remember { mutableStateOf(false) }
                            Box {
                                Icon(
                                    Icons.Default.MoreVert,
                                    stringResource(R.string.profile_more_options),
                                    tint = AppMuted,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .pressable(0.95f) { otherMenu = true }
                                        .padding(8.dp)
                                        .size(22.dp),
                                )
                                DropdownMenu(
                                    expanded = otherMenu,
                                    onDismissRequest = { otherMenu = false },
                                    containerColor = tone(0xFF282828),
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.share_link), color = AppText) },
                                        onClick = {
                                            otherMenu = false
                                            shareProfileLink(context, "https://open.spotify.com/user/$userId")
                                        },
                                    )
                                    if (b != null) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(if (b) R.string.profile_unblock else R.string.profile_block), color = AppText) },
                                            onClick = {
                                                otherMenu = false
                                                if (b) scope.launch {
                                                    blocked = false
                                                    runCatching { MyspotiRuntime.api.users.unblockUser(uri) }.onFailure {
                                                        blocked = true
                                                        android.widget.Toast.makeText(context, R.string.profile_block_failed, android.widget.Toast.LENGTH_SHORT).show()
                                                    }
                                                } else blockAsk = true
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (blocked == true) {
                        Text(
                            stringResource(R.string.profile_blocked),
                            color = AppMuted,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
        if (me) {
            item(key = "profile_listening_stats_card") {
                com.music.spotui.ui.components.ProfileListeningStatsCard(
                    onOpenStats = { navController.navigate(Routes.Recap.route) },
                    onOpenStatsSettings = {
                        navController.navigate(com.music.spotui.ui.navigation.settingsRoute(category = 8))
                    },
                )
            }
        }
        when {
            p == null && !failed -> item { com.music.spotui.ui.components.SkeletonList(count = 5) }
            p == null -> item {
                com.music.spotui.ui.components.ErrorRetry(stringResource(R.string.page_load_failed)) { attempt++ }
            }
            p.publicPlaylists.isNotEmpty() -> {
                val visiblePlaylists =
                    if (showAllPlaylists || p.publicPlaylists.size <= 4) p.publicPlaylists
                    else p.publicPlaylists.take(4)
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 6.dp),
                    ) {
                        Text(
                            stringResource(R.string.profile_public_playlists),
                            color = AppText,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        if (p.publicPlaylists.size > 4 && !showAllPlaylists) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .pressable(0.96f) { showAllPlaylists = true }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    stringResource(R.string.immersive_shell_see_all),
                                    color = AppMuted,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Icon(
                                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = AppMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                items(visiblePlaylists, key = { it.uri }) { pl ->
                    val plId = pl.uri.substringAfterLast(':')
                    var rowMenu by remember(pl.uri) { mutableStateOf(false) }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressable(0.98f) { navController.navigate(playlistRoute(plId, pl.name)) }
                            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    ) {
                        GlideImage(
                            model = spotifyImageUrl(pl.images.best(160)?.url),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            failure = placeholder(R.drawable.placeholder),
                            loading = placeholder(R.drawable.placeholder),
                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(4.dp)),
                        )
                        Spacer(Modifier.width(14.dp))
                        Text(
                            pl.name,
                            color = AppText,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Box {
                            Icon(
                                Icons.Default.MoreVert,
                                stringResource(R.string.profile_more_options),
                                tint = AppMuted,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .pressable(0.95f) { rowMenu = true }
                                    .padding(8.dp)
                                    .size(20.dp),
                            )
                            DropdownMenu(
                                expanded = rowMenu,
                                onDismissRequest = { rowMenu = false },
                                containerColor = tone(0xFF282828),
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.share_link), color = AppText) },
                                    onClick = {
                                        rowMenu = false
                                        shareProfileLink(context, "https://open.spotify.com/playlist/$plId")
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfilePillButton(
    label: String,
    borderColor: Color = AppMuted.copy(alpha = 0.55f),
    onClick: () -> Unit,
) {
    Text(
        label,
        color = AppText,
        fontSize = 13.5.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .border(1.dp, borderColor, RoundedCornerShape(50))
            .pressable(0.96f, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
    )
}

private fun shareProfileLink(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, url)
    }
    runCatching { context.startActivity(Intent.createChooser(intent, null)) }
}
