package com.zying.zysu.ui.theme

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeCardArtworkStoreTest {
    @Test fun preservesOriginalImageAndFramingUntilTheUserRemovesIt() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val source = File(context.cacheDir, "home-artwork.png")
        val bitmap = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888)
        bitmap.setPixel(20, 15, Color.RED)
        source.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()

        assertEquals(ArtworkImportResult.Success, HomeCardArtworkStore.import(context, Uri.fromFile(source)))
        val frame = HomeCardArtworkTransform(2f, 0.25f, -0.3f)
        HomeCardArtworkStore.setTransform(context, frame)
        HomeCardArtworkStore.setCrop(context, false)
        HomeCardArtworkStore.setOverlayOpacity(context, 0f)
        val artwork = HomeCardArtworkStore.read(context)
        val stored = assertNotNull(artwork.file)
        assertContentEquals(source.readBytes(), stored.readBytes())
        assertEquals(frame, artwork.transform)
        assertFalse(artwork.crop)
        assertEquals(0f, artwork.overlayOpacity)
        assertTrue(HomeCardArtworkStore.clear(context))
        assertNull(HomeCardArtworkStore.read(context).file)
        assertFalse(stored.exists())
        assertTrue(source.exists())
    }

    @Test fun globalImageAndOpacityAreSavedSeparatelyFromTheMainCard() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val source = File(context.cacheDir, "wallpaper.png")
        val bitmap = Bitmap.createBitmap(16, 24, Bitmap.Config.ARGB_8888)
        source.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()

        assertEquals(ArtworkImportResult.Success, AppBackgroundPreferences.import(context, Uri.fromFile(source)))
        val original = AppBackgroundPreferences.read(context)
        assertEquals(0.70f, original.resolvedOverlayOpacity(dark = false))
        assertEquals(0.76f, original.resolvedOverlayOpacity(dark = true))

        AppBackgroundPreferences.setComponentOpacity(context, 0.4f)
        AppBackgroundPreferences.setOverlayOpacity(context, 0f)
        val background = AppBackgroundPreferences.read(context)
        val saved = assertNotNull(background.file)
        assertContentEquals(source.readBytes(), saved.readBytes())
        assertEquals(0.4f, background.componentOpacity)
        assertEquals(0f, background.resolvedOverlayOpacity(dark = false))
        assertNull(HomeCardArtworkStore.read(context).file)
        assertTrue(AppBackgroundPreferences.remove(context))
        assertEquals(AppBackground(), AppBackgroundPreferences.read(context))
        assertFalse(saved.exists())

        assertEquals(ArtworkImportResult.Success, AppBackgroundPreferences.import(context, Uri.fromFile(source)))
        val reset = AppBackgroundPreferences.read(context)
        assertEquals(1f, reset.componentOpacity)
        assertEquals(0.70f, reset.resolvedOverlayOpacity(dark = false))
        assertEquals(0.76f, reset.resolvedOverlayOpacity(dark = true))
    }
}
