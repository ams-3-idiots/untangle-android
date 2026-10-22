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
import java.util.Locale

val Pretendard: FontFamily = pretendardFamily(R.font.pretendard_variable)

// Compose의 프로세스 공용 글꼴 캐시가 언어별 파일을 구분하도록 리소스 ID를 나눈다.
private val PretendardJp: FontFamily = pretendardFamily(R.font.pretendard_jp_variable)

@OptIn(ExperimentalTextApi::class)
private fun pretendardFamily(resourceId: Int): FontFamily = FontFamily(
    Font(
        resourceId,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        resourceId,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        resourceId,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
    Font(
        resourceId,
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
        fontSize = 16.sp, lineHeight = 20.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    body3 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Medium,
        fontSize = 14.sp, lineHeight = 21.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    body4 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Normal,
        fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    button1 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp, lineHeight = 22.4.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    button2 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Medium,
        fontSize = 16.sp, lineHeight = 22.4.sp, letterSpacing = 0.em,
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

internal fun UntangleTypography.forLocales(locales: List<Locale>): UntangleTypography {
    val locale = locales.firstOrNull { it.language in setOf("en", "ko", "ja", "de", "es") } ?: Locale.ENGLISH
    val family = if (locale.language == "ja") PretendardJp else Pretendard
    return copy(
        display1 = display1.copy(fontFamily = family),
        title1 = title1.copy(fontFamily = family),
        title2 = title2.copy(fontFamily = family),
        title3 = title3.copy(fontFamily = family),
        subtitle1 = subtitle1.copy(fontFamily = family),
        subtitle2 = subtitle2.copy(fontFamily = family),
        body1 = body1.copy(fontFamily = family),
        body2 = body2.copy(fontFamily = family),
        body3 = body3.copy(fontFamily = family),
        body4 = body4.copy(fontFamily = family),
        button1 = button1.copy(fontFamily = family),
        button2 = button2.copy(fontFamily = family),
        label1 = label1.copy(fontFamily = family),
        label2 = label2.copy(fontFamily = family),
        caption1 = caption1.copy(fontFamily = family),
        caption2 = caption2.copy(fontFamily = family),
    )
}

val LocalUntangleTypography = staticCompositionLocalOf { UntangleDefaultTypography }
