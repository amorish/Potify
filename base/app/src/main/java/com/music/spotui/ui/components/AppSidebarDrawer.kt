package com.music.spotui.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import app.myspoti.engine.R
import app.myspoti.host.android.MyspotiRuntime
import com.music.spotui.data.api.ProfileCache
import com.music.spotui.ui.navigation.Routes
import com.music.spotui.ui.navigation.navigateSingleTop
import com.music.spotui.ui.navigation.profileRoute
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppSans
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.tone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Handle for opening the Spotify-style profile sidebar drawer from any top-level header. */
class SidebarController(
    private val drawerState: DrawerState,
    private val scope: CoroutineScope,
    val openAccounts: () -> Unit,
    val openJam: () -> Unit,
) {
    fun open() {
        scope.launch { drawerState.open() }
    }

    fun close(then: (() -> Unit)? = null) {
        scope.launch {
            drawerState.close()
            then?.invoke()
        }
    }
}

val LocalSidebarController = staticCompositionLocalOf<SidebarController?> { null }

private val TOP_LEVEL_ROUTES = setOf(Routes.Home.route, Routes.Search.route, Routes.Library.route)

/**
 * Wraps the main scaffold with the Spotify-style left drawer:
 * header (avatar + name + View profile), `+ Add account`, four options
 * (`Listening stats`, `Recents`, `Your Updates`, `Settings and privacy`), plus `Listen Together`.
 */
@Composable
fun AppSidebarDrawer(
    navController: NavHostController,
    content: @Composable () -> Unit,
) {
    val ctx = LocalContext.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showAccounts by remember { mutableStateOf(false) }
    var showJam by remember { mutableStateOf(false) }

    val controller = remember(drawerState, scope) {
        SidebarController(
            drawerState = drawerState,
            scope = scope,
            openAccounts = { showAccounts = true },
            openJam = { showJam = true },
        )
    }

    val navBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStack?.destination?.route
    val isTopLevel = currentRoute in TOP_LEVEL_ROUTES

    LaunchedEffect(Unit) {
        ProfileCache.seed(ctx)
        ProfileCache.ensure(ctx)
    }
    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) {
            ProfileCache.seed(ctx)
            ProfileCache.ensure(ctx)
        }
    }

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    if (showAccounts) {
        AccountsSheet(
            onDismiss = { showAccounts = false },
            onLeave = { showAccounts = false },
        )
    }
    if (showJam) {
        JamSheet(onDismiss = { showJam = false })
    }

    CompositionLocalProvider(LocalSidebarController provides controller) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = isTopLevel || drawerState.isOpen,
            scrimColor = Color.Black.copy(alpha = 0.65f),
            drawerContent = {
                AppSidebarSheet(
                    navController = navController,
                    controller = controller,
                )
            },
            content = content,
        )
    }
}

@Composable
private fun AppSidebarSheet(
    navController: NavHostController,
    controller: SidebarController,
) {
    val name = ProfileCache.name.orEmpty()
    val avatar = ProfileCache.imageUrl
    val myId = ProfileCache.id
    val jamSession by MyspotiRuntime.api.jam.session.collectAsState()

    ModalDrawerSheet(
        drawerContainerColor = tone(0xFF1F1F1F),
        drawerContentColor = AppText,
        windowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier
            .fillMaxHeight()
            .widthIn(max = 324.dp)
            .fillMaxWidth(0.84f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(top = 12.dp, bottom = 24.dp),
        ) {
            val drawerCtx = LocalContext.current
            val drawerScope = rememberCoroutineScope()
            // Profile row: avatar + display name + "View profile"
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val immediateId = myId?.takeIf { it.isNotBlank() }
                        if (immediateId != null) {
                            controller.close {
                                navController.navigateSingleTop(profileRoute(immediateId, name))
                            }
                        } else {
                            drawerScope.launch {
                                val resolvedId = ProfileCache.awaitId(drawerCtx, 4_000L)
                                    ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        runCatching {
                                            MyspotiRuntime.api.users.me().username.substringAfterLast(':')
                                        }.getOrNull()?.takeIf { it.isNotBlank() }
                                    }
                                if (resolvedId != null) {
                                    controller.close {
                                        navController.navigateSingleTop(profileRoute(resolvedId, ProfileCache.name ?: name))
                                    }
                                } else {
                                    android.widget.Toast.makeText(
                                        drawerCtx,
                                        drawerCtx.getString(R.string.not_signed_in),
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        }
                    }
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                ProfileAvatar(url = avatar, name = name, size = 48.dp)
                Column(
                    modifier = Modifier
                        .padding(start = 14.dp)
                        .weight(1f),
                ) {
                    Text(
                        text = name.ifBlank { stringResource(R.string.spotify_account) },
                        color = AppText,
                        fontFamily = AppSans,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.view_profile),
                        color = AppMuted,
                        fontFamily = AppSans,
                        fontSize = 13.sp,
                    )
                }
            }

            HorizontalDivider(color = tone(0xFF323232))

            // "+ Add account" row (opens account switcher / add dialog)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { controller.close { controller.openAccounts() } }
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(tone(0xFF333333)),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_user_plus),
                        contentDescription = null,
                        tint = AppText,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    text = stringResource(R.string.accounts_add),
                    color = AppText,
                    fontFamily = AppSans,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            HorizontalDivider(color = tone(0xFF323232))
            Spacer(Modifier.height(6.dp))

            // Four main Spotify sidebar options
            SidebarVectorRow(
                icon = Icons.AutoMirrored.Outlined.ShowChart,
                label = stringResource(R.string.stats_listening_stats),
            ) {
                controller.close { navController.navigateSingleTop(Routes.Recap.route) }
            }
            SidebarDrawableRow(
                iconRes = R.drawable.ic_clock,
                label = stringResource(R.string.recents_title),
            ) {
                controller.close { navController.navigateSingleTop(Routes.Recent.route) }
            }
            SidebarVectorRow(
                icon = Icons.Outlined.Campaign,
                label = stringResource(R.string.sidebar_your_updates),
            ) {
                controller.close { navController.navigateSingleTop(Routes.WhatsNew.route) }
            }
            SidebarVectorRow(
                icon = Icons.Outlined.Palette,
                label = stringResource(R.string.aa_drawer_themes),
            ) {
                controller.close {
                    navController.navigateSingleTop(com.music.spotui.ui.navigation.settingsRoute(category = 4, sub = "themes"))
                }
            }
            SidebarVectorRow(
                icon = Icons.Outlined.Settings,
                label = stringResource(R.string.sidebar_settings_privacy),
            ) {
                controller.close { navController.navigateSingleTop(Routes.Settings.route) }
            }
            SidebarVectorRow(
                icon = Icons.Outlined.Notifications,
                label = stringResource(R.string.friends_title),
            ) {
                controller.close { navController.navigateSingleTop(Routes.Friends.route) }
            }

            // Plus "Listen Together" (Jam)
            SidebarDrawableRow(
                iconRes = R.drawable.ic_friends_big,
                label = stringResource(R.string.sidebar_listen_together),
                tint = if (jamSession != null) AppAccent else AppText,
                trailing = if (jamSession != null) {
                    stringResource(R.string.jam_members, jamSession!!.members.size)
                } else null,
            ) {
                controller.close { controller.openJam() }
            }
        }
    }
}

@Composable
private fun SidebarVectorRow(
    icon: ImageVector,
    label: String,
    tint: Color = AppText,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Text(
            text = label,
            color = tint,
            fontFamily = AppSans,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SidebarDrawableRow(
    iconRes: Int,
    label: String,
    tint: Color = AppText,
    trailing: String? = null,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Icon(painterResource(iconRes), contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = tint,
                fontFamily = AppSans,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!trailing.isNullOrBlank()) {
                Text(
                    text = trailing,
                    color = AppAccent,
                    fontFamily = AppSans,
                    fontSize = 12.sp,
                )
            }
        }
    }
}
