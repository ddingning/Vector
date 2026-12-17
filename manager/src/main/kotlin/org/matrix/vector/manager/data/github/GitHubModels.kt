package org.matrix.vector.manager.data.github

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// --- CI builds ------------------------------------------------------------------------------

@Serializable
data class GhRelease(
    val id: Long,
    @SerialName("tag_name") val tagName: String = "",
    val name: String? = null,
    val prerelease: Boolean = false,
    @SerialName("target_commitish") val targetCommitish: String = "",
    @SerialName("published_at") val publishedAt: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
    val body: String? = null,
    val assets: List<GhReleaseAsset> = emptyList(),
)

@Serializable
data class GhReleaseAsset(
    val id: Long,
    val name: String,
    val size: Long = 0,
    @SerialName("browser_download_url") val downloadUrl: String? = null,
)

/**
 * A closed issue, as GitHub's issue list reports it.
 *
 * This is how the canary screen knows what got fixed: REST answers which issues closed and when
 * without requiring an account.
 */
data class ClosedIssue(
    val number: Int,
    val title: String,
    val closedAtEpoch: Long,
    val htmlUrl: String?,
)

@Serializable
data class GhIssue(
    val number: Int,
    val title: String = "",
    @SerialName("closed_at") val closedAt: String? = null,
    @SerialName("state_reason") val stateReason: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
) {
    val isPullRequest: Boolean
        get() = htmlUrl?.contains("/pull/") == true
}

/**
 * A published build of the framework, canary or stable, with the zips to flash.
 */
data class FrameworkRelease(
    val tag: String,
    val title: String,
    val versionCode: Long,
    val isCanary: Boolean,
    val notesMarkdown: String?,
    val htmlUrl: String?,
    val epochSeconds: Long,
    val commit: String?,
    val zips: List<CanaryArtifact>,
) {
    val defaultZip: CanaryArtifact?
        get() = zips.firstOrNull { it.variant == ZipVariant.Release } ?: zips.firstOrNull()

    val shortSha: String?
        get() = commit?.take(7)
}

enum class ZipVariant(val key: String) {
    Release("release"),
    Debug("debug"),
    Other("other"),
}

data class CanaryArtifact(
    val id: Long,
    val name: String,
    val sizeInBytes: Long,
    val downloadUrl: String?,
) {
    val variant: ZipVariant
        get() =
            when {
                name.contains("release", ignoreCase = true) -> ZipVariant.Release
                name.contains("debug", ignoreCase = true) -> ZipVariant.Debug
                else -> ZipVariant.Other
            }
}
