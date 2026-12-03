package com.zying.zysu.ui.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.core.content.edit
import com.itos.coui.theme.CouiTypography
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class FontAppearance(
    val scale: Float = 1f,
    val font: CustomFontState = CustomFontState(),
    val useCustomFont: Boolean = false,
)

internal val LocalFontAppearance = staticCompositionLocalOf { FontAppearance() }
internal val LocalAppFontFamily = staticCompositionLocalOf<FontFamily?> { null }

@Composable
internal fun rememberAppTypography(): CouiTypography {
    val family = LocalAppFontFamily.current
    return remember(family) {
        val base = CouiTypography()
        if (family == null) base else base.copy(
            body = base.body.copy(fontFamily = family),
            label = base.label.copy(fontFamily = family),
            menuItem = base.menuItem.copy(fontFamily = family),
            chipLabelFontFamily = family,
            dialogTitleFontFamily = family,
            dialogMessageFontFamily = family,
            dialogButtonFontFamily = family,
            dialogInputFontFamily = family,
            dialogCounterFontFamily = family,
        )
    }
}

internal val FontScaleRange = 0.85f..1.50f

private const val SCALE_KEY = "font_scale"
private const val FAMILY_KEY = "font_family"

internal fun saveFontScale(context: Context, scale: Float) {
    CustomFontStore.prefs(context).edit { putFloat(SCALE_KEY, scale.coerceIn(FontScaleRange)) }
}

internal fun selectCustomFont(context: Context, enabled: Boolean) {
    CustomFontStore.prefs(context).edit { putString(FAMILY_KEY, if (enabled) "custom" else "system") }
}

@Composable
internal fun ProvideFontAppearance(content: @Composable () -> Unit) {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { CustomFontStore.prefs(context) }
    fun readScale() = prefs.getFloat(SCALE_KEY, 1f).takeIf { it.isFinite() }?.coerceIn(FontScaleRange) ?: 1f
    var scale by remember(prefs) { mutableFloatStateOf(readScale()) }
    var useCustom by remember(prefs) { mutableStateOf(prefs.getString(FAMILY_KEY, null) == "custom") }
    var fileName by remember(prefs) { mutableStateOf(prefs.getString(CustomFontStore.FILE_KEY, null)) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == SCALE_KEY) scale = readScale()
            if (key == null || key == FAMILY_KEY) useCustom = prefs.getString(FAMILY_KEY, null) == "custom"
            if (key == null || key == CustomFontStore.FILE_KEY) fileName = prefs.getString(CustomFontStore.FILE_KEY, null)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        listener.onSharedPreferenceChanged(prefs, null)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val stored by produceState(CustomFontState(), fileName, context) {
        value = if (fileName == null) CustomFontState()
        else withContext(Dispatchers.IO) { CustomFontStore.load(context) }
    }
    val font = if (fileName == null) CustomFontState() else stored
    val appearance = FontAppearance(scale, font, useCustom && font.typeface != null)
    val systemDensity = LocalDensity.current
    val density = remember(systemDensity, scale) {
        if (scale == 1f) systemDensity else Density(systemDensity.density, systemDensity.fontScale * scale)
    }
    val typeface = font.typeface.takeIf { appearance.useCustomFont }
    val family = remember(typeface) { typeface?.let { FontFamily(it) } }
    CompositionLocalProvider(
        LocalFontAppearance provides appearance,
        LocalAppFontFamily provides family,
        LocalDensity provides density,
        content = content,
    )
}
