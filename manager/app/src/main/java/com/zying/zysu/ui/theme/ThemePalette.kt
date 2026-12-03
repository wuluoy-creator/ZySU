package com.zying.zysu.ui.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import com.itos.coui.theme.CouiColorScheme
import com.itos.coui.theme.CouiPresets
import com.zying.zysu.R

internal enum class ThemePalette(@param:StringRes val label: Int) {
    Default(R.string.appearance_palette_default),
    Ocean(R.string.appearance_palette_ocean),
    Forest(R.string.appearance_palette_forest),
    Violet(R.string.appearance_palette_violet),
    Ember(R.string.appearance_palette_ember),
    Custom(R.string.appearance_palette_custom),
}

internal fun ThemePalette.colors(dark: Boolean): CouiColorScheme = when (this) {
    ThemePalette.Default, ThemePalette.Custom -> if (dark) CouiPresets.Dark else CouiPresets.Light
    ThemePalette.Ocean -> if (dark) palette(true, 0xFF101A22, 0xFF1C2A35, 0xFF2473A6, 0xFF96D1FF)
        else palette(false, 0xFFEEF4F8, 0xFFFAFDFF, 0xFF155D8D)
    ThemePalette.Forest -> if (dark) palette(true, 0xFF111D17, 0xFF1D2D24, 0xFF266B51, 0xFF9CD8BA)
        else palette(false, 0xFFEEF5F0, 0xFFFAFEFB, 0xFF24674E)
    ThemePalette.Violet -> if (dark) palette(true, 0xFF1B1525, 0xFF2B2237, 0xFF774CAB, 0xFFD9BBFF)
        else palette(false, 0xFFF4F0F9, 0xFFFEFBFF, 0xFF69429D)
    ThemePalette.Ember -> if (dark) palette(true, 0xFF211710, 0xFF32241D, 0xFFA14D2C, 0xFFFFBC98)
        else palette(false, 0xFFFAF0E9, 0xFFFFFCF9, 0xFF9B4524)
}

private fun palette(dark: Boolean, background: Long, surface: Long, accent: Long, ink: Long = accent): CouiColorScheme {
    val base = if (dark) CouiPresets.Dark else CouiPresets.Light
    val panel = Color(surface)
    val raised = if (dark) Color.White.copy(alpha = 0.08f).compositeOver(panel) else panel
    return base.copy(
        accent = Color(ink), onAccent = Color.White, accentOnSurface = Color(ink),
        controlAccentOverride = Color(accent), checkboxAccent = Color(accent), menuCheckboxAccent = Color(ink),
        background = Color(background), card = panel, surface = raised, container = raised, menuSurface = raised,
        onSurfaceVariant = base.onSurfaceVariant.copy(alpha = 0.72f),
    )
}

internal enum class PaletteRole(@param:StringRes val label: Int, val color: (CouiColorScheme) -> Color) {
    Accent(R.string.appearance_color_accent, CouiColorScheme::accent),
    OnAccent(R.string.appearance_color_on_accent, CouiColorScheme::onAccent),
    AccentText(R.string.appearance_color_accent_text, CouiColorScheme::accentOnSurface),
    Background(R.string.appearance_color_background, CouiColorScheme::background),
    Card(R.string.appearance_color_card, CouiColorScheme::card),
    Surface(R.string.appearance_color_surface, CouiColorScheme::surface),
    Container(R.string.appearance_color_container, CouiColorScheme::container),
    Menu(R.string.appearance_color_menu, CouiColorScheme::menuSurface),
    Text(R.string.appearance_color_text, CouiColorScheme::onSurface),
    SecondaryText(R.string.appearance_color_secondary_text, CouiColorScheme::onSurfaceVariant),
    Outline(R.string.appearance_color_outline, CouiColorScheme::outlineVariant),
    Control(R.string.appearance_color_control, CouiColorScheme::controlAccent),
    Checkbox(R.string.appearance_color_checkbox, CouiColorScheme::checkboxAccent),
    MenuCheckbox(R.string.appearance_color_menu_checkbox, CouiColorScheme::menuCheckboxAccent),
}

internal fun paletteFromColors(colors: List<Color>): CouiColorScheme {
    fun color(role: PaletteRole) = colors[role.ordinal]
    return CouiColorScheme(
        accent = color(PaletteRole.Accent), onAccent = color(PaletteRole.OnAccent),
        accentOnSurface = color(PaletteRole.AccentText), background = color(PaletteRole.Background),
        card = color(PaletteRole.Card), surface = color(PaletteRole.Surface), container = color(PaletteRole.Container),
        menuSurface = color(PaletteRole.Menu), onSurface = color(PaletteRole.Text),
        onSurfaceVariant = color(PaletteRole.SecondaryText), outlineVariant = color(PaletteRole.Outline),
        controlAccentOverride = color(PaletteRole.Control), checkboxAccent = color(PaletteRole.Checkbox),
        menuCheckboxAccent = color(PaletteRole.MenuCheckbox),
    )
}

internal fun Color.paletteHex(): String {
    val argb = toArgb().toUInt().toString(16).padStart(8, '0').uppercase()
    return "#" + if (argb.startsWith("FF")) argb.drop(2) else argb
}

private val hexColor = Regex("[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")

internal fun parsePaletteHex(text: String): Color? {
    val hex = text.trim().removePrefix("#")
    if (!hexColor.matches(hex)) return null
    return Color((if (hex.length == 6) "FF$hex" else hex).toLong(16))
}

@Immutable
internal data class ThemePaletteSelection(
    val palette: ThemePalette = ThemePalette.Default,
    val customLight: CouiColorScheme? = null,
    val customDark: CouiColorScheme? = null,
) {
    fun custom(dark: Boolean) = if (dark) customDark else customLight
    fun colors(dark: Boolean) = (if (palette == ThemePalette.Custom) custom(dark) else null) ?: palette.colors(dark)
}

internal val LocalThemePalette = staticCompositionLocalOf { ThemePaletteSelection() }

internal object ThemePalettePreferences {
    fun preferences(context: Context): SharedPreferences = context.getSharedPreferences("theme_colors", Context.MODE_PRIVATE)

    fun read(context: Context): ThemePaletteSelection {
        val values = preferences(context).all
        val chosen = ThemePalette.entries.firstOrNull { it.name == values["palette"] } ?: ThemePalette.Default
        fun readCustom(dark: Boolean): CouiColorScheme? {
            val colors = PaletteRole.entries.map { role ->
                val argb = values[colorKey(dark, role)] as? Int ?: return null
                Color(argb)
            }
            return paletteFromColors(colors)
        }
        return ThemePaletteSelection(chosen, readCustom(false), readCustom(true))
    }

    fun select(context: Context, palette: ThemePalette) {
        preferences(context).edit { putString("palette", palette.name) }
    }

    fun saveCustom(context: Context, light: CouiColorScheme, dark: CouiColorScheme) {
        preferences(context).edit {
            for (role in PaletteRole.entries) {
                putInt(colorKey(false, role), role.color(light).toArgb())
                putInt(colorKey(true, role), role.color(dark).toArgb())
            }
            putString("palette", ThemePalette.Custom.name)
        }
    }

    private fun colorKey(dark: Boolean, role: PaletteRole) = "${if (dark) "dark" else "light"}_${role.name}"
}

@Composable
internal fun rememberThemePalette(): ThemePaletteSelection {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { ThemePalettePreferences.preferences(context) }
    var selection by remember(prefs) { mutableStateOf(ThemePalettePreferences.read(context)) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> selection = ThemePalettePreferences.read(context) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        selection = ThemePalettePreferences.read(context)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return selection
}
