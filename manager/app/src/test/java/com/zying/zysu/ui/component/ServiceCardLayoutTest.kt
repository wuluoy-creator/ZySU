package com.zying.zysu.ui.component

import com.itos.coui.theme.CouiTheme
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.zying.zysu.R
import com.zying.zysu.integrity.KsudIntegrityStatus
import com.zying.zysu.ui.screen.home.HomeFact
import com.zying.zysu.ui.screen.home.HomeOverview
import com.zying.zysu.ui.screen.home.HomeOverviewState
import com.zying.zysu.ui.screen.home.HomeStatusPresentation
import com.zying.zysu.ui.sumh.SUMHStatusSummaryCard
import com.zying.zysu.ui.sumh.util.SUMHUiAdapter
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35], qualifiers = "en-w320dp-h900dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ServiceCardLayoutTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val longVersion = "v3.6.2-release-2026-build-with-extra-runtime-diagnostics"
    private val longProtocol = "13-runtime-protocol-with-extra-driver-diagnostics"
    private val system = SUMHUiAdapter.SystemInfo("6.12.0", "/dev/sumh", emptyList(), emptyList(), false, null,
        viewsEnabled = true)

    @Test fun mainCardSpansBothServiceCardsAndOpensInstallInBothStates() {
        val installed = mutableStateOf(true)
        var installs = 0
        val working = compose.activity.getString(R.string.home_working)
        val missing = compose.activity.getString(R.string.home_not_installed)
        show {
            HomeOverview(
                state = HomeOverviewState(HomeStatusPresentation(
                    title = if (installed.value) working else missing,
                    installed = installed.value,
                    version = HomeFact("kernel", "Kernel version", "v9.8.7").takeIf { installed.value },
                )),
                onInstall = { installs++ },
                onAuthenticate = {},
                daemon = { KsudFixture(it.testTag("ksud-card")) },
                kernel = { SumhFixture(it.testTag("sumh-card")) },
                warnings = {},
            )
        }
        val main = compose.onNodeWithTag("home-main-card").getUnclippedBoundsInRoot()
        val ksud = compose.onNodeWithTag("ksud-card").getUnclippedBoundsInRoot()
        val sumh = compose.onNodeWithTag("sumh-card").getUnclippedBoundsInRoot()
        assertEquals(main.top, ksud.top)
        assertEquals(main.bottom, sumh.bottom)
        assertEquals(ksud.left to ksud.right, sumh.left to sumh.right)
        assertTrue(main.right < ksud.left && ksud.bottom < sumh.top)
        listOf("ksud", "sumh").forEach { service ->
            val header = bounds("service-$service-header")
            val info = bounds("service-$service-info")
            val value = bounds("service-$service-value")
            val status = bounds("service-$service-status")
            assertTrue(header.right <= info.left && header.top in info.top..info.bottom)
            assertTrue(info.bottom <= value.top && value.bottom <= status.top)
        }
        val status = compose.onNodeWithText(working, useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        val version = compose.onNodeWithText("v9.8.7", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(status.bottom <= version.top)
        compose.onNodeWithText(compose.activity.getString(R.string.app_name), useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("home-main-card").performClick()
        compose.runOnIdle { installed.value = false }
        compose.onNodeWithText(missing, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("home-main-card").performClick()
        compose.runOnIdle { assertEquals(2, installs) }
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()

    @Test fun largeFontFullWidthCardsGrowWithoutTruncatingLabelsOrStatus() {
        show(fontScale = 2f, dark = true) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                KsudFixture(Modifier.fillMaxWidth().testTag("ksud-card"))
                SumhFixture(Modifier.fillMaxWidth().testTag("sumh-card"))
            }
        }
        listOf("ksud", "sumh").forEach { service ->
            val card = compose.onNodeWithTag("$service-card").fetchSemanticsNode().boundsInRoot
            listOf("header", "value", "status").forEach { row ->
                val child = compose.onNodeWithTag("service-$service-$row", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                assertTrue(child.left >= card.left && child.right <= card.right && child.bottom <= card.bottom)
            }
            compose.onNodeWithTag("service-$service-info").assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithText(compose.activity.getString(R.string.service_card_protocol)).assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.home_sumh_views_on)).assertIsDisplayed()
    }

    @Test fun serviceActionsRemainIndependentFromDetails() {
        var syncs = 0
        var refreshes = 0
        show {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                KsudFixture(Modifier.fillMaxWidth().testTag("ksud-card"), sync = { syncs++ })
                SumhFixture(Modifier.fillMaxWidth().testTag("sumh-card"), refresh = { refreshes++ })
            }
        }
        compose.onNodeWithTag("service-ksud-header", useUnmergedTree = true).performTouchInput { click() }
        compose.onNodeWithTag("service-sumh-header", useUnmergedTree = true).performTouchInput { click() }
        assertEquals(1, syncs)
        assertEquals(1, refreshes)
        compose.onNodeWithText(longVersion, substring = true).assertDoesNotExist()
        compose.onNodeWithTag("service-ksud-info").performClick()
        compose.onNodeWithText(longVersion, substring = true).assertIsDisplayed()
        assertEquals(1, syncs)
        compose.onNodeWithText(compose.activity.getString(android.R.string.ok)).performClick()
        compose.onNodeWithTag("service-sumh-info").performClick()
        compose.onNodeWithText(longProtocol, substring = true).assertIsDisplayed()
        assertEquals(1, refreshes)
    }

    @Test fun loadingDisablesMutationsButKeepsVersionDetailsReadable() {
        show {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                KsudFixture(Modifier.fillMaxWidth().testTag("ksud-card"), loading = true)
                SumhFixture(Modifier.fillMaxWidth().testTag("sumh-card"), loading = true)
            }
        }
        compose.onNodeWithTag("ksud-card").assertIsNotEnabled()
        compose.onNodeWithTag("sumh-card").assertIsNotEnabled()
        compose.onNodeWithTag("service-sumh-info").assertIsEnabled().performClick()
        compose.onNodeWithText(longProtocol, substring = true).assertIsDisplayed()
    }

    @Test fun protocolMismatchKeepsFullSelectableReasonBehindDetails() {
        val diagnostic = "Kernel protocol mismatch: expected 13, received 12; runtime details remain available."
        show {
            SUMHStatusSummaryCard(SUMHUiAdapter.SUMHStatus.AVAILABLE, longProtocol,
                system.copy(sumhMismatch = true, mismatchMessage = diagnostic), {}, modifier = Modifier.fillMaxWidth())
        }
        compose.onNodeWithText(diagnostic, substring = true).assertDoesNotExist()
        compose.onNodeWithText(compose.activity.getString(R.string.home_status_protocol_mismatch)).assertIsDisplayed()
        compose.onNodeWithTag("service-sumh-info").performClick()
        compose.onNodeWithText(diagnostic, substring = true).assertIsDisplayed()
    }

    @Test fun dedicatedStatusScreenRetainsRuntimeFields() {
        show {
            SUMHStatusSummaryCard(SUMHUiAdapter.SUMHStatus.AVAILABLE, "13", system, {},
                modifier = Modifier.fillMaxWidth(), includeRuntimeDetails = true, includeKernel = true)
        }
        compose.onNodeWithText(system.kernel).assertIsDisplayed()
        compose.onNodeWithText(system.mountBase).assertIsDisplayed()
    }

    @Composable
    private fun KsudFixture(modifier: Modifier, loading: Boolean = false, sync: () -> Unit = {}) {
        KsudStatusCard(longVersion, longVersion, KsudIntegrityStatus.MATCH, loading, false, null, null, sync, modifier)
    }

    @Composable
    private fun SumhFixture(modifier: Modifier, loading: Boolean = false, refresh: () -> Unit = {}) {
        SUMHStatusSummaryCard(SUMHUiAdapter.SUMHStatus.AVAILABLE, longProtocol, system, refresh, modifier, loading)
    }

    private fun show(fontScale: Float = 1f, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                CouiTheme(darkTheme = dark) {
                    SurfaceBox(Modifier.fillMaxSize()) { Column(Modifier.fillMaxWidth().padding(16.dp)) { content() } }
                }
            }
        }
    }
}
