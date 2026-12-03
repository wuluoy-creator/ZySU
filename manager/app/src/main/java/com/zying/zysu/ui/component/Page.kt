package com.zying.zysu.ui.component

import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.Scaffold
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiContentColor
import com.itos.coui.topappbar.LargeTopAppBar
import com.itos.coui.topappbar.TopAppBar
import com.zying.zysu.ui.util.SnackbarController

internal val LocalPageNotice = staticCompositionLocalOf<SnackbarController?> { null }
internal val LocalPageTopBar = staticCompositionLocalOf { false }
internal val LocalTabDockPadding = staticCompositionLocalOf<PaddingValues?> { null }
internal val LocalDestinationVisible = staticCompositionLocalOf { true }

@Composable
fun Page(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: (@Composable () -> Unit)? = null,
    snackbarHost: (@Composable () -> Unit)? = null,
    containerColor: Color = CouiTheme.colorScheme.background,
    content: @Composable (PaddingValues) -> Unit,
) {
    val dockPadding = LocalTabDockPadding.current
    val notice = LocalPageNotice.current
    val active = LocalDestinationVisible.current
    val gutter = 24.dp
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = { CompositionLocalProvider(LocalPageTopBar provides true, content = topBar) },
        bottomBar = {
            Column {
                bottomBar()
                if (dockPadding != null) {
                    Spacer(Modifier.height(dockPadding.calculateBottomPadding()))
                }
            }
        },
        containerColor = containerColor,
        floatingActionButton = {
            Column(
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CompositionLocalProvider(LocalFloatingActions provides true) { floatingActionButton?.invoke() }
                if (active) {
                    if (snackbarHost != null) snackbarHost() else if (notice != null) ZysuSnackbar(notice)
                }
            }
        },
    ) { insets ->
        BoxWithConstraints(Modifier.fillMaxSize().consumeWindowInsets(insets)) {
            val direction = LocalLayoutDirection.current
            val side = ((maxWidth - 840.dp) / 2).coerceAtLeast(0.dp).let { if (it > 0.dp) it + gutter else it }
            content(PaddingValues(
                start = insets.calculateStartPadding(direction) + side,
                top = insets.calculateTopPadding(),
                end = insets.calculateEndPadding(direction) + side,
                bottom = insets.calculateBottomPadding(),
            ))
        }
    }
}

@Composable
fun PageBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    expanded: Boolean = false,
) {
    val blur = Build.VERSION.SDK_INT >= 33
    val leading: @Composable () -> Unit = { CompositionLocalProvider(LocalToolbarActions provides true, content = navigationIcon) }
    val trailing: @Composable RowScope.() -> Unit = { CompositionLocalProvider(LocalToolbarActions provides true) { actions() } }
    if (expanded) {
        LargeTopAppBar(modifier = modifier, title = title, navigationIcon = leading, actions = trailing, useCouiBlur = blur)
    } else {
        TopAppBar(modifier = modifier, title = title, navigationIcon = leading, actions = trailing, useCouiBlur = blur)
    }
}

@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier, color: Color = LocalCouiContentColor.current) {
    AppText(text, modifier.semantics { heading() }, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}