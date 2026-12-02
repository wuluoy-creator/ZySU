package com.zying.zysu.ui.sumh

import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.zying.zysu.R
import com.zying.zysu.ui.sumh.util.SUMHManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun SUMHMountConfigDialog(
    moduleId: String,
    moduleName: String,
    initialInfo: SUMHManager.ModuleInfo?,
    sumhAvailable: Boolean,
    globalMode: String,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onSave: suspend (String, String) -> Unit = { id, mode -> SUMHManager.saveModuleMode(id, mode) },
) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val initialMode = initialInfo?.mode ?: "auto"
    var selectedMode by rememberSaveable(moduleId) { mutableStateOf(initialMode) }
    var error by rememberSaveable(moduleId) { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    val modeLabels = mapOf(
        "auto" to stringResource(R.string.sumh_mount_mode_auto),
        "sumh" to stringResource(R.string.sumh_mount_mode_sumh),
        "overlay" to stringResource(R.string.sumh_mount_mode_overlay),
        "magic" to stringResource(R.string.sumh_mount_mode_magic),
        "none" to stringResource(R.string.sumh_mount_mode_none),
    )
    val selectableModes = SUMHManager.mountModes.filter { it != "sumh" || sumhAvailable || it == initialMode }
    val canSave = !isSaving && selectedMode != initialMode && (selectedMode != "sumh" || sumhAvailable)

    ModalPanel(
        onDismissRequest = { if (!isSaving) onDismiss() },
        modifier = Modifier.padding(horizontal = 24.dp).widthIn(max = 560.dp).fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        heading = {
            Column {
                AppText(stringResource(R.string.sumh_mount_config))
                AppText(moduleName, style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant)
            }
        },
        body = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                error?.let { AppText(it, color = ZysuColors.danger) }
                if (globalMode != "auto") AppText(
                    stringResource(R.string.sumh_global_override, modeLabels[globalMode] ?: globalMode),
                    style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
                AppText(stringResource(R.string.sumh_mount_mode), style = ZysuType.heading)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    selectableModes.forEach { mode ->
                        ChoicePill(
                            selected = selectedMode == mode,
                            onClick = { selectedMode = mode; error = null },
                            enabled = !isSaving && (mode != "sumh" || sumhAvailable),
                            label = { AppText(modeLabels[mode] ?: mode) },
                            leadingIcon = {
                                Glyph(
                                    if (selectedMode == mode) AppGlyph.Check else when (mode) {
                                        "sumh" -> AppGlyph.Memory
                                        "overlay" -> AppGlyph.Layers
                                        "magic" -> AppGlyph.AutoFixHigh
                                        "none" -> AppGlyph.Block
                                        else -> AppGlyph.Settings
                                    },
                                    null,
                                    Modifier.size(18.dp),
                                )
                            },
                        )
                    }
                }
                AppText(stringResource(R.string.sumh_module_rules_reboot),
                    style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant)
            }
        },
        primaryActions = {
            ActionButton(
                onClick = {
                if (!canSave) return@ActionButton
                val mode = selectedMode
                isSaving = true
                scope.launch {
                    try {
                        onSave(moduleId, mode)
                        onSaved()
                    } catch (failure: Exception) {
                        if (failure is CancellationException) throw failure
                        error = failure.message ?: resources.getString(R.string.operation_failed)
                    } finally {
                        isSaving = false
                    }
                }
            },
                enabled = canSave,
            ) { AppText(stringResource(android.R.string.ok)) }
        },
        secondaryActions = {
            ActionButton(
                variant = ActionVariant.Quiet,
                enabled = !isSaving,
                onClick = onDismiss,
            ) {
                AppText(stringResource(android.R.string.cancel))
            }
        },
    )
}
