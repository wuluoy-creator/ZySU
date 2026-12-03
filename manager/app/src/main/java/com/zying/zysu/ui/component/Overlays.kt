package com.zying.zysu.ui.component

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog as ComposeDialog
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

/** A composite editor with a bounded body and pinned actions. */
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
    centered: Boolean = false,
) {
    val content: @Composable () -> Unit = {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = if (centered) 20.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (heading != null || leading != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    leading?.invoke()
                    if (heading != null) AppTextStyle(ZysuType.pageTitle, heading)
                }
            }
            if (body != null) {
                // Measure the footer before constraining the scrollable body to the remaining height.
                Box(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    body()
                }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                secondaryActions?.invoke()
                primaryActions()
            }
        }
    }
    if (centered) {
        if (visible) ComposeDialog(
            onDismissRequest = onDismissRequest,
            properties = DialogProperties(
                dismissOnBackPress = properties.dismissOnBackPress,
                dismissOnClickOutside = false,
                securePolicy = properties.securePolicy,
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                windowTitle = properties.windowTitle,
                windowType = properties.windowType,
                windowToken = properties.windowToken,
            ),
        ) {
            // A fixed window lets the viewport handle IME insets without resizing around the editor.
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (properties.dismissOnClickOutside) {
                    val dismiss by rememberUpdatedState(onDismissRequest)
                    Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { dismiss() } })
                }
                Box(
                    Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(horizontal = CouiDialogDefaults.horizontalMargin, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    SurfaceBox(
                        modifier = modifier.widthIn(max = 560.dp).fillMaxWidth().pointerInput(Unit) {},
                        color = panelColor,
                        shape = CouiDialogDefaults.shape,
                        content = content,
                    )
                }
            }
        }
    } else {
        AppSheet(
            onDismissRequest = { if (properties.dismissOnBackPress || properties.dismissOnClickOutside) onDismissRequest() },
            modifier = modifier,
            visible = visible,
            outsideDismiss = properties.dismissOnClickOutside,
            draggable = properties.dismissOnClickOutside,
            surface = panelColor,
        ) { content() }
    }
}

@Composable
fun AppSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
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
