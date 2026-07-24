package com.untangle.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Untangle's semantic colour slots — the public layer of the 2-tier token system
 * (raw scales in [UntanglePalette] → semantic groups here), mirroring the designer's
 * Color semantic layer 1:1; the only app-side extras are the translucent
 * [border] / [scrim] composites (alpha roles the Figma layer does not define).
 *
 * Not Material3 slots: read via `UntangleTheme.colors` — brand colours never route
 * through `MaterialTheme`'s ColorScheme, and M3-native widgets must be passed explicit
 * colours at the call site. All values are opaque unless explicitly translucent.
 */
@Immutable
data class UntangleColors(
    // Static/* — surface-independent fixed colours (glyphs/text on coloured fills)
    /** Use on coloured backgrounds; plain surfaces use [BackgroundColors.basic]. */
    val staticWhite: Color,
    val staticBlack: Color,
    // Figma semantic groups
    val label: LabelColors,
    val line: LineColors,
    val background: BackgroundColors,
    /** Brand ramp — Figma "Primary" group (Violet). */
    val primary: BrandRamp,
    /** Figma "Secondary" group (Cyan) — first semantic consumer of the Cyan scale. */
    val secondary: BrandRamp,
    // 중요도 3단계 색. Importance→색 매핑은 core:ui `priority(Importance)` 확장이 소유 —
    // 이 모듈은 도메인 타입을 참조하지 않는다(정본: core/designsystem/CLAUDE.md).
    val priorityHigh: PriorityColors,
    val priorityMedium: PriorityColors,
    val priorityLow: PriorityColors,
    // ── App-only extras (composite/alpha roles absent from the Figma semantic layer) ──
    /** Gray300 @ 30% alpha — translucent hairline (cards, action chips). */
    val border: Color, // rgba(208,208,218,0.30)
    /** Background/Dim (Gray900) @ 30% alpha — bottom-sheet overlay. */
    val scrim: Color, // rgba(26,26,36,0.30)
)

/** Figma "Label" group — text/icon foreground ladder. */
@Immutable
data class LabelColors(
    /** Gray900 — headline / primary text. */
    val strong: Color,
    /** Gray800 — body text. (Figma spells the variable "Nomal"; code uses `normal`.) */
    val normal: Color,
    /** Gray600 — secondary text (section headers, done text, counters). */
    val neutral: Color,
    /** Gray400 — tertiary text. */
    val alternative: Color,
    /** Gray300 — assistive strokes/text (inactive chip border, drag handle). */
    val assistive: Color,
    /** Gray200 — disabled / unchecked ring. */
    val disable: Color,
)

/** Figma "Line" group — divider/hairline ladder (Gray100 / Gray50). */
@Immutable
data class LineColors(
    val light: Color,
    val lighter: Color,
)

/** Figma "Background" group — surface ladder. */
@Immutable
data class BackgroundColors(
    /** White — default surface (cards, sheets, menus). */
    val basic: Color,
    /** Gray50 — screen background. */
    val gray: Color,
    /** Gray100 — sunken containers (input bars, circular buttons, action pills). */
    val darkgray: Color,
    /** Violet50 — tinted brand surface. (Figma spells the variable "Lighviolet"; code uses `lightViolet`.) */
    val lightViolet: Color,
    /** Gray900 — dim/overlay base ([UntangleColors.scrim] = this @ 30%). */
    val dim: Color,
)

/** Figma "Primary" · "Secondary" groups — 5-step brand ramp (lighter → dark). */
@Immutable
data class BrandRamp(
    val lighter: Color,
    val light: Color,
    /** Default action colour (FAB, checked state, progress fill, cursors). */
    val normal: Color,
    val strong: Color,
    val dark: Color,
)

/**
 * Colour triple for one importance level — Figma Priority/(High|Medium|Low)/(light|normal|strong)
 * = the 50/300/500 scale steps: [light] 배지 배경 · [normal] 중간 액센트 · [strong] 배지 전경/틴트.
 */
@Immutable
data class PriorityColors(
    val light: Color,
    val normal: Color,
    val strong: Color,
)

/**
 * Designer primitive colour scales — the raw layer, verbatim from the "[Design] UX-UI"
 * Figma `a7p9FjlvcQ9rLmElx7ovBv` **variable definitions**. Do not edit values without
 * a designer sync; semantic re-mappings happen in [UntangleLightColors] instead.
 *
 * `private` on purpose: raw scale steps must never be picked directly — the semantic
 * slots are the only public colour surface. Every scale is declared in full to mirror
 * the designer palette faithfully.
 */
private object UntanglePalette {
    // Common
    val Common0 = Color(0xFFFFFFFF)
    val Common100 = Color(0xFF121212)

    // Gray
    val Gray50 = Color(0xFFF9F9FB)
    val Gray100 = Color(0xFFF1F1F5)
    val Gray200 = Color(0xFFE4E4E9)
    val Gray300 = Color(0xFFD0D0DA)
    val Gray400 = Color(0xFFB2B2C0)
    val Gray500 = Color(0xFF8C8CA0)
    val Gray600 = Color(0xFF6A6A7D)
    val Gray700 = Color(0xFF4C4C5A)
    val Gray800 = Color(0xFF313140)
    val Gray900 = Color(0xFF1A1A24)

    // Violet (brand)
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

    // Cyan (secondary ramp)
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

    // Red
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

    // Yellow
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

    // Green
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

/**
 * The single light palette (Untangle is intentionally light-only). Every value
 * references [UntanglePalette] — no literal hex; translucent extras are
 * alpha-composited from palette colours and carry an rgba comment by convention.
 */
val UntangleLightColors: UntangleColors = UntangleColors(
    staticWhite = UntanglePalette.Common0,
    staticBlack = UntanglePalette.Common100,
    label = LabelColors(
        strong = UntanglePalette.Gray900,
        normal = UntanglePalette.Gray800,
        neutral = UntanglePalette.Gray600,
        alternative = UntanglePalette.Gray400,
        assistive = UntanglePalette.Gray300,
        disable = UntanglePalette.Gray200,
    ),
    line = LineColors(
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
    // 기본 액션색 = Nomal(V400) — 시맨틱 단계 선택은 디자이너 확인 대기
    // (docs/design/designer-token-mapping-confirmation.md).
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
    // 높음: 경각용 뮤트 레드(REQ-TD-7 실패감 금지와 정합)
    priorityHigh = PriorityColors(
        light = UntanglePalette.Red50,
        normal = UntanglePalette.Red300,
        strong = UntanglePalette.Red500,
    ),
    // 중간(기본값): 웜 뉴트럴 옐로우
    priorityMedium = PriorityColors(
        light = UntanglePalette.Yellow50,
        normal = UntanglePalette.Yellow300,
        strong = UntanglePalette.Yellow500,
    ),
    // 낮음: Figma Priority/Low = Green
    priorityLow = PriorityColors(
        light = UntanglePalette.Green50,
        normal = UntanglePalette.Green300,
        strong = UntanglePalette.Green500,
    ),
    // Gray300 30% — 액션 칩·카드 헤어라인 (Figma 시맨틱 레이어 밖 합성 역할)
    border = UntanglePalette.Gray300.copy(alpha = 0.3f), // rgba(208,208,218,0.30)
    // Background/Dim(Gray900) 30% — 바텀시트 오버레이
    scrim = UntanglePalette.Gray900.copy(alpha = 0.3f), // rgba(26,26,36,0.30)
)

/** Theme access point for the brand palette. Read via `UntangleTheme.colors`. */
val LocalUntangleColors = staticCompositionLocalOf { UntangleLightColors }
