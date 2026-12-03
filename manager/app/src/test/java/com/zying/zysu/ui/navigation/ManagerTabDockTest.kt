package com.zying.zysu.ui.navigation

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.R
import com.zying.zysu.ui.component.Page
import kotlin.test.assertEquals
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

    private fun SemanticsNodeInteraction.visiblePlacement() =
        assertIsDisplayed().fetchSemanticsNode().let { it.id to it.boundsInRoot }
}
