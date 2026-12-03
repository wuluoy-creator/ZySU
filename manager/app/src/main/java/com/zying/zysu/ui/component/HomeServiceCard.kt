package com.zying.zysu.ui.component

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.R
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.ZysuType

@Composable
internal fun HomeServiceCard(
    title: String,
    icon: ImageVector,
    tag: String,
    label: String,
    value: String,
    status: String,
    statusColor: Color,
    actionLabel: String,
    detailsLabel: String,
    enabled: Boolean,
    onClick: () -> Unit,
    onDetails: () -> Unit,
    statusIcon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = CouiTheme.colorScheme
    Panel(
        modifier = modifier.heightIn(min = 104.dp).semantics {
            onClick(label = actionLabel, action = null)
            stateDescription = status
        },
        enabled = enabled,
        onClick = onClick,
        contentPadding = PaddingValues(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FlowRow(
                Modifier.weight(1f).testTag("service-$tag-header").semantics(mergeDescendants = true) { heading() },
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(icon, null, Modifier.size(20.dp), tint = colors.accent)
                AppText(title, style = ZysuType.heading)
            }
            GlyphButton(onClick = onDetails, modifier = Modifier.testTag("service-$tag-info")) {
                Glyph(AppGlyph.Info, detailsLabel, Modifier.size(18.dp), tint = colors.accent)
            }
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(end = 4.dp).testTag("service-$tag-value"),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            AppText(label, style = ZysuType.caption, color = colors.onSurfaceVariant)
            AppText(value, style = ZysuType.supporting, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(
            Modifier.fillMaxWidth().padding(end = 4.dp).heightIn(min = 24.dp).testTag("service-$tag-status")
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            statusIcon()
            AppText(status, style = ZysuType.caption, color = statusColor)
        }
        content()
    }
}

@Composable
internal fun homeServiceDetailsLabel(title: String): String =
    stringResource(R.string.service_card_details, title)
