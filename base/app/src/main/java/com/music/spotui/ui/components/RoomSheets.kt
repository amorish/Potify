package com.music.spotui.ui.components

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.myspoti.api.JamMember
import app.myspoti.api.JamSession
import app.myspoti.engine.R
import app.myspoti.host.android.AppLog
import app.myspoti.host.android.MyspotiRuntime
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.di.Graph
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppSans
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val RoomSurface: Color @Composable get() = tone(0xFF1A1F1B)
private val RoomSheetBg: Color @Composable get() = tone(0xFF212421)

/** Shared trigger so DevicesSheet / deep links can open Room even after dismissing themselves. */
object RoomUi {
    val open = mutableStateOf(false)
}

/**
 * Full-height Room experience (join & listen together — no start room or invite UI):
 * - Active session view: Close, speaker badge, `<Host>'s Room`, participant avatars, `Leave`/`End`,
 *   host toggle `"Let others change what's playing"`, `Now playing` + `+ Add songs`, `Next in Queue`,
 *   `Next from: ...`, and bottom playback bar.
 * - Pre-session view: full-bleed mosaic artwork + scan QR code or join with a copied link.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomSheet(onDismiss: () -> Unit) {
    val jam = MyspotiRuntime.api.jam
    val session by jam.session.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showAddSongs by remember { mutableStateOf(false) }
    var joinPreview by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        com.music.spotui.data.api.ProfileCache.seed(context)
        runCatching { jam.refresh() }
    }

    if (showAddSongs) {
        AddSongsToRoomSheet(onDismiss = { showAddSongs = false })
    }

    joinPreview?.let { raw ->
        RoomJoinPromptSheet(
            joinInput = raw,
            onJoined = { joinPreview = null },
            onDismiss = { joinPreview = null },
        )
    }

    val active = session
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    var shown by remember { mutableStateOf(reduce) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!reduce) shown = true }
    fun closeSmoothly() {
        if (closing) return
        if (reduce) { onDismiss(); return }
        closing = true
        shown = false
        scope.launch {
            kotlinx.coroutines.delay(250L)
            onDismiss()
        }
    }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = { closeSmoothly() },
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(Modifier.fillMaxSize()) {
            androidx.compose.animation.AnimatedVisibility(
                visible = shown,
                enter = if (reduce) androidx.compose.animation.EnterTransition.None else androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(280)),
                exit = if (reduce) androidx.compose.animation.ExitTransition.None else androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(220)),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.56f))
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                        ) { closeSmoothly() },
                )
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = shown,
                enter = if (reduce) androidx.compose.animation.EnterTransition.None else androidx.compose.animation.slideInVertically(
                    animationSpec = androidx.compose.animation.core.tween(380, easing = androidx.compose.animation.core.CubicBezierEasing(0.16f, 1f, 0.3f, 1f)),
                    initialOffsetY = { it },
                ),
                exit = if (reduce) androidx.compose.animation.ExitTransition.None else androidx.compose.animation.slideOutVertically(
                    animationSpec = androidx.compose.animation.core.tween(240, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                    targetOffsetY = { it },
                ),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(if (active == null) Color(0xFF121212) else RoomSurface),
                ) {
                    if (active == null) {
                        RoomJoinOnlyHero(
                            onDismiss = { closeSmoothly() },
                            onPromptJoin = { joinPreview = it },
                        )
                    } else {
                        ActiveRoomContent(
                            session = active,
                            onDismiss = { closeSmoothly() },
                            onAddSongs = { showAddSongs = true },
                            onLeaveOrEnd = {
                                scope.launch {
                                    runCatching { if (active.isHost) jam.end() else jam.leave() }
                                    closeSmoothly()
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Room entry screen (when no Room session is active):
 * No create-room or invite UI; offers only Scan QR code or Join with a copied link.
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun RoomJoinOnlyHero(
    onDismiss: () -> Unit,
    onPromptJoin: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profileImage = com.music.spotui.data.api.ProfileCache.imageUrl
    fun failed() = android.widget.Toast.makeText(context, context.getString(R.string.jam_failed), android.widget.Toast.LENGTH_SHORT).show()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.93f)
            .background(Color(0xFF121212))
            .navigationBarsPadding(),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0A0A0A))
                .clipToBounds(),
        ) {
            val gap = 6.dp
            val circle = (maxWidth - gap * 2f) / 3.48f
            val step = circle + gap
            val startX = -circle * 0.34f
            val startY = -circle * 0.30f
            val headerHeight = startY + step * 2 + circle + 18.dp
            val blush = Color(0xFFF6D5DF)
            val pinkCells = listOf(
                0 to 0, 0 to 1, 0 to 2, 0 to 3,
                1 to 0, 1 to 1, 1 to 3,
                2 to 2,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(headerHeight),
            ) {
                for ((row, col) in pinkCells) {
                    Box(
                        modifier = Modifier
                            .offset(x = startX + step * col, y = startY + step * row)
                            .size(circle)
                            .clip(CircleShape)
                            .background(blush),
                    )
                }

                // Orange badge circle with perfectly centered Room soundwave icon.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset(x = startX + step * 2, y = startY + step * 1)
                        .size(circle)
                        .clip(CircleShape)
                        .background(Color(0xFFFF6B35)),
                ) {
                    RoomBadgeIcon(
                        tint = Color(0xFF121212),
                        modifier = Modifier.size(circle * 0.46f),
                    )
                }

                // User profile avatar cleanly bounded inside its exact circular grid slot.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset(x = startX + step * 1, y = startY + step * 2)
                        .size(circle)
                        .clip(CircleShape)
                        .background(Color(0xFF282828)),
                ) {
                    if (!profileImage.isNullOrBlank()) {
                        GlideImage(
                            model = profileImage,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                        )
                    } else {
                        Icon(Icons.Default.Person, contentDescription = null, tint = AppText, modifier = Modifier.size(circle * 0.44f))
                    }
                }

                // Subtle bottom blend into lower panel.
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(22.dp)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                1f to Color(0xFF121212),
                            ),
                        ),
                )

                // Overlaid drag handle pill (avoids flat gray strip above mosaic).
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.28f)),
                )

                // High-contrast circular Close button at top-left.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(14.dp)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(onClick = onDismiss),
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.accessibility_navigate_back),
                        tint = AppText,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.room_join_hero_title),
                color = AppText,
                fontFamily = AppSans,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.6).sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.room_intro_subtitle),
                color = AppText,
                fontFamily = AppSans,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.room_join_hero_body),
                color = AppMuted,
                fontFamily = AppSans,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = {
                    com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(context).startScan()
                        .addOnSuccessListener { code ->
                            val raw = code.rawValue.orEmpty()
                            launchRoomJoinFromInput(context, scope, raw, emptyRes = R.string.room_invalid_link, onValidToken = onPromptJoin)
                        }
                        .addOnFailureListener { failed() }
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = AppAccent, contentColor = Color.Black),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.jam_scan), fontFamily = AppSans, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = {
                    val clip = context.getSystemService(android.content.ClipboardManager::class.java)?.primaryClip
                    val raw = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    launchRoomJoinFromInput(context, scope, raw, onValidToken = onPromptJoin)
                },
                shape = CircleShape,
                border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Icon(Icons.Outlined.ContentPaste, contentDescription = null, tint = AppText, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.jam_paste_link), color = AppText, fontFamily = AppSans, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(R.string.room_join_privacy),
                color = AppMuted.copy(alpha = 0.78f),
                fontFamily = AppSans,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 14.dp),
            )
        }
    }
}

@Composable
private fun RoomBadgeIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.11f, cap = StrokeCap.Round)
        // Outer soundwave arcs
        drawArc(
            color = tint,
            startAngle = -55f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = Offset(w * 0.08f, h * 0.08f),
            size = Size(w * 0.84f, h * 0.84f),
            style = stroke,
        )
        drawArc(
            color = tint,
            startAngle = 125f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = Offset(w * 0.08f, h * 0.08f),
            size = Size(w * 0.84f, h * 0.84f),
            style = stroke,
        )
        // Listener head + shoulders silhouette with flat base
        drawCircle(color = tint, radius = w * 0.13f, center = Offset(w * 0.50f, h * 0.37f))
        drawArc(
            color = tint,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(w * 0.24f, h * 0.53f),
            size = Size(w * 0.52f, h * 0.38f),
        )
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun ActiveRoomContent(
    session: JamSession,
    onDismiss: () -> Unit,
    onAddSongs: () -> Unit,
    onLeaveOrEnd: () -> Unit,
) {
    val jam = MyspotiRuntime.api.jam
    val scope = rememberCoroutineScope()
    val state = Graph.currentSongState
    val q by SongPlayer.engineQueue
    val playing = state.playingState.value
    val shuffle = state.shuffle.value
    val repeatMode = SongPlayer.repeatMode.value
    val nowContextName = SongPlayer.nowPlaying.value.contextName.ifBlank { q.nextUpLabel }

    val hostName = remember(session) {
        session.members.firstOrNull { it.host }?.name?.takeIf { it.isNotBlank() }
            ?: session.members.firstOrNull()?.name?.takeIf { it.isNotBlank() }
            ?: ""
    }
    val roomTitle = if (hostName.isNotBlank()) {
        stringResource(R.string.room_named, hostName.substringBefore(' '))
    } else {
        stringResource(R.string.jam_title)
    }
    val hostMember = remember(session) { session.members.firstOrNull { it.host } ?: session.members.firstOrNull() }
    var allowParticipantControl by remember(session.id, session.queueOnly) { mutableStateOf(!session.queueOnly) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.95f)
            .background(
                Brush.verticalGradient(
                    0f to Color(0xFF14351F),
                    0.22f to RoomSurface,
                    1f to Color(0xFF121212),
                ),
            )
            .navigationBarsPadding(),
    ) {
        // Header: drag pill + X + active device badge + Room title + avatar stack & Leave/End pill.
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 10.dp, bottom = 2.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f)),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                IconButton(onClick = onDismiss, modifier = Modifier.offset(x = (-12).dp)) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.accessibility_navigate_back), tint = AppText)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(activeDeviceIcon(), contentDescription = null, tint = AppAccent, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text(activeDeviceLabel(), color = AppAccent, fontFamily = AppSans, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = roomTitle,
                color = AppText,
                fontFamily = AppSans,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (session.members.isNotEmpty()) {
                    RoomAvatarCluster(members = session.members, avatarSize = 34.dp)
                }
                OutlinedPill(
                    label = stringResource(if (session.isHost) R.string.room_end_button else R.string.jam_leave),
                    onClick = onLeaveOrEnd,
                )
            }
            if (session.isHost) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.room_let_others_control),
                        color = AppText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = allowParticipantControl,
                        onCheckedChange = { enabled ->
                            allowParticipantControl = enabled
                            scope.launch { runCatching { jam.setParticipantVolumeControl(enabled) } }
                        },
                    )
                }
            } else {
                Text(
                    text = stringResource(if (session.listensHere) R.string.jam_plays_here else R.string.jam_plays_on_host),
                    color = AppMuted,
                    fontSize = 12.5.sp,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Scrollable Now playing + Next in Queue + Next from list.
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            item(key = "now_playing_header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.room_now_playing),
                        color = AppText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(AppAccent)
                            .clickable(onClick = onAddSongs)
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.room_add_songs), color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            q.current?.let { current ->
                item(key = "now_playing_song") {
                    RoomTrackRow(
                        song = current,
                        showArtwork = true,
                        adderAvatar = null,
                        onClick = {},
                    )
                }
            }

            if (q.queued.isNotEmpty()) {
                item(key = "next_in_queue_header") {
                    Text(
                        text = stringResource(R.string.room_next_in_queue),
                        color = AppText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp),
                    )
                }
                items(q.queued, key = { "q_${it.uid}_${it.uri}" }) { item ->
                    RoomTrackRow(
                        song = item.song,
                        showArtwork = false,
                        adderAvatar = hostMember,
                        onClick = { SongPlayer.playSong(item.uri) },
                    )
                }
            }

            if (q.nextUp.isNotEmpty()) {
                item(key = "next_from_header") {
                    Text(
                        text = if (nowContextName.isNotBlank()) stringResource(R.string.room_next_from, nowContextName) else stringResource(R.string.room_next_up_fallback),
                        color = AppText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp),
                    )
                }
                items(q.nextUp.take(20), key = { "u_${it.uid}_${it.uri}" }) { item ->
                    RoomTrackRow(
                        song = item.song,
                        showArtwork = false,
                        adderAvatar = null,
                        onClick = { SongPlayer.playSong(item.uri) },
                    )
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }

        // Bottom Room transport bar matching Spotify's dark transport controls.
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF121212))
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            IconButton(onClick = {
                SongPlayer.setShuffle(!shuffle)
                state.shuffle.value = !shuffle
            }) {
                Icon(
                    painter = painterResource(if (shuffle) R.drawable.ic_shuffle_smart_active else R.drawable.ic_player_shuffle),
                    contentDescription = stringResource(R.string.play_mode_item_shuffle_title),
                    tint = if (shuffle) AppAccent else AppText,
                    modifier = Modifier.size(24.dp),
                )
            }
            IconButton(onClick = { SongPlayer.previous() }) {
                Icon(
                    Icons.Default.SkipPrevious,
                    contentDescription = stringResource(R.string.np_content_desc_prev),
                    tint = AppText,
                    modifier = Modifier.size(32.dp),
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable { if (playing) SongPlayer.pause() else SongPlayer.play() },
            ) {
                Icon(
                    if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (playing) stringResource(R.string.content_description_pause_button) else stringResource(R.string.content_description_play_button),
                    tint = Color.Black,
                    modifier = Modifier.size(32.dp),
                )
            }
            IconButton(onClick = { SongPlayer.next() }) {
                Icon(
                    Icons.Default.SkipNext,
                    contentDescription = stringResource(R.string.np_content_desc_next),
                    tint = AppText,
                    modifier = Modifier.size(32.dp),
                )
            }
            IconButton(onClick = { SongPlayer.cycleRepeat() }) {
                when (repeatMode) {
                    2 -> Icon(
                        imageVector = RepeatIcons.repeatOne,
                        contentDescription = stringResource(R.string.np_content_desc_repeat),
                        tint = AppAccent,
                        modifier = Modifier.size(24.dp),
                    )
                    3 -> Icon(
                        imageVector = RepeatIcons.once,
                        contentDescription = stringResource(R.string.np_content_desc_repeat),
                        tint = AppAccent,
                        modifier = Modifier.size(24.dp),
                    )
                    else -> Icon(
                        painter = painterResource(R.drawable.ic_repeat),
                        contentDescription = stringResource(R.string.np_content_desc_repeat),
                        tint = if (repeatMode != 0) AppAccent else AppText,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun RoomTrackRow(
    song: SongsModel,
    showArtwork: Boolean,
    adderAvatar: JamMember?,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 9.dp),
    ) {
        if (showArtwork) {
            GlideImage(
                model = song.coverUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)),
            )
            Spacer(Modifier.width(12.dp))
        } else {
            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .size(18.dp)
                    .border(1.5.dp, AppMuted.copy(alpha = 0.7f), CircleShape),
            )
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                color = AppText,
                fontSize = 15.sp,
                fontWeight = if (showArtwork) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = song.singer,
                color = AppMuted,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (adderAvatar != null) {
            Spacer(Modifier.width(8.dp))
            RoomMemberAvatar(member = adderAvatar, size = 22.dp)
        }
        Spacer(Modifier.width(10.dp))
        Icon(Icons.Default.DragHandle, contentDescription = null, tint = AppMuted, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun OutlinedPill(label: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(CircleShape)
            .border(1.dp, AppMuted.copy(alpha = 0.55f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
    ) {
        Text(label, color = AppText, fontFamily = AppSans, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Overlapping participant circles with `+N` overflow badge, matching Spotify Room headers. */
@Composable
internal fun RoomAvatarCluster(members: List<JamMember>, avatarSize: Dp) {
    val visible = members.take(3)
    val overflow = (members.size - visible.size).coerceAtLeast(0)
    Row(verticalAlignment = Alignment.CenterVertically) {
        visible.forEachIndexed { idx, m ->
            Box(
                modifier = Modifier
                    .offset(x = (-8 * idx).dp)
                    .zIndex((visible.size - idx).toFloat())
                    .border(2.dp, Color(0xFF141815), CircleShape),
            ) {
                RoomMemberAvatar(member = m, size = avatarSize)
            }
        }
        if (overflow > 0) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .offset(x = (-8 * visible.size).dp)
                    .size(avatarSize)
                    .border(2.dp, Color(0xFF141815), CircleShape)
                    .clip(CircleShape)
                    .background(AppAccent),
            ) {
                Text("+$overflow", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun RoomMemberAvatar(member: JamMember?, size: Dp) {
    if (!member?.imageUrl.isNullOrBlank()) {
        GlideImage(
            model = member!!.imageUrl,
            contentDescription = member.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(CircleShape),
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(size).clip(CircleShape).background(tone(0xFF3A443C)),
        ) {
            val initial = member?.name?.firstOrNull()?.uppercaseChar()?.toString()
            if (!initial.isNullOrBlank()) {
                Text(initial, color = AppText, fontSize = (size.value * 0.44f).sp, fontWeight = FontWeight.Bold)
            } else {
                Icon(Icons.Default.Person, contentDescription = null, tint = AppText, modifier = Modifier.size(size * 0.55f))
            }
        }
    }
}

/**
 * Join confirmation modal ("Join <Host>'s Room?") shown when opening a Room link,
 * scanning a Room QR code, or pasting a link.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomJoinPromptSheet(
    joinInput: String,
    onJoined: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val jam = MyspotiRuntime.api.jam
    val session by jam.session.collectAsState()
    var joining by remember { mutableStateOf(false) }
    var validatedToken by remember(joinInput) { mutableStateOf<String?>(null) }

    LaunchedEffect(joinInput) {
        val token = RoomLinks.token(joinInput)
        if (token.isNullOrBlank()) {
            android.widget.Toast.makeText(context, context.getString(R.string.room_invalid_link), android.widget.Toast.LENGTH_SHORT).show()
            onDismiss()
        } else {
            validatedToken = token
        }
    }
    val activeToken = validatedToken ?: return

    val hostName = session?.members?.firstOrNull { it.host }?.name?.takeIf { it.isNotBlank() }

    LookSheet(onDismissRequest = onDismiss, containerColor = RoomSheetBg) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            val previewMembers = session?.members.orEmpty()
            if (previewMembers.isNotEmpty()) {
                RoomAvatarCluster(members = previewMembers, avatarSize = 52.dp)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoomMemberAvatar(member = null, size = 50.dp)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .offset(x = (-10).dp)
                            .size(50.dp)
                            .border(2.dp, Color(0xFF212421), CircleShape)
                            .clip(CircleShape)
                            .background(AppAccent),
                    ) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = Color.Black, modifier = Modifier.size(22.dp))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = if (hostName != null) stringResource(R.string.room_join_prompt_title, hostName.substringBefore(' '))
                else stringResource(R.string.room_join_prompt_generic),
                color = AppText,
                fontFamily = AppSans,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(activeDeviceIcon(), contentDescription = null, tint = AppAccent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.room_listening_on, activeDeviceLabel()),
                    color = AppAccent,
                    fontFamily = AppSans,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(22.dp))
            Button(
                enabled = !joining,
                onClick = {
                    joining = true
                    scope.launch {
                        val err = runCatching { jam.join(activeToken) }.exceptionOrNull()
                        joining = false
                        if (err == null) {
                            onJoined()
                        } else {
                            AppLog.d("room: join failed: ${err.message}")
                            android.widget.Toast.makeText(context, context.getString(R.string.jam_failed), android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = AppAccent, contentColor = Color.Black),
                modifier = Modifier.height(48.dp).width(160.dp),
            ) {
                if (joining) {
                    CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                    Text(stringResource(R.string.room_join_button), fontFamily = AppSans, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.padding(top = 6.dp)) {
                Text(stringResource(R.string.room_not_now), color = AppText, fontFamily = AppSans, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.room_join_privacy),
                color = AppMuted,
                fontFamily = AppSans,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

/** Inline song finder inside Room when tapping `+ Add songs`. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalGlideComposeApi::class)
@Composable
private fun AddSongsToRoomSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var tracks by remember { mutableStateOf<List<app.myspoti.api.Track>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isBlank()) {
            tracks = emptyList()
            loading = false
            return@LaunchedEffect
        }
        delay(260L)
        loading = true
        tracks = withContext(Dispatchers.IO) {
            runCatching { MyspotiRuntime.api.search.tracks(q, limit = 25).items }.getOrDefault(emptyList())
        }
        loading = false
    }

    LookSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = RoomSheetBg,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .navigationBarsPadding(),
        ) {
            Text(
                text = stringResource(R.string.room_add_songs),
                color = AppText,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tone(0xFF2E322E))
                    .padding(horizontal = 12.dp),
            ) {
                Icon(painterResource(R.drawable.ic_search_big), contentDescription = null, tint = AppText, modifier = Modifier.size(20.dp))
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.room_add_songs_hint), color = AppMuted) },
                    textStyle = androidx.compose.material3.LocalTextStyle.current.copy(color = AppText, fontSize = 15.sp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (loading) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AppAccent, modifier = Modifier.size(28.dp))
                }
            }
            LazyColumn(Modifier.weight(1f)) {
                items(tracks, key = { it.uri }) { track ->
                    val cover = spotifyImageUrl(track.album?.images?.firstOrNull()?.url).orEmpty()
                    val artistLine = track.artists.joinToString(", ") { it.name }
                    val trackId = track.uri.substringAfterLast(':')
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                SongPlayer.addToQueue(trackId)
                                android.widget.Toast.makeText(context, context.getString(R.string.room_added_toast), android.widget.Toast.LENGTH_SHORT).show()
                            }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                    ) {
                        GlideImage(
                            model = cover,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(6.dp)),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(track.name, color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(artistLine, color = AppMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.Default.Add, contentDescription = stringResource(R.string.room_add_songs), tint = AppAccent)
                    }
                }
            }
        }
    }
}

/** Validates a pasted or scanned Room link before opening [RoomJoinPromptSheet]. */
internal fun launchRoomJoinFromInput(
    context: Context,
    scope: kotlinx.coroutines.CoroutineScope,
    raw: String,
    emptyRes: Int = R.string.room_clipboard_empty,
    onValidToken: (String) -> Unit,
) {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) {
        android.widget.Toast.makeText(context, context.getString(emptyRes), android.widget.Toast.LENGTH_SHORT).show()
        return
    }
    if (!RoomLinks.looksLikeRoomLink(trimmed)) {
        android.widget.Toast.makeText(context, context.getString(R.string.room_invalid_link), android.widget.Toast.LENGTH_SHORT).show()
        return
    }
    scope.launch {
        val token = RoomLinks.token(trimmed)
        if (token.isNullOrBlank()) {
            android.widget.Toast.makeText(context, context.getString(R.string.room_invalid_link), android.widget.Toast.LENGTH_SHORT).show()
        } else {
            onValidToken(token)
        }
    }
}

/** Room codes: `open.spotify.com/socialsession/<token>`, or a spotify.link / spoti.fi short link to it. */
internal object RoomLinks {
    private val http get() = com.music.spotui.data.api.AppHttp.client(timeoutMs = 5_000L, followRedirects = true)

    fun looksLikeRoomLink(raw: String): Boolean =
        raw.contains("socialsession", ignoreCase = true) ||
            raw.contains("spotify.link/", ignoreCase = true) ||
            raw.contains("spoti.fi/", ignoreCase = true)

    suspend fun token(raw: String): String? {
        val url = if (raw.contains("spotify.link") || raw.contains("spoti.fi")) resolve(raw) ?: raw else raw
        Regex("socialsession/([A-Za-z0-9_-]+)").find(url)?.let { return it.groupValues[1] }
        Regex("spotify:socialsession:([A-Za-z0-9_-]+)").find(url)?.let { return it.groupValues[1] }
        return null
    }

    private suspend fun resolve(link: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(okhttp3.Request.Builder().url(link).header("user-agent", "Mozilla/5.0").build()).execute().use { r ->
                val final = r.request.url.toString()
                if (final.contains("socialsession")) final
                else Regex("https://open\\.spotify\\.com/socialsession/[A-Za-z0-9_-]+").find(r.body.string())?.value ?: final
            }
        }.getOrNull()
    }
}
