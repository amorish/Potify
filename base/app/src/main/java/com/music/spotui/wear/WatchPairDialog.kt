/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.wear

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Dialog showing a temporary 6-digit PIN and local Wi-Fi IP:port so a Wear OS watch can pair
 * straight over Wi-Fi without needing the Wear OS by Google companion app.
 */
@Composable
fun WatchPairDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pairing by WatchLan.pairing.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    fun regenerate() {
        error = null
        scope.launch {
            val started = withContext(Dispatchers.IO) { WatchLan.startPairing(context) }
            if (started == null) error = "Connect this phone to Wi-Fi first."
        }
    }

    DisposableEffect(Unit) {
        regenerate()
        onDispose { WatchLan.stopPairing() }
    }

    LaunchedEffect(pairing?.expiresAtMs, pairing?.paired, pairing?.locked) {
        while (pairing != null && pairing?.paired != true && pairing?.locked != true) {
            nowMs = System.currentTimeMillis()
            if (nowMs >= (pairing?.expiresAtMs ?: 0L)) break
            delay(1_000L)
        }
    }

    val cur = pairing
    val remainingSec = cur?.let { ((it.expiresAtMs - nowMs) / 1_000L).coerceAtLeast(0L) } ?: 0L
    val addr = cur?.let {
        if (it.port == WatchLan.DEFAULT_PAIR_PORT) it.host else "${it.host}:${it.port}"
    }.orEmpty()
    val prettyCode = cur?.code?.let { if (it.length == 6) "${it.take(3)} ${it.drop(3)}" else it }.orEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1F1F1F),
        titleContentColor = Color.White,
        textContentColor = Color(0xFFB3B3B3),
        title = { Text("Pair watch", fontWeight = FontWeight.Bold) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                when {
                    error != null -> Text(error!!, color = Color(0xFFF15E6C), textAlign = TextAlign.Center)
                    cur == null -> Text("Starting Wi-Fi pairing…", textAlign = TextAlign.Center)
                    cur.paired -> {
                        Text(
                            "Watch paired!",
                            color = Color(0xFF1ED760),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Your watch can now sync your Library, Likes, Lyrics, and extensions over Wi-Fi.",
                            textAlign = TextAlign.Center,
                        )
                    }
                    cur.locked -> Text(
                        "Locked after too many wrong attempts. Tap New code to try again.",
                        color = Color(0xFFF15E6C),
                        textAlign = TextAlign.Center,
                    )
                    else -> {
                        Text(
                            "On your watch, tap Pair by Wi-Fi and enter:",
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(12.dp))
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF121212))
                                .padding(vertical = 12.dp, horizontal = 10.dp),
                        ) {
                            Text("Phone IP", style = MaterialTheme.typography.labelSmall, color = Color(0xFFB3B3B3))
                            Text(addr, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(10.dp))
                            Text("6-digit code", style = MaterialTheme.typography.labelSmall, color = Color(0xFFB3B3B3))
                            Text(prettyCode, color = Color(0xFF1ED760), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.Center) {
                            Text(
                                "Expires in %d:%02d".format(remainingSec / 60L, remainingSec % 60L),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFB3B3B3),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (cur?.paired == true) {
                TextButton(onClick = onDismiss) { Text("Done", color = Color(0xFF1ED760)) }
            } else {
                TextButton(onClick = { regenerate() }) { Text("New code", color = Color(0xFF1ED760)) }
            }
        },
        dismissButton = {
            if (cur?.paired != true) {
                TextButton(onClick = onDismiss) { Text("Close", color = Color.White) }
            }
        },
    )
}
