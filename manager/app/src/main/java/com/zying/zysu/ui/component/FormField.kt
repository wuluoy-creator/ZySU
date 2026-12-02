package com.zying.zysu.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.itos.coui.shape.CouiShape
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.theme.ZysuColors
import com.zying.zysu.ui.theme.ZysuType

@Composable
fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    isError: Boolean = false,
    textStyle: TextStyle = ZysuType.body,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val source = remember { MutableInteractionSource() }
    val colors = CouiTheme.colorScheme
    BasicTextField(
        value, onValueChange, modifier, enabled = enabled, readOnly = readOnly,
        textStyle = textStyle.copy(color = if (enabled) colors.onSurface else colors.onSurfaceVariant),
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        singleLine = singleLine, minLines = minLines, maxLines = maxLines,
        visualTransformation = visualTransformation, interactionSource = source,
        cursorBrush = SolidColor(colors.accent),
        decorationBox = { inner -> FieldDecoration(source, isError, value.isEmpty(), label, placeholder, supportingText, leadingIcon, trailingIcon, inner) },
    )
}

@Composable
fun FormField(
    value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier, label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null, supportingText: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null,
    singleLine: Boolean = false, minLines: Int = 1, maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    enabled: Boolean = true, readOnly: Boolean = false, isError: Boolean = false,
    textStyle: TextStyle = ZysuType.body, keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val source = remember { MutableInteractionSource() }
    val colors = CouiTheme.colorScheme
    BasicTextField(
        value, onValueChange, modifier, enabled = enabled, readOnly = readOnly,
        textStyle = textStyle.copy(color = if (enabled) colors.onSurface else colors.onSurfaceVariant),
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        singleLine = singleLine, minLines = minLines, maxLines = maxLines,
        visualTransformation = visualTransformation, interactionSource = source,
        cursorBrush = SolidColor(colors.accent),
        decorationBox = { inner -> FieldDecoration(source, isError, value.text.isEmpty(), label, placeholder, supportingText, leadingIcon, trailingIcon, inner) },
    )
}

@Composable
private fun FieldDecoration(
    source: MutableInteractionSource, isError: Boolean, empty: Boolean,
    label: (@Composable () -> Unit)?, placeholder: (@Composable () -> Unit)?,
    supportingText: (@Composable () -> Unit)?, leadingIcon: (@Composable () -> Unit)?,
    trailingIcon: (@Composable () -> Unit)?, inner: @Composable () -> Unit,
) {
    val focused by source.collectIsFocusedAsState()
    val colors = CouiTheme.colorScheme
    val edge = if (isError) ZysuColors.danger else if (focused) colors.accent else colors.outlineVariant
    val shape = remember { CouiShape(16.dp) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().clip(shape).background(colors.card).border(1.dp, edge, shape)
            .heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            leadingIcon?.invoke()
            Column(Modifier.weight(1f)) {
                if (label != null) AppTextStyle(ZysuType.caption.copy(color = colors.onSurfaceVariant), label)
                Box(Modifier.fillMaxWidth()) {
                    if (empty && placeholder != null) AppTextStyle(ZysuType.body.copy(color = colors.onSurfaceVariant), placeholder)
                    inner()
                }
            }
            trailingIcon?.invoke()
        }
        if (supportingText != null) AppTextStyle(ZysuType.supporting.copy(color = if (isError) edge else colors.onSurfaceVariant), supportingText)
    }
}
