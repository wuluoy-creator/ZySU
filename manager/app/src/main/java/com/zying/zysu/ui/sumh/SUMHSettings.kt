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
    contentPadding: PaddingValues = PaddingValues(vertical = 16.dp),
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
                ConfigSection(stringResource(R.string.sumh_group_mount), segmented = true, actions = headingActions) {
                    if (config.externalOwner.isNotEmpty()) {
                        SUMHControlGroup {
                            AppText(stringResource(R.string.sumh_external_mount, config.externalOwner),
                                color = CouiTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    SettingSwitch(
                        stringResource(R.string.sumh_module_mount_enabled),
                        stringResource(R.string.sumh_module_mount_enabled_desc),
                        config.moduleMountEnabled,
                        { onConfigChanged(config.copy(moduleMountEnabled = it)) },
                        mountEnabled && config.canSetModuleMount,
                        AppGlyph.Layers,
                    )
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
    val labels = mapOf("normal" to stringResource(R.string.sumh_hide_normal),
        "aggressive" to stringResource(R.string.sumh_hide_aggressive), "magisk" to "Magisk",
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
