package com.zying.zysu.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.NavDisplay

private const val TAB_INDEX = "manager.tabIndex"

internal data class ManagerPageMotion(
    val layoutDirection: LayoutDirection,
    val distancePx: Int,
    val wallpaper: Boolean,
)

internal fun managerPageTransitions(tabIndex: Int, motion: () -> ManagerPageMotion): Map<String, Any> =
    NavDisplay.transitionSpec { pageTransform(motion(), pop = false) } +
        NavDisplay.popTransitionSpec { pageTransform(motion(), pop = true) } +
        (if (tabIndex >= 0) mapOf(TAB_INDEX to tabIndex) else emptyMap())

private fun AnimatedContentTransitionScope<Scene<*>>.pageTransform(
    motion: ManagerPageMotion,
    pop: Boolean,
): ContentTransform? {
    val from = initialState.entries.lastOrNull()?.metadata?.get(TAB_INDEX) as? Int
    val to = targetState.entries.lastOrNull()?.metadata?.get(TAB_INDEX) as? Int
    val moveTowardsEnd = if (from != null && to != null && from != to) to > from else null
    if (moveTowardsEnd == null && !motion.wallpaper) return null

    // Nav3 treats replacing a tab as a push. Use the dock order for lateral motion.
    val enterFromRight = moveTowardsEnd?.let { it == (motion.layoutDirection == LayoutDirection.Ltr) } ?: !pop
    val offset = if (enterFromRight) motion.distancePx else -motion.distancePx
    val enter = slideInHorizontally(tween(300)) { offset } + fadeIn(tween(300))
    val slideOut = slideOutHorizontally(tween(300)) { -offset }
    // Transparent scenes share a stationary wallpaper, so their outgoing controls must fade while sliding away.
    val exit = if (motion.wallpaper) slideOut + fadeOut(tween(180)) else slideOut
    return enter togetherWith exit
}