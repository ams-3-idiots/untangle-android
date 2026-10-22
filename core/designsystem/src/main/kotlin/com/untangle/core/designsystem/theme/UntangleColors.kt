package com.untangle.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class UntangleColors(
    val staticWhite: Color,
    val staticBlack: Color,
    val commonBlack: Color,
    val label: LabelColors,
    val line: LineColors,
    val background: BackgroundColors,
    val primary: BrandRamp,
    val secondary: BrandRamp,
    val priorityHigh: PriorityColors,
    val priorityMedium: PriorityColors,
    val priorityLow: PriorityColors,
    val redVivid: Color,
    val tangleGlow: Color,
    val border: Color,
    val scrim: Color,
)

@Immutable
data class LabelColors(
    val strong: Color,
    val normal: Color,
    val neutral: Color,
    val secondary: Color,
    val time: Color,
    val alternative: Color,
    val assistive: Color,
    val disable: Color,
)

@Immutable
data class LineColors(
    val grid: Color,
    val normal: Color,
    val light: Color,
    val lighter: Color,
)

@Immutable
data class BackgroundColors(
    val basic: Color,
    val gray: Color,
    val darkgray: Color,
    val lightViolet: Color,
    val dim: Color,
)

@Immutable
data class BrandRamp(
    val lighter: Color,
    val light: Color,
    val normal: Color,
    val strong: Color,
    val dark: Color,
)

@Immutable
data class PriorityColors(
    val light: Color,
    val normal: Color,
    val strong: Color,
)

/**
 * "[Design] UX-UI" Figma `a7p9FjlvcQ9rLmElx7ovBv`의 변수 정의 그대로. 미사용 스텝도 전부
 * 선언해 팔레트를 통째로 미러링하며, `private`이라 원시 스텝은 직접 소비될 수 없다.
 */
private object UntanglePalette {
    val Common0 = Color(0xFFFFFFFF)
    val Common100 = Color(0xFF121212)
    val CommonBlack = Color(0xFF000000)

    val Gray50 = Color(0xFFF9F9FB)
    val Gray90 = Color(0xFFF2F2F5)
    val Gray100 = Color(0xFFF1F1F5)
    val Gray150 = Color(0xFFECECF1)
    val Gray200 = Color(0xFFE4E4E9)
    val Gray250 = Color(0xFFDADAE0)
    val Gray300 = Color(0xFFD0D0DA)
    val Gray400 = Color(0xFFB2B2C0)
    val Gray450 = Color(0xFFA3A3B5)
    val Gray500 = Color(0xFF8C8CA0)
    val Gray600 = Color(0xFF6A6A7D)
    val Gray700 = Color(0xFF4C4C5A)
    val Gray800 = Color(0xFF313140)
    val Gray900 = Color(0xFF1A1A24)

    val Violet50 = Color(0xFFF4F2FF)
    val Violet100 = Color(0xFFEAE4FF)
    val Violet200 = Color(0xFFD5C9FF)
    val Violet300 = Color(0xFFB9A6FE)
    val Violet400 = Color(0xFF9D80FC)
    val Violet500 = Color(0xFF7C5CFC)
    val Violet600 = Color(0xFF6A45E7)
    val Violet700 = Color(0xFF5734C4)
    val Violet800 = Color(0xFF452799)
    val Violet900 = Color(0xFF301A6B)

    val Cyan50 = Color(0xFFE9FBFE)
    val Cyan100 = Color(0xFFC8F4FB)
    val Cyan200 = Color(0xFF93E7F5)
    val Cyan300 = Color(0xFF57D6EC)
    val Cyan400 = Color(0xFF2BC6E3)
    val Cyan500 = Color(0xFF15BAD8)
    val Cyan600 = Color(0xFF0B97B4)
    val Cyan700 = Color(0xFF0C7789)
    val Cyan800 = Color(0xFF0B6270)
    val Cyan900 = Color(0xFF084B56)

    val Red50 = Color(0xFFF8EBEB)
    val Red100 = Color(0xFFEFD5D6)
    val Red200 = Color(0xFFE5B4B4)
    val Red300 = Color(0xFFD68E8E)
    val Red400 = Color(0xFFCE7272)
    val Red500 = Color(0xFFC75D5D)
    val Red600 = Color(0xFFAC4B4C)
    val Red700 = Color(0xFF8C393B)
    val Red800 = Color(0xFF6A2C2D)
    val Red900 = Color(0xFF481F20)
    val RedVivid = Color(0xFFF0506E)

    val Yellow50 = Color(0xFFF8EFDF)
    val Yellow100 = Color(0xFFF0DFC0)
    val Yellow200 = Color(0xFFE3C994)
    val Yellow300 = Color(0xFFD6AE65)
    val Yellow400 = Color(0xFFCB9B50)
    val Yellow500 = Color(0xFFBE8A42)
    val Yellow600 = Color(0xFFA2762E)
    val Yellow700 = Color(0xFF7C591F)
    val Yellow800 = Color(0xFF5C4318)
    val Yellow900 = Color(0xFF3E2D10)

    val Green50 = Color(0xFFE9F0EE)
    val Green100 = Color(0xFFD4E2DE)
    val Green200 = Color(0xFFB5CCC5)
    val Green300 = Color(0xFF94B3AA)
    val Green400 = Color(0xFF7EA298)
    val Green500 = Color(0xFF6F958B)
    val Green600 = Color(0xFF587A71)
    val Green700 = Color(0xFF3E5A53)
    val Green800 = Color(0xFF2F443E)
    val Green900 = Color(0xFF1F302B)
}

val UntangleLightColors: UntangleColors = UntangleColors(
    staticWhite = UntanglePalette.Common0,
    staticBlack = UntanglePalette.Common100,
    commonBlack = UntanglePalette.CommonBlack,
    label = LabelColors(
        strong = UntanglePalette.Gray900,
        normal = UntanglePalette.Gray800,
        neutral = UntanglePalette.Gray600,
        secondary = UntanglePalette.Gray500,
        time = UntanglePalette.Gray450,
        alternative = UntanglePalette.Gray400,
        assistive = UntanglePalette.Gray300,
        disable = UntanglePalette.Gray200,
    ),
    line = LineColors(
        grid = UntanglePalette.Gray150,
        normal = UntanglePalette.Gray200,
        light = UntanglePalette.Gray100,
        lighter = UntanglePalette.Gray50,
    ),
    background = BackgroundColors(
        basic = UntanglePalette.Common0,
        gray = UntanglePalette.Gray50,
        darkgray = UntanglePalette.Gray100,
        lightViolet = UntanglePalette.Violet50,
        dim = UntanglePalette.Gray900,
    ),
    primary = BrandRamp(
        lighter = UntanglePalette.Violet100,
        light = UntanglePalette.Violet300,
        normal = UntanglePalette.Violet400,
        strong = UntanglePalette.Violet500,
        dark = UntanglePalette.Violet600,
    ),
    secondary = BrandRamp(
        lighter = UntanglePalette.Cyan100,
        light = UntanglePalette.Cyan300,
        normal = UntanglePalette.Cyan500,
        strong = UntanglePalette.Cyan600,
        dark = UntanglePalette.Cyan700,
    ),
    priorityHigh = PriorityColors(
        light = UntanglePalette.Red50,
        normal = UntanglePalette.Red300,
        strong = UntanglePalette.Red500,
    ),
    priorityMedium = PriorityColors(
        light = UntanglePalette.Yellow50,
        normal = UntanglePalette.Yellow300,
        strong = UntanglePalette.Yellow500,
    ),
    priorityLow = PriorityColors(
        light = UntanglePalette.Green50,
        normal = UntanglePalette.Green300,
        strong = UntanglePalette.Green500,
    ),
    redVivid = UntanglePalette.RedVivid,
    tangleGlow = UntanglePalette.Violet200,
    border = UntanglePalette.Gray300.copy(alpha = 0.3f),
    scrim = UntanglePalette.Gray900.copy(alpha = 0.3f),
)

val LocalUntangleColors = staticCompositionLocalOf { UntangleLightColors }
