package com.zying.zysu.ui.component

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.R
import com.zying.zysu.ui.sumh.LogsTab
import com.zying.zysu.ui.theme.ProvideFontAppearance
import com.zying.zysu.ui.theme.ZysuColors
import ui.screen.moreSettings.MoreSettingsContent
import ui.screen.moreSettings.PreferenceCategory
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
    @Test
    @Config(sdk = [32], qualifiers = "en-w375dp-h900dp-mdpi")
    fun settingsSlidersFillTheirRowsAndTextSizeUpdatesWithoutChangingDp() {
        val category = mutableStateOf(PreferenceCategory.Appearance)
        var fontScale = 1f
        var dpScale = 1f
        var card = Color.Unspecified
        compose.setContent {
            ProvideFontAppearance {
                CouiTheme(darkTheme = true) {
                    val density = LocalDensity.current
                    val cardColor = ZysuColors.opaqueCard
                    SideEffect {
                        fontScale = density.fontScale
                        dpScale = density.density
                        card = cardColor
                    }
                    Page { padding -> MoreSettingsContent(category.value, contentPadding = padding) }
                }
            }
        }
        val initialFontScale = fontScale
        val initialDpScale = dpScale
        val sizeSlider = compose.onNodeWithContentDescription(compose.activity.getString(R.string.appearance_font_scale))
        sizeSlider.performScrollTo().assertWidthIsAtLeast(300.dp)
        sizeSlider.performSemanticsAction(SemanticsActions.SetProgress) { it(1.25f) }
        compose.runOnIdle {
            assertEquals(initialFontScale * 1.25f, fontScale, 0.001f)
            assertEquals(initialDpScale, dpScale)
            assertTrue(card.alpha == 1f && card.luminance() < 0.1f)
        }
        val dpiSlider = compose.onNodeWithContentDescription(compose.activity.getString(R.string.app_dpi_title))
            .performScrollTo().assertWidthIsAtLeast(300.dp)
        dpiSlider.performSemanticsAction(SemanticsActions.SetProgress) { it(320.5f) }
        assertEquals(320.5f, dpiSlider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current)
        compose.runOnIdle { category.value = PreferenceCategory.Display }
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.settings_module_description_max_lines))
            .performScrollTo().assertWidthIsAtLeast(300.dp)
    }

}