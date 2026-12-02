package com.zying.zysu.ui.screen.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.R
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.theme.ZysuColors
import com.zying.zysu.ui.theme.ZysuType

internal val HomeMaxWidth = 840.dp
internal val HomeHorizontalPadding = 16.dp

@Composable
internal fun HomeOverview(
    state: HomeOverviewState,
    onInstall: () -> Unit,
    onAuthenticate: () -> Unit,
    daemon: @Composable (Modifier) -> Unit,
    kernel: @Composable (Modifier) -> Unit,
    warnings: @Composable () -> Unit,
) {
    var detail by remember { mutableStateOf<HomeFact?>(null) }
    val status = state.status
    val palette = CouiTheme.colorScheme
    val statusColor = if (status.installed && !status.safeMode) ZysuColors.success else ZysuColors.danger
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Panel(Modifier.fillMaxWidth(), color = palette.card) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Glyph(CouiIcons.Filled.ShieldCheck, null, Modifier.size(32.dp), tint = statusColor)
                AppText(status.title, style = ZysuType.pageTitle)
                status.version?.let { version ->
                    Item(contentPadding = PaddingValues(vertical = 4.dp), onClick = { detail = version },
                        title = { AppText(version.value, style = ZysuType.supporting) },
                        trailing = { Glyph(CouiIcons.Outlined.Next, null, tint = palette.onSurfaceVariant) })
                }
                if (status.badges.isNotEmpty()) {
                    AppText(status.badges.joinToString(" · "), color = palette.onSurfaceVariant, style = ZysuType.caption)
                }
                if (!status.installed || status.needsAuthentication) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!status.installed) ActionButton(onClick = onInstall) { AppText(stringResource(R.string.install)) }
                        if (status.needsAuthentication) ActionButton(onClick = onAuthenticate, variant = ActionVariant.Tonal) {
                            AppText(stringResource(R.string.superkey_auth_title))
                        }
                    }
                }
            }
        }
        val fontScale = LocalDensity.current.fontScale
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 600.dp && fontScale < 1.3f) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    daemon(Modifier.weight(1f)); kernel(Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    daemon(Modifier.fillMaxWidth()); kernel(Modifier.fillMaxWidth())
                }
            }
        }
        warnings()
        Group(modifier = Modifier.padding(bottom = 8.dp), title = stringResource(R.string.home_device_model)) {
            val facts = if (state.showBuildDetails) state.facts + state.buildFacts else state.facts
            facts.forEachIndexed { index, fact ->
                if (index > 0) Divider()
                Item(
                    title = { AppText(fact.label, style = ZysuType.heading) },
                    summary = { AppText(fact.summary, color = palette.onSurfaceVariant, style = ZysuType.supporting, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    onClick = { detail = fact },
                    trailing = { Glyph(CouiIcons.Outlined.Next, null, tint = palette.onSurfaceVariant) },
                )
            }
        }
    }
    var shown by remember { mutableStateOf<HomeFact?>(null) }
    detail?.let { selected -> SideEffect { shown = selected } }
    val fact = detail ?: shown
    if (fact != null) ManagerDialog(
        title = fact.label,
        visible = detail != null,
        onDismissRequest = { detail = null },
        primary = CouiDialogAction(stringResource(android.R.string.ok), { detail = null }),
    ) {
        SelectionContainer { AppText(fact.value, Modifier.padding(bottom = 16.dp)) }
    }
}
