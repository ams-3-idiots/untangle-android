package com.untangle.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Untangle's semantic colour slots — the public layer of the 2-tier token system
 * whose source of truth is the "[Design] UX-UI" Figma design system
 * (raw scales in [UntanglePalette] → semantic groups here). Since the #96 re-structure
 * the slots mirror the designer's **Color semantic layer** (🔺07/10) 1:1 as nested
 * groups — Static / [LabelColors] / [LineColors] / [BackgroundColors] / Primary /
 * Secondary / Priority — instead of app-invented flat names, so designer syncs are
 * mechanical. The only app-side extras are the translucent [UntangleColors.border] /
 * [UntangleColors.scrim] composites (alpha roles the Figma layer does not define),
 * each carrying its rationale inline.
 *
 * This is a custom token set that does NOT map 1:1 to Material3 slots: it is exposed
 * as its own [UntangleColors] value via [LocalUntangleColors] and consumed through
 * `UntangleTheme.colors` — brand colours never route through `MaterialTheme`'s
 * ColorScheme slots. M3-native widgets (e.g. ModalBottomSheet) must be passed
 * explicit colours at the call site.
 *
 * All values are opaque unless a token is explicitly translucent (border / scrim).
 */
@Immutable
data class UntangleColors(
    // Static/* — surface-independent fixed colours (glyphs/text on coloured fills)
    /** Figma Static/White = Common0. Use on coloured backgrounds; plain surfaces use [BackgroundColors.basic]. */
    val staticWhite: Color,
    /** Figma Static/Black = Common100. */
    val staticBlack: Color,
    // Figma semantic groups
    val label: LabelColors,
    val line: LineColors,
    val background: BackgroundColors,
    /** Brand ramp — Figma "Primary" group (Violet). */
    val primary: BrandRamp,
    /** Figma "Secondary" group (Cyan) — first semantic consumer of the Cyan scale. */
    val secondary: BrandRamp,
    // Importance colours (중요도 3단계 — TEA-295; slot family keeps the "priority" name)
    val priorityHigh: PriorityColors,
    val priorityMedium: PriorityColors,
    val priorityLow: PriorityColors,
    // ── App-only extras (composite/alpha roles absent from the Figma semantic layer) ──
    /** Gray300 @ 30% alpha — translucent hairline (cards, action chips). */
    val border: Color, // rgba(208,208,218,0.30)
    /** Background/Dim (Gray900) @ 30% alpha — bottom-sheet overlay. */
    val scrim: Color, // rgba(26,26,36,0.30)
) {
    /** Resolve the colour triple for an importance level. */
    fun priority(level: PriorityLevel): PriorityColors = when (level) {
        PriorityLevel.High -> priorityHigh
        PriorityLevel.Medium -> priorityMedium
        PriorityLevel.Low -> priorityLow
    }
}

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

/** Figma "Line" group — divider/hairline ladder. */
@Immutable
data class LineColors(
    /** Gray100. */
    val light: Color,
    /** Gray50. */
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
 * Visual importance levels — 중요도 3단계 높음/중간/낮음 (screen-flow-v1 §0.3, TEA-295;
 * replaces the old four-step P1~P4 token). A pure design-system token kept separate from
 * each feature's domain importance type so `core:designsystem` stays free of domain
 * dependencies (dependency matrix: designsystem -> nothing). Features bridge with an
 * **explicit `when`** mapping in their own `presentation/component/ImportanceBridge.kt`
 * (`toPriorityLevel()` / `toImportance()`), never by ordinal indexing.
 */
enum class PriorityLevel { High, Medium, Low }

/**
 * Colour triple for one importance level — Figma Priority/(High|Medium|Low)/(light|normal|strong),
 * i.e. the 50/300/500 scale steps (#96; replaces the old leftBorder/badgeBackground/badgeForeground
 * role names: badge background → [light], accent/stripe/badge foreground → [strong]).
 */
@Immutable
data class PriorityColors(
    /** 50 step — badge/tag background. */
    val light: Color,
    /** 300 step — mid accent. */
    val normal: Color,
    /** 500 step — stripe, badge foreground, importance-tinted check. */
    val strong: Color,
)

/** Default badge microcopy per importance level (screen-flow-v1 §0.3). Override at call site if needed. */
fun PriorityLevel.defaultBadgeLabel(): String = when (this) {
    PriorityLevel.High -> "높음"
    PriorityLevel.Medium -> "중간"
    PriorityLevel.Low -> "낮음"
}

/**
 * Designer primitive colour scales — the raw layer of Untangle's 2-tier token system
 * (Palette → semantic [UntangleColors] slots).
 *
 * Source of truth: "[Design] UX-UI" Figma file `a7p9FjlvcQ9rLmElx7ovBv`,
 * page "Design System (🔺07/06)" — values taken from the Figma **variable definitions**
 * (get_variable_defs), not eyeballed from mockups. Do not edit values here without a
 * designer sync; semantic re-mappings happen in [UntangleLightColors] instead.
 *
 * `private` on purpose: features (and even other designsystem files) must never pick
 * raw scale steps directly — the semantic slots on [UntangleColors] are the only
 * public colour surface, and [UntangleLightColors] below is the palette's sole
 * consumer. Every scale is declared in full so this object stays a faithful mirror
 * of the designer palette.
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
 * The single light palette. Untangle is intentionally light-only.
 *
 * Every value references [UntanglePalette] (no literal hex — the palette is the single
 * source of designer values); this initializer is the semantic-mapping table of the
 * #96 re-structure (Figma Color semantic layer 🔺07/10). Translucent extras
 * (border / scrim) are alpha-composited from palette colours and carry an rgba
 * comment by convention.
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
    // 기본 액션색 = 디자이너 Nomal(V400) — 사용자 결정(#96); strong(V500)은 구 primary 값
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
    // 낮음: Figma Priority/Low = Green (#96 헤드라인 변경 — 구 Gray 트리플 폐기)
    priorityLow = PriorityColors(
        light = UntanglePalette.Green50,
        normal = UntanglePalette.Green300,
        strong = UntanglePalette.Green500,
    ),
    // Gray300 30% — 액션 칩·카드 헤어라인 (Figma 시맨틱 레이어 밖 합성 역할)
    border = UntanglePalette.Gray300.copy(alpha = 0.3f), // rgba(208,208,218,0.30)
    // Background/Dim(Gray900) 30% — 바텀시트 오버레이 (#96: 구 Common100 base에서 교체)
    scrim = UntanglePalette.Gray900.copy(alpha = 0.3f), // rgba(26,26,36,0.30)
)

/** Theme access point for the brand palette. Read via `UntangleTheme.colors`. */
val LocalUntangleColors = staticCompositionLocalOf { UntangleLightColors }
