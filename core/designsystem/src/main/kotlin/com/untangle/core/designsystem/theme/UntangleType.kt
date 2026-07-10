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

/**
 * Pretendard Variable, bundled as a single variable-font file
 * (`res/font/pretendard_variable.ttf`) with the four weights the designer scale uses
 * pinned via [FontVariation.weight] (400/500/600/700). Korean glyphs are first-class
 * (Pretendard is a Korean-primary family — no system-font fallback involved).
 * Replaces the previous downloadable GoogleFont (Plus Jakarta Sans) wiring
 * (TEA-293 designer re-sync).
 */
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

/**
 * Type-scale tokens. Slot names and values mirror the designer's 16-slot scale from
 * the "[Design] UX-UI" Figma design system (Figma variable definitions, TEA-293
 * designer re-sync) — `display1`, `title1..3`, `subtitle1..2`, `body1..4`,
 * `button1..2`, `label1..2`, `caption1..2`. This is a custom token class provided
 * via [LocalUntangleTypography] — typography never routes through `MaterialTheme`
 * slots. Read via `UntangleTheme.typography`.
 */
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

/**
 * The single default scale, all in [Pretendard]. Values come verbatim from the Figma
 * variable definitions; percentage line heights are converted to integer sp
 * (e.g. display1 130% of 32 → 41.6 → 42.sp), letter spacing stays in em.
 * button1/2 use a 100% line height on the assumption of single-line buttons.
 */
val UntangleDefaultTypography: UntangleTypography = UntangleTypography(
    // 화면 대제목 (32 Bold)
    display1 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Bold,
        fontSize = 32.sp, lineHeight = 42.sp, letterSpacing = (-0.02).em,
        lineHeightStyle = trim,
    ),
    // 시트/상세 타이틀 (24)
    title1 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp, lineHeight = 34.sp, letterSpacing = (-0.02).em,
        lineHeightStyle = trim,
    ),
    // 카드 제목 (20)
    title2 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp, lineHeight = 28.sp, letterSpacing = (-0.01).em,
        lineHeightStyle = trim,
    ),
    // 섹션 헤딩 (18)
    title3 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp, lineHeight = 25.sp, letterSpacing = (-0.01).em,
        lineHeightStyle = trim,
    ),
    // 강조 본문/인라인 헤딩 (16 SemiBold, letter spacing -1% — Figma Font 정본 07/10 싱크)
    subtitle1 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = (-0.01).em,
        lineHeightStyle = trim,
    ),
    // 소형 강조 라벨·칩 텍스트 (14 SemiBold)
    subtitle2 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp, lineHeight = 21.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    // 기본 본문 (16 Medium) — UntangleTheme의 기본 텍스트 스타일
    body1 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Medium,
        fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    // 본문 Regular (16) — 입력 필드·긴 글
    body2 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Normal,
        fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    // 보조 본문 (14 Medium)
    body3 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Medium,
        fontSize = 14.sp, lineHeight = 21.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    // 보조 본문 Regular (14) — 밀도 높은 카드 내부
    body4 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Normal,
        fontSize = 14.sp, lineHeight = 21.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    // 대형 CTA·필 버튼 (16 SemiBold, 100% 단일행 전제)
    button1 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp, lineHeight = 16.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    // 보조 버튼 (16 Medium, 100% 단일행 전제)
    button2 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Medium,
        fontSize = 16.sp, lineHeight = 16.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    // 라벨 (14 Medium)
    label1 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Medium,
        fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    // 라벨 Regular (14)
    label2 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Normal,
        fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    // 캡션·메타·뱃지 (12 Medium)
    caption1 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Medium,
        fontSize = 12.sp, lineHeight = 17.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
    // 캡션 Regular (12)
    caption2 = TextStyle(
        fontFamily = Pretendard, fontWeight = FontWeight.Normal,
        fontSize = 12.sp, lineHeight = 17.sp, letterSpacing = 0.em,
        lineHeightStyle = trim,
    ),
)

/** Theme access point for the type scale. Read via `UntangleTheme.typography`. */
val LocalUntangleTypography = staticCompositionLocalOf { UntangleDefaultTypography }
