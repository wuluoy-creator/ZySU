package com.zying.zysu.ui.component

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.R
import com.zying.zysu.ui.sumh.LogsTab
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33], qualifiers = "w1000dp-h760dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageLayoutTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun headerAccessoriesAndCardsAlignOnWideScreens() {
        compose.setContent {
            CouiTheme {
                var selected by remember { mutableIntStateOf(0) }
                Page(topBar = {
                    SearchHeader(
                        title = { PageTitle("Page") },
                        query = "",
                        onQueryChange = {},
                        hint = "Search",
                        accessories = {
                            PageTabs(listOf("First", "Second"), selected, { selected = it })
                        },
                    )
                }) { insets ->
                    Column(Modifier.padding(insets)) {
                        Panel(Modifier.testTag("card")) { AppText("Card") }
                        PageGroup(title = "Group") {
                            AppText("Row", Modifier.fillMaxWidth().testTag("group row"))
                        }
                    }
                }
            }
        }

        val search = compose.onNodeWithContentDescription("Search").getUnclippedBoundsInRoot()
        val firstTab = compose.onNodeWithText("First").getUnclippedBoundsInRoot()
        val card = compose.onNodeWithTag("card").getUnclippedBoundsInRoot()
        val group = compose.onNodeWithTag("group row").getUnclippedBoundsInRoot()
        assertEquals(840.dp, card.right - card.left)
        assertEquals(card.left to card.right, search.left to search.right)
        assertEquals(card.left, firstTab.left)
        assertEquals(card.left to card.right, group.left to group.right)
        assertTrue(search.bottom <= firstTab.top)
        assertTrue(firstTab.bottom <= card.top)
        compose.onNodeWithText("Second").performClick().assertIsSelected()
    }

    @Test
    @Config(sdk = [32], qualifiers = "en-w375dp-h900dp-mdpi")
    fun runtimeLogToolbarAndConsoleSitBelowHeaderWithFiltersInMenu() {
        val filterLabel = compose.activity.getString(R.string.sumh_logs_filter)
        val actionsLabel = compose.activity.getString(R.string.sumh_logs_actions)
        val log = "[INFO] Log entry"
        compose.setContent {
            CouiTheme {
                Page(topBar = {
                    SearchHeader(title = { PageTitle("Diagnostics") }, query = "", onQueryChange = {}, hint = "Search logs",
                        accessories = { PageTabs(listOf("Options", "Runtime logs"), 1, {}) })
                }) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding)) {
                        LogsTab(false, {}, log, "", {}, {})
                    }
                }
            }
        }

        val tab = compose.onNodeWithText("Runtime logs").getUnclippedBoundsInRoot()
        val toolbar = compose.onNodeWithContentDescription(actionsLabel).getUnclippedBoundsInRoot()
        val console = compose.onNodeWithText(log, substring = true).getUnclippedBoundsInRoot()
        assertTrue(tab.bottom < toolbar.top)
        assertTrue(toolbar.bottom < console.top)
        compose.onNodeWithText(filterLabel).assertDoesNotExist()
        compose.onNodeWithContentDescription(actionsLabel).performClick()
        compose.onNodeWithText(filterLabel).assertIsDisplayed()
    }

}