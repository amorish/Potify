package com.music.spotui.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import com.music.spotui.data.preferences.AudioauraFilterPrefs
import com.music.spotui.data.sync.YtMusicSignInActivity
import com.music.spotui.data.sync.YtMusicSyncClient
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppBorder
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppOnAccent
import com.music.spotui.ui.theme.AppSurface
import com.music.spotui.ui.theme.AppText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Non-intrusive YouTube Music sign-in prompt shown in Library / Search only when
 * YouTube source is enabled and the user is currently signed out.
 */
@Composable
fun YouTubeSignInPrompt(modifier: Modifier = Modifier) {
    if (!AudioauraFilterPrefs.showYouTube) return
    val context = LocalContext.current
    var signedIn by remember { mutableStateOf(true) }
    var dismissed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        signedIn = withContext(Dispatchers.IO) {
            runCatching { YtMusicSyncClient.isSignedIn(context) }.getOrDefault(false)
        }
    }

    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        scope.launch {
            signedIn = withContext(Dispatchers.IO) {
                runCatching { YtMusicSyncClient.isSignedIn(context) }.getOrDefault(false)
            }
        }
    }

    if (signedIn || dismissed) return

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(AppSurface)
            .border(1.dp, AppBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        CompactSourceBadge(BadgeKind.YOUTUBE)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.aa_yt_signin_prompt_title),
                color = AppText,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Text(
                text = stringResource(R.string.aa_yt_signin_prompt_detail),
                color = AppMuted,
                fontSize = 11.5.sp,
                maxLines = 2,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.aa_yt_signin_action),
            color = AppOnAccent,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(AppAccent)
                .clickable { launcher.launch(YtMusicSignInActivity.intent(context)) }
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}
