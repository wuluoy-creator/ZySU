package ui.screen.partition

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
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zying.zysu.R
import com.zying.zysu.ui.screen.FlashIt
import com.zying.zysu.ui.util.LocalSnackbarHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PartitionManagerScreen(navigator: ManagerNavigator) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbarHost = LocalSnackbarHost.current

    var partitionList by remember { mutableStateOf<List<PartitionInfo>>(emptyList()) }
    var allPartitionList by remember { mutableStateOf<List<PartitionInfo>>(emptyList()) }
    var slotInfo by remember { mutableStateOf<SlotInfo?>(null) }
    var selectedSlot by remember { mutableStateOf<String?>(null) }
    var hasLoaded by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }
    var refreshGeneration by remember { mutableIntStateOf(0) }

    var showAllPartitions by rememberSaveable { mutableStateOf(false) }
    var partitionTypeFilter by rememberSaveable { mutableStateOf("all") }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var multiSelectMode by rememberSaveable { mutableStateOf(false) }
    var selectedPartitions by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedPartition by remember { mutableStateOf<PartitionInfo?>(null) }
    var operationMessage by remember { mutableStateOf<String?>(null) }

    var pendingFlashPartition by remember { mutableStateOf<PartitionInfo?>(null) }
    var stagedFlashImage by remember { mutableStateOf<StagedFlashImage?>(null) }
    var stagedAk3Package by remember { mutableStateOf<StagedAk3Package?>(null) }
    var backupDirectory by remember {
        mutableStateOf(loadPartitionBackupDirectory(context))
    }
    var backupDirectoryDraft by rememberSaveable { mutableStateOf(backupDirectory) }
    var showBackupDirectoryDialog by rememberSaveable { mutableStateOf(false) }

    val displayList = if (showAllPartitions) allPartitionList else partitionList
    val filteredList = remember(displayList, partitionTypeFilter, searchQuery) {
        displayList.filter { partition ->
            val typeMatches = when (partitionTypeFilter) {
                "physical" -> !partition.isLogical
                "logical" -> partition.isLogical
                else -> true
            }
            typeMatches && (
                searchQuery.isBlank() ||
                    partition.name.contains(searchQuery.trim(), ignoreCase = true) ||
                    partition.blockDevice.contains(searchQuery.trim(), ignoreCase = true)
                )
        }
    }
    val selectableVisible = filteredList.filterNot(PartitionInfo::excludeFromBatch)
    val isBusy = operationMessage != null

    val refreshPartitions: suspend (String?, Boolean) -> Unit = { requestedSlot, reloadDevice ->
        val generation = refreshGeneration + 1
        refreshGeneration = generation
        isRefreshing = true
        val result = runCatching {
            val deviceSlots = if (reloadDevice) {
                PartitionManagerHelper.getSlotInfo(context)
            } else {
                slotInfo
            }
            val effectiveSlot = if (reloadDevice) {
                requestedSlot ?: deviceSlots?.currentSlot
            } else {
                requestedSlot
            }
            PartitionLoadSnapshot(
                slotInfo = deviceSlots,
                selectedSlot = effectiveSlot,
                commonPartitions = PartitionManagerHelper.getPartitionList(
                    context,
                    effectiveSlot,
                    scanAll = false,
                ),
                allPartitions = PartitionManagerHelper.getPartitionList(
                    context,
                    effectiveSlot,
                    scanAll = true,
                ),
            )
        }
        if (generation == refreshGeneration) {
            result.onSuccess { snapshot ->
                slotInfo = snapshot.slotInfo
                selectedSlot = snapshot.selectedSlot
                partitionList = snapshot.commonPartitions
                allPartitionList = snapshot.allPartitions
                val validNames = snapshot.allPartitions.mapTo(mutableSetOf(), PartitionInfo::name)
                selectedPartitions = selectedPartitions.intersect(validNames)
                hasLoaded = true
            }.onFailure { error ->
                snackbarHost.showSnackbar(
                    resources.getString(
                        R.string.partition_load_failed,
                        error.message ?: resources.getString(R.string.partition_unknown),
                    )
                )
            }
            isRefreshing = false
        }
    }

    val backupDirectoryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            val selectedPath = resolveBackupDirectoryPath(uri)
            scope.launch {
                if (selectedPath == null) {
                    snackbarHost.showSnackbar(
                        resources.getString(
                            R.string.partition_backup_directory_picker_unsupported
                        )
                    )
                } else {
                    backupDirectoryDraft = selectedPath
                }
            }
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        val partition = pendingFlashPartition
        pendingFlashPartition = null
        if (uri != null && partition != null) {
            scope.launch {
                operationMessage = resources.getString(R.string.partition_preparing_image)
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        stageFlashImage(context, uri, partition, selectedSlot)
                    }
                }
                operationMessage = null
                result.onSuccess { staged ->
                    when {
                        staged.size <= 0L -> {
                            staged.cacheFile.delete()
                            snackbarHost.showSnackbar(
                                resources.getString(R.string.partition_image_empty)
                            )
                        }
                        partition.size > 0L && staged.size > partition.size -> {
                            staged.cacheFile.delete()
                            snackbarHost.showSnackbar(
                                resources.getString(
                                    R.string.partition_image_too_large,
                                    formatSize(staged.size),
                                    formatSize(partition.size),
                                )
                            )
                        }
                        else -> {
                            stagedFlashImage?.cacheFile?.delete()
                            stagedFlashImage = staged
                        }
                    }
                }.onFailure { error ->
                    snackbarHost.showSnackbar(
                        if (error is InsufficientCacheSpaceException) {
                            resources.getString(
                                R.string.partition_insufficient_cache_space,
                                formatSize(error.requiredBytes),
                                formatSize(error.availableBytes),
                            )
                        } else {
                            resources.getString(
                                R.string.partition_cannot_read_file_detail,
                                error.message
                                    ?: resources.getString(R.string.partition_unknown),
                            )
                        }
                    )
                }
            }
        }
    }

    val ak3PickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                operationMessage = resources.getString(R.string.partition_ak3_inspecting)
                var stagedFile: java.io.File? = null
                val result = runCatching {
                    val (displayName, cacheFile) = withContext(Dispatchers.IO) {
                        stageAk3Package(context, uri)
                    }
                    stagedFile = cacheFile
                    val info = PartitionManagerHelper.inspectAk3Package(
                        context = context,
                        zipPath = cacheFile.absolutePath,
                    )
                    StagedAk3Package(
                        displayName = displayName,
                        cacheFile = cacheFile,
                        info = info,
                    )
                }
                operationMessage = null
                result.onSuccess { staged ->
                    stagedAk3Package?.cacheFile?.delete()
                    stagedAk3Package = staged
                }.onFailure { error ->
                    stagedFile?.delete()
                    snackbarHost.showSnackbar(
                        resources.getString(
                            R.string.partition_ak3_invalid,
                            error.message ?: resources.getString(R.string.partition_unknown),
                        )
                    )
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshPartitions(null, true)
    }
    DisposableEffect(Unit) {
        onDispose {
            stagedFlashImage?.cacheFile?.delete()
            stagedAk3Package?.cacheFile?.delete()
        }
    }

    fun startRefresh(slot: String?, reloadDevice: Boolean = false) {
        if (!isBusy) {
            scope.launch { refreshPartitions(slot, reloadDevice) }
        }
    }

    Page(
        topBar = {
            PartitionManagerTopBar(
                onBack = { navigator.popBackStack() },
                onRefresh = { startRefresh(selectedSlot, reloadDevice = true) },
                searchText = searchQuery,
                onSearchTextChange = { searchQuery = it },
                onClearSearch = { searchQuery = "" },
                onOpenBackupDirectory = {
                    backupDirectoryDraft = backupDirectory
                    showBackupDirectoryDialog = true
                },
                actionsEnabled = !isBusy && !isRefreshing,
                )
        },
    ) { paddingValues ->
        if (!hasLoaded && isRefreshing) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center,
            ) {
                ActivityIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    ,
                contentPadding = PaddingValues(
                    start = 18.dp,
                    top = 12.dp,
                    end = 18.dp,
                    bottom = 32.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(
                    8.dp
                ),
            ) {
                if (isRefreshing) {
                    item(key = "refresh") {
                        ProgressTrack(modifier = Modifier.fillMaxWidth())
                    }
                }

                operationMessage?.let { message ->
                    item(key = "operation") {
                        OperationCard(message)
                    }
                }

                slotInfo?.let { slots ->
                    item(key = "slots") {
                        SlotInfoCard(
                            slotInfo = slots,
                            selectedSlot = selectedSlot,
                            enabled = !isBusy && !isRefreshing,
                            onSlotChange = { newSlot ->
                                selectedPartitions = emptySet()
                                multiSelectMode = false
                                selectedPartition = null
                                selectedSlot = newSlot
                                startRefresh(newSlot)
                            },
                        )
                    }
                    if (
                        slots.isAbDevice &&
                        selectedSlot != null &&
                        selectedSlot != slots.currentSlot
                    ) {
                        item(key = "map") {
                            InactiveSlotMappingCard(
                                enabled = !isBusy && !isRefreshing,
                                onMap = {
                                    val targetSlot = selectedSlot ?: return@InactiveSlotMappingCard
                                    scope.launch {
                                        operationMessage = resources.getString(
                                            R.string.partition_mapping,
                                            targetSlot,
                                        )
                                        val logs = mutableListOf<String>()
                                        val success = PartitionManagerHelper.mapLogicalPartitions(
                                            context = context,
                                            slot = targetSlot,
                                            onStdout = logs::add,
                                            onStderr = { logs.add("ERROR: $it") },
                                        )
                                        operationMessage = null
                                        if (success) {
                                            snackbarHost.showSnackbar(
                                                resources.getString(
                                                    R.string.partition_map_success
                                                )
                                            )
                                            refreshPartitions(targetSlot, false)
                                        } else {
                                            snackbarHost.showSnackbar(
                                                resources.getString(
                                                    R.string.partition_map_failed,
                                                    logs.lastOrNull()
                                                        ?: resources.getString(
                                                            R.string.partition_unknown
                                                        ),
                                                )
                                            )
                                        }
                                    }
                                },
                            )
                        }
                    }
                }

                item(key = "overview") {
                    PartitionOverviewCard(
                        partitions = allPartitionList,
                        backupDirectory = backupDirectory,
                    )
                }

                item(key = "controls") {
                    PartitionControls(
                        filter = partitionTypeFilter,
                        onFilterChange = { partitionTypeFilter = it },
                        showAll = showAllPartitions,
                        onToggleShowAll = { showAllPartitions = !showAllPartitions },
                        selectionMode = multiSelectMode,
                        onToggleSelection = {
                            multiSelectMode = !multiSelectMode
                            if (!multiSelectMode) selectedPartitions = emptySet()
                        },
                        enabled = !isBusy && !isRefreshing,
                    )
                }

                if (multiSelectMode) {
                    item(key = "selection") {
                        PartitionSelectionCard(
                            selectedCount = selectedPartitions.size,
                            selectableVisible = selectableVisible,
                            selectedPartitions = selectedPartitions,
                            enabled = !isBusy && !isRefreshing,
                            onSelectionChange = { selectedPartitions = it },
                            onSelectBootSet = {
                                selectedPartitions = allPartitionList
                                    .filter {
                                        it.name in BOOT_CRITICAL_PARTITIONS &&
                                            !it.excludeFromBatch
                                    }
                                    .mapTo(mutableSetOf(), PartitionInfo::name)
                            },
                            onBackup = {
                                val names = selectedPartitions
                                scope.launch {
                                    operationMessage = resources.getString(
                                        R.string.partition_batch_backup_start,
                                        names.size,
                                    )
                                    try {
                                        handleBatchBackup(
                                            context = context,
                                            selectedPartitionNames = names,
                                            allPartitions = allPartitionList,
                                            slot = selectedSlot,
                                            backupDirectory = backupDirectory,
                                            snackbarHost = snackbarHost,
                                            onProgress = { current, total, name ->
                                                operationMessage = resources.getString(
                                                    R.string.partition_batch_backup_progress,
                                                    current,
                                                    total,
                                                    name,
                                                )
                                            },
                                        )
                                    } finally {
                                        operationMessage = null
                                    }
                                }
                            },
                        )
                    }
                }

                item(key = "section-title") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppText(
                            text = stringResource(
                                if (showAllPartitions) {
                                    R.string.partition_all
                                } else {
                                    R.string.partition_common
                                }
                            ),
                            style = ZysuType.pageTitle,
                            fontWeight = FontWeight.Normal,
                            modifier = Modifier.weight(1f),
                        )
                        AppText(
                            text = filteredList.size.toString(),
                            color = CouiTheme.colorScheme.onSurfaceVariant,
                            style = ZysuType.heading,
                        )
                    }
                }

                if (filteredList.isEmpty()) {
                    item(key = "empty") {
                        EmptyPartitionCard()
                    }
                } else {
                    itemsIndexed(
                        items = filteredList,
                        key = { _, partition -> partition.name },
                    ) { index, partition ->
                        PartitionCard(
                            partition = partition,
                            index = index,
                            count = filteredList.size,
                            isSelected = partition.name in selectedPartitions,
                            multiSelectMode = multiSelectMode,
                            enabled = !isBusy && !isRefreshing,
                            onClick = {
                                if (multiSelectMode) {
                                    if (partition.excludeFromBatch) {
                                        scope.launch {
                                            snackbarHost.showSnackbar(
                                                resources.getString(
                                                    R.string.partition_batch_excluded
                                                )
                                            )
                                        }
                                    } else {
                                        selectedPartitions =
                                            selectedPartitions.toggle(partition.name)
                                    }
                                } else {
                                    selectedPartition = partition
                                }
                            },
                            onLongClick = {
                                if (!partition.excludeFromBatch) {
                                    multiSelectMode = true
                                    selectedPartitions =
                                        selectedPartitions.toggle(partition.name)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (showBackupDirectoryDialog) {
        BackupLocationDialog(
            backupDirectory = backupDirectoryDraft,
            enabled = !isBusy,
            onBackupDirectoryChange = { backupDirectoryDraft = it },
            onChooseDirectory = { backupDirectoryPickerLauncher.launch(null) },
            onDismiss = { showBackupDirectoryDialog = false },
            onConfirm = {
                val selectedPath = backupDirectoryDraft.trim()
                backupDirectory = selectedPath
                savePartitionBackupDirectory(context, selectedPath)
                showBackupDirectoryDialog = false
                scope.launch {
                    snackbarHost.showSnackbar(
                        resources.getString(
                            R.string.partition_backup_directory_selected,
                            selectedPath,
                        )
                    )
                }
            },
        )
    }

    selectedPartition?.let { partition ->
        val partitionName = partition.name.removeSuffix("_a").removeSuffix("_b")
        val hasInitBoot = allPartitionList.any {
            it.name.removeSuffix("_a").removeSuffix("_b") == "init_boot"
        }
        PartitionActionDialog(
            partition = partition,
            targetSlot = selectedSlot,
            enabled = !isBusy,
            showRamdiskEditor = when (partitionName) {
                "boot" -> !hasInitBoot
                "init_boot", "vendor_boot" -> true
                else -> false
            },
            onDismiss = { selectedPartition = null },
            onBackup = {
                selectedPartition = null
                scope.launch {
                    operationMessage = resources.getString(
                        R.string.partition_backing_up_to,
                        partition.name,
                        backupDirectory,
                    )
                    try {
                        handlePartitionBackup(
                            context = context,
                            partition = partition,
                            slot = selectedSlot,
                            backupDirectory = backupDirectory,
                            snackbarHost = snackbarHost,
                        )
                    } finally {
                        operationMessage = null
                    }
                }
            },
            onFlashAk3 = {
                selectedPartition = null
                ak3PickerLauncher.launch("application/zip")
            },
            onEditRamdisk = {
                selectedPartition = null
                navigator.navigate(
                    ManagerRoute.Ramdisk(
                        partitionName = partition.name,
                        targetSlot = selectedSlot,
                    )
                )
            },
            onFlash = { resolvedBlockDevice ->
                selectedPartition = null
                pendingFlashPartition = partition.copy(blockDevice = resolvedBlockDevice)
                filePickerLauncher.launch("*/*")
            },
        )
    }

    stagedFlashImage?.let { staged ->
        FlashPreflightDialog(
            staged = staged,
            enabled = !isBusy,
            onDismiss = {
                staged.cacheFile.delete()
                stagedFlashImage = null
            },
            onConfirm = {
                scope.launch {
                    operationMessage = resources.getString(
                        R.string.partition_flashing,
                        staged.partition.name,
                    )
                    val logs = mutableListOf<String>()
                    val success = try {
                        PartitionManagerHelper.flashPartition(
                            context = context,
                            imagePath = staged.cacheFile.absolutePath,
                            partition = staged.partition.name,
                            slot = staged.slot,
                            onStdout = logs::add,
                            onStderr = { logs.add("ERROR: $it") },
                        )
                    } finally {
                        staged.cacheFile.delete()
                        stagedFlashImage = null
                        operationMessage = null
                    }
                    if (success) {
                        snackbarHost.showSnackbar(
                            resources.getString(R.string.partition_flash_success)
                        )
                    } else {
                        snackbarHost.showSnackbar(
                            if (logs.isEmpty()) {
                                resources.getString(
                                    R.string.partition_flash_failed_check_log
                                )
                            } else {
                                resources.getString(
                                    R.string.partition_flash_failed,
                                    logs.last(),
                                )
                            }
                        )
                    }
                }
            },
        )
    }

    stagedAk3Package?.let { staged ->
        Ak3PreflightDialog(
            staged = staged,
            selectedSlot = selectedSlot,
            enabled = !isBusy,
            onDismiss = {
                staged.cacheFile.delete()
                stagedAk3Package = null
            },
            onConfirm = { useMkbootfs ->
                stagedAk3Package = null
                navigator.navigate(
                    ManagerRoute.Flash(
                        FlashIt.FlashAk3(
                            zipPath = staged.cacheFile.absolutePath,
                            targetSlot = selectedSlot,
                            useMkbootfs = useMkbootfs,
                        )
                    )
                )
            },
        )
    }
}

@Composable
private fun PartitionManagerTopBar(
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    searchText: String,
    onSearchTextChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onOpenBackupDirectory: () -> Unit,
    actionsEnabled: Boolean,

) {
    SearchHeader(
        title = {
            PageTitle(
                text = stringResource(R.string.partition_manager),
            )
        },
        query = searchText,
        onQueryChange = onSearchTextChange,
        onClose = onClearSearch,
        hint = stringResource(R.string.partition_search_hint),
        onBackClick = onBack,
        dropdownContent = {
            GlyphButton(
                onClick = onOpenBackupDirectory,
                enabled = actionsEnabled,
            ) {
                Glyph(
                    AppGlyph.Folder,
                    contentDescription = stringResource(R.string.partition_backup_directory),
                )
            }
            GlyphButton(
                onClick = onRefresh,
                enabled = actionsEnabled,
            ) {
                Glyph(
                    AppGlyph.Refresh,
                    contentDescription = stringResource(R.string.partition_refresh),
                )
            }
        },
    )
}

@Composable
private fun OperationCard(message: String) {
    Panel(
        border = androidx.compose.foundation.BorderStroke(1.dp, CouiTheme.colorScheme.outlineVariant),
        color = ZysuColors.accentWash,
        shape = partitionCardShape(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ActivityIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.dp,
            )
            AppText(
                text = message,
                style = ZysuType.supporting,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun InactiveSlotMappingCard(
    enabled: Boolean,
    onMap: () -> Unit,
) {
    Panel(
        modifier = Modifier.fillMaxWidth(),
        border = androidx.compose.foundation.BorderStroke(1.dp, CouiTheme.colorScheme.outlineVariant),
        color = ZysuColors.accentWash,
        shape = partitionCardShape(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Glyph(
                    AppGlyph.Info,
                    contentDescription = null,
                    tint = CouiTheme.colorScheme.accentOnSurface,
                )
                AppText(
                    text = stringResource(R.string.partition_map_inactive_desc),
                    style = ZysuType.supporting,
                    modifier = Modifier.weight(1f),
                )
            }
            ActionButton(
                onClick = onMap,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Glyph(
                    AppGlyph.Refresh,
                    contentDescription = null,
                )
                Spacer(Modifier.width(8.dp))
                AppText(stringResource(R.string.partition_map_inactive))
            }
        }
    }
}

@Composable
private fun BackupLocationDialog(
    backupDirectory: String,
    enabled: Boolean,
    onBackupDirectoryChange: (String) -> Unit,
    onChooseDirectory: () -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    ModalPanel(
        onDismissRequest = onDismiss,
        leading = {
            Glyph(
                AppGlyph.Folder,
                contentDescription = null,
            )
        },
        heading = {
            AppText(stringResource(R.string.partition_backup_directory))
        },
        body = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FormField(
                    value = backupDirectory,
                    onValueChange = onBackupDirectoryChange,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    textStyle = ZysuType.supporting.copy(
                        fontFamily = FontFamily.Monospace
                    ),
                    supportingText = {
                        AppText(stringResource(R.string.partition_backup_directory_desc))
                    },
                )
                ActionButton(
                    variant = ActionVariant.Outline,
                    onClick = onChooseDirectory,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape,
                ) {
                    Glyph(
                        AppGlyph.Folder,
                        contentDescription = null,
                    )
                    Spacer(Modifier.width(8.dp))
                    AppText(stringResource(R.string.partition_backup_directory_choose))
                }
            }
        },
        secondaryActions = {
            ActionButton(
                variant = ActionVariant.Quiet,
                onClick = onDismiss,
            ) {
                AppText(stringResource(android.R.string.cancel))
            }
        },
        primaryActions = {
            ActionButton(
                variant = ActionVariant.Quiet,
                onClick = onConfirm,
                enabled = enabled && backupDirectory.isNotBlank(),
            ) {
                AppText(stringResource(android.R.string.ok))
            }
        },
    )
}

@Composable
private fun PartitionOverviewCard(
    partitions: List<PartitionInfo>,
    backupDirectory: String,
) {
    val physicalCount = partitions.count { !it.isLogical }
    val logicalCount = partitions.size - physicalCount
    val totalSize = remember(partitions) { totalPartitionSize(partitions) }
    val freeSpace = remember(backupDirectory) { availableStorageBytes(backupDirectory) }
    PartitionSurfaceCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AppText(
                text = stringResource(R.string.partition_overview),
                style = ZysuType.heading,
                color = CouiTheme.colorScheme.accent,
                fontWeight = FontWeight.Normal,
            )
            InfoRow(
                stringResource(R.string.partition_count),
                partitions.size.toString(),
            )
            InfoRow(
                stringResource(R.string.partition_type_summary),
                stringResource(
                    R.string.partition_type_summary_value,
                    physicalCount,
                    logicalCount,
                ),
            )
            InfoRow(
                stringResource(R.string.partition_total_size),
                formatSize(totalSize),
            )
            InfoRow(
                stringResource(R.string.partition_free_space),
                formatSize(freeSpace),
            )
        }
    }
}

@Composable
private fun PartitionControls(
    filter: String,
    onFilterChange: (String) -> Unit,
    showAll: Boolean,
    onToggleShowAll: () -> Unit,
    selectionMode: Boolean,
    onToggleSelection: () -> Unit,
    enabled: Boolean,
) {
    PartitionSurfaceCard {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PartitionFilterChip(
                    selected = filter == "all",
                    onClick = { onFilterChange("all") },
                    label = stringResource(R.string.partition_filter_all),
                    enabled = enabled,
                )
                PartitionFilterChip(
                    selected = filter == "physical",
                    onClick = { onFilterChange("physical") },
                    label = stringResource(R.string.partition_filter_physical),
                    enabled = enabled,
                )
                PartitionFilterChip(
                    selected = filter == "logical",
                    onClick = { onFilterChange("logical") },
                    label = stringResource(R.string.partition_filter_logical),
                    enabled = enabled,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ActionButton(
                    variant = ActionVariant.Outline,
                    onClick = onToggleShowAll,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                ) {
                    Glyph(
                        if (showAll) AppGlyph.ExpandLess else AppGlyph.ExpandMore,
                        contentDescription = null,
                    )
                    Spacer(Modifier.width(6.dp))
                    AppText(
                        stringResource(
                            if (showAll) {
                                R.string.partition_collapse
                            } else {
                                R.string.partition_show_all
                            }
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ActionButton(
                    variant = ActionVariant.Outline,
                    onClick = onToggleSelection,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                ) {
                    Glyph(
                        if (selectionMode) AppGlyph.Close else AppGlyph.Checklist,
                        contentDescription = null,
                    )
                    Spacer(Modifier.width(6.dp))
                    AppText(
                        stringResource(
                            if (selectionMode) {
                                R.string.partition_done
                            } else {
                                R.string.partition_select
                            }
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun PartitionFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    enabled: Boolean,
) {
    ChoicePill(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = { AppText(label) },
        leadingIcon = if (selected) {
            {
                Glyph(
                    AppGlyph.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            null
        },
    )
}

@Composable
private fun PartitionSelectionCard(
    selectedCount: Int,
    selectableVisible: List<PartitionInfo>,
    selectedPartitions: Set<String>,
    enabled: Boolean,
    onSelectionChange: (Set<String>) -> Unit,
    onSelectBootSet: () -> Unit,
    onBackup: () -> Unit,
) {
    val selectedVisible = selectableVisible.count { it.name in selectedPartitions }
    val checkboxState = when {
        selectableVisible.isEmpty() || selectedVisible == 0 -> ToggleableState.Off
        selectedVisible == selectableVisible.size -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }
    Panel(
        border = androidx.compose.foundation.BorderStroke(1.dp, CouiTheme.colorScheme.outlineVariant),
        color = ZysuColors.accentWash,
        shape = partitionCardShape(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BatchCheckControl(
                    state = checkboxState,
                    enabled = enabled && selectableVisible.isNotEmpty(),
                    onClick = {
                        val visibleNames = selectableVisible.mapTo(
                            mutableSetOf(),
                            PartitionInfo::name,
                        )
                        onSelectionChange(
                            if (checkboxState == ToggleableState.On) {
                                selectedPartitions - visibleNames
                            } else {
                                selectedPartitions + visibleNames
                            }
                        )
                    },
                )
                AppText(
                    text = stringResource(
                        R.string.partition_selected_count,
                        selectedCount,
                    ),
                    style = ZysuType.heading,
                    modifier = Modifier.weight(1f),
                )
                ActionButton(
                    variant = ActionVariant.Quiet,
                    onClick = { onSelectionChange(emptySet()) },
                    enabled = enabled && selectedCount > 0,
                ) {
                    AppText(stringResource(R.string.partition_clear_selection))
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChoicePill(
                    selected = false,
                    onClick = {
                        onSelectionChange(
                            selectedPartitions + selectableVisible.map(PartitionInfo::name)
                        )
                    },
                    enabled = enabled && selectableVisible.isNotEmpty(),
                    label = { AppText(stringResource(R.string.partition_select_visible)) },
                    leadingIcon = {
                        Glyph(
                            AppGlyph.DoneAll,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
                ChoicePill(
                    selected = false,
                    onClick = onSelectBootSet,
                    enabled = enabled,
                    label = { AppText(stringResource(R.string.partition_select_boot_set)) },
                    leadingIcon = {
                        Glyph(
                            AppGlyph.Storage,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
            }
            ActionButton(
                onClick = onBackup,
                enabled = enabled && selectedCount > 0,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Glyph(
                    AppGlyph.Download,
                    contentDescription = null,
                )
                Spacer(Modifier.width(8.dp))
                AppText(stringResource(R.string.partition_batch_backup))
            }
            AppText(
                text = stringResource(R.string.partition_manifest_hint),
                style = ZysuType.supporting,
                color = CouiTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun SlotInfoCard(
    slotInfo: SlotInfo,
    selectedSlot: String?,
    enabled: Boolean,
    onSlotChange: (String?) -> Unit,
) {
    PartitionSurfaceCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AppText(
                text = stringResource(R.string.partition_slot_info),
                style = ZysuType.heading,
                fontWeight = FontWeight.Normal,
                color = CouiTheme.colorScheme.accent,
            )
            InfoRow(
                label = stringResource(R.string.partition_device_type),
                value = stringResource(
                    if (slotInfo.isAbDevice) {
                        R.string.partition_ab_device
                    } else {
                        R.string.partition_a_only_device
                    }
                ),
            )
            if (slotInfo.isAbDevice) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    slotInfo.currentSlot?.let { current ->
                        PartitionFilterChip(
                            selected = selectedSlot == current,
                            onClick = { onSlotChange(current) },
                            label = stringResource(
                                R.string.partition_current_slot_value,
                                current,
                            ),
                            enabled = enabled,
                        )
                    }
                    slotInfo.otherSlot?.let { other ->
                        PartitionFilterChip(
                            selected = selectedSlot == other,
                            onClick = { onSlotChange(other) },
                            label = stringResource(
                                R.string.partition_other_slot_value,
                                other,
                            ),
                            enabled = enabled,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PartitionCard(
    partition: PartitionInfo,
    index: Int,
    count: Int,
    isSelected: Boolean,
    multiSelectMode: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val shape = CouiShape(20.dp)
    Panel(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(shape)
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .defaultMinSize(
                minHeight = 76.dp
            ),
        color = ZysuColors.accentWash,
        border = if (partition.isDangerous) {
            androidx.compose.foundation.BorderStroke(1.dp, ZysuColors.danger)
        } else {
            androidx.compose.foundation.BorderStroke(1.dp, CouiTheme.colorScheme.outlineVariant)
        },
        shape = shape,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (multiSelectMode) {
                CheckControl(
                    checked = isSelected,
                    onCheckedChange = null,
                    enabled = enabled && !partition.excludeFromBatch,
                )
            } else {
                GlyphTile(AppGlyph.Storage)
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AppText(
                        text = partition.name,
                        style = ZysuType.heading,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (partition.isDangerous) {
                        Glyph(
                            AppGlyph.Warning,
                            contentDescription = stringResource(
                                R.string.partition_dangerous_warning
                            ),
                            tint = ZysuColors.danger,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    if (partition.excludeFromBatch) {
                        Glyph(
                            AppGlyph.Block,
                            contentDescription = stringResource(
                                R.string.partition_batch_excluded
                            ),
                            tint = CouiTheme.colorScheme.outlineVariant,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
                AppText(
                    text = stringResource(
                        R.string.partition_type_and_size,
                        stringResource(
                            if (partition.isLogical) {
                                R.string.partition_type_logical
                            } else {
                                R.string.partition_type_physical
                            }
                        ),
                        formatSize(partition.size),
                    ),
                    style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            }
            Glyph(
                imageVector = if (partition.isLogical) {
                    AppGlyph.Layers
                } else {
                    AppGlyph.Storage
                },
                contentDescription = null,
                tint = if (isSelected) {
                    CouiTheme.colorScheme.accent
                } else {
                    CouiTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun EmptyPartitionCard() {
    PartitionSurfaceCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Glyph(
                AppGlyph.Search,
                contentDescription = null,
                tint = CouiTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
            )
            AppText(
                text = stringResource(R.string.partition_empty_result),
                color = CouiTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        AppText(
            text = label,
            style = ZysuType.supporting,
            color = CouiTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.4f),
        )
        SelectionContainer(modifier = Modifier.weight(0.6f)) {
            AppText(
                text = value,
                style = ZysuType.supporting,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PartitionActionDialog(
    partition: PartitionInfo,
    targetSlot: String?,
    enabled: Boolean,
    showRamdiskEditor: Boolean,
    onDismiss: () -> Unit,
    onBackup: () -> Unit,
    onEditRamdisk: () -> Unit,
    onFlashAk3: () -> Unit,
    onFlash: (resolvedBlockDevice: String) -> Unit,
) {
    val context = LocalContext.current
    var blockDevice by remember(partition.name, targetSlot) {
        mutableStateOf(partition.blockDevice)
    }
    var resolvingDevice by remember(partition.name, targetSlot) {
        mutableStateOf(blockDevice.isBlank())
    }
    LaunchedEffect(partition.name, targetSlot) {
        if (blockDevice.isBlank()) {
            blockDevice = runCatching {
                PartitionManagerHelper.getPartitionBlockDevice(
                    context,
                    partition.name,
                    targetSlot,
                )
            }.getOrDefault("")
            resolvingDevice = false
        }
    }

    ModalPanel(
        onDismissRequest = onDismiss,
        leading = {
            Glyph(
                if (partition.isLogical) AppGlyph.Layers else AppGlyph.Storage,
                contentDescription = null,
            )
        },
        heading = { AppText(partition.name) },
        body = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                InfoRow(
                    stringResource(R.string.partition_info_type),
                    stringResource(
                        if (partition.isLogical) {
                            R.string.partition_type_logical
                        } else {
                            R.string.partition_type_physical
                        }
                    ),
                )
                InfoRow(
                    stringResource(R.string.partition_info_size),
                    formatSize(partition.size),
                )
                InfoRow(
                    stringResource(R.string.partition_info_slot),
                    when {
                        resolvingDevice -> stringResource(R.string.partition_resolving)
                        blockDevice.isBlank() -> stringResource(R.string.partition_unknown)
                        else -> partitionSlotSuffix(blockDevice) ?: "/"
                    },
                )
                InfoRow(
                    stringResource(R.string.partition_info_device),
                    when {
                        resolvingDevice -> stringResource(R.string.partition_resolving)
                        blockDevice.isBlank() -> stringResource(R.string.partition_unknown)
                        else -> blockDevice
                    },
                )
                if (partition.isDangerous) {
                    Panel(
                        border = androidx.compose.foundation.BorderStroke(1.dp, ZysuColors.danger),
                        color = ZysuColors.dangerWash,
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Glyph(
                                AppGlyph.Warning,
                                contentDescription = null,
                                tint = ZysuColors.danger,
                            )
                            AppText(
                                text = stringResource(
                                    R.string.partition_dangerous_warning
                                ),
                                style = ZysuType.supporting,
                                color = CouiTheme.colorScheme.onSurface,
                            )
                        }
                    }
                } else {
                    Divider(modifier = Modifier.padding(vertical = 4.dp))
                }
                ActionButton(
                    variant = ActionVariant.Quiet,
                    onClick = onBackup,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Glyph(
                        AppGlyph.Upload,
                        contentDescription = null,
                    )
                    Spacer(Modifier.width(8.dp))
                    AppText(stringResource(R.string.partition_backup_to_file))
                }
                if (showRamdiskEditor) {
                    ActionButton(
                        variant = ActionVariant.Quiet,
                        onClick = onEditRamdisk,
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Glyph(
                            AppGlyph.Edit,
                            contentDescription = null,
                        )
                        Spacer(Modifier.width(8.dp))
                        AppText(stringResource(R.string.partition_edit_ramdisk))
                    }
                }
                if (partition.name.removeSuffix("_a").removeSuffix("_b") == "boot") {
                    ActionButton(
                        variant = ActionVariant.Quiet,
                        onClick = onFlashAk3,
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Glyph(
                            AppGlyph.Memory,
                            contentDescription = null,
                        )
                        Spacer(Modifier.width(8.dp))
                        AppText(stringResource(R.string.partition_flash_ak3))
                    }
                }
                ActionButton(
                    variant = ActionVariant.Quiet,
                    onClick = { onFlash(blockDevice) },
                    enabled = enabled && !resolvingDevice && blockDevice.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    ink = ZysuColors.danger,
                ) {
                    Glyph(
                        AppGlyph.Download,
                        contentDescription = null,
                    )
                    Spacer(Modifier.width(8.dp))
                    AppText(stringResource(R.string.partition_flash_image))
                }
            }
        },
        primaryActions = {
            ActionButton(
                variant = ActionVariant.Quiet,
                onClick = onDismiss,
            ) {
                AppText(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun FlashPreflightDialog(
    staged: StagedFlashImage,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    ModalPanel(
        onDismissRequest = onDismiss,
        leading = {
            Glyph(
                AppGlyph.Warning,
                contentDescription = null,
                tint = ZysuColors.danger,
            )
        },
        heading = { AppText(stringResource(R.string.partition_flash_preflight)) },
        body = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppText(
                    text = stringResource(R.string.partition_flash_preflight_desc),
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
                InfoRow(
                    stringResource(R.string.partition_image_file),
                    staged.displayName,
                )
                InfoRow(
                    stringResource(R.string.partition_image_size),
                    formatSize(staged.size),
                )
                InfoRow(
                    stringResource(R.string.partition_target),
                    staged.partition.name,
                )
                InfoRow(
                    stringResource(R.string.partition_info_slot),
                    partitionSlotSuffix(staged.partition.blockDevice) ?: "/",
                )
                InfoRow(
                    stringResource(R.string.partition_capacity),
                    formatSize(staged.partition.size),
                )
                Panel(
                    border = androidx.compose.foundation.BorderStroke(1.dp, ZysuColors.danger),
                    color = ZysuColors.dangerWash,
                ) {
                    AppText(
                        text = if (staged.partition.isDangerous) {
                            stringResource(
                                R.string.partition_dangerous_flash_warning,
                                staged.partition.name,
                                staged.partition.name,
                            )
                        } else {
                            stringResource(
                                R.string.partition_flash_warning,
                                staged.partition.name,
                            )
                        },
                        style = ZysuType.supporting,
                        color = CouiTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        },
        primaryActions = {
            ActionButton(
                variant = ActionVariant.Quiet,
                onClick = onConfirm,
                enabled = enabled,
                ink = ZysuColors.danger,
            ) {
                AppText(stringResource(R.string.partition_confirm_flash))
            }
        },
        secondaryActions = {
            ActionButton(
                variant = ActionVariant.Quiet,
                onClick = onDismiss,
                enabled = enabled,
            ) {
                AppText(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun Ak3PreflightDialog(
    staged: StagedAk3Package,
    selectedSlot: String?,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (useMkbootfs: Boolean) -> Unit,
) {
    var useMkbootfs by rememberSaveable(staged.cacheFile.absolutePath) {
        mutableStateOf(false)
    }
    ModalPanel(
        onDismissRequest = onDismiss,
        leading = {
            Glyph(
                AppGlyph.Warning,
                contentDescription = null,
                tint = ZysuColors.danger,
            )
        },
        heading = { AppText(stringResource(R.string.partition_ak3_preflight)) },
        body = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                InfoRow(
                    stringResource(R.string.partition_ak3_package),
                    staged.displayName,
                )
                InfoRow(
                    stringResource(R.string.partition_image_size),
                    formatSize(staged.size),
                )
                InfoRow(
                    stringResource(R.string.partition_ak3_kernel),
                    staged.info.kernelName.ifBlank {
                        stringResource(R.string.partition_unknown)
                    },
                )
                InfoRow(
                    stringResource(R.string.partition_ak3_devices),
                    staged.info.devices.takeIf(List<String>::isNotEmpty)
                        ?.joinToString()
                        ?: stringResource(R.string.partition_ak3_not_declared),
                )
                InfoRow(
                    stringResource(R.string.partition_info_slot),
                    selectedSlot ?: "/",
                )
                staged.info.packageSlotPolicy?.let { policy ->
                    InfoRow(
                        stringResource(R.string.partition_ak3_package_slot_policy),
                        policy,
                    )
                }
                Ak3MkbootfsOption(
                    checked = useMkbootfs,
                    enabled = enabled,
                    onCheckedChange = { useMkbootfs = it },
                )
                Panel(
                    border = androidx.compose.foundation.BorderStroke(1.dp, ZysuColors.danger),
                    color = ZysuColors.dangerWash,
                ) {
                    AppText(
                        text = stringResource(R.string.partition_ak3_trust_warning),
                        style = ZysuType.supporting,
                        color = CouiTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        },
        primaryActions = {
            ActionButton(
                variant = ActionVariant.Quiet,
                onClick = { onConfirm(useMkbootfs) },
                enabled = enabled,
                ink = ZysuColors.danger,
            ) {
                AppText(stringResource(R.string.partition_ak3_flash_now))
            }
        },
        secondaryActions = {
            ActionButton(
                variant = ActionVariant.Quiet,
                onClick = onDismiss,
                enabled = enabled,
            ) {
                AppText(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun Ak3MkbootfsOption(
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val title = stringResource(R.string.partition_ak3_use_mkbootfs)
    val summary = stringResource(R.string.partition_ak3_use_mkbootfs_summary)

    Panel(
        onClick = { onCheckedChange(!checked) },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        shape = CouiShape(20.dp),
        color = CouiTheme.colorScheme.card,
        border = androidx.compose.foundation.BorderStroke(1.dp, CouiTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                AppText(
                    text = title,
                    style = ZysuType.heading,
                    fontWeight = FontWeight.Normal,
                )
                AppText(
                    text = summary,
                    style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
            )
        }
    }
}

@Composable
private fun PartitionSurfaceCard(
    content: @Composable () -> Unit,
) {
    Panel { content() }
}

@Composable
private fun partitionCardShape() = CouiPageDefaults.shape

private fun Set<String>.toggle(value: String): Set<String> {
    return if (value in this) this - value else this + value
}
