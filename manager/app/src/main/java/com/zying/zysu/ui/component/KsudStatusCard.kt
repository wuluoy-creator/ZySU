package com.zying.zysu.ui.component

import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import android.content.res.Configuration
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.zying.zysu.R
import com.zying.zysu.integrity.KsudIntegrityStatus
import com.zying.zysu.ui.screen.home.homeReleaseLabel

/** Tap the card to sync; status and progress remain visible alongside the version. */
@Composable
internal fun KsudStatusCard(
    bundledVersion: String?,
    installedVersion: String?,
    integrity: KsudIntegrityStatus,
    loading: Boolean,
    syncing: Boolean,
    syncResult: Boolean?,
    syncUnavailableReason: String?,
    onSync: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CouiTheme.colorScheme
    val verified = integrity == KsudIntegrityStatus.MATCH && installedVersion != null
    val mismatch = integrity == KsudIntegrityStatus.MISMATCH
    val syncFailed = syncResult == false
    val status = stringResource(when {
        syncing -> R.string.home_ksud_daemon_syncing
        loading -> R.string.home_ksud_checking
        syncFailed -> R.string.home_ksud_sync_failed
        mismatch -> R.string.home_ksud_mismatch
        verified && syncResult == true -> R.string.home_ksud_sync_success
        verified -> R.string.home_ksud_verified
        else -> R.string.home_ksud_unverified
    })
    val statusColor = when {
        syncing || loading -> colors.onSurfaceVariant
        syncFailed || mismatch -> ZysuColors.danger
        verified -> colors.accent
        else -> colors.onSurfaceVariant
    }
    val titleDescription = stringResource(R.string.home_ksud_daemon_title)
    val version = (if (verified) installedVersion else null) ?: bundledVersion
    val versionDescription = stringResource(
        if (verified) R.string.home_ksud_daemon_installed_version else R.string.home_ksud_daemon_apk_version,
        version ?: stringResource(R.string.home_ksud_daemon_unknown),
    )
    val syncLabel = if (syncing) status else syncUnavailableReason
        ?: stringResource(R.string.home_ksud_daemon_sync)
    val canSync = !loading && !syncing && syncUnavailableReason == null
    val cardColors = colors.card
    val compact = LocalCompactHomeServices.current
    var showVersionDetails by remember { mutableStateOf(false) }

    Panel(
        onClick = onSync,
        enabled = canSync,
        modifier = modifier.heightIn(min = if (compact) 100.dp else 136.dp)

            .semantics {
                onClick(label = syncLabel, action = null)
                stateDescription = if (loading || syncing) status else syncUnavailableReason ?: status
            },
        shape = CouiPageDefaults.shape,
        // Disabling the action must not fade the status information or wallpaper backing.
        color = cardColors,
    ) {
        val label = stringResource(R.string.service_card_version)
        val displayVersion = version?.let(::homeReleaseLabel) ?: stringResource(R.string.home_ksud_daemon_unknown)
        val statusContent: @Composable () -> Unit = {
            HomeServiceStatusRow(status, statusColor, "ksud") {
                if (loading || syncing) {
                    ActivityIndicator(
                        Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Glyph(
                        when {
                            syncFailed || mismatch -> AppGlyph.Warning
                            verified -> AppGlyph.CheckCircle
                            else -> AppGlyph.HelpOutline
                        },
                        null,
                        Modifier.size(16.dp),
                        tint = statusColor,
                    )
                }
            }
        }
        val supportingContent: @Composable ColumnScope.() -> Unit = {
            if (!loading && !syncing && syncUnavailableReason != null) {
                AppText(syncUnavailableReason, style = ZysuType.supporting, color = colors.onSurfaceVariant)
            }
        }
        if (compact) {
            HomeCompactServiceContent(
                title = "KSUD", description = titleDescription, icon = AppGlyph.Terminal,
                enabled = canSync, tag = "ksud", label = label, value = displayVersion,
                valueDescription = versionDescription, onDetails = { showVersionDetails = true },
                status = statusContent, supporting = supportingContent,
            )
        } else {
            HomeServiceCardContent(
                title = "KSUD", description = titleDescription, icon = AppGlyph.Terminal,
                enabled = canSync, tag = "ksud",
                value = {
                    HomeServiceValueRow(label, displayVersion, versionDescription, "ksud") { showVersionDetails = true }
                },
                status = statusContent, supporting = supportingContent,
            )
        }
    }
    if (showVersionDetails) {
        ModalPanel(
            onDismissRequest = { showVersionDetails = false },
            heading = { AppText(titleDescription) },
            body = { SelectionContainer { AppText(versionDescription, Modifier.verticalScroll(rememberScrollState())) } },
            primaryActions = { ActionButton(
                variant = ActionVariant.Quiet,
                onClick = { showVersionDetails = false },
            ) { AppText(stringResource(android.R.string.ok)) } },
        )
    }
}
