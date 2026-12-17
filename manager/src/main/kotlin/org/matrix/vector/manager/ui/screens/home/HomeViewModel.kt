package org.matrix.vector.manager.ui.screens.home

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.matrix.vector.ipc.IManagerService
import org.matrix.vector.manager.data.model.ManagerCopy
import org.matrix.vector.manager.data.repository.FrameworkUpdateState
import org.matrix.vector.manager.data.repository.LaunchShortcut
import org.matrix.vector.manager.data.repository.ManagerInstallStep
import org.matrix.vector.manager.di.ServiceLocator
import org.matrix.vector.manager.ipc.DaemonClient
import org.matrix.vector.manager.logE
import org.matrix.vector.manager.logW
import org.matrix.vector.manager.ui.components.FrameworkState

enum class HealthIssue {
    SepolicyNotLoaded,
    SystemServerNotInjected,
    Dex2oatWrapperBroken,
}

data class FrameworkStatus(
    val state: FrameworkState = FrameworkState.Checking,
    val versionName: String? = null,
    val versionCode: Long = 0,
    val apiVersion: Int? = null,
    val issues: List<HealthIssue> = emptyList(),
    val dex2oatWrapperState: Int = IManagerService.DEX2OAT_OK,
    val sepolicyLoaded: Boolean = false,
    val systemServerInjected: Boolean = false,
    val commit: String? = null,
) {
    val versionLabel: String?
        get() = versionName?.let { if (versionCode > 0) "$it ($versionCode)" else it }

    val daemonUsable: Boolean
        get() = state != FrameworkState.Inactive && state != FrameworkState.Mismatched
}

data class ManagerPresence(
    val parasitic: Boolean = true,
    val shortcutSupported: Boolean = false,
    val shortcutPinned: Boolean = false,
    val manager: ManagerCopy = ManagerCopy.Absent,
    val notificationEnabled: Boolean = true,
    val notificationKnown: Boolean = false,
    val rootImplementation: Int = 0,
) {
    val unreachable: Boolean
        get() =
            notificationKnown &&
                parasitic &&
                !shortcutPinned &&
                !manager.installed &&
                !notificationEnabled
}

data class DeviceInfo(
    val androidRelease: String = Build.VERSION.RELEASE ?: "",
    val sdkInt: Int = Build.VERSION.SDK_INT,
    val device: String = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
    val abi: String = Build.SUPPORTED_ABIS.firstOrNull() ?: "",
)

class HomeViewModel(private val daemon: DaemonClient) : ViewModel() {

    val openLinksExternally: StateFlow<Boolean> = ServiceLocator.settings.openLinksExternally

    val headerAmbience: StateFlow<String> = ServiceLocator.settings.headerAmbience

    private val _status = MutableStateFlow(FrameworkStatus())
    val status: StateFlow<FrameworkStatus> = _status.asStateFlow()

    val device = DeviceInfo()

    private val _presence = MutableStateFlow(ManagerPresence())

    private val _statusNotification = MutableStateFlow(true)
    val statusNotification: StateFlow<Boolean> = _statusNotification.asStateFlow()

    private val _hiddenIcon = MutableStateFlow(true)
    val hiddenIcon: StateFlow<Boolean> = _hiddenIcon.asStateFlow()

    val presence: StateFlow<ManagerPresence> = _presence.asStateFlow()

    val managerInstall: StateFlow<ManagerInstallStep> = ServiceLocator.managerInstaller.state

    val launcherPromptDismissed: StateFlow<Boolean>
        get() = ServiceLocator.settings.launcherPromptDismissed

    val statusBadgeHint: StateFlow<Boolean> =
        ServiceLocator.settings.statusBadgeOpens
            .map { it < STATUS_BADGE_HINT_OPENS }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                ServiceLocator.settings.statusBadgeOpens.value < STATUS_BADGE_HINT_OPENS,
            )

    fun noteStatusBadgeOpened() = ServiceLocator.settings.noteStatusBadgeOpened()

    fun refreshStatusBadgeHint() = ServiceLocator.settings.refreshStatusBadgeOpens()

    fun refreshPresence() {
        val context = ServiceLocator.context
        _presence.update {
            it.copy(
                parasitic = LaunchShortcut.isParasitic(context),
                shortcutSupported = LaunchShortcut.isSupported(context),
                shortcutPinned = LaunchShortcut.isPinnedHere(context),
                manager = ServiceLocator.managerInstaller.installedManager(),
            )
        }
        viewModelScope.launch {
            refreshToggles()
            val root = daemon.getRootImplementation().getOrNull()
            if (root != null) _presence.update { it.copy(rootImplementation = root) }
            val manager = ServiceLocator.managerInstaller.refreshInstalledManager()
            _presence.update { it.copy(manager = manager) }
        }
    }

    fun removeConflictingManager() {
        viewModelScope.launch {
            ServiceLocator.managerInstaller.removeConflicting()
            refreshPresence()
        }
    }

    fun requestShortcut(): Boolean =
        LaunchShortcut.request(ServiceLocator.context) { refreshPresence() }

    fun installManagerApp() {
        viewModelScope.launch {
            ServiceLocator.managerInstaller.install()
            refreshPresence()
        }
    }

    fun acknowledgeManagerInstall() = ServiceLocator.managerInstaller.acknowledge()

    fun dismissLauncherPrompt() = ServiceLocator.settings.dismissLauncherPrompt()

    init {
        refreshPresence()
        viewModelScope.launch {
            combine(ServiceLocator.service, ServiceLocator.peerMismatch) { service, _ -> service }
                .collect { service ->
                    refreshStatus(service)
                    if (service != null) refreshToggles()
                }
        }
    }

    private suspend fun refreshStatus(service: IManagerService?) {
        if (service == null || !daemon.isAlive) {
            val mismatch = ServiceLocator.peerMismatch.value
            _status.value =
                FrameworkStatus(
                    state =
                        if (mismatch != null) FrameworkState.Mismatched else FrameworkState.Inactive
                )
            return
        }

        val versionName = daemon.getFrameworkVersionName().getOrNull()
        val commit = daemon.getBuildStamp().getOrNull()
        val versionCode =
            daemon
                .getFrameworkVersionCode()
                .onFailure { e ->
                    logW("status: framework version code unavailable, update check skipped", e)
                }
                .getOrDefault(0L)
        val api = daemon.getLibxposedApiVersion().getOrNull()

        val sepolicyResult = daemon.isSepolicyLoaded()
        val systemServerResult = daemon.isSystemServerAttached()
        val healthFailure = sepolicyResult.exceptionOrNull() ?: systemServerResult.exceptionOrNull()
        if (healthFailure != null && healthFailure !is CancellationException) {
            logW(
                "status: framework health read failed, defaulting to sepolicy/system_server " +
                    "not loaded",
                healthFailure,
            )
        }
        val sepolicy = sepolicyResult.getOrDefault(false)
        val systemServer = systemServerResult.getOrDefault(false)
        val dex2oat = daemon.getDex2OatWrapperState().getOrDefault(IManagerService.DEX2OAT_OK)
        val inliningDisabled = daemon.isDex2OatInliningDisabled().getOrDefault(true)

        val issues = buildList {
            if (!sepolicy) add(HealthIssue.SepolicyNotLoaded)
            if (!systemServer) add(HealthIssue.SystemServerNotInjected)
            if (dex2oat != IManagerService.DEX2OAT_OK && !inliningDisabled) {
                add(HealthIssue.Dex2oatWrapperBroken)
            }
        }

        _status.value =
            FrameworkStatus(
                state = if (issues.isEmpty()) FrameworkState.Active else FrameworkState.Degraded,
                commit = commit,
                versionName = versionName,
                versionCode = versionCode,
                apiVersion = api,
                issues = issues,
                dex2oatWrapperState = dex2oat,
                sepolicyLoaded = sepolicy,
                systemServerInjected = systemServer,
            )

        if (versionCode > 0) {
            viewModelScope.launch { ServiceLocator.frameworkUpdates.refresh(versionCode, commit) }
        }
    }

    val frameworkUpdate: StateFlow<FrameworkUpdateState> = ServiceLocator.frameworkUpdates.state

    private suspend fun refreshToggles() {
        if (!daemon.isAlive) return
        daemon
            .isStatusNotificationEnabled()
            .onSuccess { enabled ->
                _statusNotification.value = enabled
                _presence.update {
                    it.copy(notificationEnabled = enabled, notificationKnown = true)
                }
            }
            .onFailure { e -> logW("status: notification toggle unread", e) }
        daemon
            .isForcedLauncherIcons()
            .onSuccess { _hiddenIcon.value = it }
            .onFailure { e -> logW("status: launcher-icon toggle unread", e) }
    }

    fun setStatusNotification(enabled: Boolean) {
        viewModelScope.launch {
            daemon
                .setStatusNotificationEnabled(enabled)
                .onSuccess {
                    _statusNotification.value = enabled
                    _presence.update {
                        it.copy(notificationEnabled = enabled, notificationKnown = true)
                    }
                }
                .onFailure { e ->
                    logE("framework: setting the status notification to $enabled failed", e)
                }
        }
    }

    fun setForcedLauncherIcons(force: Boolean) {
        viewModelScope.launch {
            daemon.setForcedLauncherIcons(force).onSuccess {
                _hiddenIcon.value = daemon.isForcedLauncherIcons().getOrDefault(force)
            }
        }
    }

    companion object {
        private const val STATUS_BADGE_HINT_OPENS = 5

        val Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    HomeViewModel(ServiceLocator.daemon) as T
            }
    }
}
