package com.zying.zysu.ui.navigation

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavBackStack
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.R
import com.zying.zysu.ui.component.Page
import com.zying.zysu.ui.component.compat.NavigationBarStyle
import com.zying.zysu.ui.component.compat.NavigationBarStylePreferences
import com.zying.zysu.ui.theme.AppBackground
import com.zying.zysu.ui.theme.LocalAppBackground
import com.zying.zysu.ui.util.NavigationLeaveGuard
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33], qualifiers = "w360dp-h760dp-xhdpi")
class ManagerTabDockTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun tabSwitchKeepsTheSameDockInPlaceDuringTheTransition() {
        compose.setContent {
            CouiTheme {
                ManagerNavDisplay(rememberManagerNavigator()) { Page {} }
            }
        }
        val home = compose.onNodeWithText(compose.activity.getString(R.string.home))
        val settings = compose.onNodeWithText(compose.activity.getString(R.string.settings))
        home.assertIsSelected()
        val initialPlacement = listOf(home.visiblePlacement(), settings.visiblePlacement())

        compose.mainClock.autoAdvance = false
        for (target in listOf(settings, home)) {
            target.performClick()
            compose.mainClock.advanceTimeBy(64)
            target.assertIsSelected()
            assertEquals(initialPlacement, listOf(home.visiblePlacement(), settings.visiblePlacement()))
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun tabsSlideSideBySideOverWallpaper() {
        val wallpaper = File(compose.activity.cacheDir, "tab-wallpaper.png")
        val bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.WHITE)
        wallpaper.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        compose.setContent {
            CouiTheme {
                CompositionLocalProvider(LocalAppBackground provides AppBackground(wallpaper)) {
                    ManagerNavDisplay(rememberManagerNavigator()) { route ->
                        Box(Modifier.fillMaxSize().testTag("tab-$route"))
                    }
                }
            }
        }
        val home = compose.onNodeWithText(compose.activity.getString(R.string.home))
        val settings = compose.onNodeWithText(compose.activity.getString(R.string.settings))
        val homePane = compose.onNodeWithTag("tab-${ManagerRoute.Home}")
        val settingsPane = compose.onNodeWithTag("tab-${ManagerRoute.Settings}")
        val viewport = homePane.visiblePlacement().second

        fun assertSideBySide() {
            val left = homePane.visiblePlacement().second
            val right = settingsPane.visiblePlacement().second
            assertEquals(viewport.left, left.left, 1f)
            assertEquals(viewport.right, right.right, 1f)
            assertEquals(left.right, right.left, 1f)
        }

        compose.mainClock.autoAdvance = false
        settings.performClick()
        compose.mainClock.advanceTimeBy(128)
        assertSideBySide()
        compose.mainClock.advanceTimeBy(320)
        homePane.assertDoesNotExist()
        assertEquals(viewport, settingsPane.visiblePlacement().second)

        home.performClick()
        compose.mainClock.advanceTimeBy(128)
        assertSideBySide()
        compose.mainClock.advanceTimeBy(320)
        settingsPane.assertDoesNotExist()
        assertEquals(viewport, homePane.visiblePlacement().second)
    }

    @Test
    fun rapidTabSwitchesRestoreTabStateWithoutCreatingAnotherViewModel() {
        var settingsModelsCreated = 0
        compose.setContent {
            CouiTheme {
                ManagerNavDisplay(rememberManagerNavigator()) { route ->
                    Page { padding ->
                        if (route == ManagerRoute.Settings) {
                            viewModel<SettingsProbeViewModel> {
                                settingsModelsCreated++
                                SettingsProbeViewModel()
                            }
                            var value by rememberSaveable { mutableIntStateOf(0) }
                            Box(Modifier.padding(padding).size(48.dp)
                                .testTag("settings-state-$value").clickable { value++ })
                        }
                    }
                }
            }
        }
        val home = compose.onNodeWithText(compose.activity.getString(R.string.home))
        val settings = compose.onNodeWithText(compose.activity.getString(R.string.settings))
        settings.performClick()
        compose.onNodeWithTag("settings-state-0").performClick()
        home.performClick()
        compose.onNodeWithTag("settings-state-1").assertDoesNotExist()

        compose.mainClock.autoAdvance = false
        for (target in listOf(settings, home, settings, home, settings)) {
            target.performClick()
            compose.mainClock.advanceTimeBy(64)
            target.assertIsSelected()
        }
        compose.mainClock.autoAdvance = true
        compose.onNodeWithTag("settings-state-1").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, settingsModelsCreated) }
    }

    @Test
    fun hiddenDockLetsTheDetailPageReceiveTouches() {
        val navigator = ManagerNavigator(NavBackStack<ManagerRoute>(ManagerRoute.Settings), NavigationLeaveGuard())
        var detailClicked = false
        compose.setContent {
            CouiTheme {
                ManagerNavDisplay(navigator) { route ->
                    Page {
                        if (route == ManagerRoute.MoreSettings) {
                            Box(Modifier.fillMaxSize().testTag("detail").clickable { detailClicked = true })
                        }
                    }
                }
            }
        }
        val settings = compose.onNodeWithText(compose.activity.getString(R.string.settings))
        val dockPosition = settings.visiblePlacement().second.center
        compose.runOnIdle { navigator.navigate(ManagerRoute.MoreSettings) }
        settings.assertDoesNotExist()
        val detail = compose.onNodeWithTag("detail").assertIsDisplayed()
        val position = dockPosition - detail.fetchSemanticsNode().boundsInRoot.topLeft
        detail.performTouchInput { click(position) }
        compose.runOnIdle { assertTrue(detailClicked) }
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settings.assertIsSelected()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText(compose.activity.getString(R.string.home)).assertIsSelected()
    }

    @Test
    fun drawerSelectionExpandsTheActiveTabWithinTheFixedDock() {
        NavigationBarStylePreferences.set(compose.activity, NavigationBarStyle.FloatingDrawer)
        try {
            compose.setContent {
                CouiTheme { ManagerNavDisplay(rememberManagerNavigator()) { Page {} } }
            }
            val home = compose.onNodeWithContentDescription(compose.activity.getString(R.string.home)).assertIsSelected()
            val settings = compose.onNodeWithContentDescription(compose.activity.getString(R.string.settings))
            val dock = compose.onNodeWithTag("navigation-floating_drawer").assertWidthIsEqualTo(192.dp)
            val original = dock.visiblePlacement()
            assertTrue(home.visiblePlacement().second.width > settings.visiblePlacement().second.width)
            settings.performClick().assertIsSelected()
            assertTrue(settings.visiblePlacement().second.width > home.visiblePlacement().second.width)
            assertEquals(original, dock.visiblePlacement())
        } finally {
            compose.runOnIdle { NavigationBarStylePreferences.set(compose.activity, NavigationBarStyle.Glass) }
        }
    }

    private class SettingsProbeViewModel : ViewModel()

    private fun SemanticsNodeInteraction.visiblePlacement() =
        assertIsDisplayed().fetchSemanticsNode().let { it.id to it.boundsInRoot }
}
