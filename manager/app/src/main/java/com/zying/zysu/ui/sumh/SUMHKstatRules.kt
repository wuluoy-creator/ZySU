package com.zying.zysu.ui.sumh

import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.zying.zysu.R
import com.zying.zysu.ui.sumh.util.SUMHFeatureSupport
import com.zying.zysu.ui.sumh.util.SUMHUiAdapter as Controller
import com.zying.zysu.ui.sumh.util.SUMH_MAX_KSTAT_RULES
import com.zying.zysu.ui.sumh.util.SUMH_KSTAT_FIELDS
import com.zying.zysu.ui.sumh.util.validSUMHKstatPath
import com.zying.zysu.ui.sumh.util.validSUMHKstatNumber
import com.zying.zysu.ui.sumh.util.validSUMHKstatCustomFields
import com.zying.zysu.ui.sumh.util.validSUMHKstatRules

@Composable
internal fun KstatRulesSettings(
    config: Controller.SUMHPConfig,
    status: Controller.SUMHStatus,
    features: Controller.FeaturesResult?,
    enabled: Boolean,
    onConfigChanged: (Controller.SUMHPConfig) -> Unit,
    headingActions: (@Composable RowScope.() -> Unit)?,
    runtimeStatus: Controller.ManagedKstatStatus? = null,
) {
    val support = when {
        status != Controller.SUMHStatus.AVAILABLE -> SUMHFeatureSupport.KernelUnavailable
        features == null -> SUMHFeatureSupport.Unknown
        "managed_kstat" in features.names -> SUMHFeatureSupport.Supported
        else -> SUMHFeatureSupport.Unsupported
    }
    val canEdit = enabled && support == SUMHFeatureSupport.Supported
    var editingTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var showEditor by rememberSaveable { mutableStateOf(false) }
    var deletingTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var detailTarget by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SUMHRuleOverview(stringResource(R.string.sumh_workspace_kstat), headingActions) {
            AppText(stringResource(R.string.sumh_kstat_saved_count, config.kstatRules.size),
                style = ZysuType.body)
            AppText(stringResource(R.string.sumh_kstat_description), style = ZysuType.supporting,
                color = CouiTheme.colorScheme.onSurfaceVariant)
            if (support == SUMHFeatureSupport.Supported && runtimeStatus != null) {
                AppText(stringResource(R.string.sumh_kstat_active_count, runtimeStatus.activeCount),
                    style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant)
                AppText(stringResource(R.string.sumh_kstat_generation, runtimeStatus.generation),
                    style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant)
            } else {
                AppText(stringResource(R.string.sumh_kstat_active_unknown),
                    style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant)
            }
            if (support != SUMHFeatureSupport.Supported) AppText(stringResource(when (support) {
                SUMHFeatureSupport.KernelUnavailable -> R.string.sumh_features_kernel_unavailable
                SUMHFeatureSupport.Unknown -> R.string.sumh_features_support_unknown
                SUMHFeatureSupport.Unsupported -> R.string.sumh_kstat_unsupported
                SUMHFeatureSupport.Supported -> R.string.sumh_kstat_description
            }), style = ZysuType.supporting, color = CouiTheme.colorScheme.onSurfaceVariant)

            SUMHRuleActions {
                ActionButton(
                    variant = ActionVariant.Tonal,
                    onClick = { editingTarget = null; showEditor = true },
                    enabled = canEdit && config.kstatRules.size < SUMH_MAX_KSTAT_RULES,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Glyph(
                        AppGlyph.Add,
                        null,
                    )
                    Spacer(Modifier.width(8.dp))
                    AppText(stringResource(R.string.sumh_kstat_add))
                }
            }
        }
        if (config.kstatRules.isEmpty()) {
            SUMHRuleEmptyState(stringResource(R.string.sumh_kstat_empty))
        }
        config.kstatRules.forEach { rule ->
            key(rule.targetPath) {
                SUMHRuleCard {
                    AppText(stringResource(R.string.sumh_kstat_target), style = ZysuType.supporting,
                        color = CouiTheme.colorScheme.onSurfaceVariant)
                    AppText(rule.targetPath, fontFamily = FontFamily.Monospace, style = ZysuType.supporting,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (rule.mode != "custom") {
                        AppText(stringResource(R.string.sumh_kstat_source_label), style = ZysuType.supporting,
                            color = CouiTheme.colorScheme.onSurfaceVariant)
                        AppText(rule.sourcePath, fontFamily = FontFamily.Monospace, style = ZysuType.supporting,
                            maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    val modeLabel = when (rule.mode) {
                        "full" -> R.string.sumh_kstat_mode_full
                        "custom" -> R.string.sumh_kstat_mode_custom
                        else -> R.string.sumh_kstat_mode_identity
                    }
                    AppText(stringResource(modeLabel) + if (rule.mode == "custom")
                        ": " + rule.customFields.keys.map { it.substringBefore('.') }.distinct().joinToString(", ") else "",
                        style = ZysuType.supporting,
                        color = CouiTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        GlyphButton(onClick = { detailTarget = rule.targetPath }) {
                            Glyph(
                                AppGlyph.Info,
                                stringResource(R.string.sumh_kstat_details),
                            )
                        }
                        GlyphButton(
                            onClick = { editingTarget = rule.targetPath; showEditor = true },
                            enabled = canEdit,
                        ) {
                            Glyph(
                                AppGlyph.Edit,
                                stringResource(R.string.sumh_kstat_edit),
                            )
                        }
                        GlyphButton(
                            onClick = { deletingTarget = rule.targetPath },
                            enabled = enabled,
                        ) {
                            Glyph(
                                AppGlyph.Delete,
                                stringResource(R.string.sumh_kstat_remove),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        key(editingTarget) {
            KstatRuleEditor(config.kstatRules, editingTarget, canEdit,
                onSave = { candidate -> onConfigChanged(config.copy(kstatRules = candidate)) },
                onDismiss = { showEditor = false })
        }
    }
    detailTarget?.let { target ->
        val rule = config.kstatRules.firstOrNull { it.targetPath == target }
        if (rule != null) ModalPanel(
            onDismissRequest = { detailTarget = null },
            modifier = Modifier.padding(horizontal = 24.dp).widthIn(max = 560.dp).fillMaxWidth(),
            properties = DialogProperties(usePlatformDefaultWidth = false),
            heading = { AppText(stringResource(R.string.sumh_kstat_details)) },
            body = {
                SelectionContainer {
                    Column(Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppText(stringResource(R.string.sumh_kstat_target), style = ZysuType.caption)
                        AppText(rule.targetPath, fontFamily = FontFamily.Monospace)
                        if (rule.mode != "custom") {
                            AppText(stringResource(R.string.sumh_kstat_source_label), style = ZysuType.caption)
                            AppText(rule.sourcePath, fontFamily = FontFamily.Monospace)
                        } else {
                            rule.customFields.forEach { (field, value) ->
                                AppText("$field: $value", fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            },
            primaryActions = {
                ActionButton(
                    variant = ActionVariant.Quiet,
                    onClick = { detailTarget = null },
                ) { AppText(stringResource(R.string.cancel)) }
            },
        )
    }
    deletingTarget?.let { target ->
        ModalPanel(
            onDismissRequest = { deletingTarget = null },
            heading = { AppText(stringResource(R.string.sumh_kstat_remove)) },
            body = { AppText(target, fontFamily = FontFamily.Monospace) },
            primaryActions = {
                ActionButton(
                    variant = ActionVariant.Quiet,
                    onClick = {
                    deletingTarget = null
                    onConfigChanged(config.copy(kstatRules = config.kstatRules.filterNot { it.targetPath == target }))
                },
                    enabled = enabled,
                ) { AppText(stringResource(R.string.delete)) }
            },
            secondaryActions = { ActionButton(
                variant = ActionVariant.Quiet,
                onClick = { deletingTarget = null },
            ) { AppText(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun KstatRuleEditor(
    rules: List<Controller.KstatPathRule>,
    originalTarget: String?,
    enabled: Boolean,
    onSave: (List<Controller.KstatPathRule>) -> Unit,
    onDismiss: () -> Unit,
) {
    val original = rules.firstOrNull { it.targetPath == originalTarget }
    var target by rememberSaveable { mutableStateOf(original?.targetPath.orEmpty()) }
    var customFields by rememberSaveable { mutableStateOf(original?.customFields.orEmpty()) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var pendingCandidate by remember { mutableStateOf<List<Controller.KstatPathRule>?>(null) }
    val candidate = Controller.KstatPathRule(target, "", "custom", customFields)
    val replacement = if (originalTarget == null) rules + candidate
        else rules.map { if (it.targetPath == originalTarget) candidate else it }
    val valid = validSUMHKstatCustomFields(customFields, requireAll = true) && validSUMHKstatRules(replacement) &&
        (originalTarget == null || original != null) && replacement != rules

    LaunchedEffect(rules, pendingCandidate) {
        if (pendingCandidate != null && rules == pendingCandidate) onDismiss()
    }

    ModalPanel(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = 24.dp).widthIn(max = 560.dp).fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        heading = { AppText(stringResource(if (originalTarget == null) R.string.sumh_kstat_add else R.string.sumh_kstat_edit)) },
        body = {
            Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FormField(
                    target,
                    { target = it; pendingCandidate = null },
                    label = { AppText(stringResource(R.string.sumh_kstat_target)) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    singleLine = true,
                    isError = submitted && !validSUMHKstatPath(target, 256),
                )
                AppText(stringResource(R.string.sumh_kstat_mode_custom), style = ZysuType.heading)
                AppText(stringResource(R.string.sumh_kstat_fields_required), style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant)
                KstatCustomFieldEditor(customFields, submitted, enabled) {
                    customFields = it
                    pendingCandidate = null
                }
                if (submitted && !valid) AppText(stringResource(R.string.sumh_kstat_invalid),
                    color = ZysuColors.danger, style = ZysuType.supporting)
            }
        },
        primaryActions = {
            ActionButton(
                variant = ActionVariant.Quiet,
                onClick = {
                submitted = true
                if (enabled && valid) { pendingCandidate = replacement; onSave(replacement) }
            },
                enabled = enabled,
            ) {
                AppText(stringResource(R.string.sumh_rules_save))
            }
        },
        secondaryActions = { ActionButton(
            variant = ActionVariant.Quiet,
            onClick = onDismiss,
        ) { AppText(stringResource(R.string.sumh_rules_cancel)) } },
    )
}

@Composable
private fun KstatCustomFieldEditor(
    values: Map<String, String>, submitted: Boolean, enabled: Boolean,
    onChange: (Map<String, String>) -> Unit,
) {
    val labels = listOf(
        R.string.sumh_kstat_field_dev, R.string.sumh_kstat_field_ino,
        R.string.sumh_kstat_field_nlink, R.string.sumh_kstat_field_size,
        R.string.sumh_kstat_field_atime, R.string.sumh_kstat_field_mtime,
        R.string.sumh_kstat_field_ctime, R.string.sumh_kstat_field_blksize,
        R.string.sumh_kstat_field_blocks,
    )
    SUMH_KSTAT_FIELDS.forEachIndexed { index, name ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (name in setOf("atime", "mtime", "ctime")) {
                AppText(stringResource(labels[index]), style = ZysuType.supporting)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("sec" to R.string.sumh_kstat_seconds, "nsec" to R.string.sumh_kstat_nanoseconds)
                        .forEach { (unit, label) ->
                            val field = "$name.$unit"
                            val invalid = submitted && !validSUMHKstatNumber(field, values[field].orEmpty())
                            FormField(
                                values[field].orEmpty(),
                                { value ->
                                onChange(values + (field to value))
                            },
                                label = { AppText(stringResource(label)) },
                                modifier = Modifier.weight(1f),
                                enabled = enabled,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = if (unit == "sec") KeyboardType.Text else KeyboardType.Number),
                                isError = invalid,
                                supportingText = if (invalid) {{ AppText(stringResource(R.string.sumh_kstat_field_invalid)) }} else null,
                            )
                        }
                }
            } else {
                val invalid = submitted && !validSUMHKstatNumber(name, values[name].orEmpty())
                FormField(
                    values[name].orEmpty(),
                    { value -> onChange(values + (name to value)) },
                    label = { AppText(stringResource(labels[index])) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = invalid,
                    supportingText = if (invalid) {{ AppText(stringResource(R.string.sumh_kstat_field_invalid)) }} else null,
                )
            }
        }
    }
}
