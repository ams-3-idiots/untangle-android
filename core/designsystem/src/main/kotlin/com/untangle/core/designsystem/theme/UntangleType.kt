package com.untangle.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.untangle.core.designsystem.R

@OptIn(ExperimentalTextApi::class)
val Pretendard: FontFamily = FontFamily(
    Font(
        R.font.pretendard_variable,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        R.font.pretendard_variable,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        R.font.pretendard_variable,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
    Font(
        R.font.pretendard_variable,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
)

private val trim = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

@Immutable
data class UntangleTypography(
    val display1: TextStyle,
    val title1: TextStyle,
    val title2: TextStyle,
    val title3: TextStyle,
    val subtitle1: TextStyle,
    val subtitle2: TextStyle,
    val body1: TextStyle,
    val body2: TextStyle,
    val body3: TextStyle,
    val body4: TextStyle,
    val button1: TextStyle,
    val button2: TextStyle,
    val label1: TextStyle,
    val label2: TextStyle,
    val caption1: TextStyle,
    val caption2: TextStyle,
)

val UntangleDefaultTypography: UntangleTypography = UntangleTypography(
    display1 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Bold,
        fontSize = 32.sp, lineHeight = 42.sp, letterSpacing = (-0.02).em,
        lineHeightStyle = trim,
    ),
    title1 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp, lineHeight = 34.sp, letterSpacing = (-0.02).em,
        lineHeightStyle = trim,
    ),
    title2 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp, lineHeight = 28.sp, letterSpacing = (-0.01).em,
        lineHeightStyle = trim,
    ),
    title3 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp, lineHeight = 25.sp, letterSpacing = (-0.01).em,
        lineHeightStyle = trim,
    ),
    subtitle1 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = (-0.01).em,
        lineHeightStyle = trim,
    ),
    subtitle2 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp, lineHeight = 21.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    body1 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Medium,
        fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    body2 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Normal,
        fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    body3 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Medium,
        fontSize = 14.sp, lineHeight = 21.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    body4 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Normal,
        fontSize = 14.sp, lineHeight = 21.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    // button1/2는 lineHeight 100% — 단일행 전제(줄바꿈하면 줄이 겹친다).
    button1 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp, lineHeight = 16.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    button2 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Medium,
        fontSize = 16.sp, lineHeight = 16.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    label1 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Medium,
        fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    label2 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Normal,
        fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    caption1 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Medium,
        fontSize = 12.sp, lineHeight = 17.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    caption2 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Normal,
        fontSize = 12.sp, lineHeight = 17.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
)

val LocalUntangleTypography = staticCompositionLocalOf { UntangleDefaultTypography }
