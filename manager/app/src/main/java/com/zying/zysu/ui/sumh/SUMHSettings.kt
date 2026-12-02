package com.zying.zysu.ui.sumh

import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.zying.zysu.R
import com.zying.zysu.ui.sumh.util.SUMHUiAdapter as Controller
import com.zying.zysu.ui.sumh.util.SUMHManager
import com.zying.zysu.ui.sumh.util.SUMHManagedFeature
import com.zying.zysu.ui.sumh.util.sumhFeatureStates
import com.zying.zysu.ui.sumh.util.sumhManagedMapsSupport
import com.zying.zysu.ui.sumh.util.validSUMHPartitionName

@Composable
internal fun SettingsTab(
    config: Controller.SUMHPConfig,
    sumhStatus: Controller.SUMHStatus,
    features: Controller.FeaturesResult?,
    controlsEnabled: Boolean,
    runtimeApplyPending: Boolean,
    onRetryApply: () -> Unit,
    onConfigChanged: (Controller.SUMHPConfig) -> Unit,
    section: SUMHSection,
    scrollable: Boolean = true,
    header: @Composable () -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    headingActions: (@Composable RowScope.() -> Unit)? = null,
    managedKstatStatus: Controller.ManagedKstatStatus? = null,
) {
    val enabled = controlsEnabled
    val mountEnabled = enabled && config.externalOwner.isEmpty()
    val kernelEnabled = enabled && sumhStatus == Controller.SUMHStatus.AVAILABLE
    Column(
        modifier = (if (scrollable) Modifier.fillMaxSize().verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth())
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        header()
        if (runtimeApplyPending) {
            ConfigSection {
                AppText(stringResource(R.string.sumh_runtime_apply_pending), color = CouiTheme.colorScheme.onSurfaceVariant)
                ActionButton(
                    variant = ActionVariant.Outline,
                    onClick = onRetryApply,
                    enabled = kernelEnabled,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Glyph(
                        AppGlyph.Refresh,
                        null,
                    )
                    Spacer(Modifier.width(8.dp))
                    AppText(stringResource(R.string.sumh_retry_apply))
                }
            }
        }
        when (section) {
            SUMHSection.Mount -> {
                ConfigSection(stringResource(R.string.sumh_group_mount_backends), segmented = true, actions = headingActions) {
                    if (config.externalOwner.isNotEmpty()) {
                        SUMHControlGroup {
                            AppText(stringResource(R.string.sumh_external_mount, config.externalOwner),
                                color = CouiTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    GlobalMountBackendChoice(config.mountBackend, mountEnabled,
                        sumhStatus == Controller.SUMHStatus.AVAILABLE) {
                        onConfigChanged(config.copy(mountBackend = it))
                    }
                    SettingSwitch("OverlayFS", stringResource(R.string.sumh_backend_enable_desc), config.overlayfsEnabled,
                        { onConfigChanged(config.copy(overlayfsEnabled = it)) }, mountEnabled, AppGlyph.Layers)
                    SettingSwitch("Magic Mount", stringResource(R.string.sumh_backend_enable_desc), config.magicMountEnabled,
                        { onConfigChanged(config.copy(magicMountEnabled = it)) }, mountEnabled, AppGlyph.AutoFixHigh)
                }
                // These values are shared by the mount backends, not owned by either switch.
                ConfigSection(stringResource(R.string.sumh_group_mount_storage), segmented = true) {
                    FileSystemChoice(config.fsType, mountEnabled) {
                        onConfigChanged(config.copy(fsType = it))
                    }
                    SettingSwitch(stringResource(R.string.sumh_overlay_writable),
                        stringResource(R.string.sumh_overlay_writable_desc), config.overlayWritable,
                        { onConfigChanged(config.copy(overlayWritable = it)) }, mountEnabled, AppGlyph.Edit)
                    MirrorImageSizeInput(config.mirrorImageSizeMb, mountEnabled) {
                        onConfigChanged(config.copy(mirrorImageSizeMb = it))
                    }
                    MountSourceInput(config.mountsource, mountEnabled) { onConfigChanged(config.copy(mountsource = it)) }
                    EditableConfigPath(R.string.sumh_tempdir, R.string.sumh_tempdir_desc, config.tempdir, mountEnabled, true) {
                        onConfigChanged(config.copy(tempdir = it))
                    }
                    EditableConfigPath(R.string.sumh_mirror_path, R.string.sumh_mirror_path_desc, config.mirrorPath, mountEnabled, true) {
                        onConfigChanged(config.copy(mirrorPath = it))
                    }
                    PartitionEditor(config.partitions, mountEnabled) {
                        onConfigChanged(config.copy(partitions = it))
                    }
                }
            }
            SUMHSection.Isolation, SUMHSection.Kernel -> {
                val support = sumhFeatureStates(config.configuredSUMHFeatures(),
                    sumhStatus == Controller.SUMHStatus.AVAILABLE, features?.names?.toSet())
                    .first { it.feature == SUMHManagedFeature.KernelBuild }.support
                KernelBuildSpoofCard(config, enabled, kernelEnabled, support, onConfigChanged, headingActions)
            }
            SUMHSection.Maps -> MapsRulesSettings(config, sumhStatus, features, enabled,
                runtimeApplyPending, onRetryApply, onConfigChanged, headingActions)
            SUMHSection.Kstat -> KstatRulesSettings(config, sumhStatus, features, enabled,
                onConfigChanged, headingActions, managedKstatStatus)
            SUMHSection.Debug -> ConfigSection(stringResource(R.string.sumh_workspace_debug), segmented = true, actions = headingActions) {
                SettingSwitch(stringResource(R.string.sumh_debug), stringResource(R.string.sumh_debug_desc),
                    config.debug, { onConfigChanged(config.copy(debug = it)) }, enabled,
                    AppGlyph.BugReport)
                SettingSwitch(stringResource(R.string.sumh_verbose), stringResource(R.string.sumh_verbose_desc),
                    config.verbose, { onConfigChanged(config.copy(verbose = it)) }, enabled, AppGlyph.Subject)
                SettingSwitch(stringResource(R.string.sumh_kernel_debug), stringResource(R.string.sumh_kernel_debug_desc), config.enableKernelDebug,
                    { onConfigChanged(config.copy(enableKernelDebug = it)) }, kernelEnabled,
                    AppGlyph.BugReport)
            }
            else -> Unit
        }
    }
}

@Composable
private fun MapsRulesSettings(
    config: Controller.SUMHPConfig,
    status: Controller.SUMHStatus,
    features: Controller.FeaturesResult?,
    enabled: Boolean,
    runtimeApplyPending: Boolean,
    onRetryApply: () -> Unit,
    onConfigChanged: (Controller.SUMHPConfig) -> Unit,
    headingActions: (@Composable RowScope.() -> Unit)?,
) {
    val support = sumhManagedMapsSupport(status == Controller.SUMHStatus.AVAILABLE, features?.names?.toSet())
    var confirmStop by rememberSaveable { mutableStateOf(false) }
    ManagedMapsControls(
        rules = config.mapsRules,
        enabled = enabled,
        support = support,
        mapsEnabled = config.enableMapsSpoof,
        onRulesChanged = { rules ->
            onConfigChanged(config.copy(mapsRules = rules,
                enableMapsSpoof = config.enableMapsSpoof || rules.isNotEmpty()))
        },
        onRetryApply = onRetryApply,
        runtimeApplyPending = runtimeApplyPending,
        headingActions = headingActions,
    ) {
        if (config.mapsRules.isNotEmpty() && !config.enableMapsSpoof) {
            ActionButton(
                variant = ActionVariant.Tonal,
                onClick = { onConfigChanged(config.copy(enableMapsSpoof = true)) },
                enabled = enabled && support == com.zying.zysu.ui.sumh.util.SUMHFeatureSupport.Supported,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                AppText(stringResource(R.string.sumh_maps_activate_saved))
            }
        }
        if (config.mapsRules.isEmpty() && config.enableMapsSpoof) {
            AppText(stringResource(R.string.sumh_maps_runtime_only),
                style = ZysuType.supporting,
                color = CouiTheme.colorScheme.onSurfaceVariant)
            ActionButton(
                variant = ActionVariant.Quiet,
                onClick = { confirmStop = true },
                enabled = enabled,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                AppText(stringResource(R.string.sumh_maps_stop_filtering))
            }
        }
    }
    if (confirmStop) com.zying.zysu.ui.component.ModalPanel(
        onDismissRequest = { confirmStop = false },
        heading = { AppText(stringResource(R.string.sumh_maps_stop_filtering)) },
        body = { AppText(stringResource(R.string.sumh_maps_stop_confirm)) },
        primaryActions = {
            ActionButton(
                variant = ActionVariant.Quiet,
                onClick = {
                confirmStop = false
                onConfigChanged(config.copy(enableMapsSpoof = false))
            },
                enabled = enabled,
            ) { AppText(stringResource(R.string.sumh_maps_stop_filtering)) }
        },
        secondaryActions = {
            ActionButton(
                variant = ActionVariant.Quiet,
                onClick = { confirmStop = false },
            ) { AppText(stringResource(R.string.sumh_rules_cancel)) }
        },
    )
}

@Composable
private fun GlobalMountBackendChoice(value: String, enabled: Boolean, sumhAvailable: Boolean,
    onSelect: (String) -> Unit) {
    val labels = mapOf(
        "auto" to stringResource(R.string.sumh_mount_mode_auto),
        "sumh" to stringResource(R.string.sumh_mount_mode_sumh),
        "overlay" to stringResource(R.string.sumh_mount_mode_overlay),
        "magic" to stringResource(R.string.sumh_mount_mode_magic),
        "none" to stringResource(R.string.sumh_mount_mode_none),
    )
    SUMHControlGroup {
        ConfigChoiceField(
            stringResource(R.string.sumh_global_backend), labels[value] ?: value,
            SUMHManager.mountModes.filter { it != "sumh" || sumhAvailable }
                .map { it to (labels[it] ?: it) }, enabled, onSelect,
        )
        AppText(stringResource(R.string.sumh_global_backend_desc),
            style = ZysuType.supporting, color = CouiTheme.colorScheme.onSurfaceVariant)
        if (!sumhAvailable) AppText(stringResource(R.string.sumh_global_sumh_unavailable),
            style = ZysuType.supporting, color = CouiTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MirrorImageSizeInput(value: Int, enabled: Boolean, onSave: (Int) -> Unit) {
    var draft by rememberSaveable(value) { mutableStateOf(value.toString()) }
    val parsed = draft.toIntOrNull()?.takeIf { it > 0 }
    val changed = draft != value.toString()
    SUMHControlGroup {
        FormField(
            value = draft,
            onValueChange = { draft = it },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { AppText(stringResource(R.string.sumh_mirror_image_size)) },
            isError = changed && parsed == null,
            trailingIcon = if (changed) { {
                GlyphButton(
                    onClick = { parsed?.let(onSave) },
                    enabled = enabled && parsed != null,
                ) {
                    Glyph(
                        AppGlyph.Check,
                        stringResource(R.string.sumh_rule_save),
                    )
                }
            } } else null,
            supportingText = {
                AppText(stringResource(if (changed && parsed == null) R.string.sumh_mirror_image_size_invalid
                    else R.string.sumh_mirror_image_size_desc))
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (enabled) parsed?.let(onSave) }),
        )
    }
}

@Composable
private fun PartitionEditor(value: List<String>, enabled: Boolean, onSave: (List<String>) -> Unit) {
    var draft by rememberSaveable { mutableStateOf("") }
    val valid = validSUMHPartitionName(draft) && draft !in value
    LaunchedEffect(value) { if (draft in value) draft = "" }
    SUMHControlGroup {
        AppText(stringResource(R.string.sumh_extra_partitions), style = ZysuType.body)
        AppText(stringResource(R.string.sumh_extra_partitions_desc),
            style = ZysuType.supporting, color = CouiTheme.colorScheme.onSurfaceVariant)
        value.forEachIndexed { index, name ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                AppText(name, Modifier.weight(1f), fontFamily = FontFamily.Monospace,
                    style = ZysuType.supporting)
                GlyphButton(
                    onClick = { onSave(value.filterIndexed { i, _ -> i != index }.distinct()) },
                    enabled = enabled,
                ) {
                    Glyph(
                        AppGlyph.Delete,
                        stringResource(R.string.sumh_partition_remove, name),
                    )
                }
            }
        }
        FormField(
            value = draft,
            onValueChange = { draft = it },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { AppText(stringResource(R.string.sumh_partition_add)) },
            isError = draft.isNotEmpty() && !valid,
            supportingText = if (draft.isNotEmpty() && !valid) { {
                AppText(stringResource(R.string.sumh_partition_invalid))
            } } else null,
            trailingIcon = {
                GlyphButton(
                    onClick = { onSave((value + draft).distinct()) },
                    enabled = enabled && valid,
                ) {
                    Glyph(
                        AppGlyph.Add,
                        stringResource(R.string.sumh_partition_add),
                    )
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                if (enabled && valid) onSave((value + draft).distinct())
            }),
        )
    }
}
@Composable
private fun FileSystemChoice(value: String, enabled: Boolean, onSelect: (String) -> Unit) {
    val options = listOf(
        "auto" to R.string.sumh_fs_type_auto,
        "ext4" to R.string.sumh_fs_type_ext4,
        "erofs" to R.string.sumh_fs_type_erofs,
        "tmpfs" to R.string.sumh_fs_type_tmpfs,
    )
    SUMHControlGroup {
        AppText(
            stringResource(R.string.sumh_fs_type_title),
            style = ZysuType.body,
        )
        Spacer(Modifier.height(4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { (option, title) ->
                ChoicePill(
                    selected = value == option,
                    onClick = { onSelect(option) },
                    enabled = enabled,
                    label = { AppText(stringResource(title)) },
                    leadingIcon = if (value == option) {
                        { Glyph(
                            AppGlyph.Check,
                            null,
                            Modifier.size(18.dp),
                        ) }
                    } else null,
                )
            }
        }
    }
}

@Composable
internal fun ConfigSection(
    title: String = "",
    segmented: Boolean = false,
    actions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (title.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppText(
                    title,
                    style = ZysuType.heading,
                    color = CouiTheme.colorScheme.accent,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).padding(vertical = 8.dp).semantics { heading() }
                )
                actions?.invoke(this)
            }
        }
        Panel {
            Column(
                modifier = if (segmented) Modifier.padding(vertical = 4.dp) else Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(if (segmented) 0.dp else 8.dp),
                content = content
            )
        }
    }
}

@Composable
internal fun ConfigChoice(title: String, value: String, values: List<String>, enabled: Boolean,
 selected: (String) -> Unit) {
    val labels = mapOf("auto" to stringResource(R.string.sumh_mount_mode_auto), "sumh" to "SUMH",
        "overlay" to "OverlayFS", "magic" to "Magic Mount", "none" to stringResource(R.string.sumh_mount_mode_none),
        "normal" to stringResource(R.string.sumh_hide_normal), "aggressive" to stringResource(R.string.sumh_hide_aggressive), "magisk" to "Magisk",
        "all" to stringResource(R.string.sumh_filter_all), "sumh-active" to stringResource(R.string.sumh_filter_active))
    SUMHControlGroup {
        ConfigChoiceField(title, labels[value] ?: value, values.map { it to (labels[it] ?: it) }, enabled, selected)
    }
}

/** Shared field for both standalone choices and choices inside an expanded settings card. */
@Composable
internal fun ConfigChoiceField(
    title: String,
    valueLabel: String,
    choices: List<Pair<String, String>>,
    enabled: Boolean,
    selected: (String) -> Unit,
) {
    ChoiceField(title = title, options = choices, selected = choices.firstOrNull { it.second == valueLabel }?.first,
        currentLabel = valueLabel, enabled = enabled, onSelect = selected)
}

@Composable
internal fun MountSourceInput(value: String, enabled: Boolean, onSave: (String) -> Unit) {
    var draft by rememberSaveable(value) { mutableStateOf(value) }
    val changed = draft != value
    val valid = draft.isNotEmpty() && draft.none { it.isWhitespace() || it.isISOControl() || it == '\\' }

    fun save() {
        if (enabled && changed && valid) onSave(draft)
    }

    SUMHControlGroup {
        FormField(
            value = draft,
            onValueChange = { draft = it },
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            singleLine = true,
            isError = changed && !valid,
            label = { AppText(stringResource(R.string.sumh_mountsource)) },
            placeholder = { AppText("KSU") },
            trailingIcon = if (changed) {
                {
                    GlyphButton(
                        onClick = { save() },
                        enabled = enabled && valid,
                    ) {
                        Glyph(
                            AppGlyph.Check,
                            stringResource(R.string.sumh_rule_save),
                        )
                    }
                }
            } else null,
            supportingText = if (changed && !valid) {
                { AppText(stringResource(R.string.sumh_mountsource_invalid)) }
            } else null,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
        )
    }
}

@Composable
private fun EditableConfigPath(title: Int, subtitle: Int, value: String, enabled: Boolean, allowEmpty: Boolean,
 save: (String) -> Unit) {
    var draft by rememberSaveable(value) { mutableStateOf(value) }
    var invalid by remember(value) { mutableStateOf(false) }
    SettingTextField(stringResource(title), stringResource(subtitle), draft, { draft = it; invalid = false }, {
        if (draft.startsWith('/') || (allowEmpty && draft.isEmpty())) save(draft)
        else invalid = true
    }, enabled)
    if (invalid) AppText(
        stringResource(R.string.sumh_absolute_path),
        color = ZysuColors.danger,
        style = ZysuType.supporting,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
    )
}

@Composable
internal fun userHideStatus(rule: Controller.ActiveRule): String = when (rule.hideState) {
    -1 -> stringResource(R.string.sumh_hide_saved)
    0 -> stringResource(R.string.sumh_hide_pending)
    1 -> stringResource(R.string.sumh_hide_binding)
    2 -> stringResource(R.string.sumh_hide_bound)
    4 -> stringResource(R.string.sumh_hide_suspended)
    else -> when (rule.hideError) {
        -13, -1 -> stringResource(R.string.sumh_hide_permission)
        -95 -> stringResource(R.string.sumh_hide_unsupported)
        else -> stringResource(R.string.sumh_hide_error, -rule.hideError)
    }
}

@Composable
internal fun KernelHooksCard(hooks: String) {
    if (hooks.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    val expandLabel = stringResource(if (expanded) R.string.collapse_menu else R.string.expand_menu)
    Panel(
        onClick = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth(),
        shape = CouiPageDefaults.shape,
        border = androidx.compose.foundation.BorderStroke(1.dp, CouiTheme.colorScheme.outlineVariant),
        color = CouiTheme.colorScheme.card,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                AppText(stringResource(R.string.sumh_kernel_hooks), Modifier.weight(1f), style = ZysuType.heading,
                    fontWeight = FontWeight.SemiBold)
                Glyph(
                    if (expanded) AppGlyph.ExpandLess else AppGlyph.ExpandMore,
                    expandLabel,
                )
            }
            if (expanded) AppText(hooks, Modifier.padding(top = 8.dp), fontFamily = FontFamily.Monospace, style = ZysuType.supporting)
        }
    }
}
