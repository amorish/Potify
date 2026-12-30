package com.music.spotui.ui.components

import app.myspoti.api.Credits
import java.util.Locale

/** One contributor grouped across all roles on a track (or within one credits section). */
data class GroupedCredit(
    val name: String,
    val uri: String,
    val roles: List<String>,
) {
    val rolesLine: String get() = roles.joinToString(" • ")
}

/** Spotify-style Credits modal section buckets. */
enum class CreditSectionKind {
    ARTIST,
    COMPOSITION,
    PRODUCTION,
    PERFORMERS,
    SOURCES,
}

data class CreditSection(
    val kind: CreditSectionKind,
    val items: List<GroupedCredit>,
)

/** Pure JVM grouper merging duplicate people across credit roles while preserving order. */
fun groupTrackCredits(credits: Credits?): List<GroupedCredit> {
    if (credits == null || credits.roles.isEmpty()) return emptyList()
    data class Acc(val name: String, var uri: String, val roles: LinkedHashSet<String>)
    val byKey = LinkedHashMap<String, Acc>()
    for (creditRole in credits.roles) {
        val roleLabel = creditRole.role.trim()
        for (artist in creditRole.artists) {
            val cleanName = artist.name.trim()
            if (cleanName.isBlank()) continue
            val cleanUri = artist.uri.trim()
            val key = cleanUri.takeIf { it.startsWith("spotify:") }?.lowercase(Locale.ROOT) ?: cleanName.lowercase(Locale.ROOT)
            val acc = byKey.getOrPut(key) { Acc(cleanName, cleanUri, LinkedHashSet()) }
            if (acc.uri.isBlank() && cleanUri.isNotBlank()) acc.uri = cleanUri
            if (roleLabel.isNotBlank()) acc.roles.add(roleLabel)
        }
    }
    return byKey.values.map { GroupedCredit(it.name, it.uri, it.roles.toList()) }
}

/** Classifies one credit role + optional GraphQL `roleGroup.name` into Spotify's section order. */
fun classifyCreditSection(role: String, group: String?): CreditSectionKind {
    val g = group.orEmpty().trim().lowercase(Locale.ROOT)
    when {
        g.contains("composition") || g.contains("lyric") || g.contains("writing") || g.contains("writer") ->
            return CreditSectionKind.COMPOSITION
        g.contains("production") || g.contains("engineering") || g.contains("studio") ->
            return CreditSectionKind.PRODUCTION
        g.contains("performer") || g.contains("instrument") ->
            return CreditSectionKind.PERFORMERS
        g == "artist" || g == "artists" || g.contains("main artist") || g.contains("featured artist") ->
            return CreditSectionKind.ARTIST
    }
    val r = role.trim().lowercase(Locale.ROOT)
    return when {
        r.contains("main artist") || r.contains("primary artist") || r.contains("featured artist") || r == "artist" ->
            CreditSectionKind.ARTIST
        r.contains("composer") || r.contains("lyricist") || r.contains("songwriter") || r.contains("writer") ||
            r.contains("author") || r.contains("librettist") || r.contains("translator") ->
            CreditSectionKind.COMPOSITION
        r.contains("producer") || r.contains("engineer") || r.contains("studio personnel") || r.contains("mixer") ||
            r.contains("mixing") || r.contains("mastering") || r.contains("arranger") || r.contains("recording") ||
            r.contains("assistant") || r.contains("a&r") || r.contains("executive") || r.contains("director") ||
            r.contains("editor") || r.contains("technician") || r.contains("coordinator") ->
            CreditSectionKind.PRODUCTION
        else -> CreditSectionKind.PERFORMERS
    }
}

/** Groups track credits into Spotify's sectioned Credits view (`Artist`, `Composition and lyrics`, `Production & Engineering`, `Performers`, `Sources`). */
fun groupTrackCreditSections(credits: Credits?): List<CreditSection> {
    if (credits == null) return emptyList()
    data class Acc(val name: String, var uri: String, val roles: LinkedHashSet<String>)
    val buckets = linkedMapOf(
        CreditSectionKind.ARTIST to LinkedHashMap<String, Acc>(),
        CreditSectionKind.COMPOSITION to LinkedHashMap<String, Acc>(),
        CreditSectionKind.PRODUCTION to LinkedHashMap<String, Acc>(),
        CreditSectionKind.PERFORMERS to LinkedHashMap<String, Acc>(),
    )
    for (creditRole in credits.roles) {
        val roleLabel = creditRole.role.trim()
        val kind = classifyCreditSection(roleLabel, creditRole.group)
        val bucket = buckets.getValue(kind)
        for (artist in creditRole.artists) {
            val cleanName = artist.name.trim()
            if (cleanName.isBlank()) continue
            val cleanUri = artist.uri.trim()
            val key = cleanUri.takeIf { it.startsWith("spotify:") }?.lowercase(Locale.ROOT) ?: cleanName.lowercase(Locale.ROOT)
            val acc = bucket.getOrPut(key) { Acc(cleanName, cleanUri, LinkedHashSet()) }
            if (acc.uri.isBlank() && cleanUri.isNotBlank()) acc.uri = cleanUri
            if (roleLabel.isNotBlank()) acc.roles.add(roleLabel)
        }
    }
    val out = ArrayList<CreditSection>()
    for ((kind, map) in buckets) {
        if (map.isNotEmpty()) {
            out += CreditSection(kind, map.values.map { GroupedCredit(it.name, it.uri, it.roles.toList()) })
        }
    }
    val cleanSources = credits.sources.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    if (cleanSources.isNotEmpty()) {
        out += CreditSection(
            CreditSectionKind.SOURCES,
            cleanSources.map { GroupedCredit(it, "", emptyList()) },
        )
    }
    return out
}

/** Finds the index of the primary artist eligible for the inline Follow pill inside the Credits card. */
fun primaryFollowableCreditIndex(grouped: List<GroupedCredit>, primaryArtistName: String): Int {
    val target = primaryArtistName.substringBefore(',').trim()
    val byName = if (target.isNotBlank()) {
        grouped.indexOfFirst { it.uri.startsWith("spotify:artist:") && it.name.equals(target, ignoreCase = true) }
    } else -1
    if (byName >= 0) return byName
    return grouped.indexOfFirst { it.uri.startsWith("spotify:artist:") }
}
