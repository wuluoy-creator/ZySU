package com.zying.zysu.ui.component.compat

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.drawCouiBackdrop
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.motion.couiScaleVisibility
import com.itos.coui.motion.rememberCouiScaleVisibility
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.AppText
import com.zying.zysu.ui.component.Glyph
import com.zying.zysu.ui.theme.LocalAppBackground
import com.zying.zysu.ui.theme.ZysuColors
import com.zying.zysu.ui.theme.ZysuType
import kotlin.math.roundToInt

@Composable
internal fun DrawerTabDock(
    items: List<CouiNavigationItem>,
    counts: List<Int>,
    selectedIndex: Int,
    visible: Boolean,
    backdrop: CouiBackdrop?,
    onSelect: (Int) -> Unit,
) {
    val colors = CouiTheme.colorScheme
    val visibility = rememberCouiScaleVisibility(visible)
    val opacity = LocalAppBackground.current.componentOpacity
    val shell = if (backdrop != null && visibility.isPresent) {
        Modifier.drawCouiBackdrop(
            backdrop = backdrop,
            shape = { CouiCapsuleShape },
            effects = { blur(16.dp.toPx()) },
            onDrawSurface = { drawRect(colors.surface.copy(alpha = colors.surface.alpha * 0.86f * opacity)) },
        )
    } else Modifier.background(colors.surface.copy(alpha = colors.surface.alpha * opacity), CouiCapsuleShape)
    BoxWithConstraints(
        Modifier.widthIn(max = (items.size * 48 + 96).dp).fillMaxWidth()
            .testTag("navigation-floating_drawer").couiScaleVisibility(visibility).then(shell)
            .border(1.dp, colors.outlineVariant, CouiCapsuleShape)
            .padding(6.dp),
    ) {
        val gap = 4.dp
        val available = (maxWidth - gap * (items.size - 1)).coerceAtLeast(0.dp)
        val baseWidth = minOf(48.dp, available / items.size)
        val indicatorWidth = available - baseWidth * (items.size - 1)
        val offset = animateDpAsState(
            targetValue = (baseWidth + gap) * selectedIndex,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "drawer indicator",
        )
        val density = LocalDensity.current
        val largeText = density.fontScale > 1.3f
        val labelStyle = ZysuType.caption
        val itemHeight = if (largeText) 40.dp + with(density) { labelStyle.lineHeight.toDp() } * 2 else 52.dp
        val expansions = items.indices.map { index ->
            key(index) {
                animateFloatAsState(
                    targetValue = if (index == selectedIndex) 1f else 0f,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "drawer expansion",
                )
            }
        }
        Box(
            Modifier.offset { IntOffset(offset.value.roundToPx(), 0) }.width(indicatorWidth).height(itemHeight)
                .background(ZysuColors.accentWash, CouiCapsuleShape),
        )
        Layout(
            modifier = Modifier.fillMaxWidth().height(itemHeight)
                .then(if (visible) Modifier.selectableGroup() else Modifier.clearAndSetSemantics {}),
            content = {
                items.forEachIndexed { index, item ->
                    key(index) {
                        val selected = index == selectedIndex
                        val count = counts[index]
                        val label = if (count > 0) "${item.title} · $count" else item.title
                        val source = remember { MutableInteractionSource() }
                        val ink by animateColorAsState(
                            if (selected) colors.accentOnSurface else colors.onSurfaceVariant,
                            tween(150), label = "drawer icon color",
                        )
                        val interaction = if (visible) {
                            Modifier.couiButtonFeedback(interactionSource = source)
                                .selectable(selected, source, null, role = Role.Tab, onClick = { onSelect(index) })
                                .semantics { contentDescription = label }
                        } else Modifier
                        Box(Modifier.clip(CouiCapsuleShape).then(interaction), contentAlignment = Alignment.Center) {
                            val icon: @Composable () -> Unit = {
                                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                    Crossfade(
                                        if (selected) item.selectedIcon else item.icon,
                                        animationSpec = tween(150), label = "drawer icon",
                                    ) { Glyph(it, null, tint = ink) }
                                    if (count > 0) {
                                        AppText(
                                            if (count > 99) "99+" else count.toString(),
                                            Modifier.align(Alignment.TopEnd).clearAndSetSemantics {}
                                                .background(colors.controlAccent, CouiCapsuleShape)
                                                .padding(horizontal = 3.dp),
                                            color = colors.onAccent, fontSize = 9.sp, lineHeight = 12.sp, maxLines = 1,
                                        )
                                    }
                                }
                            }
                            val text: @Composable () -> Unit = {
                                AppText(
                                    item.title,
                                    Modifier.graphicsLayer { alpha = expansions[index].value.coerceIn(0f, 1f) }
                                        .clearAndSetSemantics {},
                                    color = ink, style = labelStyle,
                                    maxLines = if (largeText) 2 else 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (largeText) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    icon()
                                    Box(Modifier.padding(horizontal = 6.dp)) { text() }
                                }
                            } else {
                                Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    icon()
                                    Box(Modifier.padding(end = if (selected) 4.dp else 0.dp)) { text() }
                                }
                            }
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val spacing = gap.roundToPx()
            val spaceForItems = (width - spacing * (items.size - 1)).coerceAtLeast(0)
            val minimum = baseWidth.roundToPx().coerceAtMost(spaceForItems / items.size)
            val extra = spaceForItems - minimum * items.size
            val shares = expansions.map { it.value.coerceIn(0f, 1f) }
            val total = shares.sum()
            var assigned = 0
            var fraction = 0f
            val tabs = measurables.mapIndexed { index, tab ->
                fraction += if (total > 0f) shares[index] / total else 1f / items.size
                val next = if (index == measurables.lastIndex) extra else (fraction * extra).roundToInt()
                tab.measure(Constraints.fixed(minimum + next - assigned, height)).also { assigned = next }
            }
            layout(width, height) {
                var start = 0
                tabs.forEach { tab ->
                    tab.placeRelative(start, 0)
                    start += tab.width + spacing
                }
            }
        }
    }
}
