package com.zying.zysu.ui.webui

import androidx.compose.material3.ButtonColors
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import androidx.compose.material3.CardColors
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.itos.coui.theme.CouiColor
import com.itos.coui.theme.CouiColorScheme
import com.itos.coui.theme.CouiPresets
import com.itos.coui.theme.CouiTheme
import com.dergoogler.mmrl.ext.toCssValue
import java.util.Locale

internal object WebUiColorMaps {
    class Snapshot(
        @JvmField val colorScheme: ColorScheme,
        @JvmField val filledTonalButtonColors: ButtonColors,
        @JvmField val cardColors: CardColors,
        @JvmField val colorSchemeMap: Map<String, Color>,
        @JvmField val filledTonalButtonColorsMap: Map<String, Color>,
        @JvmField val cardColorsMap: Map<String, Color>,
        @JvmField val allCssColors: String,
    )

    @JvmStatic
    fun create(colorScheme: ColorScheme): Snapshot {
        val buttons = ButtonColors(colorScheme.secondaryContainer, colorScheme.onSecondaryContainer,
            colorScheme.onSurface.copy(alpha = 0.12f), colorScheme.onSurface.copy(alpha = 0.38f))
        val cards = CardColors(colorScheme.surfaceContainerHighest, colorScheme.onSurface,
            colorScheme.surface, colorScheme.onSurface.copy(alpha = 0.38f))
        val colors = linkedMapOf(
            "background" to colorScheme.background,
            "error" to colorScheme.error,
            "errorContainer" to colorScheme.errorContainer,
            "inverseOnSurface" to colorScheme.inverseOnSurface,
            "inversePrimary" to colorScheme.inversePrimary,
            "inverseSurface" to colorScheme.inverseSurface,
            "onBackground" to colorScheme.onBackground,
            "onError" to colorScheme.onError,
            "onErrorContainer" to colorScheme.onErrorContainer,
            "onPrimary" to colorScheme.onPrimary,
            "onPrimaryContainer" to colorScheme.onPrimaryContainer,
            "onPrimaryFixed" to colorScheme.onPrimaryFixed,
            "onPrimaryFixedVariant" to colorScheme.onPrimaryFixedVariant,
            "onSecondary" to colorScheme.onSecondary,
            "onSecondaryContainer" to colorScheme.onSecondaryContainer,
            "onSecondaryFixed" to colorScheme.onSecondaryFixed,
            "onSecondaryFixedVariant" to colorScheme.onSecondaryFixedVariant,
            "onSurface" to colorScheme.onSurface,
            "onSurfaceVariant" to colorScheme.onSurfaceVariant,
            "onTertiary" to colorScheme.onTertiary,
            "onTertiaryContainer" to colorScheme.onTertiaryContainer,
            "onTertiaryFixed" to colorScheme.onTertiaryFixed,
            "onTertiaryFixedVariant" to colorScheme.onTertiaryFixedVariant,
            "outline" to colorScheme.outline,
            "outlineVariant" to colorScheme.outlineVariant,
            "primary" to colorScheme.primary,
            "primaryContainer" to colorScheme.primaryContainer,
            "primaryFixed" to colorScheme.primaryFixed,
            "primaryFixedDim" to colorScheme.primaryFixedDim,
            "scrim" to colorScheme.scrim,
            "secondary" to colorScheme.secondary,
            "secondaryContainer" to colorScheme.secondaryContainer,
            "secondaryFixed" to colorScheme.secondaryFixed,
            "secondaryFixedDim" to colorScheme.secondaryFixedDim,
            "surface" to colorScheme.surface,
            "surfaceBright" to colorScheme.surfaceBright,
            "surfaceContainer" to colorScheme.surfaceContainer,
            "surfaceContainerHigh" to colorScheme.surfaceContainerHigh,
            "surfaceContainerHighest" to colorScheme.surfaceContainerHighest,
            "surfaceContainerLow" to colorScheme.surfaceContainerLow,
            "surfaceContainerLowest" to colorScheme.surfaceContainerLowest,
            "surfaceDim" to colorScheme.surfaceDim,
            "surfaceTint" to colorScheme.surfaceTint,
            "surfaceVariant" to colorScheme.surfaceVariant,
            "tertiary" to colorScheme.tertiary,
            "tertiaryContainer" to colorScheme.tertiaryContainer,
            "tertiaryFixed" to colorScheme.tertiaryFixed,
            "tertiaryFixedDim" to colorScheme.tertiaryFixedDim,
        )
        val buttonColors = linkedMapOf(
            "containerColor" to buttons.containerColor,
            "contentColor" to buttons.contentColor,
            "disabledContainerColor" to buttons.disabledContainerColor,
            "disabledContentColor" to buttons.disabledContentColor,
        )
        val cardColors = linkedMapOf(
            "containerColor" to cards.containerColor,
            "contentColor" to cards.contentColor,
            "disabledContainerColor" to cards.disabledContainerColor,
            "disabledContentColor" to cards.disabledContentColor,
        )
        val css = buildString {
            appendLine(":root {")
            appendLine("\t/* App Base Colors */")
            colors.forEach { (name, color) ->
                appendLine("\t--$name: ${color.toCssValue()};")
                if (name == "surface") {
                    appendLine("\t--tonalSurface: ${colorScheme.surfaceColorAtElevation(1.dp).toCssValue()};")
                }
            }
            appendLine("\t/* Filled Tonal Button Colors */")
            buttonColors.forEach { (name, color) ->
                appendLine("\t--filledTonalButton${name.cssSuffix()}: ${color.toCssValue()};")
            }
            appendLine("\t/* Filled Card Colors */")
            cardColors.forEach { (name, color) ->
                appendLine("\t--filledCard${name.cssSuffix()}: ${color.toCssValue()};")
            }
            appendLine("}")
        }
        return Snapshot(colorScheme, buttons, cards, colors, buttonColors, cardColors, css)
    }

    private fun String.cssSuffix(): String = replaceFirstChar {
        if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
    }

    @JvmStatic
    fun asStringMap(value: Any?): Map<String, Any?> {
        if (value !is Map<*, *>) return emptyMap()
        return buildMap {
            value.forEach { (key, entry) -> if (key is String) put(key, entry) }
        }
    }
}

/** WebUI-X's published API uses Material3 colors for its CSS bridge. */
internal data class WebUiPalette(val colors: ColorScheme, val dark: Boolean)

@Composable
internal fun webUiPalette(): WebUiPalette {
    val scheme = CouiTheme.colorScheme
    val dark = CouiTheme.isDark
    return remember(scheme, dark) { WebUiPalette(scheme.toWebUiColors(dark), dark) }
}

/** Used by the patched fallback constructor; the Manager host supplies its active palette. */
internal fun defaultWebUiColors(dark: Boolean): ColorScheme =
    (if (dark) CouiPresets.Dark else CouiPresets.Light).toWebUiColors(dark)

private fun CouiColorScheme.toWebUiColors(dark: Boolean): ColorScheme {
    val defaults = if (dark) darkColorScheme() else lightColorScheme()
    val cardSurface = card.compositeOver(background)
    val tint = accent.copy(alpha = 0.12f).compositeOver(cardSurface)
    val error = if (dark) CouiColor.Night.RED else CouiColor.Day.RED
    return defaults.copy(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = tint,
        onPrimaryContainer = onSurface,
        secondary = accentOnSurface,
        onSecondary = onAccent,
        secondaryContainer = tint,
        onSecondaryContainer = onSurface,
        background = background,
        onBackground = onSurface,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = container,
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = accent,
        surfaceContainerLowest = background,
        surfaceContainerLow = cardSurface,
        surfaceContainer = cardSurface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = container,
        outline = outlineVariant,
        outlineVariant = outlineVariant,
        error = error,
        errorContainer = error.copy(alpha = 0.12f).compositeOver(cardSurface),
        onErrorContainer = onSurface,
    )
}

object MonetColorsProvider {
    fun getColorsCss(colorScheme: ColorScheme): String {
        val monetColors = mapOf(
            "primary" to colorScheme.primary.toCssValue(),
            "onPrimary" to colorScheme.onPrimary.toCssValue(),
            "primaryContainer" to colorScheme.primaryContainer.toCssValue(),
            "onPrimaryContainer" to colorScheme.onPrimaryContainer.toCssValue(),
            "inversePrimary" to colorScheme.inversePrimary.toCssValue(),
            "secondary" to colorScheme.secondary.toCssValue(),
            "onSecondary" to colorScheme.onSecondary.toCssValue(),
            "secondaryContainer" to colorScheme.secondaryContainer.toCssValue(),
            "onSecondaryContainer" to colorScheme.onSecondaryContainer.toCssValue(),
            "tertiary" to colorScheme.tertiary.toCssValue(),
            "onTertiary" to colorScheme.onTertiary.toCssValue(),
            "tertiaryContainer" to colorScheme.tertiaryContainer.toCssValue(),
            "onTertiaryContainer" to colorScheme.onTertiaryContainer.toCssValue(),
            "background" to colorScheme.background.toCssValue(),
            "onBackground" to colorScheme.onBackground.toCssValue(),
            "surface" to colorScheme.surface.toCssValue(),
            "tonalSurface" to colorScheme.surfaceColorAtElevation(1.dp).toCssValue(),
            "onSurface" to colorScheme.onSurface.toCssValue(),
            "surfaceVariant" to colorScheme.surfaceVariant.toCssValue(),
            "onSurfaceVariant" to colorScheme.onSurfaceVariant.toCssValue(),
            "surfaceTint" to colorScheme.surfaceTint.toCssValue(),
            "inverseSurface" to colorScheme.inverseSurface.toCssValue(),
            "inverseOnSurface" to colorScheme.inverseOnSurface.toCssValue(),
            "error" to colorScheme.error.toCssValue(),
            "onError" to colorScheme.onError.toCssValue(),
            "errorContainer" to colorScheme.errorContainer.toCssValue(),
            "onErrorContainer" to colorScheme.onErrorContainer.toCssValue(),
            "outline" to colorScheme.outline.toCssValue(),
            "outlineVariant" to colorScheme.outlineVariant.toCssValue(),
            "scrim" to colorScheme.scrim.toCssValue(),
            "surfaceBright" to colorScheme.surfaceBright.toCssValue(),
            "surfaceDim" to colorScheme.surfaceDim.toCssValue(),
            "surfaceContainer" to colorScheme.surfaceContainer.toCssValue(),
            "surfaceContainerHigh" to colorScheme.surfaceContainerHigh.toCssValue(),
            "surfaceContainerHighest" to colorScheme.surfaceContainerHighest.toCssValue(),
            "surfaceContainerLow" to colorScheme.surfaceContainerLow.toCssValue(),
            "surfaceContainerLowest" to colorScheme.surfaceContainerLowest.toCssValue(),
            "filledTonalButtonContentColor" to colorScheme.onPrimaryContainer.toCssValue(),
            "filledTonalButtonContainerColor" to colorScheme.secondaryContainer.toCssValue(),
            "filledTonalButtonDisabledContentColor" to colorScheme.onSurfaceVariant.toCssValue(),
            "filledTonalButtonDisabledContainerColor" to colorScheme.surfaceVariant.toCssValue(),
            "filledCardContentColor" to colorScheme.onPrimaryContainer.toCssValue(),
            "filledCardContainerColor" to colorScheme.primaryContainer.toCssValue(),
            "filledCardDisabledContentColor" to colorScheme.onSurfaceVariant.toCssValue(),
            "filledCardDisabledContainerColor" to colorScheme.surfaceVariant.toCssValue()
        )
        return monetColors.toCssVars()
    }

    private fun Map<String, String>.toCssVars(): String {
        return buildString {
            append(":root {\n")
            for ((k, v) in this@toCssVars) {
                append("  --$k: $v;\n")
            }
            append("}\n")
        }
    }

    private fun Color.toCssValue(): String {
        fun Float.toHex(): String {
            return (this * 255).toInt().coerceIn(0, 255).toString(16).padStart(2, '0')
        }
        return if (alpha == 1f) {
            "#${red.toHex()}${green.toHex()}${blue.toHex()}"
        } else {
            "#${red.toHex()}${green.toHex()}${blue.toHex()}${alpha.toHex()}"
        }
    }
}
