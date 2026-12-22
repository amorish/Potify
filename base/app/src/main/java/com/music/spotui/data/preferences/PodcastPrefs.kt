package com.music.spotui.data.preferences

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.music.spotui.data.entity.SongsModel
import com.music.spotui.di.Graph
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** How a show page lists its episodes, besides the newest / oldest order. */
enum class EpisodeFilter {
    /** Spotify's own order. */
    ALL,
    /** Episodes not played yet first, the played ones after them (each group keeps its order). */
    UNPLAYED_FIRST,
    /** Played episodes are left out. */
    HIDE_PLAYED;

    fun next(): EpisodeFilter = entries[(ordinal + 1) % entries.size]

    /** [episodes] in this filter's order; [played] says which of them are finished. */
    fun apply(episodes: List<SongsModel>, played: (SongsModel) -> Boolean): List<SongsModel> = when (this) {
        ALL -> episodes
        UNPLAYED_FIRST -> episodes.sortedBy { if (played(it)) 1 else 0 }
        HIDE_PLAYED -> episodes.filterNot(played)
    }
}

/**
 * What the app remembers about podcasts on this phone: the episode filter chosen on a show page
 * (per show, the last choice for the shows not chosen yet), when each show was last opened, and
 * the date of the newest episode seen, for the "new episode" marks. Nothing is sent anywhere.
 */
object PodcastPrefs {
    private const val FILE = "podcast_state"
    /** The cheap "newest episode" check of a show is repeated at most this often. */
    private const val CHECK_EVERY_MS = 6 * 3_600_000L

    private fun prefs() = Graph.app.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Bumped on every change a mark depends on, so a composable reading [hasNew] redraws. */
    private var tick by mutableIntStateOf(0)

    fun filter(showId: String): EpisodeFilter {
        val p = prefs()
        val v = p.getString("filter:$showId", null) ?: p.getString("filter", null)
        return EpisodeFilter.entries.firstOrNull { it.name == v } ?: EpisodeFilter.ALL
    }

    fun setFilter(showId: String, filter: EpisodeFilter) {
        prefs().edit().putString("filter:$showId", filter.name).putString("filter", filter.name).apply()
    }

    /** The filter of "Your Episodes" (remembered on its own). */
    fun libraryFilter(): EpisodeFilter {
        val v = prefs().getString("filter:library", null)
        return EpisodeFilter.entries.firstOrNull { it.name == v } ?: EpisodeFilter.ALL
    }

    fun setLibraryFilter(filter: EpisodeFilter) {
        prefs().edit().putString("filter:library", filter.name).apply()
    }

    /** When [showId] was last opened (ms), 0 when never. */
    fun lastOpened(showId: String): Long = prefs().getLong("opened:$showId", 0L)

    /** The show page was opened: [newest] is its newest episode's release date seen there. */
    fun markOpened(showId: String, newest: String, followed: Boolean) {
        if (showId.isBlank()) return
        prefs().edit().apply {
            putLong("opened:$showId", System.currentTimeMillis())
            if (newest.isNotBlank()) putString("latest:$showId", newest)
            putBoolean("followed:$showId", followed)
        }.apply()
        tick++
    }

    /** The follow button was used on the show page. */
    fun setFollowed(showId: String, followed: Boolean) {
        if (showId.isBlank()) return
        prefs().edit().putBoolean("followed:$showId", followed).apply()
        tick++
    }

    fun isFollowed(showId: String): Boolean = prefs().getBoolean("followed:$showId", false)

    /** Release date of the newest episode known for [showId] ("" when never seen). */
    fun latest(showId: String): String = prefs().getString("latest:$showId", "").orEmpty()

    /** The cheap check is due: never done, or older than a few hours. */
    fun checkDue(showId: String): Boolean = System.currentTimeMillis() - prefs().getLong("checked:$showId", 0L) > CHECK_EVERY_MS

    /** The cheap check answered: [newest] is the newest episode's release date. */
    fun checked(showId: String, newest: String) {
        prefs().edit().apply {
            putLong("checked:$showId", System.currentTimeMillis())
            if (newest > latest(showId)) putString("latest:$showId", newest)
        }.apply()
        tick++
    }

    /** True when [release] is after [since] (ms); a date without a time counts from its start. */
    fun releasedAfter(release: String, since: Long): Boolean {
        if (release.isBlank() || since <= 0L) return false
        // Spotify gives a plain date ("2026-10-27") nearly always: no exception for the common case.
        val ms = (if (release.length > 10) runCatching { Instant.parse(release).toEpochMilli() }.getOrNull() else null)
            ?: runCatching { LocalDate.parse(release.take(10)).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
            ?: return false
        return ms > since
    }

    /** The cheap check for [showId] when it is due: one episode asked for, at most every few hours. */
    suspend fun refresh(showId: String) {
        if (!isFollowed(showId) || lastOpened(showId) == 0L || !checkDue(showId)) return
        checked(showId, Graph.api.latestEpisodeDate(showId))
    }

    /** A followed show has an episode released since the user last opened it. */
    fun hasNew(showId: String): Boolean {
        @Suppress("UNUSED_VARIABLE") val read = tick
        if (!isFollowed(showId)) return false
        return releasedAfter(latest(showId), lastOpened(showId))
    }

    /** Reactive finished state overrides (`episode:<id>` / `chapter:<id>` -> finished). */
    val finishedOverrides = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()

    fun normalizedEpisodeUrl(urlOrUri: String): String = when {
        urlOrUri.startsWith("spotify:episode:") -> "episode:${urlOrUri.removePrefix("spotify:episode:")}"
        urlOrUri.startsWith("spotify:chapter:") -> "chapter:${urlOrUri.removePrefix("spotify:chapter:")}"
        else -> urlOrUri
    }

    fun isFinished(episode: SongsModel): Boolean {
        val norm = normalizedEpisodeUrl(episode.url)
        return finishedOverrides[norm]
            ?: if (prefs().contains("fin:$norm")) prefs().getBoolean("fin:$norm", false)
            else episode.played
    }

    fun setEpisodeFinished(urlOrUri: String, finished: Boolean) {
        val norm = normalizedEpisodeUrl(urlOrUri)
        if (norm.isBlank()) return
        finishedOverrides[norm] = finished
        runCatching {
            val p = prefs()
            p.edit().putBoolean("fin:$norm", finished).apply()
            val last = lastPlayedEpisode()
            if (finished && last != null && normalizedEpisodeUrl(last.url) == norm) {
                p.edit().remove("last_episode").apply()
            } else if (!finished && last != null && normalizedEpisodeUrl(last.url) == norm) {
                recordEpisodeProgress(last.copy(played = false))
            }
        }
        tick++
    }

    fun recordEpisodeProgress(episode: SongsModel) {
        val norm = normalizedEpisodeUrl(episode.url)
        if (norm.isBlank() || episode.title.isBlank()) return
        runCatching {
            val existing = lastPlayedEpisode()?.takeIf { normalizedEpisodeUrl(it.url) == norm }
            val pos = episode.playedPositionMs.coerceAtLeast(0L)
            val json = org.json.JSONObject()
                .put("id", episode.id)
                .put("url", norm)
                .put("title", episode.title)
                .put("singer", episode.singer.ifBlank { existing?.singer.orEmpty() })
                .put("publisher", episode.publisher.ifBlank { existing?.publisher.orEmpty() })
                .put("coverUri", episode.coverUri.ifBlank { existing?.coverUri.orEmpty() })
                .put("durationMs", episode.durationMs.takeIf { it > 0 } ?: existing?.durationMs ?: 0)
                .put("playedPositionMs", pos)
                .put("releaseDate", episode.releaseDate.ifBlank { existing?.releaseDate.orEmpty() })
                .put("showId", episode.showId.ifBlank { existing?.showId.orEmpty() })
                .put("description", episode.description.ifBlank { existing?.description.orEmpty() })
                .put("atMs", System.currentTimeMillis())
                .toString()
            prefs().edit()
                .putString("last_episode", json)
                .putLong("pos:$norm", pos)
                .apply()
            finishedOverrides[norm] = false
        }
        tick++
    }

    fun recordEpisodePlayback(
        uri: String,
        title: String,
        showName: String,
        coverUri: String,
        durationMs: Long,
        positionMs: Long,
    ) {
        val norm = normalizedEpisodeUrl(uri)
        if (norm.isBlank() || title.isBlank()) return
        val existing = lastPlayedEpisode()?.takeIf { normalizedEpisodeUrl(it.url) == norm }
        val dur = durationMs.toInt().takeIf { it > 0 } ?: existing?.durationMs ?: 0
        // Consider finished if within last 2% or 5 seconds of a non-trivial episode
        val completionThreshold = if (dur > 30_000) (dur * 0.98).toLong().coerceAtMost(dur - 5_000L) else Long.MAX_VALUE
        if (dur > 30_000 && positionMs >= completionThreshold) {
            setEpisodeFinished(norm, true)
            return
        }
        val ep = SongsModel(
            id = existing?.id ?: norm.hashCode(),
            title = title,
            album = showName,
            singer = showName,
            coverUri = coverUri.ifBlank { existing?.coverUri.orEmpty() },
            url = norm,
            durationMs = dur,
            description = existing?.description.orEmpty(),
            releaseDate = existing?.releaseDate.orEmpty(),
            played = false,
            playedPositionMs = positionMs.coerceAtLeast(0L),
            showId = existing?.showId.orEmpty(),
            publisher = existing?.publisher.orEmpty(),
        )
        recordEpisodeProgress(ep)
    }

    fun lastPlayedEpisode(): SongsModel? {
        @Suppress("UNUSED_VARIABLE") val read = tick
        val raw = runCatching { prefs().getString("last_episode", null) }.getOrNull().orEmpty()
        if (raw.isBlank()) return null
        return runCatching {
            val o = org.json.JSONObject(raw)
            val url = o.getString("url")
            if (isFinished(SongsModel(id = 0, title = "", album = "", singer = "", coverUri = "", url = url, played = false))) return null
            val savedPos = prefs().getLong("pos:$url", o.optLong("playedPositionMs", 0L))
            SongsModel(
                id = o.optInt("id", url.hashCode()),
                title = o.getString("title"),
                album = o.optString("singer"),
                singer = o.optString("singer"),
                coverUri = o.optString("coverUri"),
                url = url,
                durationMs = o.optInt("durationMs", 0),
                description = o.optString("description"),
                releaseDate = o.optString("releaseDate"),
                played = false,
                playedPositionMs = savedPos,
                showId = o.optString("showId"),
                publisher = o.optString("publisher"),
            )
        }.getOrNull()
    }

    fun effectivePositionMs(episode: SongsModel): Long {
        @Suppress("UNUSED_VARIABLE") val read = tick
        val norm = normalizedEpisodeUrl(episode.url)
        if (isFinished(episode)) return 0L
        val savedPos = prefs().getLong("pos:$norm", -1L)
        val last = lastPlayedEpisode()
        val lastPos = if (last != null && normalizedEpisodeUrl(last.url) == norm) last.playedPositionMs else 0L
        return maxOf(episode.playedPositionMs, savedPos, lastPos).coerceAtLeast(0L)
    }
}
