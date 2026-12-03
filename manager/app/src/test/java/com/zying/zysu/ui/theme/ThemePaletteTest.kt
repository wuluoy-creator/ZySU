package com.zying.zysu.ui.theme

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.screen.moreSettings.component.ThemePaletteSetting
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33], qualifiers = "w360dp-h760dp-xhdpi")
class ThemePaletteTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun selectsAPresetAndAppliesAnEditedColor() {
        val context = compose.activity
        ThemePreference.save(context, ThemeMode.Light)
        var appliedAccent = Color.Unspecified
        compose.setContent {
            ZysuTheme {
                val accent = CouiTheme.colorScheme.accent
                SideEffect { appliedAccent = accent }
                ThemePaletteSetting()
            }
        }
        fun openPalettes() = compose.onNodeWithText(context.getString(R.string.appearance_theme_colors)).performClick()
        openPalettes()
        compose.onNodeWithText(context.getString(R.string.appearance_palette_ocean)).performClick()
        compose.runOnIdle { assertEquals(ThemePalette.Ocean, ThemePalettePreferences.read(context).palette) }
        openPalettes()
        compose.onNodeWithText(context.getString(R.string.appearance_palette_custom)).performClick()
        compose.onNodeWithText(context.getString(R.string.theme_light)).performClick()
        val label = context.getString(R.string.appearance_color_accent)
        val colorField = compose.onNode(hasSetTextAction() and hasText(label))
        val apply = compose.onNodeWithText(context.getString(R.string.appearance_palette_apply))
        colorField.performTextReplacement("#xyz")
        apply.assertIsNotEnabled()
        colorField.performTextReplacement("#63479E")
        apply.assertIsEnabled().performClick()
        compose.runOnIdle {
            val saved = ThemePalettePreferences.read(context)
            assertEquals(ThemePalette.Custom, saved.palette)
            assertEquals(Color(0xFF63479E), saved.colors(dark = false).accent)
            assertEquals(ThemePalette.Ocean.colors(dark = true).accent, saved.colors(dark = true).accent)
            assertEquals(saved.colors(dark = false).accent, appliedAccent)
        }
    }
}
