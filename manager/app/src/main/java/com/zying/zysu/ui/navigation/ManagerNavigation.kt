package com.zying.zysu.ui.navigation

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.navigation3.CouiBackPreset
import com.itos.coui.navigation3.PredictiveBackNavDisplay
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.LocalDestinationVisible
import com.zying.zysu.ui.component.LocalTabDockPadding
import com.zying.zysu.ui.component.compat.NavigationBarStyle
import com.zying.zysu.ui.component.compat.TabDock
import com.zying.zysu.ui.component.compat.rememberNavigationBarStyle
import com.zying.zysu.ui.screen.*
import com.zying.zysu.ui.sumh.SUMHConfigScreen
import com.zying.zysu.ui.theme.AppBackgroundImage
import com.zying.zysu.ui.theme.LocalAppBackground
import com.zying.zysu.ui.theme.LocalPageBackground
import ui.screen.feature.FeatureControlScreen
import ui.screen.moreSettings.MoreSettingsScreen
import ui.screen.partition.PartitionManagerScreen
import ui.screen.ramdisk.RamdiskEditorScreen

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ManagerNavDisplay(
    navigator: ManagerNavigator,
    screen: @Composable (ManagerRoute) -> Unit = { ManagerScreen(it, navigator) },
) {
    val latestScreen by rememberUpdatedState(screen)
    val backStack = navigator.backStack.toList()
    val tabs = ManagerNavigator.tabs
    val details = backStack.drop(1)
    val appBackground = LocalAppBackground.current
    val wallpaper = appBackground.file
    val distance = with(LocalDensity.current) { 96.dp.roundToPx() }
    val wallpaperSlideDistance by rememberUpdatedState(distance.takeIf { wallpaper != null })
    val detailTransitions = remember { managerDetailTransitions { wallpaperSlideDistance } }
    // Retain the state and ViewModels for each tab while clearing popped details.
    val retainedEntries = rememberDecoratedNavEntries(
        backStack = remember(details) { tabs + details },
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = remember(navigator) {
            { route: ManagerRoute ->
                val tab = route in tabs
                NavEntry(route, metadata = if (tab) emptyMap() else detailTransitions) {
                    val tabDockPadding = if (tab) LocalTabDockPadding.current else null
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
    val latestTabEntries by rememberUpdatedState(retainedEntries)
    // Nav3 sees a single root scene even as the selected tab changes.
    val mainEntry = remember(navigator) {
        NavEntry<ManagerRoute>(ManagerRoute.Home, contentKey = "manager.tabs") {
            ManagerTabs(navigator.selectedTab) { tab -> latestTabEntries[tabs.indexOf(tab)].Content() }
        }
    }
    val entries = remember(mainEntry, retainedEntries) { listOf(mainEntry) + retainedEntries.drop(tabs.size) }
    BackHandler(enabled = details.isEmpty() && navigator.selectedTab != ManagerRoute.Home, onBack = navigator::popBackStack)

    val style by rememberNavigationBarStyle()
    val background = CouiTheme.colorScheme.background
    val pageBackground = if (wallpaper == null) background else Color.Transparent
    // Record the scene viewport once for either dock style. The fallback has no blur source.
    val backdrop = if (style == NavigationBarStyle.FloatingDrawer || Build.VERSION.SDK_INT >= 34) {
        rememberCouiBackdrop()
    } else null
    SubcomposeLayout(
        Modifier.fillMaxSize().background(background)
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)),
    ) { constraints ->
        val dock = subcompose("dock") {
            val dockRoute = navigator.selectedTab
            TabDock(
                route = dockRoute,
                hideCounts = rememberHiddenDockCounts(),
                style = style,
                backdrop = backdrop,
                visible = navigator.current == dockRoute,
                onSelect = navigator::navigate,
            )
        }.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val dockPadding = PaddingValues(bottom = dock.height.toDp())
        val pages = subcompose("pages") {
            val source = if (backdrop != null) Modifier.couiBackdrop(backdrop) else Modifier
            Box(Modifier.fillMaxSize().then(source)) {
                if (wallpaper != null) {
                    AppBackgroundImage(
                        file = wallpaper,
                        background = background,
                        overlayOpacity = appBackground.resolvedOverlayOpacity(CouiTheme.isDark),
                        modifier = Modifier.matchParentSize(),
                    )
                }
                CompositionLocalProvider(
                    LocalTabDockPadding provides dockPadding,
                    LocalPageBackground provides pageBackground,
                ) {
                    PredictiveBackNavDisplay(
                        entries = entries,
                        preset = CouiBackPreset.AOSP,
                        backgroundColor = pageBackground,
                        onBack = navigator::popBackStack,
                    )
                }
            }
        }.single().measure(constraints)
        layout(pages.width, pages.height) {
            pages.placeRelative(0, 0)
            dock.placeRelative(0, pages.height - dock.height)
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
