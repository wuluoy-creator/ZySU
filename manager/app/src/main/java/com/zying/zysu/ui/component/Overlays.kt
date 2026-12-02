package com.zying.zysu.ui.component

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog
import com.itos.coui.menu.CouiMenuAnchor
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.sheet.BottomSheet
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.theme.ZysuType

@Composable
fun ManagerDialog(
    title: String,
    primary: CouiDialogAction,
    onDismissRequest: () -> Unit,
    visible: Boolean = true,
    secondary: CouiDialogAction? = null,
    message: String? = null,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val backdrop = rememberCouiWindowBackdrop()
    Dialog(
        visible = visible, title = title, message = message,
        confirmAction = primary, dismissAction = secondary, onDismissRequest = onDismissRequest,
        properties = properties,
        backdrop = backdrop,
        material = if (backdrop != null && CouiDialogDefaults.isMaterialSupported()) CouiDialogDefaults.material(CouiTheme.isDark) else null,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), content = content)
    }
}

/** A COUI sheet for composite editors, with a pinned action area. */
@Composable
fun ModalPanel(
    onDismissRequest: () -> Unit,
    primaryActions: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    secondaryActions: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    heading: (@Composable () -> Unit)? = null,
    body: (@Composable () -> Unit)? = null,
    visible: Boolean = true,
    properties: DialogProperties = DialogProperties(),
    panelColor: Color = CouiTheme.colorScheme.surface,
) {
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.68f).dp
    AppSheet(visible, onDismissRequest = { if (properties.dismissOnBackPress || properties.dismissOnClickOutside) onDismissRequest() },
        modifier = modifier,
        outsideDismiss = properties.dismissOnClickOutside,
        draggable = properties.dismissOnClickOutside,
        surface = panelColor,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (heading != null || leading != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    leading?.invoke()
                    if (heading != null) AppTextStyle(ZysuType.pageTitle, heading)
                }
            }
            if (body != null) {
                // Measure the footer before constraining the scrollable body to the remaining height.
                Box(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = maxHeight)) {
                    body()
                }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                secondaryActions?.invoke()
                primaryActions()
            }
        }
    }
}

@Composable
fun AppSheet(
    visible: Boolean = true,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    outsideDismiss: Boolean = true,
    draggable: Boolean = true,
    surface: Color = CouiTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = remember { mutableStateOf(visible) }
    SideEffect { state.value = visible }
    BottomSheet(
        modifier = modifier, visible = state, onDismissRequest = onDismissRequest,
        dismissOnClickOutside = outsideDismiss, draggable = draggable, showDragHandle = draggable,
        scrollableContent = false,
        colors = CouiDialogDefaults.themeColors().copy(surface = surface),
        content = content,
    )
}

@Composable
fun ActionMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    anchor: CouiMenuAnchor? = null,
    offset: DpOffset = DpOffset.Zero,
    entries: @Composable MutableList<CouiMenuItem<() -> Unit>>.() -> Unit,
) {
    val items = mutableListOf<CouiMenuItem<() -> Unit>>().apply { entries() }
    if (items.isNotEmpty()) Menu(
        modifier = modifier, expanded = expanded, onDismissRequest = onDismissRequest,
        items = items, onItemClick = { it.value() }, anchor = anchor, offset = offset,
        showSelectionCheckmark = items.any { it.selected },
    )
}
