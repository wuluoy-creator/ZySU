package com.zying.zysu.ui.sumh

import com.itos.coui.layout.Divider
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.zying.zysu.R
import com.zying.zysu.ui.screen.home.compactHomeValue
import com.zying.zysu.ui.sumh.util.SUMHUiAdapter as Controller
import com.zying.zysu.ui.sumh.util.SUMHManager
import com.zying.zysu.ui.viewmodel.HomeViewModel

/** Home owns the manager/version guard and its existing pull-to-refresh trigger. */
@Composable
internal fun HomeSUMHCard(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel,
    refreshKey: Long,
) {
    val canReadStatus = viewModel.systemStatus.isManager && viewModel.systemStatus.ksuVersion != null
    val revision by SUMHManager.revision.collectAsState()
    LaunchedEffect(canReadStatus, refreshKey, revision) {
        if (canReadStatus) viewModel.refreshSumhCard()
    }
    val loaded = viewModel.sumhStatus.takeIf { canReadStatus }
    val loading = canReadStatus && viewModel.isSumhLoading
    val loadError = viewModel.sumhLoadError?.takeIf { canReadStatus }?.let {
        stringResource(R.string.sumh_toast_load_error,
            it.message ?: stringResource(R.string.home_ksud_daemon_unknown))
    }

    SUMHStatusSummaryCard(
        modifier = modifier,
        status = loaded?.status,
        version = loaded?.version,
        systemInfo = loaded?.system,
        loading = loading,
        loadError = loadError,
        unavailableReason = if (canReadStatus) null else stringResource(R.string.home_sumh_requires_manager),
        refreshEnabled = canReadStatus && !loading,
        onRefresh = { if (canReadStatus && !loading) viewModel.refreshSumhCard(force = true) },
    )
}

/** Compact home status; the dedicated status page can also show inline runtime details. */
@Composable
internal fun SUMHStatusSummaryCard(
    status: Controller.SUMHStatus?,
    version: String?,
    systemInfo: Controller.SystemInfo?,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    loadError: String? = null,
    unavailableReason: String? = null,
    refreshEnabled: Boolean = true,
    includeRuntimeDetails: Boolean = false,
    includeKernel: Boolean = false,
) {
    val colors = CouiTheme.colorScheme
    val warning = if (systemInfo?.sumhMismatch == true) {
        systemInfo.mismatchMessage ?: stringResource(R.string.sumh_mismatch_default)
    } else null
    val hasWarning = loadError != null || warning != null || status in setOf(
        Controller.SUMHStatus.KERNEL_TOO_OLD,
        Controller.SUMHStatus.MODULE_TOO_OLD,
    )
    val available = status == Controller.SUMHStatus.AVAILABLE && !hasWarning && unavailableReason == null
    val statusText = when {
        unavailableReason != null -> unavailableReason
        loading -> stringResource(R.string.home_status_loading)
        loadError != null -> stringResource(R.string.home_status_load_failed)
        status == Controller.SUMHStatus.KERNEL_TOO_OLD -> stringResource(R.string.sumh_status_kernel_too_old)
        status == Controller.SUMHStatus.MODULE_TOO_OLD -> stringResource(R.string.sumh_status_module_too_old)
        warning != null -> stringResource(R.string.home_status_protocol_mismatch)
        status == Controller.SUMHStatus.NOT_PRESENT -> stringResource(R.string.sumh_status_not_present)
        available -> stringResource(when (systemInfo?.viewsEnabled) {
            true -> R.string.home_sumh_views_on
            false -> R.string.home_sumh_views_off
            null -> R.string.home_sumh_views_unknown
        })
        else -> stringResource(R.string.home_ksud_daemon_unknown)
    }
    val statusColor = when {
        loading || unavailableReason != null -> colors.onSurfaceVariant
        hasWarning -> ZysuColors.danger
        available && systemInfo?.viewsEnabled == true -> colors.accent
        else -> colors.onSurfaceVariant
    }
    // The source returns the SUMH kernel protocol, not a release or daemon version.
    val protocol = version?.takeUnless {
        it.isBlank() || it == "0" || it == "-" || it == "—" || it.equals("unknown", ignoreCase = true)
    }
    val protocolDescription = stringResource(
        R.string.home_sumh_protocol_description,
        protocol ?: stringResource(R.string.home_ksud_daemon_unknown),
    )
    val refreshLabel = when {
        loading -> stringResource(R.string.home_status_loading)
        unavailableReason != null -> unavailableReason
        else -> stringResource(R.string.home_sumh_refresh)
    }
    val titleDescription = stringResource(R.string.sumh_kernel_title)
    val bootMount = systemInfo?.bootMount?.takeUnless { loading || loadError != null || unavailableReason != null }
    val bootMountText = bootMount?.let {
        stringResource(when (it.state) {
            "completed" -> R.string.sumh_boot_mount_completed
            "partial" -> R.string.sumh_boot_mount_partial
            "skipped" -> R.string.sumh_boot_mount_skipped
            else -> R.string.sumh_boot_mount_failed
        })
    }
    val failureDetails = if (status == Controller.SUMHStatus.KERNEL_TOO_OLD ||
        status == Controller.SUMHStatus.MODULE_TOO_OLD
    ) loadError else loadError ?: warning
    var showFailureDetails by rememberSaveable(failureDetails) { mutableStateOf(false) }
    var showProtocolDetails by rememberSaveable(protocolDescription) { mutableStateOf(false) }
    val canRefresh = refreshEnabled && !loading && unavailableReason == null
    HomeServiceCard(
        title = "SUMH",
        icon = AppGlyph.Memory,
        tag = "sumh",
        label = stringResource(R.string.service_card_protocol),
        value = protocol?.let { compactHomeValue(it, 24) } ?: "—",
        status = statusText,
        statusColor = statusColor,
        actionLabel = refreshLabel,
        detailsLabel = homeServiceDetailsLabel("SUMH"),
        enabled = canRefresh,
        onClick = onRefresh,
        onDetails = { showProtocolDetails = true },
        statusIcon = {
            if (loading) {
                ActivityIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            } else Glyph(
                when {
                    unavailableReason != null -> AppGlyph.Lock
                    hasWarning -> AppGlyph.Warning
                    available && systemInfo?.viewsEnabled == true -> AppGlyph.Visibility
                    available && systemInfo?.viewsEnabled == false -> AppGlyph.VisibilityOff
                    available -> AppGlyph.Layers
                    else -> AppGlyph.HelpOutline
                },
                null,
                Modifier.size(16.dp),
                tint = statusColor,
            )
        },
        modifier = modifier,
    ) {
        if (bootMount != null && bootMountText != null) {
            AppText(bootMountText, style = ZysuType.caption,
                color = if (bootMount.state == "failed" || bootMount.state == "partial")
                    ZysuColors.danger else colors.onSurfaceVariant)
        }
        if (includeRuntimeDetails) {
            if (!loading && unavailableReason == null && failureDetails != null) {
                Column {
                    ActionButton(
                        variant = ActionVariant.Quiet,
                        onClick = { showFailureDetails = !showFailureDetails },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        contentPadding = PaddingValues(vertical = 6.dp),
                    ) {
                        AppText(
                            stringResource(if (showFailureDetails) R.string.home_sumh_hide_error else R.string.home_sumh_show_error),
                            Modifier.weight(1f),
                            style = ZysuType.caption,
                        )
                        Glyph(
                            if (showFailureDetails) AppGlyph.KeyboardArrowUp else AppGlyph.KeyboardArrowDown,
                            null,
                            Modifier.size(20.dp),
                        )
                    }
                    if (showFailureDetails) {
                        SelectionContainer { AppText(failureDetails, style = ZysuType.supporting, color = ZysuColors.danger) }
                    }
                }
            }
            if (!loading && loadError == null && unavailableReason == null && systemInfo != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Divider(color = colors.outlineVariant)
                    SUMHRuntimeDetails(systemInfo, includeKernel)
                }
            }
        }
    }
    if (showProtocolDetails) {
        ManagerDialog(
            title = titleDescription,
            onDismissRequest = { showProtocolDetails = false },
            primary = CouiDialogAction(stringResource(android.R.string.ok), { showProtocolDetails = false }),
        ) {
            SelectionContainer {
                val mountDetail = bootMount?.let {
                    listOfNotNull(bootMountText, it.owner.takeIf(String::isNotBlank),
                        it.detail.takeIf(String::isNotBlank)).joinToString("\n")
                }
                AppText(listOfNotNull(protocolDescription, mountDetail, failureDetails, unavailableReason)
                    .distinct().joinToString("\n\n"))
            }
        }
    }
}

@Composable
private fun SUMHRuntimeDetails(systemInfo: Controller.SystemInfo, includeKernel: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (includeKernel) {
            RuntimeInfo(stringResource(R.string.sumh_info_kernel), systemValueText(systemInfo.kernel), monospace = true)
        }
        if (systemInfo.hooks.isNotBlank()) {
            RuntimeInfo(stringResource(R.string.sumh_kernel_hooks), systemInfo.hooks, monospace = true)
        }
    }
}

@Composable
private fun RuntimeInfo(label: String, value: String, monospace: Boolean = false) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AppText(label, style = ZysuType.caption, color = CouiTheme.colorScheme.onSurfaceVariant)
        AppText(
            value,
            style = ZysuType.supporting,
            fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
        )
    }
}

@Composable
private fun systemValueText(value: String): String = when {
    value.equals("none", ignoreCase = true) -> stringResource(R.string.sumh_mount_mode_none)
    value.isBlank() || value.equals("unknown", ignoreCase = true) || value == "-" || value == "—" -> stringResource(R.string.home_ksud_daemon_unknown)
    else -> value
}
