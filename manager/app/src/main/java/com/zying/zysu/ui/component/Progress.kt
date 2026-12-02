package com.zying.zysu.ui.component

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.theme.CouiTheme

@Composable
fun ActivityIndicator(modifier: Modifier = Modifier, color: Color = CouiTheme.colorScheme.accent, strokeWidth: Dp = 3.dp) {
    val turn by rememberInfiniteTransition(label = "activity").animateFloat(0f, 360f,
        infiniteRepeatable(tween(850, easing = LinearEasing)), label = "turn")
    Canvas(modifier.size(28.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate }) {
        val stroke = strokeWidth.toPx()
        drawArc(color, turn, 240f, useCenter = false, topLeft = Offset(stroke / 2, stroke / 2),
            size = Size((size.width - stroke).coerceAtLeast(0f), (size.height - stroke).coerceAtLeast(0f)),
            style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

@Composable
fun ProgressTrack(progress: (() -> Float)? = null, modifier: Modifier = Modifier,
    color: Color = CouiTheme.colorScheme.accent, trackColor: Color = CouiTheme.colorScheme.outlineVariant) {
    val fraction = progress?.invoke()?.coerceIn(0f, 1f)
    val phase = if (fraction == null) {
        val p by rememberInfiniteTransition(label = "progress").animateFloat(-0.3f, 1f,
            infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "phase")
        p
    } else 0f
    Canvas(modifier.fillMaxWidth().height(4.dp).clip(CouiCapsuleShape).background(trackColor)
        .semantics { progressBarRangeInfo = fraction?.let { ProgressBarRangeInfo(it, 0f..1f) } ?: ProgressBarRangeInfo.Indeterminate }) {
        val start = if (fraction == null) phase else 0f
        val length = fraction ?: 0.3f
        drawRect(color, topLeft = Offset(start * size.width, 0f), size = Size(length * size.width, size.height))
    }
}
