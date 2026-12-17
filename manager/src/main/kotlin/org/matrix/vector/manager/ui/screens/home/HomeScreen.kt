package org.matrix.vector.manager.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import org.matrix.vector.manager.R
import org.matrix.vector.manager.di.ServiceLocator
import org.matrix.vector.manager.ui.components.TakePartSection
import org.matrix.vector.manager.ui.components.VectorAmbienceSettings
import org.matrix.vector.manager.ui.components.statusWordRes
import org.matrix.vector.manager.ui.components.toTone
import org.matrix.vector.manager.ui.screens.splash.WingedVictory
import org.matrix.vector.manager.ui.theme.CROWDIN_URL
import org.matrix.vector.manager.ui.theme.LocalizedOverlay
import org.matrix.vector.manager.ui.theme.VectorLocaleController
import org.matrix.vector.ui.SharedAlertDialog
import org.matrix.vector.ui.SharedSnackbarHost
import org.matrix.vector.ui.StatusHeader
import org.matrix.vector.ui.UpdatableVersion
import org.matrix.vector.ui.ambience.AmbienceKind
import org.matrix.vector.ui.locale.LanguageSheet
import org.matrix.vector.ui.show

/**
 * Home now carries the framework status and the project doors. The GitHub activity feed and
 * contributor rail have been removed, so opening Home makes no feed/avatar network request.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenStatus: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenCanary: () -> Unit,
    onOpenReport: () -> Unit,
    onOpenUpdate: () -> Unit,
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory),
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val openExternally by viewModel.openLinksExternally.collectAsStateWithLifecycle()
    val frameworkUpdate by viewModel.frameworkUpdate.collectAsStateWithLifecycle()
    val ambienceKey by viewModel.headerAmbience.collectAsStateWithLifecycle()
    val presence by viewModel.presence.collectAsStateWithLifecycle()
    val promptDismissed by viewModel.launcherPromptDismissed.collectAsStateWithLifecycle()
    val hintStatus by viewModel.statusBadgeHint.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showSplash by rememberSaveable { mutableStateOf(false) }
    var showAppearance by rememberSaveable { mutableStateOf(false) }
    var showLanguage by rememberSaveable { mutableStateOf(false) }
    var showLauncherPrompt by rememberSaveable { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        viewModel.refreshPresence()
        viewModel.refreshStatusBadgeHint()
    }

    var brandTaps by remember { mutableStateOf(0) }
    var lastBrandTapAt by remember { mutableStateOf(0L) }
    val twoMore = stringResource(R.string.egg_two_more)
    val oneMore = stringResource(R.string.egg_one_more)
    val snackbars = remember { SnackbarHostState() }
    val eggScope = rememberCoroutineScope()

    fun onBrandTap() {
        val now = System.currentTimeMillis()
        brandTaps = if (now - lastBrandTapAt > BRAND_TAP_WINDOW_MS) 1 else brandTaps + 1
        lastBrandTapAt = now
        when (brandTaps) {
            2 -> eggScope.launch { snackbars.show(twoMore) }
            3 -> eggScope.launch { snackbars.show(oneMore) }
            BRAND_TAPS_TO_SUMMON -> {
                brandTaps = 0
                lastBrandTapAt = 0L
                showSplash = true
            }
        }
    }

    fun open(url: String) {
        if (openExternally) {
            context.startActivity(
                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } else {
            onOpenUrl(url)
        }
    }

    Scaffold(
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
        snackbarHost = { SharedSnackbarHost(snackbars) },
    ) { padding ->
        var headerHeightPx by remember { mutableIntStateOf(0) }
        val density = LocalDensity.current

        Box(modifier = Modifier.fillMaxWidth().padding(padding).fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding =
                    PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = with(density) { headerHeightPx.toDp() } + 16.dp,
                        bottom = 16.dp,
                    ),
            ) {
                item {
                    TakePartSection(
                        onOpen = ::open,
                        onCanary = onOpenCanary,
                        onReport = onOpenReport,
                    )
                    Spacer(Modifier.height(24.dp))
                }
            }

            StatusHeader(
                brand = stringResource(R.string.app_name),
                statusWord = stringResource(status.state.statusWordRes()),
                tone = status.state.toTone(),
                ambience = AmbienceKind.from(ambienceKey),
                ambienceSettings = VectorAmbienceSettings,
                statusContentDescription = stringResource(R.string.status_open_details),
                hintStatus = hintStatus,
                onOpenStatus = {
                    viewModel.noteStatusBadgeOpened()
                    onOpenStatus()
                },
                appearanceLabel = stringResource(R.string.appearance_title),
                onOpenAppearance = { showAppearance = true },
                languageLabel = stringResource(R.string.language_title),
                onOpenLanguage = { showLanguage = true },
                onBrandTap = ::onBrandTap,
                detail = { contentColor ->
                    val detailText =
                        buildList {
                                status.versionLabel?.let { add(it) }
                                status.apiVersion?.let { add("API $it") }
                            }
                            .joinToString("  ·  ")
                    if (detailText.isNotEmpty()) {
                        UpdatableVersion(
                            text = detailText,
                            hasUpdate = frameworkUpdate.hasUpdate,
                            color = contentColor.copy(alpha = 0.75f),
                            markColor = contentColor,
                            modifier =
                                Modifier.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onOpenUpdate,
                                ),
                        )
                    }
                },
                modifier = Modifier.onSizeChanged { headerHeightPx = it.height },
            )
        }
    }

    if (showLanguage) {
        LanguageSheet(
            controller = VectorLocaleController,
            onDismiss = { showLanguage = false },
            onHelpTranslate = { open(CROWDIN_URL) },
            onOpenUrl = ::open,
        )
    }

    if (showAppearance) {
        HomeAppearanceSheet(onDismiss = { showAppearance = false })
    }

    if (
        showLauncherPrompt &&
            presence.unreachable &&
            !promptDismissed &&
            status.daemonUsable
    ) {
        LauncherPrompt(
            shortcutSupported = presence.shortcutSupported,
            onCreateShortcut = {
                showLauncherPrompt = false
                viewModel.requestShortcut()
            },
            onInstall = {
                showLauncherPrompt = false
                viewModel.installManagerApp()
            },
            onNever = {
                showLauncherPrompt = false
                viewModel.dismissLauncherPrompt()
            },
            onLater = { showLauncherPrompt = false },
        )
    }

    if (showSplash) {
        Dialog(
            onDismissRequest = { showSplash = false },
            properties =
                DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = true),
        ) {
            LocalizedOverlay {
                Box(
                    modifier =
                        Modifier.fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                showSplash = false
                            }
                ) {
                    WingedVictory()
                }
                LaunchedEffect(Unit) {
                    kotlinx.coroutines.delay(2800)
                    showSplash = false
                }
            }
        }
    }
}

@Composable
private fun LauncherPrompt(
    shortcutSupported: Boolean,
    onCreateShortcut: () -> Unit,
    onInstall: () -> Unit,
    onNever: () -> Unit,
    onLater: () -> Unit,
) {
    SharedAlertDialog(
        onDismissRequest = onLater,
        icon = { Icon(Icons.AutoMirrored.Rounded.AddToHomeScreen, contentDescription = null) },
        title = { Text(stringResource(R.string.launcher_prompt_title)) },
        text = { Text(stringResource(R.string.launcher_prompt_body)) },
        confirmButton = {
            if (shortcutSupported) {
                TextButton(onClick = onCreateShortcut) {
                    Text(stringResource(R.string.launcher_shortcut_create))
                }
            } else {
                TextButton(onClick = onInstall) {
                    Text(stringResource(R.string.launcher_install_action))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onNever) { Text(stringResource(R.string.launcher_prompt_never)) }
        },
    )
}

private const val BRAND_TAP_WINDOW_MS = 2600L
private const val BRAND_TAPS_TO_SUMMON = 4
