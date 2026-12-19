package com.music.spotui.radio.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import com.music.spotui.radio.RadioCustomStreams
import com.music.spotui.radio.RadioPlayer
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppBorder
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppOnAccent
import com.music.spotui.ui.theme.AppSurface
import com.music.spotui.ui.theme.AppText

/**
 * Modal for adding custom MP3/AAC streams, `.m3u8` / HLS playlists, or HTTP cleartext stream URLs.
 */
@Composable
fun AddCustomStreamDialog(
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("") }
    var country by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = AppText,
        unfocusedTextColor = AppText,
        focusedBorderColor = AppAccent,
        unfocusedBorderColor = AppBorder,
        cursorColor = AppAccent,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppSurface,
        title = {
            Text(stringResource(R.string.aa_radio_custom_title), color = AppText, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.aa_radio_custom_name), fontSize = 12.sp) },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; error = false },
                    label = { Text(stringResource(R.string.aa_radio_custom_url), fontSize = 12.sp) },
                    placeholder = { Text("http:// or https://... (.m3u8 / .mp3)", fontSize = 12.sp, color = AppMuted) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    isError = error,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = genre,
                        onValueChange = { genre = it },
                        label = { Text(stringResource(R.string.aa_radio_custom_genre), fontSize = 11.5.sp) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = country,
                        onValueChange = { country = it.take(3) },
                        label = { Text(stringResource(R.string.aa_radio_custom_country), fontSize = 11.5.sp) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.weight(0.75f),
                    )
                }
                if (error) {
                    Text(stringResource(R.string.aa_radio_custom_invalid), color = Color(0xFFF15E6C), fontSize = 12.sp)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel), color = AppMuted)
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = AppAccent, contentColor = AppOnAccent),
                onClick = {
                    val created = RadioCustomStreams.add(
                        name = name,
                        streamUrl = url,
                        genre = genre,
                        countryCode = country,
                    )
                    if (created == null) {
                        error = true
                    } else {
                        Toast.makeText(context, R.string.aa_radio_custom_added, Toast.LENGTH_SHORT).show()
                        RadioPlayer.play(created)
                        onDismiss()
                    }
                },
            ) {
                Text(stringResource(R.string.aa_theme_apply), fontWeight = FontWeight.Bold)
            }
        },
    )
}
