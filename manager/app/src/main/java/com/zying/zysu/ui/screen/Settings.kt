package com.zying.zysu.ui.screen

import androidx.compose.foundation.selection.selectable
import com.itos.coui.layout.Item
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.switch.Switch
import com.itos.coui.shape.CouiShape
import com.itos.coui.layout.Divider
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.navigation.ManagerNavigator
import com.zying.zysu.ui.navigation.ManagerRoute
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.content.edit
import com.zying.zysu.BuildConfig
import com.zying.zysu.Natives
import com.zying.zysu.R
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.util.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import ui.screen.moreSettings.MoreSettingsContent
import ui.screen.moreSettings.PreferenceCategory
import com.itos.coui.layout.Group

/**
 * @author ShirkNeko
 * @date 2025/9/29.
 */
private val SPACING_MEDIUM = 8.dp
private val SPACING_LARGE = 16.dp
private val defaultUmountMutex = Mutex()


private enum class SettingsWorkspaceCategory(val titleRes: Int) {
    Appearance(R.string.settings_category_appearance),
    Display(R.string.settings_category_display),
    App(R.string.settings_category_app),
}

@Composable
fun SettingScreen(navigator: ManagerNavigator) {
    var category by rememberSaveable { mutableStateOf<SettingsWorkspaceCategory?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val aboutDialog = rememberCustomDialog { AboutDialog(it) }
    val savedState = rememberSaveableStateHolder()
    BackHandler(enabled = category != null) { category = null }
    Page(
        topBar = {
            if (category == null) SearchHeader(
                title = { PageTitle(stringResource(R.string.settings)) },
                query = query,
                onQueryChange = { query = it },
                onClose = { query = "" },
                hint = stringResource(R.string.settings_search_hint),
            ) else PageBar(
                title = {
                    PageTitle(
                        text = stringResource(category?.titleRes ?: R.string.settings),
                    )
                },
                navigationIcon = {
                    if (category != null) {
                        GlyphButton(onClick = { category = null }) {
                            Glyph(
                                AppGlyph.ArrowBack,
                                stringResource(R.string.back),
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            savedState.SaveableStateProvider(category?.name ?: "index") {
                when (category) {
                    SettingsWorkspaceCategory.Appearance -> MoreSettingsContent(PreferenceCategory.Appearance, contentPadding = padding)
                    SettingsWorkspaceCategory.Display -> MoreSettingsContent(PreferenceCategory.Display, contentPadding = padding)
                    SettingsWorkspaceCategory.App -> UpdateUninstallSettingsContent(navigator, padding)
                    null -> if (query.isBlank()) SettingsWorkspaceIndex(navigator, padding) { category = it }
                    else SettingsSearchResults(query, padding) { target ->
                        when (target) {
                            SettingsSearchTarget.Appearance -> category = SettingsWorkspaceCategory.Appearance
                            SettingsSearchTarget.Display -> category = SettingsWorkspaceCategory.Display
                            SettingsSearchTarget.App -> category = SettingsWorkspaceCategory.App
                            SettingsSearchTarget.Authorization -> navigator.navigate(ManagerRoute.AuthorizationPolicies)
                            SettingsSearchTarget.Mount -> navigator.navigate(ManagerRoute.MountIsolation)
                            SettingsSearchTarget.Kernel -> navigator.navigate(ManagerRoute.KernelPolicy)
                            SettingsSearchTarget.Diagnostics -> navigator.navigate(ManagerRoute.Diagnostics)
                            SettingsSearchTarget.About -> aboutDialog.show()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsWorkspaceIndex(
    navigator: ManagerNavigator,
    contentPadding: PaddingValues,
    onCategory: (SettingsWorkspaceCategory) -> Unit,
) {
    val aboutDialog = rememberCustomDialog { AboutDialog(it) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(contentPadding).padding(top = 4.dp, bottom = 16.dp)) {
        SettingsGroupCard(stringResource(R.string.settings_workspace_personalization)) {
            SettingItem(
                icon = AppGlyph.Palette,
                title = stringResource(R.string.settings_category_appearance),
                summary = stringResource(R.string.settings_category_appearance_summary),

                onClick = { onCategory(SettingsWorkspaceCategory.Appearance) },
            )
            SettingItem(
                icon = AppGlyph.ViewList,
                title = stringResource(R.string.settings_category_display),
                summary = stringResource(R.string.settings_category_display_summary),

                onClick = { onCategory(SettingsWorkspaceCategory.Display) },
            )
        }
        SettingsGroupCard(stringResource(R.string.settings_workspace_system)) {
            SettingItem(
                icon = AppGlyph.SystemUpdate,
                title = stringResource(R.string.settings_category_app),
                summary = stringResource(R.string.settings_category_app_summary),

                onClick = { onCategory(SettingsWorkspaceCategory.App) },
            )
            KsuIsValid {
                SettingItem(
                    icon = AppGlyph.Folder,
                    title = stringResource(R.string.settings_category_mount_isolation),
                    summary = stringResource(R.string.settings_category_mount_isolation_summary),
                    onClick = { navigator.navigate(ManagerRoute.MountIsolation) },
                )
                SettingItem(
                    icon = AppGlyph.Security,
                    title = stringResource(R.string.settings_category_kernel),
                    summary = stringResource(R.string.settings_category_kernel_summary),
                    onClick = { navigator.navigate(ManagerRoute.KernelPolicy) },
                )
            }
            SettingItem(
                icon = AppGlyph.BugReport,
                title = stringResource(R.string.settings_category_diagnostics),
                summary = stringResource(R.string.settings_category_diagnostics_summary),
                onClick = { navigator.navigate(ManagerRoute.Diagnostics) },
            )
            SettingItem(
                icon = AppGlyph.Info,
                title = stringResource(R.string.about),

                onClick = { aboutDialog.show() },
            )
        }
    }
}

/** Embedded by the authorization workspace; owns its existing policies and dialogs. */
@Composable
fun AuthorizationSettingsContent(
    navigator: ManagerNavigator,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val snackBarHost = LocalSnackbarHost.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(contentPadding).padding(bottom = 16.dp)) {
        KsuIsValid {
            SettingsGroupCard(stringResource(R.string.settings_authorization_defaults)) {
                SettingItem(
                    icon = AppGlyph.Fence,
                    title = stringResource(R.string.settings_profile_template),
                    summary = stringResource(R.string.settings_profile_template_summary),

                    onClick = { navigator.navigate(ManagerRoute.Templates) },
                )
                val superKeyDialog = rememberCustomDialog { dismiss ->
                    SuperKeySettingsDialog(
                        onDismiss = dismiss,
                        onKeyCleared = {
                            scope.launch {
                                snackBarHost.showSnackbar(resources.getString(R.string.clear_super_key) + " ✓")
                            }
                        },
                    )
                }
                SettingItem(
                    icon = AppGlyph.Key,
                    title = stringResource(R.string.settings_superkey_management),
                    summary = stringResource(R.string.settings_superkey_management_summary),
                    onClick = { superKeyDialog.show() },
                )
                var umountChecked by remember { mutableStateOf<Boolean?>(null) }
                var savingUmount by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    umountChecked = defaultUmountMutex.withLock {
                        withContext(Dispatchers.IO) { Natives.isDefaultUmountModules() }
                    }
                }
                ToggleRow(
                    icon = AppGlyph.FolderDelete,
                    title = stringResource(R.string.settings_umount_modules_default),
                    summary = stringResource(R.string.settings_umount_modules_default_summary),
                    checked = umountChecked == true,
                    enabled = umountChecked != null && !savingUmount,
                    onCheckedChange = { checked ->
                        if (!savingUmount && umountChecked != null) {
                            savingUmount = true
                            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                try {
                                    withContext(NonCancellable) {
                                        val saved = defaultUmountMutex.withLock {
                                            withContext(Dispatchers.IO) { Natives.setDefaultUmountModules(checked) }
                                        }
                                        if (saved) umountChecked = checked
                                    }
                                } finally {
                                    savingUmount = false
                                }
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun UpdateUninstallSettingsContent(navigator: ManagerNavigator, contentPadding: PaddingValues) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    val loadingDialog = rememberLoadingDialog()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(contentPadding).padding(bottom = 16.dp)) {
        SettingsGroupCard(stringResource(R.string.settings_category_app)) {
            var checkUpdate by rememberSaveable { mutableStateOf(prefs.getBoolean("check_update", true)) }
            ToggleRow(
                icon = AppGlyph.Update,
                title = stringResource(R.string.settings_check_update),
                summary = stringResource(R.string.settings_check_update_summary),
                checked = checkUpdate,
                onCheckedChange = { enabled ->
                    prefs.edit { putBoolean("check_update", enabled) }
                    checkUpdate = enabled
                },
            )
            var autoUpdateKsud by rememberSaveable { mutableStateOf(prefs.getBoolean("auto_update_ksud", false)) }
            ToggleRow(
                icon = AppGlyph.Sync,
                title = stringResource(R.string.settings_auto_update_ksud),
                summary = stringResource(R.string.settings_auto_update_ksud_summary),
                checked = autoUpdateKsud,
                onCheckedChange = { enabled ->
                    prefs.edit { putBoolean("auto_update_ksud", enabled) }
                    autoUpdateKsud = enabled
                },
            )
        }
        KsuIsValid {
            SettingsGroupCard(stringResource(R.string.settings_uninstall)) {
                UninstallItem(navigator) {
                    loadingDialog.withLoading(it)
                }
            }
        }
    }
}

/** Non-scrolling report-export group for the shared diagnostics page. */
@Composable
fun DiagnosticExportActions(additionalActions: (@Composable () -> Unit)? = null) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackBarHost = LocalSnackbarHost.current
    val loadingDialog = rememberLoadingDialog()
    var showBottomsheet by remember { mutableStateOf(false) }
    val exportBugreportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/gzip")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val saved = loadingDialog.withLoading {
                runCatching {
                    withContext(NonCancellable + Dispatchers.IO) {
                        val output = checkNotNull(
                            context.contentResolver.openOutputStream(uri)
                        )
                        output.use { outputStream ->
                            getBugreportFile(context).inputStream().use { input ->
                                input.copyTo(outputStream)
                            }
                        }
                    }
                }.onFailure {
                    if (it is CancellationException) throw it
                }.isSuccess
            }
            val message = if (saved) R.string.log_saved else R.string.operation_failed
            snackBarHost.showSnackbar(resources.getString(message))
        }
    }
    SettingsGroupCard(stringResource(R.string.nav_diagnostic_options)) {
        SettingItem(
            icon = AppGlyph.BugReport,
            title = stringResource(R.string.send_log),

            onClick = { showBottomsheet = true },
        )
        additionalActions?.invoke()
    }
    if (showBottomsheet) {
        LogBottomSheet(
            onDismiss = { showBottomsheet = false },
            onSaveLog = {
                val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH_mm")
                val current = LocalDateTime.now().format(formatter)
                exportBugreportLauncher.launch("ZySU_bugreport_${current}.tar.gz")
                showBottomsheet = false
            },
            onShareLog = {
                scope.launch {
                    val bugreport = loadingDialog.withLoading {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                getBugreportFile(context)
                            }
                        }.onFailure {
                            if (it is CancellationException) throw it
                        }
                    }.getOrElse {
                        snackBarHost.showSnackbar(
                            resources.getString(R.string.operation_failed)
                        )
                        return@launch
                    }

                    val shared = runCatching {
                        val uri = FileProvider.getUriForFile(
                            context,
                            "${BuildConfig.APPLICATION_ID}.fileprovider",
                            bugreport
                        )

                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            putExtra(Intent.EXTRA_STREAM, uri)
                            setDataAndType(uri, "application/gzip")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }

                        context.startActivity(
                            Intent.createChooser(
                                shareIntent,
                                resources.getString(R.string.send_log)
                            )
                        )
                    }.isSuccess
                    if (shared) {
                        showBottomsheet = false
                    } else {
                        snackBarHost.showSnackbar(
                            resources.getString(R.string.operation_failed)
                        )
                    }
                }
            }
        )
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Group(title = title, content = content)
}

@Composable
internal fun WebUIEngineSelector() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var selectedEngine by rememberSaveable { mutableStateOf(prefs.getString("webui_engine", "default") ?: "default") }
    var showDialog by remember { mutableStateOf(false) }
    val engineOptions = listOf(
        "default" to stringResource(R.string.engine_auto_select),
        "wx" to stringResource(R.string.engine_force_webuix),
        "ksu" to stringResource(R.string.engine_force_ksu)
    )

    SettingItem(
        icon = AppGlyph.WebAsset,
        title = stringResource(R.string.use_webuix),
        summary = engineOptions.find { it.first == selectedEngine }?.second
            ?: stringResource(R.string.engine_auto_select),

        onClick = { showDialog = true }
    )

    if (showDialog) {
        ModalPanel(
            onDismissRequest = { showDialog = false },
            heading = { AppText(stringResource(R.string.use_webuix)) },
            body = {
                Column {
                    engineOptions.forEach { (value, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedEngine = value
                                    prefs.edit { putString("webui_engine", value) }
                                    showDialog = false
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioControl(
                                selected = selectedEngine == value,
                                onClick = null,
                            )
                            Spacer(modifier = Modifier.width(SPACING_MEDIUM))
                            AppText(text = label)
                        }
                    }
                }
            },
            primaryActions = {
                ActionButton(
                    variant = ActionVariant.Quiet,
                    onClick = { showDialog = false },
                ) {
                    AppText(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun LogBottomSheet(
    onDismiss: () -> Unit,
    onSaveLog: () -> Unit,
    onShareLog: () -> Unit
) {
    AppSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.clickHapticFeedback(),
        surface = CouiTheme.colorScheme.surface,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SPACING_LARGE),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            LogActionButton(
                icon = AppGlyph.Save,
                text = stringResource(R.string.save_log),
                onClick = onSaveLog
            )

            LogActionButton(
                icon = AppGlyph.Share,
                text = stringResource(R.string.send_log),
                onClick = onShareLog
            )
        }
        Spacer(modifier = Modifier.height(SPACING_LARGE))
    }
}

@Composable
fun LogActionButton(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(SPACING_MEDIUM)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(ZysuColors.accentWash)
        ) {
            Glyph(
                imageVector = icon,
                contentDescription = text,
                tint = CouiTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(modifier = Modifier.height(SPACING_MEDIUM))
        AppText(
            text = text,
            style = ZysuType.supporting
        )
    }
}

@Composable
fun SettingItem(
    icon: ImageVector,
    title: String,
    summary: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Item(
        enabled = enabled,
        onClick = onClick,
        icon = { Glyph(icon, null, tint = CouiTheme.colorScheme.accentOnSurface) },
        title = { AppText(title, style = ZysuType.heading) },
        summary = summary?.let { { AppText(it, style = ZysuType.supporting, color = CouiTheme.colorScheme.onSurfaceVariant) } },
        trailing = { Glyph(AppGlyph.NavigateNext, null, tint = CouiTheme.colorScheme.onSurfaceVariant) },
    )
}

@Composable
fun UninstallItem(
    navigator: ManagerNavigator,
    withLoading: suspend (suspend () -> Unit) -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val uninstallConfirmDialog = rememberConfirmDialog()
    val uninstallDialog = rememberUninstallDialog { uninstallType ->
        scope.launch {
            val result = uninstallConfirmDialog.awaitConfirm(
                title = resources.getString(uninstallType.title),
                content = resources.getString(uninstallType.message)
            )
            if (result == ConfirmResult.Confirmed) {
                withLoading {
                    when (uninstallType) {
                        UninstallType.PERMANENT -> navigator.navigate(
                            ManagerRoute.Flash(FlashIt.FlashUninstall)
                        )
                        UninstallType.RESTORE_STOCK_IMAGE -> navigator.navigate(
                            ManagerRoute.Flash(FlashIt.FlashRestore)
                        )
                        UninstallType.NONE -> Unit
                    }
                }
            }
        }
    }

    SettingItem(
        icon = AppGlyph.Delete,
        title = stringResource(id = R.string.settings_uninstall),
        onClick = {
            uninstallDialog.show()
        }
    )
}

enum class UninstallType(val title: Int, val message: Int) {
    PERMANENT(R.string.settings_uninstall_permanent, R.string.settings_uninstall_permanent_message),
    RESTORE_STOCK_IMAGE(R.string.settings_restore_stock_image, R.string.settings_restore_stock_image_message),
    NONE(0, 0),
}

@Composable
fun rememberUninstallDialog(onSelected: (UninstallType) -> Unit): DialogHandle = rememberCustomDialog { dismiss ->
    val options = listOf(UninstallType.PERMANENT, UninstallType.RESTORE_STOCK_IMAGE)
    var choice by remember { mutableStateOf<UninstallType?>(null) }
    ManagerDialog(
        title = stringResource(R.string.settings_uninstall), onDismissRequest = dismiss,
        primary = CouiDialogAction(stringResource(android.R.string.ok), { choice?.let(onSelected); dismiss() }, enabled = choice != null),
        secondary = CouiDialogAction(stringResource(android.R.string.cancel), dismiss),
    ) {
        options.forEachIndexed { index, option ->
            if (index > 0) Divider()
            val selected = choice == option
            Item(
                modifier = Modifier.selectable(selected, role = Role.RadioButton, onClick = { choice = option }),
                title = { AppText(stringResource(option.title), style = ZysuType.heading) },
                summary = { AppText(stringResource(option.message), color = CouiTheme.colorScheme.onSurfaceVariant, style = ZysuType.supporting) },
                trailing = { RadioControl(selected, onClick = null) },
            )
        }
    }
}
