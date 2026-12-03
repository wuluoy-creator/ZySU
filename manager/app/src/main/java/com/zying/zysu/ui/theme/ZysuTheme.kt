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
    ProvideFontAppearance {
        CouiTheme(darkTheme = dark, typography = rememberAppTypography(), content = content)
    }
}

/** App-specific status colors use the same foreground and surface roles as COUI. */
internal object ZysuColors {
    val danger: Color @Composable get() = if (CouiTheme.isDark) CouiColor.Night.RED else CouiColor.Day.RED
    val success: Color @Composable get() = if (CouiTheme.isDark) CouiColor.Night.GREEN else CouiColor.Day.GREEN
    val opaqueCard: Color
        @Composable get() = CouiTheme.colorScheme.let { it.card.compositeOver(it.background) }
    val accentWash: Color @Composable get() = wash(CouiTheme.colorScheme.accent)
    val dangerWash: Color @Composable get() = wash(danger)
    val successWash: Color @Composable get() = wash(success)

    @Composable
    private fun wash(color: Color): Color {
        return color.copy(alpha = 0.12f).compositeOver(opaqueCard)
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
