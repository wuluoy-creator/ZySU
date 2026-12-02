package com.zying.zysu.ui.component.compat

import android.os.Build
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icons.CouiIcons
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
import com.zying.zysu.ui.theme.ZysuColors
import com.zying.zysu.ui.theme.ZysuType

@Composable
internal fun TabDock(navigator: ManagerNavigator, route: ManagerRoute, hideCounts: Boolean, interactive: Boolean) {
    val data = AppData.DataRefreshManager
    val fullFeatured by data.isFullFeatured.collectAsState()
    val grants by data.superuserCount.collectAsState()
    val modules by data.moduleCount.collectAsState()
    val routes = ManagerNavigator.tabs.filter { fullFeatured || it == ManagerRoute.Home || it == ManagerRoute.Settings || it == route }
    val items = routes.map { tab ->
        val (label, icon, selected) = when (tab) {
            ManagerRoute.Home -> Triple(R.string.home, AppGlyph.Home, AppGlyph.Home)
            ManagerRoute.Authorization -> Triple(R.string.nav_authorization, AppGlyph.Shield, CouiIcons.Filled.ShieldUser)
            ManagerRoute.Modules -> Triple(R.string.module, AppGlyph.Extension, AppGlyph.Extension)
            else -> Triple(R.string.settings, CouiIcons.Outlined.Setting, CouiIcons.Filled.Setting)
        }
        val count = when (tab) {
            ManagerRoute.Authorization -> grants
            ManagerRoute.Modules -> modules
            else -> 0
        }
        val title = stringResource(label)
        CouiNavigationItem(if (!hideCounts && count > 0) "$title · $count" else title, icon, selected)
    }
    val selectedIndex = routes.indexOf(route)
    if (selectedIndex < 0) return
    val select: (Int) -> Unit = { index -> if (interactive && index != selectedIndex) navigator.navigate(routes[index]) }
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center) {
        if (Build.VERSION.SDK_INT >= 34) {
            NavigationBar(items = items, selectedIndex = selectedIndex, onSelection = select)
        } else {
            StaticTabDock(items, selectedIndex, interactive, select)
        }
    }
}

@Composable
private fun StaticTabDock(items: List<CouiNavigationItem>, index: Int, enabled: Boolean, onSelect: (Int) -> Unit) {
    val colors = CouiTheme.colorScheme
    Row(Modifier.widthIn(max = 460.dp).fillMaxWidth().clip(CouiCapsuleShape).background(colors.surface)
        .selectableGroup().padding(4.dp)) {
        items.forEachIndexed { i, item ->
            val selected = i == index
            val source = remember { MutableInteractionSource() }
            val ink = if (selected) colors.accentOnSurface else colors.onSurface
            Column(Modifier.weight(1f).heightIn(min = 56.dp).clip(CouiCapsuleShape)
                .background(if (selected) ZysuColors.accentWash else colors.surface)
                .couiButtonFeedback(interactionSource = source, enabled = enabled)
                .selectable(selected, source, null, enabled = enabled, role = Role.Tab, onClick = { onSelect(i) })
                .padding(horizontal = 4.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Glyph(if (selected) item.selectedIcon else item.icon, null, tint = ink)
                AppText(item.title, style = ZysuType.caption, color = ink, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
