package com.zying.zysu.ui.sumh

import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zying.zysu.R
import com.zying.zysu.ui.sumh.util.*
import com.zying.zysu.ui.sumh.util.SUMHUiAdapter as Controller
import com.zying.zysu.ui.util.SnackbarController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.UUID

internal enum class UserHideFilter { All, Effective, Attention }
internal fun userHideNeedsAttention(rule: Controller.ActiveRule): Boolean = rule.hideState !in listOf(1, 2)
internal fun userHideCanRetry(rule: Controller.ActiveRule): Boolean = rule.persisted
internal fun filterUserHideRules(rules: List<Controller.ActiveRule>, query: String, filter: UserHideFilter) = rules.filter {
    it.src.contains(query.trim(), ignoreCase = true) && when (filter) {
        UserHideFilter.All -> true
        UserHideFilter.Effective -> it.hideState == 2
        UserHideFilter.Attention -> userHideNeedsAttention(it)
    }
}
internal fun remainingUserHideDraft(draft: String, result: SUMHHideBatchResult): String =
    if (result.action != SUMHHideAction.Add) draft else {
        val completed = result.items.filter { it.succeeded }.mapTo(HashSet()) { it.path }
        draft.lineSequence().filter { it !in completed }.joinToString("\n")
    }

internal class UserHideOperationStore : ViewModel() {
    var working by mutableStateOf(false)
    var progress by mutableIntStateOf(0)
    var total by mutableIntStateOf(0)
    val stop = AtomicBoolean(false)
    var batch by mutableStateOf<SUMHHideBatchResult?>(null)
    var batchVersion by mutableStateOf<String?>(null)
    var selection by mutableStateOf(emptySet<String>())
    var result by mutableStateOf<UserHideOperationResult?>(null)
    var editError by mutableStateOf<String?>(null)
    var edited by mutableStateOf<String?>(null)
    var editedPath: String? = null
}

internal typealias UserHideChange = suspend (
    SUMHHideAction, List<String>, () -> Boolean, suspend (Int, Int) -> Unit,
) -> SUMHHideBatchResult

@Composable
internal fun UserHideRulesScreen(
    enabled: Boolean, snackbar: SnackbarController, onSavingChanged: (Boolean) -> Unit, kernelAvailable: Boolean,
    loadRules: suspend () -> List<Controller.ActiveRule> = Controller::userHideStates,
    changeRules: UserHideChange = Controller::changeUserHideRules,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val operation: UserHideOperationStore = viewModel()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val savingCallback by rememberUpdatedState(onSavingChanged)
    val revision by SUMHManager.revision.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    var rules by remember { mutableStateOf(emptyList<Controller.ActiveRule>()) }
    var loading by remember { mutableStateOf(true) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var savedResult by rememberSaveable(stateSaver = listSaver<UserHideOperationResult?, String>(save = { saveUserHideResult(it) }, restore = ::restoreUserHideResult)) {
        mutableStateOf<UserHideOperationResult?>(null)
    }
    val result = operation.result ?: savedResult
    var details by rememberSaveable { mutableStateOf(false) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selection by operation::selection
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(UserHideFilter.All) }
    var menu by remember { mutableStateOf(false) }
    var filterMenu by remember { mutableStateOf(false) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    var original by rememberSaveable { mutableStateOf<String?>(null) }
    val drafts = rememberSaveable(saver = UserHideDrafts.Saver) { UserHideDrafts() }
    val draft = when (editor) { "edit" -> drafts.edit(requireNotNull(original)); "import" -> drafts.bulk; else -> drafts.add }
    fun updateDraft(value: String) {
        when (editor) { "edit" -> drafts.update(requireNotNull(original), value); "import" -> drafts.bulk = value; else -> drafts.add = value }
    }
    var importRetryPaths by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var dismissedResult by rememberSaveable { mutableStateOf(false) }
    var remove by remember { mutableStateOf<List<String>?>(null) }
    val working = operation.working
    val canEdit = enabled && loaded && !loading && !working && error == null
    val visible = filterUserHideRules(rules, query, filter)
    val selected = rules.filter { it.src in selection }
    val visiblePaths = visible.mapTo(HashSet()) { it.src }
    val listState = rememberLazyListState()
    var lastQuery by rememberSaveable { mutableStateOf(query) }
    var lastFilter by rememberSaveable { mutableStateOf(filter) }
    LaunchedEffect(query, filter) {
        if (query != lastQuery || filter != lastFilter) listState.scrollToItem(0)
        lastQuery = query; lastFilter = filter
    }
    BackHandler(enabled = selecting && !working && editor == null && remove == null && !details && !menu && !filterMenu) {
        selecting = false; selection = emptySet()
    }

    SideEffect { savingCallback(working); operation.result?.let { savedResult = it } }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(revision, refresh, working) {
        if (!working) {
            loading = true
            try {
                rules = loadRules()
                selection = selection.intersect(rules.mapTo(HashSet()) { it.src })
                loaded = true; error = null
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                error = e.message ?: resources.getString(R.string.operation_failed)
            } finally { loading = false }
        }
    }
    var consumedBatch by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(operation.batchVersion) {
        operation.batch?.takeIf { operation.batchVersion != consumedBatch }?.let {
            dismissedResult = false
            if (editor == "add" || editor == "import") {
                val remaining = remainingUserHideDraft(draft, it)
                val complete = it.items.all { item -> item.succeeded } &&
                    (editor == "add" || previewSUMHHideImport(draft, emptySet()).lines.none { line -> line.error != null })
                updateDraft(if (complete) "" else remaining)
                if (editor == "import") importRetryPaths = it.items.filterNot { item -> item.succeeded }.map { item -> item.path }
                if (complete) editor = null
            }
            consumedBatch = operation.batchVersion
        }
    }
    var consumedEdit by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(operation.edited) {
        if (operation.edited != null && operation.edited != consumedEdit) {
            operation.editedPath?.let(drafts::forget)
            editor = null; consumedEdit = operation.edited
        }
    }
    fun copy(paths: List<String>) {
        if (paths.isEmpty()) return
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(
            ClipData.newPlainText(resources.getString(R.string.sumh_user_hide_title), paths.joinToString("\n")))
        scope.launch { snackbar.showSnackbar(resources.getString(R.string.sumh_user_rules_copied, paths.size)) }
    }
    fun mutate(action: SUMHHideAction, paths: List<String>) {
        if (!canEdit || paths.isEmpty() || (action == SUMHHideAction.Retry && !kernelAvailable)) return
        operation.working = true; operation.stop.set(false); operation.progress = 0; operation.total = paths.distinct().size
        operation.editError = null
        savingCallback(true)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                try {
                    val outcome = try {
                        changeRules(action, paths, { !operation.stop.get() },
                            { done, total -> withContext(Dispatchers.Main) { operation.progress = done; operation.total = total } })
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        SUMHHideBatchResult(action, paths.distinct().map { SUMHHideItemResult(it, e.message ?: "Operation failed") })
                    }
                    operation.batch = outcome; operation.batchVersion = UUID.randomUUID().toString(); operation.result = UserHideOperationResult.from(outcome)
                    operation.editError = outcome.items.firstOrNull { !it.succeeded }?.error
                } finally { operation.working = false; savingCallback(false) }
            }
        }
    }
    fun edit(old: String, path: String) {
        if (!canEdit) return
        operation.working = true; operation.total = 0; operation.editError = null; savingCallback(true)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                try {
                    val outcome = Controller.editUserHideRule(old, path)
                    if (outcome.error == null) {
                        operation.editedPath = old
                        operation.edited = UUID.randomUUID().toString()
                    }
                    else operation.editError = resources.getString(R.string.sumh_rules_edit_failed, outcome.error)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    operation.editError = resources.getString(R.string.sumh_rules_edit_failed, e.message.orEmpty())
                } finally { operation.working = false; savingCallback(false) }
            }
        }
    }
    fun openEditor(path: String? = null, bulk: Boolean = false) {
        original = path
        operation.editError = null
        editor = if (path != null) "edit" else if (bulk) "import" else "add"
    }

    Column(Modifier.fillMaxSize()) {
        UserHideRuleList(visible, selecting, selection, !working, Modifier.weight(1f),
            onSelect = { path -> selection = if (path in selection) selection - path else selection + path },
            onEdit = { openEditor(it.src) }, onRemove = { remove = listOf(it.src) },
            onRetry = { mutate(SUMHHideAction.Retry, listOf(it.src)) }, onCopy = { copy(listOf(it.src)) }, retryEnabled = canEdit && kernelAvailable,
            onLongSelect = { selecting = true; selection = selection + it.src }, state = listState,
            showEmpty = !loading && error == null, filtered = query.isNotEmpty() || filter != UserHideFilter.All,
            onClearFilter = { query = ""; filter = UserHideFilter.All },
            contentPadding = contentPadding,
            header = {
                SUMHRuleOverview(stringResource(R.string.sumh_workspace_rules), headingActions = {
                    GlyphButton(
                        onClick = { refresh++ },
                        enabled = !working && !loading,
                    ) {
                        Glyph(
                            AppGlyph.Refresh,
                            stringResource(R.string.sumh_rules_refresh),
                        )
                    }
                    Box {
                        GlyphButton(onClick = { menu = true }) { Glyph(
                            AppGlyph.MoreVert,
                            stringResource(R.string.sumh_rules_more),
                        ) }
                        ActionMenu(
                            menu,
                            { menu = false },
                        ) {
                            add(CouiMenuItem(
                                value = { menu = false; openEditor(bulk = true) },
                                text = stringResource(R.string.sumh_rules_import),
                                enabled = !working,
                            ))
                            add(CouiMenuItem(
                                value = { menu = false; copy(visible.filter { it.persisted }.map { it.src }) },
                                text = stringResource(R.string.sumh_user_rules_copy_visible),
                                enabled = visible.isNotEmpty(),
                            ))
                            if (result != null) add(CouiMenuItem(
                                value = { menu = false; details = true },
                                text = stringResource(R.string.sumh_rules_last_result),
                            ))
                        }
                    }
                }) {
                    SUMHRuleActions {
                        ActionButton(
                            variant = ActionVariant.Tonal,
                            onClick = { openEditor() },
                            enabled = !working,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Glyph(
                                AppGlyph.Add,
                                null,
                            ); Spacer(Modifier.width(8.dp)); AppText(stringResource(R.string.sumh_user_hide_add))
                        }
                        Box {
                            ActionButton(
                                variant = ActionVariant.Quiet,
                                onClick = { filterMenu = true },
                            ) { AppText(stringResource(filter.title, visible.size)); Glyph(
                                AppGlyph.ArrowDropDown,
                                null,
                            ) }
                            ActionMenu(
                                filterMenu,
                                { filterMenu = false },
                            ) {
                                UserHideFilter.entries.forEach { choice ->
                                    add(CouiMenuItem(
                                        value = { filter = choice; filterMenu = false },
                                        text = stringResource(choice.title, filterUserHideRules(rules, query, choice).size),
                                    ))
                                }
                            }
                        }
                        ActionButton(
                            variant = ActionVariant.Quiet,
                            onClick = { selecting = !selecting; selection = emptySet() },
                            enabled = !working && rules.isNotEmpty(),
                        ) {
                            AppText(stringResource(if (selecting) R.string.sumh_rules_done else R.string.sumh_rules_select))
                        }
                    }
                    FormField(
                        query,
                        { query = it },
                        Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { AppText(stringResource(R.string.sumh_user_rules_search)) },
                        leadingIcon = { Glyph(
                            AppGlyph.Search,
                            null,
                        ) },
                        trailingIcon = {
                            if (query.isNotEmpty()) GlyphButton(onClick = { query = "" }) { Glyph(
                                AppGlyph.Close,
                                stringResource(R.string.sumh_user_rules_clear_search),
                            ) }
                        },
                    )
                    if (loading || working) ProgressTrack(modifier = Modifier.fillMaxWidth())
                    if (working && operation.total > 0) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        AppText(stringResource(R.string.sumh_rules_progress, operation.progress, operation.total), Modifier.weight(1f), style = ZysuType.supporting)
                        ActionButton(
                            variant = ActionVariant.Quiet,
                            onClick = { operation.stop.set(true) },
                        ) { AppText(stringResource(R.string.sumh_rules_stop)) }
                    }
                    error?.let {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            AppText(it, Modifier.weight(1f), color = ZysuColors.danger, style = ZysuType.supporting)
                            ActionButton(
                                variant = ActionVariant.Quiet,
                                onClick = { refresh++ },
                                enabled = !loading && !working,
                            ) { AppText(stringResource(R.string.retry)) }
                        }
                    }
                    if (!kernelAvailable) AppText(stringResource(R.string.sumh_user_rules_kernel_unavailable),
                        style = ZysuType.supporting, color = CouiTheme.colorScheme.onSurfaceVariant)
                    result?.takeUnless { dismissedResult }?.let {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            ActionButton(
                                variant = ActionVariant.Quiet,
                                onClick = { details = true },
                                modifier = Modifier.weight(1f),
                            ) {
                                AppText(stringResource(R.string.sumh_user_rules_result, it.completedCount, it.failedCount))
                                Glyph(
                                    AppGlyph.ChevronRight,
                                    null,
                                )
                            }
                            GlyphButton(onClick = { dismissedResult = true }) { Glyph(
                                AppGlyph.Close,
                                stringResource(R.string.sumh_rules_dismiss_result),
                            ) }
                        }
                    }
                    if (selecting) FlowRow(Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        AppText(stringResource(R.string.sumh_user_rules_selected, selection.size, selected.count { it in visible }), style = ZysuType.caption)
                        ActionButton(
                            variant = ActionVariant.Quiet,
                            onClick = { selection = toggleVisibleUserHideSelection(selection, visiblePaths) },
                            enabled = !working && visiblePaths.isNotEmpty(),
                        ) {
                            AppText(stringResource(if (visiblePaths.isNotEmpty() && selection.containsAll(visiblePaths)) R.string.sumh_rules_deselect_visible else R.string.sumh_user_rules_select_visible))
                        }
                        ActionButton(
                            variant = ActionVariant.Quiet,
                            onClick = { selection = invertVisibleUserHideSelection(selection, visiblePaths) },
                            enabled = !working && visiblePaths.isNotEmpty(),
                        ) {
                            AppText(stringResource(R.string.sumh_rules_invert_visible))
                        }
                    }
                }
            })
        if (selecting && selection.isNotEmpty()) Panel(Modifier.padding(horizontal = 18.dp).padding(bottom = 12.dp)) {
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton(
                    variant = ActionVariant.Quiet,
                    onClick = { copy(selected.map { it.src }) },
                ) { AppText(stringResource(R.string.sumh_rules_copy)) }
                ActionButton(
                    variant = ActionVariant.Quiet,
                    onClick = { mutate(SUMHHideAction.Retry, selected.filter { it.persisted }.map { it.src }) },
                    enabled = canEdit && kernelAvailable && selected.any { it.persisted },
                ) { AppText(stringResource(R.string.retry)) }
                ActionButton(
                    variant = ActionVariant.Quiet,
                    onClick = { remove = selected.map { it.src } },
                    enabled = canEdit,
                    ink = ZysuColors.danger,
                ) { AppText(stringResource(R.string.delete)) }
                ActionButton(
                    variant = ActionVariant.Quiet,
                    onClick = { selection = emptySet() },
                    enabled = !working,
                ) { AppText(stringResource(R.string.sumh_user_rules_clear_selection)) }
            }
        }
    }
    editor?.let { mode ->
        UserHideRuleEditor(original, draft, mode == "import", working, canEdit,
            rules.filter { it.persisted }.mapTo(HashSet()) { it.src }, operation.editError ?: error,
            progress = operation.progress, total = operation.total,
            retryPaths = importRetryPaths.toSet(),
            onDraftChange = { updateDraft(it); operation.editError = null }, onDismiss = { editor = null }, onStop = { operation.stop.set(true) }, onSubmit = { paths ->
                if (mode == "edit") edit(requireNotNull(original), paths.single()) else mutate(SUMHHideAction.Add, paths)
            })
    }
    remove?.let { paths ->
        ModalPanel(
            onDismissRequest = { remove = null },
            heading = { AppText(stringResource(R.string.sumh_user_rules_remove_count, paths.size)) },
            body = { LazyColumn(Modifier.heightIn(max = 320.dp)) { items(paths) { AppText(it, Modifier.padding(vertical = 4.dp), fontFamily = FontFamily.Monospace) } } },
            primaryActions = { ActionButton(
                variant = ActionVariant.Quiet,
                enabled = canEdit,
                onClick = { remove = null; mutate(SUMHHideAction.Remove, paths) },
            ) { AppText(stringResource(R.string.sumh_user_hide_remove)) } },
            secondaryActions = { ActionButton(
                variant = ActionVariant.Quiet,
                onClick = { remove = null },
            ) { AppText(stringResource(R.string.sumh_rules_cancel)) } },
        )
    }
    if (details && result != null) ModalPanel(
        onDismissRequest = { details = false },
        heading = { AppText(stringResource(R.string.sumh_user_rules_result, result.completedCount, result.failedCount)) },
        body = { LazyColumn(Modifier.heightIn(max = 400.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { AppText(stringResource(R.string.sumh_user_rules_result_note)) }
            if (result.omittedFailures > 0) item { AppText(stringResource(R.string.sumh_user_rules_result_omitted, result.omittedFailures)) }
            if (result.shortenedErrors) item { AppText(stringResource(R.string.sumh_user_rules_result_shortened)) }
            items(result.failures) { AppText("${it.path}\n${it.error}", style = ZysuType.supporting) }
        } },
        primaryActions = { ActionButton(
            variant = ActionVariant.Quiet,
            onClick = { details = false },
        ) { AppText(stringResource(R.string.sumh_rules_done)) } },
        secondaryActions = { if (result.failures.isNotEmpty()) ActionButton(
            variant = ActionVariant.Quiet,
            enabled = canEdit && (result.action != SUMHHideAction.Retry || kernelAvailable),
            onClick = {
            details = false
            if (result.action == SUMHHideAction.Remove) remove = result.failures.map { it.path } else mutate(result.action, result.failures.map { it.path })
        },
        ) { AppText(stringResource(R.string.sumh_user_rules_retry_failed, result.failures.size)) } },
    )
}

private val UserHideFilter.title: Int get() = when (this) {
    UserHideFilter.All -> R.string.sumh_user_rules_filter_all
    UserHideFilter.Effective -> R.string.sumh_user_rules_filter_effective
    UserHideFilter.Attention -> R.string.sumh_user_rules_filter_attention
}

@Composable
internal fun UserHideRuleList(
    rules: List<Controller.ActiveRule>, selecting: Boolean, selection: Set<String>, enabled: Boolean, modifier: Modifier = Modifier,
    onSelect: (String) -> Unit, onEdit: (Controller.ActiveRule) -> Unit, onRemove: (Controller.ActiveRule) -> Unit,
    onRetry: (Controller.ActiveRule) -> Unit, onCopy: (Controller.ActiveRule) -> Unit, retryEnabled: Boolean,
    onLongSelect: (Controller.ActiveRule) -> Unit = {}, state: LazyListState = rememberLazyListState(),
    showEmpty: Boolean = true, filtered: Boolean = false, onClearFilter: () -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    header: (@Composable () -> Unit)? = null,
) {
    LazyColumn(modifier.fillMaxWidth(), state = state, contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (header != null) item(key = "overview", contentType = "overview") { header() }
        if (rules.isEmpty() && showEmpty) item {
            SUMHRuleCard {
                AppText(stringResource(if (filtered) R.string.sumh_rules_no_match else R.string.sumh_user_rules_empty),
                    style = ZysuType.supporting, color = CouiTheme.colorScheme.onSurfaceVariant)
                if (filtered) ActionButton(
                    variant = ActionVariant.Quiet,
                    onClick = onClearFilter,
                ) { AppText(stringResource(R.string.sumh_rules_clear_filter)) }
            }
        }
        items(rules, key = { it.src }) { rule ->
            var menu by remember { mutableStateOf(false) }
            SUMHRuleCard(Modifier.clip(sumhCardShape())
                .semantics { if (selecting) toggleableState = if (rule.src in selection) ToggleableState.On else ToggleableState.Off }
                .combinedClickable(enabled = enabled, role = if (selecting) Role.Checkbox else Role.Button,
                    onClickLabel = stringResource(if (selecting) R.string.sumh_rules_select else if (rule.persisted) R.string.sumh_rules_edit else R.string.sumh_rules_more),
                    onLongClickLabel = stringResource(R.string.sumh_rules_select),
                    onLongClick = { if (selecting) onSelect(rule.src) else onLongSelect(rule) },
                    onClick = { if (selecting) onSelect(rule.src) else if (rule.persisted) onEdit(rule) else menu = true })) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (selecting) CheckControl(
                        rule.src in selection,
                        null,
                        enabled = enabled,
                        modifier = Modifier.padding(end = 12.dp),
                    )
                    AppText(rule.src, fontFamily = FontFamily.Monospace, style = ZysuType.supporting)
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppText(if (!rule.persisted) stringResource(R.string.sumh_user_rules_runtime_only)
                        else if (rule.hideState == null) stringResource(R.string.sumh_user_rules_unknown) else userHideStatus(rule),
                        modifier = Modifier.weight(1f), style = ZysuType.supporting, color = CouiTheme.colorScheme.onSurfaceVariant)
                    if (!selecting) Box {
                        GlyphButton(
                            onClick = { menu = true },
                            enabled = enabled,
                        ) { Glyph(
                            AppGlyph.MoreVert,
                            stringResource(R.string.sumh_rules_more),
                        ) }
                        ActionMenu(
                            menu,
                            { menu = false },
                        ) {
                            if (rule.persisted) add(CouiMenuItem(
                                value = { menu = false; onEdit(rule) },
                                text = stringResource(R.string.sumh_rules_edit),
                            ))
                            add(CouiMenuItem(
                                value = { menu = false; onCopy(rule) },
                                text = stringResource(R.string.sumh_rules_copy),
                            ))
                            add(CouiMenuItem(
                                value = { menu = false; onRetry(rule) },
                                text = stringResource(R.string.sumh_hide_retry),
                                enabled = retryEnabled && rule.persisted,
                            ))
                            add(CouiMenuItem(
                                value = { menu = false; onRemove(rule) },
                                text = stringResource(R.string.sumh_user_hide_remove),
                            ))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun UserHideRuleEditor(
    original: String?, draft: String, bulk: Boolean, busy: Boolean, enabled: Boolean, existing: Set<String>, error: String?,
    progress: Int = 0, total: Int = 0,
    retryPaths: Set<String> = emptySet(),
    onDraftChange: (String) -> Unit, onDismiss: () -> Unit, onStop: () -> Unit = {}, onSubmit: (List<String>) -> Unit,
) {
    // A failed add can already be persisted. Keep that exact path actionable until explicitly retried.
    val preview = remember(draft, existing, retryPaths) { previewSUMHHideImport(draft, existing - retryPaths) }
    val pathError = remember(draft) { validateSUMHHidePath(draft) }
    ModalPanel(
        onDismissRequest = { if (!busy) onDismiss() },
        // Bound the editor by the available window instead of the platform's wrap-content width.
        modifier = Modifier.padding(horizontal = 24.dp).widthIn(max = 560.dp).fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        heading = { AppText(stringResource(if (original != null) R.string.sumh_rules_edit else if (bulk) R.string.sumh_rules_import else R.string.sumh_user_hide_add)) },
        body = { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FormField(
                draft,
                onDraftChange,
                Modifier.fillMaxWidth(),
                enabled = !busy,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                label = { AppText(stringResource(R.string.sumh_user_rules_add_label)) },
                singleLine = !bulk,
                minLines = if (bulk) 5 else 1,
                maxLines = if (bulk) 10 else 1,
                isError = !bulk && draft.isNotEmpty() && pathError != null,
            )
            if (bulk) {
                AppText(stringResource(R.string.sumh_user_rules_preview_count, preview.paths.size, preview.lines.count { it.duplicate }, preview.lines.count { it.error != null }))
                if (preview.paths.any { it in retryPaths }) AppText(stringResource(R.string.sumh_rules_import_retry_hint), style = ZysuType.supporting)
                AppText(stringResource(R.string.sumh_rules_import_hint), style = ZysuType.supporting)
                preview.lines.filter { it.error != null }.take(5).forEach {
                    AppText(stringResource(R.string.sumh_user_rules_preview_line, it.number, it.path) + "\n" + userHidePathError(requireNotNull(it.error)),
                        color = ZysuColors.danger, style = ZysuType.supporting)
                }
            } else if (draft.isNotEmpty() && pathError != null) AppText(userHidePathError(pathError), color = ZysuColors.danger)
            if (original != null) AppText(stringResource(R.string.sumh_rules_edit_hint), style = ZysuType.supporting)
            if (original != null && draft != original) ActionButton(
                variant = ActionVariant.Quiet,
                enabled = !busy,
                onClick = { onDraftChange(original) },
            ) {
                AppText(stringResource(R.string.sumh_rules_reset_draft))
            }
            error?.let { AppText(it, color = ZysuColors.danger) }
            if (busy) {
                if (bulk) AppText(stringResource(R.string.sumh_rules_progress, progress, total), style = ZysuType.supporting)
                ProgressTrack(modifier = Modifier.fillMaxWidth())
            }
        } },
        primaryActions = { ActionButton(
            variant = ActionVariant.Quiet,
            enabled = enabled && !busy && (if (bulk) preview.canApply else pathError == null),
            onClick = { onSubmit(if (bulk) preview.paths else listOf(draft)) },
        ) {
            AppText(stringResource(if (original != null) R.string.sumh_rules_save
                else if (bulk && preview.paths.any { it in retryPaths }) R.string.sumh_rules_continue_import
                else if (bulk) R.string.sumh_rules_add_valid else R.string.sumh_user_hide_add))
        } },
        secondaryActions = {
            if (busy && bulk) ActionButton(
                variant = ActionVariant.Quiet,
                onClick = onStop,
            ) { AppText(stringResource(R.string.sumh_rules_stop)) }
            else ActionButton(
                variant = ActionVariant.Quiet,
                enabled = !busy,
                onClick = onDismiss,
            ) { AppText(stringResource(R.string.sumh_rules_cancel)) }
        },
    )
}

@Composable
private fun userHidePathError(error: SUMHHidePathError): String = stringResource(when (error) {
    SUMHHidePathError.NotAbsolute -> R.string.sumh_user_rules_invalid_absolute
    SUMHHidePathError.NulCharacter -> R.string.sumh_user_rules_invalid_control
    SUMHHidePathError.TooLong -> R.string.sumh_user_rules_invalid_length
})
