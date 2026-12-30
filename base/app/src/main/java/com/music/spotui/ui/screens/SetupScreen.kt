package com.music.spotui.ui.screens

import com.music.spotui.ui.theme.tone
import com.music.spotui.ui.theme.AppText
import com.music.spotui.ui.theme.AppMuted
import com.music.spotui.ui.theme.AppAccent

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import app.myspoti.power.BatteryExemption
import com.music.spotui.data.local.LocalMusic
import com.music.spotui.ui.theme.AppBackground

/**
 * Shown once the music account is in place (signed in to Spotify, or another account chosen): what
 * Myspoti needs from the phone, each with its own button. Nothing is required; "Continue" goes on
 * with whatever was allowed.
 */
object Setup {
    private const val KEY = "SetupDone"
    private const val EXTENSIONS_KEY = "SetupExtensionsSeen"
    private const val ACCOUNT_KEY = "SetupAccountSeen"
    /** The permissions step, the sound quality one, the music account one or the extensions one (each new step is shown once after the update too). */
    fun needed(context: Context) = !permissionsDone(context) || !com.music.spotui.data.preferences.isQualityChosen(context) ||
        !extensionsSeen(context) || !accountSeen(context)
    fun accountSeen(context: Context) = prefs(context).getBoolean(ACCOUNT_KEY, false)
    fun setAccountSeen(context: Context) = prefs(context).edit().putBoolean(ACCOUNT_KEY, true).apply()
    fun permissionsDone(context: Context) = prefs(context).getBoolean(KEY, false)
    fun done(context: Context) = prefs(context).edit().putBoolean(KEY, true).apply()
    fun extensionsSeen(context: Context) = prefs(context).getBoolean(EXTENSIONS_KEY, false)
    /**
     * The steps still to show, in order: how Potify works (first setup only), the music
     * account (only for someone who has not chosen it: a new install chooses it before signing in,
     * see [Onboarding]), the sound quality, the permissions, then the extensions (last, so the end of
     * the setup leads straight to their page); each skipped when done before an update.
     */
    internal fun steps(context: Context): List<Int> {
        val needPerms = !permissionsDone(context)
        return listOfNotNull(
            STEP_INTRO.takeIf { needPerms },
            STEP_ACCOUNT.takeIf { !accountSeen(context) },
            STEP_QUALITY.takeIf { !com.music.spotui.data.preferences.isQualityChosen(context) },
            STEP_PERMISSIONS.takeIf { needPerms },
            STEP_EXTENSIONS.takeIf { !extensionsSeen(context) },
        ).ifEmpty { listOf(STEP_PERMISSIONS) }
    }
    fun setExtensionsSeen(context: Context) = prefs(context).edit().putBoolean(EXTENSIONS_KEY, true).apply()
    private fun prefs(context: Context) = context.getSharedPreferences("myspoti_prefs", Context.MODE_PRIVATE)

    /** A page to open once the app shows (the extensions step's "See the extensions"); taken by [App]. */
    var openAfter: String? = null
}

private fun granted(context: Context, permission: String) =
    context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

@Composable
fun SetupScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val order = remember { Setup.steps(context) }
    var index by remember { mutableIntStateOf(0) }
    val steps = order.size
    fun next() { if (index + 1 < order.size) index++ else onDone() }
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    // Back goes to the previous step.
    androidx.activity.compose.BackHandler(enabled = index > 0) { index-- }
    Box(Modifier.fillMaxSize().background(Color(0xFF080A08))) {
        AuroraTopBackdrop(
            reduceMotion = reduce,
            modifier = Modifier.fillMaxWidth().height(420.dp).align(Alignment.TopCenter),
        )
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            if (steps > 1) {
                StepHeader(
                    showBack = index > 0,
                    onBack = { index-- },
                    count = steps,
                    current = index,
                )
            }
            // Smooth directional slide between setup steps (forward right-to-left, back left-to-right).
            AnimatedContent(
                targetState = index,
                transitionSpec = {
                    if (reduce) EnterTransition.None togetherWith ExitTransition.None
                    else {
                        val forward = targetState >= initialState
                        val ease = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                        (slideInHorizontally(tween(360, easing = ease)) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(320))) togetherWith
                            (slideOutHorizontally(tween(300, easing = ease)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(220)))
                    }
                },
                label = "setupStep",
                modifier = Modifier.weight(1f),
            ) { i ->
                when (order[i]) {
                    STEP_INTRO -> IntroStep(onNext = ::next)
                    STEP_QUALITY -> QualityStep(onNext = {
                        com.music.spotui.data.preferences.setQualityChosen(context)
                        next()
                    })
                    STEP_ACCOUNT -> AccountStep(onNext = { Setup.setAccountSeen(context); next() })
                    STEP_EXTENSIONS -> ExtensionsStep(
                        onBrowse = {
                            Setup.setExtensionsSeen(context)
                            Setup.openAfter = com.music.spotui.ui.navigation.Routes.Extensions.route
                            next()
                        },
                        onLater = { Setup.setExtensionsSeen(context); next() },
                    )
                    else -> PermissionsStep(onNext = { Setup.done(context); next() })
                }
            }
        }
    }
}

internal const val STEP_INTRO = 0
internal const val STEP_QUALITY = 2
internal const val STEP_EXTENSIONS = 3
internal const val STEP_PERMISSIONS = 4
internal const val STEP_ACCOUNT = 5

/**
 * The first launch, before any sign-in: the music account, on the setup's backdrop. [onDone] once
 * chosen; back returns to the welcome screen.
 */
@Composable
fun AccountChoiceScreen(onBack: () -> Unit, onDone: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onBack)
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    Box(Modifier.fillMaxSize().background(Color(0xFF080A08))) {
        AuroraTopBackdrop(
            reduceMotion = reduce,
            modifier = Modifier.fillMaxWidth().height(420.dp).align(Alignment.TopCenter),
        )
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            StepHeader(showBack = true, onBack = onBack, count = 0, current = 0)
            AccountStep(onNext = onDone, beforeSignIn = true, modifier = Modifier.weight(1f))
        }
    }
}

/**
 * Onboarding step 0 ("Your music account"): Spotify with extension-play mirroring (the "None"
 * option is omitted during onboarding so users configure Spotify directly).
 */
@Composable
private fun AccountStep(onNext: () -> Unit, beforeSignIn: Boolean = false, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val pref = com.music.spotui.data.preferences.AccountProviderPref
    val accent = AppAccent
    val spotifyId = app.myspoti.api.account.AccountProviders.SPOTIFY
    LaunchedEffect(Unit) {
        if (pref.id != spotifyId) pref.set(context, spotifyId)
    }
    val detail = stringResource(if (beforeSignIn) R.string.setup_account_spotify_next else R.string.setup_account_spotify_detail)
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        var row = 0
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SetupTitle(stringResource(R.string.setup_account_title), Modifier.riseIn(row++))
            SetupSubtitle(stringResource(R.string.setup_account_subtitle), Modifier.riseIn(row++))
        }
        Spacer(Modifier.height(6.dp))
        Column(
            Modifier
                .riseIn(row++)
                .fillMaxWidth()
                .clickable { pref.set(context, spotifyId) }
                .padding(vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    com.music.spotui.ui.components.accountProviderLabel(spotifyId),
                    color = AppText,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.height(10.dp))
            CardDetail(detail, lineHeight = 19.sp)
        }
        HorizontalDivider(color = tone(0xFF252525), modifier = Modifier.riseIn(row))
        val mirror = com.music.spotui.data.preferences.ConnectMirrorPref
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .riseIn(row++)
                .fillMaxWidth()
                .clickable { mirror.set(context, !mirror.on) }
                .padding(vertical = 8.dp),
        ) {
            Column(Modifier.weight(1f).padding(end = 16.dp)) {
                CardTitle(stringResource(R.string.settings_connect_mirror_title))
                Spacer(Modifier.height(4.dp))
                CardDetail(stringResource(R.string.settings_connect_mirror_detail), lineHeight = 18.sp)
            }
            androidx.compose.material3.Switch(
                checked = mirror.on,
                onCheckedChange = { mirror.set(context, it) },
            )
        }
        Spacer(Modifier.height(14.dp))
        SetupButton(
            stringResource(R.string.setup_continue),
            onClick = { pref.set(context, spotifyId); onNext() },
            modifier = Modifier.fillMaxWidth().height(52.dp).riseIn(row),
        )
    }
}

@Composable
private fun StepHeader(showBack: Boolean, onBack: () -> Unit, count: Int, current: Int) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .padding(horizontal = 8.dp),
    ) {
        if (showBack) {
            IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.accessibility_navigate_back),
                    tint = AppText,
                )
            }
        }
        if (count > 1) {
            StepDots(count = count, current = current, modifier = Modifier.align(Alignment.Center))
        }
    }
}

/** Segmented step pills matching onboarding progress bars: current and prior steps are bright green. */
@Composable
private fun StepDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        val reduce = com.music.spotui.ui.look.rememberReduceMotion()
        for (i in 0 until count) {
            val c by animateColorAsState(if (i <= current) AppAccent else tone(0xFF2B2F2B), if (reduce) snap() else tween(320), label = "dotColor")
            val w by androidx.compose.animation.core.animateDpAsState(
                targetValue = if (i == current) 34.dp else 22.dp,
                animationSpec = if (reduce) snap() else androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 420f),
                label = "dotWidth",
            )
            Box(Modifier.height(5.dp).width(w).clip(RoundedCornerShape(50)).background(c))
        }
    }
}

/** Smooth subtle rise entrance for setup elements. */
@Composable
private fun Modifier.riseIn(index: Int): Modifier {
    val a = remember { Animatable(0f) }
    val reduce = com.music.spotui.ui.look.rememberReduceMotion()
    LaunchedEffect(Unit) {
        if (reduce) a.snapTo(1f)
        else {
            delay(35L + index * 40L)
            a.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = 360f))
        }
    }
    return graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 14.dp.toPx() }
}

@Composable
private fun PermissionsStep(onNext: () -> Unit) {
    val context = LocalContext.current
    // Re-read permissions immediately when returning from a system dialog or Android Settings (no polling loop).
    var tick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) tick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        var row = 0
        SetupTitle(stringResource(R.string.setup_title), Modifier.riseIn(row++))
        SetupSubtitle(stringResource(R.string.setup_subtitle), Modifier.riseIn(row++))
        Spacer(Modifier.height(6.dp))
        @Suppress("UNUSED_EXPRESSION") tick
        Column(
            modifier = Modifier.riseIn(row++),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (Build.VERSION.SDK_INT >= 33) {
                SetupRow(
                    icon = Icons.Rounded.Notifications,
                    title = stringResource(R.string.setup_notifications_title),
                    detail = stringResource(R.string.setup_notifications_detail),
                    on = granted(context, Manifest.permission.POST_NOTIFICATIONS),
                    primaryHighlight = true,
                ) { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
            SetupRow(
                icon = Icons.Rounded.Folder,
                title = stringResource(R.string.setup_local_title),
                detail = stringResource(R.string.setup_local_detail),
                on = LocalMusic.hasPermission(context),
            ) { launcher.launch(LocalMusic.permission) }
            if (Build.VERSION.SDK_INT >= 31) {
                SetupRow(
                    icon = Icons.Rounded.Headphones,
                    title = stringResource(R.string.setup_bluetooth_title),
                    detail = stringResource(R.string.setup_bluetooth_detail),
                    on = granted(context, Manifest.permission.BLUETOOTH_CONNECT),
                ) { launcher.launch(Manifest.permission.BLUETOOTH_CONNECT) }
            }
            SetupRow(
                icon = Icons.Rounded.BatteryChargingFull,
                title = stringResource(R.string.setup_battery_title),
                detail = stringResource(R.string.setup_battery_detail),
                on = BatteryExemption.isExempt(context),
            ) { BatteryExemption.request(context) }
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.riseIn(row)) {
            SetupButton(stringResource(R.string.setup_continue), onNext)
        }
    }
}

/** Onboarding, step two: how Potify streams and saves music (changed later in Settings). */
@Composable
private fun QualityStep(onNext: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SetupTitle(stringResource(R.string.setup_quality_title), Modifier.padding(horizontal = 16.dp).riseIn(0))
        SetupSubtitle(stringResource(R.string.setup_quality_subtitle), Modifier.padding(horizontal = 16.dp).riseIn(1))
        Spacer(Modifier.height(4.dp))
        Box(Modifier.riseIn(2)) { com.music.spotui.ui.components.StreamingQualityPicker(Modifier.padding(top = 2.dp), cardContainer = false) }
        HorizontalDivider(color = tone(0xFF252525), modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        Box(Modifier.riseIn(3)) { com.music.spotui.ui.components.DownloadQualityPicker(cardContainer = false) }
        SetupButton(stringResource(R.string.setup_continue), onNext, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(52.dp).riseIn(4))
    }
}

/** First setup, step one: what Potify is made of, in three bordered cards. */
@Composable
private fun IntroStep(onNext: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        var row = 0
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SetupTitle(stringResource(R.string.setup_intro_title), Modifier.riseIn(row++))
            SetupSubtitle(stringResource(R.string.setup_intro_subtitle), Modifier.riseIn(row++))
        }
        Spacer(Modifier.height(4.dp))
        InfoRow(Icons.Rounded.GraphicEq, stringResource(R.string.setup_intro_spotify_title), stringResource(R.string.setup_intro_spotify_detail), Modifier.riseIn(row++))
        InfoRow(Icons.Rounded.AutoAwesome, stringResource(R.string.setup_intro_more_title), stringResource(R.string.setup_intro_more_detail), Modifier.riseIn(row++))
        InfoRow(Icons.Rounded.Extension, stringResource(R.string.setup_intro_ext_title), stringResource(R.string.setup_intro_ext_detail), Modifier.riseIn(row++))
        Spacer(Modifier.height(10.dp))
        // Or the whole setup of another device of the user's, by its QR code (same Wi-Fi): the app
        // starts again with it, and only what is this device's own (its permissions) is asked.
        var passing by remember { mutableStateOf(false) }
        Column(Modifier.riseIn(row), horizontalAlignment = Alignment.CenterHorizontally) {
            SetupButton(stringResource(R.string.setup_continue), onNext, Modifier.fillMaxWidth().height(52.dp))
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { passing = true }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = AppText, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.pass_receive), color = AppText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (passing) com.music.spotui.pass.PassReceiveDialog(onDismiss = { passing = false })
    }
}

/**
 * What extensions are, shown once to everyone (new installs and updates) as the last step: optional,
 * written by the community, permission-checked, and where downloads come from (community
 * extensions, installed from the store). "See the extensions" ends the setup on their page;
 * "Skip to Home" ends it on Home.
 */
@Composable
private fun AuroraTopBackdrop(reduceMotion: Boolean, modifier: Modifier = Modifier) {
    val phase = if (reduceMotion) 0f else {
        val infinite = rememberInfiniteTransition(label = "setupAurora")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = (Math.PI * 2.0).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 15_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "auroraPhase",
        ).value
    }
    Box(modifier = modifier.graphicsLayer { clip = true }) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .blur(radius = if (reduceMotion) 0.dp else 56.dp),
        ) {
            val w = size.width
            val h = size.height
            // Layered slow-drifting aurora ribbons: muted emerald, cool teal, deep cyan-indigo.
            val c1 = Offset(w * (0.28f + 0.16f * sin(phase)), h * (0.20f + 0.08f * cos(phase)))
            val c2 = Offset(w * (0.74f - 0.18f * cos(phase * 0.85f)), h * (0.28f + 0.10f * sin(phase * 0.85f)))
            val c3 = Offset(w * (0.50f + 0.14f * sin(phase + 2.1f)), h * (0.14f + 0.09f * cos(phase * 1.15f)))

            drawCircle(
                brush = Brush.radialGradient(
                    0f to Color(0xFF1DB954).copy(alpha = 0.44f),
                    0.55f to Color(0xFF1DB954).copy(alpha = 0.16f),
                    1f to Color.Transparent,
                    center = c1,
                    radius = w * 0.62f,
                ),
                center = c1,
                radius = w * 0.62f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    0f to Color(0xFF0D9488).copy(alpha = 0.40f),
                    0.55f to Color(0xFF0D9488).copy(alpha = 0.14f),
                    1f to Color.Transparent,
                    center = c2,
                    radius = w * 0.58f,
                ),
                center = c2,
                radius = w * 0.58f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    0f to Color(0xFF164E63).copy(alpha = 0.42f),
                    0.6f to Color(0xFF0B3B38).copy(alpha = 0.12f),
                    1f to Color.Transparent,
                    center = c3,
                    radius = w * 0.52f,
                ),
                center = c3,
                radius = w * 0.52f,
            )
        }
        // Smooth seamless fade down into the dark onboarding canvas.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.45f to Color(0xFF080A08).copy(alpha = 0.35f),
                        0.82f to Color(0xFF080A08).copy(alpha = 0.88f),
                        1f to Color(0xFF080A08),
                    ),
                ),
        )
    }
}

@Composable
private fun ExtensionsStep(onBrowse: () -> Unit, onLater: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bundle = com.music.spotui.extensions.Extensions.DEFAULT_BUNDLE
    val allInstalled = remember {
        bundle.all { def ->
            com.music.spotui.extensions.Extensions.registry.value.extensions.any { it.id == def.id }
        }
    }
    var installBundle by remember { mutableStateOf(!allInstalled) }
    var cacheSongs by remember { mutableStateOf(com.music.spotui.data.preferences.CacheSongsChoicePref.enabled) }
    var installing by remember { mutableStateOf(false) }
    var currentName by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        var row = 0
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SetupTitle(stringResource(R.string.setup_ext_title), Modifier.riseIn(row++))
            SetupSubtitle(stringResource(R.string.setup_ext_subtitle), Modifier.riseIn(row++))
        }
        Spacer(Modifier.height(2.dp))
        Column(
            modifier = Modifier
                .riseIn(row++)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(tone(0xFF141816))
                .border(1.dp, AppAccent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CardTitle(stringResource(R.string.setup_cache_songs_title))
            CardDetail(stringResource(R.string.setup_cache_songs_detail), lineHeight = 17.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                for ((choice, labelRes) in listOf(true to R.string.setup_cache_yes, false to R.string.setup_cache_no)) {
                    val active = cacheSongs == choice
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (active) AppAccent else tone(0xFF222825))
                            .border(1.dp, if (active) AppAccent else tone(0xFF39403C), RoundedCornerShape(50))
                            .clickable(enabled = !installing) {
                                cacheSongs = choice
                                com.music.spotui.data.preferences.CacheSongsChoicePref.set(context, choice)
                                com.music.spotui.extensions.Extensions.applySourceOrderForCacheChoice(choice)
                            },
                    ) {
                        Text(
                            stringResource(labelRes),
                            color = if (active) Color.Black else AppText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
        Column(
            modifier = Modifier
                .riseIn(row++)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(tone(0xFF141816))
                .border(1.dp, if (installBundle) AppAccent.copy(alpha = 0.5f) else tone(0xFF282E2B), RoundedCornerShape(14.dp))
                .clickable(enabled = !installing && !allInstalled) { installBundle = !installBundle }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        stringResource(R.string.setup_ext_recommended_title),
                        color = AppAccent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    CardTitle(bundle.joinToString(" · ") { it.name })
                }
                androidx.compose.material3.Switch(
                    checked = allInstalled || installBundle,
                    enabled = !installing && !allInstalled,
                    onCheckedChange = { installBundle = it },
                )
            }
            CardDetail(stringResource(R.string.setup_ext_bundle_detail), lineHeight = 17.sp)
        }
        InfoRow(Icons.Rounded.Download, stringResource(R.string.setup_ext_download_title), stringResource(R.string.setup_ext_download_detail), Modifier.riseIn(row++))
        InfoRow(Icons.Rounded.Headphones, stringResource(R.string.setup_ext_audio_title), stringResource(R.string.setup_ext_audio_detail), Modifier.riseIn(row++))
        InfoRow(Icons.Rounded.VerifiedUser, stringResource(R.string.setup_ext_safe_title), stringResource(R.string.setup_ext_safe_detail), Modifier.riseIn(row++))
        SetupSubtitle(stringResource(R.string.setup_ext_where), Modifier.padding(top = 4.dp).riseIn(row++), size = 13.sp)
        Column(Modifier.riseIn(row), horizontalAlignment = Alignment.CenterHorizontally) {
            SetupButton(
                text = when {
                    installing && currentName.isNotBlank() -> stringResource(R.string.setup_ext_installing_name, currentName)
                    installing -> stringResource(R.string.setup_ext_installing)
                    installBundle -> stringResource(R.string.setup_ext_install_continue)
                    else -> stringResource(R.string.setup_ext_browse)
                },
                onClick = {
                    if (installing) return@SetupButton
                    com.music.spotui.data.preferences.CacheSongsChoicePref.set(context, cacheSongs)
                    if (!installBundle) {
                        com.music.spotui.extensions.Extensions.applySourceOrderForCacheChoice(cacheSongs)
                        onBrowse()
                        return@SetupButton
                    }
                    installing = true
                    scope.launch {
                        val added = com.music.spotui.extensions.Extensions.installDefaultBundle { name ->
                            currentName = name
                        }
                        com.music.spotui.extensions.Extensions.applySourceOrderForCacheChoice(cacheSongs)
                        if (added == 0 && !allInstalled) {
                            android.widget.Toast.makeText(
                                context, context.getString(R.string.setup_ext_install_failed), android.widget.Toast.LENGTH_LONG,
                            ).show()
                        }
                        installing = false
                        onLater()
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            )
            SetupLinkButton(stringResource(R.string.setup_ext_home), {
                if (!installing) {
                    com.music.spotui.data.preferences.CacheSongsChoicePref.set(context, cacheSongs)
                    com.music.spotui.extensions.Extensions.applySourceOrderForCacheChoice(cacheSongs)
                    onLater()
                }
            }, Modifier.fillMaxWidth().height(46.dp))
        }
    }
}

/** The setup's title. */
@Composable
private fun SetupTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, color = AppText, fontSize = 27.sp, fontWeight = FontWeight.Bold, modifier = modifier)
}

@Composable
private fun SetupSubtitle(text: String, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.TextUnit = 14.sp) {
    Text(text, color = AppMuted, fontSize = size, lineHeight = 20.sp, modifier = modifier)
}

/** The step's main button. */
@Composable
private fun SetupButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier.fillMaxWidth().height(52.dp)) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(containerColor = AppAccent, contentColor = Color.Black),
        modifier = modifier,
    ) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SetupLinkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick = onClick, modifier = modifier) {
        Text(text, color = AppText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** A flat feature row of the intro and extensions steps: bare accent icon on left, title and detail text. */
@Composable
private fun InfoRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, detail: String, modifier: Modifier = Modifier) {
    val accent = AppAccent
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(26.dp))
        Column(Modifier.weight(1f).padding(start = 18.dp)) {
            CardTitle(title)
            Spacer(Modifier.height(2.dp))
            CardDetail(detail)
        }
    }
}

@Composable
private fun SetupRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    detail: String,
    on: Boolean,
    primaryHighlight: Boolean = false,
    modifier: Modifier = Modifier,
    onEnable: () -> Unit,
) {
    val accent = AppAccent
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(26.dp))
        Column(Modifier.weight(1f).padding(start = 18.dp, end = 14.dp)) {
            CardTitle(title)
            Spacer(Modifier.height(2.dp))
            CardDetail(detail, lineHeight = 17.sp)
        }
        // Allowed: the pill gives way to a green check that pops in.
        AnimatedContent(
            targetState = on,
            transitionSpec = { (scaleIn(spring(dampingRatio = 0.5f)) + fadeIn()) togetherWith (scaleOut() + fadeOut()) },
            label = "allowed",
        ) { allowed ->
            if (allowed) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = accent, modifier = Modifier.size(28.dp))
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (primaryHighlight) accent else tone(0xFF141714))
                        .then(if (primaryHighlight) Modifier else Modifier.border(1.dp, tone(0xFF3E423E), RoundedCornerShape(50)))
                        .clickable(onClick = onEnable)
                        .padding(horizontal = 18.dp),
                ) {
                    Text(
                        stringResource(R.string.setup_enable),
                        color = if (primaryHighlight) Color.Black else AppText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun CardTitle(text: String) {
    Text(text, color = AppText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun CardDetail(text: String, lineHeight: androidx.compose.ui.unit.TextUnit = 18.sp) {
    Text(text, color = AppMuted, fontSize = 13.sp, lineHeight = lineHeight)
}
