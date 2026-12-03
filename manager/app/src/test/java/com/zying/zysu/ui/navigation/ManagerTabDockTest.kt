package com.zying.zysu.ui.navigation

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.navigation3.runtime.NavBackStack
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.R
import com.zying.zysu.ui.component.Page
import com.zying.zysu.ui.util.NavigationLeaveGuard
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
    fun hiddenDockLetsTheDetailPageReceiveTouches() {
        val navigator = ManagerNavigator(NavBackStack<ManagerRoute>(ManagerRoute.Home), NavigationLeaveGuard())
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
    }

    private fun SemanticsNodeInteraction.visiblePlacement() =
        assertIsDisplayed().fetchSemanticsNode().let { it.id to it.boundsInRoot }
}
