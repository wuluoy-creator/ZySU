package com.zying.zysu.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.navigation3.runtime.NavBackStack
import com.zying.zysu.ui.util.NavigationLeaveGuard

class ManagerNavigator internal constructor(
    internal val backStack: NavBackStack<ManagerRoute>,
    private val leaveGuard: NavigationLeaveGuard,
) {
    internal val selectedTab: ManagerRoute get() = backStack.first()
    internal val current: ManagerRoute get() = backStack.last()

    fun navigate(route: ManagerRoute) {
        leaveGuard.navigateOrIntercept(current) {
            if (route == current) return@navigateOrIntercept
            if (route in tabs) {
                Snapshot.withMutableSnapshot {
                    while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                    backStack[0] = route
                }
            } else {
                backStack.add(route)
            }
        }
    }

    fun popBackStack() {
        leaveGuard.navigateOrIntercept(current) {
            if (backStack.size > 1) {
                backStack.removeAt(backStack.lastIndex)
            } else if (selectedTab != ManagerRoute.Home) {
                backStack[0] = ManagerRoute.Home
            }
        }
    }

    internal companion object {
        val tabs = listOf(ManagerRoute.Home, ManagerRoute.Authorization, ManagerRoute.Modules, ManagerRoute.Settings)
    }
}

@Composable
internal fun rememberManagerNavigator(leaveGuard: NavigationLeaveGuard = remember { NavigationLeaveGuard() }): ManagerNavigator {
    val stack = rememberSaveable(saver = listSaver<NavBackStack<ManagerRoute>, ManagerRoute>(
        save = { it.toList() },
        restore = { saved ->
            // Older saved stacks kept Home underneath the selected tab.
            val routes = if (saved.getOrNull(1) in ManagerNavigator.tabs) saved.drop(1) else saved
            NavBackStack(*routes.toTypedArray())
        },
    )) { NavBackStack<ManagerRoute>(ManagerRoute.Home) }
    return remember(stack, leaveGuard) { ManagerNavigator(stack, leaveGuard) }
}
