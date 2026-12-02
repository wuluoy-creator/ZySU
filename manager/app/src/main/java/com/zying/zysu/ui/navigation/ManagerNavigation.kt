package com.zying.zysu.ui.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.activity.compose.LocalActivity
import app.entry.Launcher
import com.zying.zysu.ui.component.LocalDestinationVisible
import com.zying.zysu.ui.component.LocalPageDock
import com.zying.zysu.ui.component.compat.TabDock
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import com.itos.coui.navigation3.CouiBackPreset
import com.itos.coui.navigation3.PredictiveBackNavDisplay
import com.zying.zysu.ui.screen.*
import com.zying.zysu.ui.sumh.SUMHConfigScreen
import ui.screen.feature.FeatureControlScreen
import ui.screen.moreSettings.MoreSettingsScreen
import ui.screen.partition.PartitionManagerScreen
import ui.screen.ramdisk.RamdiskEditorScreen

@Composable
internal fun ManagerNavDisplay(navigator: ManagerNavigator) {
    val entries = rememberDecoratedNavEntries(
        backStack = navigator.backStack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = remember(navigator) {
            { route: ManagerRoute -> NavEntry(route) { ManagerScreen(it, navigator) } }
        },
    )
    PredictiveBackNavDisplay(
        modifier = Modifier.fillMaxSize(),
        entries = entries,
        preset = CouiBackPreset.AOSP,
        onBack = navigator::popBackStack,
    )
}

@Composable
private fun ManagerScreen(route: ManagerRoute, navigator: ManagerNavigator) {
    val launcher = LocalActivity.current as? Launcher
    val hideCounts = if (launcher != null) launcher.settingsStateFlow.collectAsState().value.isHideOtherInfo else false
    val active = navigator.current == route
    val dock: (@Composable () -> Unit)? = if (route in ManagerNavigator.tabs) {
        { TabDock(navigator, route, hideCounts, active) }
    } else null
    CompositionLocalProvider(LocalPageDock provides dock, LocalDestinationVisible provides active) {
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
}
