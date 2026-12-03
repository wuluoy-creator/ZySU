package com.zying.zysu.ui.screen.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Item
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.R
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.theme.rememberHomeCardArtwork
import com.zying.zysu.ui.theme.ZysuType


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
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HomeStatusCards(
            status = status,
            artwork = rememberHomeCardArtwork(),
            onInstall = onInstall,
            onVersionDetails = status.version?.let { version -> { detail = version } },
            daemon = daemon,
            kernel = kernel,
        )
        if (status.needsAuthentication) {
            ActionButton(onClick = onAuthenticate, variant = ActionVariant.Tonal) {
                AppText(stringResource(R.string.superkey_auth_title))
            }
        }
        warnings()
        PageGroup(modifier = Modifier.padding(bottom = 8.dp), title = stringResource(R.string.home_device_model)) {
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
