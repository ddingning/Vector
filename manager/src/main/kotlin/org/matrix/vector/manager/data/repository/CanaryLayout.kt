package org.matrix.vector.manager.data.repository

import org.matrix.vector.manager.data.github.ClosedIssue
import org.matrix.vector.manager.data.github.FrameworkRelease

sealed interface CanaryItem {
    data class Build(val span: CanarySpan) : CanaryItem

    data class Installed(
        val versionCode: Long,
        val commitsAhead: Int,
        val ahead: Boolean,
    ) : CanaryItem
}

data class CanarySpan(
    val release: FrameworkRelease,
    val subject: String?,
    val installed: Boolean,
    val diverged: Boolean,
)

data class CanaryOverview(
    val installedVersionCode: Long,
    val commitsAhead: Int,
    val fixed: List<ClosedIssue> = emptyList(),
    val onCanary: Boolean = false,
    val ahead: Boolean = false,
    val diverged: Boolean = false,
) {
    val behind: Boolean
        get() = commitsAhead > 0
}

data class CanaryBoard(
    val overview: CanaryOverview = CanaryOverview(0, 0),
    val items: List<CanaryItem> = emptyList(),
    val loaded: Boolean = false,
)

object CanaryLayout {
    fun build(
        state: FrameworkUpdateState,
        closed: List<ClosedIssue>,
        attempted: Boolean,
    ): CanaryBoard {
        val canaries = state.catalog.filter { it.isCanary }.sortedByDescending { it.versionCode }
        val installed = state.installedVersionCode
        val loaded = attempted || state.catalog.isNotEmpty()
        if (canaries.isEmpty()) return CanaryBoard(loaded = loaded, items = emptyList())

        val newest = canaries.first().versionCode
        val since = state.builtAt()
        val overview =
            CanaryOverview(
                installedVersionCode = installed,
                commitsAhead = (newest - installed).coerceAtLeast(0).toInt(),
                fixed =
                    if (since == null) emptyList()
                    else closed.filter { it.closedAtEpoch > since },
                onCanary = state.onCanary,
                ahead = installed > newest,
                diverged =
                    canaries
                        .firstOrNull { it.versionCode == installed }
                        ?.let { state.divergesFrom(it) } == true,
            )

        val items = ArrayList<CanaryItem>(canaries.size + 1)
        if (overview.ahead) {
            items += CanaryItem.Installed(installed, overview.commitsAhead, ahead = true)
        }
        var markerPlaced = overview.ahead || installed <= 0 || !overview.behind

        canaries.forEachIndexed { index, release ->
            items +=
                CanaryItem.Build(
                    CanarySpan(
                        release = release,
                        subject = release.notesSubject(),
                        installed = release.versionCode == installed,
                        diverged = state.divergesFrom(release),
                    )
                )

            val next = canaries.getOrNull(index + 1)
            if (!markerPlaced && (next == null || next.versionCode <= installed)) {
                items += CanaryItem.Installed(installed, overview.commitsAhead, ahead = false)
                markerPlaced = true
            }
        }

        return CanaryBoard(overview = overview, items = items, loaded = true)
    }
}

private fun FrameworkUpdateState.builtAt(): Long? =
    catalog.firstOrNull { it.versionCode == installedVersionCode }?.epochSeconds

private fun FrameworkRelease.notesSubject(): String? =
    notesMarkdown
        ?.lineSequence()
        ?.firstOrNull { it.isNotBlank() }
        ?.trim()
        ?.let { NOTES_SUBJECT.find(it)?.groupValues?.getOrNull(1) }
        ?.takeIf { it.isNotBlank() }

private val NOTES_SUBJECT = Regex("""^\*\*(.+?)\*\*$""")
