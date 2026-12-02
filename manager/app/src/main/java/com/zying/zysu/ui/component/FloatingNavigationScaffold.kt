package com.zying.zysu.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

internal const val DockEnterMillis = 220
internal const val DockExitMillis = 180

/** Scroll containers add this to their end padding; floating controls use it as an offset. */
internal val LocalBottomBarPadding = compositionLocalOf { 0.dp }

/** Measures the dock without shortening the page, including during predictive back. */
@Composable
internal fun FloatingNavigationScaffold(
    showBottomBar: Boolean,
    containerColor: Color,
    bottomBar: @Composable () -> Unit,
    snackbarHost: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    // Search pages already apply IME padding; do not reserve the keyboard a second time.
    val dockTarget = showBottomBar && WindowInsets.ime.getBottom(LocalDensity.current) == 0
    // The dock slides in and out instead of popping; keep sampling its backdrop until it
    // has fully left so the glass never freezes mid-exit.
    val dockState = remember { MutableTransitionState(dockTarget) }
    LaunchedEffect(dockTarget) { dockState.targetState = dockTarget }
    val sampling = dockTarget || !dockState.isIdle
    val layer = rememberGraphicsLayer()
    val backdrop = remember(layer) { SurfaceBackdrop(layer) }
    CompositionLocalProvider(
        LocalPageBackdrop provides if (sampling) backdrop else LocalPageBackdrop.current,
    ) {
        Scaffold(
            containerColor = containerColor,
            bottomBar = {
                AnimatedVisibility(
                    visibleState = dockState,
                    enter = fadeIn(tween(DockEnterMillis, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(DockEnterMillis, easing = FastOutSlowInEasing)) { it / 2 },
                    exit = fadeOut(tween(DockExitMillis, easing = FastOutSlowInEasing)) +
                        slideOutVertically(tween(DockExitMillis, easing = FastOutSlowInEasing)) { it / 2 },
                ) { bottomBar() }
            },
            snackbarHost = snackbarHost,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { padding ->
            CompositionLocalProvider(
                // The slot height drives the padding, so page content follows the dock
                // smoothly while it enters or leaves.
                LocalBottomBarPadding provides padding.calculateBottomPadding(),
            ) {
                Box(
                    Modifier.fillMaxSize()
                        // Consume the measured safe area, but let the page draw beneath the dock.
                        .consumeWindowInsets(padding)
                        .then(
                            if (sampling) Modifier
                                .onGloballyPositioned { backdrop.coordinates = it }
                                .drawWithContent {
                                    // Only page content is recorded; the dock is a sibling slot.
                                    layer.record { this@drawWithContent.drawContent() }
                                    drawLayer(layer)
                                }
                            else Modifier,
                        ),
                ) { content() }
            }
        }
    }
}
