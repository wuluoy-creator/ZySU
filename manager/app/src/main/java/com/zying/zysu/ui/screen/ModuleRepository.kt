package com.zying.zysu.ui.screen

import com.itos.coui.switch.Switch
import com.itos.coui.layout.Divider
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.navigation.ManagerNavigator
import com.zying.zysu.ui.navigation.ManagerRoute
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zying.zysu.R
import com.zying.zysu.data.repository.CompatibilityStatus
import com.zying.zysu.data.repository.InstalledModuleBinding
import com.zying.zysu.data.repository.InstalledModuleState
import com.zying.zysu.data.repository.MmrlRepositoryDirectoryEntry
import com.zying.zysu.data.repository.MmrlRepositoryDirectoryState
import com.zying.zysu.data.repository.RepositoryFormat
import com.zying.zysu.data.repository.RepositoryModule
import com.zying.zysu.data.repository.RepositoryModuleVersion
import com.zying.zysu.data.repository.RepositorySource
import com.zying.zysu.data.repository.displayName
import com.zying.zysu.ui.component.HomeCardIcon
import com.zying.zysu.ui.component.DownloadProgressDialog
import com.zying.zysu.ui.util.download
import com.zying.zysu.ui.util.DownloadHandle
import com.zying.zysu.ui.util.DownloadProgress
import com.zying.zysu.ui.viewmodel.ModuleRepositoryViewModel
import com.zying.zysu.ui.viewmodel.countRepositoryModulesById
import java.text.DateFormat
import java.util.Date

@Composable
private fun RepositoryCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color? = null,
    contentColor: Color? = null,
    shape: Shape? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Panel(modifier = modifier, onClick = onClick, color = containerColor ?: CouiTheme.colorScheme.card,
        contentColor = contentColor ?: CouiTheme.colorScheme.onSurface, shape = shape ?: CouiPageDefaults.shape, content = content)
}

@Composable
private fun RepositoryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    ActionButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        content = content,
    )
}

@Composable
private fun RepositoryOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    ActionButton(
        variant = ActionVariant.Outline,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        content = content,
    )
}

@Composable
private fun RepositoryTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    ActionButton(
        variant = ActionVariant.Quiet,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        content = content,
    )
}

@Composable
private fun RepositoryIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    GlyphButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        content = content,
    )
}

@Composable
private fun RepositoryFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    label: @Composable () -> Unit,
) {
    ChoicePill(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = label,
        fill = ZysuColors.accentWash,
    )
}

@Composable
private fun RepositoryLinearProgress(modifier: Modifier = Modifier) {
    ProgressTrack(modifier = modifier)
}

@Composable
private fun RepositoryLoadingIndicator(modifier: Modifier = Modifier) {
    ActivityIndicator(modifier = modifier)
}

@Composable
private fun RepositoryTopAppBar(
    title: @Composable () -> Unit,
    onBack: () -> Unit,

    actions: @Composable RowScope.() -> Unit = {},
) {
    val navigationIcon: @Composable () -> Unit = {
        RepositoryIconButton(onClick = onBack) {
            Glyph(
                AppGlyph.ArrowBack,
                stringResource(R.string.back),
            )
        }
    }

    PageBar(
        title = title,
        navigationIcon = navigationIcon,
        actions = actions,
    )
}

@Composable
private fun repositoryListPadding(insets: PaddingValues, bottomPadding: Dp = 20.dp): PaddingValues {
    val direction = LocalLayoutDirection.current
    return PaddingValues(
        start = insets.calculateStartPadding(direction) + 20.dp,
        top = insets.calculateTopPadding() + 20.dp,
        end = insets.calculateEndPadding(direction) + 20.dp,
        bottom = insets.calculateBottomPadding() + bottomPadding,
    )
}

@Composable
private fun RepositoryHeaderControls(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.widthIn(max = 840.dp)
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        content = content,
    )
}

@Composable
fun ModuleRepositoryScreen(navigator: ManagerNavigator) {
    ModuleRepositoryPage(navigator)
}

@Composable
internal fun ModuleRepositoryPage(navigator: ManagerNavigator) {
    val viewModel = viewModel<ModuleRepositoryViewModel>()
    val sources by viewModel.sources.collectAsState()
    val catalog by viewModel.catalog.collectAsState()
    val bindings by viewModel.bindings.collectAsState()
    val moduleCounts = remember(catalog) { countRepositoryModulesById(catalog) }
    val modules = remember(catalog, viewModel.search, viewModel.selectedSourceId, viewModel.installedModules) {
        viewModel.visibleModules(catalog)
    }
    LaunchedEffect(Unit) {
        viewModel.refreshInstalledModules()
        if (catalog.isEmpty()) viewModel.refreshAll()
    }

    Page(
        modifier = Modifier,
        topBar = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SearchHeader(
                    title = { PageTitle(stringResource(R.string.module_repositories)) },
                    query = viewModel.search,
                    onQueryChange = { viewModel.search = it },
                    onClose = { viewModel.search = "" },
                    onBackClick = navigator::popBackStack,
                    dropdownContent = {
                        RepositoryIconButton(onClick = viewModel::refreshAll) {
                            Glyph(
                                AppGlyph.Refresh,
                                stringResource(R.string.refresh),
                            )
                        }
                        RepositoryIconButton(onClick = { navigator.navigate(ManagerRoute.RepositorySources) }) {
                            Glyph(
                                AppGlyph.Storage,
                                stringResource(R.string.repository_sources),
                            )
                        }
                    },
                    hint = stringResource(R.string.log_viewer_search),
                )
                RepositoryHeaderControls {
                    if (viewModel.isRefreshing) {
                        RepositoryLinearProgress(Modifier.fillMaxWidth())
                    }
                    SourceFilterRow(
                        sources = sources.filter(RepositorySource::enabled),
                        selectedSourceId = viewModel.selectedSourceId,
                        onSelect = { viewModel.selectedSourceId = it },
                    )
                }
            }
        },
    ) { innerPadding ->
        if (modules.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                if (viewModel.isRefreshing) {
                    RepositoryLoadingIndicator()
                } else {
                    EmptyRepositoryState(onManageSources = {
                        navigator.navigate(ManagerRoute.RepositorySources)
                    })
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = repositoryListPadding(innerPadding),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(modules, key = { "${it.sourceId}:${it.moduleId}" }) { module ->
                    RepositoryModuleCard(
                        module = module,
                        source = sources.firstOrNull { it.id == module.sourceId },
                        duplicateCount = moduleCounts[module.moduleId] ?: 0,
                        installed = viewModel.installedModules[module.moduleId],
                        binding = bindings[module.moduleId],
                        compatibilityStatus = viewModel.compatibility(module).status,
                        onClick = {
                            navigator.navigate(
                                ManagerRoute.RepositoryModule(
                                    sourceId = module.sourceId,
                                    moduleId = module.moduleId,
                                )
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceFilterRow(
    sources: List<RepositorySource>,
    selectedSourceId: String?,
    onSelect: (String?) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RepositoryFilterChip(
            selected = selectedSourceId == null,
            onClick = { onSelect(null) },
            label = { AppText(stringResource(R.string.repository_all_sources)) },
        )
        sources.forEach { source ->
            RepositoryFilterChip(
                selected = selectedSourceId == source.id,
                onClick = { onSelect(source.id) },
                label = { AppText(source.name, maxLines = 1) },
            )
        }
    }
}

@Composable
private fun RepositoryModuleCard(
    module: RepositoryModule,
    source: RepositorySource?,
    duplicateCount: Int,
    installed: InstalledModuleState?,
    binding: InstalledModuleBinding?,
    compatibilityStatus: CompatibilityStatus,
    onClick: () -> Unit,
) {
    val updateAvailable = installed != null &&
        binding?.sourceId == module.sourceId &&
        binding.pinnedVersionCode == null &&
        module.declaredArtifact()?.versionCode?.let { it > installed.versionCode } == true
    RepositoryCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HomeCardIcon(AppGlyph.Inventory2, containerColor = ZysuColors.accentWash)
                Column(Modifier.weight(1f)) {
                    AppText(
                        module.name,
                        style = ZysuType.heading,
                        fontWeight = FontWeight.SemiBold,
                    )
                    AppText(
                        module.moduleId,
                        style = ZysuType.supporting,
                        color = CouiTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (module.description.isNotBlank()) {
                AppText(
                    module.description,
                    style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (installed != null) {
                    RepositoryTag(stringResource(R.string.repository_installed_version, installed.version))
                }
                AppText(
                    module.declaredVersion.ifBlank { module.declaredVersionCode.toString() },
                    style = ZysuType.caption,
                )
                AppText(
                    source?.name ?: stringResource(R.string.repository_removed_source),
                    style = ZysuType.caption,
                    color = CouiTheme.colorScheme.accent,
                )
                if (duplicateCount > 1) {
                    RepositoryTag(stringResource(R.string.repository_source_count, duplicateCount))
                }
                if (updateAvailable) {
                    RepositoryTag(stringResource(R.string.repository_update_available))
                } else if (binding?.pinnedVersionCode != null && binding.sourceId == module.sourceId) {
                    RepositoryTag(stringResource(R.string.repository_pinned))
                }
                if (binding?.sourceId == module.sourceId) {
                    Glyph(
                        AppGlyph.Link,
                        contentDescription = stringResource(R.string.repository_bound_source),
                        tint = CouiTheme.colorScheme.accent,
                        modifier = Modifier.size(18.dp),
                    )
                }
                if (compatibilityStatus == CompatibilityStatus.INCOMPATIBLE) {
                    Glyph(
                        AppGlyph.Warning,
                        contentDescription = stringResource(R.string.repository_incompatible),
                        tint = ZysuColors.danger,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun RepositoryTag(text: String) {
    SurfaceBox(
        color = CouiTheme.colorScheme.container,
        contentColor = CouiTheme.colorScheme.onSurfaceVariant,
        shape = CircleShape,
    ) {
        AppText(
            text,
            style = ZysuType.caption,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun EmptyRepositoryState(onManageSources: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Glyph(
                AppGlyph.Inventory2,
                null,
                Modifier.size(48.dp),
            )
            Spacer(Modifier.height(16.dp))
            AppText(stringResource(R.string.repository_empty), style = ZysuType.heading)
            Spacer(Modifier.height(12.dp))
            RepositoryButton(onClick = onManageSources) {
                AppText(stringResource(R.string.repository_manage_sources))
            }
        }
    }
}

private enum class RepositorySourcesSection {
    SOURCES,
    MMRL,
}

@Composable
fun RepositorySourcesScreen(navigator: ManagerNavigator) {
    val viewModel = viewModel<ModuleRepositoryViewModel>()
    val sources by viewModel.sources.collectAsState()
    val mmrlDirectory by viewModel.mmrlDirectory.collectAsState()
    var section by remember { mutableStateOf(RepositorySourcesSection.SOURCES) }
    var mmrlSearch by remember { mutableStateOf("") }
    var mmrlAddError by remember { mutableStateOf<String?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var deleteSource by remember { mutableStateOf<RepositorySource?>(null) }
    LaunchedEffect(section, mmrlDirectory.entries.isEmpty()) {
        if (section == RepositorySourcesSection.MMRL && mmrlDirectory.entries.isEmpty()) {
            viewModel.refreshMmrlDirectory()
        }
    }

    val sectionRefreshing = if (section == RepositorySourcesSection.SOURCES) {
        viewModel.isRefreshing
    } else {
        viewModel.isRefreshingMmrlDirectory
    }

    Page(
        modifier = Modifier,
        topBar = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                RepositoryTopAppBar(
                    title = { PageTitle(stringResource(R.string.repository_sources)) },
                    onBack = navigator::popBackStack,
                    actions = {
                        RepositoryIconButton(
                            onClick = if (section == RepositorySourcesSection.SOURCES) {
                                viewModel::refreshAll
                            } else {
                                viewModel::refreshMmrlDirectory
                            },
                        ) {
                            Glyph(
                                AppGlyph.Refresh,
                                stringResource(R.string.refresh),
                            )
                        }
                    },
                )
                RepositoryHeaderControls {
                    if (sectionRefreshing) RepositoryLinearProgress(Modifier.fillMaxWidth())
                    RepositorySourcesSectionRow(
                        section = section,
                        onSectionChange = {
                            section = it
                            mmrlAddError = null
                        },
                    )
                    if (section == RepositorySourcesSection.MMRL) {
                        FormField(
                            value = mmrlSearch,
                            onValueChange = { mmrlSearch = it },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            label = { AppText(stringResource(R.string.repository_mmrl_search)) },
                            leadingIcon = { Glyph(
                                AppGlyph.Search,
                                null,
                            ) },
                            singleLine = true,
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (section == RepositorySourcesSection.SOURCES) {
                FloatingAction(onClick = { showAddDialog = true }) {
                    Glyph(
                        AppGlyph.Add,
                        stringResource(R.string.repository_add_source),
                    )
                }
            }
        },
    ) { innerPadding ->
        if (section == RepositorySourcesSection.SOURCES) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = repositoryListPadding(innerPadding, bottomPadding = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(sources, key = RepositorySource::id) { source ->
                    RepositorySourceCard(
                        source = source,
                        moduleCount = viewModel.moduleCount(source.id),
                        onEnabledChange = { viewModel.setSourceEnabled(source.id, it) },
                        onRefresh = { viewModel.refreshSource(source.id) },
                        onMoveUp = { viewModel.moveSource(source.id, -1) },
                        onMoveDown = { viewModel.moveSource(source.id, 1) },
                        onDelete = { deleteSource = source },
                    )
                }
            }
        } else {
            MmrlDirectorySection(
                state = mmrlDirectory,
                search = mmrlSearch,
                isRefreshing = sectionRefreshing,
                isAddingSource = viewModel.isAddingSource,
                addingUrl = viewModel.addingMmrlRepositoryUrl,
                addError = mmrlAddError,
                contentPadding = innerPadding,
                sourceForUrl = viewModel::sourceForUrl,
                onAdd = { entry ->
                    mmrlAddError = null
                    viewModel.addMmrlRepository(entry) { result ->
                        mmrlAddError = result.exceptionOrNull()?.message
                    }
                },
                onRetry = viewModel::refreshMmrlDirectory,
            )
        }
    }

    if (showAddDialog) {
        AddRepositorySourceDialog(
            isAdding = viewModel.isAddingSource,
            onDismiss = { if (!viewModel.isAddingSource) showAddDialog = false },
            onAdd = { name, url, format, result ->
                viewModel.addSource(name, url, format) { addResult ->
                    result(addResult.exceptionOrNull()?.message)
                    if (addResult.isSuccess) showAddDialog = false
                }
            },
        )
    }

    deleteSource?.let { source ->
        ModalPanel(
            onDismissRequest = { deleteSource = null },
            heading = { AppText(stringResource(R.string.repository_remove_source)) },
            body = { AppText(stringResource(R.string.repository_remove_source_confirm, source.name)) },
            primaryActions = {
                RepositoryTextButton(onClick = {
                    viewModel.removeSource(source.id)
                    deleteSource = null
                }) { AppText(stringResource(R.string.delete)) }
            },
            secondaryActions = {
                RepositoryTextButton(onClick = { deleteSource = null }) {
                    AppText(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun RepositorySourcesSectionRow(
    section: RepositorySourcesSection,
    onSectionChange: (RepositorySourcesSection) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RepositoryFilterChip(
            selected = section == RepositorySourcesSection.SOURCES,
            onClick = { onSectionChange(RepositorySourcesSection.SOURCES) },
            label = { AppText(stringResource(R.string.repository_my_sources)) },
        )
        RepositoryFilterChip(
            selected = section == RepositorySourcesSection.MMRL,
            onClick = { onSectionChange(RepositorySourcesSection.MMRL) },
            label = { AppText(stringResource(R.string.repository_mmrl_directory)) },
        )
    }
}

@Composable
private fun MmrlDirectorySection(
    state: MmrlRepositoryDirectoryState,
    search: String,
    isRefreshing: Boolean,
    isAddingSource: Boolean,
    addingUrl: String?,
    addError: String?,
    contentPadding: PaddingValues,
    sourceForUrl: (String) -> RepositorySource?,
    onAdd: (MmrlRepositoryDirectoryEntry) -> Unit,
    onRetry: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val query = search.trim()
    val visibleEntries = remember(state.entries, query) {
        state.entries.filter { entry ->
            query.isEmpty() ||
                entry.name.contains(query, ignoreCase = true) ||
                entry.url.contains(query, ignoreCase = true) ||
                entry.description?.contains(query, ignoreCase = true) == true
        }
    }

    if (state.entries.isEmpty() && isRefreshing) {
        Box(Modifier.fillMaxSize().padding(contentPadding), contentAlignment = Alignment.Center) {
            RepositoryLoadingIndicator()
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = repositoryListPadding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            RepositoryNotice(
                title = stringResource(R.string.repository_mmrl_directory),
                message = pluralStringResource(
                    R.plurals.repository_mmrl_directory_description,
                    state.entries.size,
                    state.entries.size,
                ),
                error = false,
            )
        }
        state.lastSyncAt?.let { syncTime ->
            item {
                AppText(
                    stringResource(
                        R.string.repository_last_sync,
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                            .format(Date(syncTime)),
                    ),
                    style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val error = addError ?: state.lastError
        if (error != null) {
            item {
                RepositoryCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = ZysuColors.dangerWash,
                    contentColor = CouiTheme.colorScheme.onSurface,
                ) {
                    Column(
                        Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AppText(error, style = ZysuType.supporting)
                        if (state.entries.isEmpty()) {
                            RepositoryTextButton(onClick = onRetry) {
                                AppText(stringResource(R.string.repository_retry))
                            }
                        }
                    }
                }
            }
        }
        if (visibleEntries.isEmpty() && state.entries.isNotEmpty()) {
            item {
                AppText(
                    stringResource(R.string.repository_mmrl_no_results),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    style = ZysuType.body,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(visibleEntries, key = MmrlRepositoryDirectoryEntry::url) { entry ->
            MmrlDirectoryRepositoryCard(
                entry = entry,
                addedSource = sourceForUrl(entry.url),
                isAdding = addingUrl == entry.url,
                addEnabled = !isAddingSource,
                onAdd = { onAdd(entry) },
                onOpen = { uriHandler.openUri(entry.url) },
            )
        }
    }
}

@Composable
private fun MmrlDirectoryRepositoryCard(
    entry: MmrlRepositoryDirectoryEntry,
    addedSource: RepositorySource?,
    isAdding: Boolean,
    addEnabled: Boolean,
    onAdd: () -> Unit,
    onOpen: () -> Unit,
) {
    RepositoryCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    AppText(
                        entry.name,
                        style = ZysuType.heading,
                        fontWeight = FontWeight.SemiBold,
                    )
                    entry.modulesCount?.let { count ->
                        AppText(
                            stringResource(R.string.repository_mmrl_module_count, count),
                            style = ZysuType.caption,
                            color = CouiTheme.colorScheme.accent,
                        )
                    }
                }
                RepositoryIconButton(onClick = onOpen) {
                    Glyph(
                        AppGlyph.OpenInNew,
                        stringResource(R.string.repository_homepage),
                    )
                }
            }
            entry.description?.let {
                AppText(
                    it,
                    style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            AppText(
                entry.url,
                style = ZysuType.supporting,
                color = CouiTheme.colorScheme.onSurfaceVariant,
            )
            entry.updatedAt?.let { updatedAt ->
                AppText(
                    stringResource(
                        R.string.repository_mmrl_updated,
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                            .format(Date(updatedAt)),
                    ),
                    style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (addedSource != null) {
                    RepositoryOutlinedButton(onClick = {}, enabled = false) {
                        Glyph(
                            AppGlyph.CheckCircle,
                            null,
                        )
                        Spacer(Modifier.width(8.dp))
                        AppText(
                            if (addedSource.enabled) {
                                stringResource(R.string.repository_mmrl_added)
                            } else {
                                stringResource(R.string.repository_mmrl_added_disabled)
                            }
                        )
                    }
                } else {
                    RepositoryButton(
                        onClick = onAdd,
                        enabled = addEnabled && !isAdding,
                    ) {
                        if (isAdding) {
                            RepositoryLoadingIndicator(Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                        } else {
                            Glyph(
                                AppGlyph.Add,
                                null,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        AppText(stringResource(R.string.repository_add))
                    }
                }
            }
        }
    }
}

@Composable
private fun RepositorySourceCard(
    source: RepositorySource,
    moduleCount: Int,
    onEnabledChange: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
) {
    RepositoryCard(
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    AppText(
                        source.name,
                        style = ZysuType.heading,
                        fontWeight = FontWeight.SemiBold,
                    )
                    AppText(
                        "${source.format.displayName()} · $moduleCount ${stringResource(R.string.module)}",
                        style = ZysuType.caption,
                        color = CouiTheme.colorScheme.accent,
                    )
                }
                Switch(
                    checked = source.enabled,
                    onCheckedChange = onEnabledChange,
                    modifier = Modifier.semantics { contentDescription = source.name },
                )
            }
            AppText(
                source.url,
                style = ZysuType.supporting,
                color = CouiTheme.colorScheme.onSurfaceVariant,
            )
            source.lastSyncAt?.let {
                AppText(
                    stringResource(
                        R.string.repository_last_sync,
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))
                    ),
                    style = ZysuType.supporting,
                )
            }
            source.lastError?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Glyph(
                        AppGlyph.ErrorOutline,
                        null,
                        tint = ZysuColors.danger,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    AppText(
                        it,
                        style = ZysuType.supporting,
                        color = ZysuColors.danger,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                RepositoryIconButton(onClick = onMoveUp) {
                    Glyph(
                        AppGlyph.ArrowUpward,
                        stringResource(R.string.ui_move_source_up, source.name),
                    )
                }
                RepositoryIconButton(onClick = onMoveDown) {
                    Glyph(
                        AppGlyph.ArrowDownward,
                        stringResource(R.string.ui_move_source_down, source.name),
                    )
                }
                RepositoryIconButton(onClick = onRefresh) { Glyph(
                    AppGlyph.Refresh,
                    stringResource(R.string.refresh),
                ) }
                if (!source.builtIn) {
                    RepositoryIconButton(onClick = onDelete) {
                        Glyph(
                            AppGlyph.Delete,
                            stringResource(R.string.delete),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddRepositorySourceDialog(
    isAdding: Boolean,
    onDismiss: () -> Unit,
    onAdd: (String, String, RepositoryFormat, (String?) -> Unit) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var format by remember { mutableStateOf(RepositoryFormat.AUTO) }
    var error by remember { mutableStateOf<String?>(null) }

    ModalPanel(
        onDismissRequest = onDismiss,
        heading = { AppText(stringResource(R.string.repository_add_source)) },
        body = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AppText(
                    stringResource(R.string.repository_unverified_warning),
                    color = ZysuColors.danger,
                    style = ZysuType.supporting,
                )
                FormField(
                    value = name,
                    onValueChange = { name = it },
                    label = { AppText(stringResource(R.string.repository_source_name_optional)) },
                    singleLine = true,
                    enabled = !isAdding,
                    modifier = Modifier.fillMaxWidth(),
                )
                FormField(
                    value = url,
                    onValueChange = { url = it; error = null },
                    label = { AppText(stringResource(R.string.repository_source_url)) },
                    singleLine = true,
                    enabled = !isAdding,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RepositoryFormat.entries.forEach { option ->
                        RepositoryFilterChip(
                            selected = format == option,
                            onClick = { format = option },
                            label = { AppText(option.displayName()) },
                            enabled = !isAdding,
                        )
                    }
                }
                error?.let { AppText(it, color = ZysuColors.danger) }
                if (isAdding) RepositoryLinearProgress(Modifier.fillMaxWidth())
            }
        },
        primaryActions = {
            RepositoryTextButton(
                onClick = { onAdd(name, url, format) { error = it } },
                enabled = url.isNotBlank() && !isAdding,
            ) { AppText(stringResource(R.string.repository_add)) }
        },
        secondaryActions = {
            RepositoryTextButton(onClick = onDismiss, enabled = !isAdding) {
                AppText(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
fun ModuleRepositoryDetailScreen(
    navigator: ManagerNavigator,
    sourceId: String,
    moduleId: String,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val downloadErrorText = stringResource(R.string.module_download_error)
    val viewModel = viewModel<ModuleRepositoryViewModel>()
    val sources by viewModel.sources.collectAsState()
    val catalog by viewModel.catalog.collectAsState()
    val bindings by viewModel.bindings.collectAsState()
    val module = catalog.firstOrNull { it.sourceId == sourceId && it.moduleId == moduleId }
        ?: viewModel.module(sourceId, moduleId)
    val source = sources.firstOrNull { it.id == sourceId }
    val installed = viewModel.installedModules[moduleId]
    val binding = bindings[moduleId]
    val compatibility = module?.let(viewModel::compatibility)
    val missingDependencies = module?.dependencies?.filterNot {
        viewModel.installedModules.containsKey(it)
    }.orEmpty()
    var selectedVersion by remember { mutableStateOf<RepositoryModuleVersion?>(null) }
    var downloadingVersion by remember { mutableStateOf<RepositoryModuleVersion?>(null) }
    var downloadProgress by remember { mutableStateOf(DownloadProgress()) }
    var downloadHandle by remember { mutableStateOf<DownloadHandle?>(null) }
    LaunchedEffect(sourceId, moduleId) {
        viewModel.refreshInstalledModules()
        viewModel.loadModuleDetails(sourceId, moduleId)
    }

    Page(
        modifier = Modifier,
        topBar = {
            RepositoryTopAppBar(
                title = {
                    PageTitle(
                        module?.name ?: moduleId,
                    )
                },
                onBack = navigator::popBackStack,
                )
        },
    ) { innerPadding ->
        if (module == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                AppText(stringResource(R.string.repository_module_missing))
            }
            return@Page
        }
        val moduleCompatibility = checkNotNull(compatibility)
        val alternatives = catalog.filter { it.moduleId == moduleId && it.sourceId != sourceId }
        val currentArtifact = module.declaredArtifact()
        val orderedVersions = buildList {
            if (currentArtifact != null) add(currentArtifact)
            addAll(
                module.versions.withIndex()
                    .filterNot { it.value == currentArtifact }
                    .sortedWith(
                        compareByDescending<IndexedValue<RepositoryModuleVersion>> {
                            it.value.timestamp ?: Long.MIN_VALUE
                        }.thenBy(IndexedValue<RepositoryModuleVersion>::index)
                    )
                    .map(IndexedValue<RepositoryModuleVersion>::value)
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = repositoryListPadding(innerPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                RepositoryCard(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppText(
                            module.name,
                            style = ZysuType.pageTitle,
                            fontWeight = FontWeight.SemiBold,
                        )
                        AppText("ID: ${module.moduleId}", style = ZysuType.supporting)
                        if (module.author.isNotBlank()) AppText(module.author)
                        if (module.description.isNotBlank()) {
                            AppText(module.description, color = CouiTheme.colorScheme.onSurfaceVariant)
                        }
                        Divider()
                        AppText(
                            source?.name ?: stringResource(R.string.repository_removed_source),
                            color = CouiTheme.colorScheme.accent,
                        )
                        installed?.let {
                            AppText(stringResource(R.string.repository_installed_version, it.version))
                        }
                        if (binding != null) {
                            val boundName = sources.firstOrNull { it.id == binding.sourceId }?.name
                                ?: stringResource(R.string.repository_removed_source)
                            AppText(stringResource(R.string.repository_bound_to, boundName))
                            if (binding.sourceId == sourceId) {
                                RepositoryOutlinedButton(onClick = {
                                    viewModel.setPinned(
                                        moduleId,
                                        if (binding.pinnedVersionCode == null) installed?.versionCode else null,
                                    )
                                }) {
                                    Glyph(
                                        if (binding.pinnedVersionCode == null) AppGlyph.Lock else AppGlyph.LockOpen,
                                        null,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    AppText(
                                        if (binding.pinnedVersionCode == null) {
                                            stringResource(R.string.repository_pin_version)
                                        } else {
                                            stringResource(R.string.repository_unpin_version)
                                        }
                                    )
                                }
                            }
                        }
                        val boundSourceExists = binding?.let { bound ->
                            sources.any { it.id == bound.sourceId }
                        } ?: false
                        val canAdoptSource = installed != null &&
                            binding?.sourceId != sourceId &&
                            !boundSourceExists &&
                            module.versions.any { it.versionCode == installed.versionCode }
                        if (canAdoptSource) {
                            RepositoryOutlinedButton(
                                onClick = {
                                    viewModel.bindInstalledModule(sourceId, installed)
                                },
                            ) {
                                Glyph(
                                    AppGlyph.Link,
                                    null,
                                )
                                Spacer(Modifier.width(8.dp))
                                AppText(stringResource(R.string.repository_bind_existing))
                            }
                        }
                    }
                }
            }

            if (moduleCompatibility.status == CompatibilityStatus.INCOMPATIBLE) {
                item {
                    RepositoryNotice(
                        title = stringResource(R.string.repository_incompatible),
                        message = moduleCompatibility.reasons.joinToString("\n"),
                        error = true,
                    )
                }
            }
            if (!module.hasConsistentLatestArtifact) {
                item {
                    RepositoryNotice(
                        title = stringResource(R.string.repository_inconsistent_index),
                        message = stringResource(
                            R.string.repository_inconsistent_index_description,
                            module.declaredVersion,
                            module.declaredVersionCode,
                        ),
                        error = true,
                    )
                }
            }
            if (missingDependencies.isNotEmpty()) {
                item {
                    RepositoryNotice(
                        title = stringResource(R.string.repository_missing_dependencies),
                        message = missingDependencies.joinToString(", "),
                        error = true,
                    )
                }
            }
            if (module.dependencies.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppText(stringResource(R.string.repository_dependencies), style = ZysuType.heading)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            module.dependencies.forEach { RepositoryTag(it) }
                        }
                    }
                }
            }
            if (alternatives.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppText(stringResource(R.string.repository_other_sources), style = ZysuType.heading)
                        alternatives.forEach { alternative ->
                            RepositoryOutlinedButton(
                                onClick = {
                                    navigator.navigate(
                                        ManagerRoute.RepositoryModule(
                                            alternative.sourceId,
                                            alternative.moduleId,
                                        )
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    AppText(
                                        sources.firstOrNull { it.id == alternative.sourceId }?.name
                                            ?: stringResource(R.string.repository_removed_source),
                                    )
                                    AppText(alternative.declaredVersion, style = ZysuType.supporting)
                                }
                            }
                        }
                    }
                }
            }
            if (listOf(module.homepage, module.support, module.sourceUrl, module.readme).any { !it.isNullOrBlank() }) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        module.homepage?.let { RepositoryLinkButton(stringResource(R.string.repository_homepage), it, uriHandler::openUri) }
                        module.sourceUrl?.let { RepositoryLinkButton(stringResource(R.string.repository_source_code), it, uriHandler::openUri) }
                        module.support?.let { RepositoryLinkButton(stringResource(R.string.repository_support), it, uriHandler::openUri) }
                        module.readme?.let { RepositoryLinkButton("README", it, uriHandler::openUri) }
                    }
                }
            }
            item {
                AppText(stringResource(R.string.repository_versions), style = ZysuType.pageTitle)
            }
            items(orderedVersions, key = { "${it.versionCode}:${it.downloadUrl}" }) { version ->
                VersionCard(
                    version = version,
                    isDeclared = version.versionCode == module.declaredVersionCode &&
                        version.version == module.declaredVersion,
                    isInstalled = installed?.versionCode == version.versionCode,
                    onInstall = { selectedVersion = version },
                )
            }
        }
    }

    selectedVersion?.let { version ->
        val switchingSource = binding != null && binding.sourceId != sourceId
        ModalPanel(
            onDismissRequest = { selectedVersion = null },
            heading = { AppText(stringResource(R.string.module_install)) },
            leading = { Glyph(
                AppGlyph.Warning,
                null,
            ) },
            body = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppText(stringResource(R.string.repository_install_version_confirm, version.version, version.versionCode))
                    if (source?.builtIn != true) {
                        AppText(
                            stringResource(R.string.repository_unverified_warning),
                            color = ZysuColors.danger,
                        )
                    }
                    if (switchingSource) {
                        AppText(stringResource(R.string.repository_switch_source_warning))
                    }
                    if (missingDependencies.isNotEmpty()) {
                        AppText(
                            "${stringResource(R.string.repository_missing_dependencies)}: ${missingDependencies.joinToString()}",
                            color = ZysuColors.danger,
                        )
                    }
                    if (compatibility?.status == CompatibilityStatus.INCOMPATIBLE) {
                        AppText(
                            compatibility.reasons.joinToString("\n"),
                            color = ZysuColors.danger,
                        )
                    }
                }
            },
            primaryActions = {
                RepositoryTextButton(onClick = {
                    val safeName = "${moduleId}_${version.versionCode}.zip"
                        .replace(Regex("[^A-Za-z0-9._-]"), "_")
                    selectedVersion = null
                    downloadingVersion = version
                    downloadProgress = DownloadProgress()
                    downloadHandle = download(
                        context = context,
                        url = version.downloadUrl,
                        fileName = safeName,
                        description = module?.name ?: moduleId,
                        onDownloaded = { uri ->
                            downloadingVersion = null
                            downloadHandle = null
                            navigator.navigate(
                                ManagerRoute.Flash(
                                    FlashIt.FlashModule(
                                        uri = uri,
                                        repositorySourceId = sourceId,
                                        repositoryModuleId = moduleId,
                                        repositoryVersionCode = version.versionCode,
                                        repositoryVersionName = version.version,
                                    )
                                )
                            )
                        },
                        onProgress = { progress -> downloadProgress = progress },
                        onError = { error ->
                            downloadingVersion = null
                            downloadHandle = null
                            Toast.makeText(
                                context,
                                "$downloadErrorText: $error",
                                Toast.LENGTH_LONG,
                            ).show()
                        },
                    )
                }) { AppText(stringResource(R.string.install)) }
            },
            secondaryActions = {
                RepositoryTextButton(onClick = { selectedVersion = null }) {
                    AppText(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    downloadingVersion?.let { version ->
        DownloadProgressDialog(
            title = stringResource(R.string.module_downloading, module?.name ?: moduleId),
            message = stringResource(
                R.string.repository_install_version_confirm,
                version.version,
                version.versionCode,
            ),
            progress = downloadProgress,
            onCancel = {
                downloadHandle?.cancel()
                downloadHandle = null
                downloadingVersion = null
            },
        )
    }
}

@Composable
private fun RepositoryNotice(title: String, message: String, error: Boolean) {
    RepositoryCard(
        containerColor = if (error) ZysuColors.dangerWash
        else ZysuColors.accentWash,
        contentColor = if (error) CouiTheme.colorScheme.onSurface
        else CouiTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Glyph(
                if (error) AppGlyph.Warning else AppGlyph.CheckCircle,
                null,
            )
            Spacer(Modifier.width(12.dp))
            Column {
                AppText(
                    title,
                    fontWeight = FontWeight.Normal,
                )
                AppText(message, style = ZysuType.supporting)
            }
        }
    }
}

@Composable
private fun RepositoryLinkButton(label: String, url: String, open: (String) -> Unit) {
    RepositoryOutlinedButton(onClick = { open(url) }) {
        Glyph(
            AppGlyph.Source,
            null,
        )
        Spacer(Modifier.width(6.dp))
        AppText(label)
    }
}

@Composable
private fun VersionCard(
    version: RepositoryModuleVersion,
    isDeclared: Boolean,
    isInstalled: Boolean,
    onInstall: () -> Unit,
) {
    val context = LocalContext.current
    RepositoryCard(
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AppText(
                        version.version.ifBlank { version.versionCode.toString() },
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (isDeclared) RepositoryTag(stringResource(R.string.repository_current_release))
                    if (isInstalled) RepositoryTag(stringResource(R.string.repository_installed))
                }
                AppText("versionCode ${version.versionCode}", style = ZysuType.supporting)
                version.assetName?.takeIf { it.isNotBlank() }?.let {
                    AppText(
                        it,
                        style = ZysuType.supporting,
                        color = CouiTheme.colorScheme.onSurfaceVariant,
                    )
                }
                version.size?.let {
                    AppText(Formatter.formatFileSize(context, it), style = ZysuType.supporting)
                }
            }
            RepositoryButton(onClick = onInstall, modifier = Modifier.align(Alignment.End)) {
                AppText(
                    if (isInstalled) stringResource(R.string.repository_reinstall)
                    else stringResource(R.string.install)
                )
            }
        }
    }
}