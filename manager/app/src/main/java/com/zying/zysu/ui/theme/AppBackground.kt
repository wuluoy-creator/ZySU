package com.zying.zysu.ui.theme

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Scale
import com.itos.coui.theme.CouiTheme
import java.io.File

@Immutable
internal data class AppBackground(
    val file: File? = null,
    val componentOpacity: Float = 1f,
    val overlayOpacity: Float? = null,
) {
    fun resolvedOverlayOpacity(dark: Boolean): Float = overlayOpacity ?: if (dark) 0.76f else 0.70f
}

internal val LocalAppBackground = staticCompositionLocalOf { AppBackground() }
internal val LocalPageBackground = staticCompositionLocalOf { Color.Unspecified }

@Composable
internal fun appPageBackground(): Color = LocalPageBackground.current.let {
    if (it.isSpecified) it else CouiTheme.colorScheme.background
}

internal object AppBackgroundPreferences {
    private const val OPACITY_KEY = "component_opacity"
    private const val OVERLAY_OPACITY_KEY = "overlay_opacity"
    private val images = ArtworkFiles("app_background", "app-background")

    fun imagePreferences(context: Context) = images.preferences(context)
    fun appearance(context: Context): SharedPreferences = context.getSharedPreferences("theme_prefs", Context.MODE_PRIVATE)

    fun read(context: Context): AppBackground {
        val imageValues = imagePreferences(context).all
        val file = images.file(context, imageValues) ?: return AppBackground()
        return AppBackground(
            file = file,
            componentOpacity = validOpacity(appearance(context).all[OPACITY_KEY] as? Float) ?: 1f,
            overlayOpacity = validOpacity(imageValues[OVERLAY_OPACITY_KEY] as? Float),
        )
    }

    suspend fun import(context: Context, uri: Uri): ArtworkImportResult {
        // With no active wallpaper, discard any opacity values left by an earlier image.
        if (images.file(context) == null) {
            resetComponentOpacity(context)
            imagePreferences(context).edit { remove(OVERLAY_OPACITY_KEY) }
        }
        return images.import(context, uri)
    }

    suspend fun remove(context: Context): Boolean {
        if (!images.clear(context)) return false
        resetComponentOpacity(context)
        return true
    }

    fun setComponentOpacity(context: Context, value: Float) {
        if (images.file(context) != null) appearance(context).edit { putFloat(OPACITY_KEY, validOpacity(value) ?: 1f) }
    }

    fun setOverlayOpacity(context: Context, value: Float) {
        val opacity = validOpacity(value) ?: return
        if (images.file(context) != null) imagePreferences(context).edit { putFloat(OVERLAY_OPACITY_KEY, opacity) }
    }

    private fun resetComponentOpacity(context: Context) = appearance(context).edit { remove(OPACITY_KEY) }

    private fun validOpacity(value: Float?): Float? = value?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
}

@Composable
internal fun rememberAppBackground(): AppBackground {
    val context = LocalContext.current.applicationContext
    val images = remember(context) { AppBackgroundPreferences.imagePreferences(context) }
    val appearance = remember(context) { AppBackgroundPreferences.appearance(context) }
    var background by remember(context) { mutableStateOf(AppBackgroundPreferences.read(context)) }
    DisposableEffect(images, appearance) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> background = AppBackgroundPreferences.read(context) }
        images.registerOnSharedPreferenceChangeListener(listener)
        appearance.registerOnSharedPreferenceChangeListener(listener)
        background = AppBackgroundPreferences.read(context)
        onDispose {
            images.unregisterOnSharedPreferenceChangeListener(listener)
            appearance.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    return background
}

/** A single wallpaper under the navigation scenes, also sampled by the dock. */
@Composable
internal fun AppBackgroundImage(
    file: File,
    background: Color,
    overlayOpacity: Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val request = remember(context, file) {
        ImageRequest.Builder(context).data(file).size(2048).scale(Scale.FIT).crossfade(false).build()
    }
    Box(modifier.background(background)) {
        AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize())
        Box(Modifier.fillMaxSize().background(background.copy(alpha = overlayOpacity)))
    }
}
