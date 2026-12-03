package com.zying.zysu.ui.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import androidx.navigation3.ui.NavDisplay

@Composable
internal fun ManagerTabs(
    selectedTab: ManagerRoute,
    content: @Composable (ManagerRoute) -> Unit,
) {
    val layoutDirection = LocalLayoutDirection.current
    AnimatedContent(
        targetState = selectedTab,
        modifier = Modifier.fillMaxSize().clipToBounds(),
        transitionSpec = {
            val tabs = ManagerNavigator.tabs
            val towardsEnd = tabs.indexOf(targetState) > tabs.indexOf(initialState)
            val sign = if (towardsEnd == (layoutDirection == LayoutDirection.Ltr)) 1 else -1
            val slide = tween<IntOffset>(durationMillis = 280)
            ContentTransform(
                targetContentEnter = slideInHorizontally(slide) { sign * it },
                initialContentExit = slideOutHorizontally(slide) { -sign * it },
                sizeTransform = null,
            )
        },
        label = "manager tabs",
        content = { tab ->
            val lifecycleOwner = rememberLifecycleOwner(
                maxLifecycle = if (tab == selectedTab) Lifecycle.State.RESUMED else Lifecycle.State.CREATED,
            )
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) { content(tab) }
        },
    )
}

internal fun managerDetailTransitions(wallpaperSlideDistance: () -> Int?): Map<String, Any> =
    NavDisplay.transitionSpec { detailTransform(wallpaperSlideDistance()) } +
        NavDisplay.popTransitionSpec { detailTransform(wallpaperSlideDistance()?.let { -it }) }

private fun detailTransform(offset: Int?): ContentTransform? {
    if (offset == null) return null
    val enter = slideInHorizontally(tween(300)) { offset } + fadeIn(tween(300))
    val exit = slideOutHorizontally(tween(300)) { -offset } + fadeOut(tween(180))
    return enter togetherWith exit
}
