package com.zying.zysu.ui.sumh

import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.zying.zysu.R
import com.zying.zysu.ui.sumh.util.SUMHUiAdapter as Controller
import com.zying.zysu.ui.util.rememberSnackbarController
import com.zying.zysu.ui.util.LocalSnackbarHost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

enum class SUMHSection(val displayNameRes: Int) {
    Status(R.string.sumh_workspace_status),
    Mount(R.string.sumh_workspace_mount),
    Isolation(R.string.sumh_workspace_isolation),
    Rules(R.string.sumh_workspace_rules),
    Logs(R.string.sumh_workspace_logs),
    Debug(R.string.sumh_workspace_debug),
    Maps(R.string.sumh_workspace_maps),
    // Retained for saved navigation state from versions with a separate kernel tab.
    Kernel(R.string.sumh_workspace_isolation),
    Runtime(R.string.sumh_workspace_runtime),
    Diagnostics(R.string.sumh_workspace_diagnostics),
    Kstat(R.string.sumh_workspace_kstat),
}

/** The host owns navigation and insets; status and debug may join a host's single scroll. */
@Composable
fun SUMHWorkspace(
    section: SUMHSection,
    scrollable: Boolean = true,
    onSavingChanged: (Boolean) -> Unit = {},
    settingsHeader: @Composable () -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    refreshKey: Int = 0,
    externalSaving: Boolean = false,
    pagePadding: PaddingValues = PaddingValues(0.dp),
) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val inlineContent = !scrollable && (section == SUMHSection.Debug || section == SUMHSection.Status)
    val localSnackbar = rememberSnackbarController()
    val snackbar = if (inlineContent) LocalSnackbarHost.current else localSnackbar
    val layoutDirection = LocalLayoutDirection.current
    val horizontalPadding = PaddingValues(
        start = contentPadding.calculateStartPadding(layoutDirection),
        end = contentPadding.calculateEndPadding(layoutDirection),
    )
    val headerHeight = pagePadding.calculateTopPadding()
    val scrollTopInset = when (section) {
        // The log console and the legacy runtime tools own their own layout.
        SUMHSection.Logs, SUMHSection.Runtime, SUMHSection.Diagnostics -> 0.dp
        else -> headerHeight
    }
    val scrollPadding = PaddingValues(
        start = contentPadding.calculateStartPadding(layoutDirection),
        top = contentPadding.calculateTopPadding() + scrollTopInset,
        end = contentPadding.calculateEndPadding(layoutDirection),
        bottom = contentPadding.calculateBottomPadding(),
    )
    val sectionState = rememberSaveableStateHolder()
    var isLoading by remember { mutableStateOf(false) }
    var configSaving by remember { mutableStateOf(false) }
    var userRulesSaving by remember { mutableStateOf(false) }
    var userRulesRefresh by remember { mutableIntStateOf(0) }
    val saving = configSaving || userRulesSaving || externalSaving
    var dataReady by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var runtimeApplyPending by rememberSaveable { mutableStateOf(false) }
    var status by remember { mutableStateOf(Controller.SUMHStatus.NOT_PRESENT) }
    var version by remember { mutableStateOf("Unknown") }
    var config by remember { mutableStateOf(Controller.SUMHPConfig()) }
    var rules by remember { mutableStateOf(emptyList<Controller.ActiveRule>()) }
    var rulesIncomplete by remember { mutableStateOf(false) }
    var system by remember { mutableStateOf(Controller.SystemInfo("", "", emptyList(), emptyList(), false, null)) }
    var features by remember { mutableStateOf<Controller.FeaturesResult?>(null) }
    var rulesRefreshing by remember { mutableStateOf(false) }
    var showKernelLog by rememberSaveable { mutableStateOf(false) }
    var logContent by remember { mutableStateOf("") }
    var logLoading by remember { mutableStateOf(false) }
    var logClearing by remember { mutableStateOf(false) }
    var logRefresh by remember { mutableIntStateOf(0) }
    var resumeRefresh by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val savingCallback by rememberUpdatedState(onSavingChanged)
    SideEffect { savingCallback(configSaving || userRulesSaving) }
    DisposableEffect(Unit) { onDispose { savingCallback(false) } }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeRefresh++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    fun publish(loaded: Controller.UiState) {
        version = loaded.version
        status = loaded.status
        // Keep the complete config, including original JSON and supported fields.
        config = loaded.config
        system = loaded.system
        rules = loaded.rules
        rulesIncomplete = loaded.rulesIncomplete
        features = loaded.features
        dataReady = true
        loadError = null
    }

    suspend fun reload(): String? = try {
        publish(Controller.load())
        null
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        resources.getString(R.string.sumh_toast_load_error, error.message ?: "unknown").also {
            // Keep the previous snapshot visible, but prevent edits based on stale data.
            loadError = it
        }
    }

    fun loadData() {
        if (isLoading || saving) return
        isLoading = true
        scope.launchUi(snackbar) {
            val message = try {
                reload()
            } finally {
                isLoading = false
            }
            message?.let { snackbar.showSnackbar(it) }
        }
    }

    fun saveConfig(newConfig: Controller.SUMHPConfig) {
        if (saving || isLoading || !dataReady || loadError != null) return
        configSaving = true
        scope.launchUi(snackbar, start = CoroutineStart.UNDISPATCHED) {
            // Saving and applying are separate outcomes; a failed refresh must not hide them.
            val message = withContext(NonCancellable) {
                try {
                    val result = Controller.saveConfig(newConfig)
                    if (result.noChanges) return@withContext null
                    runtimeApplyPending = pendingSUMHApplyAfterSave(runtimeApplyPending, result)
                    val refreshError = reload()
                    val outcome = when {
                        result.error != null && result.persisted -> resources.getString(R.string.sumh_saved_apply_failed, result.error)
                        result.error != null -> result.error
                        result.runtimeRequired && !result.applied -> resources.getString(R.string.sumh_saved_runtime_pending)
                        result.applied && result.rebootRequired -> resources.getString(R.string.sumh_saved_applied_reboot)
                        result.rebootRequired -> resources.getString(R.string.sumh_saved_reboot)
                        result.applied -> resources.getString(R.string.sumh_saved_applied)
                        else -> resources.getString(R.string.sumh_saved_configuration)
                    }
                    listOfNotNull(outcome, refreshError).joinToString("\n")
                } finally {
                    configSaving = false
                }
            }
            if (message != null) snackbar.showSnackbar(message)
        }
    }

    fun retryApply() {
        if (saving || isLoading || !dataReady || loadError != null ||
            status != Controller.SUMHStatus.AVAILABLE) return
        configSaving = true
        scope.launchUi(snackbar, start = CoroutineStart.UNDISPATCHED) {
            val message = withContext(NonCancellable) {
                try {
                    runtimeApplyPending = !Controller.retryApply()
                    val refreshError = reload()
                    val outcome = resources.getString(if (runtimeApplyPending) R.string.sumh_apply_failed
                        else R.string.sumh_saved_applied)
                    listOfNotNull(outcome, refreshError).joinToString("\n")
                } finally {
                    configSaving = false
                }
            }
            snackbar.showSnackbar(message)
        }
    }

    fun refreshRules() {
        if (rulesRefreshing || saving || isLoading || !dataReady || loadError != null) return
        rulesRefreshing = true
        scope.launchUi(snackbar) {
            try {
                val refreshed = Controller.getActiveRules()
                rules = refreshed.rules
                rulesIncomplete = refreshed.incomplete
            } finally {
                rulesRefreshing = false
            }
        }
    }

    fun clearRules() {
        if (saving || rulesRefreshing || isLoading || !dataReady || loadError != null) return
        configSaving = true
        scope.launchUi(snackbar, start = CoroutineStart.UNDISPATCHED) {
            val message = withContext(NonCancellable) {
                try {
                    if (Controller.clearAllRules()) {
                        runtimeApplyPending = true
                        reload()
                        R.string.sumh_workspace_rules_cleared
                    } else {
                        R.string.sumh_workspace_rules_clear_failed
                    }
                } finally {
                    configSaving = false
                }
            }
            snackbar.showSnackbar(resources.getString(message))
        }
    }

    LaunchedEffect(refreshKey, section, resumeRefresh, userRulesRefresh) { loadData() }
    LaunchedEffect(section, showKernelLog, logRefresh) {
        if (section != SUMHSection.Logs) return@LaunchedEffect
        logLoading = true
        logContent = ""
        try {
            logContent = if (showKernelLog) Controller.readKernelLog() else Controller.readLog()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            snackbar.showSnackbar(error.message ?: resources.getString(R.string.operation_failed))
        } finally {
            logLoading = false
        }
    }

    val workspaceSize = if (inlineContent) Modifier.fillMaxWidth() else Modifier.fillMaxSize()
    Box(
        workspaceSize.padding(
            start = pagePadding.calculateStartPadding(layoutDirection),
            end = pagePadding.calculateEndPadding(layoutDirection),
            bottom = pagePadding.calculateBottomPadding(),
        ),
    ) {
        Column(workspaceSize.padding(top = headerHeight - scrollTopInset)) {
            // Keep feedback visible below the tabs while the body can keep scrolling behind them.
            Column(Modifier.offset(y = scrollTopInset).zIndex(1f)) {
                if (loadError != null) {
                    val errorBackground = if (scrollTopInset > 0.dp) {
                        Modifier.background(CouiTheme.colorScheme.card)
                    } else Modifier
                    Row(
                        modifier = Modifier.fillMaxWidth().then(errorBackground).padding(horizontalPadding),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AppText(
                            text = loadError.orEmpty(),
                            modifier = Modifier.weight(1f),
                            style = ZysuType.supporting,
                            color = ZysuColors.danger,
                        )
                        GlyphButton(
                            onClick = ::loadData,
                            enabled = !isLoading && !saving,
                        ) {
                            Glyph(
                                AppGlyph.Refresh,
                                stringResource(R.string.sumh_rules_refresh),
                            )
                        }
                    }
                }
                if (isLoading || saving || rulesRefreshing || logLoading || logClearing) {
                    ProgressTrack(modifier = Modifier.fillMaxWidth())
                }
            }
            Box(if (inlineContent) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxWidth()) {
                sectionState.SaveableStateProvider(section.name) {
                    if (!dataReady && section != SUMHSection.Logs && section != SUMHSection.Rules) {
                        if (!inlineContent) Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(scrollPadding),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CompositionLocalProvider(LocalSnackbarHost provides snackbar) { settingsHeader() }
                            if (isLoading) ActivityIndicator(Modifier.padding(16.dp))
                        }
                    } else when (section) {
                        SUMHSection.Status -> StatusTab(
                            status, version, system, ::loadData,
                            scrollable = !inlineContent,
                            contentPadding = scrollPadding,
                            refreshEnabled = !isLoading && !saving,
                            loading = isLoading,
                            loadError = loadError,
                        )
                        SUMHSection.Mount, SUMHSection.Isolation, SUMHSection.Maps, SUMHSection.Kstat,
                        SUMHSection.Kernel, SUMHSection.Debug -> SettingsTab(
                            config = config,
                            sumhStatus = status,
                            features = features,
                            managedKstatStatus = system.managedKstat,
                            controlsEnabled = dataReady && loadError == null && !saving && !isLoading,
                            runtimeApplyPending = runtimeApplyPending,
                            onRetryApply = ::retryApply,
                            onConfigChanged = ::saveConfig,
                            section = section,
                            scrollable = !inlineContent,
                            header = { CompositionLocalProvider(LocalSnackbarHost provides snackbar) { settingsHeader() } },
                            contentPadding = scrollPadding,
                            headingActions = {
                                GlyphButton(
                                    onClick = ::loadData,
                                    enabled = !isLoading && !saving,
                                ) {
                                    Glyph(
                                        AppGlyph.Refresh,
                                        stringResource(R.string.sumh_rules_refresh),
                                    )
                                }
                            },
                        )
                        SUMHSection.Rules -> UserHideRulesScreen(
                            enabled = !configSaving && !externalSaving && !rulesRefreshing,
                            snackbar = snackbar,
                            onSavingChanged = { working ->
                                if (userRulesSaving && !working) userRulesRefresh++
                                userRulesSaving = working
                            }, kernelAvailable = status == Controller.SUMHStatus.AVAILABLE,
                            contentPadding = scrollPadding,
                        )
                        SUMHSection.Runtime, SUMHSection.Diagnostics -> RulesTab(
                            activeRules = rules,
                            sumhStatus = status,
                            controlsEnabled = dataReady && loadError == null && !saving && !isLoading && !rulesRefreshing,
                            onRefresh = ::refreshRules,
                            onClearAll = ::clearRules,
                            rulesIncomplete = rulesIncomplete,
                        )
                        SUMHSection.Logs -> LogsTab(
                            showKernelLog = showKernelLog,
                            onToggleLogType = { showKernelLog = !showKernelLog },
                            logContent = logContent,
                            onRefreshLog = { logRefresh++ },
                            onClearLog = {
                                if (!logClearing && !showKernelLog) {
                                    logClearing = true
                                    scope.launchUi(snackbar) {
                                        try {
                                            if (Controller.clearLog()) logRefresh++
                                            else snackbar.showSnackbar(resources.getString(R.string.operation_failed))
                                        } finally { logClearing = false }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
        if (!inlineContent) ZysuSnackbar(
            snackbar,
            Modifier.align(Alignment.BottomCenter),
        )
    }
}
