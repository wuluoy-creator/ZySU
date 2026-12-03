package com.zying.zysu.ui.theme

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import java.io.File

/** Offsets move the image from the card center by a fraction of the scaled image dimensions. */
internal data class HomeCardArtworkTransform(
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
)

internal data class HomeCardArtwork(
    val file: File? = null,
    val scale: Float = 1f,
    val crop: Boolean = true,
    val overlayOpacity: Float = HomeCardArtworkStore.DEFAULT_OVERLAY_OPACITY,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
) {
    val transform: HomeCardArtworkTransform
        get() = HomeCardArtworkTransform(scale, offsetX, offsetY)

    fun withTransform(transform: HomeCardArtworkTransform) = copy(
        scale = transform.scale, offsetX = transform.offsetX, offsetY = transform.offsetY,
    )
}

internal object HomeCardArtworkStore {
    const val MIN_SCALE = 0.25f
    const val MAX_SCALE = 8f
    const val MAX_OFFSET = 0.5f
    const val DEFAULT_OVERLAY_OPACITY = 0.35f
    private val images = ArtworkFiles("home_card_artwork", "home-card-artwork") {
        putFloat("scale", 1f)
        putFloat("offset_x", 0f)
        putFloat("offset_y", 0f)
        putBoolean("crop", true)
    }
    internal fun preferences(context: Context) = images.preferences(context)
    internal fun validScale(value: Float) = if (value.isFinite()) value.coerceIn(MIN_SCALE, MAX_SCALE) else 1f
    internal fun validOffset(value: Float) = if (value.isFinite()) value.coerceIn(-MAX_OFFSET, MAX_OFFSET) else 0f
    internal fun validOverlayOpacity(value: Float) =
        if (value.isFinite()) value.coerceIn(0f, 1f) else DEFAULT_OVERLAY_OPACITY

    fun read(context: Context): HomeCardArtwork {
        val values = preferences(context).all
        return HomeCardArtwork(
            file = images.file(context, values),
            scale = validScale(values["scale"] as? Float ?: 1f),
            crop = values["crop"] as? Boolean ?: true,
            overlayOpacity = validOverlayOpacity(values["overlay_opacity"] as? Float ?: DEFAULT_OVERLAY_OPACITY),
            offsetX = validOffset(values["offset_x"] as? Float ?: 0f),
            offsetY = validOffset(values["offset_y"] as? Float ?: 0f),
        )
    }

    fun setTransform(context: Context, transform: HomeCardArtworkTransform) {
        preferences(context).edit {
            putFloat("scale", validScale(transform.scale))
            putFloat("offset_x", validOffset(transform.offsetX))
            putFloat("offset_y", validOffset(transform.offsetY))
        }
    }

    fun setCrop(context: Context, crop: Boolean) {
        preferences(context).edit { putBoolean("crop", crop) }
    }

    fun setOverlayOpacity(context: Context, opacity: Float) {
        preferences(context).edit { putFloat("overlay_opacity", validOverlayOpacity(opacity)) }
    }

    suspend fun import(context: Context, uri: Uri) = images.import(context, uri)

    suspend fun clear(context: Context) = images.clear(context)
}

@Composable
internal fun rememberHomeCardArtwork(): HomeCardArtwork {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { HomeCardArtworkStore.preferences(context) }
    var artwork by remember(prefs) { mutableStateOf(HomeCardArtworkStore.read(context)) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> artwork = HomeCardArtworkStore.read(context) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        artwork = HomeCardArtworkStore.read(context)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return artwork
}
