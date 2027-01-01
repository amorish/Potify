package com.music.spotui.ui.vibes

import com.music.spotui.data.entity.SongsModel
import java.text.Normalizer
import java.util.Locale
import kotlin.random.Random

/** Discovery bucket tag displayed cleanly on each Clips card. */
enum class VibeCategory {
    FOR_YOU,
    YOU_MAY_KNOW,
    TRENDING,
    NICHE,
    EXPLORE,
}

/** One item in the vertical Clips discovery feed. */
data class VibeItem(
    val song: SongsModel,
    val category: VibeCategory,
) {
    val isExplore: Boolean get() = category == VibeCategory.EXPLORE
}

/**
 * Pure JVM-testable selection and pacing logic for Clips:
 * - Strictly excludes tracks already in Liked Songs, any user playlist, dismissed, seen today,
 *   or matching the same canonical title + primary artist (re-releases, remasters, remixes, etc.).
 * - Rejects derivative/edit/edition variants (remaster, anniversary, remix, slowed, reverb, lofi,
 *   super speed, sped up, deluxe, expanded, karaoke, instrumental, live/acoustic edits, etc.).
 * - Balanced 20-track discovery cycle (50% taste-matched):
 *   - 30% For your taste (6 FOR_YOU)
 *   - 20% You may know (4 YOU_MAY_KNOW)
 *   - 20% Trending (4 TRENDING)
 *   - 20% Deep cuts (4 NICHE)
 *   - 10% Explore (2 EXPLORE)
 * - Avoids placing the same primary artist consecutively and caps repeats per batch.
 */
object VibesFeedLogic {
    const val SNIPPET_MS = 28_000L
    const val FADE_IN_MS = 1_200L
    const val FADE_OUT_MS = 1_500L

    // 20-slot exact cycle: FOR_YOU=6 (30%), YOU_MAY_KNOW=4 (20%), TRENDING=4 (20%), NICHE=4 (20%), EXPLORE=2 (10%).
    // Zero consecutive duplicate categories (including wrap-around slot 20 -> slot 1).
    private val cycle = listOf(
        VibeCategory.FOR_YOU,
        VibeCategory.TRENDING,
        VibeCategory.NICHE,
        VibeCategory.FOR_YOU,
        VibeCategory.YOU_MAY_KNOW,
        VibeCategory.TRENDING,
        VibeCategory.FOR_YOU,
        VibeCategory.EXPLORE,
        VibeCategory.NICHE,
        VibeCategory.YOU_MAY_KNOW,
        VibeCategory.FOR_YOU,
        VibeCategory.TRENDING,
        VibeCategory.NICHE,
        VibeCategory.YOU_MAY_KNOW,
        VibeCategory.FOR_YOU,
        VibeCategory.TRENDING,
        VibeCategory.EXPLORE,
        VibeCategory.NICHE,
        VibeCategory.FOR_YOU,
        VibeCategory.YOU_MAY_KNOW,
    )

    fun primaryArtist(singer: String): String =
        singer.substringBefore(',').trim().lowercase(Locale.ROOT)

    private val diacriticsRegex = Regex("""\p{M}+""")
    private val bracketedRegex = Regex("""\([^)]*\)|\[[^\]]*]""")
    private val dashEditionRegex = Regex(
        """\s*[-–—:/|]\s*(?:\d+(?:st|nd|rd|th)\s+anniversary|\d{4}\s+remaster|remaster(?:ed)?|deluxe|super\s+deluxe|expanded|re-?release|rerelease|bonus|special\s+edition|collector'?s?\s+edition|mono|stereo|single\s+version|radio\s+edit|album\s+version|explicit|clean|version|edit|remix(?:es)?|rmx|rework|vip|extended|club\s+mix|dub\s+mix|bootleg|mashup|flip|slowed|reverb|lo-?\s?fi|super\s*speed|sped[\s-]*up|speed[\s-]*up|fast(?:\s+version)?|nightcore|daycore|8d|bass\s+boosted|acoustic|live|unplugged|demo|instrumental|karaoke|a\s*cappella|acapella|cover|tribute|anniversary).*$""",
        RegexOption.IGNORE_CASE,
    )
    private val featRegex = Regex("""\s+(?:feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE)
    private val trailingEditionWords = Regex(
        """\b(?:\d+(?:st|nd|rd|th)\s+anniversary|re-?release|rerelease|remaster(?:ed)?|super\s+deluxe|deluxe|expanded|anniversary|bonus\s+track|special\s+edition|collector'?s?\s+edition|mono|stereo|single\s+version|radio\s+edit|album\s+version|remix(?:es)?|rmx|rework|slowed|reverb|lo-?\s?fi|super\s*speed|sped[\s-]*up|speed[\s-]*up|nightcore|daycore|8d|bass\s+boosted|acoustic|unplugged|instrumental|karaoke|a\s*cappella|acapella)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val nonAlnumRegex = Regex("""[^a-z0-9]+""")

    private fun fold(s: String): String =
        diacriticsRegex.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase(Locale.ROOT)

    /**
     * Produces a version-independent canonical identity (`coreTitle|primaryArtist`) so
     * anniversary re-releases, remasters, deluxe cuts, remixes, slowed/lofi/speed-up edits,
     * and single versions of a liked/playlist/seen track are recognized and excluded from Clips.
     */
    fun canonicalTrackKey(title: String, singer: String): String {
        val coreTitle = fold(title)
            .let { bracketedRegex.replace(it, " ") }
            .let { dashEditionRegex.replace(it, "") }
            .let { featRegex.replace(it, "") }
            .let { trailingEditionWords.replace(it, " ") }
            .let { nonAlnumRegex.replace(it, "") }
        val coreArtist = fold(primaryArtist(singer))
            .let { nonAlnumRegex.replace(it, "") }
        if (coreTitle.isBlank()) return ""
        return "$coreTitle|$coreArtist"
    }

    private val junkTitleTokens = listOf(
        "karaoke",
        "instrumental",
        "tribute",
        "8-bit",
        "lullaby",
        "white noise",
        "rain sounds",
        "sleep music",
        "ringtone",
        "sound effect",
        "made famous by",
        "chopped and screwed",
        "chopped & screwed",
        "music box",
        "cover version",
    )

    // Safe standalone words that rarely appear in genuine original song titles.
    private val variantStandaloneRegex = Regex(
        """\b(?:remix(?:es|ed)?|rmx|rework|bootleg|mashup|slowed|reverb|lo-?\s?fi|super\s*speed|superspeed|sped[\s-]*up|speed[\s-]*up|high[\s-]*speed|nightcore|daycore|8d(?:\s+audio)?|bass\s*boosted|remaster(?:ed)?|anniversary|deluxe|super\s+deluxe|expanded\s+edition|re-?release|rerelease|special\s+edition|collector'?s?\s+edition|bonus\s+track|radio\s+edit|extended\s+mix|club\s+mix|dub\s+mix|vip\s+mix|a\s*cappella|acapella|unplugged)\b""",
        RegexOption.IGNORE_CASE,
    )

    // Words that are legitimate inside ordinary song titles ("Alive", "Cover Me", "Demons")
    // so only reject them when used as an explicit version tag inside (...) / [...] or after "- ".
    private val variantBracketRegex = Regex(
        """(?:\(|\[)[^)\]]*\b(?:live|acoustic|demo|edit|mix|version|flip|vip|mono|stereo|fast|slow|cover|instrumental|karaoke|expanded|bonus|edition|pitched)\b[^)\]]*(?:\)|\])""",
        RegexOption.IGNORE_CASE,
    )
    private val variantDashRegex = Regex(
        """\s[-–—:/|]\s*(?:live(?:\s+(?:at|from|in|on|session))?\b|acoustic\b|demo\b|radio\s+edit\b|extended(?:\s+(?:mix|version|edit))?\b|club\s+mix\b|dub\s+mix\b|vip\b|fast(?:\s+version)?\b|slow(?:\s+version)?\b|mono\b|stereo\b|expanded\b|bonus\b|cover\b|single\s+version\b|explicit\b|clean\b|version\b|edit\b)""",
        RegexOption.IGNORE_CASE,
    )

    /** Filters out filler AND duplicate-style variants (remaster, anniversary, remix, slowed, lofi, super speed, deluxe, etc.). */
    fun isQualityClipCandidate(song: SongsModel): Boolean {
        if (!song.playable || song.spotifyTrackId.isBlank()) return false
        val titleFold = fold(song.title)
        val singerFold = fold(song.singer)
        if (junkTitleTokens.any { it in titleFold || it in singerFold }) return false
        if (variantStandaloneRegex.containsMatchIn(titleFold) || variantStandaloneRegex.containsMatchIn(singerFold)) return false
        if (variantBracketRegex.containsMatchIn(titleFold) || variantDashRegex.containsMatchIn(titleFold)) return false
        val dur = song.durationMs.toLong()
        if (dur > 0L && (dur < 75_000L || dur > 420_000L)) return false
        return true
    }

    fun interleaveCategories(
        forYou: List<SongsModel>,
        youMayKnow: List<SongsModel>,
        trending: List<SongsModel>,
        niche: List<SongsModel>,
        explore: List<SongsModel>,
        excludedIds: Set<String>,
        alreadyShownIds: Set<String> = emptySet(),
        excludedCanonicalKeys: Set<String> = emptySet(),
        alreadyShownCanonicalKeys: Set<String> = emptySet(),
        seed: Long = 0L,
    ): List<VibeItem> {
        val blockedIds = excludedIds + alreadyShownIds
        val seenIds = HashSet<String>()
        val seenCanonical = HashSet<String>(excludedCanonicalKeys.size + alreadyShownCanonicalKeys.size).apply {
            addAll(excludedCanonicalKeys)
            addAll(alreadyShownCanonicalKeys)
        }
        val artistCounts = HashMap<String, Int>()
        fun clean(list: List<SongsModel>): MutableList<SongsModel> {
            val out = ArrayList<SongsModel>()
            for (s in list) {
                val id = s.spotifyTrackId
                if (!isQualityClipCandidate(s) || id in blockedIds) continue
                val canon = canonicalTrackKey(s.title, s.singer)
                if (canon.isNotEmpty() && canon in seenCanonical) continue
                if (!seenIds.add(id)) continue
                if (canon.isNotEmpty()) seenCanonical.add(canon)
                out += s
            }
            if (seed != 0L && out.size > 1) out.shuffle(Random(seed))
            return out
        }

        val pools = linkedMapOf(
            VibeCategory.FOR_YOU to clean(forYou),
            VibeCategory.YOU_MAY_KNOW to clean(youMayKnow),
            VibeCategory.TRENDING to clean(trending),
            VibeCategory.NICHE to clean(niche),
            VibeCategory.EXPLORE to clean(explore),
        )
        val total = pools.values.sumOf { it.size }
        val result = ArrayList<VibeItem>(total)

        fun takeFrom(pool: MutableList<SongsModel>, lastArtist: String): SongsModel? {
            if (pool.isEmpty()) return null
            val freshArtistIdx = pool.indexOfFirst {
                val a = primaryArtist(it.singer)
                (a != lastArtist || lastArtist.isBlank()) && (artistCounts[a] ?: 0) < 2
            }
            val nonRepeatIdx = if (freshArtistIdx >= 0) freshArtistIdx else {
                pool.indexOfFirst { primaryArtist(it.singer) != lastArtist || lastArtist.isBlank() }
            }
            val chosen = if (nonRepeatIdx >= 0) pool.removeAt(nonRepeatIdx) else pool.removeAt(0)
            val a = primaryArtist(chosen.singer)
            if (a.isNotBlank()) artistCounts[a] = (artistCounts[a] ?: 0) + 1
            return chosen
        }

        var slot = 0
        while (pools.values.any { it.isNotEmpty() }) {
            val desired = cycle[slot % cycle.size]
            slot++
            val last = result.lastOrNull()?.song?.singer?.let(::primaryArtist).orEmpty()
            val direct = takeFrom(pools.getValue(desired), last)
            if (direct != null) {
                result += VibeItem(direct, desired)
                continue
            }
            val fallback = pools.entries.firstOrNull { it.value.isNotEmpty() } ?: break
            takeFrom(fallback.value, last)?.let { result += VibeItem(it, fallback.key) }
        }
        return result
    }

    /** Backwards-compatible helper. */
    fun interleave(
        taste: List<SongsModel>,
        explore: List<SongsModel>,
        excludedIds: Set<String>,
        alreadyShownIds: Set<String> = emptySet(),
        seed: Long = 0L,
    ): List<VibeItem> = interleaveCategories(
        forYou = taste,
        youMayKnow = emptyList(),
        trending = emptyList(),
        niche = emptyList(),
        explore = explore,
        excludedIds = excludedIds,
        alreadyShownIds = alreadyShownIds,
        seed = seed,
    )

    /** Keeps only entries seen within [maxAgeDays] of [todayEpoch], capped to the most recent [maxEntries]. */
    fun pruneCooldownMap(
        entries: Map<String, Long>,
        todayEpoch: Long,
        maxAgeDays: Long,
        maxEntries: Int = 4_000,
    ): Map<String, Long> {
        val cutoff = todayEpoch - maxAgeDays
        val fresh = entries.entries
            .filter { it.key.isNotBlank() && it.value >= cutoff }
            .sortedByDescending { it.value }
        return fresh.take(maxEntries).associate { it.key to it.value }
    }

    /** Returns IDs/keys still inside their cooldown window ([maxAgeDays] from [todayEpoch]). */
    fun activeCooldownKeys(entries: Map<String, Long>, todayEpoch: Long, maxAgeDays: Long): Set<String> {
        val cutoff = todayEpoch - maxAgeDays
        return entries.entries.asSequence()
            .filter { it.key.isNotBlank() && it.value >= cutoff }
            .map { it.key }
            .toSet()
    }

    fun pickBestStartMs(durationMs: Long): Long =
        if (durationMs <= 40_000L) 0L else (durationMs * 0.32f).toLong().coerceAtLeast(0L)

    fun computeFadeGain(posMs: Long, totalMs: Long, muted: Boolean): Float {
        if (muted || totalMs <= 0L) return 0f
        val pos = posMs.coerceIn(0L, totalMs)
        val fadeIn = (pos.toFloat() / FADE_IN_MS).coerceIn(0f, 1f)
        val fadeOut = ((totalMs - pos).toFloat() / FADE_OUT_MS).coerceIn(0f, 1f)
        return minOf(fadeIn, fadeOut)
    }
}
