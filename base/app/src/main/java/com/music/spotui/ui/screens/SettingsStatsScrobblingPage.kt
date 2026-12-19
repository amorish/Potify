package com.music.spotui.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import com.music.spotui.data.local.ListenHistory
import com.music.spotui.data.local.ListenHistoryImportExport
import com.music.spotui.data.local.ListenLedgerDb
import com.music.spotui.data.scrobble.ScrobbleManager
import com.music.spotui.data.scrobble.ScrobbleSecretStore
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppDestructive
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppOnAccent
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings > Listening Stats & Scrobbling:
 * - Profile stats card toggle
 * - Opt-in ListenBrainz & Last.fm scrobbling (user-supplied credentials encrypted via Android Keystore)
 * - Spotify Extended Streaming History / Google Takeout YT Music imports
 * - Audioaura JSON backup export & restore
 */
@Composable
internal fun SettingsStatsScrobblingPage() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var ledgerCount by remember { mutableIntStateOf(0) }
    var statusText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    var lbTokenInput by remember { mutableStateOf("") }
    var lbConfigured by remember { mutableStateOf(ScrobbleSecretStore.has(ScrobbleSecretStore.KEY_LB_TOKEN)) }

    var fmApiKey by remember { mutableStateOf("") }
    var fmApiSecret by remember { mutableStateOf("") }
    var fmUser by remember { mutableStateOf(ScrobbleSecretStore.get(ScrobbleSecretStore.KEY_LASTFM_USERNAME)) }
    var fmPass by remember { mutableStateOf("") }
    var fmConfigured by remember {
        mutableStateOf(ScrobbleSecretStore.has(ScrobbleSecretStore.KEY_LASTFM_SESSION_KEY))
    }

    LaunchedEffect(Unit) {
        ledgerCount = withContext(Dispatchers.IO) { ListenLedgerDb.count() }
    }

    fun refreshCount() {
        scope.launch { ledgerCount = withContext(Dispatchers.IO) { ListenLedgerDb.count() } }
    }

    val importSpotify = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val res = runCatching { ListenHistoryImportExport.importSpotifyUri(ctx, uri) }
            busy = false
            res.onSuccess {
                statusText = ctx.getString(R.string.aa_stats_import_done, it.inserted, it.parsed, it.sourceLabel)
                refreshCount()
            }.onFailure {
                statusText = it.message ?: ctx.getString(R.string.aa_stats_import_failed)
            }
        }
    }

    val importYouTube = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val res = runCatching { ListenHistoryImportExport.importYouTubeTakeoutUri(ctx, uri) }
            busy = false
            res.onSuccess {
                statusText = ctx.getString(R.string.aa_stats_import_done, it.inserted, it.parsed, it.sourceLabel)
                refreshCount()
            }.onFailure {
                statusText = it.message ?: ctx.getString(R.string.aa_stats_import_failed)
            }
        }
    }

    val importBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val res = runCatching { ListenHistoryImportExport.importBackupUri(ctx, uri) }
            busy = false
            res.onSuccess {
                statusText = ctx.getString(R.string.aa_stats_import_done, it.inserted, it.parsed, it.sourceLabel)
                refreshCount()
            }.onFailure {
                statusText = it.message ?: ctx.getString(R.string.aa_stats_import_failed)
            }
        }
    }

    val exportBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val res = runCatching { ListenHistoryImportExport.exportBackupUri(ctx, uri) }
            busy = false
            res.onSuccess { count ->
                statusText = ctx.getString(R.string.aa_stats_export_done, count)
            }.onFailure {
                statusText = it.message ?: ctx.getString(R.string.aa_stats_import_failed)
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = tone(0xFF242424),
            title = { Text(stringResource(R.string.aa_stats_clear_title), color = AppText, fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.aa_stats_clear_detail), color = AppMuted) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    scope.launch(Dispatchers.IO) {
                        ListenHistory.clear()
                        ListenLedgerDb.clearAccount()
                        withContext(Dispatchers.Main) {
                            ledgerCount = 0
                            statusText = ctx.getString(R.string.aa_stats_cleared)
                        }
                    }
                }) { Text(stringResource(R.string.aa_stats_clear_confirm), color = AppDestructive) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel), color = AppText) }
            },
        )
    }

    Section(R.string.aa_stats_section_profile)
    SettingsCard {
        OptionRow(
            label = stringResource(R.string.aa_stats_profile_card_title),
            detail = stringResource(R.string.aa_stats_profile_card_detail),
            checked = ScrobbleManager.profileStatsVisible,
            onChecked = { ScrobbleManager.setProfileStatsVisible(ctx, it) },
        )
    }

    Section(R.string.aa_stats_section_scrobble)
    SettingsCard {
        OptionRow(
            label = stringResource(R.string.aa_scrobble_lb_title),
            detail = stringResource(
                if (lbConfigured) R.string.aa_scrobble_lb_configured else R.string.aa_scrobble_lb_detail,
            ),
            checked = ScrobbleManager.listenBrainzEnabled,
            onChecked = { ScrobbleManager.setListenBrainzEnabled(ctx, it) },
        )
        AnimatedVisibility(
            visible = ScrobbleManager.listenBrainzEnabled,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                OutlinedTextField(
                    value = lbTokenInput,
                    onValueChange = { lbTokenInput = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text(stringResource(R.string.aa_scrobble_lb_token_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !busy && lbTokenInput.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = AppAccent, contentColor = AppOnAccent),
                        shape = RoundedCornerShape(50),
                        onClick = {
                            busy = true
                            val token = lbTokenInput.trim()
                            scope.launch {
                                val res = ScrobbleManager.validateListenBrainzToken(token)
                                busy = false
                                res.onSuccess { user ->
                                    ScrobbleSecretStore.put(ScrobbleSecretStore.KEY_LB_TOKEN, token)
                                    lbConfigured = true
                                    lbTokenInput = ""
                                    statusText = "ListenBrainz connected ($user)"
                                }.onFailure {
                                    statusText = it.message ?: "ListenBrainz validation failed"
                                }
                            }
                        },
                    ) { Text(stringResource(R.string.aa_scrobble_save_test)) }
                    if (lbConfigured) {
                        OutlinedButton(
                            shape = RoundedCornerShape(50),
                            onClick = {
                                ScrobbleSecretStore.clear(ScrobbleSecretStore.KEY_LB_TOKEN)
                                ScrobbleManager.setListenBrainzEnabled(ctx, false)
                                lbConfigured = false
                                statusText = "ListenBrainz token cleared"
                            },
                        ) { Text(stringResource(R.string.aa_scrobble_clear)) }
                    }
                }
            }
        }
        SettingsCardDivider()
        OptionRow(
            label = stringResource(R.string.aa_scrobble_lastfm_title),
            detail = stringResource(
                if (fmConfigured) R.string.aa_scrobble_lastfm_configured else R.string.aa_scrobble_lastfm_detail,
                fmUser.ifBlank { "account" },
            ),
            checked = ScrobbleManager.lastFmEnabled,
            onChecked = { ScrobbleManager.setLastFmEnabled(ctx, it) },
        )
        AnimatedVisibility(
            visible = ScrobbleManager.lastFmEnabled,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                OutlinedTextField(
                    value = fmApiKey,
                    onValueChange = { fmApiKey = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.aa_scrobble_lastfm_key_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = fmApiSecret,
                    onValueChange = { fmApiSecret = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text(stringResource(R.string.aa_scrobble_lastfm_secret_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = fmUser,
                    onValueChange = { fmUser = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.aa_scrobble_lastfm_user_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = fmPass,
                    onValueChange = { fmPass = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text(stringResource(R.string.aa_scrobble_lastfm_pass_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !busy && fmApiKey.isNotBlank() && fmApiSecret.isNotBlank() && fmUser.isNotBlank() && fmPass.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = AppAccent, contentColor = AppOnAccent),
                        shape = RoundedCornerShape(50),
                        onClick = {
                            busy = true
                            scope.launch {
                                val res = ScrobbleManager.authenticateLastFm(fmApiKey, fmApiSecret, fmUser, fmPass)
                                busy = false
                                res.onSuccess { name ->
                                    fmConfigured = true
                                    fmUser = name
                                    fmApiKey = ""
                                    fmApiSecret = ""
                                    fmPass = ""
                                    statusText = "Last.fm connected ($name)"
                                }.onFailure {
                                    statusText = it.message ?: "Last.fm auth failed"
                                }
                            }
                        },
                    ) { Text(stringResource(R.string.aa_scrobble_sign_in)) }
                    if (fmConfigured) {
                        OutlinedButton(
                            shape = RoundedCornerShape(50),
                            onClick = {
                                ScrobbleSecretStore.clear(ScrobbleSecretStore.KEY_LASTFM_API_KEY)
                                ScrobbleSecretStore.clear(ScrobbleSecretStore.KEY_LASTFM_API_SECRET)
                                ScrobbleSecretStore.clear(ScrobbleSecretStore.KEY_LASTFM_SESSION_KEY)
                                ScrobbleSecretStore.clear(ScrobbleSecretStore.KEY_LASTFM_USERNAME)
                                ScrobbleManager.setLastFmEnabled(ctx, false)
                                fmConfigured = false
                                fmUser = ""
                                statusText = "Last.fm credentials cleared"
                            },
                        ) { Text(stringResource(R.string.aa_scrobble_clear)) }
                    }
                }
            }
        }
        SettingsCardDivider()
        OptionRow(
            label = stringResource(R.string.aa_scrobble_include_yt),
            detail = stringResource(R.string.aa_scrobble_include_yt_detail),
            checked = ScrobbleManager.includeYouTube,
            onChecked = { ScrobbleManager.setIncludeYouTube(ctx, it) },
        )
        SettingsCardDivider()
        OptionRow(
            label = stringResource(R.string.aa_scrobble_include_offline),
            detail = stringResource(R.string.aa_scrobble_include_offline_detail),
            checked = ScrobbleManager.includeOffline,
            onChecked = { ScrobbleManager.setIncludeOffline(ctx, it) },
        )
        SettingsCardDivider()
        SettingsNavRow(
            title = stringResource(R.string.aa_scrobble_flush_title, ScrobbleManager.pendingCount),
            detail = ScrobbleManager.lastStatusMessage.ifBlank { stringResource(R.string.aa_scrobble_flush_detail) },
            onClick = {
                if (busy) return@SettingsNavRow
                busy = true
                scope.launch {
                    val sent = ScrobbleManager.flushQueue()
                    busy = false
                    Toast.makeText(ctx, "Synced $sent scrobble(s)", Toast.LENGTH_SHORT).show()
                }
            },
        )
    }

    Section(R.string.aa_stats_section_imports)
    SettingsCard {
        SettingsNavRow(
            title = stringResource(R.string.aa_stats_import_spotify),
            detail = stringResource(R.string.aa_stats_import_spotify_detail),
            onClick = { importSpotify.launch(arrayOf("application/json", "application/zip", "*/*")) },
        )
        SettingsCardDivider()
        SettingsNavRow(
            title = stringResource(R.string.aa_stats_import_youtube),
            detail = stringResource(R.string.aa_stats_import_youtube_detail),
            onClick = { importYouTube.launch(arrayOf("application/json", "*/*")) },
        )
        SettingsCardDivider()
        SettingsNavRow(
            title = stringResource(R.string.aa_stats_export_backup),
            detail = stringResource(R.string.aa_stats_export_backup_detail, ledgerCount),
            onClick = { exportBackup.launch("audioaura-listening-backup.json") },
        )
        SettingsCardDivider()
        SettingsNavRow(
            title = stringResource(R.string.aa_stats_import_backup),
            detail = stringResource(R.string.aa_stats_import_backup_detail),
            onClick = { importBackup.launch(arrayOf("application/json", "*/*")) },
        )
        SettingsCardDivider()
        SettingsNavRow(
            title = stringResource(R.string.aa_stats_clear_title),
            detail = stringResource(R.string.aa_stats_clear_detail),
            onClick = { confirmClear = true },
        )
    }

    if (statusText.isNotBlank()) {
        Text(
            text = statusText,
            color = AppAccent,
            fontSize = 12.5.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
    }
    Text(
        text = stringResource(R.string.aa_stats_scrobble_note),
        color = AppMuted,
        fontSize = 12.sp,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
    )
}
