package com.zying.zysu.ui.sumh

import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.zying.zysu.R
import com.zying.zysu.ui.sumh.util.SUMHFeatureSupport
import com.zying.zysu.ui.sumh.util.SUMHMapsPathError
import com.zying.zysu.ui.sumh.util.SUMHMapsImportError
import com.zying.zysu.ui.sumh.util.SUMHMapsImportIssue
import com.zying.zysu.ui.sumh.util.SUMHUiAdapter.MapsPathRule
import com.zying.zysu.ui.sumh.util.previewSUMHMapsImport
import com.zying.zysu.ui.sumh.util.validateSUMHMapsPathRule
import com.zying.zysu.ui.sumh.util.mapsRulesWithinBudget
import com.zying.zysu.ui.sumh.util.updateSUMHMapsPathRule
import com.zying.zysu.ui.sumh.util.SUMH_MAX_MAPS_PATH_RULES

@Composable
internal fun ManagedMapsControls(
    rules: List<MapsPathRule>,
    enabled: Boolean,
    support: SUMHFeatureSupport,
    mapsEnabled: Boolean,
    onRulesChanged: (List<MapsPathRule>) -> Unit,
    headingActions: (@Composable RowScope.() -> Unit)? = null,
    onRetryApply: () -> Unit = {},
    runtimeApplyPending: Boolean = false,
    additionalActions: @Composable ColumnScope.() -> Unit = {},
) {
    var showEditor by rememberSaveable { mutableStateOf(false) }
    var originalTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var removeTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var showImport by rememberSaveable { mutableStateOf(false) }
    val drafts = rememberSaveableStateHolder()
    val canEdit = enabled && support == SUMHFeatureSupport.Supported
    val limitReached = rules.size >= SUMH_MAX_MAPS_PATH_RULES
    if (showEditor) {
        val key = originalTarget ?: "add"
        drafts.SaveableStateProvider(key) {
            MapsPathRuleEditor(
                rules = rules, originalTarget = originalTarget, enabled = canEdit,
                onRulesChanged = onRulesChanged,
                onDismiss = { showEditor = false },
                onSaved = { showEditor = false; drafts.removeState(key) },
            )
        }
    }
    if (showImport) {
        MapsPathRuleImport(
            rules = rules, enabled = canEdit, onRulesChanged = onRulesChanged,
            onDismiss = { showImport = false }, onSaved = { showImport = false },
        )
    }

    removeTarget?.let { selected ->
        val rule = rules.firstOrNull { it.targetPath == selected }
        if (rule != null) ModalPanel(
            onDismissRequest = { removeTarget = null },
            modifier = Modifier.padding(horizontal = 24.dp).widthIn(max = 560.dp).fillMaxWidth(),
            properties = DialogProperties(usePlatformDefaultWidth = false),
            heading = { AppText(stringResource(R.string.sumh_maps_path_remove)) },
            body = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppText(stringResource(R.string.sumh_maps_path_remove_confirm))
                    AppText(rule.targetPath, fontFamily = FontFamily.Monospace)
                    AppText(rule.replacementPath, fontFamily = FontFamily.Monospace)
                }
            },
            primaryActions = {
                ActionButton(
                    variant = ActionVariant.Quiet,
                    onClick = {
                        if (enabled) {
                            removeTarget = null
                            onRulesChanged(rules.filterNot { it.targetPath == selected })
                        }
                    },
                    enabled = enabled,
                    modifier = Modifier.heightIn(min = 48.dp),
                    ink = ZysuColors.danger,
                ) { AppText(stringResource(R.string.delete)) }
            },
            secondaryActions = {
                ActionButton(
                    variant = ActionVariant.Quiet,
                    onClick = { removeTarget = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    AppText(stringResource(R.string.sumh_rules_cancel))
                }
            },
        )
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SUMHRuleOverview(stringResource(R.string.sumh_maps_rules_page), headingActions) {
            AppText(stringResource(R.string.sumh_maps_path_saved, rules.size), style = ZysuType.body)
            AppText(stringResource(R.string.sumh_maps_path_description), style = ZysuType.supporting,
                color = CouiTheme.colorScheme.onSurfaceVariant)
            val availability = when (support) {
                SUMHFeatureSupport.KernelUnavailable -> R.string.sumh_features_kernel_unavailable
                SUMHFeatureSupport.Unknown -> R.string.sumh_features_support_unknown
                SUMHFeatureSupport.Unsupported -> R.string.sumh_maps_path_unsupported
                SUMHFeatureSupport.Supported -> if (!mapsEnabled) R.string.sumh_maps_path_disabled else null
            }
            availability?.let { AppText(stringResource(it), style = ZysuType.supporting,
                color = CouiTheme.colorScheme.onSurfaceVariant) }
            if (limitReached) AppText(stringResource(R.string.sumh_maps_path_limit), style = ZysuType.supporting)
            SUMHRuleActions {
                ActionButton(
                    variant = ActionVariant.Tonal,
                    onClick = { if (canEdit) { originalTarget = null; showEditor = true } },
                    enabled = canEdit && !limitReached,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Glyph(
                        AppGlyph.Add,
                        null,
                    )
                    Spacer(Modifier.width(8.dp))
                    AppText(stringResource(R.string.sumh_maps_path_add))
                }
                ActionButton(
                    variant = ActionVariant.Outline,
                    onClick = { showImport = true },
                    enabled = canEdit,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Glyph(
                        AppGlyph.Upload,
                        null,
                    )
                    Spacer(Modifier.width(8.dp))
                    AppText(stringResource(R.string.sumh_maps_import_title))
                }
                if (rules.isNotEmpty() && !runtimeApplyPending) ActionButton(
                    variant = ActionVariant.Outline,
                    onClick = onRetryApply,
                    enabled = canEdit && mapsEnabled,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Glyph(
                        AppGlyph.Refresh,
                        null,
                    )
                    Spacer(Modifier.width(8.dp))
                    AppText(stringResource(R.string.sumh_maps_path_apply))
                }
            }
            additionalActions()
        }
        if (rules.isEmpty()) {
            SUMHRuleEmptyState(stringResource(R.string.sumh_maps_empty))
        }
        rules.forEach { rule ->
            key(rule.targetPath) {
                SUMHRuleCard {
                    AppText(stringResource(R.string.sumh_maps_path_target), style = ZysuType.supporting,
                        color = CouiTheme.colorScheme.onSurfaceVariant)
                    AppText(rule.targetPath, fontFamily = FontFamily.Monospace, style = ZysuType.supporting,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                    AppText(stringResource(R.string.sumh_maps_path_replacement), style = ZysuType.supporting,
                        color = CouiTheme.colorScheme.onSurfaceVariant)
                    AppText(rule.replacementPath, fontFamily = FontFamily.Monospace, style = ZysuType.supporting,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        GlyphButton(
                            onClick = { originalTarget = rule.targetPath; showEditor = true },
                            enabled = canEdit,
                        ) {
                            Glyph(
                                AppGlyph.Edit,
                                stringResource(R.string.sumh_maps_path_edit_label, rule.targetPath),
                            )
                        }
                        GlyphButton(
                            onClick = { removeTarget = rule.targetPath },
                            enabled = enabled,
                        ) {
                            Glyph(
                                AppGlyph.Delete,
                                stringResource(R.string.sumh_maps_path_remove_label, rule.targetPath),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapsPathRuleImport(
    rules: List<MapsPathRule>,
    enabled: Boolean,
    onRulesChanged: (List<MapsPathRule>) -> Unit,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    var input by rememberSaveable { mutableStateOf("") }
    var allowReplace by rememberSaveable { mutableStateOf(false) }
    var pendingCandidate by remember { mutableStateOf<List<MapsPathRule>?>(null) }
    val preview = remember(input, rules) { previewSUMHMapsImport(input, rules) }
    val canSubmit = enabled && preview.canImport && (preview.replacements.isEmpty() || allowReplace)

    LaunchedEffect(rules, pendingCandidate) {
        if (pendingCandidate != null && rules == pendingCandidate) onSaved()
    }

    ModalPanel(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = 24.dp).widthIn(max = 560.dp).fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        heading = { AppText(stringResource(R.string.sumh_maps_import_title)) },
        body = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppText(stringResource(R.string.sumh_maps_import_format), style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant)
                FormField(
                    value = input,
                    onValueChange = { input = it; pendingCandidate = null; allowReplace = false },
                    label = { AppText(stringResource(R.string.sumh_maps_import_input)) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    minLines = 5,
                    maxLines = 9,
                    textStyle = ZysuType.supporting.copy(fontFamily = FontFamily.Monospace),
                )
                AppText(stringResource(R.string.sumh_maps_import_preview, preview.additions,
                    preview.replacements.size, preview.issues.size), style = ZysuType.supporting)
                if (preview.limitExceeded) AppText(stringResource(R.string.sumh_maps_path_limit),
                    color = ZysuColors.danger, style = ZysuType.supporting)
                if (preview.budgetExceeded) AppText(stringResource(R.string.sumh_maps_path_budget),
                    color = ZysuColors.danger, style = ZysuType.supporting)
                if (!preview.hasChanges && preview.issues.isEmpty()) AppText(
                    stringResource(R.string.sumh_maps_import_empty), style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant)
                preview.issues.forEach { issue ->
                    AppText(stringResource(R.string.sumh_maps_import_line_error, issue.line,
                        stringResource(mapsImportErrorResource(issue))),
                        color = ZysuColors.danger, style = ZysuType.supporting)
                }
                if (preview.replacements.isNotEmpty()) {
                    AppText(stringResource(R.string.sumh_maps_import_replacements),
                        style = ZysuType.caption)
                    preview.replacements.forEach { rule ->
                        AppText(rule.targetPath, fontFamily = FontFamily.Monospace,
                            style = ZysuType.supporting)
                    }
                    Row(Modifier.fillMaxWidth().toggleable(value = allowReplace, enabled = enabled,
                        onValueChange = { allowReplace = it }), verticalAlignment = Alignment.CenterVertically) {
                        CheckControl(
                            checked = allowReplace,
                            onCheckedChange = null,
                            enabled = enabled,
                        )
                        AppText(stringResource(R.string.sumh_maps_import_allow_replace),
                            style = ZysuType.supporting)
                    }
                }
            }
        },
        primaryActions = {
            ActionButton(
                variant = ActionVariant.Quiet,
                onClick = {
                if (canSubmit) {
                    pendingCandidate = preview.candidate
                    onRulesChanged(preview.candidate)
                }
            },
                enabled = canSubmit,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                AppText(stringResource(R.string.sumh_maps_import_confirm))
            }
        },
        secondaryActions = {
            ActionButton(
                variant = ActionVariant.Quiet,
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                AppText(stringResource(R.string.sumh_rules_cancel))
            }
        },
    )
}

private fun mapsImportErrorResource(issue: SUMHMapsImportIssue): Int = when (issue.error) {
    SUMHMapsImportError.Format -> R.string.sumh_maps_import_format_error
    SUMHMapsImportError.TargetAbsolute, SUMHMapsImportError.ReplacementAbsolute -> R.string.sumh_maps_input_path_absolute
    SUMHMapsImportError.TargetControl, SUMHMapsImportError.ReplacementControl -> R.string.sumh_maps_path_control
    SUMHMapsImportError.TargetTooLong -> R.string.sumh_maps_path_target_length
    SUMHMapsImportError.ReplacementTooLong -> R.string.sumh_maps_input_path_length
    SUMHMapsImportError.DuplicateTarget -> R.string.sumh_maps_import_duplicate
}

@Composable
private fun MapsPathRuleEditor(
    rules: List<MapsPathRule>,
    originalTarget: String?,
    enabled: Boolean,
    onRulesChanged: (List<MapsPathRule>) -> Unit,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val original = rules.firstOrNull { it.targetPath == originalTarget }
    var target by rememberSaveable { mutableStateOf(original?.targetPath.orEmpty()) }
    var replacement by rememberSaveable { mutableStateOf(original?.replacementPath.orEmpty()) }
    var editedFields by rememberSaveable { mutableIntStateOf(0) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var pendingSubmission by rememberSaveable { mutableStateOf(false) }
    val validation = validateSUMHMapsPathRule(target, replacement,
        rules.map { it.targetPath }, originalTarget)
    val candidate = remember(rules, originalTarget, target, replacement) {
        updateSUMHMapsPathRule(rules, originalTarget, MapsPathRule(target, replacement))
    }
    val withinBudget = remember(candidate) { candidate?.let(::mapsRulesWithinBudget) == true }
    val canSave = enabled && candidate != null && candidate != rules && validation.valid && withinBudget

    // Only a refreshed saved definition closes the editor. Failed saves retain the draft.
    LaunchedEffect(rules, pendingSubmission) {
        if (pendingSubmission && MapsPathRule(target, replacement) in rules &&
            (originalTarget == null || originalTarget == target || rules.none { it.targetPath == originalTarget })) {
            onSaved()
        }
    }

    val targetFocus = remember { FocusRequester() }
    val replacementFocus = remember { FocusRequester() }
    fun submit() {
        if (!enabled || candidate == null || candidate == rules) return
        submitted = true
        if (!validation.valid || !withinBudget) {
            if (validation.targetError != null || validation.duplicateTarget) targetFocus.requestFocus()
            else replacementFocus.requestFocus()
            return
        }
        pendingSubmission = true
        onRulesChanged(requireNotNull(candidate))
    }
    ModalPanel(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = 24.dp).widthIn(max = 560.dp).fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        heading = { AppText(stringResource(if (originalTarget == null) R.string.sumh_maps_path_add else R.string.sumh_maps_path_edit)) },
        body = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppText(stringResource(R.string.sumh_maps_path_hint), style = ZysuType.supporting)
                val targetError = if (submitted || editedFields and 1 != 0) {
                    if (validation.duplicateTarget) R.string.sumh_maps_path_duplicate
                    else mapsPathErrorResource(validation.targetError, target = true)
                } else null
                val replacementError = if (submitted || editedFields and 2 != 0)
                    mapsPathErrorResource(validation.replacementError, target = false) else null
                FormField(
                    value = target,
                    onValueChange = { target = it; editedFields = editedFields or 1; pendingSubmission = false },
                    label = { AppText(stringResource(R.string.sumh_maps_path_target)) },
                    modifier = Modifier.fillMaxWidth().focusRequester(targetFocus),
                    enabled = enabled,
                    singleLine = true,
                    isError = targetError != null,
                    supportingText = targetError?.let { error -> { AppText(stringResource(error)) } },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { replacementFocus.requestFocus() }),
                )
                FormField(
                    value = replacement,
                    onValueChange = { replacement = it; editedFields = editedFields or 2; pendingSubmission = false },
                    label = { AppText(stringResource(R.string.sumh_maps_path_replacement)) },
                    modifier = Modifier.fillMaxWidth().focusRequester(replacementFocus),
                    enabled = enabled,
                    singleLine = true,
                    isError = replacementError != null,
                    supportingText = replacementError?.let { error -> { AppText(stringResource(error)) } },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                )
                if (validation.limitReached) AppText(stringResource(R.string.sumh_maps_path_limit), color = ZysuColors.danger)
                if (candidate == null) AppText(stringResource(R.string.sumh_maps_path_missing), color = ZysuColors.danger)
                else if (!withinBudget) AppText(stringResource(R.string.sumh_maps_path_budget), color = ZysuColors.danger)
            }
        },
        primaryActions = {
            ActionButton(
                variant = ActionVariant.Quiet,
                onClick = { submit() },
                enabled = canSave,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                AppText(stringResource(R.string.sumh_rules_save))
            }
        },
        secondaryActions = {
            ActionButton(
                variant = ActionVariant.Quiet,
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                AppText(stringResource(R.string.sumh_rules_cancel))
            }
        },
    )
}

private fun mapsPathErrorResource(error: SUMHMapsPathError?, target: Boolean): Int? = when (error) {
    SUMHMapsPathError.AbsolutePath -> R.string.sumh_maps_input_path_absolute
    SUMHMapsPathError.ControlCharacter -> R.string.sumh_maps_path_control
    SUMHMapsPathError.TooLong -> if (target) R.string.sumh_maps_path_target_length else R.string.sumh_maps_input_path_length
    null -> null
}
