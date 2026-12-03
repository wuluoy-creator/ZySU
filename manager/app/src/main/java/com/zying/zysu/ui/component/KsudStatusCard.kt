package com.zying.zysu.ui.component

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.R
import com.zying.zysu.integrity.KsudIntegrityStatus
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.screen.home.homeReleaseLabel
import com.zying.zysu.ui.theme.ZysuColors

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
    var showVersionDetails by remember { mutableStateOf(false) }
    HomeServiceCard(
        title = "KSUD",
        icon = AppGlyph.Terminal,
        tag = "ksud",
        label = stringResource(R.string.service_card_version),
        value = version?.let(::homeReleaseLabel) ?: stringResource(R.string.home_ksud_daemon_unknown),
        status = status,
        statusColor = statusColor,
        actionLabel = syncLabel,
        detailsLabel = homeServiceDetailsLabel("KSUD"),
        enabled = canSync,
        onClick = onSync,
        onDetails = { showVersionDetails = true },
        statusIcon = {
            if (loading || syncing) {
                ActivityIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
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
        },
        modifier = modifier,
    )
    if (showVersionDetails) {
        ManagerDialog(
            title = titleDescription,
            onDismissRequest = { showVersionDetails = false },
            primary = CouiDialogAction(stringResource(android.R.string.ok), { showVersionDetails = false }),
        ) {
            SelectionContainer { AppText(listOfNotNull(versionDescription, syncUnavailableReason).joinToString("\n\n")) }
        }
    }
}
