package com.music.spotui.ui.components

import java.util.Locale

/**
 * Pure JVM HTML-to-text converter for playlist descriptions that preserves `<a href="...">Label</a>`
 * anchors as `[Label](href)` tokens so clickable artist/playlist/album links remain intact.
 */
object DescriptionText {
    private val ANCHOR_RE = Regex(
        """<a\b[^>]*\bhref\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))[^>]*>(.*?)</a>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val BR_RE = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val TAG_RE = Regex("""<[^>]+>""")
    private val ENTITY_RE = Regex("""&(?:#(\d+)|#x([0-9a-fA-F]+)|([a-zA-Z]+));""")

    /** Converts HTML description markup into plain text while preserving hyperlinks as `[label](url)`. */
    fun preserveHtmlLinks(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val withMarkdown = ANCHOR_RE.replace(raw) { m ->
            val href = decodeEntities(m.groupValues[1].ifBlank { m.groupValues[2] }.ifBlank { m.groupValues[3] }).trim()
            val label = decodeEntities(TAG_RE.replace(BR_RE.replace(m.groupValues[4], " "), "")).trim()
            when {
                label.isBlank() -> href
                href.isBlank() -> label
                isSafeLink(href) -> "[$label]($href)"
                else -> label
            }
        }
        val stripped = TAG_RE.replace(BR_RE.replace(withMarkdown, "\n"), "")
        return decodeEntities(stripped)
            .replace('\u00A0', ' ')
            .lines()
            .joinToString("\n") { it.trim() }
            .trim()
    }

    private fun isSafeLink(href: String): Boolean {
        val lower = href.lowercase(Locale.ROOT)
        return lower.startsWith("spotify:") ||
            lower.startsWith("https://") ||
            lower.startsWith("http://") ||
            lower.startsWith("www.")
    }

    private fun decodeEntities(text: String): String = ENTITY_RE.replace(text) { m ->
        val dec = m.groupValues[1]
        val hex = m.groupValues[2]
        val named = m.groupValues[3].lowercase(Locale.ROOT)
        when {
            dec.isNotEmpty() -> dec.toIntOrNull()?.takeIf { it in 1..0x10FFFF }?.let { String(Character.toChars(it)) } ?: m.value
            hex.isNotEmpty() -> hex.toIntOrNull(16)?.takeIf { it in 1..0x10FFFF }?.let { String(Character.toChars(it)) } ?: m.value
            else -> when (named) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                "nbsp" -> " "
                "ndash" -> "–"
                "mdash" -> "—"
                "hellip" -> "…"
                else -> m.value
            }
        }
    }
}
