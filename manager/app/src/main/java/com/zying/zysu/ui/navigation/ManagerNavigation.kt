package com.zying.zysu.ui.navigation

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.layout.Scaffold
import com.itos.coui.navigation3.CouiBackPreset
import com.itos.coui.navigation3.PredictiveBackNavDisplay
import com.zying.zysu.ui.component.LocalDestinationVisible
import com.zying.zysu.ui.component.LocalTabDockPadding
import com.zying.zysu.ui.component.compat.NavigationBarStyle
import com.zying.zysu.ui.component.compat.TabDock
import com.zying.zysu.ui.component.compat.rememberNavigationBarStyle
import com.zying.zysu.ui.screen.*
import com.zying.zysu.ui.sumh.SUMHConfigScreen
import ui.screen.feature.FeatureControlScreen
import ui.screen.moreSettings.MoreSettingsScreen
import ui.screen.partition.PartitionManagerScreen
import ui.screen.ramdisk.RamdiskEditorScreen

@Composable
internal fun ManagerNavDisplay(
    navigator: ManagerNavigator,
    screen: @Composable (ManagerRoute) -> Unit = { ManagerScreen(it, navigator) },
) {
    val latestScreen by rememberUpdatedState(screen)
    val entries = rememberDecoratedNavEntries(
        backStack = navigator.backStack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = remember(navigator) {
            { route: ManagerRoute ->
                NavEntry(route) {
                    val tabDockPadding = if (it in ManagerNavigator.tabs) LocalTabDockPadding.current else null
                    CompositionLocalProvider(
                        LocalTabDockPadding provides tabDockPadding,
                        LocalDestinationVisible provides (navigator.current == it),
                    ) {
                        latestScreen(it)
                    }
                }
            }
        },
    )
    val style by rememberNavigationBarStyle()
    val drawerBackdrop = if (style == NavigationBarStyle.FloatingDrawer) rememberCouiBackdrop() else null
    // The dock and the Nav3 scenes are siblings, with a shared backdrop behind the dock.
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            val hideCounts = rememberHiddenDockCounts()
            val dockRoute = navigator.backStack.last { it in ManagerNavigator.tabs }
            TabDock(
                route = dockRoute,
                hideCounts = hideCounts,
                style = style,
                drawerBackdrop = drawerBackdrop,
                visible = navigator.current == dockRoute,
                onSelect = navigator::navigate,
            )
        },
    ) { padding ->
        CompositionLocalProvider(LocalTabDockPadding provides padding) {
            Box(drawerBackdrop?.let { Modifier.fillMaxSize().couiBackdrop(it) } ?: Modifier.fillMaxSize()) {
                PredictiveBackNavDisplay(
                    entries = entries,
                    preset = CouiBackPreset.AOSP,
                    onBack = navigator::popBackStack,
                )
            }
        }
    }
}

@Composable
private fun rememberHiddenDockCounts(): Boolean {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    val key = "is_hide_other_info"
    var hidden by remember(prefs) { mutableStateOf(prefs.getBoolean(key, false)) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == null || changed == key) hidden = prefs.getBoolean(key, false)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        hidden = prefs.getBoolean(key, false)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return hidden
}

@Composable
private fun ManagerScreen(route: ManagerRoute, navigator: ManagerNavigator) {
    when (route) {
        ManagerRoute.Home -> HomeScreen(navigator)
        ManagerRoute.Authorization -> SuperUserScreen(navigator)
        ManagerRoute.Modules -> ModuleScreen(navigator)
        ManagerRoute.Settings -> SettingScreen(navigator)
        ManagerRoute.Install -> InstallScreen(navigator)
        is ManagerRoute.Flash -> FlashScreen(navigator, route.request)
        is ManagerRoute.ModuleAction -> ExecuteModuleActionScreen(navigator, route.moduleId)
        ManagerRoute.Repository -> ModuleRepositoryScreen(navigator)
        ManagerRoute.RepositorySources -> RepositorySourcesScreen(navigator)
        is ManagerRoute.RepositoryModule -> ModuleRepositoryDetailScreen(navigator, route.sourceId, route.moduleId)
        is ManagerRoute.Profile -> AppProfileScreen(navigator, route.app)
        ManagerRoute.Templates -> AppProfileTemplateScreen(navigator)
        is ManagerRoute.TemplateEditor -> TemplateEditorScreen(navigator, route.template, route.readOnly)
        ManagerRoute.AuthorizationPolicies -> AuthorizationPoliciesScreen(navigator)
        ManagerRoute.AuthorizationRecords -> AuthorizationRecordsScreen(navigator)
        ManagerRoute.KernelPolicy -> KernelPolicyScreen(navigator)
        ManagerRoute.MountIsolation -> MountIsolationScreen(navigator)
        ManagerRoute.Diagnostics -> DiagnosticsScreen(navigator)
        ManagerRoute.KernelLogs -> LogViewerScreen(navigator)
        ManagerRoute.Sumh -> SUMHConfigScreen(navigator)
        ManagerRoute.FeatureControl -> FeatureControlScreen(navigator)
        ManagerRoute.MoreSettings -> MoreSettingsScreen(navigator)
        ManagerRoute.Partitions -> PartitionManagerScreen(navigator)
        is ManagerRoute.Ramdisk -> RamdiskEditorScreen(navigator, route.partitionName, route.targetSlot)
    }
}
