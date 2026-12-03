package com.zying.zysu.ui.component

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.itos.coui.checkbox.Checkbox
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.floatingactionbutton.Fab
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Item
import com.itos.coui.radiobutton.RadioButton
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiContentColor
import com.itos.coui.theme.LocalCouiTextStyle
import com.itos.coui.topappbar.TopAppBarButton
import com.zying.zysu.ui.theme.LocalAppBackground
import com.zying.zysu.ui.theme.ZysuColors
import com.zying.zysu.ui.theme.ZysuType

internal val LocalToolbarActions = staticCompositionLocalOf { false }
internal val LocalFloatingActions = staticCompositionLocalOf { false }

@Composable
fun Glyph(imageVector: ImageVector, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = LocalCouiContentColor.current) {
    Glyph(rememberVectorPainter(imageVector), contentDescription, modifier, tint)
}

@Composable
fun Glyph(painter: Painter, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = LocalCouiContentColor.current) {
    Image(painter, contentDescription, modifier.size(24.dp), colorFilter = if (tint.isSpecified) ColorFilter.tint(tint) else null)
}

@Composable
fun GlyphTile(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = CouiTheme.colorScheme.accent) {
    Box(modifier.size(36.dp).clip(CouiPageDefaults.shape).background(ZysuColors.accentWash), contentAlignment = Alignment.Center) {
        Glyph(icon, null, tint = tint)
    }
}

@Composable
fun GlyphButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (Build.VERSION.SDK_INT >= 34 && LocalToolbarActions.current) {
        TopAppBarButton(modifier = modifier, enabled = enabled, onClick = onClick) { content() }
    } else {
        val interaction = remember { MutableInteractionSource() }
        Box(
            modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).clip(CouiCapsuleShape)
                .couiButtonFeedback(interactionSource = interaction, enabled = enabled)
                .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
                .alpha(if (enabled) 1f else 0.38f),
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

enum class ActionVariant { Primary, Quiet, Tonal, Outline }

@Composable
fun ActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    variant: ActionVariant = ActionVariant.Primary,
    fill: Color = Color.Unspecified,
    ink: Color = Color.Unspecified,
    shape: Shape = CouiCapsuleShape,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val colors = CouiTheme.colorScheme
    val background = fill.takeOrElse {
        when (variant) {
            ActionVariant.Primary -> colors.controlAccent
            ActionVariant.Tonal -> ZysuColors.accentWash
            ActionVariant.Quiet, ActionVariant.Outline -> Color.Transparent
        }
    }
    val foreground = ink.takeOrElse {
        if (variant == ActionVariant.Primary) colors.onAccent else colors.accentOnSurface
    }
    val outline = border ?: if (variant == ActionVariant.Outline) BorderStroke(1.dp, colors.outlineVariant) else null
    val interaction = remember { MutableInteractionSource() }
    var frame = modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
        .alpha(if (enabled) 1f else 0.46f)
        .clip(shape).background(background)
    if (outline != null) frame = frame.border(outline, shape)
    CompositionLocalProvider(LocalCouiContentColor provides foreground, LocalCouiTextStyle provides ZysuType.heading) {
        Row(
            frame.couiButtonFeedback(interactionSource = interaction, enabled = enabled)
                .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(contentPadding),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
fun FloatingAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = CouiTheme.colorScheme.controlAccent,
    ink: Color = CouiTheme.colorScheme.onAccent,
    content: @Composable () -> Unit,
) {
    if (Build.VERSION.SDK_INT >= 34 && LocalFloatingActions.current) {
        Fab(
            modifier = modifier,
            onClick = onClick,
            contentColor = ink,
            // Keep the wallpaper beneath the transparent page visible around the FAB.
            foregroundComposition = LocalAppBackground.current.file != null,
            content = content,
        )
    } else {
        ActionButton(onClick = onClick, modifier = modifier.sizeIn(minWidth = 56.dp, minHeight = 56.dp), fill = color, ink = ink) { content() }
    }
}

@Composable
fun CheckControl(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    if (onCheckedChange == null) {
        Checkbox(modifier = modifier, checked = checked, enabled = enabled)
    } else {
        Box(modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange),
            contentAlignment = Alignment.Center,
        ) { Checkbox(checked = checked, enabled = enabled) }
    }
}

@Composable
fun RadioControl(selected: Boolean, onClick: (() -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    if (onClick == null) {
        RadioButton(modifier = modifier, selected = selected, enabled = enabled)
    } else {
        Box(modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { RadioButton(selected = selected, enabled = enabled) }
    }
}

@Composable
fun ChoicePill(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    fill: Color = if (selected) ZysuColors.accentWash else CouiTheme.colorScheme.card,
) {
    val source = remember { MutableInteractionSource() }
    Row(
        modifier.heightIn(min = 48.dp).clip(CouiCapsuleShape).background(fill)
            .alpha(if (enabled) 1f else 0.5f)
            .couiButtonFeedback(interactionSource = source, enabled = enabled)
            .selectable(selected, source, indication = null, enabled = enabled, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leadingIcon?.invoke()
        AppTextStyle(ZysuType.supporting, label)
        trailingIcon?.invoke()
    }
}

/** Use the library Item for a settings row with one switch target. */
@Composable
fun ToggleRow(icon: ImageVector? = null, title: String, summary: String? = null, checked: Boolean,
    enabled: Boolean = true, beta: Boolean = false, onCheckedChange: (Boolean) -> Unit) {
    val source = remember { MutableInteractionSource() }
    Item(
        modifier = Modifier.couiButtonFeedback(interactionSource = source, enabled = enabled, list = true)
            .toggleable(checked, source, null, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .alpha(if (enabled) 1f else 0.48f),
        icon = icon?.let { { Glyph(it, null) } },
        summary = summary?.let { { AppText(it, color = CouiTheme.colorScheme.onSurfaceVariant, style = ZysuType.supporting) } },
        trailing = { com.itos.coui.switch.Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        title = {
            AppText(title, style = ZysuType.heading)
            if (beta) AppText("Beta", style = ZysuType.caption, color = CouiTheme.colorScheme.accentOnSurface)
        }
    )
}

@Composable
fun ChoiceRow(title: String, selected: Boolean, onClick: () -> Unit) {
    Item(
        modifier = Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick),
        title = { AppText(title, style = ZysuType.heading) },
        trailing = { RadioButton(selected = selected) },
    )
}

/** Icon-only native floating action, with its label exposed to accessibility services. */
@Composable
fun FloatingCommand(
    onClick: () -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: @Composable () -> Unit,
) {
    val target = modifier.semantics { contentDescription = description }
    if (enabled) {
        FloatingAction(onClick = onClick, modifier = target, content = icon)
    } else {
        ActionButton(onClick = onClick, modifier = target.size(56.dp), enabled = false,
            contentPadding = PaddingValues(0.dp)) { icon() }
    }
}

@Composable
fun BatchCheckControl(state: ToggleableState, onClick: () -> Unit, enabled: Boolean = true) {
    Box(
        Modifier.size(48.dp).triStateToggleable(state, enabled = enabled, role = Role.Checkbox, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Checkbox(checked = state == ToggleableState.On, enabled = enabled)
        if (state == ToggleableState.Indeterminate) {
            val ink = CouiTheme.colorScheme.accentOnSurface
            Box(Modifier.width(10.dp).height(2.dp).clip(CouiCapsuleShape).background(ink))
        }
    }
}
