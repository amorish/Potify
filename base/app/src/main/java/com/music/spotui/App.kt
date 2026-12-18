package com.music.spotui

import com.music.spotui.ui.theme.tone
import com.music.spotui.ui.theme.AppText

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.verticalScroll
import com.music.spotui.ui.components.pressable
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import android.annotation.SuppressLint
import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ArrowCircleDown
import androidx.compose.material3.Scaffold
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation.compose.rememberNavController
import com.music.spotui.ui.navigation.MainBottomNavigation
import com.music.spotui.ui.navigation.MyNavHost
import com.music.spotui.ui.navigation.navigateSingleTop


@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
fun App() {
    val navController = rememberNavController()

    // Debug and beta builds: `myspoti-cli nav <route>` (see CliReceiver).
    LaunchedEffect(Unit) { com.music.spotui.cli.CliReceiver.nav.collect { r -> runCatching { navController.navigate(r) } } }
    // A page the onboarding asked for ("See the extensions").
    LaunchedEffect(Unit) {
        com.music.spotui.ui.screens.Setup.openAfter?.let { r -> com.music.spotui.ui.screens.Setup.openAfter = null; runCatching { navController.navigate(r) } }
    }

    // "See the extensions" in the dialog a download shows when no download extension is installed.
    LaunchedEffect(Unit) { com.music.spotui.ui.components.DownloadAsk.openRoute.collect { r -> runCatching { navController.navigateSingleTop(r) } } }

    // The playlists at the top of the library, fetched ahead on Wi-Fi (see PagePrefetch).
    LaunchedEffect(Unit) { com.music.spotui.data.api.PagePrefetch.start() }
    val syncCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    LaunchedEffect(Unit) { com.music.spotui.data.sync.LikedMusicSync.start(syncCtx) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_START) {
        com.music.spotui.data.sync.LikedMusicSync.scheduleSync(force = false)
    }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        com.music.spotui.data.sync.LikedMusicSync.scheduleSync(force = false)
    }

    // A collaborative-playlist invitation was opened (see InviteLinks): its playlist page offers "Join".
    val invite by com.music.spotui.data.api.InviteLinks.pending.collectAsState()
    LaunchedEffect(invite) {
        val i = invite?.takeIf { !it.opened } ?: return@LaunchedEffect
        app.myspoti.host.android.MyspotiRuntime.api.ready.first { it }
        i.opened = true
        navController.navigateSingleTop(com.music.spotui.ui.navigation.playlistRoute(i.playlistId))
    }

    // A Blend invitation was opened (see InviteLinks): who invites, and "Join", over the app.
    val blendLink by com.music.spotui.data.api.InviteLinks.blend.collectAsState()
    blendLink?.let { link ->
        com.music.spotui.ui.screens.BlendInviteSheet(link, navController) {
            if (com.music.spotui.data.api.InviteLinks.blend.value === link) com.music.spotui.data.api.InviteLinks.blend.value = null
        }
    }

    // A Room invitation was opened (see InviteLinks.room): asks "Join <Host>'s Room?" and opens the Room sheet.
    val roomLink by com.music.spotui.data.api.InviteLinks.room.collectAsState()
    roomLink?.let { link ->
        com.music.spotui.ui.components.RoomJoinPromptSheet(
            joinInput = link.rawUrl.ifBlank { "https://open.spotify.com/socialsession/${link.token}" },
            onJoined = {
                if (com.music.spotui.data.api.InviteLinks.room.value === link) com.music.spotui.data.api.InviteLinks.room.value = null
                com.music.spotui.ui.components.RoomUi.open.value = true
            },
            onDismiss = {
                if (com.music.spotui.data.api.InviteLinks.room.value === link) com.music.spotui.data.api.InviteLinks.room.value = null
            },
        )
    }
    if (com.music.spotui.ui.components.RoomUi.open.value) {
        com.music.spotui.ui.components.RoomSheet(onDismiss = { com.music.spotui.ui.components.RoomUi.open.value = false })
    }

    // Genius's explanations of the song playing, read while it starts: ready when the lyrics open.
    val geniusLang = com.music.spotui.ui.components.readerLanguage()
    val playingUri = com.music.spotui.di.SongPlayer.nowPlaying.value.uri
    LaunchedEffect(playingUri) {
        if (!playingUri.startsWith("spotify:track:")) return@LaunchedEffect
        kotlinx.coroutines.delay(2_000) // the song's own loads first
        val st = com.music.spotui.di.Graph.currentSongState
        com.music.spotui.data.api.GeniusMeaning.prefetch(playingUri.substringAfterLast(':'), st.title.value, st.singer.value, geniusLang)
    }
    // A shared link to a list / artist / podcast: its page, over whatever was open.
    val pageLink by com.music.spotui.data.api.InviteLinks.page.collectAsState()
    LaunchedEffect(pageLink) {
        val uri = pageLink ?: return@LaunchedEffect
        com.music.spotui.data.api.InviteLinks.page.value = null
        val id = uri.substringAfterLast(':')
        com.music.spotui.ui.navigation.PlayerSheet.close()
        runCatching {
            navController.navigateSingleTop(
                if (uri == com.music.spotui.widget.NowPlayingWidget.LIKED_SONGS_URI) {
                    com.music.spotui.ui.navigation.Routes.Liked.route
                } else when (uri.split(':')[1]) {
                    "playlist" -> com.music.spotui.ui.navigation.playlistRoute(id)
                    "album" -> com.music.spotui.ui.navigation.albumRoute("", "", id)
                    "artist" -> com.music.spotui.ui.navigation.artistRoute("artist", id)
                    else -> com.music.spotui.ui.navigation.showRoute(uri)
                },
            )
        }
    }
    val shareTarget by com.music.spotui.ui.components.SpotifyCode.request.collectAsState()
    shareTarget?.let { t -> com.music.spotui.ui.components.SpotifyCodeSheet(t) { com.music.spotui.ui.components.SpotifyCode.request.value = null } }

    androidx.compose.runtime.CompositionLocalProvider(
        com.music.spotui.ui.look.LocalReduceMotion provides com.music.spotui.ui.look.rememberReduceMotion(),
    ) {
    // Large windows (tablets, foldables, DeX) and a phone on its side: tabs in a rail at
    // the side (at the bottom they took a third of a landscape phone's height). Portrait phones keep the bottom bars.
    val rail = com.music.spotui.ui.components.windowSize().navigationRail
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
      com.music.spotui.ui.components.AppSidebarDrawer(navController) {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
          // The wallpaper (Settings > Wallpaper): under the pages.
          com.music.spotui.ui.components.WallpaperLayer()
          // Restrained Liquid Glass artwork-reactive mesh backdrop (auto-throttled when hot).
          if (!com.music.spotui.data.preferences.WallpaperPref.active) {
              com.music.spotui.ui.components.LiquidGlassBackdrop()
          }
          // Colours that follow the wallpaper: made again when what was kept is not for the wallpaper that is set.
          val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
          androidx.compose.runtime.LaunchedEffect(Unit) { com.music.spotui.data.preferences.WallpaperPref.start(appContext) }
          androidx.compose.foundation.layout.Row(Modifier.fillMaxSize()) {
            // Before the Scaffold, in a group of its own: the nav host keeps its place when the
            // window grows or shrinks past the threshold (back stack and pages kept).
            if (rail) com.music.spotui.ui.navigation.MainNavigationRail(navController)
            Scaffold(
                modifier = Modifier.weight(1f),
                // See-through while a wallpaper shows (the pages' fills are too).
                containerColor = com.music.spotui.ui.theme.PageFill,
                bottomBar = {
                    androidx.compose.runtime.CompositionLocalProvider(
                        com.music.spotui.ui.components.LocalMiniNavController provides navController,
                    ) {
                        MainBottomNavigation(navController)
                    }
                }
            ) {
                MyNavHost(navHostController = navController)
            }
          }
        }
      }
        // Over the pages, drawer, and the bottom bar: pulling it down shows them, already in place.
        com.music.spotui.ui.navigation.PlayerOverlay(navController)
        // "Not interested" and its Undo, over the pages and the player.
        com.music.spotui.ui.components.HiddenSongUndo()
        // A sponsor read skipped in a podcast (SponsorBlock), and its Undo.
        com.music.spotui.podcast.SponsorSkipUndo()
        UpdatePrompt()
    }
    }
}

/**
 * The release the update card shows. The launch check fills it; so does the manual check in
 * Settings, which is why it is not private to [UpdatePrompt].
 */
internal val updateRelease = mutableStateOf<com.music.spotui.data.api.UpdateChecker.Release?>(null)
private var dismissedThisSession: String? = null

/**
 * Full-screen update check: checked at app launch and on return to the app (off the UI thread).
 * Whenever an update is available, shows the update screen on app open; "Later" hides it for
 * the current app session while Settings > About can reopen it anytime.
 */
@Composable
private fun UpdatePrompt() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var release by updateRelease
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.LaunchedEffect(owner) {
        // Each time the app comes to the foreground (throttled to INTERVAL_MS), then every 6 h
        // while it stays open. Turned off in Settings: no automatic check; Settings still works.
        owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                if (com.music.spotui.data.preferences.AutoUpdateCheckPref.on) {
                    val found = com.music.spotui.data.api.UpdateChecker.check(context, manual = true)
                    if (found != null && found.version != dismissedThisSession) release = found
                }
                kotlinx.coroutines.delay(com.music.spotui.data.api.UpdateChecker.PERIODIC_MS)
            }
        }
    }
    val r = release ?: return
    com.music.spotui.extensions.ProtectedSurfaceEffect(app.myspoti.extensions.ProtectedSurface.UPDATE)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val updater = com.music.spotui.data.api.AppUpdater
    val state by updater.state.collectAsState()
    val start = { scope.launch { updater.update(context, r) }; Unit }
    // Back from the "Install unknown apps" page with the switch on: carry on by itself.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME &&
                updater.state.value == com.music.spotui.data.api.AppUpdater.State.NeedsPermission &&
                updater.canInstall(context)) start()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val dismiss = {
        updater.reset()
        dismissedThisSession = r.version
        com.music.spotui.data.api.UpdateChecker.dismiss(context, r)
        release = null
    }
    val res = context.resources
    val status = when (val s = state) {
        is com.music.spotui.data.api.AppUpdater.State.Downloading ->
            res.getString(app.myspoti.engine.R.string.update_downloading, (s.progress.coerceAtLeast(0f) * 100).toInt())
        com.music.spotui.data.api.AppUpdater.State.Installing -> res.getString(app.myspoti.engine.R.string.update_installing)
        com.music.spotui.data.api.AppUpdater.State.NeedsPermission -> res.getString(app.myspoti.engine.R.string.update_needs_permission)
        is com.music.spotui.data.api.AppUpdater.State.Failed ->
            if (s.onlyByHand) s.message else res.getString(app.myspoti.engine.R.string.update_failed, s.message)
        com.music.spotui.data.api.AppUpdater.State.Idle -> null
    }
    val busy = state is com.music.spotui.data.api.AppUpdater.State.Downloading || state == com.music.spotui.data.api.AppUpdater.State.Installing
    val byHand = (state as? com.music.spotui.data.api.AppUpdater.State.Failed)?.onlyByHand == true
    val metaLine = remember(r.apkSizeBytes, r.publishedAt) {
        val sizePart = r.apkSizeBytes.takeIf { it > 0L }
            ?.let { android.text.format.Formatter.formatShortFileSize(context, it) }
        val datePart = formatReleaseDate(r.publishedAt)
        listOfNotNull(sizePart, datePart, res.getString(app.myspoti.engine.R.string.update_recommended_tag))
            .joinToString(" · ")
    }
    UpdateScreen(
        currentVersion = app.myspoti.engine.BuildConfig.VERSION_NAME,
        version = r.version,
        metaLine = metaLine,
        notes = r.notes,
        status = status,
        progress = (state as? com.music.spotui.data.api.AppUpdater.State.Downloading)?.progress,
        busy = busy,
        button = res.getString(when (state) {
            com.music.spotui.data.api.AppUpdater.State.NeedsPermission -> app.myspoti.engine.R.string.update_allow
            is com.music.spotui.data.api.AppUpdater.State.Failed ->
                if (byHand) app.myspoti.engine.R.string.sys_update_open_page else app.myspoti.engine.R.string.update_retry
            else -> app.myspoti.engine.R.string.update_download_install
        }),
        onUpdate = {
            when {
                busy -> Unit
                // A release without an APK for this app, or one Android refused over it: its page.
                r.apkUrl.isBlank() || byHand -> {
                    updater.reset()
                    release = null
                    context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(r.pageUrl))
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                state == com.music.spotui.data.api.AppUpdater.State.NeedsPermission && !updater.canInstall(context) ->
                    updater.openInstallSettings(context)
                else -> start()
            }
        },
        onLater = { if (!busy) dismiss() },
    )
}

private fun formatReleaseDate(iso: String): String? {
    if (iso.isBlank()) return null
    val raw = iso.substringBefore('.').let { if (it.endsWith("Z")) it else "${iso.take(19)}Z" }
    val parser = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
        timeZone = java.util.TimeZone.getTimeZone("UTC")
    }
    val parsed = runCatching { parser.parse(raw) }.getOrNull() ?: return null
    return java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(parsed)
}

/** Temporary full-screen update view matching the clean Spotify-style updater layout. */
@Composable
private fun UpdateScreen(
    currentVersion: String,
    version: String,
    metaLine: String,
    notes: String,
    status: String?,
    progress: Float?,
    busy: Boolean,
    button: String,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
) {
    val accent = com.music.spotui.ui.theme.AppAccent
    val oldVersion = remember(currentVersion) { currentVersion.removePrefix("v").ifBlank { currentVersion } }
    val newVersion = remember(version) { version.removePrefix("v").ifBlank { version } }
    val noteLines = remember(notes) {
        notes.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
    }
    val blocker = remember { MutableInteractionSource() }

    BackHandler(enabled = true) {
        if (!busy) onLater()
    }

    androidx.compose.foundation.layout.Box(
        modifier = androidx.compose.ui.Modifier
            .fillMaxSize()
            .background(tone(0xFF121212))
            .clickable(interactionSource = blocker, indication = null, onClick = {}),
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = androidx.compose.ui.Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
        ) {
            // Top-right close icon button
            androidx.compose.foundation.layout.Box(
                modifier = androidx.compose.ui.Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            ) {
                androidx.compose.material3.IconButton(
                    onClick = onLater,
                    enabled = !busy,
                    modifier = androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.CenterEnd),
                ) {
                    androidx.compose.material3.Icon(
                        androidx.compose.material.icons.Icons.Default.Close,
                        contentDescription = androidx.compose.ui.res.stringResource(app.myspoti.engine.R.string.update_later),
                        tint = if (busy) com.music.spotui.ui.theme.AppMuted else AppText,
                        modifier = androidx.compose.ui.Modifier.size(26.dp),
                    )
                }
            }

            // Concentric green download badge + title + version summary
            androidx.compose.foundation.layout.Column(
                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                modifier = androidx.compose.ui.Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            ) {
                androidx.compose.foundation.layout.Box(
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                    modifier = androidx.compose.ui.Modifier
                        .size(136.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(accent.copy(alpha = 0.08f)),
                ) {
                    androidx.compose.foundation.layout.Box(
                        contentAlignment = androidx.compose.ui.Alignment.Center,
                        modifier = androidx.compose.ui.Modifier
                            .size(108.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(accent.copy(alpha = 0.16f)),
                    ) {
                        androidx.compose.foundation.layout.Box(
                            contentAlignment = androidx.compose.ui.Alignment.Center,
                            modifier = androidx.compose.ui.Modifier
                                .size(82.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(accent),
                        ) {
                            androidx.compose.material3.Icon(
                                androidx.compose.material.icons.Icons.Outlined.ArrowCircleDown,
                                contentDescription = null,
                                tint = androidx.compose.ui.graphics.Color.White,
                                modifier = androidx.compose.ui.Modifier.size(38.dp),
                            )
                        }
                    }
                }

                androidx.compose.material3.Text(
                    androidx.compose.ui.res.stringResource(app.myspoti.engine.R.string.update_available_title),
                    color = AppText,
                    fontFamily = com.music.spotui.ui.theme.AppSans,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    fontSize = 26.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = androidx.compose.ui.Modifier.padding(top = 24.dp),
                )

                androidx.compose.foundation.layout.Row(
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                    modifier = androidx.compose.ui.Modifier.padding(top = 12.dp),
                ) {
                    androidx.compose.material3.Text(
                        "v$oldVersion",
                        color = com.music.spotui.ui.theme.AppMuted,
                        fontFamily = com.music.spotui.ui.theme.AppSans,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                        fontSize = 14.sp,
                    )
                    androidx.compose.material3.Text(
                        "→",
                        color = com.music.spotui.ui.theme.AppMuted,
                        fontSize = 14.sp,
                    )
                    androidx.compose.material3.Text(
                        "v$newVersion",
                        color = accent,
                        fontFamily = com.music.spotui.ui.theme.AppSans,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        fontSize = 14.sp,
                        modifier = androidx.compose.ui.Modifier
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                            .background(accent.copy(alpha = 0.14f))
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }

                androidx.compose.material3.Text(
                    androidx.compose.ui.res.stringResource(app.myspoti.engine.R.string.update_ready_subtitle, newVersion),
                    color = com.music.spotui.ui.theme.AppMuted,
                    fontFamily = com.music.spotui.ui.theme.AppSans,
                    fontSize = 14.5.sp,
                    lineHeight = 21.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = androidx.compose.ui.Modifier.padding(top = 10.dp),
                )

                if (metaLine.isNotBlank()) {
                    androidx.compose.material3.Text(
                        metaLine,
                        color = com.music.spotui.ui.theme.AppMuted.copy(alpha = 0.8f),
                        fontFamily = com.music.spotui.ui.theme.AppSans,
                        fontSize = 12.5.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = androidx.compose.ui.Modifier.padding(top = 6.dp),
                    )
                }
            }

            // Flat scrollable What's New list
            androidx.compose.foundation.layout.Column(
                modifier = androidx.compose.ui.Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 28.dp)
                    .verticalScroll(androidx.compose.foundation.rememberScrollState()),
            ) {
                if (noteLines.isNotEmpty()) {
                    androidx.compose.material3.Text(
                        androidx.compose.ui.res.stringResource(app.myspoti.engine.R.string.update_whats_new_heading),
                        color = AppText,
                        fontFamily = com.music.spotui.ui.theme.AppSans,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        fontSize = 18.sp,
                        modifier = androidx.compose.ui.Modifier.padding(bottom = 14.dp),
                    )
                    noteLines.forEach { rawLine ->
                        val body = rawLine.removePrefix("•").removePrefix("-").trimStart()
                        val colon = body.indexOf(": ")
                        androidx.compose.foundation.layout.Row(
                            verticalAlignment = androidx.compose.ui.Alignment.Top,
                            modifier = androidx.compose.ui.Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp),
                        ) {
                            androidx.compose.material3.Text(
                                "•",
                                color = AppText.copy(alpha = 0.85f),
                                fontFamily = com.music.spotui.ui.theme.AppSans,
                                fontSize = 14.5.sp,
                                lineHeight = 21.sp,
                                modifier = androidx.compose.ui.Modifier.padding(start = 2.dp, end = 12.dp),
                            )
                            val formatted = androidx.compose.ui.text.buildAnnotatedString {
                                if (colon in 2..42) {
                                    pushStyle(
                                        androidx.compose.ui.text.SpanStyle(
                                            color = AppText,
                                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                        ),
                                    )
                                    append(body.substring(0, colon + 1))
                                    pop()
                                    append(body.substring(colon + 1))
                                } else {
                                    append(body)
                                }
                            }
                            androidx.compose.material3.Text(
                                formatted,
                                color = AppText.copy(alpha = 0.78f),
                                fontFamily = com.music.spotui.ui.theme.AppSans,
                                fontSize = 14.5.sp,
                                lineHeight = 21.sp,
                                modifier = androidx.compose.ui.Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            if (status != null) {
                androidx.compose.material3.Text(
                    status,
                    color = AppText.copy(alpha = 0.85f),
                    fontFamily = com.music.spotui.ui.theme.AppSans,
                    fontSize = 13.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = androidx.compose.ui.Modifier.padding(top = 12.dp).fillMaxWidth(),
                )
            }
            if (progress != null) {
                val bar = androidx.compose.ui.Modifier
                    .padding(top = 10.dp)
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                if (progress < 0f) {
                    androidx.compose.material3.LinearProgressIndicator(
                        modifier = bar, color = accent, trackColor = AppText.copy(alpha = 0.14f),
                    )
                } else {
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { progress }, modifier = bar, color = accent,
                        trackColor = AppText.copy(alpha = 0.14f), drawStopIndicator = {},
                    )
                }
            }

            // Stacked full-width green CTA over centered "Later" text button
            androidx.compose.foundation.layout.Column(
                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                modifier = androidx.compose.ui.Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp, bottom = 22.dp),
            ) {
                androidx.compose.foundation.layout.Box(
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                    modifier = androidx.compose.ui.Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .pressable(0.97f, onClick = onUpdate)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                        .background(if (busy) accent.copy(alpha = 0.55f) else accent),
                ) {
                    androidx.compose.material3.Text(
                        button,
                        color = androidx.compose.ui.graphics.Color.Black,
                        fontFamily = com.music.spotui.ui.theme.AppSans,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        fontSize = 15.5.sp,
                    )
                }
                androidx.compose.material3.Text(
                    androidx.compose.ui.res.stringResource(app.myspoti.engine.R.string.update_later),
                    color = if (busy) com.music.spotui.ui.theme.AppMuted.copy(alpha = 0.45f) else com.music.spotui.ui.theme.AppMuted,
                    fontFamily = com.music.spotui.ui.theme.AppSans,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    fontSize = 15.sp,
                    modifier = androidx.compose.ui.Modifier
                        .padding(top = 8.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                        .pressable(0.95f, onClick = onLater)
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                )
            }
        }
    }
}
