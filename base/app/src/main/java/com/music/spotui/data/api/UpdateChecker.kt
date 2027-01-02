package com.music.spotui.data.api

import android.content.Context
import app.myspoti.engine.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Checks GitHub releases of [BuildConfig.UPDATE_REPO] (empty in local builds, which never check).
 * Automatic checks at most once an hour (launch/resume) and every 6 h while open. The release's
 * APK is downloaded and installed in the app ([AppUpdater]).
 */
object UpdateChecker {
    /** [apkUrl]: the release's signed APK; blank when the release has none (then its page opens). */
    data class Release(
        val version: String,
        val pageUrl: String,
        val notes: String = "",
        val notesMarkdown: String = "",
        val apkUrl: String = "",
        val apkSizeBytes: Long = 0L,
        val publishedAt: String = "",
        val assetSha256: String = "",
        val assetUpdatedAt: String = "",
        val hotfixRev: Int = 0,
        val isHotfix: Boolean = false,
    )

    /** Launch / resume check throttle once this process already checked GitHub. */
    const val INTERVAL_MS = 5 * 60_000L
    /** While the app stays open, the check runs again this often. */
    const val PERIODIC_MS = 6 * 3_600_000L
    /** After a failed automatic check (offline, rate limit), wait this long before trying again. */
    private const val RETRY_MS = 5 * 60_000L
    @Volatile private var checkedThisProcess = false
    private val http by lazy { OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).addInterceptor(com.music.spotui.data.DataSaver.interceptor).build() }

    /** Answer of [refresh]: the check always asks GitHub, whatever was cached. */
    sealed interface Outcome {
        data class Found(val release: Release) : Outcome
        data object UpToDate : Outcome
        /** [rateLimited]: GitHub refused for too many requests (about an hour on a shared network). */
        data class Failed(val rateLimited: Boolean) : Outcome
    }

    private sealed interface Fetch {
        data class Ok(val release: Release?) : Fetch
        data class Err(val rateLimited: Boolean) : Fetch
    }

    /** When the last successful check ran (epoch ms), 0 if never. */
    fun lastChecked(context: Context): Long =
        context.getSharedPreferences("updates", Context.MODE_PRIVATE).getLong("checked_at", 0L)

    /**
     * Automatic check (launch, resume, periodic). [manual]: a release dismissed with "Later" is
     * offered again (the automatic check stays quiet about it). Skipped when the last
     * successful check is less than [INTERVAL_MS] old; a failed one is retried after [RETRY_MS]
     * and never erases the release already known.
     */
    private val sourceKey: String
        get() = BuildConfig.UPDATE_REPO.ifBlank { BuildConfig.UPDATE_FALLBACK_URL }

    suspend fun check(context: Context, manual: Boolean = false): Release? = withContext(Dispatchers.IO) {
        val repo = BuildConfig.UPDATE_REPO
        val fallback = BuildConfig.UPDATE_FALLBACK_URL
        if (repo.isBlank() && fallback.isBlank()) return@withContext null
        val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val firstLaunchCheck = !checkedThisProcess
        if (!firstLaunchCheck &&
            prefs.getString("source", null) == sourceKey &&
            (now - prefs.getLong("checked_at", 0L) < INTERVAL_MS || now - prefs.getLong("tried_at", 0L) < RETRY_MS)
        ) {
            return@withContext pending(prefs, manual, context)
        }
        val fetched = fetchWithFallback(repo, fallback, force = firstLaunchCheck)
        if (fetched is Fetch.Ok) checkedThisProcess = true
        store(prefs, fetched, now)
        pending(prefs, manual, context)
    }

    /**
     * "Check now" from Settings: bypasses the throttle, the stored answer and every HTTP/CDN
     * cache, and says what happened.
     */
    suspend fun refresh(context: Context): Outcome = withContext(Dispatchers.IO) {
        val repo = BuildConfig.UPDATE_REPO
        val fallback = BuildConfig.UPDATE_FALLBACK_URL
        if (repo.isBlank() && fallback.isBlank()) return@withContext Outcome.UpToDate
        val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
        val result = fetchWithFallback(repo, fallback, force = true)
        store(prefs, result, System.currentTimeMillis())
        when (result) {
            is Fetch.Err -> Outcome.Failed(result.rateLimited)
            is Fetch.Ok -> pending(prefs, manual = true, context = context)?.let { Outcome.Found(it) } ?: Outcome.UpToDate
        }
    }

    private fun store(prefs: android.content.SharedPreferences, result: Fetch, now: Long) {
        val e = prefs.edit()
        if (prefs.getString("source", null) != sourceKey) {
            e.remove("version").remove("url").remove("notes").remove("notes_md").remove("apk").remove("apk_size")
                .remove("published_at").remove("asset_sha256").remove("asset_updated_at").remove("hotfix_rev")
                .remove("checked_at").putString("source", sourceKey)
        }
        when (result) {
            // A failure keeps the last answer: "up to date" must not come from a failed request.
            is Fetch.Err -> e.putLong("tried_at", now)
            is Fetch.Ok -> e.putLong("checked_at", now).putLong("tried_at", 0L)
                .putString("version", result.release?.version).putString("url", result.release?.pageUrl)
                .putString("notes", result.release?.notes)
                .putString("notes_md", result.release?.notesMarkdown)
                .putString("apk", result.release?.apkUrl)
                .putLong("apk_size", result.release?.apkSizeBytes ?: 0L)
                .putString("published_at", result.release?.publishedAt)
                .putString("asset_sha256", result.release?.assetSha256)
                .putString("asset_updated_at", result.release?.assetUpdatedAt)
                .putInt("hotfix_rev", result.release?.hotfixRev ?: 0)
        }
        e.apply()
    }

    private fun fetchWithFallback(repo: String, fallbackUrl: String, force: Boolean): Fetch {
        val primary = if (repo.isNotBlank()) {
            val bust = if (force) "&_=${System.currentTimeMillis()}" else ""
            fetchUrl("https://api.github.com/repos/$repo/releases?per_page=20$bust", github = true, force = force)
        } else {
            Fetch.Err(false)
        }
        if (primary is Fetch.Ok) return primary
        if (fallbackUrl.startsWith("https://")) {
            val sep = if ('?' in fallbackUrl) "&" else "?"
            val bust = if (force) "${sep}_=${System.currentTimeMillis()}" else ""
            val fallback = fetchUrl(fallbackUrl + bust, github = false, force = force)
            if (fallback is Fetch.Ok) return fallback
        }
        return primary
    }

    private fun fetchUrl(url: String, github: Boolean, force: Boolean): Fetch = try {
        val accept = if (github) "application/vnd.github+json" else "application/json"
        val request = Request.Builder().url(url).header("Accept", accept)
            .apply { if (force) { header("Cache-Control", "no-cache, no-store, max-age=0"); header("Pragma", "no-cache") } }.build()
        http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) return@use Fetch.Err(r.code == 429 || (r.code == 403 && r.header("x-ratelimit-remaining") == "0"))
            Fetch.Ok(parseReleasePayload(r.body.string()))
        }
    } catch (e: Exception) { Fetch.Err(false) }

    /**
     * Parses either a GitHub / Forgejo / Codeberg / Gitea releases JSON array OR a static fallback
     * manifest object (`{ version, pageUrl, apkUrl, notes?, sha256?, size?, hotfixRev?, abis? }`).
     */
    internal fun parseReleasePayload(
        raw: String,
        beta: Boolean = isBeta,
        abis: List<String> = deviceAbis,
        name: String = BuildConfig.APK_NAME,
    ): Release? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return if (trimmed.startsWith("[")) {
            val list = org.json.JSONArray(trimmed).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
            newest(list, beta = beta, abis = abis, name = name)
        } else {
            val obj = JSONObject(trimmed)
            if (obj.optBoolean("prerelease", false) != beta) return null
            val version = obj.optString("version").removePrefix("v").trim()
            if (!isVersionTag(version)) return null
            val abiMap = obj.optJSONObject("abis")
            val abiEntry = abiMap?.let { m ->
                abis.mapNotNull { RELEASE_ABIS[it] }.firstNotNullOfOrNull { key -> m.optJSONObject(key) }
            }
            val apkUrl = (abiEntry?.optString("apkUrl") ?: obj.optString("apkUrl")).trim()
            if (!apkUrl.startsWith("https://")) return null
            val pageUrl = obj.optString("pageUrl").trim().ifBlank { apkUrl }
            val rawNotes = obj.optString("notes")
            val sha = normalizeSha256(abiEntry?.optString("sha256") ?: obj.optString("sha256"))
            val size = abiEntry?.optLong("size", 0L) ?: obj.optLong("size", 0L)
            Release(
                version = version,
                pageUrl = pageUrl,
                notes = cleanNotes(rawNotes),
                notesMarkdown = extractMarkdownNotes(rawNotes),
                apkUrl = apkUrl,
                apkSizeBytes = size,
                publishedAt = obj.optString("publishedAt"),
                assetSha256 = sha,
                hotfixRev = obj.optInt("hotfixRev", parseHotfixRev(rawNotes)),
            )
        }
    }

    /**
     * The newest release of this app and channel in [releases] (GitHub's list): a stable build takes
     * releases, a beta pre-releases, and only those that carry this app's APK for this phone.
     */
    internal fun newest(releases: List<JSONObject>, beta: Boolean = isBeta, abis: List<String> = deviceAbis, name: String = BuildConfig.APK_NAME): Release? =
        releases.filter { !it.optBoolean("draft") && it.optBoolean("prerelease") == beta && isVersionTag(it.optString("tag_name")) }
            .map { release ->
                val tag = release.getString("tag_name")
                val rawBody = release.optString("body")
                val asset = apkAssetObject(release, beta, abis, name)
                Release(
                    version = tag.removePrefix("v"),
                    pageUrl = release.optString("html_url"),
                    notes = cleanNotes(rawBody),
                    notesMarkdown = extractMarkdownNotes(rawBody),
                    apkUrl = asset?.optString("browser_download_url").orEmpty(),
                    apkSizeBytes = asset?.optLong("size", 0L) ?: 0L,
                    publishedAt = release.optString("published_at"),
                    assetSha256 = normalizeSha256(asset?.optString("digest").orEmpty()),
                    assetUpdatedAt = asset?.optString("updated_at").orEmpty(),
                    hotfixRev = parseHotfixRev(rawBody),
                )
            }
            .filter { it.apkUrl.isNotEmpty() }
            .reduceOrNull { best, next -> if (isNewer(next.version, best.version)) next else best }

    /** The newer release (or same-version hotfix) last seen, dismissed or not (no request): what Settings > About shows. */
    fun known(context: Context): Release? =
        pending(context.getSharedPreferences("updates", Context.MODE_PRIVATE), manual = true, context = context)

    /** Unique dismissal key so dismissing one hotfix still notifies when a newer hotfix replaces it. */
    internal fun dismissKey(release: Release): String =
        if (release.isHotfix) "${release.version}#${release.assetSha256.take(12).ifBlank { release.hotfixRev.toString() }}"
        else release.version

    private fun pending(
        prefs: android.content.SharedPreferences,
        manual: Boolean = false,
        context: Context? = null,
    ): Release? {
        if (prefs.getString("source", null) != sourceKey) return null
        val version = prefs.getString("version", null) ?: return null
        val url = prefs.getString("url", null) ?: return null
        val raw = Release(
            version = version,
            pageUrl = url,
            notes = prefs.getString("notes", null).orEmpty(),
            notesMarkdown = prefs.getString("notes_md", null).orEmpty(),
            apkUrl = prefs.getString("apk", null).orEmpty(),
            apkSizeBytes = prefs.getLong("apk_size", 0L),
            publishedAt = prefs.getString("published_at", null).orEmpty(),
            assetSha256 = prefs.getString("asset_sha256", null).orEmpty(),
            assetUpdatedAt = prefs.getString("asset_updated_at", null).orEmpty(),
            hotfixRev = prefs.getInt("hotfix_rev", 0),
        )
        val allowHotfix = BuildConfig.APPLICATION_ID == "app.potify.dev"
        val localSha = if (allowHotfix && context != null && isSameVersion(version, BuildConfig.VERSION_NAME)) {
            localApkSha256(context, prefs)
        } else ""
        val resolved = resolveAvailableUpdate(
            candidate = raw,
            currentVersion = BuildConfig.VERSION_NAME,
            currentHotfixRev = BuildConfig.HOTFIX_REV,
            localApkSha256 = localSha,
            allowSameVersionHotfix = allowHotfix,
        ) ?: return null
        if (!manual && prefs.getString("dismissed", null) == dismissKey(resolved)) return null
        return resolved
    }

    /** Pure decision function: returns [candidate] marked normal or hotfix, or null when already up to date. */
    internal fun resolveAvailableUpdate(
        candidate: Release,
        currentVersion: String,
        currentHotfixRev: Int = 0,
        localApkSha256: String = "",
        allowSameVersionHotfix: Boolean = true,
    ): Release? {
        if (isNewer(candidate.version, currentVersion)) return candidate.copy(isHotfix = false)
        if (!allowSameVersionHotfix || !isSameVersion(candidate.version, currentVersion)) return null
        val remoteSha = normalizeSha256(candidate.assetSha256)
        val localSha = normalizeSha256(localApkSha256)
        val hasBothShas = remoteSha.length == 64 && localSha.length == 64
        // If both digests are known and match, this exact APK is already installed — never re-prompt
        // even if the release body carries a hotfix marker ahead of BuildConfig.HOTFIX_REV.
        if (hasBothShas && remoteSha == localSha) return null
        val newerHotfixMarker = candidate.hotfixRev > currentHotfixRev
        val replacedAsset = hasBothShas && remoteSha != localSha
        return if (newerHotfixMarker || replacedAsset) candidate.copy(isHotfix = true) else null
    }

    internal fun normalizeSha256(digest: String): String =
        digest.trim().removePrefix("sha256:").lowercase().takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }.orEmpty()

    internal fun parseHotfixRev(body: String): Int =
        Regex("""<!--\s*hotfix\s*:\s*(\d+)\s*-->""", RegexOption.IGNORE_CASE)
            .find(body)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    internal fun isSameVersion(a: String, b: String): Boolean {
        val na = a.removePrefix("v").trim()
        val nb = b.removePrefix("v").trim()
        return na.equals(nb, ignoreCase = true)
    }

    /** Computes and caches the SHA-256 of the running APK so same-version hotfix checks are instantaneous. */
    private fun localApkSha256(context: Context, prefs: android.content.SharedPreferences): String = runCatching {
        val apkFile = java.io.File(context.applicationInfo.sourceDir)
        if (!apkFile.isFile) return@runCatching ""
        val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val mtime = pkgInfo.lastUpdateTime
        val size = apkFile.length()
        val cached = prefs.getString("local_apk_sha256", null)
        if (!cached.isNullOrBlank() &&
            prefs.getLong("local_apk_mtime", -1L) == mtime &&
            prefs.getLong("local_apk_size", -1L) == size
        ) {
            return@runCatching cached
        }
        val md = java.security.MessageDigest.getInstance("SHA-256")
        apkFile.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        val hex = md.digest().joinToString("") { "%02x".format(it) }
        prefs.edit()
            .putString("local_apk_sha256", hex)
            .putLong("local_apk_mtime", mtime)
            .putLong("local_apk_size", size)
            .apply()
        hex
    }.getOrDefault("")

    /** The ABIs a release carries one APK for, and their names in it (as app/build.gradle.kts `collectApks`). */
    internal val RELEASE_ABIS = mapOf("arm64-v8a" to "arm64", "armeabi-v7a" to "arm32")
    private val LEGACY_RELEASE_ABIS = mapOf("arm64-v8a" to "ARMv8", "armeabi-v7a" to "ARMv7")

    /** "v2.4.0", "2.5.0-beta.1": a version of the app, not some other tag ("automix2-build205"). */
    internal fun isVersionTag(tag: String): Boolean = Regex("v?\\d+(\\.\\d+)+(-[0-9A-Za-z.]+)?").matches(tag)

    /**
     * The release's APK download link for this app's channel and this phone. A release carries
     * `<name>-<version>-arm64.apk`, `-arm32.apk`, `-universal.apk` and `-TV.apk` (betas:
     * `<name>-Beta-<version>-...`), [name] following the app id (see APK_NAME in
     * app/build.gradle.kts), and the first of [abis] (the phone's, most preferred first) that has
     * one wins, so a 64-bit phone that also runs armeabi-v7a takes arm64. Legacy `-ARMv8`/`-ARMv7`
     * asset names are accepted as fallbacks for older releases. Only this app's and this
     * channel's APK: another one (the other channel, or Myspoti's own `Myspoti-...` builds) is a
     * different package that Android cannot install over this one, so a name that matches none
     * (or no APK for this phone's ABIs) gives no link, and the release page opens instead.
     */
    internal fun apkAsset(release: JSONObject, beta: Boolean = isBeta, abis: List<String> = deviceAbis, name: String = BuildConfig.APK_NAME): String =
        apkAssetObject(release, beta, abis, name)?.optString("browser_download_url").orEmpty()

    private fun apkAssetObject(release: JSONObject, beta: Boolean = isBeta, abis: List<String> = deviceAbis, name: String = BuildConfig.APK_NAME): JSONObject? {
        val assets = release.optJSONArray("assets") ?: return null
        val version = release.optString("tag_name").removePrefix("v")
        val named = "${if (beta) "$name-Beta" else name}-$version"
        val byName = (0 until assets.length()).map { assets.getJSONObject(it) }.associateBy { it.optString("name") }
        return abis.filter { it in RELEASE_ABIS }.firstNotNullOfOrNull { abi ->
            byName["$named-${RELEASE_ABIS.getValue(abi)}.apk"]
                ?: LEGACY_RELEASE_ABIS[abi]?.let { legacy -> byName["$named-$legacy.apk"] }
        }
    }

    /** This phone's ABIs, most preferred first. */
    private val deviceAbis: List<String> get() = android.os.Build.SUPPORTED_ABIS.toList()

    fun dismiss(context: Context, release: Release) {
        context.getSharedPreferences("updates", Context.MODE_PRIVATE).edit()
            .putString("dismissed", dismissKey(release)).apply()
    }

    /**
     * Preserves GitHub-style Markdown headings, bold/italic/code spans, links, and bullets for
     * [com.music.spotui.ui.components.ReleaseNotesMarkdown], removing only banners, HTML comments,
     * and GitHub's generated changelog footer.
     */
    fun extractMarkdownNotes(body: String): String = body
        .substringBefore("**Full Changelog**").substringBefore("## What's Changed")
        .replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("""!\[[^\]]*]\([^)]+\)"""), "")
        .trim()

    /**
     * The release description as plain lines for the update window: the CHANGELOG section,
     * without GitHub's generated part, Markdown emphasis or link syntax.
     */
    fun cleanNotes(body: String): String = body
        .substringBefore("**Full Changelog**").substringBefore("## What's Changed")
        .lines().map { it.trimEnd() }
        .map { line ->
            line.replace(Regex("!\\[[^]]*]\\([^)]+\\)"), "")
                .replace("**", "")
                .replace("`", "")
                .replace(Regex("\\[([^]]+)]\\([^)]+\\)"), "$1")
                .replace(Regex("^(\\s*)[-*] "), "$1• ")
                .trimEnd()
        }
        .filter { it.isNotBlank() }
        .joinToString("\n")
        .trim()

    /** This build is a beta ("2.0.0-beta.1"). */
    val isBeta get() = BuildConfig.VERSION_NAME.contains("-beta")

    /**
     * "1.10.0" > "1.9.2". A release is newer than its betas ("2.0.0" > "2.0.0-beta.3"), and
     * betas compare by number ("2.0.0-beta.2" > "2.0.0-beta.1").
     */
    fun isNewer(candidate: String, current: String): Boolean {
        fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(candidate); val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        fun revision(v: String) = v.substringAfter('-', "").toLongOrNull() ?: 0L
        val ra = revision(candidate); val rb = revision(current)
        if (ra != rb) return ra > rb
        fun beta(v: String) = if (!v.contains('-')) Int.MAX_VALUE else Regex("(\\d+)$").find(v)?.value?.toIntOrNull() ?: 0
        return beta(candidate) > beta(current)
    }
}
