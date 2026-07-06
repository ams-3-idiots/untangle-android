package com.untangle.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.googlefonts.Font
import androidx.compose.ui.text.googlefonts.GoogleFont
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.untangle.core.designsystem.R

/**
 * Plus Jakarta Sans loaded as a downloadable GoogleFont (DESIGN-SPEC(TEA-293) §2).
 * The provider certs live in `res/values/font_certs.xml`
 * (`com_google_android_gms_fonts_certs`). Korean glyphs fall back to the system
 * sans-serif automatically (Plus Jakarta Sans is Latin-only). If the download fails
 * at runtime, Compose gracefully falls back to the default font.
 */
private val provider = GoogleFont.Provider(
    providerAuthority = "com.google.android.gms.fonts",
    providerPackage = "com.google.android.gms",
    certificates = R.array.com_google_android_gms_fonts_certs,
)

private val plusJakartaSansName = GoogleFont("Plus Jakarta Sans")

/** Plus Jakarta Sans family with the five weights the spec uses (400/500/600/700/800). */
val PlusJakartaSans: FontFamily = FontFamily(
    Font(googleFont = plusJakartaSansName, fontProvider = provider, weight = FontWeight.Normal),
    Font(googleFont = plusJakartaSansName, fontProvider = provider, weight = FontWeight.Medium),
    Font(googleFont = plusJakartaSansName, fontProvider = provider, weight = FontWeight.SemiBold),
    Font(googleFont = plusJakartaSansName, fontProvider = provider, weight = FontWeight.Bold),
    Font(googleFont = plusJakartaSansName, fontProvider = provider, weight = FontWeight.ExtraBold),
)

private val trim = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

/**
 * Type-scale tokens (DESIGN-SPEC(TEA-293) §2). Slot names mirror Material3's
 * `Typography` so call sites read familiarly, but this is a custom token class
 * provided via [LocalUntangleTypography] — typography never routes through
 * `MaterialTheme` slots. Read via `UntangleTheme.typography`.
 */
@Immutable
data class UntangleTypography(
    val displaySmall: TextStyle,
    val headlineLarge: TextStyle,
    val headlineMedium: TextStyle,
    val headlineSmall: TextStyle,
    val titleLarge: TextStyle,
    val titleMedium: TextStyle,
    val titleSmall: TextStyle,
    val bodyLarge: TextStyle,
    val bodyMedium: TextStyle,
    val bodySmall: TextStyle,
    val labelLarge: TextStyle,
    val labelMedium: TextStyle,
    val labelSmall: TextStyle,
)

/**
 * The single default scale, all in Plus Jakarta Sans. The hierarchy comes from weight
 * shifts (SemiBold 600 / Bold 700 headers vs Regular/Medium body) rather than Nunito's
 * old w800 convention.
 */
val UntangleDefaultTypography: UntangleTypography = UntangleTypography(
    // 화면 헤더 ("할 일" 32)
    displaySmall = TextStyle(
        fontFamily = PlusJakartaSans, fontWeight = FontWeight.Bold,
        fontSize = 32.sp, lineHeight = 40.sp, letterSpacing = (-0.02).em,
        lineHeightStyle = trim,
    ),
    // headline-lg-mobile · 시트 타이틀 ("다음은 뭘 해야 할까요?" · 상세 제목 24 Bold)
    headlineLarge = TextStyle(
        fontFamily = PlusJakartaSans, fontWeight = FontWeight.Bold,
        fontSize = 24.sp, lineHeight = 32.sp, lineHeightStyle = trim,
    ),
    // headline-md · 태스크 카드 제목 (20)
    headlineMedium = TextStyle(
        fontFamily = PlusJakartaSans, fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp, lineHeight = 28.sp, letterSpacing = (-0.01).em,
        lineHeightStyle = trim,
    ),
    // 보조 헤드라인
    headlineSmall = TextStyle(
        fontFamily = PlusJakartaSans, fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp, lineHeight = 26.sp, lineHeightStyle = trim,
    ),
    // 시트 섹션 헤딩 ("하위 작업" 18)
    titleLarge = TextStyle(
        fontFamily = PlusJakartaSans, fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp, lineHeight = 28.sp, lineHeightStyle = trim,
    ),
    // 매직 버튼·인라인 CTA 텍스트 (16)
    titleMedium = TextStyle(
        fontFamily = PlusJakartaSans, fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp, lineHeight = 24.sp, lineHeightStyle = trim,
    ),
    // 강조 본문 / 칩 대형 (15)
    titleSmall = TextStyle(
        fontFamily = PlusJakartaSans, fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp, lineHeight = 22.sp, lineHeightStyle = trim,
    ),
    // body-lg
    bodyLarge = TextStyle(
        fontFamily = PlusJakartaSans, fontWeight = FontWeight.Medium,
        fontSize = 17.sp, lineHeight = 24.sp, lineHeightStyle = trim,
    ),
    // body-md · 입력 placeholder (15)
    bodyMedium = TextStyle(
        fontFamily = PlusJakartaSans, fontWeight = FontWeight.Normal,
        fontSize = 15.sp, lineHeight = 22.sp, lineHeightStyle = trim,
    ),
    // 보조 본문 (13)
    bodySmall = TextStyle(
        fontFamily = PlusJakartaSans, fontWeight = FontWeight.Medium,
        fontSize = 13.sp, lineHeight = 18.sp, lineHeightStyle = trim,
    ),
    // 칩 텍스트 (14) · 섹션 헤더 ("할 일 (1)" 14/20 SemiBold)
    labelLarge = TextStyle(
        fontFamily = PlusJakartaSans, fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.01.em,
        lineHeightStyle = trim,
    ),
    // label-sm · 프로그레스 카운터 ("10/10" 13)
    labelMedium = TextStyle(
        fontFamily = PlusJakartaSans, fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.02.em,
        lineHeightStyle = trim,
    ),
    // 최소 라벨 (11)
    labelSmall = TextStyle(
        fontFamily = PlusJakartaSans, fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp, lineHeight = 14.sp, lineHeightStyle = trim,
    ),
)

/** Theme access point for the type scale. Read via `UntangleTheme.typography`. */
val LocalUntangleTypography = staticCompositionLocalOf { UntangleDefaultTypography }
