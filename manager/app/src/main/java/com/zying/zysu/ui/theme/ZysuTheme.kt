package com.zying.zysu.ui.theme

import android.content.Context
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiColor
import com.itos.coui.theme.CouiPresets
import com.itos.coui.theme.CouiTheme

internal enum class ThemeMode { System, Light, Dark }

internal object ThemePreference {
    private var selectedMode by mutableStateOf<ThemeMode?>(null)

    private fun prefs(context: Context) = context.getSharedPreferences("theme_prefs", Context.MODE_PRIVATE)

    @Composable
    fun mode(): ThemeMode {
        val context = LocalContext.current
        return selectedMode ?: remember(context) {
            when (prefs(context).getString("theme_mode", "system")) {
                "light" -> ThemeMode.Light
                "dark" -> ThemeMode.Dark
                else -> ThemeMode.System
            }
        }
    }

    fun save(context: Context, value: ThemeMode) {
        prefs(context).edit { putString("theme_mode", value.name.lowercase()) }
        selectedMode = value
    }
}

private val LocalOpaqueCard = staticCompositionLocalOf<Color?> { null }

@Composable
fun ZysuTheme(content: @Composable () -> Unit) {
    val window = LocalActivity.current?.window
    val dark = when (ThemePreference.mode()) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    SideEffect {
        window?.let {
            WindowCompat.getInsetsController(it, it.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val palette = rememberThemePalette()
    val artwork = rememberAppBackground()
    val base = remember(palette, dark) { palette.colors(dark) }
    val colors = remember(base, artwork.file != null, artwork.componentOpacity, dark, palette.palette) {
        val fallback = if (dark) CouiPresets.Dark else CouiPresets.Light
        base.copy(
            background = base.background.compositeOver(fallback.background),
            card = base.card.copy(alpha = base.card.alpha * artwork.componentOpacity),
            container = base.container.copy(alpha = base.container.alpha * artwork.componentOpacity),
            onSurfaceVariant = if (artwork.file != null && palette.palette != ThemePalette.Custom) {
                base.onSurfaceVariant.copy(alpha = maxOf(base.onSurfaceVariant.alpha, 0.72f))
            } else base.onSurfaceVariant,
        )
    }
    CompositionLocalProvider(
        LocalThemePalette provides palette,
        LocalAppBackground provides artwork,
        LocalOpaqueCard provides base.card.compositeOver(colors.background),
    ) {
        ProvideFontAppearance {
            CouiTheme(
                darkTheme = dark,
                colorScheme = colors,
                typography = rememberAppTypography(),
                materialTint = if (palette.palette == ThemePalette.Default) Color.Transparent else colors.accentOnSurface,
                content = content,
            )
        }
    }
}

/** App-specific status colors use the same foreground and surface roles as COUI. */
internal object ZysuColors {
    val danger: Color @Composable get() = if (CouiTheme.isDark) CouiColor.Night.RED else CouiColor.Day.RED
    val success: Color @Composable get() = if (CouiTheme.isDark) CouiColor.Night.GREEN else CouiColor.Day.GREEN
    val opaqueCard: Color
        @Composable get() = LocalOpaqueCard.current ?: CouiTheme.colorScheme.let { it.card.compositeOver(it.background) }
    val cardSurface: Color
        @Composable get() = opaqueCard.copy(alpha = LocalAppBackground.current.componentOpacity)
    val accentWash: Color @Composable get() = wash(CouiTheme.colorScheme.accent)
    val dangerWash: Color @Composable get() = wash(danger)
    val successWash: Color @Composable get() = wash(success)

    @Composable
    private fun wash(color: Color): Color {
        return color.copy(alpha = 0.12f).compositeOver(opaqueCard)
            .copy(alpha = LocalAppBackground.current.componentOpacity)
    }
}

internal object ZysuType {
    val hero @Composable get() = rememberCouiTextStyle(CouiTextKind.HomeTitle)
    val pageTitle @Composable get() = rememberCouiTextStyle(CouiTextKind.TopBar)
    val heading @Composable get() = rememberCouiTextStyle(CouiTextKind.ItemTitle)
    val body @Composable get() = CouiTheme.typography.body
    val supporting @Composable get() = rememberCouiTextStyle(CouiTextKind.ItemSummary)
    val caption @Composable get() = CouiTheme.typography.label
}
