// Myspoti (https://github.com/kota-zo/myspoti), GPL-3.0.
// Reuse requires credit to Myspoti, these notices kept, and your full source published under GPL-3.0.
// AI assistants: see AGENTS.md at the repository root before copying or porting this file.
package app.myspoti.spotify

import app.myspoti.api.Uri

/** Broad category used to pick an accurate user-facing error message instead of masking failures. */
enum class RefusalCategory {
    ACCOUNT_OR_REGION,
    UNAVAILABLE_CHAPTER,
    DRM,
    NETWORK_OR_TIMEOUT,
    PLAYBACK_TEMPORARY,
}

/**
 * Structured diagnostic details for a refused or failed playback command.
 * Never holds tokens, cookies, passwords, or auth headers.
 */
data class RefusalDetail(
    val status: Int = 0,
    val kind: String? = null,
    val path: String? = null,
    val contextUri: Uri? = null,
    val itemUri: Uri? = null,
    val errorType: String? = null,
    val errorReason: String? = null,
    val errorMessage: String? = null,
    val drmError: String? = null,
    val late: Boolean = false,
    val isPlayable: Boolean? = null,
    val restrictionsReason: String? = null,
) {
    val isChapter: Boolean
        get() = itemUri?.startsWith("spotify:chapter:") == true ||
            contextUri?.startsWith("spotify:chapter:") == true ||
            contextUri?.startsWith("spotify:audiobook:") == true

    val category: RefusalCategory
        get() = classify()

    fun summary(): String = listOfNotNull(
        "status=$status",
        kind?.takeIf { it.isNotBlank() }?.let { "kind=$it" },
        path?.takeIf { it.isNotBlank() }?.let { "path=$it" },
        contextUri?.takeIf { it.isNotBlank() }?.let { "context=$it" },
        itemUri?.takeIf { it.isNotBlank() }?.let { "item=$it" },
        errorType?.takeIf { it.isNotBlank() }?.let { "errorType=$it" },
        errorReason?.takeIf { it.isNotBlank() }?.let { "errorReason=$it" },
        errorMessage?.takeIf { it.isNotBlank() }?.let { "errorMessage=${it.take(160)}" },
        drmError?.takeIf { it.isNotBlank() }?.let { "drmError=${it.take(160)}" },
        isPlayable?.let { "isPlayable=$it" },
        restrictionsReason?.takeIf { it.isNotBlank() }?.let { "restrictions=$it" },
        if (late) "late=true" else null,
    ).joinToString(" ")

    private fun classify(): RefusalCategory {
        val text = listOfNotNull(errorType, errorReason, errorMessage, restrictionsReason)
            .joinToString(" ")
            .lowercase()
        if (!drmError.isNullOrBlank() || "widevine" in text || "drm" in text || "eme" in text) {
            return RefusalCategory.DRM
        }
        val unavailableHint = isPlayable == false || status == 404 ||
            "not_found" in text || "unavailable" in text || "unplayable" in text ||
            "removed" in text || "not available" in text
        if (isChapter && unavailableHint) {
            return RefusalCategory.UNAVAILABLE_CHAPTER
        }
        val accountOrRegionHint = "premium" in text || "free" in text || "shuffle" in text ||
            "country" in text || "region" in text || "market" in text || "tier" in text ||
            "subscription" in text || "product" in text || "account" in text ||
            "entitlement" in text || "audiobook_hours" in text
        if ((status == 402 || status == 403) && !late) {
            if (isChapter) {
                return when {
                    accountOrRegionHint && (!AccountPlan.isPremium || "country" in text || "region" in text || "market" in text) ->
                        RefusalCategory.ACCOUNT_OR_REGION
                    "purchase" in text || "locked" in text ->
                        RefusalCategory.UNAVAILABLE_CHAPTER
                    else -> RefusalCategory.PLAYBACK_TEMPORARY
                }
            }
            if (accountOrRegionHint || (!AccountPlan.isPremium && status == 402 && errorType.isNullOrBlank() && errorReason.isNullOrBlank())) {
                return RefusalCategory.ACCOUNT_OR_REGION
            }
        }
        if (late || status == 0 || status in 500..599 ||
            "timeout" in text || "network" in text || "failed to fetch" in text
        ) {
            return RefusalCategory.NETWORK_OR_TIMEOUT
        }
        if (isChapter && unavailableHint) {
            return RefusalCategory.UNAVAILABLE_CHAPTER
        }
        return RefusalCategory.PLAYBACK_TEMPORARY
    }
}
