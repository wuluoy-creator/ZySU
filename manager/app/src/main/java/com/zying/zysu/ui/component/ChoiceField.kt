package com.zying.zysu.ui.component

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiSingleChoiceItem
import com.itos.coui.dialog.SingleChoiceDialog
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.Item
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.theme.ZysuType

@Composable
fun <T : Any> ChoiceField(
    title: String,
    options: List<Pair<T, String>>,
    selected: T?,
    currentLabel: String? = null,
    summary: String? = null,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    onSelect: (T) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val current = currentLabel ?: options.firstOrNull { it.first == selected }?.second
    Item(
        enabled = enabled && options.isNotEmpty(), onClick = { open = true },
        icon = icon?.let { { Glyph(it, null) } },
        summary = if (current != null || summary != null) ({
            current?.let { AppText(it, style = ZysuType.supporting, color = CouiTheme.colorScheme.accentOnSurface) }
            summary?.let { AppText(it, style = ZysuType.supporting, color = CouiTheme.colorScheme.onSurfaceVariant) }
        }) else null,
        trailing = { Glyph(CouiIcons.Outlined.Next, null) },
        title = { AppText(title, style = ZysuType.heading) },
    )
    if (options.isNotEmpty()) SingleChoiceDialog(
        visible = open && enabled, title = title,
        items = options.map { (value, label) -> CouiSingleChoiceItem(value, label) },
        selectedValue = selected, onItemSelected = { value -> open = false; onSelect(value) },
        onDismissRequest = { open = false },
        actionRows = listOf(listOf(CouiDialogAction(stringResource(android.R.string.cancel), { open = false }))),
    )
}
