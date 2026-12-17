package org.matrix.vector.manager.data.github

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.matrix.vector.manager.logE
import org.matrix.vector.manager.logW

/**
 * The remaining GitHub surfaces: framework releases and closed issues.
 *
 * The Home activity feed and contributor/avatar requests have been removed; only the update and
 * canary endpoints remain, and they are fetched on user-visible page/status transitions.
 */
class GitHubRepository(private val client: OkHttpClient) {

    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

    enum class Freshness {
        /** Serve from cache only. */
        Cached,
        /** Revalidate cached data when older than the cache window. */
        Revalidate,
        /** Ignore caches entirely. */
        Force,
    }

    private fun get(url: String, freshness: Freshness): String? {
        val request =
            Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .apply {
                    cacheControl(
                        when (freshness) {
                            Freshness.Force -> CacheControl.FORCE_NETWORK
                            Freshness.Cached -> CacheControl.FORCE_CACHE
                            Freshness.Revalidate ->
                                CacheControl.Builder()
                                    .maxAge(REVALIDATE_MINUTES.toInt(), TimeUnit.MINUTES)
                                    .build()
                        })
                }
                .build()

        client.newCall(request).execute().use { response ->
            return if (response.isSuccessful) response.body.string() else null
        }
    }

    private fun releaseListJson(freshness: Freshness): String? =
        runCatching { get("$API/$REPO/releases?per_page=$CANARY_FETCH", freshness) }
            .onFailure { e -> logW("update: github release list unavailable", e) }
            .getOrNull()

    /** Closed, completed issues newest first. */
    suspend fun closedIssues(freshness: Freshness = Freshness.Revalidate): List<ClosedIssue> =
        withContext(Dispatchers.IO) {
            val url = "$API/$REPO/issues?state=closed&per_page=100&sort=updated&direction=desc"
            val body =
                runCatching { get(url, freshness) }
                    .onFailure { e -> logW("canary: closed issue list unavailable", e) }
                    .getOrNull() ?: return@withContext emptyList()

            runCatching { json.decodeFromString<List<GhIssue>>(body) }
                .onFailure { e -> logE("canary: closed issue list unreadable", e) }
                .getOrDefault(emptyList())
                .filter { !it.isPullRequest && it.stateReason == "completed" }
                .mapNotNull { issue ->
                    val closed = parseIso8601(issue.closedAt ?: return@mapNotNull null)
                    ClosedIssue(
                        number = issue.number,
                        title = issue.title,
                        closedAtEpoch = closed.takeIf { it > 0 } ?: return@mapNotNull null,
                        htmlUrl = issue.htmlUrl,
                    )
                }
                .sortedByDescending { it.closedAtEpoch }
        }

    /**
     * Every published build, both channels, newest first.
     */
    suspend fun frameworkReleases(
        freshness: Freshness = Freshness.Revalidate
    ): List<FrameworkRelease> =
        withContext(Dispatchers.IO) {
            val body = releaseListJson(freshness) ?: return@withContext emptyList()

            runCatching { json.decodeFromString<List<GhRelease>>(body) }
                .onFailure { e -> logE("update: release list unreadable", e) }
                .getOrDefault(emptyList())
                .mapNotNull { release ->
                    val canary = release.prerelease && release.tagName.startsWith(CANARY_TAG_PREFIX)
                    FrameworkRelease(
                        tag = release.tagName,
                        title = release.name ?: release.tagName,
                        versionCode = release.versionCode() ?: return@mapNotNull null,
                        isCanary = canary,
                        notesMarkdown = release.body,
                        htmlUrl = release.htmlUrl,
                        epochSeconds = parseIso8601(release.publishedAt.orEmpty()),
                        commit =
                            release.targetCommitish.takeIf { c ->
                                c.length >= 7 && c.all { it.isDigit() || it in 'a'..'f' }
                            },
                        zips =
                            release.assets
                                .filter { it.name.endsWith(".zip", ignoreCase = true) }
                                .map {
                                    CanaryArtifact(
                                        id = it.id,
                                        name = it.name,
                                        sizeInBytes = it.size,
                                        downloadUrl = it.downloadUrl,
                                    )
                                },
                    )
                }
                .sortedByDescending { it.versionCode }
        }

    private fun GhRelease.versionCode(): Long? {
        val ours = assets.filter { it.name.startsWith(ZIP_PREFIX, ignoreCase = true) }
        if (ours.isEmpty()) return null
        if (tagName.startsWith(CANARY_TAG_PREFIX)) {
            return tagName.removePrefix(CANARY_TAG_PREFIX).toLongOrNull()
        }
        return ours.firstNotNullOfOrNull { asset ->
            Regex("(\\d{3,})").findAll(asset.name).map { it.value }.lastOrNull()?.toLongOrNull()
        }
    }

    private fun parseIso8601(value: String): Long =
        runCatching {
                val f =
                    java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.ROOT)
                        .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
                (f.parse(value)?.time ?: 0L) / 1000
            }
            .getOrDefault(0L)

    companion object {
        const val OWNER = "JingMatrix"
        const val REPO = "$OWNER/Vector"
        const val REPO_URL = "https://github.com/$REPO"
        const val ISSUES_URL = "$REPO_URL/issues"
        const val PULLS_URL = "$REPO_URL/pulls"
        const val DISCUSSIONS_URL = "$REPO_URL/discussions"
        const val CANARY_URL =
            "$REPO_URL/actions/workflows/core.yml" +
                "?query=event%3Apush+branch%3Amaster+is%3Acompleted"
        private const val CANARY_TAG_PREFIX = "canary-"
        private const val ZIP_PREFIX = "Vector-"
        private const val CANARY_FETCH = 12
        const val CANARY_KEEP = 5
        private const val API = "https://api.github.com/repos"
        private const val REVALIDATE_MINUTES = 30L
    }
}
