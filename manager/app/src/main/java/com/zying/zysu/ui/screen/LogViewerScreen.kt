package com.zying.zysu.ui.screen

import com.itos.coui.layout.Divider
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.navigation.ManagerNavigator
import android.content.Context
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zying.zysu.R
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.util.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.os.Process.myUid
import androidx.core.content.edit

private val SPACING_SMALL = 4.dp
private val SPACING_MEDIUM = 8.dp
private val SPACING_LARGE = 16.dp

private const val PAGE_SIZE = 10000
private const val MAX_TOTAL_LOGS = 100000

private const val DEFAULT_LOG_PATH = ""

data class LogEntry(
    val timestamp: String,
    val type: LogType,
    val uid: String,
    val comm: String,
    val details: String,
    val pid: String,
    val rawLine: String,
    val isViewerSelfNoise: Boolean = false,
    val isCurrentManagerCommand: Boolean = false,
)

data class LogPageInfo(
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val totalLogs: Int = 0,
    val hasMore: Boolean = false,
    val currentFileName: String = ""
)

enum class LogType(val displayName: String, val color: Color) {
    ROOT_EXECVE("ROOT_EXECVE", Color(0xFF3F51B5)),
    SUCOMPAT("SUCOMPAT", Color(0xFF009688)),
    IOCTL_GRANT_ROOT("IOCTL_GRANT_ROOT", Color(0xFF8BC34A)),
    DAEMON_EVENT("DAEMON_EVENT", Color(0xFF795548)),
    DROPPED("DROPPED", Color(0xFFE53935)),
    UNKNOWN("UNKNOWN", Color(0xFF757575))
}

enum class LogExclType(val displayName: String, val color: Color) {
    CURRENT_APP("Current app", Color(0xFF9E9E9E)),
    LOG_VIEWER_SELF_REFRESH("Log viewer self-refresh", Color(0xFF607D8B)),
}

private fun saveExcludedSubTypes(context: Context, types: Set<LogExclType>) {
    val prefs = context.getSharedPreferences("sulog", Context.MODE_PRIVATE)
    val nameSet = types.map { it.name }.toSet()
    prefs.edit {
        putStringSet("excluded_subtypes", nameSet)
        putInt("excluded_subtypes_version", 1)
    }
}

private fun loadExcludedSubTypes(context: Context): Set<LogExclType> {
    val prefs = context.getSharedPreferences("sulog", Context.MODE_PRIVATE)
    val nameSet = prefs.getStringSet("excluded_subtypes", emptySet()) ?: emptySet()
    val loaded = nameSet.mapNotNull { name ->
        LogExclType.entries.firstOrNull { it.name == name }
    }.toSet()
    val prefsVersion = prefs.getInt("excluded_subtypes_version", 0)
    return if (prefsVersion < 1) {
        loaded + LogExclType.LOG_VIEWER_SELF_REFRESH
    } else {
        loaded
    }
}

@Composable
fun LogViewerScreen(navigator: ManagerNavigator) {
    LogViewerPage(navigator)
}

@Composable
internal fun LogViewerPage(
    navigator: ManagerNavigator,
    showBack: Boolean = true,
    sectionNavigation: @Composable () -> Unit = {},
) {
    val snackBarHost = LocalSnackbarHost.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var logEntries by remember { mutableStateOf<List<LogEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var filterType by rememberSaveable { mutableStateOf<LogType?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var pageInfo by remember { mutableStateOf(LogPageInfo()) }
    var lastLogFileHash by remember { mutableStateOf("") }
    var currentLogPath by remember { mutableStateOf(DEFAULT_LOG_PATH) }
    var activeLogPath by remember { mutableStateOf(DEFAULT_LOG_PATH) }
    var logSources by remember { mutableStateOf<List<SulogLogSource>>(emptyList()) }
    val currentUid = remember { myUid().toString() }

    val initialExcluded = remember {
        loadExcludedSubTypes(context)
    }

    var excludedSubTypes by rememberSaveable { mutableStateOf(initialExcluded) }

    LaunchedEffect(excludedSubTypes) {
        saveExcludedSubTypes(context, excludedSubTypes)
    }

    val filteredEntries = remember(
        logEntries, filterType, searchQuery, excludedSubTypes
    ) {
        logEntries.filter { entry ->
            val matchesSearch = searchQuery.isEmpty() ||
                    entry.comm.contains(searchQuery, ignoreCase = true) ||
                    entry.details.contains(searchQuery, ignoreCase = true) ||
                    entry.uid.contains(searchQuery, ignoreCase = true) ||
                    entry.rawLine.contains(searchQuery, ignoreCase = true)

            // 排除本应用
            if (
                LogExclType.CURRENT_APP in excludedSubTypes &&
                (entry.uid == currentUid || entry.isCurrentManagerCommand)
            ) {
                return@filter false
            }

            if (LogExclType.LOG_VIEWER_SELF_REFRESH in excludedSubTypes && entry.isViewerSelfNoise) {
                return@filter false
            }

            // 普通类型筛选
            val matchesFilter = filterType == null || entry.type == filterType
            matchesFilter && matchesSearch
        }
    }
    val currentCleanAction = remember(currentLogPath, activeLogPath) {
        if (currentLogPath.isBlank()) {
            SulogLogSourceCleanAction.Clear
        } else {
            resolveSulogSourceCleanAction(currentLogPath, activeLogPath)
        }
    }
    val currentManageTitle = stringResource(
        if (currentCleanAction == SulogLogSourceCleanAction.Clear) {
            R.string.log_viewer_clear_logs
        } else {
            R.string.log_viewer_delete_log
        }
    )
    val currentManageConfirmMessage = stringResource(
        if (currentCleanAction == SulogLogSourceCleanAction.Clear) {
            R.string.log_viewer_clear_logs_confirm
        } else {
            R.string.log_viewer_delete_log_confirm
        }
    )
    val currentManageSuccessMessage = stringResource(
        if (currentCleanAction == SulogLogSourceCleanAction.Clear) {
            R.string.log_viewer_logs_cleared
        } else {
            R.string.log_viewer_log_deleted
        }
    )

    val loadingDialog = rememberLoadingDialog()
    val confirmDialog = rememberConfirmDialog()

    val loadPage: (Int, Boolean) -> Unit = { page, forceRefresh ->
        scope.launch {
            if (isLoading) return@launch

            isLoading = true
            try {
                loadLogsWithPagination(
                    page,
                    forceRefresh,
                    lastLogFileHash,
                    currentLogPath,
                    activeLogPath
                ) { entries, newPageInfo, newHash, newPath, newSources, newActivePath ->
                    logEntries = if (page == 0 || forceRefresh) {
                        entries
                    } else {
                        logEntries + entries
                    }
                    pageInfo = newPageInfo
                    lastLogFileHash = newHash
                    currentLogPath = newPath
                    logSources = newSources
                    activeLogPath = newActivePath
                }
            } finally {
                isLoading = false
            }
        }
    }

    val onManualRefresh: () -> Unit = {
        loadPage(0, true)
    }

    val loadNextPage: () -> Unit = {
        if (pageInfo.hasMore && !isLoading) {
            loadPage(pageInfo.currentPage + 1, false)
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000)
            if (!isLoading) {
                scope.launch {
                    val hasNewLogs = checkForNewLogs(lastLogFileHash, currentLogPath, activeLogPath)
                    if (hasNewLogs) {
                        loadPage(0, true)
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        loadPage(0, true)
    }

    Page(
        topBar = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                LogViewerTopBar(
                    onBackClick = if (showBack) ({ navigator.popBackStack() }) else null,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    onRefresh = onManualRefresh,
                    canManageLogs = currentLogPath.isNotBlank(),
                    manageLogsTitle = currentManageTitle,
                    onClearLogs = {
                        scope.launch {
                            if (currentLogPath.isBlank()) return@launch
                            val result = confirmDialog.awaitConfirm(
                                title = currentManageTitle,
                                content = currentManageConfirmMessage
                            )
                            if (result == ConfirmResult.Confirmed) {
                                loadingDialog.withLoading {
                                    when (currentCleanAction) {
                                        SulogLogSourceCleanAction.Clear -> clearLogs(currentLogPath)
                                        SulogLogSourceCleanAction.Delete -> deleteLogs(currentLogPath)
                                    }
                                    loadPage(0, true)
                                }
                                snackBarHost.showSnackbar(currentManageSuccessMessage)
                            }
                        }
                    }
                )
                sectionNavigation()
                LogControlPanel(
                    filterType = filterType,
                    onFilterTypeSelected = { filterType = it },
                    logCount = filteredEntries.size,
                    totalCount = logEntries.size,
                    pageInfo = pageInfo,
                    logSources = logSources,
                    currentLogPath = currentLogPath,
                    onLogSourceSelected = { path ->
                        currentLogPath = path
                        loadPage(0, true)
                    },
                    excludedSubTypes = excludedSubTypes,
                    onExcludeToggle = { excl ->
                        excludedSubTypes = if (excl in excludedSubTypes)
                            excludedSubTypes - excl
                        else
                            excludedSubTypes + excl
                    },
                    modifier = Modifier.widthIn(max = 840.dp)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                )
            }
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()

        ) {
            if (filteredEntries.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(paddingValues),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isLoading && logEntries.isEmpty()) {
                        ActivityIndicator()
                    } else {
                        EmptyLogState(
                            hasLogs = logEntries.isNotEmpty(),
                            onRefresh = onManualRefresh,
                        )
                    }
                }
            } else {
                LogList(
                    entries = filteredEntries,
                    pageInfo = pageInfo,
                    isLoading = isLoading,
                    onLoadMore = loadNextPage,
                    pagePadding = paddingValues,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun LogControlPanel(
    filterType: LogType?,
    onFilterTypeSelected: (LogType?) -> Unit,
    logCount: Int,
    totalCount: Int,
    pageInfo: LogPageInfo,
    logSources: List<SulogLogSource>,
    currentLogPath: String,
    onLogSourceSelected: (String) -> Unit,
    excludedSubTypes: Set<LogExclType>,
    onExcludeToggle: (LogExclType) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }
    var controlsExpanded by rememberSaveable { mutableStateOf(false) }
    val selectedSource = remember(logSources, currentLogPath) {
        resolveSelectedSulogSource(logSources, currentLogPath, currentLogPath)
    }
    val activeFilterCount = (if (filterType != null) 1 else 0) + excludedSubTypes.size
    val excludedLabels = excludedSubTypes.map { excl ->
        when (excl) {
            LogExclType.CURRENT_APP -> stringResource(R.string.log_viewer_exclude_current_app)
            LogExclType.LOG_VIEWER_SELF_REFRESH -> stringResource(R.string.log_viewer_exclude_viewer_refresh)
        }
    }
    val selectedSourceLabel = selectedSource.displayName.ifBlank {
        stringResource(R.string.log_viewer_no_logs)
    }
    val summaryParts = buildList {
        add(stringResource(R.string.log_viewer_showing_entries, logCount, totalCount))
        if (pageInfo.totalPages > 0) {
            add(
                stringResource(
                    R.string.log_viewer_page_info_compact,
                    pageInfo.currentPage + 1,
                    pageInfo.totalPages
                )
            )
        }
        if (logSources.isNotEmpty()) {
            add(stringResource(R.string.log_viewer_file_count, logSources.size))
        }
        if (activeFilterCount > 0) {
            add(stringResource(R.string.log_viewer_filters_with_count, activeFilterCount))
        }
    }

    Panel(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = SPACING_LARGE, vertical = SPACING_MEDIUM),
    ) {
        Column(
            modifier = Modifier.padding(SPACING_LARGE),
            verticalArrangement = Arrangement.spacedBy(SPACING_MEDIUM)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(SPACING_MEDIUM)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { controlsExpanded = !controlsExpanded },
                    verticalArrangement = Arrangement.spacedBy(SPACING_SMALL)
                ) {
                    AppText(
                        text = selectedSourceLabel,
                        style = ZysuType.heading,
                        color = CouiTheme.colorScheme.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    AppText(
                        text = summaryParts.joinToString(" · "),
                        style = ZysuType.supporting,
                        color = CouiTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(SPACING_SMALL),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlyphButton(onClick = { showFilterSheet = true }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Glyph(AppGlyph.Tune, stringResource(R.string.log_viewer_filters))
                            if (activeFilterCount > 0) {
                                AppText(activeFilterCount.toString(), style = ZysuType.caption)
                            }
                        }
                    }

                    GlyphButton(onClick = { controlsExpanded = !controlsExpanded }) {
                        Glyph(
                            imageVector = if (controlsExpanded) {
                                AppGlyph.ExpandLess
                            } else {
                                AppGlyph.ExpandMore
                            },
                            contentDescription = stringResource(
                                if (controlsExpanded) {
                                    R.string.collapse_menu
                                } else {
                                    R.string.expand_menu
                                }
                            ),
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = controlsExpanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(SPACING_MEDIUM)
                ) {
                    ChoiceField(
                        title = stringResource(R.string.log_viewer_select_file),
                        options = logSources.mapIndexed { index, source ->
                            source.path to if (index == 0) "${source.displayName} (${stringResource(R.string.log_viewer_latest_file)})"
                                else source.displayName
                        },
                        currentLabel = selectedSourceLabel,
                        selected = logSources.firstOrNull { it.displayName == selectedSourceLabel }?.path,
                        onSelect = onLogSourceSelected,
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(SPACING_MEDIUM),
                        verticalArrangement = Arrangement.spacedBy(SPACING_SMALL)
                    ) {
                        ChoicePill(
                            selected = false,
                            onClick = { showFilterSheet = true },
                            label = {
                                AppText(
                                    stringResource(
                                        R.string.log_viewer_filter_summary,
                                        filterType?.displayName
                                            ?: stringResource(R.string.log_viewer_all_types)
                                    )
                                )
                            },
                            leadingIcon = {
                                Glyph(
                                    imageVector = AppGlyph.FilterList,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                        )

                        if (excludedLabels.isNotEmpty()) {
                            ChoicePill(
                                selected = false,
                                onClick = { showFilterSheet = true },
                                label = {
                                    AppText(
                                        stringResource(
                                            R.string.log_viewer_exclude_summary,
                                            excludedLabels.joinToString()
                                        )
                                    )
                                },
                                leadingIcon = {
                                    Glyph(
                                        imageVector = AppGlyph.Block,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                            )
                        }

                        ChoicePill(
                            selected = false,
                            onClick = {},
                            label = {
                                AppText(stringResource(R.string.log_viewer_showing_entries, logCount, totalCount))
                            },
                        )

                        if (pageInfo.totalPages > 0) {
                            ChoicePill(
                                selected = false,
                                onClick = {},
                                label = {
                                    AppText(
                                        stringResource(
                                            R.string.log_viewer_page_info_compact,
                                            pageInfo.currentPage + 1,
                                            pageInfo.totalPages
                                        )
                                    )
                                },
                            )
                        }

                        if (logSources.isNotEmpty()) {
                            ChoicePill(
                                selected = false,
                                onClick = {},
                                label = {
                                    AppText(stringResource(R.string.log_viewer_file_count, logSources.size))
                                },
                            )
                        }
                    }
                }
            }

            if (pageInfo.totalLogs >= MAX_TOTAL_LOGS) {
                AppText(
                    text = stringResource(R.string.log_viewer_too_many_logs, MAX_TOTAL_LOGS),
                    style = ZysuType.supporting,
                    color = ZysuColors.danger
                )
            }
        }
    }

    if (showFilterSheet) {
        LogFilterBottomSheet(
            filterType = filterType,
            onFilterTypeSelected = onFilterTypeSelected,
            excludedSubTypes = excludedSubTypes,
            onExcludeToggle = onExcludeToggle,
            onDismiss = { showFilterSheet = false }
        )
    }
}

@Composable
private fun LogFilterBottomSheet(
    filterType: LogType?,
    onFilterTypeSelected: (LogType?) -> Unit,
    excludedSubTypes: Set<LogExclType>,
    onExcludeToggle: (LogExclType) -> Unit,
    onDismiss: () -> Unit
) {
    AppSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.clickHapticFeedback(),
        surface = CouiTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SPACING_LARGE),
            verticalArrangement = Arrangement.spacedBy(SPACING_MEDIUM)
        ) {
            AppText(
                text = stringResource(R.string.log_viewer_filter_options),
                style = ZysuType.heading,
                color = CouiTheme.colorScheme.accent
            )

            AppText(
                text = stringResource(R.string.log_viewer_filter_type),
                style = ZysuType.heading,
                color = CouiTheme.colorScheme.accent
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(SPACING_MEDIUM),
                verticalArrangement = Arrangement.spacedBy(SPACING_MEDIUM)
            ) {
                ChoicePill(
                    onClick = { onFilterTypeSelected(null) },
                    label = { AppText(stringResource(R.string.log_viewer_all_types)) },
                    selected = filterType == null,
                )
                LogType.entries.forEach { type ->
                    ChoicePill(
                        onClick = { onFilterTypeSelected(if (filterType == type) null else type) },
                        label = { AppText(type.displayName) },
                        selected = filterType == type,
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(type.color, CircleShape)
                            )
                        },
                    )
                }
            }

            AppText(
                text = stringResource(R.string.log_viewer_exclude_subtypes),
                style = ZysuType.heading,
                color = CouiTheme.colorScheme.accent
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(SPACING_MEDIUM),
                verticalArrangement = Arrangement.spacedBy(SPACING_MEDIUM)
            ) {
                LogExclType.entries.forEach { excl ->
                    val label = when (excl) {
                        LogExclType.CURRENT_APP -> stringResource(R.string.log_viewer_exclude_current_app)
                        LogExclType.LOG_VIEWER_SELF_REFRESH -> stringResource(R.string.log_viewer_exclude_viewer_refresh)
                    }

                    ChoicePill(
                        onClick = { onExcludeToggle(excl) },
                        label = { AppText(label) },
                        selected = excl in excludedSubTypes,
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(excl.color, CircleShape)
                            )
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(SPACING_LARGE))
        }
    }
}

@Composable
private fun LogList(
    entries: List<LogEntry>,
    pageInfo: LogPageInfo,
    isLoading: Boolean,
    onLoadMore: () -> Unit,
    pagePadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val layoutDirection = LocalLayoutDirection.current

    LazyColumn(
        state = listState,
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(
            start = pagePadding.calculateStartPadding(layoutDirection) + SPACING_LARGE,
            top = pagePadding.calculateTopPadding() + SPACING_MEDIUM,
            end = pagePadding.calculateEndPadding(layoutDirection) + SPACING_LARGE,
            bottom = pagePadding.calculateBottomPadding() + SPACING_MEDIUM,
        ),
    ) {
        items(entries) { entry ->
            LogEntryCard(entry = entry)
        }

        if (pageInfo.hasMore) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(SPACING_LARGE),
                    contentAlignment = Alignment.Center
                ) {
                    if (isLoading) {
                        ActivityIndicator(modifier = Modifier.size(24.dp))
                    } else {
                        ActionButton(
                            onClick = onLoadMore,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Glyph(
                                imageVector = AppGlyph.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(SPACING_MEDIUM))
                            AppText(stringResource(R.string.log_viewer_load_more))
                        }
                    }
                }
            }
        } else if (entries.isNotEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(SPACING_LARGE),
                    contentAlignment = Alignment.Center
                ) {
                    AppText(
                        text = stringResource(R.string.log_viewer_all_logs_loaded),
                        style = ZysuType.supporting,
                        color = CouiTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun LogEntryCard(entry: LogEntry) {
    var expanded by remember { mutableStateOf(false) }
    val expandLabel = stringResource(if (expanded) R.string.collapse_menu else R.string.expand_menu)

    Panel(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CouiPageDefaults.shape)
            .semantics { stateDescription = expandLabel }
            .clickable(role = Role.Button, onClickLabel = expandLabel) { expanded = !expanded },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = SPACING_LARGE, vertical = 12.dp)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(SPACING_SMALL)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SPACING_MEDIUM)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .background(entry.type.color, CircleShape)
                    )
                    AppText(
                        text = entry.type.displayName,
                        style = ZysuType.caption,
                        fontWeight = FontWeight.Bold
                    )
                }
                AppText(
                    text = entry.timestamp,
                    style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(SPACING_SMALL))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(SPACING_SMALL)
            ) {
                AppText(
                    text = "UID: ${entry.uid}",
                    style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant
                )
                AppText(
                    text = "PID: ${entry.pid}",
                    style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant
                )
            }

            AppText(
                text = entry.comm,
                style = ZysuType.supporting,
                fontWeight = FontWeight.Medium,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis
            )

            if (entry.details.isNotEmpty()) {
                Spacer(modifier = Modifier.height(SPACING_SMALL))
                AppText(
                    text = entry.details,
                    style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (expanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (expanded) {
                Column {
                    Spacer(modifier = Modifier.height(SPACING_MEDIUM))
                    Divider(color = CouiTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(SPACING_MEDIUM))
                    AppText(
                        text = stringResource(R.string.log_viewer_raw_log),
                        style = ZysuType.caption,
                        color = CouiTheme.colorScheme.accent
                    )
                    Spacer(modifier = Modifier.height(SPACING_SMALL))
                    AppText(
                        text = entry.rawLine,
                        style = ZysuType.supporting,
                        fontFamily = FontFamily.Monospace,
                        color = CouiTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyLogState(
    hasLogs: Boolean,
    onRefresh: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SPACING_LARGE)
        ) {
            Glyph(
                imageVector = if (hasLogs) AppGlyph.FilterList else AppGlyph.Description,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = CouiTheme.colorScheme.onSurfaceVariant,
            )
            AppText(
                text = stringResource(
                    if (hasLogs) R.string.log_viewer_no_matching_logs
                    else R.string.log_viewer_no_logs
                ),
                style = ZysuType.heading,
                color = CouiTheme.colorScheme.onSurfaceVariant
            )
            ActionButton(onClick = onRefresh) {
                Glyph(
                    imageVector = AppGlyph.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(SPACING_MEDIUM))
                AppText(stringResource(R.string.log_viewer_refresh))
            }
        }
    }
}

@Composable
private fun LogViewerTopBar(

    onBackClick: (() -> Unit)?,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    canManageLogs: Boolean,
    manageLogsTitle: String,
    onClearLogs: () -> Unit,
) {
    SearchHeader(
        title = { PageTitle(stringResource(if (onBackClick == null) R.string.nav_authorization else R.string.log_viewer_title)) },
        query = searchQuery,
        onQueryChange = onSearchQueryChange,
        onClose = { onSearchQueryChange("") },
        hint = stringResource(R.string.log_viewer_search_placeholder),
        onBackClick = onBackClick,
        dropdownContent = {
            GlyphButton(onClick = onRefresh) {
                Glyph(
                    AppGlyph.Refresh,
                    stringResource(R.string.log_viewer_refresh),
                )
            }
            GlyphButton(
                onClick = onClearLogs,
                enabled = canManageLogs,
            ) {
                Glyph(
                    AppGlyph.DeleteSweep,
                    manageLogsTitle,
                )
            }
        },
    )
}

private suspend fun checkForNewLogs(
    lastHash: String,
    preferredPath: String,
    previousActivePath: String,
): Boolean {
    return withContext(Dispatchers.IO) {
        try {
            withRootShell { shell ->
                val sources = listSulogSources(shell)
                val activePath = readActiveSulogPath(shell)
                val source = resolveSelectedSulogSource(sources, preferredPath, activePath, previousActivePath)
                val currentHash = buildVisibleSulogSourceSignature(shell, sources, source, activePath)

                currentHash != lastHash
            }
        } catch (_: Exception) {
            false
        }
    }
}

private suspend fun loadLogsWithPagination(
    page: Int,
    forceRefresh: Boolean,
    lastHash: String,
    preferredPath: String,
    previousActivePath: String,
    onLoaded: (List<LogEntry>, LogPageInfo, String, String, List<SulogLogSource>, String) -> Unit
) {
    withContext(Dispatchers.IO) {
        try {
            withRootShell { shell ->
                val sources = listSulogSources(shell)
                val activePath = readActiveSulogPath(shell)
                val source = resolveSelectedSulogSource(sources, preferredPath, activePath, previousActivePath)
                val currentHash = buildVisibleSulogSourceSignature(shell, sources, source, activePath)
                val statPart = readSulogSourceStat(shell, source.path)

                if (source.path.isBlank() || statPart == "0 0") {
                    withContext(Dispatchers.Main) {
                        onLoaded(emptyList(), LogPageInfo(), currentHash, DEFAULT_LOG_PATH, sources, activePath)
                    }
                    return@withContext
                }

                val quotedPath = shellArg(source.path)

                if (page == 0 && !forceRefresh && currentHash == lastHash && statPart != "0 0") {
                    withContext(Dispatchers.Main) {
                        onLoaded(
                            emptyList(),
                            LogPageInfo(currentFileName = source.name),
                            currentHash,
                            source.path,
                            sources,
                            activePath
                        )
                    }
                    return@withContext
                }

                val totalLinesResult = runCmd(shell, "wc -l < $quotedPath 2>/dev/null || echo '0'")
                val totalLines = totalLinesResult.trim().toIntOrNull() ?: 0

                if (totalLines == 0) {
                    withContext(Dispatchers.Main) {
                        onLoaded(
                            emptyList(),
                            LogPageInfo(currentFileName = source.name),
                            currentHash,
                            source.path,
                            sources,
                            activePath
                        )
                    }
                    return@withContext
                }

                val effectiveTotal = minOf(totalLines, MAX_TOTAL_LOGS)
                val totalPages = (effectiveTotal + PAGE_SIZE - 1) / PAGE_SIZE
                val retainedStartLine = totalLines - effectiveTotal + 1

                val endOffsetExclusive = effectiveTotal - page * PAGE_SIZE
                val startOffsetInclusive = maxOf(0, endOffsetExclusive - PAGE_SIZE)
                val startLine = retainedStartLine + startOffsetInclusive
                val endLine = retainedStartLine + endOffsetExclusive - 1

                if (startLine > endLine || startLine > totalLines) {
                    withContext(Dispatchers.Main) {
                        onLoaded(
                            emptyList(),
                            LogPageInfo(
                                currentPage = page,
                                totalPages = totalPages,
                                totalLogs = effectiveTotal,
                                hasMore = false,
                                currentFileName = source.name
                            ),
                            currentHash,
                            source.path,
                            sources,
                            activePath
                        )
                    }
                    return@withContext
                }

                val result = runCmd(shell, "sed -n '${startLine},${endLine}p' $quotedPath 2>/dev/null || echo ''")
                val entries = parseLogEntries(
                    logContent = result,
                    useCurrentClockFallback = source.path == activePath
                )

                val hasMore = page < totalPages - 1
                val pageInfo = LogPageInfo(
                    currentPage = page,
                    totalPages = totalPages,
                    totalLogs = effectiveTotal,
                    hasMore = hasMore,
                    currentFileName = source.name
                )

                withContext(Dispatchers.Main) {
                    onLoaded(entries, pageInfo, currentHash, source.path, sources, activePath)
                }
            }
        } catch (_: Exception) {
            withContext(Dispatchers.Main) {
                onLoaded(emptyList(), LogPageInfo(), lastHash, DEFAULT_LOG_PATH, emptyList(), DEFAULT_LOG_PATH)
            }
        }
    }
}

private suspend fun clearLogs(path: String) {
    withContext(Dispatchers.IO) {
        try {
            if (path.isBlank()) return@withContext
            withRootShell { runCmd(it, ": > ${shellArg(path)}") }
        } catch (_: Exception) {
        }
    }
}

private suspend fun deleteLogs(path: String) {
    withContext(Dispatchers.IO) {
        try {
            if (path.isBlank()) return@withContext
            withRootShell { runCmd(it, "rm -f ${shellArg(path)}") }
        } catch (_: Exception) {
        }
    }
}

private fun parseLogEntries(logContent: String, useCurrentClockFallback: Boolean): List<LogEntry> {
    return parseSulogEntries(logContent, useCurrentClockFallback).reversed()
}
