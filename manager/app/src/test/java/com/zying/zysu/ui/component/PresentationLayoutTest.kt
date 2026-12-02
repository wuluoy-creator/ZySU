package com.zying.zysu.ui.component

import com.zying.zysu.ui.component.AppText
import com.zying.zysu.ui.component.SurfaceBox
import com.itos.coui.theme.CouiTheme
import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.zying.zysu.R
import com.zying.zysu.ui.screen.WorkspaceTabs
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35], qualifiers = "w375dp-h900dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PresentationLayoutTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun lightPhone() = verify("phone-light", dark = false)
    @Test fun darkPhone() = verify("phone-dark", dark = true)
    @Test fun largeTextKeepsFiltersReachable() = verify("phone-large-text", dark = false, fontScale = 2f)

    @Test
    @Config(qualifiers = "w800dp-h375dp-land-mdpi")
    fun landscapeKeepsContentScrollable() = verify("landscape", dark = true)

    private fun verify(name: String, dark: Boolean, fontScale: Float = 1f) {
        val selection = mutableIntStateOf(0)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                CouiTheme(darkTheme = dark) {
                    SurfaceBox(Modifier.fillMaxSize()) {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            AppText("ZySU")
                            ListOverview("Installed modules", "12 total · 9 enabled · 2 pending restart",
                                listOf("All", "Enabled", "Disabled", "Pending restart"), selection.intValue,
                                { selection.intValue = it })

                            WorkspaceTabs(listOf("Mount", "Isolation settings", "Active rules", "Kstat", "Maps"), 0, {})
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Installed modules").assertIsDisplayed()
        saveFrame(name)
        compose.onNodeWithText("Pending restart").performScrollTo().performClick()
        assertEquals(3, selection.intValue)
        compose.onNodeWithText("Pending restart").assertIsSelected()
    }

    private fun saveFrame(name: String) {
        // Local visual artifacts complement behavior assertions; CI also exercises native rendering.
        val output = File("../../out/fina-ui/$name.png")
        output.parentFile?.mkdirs()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        output.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
