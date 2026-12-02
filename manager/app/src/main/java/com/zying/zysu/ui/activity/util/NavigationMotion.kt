package com.zying.zysu.ui.activity.util

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NavBackStackEntry

internal const val NavigationDurationMillis = 300
internal const val BackCommitDurationMillis = 120
internal const val TabFadeDurationMillis = 300

internal val PageSlideAnimation = spring<IntOffset>(
    stiffness = Spring.StiffnessMediumLow,
    visibilityThreshold = IntOffset.VisibilityThreshold,
)

internal val PageFadeAnimation = spring<Float>(
    stiffness = Spring.StiffnessMediumLow,
    dampingRatio = Spring.DampingRatioNoBouncy,
)

internal data class PageTransform(
    val scale: Float = 1f,
    val offset: Float = 0f,
    val alpha: Float = 1f,
    val dim: Float = 0f,
)

internal fun PageTransform.completingBack(fraction: Float): PageTransform =
    copy(alpha = alpha * (1f - fraction.coerceIn(0f, 1f)))

internal fun predictivePageTransform(
    progress: Float,
    direction: Int,
    outgoing: Boolean,
    incomingOffset: Float = 0f,
): PageTransform {
    val fraction = progress.coerceIn(0f, 1f)
    return if (outgoing) {
        PageTransform(
            scale = 1f - 0.2f * fraction,
            offset = direction * 0.075f * fraction + incomingOffset * (1f - fraction),
        )
    } else {
        PageTransform(
            offset = -direction * 0.025f * (1f - fraction),
            dim = 0.24f * (1f - fraction),
        )
    }
}

internal data class PageNavigation(
    val from: String? = null,
    val to: String? = null,
    val pop: Boolean = false,
    val fromBottomBar: Boolean = false,
    val toBottomBar: Boolean = false,
) {
    /**
     * One shared motion language for the gesture and for committed navigation:
     * the outgoing page never fully fades away, the revealed page settles from the
     * left under a lifting dim, and tab switches crossfade in place.
     */
    fun transform(entryId: String, entering: Float, leaving: Float): PageTransform {
        if (toBottomBar) {
            // Tab switches crossfade inside their slot; neither page moves.
            return PageTransform(alpha = 1f - entering - leaving)
        }
        return when {
            pop && entryId == from -> PageTransform(
                // The leaving page keeps its full presence while sliding off to the right.
                scale = 1f - 0.06f * leaving,
                offset = leaving,
            )
            pop -> PageTransform(
                // The revealed page settles from a small left offset under a lifting dim.
                offset = -0.15f * entering,
                dim = 0.24f * entering,
            )
            entryId == from -> PageTransform(
                // The previous page stays visible and shifts slightly for parallax.
                offset = -0.075f * leaving,
                alpha = 1f - 0.2f * leaving,
                dim = 0.18f * leaving,
            )
            else -> PageTransform(
                // The new page slides over the previous one.
                offset = entering,
            )
        }
    }
}

// Standard-mode transitions are hosted by the NavHost itself. Deeper pages slide over
// the current one; returning to a bottom-bar slot moves back to the right; tab switches
// crossfade. Springs keep every transition interruptible and in one rhythm.

private val PageEnterSpec = spring<IntOffset>(
    stiffness = Spring.StiffnessMediumLow,
    dampingRatio = Spring.DampingRatioNoBouncy,
    visibilityThreshold = IntOffset.VisibilityThreshold,
)

private val PageExitSpec = spring<IntOffset>(
    stiffness = Spring.StiffnessMedium,
    dampingRatio = Spring.DampingRatioNoBouncy,
    visibilityThreshold = IntOffset.VisibilityThreshold,
)

private val PageFadeSpec = spring<Float>(
    stiffness = Spring.StiffnessMedium,
    dampingRatio = Spring.DampingRatioNoBouncy,
)

private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabSwitch(bottomBarRoutes: Set<String>) =
    initialState.destination.route in bottomBarRoutes &&
        targetState.destination.route in bottomBarRoutes

private fun AnimatedContentTransitionScope<NavBackStackEntry>.returningToTab(bottomBarRoutes: Set<String>) =
    targetState.destination.route in bottomBarRoutes &&
        initialState.destination.route !in bottomBarRoutes

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.standardPageEnter(
    bottomBarRoutes: Set<String>,
): EnterTransition = when {
    tabSwitch(bottomBarRoutes) -> fadeIn(tween(TabFadeDurationMillis, easing = FastOutSlowInEasing))
    returningToTab(bottomBarRoutes) -> slideInHorizontally(PageEnterSpec) { -it / 4 }
    else -> slideInHorizontally(PageEnterSpec) { it }
}

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.standardPageExit(
    bottomBarRoutes: Set<String>,
): ExitTransition = when {
    tabSwitch(bottomBarRoutes) -> fadeOut(tween(TabFadeDurationMillis, easing = FastOutSlowInEasing))
    returningToTab(bottomBarRoutes) -> slideOutHorizontally(PageExitSpec) { it }
    // Fade fully out: the exiting page can linger until the entering page settles, and a
    // partial target would make the last visible frame pop when the content is disposed.
    else -> slideOutHorizontally(PageExitSpec) { -it / 4 } + fadeOut(PageFadeSpec)
}

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.standardPagePopEnter(
    bottomBarRoutes: Set<String>,
): EnterTransition =
    if (returningToTab(bottomBarRoutes)) fadeIn(tween(TabFadeDurationMillis, easing = FastOutSlowInEasing))
    else slideInHorizontally(PageEnterSpec) { -it / 4 }

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.standardPagePopExit(
    bottomBarRoutes: Set<String>,
): ExitTransition =
    if (tabSwitch(bottomBarRoutes)) fadeOut(tween(TabFadeDurationMillis, easing = FastOutSlowInEasing))
    else slideOutHorizontally(PageExitSpec) { it }