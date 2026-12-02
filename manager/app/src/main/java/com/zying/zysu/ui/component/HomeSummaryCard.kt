package com.zying.zysu.ui.component

import com.itos.coui.shape.CouiShape
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zying.zysu.R

/** A compact, fully tappable summary; its details live in a native dialog. */
@Composable
internal fun HomeSummaryCard(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    description: String? = null,
    supportingText: String? = null,
    descriptionColor: Color = Color.Unspecified,
) {
    Panel(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 136.dp),
        shape = CouiPageDefaults.shape,
        color = CouiTheme.colorScheme.card,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                HomeCardIcon(icon)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    AppText(title, style = ZysuType.heading)
                    if (!subtitle.isNullOrBlank()) {
                        AppText(
                            subtitle,
                            style = ZysuType.supporting,
                            color = CouiTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (!description.isNullOrBlank()) {
                AppText(
                    description,
                    style = ZysuType.supporting,
                    color = if (descriptionColor == Color.Unspecified) CouiTheme.colorScheme.onSurfaceVariant else descriptionColor,
                )
            }
            if (!supportingText.isNullOrBlank()) {
                AppText(
                    supportingText,
                    style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Decorative icon treatment shared by the three home status cards. */
@Composable
internal fun HomeCardIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = CouiTheme.colorScheme.accent,
    containerColor: Color = CouiTheme.colorScheme.container,
) {
    GlyphTile(
        icon = icon,
        modifier = modifier,
        tint = tint,
    )
}

/** Small title treatment for the tappable half-width home cards. */
@Composable
internal fun HomeStatusCardHeader(
    title: String,
    description: String,
    icon: ImageVector,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth().heightIn(min = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        SurfaceBox(
            modifier = Modifier.size(32.dp),
            shape = CouiShape(12.dp),
            color = CouiTheme.colorScheme.container,
            contentColor = if (enabled) CouiTheme.colorScheme.accent else CouiTheme.colorScheme.onSurfaceVariant,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Glyph(
                    icon,
                    null,
                    Modifier.size(20.dp),
                )
            }
        }
        AppText(
            title,
            modifier = Modifier.clearAndSetSemantics {
                heading()
                contentDescription = description
            },
            style = ZysuType.heading,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Shared rhythm keeps real service cards aligned in pairs and compact when stacked. */
@Composable
internal fun HomeServiceCardContent(
    title: String,
    description: String,
    icon: ImageVector,
    enabled: Boolean,
    tag: String,
    value: @Composable () -> Unit,
    status: @Composable () -> Unit,
    centerStatusGroup: Boolean = false,
    supporting: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        Modifier.fillMaxWidth().then(if (centerStatusGroup) Modifier.fillMaxHeight() else Modifier).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, if (centerStatusGroup) Alignment.CenterVertically else Alignment.Top),
    ) {
        HomeStatusCardHeader(title, description, icon, enabled, Modifier.testTag("service-$tag-header"))
        if (centerStatusGroup) {
            // Keep related Grid information together, including when the version is hidden.
            status()
            value()
        } else {
            value()
            status()
        }
        supporting()
    }
}

/** Only the paired Grid's right column uses compact service cards. */
internal val LocalCompactHomeServices = staticCompositionLocalOf { false }

@Composable
internal fun HomeCompactServiceContent(
    title: String,
    description: String,
    icon: ImageVector,
    enabled: Boolean,
    tag: String,
    label: String,
    value: String,
    valueDescription: String,
    onDetails: () -> Unit,
    status: @Composable () -> Unit,
    supporting: @Composable ColumnScope.() -> Unit = {},
) {
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.heightIn(min = 24.dp).testTag("service-$tag-header")
                    .clearAndSetSemantics { heading(); contentDescription = description },
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(
                        icon,
                        null,
                        Modifier.size(20.dp),
                        tint = if (enabled) CouiTheme.colorScheme.accent else CouiTheme.colorScheme.onSurfaceVariant,
                    )
                    AppText(title, style = ZysuType.heading, fontWeight = FontWeight.SemiBold)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppText(label, Modifier.weight(1f, fill = false), style = ZysuType.caption,
                        color = CouiTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    AppText(value, Modifier.weight(1f), style = ZysuType.supporting,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            GlyphButton(
                onClick = onDetails,
                modifier = Modifier.size(48.dp).testTag("service-$tag-value")
                .semantics { contentDescription = valueDescription },
            ) {
                Glyph(
                    AppGlyph.Info,
                    null,
                    Modifier.size(16.dp),
                    tint = CouiTheme.colorScheme.accent,
                )
            }
        }
        status()
        supporting()
    }
}

/** The value stays readable in narrow tiles; the complete source text has its own 48 dp action. */
@Composable
internal fun HomeServiceValueRow(
    label: String,
    value: String,
    description: String,
    tag: String,
    onDetails: () -> Unit,
) {
    ActionButton(
        variant = ActionVariant.Quiet,
        onClick = onDetails,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("service-$tag-value")
            .semantics { contentDescription = description },
        // This inset information row has two lines; a pill clips the leading glyphs at large text.
        shape = RectangleShape,
        contentPadding = PaddingValues(0.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            AppText(label, style = ZysuType.caption,
                color = CouiTheme.colorScheme.onSurfaceVariant)
            AppText(value, style = ZysuType.supporting, color = CouiTheme.colorScheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Glyph(
            AppGlyph.Info,
            stringResource(R.string.home_layout_details),
            Modifier.size(16.dp),
        )
    }
}

@Composable
internal fun HomeServiceStatusRow(
    text: String,
    color: Color,
    tag: String,
    icon: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 24.dp).testTag("service-$tag-status")
        .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        icon()
        AppText(text, style = ZysuType.caption, color = color)
    }
}

/** One clear installation summary above a pair of compact detail tiles. */
