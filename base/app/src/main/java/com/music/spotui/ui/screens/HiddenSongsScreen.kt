package com.music.spotui.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import app.myspoti.engine.R
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.music.spotui.data.preferences.BlockedArtists
import com.music.spotui.data.preferences.HiddenSongs
import com.music.spotui.ui.components.animatedFilterRow
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppBackground
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.tone
import kotlinx.coroutines.launch

/**
 * Settings > Hidden songs & blocked artists: songs marked "Not interested" ([HiddenSongs]) and
 * artists blocked from playback, radio, Smart Shuffle and Clips ([BlockedArtists]).
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun HiddenSongsScreen(navController: NavController) {
    val context = LocalContext.current
    val songs = HiddenSongs.songs
    val blocked = BlockedArtists.artists
    Column(Modifier.fillMaxSize().background(com.music.spotui.ui.theme.PageFill).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clickable { navController.popBackStack() }, contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.accessibility_navigate_back), tint = AppText)
            }
            Text(stringResource(R.string.hidden_songs_title), color = AppText, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        val reduce = com.music.spotui.ui.look.rememberReduceMotion()
        androidx.compose.animation.Crossfade(
            targetState = songs.isEmpty() && blocked.isEmpty(),
            animationSpec = if (reduce) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween(com.music.spotui.ui.components.Motion.CONTENT_MS),
            label = "hiddenSongsEmpty",
            modifier = Modifier.weight(1f),
        ) { empty ->
        if (empty) Text(
            stringResource(R.string.hidden_songs_empty), color = AppMuted, fontSize = 14.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(32.dp),
        ) else LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Top) {
            if (blocked.isNotEmpty()) {
                item(key = "blocked-artists-hdr") {
                    Text(
                        stringResource(R.string.blocked_artists_heading),
                        color = AppMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = animatedFilterRow()
                            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
                    )
                }
                items(blocked, key = { "artist:${it.id}|${it.name}" }) { a ->
                    Row(
                        modifier = animatedFilterRow()
                            .fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (a.imageUri.isNotBlank()) {
                            GlideImage(
                                model = a.imageUri, contentDescription = "", contentScale = ContentScale.Crop,
                                modifier = Modifier.size(48.dp).clip(CircleShape),
                            )
                        } else {
                            Box(Modifier.size(48.dp).clip(CircleShape).background(tone(0xFF282828)), contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.Person, contentDescription = null, tint = AppMuted)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.name, color = AppText, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(stringResource(R.string.artist_label), color = AppMuted, fontSize = 13.sp, maxLines = 1)
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            stringResource(R.string.blocked_artist_unblock), color = AppAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable {
                                BlockedArtists.unblock(context, a.id, a.name)
                                if (a.id.isNotBlank()) {
                                    app.myspoti.host.android.MyspotiRuntime.scope.launch {
                                        runCatching { app.myspoti.host.android.MyspotiRuntime.api.extras.setArtistBanned("spotify:artist:${a.id}", false) }
                                    }
                                }
                            }.padding(8.dp),
                        )
                    }
                }
            }
            if (songs.isNotEmpty()) {
                item(key = "hidden-songs-hdr") {
                    Text(
                        stringResource(R.string.hidden_songs_title),
                        color = AppMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = animatedFilterRow()
                            .padding(start = 16.dp, end = 16.dp, top = if (blocked.isNotEmpty()) 16.dp else 12.dp, bottom = 6.dp),
                    )
                }
                items(songs, key = { it.id }) { s ->
                    Row(
                        modifier = animatedFilterRow()
                            .fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlideImage(
                            model = s.coverUri, contentDescription = "", contentScale = ContentScale.Crop,
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.title, color = AppText, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(s.singer, color = AppMuted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            stringResource(R.string.show_song_again), color = AppAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { HiddenSongs.show(context, s.id) }.padding(8.dp),
                        )
                    }
                }
            }
        }
        }
    }
}
