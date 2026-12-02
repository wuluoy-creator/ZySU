package com.zying.zysu.ui.screen

import com.itos.coui.shape.CouiShape
import com.itos.coui.theme.CouiTheme
import com.itos.coui.chip.ChipTabRow
import com.itos.coui.chip.CouiChipTabItem
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.navigation.ManagerNavigator
import com.zying.zysu.ui.navigation.ManagerRoute
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.zying.zysu.BuildConfig
import com.zying.zysu.Natives
import com.zying.zysu.R
import com.zying.zysu.ui.component.KsuIsValid
import com.zying.zysu.ui.sumh.SUMHSection
import com.zying.zysu.ui.sumh.SUMHWorkspace
import com.zying.zysu.ui.sumh.SUMHTabs
import com.zying.zysu.ui.sumh.ConfigSection
import com.zying.zysu.ui.util.LocalNavigationLeaveGuard
import ui.screen.feature.FeatureControlContent
import ui.screen.feature.FeatureControlState
import ui.screen.feature.IsolationKernelSettings
import ui.screen.feature.SuperuserLogSetting
import ui.screen.moreSettings.MoreSettingsContent
import ui.screen.moreSettings.PreferenceCategory
import com.itos.coui.layout.Group

/** Tabs share the page header's wallpaper-aware material and grow with wrapped labels. */
@Composable
internal fun WorkspaceTabs(
    labels: List<String>,
    selected: Int,
    onSelected: (Int) -> Unit,
    enabled: Boolean = true,
) {
    if (labels.isEmpty()) return
    val index = selected.coerceIn(labels.indices)
    val focusManager = LocalFocusManager.current
    val select: (Int) -> Unit = {
        focusManager.clearFocus()
        onSelected(it)
    }
    val frame = Modifier.fillMaxWidth().background(CouiTheme.colorScheme.background)
        .padding(horizontal = 16.dp, vertical = 8.dp)
    if (android.os.Build.VERSION.SDK_INT >= 34 && LocalPageTopBar.current) {
        ChipTabRow(modifier = frame, items = labels.mapIndexed { i, label -> CouiChipTabItem(i, label) },
            selectedKey = index, enabled = enabled, onSelectedKeyChange = { select(it as Int) })
    } else {
        Row(frame.horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            labels.forEachIndexed { i, label -> ChoicePill(selected = i == index, enabled = enabled,
                onClick = { select(i) }, label = { AppText(label, maxLines = 1) }) }
        }
    }
}

/** The header and tabs float above the page's scroll viewport. */
@Composable
private fun WorkspaceScaffold(
    title: String,
    navigator: ManagerNavigator,
    showBack: Boolean = true,
    navigationEnabled: Boolean = true,
    tabs: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Page(
        topBar = {
            Column {
                PageBar(
                    title = { PageTitle(title) },
                    navigationIcon = {
                        if (showBack) GlyphButton(
                            enabled = navigationEnabled,
                            onClick = { navigator.popBackStack() },
                        ) {
                            Glyph(
                                AppGlyph.ArrowBack,
                                stringResource(R.string.back),
                            )
                        }
                    },
                )
                tabs()
            }
        },
        content = content,
    )
}

@Composable
internal fun AuthorizationWorkspace(navigator: ManagerNavigator) {
    SuperUserPage(navigator)
}

@Composable
fun AuthorizationPoliciesScreen(navigator: ManagerNavigator) {
    WorkspaceScaffold(stringResource(R.string.nav_policies), navigator) { padding ->
        AuthorizationSettingsContent(navigator, contentPadding = padding)
    }
}

@Composable
fun AuthorizationRecordsScreen(navigator: ManagerNavigator) {
    KsuIsValid {
        if (rememberAuthorizationLogsEnabled()) {
            LogViewerPage(navigator)
        } else {
            WorkspaceScaffold(stringResource(R.string.nav_records), navigator) { padding ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(16.dp)) {
                    Panel {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            GlyphTile(AppGlyph.History)
                            AppText(stringResource(R.string.nav_records_disabled), style = ZysuType.body)
                            ActionButton(
                                variant = ActionVariant.Outline,
                                onClick = { navigator.navigate(ManagerRoute.Diagnostics) },
                            ) {
                                AppText(stringResource(R.string.settings_category_diagnostics))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun KernelPolicyScreen(navigator: ManagerNavigator) {
    var saving by remember { mutableStateOf(false) }
    WorkspaceOperationGuard(saving, ManagerRoute.KernelPolicy)
    WorkspaceScaffold(stringResource(R.string.nav_kernel_policy), navigator, navigationEnabled = !saving) { padding ->
        KsuIsValid {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding)) {
                FeatureControlContent(onSavingChanged = { saving = it }, scrollable = false)
                MoreSettingsContent(PreferenceCategory.Advanced, scrollable = false)
                Box(Modifier.padding(horizontal = 16.dp)) {
                    Group { WebUIEngineSelector() }
                }
            }
        }
    }
}

@Composable
fun MountIsolationScreen(navigator: ManagerNavigator) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val sections = listOf(SUMHSection.Mount, SUMHSection.Isolation, SUMHSection.Rules,
        SUMHSection.Kstat, SUMHSection.Maps)
    // Restore the former kernel-info tab into its new home under Standard.
    val section = if (selected == 5) SUMHSection.Isolation
        else sections.getOrElse(selected) { SUMHSection.Mount }
    var sumhSaving by remember { mutableStateOf(false) }
    var isolationSaving by remember { mutableStateOf(false) }
    val saving = sumhSaving || isolationSaving
    // Keep the path dialog alive when SUMH finishes loading and moves its header.
    val isolationHeader = remember(navigator) {
        movableContentOf<Boolean> { controlsEnabled ->
            ConfigSection(title = stringResource(R.string.sumh_group_process_isolation), segmented = true) {
                IsolationKernelSettings(
                    enabled = controlsEnabled,
                    onSavingChanged = { isolationSaving = it },
                )
            }
        }
    }
    WorkspaceOperationGuard(saving, ManagerRoute.MountIsolation)
    WorkspaceScaffold(stringResource(R.string.settings_category_mount_isolation), navigator, navigationEnabled = !saving, tabs = {
        SUMHTabs(section, enabled = !saving, sections = sections) { selected = sections.indexOf(it) }
    }) { padding ->
        KsuIsValid {
            SUMHWorkspace(
                section = section,
                onSavingChanged = { sumhSaving = it },
                externalSaving = isolationSaving,
                pagePadding = padding,
                settingsHeader = {
                    if (section == SUMHSection.Isolation) isolationHeader(!sumhSaving)
                },
            )
        }
    }
}

@Composable
fun DiagnosticsScreen(navigator: ManagerNavigator) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var sumhSaving by remember { mutableStateOf(false) }
    var suLogSaving by remember { mutableStateOf(false) }
    val saving = sumhSaving || suLogSaving
    val pages = rememberSaveableStateHolder()
    WorkspaceOperationGuard(saving, ManagerRoute.Diagnostics)
    val rootAvailable = remember { Natives.isManager && Natives.version != null }
    val currentPage = if (rootAvailable) selected else 0
    val labels = buildList {
        add(stringResource(R.string.nav_diagnostic_options))
        if (rootAvailable) {
            add(stringResource(R.string.nav_kernel_logs))
            if (BuildConfig.DEBUG) add(stringResource(R.string.nav_webui_debug))
        }
    }
    WorkspaceScaffold(stringResource(R.string.nav_diagnostics), navigator, navigationEnabled = !saving, tabs = {
        if (labels.size > 1) WorkspaceTabs(labels, currentPage.coerceAtMost(labels.lastIndex), { selected = it }, enabled = !saving)
    }) { padding ->
        pages.SaveableStateProvider(currentPage) {
        when (currentPage) {
            0 -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(bottom = 16.dp)) {
                val logsEnabled = if (rootAvailable) rememberAuthorizationLogsEnabled() else false
                DiagnosticExportActions(additionalActions = if (rootAvailable) {
                    {
                        SuperuserLogSetting(
                            enabled = !saving,

                            onSavingChanged = { suLogSaving = it },
                        )
                        if (logsEnabled) {
                            SettingItem(
                                icon = AppGlyph.History,
                                title = stringResource(R.string.nav_records),
                                summary = stringResource(R.string.nav_records_summary),
                                enabled = !saving,

                                onClick = { navigator.navigate(ManagerRoute.AuthorizationRecords) },
                            )
                        }
                    }
                } else null)
                KsuIsValid {
                    SUMHWorkspace(
                        SUMHSection.Debug,
                        scrollable = false,
                        onSavingChanged = { sumhSaving = it },
                        externalSaving = suLogSaving,
                    )
                }
            }
            1 -> KsuIsValid { SUMHWorkspace(SUMHSection.Logs, pagePadding = padding) }
            else -> MoreSettingsContent(PreferenceCategory.WebUI, contentPadding = padding)
        }
        }
    }
}

/** Refresh availability when returning from diagnostics or another app. */
@Composable
private fun rememberAuthorizationLogsEnabled(): Boolean {
    val lifecycleOwner = LocalLifecycleOwner.current
    var nativeEnabled by remember { mutableStateOf(Natives.isSuLogEnabled()) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                FeatureControlState.refreshSuLog()
                nativeEnabled = Natives.isSuLogEnabled()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return FeatureControlState.suLogEnabled ?: nativeEnabled
}

/** Prevent navigation from disposing an operation while its progress is visible. */
@Composable
internal fun WorkspaceOperationGuard(busy: Boolean, route: ManagerRoute) {
    val guard = LocalNavigationLeaveGuard.current
    val owner = remember { Any() }
    DisposableEffect(busy, route, guard) {
        if (busy) guard.register(owner, route) { _, onIntercepted -> onIntercepted() }
        onDispose { guard.unregister(owner) }
    }
    BackHandler(busy) {}
}
