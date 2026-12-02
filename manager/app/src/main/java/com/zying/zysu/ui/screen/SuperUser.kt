package com.zying.zysu.ui.screen

import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.switch.Switch
import com.itos.coui.shape.CouiShape
import com.itos.coui.layout.Divider
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.navigation.ManagerNavigator
import com.zying.zysu.ui.navigation.ManagerRoute
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.zying.zysu.Natives
import com.zying.zysu.R
import com.zying.zysu.ui.component.ListOverview
import com.zying.zysu.ui.util.module.ModuleModify
import com.zying.zysu.ui.util.rememberSnackbarController
import com.zying.zysu.ui.viewmodel.SortType
import com.zying.zysu.ui.viewmodel.SuperUserViewModel
import com.zying.zysu.ui.viewmodel.sortAuthorizationApps
import kotlinx.coroutines.launch

private data class AuthorizationChange(
    val groups: List<SuperUserViewModel.AppGroup>,
    val allowSu: Boolean,
    val umountModules: Boolean? = null,
    val batch: Boolean = false,
)

@Composable
fun SuperUserScreen(navigator: ManagerNavigator) {
    AuthorizationWorkspace(navigator)
}

@Composable
internal fun SuperUserPage(navigator: ManagerNavigator) {
    val viewModel = viewModel<SuperUserViewModel>()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbar = rememberSnackbarController()
    val listState = rememberLazyListState()
    var showOptions by rememberSaveable { mutableStateOf(false) }
    var managedUid by rememberSaveable { mutableStateOf<Int?>(null) }
    var pendingChange by remember { mutableStateOf<AuthorizationChange?>(null) }
    var accessFilter by rememberSaveable { mutableIntStateOf(0) }
    val busy = viewModel.isUpdatingPermissions
    val visibleGroups = viewModel.appGroupList
    val displayedGroups = remember(visibleGroups, viewModel.currentSortType, accessFilter) {
        sortAuthorizationApps(visibleGroups.filter { group ->
            when (accessFilter) {
                1 -> group.allowSu
                2 -> !group.allowSu
                3 -> group.hasCustomProfile
                else -> true
            }
        }, viewModel.currentSortType)
    }
    val backupLauncher = ModuleModify.rememberAllowlistBackupLauncher(context, snackbar, viewModel)
    val restoreLauncher = ModuleModify.rememberAllowlistRestoreLauncher(context, snackbar, viewModel)
    val selectedGroups = SuperUserViewModel.appGroups.filter { it.uid in viewModel.selectedUids }

    LaunchedEffect(Unit) { if (!viewModel.hasLoaded) viewModel.fetchAppList() }
    LaunchedEffect(viewModel.search, accessFilter, viewModel.currentSortType, viewModel.showSystemApps) {
        listState.scrollToItem(0)
    }
    WorkspaceOperationGuard(busy, ManagerRoute.Authorization)
    BackHandler(viewModel.showBatchActions || busy) { if (!busy) viewModel.exitBatchMode() }

    fun applyChange(change: AuthorizationChange) {
        managedUid = null
        scope.launch {
            if (change.batch) {
                val result = viewModel.updateBatchPermissions(change.allowSu, change.umountModules, change.groups)
                snackbar.showSnackbar(resources.getString(
                    if (result.failureCount == 0) R.string.authorization_batch_success else R.string.authorization_batch_partial,
                    result.successCount, result.failureCount,
                ))
            } else {
                val group = change.groups.single()
                val success = viewModel.updateGroupPermission(group, change.allowSu, change.umountModules)
                snackbar.showSnackbar(resources.getString(
                    if (success) R.string.authorization_updated else R.string.authorization_update_failed,
                    group.mainApp.label,
                ))
            }
        }
    }

    fun requestChange(change: AuthorizationChange) {
        if (busy || change.groups.isEmpty()) return
        managedUid = null
        if (change.allowSu || change.batch || change.groups.any { it.apps.size > 1 } ||
            (change.umountModules != null && change.groups.any { it.allowSu })) pendingChange = change
        else applyChange(change)
    }

    Page(
        topBar = {
            Column {
                if (viewModel.showBatchActions) {
                    PageBar(
                        title = { PageTitle(stringResource(R.string.authorization_selected_count, selectedGroups.size)) },
                        navigationIcon = {
                            GlyphButton(
                                onClick = viewModel::exitBatchMode,
                                enabled = !busy,
                            ) {
                                Glyph(
                                    AppGlyph.Close,
                                    stringResource(R.string.cancel),
                                )
                            }
                        },
                        actions = {
                            ActionButton(
                                variant = ActionVariant.Quiet,
                                onClick = { viewModel.selectGroups(displayedGroups) },
                                enabled = !busy && displayedGroups.isNotEmpty(),
                            ) {
                                AppText(stringResource(R.string.authorization_select_visible))
                            }
                        },
                    )
                    AuthorizationBatchBar(
                        enabled = !busy && selectedGroups.isNotEmpty(),
                        onChange = { allow, unmount -> requestChange(AuthorizationChange(selectedGroups, allow, unmount, batch = true)) },
                        onClear = viewModel::clearSelection,
                    )
                } else {
                    SearchHeader(
                        title = { PageTitle(stringResource(R.string.nav_authorization)) },
                        query = viewModel.search,
                        onQueryChange = { viewModel.search = it },
                        onClose = { viewModel.search = "" },
                        hint = stringResource(R.string.authorization_search_hint),
                        navigationActions = {
                            AuthorizationShortcut(AppGlyph.Tune, stringResource(R.string.nav_policies), enabled = !busy) {
                                navigator.navigate(ManagerRoute.AuthorizationPolicies)
                            }
                            AuthorizationShortcut(AppGlyph.History, stringResource(R.string.nav_records), enabled = !busy) {
                                navigator.navigate(ManagerRoute.AuthorizationRecords)
                            }
                        },
                        dropdownContent = {
                            GlyphButton(
                                onClick = { showOptions = true },
                                enabled = !busy,
                            ) {
                                Glyph(
                                    AppGlyph.MoreVert,
                                    stringResource(R.string.authorization_options),
                                )
                            }
                        },
                    )
                }
                if (busy) ProgressTrack(modifier = Modifier.fillMaxWidth())
            }
        },
        snackbarHost = { ZysuSnackbar(
            snackbar,
            Modifier.padding(bottom = 0.dp),
        ) },
    ) { innerPadding ->
        val layoutDirection = LocalLayoutDirection.current
        RefreshRegion(
            modifier = Modifier.fillMaxSize().imePadding(),
            indicatorTopPadding = innerPadding.calculateTopPadding(),
            isRefreshing = viewModel.isRefreshing,
            onRefresh = { if (!busy) scope.launch { viewModel.fetchAppList(forceRefresh = true) } },
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = innerPadding.calculateStartPadding(layoutDirection) + 16.dp,
                    end = innerPadding.calculateEndPadding(layoutDirection) + 16.dp,
                    top = innerPadding.calculateTopPadding() + 12.dp,
                    bottom = innerPadding.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (viewModel.hasLoaded) {
                    item(key = "overview") {
                        ListOverview(
                            title = stringResource(R.string.list_authorization_overview),
                            summary = stringResource(R.string.list_authorization_summary,
                                displayedGroups.size, visibleGroups.size, visibleGroups.count { it.allowSu }),
                            filters = listOf(R.string.list_filter_all, R.string.list_filter_granted,
                                R.string.list_filter_not_granted, R.string.list_filter_custom).map { stringResource(it) },
                            selected = accessFilter,
                            onSelect = { accessFilter = it },
                            enabled = !busy,
                        )
                    }
                }
                if (viewModel.loadError != null) {
                    item(key = "load-error") {
                        AuthorizationLoadError(viewModel.isRefreshing || busy) { scope.launch { viewModel.fetchAppList(forceRefresh = true) } }
                    }
                }
                items(displayedGroups, key = { it.uid }) { group ->
                    AuthorizationAppRow(
                        group = group,
                        selecting = viewModel.showBatchActions,
                        selected = group.uid in viewModel.selectedUids,
                        enabled = !busy,
                        onClick = { if (viewModel.showBatchActions) viewModel.toggleGroupSelection(group) else managedUid = group.uid },
                        onLongClick = {
                            if (!viewModel.showBatchActions) viewModel.toggleBatchMode()
                            viewModel.toggleGroupSelection(group)
                        },
                        onToggleRoot = { allow -> requestChange(AuthorizationChange(listOf(group), allow)) },
                    )
                }
                if (displayedGroups.isEmpty() && viewModel.loadError == null) {
                    item(key = "empty") {
                        AuthorizationEmptyState(
                            loading = viewModel.isRefreshing || !viewModel.hasLoaded,
                            filtered = viewModel.search.isNotBlank() || accessFilter != 0,
                            onReset = { viewModel.search = ""; accessFilter = 0 },
                            onRefresh = { scope.launch { viewModel.fetchAppList(forceRefresh = true) } },
                        )
                    }
                }
            }
        }
    }
    if (showOptions) {
        AuthorizationOptionsSheet(
            viewModel = viewModel,
            onDismiss = { showOptions = false },
            onRefresh = { showOptions = false; scope.launch { viewModel.fetchAppList(forceRefresh = true) } },
            onBackup = { showOptions = false; backupLauncher.launch(ModuleModify.createAllowlistBackupIntent()) },
            onRestore = { showOptions = false; restoreLauncher.launch(ModuleModify.createAllowlistRestoreIntent()) },
        )
    }
    SuperUserViewModel.appGroups.firstOrNull { it.uid == managedUid }?.let { group ->
        AuthorizationAppSheet(
            group = group, busy = busy,
            onDismiss = { managedUid = null },
            onEditProfile = { app -> managedUid = null; navigator.navigate(ManagerRoute.Profile(app)) },
            onPermissionChange = { allow, unmount -> requestChange(AuthorizationChange(listOf(group), allow, unmount)) },
        )
    }
    pendingChange?.let { change ->
        AuthorizationConfirmDialog(change, onDismiss = { pendingChange = null }, onConfirm = { pendingChange = null; applyChange(change) })
    }
}

@Composable
private fun AuthorizationShortcut(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    GlyphButton(
        onClick = onClick,
        enabled = enabled,
    ) { Glyph(
        icon,
        label,
    ) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuthorizationAppRow(
    group: SuperUserViewModel.AppGroup,
    selecting: Boolean,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleRoot: (Boolean) -> Unit,
) {
    val selectLabel = stringResource(R.string.authorization_select_app, group.mainApp.label)
    val rootLabel = stringResource(R.string.authorization_root_for_app, group.mainApp.label)
    val modulesUnmounted = remember(group.uid, group.profile) {
        !group.allowSu && Natives.uidShouldUmount(group.uid)
    }
    SurfaceBox(
        modifier = Modifier.fillMaxWidth(),
        shape = CouiPageDefaults.shape,
        border = androidx.compose.foundation.BorderStroke(1.dp, CouiTheme.colorScheme.outlineVariant),
        color = (if (selected) ZysuColors.accentWash else CouiTheme.colorScheme.card).copy(alpha = 1f),
    ) {
        DetailRow(
            modifier = Modifier.clip(CouiPageDefaults.shape).combinedClickable(
                enabled = enabled, onClick = onClick,
                onLongClickLabel = stringResource(R.string.authorization_select), onLongClick = onLongClick,
            ),
            container = Color.Transparent,
            leadingContent = {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(group.mainApp.packageInfo).build(),
                    contentDescription = null, modifier = Modifier.size(44.dp),
                )
            },
            headlineContent = { AppText(group.mainApp.label, maxLines = 2, overflow = TextOverflow.Ellipsis, style = ZysuType.heading) },
            supportingContent = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppText(group.mainApp.packageName, style = ZysuType.supporting, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    AppText(
                        if (group.apps.size > 1) stringResource(R.string.authorization_shared_uid_count, group.uid, group.apps.size) else "UID ${group.uid}",
                        style = ZysuType.caption,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (group.uid >= 100000) AuthorizationBadge(stringResource(R.string.list_user_profile, group.uid / 100000))
                        AuthorizationBadge(stringResource(if (group.allowSu) R.string.authorization_granted else R.string.authorization_not_granted), group.allowSu)
                        if (modulesUnmounted) AuthorizationBadge(stringResource(R.string.authorization_unmount_enable))
                        if (group.hasCustomProfile) AuthorizationBadge(stringResource(R.string.category_custom_apps))
                    }
                }
            },
            trailingContent = {
                if (selecting) {
                    CheckControl(
                        checked = selected,
                        onCheckedChange = { onClick() },
                        enabled = enabled,
                        modifier = Modifier.semantics { contentDescription = selectLabel },
                    )
                } else {
                    Switch(
                        checked = group.allowSu,
                        onCheckedChange = onToggleRoot,
                        enabled = enabled,
                        modifier = Modifier.semantics { contentDescription = rootLabel },
                    )
                }
            },
        )
    }
}

@Composable
private fun AuthorizationBadge(label: String, emphasized: Boolean = false) {
    SurfaceBox(
        shape = CouiShape(8.dp),
        color = if (emphasized) ZysuColors.accentWash else CouiTheme.colorScheme.container,
        contentColor = if (emphasized) CouiTheme.colorScheme.onSurface else CouiTheme.colorScheme.onSurfaceVariant,
    ) { AppText(label, Modifier.padding(horizontal = 6.dp, vertical = 3.dp), style = ZysuType.caption) }
}

@Composable
private fun AuthorizationBatchBar(enabled: Boolean, onChange: (Boolean, Boolean?) -> Unit, onClear: () -> Unit) {
    var showMore by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        ActionButton(
            variant = ActionVariant.Tonal,
            onClick = { onChange(true, null) },
            enabled = enabled,
            modifier = Modifier.weight(1f),
        ) { AppText(stringResource(R.string.authorization_grant)) }
        ActionButton(
            variant = ActionVariant.Outline,
            onClick = { onChange(false, null) },
            enabled = enabled,
            modifier = Modifier.weight(1f),
        ) { AppText(stringResource(R.string.authorization_revoke)) }
        Box {
            GlyphButton(
                onClick = { showMore = true },
                enabled = enabled,
            ) { Glyph(
                AppGlyph.MoreVert,
                stringResource(R.string.authorization_batch_more),
            ) }
            ActionMenu(
                expanded = showMore,
                onDismissRequest = { showMore = false },
            ) {
                add(CouiMenuItem(
                    value = { showMore = false; onChange(false, true) },
                    text = stringResource(R.string.authorization_unmount_enable),
                ))
                add(CouiMenuItem(
                    value = { showMore = false; onChange(false, false) },
                    text = stringResource(R.string.authorization_unmount_disable),
                ))
                add(CouiMenuItem(
                    value = { showMore = false; onClear() },
                    text = stringResource(R.string.authorization_clear_selection),
                ))
            }
        }
    }
}

@Composable
private fun AuthorizationOptionsSheet(viewModel: SuperUserViewModel, onDismiss: () -> Unit, onRefresh: () -> Unit, onBackup: () -> Unit, onRestore: () -> Unit) {
    val systemLabel = stringResource(R.string.show_system_apps)
    AppSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            AppText(stringResource(R.string.authorization_options), Modifier.padding(horizontal = 24.dp, vertical = 12.dp), style = ZysuType.pageTitle)
            DetailRow(
                headlineContent = { AppText(systemLabel) },
                supportingContent = { AppText(stringResource(R.string.authorization_system_hint)) },
                trailingContent = { Switch(
                    checked = viewModel.showSystemApps,
                    onCheckedChange = viewModel::updateShowSystemApps,
                    modifier = Modifier.semantics { contentDescription = systemLabel },
                ) },
            )
            AppText(stringResource(R.string.sort_options), Modifier.padding(horizontal = 24.dp, vertical = 12.dp), style = ZysuType.heading)
            SortType.entries.forEach { sort ->
                Row(
                    Modifier.fillMaxWidth().selectable(selected = viewModel.currentSortType == sort, role = Role.RadioButton, onClick = { viewModel.updateCurrentSortType(sort) })
                        .padding(horizontal = 24.dp).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    RadioControl(
                        selected = viewModel.currentSortType == sort,
                        onClick = null,
                    )
                    AppText(stringResource(sort.displayNameRes), style = ZysuType.supporting)
                }
            }
            Divider(Modifier.padding(vertical = 12.dp, horizontal = 24.dp))
            AuthorizationOption(AppGlyph.Refresh, stringResource(R.string.refresh), onRefresh)
            AuthorizationOption(AppGlyph.Save, stringResource(R.string.backup_allowlist), onBackup)
            AuthorizationOption(AppGlyph.Restore, stringResource(R.string.restore_allowlist), onRestore)
        }
    }
}

@Composable
private fun AuthorizationOption(icon: ImageVector, label: String, onClick: () -> Unit) {
    ActionButton(
        variant = ActionVariant.Quiet,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
    ) {
        Glyph(
            icon,
            null,
        )
        Spacer(Modifier.width(16.dp))
        AppText(label, Modifier.weight(1f), textAlign = TextAlign.Start)
    }
}

@Composable
private fun AuthorizationConfirmDialog(change: AuthorizationChange, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val title = when {
        change.umountModules == true -> R.string.authorization_unmount_enable
        change.umountModules == false -> R.string.authorization_unmount_disable
        change.allowSu -> R.string.authorization_grant
        else -> R.string.authorization_revoke
    }
    ModalPanel(
        onDismissRequest = onDismiss,
        leading = { Glyph(
            AppGlyph.Security,
            null,
        ) },
        heading = { AppText(stringResource(title)) },
        body = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppText(stringResource(if (change.allowSu) R.string.authorization_grant_warning else R.string.authorization_change_warning))
                if (change.umountModules != null) AppText(stringResource(R.string.authorization_unmount_warning))
                if (change.groups.any { it.apps.size > 1 }) AppText(stringResource(R.string.authorization_shared_warning))
                AppText(stringResource(R.string.authorization_affected_count, change.groups.size), fontWeight = FontWeight.SemiBold)
                change.groups.forEach { group ->
                    Column {
                        AppText(group.mainApp.label, style = ZysuType.supporting)
                        AppText("UID ${group.uid} · ${group.packageNames.joinToString()}", style = ZysuType.supporting, color = CouiTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        primaryActions = { ActionButton(
            variant = ActionVariant.Quiet,
            onClick = onConfirm,
        ) { AppText(stringResource(title)) } },
        secondaryActions = { ActionButton(
            variant = ActionVariant.Quiet,
            onClick = onDismiss,
        ) { AppText(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun AuthorizationLoadError(refreshing: Boolean, onRetry: () -> Unit) {
    SurfaceBox(
        color = ZysuColors.dangerWash,
        shape = CouiShape(16.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppText(stringResource(R.string.authorization_load_failed), style = ZysuType.supporting)
            ActionButton(
                variant = ActionVariant.Quiet,
                onClick = onRetry,
                enabled = !refreshing,
            ) { AppText(stringResource(R.string.authorization_retry)) }
        }
    }
}

@Composable
private fun AuthorizationEmptyState(loading: Boolean, filtered: Boolean, onReset: () -> Unit, onRefresh: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (loading) {
            ActivityIndicator()
            AppText(stringResource(R.string.authorization_loading), style = ZysuType.supporting)
        } else {
            Glyph(
                AppGlyph.SearchOff,
                null,
                modifier = Modifier.size(40.dp),
                tint = CouiTheme.colorScheme.onSurfaceVariant,
            )
            AppText(stringResource(R.string.no_apps_found), style = ZysuType.heading)
            AppText(stringResource(if (filtered) R.string.authorization_empty_filtered else R.string.authorization_empty), style = ZysuType.supporting, textAlign = TextAlign.Center, color = CouiTheme.colorScheme.onSurfaceVariant)
            ActionButton(
                variant = ActionVariant.Quiet,
                onClick = if (filtered) onReset else onRefresh,
            ) { AppText(stringResource(if (filtered) R.string.authorization_reset_filters else R.string.refresh)) }
        }
    }
}
