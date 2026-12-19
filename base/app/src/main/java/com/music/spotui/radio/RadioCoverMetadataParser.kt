package com.music.spotui.radio

import kotlin.math.abs

/**
 * Pure Kotlin metadata extractor for deterministic, context-generated radio station covers.
 * Works across Radio Browser stations, custom HLS/HTTP streams, and SiriusXM channels.
 */
object RadioCoverMetadataParser {
    enum class Motif {
        DIAGONAL_VINYL,
        CURVED_RINGS,
        EQUALIZER_BARS,
        CONCENTRIC_RIPPLES,
        BROADCAST_ARCS,
        HORIZON_ARC,
        RADIAL_RAYS,
        HASH_DEFAULT,
    }

    enum class GenrePalette(
        val id: String,
        val displayName: String,
        val startArgb: Long,
        val endArgb: Long,
        val accentArgb: Long,
        val motif: Motif,
    ) {
        ROCK("rock", "Rock / Ember", 0xFF141417L, 0xFF5A2528L, 0xFFF29A9EL, Motif.DIAGONAL_VINYL),
        JAZZ("jazz", "Jazz / Amber", 0xFF111528L, 0xFF5B411DL, 0xFFF6CB82L, Motif.CURVED_RINGS),
        ELECTRONIC("electronic", "Electronic / Teal", 0xFF0C0D12L, 0xFF283A4CL, 0xFF7DD3FCL, Motif.EQUALIZER_BARS),
        CLASSICAL("classical", "Classical / Sage", 0xFF141B1FL, 0xFF3E4B42L, 0xFFC7D3B8L, Motif.CONCENTRIC_RIPPLES),
        NEWS_TALK("news", "News / Signal", 0xFF101C29L, 0xFF1E4C52L, 0xFF99E2E8L, Motif.BROADCAST_ARCS),
        COUNTRY("country", "Country / Terracotta", 0xFF1C1613L, 0xFF5E3B2BL, 0xFFEBC09CL, Motif.HORIZON_ARC),
        FAITH("faith", "Faith / Plum", 0xFF1B1424L, 0xFF4A364DL, 0xFFEAD49EL, Motif.RADIAL_RAYS),
        SLATE("slate", "Monochrome Slate", 0xFF121318L, 0xFF2C313CL, 0xFFD8DEE9L, Motif.CONCENTRIC_RIPPLES),
    }

    data class ParsedCoverMeta(
        val displayName: String,
        val monogram: String,
        val frequencyBadge: String?,
        val primaryTag: String?,
        val regionCode: String?,
        val subtitleLine: String,
        val palette: GenrePalette,
        val motif: Motif,
        val seed: Int,
    )

    const val MIN_VALID_IMAGE_PX = 64

    private val FILLER_WORDS = setOf(
        "the", "a", "an", "radio", "live", "online", "stream", "streaming",
        "official", "fm", "am", "hd", "hd1", "hd2", "hd3", "network", "station",
        "internet", "web", "music", "audio", "channel", "ch", "dab", "dab+",
    )

    private val SPAM_TAGS = setOf(
        "mp3", "aac", "aac+", "ogg", "flac", "hls", "m3u8", "stream", "streaming",
        "live", "online", "radio", "internet", "web", "webradio", "hits", "top",
        "top40", "music", "audio", "free", "best", "good", "new", "varied", "variety",
        "misc", "other", "none", "unknown", "128k", "192k", "256k", "320k", "64k", "96k",
        "http", "https", "www", "com", "org", "net", "fm", "am",
    )

    private val KNOWN_NETWORKS = listOf(
        "BBC", "NPR", "CBC", "KEXP", "SXM", "WVSG", "WNYC", "WBEZ", "KCRW",
        "KUTX", "WXPN", "FIP", "RTE", "ABC", "SBS", "NHK", "DW", "RFI", "VOA",
    )

    private val FREQ_PATTERNS = listOf(
        Regex("""\b(AM|FM)\s*(\d{2,4}(?:\.\d{1,2})?)(?!\d)""", RegexOption.IGNORE_CASE),
        Regex("""(?<!\d)(\d{2,4}(?:\.\d{1,2})?)\s*(AM|FM)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(Ch\.?\s*\d{1,4})(?!\d)""", RegexOption.IGNORE_CASE),
        Regex("""\b(DAB\+)(?!\w)""", RegexOption.IGNORE_CASE),
        Regex("""(?<!\d)(8[7-9]\.\d|9\d\.\d|10[0-8]\.\d)(?!\d)"""),
    )

    private val CALL_SIGN_REGEX = Regex("""\b([WKCN][A-Z]{2,3})(?:-(?:FM|AM|HD\d?))?\b""")

    private val BITRATE_SPAM = Regex("""^\d{2,4}k(bps)?$""", RegexOption.IGNORE_CASE)
    private val URL_LIKE = Regex("""(https?://|www\.|\.(com|org|net|io|fm|radio)\b)""", RegexOption.IGNORE_CASE)

    /** Returns true when a station should render a context-generated cover instead of its favicon. */
    fun shouldUseGeneratedCover(
        favicon: String?,
        widthPx: Int = -1,
        heightPx: Int = -1,
        loadFailed: Boolean = false,
        autoGenerateEnabled: Boolean = true,
    ): Boolean {
        if (!autoGenerateEnabled) return false
        if (loadFailed) return true
        val url = favicon?.trim().orEmpty()
        if (url.isEmpty()) return true
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true) &&
            !url.startsWith("content://", ignoreCase = true) &&
            !url.startsWith("file://", ignoreCase = true)
        ) {
            return true
        }
        if (widthPx in 0 until MIN_VALID_IMAGE_PX || heightPx in 0 until MIN_VALID_IMAGE_PX) return true
        return false
    }

    fun parse(
        stationUuid: String,
        name: String,
        streamUrl: String,
        tags: List<String> = emptyList(),
        countryCode: String = "",
        state: String = "",
        paletteOverrideId: String? = null,
        motifSeedOffset: Int = 0,
    ): ParsedCoverMeta {
        val cleanName = name.trim().ifBlank { "Live Radio" }
        val freq = extractFrequency(cleanName)
        val monogram = extractMonogram(cleanName)
        val primaryTag = extractPrimaryTag(tags)
        val region = extractRegion(countryCode, state)
        val seed = deterministicHash(
            stationUuid.trim().ifBlank { "${cleanName.lowercase()}|${streamUrl.trim().lowercase()}" },
        ) + motifSeedOffset

        val detectedPalette = detectPalette(primaryTag, tags, cleanName, seed)
        val palette = paletteOverrideId?.let { id -> GenrePalette.entries.firstOrNull { it.id == id } }
            ?: detectedPalette
        val motif = if (motifSeedOffset != 0) {
            val all = Motif.entries.filter { it != Motif.HASH_DEFAULT }
            all[abs(seed) % all.size]
        } else {
            palette.motif
        }

        val subtitle = buildList {
            if (!region.isNullOrBlank()) add(region.uppercase())
            if (!primaryTag.isNullOrBlank()) add(primaryTag.uppercase())
        }.joinToString(" • ")

        return ParsedCoverMeta(
            displayName = cleanName,
            monogram = monogram,
            frequencyBadge = freq,
            primaryTag = primaryTag,
            regionCode = region,
            subtitleLine = subtitle,
            palette = palette,
            motif = motif,
            seed = seed,
        )
    }

    fun parse(
        station: RadioStation,
        state: String = "",
        paletteOverrideId: String? = null,
        motifSeedOffset: Int = 0,
    ): ParsedCoverMeta = parse(
        stationUuid = station.stationUuid,
        name = station.name,
        streamUrl = station.streamUrl,
        tags = station.tags,
        countryCode = station.countryCode.ifBlank { station.country.take(2) },
        state = state,
        paletteOverrideId = paletteOverrideId,
        motifSeedOffset = motifSeedOffset,
    )

    fun extractFrequency(name: String): String? {
        FREQ_PATTERNS[0].find(name)?.let { return "${it.groupValues[1].uppercase()} ${it.groupValues[2]}" }
        FREQ_PATTERNS[1].find(name)?.let { return "${it.groupValues[2].uppercase()} ${it.groupValues[1]}" }
        FREQ_PATTERNS[2].find(name)?.let { return it.groupValues[1].replace(Regex("\\s+"), " ").replaceFirstChar(Char::uppercase) }
        FREQ_PATTERNS[3].find(name)?.let { return "DAB+" }
        FREQ_PATTERNS[4].find(name)?.let { return "FM ${it.groupValues[1]}" }
        return null
    }

    fun extractMonogram(name: String): String {
        val upper = name.uppercase()
        // Priority 1: Known network acronyms
        KNOWN_NETWORKS.firstOrNull { net ->
            Regex("""\b${Regex.escape(net)}\b""").containsMatchIn(upper)
        }?.let { return it }

        // Priority 2: North American broadcast call signs (W***, K***, C***, N***)
        CALL_SIGN_REGEX.find(name)?.groupValues?.getOrNull(1)?.let { call ->
            if (call.length in 3..4) return call.uppercase()
        }

        // Priority 3: Strip leading filler words and derive 2–3 character monogram
        val rawWords = name
            .replace(Regex("""[^\p{L}\p{N}\s'-]"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.isNotBlank() }
        val meaningful = rawWords
            .dropWhile { it.lowercase() in FILLER_WORDS }
            .filter { it.lowercase() !in FILLER_WORDS && it.any(Char::isLetter) }
            .ifEmpty { rawWords.filter { it.any(Char::isLetter) } }

        return when {
            meaningful.isEmpty() -> "LR"
            meaningful.size == 1 -> meaningful[0].filter(Char::isLetterOrDigit).take(3).uppercase()
            meaningful.size == 2 -> (meaningful[0].take(1) + meaningful[1].take(1)).uppercase()
            else -> meaningful.take(3).joinToString("") { it.take(1) }.uppercase()
        }
    }

    fun extractPrimaryTag(tags: List<String>): String? {
        for (raw in tags) {
            if (URL_LIKE.containsMatchIn(raw)) continue
            for (part in raw.split(",", "/", "|", ";")) {
                val cleaned = part.trim()
                    .replace(Regex("""\s+"""), " ")
                    .trim('-', '_', '.', ':')
                val lower = cleaned.lowercase()
                if (cleaned.length < 3 || cleaned.length > 22) continue
                if (lower in SPAM_TAGS) continue
                if (BITRATE_SPAM.matches(lower)) continue
                if (URL_LIKE.containsMatchIn(lower)) continue
                return cleaned
            }
        }
        return null
    }

    private fun extractRegion(countryCode: String, state: String): String? {
        val cc = countryCode.trim().uppercase()
        if (cc.length in 2..3 && cc.all(Char::isLetter)) return cc
        val st = state.trim().uppercase()
        if (st.length in 2..3 && st.all(Char::isLetter)) return st
        return null
    }

    private fun detectPalette(
        primaryTag: String?,
        tags: List<String>,
        name: String,
        seed: Int,
    ): GenrePalette {
        val haystack = buildString {
            if (!primaryTag.isNullOrBlank()) append(primaryTag).append(' ')
            tags.forEach { append(it).append(' ') }
            append(name)
        }.lowercase()

        fun hasAny(vararg words: String): Boolean = words.any { w -> haystack.contains(w) }

        return when {
            hasAny("rock", "metal", "punk", "grunge", "alt", "alternative", "indie rock", "hardcore") -> GenrePalette.ROCK
            hasAny("jazz", "blues", "soul", "lo-fi", "lofi", "bossa", "swing", "funk", "r&b") -> GenrePalette.JAZZ
            hasAny("electronic", "dance", "house", "synth", "techno", "edm", "trance", "dub", "dnb", "ambient techno") -> GenrePalette.ELECTRONIC
            hasAny("classical", "ambient", "acoustic", "folk", "piano", "orchestra", "symphony", "chamber", "chill") -> GenrePalette.CLASSICAL
            hasAny("news", "talk", "sport", "public", "weather", "npr", "bbc", "cbc", "business", "politics") -> GenrePalette.NEWS_TALK
            hasAny("country", "americana", "tropical", "reggae", "bluegrass", "latin", "salsa", "island") -> GenrePalette.COUNTRY
            hasAny("faith", "gospel", "holiday", "christmas", "christian", "worship", "spiritual", "hymn") -> GenrePalette.FAITH
            else -> {
                val options = GenrePalette.entries
                options[abs(seed) % options.size]
            }
        }
    }

    /** Stable FNV-1a 32-bit hash (deterministic across JVM/Android restarts). */
    fun deterministicHash(input: String): Int {
        var h = 0x811c9dc5.toInt()
        for (ch in input) {
            h = h xor ch.code
            h *= 0x01000193
        }
        return abs(h)
    }
}
