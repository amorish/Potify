package com.music.spotui.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.myspoti.engine.R
import app.myspoti.extensions.Action
import com.music.spotui.extensions.Extensions
import com.music.spotui.ui.navigation.Routes
import com.music.spotui.ui.screens.ExtensionEntryScreen
import com.music.spotui.ui.screens.ExtensionPageScreen
import com.music.spotui.ui.screens.ExtensionScreen
import com.music.spotui.ui.screens.ExtensionsScreen
import com.music.spotui.ui.screens.SourceLook
import com.music.spotui.ui.screens.SourceOrderList
import com.music.spotui.ui.theme.AppSans

/**
 * Extensions on TV: defaults to the **Sources** priority screen (matching mobile Profile → Sources)
 * whenever extensions are installed, with a top toggle pill to switch straight to the full
 * Extensions Store & Installed screen.
 */
@Composable
internal fun TvExtensions() {
    val nav = rememberNavController()
    val registry by Extensions.registry.collectAsState()
    var tab by remember { mutableIntStateOf(if (registry.extensions.isEmpty()) 1 else 0) }
    val id = listOf(navArgument("id") { type = NavType.StringType; defaultValue = "" })
    Column(Modifier.fillMaxSize().background(TvBg).padding(horizontal = 24.dp, vertical = 6.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp, start = 16.dp),
        ) {
            TvFilterChip(
                label = stringResource(R.string.settings_sources_tab),
                selected = tab == 0,
            ) { tab = 0 }
            TvFilterChip(
                label = stringResource(R.string.tv_open_extensions),
                selected = tab == 1,
            ) { tab = 1 }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (tab == 0) {
                NavHost(nav, startDestination = "tv-sources") {
                    composable("tv-sources") {
                        TvSourcesPriority(
                            onOpenExtension = { extId -> nav.navigate("${Routes.Extension.route}/$extId") },
                            onOpenStore = { tab = 1 },
                        )
                    }
                    composable("${Routes.Extension.route}/{id}", arguments = id) { ExtensionScreen(nav, it.arguments?.getString("id").orEmpty()) }
                    composable("${Routes.ExtensionEntry.route}/{id}", arguments = id) { ExtensionEntryScreen(nav, it.arguments?.getString("id").orEmpty()) }
                    composable("extension-page/{id}", arguments = id) { ExtensionPageScreen(nav, it.arguments?.getString("id").orEmpty()) }
                }
            } else {
                NavHost(nav, startDestination = Routes.Extensions.route) {
                    composable(Routes.Extensions.route) { ExtensionsScreen(nav) }
                    composable("${Routes.Extension.route}/{id}", arguments = id) { ExtensionScreen(nav, it.arguments?.getString("id").orEmpty()) }
                    composable("${Routes.ExtensionEntry.route}/{id}", arguments = id) { ExtensionEntryScreen(nav, it.arguments?.getString("id").orEmpty()) }
                    composable("extension-page/{id}", arguments = id) { ExtensionPageScreen(nav, it.arguments?.getString("id").orEmpty()) }
                }
            }
        }
    }
}

@Composable
private fun TvSourcesPriority(
    onOpenExtension: (String) -> Unit,
    onOpenStore: () -> Unit,
) {
    val registry by Extensions.registry.collectAsState()
    val hasAudio = remember(registry) { Extensions.sources(Action.AUDIO_SOURCE).isNotEmpty() }
    val hasDownload = remember(registry) { Extensions.sources(Action.DOWNLOAD_SOURCE).isNotEmpty() }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (!hasAudio && !hasDownload) {
            item("empty") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(TvCard)
                        .padding(20.dp),
                ) {
                    Text(
                        stringResource(R.string.tv_no_audio_ext_summary),
                        fontFamily = AppSans,
                        fontSize = 14.sp,
                        color = Color.White,
                    )
                    Spacer(Modifier.height(12.dp))
                    TvActionPill(null, stringResource(R.string.tv_open_extensions), filledAccent = true, onClick = onOpenStore)
                }
            }
        } else {
            if (hasAudio) {
                item("audio") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(TvCard)
                            .padding(vertical = 14.dp),
                    ) {
                        Text(
                            stringResource(R.string.sources_audio_title),
                            fontFamily = AppSans,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                        )
                        SourceOrderList(
                            action = Action.AUDIO_SOURCE,
                            withAccount = true,
                            look = SourceLook.Classic,
                            onOpen = onOpenExtension,
                            rowPadding = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        )
                    }
                }
            }
            if (hasDownload) {
                item("download") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(TvCard)
                            .padding(vertical = 14.dp),
                    ) {
                        Text(
                            stringResource(R.string.sources_download_title),
                            fontFamily = AppSans,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                        )
                        SourceOrderList(
                            action = Action.DOWNLOAD_SOURCE,
                            withAccount = false,
                            look = SourceLook.Classic,
                            onOpen = onOpenExtension,
                            rowPadding = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}
