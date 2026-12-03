package com.zying.zysu.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiContentColor

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    color: Color = CouiTheme.colorScheme.card,
    shape: Shape = CouiPageDefaults.shape,
    border: BorderStroke? = null,
    contentColor: Color = CouiTheme.colorScheme.onSurface,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    var frame = modifier.fillMaxWidth().clip(shape).background(color)
    if (border != null) frame = frame.border(border, shape)
    if (onClick != null) {
        val source = remember { MutableInteractionSource() }
        frame = frame.couiButtonFeedback(interactionSource = source, enabled = enabled, list = true)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
    }
    CompositionLocalProvider(LocalCouiContentColor provides contentColor) {
        Column(frame.padding(contentPadding), verticalArrangement, horizontalAlignment, content)
    }
}

@Composable
internal fun PageGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val summaryColor = CouiTheme.colorScheme.onSurfaceVariant
    Column(modifier.fillMaxWidth().padding(top = if (title.isNullOrEmpty()) CouiPageDefaults.groupSpacing else CouiPageDefaults.categoryTopSpacing)) {
        if (!title.isNullOrEmpty()) {
            AppText(
                title,
                Modifier.padding(horizontal = CouiPageDefaults.rowPadding, vertical = 8.dp).semantics { heading() },
                style = rememberCouiTextStyle(CouiTextKind.GroupTitle),
                color = summaryColor,
            )
        }
        Panel(content = content)
        if (!footer.isNullOrEmpty()) {
            AppText(
                footer,
                Modifier.padding(horizontal = CouiPageDefaults.rowPadding, vertical = 8.dp),
                style = rememberCouiTextStyle(CouiTextKind.GroupFooter),
                color = summaryColor,
            )
        }
    }
}

@Composable
fun SurfaceBox(
    modifier: Modifier = Modifier,
    color: Color = CouiTheme.colorScheme.card,
    shape: Shape = RectangleShape,
    border: BorderStroke? = null,
    contentColor: Color = CouiTheme.colorScheme.onSurface,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var frame = modifier.clip(shape).background(color)
    if (border != null) frame = frame.border(border, shape)
    if (onClick != null) {
        val interaction = remember { MutableInteractionSource() }
        frame = frame.couiButtonFeedback(interactionSource = interaction, enabled = enabled)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
    }
    CompositionLocalProvider(LocalCouiContentColor provides contentColor) { Box(frame) { content() } }
}

@Composable
fun DetailRow(
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    leadingContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    overlineContent: (@Composable () -> Unit)? = null,
    container: Color = Color.Transparent,
) {
    Item(
        modifier = modifier.background(container),
        icon = leadingContent,
        iconSize = if (leadingContent != null) 36.dp else CouiPageDefaults.iconSize,
        title = { overlineContent?.invoke(); headlineContent() },
        summary = supportingContent,
        trailing = { trailingContent?.invoke() },
    )
}
