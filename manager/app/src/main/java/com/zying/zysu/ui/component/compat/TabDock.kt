package com.zying.zysu.ui.component.compat

import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icons.CouiIcons
import com.itos.coui.motion.couiScaleVisibility
import com.itos.coui.motion.rememberCouiScaleVisibility
import com.itos.coui.navigation.CouiNavigationBarDefaults
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.NavigationBar
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.R
import com.zying.zysu.ui.activity.util.AppData
import com.zying.zysu.ui.component.AppText
import com.zying.zysu.ui.component.Glyph
import com.zying.zysu.ui.navigation.ManagerNavigator
import com.zying.zysu.ui.navigation.ManagerRoute
import com.zying.zysu.ui.theme.LocalAppBackground
import com.zying.zysu.ui.theme.ZysuColors
import com.zying.zysu.ui.theme.ZysuType

@Composable
internal fun TabDock(
    route: ManagerRoute,
    hideCounts: Boolean,
    style: NavigationBarStyle,
    backdrop: CouiBackdrop?,
    visible: Boolean,
    onSelect: (ManagerRoute) -> Unit,
) {
    val colors = CouiTheme.colorScheme
    val data = AppData.DataRefreshManager
    val fullFeatured by data.isFullFeatured.collectAsState()
    val grants = if (hideCounts) 0 else data.superuserCount.collectAsState().value
    val modules = if (hideCounts) 0 else data.moduleCount.collectAsState().value
    val routes = remember(fullFeatured, route) {
        ManagerNavigator.tabs.filter { fullFeatured || it == ManagerRoute.Home || it == ManagerRoute.Settings || it == route }
    }
    val counts = remember(routes, grants, modules) {
        routes.map { tab ->
            when (tab) {
                ManagerRoute.Authorization -> grants
                ManagerRoute.Modules -> modules
                else -> 0
            }
        }
    }
    val items = routes.mapIndexed { index, tab ->
        val (label, icon, selected) = when (tab) {
            ManagerRoute.Home -> Triple(R.string.home, AppGlyph.Home, ImageVector.vectorResource(R.drawable.nav_home_filled))
            ManagerRoute.Authorization -> Triple(R.string.nav_authorization, AppGlyph.Shield, CouiIcons.Filled.ShieldUser)
            ManagerRoute.Modules -> Triple(R.string.module, AppGlyph.Extension, ImageVector.vectorResource(R.drawable.nav_module_filled))
            else -> Triple(R.string.settings, CouiIcons.Outlined.Setting, CouiIcons.Filled.Setting)
        }
        val count = counts[index]
        val title = stringResource(label)
        val showCount = style == NavigationBarStyle.Glass && count > 0
        CouiNavigationItem(if (showCount) "$title · $count" else title, icon, selected)
    }
    val selectedIndex = routes.indexOf(route)
    if (selectedIndex < 0) return
    val select: (Int) -> Unit = { index ->
        if (visible && index != selectedIndex) onSelect(routes[index])
    }
    Box(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (style == NavigationBarStyle.FloatingDrawer) {
            DrawerTabDock(items, counts, selectedIndex, visible, backdrop, select)
        } else if (Build.VERSION.SDK_INT >= 34) {
            val opacity = LocalAppBackground.current.componentOpacity
            val material = CouiNavigationBarDefaults.material(CouiTheme.isDark)
            NavigationBar(
                backdrop = checkNotNull(backdrop),
                material = material.copy(
                    firstColor = material.firstColor.copy(alpha = material.firstColor.alpha * opacity),
                    secondColor = material.secondColor.copy(alpha = material.secondColor.alpha * opacity),
                ),
                items = items,
                selectedIndex = selectedIndex,
                visible = visible,
                selectedColor = colors.accentOnSurface,
                unselectedColor = colors.onSurfaceVariant,
                onSelection = select,
            )
        } else {
            FallbackTabDock(items, selectedIndex, visible, select)
        }
    }
}

@Composable
private fun FallbackTabDock(
    items: List<CouiNavigationItem>,
    selectedIndex: Int,
    visible: Boolean,
    onSelect: (Int) -> Unit,
) {
    val colors = CouiTheme.colorScheme
    val visibility = rememberCouiScaleVisibility(visible)
    val semantics = if (visible) Modifier.selectableGroup() else Modifier.clearAndSetSemantics {}
    val surface = colors.surface.copy(alpha = colors.surface.alpha * LocalAppBackground.current.componentOpacity)
    BoxWithConstraints(
        Modifier.widthIn(max = 460.dp).fillMaxWidth().couiScaleVisibility(visibility)
            .clip(CouiCapsuleShape).background(surface).then(semantics).padding(4.dp),
    ) {
        val itemWidth = maxWidth / items.size
        val indicatorOffset = animateDpAsState(
            targetValue = itemWidth * selectedIndex,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "tab indicator offset",
        )
        Box(Modifier.matchParentSize()) {
            Box(
                Modifier.offset { IntOffset(indicatorOffset.value.roundToPx(), 0) }
                    .width(itemWidth).fillMaxHeight().background(ZysuColors.accentWash, CouiCapsuleShape),
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val source = remember { MutableInteractionSource() }
                val ink by animateColorAsState(
                    targetValue = if (selected) colors.accentOnSurface else colors.onSurfaceVariant,
                    animationSpec = tween(150),
                    label = "tab color",
                )
                val interaction = if (visible) {
                    Modifier.couiButtonFeedback(interactionSource = source)
                        .selectable(selected, source, null, role = Role.Tab, onClick = { onSelect(index) })
                } else {
                    Modifier
                }
                Column(
                    Modifier.weight(1f).heightIn(min = 56.dp).clip(CouiCapsuleShape)
                        .then(interaction).padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Crossfade(
                        targetState = if (selected) item.selectedIcon else item.icon,
                        animationSpec = tween(150),
                        label = "tab icon",
                    ) { icon ->
                        Glyph(icon, null, tint = ink)
                    }
                    AppText(
                        item.title,
                        style = ZysuType.caption,
                        color = ink,
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}