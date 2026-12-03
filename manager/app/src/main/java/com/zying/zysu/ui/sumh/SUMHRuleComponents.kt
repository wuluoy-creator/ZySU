package com.zying.zysu.ui.sumh

import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
/** Shared surfaces and spacing for hidden paths, Kstat and Maps rules. */
@Composable
internal fun SUMHRuleOverview(
    title: String,
    headingActions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AppText(
                title,
                Modifier.weight(1f).padding(vertical = 8.dp).semantics { heading() },
                style = ZysuType.heading,
                fontWeight = FontWeight.SemiBold,
                color = CouiTheme.colorScheme.accent,
            )
            headingActions?.invoke(this)
        }
        Panel(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
internal fun SUMHRuleCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Panel(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
internal fun SUMHRuleActions(content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
internal fun SUMHRuleEmptyState(message: String) {
    SUMHRuleCard {
        AppText(message, style = ZysuType.supporting, color = CouiTheme.colorScheme.onSurfaceVariant)
    }
}
