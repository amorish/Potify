package com.music.spotui.ui.screens

import androidx.compose.ui.graphics.graphicsLayer

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import app.myspoti.engine.R
import app.myspoti.extensions.Ask
import app.myspoti.extensions.Setting
import app.myspoti.extensions.Store
import app.myspoti.extensions.StoreAction
import com.music.spotui.extensions.ExtensionStore
import com.music.spotui.extensions.ExtensionUpdates
import com.music.spotui.extensions.Extensions
import com.music.spotui.extensions.Grants
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.tone
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * "by <author> · repository by <owner>": the manifest's author is the package's own claim, so it
 * is never shown alone as if verified (a package from a file or an address is "not verified").
 */
@Composable
internal fun authorLine(author: String, repo: String?): String {
    val owner = repo?.let { app.myspoti.extensions.GitHubRepo.parse(it)?.owner }
    return if (owner != null) stringResource(R.string.extension_author_short, author, owner) else stringResource(R.string.update_author_unverified, author)
}

/** Updates from the repository are refused: its host ids changed (re-registered or transferred). */
@Composable
internal fun RepoChangedWarning() {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(Warning.copy(alpha = 0.10f)).padding(12.dp)) {
        Text(stringResource(R.string.update_repo_changed_title), color = Warning, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.update_repo_changed_body), color = AppMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

/** Icon, name, author, version, category, and optional downloads/rating row matching extension detail redesign. */
@Composable
private fun Header(
    id: String,
    name: String,
    author: String,
    repo: String?,
    version: String,
    category: app.myspoti.extensions.Category,
    iconUrl: String?,
    iconBytes: ByteArray?,
    downloadsCount: Long? = null,
    rating: app.myspoti.extensions.Rating? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        ExtIcon(id, name.cleanExtDashes(), iconUrl, iconBytes, 72.dp)
        Column(Modifier.padding(start = 16.dp).weight(1f)) {
            Text(name.cleanExtDashes(), color = AppText, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2)
            Text(authorLine(author, repo), color = Color(0xFFB8C4BC), fontSize = 13.5.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                val versionLabel = if (version.startsWith("v")) version else "v$version"
                ExtPill(versionLabel, Color(0xFFD4D4D4), tone(0xFF282828))
                ExtPill(stringResource(categoryLabel(category)), Color(0xFFD4D4D4), tone(0xFF282828))
                downloadsCount?.takeIf { it > 0 }?.let { d ->
                    val formatted = remember(d) { java.text.NumberFormat.getIntegerInstance().format(d) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Icon(Icons.Rounded.Download, contentDescription = null, tint = AppMuted, modifier = Modifier.size(14.dp))
                        Text(stringResource(R.string.extension_downloads, formatted), color = AppMuted, fontSize = 11.5.sp, maxLines = 1)
                    }
                }
            }
            val ratingText = when {
                rating != null && rating.votes > 0 -> stringResource(
                    R.string.extension_rating,
                    "%.1f".format(app.myspoti.extensions.Ranking.stars(rating)),
                    rating.votes,
                )
                rating != null && rating.issue > 0 -> stringResource(R.string.extension_rating_none)
                else -> stringResource(R.string.extension_rating_unavailable)
            }
            Text(
                text = ratingText,
                color = AppMuted,
                fontSize = 11.5.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** Circular share button paired beside the primary extension CTA. */
@Composable
private fun ShareExtensionButton(name: String, homepage: String?, repo: String?) {
    val ctx = LocalContext.current
    val url = homepage?.takeIf { it.startsWith("https://") }
        ?: repo?.let { "https://github.com/$it" }
    OutlinedButton(
        onClick = {
            val text = if (url != null) "${name.cleanExtDashes()}\n$url" else name.cleanExtDashes()
            val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            runCatching { ctx.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        },
        shape = CircleShape,
        contentPadding = PaddingValues(0.dp),
        border = BorderStroke(1.dp, tone(0xFF3E3E3E)),
        modifier = Modifier.size(46.dp),
    ) {
        Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.action_share_label), tint = AppText, modifier = Modifier.size(20.dp))
    }
}

private data class ExtensionPageTranslation(
    val iconState: TranslationUiState,
    val description: String,
    val changelog: String,
    val translatedWhys: Map<String, String>,
)

@Composable
private fun rememberExtensionPageTranslation(
    description: String,
    changelog: String,
    asks: List<Ask>,
): ExtensionPageTranslation {
    val autoTranslate = com.music.spotui.extensions.ExtensionUpdates.autoTranslate
    val allWhys = remember(asks) { asks.map { it.why }.filter { it.isNotBlank() }.distinct() }
    val eligible = remember(description, changelog, allWhys) {
        val combined = buildString {
            if (description.isNotBlank()) append(description).append('\n')
            if (changelog.isNotBlank()) append(changelog).append('\n')
            allWhys.forEach { append(it).append('\n') }
        }
        com.music.spotui.data.api.LyricTranslate.isLikelyNonEnglish(combined) ||
            (description.isNotBlank() && com.music.spotui.data.api.LyricTranslate.isLikelyNonEnglish(description)) ||
            (changelog.isNotBlank() && com.music.spotui.data.api.LyricTranslate.isLikelyNonEnglish(changelog)) ||
            allWhys.any { com.music.spotui.data.api.LyricTranslate.isLikelyNonEnglish(it) }
    }
    var translatedDesc by remember(description) { mutableStateOf<String?>(null) }
    var translatedChangelog by remember(changelog) { mutableStateOf<String?>(null) }
    var translatedWhys by remember(asks) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var loading by remember(description, changelog, asks) { mutableStateOf(false) }
    val hasCached = translatedDesc != null || translatedChangelog != null || translatedWhys.isNotEmpty()
    LaunchedEffect(description, changelog, asks, autoTranslate, eligible) {
        if (!autoTranslate || !eligible || hasCached) return@LaunchedEffect
        loading = true
        val (nextDesc, nextLog, nextWhys) = coroutineScope {
            val dJob = if (description.isNotBlank()) async { com.music.spotui.data.api.LyricTranslate.translateDescription(description)?.text } else null
            val cJob = if (changelog.isNotBlank()) async { com.music.spotui.data.api.LyricTranslate.translateDescription(changelog)?.text } else null
            val wJobs = allWhys.map { w -> w to async { com.music.spotui.data.api.LyricTranslate.translateDescription(w)?.text } }
            val d = dJob?.await()
            val c = cJob?.await()
            val w = buildMap {
                for ((orig, job) in wJobs) {
                    job.await()?.takeIf { it.isNotBlank() }?.let { put(orig, it) }
                }
            }
            Triple(d, c, w)
        }
        if (nextDesc != null || nextLog != null || nextWhys.isNotEmpty()) {
            translatedDesc = nextDesc
            translatedChangelog = nextLog
            translatedWhys = nextWhys
        }
        loading = false
    }
    val active = autoTranslate && hasCached
    val activeDesc = (if (active && !translatedDesc.isNullOrBlank()) translatedDesc!! else description).cleanExtDashes()
    val activeChangelog = (if (active && !translatedChangelog.isNullOrBlank()) translatedChangelog!! else changelog).cleanExtDashes()
    val activeWhys = if (active) translatedWhys.mapValues { it.value.cleanExtDashes() } else emptyMap()
    val state = TranslationUiState(
        eligible = eligible,
        text = activeDesc,
        translatedActive = active,
        loading = loading,
        toggle = {},
    )
    return ExtensionPageTranslation(state, activeDesc, activeChangelog, activeWhys)
}

/** About section (auto-translated globally when enabled in Extensions). */
@Composable
private fun AboutSection(tr: TranslationUiState) {
    if (tr.text.isBlank()) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    ) {
        Text(stringResource(R.string.extension_about), color = AppText, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
    }
    Text(
        tr.text,
        color = AppText.copy(alpha = 0.88f),
        fontSize = 14.sp,
        lineHeight = 20.sp,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
    )
}

/** Clean collapsible rounded dark card with a single smooth height transition (no double-damping). */
@Composable
private fun CollapsibleCard(
    title: String,
    summary: String? = null,
    defaultExpanded: Boolean = false,
    modifier: Modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    content: @Composable () -> Unit,
) {
    var expanded by remember(title) { mutableStateOf(defaultExpanded) }
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    val chevronRotation by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (reduce) androidx.compose.animation.core.snap()
        else androidx.compose.animation.core.tween(180, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "extCardChevron",
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tone(0xFF191919))
            .border(1.dp, tone(0xFF282828), RoundedCornerShape(14.dp)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, color = AppText, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                if (!summary.isNullOrBlank()) {
                    AnimatedVisibility(
                        visible = !expanded,
                        enter = if (reduce) androidx.compose.animation.EnterTransition.None else
                            expandVertically(androidx.compose.animation.core.tween(160, easing = androidx.compose.animation.core.FastOutSlowInEasing)) +
                                fadeIn(androidx.compose.animation.core.tween(140)),
                        exit = if (reduce) androidx.compose.animation.ExitTransition.None else
                            shrinkVertically(androidx.compose.animation.core.tween(120, easing = androidx.compose.animation.core.FastOutSlowInEasing)) +
                                fadeOut(androidx.compose.animation.core.tween(90)),
                    ) {
                        Text(summary, color = AppMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = AppMuted,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer { rotationZ = chevronRotation },
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = if (reduce) androidx.compose.animation.EnterTransition.None else
                expandVertically(androidx.compose.animation.core.tween(200, easing = androidx.compose.animation.core.FastOutSlowInEasing)) +
                    fadeIn(androidx.compose.animation.core.tween(150)),
            exit = if (reduce) androidx.compose.animation.ExitTransition.None else
                shrinkVertically(androidx.compose.animation.core.tween(160, easing = androidx.compose.animation.core.FastOutSlowInEasing)) +
                    fadeOut(androidx.compose.animation.core.tween(110)),
        ) {
            Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                HorizontalDivider(color = tone(0xFF282828))
                Spacer(Modifier.height(8.dp))
                content()
            }
        }
    }
}

/** Its actions as icons with the author's reasons inside a collapsible card so the page stays compact. */
@Composable
private fun ActionsList(asks: List<Ask>, translatedWhys: Map<String, String> = emptyMap(), defaultExpanded: Boolean = false) {
    if (asks.isEmpty()) return
    val criticalCount = asks.count { it.critical }
    val summary = if (criticalCount > 0) "${asks.size} permissions · $criticalCount critical" else "${asks.size} permissions"
    CollapsibleCard(
        title = stringResource(R.string.actions_title),
        summary = summary,
        defaultExpanded = defaultExpanded,
    ) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            asks.sortedByDescending { it.critical }.forEach { ActionRow(it, whyOverride = translatedWhys[it.why]) }
        }
        if (asks.any { it.critical }) {
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF241A0B))
                    .border(1.dp, Warning.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
                    .padding(10.dp),
            ) {
                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = Warning, modifier = Modifier.size(18.dp).padding(top = 1.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.actions_critical_warning), color = Color(0xFFE5B475), fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
    }
}

@Composable
private fun Detail(label: Int, value: String, mono: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 3.dp)) {
        Text(stringResource(label), color = AppMuted, fontSize = 12.5.sp, modifier = Modifier.width(116.dp))
        Text(value, color = AppText.copy(alpha = 0.85f), fontSize = 12.5.sp, fontFamily = if (mono) FontFamily.Monospace else com.music.spotui.ui.theme.AppSans)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Tags(tags: List<String>) {
    if (tags.isEmpty()) return
    FlowRow(
        Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tags.forEach { raw ->
            val label = remember(raw) {
                raw.replace('-', ' ').replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
            Text(
                label,
                color = Color(0xFFD2D2D2),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(tone(0xFF262626))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun HomepageButton(url: String?) {
    val ctx = LocalContext.current
    url?.takeIf { it.startsWith("https://") }?.let {
        Text(
            stringResource(R.string.extension_visit_homepage),
            color = AppAccent,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) } }
                .padding(horizontal = 8.dp, vertical = 8.dp),
        )
    }
}

// ── A repository's extension, before it is installed ──

@Composable
fun ExtensionEntryScreen(navController: NavController, id: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val registry by Extensions.registry.collectAsState()
    val repos by ExtensionStore.repos.collectAsState()
    val busy by ExtensionStore.busy.collectAsState()
    val ratings by ExtensionStore.ratings.collectAsState()
    val downloads by ExtensionStore.downloads.collectAsState()
    LaunchedEffect(registry.repositories) { ExtensionStore.refresh(registry.repositories) }
    val found = Store.newest(ExtensionStore.read())[id]

    Page(null, navController, title = found?.second?.name?.cleanExtDashes() ?: id, headerGradient = found != null, showTopTitle = found == null) {
        if (found == null) {
            Text(stringResource(R.string.extension_not_listed), color = AppMuted, modifier = Modifier.padding(20.dp))
            return@Page
        }
        val (repo, e) = found
        val installed = registry.find(id)
        val action = Store.action(e, installed?.versionCode, appVersion)
        val m = e.preview()
        e.repo?.let { r -> LaunchedEffect(r) { ExtensionStore.loadDownloads(r) } }
        Header(
            id = e.id,
            name = e.name,
            author = e.author,
            repo = e.repo,
            version = e.version,
            category = e.category(),
            iconUrl = iconOf(repo, e),
            iconBytes = installed?.let { Extensions.pkg(id)?.icon },
            downloadsCount = e.repo?.let { downloads[it] },
            rating = e.repo?.let { ratings[it] },
        )
        e.repo?.let { RateButtons(it) }
        if (action == StoreAction.INCOMPATIBLE) Text(incompatibleLine(e), color = Warning, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        if (action == StoreAction.UPDATE && installed != null) Text(stringResource(R.string.extension_update_from, installed.version, e.version), color = AppMuted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Box(Modifier.weight(1f)) {
                StateButton(action, id in busy, large = true,
                    onInstall = { scope.launch { installFromStore(ctx, repo, e) } },
                    onOpen = { navController.navigate(installedRoute(id)) })
            }
            ShareExtensionButton(e.name, e.homepage, e.repo)
        }
        val pageTranslation = rememberExtensionPageTranslation(e.description, e.changelog, m.asksShown())
        AboutSection(pageTranslation.iconState)
        Tags(e.tags)
        if (pageTranslation.changelog.isNotBlank()) {
            ExtSection(R.string.extension_changelog)
            Text(pageTranslation.changelog, color = AppText.copy(alpha = 0.85f), fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 20.dp))
        }
        incompatibleWith(e, registry)?.let { Text(it, color = Warning, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) }
        Spacer(Modifier.height(6.dp))
        ActionsList(m.asksShown(), pageTranslation.translatedWhys)
        CollapsibleCard(
            title = stringResource(R.string.extension_details_links),
            summary = e.updatedAt?.take(10),
            defaultExpanded = false,
        ) {
            e.updatedAt?.let { Detail(R.string.extension_detail_updated, it.take(10)) }
            e.minAppVersion?.let { Detail(R.string.extension_detail_min_app, it) }
            if (e.size > 0) Detail(R.string.extension_detail_size, "${(e.size + 1023) / 1024} KB")
            if (e.sha256.isNotBlank()) Detail(R.string.extension_detail_sha, e.sha256.take(16) + "…", mono = true)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                HomepageButton(e.homepage)
                ReportButton(e.id, e.version, e.repo, e.sha256.ifBlank { null })
            }
        }
        Spacer(Modifier.height(com.music.spotui.ui.components.bottomBarsSpace()))
    }
    InstallPrompt()
}

// ── One installed extension's page ──

@Composable
fun ExtensionScreen(navController: NavController, id: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val registry by Extensions.registry.collectAsState()
    val errors by Extensions.errors.collectAsState()
    val statuses by Extensions.statuses.collectAsState()
    val logTick by Extensions.logTick.collectAsState()
    val repos by ExtensionStore.repos.collectAsState()
    val busy by ExtensionStore.busy.collectAsState()
    val checking by ExtensionUpdates.checking.collectAsState()
    val ratings by ExtensionStore.ratings.collectAsState()
    val downloads by ExtensionStore.downloads.collectAsState()
    LaunchedEffect(registry.repositories) { ExtensionStore.refresh(registry.repositories) }
    val e = registry.find(id)
    val pkg = remember(id, e?.sha256) { Extensions.pkg(id) }
    val m = pkg?.manifest
    val pickFile = rememberPackagePicker()
    var uninstall by remember { mutableStateOf(false) }
    val enable = rememberEnabler()

    Page(null, navController, title = e?.name?.cleanExtDashes() ?: id, headerGradient = e != null && m != null, showTopTitle = e == null || m == null) {
        if (e == null || m == null) {
            Text(stringResource(R.string.extensions_none), color = AppMuted, modifier = Modifier.padding(20.dp))
            return@Page
        }
        e.origin?.repo?.let { r -> LaunchedEffect(r) { ExtensionStore.loadDownloads(r) } }
        Header(
            id = e.id,
            name = e.name,
            author = e.author,
            repo = e.origin?.repo,
            version = e.version,
            category = m.category(),
            iconUrl = null,
            iconBytes = pkg.icon,
            downloadsCount = e.origin?.repo?.let { downloads[it] },
            rating = e.origin?.repo?.let { ratings[it] },
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            if (Extensions.hasPage(id)) {
                androidx.compose.material3.Button(
                    onClick = { navController.navigate(extensionPageRoute(id)) },
                    shape = RoundedCornerShape(50),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = AppAccent, contentColor = Color.Black),
                    modifier = Modifier.weight(1f).height(46.dp),
                ) {
                    Text(stringResource(R.string.ext_open_page), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                OutlinedButton(
                    onClick = { uninstall = true },
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, Warning.copy(alpha = 0.6f)),
                    modifier = Modifier.weight(1f).height(46.dp),
                ) {
                    Text(stringResource(R.string.extension_uninstall), color = Warning, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            ShareExtensionButton(e.name, m.homepage, e.origin?.repo)
        }
        if (e.updateBlocked != null || ExtensionStore.identityChanged(e)) RepoChangedWarning()

        if (e.sourceGone) Text(stringResource(R.string.extension_source_gone), color = Warning, fontSize = 12.sp,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp).clip(RoundedCornerShape(10.dp)).background(Warning.copy(alpha = 0.10f)).padding(12.dp))
        // A GitHub update that asks more than the user accepted: what it changes, Accept / Keep current.
        // Unticked actions left from before installs granted everything: paused until one OK.
        val refused = Grants.refused(e, m)
        if (refused.isNotEmpty()) RefusedNeedsOk(m.asksShown().filter { it.key in refused }) {
            scope.launch { Extensions.acceptAll(id); enable(id, true) }
        }
        e.pendingUpdate?.let { p -> UpdateNeedsOk(e.name, e.version, p, onAccept = { scope.launch { runCatching { ExtensionUpdates.accept(id) }.onFailure { toastError(ctx, it) } } },
            onKeep = { ExtensionUpdates.keepCurrent(id) }) }

        // An update in a repository: its button right here.
        val listed = Store.newest(ExtensionStore.read())[id]
        if (listed != null && listed.second.versionCode > e.versionCode && e.pendingUpdate == null && e.origin == null) {
            val (repo, entry) = listed
            val action = Store.action(entry, e.versionCode, appVersion)
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(AppAccent.copy(alpha = 0.10f)).padding(12.dp),
            ) {
                Text(stringResource(R.string.extension_update_from, e.version, entry.version), color = AppText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                if (entry.changelog.isNotBlank()) Text(entry.changelog, color = AppMuted, fontSize = 12.sp, maxLines = 4, modifier = Modifier.padding(top = 2.dp))
                if (action == StoreAction.INCOMPATIBLE) Text(incompatibleLine(entry), color = Warning, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(8.dp))
                StateButton(action, id in busy, onInstall = { scope.launch { installFromStore(ctx, repo, entry) } }, onOpen = {})
            }
        }

        // One state: why it is off, inactive, its last error, else whether it runs.
        val state = stateLine(e, errors[id], statuses[id])
        SwitchRow(
            stringResource(R.string.extension_enabled),
            state?.first ?: stringResource(if (Extensions.isRunning(id)) R.string.extension_running else R.string.extension_not_running),
            e.enabled,
            detailColor = state?.second ?: AppMuted,
        ) { enable(id, it) }
        val pageTranslation = rememberExtensionPageTranslation(m.description, m.changelog, m.asksShown())
        AboutSection(pageTranslation.iconState)
        Tags(m.tags)
        if (pageTranslation.changelog.isNotBlank()) {
            var logExpanded by remember { mutableStateOf(false) }
            ExtSection(R.string.extension_changelog)
            Text(
                pageTranslation.changelog,
                color = AppText.copy(alpha = 0.85f),
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                maxLines = if (logExpanded) Int.MAX_VALUE else 3,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .animateContentSize(androidx.compose.animation.core.tween(220, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                    .clickable { logExpanded = !logExpanded },
            )
        }
        Spacer(Modifier.height(10.dp))

        ActionsList(m.asksShown(), pageTranslation.translatedWhys)
        // Writes allowed for good from a confirmation ("Always"): each one revocable here.
        if (e.rawGrants.isNotEmpty()) {
            CollapsibleCard(
                title = stringResource(R.string.ext_grants_title),
                summary = "${e.rawGrants.size} grants",
                defaultExpanded = false,
            ) {
                Text(stringResource(R.string.ext_grants_note), color = AppMuted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
                e.rawGrants.forEach { g ->
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(g.toString(), color = AppText, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                        TextButton(onClick = { Extensions.revokeRawGrant(id, g) }) { Text(stringResource(R.string.ext_grant_revoke), color = Warning) }
                    }
                }
            }
        }
        if (m.settings.isNotEmpty()) {
            ExtSection(R.string.extension_settings)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(tone(0xFF191919))
                    .border(1.dp, tone(0xFF282828), RoundedCornerShape(14.dp))
                    .padding(vertical = 8.dp),
            ) {
                m.settings.forEachIndexed { idx, s ->
                    if (idx > 0) HorizontalDivider(color = tone(0xFF242424), modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    networkEditors(id, s).forEach { SettingEditor(id, it) }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        val cleanSource = remember(e.source, e.origin) {
            e.origin?.page()?.takeIf { it.isNotBlank() }
                ?: e.source.replace("https://github.com/gitlab:", "https://gitlab.com/")
                    .replace("https://github.com/codeberg:", "https://codeberg.org/")
        }
        CollapsibleCard(
            title = stringResource(R.string.extension_details_links),
            summary = e.id,
            defaultExpanded = false,
        ) {
            Detail(R.string.extension_detail_id, e.id, mono = true)
            Detail(R.string.extension_detail_source, cleanSource)
            e.origin?.let { o ->
                Detail(R.string.extension_detail_github, o.repo, mono = true)
                Detail(R.string.extension_detail_ref, o.label(), mono = true)
            }
            Detail(R.string.extension_detail_sha, e.sha256.take(16) + "…", mono = true)
            Row(Modifier.padding(horizontal = 12.dp)) {
                if (e.origin != null) TextButton(enabled = id !in checking, onClick = {
                    scope.launch {
                        val r = ExtensionUpdates.check(id, manual = true)
                        Toast.makeText(ctx, ctx.getString(checkResult(r)), Toast.LENGTH_SHORT).show()
                    }
                }) { Text(stringResource(R.string.extension_check_updates), color = AppAccent) }
                e.previous?.let { prev ->
                    TextButton(onClick = {
                        scope.launch {
                            runCatching { ExtensionUpdates.revert(id) }
                                .onSuccess { Toast.makeText(ctx, ctx.getString(R.string.extension_reverted, prev.version), Toast.LENGTH_SHORT).show() }
                                .onFailure { toastError(ctx, it) }
                        }
                    }) { Text(stringResource(R.string.extension_revert, prev.version), color = AppAccent) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 12.dp)) {
                HomepageButton(m.homepage)
                ReportButton(e.id, e.version, e.origin?.repo, e.sha256)
            }
            Row(Modifier.padding(horizontal = 12.dp)) {
                if (listed != null) TextButton(onClick = { navController.navigate(storeRoute(id)) }) { Text(stringResource(R.string.extension_see_in_store), color = AppAccent) }
                TextButton(onClick = pickFile) { Text(stringResource(R.string.extension_update_file), color = AppAccent) }
            }
            if (Extensions.hasPage(id)) {
                OutlinedButton(onClick = { uninstall = true }, border = BorderStroke(1.dp, Warning.copy(alpha = 0.6f)), modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text(stringResource(R.string.extension_uninstall), color = Warning)
                }
            }
        }

        val lines = remember(id, logTick) { Extensions.logLines(id) }
        CollapsibleCard(
            title = stringResource(R.string.extension_log),
            summary = if (lines.isEmpty()) stringResource(R.string.extension_log_empty) else "${lines.size} lines",
            defaultExpanded = false,
        ) {
            if (lines.isEmpty()) {
                Text(stringResource(R.string.extension_log_empty), color = AppMuted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp))
            } else {
                lines.takeLast(80).asReversed().forEach {
                    Text(it, color = AppMuted, fontSize = 11.sp, lineHeight = 15.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
                }
                TextButton(onClick = { Extensions.clearLog(id) }, modifier = Modifier.padding(horizontal = 10.dp)) {
                    Text(stringResource(R.string.extension_log_clear), color = AppAccent)
                }
            }
        }
        Spacer(Modifier.height(com.music.spotui.ui.components.bottomBarsSpace()))
    }

    if (uninstall && e != null) AlertDialog(
        onDismissRequest = { uninstall = false },
        containerColor = tone(0xFF282828),
        text = { Text(stringResource(R.string.extension_uninstall_confirm, e.name), color = AppText) },
        confirmButton = {
            TextButton(onClick = {
                uninstall = false
                // Back out only if the page is still the one on top (the uninstall takes a moment).
                val page = navController.currentBackStackEntry
                scope.launch {
                    Extensions.uninstall(id)
                    if (navController.currentBackStackEntry == page) navController.popBackStack()
                }
            }) { Text(stringResource(R.string.extension_uninstall), color = Warning) }
        },
        dismissButton = { TextButton(onClick = { uninstall = false }) { Text(stringResource(R.string.extensions_cancel), color = AppText) } },
    )
    InstallPrompt()
}

/** An option of the extension (manifest `settings`) as text: what the user set, else its default. */
internal fun settingInitial(id: String, s: Setting): String {
    val stored = Extensions.settingValues(id)[s.key]
    return (stored?.let { runCatching { kotlinx.serialization.json.Json.parseToJsonElement(it) }.getOrNull() } ?: s.default)
        ?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }.orEmpty()
}

/** Saves [v] as JSON, typed as the option is; a number that is not one saves nothing. */
internal fun saveSetting(id: String, s: Setting, v: String) {
    val json = when (s.type) {
        "toggle" -> JsonPrimitive(v == "true").toString()
        "number" -> v.toLongOrNull()?.let { JsonPrimitive(it).toString() } ?: v.toDoubleOrNull()?.let { JsonPrimitive(it).toString() }
        else -> JsonPrimitive(v).toString()
    }
    Extensions.setSetting(id, s.key, json)
}

/**
 * A setting as the editors it is shown with: itself, or for a per-network one
 * ([Setting.splitsByNetwork]) its Wi-Fi value (kept under its key) and its mobile data value (kept
 * under [Setting.cellKey], showing the Wi-Fi value until it is set, as `myspoti.settings.get` reads it).
 */
@Composable
internal fun networkEditors(id: String, s: Setting): List<Setting> {
    if (!s.splitsByNetwork) return listOf(s)
    val wifi = Extensions.settingValues(id)[s.key]?.let { runCatching { kotlinx.serialization.json.Json.parseToJsonElement(it) }.getOrNull() }
    return listOf(
        s.copy(label = stringResource(R.string.ext_setting_wifi, s.label)),
        s.copy(key = Setting.cellKey(s.key), label = stringResource(R.string.ext_setting_cell, s.label), default = wifi ?: s.default),
    )
}

/**
 * An extension's settings announced in Settings → Playback or Downloads (manifest `section`),
 * under a discreet "<name> settings", drawn as on its page.
 */
@Composable
internal fun ExtensionSectionSettings(p: com.music.spotui.extensions.SectionPlacement) {
    Text(stringResource(R.string.ext_section_settings, p.name), color = AppMuted, fontSize = 12.sp,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 2.dp))
    p.settings.forEach { s -> networkEditors(p.extensionId, s).forEach { SettingEditor(p.extensionId, it) } }
}

/** One of the extension's options (manifest `settings`), saved as JSON as it changes. */
@Composable
private fun SettingEditor(id: String, s: Setting) {
    var value by remember(id, s.key) { mutableStateOf(settingInitial(id, s)) }
    fun save(v: String) {
        value = v
        saveSetting(id, s, v)
    }
    when (s.type) {
        "toggle" -> SwitchRow(s.label, s.description, value == "true") { save(it.toString()) }
        "button" -> Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
            OutlinedButton(onClick = { Extensions.pressSetting(id, s.key) }, border = BorderStroke(1.dp, AppAccent.copy(alpha = 0.6f))) { Text(s.label, color = AppAccent) }
            if (s.description.isNotBlank()) Text(s.description, color = AppMuted, fontSize = 12.sp)
        }
        "choice" -> Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
            Text(s.label, color = AppText, fontSize = 16.sp)
            if (s.description.isNotBlank()) Text(s.description, color = AppMuted, fontSize = 12.sp)
            s.options.forEach { o ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().toggleable(value == o, role = Role.RadioButton) { save(o) }) {
                    RadioButton(selected = value == o, onClick = null)
                    Text(s.optionLabel(o), color = AppText, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        else -> Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(
                s.label,
                color = AppText,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            TextField(
                value = value,
                onValueChange = ::save,
                singleLine = true,
                placeholder = if (s.description.isNotBlank()) {
                    { Text(s.description, color = AppMuted.copy(alpha = 0.7f), fontSize = 13.sp, maxLines = 1) }
                } else null,
                visualTransformation = if (s.type == "secret") PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = when (s.type) { "number" -> KeyboardType.Number; "secret" -> KeyboardType.Password; else -> KeyboardType.Text }),
                shape = RoundedCornerShape(8.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = tone(0xFF2E2E2E),
                    unfocusedContainerColor = tone(0xFF262626),
                    focusedTextColor = AppText,
                    unfocusedTextColor = AppText,
                    cursorColor = AppAccent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            if (s.description.isNotBlank()) Text(
                s.description,
                color = AppMuted,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

// ── GitHub: the update card, report, rating ──

/** The toast after "Check for updates". */
internal fun checkResult(r: ExtensionUpdates.Result): Int = when (r) {
    ExtensionUpdates.Result.UP_TO_DATE, ExtensionUpdates.Result.NOT_FROM_GITHUB -> R.string.extension_check_up_to_date
    ExtensionUpdates.Result.APPLIED -> R.string.extension_check_applied
    ExtensionUpdates.Result.WAITING -> R.string.update_check_waiting
    ExtensionUpdates.Result.REPO_CHANGED -> R.string.update_check_repo_changed
    ExtensionUpdates.Result.NEEDS_OK -> R.string.extension_check_needs_ok
    ExtensionUpdates.Result.DECLINED -> R.string.extension_check_declined
    ExtensionUpdates.Result.SOURCE_GONE -> R.string.extension_source_gone
    ExtensionUpdates.Result.INCOMPATIBLE -> R.string.extension_check_incompatible
    ExtensionUpdates.Result.BLOCKED -> R.string.extension_check_blocked
    ExtensionUpdates.Result.FAILED -> R.string.extension_check_failed
}

/**
 * "Update needs your OK": a newer version asks what the user has not accepted. Only what changes
 * is listed, with its icon and the author's (new) reason, then the one tick before Accept; the
 * old version runs until then.
 * A protected surface, like the install prompt.
 */
@Composable
internal fun UpdateNeedsOk(name: String, from: String, p: com.music.spotui.extensions.PendingUpdate, onAccept: () -> Unit, onKeep: () -> Unit) {
    com.music.spotui.extensions.ProtectedSurfaceEffect(app.myspoti.extensions.ProtectedSurface.INSTALL)
    val critical = p.changes.any { it.critical }
    val tint = if (critical) Warning else AppAccent
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.10f)).padding(12.dp)) {
        // Only the code changed (in a package holding powerful rights): Update / Not now, no risk tick.
        val codeOnly = p.changes.all { it.kind == app.myspoti.extensions.Change.Kind.CODE }
        val code = p.changes.firstOrNull { it.kind == app.myspoti.extensions.Change.Kind.CODE }
        if (codeOnly && code != null) {
            Text(stringResource(R.string.update_code_title, name, code.added + code.removed, code.added, code.removed), color = AppText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.update_code_body), color = AppMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 6.dp))
        } else {
            Text(stringResource(R.string.extension_update_needs_ok, from, p.kept.version), color = AppText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.extension_update_needs_ok_body), color = AppMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 6.dp))
        }
        p.changes.forEach { c -> ChangeRow(c) }
        if (p.changelog.isNotBlank()) Text(p.changelog, color = AppMuted, fontSize = 12.sp, maxLines = 4, modifier = Modifier.padding(top = 4.dp))
        if (critical && !codeOnly) Text(stringResource(R.string.actions_critical_warning), color = Warning, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        var risk by remember(p) { mutableStateOf(false) }
        if (!codeOnly) RiskBox(risk) { risk = it }
        AcceptRow(
            accept = stringResource(if (codeOnly) R.string.update_code_update else R.string.extension_update_accept),
            enabled = risk || codeOnly,
            tint = tint,
            onAccept = onAccept,
            keep = stringResource(if (codeOnly) R.string.update_code_later else R.string.extension_update_keep),
            onKeep = onKeep,
        )
    }
}

/**
 * Accept as a filled button, there before the box is ticked (greyed, with what to tick), and the
 * other choice beside it. Reported: a greyed text-only Accept was not seen as a button at all.
 */
@Composable
private fun AcceptRow(accept: String, enabled: Boolean, tint: Color, onAccept: () -> Unit, keep: String? = null, onKeep: () -> Unit = {}) {
    if (!enabled) Text(stringResource(R.string.extension_accept_tick_first), color = AppMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Button(
            onClick = onAccept,
            enabled = enabled,
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = tint, contentColor = Color.Black, disabledContainerColor = AppMuted.copy(alpha = 0.25f), disabledContentColor = AppText.copy(alpha = 0.6f)),
            modifier = Modifier.weight(1f),
        ) { Text(accept, fontWeight = FontWeight.SemiBold) }
        if (keep != null) androidx.compose.material3.OutlinedButton(onClick = onKeep, modifier = Modifier.weight(1f)) { Text(keep, color = AppText) }
    }
}

/**
 * An extension installed when the prompt let the user untick actions, and some were: it is paused
 * until the user accepts all it lists, once, with the same tick as the install prompt.
 */
@Composable
internal fun RefusedNeedsOk(refused: List<Ask>, onAccept: () -> Unit) {
    com.music.spotui.extensions.ProtectedSurfaceEffect(app.myspoti.extensions.ProtectedSurface.INSTALL)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(Warning.copy(alpha = 0.10f)).padding(12.dp)) {
        Text(stringResource(R.string.extension_refused_title), color = AppText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.extension_refused_body), color = AppMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 6.dp))
        refused.sortedByDescending { it.critical }.forEach { ActionRow(it) }
        if (refused.any { it.critical }) Text(stringResource(R.string.actions_critical_warning), color = Warning, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        var risk by remember { mutableStateOf(false) }
        RiskBox(risk) { risk = it }
        AcceptRow(stringResource(R.string.extension_update_accept), enabled = risk, tint = Warning, onAccept = onAccept)
    }
}

@Composable
private fun ChangeRow(c: app.myspoti.extensions.Change) {
    val action = c.action
    val ask = app.myspoti.extensions.Ask(if (c.kind == app.myspoti.extensions.Change.Kind.HOST && c.key == "*") app.myspoti.extensions.Action.NETWORK_ANY else action?.key ?: c.key,
        if (c.critical) app.myspoti.extensions.Level.CRITICAL else app.myspoti.extensions.Level.NORMAL, c.why, action = action)
    val label = action?.let { stringResource(com.music.spotui.extensions.askLabel(ask)) } ?: c.key
    val title = when (c.kind) {
        app.myspoti.extensions.Change.Kind.ACTION -> stringResource(R.string.extension_change_action, label)
        app.myspoti.extensions.Change.Kind.HOST -> stringResource(R.string.extension_change_host, if (c.key == "*") stringResource(R.string.extension_change_any_host) else c.key)
        app.myspoti.extensions.Change.Kind.WRITE -> stringResource(R.string.extension_change_write, c.key)
        app.myspoti.extensions.Change.Kind.EXCLUSIVE -> stringResource(R.string.extension_change_exclusive, label)
        app.myspoti.extensions.Change.Kind.WHY -> stringResource(R.string.extension_change_why, label)
        app.myspoti.extensions.Change.Kind.CODE -> stringResource(R.string.update_code_files, c.key.ifBlank { "main" } + " (+${c.added}/−${c.removed})")
        app.myspoti.extensions.Change.Kind.REPO -> stringResource(R.string.extension_change_repo, c.key, c.before)
        app.myspoti.extensions.Change.Kind.AUTHOR -> stringResource(R.string.extension_change_author, c.key, c.before)
        app.myspoti.extensions.Change.Kind.REPLACES -> stringResource(R.string.extension_change_replaces, c.key)
        app.myspoti.extensions.Change.Kind.CONFLICTS -> stringResource(R.string.extension_change_conflicts, c.key)
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        ActionTile(ask, 32.dp)
        Column(Modifier.padding(start = 10.dp)) {
            Text(title, color = if (c.critical) Warning else AppText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (c.why.isNotBlank()) Text("“${c.why}”", color = AppText, fontSize = 12.sp)
            if (c.kind == app.myspoti.extensions.Change.Kind.WHY && c.before.isNotBlank()) Text(stringResource(R.string.extension_change_was, c.before), color = AppMuted, fontSize = 11.sp)
        }
    }
}

/** Opens a prefilled report on the official repository in the browser (no account in the app). */
@Composable
private fun ReportButton(id: String, version: String, repo: String?, sha256: String?) {
    val ctx = LocalContext.current
    Text(
        stringResource(R.string.extension_report_full),
        color = AppMuted,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(app.myspoti.extensions.GitHub.reportUrl(id, version, repo, sha256)))) } }
            .padding(horizontal = 8.dp, vertical = 8.dp),
    )
}

/** 👍 / 👎 on the extension's ratings issue; hidden while the GitHub OAuth app is not set ([app.myspoti.extensions.GitHubAuth.enabled]). */
@Composable
internal fun RateButtons(repo: String) {
    if (!app.myspoti.extensions.GitHubAuth.enabled) return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val ratings by ExtensionStore.ratings.collectAsState()
    val signIn by ExtensionStore.signIn.collectAsState()
    if ((ratings[repo]?.issue ?: 0) <= 0) return
    fun rate(up: Boolean) = scope.launch {
        runCatching { ExtensionStore.rate(repo, up) }
            .onSuccess { android.widget.Toast.makeText(ctx, ctx.getString(R.string.extension_rated), android.widget.Toast.LENGTH_SHORT).show() }
            .onFailure { toastError(ctx, it) }
    }
    Row(Modifier.padding(horizontal = 12.dp)) {
        TextButton(onClick = { rate(true) }) {
            Icon(Icons.Outlined.ThumbUp, contentDescription = null, tint = AppAccent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.extension_rate_up), color = AppAccent)
        }
        TextButton(onClick = { rate(false) }) {
            Icon(Icons.Outlined.ThumbDown, contentDescription = null, tint = AppMuted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.extension_rate_down), color = AppMuted)
        }
    }
    signIn?.let { code ->
        AlertDialog(
            onDismissRequest = { ExtensionStore.signIn.value = null },
            containerColor = tone(0xFF282828),
            title = { Text(stringResource(R.string.extension_signin_title), color = AppText) },
            text = {
                Column {
                    Text(stringResource(R.string.extension_signin_body, code.verificationUri), color = AppMuted, fontSize = 13.sp)
                    Text(code.userCode, color = AppText, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(top = 10.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(code.verificationUri))) } }) {
                    Text(stringResource(R.string.extension_signin_open), color = AppAccent)
                }
            },
            dismissButton = { TextButton(onClick = { ExtensionStore.signIn.value = null }) { Text(stringResource(R.string.extensions_cancel), color = AppText) } },
        )
    }
}
