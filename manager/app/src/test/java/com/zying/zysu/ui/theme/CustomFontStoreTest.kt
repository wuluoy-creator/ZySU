package com.zying.zysu.ui.theme

import android.app.Application
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CustomFontStoreTest {
    @Test fun reloadsAnImportedFontAndKeepsItIfReplacementIsInvalid() {
        val context = RuntimeEnvironment.getApplication()
        val input = checkNotNull(javaClass.getResourceAsStream("/fixtures/custom-font/LiberationSans-Regular.ttf"))
        assertNotNull(CustomFontStore.import(context, "LiberationSans.ttf", input).typeface)
        val error = assertFailsWith<CustomFontException> {
            CustomFontStore.import(context, "broken.otf", "not a font".byteInputStream())
        }
        assertEquals(CustomFontProblem.INVALID, error.problem)
        val saved = CustomFontStore.load(context)
        assertEquals("LiberationSans.ttf", saved.name)
        assertNotNull(saved.typeface)
        CustomFontStore.remove(context)
        assertNull(CustomFontStore.load(context).typeface)
    }
}
