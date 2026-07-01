package com.untangle.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.googlefonts.Font
import androidx.compose.ui.text.googlefonts.GoogleFont
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import com.untangle.core.designsystem.R

/**
 * Nunito loaded as a downloadable GoogleFont (DESIGN-SPEC §1). The provider certs
 * live in `res/values/font_certs.xml` (`com_google_android_gms_fonts_certs`). Korean
 * glyphs fall back to the system sans-serif automatically (Nunito is Latin-only).
 * If the download fails at runtime, Compose gracefully falls back to the default font.
 */
private val provider = GoogleFont.Provider(
    providerAuthority = "com.google.android.gms.fonts",
    providerPackage = "com.google.android.gms",
    certificates = R.array.com_google_android_gms_fonts_certs,
)

private val nunitoName = GoogleFont("Nunito")

/** Nunito family with the five weights the spec uses (400/500/600/700/800). */
val Nunito: FontFamily = FontFamily(
    Font(googleFont = nunitoName, fontProvider = provider, weight = FontWeight.Normal),
    Font(googleFont = nunitoName, fontProvider = provider, weight = FontWeight.Medium),
    Font(googleFont = nunitoName, fontProvider = provider, weight = FontWeight.SemiBold),
    Font(googleFont = nunitoName, fontProvider = provider, weight = FontWeight.Bold),
    Font(googleFont = nunitoName, fontProvider = provider, weight = FontWeight.ExtraBold),
)

// Line-height ratios (DESIGN-SPEC §1): tight 1.25 / snug 1.4 / normal 1.5 / relaxed 1.65.
private val trim = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

/**
 * Type scale (xs 12 / sm 14 / base 16 / lg 18 / xl 20 / 2xl 24 / 3xl 32) mapped onto
 * Material3 slots, all in Nunito. Headers are heavy (700/800), body 14sp, meta 12sp.
 * Read via `UntangleTheme.typography`.
 */
val UntangleTypography: Typography = Typography(
    // 3xl / big display
    displaySmall = TextStyle(
        fontFamily = Nunito, fontWeight = FontWeight.ExtraBold,
        fontSize = 32.sp, lineHeight = 40.sp, lineHeightStyle = trim,
    ),
    // 2xl heavy headers
    headlineLarge = TextStyle(
        fontFamily = Nunito, fontWeight = FontWeight.ExtraBold,
        fontSize = 24.sp, lineHeight = 30.sp, lineHeightStyle = trim,
    ),
    // screen titles (e.g. "AI와의 대화" 22sp / "오늘" ~25sp — override fontSize inline if needed)
    headlineMedium = TextStyle(
        fontFamily = Nunito, fontWeight = FontWeight.ExtraBold,
        fontSize = 22.sp, lineHeight = 28.sp, lineHeightStyle = trim,
    ),
    // xl
    headlineSmall = TextStyle(
        fontFamily = Nunito, fontWeight = FontWeight.Bold,
        fontSize = 20.sp, lineHeight = 26.sp, lineHeightStyle = trim,
    ),
    // lg (sheet title 18sp w800)
    titleLarge = TextStyle(
        fontFamily = Nunito, fontWeight = FontWeight.ExtraBold,
        fontSize = 18.sp, lineHeight = 24.sp, lineHeightStyle = trim,
    ),
    // base heading
    titleMedium = TextStyle(
        fontFamily = Nunito, fontWeight = FontWeight.Bold,
        fontSize = 16.sp, lineHeight = 22.sp, lineHeightStyle = trim,
    ),
    // 15sp todo/card title
    titleSmall = TextStyle(
        fontFamily = Nunito, fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp, lineHeight = 20.sp, lineHeightStyle = trim,
    ),
    // base body (16sp)
    bodyLarge = TextStyle(
        fontFamily = Nunito, fontWeight = FontWeight.Medium,
        fontSize = 16.sp, lineHeight = 24.sp, lineHeightStyle = trim,
    ),
    // primary body / chat bubbles (14sp, relaxed lh)
    bodyMedium = TextStyle(
        fontFamily = Nunito, fontWeight = FontWeight.Medium,
        fontSize = 14.sp, lineHeight = 23.sp, lineHeightStyle = trim, // ~1.65
    ),
    // meta secondary (13sp)
    bodySmall = TextStyle(
        fontFamily = Nunito, fontWeight = FontWeight.Medium,
        fontSize = 13.sp, lineHeight = 18.sp, lineHeightStyle = trim,
    ),
    // buttons / chips (14sp w700)
    labelLarge = TextStyle(
        fontFamily = Nunito, fontWeight = FontWeight.Bold,
        fontSize = 14.sp, lineHeight = 18.sp, lineHeightStyle = trim,
    ),
    // meta (12sp w600/700)
    labelMedium = TextStyle(
        fontFamily = Nunito, fontWeight = FontWeight.Bold,
        fontSize = 12.sp, lineHeight = 16.sp, lineHeightStyle = trim,
    ),
    // smallest labels (11sp)
    labelSmall = TextStyle(
        fontFamily = Nunito, fontWeight = FontWeight.Bold,
        fontSize = 11.sp, lineHeight = 14.sp, lineHeightStyle = trim,
    ),
)
