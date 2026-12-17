package org.matrix.vector.manager.ui.screens.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.matrix.vector.manager.R
import org.matrix.vector.manager.di.ServiceLocator
import org.matrix.vector.ui.SheetHeading
import org.matrix.vector.ui.ToggleRow
import org.matrix.vector.ui.R as UiR

private data class AdvancedState(
    val dexObfuscation: Boolean = true,
    val verbose: Boolean = false,
    val statusNotification: Boolean = true,
    val forcedLauncherIcons: Boolean = true,
    val safeMode: Boolean = false,
    val blockedScopeRequests: List<String> = emptyList(),
    val safeModeDisabledApps: List<String> = emptyList(),
)

private suspend fun loadAdvancedState(): AdvancedState? {
    val daemon = ServiceLocator.daemon
    if (!daemon.isAlive) return null
    return AdvancedState(
        dexObfuscation = daemon.isDexObfuscationEnabled().getOrDefault(true),
        verbose = daemon.isVerboseLogEnabled().getOrDefault(false),
        statusNotification = daemon.isStatusNotificationEnabled().getOrDefault(true),
        forcedLauncherIcons = daemon.isForcedLauncherIcons().getOrDefault(true),
        safeMode = daemon.isSafeModeEnabled().getOrDefault(false),
        blockedScopeRequests = daemon.getBlockedScopeRequests().getOrDefault(emptyList()),
        safeModeDisabledApps = daemon.getSafeModeDisabledApps().getOrDefault(emptyList()),
    )
}

@Composable
fun AdvancedSettingsSection() {
    val daemon = ServiceLocator.daemon
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<AdvancedState?>(null) }
    var loading by remember { mutableStateOf(true) }

    fun refresh() {
        scope.launch {
            loadAdvancedState()?.let { state = it }
            loading = false
        }
    }

    LaunchedEffect(Unit) { refresh() }

    Column(Modifier.fillMaxWidth()) {
        SheetHeading(stringResource(R.string.advanced_settings), Icons.Rounded.Tune)

        val current = state
        if (loading && current == null) return@Column

        ToggleRow(
            title = stringResource(R.string.dex_obfuscation),
            icon = Icons.Rounded.Shield,
            subtitle = stringResource(R.string.dex_obfuscation_summary),
            checked = current?.dexObfuscation ?: true,
            onCheckedChange = { enabled ->
                state = current?.copy(dexObfuscation = enabled)
                scope.launch { daemon.setDexObfuscationEnabled(enabled) }
            },
        )
        ToggleRow(
            title = stringResource(UiR.string.logs_verbose_switch),
            icon = Icons.Rounded.Tune,
            subtitle = stringResource(UiR.string.logs_verbose_summary),
            checked = current?.verbose ?: false,
            onCheckedChange = { enabled ->
                state = current?.copy(verbose = enabled)
                scope.launch { daemon.setVerboseLogEnabled(enabled) }
            },
        )
        ToggleRow(
            title = stringResource(R.string.status_notification),
            icon = Icons.Rounded.Tune,
            subtitle = stringResource(R.string.status_notification_summary),
            checked = current?.statusNotification ?: true,
            onCheckedChange = { enabled ->
                state = current?.copy(statusNotification = enabled)
                scope.launch { daemon.setStatusNotificationEnabled(enabled) }
            },
        )
        ToggleRow(
            title = stringResource(R.string.force_launcher_icons),
            icon = Icons.Rounded.Tune,
            subtitle = stringResource(R.string.force_launcher_icons_summary),
            checked = current?.forcedLauncherIcons ?: true,
            onCheckedChange = { enabled ->
                state = current?.copy(forcedLauncherIcons = enabled)
                scope.launch {
                    daemon.setForcedLauncherIcons(enabled)
                    state = state?.copy(
                        forcedLauncherIcons = daemon.isForcedLauncherIcons().getOrDefault(enabled)
                    )
                }
            },
        )
        ToggleRow(
            title = stringResource(R.string.safe_mode),
            icon = Icons.Rounded.Balance,
            subtitle = stringResource(R.string.safe_mode_summary),
            checked = current?.safeMode ?: false,
            onCheckedChange = { enabled ->
                state = current?.copy(safeMode = enabled)
                scope.launch {
                    daemon.setSafeModeEnabled(enabled)
                    refresh()
                }
            },
        )

        val blocked = current?.blockedScopeRequests.orEmpty()
        if (blocked.isNotEmpty()) {
            Text(
                text = stringResource(R.string.blocked_scope_requests),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 4.dp),
            )
            blocked.forEach { pkg ->
                ItemRow(text = pkg, actionLabel = stringResource(R.string.unblock)) {
                    scope.launch {
                        daemon.unblockScopeRequest(pkg)
                        refresh()
                    }
                }
            }
        }

        val disabled = current?.safeModeDisabledApps.orEmpty()
        if (disabled.isNotEmpty()) {
            Text(
                text = stringResource(R.string.safe_mode_disabled_apps),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 4.dp),
            )
            disabled.forEach { app ->
                ItemRow(text = app, actionLabel = stringResource(R.string.clear)) {
                    scope.launch {
                        daemon.clearSafeModeDisabledApp(app)
                        refresh()
                    }
                }
            }
        }
    }
}

@Composable
private fun ItemRow(text: String, actionLabel: String, action: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = action) { Text(actionLabel) }
    }
    Spacer(Modifier.height(2.dp))
}
