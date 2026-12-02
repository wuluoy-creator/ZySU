package ui.screen.ramdisk

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.R
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.ZysuType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal enum class BrowserAction { Refresh, ClearSelection, StopSearch, NavigateUp }

internal data class RamdiskDirectory(
    val breadcrumbs: List<FileEntry>,
    val entries: List<FileEntry> = emptyList(),
    val selectedIds: Set<EntryId> = emptySet(),
    val search: String? = null,
    val isBusy: Boolean = false,
    val error: String? = null,
) {
    val currentDirectory get() = breadcrumbs.last()
    val isSelectionMode get() = selectedIds.isNotEmpty()
}

internal class RamdiskBrowserController(
    val backend: YrcpRamdiskBackend,
    root: FileEntry,
    private val scope: CoroutineScope,
) {
    val state = MutableStateFlow(RamdiskDirectory(listOf(root)))

    fun dispatch(action: BrowserAction) {
        val page = state.value
        when (action) {
            BrowserAction.Refresh -> load(page.breadcrumbs)
            BrowserAction.NavigateUp -> if (page.breadcrumbs.size > 1) load(page.breadcrumbs.dropLast(1))
            BrowserAction.ClearSelection -> state.value = page.copy(selectedIds = emptySet())
            BrowserAction.StopSearch -> state.value = page.copy(search = null)
        }
    }

    fun search(query: String) {
        state.value = state.value.copy(search = query.takeIf { it.isNotEmpty() })
    }

    fun select(entry: FileEntry) {
        val page = state.value
        val ids = if (entry.id in page.selectedIds) page.selectedIds - entry.id else page.selectedIds + entry.id
        state.value = page.copy(selectedIds = ids)
    }

    fun open(entry: FileEntry) {
        if (entry.type == FileEntryType.DIRECTORY) load(state.value.breadcrumbs + entry)
    }

    fun mutate(operation: suspend YrcpRamdiskBackend.(EntryId) -> Unit) {
        val page = state.value
        load(page.breadcrumbs) { operation(page.currentDirectory.id) }
    }

    private fun load(trail: List<FileEntry>, operation: (suspend YrcpRamdiskBackend.() -> Unit)? = null) {
        val previous = state.value
        if (previous.isBusy) return
        state.value = previous.copy(isBusy = true, error = null)
        scope.launch {
            var error: String? = null
            try {
                operation?.invoke(backend)
            } catch (canceled: CancellationException) {
                throw canceled
            } catch (failure: Exception) {
                error = failure.localizedMessage
            }
            try {
                val entries = backend.list(trail.last().id).sortedWith(compareBy<FileEntry> { it.type != FileEntryType.DIRECTORY }.thenBy { it.name })
                state.value = state.value.copy(breadcrumbs = trail, entries = entries,
                    selectedIds = emptySet(), isBusy = false, error = error)
            } catch (canceled: CancellationException) {
                throw canceled
            } catch (failure: Exception) {
                state.value = state.value.copy(isBusy = false, error = failure.localizedMessage)
            }
        }
    }
}

@Composable
internal fun rememberRamdiskBrowser(backend: YrcpRamdiskBackend, initialDirectory: FileEntry): RamdiskBrowserController {
    val scope = rememberCoroutineScope()
    val controller = remember(backend) { RamdiskBrowserController(backend, initialDirectory, scope) }
    LaunchedEffect(controller) { controller.dispatch(BrowserAction.Refresh) }
    return controller
}

private enum class FileOperation(val label: Int) {
    NewFile(R.string.ramdisk_new_file), NewDirectory(R.string.ramdisk_new_directory),
    Rename(R.string.ramdisk_rename), Delete(R.string.delete),
    Symlink(R.string.ramdisk_symbolic_link), HardLink(R.string.ramdisk_hard_link),
    Metadata(R.string.ramdisk_permissions),
}

private data class Transfer(val ids: List<EntryId>, val move: Boolean)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RamdiskFileBrowser(
    controller: RamdiskBrowserController,
    onOpenFile: (FileEntry) -> Unit,
    onImport: (FileEntry) -> Unit,
    onExport: (FileEntry) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    topBarActions: @Composable RowScope.() -> Unit,
) {
    val page by controller.state.collectAsState()
    var operation by remember { mutableStateOf<FileOperation?>(null) }
    var transfer by remember { mutableStateOf<Transfer?>(null) }
    var menu by remember { mutableStateOf(false) }
    val selected = page.entries.filter { it.id in page.selectedIds }
    val single = selected.singleOrNull()
    val ready = !page.isBusy
    val visible = page.entries.filter { page.search == null || it.name.contains(page.search.orEmpty(), ignoreCase = true) }
    Page(modifier, topBar = {
        SearchHeader(
            title = { PageTitle(page.currentDirectory.name) },
            query = page.search.orEmpty(), onQueryChange = controller::search,
            hint = stringResource(R.string.log_viewer_search), onBackClick = onClose,
            dropdownContent = {
                val anchor = rememberCouiMenuAnchor()
                GlyphButton(onClick = { menu = true }, modifier = Modifier.couiMenuAnchor(anchor), enabled = ready) {
                    Glyph(CouiIcons.Outlined.More, stringResource(R.string.expand_menu))
                }
                ActionMenu(menu, { menu = false }, anchor = anchor) {
                    if (selected.isEmpty()) {
                        for (choice in listOf(FileOperation.NewFile, FileOperation.NewDirectory, FileOperation.Symlink)) {
                            add(CouiMenuItem(value = { menu = false; operation = choice }, text = stringResource(choice.label)))
                        }
                        add(CouiMenuItem(value = { menu = false; onImport(page.currentDirectory) }, text = stringResource(R.string.ramdisk_import_file)))
                        add(CouiMenuItem(value = { menu = false; controller.dispatch(BrowserAction.Refresh) }, text = stringResource(R.string.sumh_rules_refresh)))
                    } else {
                        if (single != null) {
                            add(CouiMenuItem(value = { menu = false; operation = FileOperation.Rename }, text = stringResource(R.string.ramdisk_rename)))
                            if (single.type == FileEntryType.REGULAR_FILE) {
                                add(CouiMenuItem(value = { menu = false; onExport(single) }, text = stringResource(R.string.ramdisk_export_file)))
                                add(CouiMenuItem(value = { menu = false; operation = FileOperation.HardLink }, text = stringResource(R.string.ramdisk_hard_link)))
                            }
                        }
                        add(CouiMenuItem(value = { menu = false; operation = FileOperation.Metadata }, text = stringResource(R.string.ramdisk_permissions)))
                        add(CouiMenuItem(value = { menu = false; transfer = Transfer(selected.map { it.id }, false); controller.dispatch(BrowserAction.ClearSelection) }, text = stringResource(R.string.ramdisk_copy_entries)))
                        add(CouiMenuItem(value = { menu = false; transfer = Transfer(selected.map { it.id }, true); controller.dispatch(BrowserAction.ClearSelection) }, text = stringResource(R.string.ramdisk_move_entries)))
                        add(CouiMenuItem(value = { menu = false; operation = FileOperation.Delete }, text = stringResource(R.string.delete)))
                    }
                }
            },
        )
    }, bottomBar = {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (transfer != null) {
                ActionButton(onClick = { transfer = null }, variant = ActionVariant.Quiet) { AppText(stringResource(android.R.string.cancel)) }
                ActionButton(enabled = ready, onClick = {
                    val pending = transfer ?: return@ActionButton
                    transfer = null
                    controller.mutate { destination -> if (pending.move) move(pending.ids, destination) else copy(pending.ids, destination) }
                }) { AppText(stringResource(R.string.ramdisk_paste_entries)) }
            } else {
                topBarActions()
            }
        }
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            if (page.isBusy) item { ProgressTrack(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
            page.error?.let { message -> item { AppText(message, Modifier.padding(16.dp), color = com.zying.zysu.ui.theme.ZysuColors.danger) } }
            items(visible, key = { it.id.value }) { entry ->
                val directory = entry.type == FileEntryType.DIRECTORY
                val marked = entry.id in page.selectedIds
                Panel(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
                    color = if (marked) com.zying.zysu.ui.theme.ZysuColors.accentWash else CouiTheme.colorScheme.card) {
                    Item(modifier = Modifier.combinedClickable(enabled = ready,
                        onClick = {
                            if (page.isSelectionMode) controller.select(entry)
                            else if (directory) controller.open(entry) else if (entry.type == FileEntryType.REGULAR_FILE) onOpenFile(entry)
                            else controller.select(entry)
                        }, onLongClick = { controller.select(entry) }),
                        icon = { Glyph(if (directory) AppGlyph.Folder else AppGlyph.Description, null) },
                        title = { AppText(entry.name, style = ZysuType.heading) },
                        summary = if (directory) null else ({
                            AppText(entry.linkTarget ?: entry.size?.let { android.text.format.Formatter.formatShortFileSize(androidx.compose.ui.platform.LocalContext.current, it) }.orEmpty(),
                                style = ZysuType.supporting, color = CouiTheme.colorScheme.onSurfaceVariant)
                        }),
                        trailing = {
                            if (page.isSelectionMode) CheckControl(marked, { controller.select(entry) }, enabled = ready)
                            else if (directory) Glyph(CouiIcons.Outlined.Next, null)
                        },
                    )
                }
            }
        }
    }
    val dialog = operation
    if (dialog != null) FileOperationDialog(dialog, selected, onDismiss = { operation = null }) { apply ->
        operation = null
        controller.mutate(apply)
    }
}

@Composable
private fun FileOperationDialog(
    operation: FileOperation,
    entries: List<FileEntry>,
    onDismiss: () -> Unit,
    onApply: (suspend YrcpRamdiskBackend.(EntryId) -> Unit) -> Unit,
) {
    val entry = entries.singleOrNull()
    val metadata = entry?.unixMetadata
    var name by remember(operation) { mutableStateOf(if (operation == FileOperation.Rename) entry?.name.orEmpty() else "") }
    var target by remember(operation) { mutableStateOf("") }
    var mode by remember(operation) { mutableStateOf(metadata?.permissions?.toString(8).orEmpty()) }
    var uid by remember(operation) { mutableStateOf(metadata?.uid?.toString().orEmpty()) }
    var gid by remember(operation) { mutableStateOf(metadata?.gid?.toString().orEmpty()) }
    val ids = entries.map { it.id }
    val validName = name.isNotBlank() && '/' !in name && '\u0000' !in name && name != "." && name != ".."
    val valid = when (operation) {
        FileOperation.Delete -> ids.isNotEmpty()
        FileOperation.Metadata -> ids.isNotEmpty() && (mode.isNotBlank() || uid.isNotBlank() || gid.isNotBlank()) &&
            (mode.isBlank() || mode.toIntOrNull(8)?.let { it in 0..4095 } == true) &&
            (uid.isBlank() || uid.toLongOrNull()?.let { it in 0..0xffffffffL } == true) && (gid.isBlank() || gid.toLongOrNull()?.let { it in 0..0xffffffffL } == true)
        FileOperation.Symlink -> validName && target.isNotEmpty() && '\u0000' !in target
        FileOperation.Rename, FileOperation.HardLink -> validName && entry != null
        else -> validName
    }
    ManagerDialog(
        title = stringResource(operation.label), onDismissRequest = onDismiss,
        primary = CouiDialogAction(stringResource(android.R.string.ok), enabled = valid, style = CouiDialogActionStyle.Primary, onClick = {
            onApply { directory ->
                when (operation) {
                    FileOperation.NewFile -> createFile(directory, name)
                    FileOperation.NewDirectory -> createDirectory(directory, name)
                    FileOperation.Rename -> rename(requireNotNull(entry).id, name)
                    FileOperation.Delete -> delete(ids)
                    FileOperation.Symlink -> createSymbolicLink(directory, name, target)
                    FileOperation.HardLink -> createHardLink(directory, name, requireNotNull(entry).id)
                    FileOperation.Metadata -> updateMetadata(ids, UnixMetadataPatch(mode.toIntOrNull(8), uid.toLongOrNull(), gid.toLongOrNull()))
                }
            }
        }),
        secondary = CouiDialogAction(stringResource(android.R.string.cancel), onDismiss),
    ) {
        Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (operation) {
                FileOperation.Delete -> AppText(entries.joinToString("\n") { it.name })
                FileOperation.Metadata -> {
                    FormField(mode, { mode = it }, label = { AppText(stringResource(R.string.ramdisk_permissions)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    FormField(uid, { uid = it }, label = { AppText("UID") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    FormField(gid, { gid = it }, label = { AppText("GID") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                else -> {
                    FormField(name, { name = it }, label = { AppText(stringResource(R.string.ramdisk_file_name)) }, singleLine = true)
                    if (operation == FileOperation.Symlink) FormField(target, { target = it }, label = { AppText(stringResource(R.string.ramdisk_link_target)) }, singleLine = true)
                }
            }
        }
    }
}

@Composable
internal fun RamdiskTextEditor(
    fileName: String,
    state: RamdiskEditorState,
    onSave: (RamdiskSaveRequest) -> Unit,
    onReopenWithEncoding: (TextFileEncoding) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    isSaving: Boolean,
    availableEncodings: List<TextFileEncoding>,
) {
    Page(modifier, topBar = {
        PageBar(title = { PageTitle(fileName) }, navigationIcon = {
            GlyphButton(enabled = !isSaving, onClick = onClose) { Glyph(CouiIcons.Outlined.Back, stringResource(R.string.back)) }
        }, actions = {
            GlyphButton(enabled = state.hasUnsavedChanges && !isSaving, onClick = { onSave(state.createSaveRequest()) }) {
                Glyph(AppGlyph.Save, stringResource(R.string.ramdisk_save_text))
            }
        })
    }) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).padding(vertical = 8.dp)) {
            Group {
                ChoiceField(stringResource(R.string.ramdisk_text_encoding), availableEncodings.map { it to it.displayName }, state.encoding,
                    enabled = !isSaving, onSelect = { state.encoding = it })
                ChoiceField(stringResource(R.string.ramdisk_reopen_encoding), availableEncodings.map { it to it.displayName }, state.encoding,
                    enabled = !isSaving && !state.hasUnsavedChanges, onSelect = onReopenWithEncoding)
            }
            if (isSaving) ProgressTrack(modifier = Modifier.padding(16.dp))
            FormField(state.text, { state.text = it }, modifier = Modifier.fillMaxWidth().weight(1f).padding(16.dp),
                enabled = !isSaving, textStyle = ZysuType.body.copy(fontFamily = FontFamily.Monospace))
        }
    }
}
