/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.myspoti.api.WhatsNewContent
import app.myspoti.engine.R
import app.myspoti.host.android.AppLog
import app.myspoti.host.android.MyspotiRuntime
import com.music.spotui.data.UploadNotificationTracker.NotificationBatch
import com.music.spotui.data.UploadNotificationTracker.SourceWatermark
import com.music.spotui.data.UploadNotificationTracker.TrackerState
import com.music.spotui.data.UploadNotificationTracker.UploadItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import org.json.JSONArray
import org.json.JSONObject

/**
 * A notification when an artist or podcast the user follows posts something new: Spotify's
 * "What's New" feed is polled while the app runs (at most every [GAP_MS]) through
 * [UploadNotificationTracker] so initial baselines, account switches, re-enables, and newly
 * followed sources seed silently, duplicates are suppressed, and bursts over 3 items collapse
 * into a single summary notification.
 */
object NewReleaseNotifier {
    private const val PREFS = "new_releases"
    private const val KEY_ON = "on"
    private const val KEY_SEEN = "seen"
    private const val KEY_TRACKER = "tracker_v2"
    private const val KEY_RESEED = "needs_reseed"
    private const val KEY_AT = "checked_at"
    private const val CHANNEL = "new_releases"
    private const val GROUP = "${app.myspoti.engine.BuildConfig.APPLICATION_ID}.new_releases"
    private const val GAP_MS = 6 * 3_600_000L
    private const val SUMMARY_NOTIFICATION_ID = 9_999
    private val pollMutex = Mutex()

    /** The notifications are wanted (a setting, on by default). */
    var on by mutableStateOf(true)
        private set

    fun setOn(context: Context, value: Boolean) {
        val reEnabling = !on && value
        on = value
        context.getSharedPreferences(PREFS, 0).edit()
            .putBoolean(KEY_ON, value)
            .apply {
                // Re-enabling silently re-baselines so backlog accumulated while off never storms.
                if (reEnabling) putBoolean(KEY_RESEED, true)
            }
            .apply()
    }

    /** Started once with the app: waits for the session, then looks every hour whether a read is due. */
    fun start(context: Context) {
        val app = context.applicationContext
        on = app.getSharedPreferences(PREFS, 0).getBoolean(KEY_ON, true)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            MyspotiRuntime.api.ready.first { it }
            while (true) {
                if (on && signedIn(app)) {
                    runCatching { checkIfDue(app) }
                        .onFailure { AppLog.d("new releases: not read (${it.javaClass.simpleName})") }
                }
                delay(3_600_000L)
            }
        }
    }

    private fun signedIn(context: Context) =
        context.getSharedPreferences("myspoti_prefs", Context.MODE_PRIVATE).getBoolean("LoggedIn", false)

    private fun activeAccountKey(): String =
        runCatching { MyspotiRuntime.host.accounts.list.value.active }.getOrNull()?.takeIf { it.isNotBlank() } ?: "default"

    internal suspend fun checkIfDue(context: Context) {
        if (!pollMutex.tryLock()) return
        try {
            val prefs = context.getSharedPreferences(PREFS, 0)
            val now = System.currentTimeMillis()
            val needsReseed = prefs.getBoolean(KEY_RESEED, false)
            if (!needsReseed && now - prefs.getLong(KEY_AT, 0L) in 0 until GAP_MS) return

            val page = MyspotiRuntime.api.home.whatsNewFeed(0, 30, WhatsNewContent.ALL)
            val items = page.items.mapNotNull { entry ->
                val album = entry.album
                val episode = entry.episode
                when {
                    album != null -> {
                        val source = album.artists.firstOrNull()
                        val sourceId = "artist:${source?.uri?.ifBlank { source.name } ?: "unknown"}"
                        val sourceName = album.artists.joinToString { it.name }.ifBlank { album.name }
                        UploadItem(
                            id = album.uri,
                            sourceId = sourceId,
                            sourceName = sourceName,
                            title = album.name,
                            publishedAtMs = UploadNotificationTracker.parsePublishedAtMs(album.releaseDate),
                            kind = UploadItem.Kind.ALBUM,
                        )
                    }
                    episode != null -> {
                        val showUri = episode.show?.uri.orEmpty()
                        val showName = episode.show?.name.orEmpty()
                        val sourceId = "show:${showUri.ifBlank { showName.ifBlank { "unknown" } }}"
                        val sourceName = showName.ifBlank { episode.name }
                        UploadItem(
                            id = episode.uri,
                            sourceId = sourceId,
                            sourceName = sourceName,
                            title = episode.name,
                            publishedAtMs = UploadNotificationTracker.parsePublishedAtMs(episode.releaseDate),
                            kind = UploadItem.Kind.EPISODE,
                        )
                    }
                    else -> null
                }
            }

            val currentState = loadState(prefs)
            val result = UploadNotificationTracker.evaluate(
                state = currentState,
                accountKey = activeAccountKey(),
                feed = items,
                nowMs = now,
                reseed = needsReseed,
            )
            saveState(prefs, result.nextState, now)
            AppLog.d(
                "new releases: ${items.size} in feed, seeded=${result.baselineSeeded}, " +
                    "dup=${result.suppressedDuplicates}, backlog=${result.suppressedBacklog}",
            )
            if (!on) return
            when (val batch = result.batch) {
                NotificationBatch.None -> Unit
                is NotificationBatch.Individual -> showIndividual(context, batch.items)
                is NotificationBatch.Summary -> showSummary(context, batch)
            }
        } finally {
            pollMutex.unlock()
        }
    }

    private fun loadState(prefs: android.content.SharedPreferences): TrackerState {
        val raw = prefs.getString(KEY_TRACKER, null)
        if (!raw.isNullOrBlank()) {
            val decoded = runCatching { decodeState(raw) }.getOrNull()
            if (decoded != null) return decoded
        }
        // Migrate legacy flat seen list as already seeded so existing users don't get a backlog storm on upgrade.
        val legacySeen = prefs.getString(KEY_SEEN, null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
        return if (legacySeen.isNotEmpty()) {
            TrackerState(
                accountKey = activeAccountKey(),
                seeded = true,
                watermarks = emptyMap(),
                notifiedIds = legacySeen.distinct().take(UploadNotificationTracker.MAX_NOTIFIED_IDS),
            )
        } else {
            TrackerState()
        }
    }

    private fun saveState(prefs: android.content.SharedPreferences, state: TrackerState, nowMs: Long) {
        prefs.edit()
            .putString(KEY_TRACKER, encodeState(state))
            .putString(KEY_SEEN, state.notifiedIds.joinToString("\n"))
            .putBoolean(KEY_RESEED, false)
            .putLong(KEY_AT, nowMs)
            .apply()
    }

    private fun encodeState(state: TrackerState): String {
        val wmJson = JSONObject()
        state.watermarks.forEach { (sourceId, wm) ->
            wmJson.put(
                sourceId,
                JSONObject()
                    .put("id", wm.lastSeenItemId)
                    .put("ts", wm.lastSeenPublishedAtMs),
            )
        }
        val notifiedJson = JSONArray()
        state.notifiedIds.forEach { notifiedJson.put(it) }
        return JSONObject()
            .put("accountKey", state.accountKey)
            .put("seeded", state.seeded)
            .put("watermarks", wmJson)
            .put("notifiedIds", notifiedJson)
            .toString()
    }

    private fun decodeState(raw: String): TrackerState {
        val root = JSONObject(raw)
        val wmMap = LinkedHashMap<String, SourceWatermark>()
        val wmObj = root.optJSONObject("watermarks")
        if (wmObj != null) {
            val keys = wmObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val entry = wmObj.optJSONObject(k) ?: continue
                wmMap[k] = SourceWatermark(
                    lastSeenItemId = entry.optString("id"),
                    lastSeenPublishedAtMs = entry.optLong("ts", 0L),
                )
            }
        }
        val ids = ArrayList<String>()
        val arr = root.optJSONArray("notifiedIds")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val id = arr.optString(i)
                if (id.isNotBlank()) ids += id
            }
        }
        return TrackerState(
            accountKey = root.optString("accountKey"),
            seeded = root.optBoolean("seeded", false),
            watermarks = wmMap,
            notifiedIds = ids,
        )
    }

    private fun ensureChannelAndPermission(context: Context): NotificationManagerCompat? {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return null
        val manager = context.getSystemService(NotificationManager::class.java) ?: return null
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    context.getString(R.string.notify_releases_channel),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
        }
        return NotificationManagerCompat.from(context)
    }

    @SuppressLint("MissingPermission")
    private fun showIndividual(context: Context, items: List<UploadItem>) {
        val compat = ensureChannelAndPermission(context) ?: return
        items.forEach { item ->
            val rawId = item.id.substringAfterLast(':')
            val kindPath = if (item.kind == UploadItem.Kind.EPISODE) "episode" else "album"
            val open = Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com/$kindPath/$rawId"))
                .setClassName(context, "app.myspoti.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val notifyId = notificationIdFor(item.id)
            val tap = PendingIntent.getActivity(
                context,
                notifyId,
                open,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val titleRes = if (item.kind == UploadItem.Kind.EPISODE) {
                R.string.aa_notify_episode_title
            } else {
                R.string.notify_release_title
            }
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.msp_ic_notification)
                .setContentTitle(context.getString(titleRes, item.sourceName))
                .setContentText(item.title)
                .setContentIntent(tap)
                .setAutoCancel(true)
                .setGroup(GROUP)
                .build()
            runCatching { compat.notify(notifyId, n) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun showSummary(context: Context, batch: NotificationBatch.Summary) {
        val compat = ensureChannelAndPermission(context) ?: return
        val open = Intent().setClassName(context, "app.myspoti.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val tap = PendingIntent.getActivity(
            context,
            SUMMARY_NOTIFICATION_ID,
            open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val style = NotificationCompat.InboxStyle()
            .setBigContentTitle(context.getString(R.string.aa_notify_summary_title, batch.totalCount))
        batch.items.take(5).forEach { style.addLine("${it.sourceName} — ${it.title}") }
        val preview = batch.items.take(3).joinToString { it.title }
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.msp_ic_notification)
            .setContentTitle(context.getString(R.string.aa_notify_summary_title, batch.totalCount))
            .setContentText(preview)
            .setStyle(style)
            .setNumber(batch.totalCount)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setGroup(GROUP)
            .setGroupSummary(true)
            .build()
        runCatching { compat.notify(SUMMARY_NOTIFICATION_ID, n) }
    }

    internal fun notificationIdFor(itemId: String): Int =
        ((itemId.hashCode() and 0x7FFF_FFFF) % 1_000_000_000) + 10_000
}
