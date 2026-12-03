package com.zying.zysu.ui.navigation

import android.app.Application
import androidx.navigation3.runtime.NavBackStack
import com.zying.zysu.ui.util.NavigationLeaveGuard
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class ManagerNavigatorTest {
    @Test
    fun secondaryPagesPopBeforeLeavingTheirTab() {
        val stack = NavBackStack<ManagerRoute>(ManagerRoute.Home)
        val navigator = ManagerNavigator(stack, NavigationLeaveGuard())
        navigator.navigate(ManagerRoute.Settings)
        assertEquals(listOf(ManagerRoute.Settings), stack.toList())
        navigator.navigate(ManagerRoute.Modules)
        assertEquals(listOf(ManagerRoute.Modules), stack.toList())
        navigator.navigate(ManagerRoute.Repository)
        navigator.navigate(ManagerRoute.RepositoryModule("source", "module"))
        assertEquals(listOf(ManagerRoute.Modules, ManagerRoute.Repository,
            ManagerRoute.RepositoryModule("source", "module")), stack.toList())
        navigator.popBackStack()
        assertEquals(ManagerRoute.Repository, navigator.current)
        navigator.popBackStack()
        assertEquals(ManagerRoute.Modules, navigator.current)
        assertEquals(listOf(ManagerRoute.Modules), stack.toList())
        navigator.popBackStack()
        navigator.popBackStack()
        assertEquals(listOf(ManagerRoute.Home), stack.toList())
    }

    @Test
    fun savingGuardsBothBackAndTabSelection() {
        val owner = Any()
        val guard = NavigationLeaveGuard()
        val navigator = ManagerNavigator(NavBackStack<ManagerRoute>(ManagerRoute.Home), guard)
        navigator.navigate(ManagerRoute.Authorization)
        guard.register(owner, ManagerRoute.Authorization) { _, intercepted -> intercepted() }
        navigator.popBackStack()
        navigator.navigate(ManagerRoute.Settings)
        assertEquals(ManagerRoute.Authorization, navigator.current)
        guard.unregister(owner)
        navigator.navigate(ManagerRoute.Settings)
        assertEquals(listOf(ManagerRoute.Settings), navigator.backStack.toList())
    }
}
