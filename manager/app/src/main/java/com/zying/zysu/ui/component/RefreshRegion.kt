package com.zying.zysu.ui.component

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp

@Composable
fun RefreshRegion(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    indicatorTopPadding: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val threshold = with(LocalDensity.current) { 96.dp.toPx() }
    val refresh by rememberUpdatedState(onRefresh)
    val refreshing by rememberUpdatedState(isRefreshing)
    var drag by remember { mutableFloatStateOf(0f) }
    val connection = remember(threshold) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y >= 0 || drag <= 0) return Offset.Zero
                val consumed = available.y.coerceAtLeast(-drag)
                drag += consumed
                return Offset(0f, consumed)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || refreshing || available.y <= 0) return Offset.Zero
                drag = (drag + available.y).coerceAtMost(threshold)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val trigger = drag >= threshold && !refreshing
                val wasDragging = drag > 0f
                drag = 0f
                if (trigger) refresh()
                return if (wasDragging) Velocity(0f, available.y) else Velocity.Zero
            }
        }
    }
    Box(modifier.nestedScroll(connection)) {
        content()
        if (isRefreshing) {
            ActivityIndicator(Modifier.align(Alignment.TopCenter).padding(top = indicatorTopPadding + 8.dp))
        } else if (drag > 0) {
            ProgressTrack(
                modifier = Modifier.align(Alignment.TopCenter).padding(top = indicatorTopPadding).width(72.dp),
                progress = { (drag / threshold).coerceIn(0f, 1f) },
            )
        }
    }
}
