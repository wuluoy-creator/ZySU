package com.zying.zysu.ui.component

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiContentColor
import com.itos.coui.theme.LocalCouiTextStyle
import com.zying.zysu.ui.theme.LocalAppFontFamily

@Composable
fun AppText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalCouiTextStyle.current,
) {
    val ink = color.takeOrElse { style.color.takeOrElse { LocalCouiContentColor.current.takeOrElse { CouiTheme.colorScheme.onSurface } } }
    BasicText(text, modifier, style.merge(TextStyle(
        color = ink, fontSize = fontSize, fontWeight = fontWeight, fontStyle = fontStyle,
        fontFamily = appFont(fontFamily, style), letterSpacing = letterSpacing, textDecoration = textDecoration,
        textAlign = textAlign ?: TextAlign.Unspecified, lineHeight = lineHeight,
    )), onTextLayout, overflow, softWrap, maxLines, minLines)
}

@Composable
fun AppText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    textAlign: TextAlign? = null,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalCouiTextStyle.current,
) {
    val ink = color.takeOrElse { style.color.takeOrElse { CouiTheme.colorScheme.onSurface } }
    BasicText(text, modifier, style.merge(TextStyle(color = ink, fontSize = fontSize,
        fontFamily = fontFamily, fontWeight = fontWeight, textAlign = textAlign ?: TextAlign.Unspecified,
    )), onTextLayout = onTextLayout, overflow = overflow, softWrap = softWrap, maxLines = maxLines)
}

@Composable
private fun appFont(explicit: FontFamily?, style: TextStyle): FontFamily? =
    explicit ?: LocalAppFontFamily.current.takeUnless { style.fontFamily == FontFamily.Monospace }

@Composable
fun AppTextStyle(style: TextStyle, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalCouiTextStyle provides LocalCouiTextStyle.current.merge(style), content = content)
}
