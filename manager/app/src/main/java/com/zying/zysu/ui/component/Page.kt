package com.zying.zysu.ui.component

import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Scaffold
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiContentColor
import com.itos.coui.theme.LocalCouiTextStyle
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.TopAppBarSurface
import com.zying.zysu.R
import com.zying.zysu.ui.theme.LocalAppBackground
import com.zying.zysu.ui.theme.appPageBackground
import com.zying.zysu.ui.util.SnackbarController

internal val LocalPageNotice = staticCompositionLocalOf<SnackbarController?> { null }
internal val LocalTabDockPadding = staticCompositionLocalOf<PaddingValues?> { null }
internal val LocalDestinationVisible = compositionLocalOf { true }

private val PageGutter = CouiPageDefaults.horizontalMargin
private val PageFrameWidth = 840.dp + PageGutter * 2

internal fun Modifier.pageGutter() = padding(horizontal = PageGutter)

private fun Modifier.pageFrame() =
    fillMaxWidth().wrapContentWidth().widthIn(max = PageFrameWidth).fillMaxWidth()

@Composable
fun Page(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: (@Composable () -> Unit)? = null,
    snackbarHost: (@Composable () -> Unit)? = null,
    containerColor: Color = appPageBackground(),
    content: @Composable (PaddingValues) -> Unit,
) {
    val dockPadding = LocalTabDockPadding.current
    val notice = LocalPageNotice.current
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = topBar,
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
                modifier = Modifier.align(Alignment.BottomCenter).pageFrame()
                    .padding(horizontal = PageGutter, vertical = 16.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CompositionLocalProvider(LocalFloatingActions provides true) { floatingActionButton?.invoke() }
                if (LocalDestinationVisible.current) {
                    if (snackbarHost != null) snackbarHost() else if (notice != null) ZysuSnackbar(notice)
                }
            }
        },
    ) { insets ->
        Box(Modifier.pageFrame().fillMaxHeight().pageGutter().consumeWindowInsets(insets)) {
            content(insets)
        }
    }
}

@Composable
fun PageBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    search: (@Composable () -> Unit)? = null,
    accessories: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colors = CouiTopAppBarDefaults.colors()
    val bottomExtension = CouiTopAppBarDefaults.bottomExtension
    TopAppBarSurface(
        modifier = modifier.fillMaxWidth()
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
                outsets = LayerOutsets(bottom = bottomExtension)
            }
            .drawWithCache {
                val extensionPx = bottomExtension.roundToPx().toFloat()
                val fade = Brush.verticalGradient(
                    colors = listOf(Color.Black, Color.Transparent),
                    startY = size.height,
                    endY = size.height + extensionPx,
                )
                onDrawWithContent {
                    drawContent()
                    // Fade the sampled backdrop through the drawing-only extension.
                    drawRect(
                        brush = fade,
                        topLeft = Offset(0f, size.height),
                        size = Size(size.width, extensionPx),
                        blendMode = BlendMode.DstIn,
                    )
                }
            },
        bottomExtension = bottomExtension,
        gradientColor = colors.backgroundColor,
        backgroundAlpha = LocalAppBackground.current.componentOpacity,
        gradientSpeed = 3f,
        useCouiBlur = Build.VERSION.SDK_INT >= 33,
    ) {
        Column(Modifier.pageFrame()) {
            Row(
                Modifier.fillMaxWidth().windowInsetsPadding(CouiTopAppBarDefaults.windowInsets)
                    .heightIn(min = CouiTopAppBarDefaults.height).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompositionLocalProvider(LocalToolbarActions provides true) {
                    Box {
                        CompositionLocalProvider(LocalCouiContentColor provides colors.navigationIconColor, content = navigationIcon)
                    }
                    Box(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        CompositionLocalProvider(
                            LocalCouiContentColor provides colors.titleColor,
                            LocalCouiTextStyle provides CouiTopAppBarDefaults.titleTextStyle(),
                            content = title,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CompositionLocalProvider(LocalCouiContentColor provides colors.actionIconColor) { actions() }
                    }
                }
            }
            if (search != null) {
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp)) { search() }
            }
            if (accessories != null) {
                Column(
                    Modifier.fillMaxWidth().padding(top = if (search == null) 8.dp else 0.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = accessories,
                )
            }
        }
    }
}

@Composable
internal fun PageBackButton(onClick: () -> Unit, enabled: Boolean = true) {
    GlyphButton(onClick = onClick, enabled = enabled) {
        Glyph(CouiIcons.Outlined.Back, stringResource(R.string.back))
    }
}

@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier, color: Color = LocalCouiContentColor.current) {
    AppText(text, modifier.semantics { heading() }, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}