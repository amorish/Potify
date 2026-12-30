package com.music.spotui.extensions

import app.myspoti.extensions.LyricsResult
import com.music.spotui.data.api.LyricsExtras
import com.music.spotui.data.entity.LyricLine
import com.music.spotui.data.entity.LyricWord
import com.music.spotui.data.entity.Lyrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The order hooks are asked in, without Android: every extension providing the hook is asked
 * at once (each on its own thread, within its time limit), and the answers are taken in
 * priority order ([Registry.byPriority]: the user's order on the Installed tab, else
 * installation order), so the higher one wins a tie and a slow one never makes a quick one wait
 * longer than its own limit.
 */
object HookDispatch {
    /** Grace window letting a higher-priority source finish before accepting a faster lower-priority hit. */
    internal const val AUDIO_RACE_GRACE_MS = 1_200L
    /** Shortened grace when every pending higher-priority source recently timed out or lagged badly. */
    internal const val DEGRADED_RACE_GRACE_MS = 250L

    suspend fun <C, R : Any> audioSource(candidates: List<C>, ask: suspend (C) -> R?): Pair<C, R>? =
        firstInOrderWithin(candidates, AUDIO_RACE_GRACE_MS, ask)

    /**
     * Adaptive, accuracy-ranked audio race:
     * - Asks all candidates concurrently.
     * - Picks the highest-scoring plausible answer (ties keep user priority order).
     * - Returns immediately if priority #0 answers with a tight/exact match.
     * - Uses [graceMsFor] on the still-pending higher-priority candidates so degraded sources
     *   cannot stall playback for the full [AUDIO_RACE_GRACE_MS].
     */
    suspend fun <C, R : Any> audioSourceRanked(
        candidates: List<C>,
        graceMsFor: (pendingAbove: List<C>) -> Long = { AUDIO_RACE_GRACE_MS },
        score: (index: Int, answer: R) -> Int,
        isExactTopMatch: (answer: R) -> Boolean = { true },
        ask: suspend (C) -> R?,
    ): Pair<C, R>? = coroutineScope {
        if (candidates.isEmpty()) return@coroutineScope null
        val asked = candidates.map { c -> async { answer { ask(c) } } }
        val done = BooleanArray(asked.size)
        val results = arrayOfNulls<Any>(asked.size)
        suspend fun awaitOne() = select<Unit> {
            asked.forEachIndexed { i, d -> if (!done[i]) d.onAwait { done[i] = true; results[i] = it } }
        }
        @Suppress("UNCHECKED_CAST")
        fun bestIndex(): Int? = results.indices
            .filter { results[it] != null }
            .maxWithOrNull(compareBy<Int> { score(it, results[it] as R) }.thenByDescending { -it })
        @Suppress("UNCHECKED_CAST")
        fun settled(): Boolean {
            val b = bestIndex() ?: return false
            if (b == 0 && isExactTopMatch(results[0] as R)) return true
            return (0 until b).all { done[it] } && done.all { it }
        }
        @Suppress("UNCHECKED_CAST")
        fun canFinishEarly(): Boolean {
            val b = bestIndex() ?: return false
            if (b == 0 && isExactTopMatch(results[0] as R)) return true
            return (0 until b).all { done[it] } && (isExactTopMatch(results[b] as R))
        }
        try {
            while (bestIndex() == null && done.any { !it }) awaitOne()
            val firstBest = bestIndex() ?: return@coroutineScope null
            if (!settled() && !canFinishEarly()) {
                val pendingAbove = (0 until firstBest).filter { !done[it] }.map { candidates[it] }
                val pending = pendingAbove.ifEmpty { candidates.indices.filter { !done[it] }.map { candidates[it] } }
                val waitMs = graceMsFor(pending).coerceAtLeast(0L)
                if (waitMs > 0L) {
                    withTimeoutOrNull(waitMs) {
                        while (!settled() && !canFinishEarly() && done.any { !it }) awaitOne()
                    }
                }
            }
            val win = bestIndex()!!
            @Suppress("UNCHECKED_CAST")
            candidates[win] to results[win] as R
        } finally {
            asked.forEach { it.cancel() }
        }
    }

    /**
     * The first non-null answer in [candidates]' order. Answers behind it are not waited for
     * (they are cancelled); a failure is no answer.
     */
    suspend fun <C, R : Any> firstInOrder(candidates: List<C>, ask: suspend (C) -> R?): Pair<C, R>? = coroutineScope {
        val asked = candidates.map { c -> c to async { answer { ask(c) } } }
        for ((c, job) in asked) {
            val r = job.await() ?: continue
            asked.forEach { it.second.cancel() }
            return@coroutineScope c to r
        }
        null
    }

    /**
     * The first non-null answer in [candidates]' order, but a slow candidate does not hold back one
     * below it that already answered for longer than [graceMs]: once any answer is in, the ones
     * above it still asking get that long, then the highest answer in hand wins (the rest are
     * cancelled). With every candidate above it done, the answer is taken at once.
     */
    suspend fun <C, R : Any> firstInOrderWithin(candidates: List<C>, graceMs: Long, ask: suspend (C) -> R?): Pair<C, R>? = coroutineScope {
        val asked = candidates.map { c -> async { answer { ask(c) } } }
        val done = BooleanArray(asked.size)
        val results = arrayOfNulls<Any>(asked.size)
        suspend fun awaitOne() = select<Unit> {
            asked.forEachIndexed { i, d -> if (!done[i]) d.onAwait { done[i] = true; results[i] = it } }
        }
        fun best() = results.indices.firstOrNull { results[it] != null }
        // The best answer is final when every candidate above it is done.
        fun settled() = best()?.let { b -> (0 until b).all { done[it] } } == true
        try {
            while (best() == null && done.any { !it }) awaitOne()
            if (best() == null) return@coroutineScope null
            if (!settled()) withTimeoutOrNull(graceMs) { while (!settled()) awaitOne() }
            val b = best()!!
            @Suppress("UNCHECKED_CAST")
            candidates[b] to results[b] as R
        } finally {
            asked.forEach { it.cancel() }
        }
    }

    /** The best answer by [rank] (higher is better), ties to the earlier candidate. Waits for all. */
    suspend fun <C, R : Any> bestInOrder(candidates: List<C>, rank: (R) -> Int, ask: suspend (C) -> R?): Pair<C, R>? = coroutineScope {
        val asked = candidates.map { c -> c to async { answer { ask(c) } } }
        var best: Pair<C, R>? = null
        for ((c, job) in asked) {
            val r = job.await() ?: continue
            if (best == null || rank(r) > rank(best.second)) best = c to r
        }
        best
    }

    /**
     * Every candidate asked at once, the answers handed to [use] in rounds until it takes one
     * (non-null). A round starts once an answer is in, then waits [graceMs] at most for better
     * ones: it starts sooner when the best answer so far fits [bestFit] and every candidate before
     * it has answered. A round holds the answers not tried yet, best [fit] first, ties in
     * [candidates]' order; the answers that come in during [use] make the next round. The
     * candidates still asking are cancelled once [use] takes one or none is left to ask.
     */
    suspend fun <C, R : Any, T : Any> inRounds(
        candidates: List<C>,
        ask: suspend (C) -> R?,
        fit: (R) -> Int,
        bestFit: Int,
        graceMs: (bestSoFar: Int) -> Long,
        use: suspend (List<Pair<C, R>>) -> T?,
    ): T? = coroutineScope {
        val asked = candidates.map { c -> async { answer { ask(c) } } }
        val done = BooleanArray(asked.size)
        val results = arrayOfNulls<Any>(asked.size)
        val tried = BooleanArray(asked.size)
        suspend fun awaitOne() = select<Unit> {
            asked.forEachIndexed { i, d -> if (!done[i]) d.onAwait { done[i] = true; results[i] = it } }
        }
        @Suppress("UNCHECKED_CAST")
        fun fresh() = results.indices.filter { !tried[it] && results[it] != null }
            .sortedWith(compareByDescending<Int> { fit(results[it] as R) }.thenBy { it })
        @Suppress("UNCHECKED_CAST")
        fun ready(): Boolean {
            val best = fresh().firstOrNull() ?: return false
            return fit(results[best] as R) >= bestFit && (0 until best).all { done[it] }
        }
        try {
            var taken: T? = null
            while (taken == null) {
                while (fresh().isEmpty() && done.any { !it }) awaitOne()
                val first = fresh().firstOrNull() ?: break
                @Suppress("UNCHECKED_CAST")
                withTimeoutOrNull(graceMs(fit(results[first] as R))) {
                    while (done.any { !it } && !ready()) awaitOne()
                }
                val round = fresh().onEach { tried[it] = true }
                @Suppress("UNCHECKED_CAST")
                taken = use(round.map { candidates[it] to results[it] as R })
            }
            taken
        } finally {
            asked.forEach { it.cancel() }
        }
    }

    /** Whether [Hook.LYRICS] should briefly defer behind active audio lookup on a shared JS thread. */
    fun shouldDeferLyrics(providesAudio: Boolean, audioActive: Boolean): Boolean = providesAudio && audioActive

    private suspend fun <R> answer(block: suspend () -> R?): R? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

/**
 * Pure JVM sanity guard and accuracy scorer for extension `AudioStream` responses:
 * - Rejects obvious 30 s preview snippets and sped-up/slowed/extended mismatches.
 * - Ranks valid matches by duration closeness, `recordingId`, user priority, and lossless quality.
 */
object ExtensionAudioGuard {
    fun isDurationPlausible(expectedMs: Long, announcedMs: Long?): Boolean {
        if (expectedMs < 45_000L || announcedMs == null || announcedMs <= 0L) return true
        // Reject obvious 30 s preview clips returned for a full-length song.
        if (announcedMs < 35_000L) return false
        val tolerance = maxOf(18_000L, (expectedMs * 0.12).toLong())
        return kotlin.math.abs(announcedMs - expectedMs) <= tolerance
    }

    fun isTightDurationMatch(expectedMs: Long, announcedMs: Long?): Boolean {
        if (expectedMs <= 0L || announcedMs == null || announcedMs <= 0L) return true
        return kotlin.math.abs(announcedMs - expectedMs) <= 4_500L
    }

    private fun isLossless(codec: String?, mimeType: String?, sourceLabel: String?): Boolean {
        val combined = listOfNotNull(codec, mimeType, sourceLabel).joinToString(" ").lowercase()
        return "flac" in combined || "alac" in combined || "wav" in combined || "lossless" in combined || "pcm" in combined
    }

    fun scoreStream(
        expectedDurationMs: Long,
        announcedDurationMs: Long?,
        codec: String?,
        mimeType: String?,
        sourceLabel: String?,
        bitDepth: Int?,
        sampleRate: Int?,
        hasRecordingId: Boolean,
        priorityIndex: Int,
        candidateCount: Int,
    ): Int {
        val durationScore = if (expectedDurationMs > 0L && announcedDurationMs != null && announcedDurationMs > 0L) {
            val delta = kotlin.math.abs(announcedDurationMs - expectedDurationMs)
            when {
                delta <= 1_500L -> 60
                delta <= 4_000L -> 48
                delta <= 8_000L -> 32
                delta <= 15_000L -> 16
                else -> 4
            }
        } else 20
        val recordingScore = if (hasRecordingId) 18 else 0
        val priorityScore = (candidateCount - priorityIndex).coerceAtLeast(0) * 6
        val qualityScore = when {
            isLossless(codec, mimeType, sourceLabel) && ((bitDepth ?: 0) >= 24 || (sampleRate ?: 0) >= 48_000) -> 14
            isLossless(codec, mimeType, sourceLabel) -> 10
            else -> 0
        }
        return durationScore + recordingScore + priorityScore + qualityScore
    }
}

/**
 * Tracks recent transient timeouts/errors and rolling latency per audio extension so degraded
 * top-priority sources temporarily shorten their race grace window without losing priority when healthy.
 */
class ProviderHealthTracker(
    private val baseGraceMs: Long = HookDispatch.AUDIO_RACE_GRACE_MS,
    private val degradedGraceMs: Long = HookDispatch.DEGRADED_RACE_GRACE_MS,
    private val slowLatencyMs: Long = 2_800L,
    private val issueThreshold: Int = 2,
) {
    private class Stats(var consecutiveIssues: Int = 0, var ewmaMs: Long = 0L)
    private val map = HashMap<String, Stats>()

    @Synchronized
    fun recordSuccess(id: String, latencyMs: Long) {
        val s = map.getOrPut(id) { Stats() }
        s.consecutiveIssues = 0
        val clamped = latencyMs.coerceAtLeast(1L)
        s.ewmaMs = if (s.ewmaMs == 0L) clamped else ((s.ewmaMs * 0.65) + (clamped * 0.35)).toLong()
    }

    @Synchronized
    fun recordIssue(id: String) {
        val s = map.getOrPut(id) { Stats() }
        s.consecutiveIssues = (s.consecutiveIssues + 1).coerceAtMost(10)
    }

    @Synchronized
    fun isDegraded(id: String): Boolean {
        val s = map[id] ?: return false
        return s.consecutiveIssues >= issueThreshold || s.ewmaMs >= slowLatencyMs
    }

    @Synchronized
    fun effectiveGraceMs(pendingProviderIds: List<String>): Long {
        if (pendingProviderIds.isEmpty()) return 0L
        return if (pendingProviderIds.all(::isDegraded)) degradedGraceMs else baseGraceMs
    }
}

/**
 * Lyrics from extensions next to the app's own: the extensions' answer is used when it is at
 * least as good (word by word > line by line > plain text; at the same level, with backing vocals
 * or a duet the other lacks), except against Spotify's own complete lyrics, which stay first at
 * the same level otherwise (they are what the official app shows, with colours).
 */
object LyricsMerge {
    /** Word by word 3, line by line 2, plain text 1. */
    fun level(l: Lyrics): Int = when {
        l.synced && l.wordSynced -> 3
        l.synced -> 2
        else -> 1
    }

    /** [level] first; at the same level, backing vocals of their own, then two singers, win the tie. */
    fun rank(l: Lyrics): Int = level(l) * 4 + (if (LyricsExtras.hasBacks(l)) 2 else 0) + (if (l.hasDuet) 1 else 0)

    /** Whether [own] is Spotify's own, complete lyrics. */
    fun isSpotifyComplete(own: Lyrics?): Boolean = own != null && own.colors != null && own.uncapped

    /** The better of the two; the translations, backing vocals and singers the other one carries are kept when the chosen has none. */
    fun choose(own: Lyrics?, fromExtension: Lyrics?): Lyrics? {
        if (fromExtension == null || fromExtension.isEmpty) return own
        if (own == null || own.isEmpty) return fromExtension
        val keptOwn = LyricsExtras.carry(own, fromExtension)
        val tookTheirs = fromExtension.copy(colors = own.colors).let { LyricsExtras.carry(it, own) }
        val mine = level(own)
        val theirs = level(fromExtension)
        return when {
            theirs > mine -> tookTheirs
            theirs < mine -> keptOwn
            // The same level: the one with backing vocals or a duet, once each has what it could take from the other.
            rank(tookTheirs) != rank(keptOwn) -> if (rank(tookTheirs) > rank(keptOwn)) tookTheirs else keptOwn
            isSpotifyComplete(own) -> keptOwn
            else -> tookTheirs
        }
    }

    /** An extension's checked answer as the app's lyrics. */
    fun toLyrics(r: LyricsResult): Lyrics = Lyrics(
        lines = r.lines.map { l ->
            LyricLine(
                timeMs = if (r.synced) l.startMs else 0,
                text = l.text,
                words = if (r.synced) l.words?.map { w -> LyricWord(w.startMs, w.endMs ?: 0, w.text) } else null,
                translation = l.translation, romanization = l.romanization, voice = l.voice, background = l.background,
            )
        },
        synced = r.synced,
        provider = r.provider,
        translationLanguage = r.translationLanguage,
    )
}
