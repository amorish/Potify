package com.music.spotui.ui.vibes

import com.music.spotui.data.entity.LyricLine
import java.util.Locale

/** One intensity bucket from YouTube's "Most Replayed" heatmap. */
data class HeatMarker(
    val startMs: Long,
    val durationMs: Long,
    val score: Double,
)

/** Simple non-music skip interval (e.g. SponsorBlock `intro`, `outro`, `music_offtopic`). */
data class SkipRange(
    val startMs: Long,
    val endMs: Long,
)

/**
 * Pure JVM-testable "Best Part" picker inspired by BitChord:
 * Priority:
 * 1. YouTube "Most Replayed" heatmap peak (`heatMarkers` / `macroMarkersListEntity`).
 * 2. Synced lyrics chorus (most-repeated 2..4 line block).
 * 3. SponsorBlock-safe fallback at 32% of duration.
 *
 * Returns `0L` only when the stream is a short preview (`durationMs in 1..40_000L`).
 */
object VibesBestPart {
    private const val SHORT_PREVIEW_MAX_MS = 40_000L
    private val HEAT_OBJ_RE = Regex("""\{[^{}]{0,260}"intensityScoreNormalized"[^{}]{0,260}\}""")
    private val START_RE = Regex(""""startMillis"\s*:\s*"?(\d+)"?""")
    private val DUR_RE = Regex(""""durationMillis"\s*:\s*"?(\d+)"?""")
    private val SCORE_RE = Regex(""""intensityScoreNormalized"\s*:\s*([0-9.eE+-]+)""")
    private val NORMALIZE_RE = Regex("""[^a-z0-9\s]+""")
    private val SPACES_RE = Regex("""\s+""")

    fun parseHeatMarkers(json: String?): List<HeatMarker> {
        if (json.isNullOrBlank()) return emptyList()
        if (!json.contains("intensityScoreNormalized")) return emptyList()
        val out = ArrayList<HeatMarker>()
        for (objMatch in HEAT_OBJ_RE.findAll(json)) {
            val obj = objMatch.value
            val start = START_RE.find(obj)?.groupValues?.get(1)?.toLongOrNull() ?: continue
            val dur = DUR_RE.find(obj)?.groupValues?.get(1)?.toLongOrNull() ?: continue
            val score = SCORE_RE.find(obj)?.groupValues?.get(1)?.toDoubleOrNull() ?: continue
            if (dur > 0L && score.isFinite()) {
                out += HeatMarker(start, dur, score.coerceIn(0.0, 1.0))
            }
        }
        return if (out.size >= 4) out else emptyList()
    }

    /**
     * Picks the highest-intensity rolling window of [snippetMs] inside the playable body
     * (skipping the first 10% intro and leaving room before the final 12% outro).
     */
    fun pickFromHeatmap(
        markers: List<HeatMarker>,
        durationMs: Long,
        snippetMs: Long = VibesFeedLogic.SNIPPET_MS,
        skipRanges: List<SkipRange> = emptyList(),
    ): Long? {
        if (markers.size < 4 || durationMs <= SHORT_PREVIEW_MAX_MS) return null
        val minStart = (durationMs * 0.10).toLong().coerceAtLeast(8_000L)
        val maxStart = (durationMs - maxOf(snippetMs, (durationMs * 0.12).toLong())).coerceAtLeast(minStart)
        if (maxStart <= minStart) return null
        val sorted = markers.sortedBy { it.startMs }
        var bestStart: Long? = null
        var bestScore = -1.0
        for (i in sorted.indices) {
            val candidate = sorted[i].startMs
            if (candidate < minStart || candidate > maxStart) continue
            if (skipRanges.any { candidate in it.startMs until it.endMs }) continue
            val windowEnd = candidate + snippetMs
            var sum = 0.0
            var weight = 0.0
            for (j in i until sorted.size) {
                val m = sorted[j]
                if (m.startMs >= windowEnd) break
                val overlap = (minOf(windowEnd, m.startMs + m.durationMs) - maxOf(candidate, m.startMs)).coerceAtLeast(0L)
                if (overlap > 0L) {
                    sum += m.score * overlap
                    weight += overlap
                }
            }
            if (weight <= 0.0) continue
            val avg = sum / weight
            if (avg > bestScore) {
                bestScore = avg
                bestStart = candidate
            }
        }
        return bestStart
    }

    /**
     * Detects the most-repeated 2..4 line chorus block from synced lyrics.
     * Avoids cold opens (< 8 s) and trailing outros.
     */
    fun pickFromLyrics(
        lines: List<LyricLine>,
        durationMs: Long,
        snippetMs: Long = VibesFeedLogic.SNIPPET_MS,
        skipRanges: List<SkipRange> = emptyList(),
    ): Long? {
        if (lines.size < 4) return null
        val effectiveDur = durationMs.takeIf { it > 0L } ?: (lines.last().timeMs + 15_000L)
        if (effectiveDur <= SHORT_PREVIEW_MAX_MS) return null
        val maxStart = (effectiveDur - minOf(snippetMs, 15_000L)).coerceAtLeast(8_000L)
        val norm = lines.map { line ->
            SPACES_RE.replace(NORMALIZE_RE.replace(line.text.lowercase(Locale.ROOT), " "), " ").trim()
        }
        val counts = HashMap<String, Int>()
        val firstIndex = HashMap<String, Int>()
        for (i in lines.indices) {
            val t = norm[i]
            if (t.length < 10) continue
            counts[t] = (counts[t] ?: 0) + 1
            firstIndex.putIfAbsent(t, i)
        }
        var bestLineIdx = -1
        var bestScore = 0
        for (i in lines.indices) {
            val start = lines[i].timeMs
            if (start < 8_000L || start > maxStart) continue
            if (skipRanges.any { start in it.startMs until it.endMs }) continue
            val t = norm[i]
            if (t.length < 10) continue
            val c = counts[t] ?: 0
            if (c < 2) continue
            val pairBonus = if (i + 1 < lines.size && (counts[norm[i + 1]] ?: 0) >= 2) 3 else 0
            val tripleBonus = if (i + 2 < lines.size && (counts[norm[i + 2]] ?: 0) >= 2) 2 else 0
            val earlyChorusBoost = if (firstIndex[t] == i) 1 else 0
            val score = c * 3 + pairBonus + tripleBonus + earlyChorusBoost
            if (score > bestScore) {
                bestScore = score
                bestLineIdx = i
            }
        }
        return if (bestLineIdx >= 0) {
            lines[bestLineIdx].timeMs.coerceIn(0L, maxStart)
        } else null
    }

    /**
     * Chooses the start timestamp in strict BitChord priority:
     * Heatmap peak -> Synced lyrics chorus -> SponsorBlock-safe 32% fallback.
     */
    fun chooseBestStartMs(
        durationMs: Long,
        heatmapPeakMs: Long? = null,
        chorusStartMs: Long? = null,
        skipRanges: List<SkipRange> = emptyList(),
        snippetMs: Long = VibesFeedLogic.SNIPPET_MS,
    ): Long {
        if (durationMs in 1L..SHORT_PREVIEW_MAX_MS) return 0L
        val maxStart = if (durationMs > 0L) (durationMs - 15_000L).coerceAtLeast(0L) else Long.MAX_VALUE
        fun accept(candidate: Long?): Long? {
            if (candidate == null || candidate < 0L) return null
            val clamped = candidate.coerceAtMost(maxStart)
            return if (skipRanges.any { clamped in it.startMs until it.endMs }) null else clamped
        }
        accept(heatmapPeakMs)?.let { return it }
        accept(chorusStartMs)?.let { return it }
        if (durationMs <= 0L) return 0L
        val fallback = (durationMs * 0.32f).toLong().coerceIn(0L, maxStart)
        val skipped = skipRanges.firstOrNull { fallback in it.startMs until it.endMs }
        return if (skipped != null) skipped.endMs.coerceIn(0L, maxStart) else fallback
    }

    /** Heuristic detecting known ~30 s preview URLs (Spotify CDN) vs full audio streams. */
    fun isLikelyShortPreviewUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        return lower.contains("p.scdn.co/mp3-preview") || lower.contains("audio-preview") || lower.contains("scdn.co/mp3-preview")
    }
}
