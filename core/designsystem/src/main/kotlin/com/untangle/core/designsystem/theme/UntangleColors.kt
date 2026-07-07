package com.untangle.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Untangle's semantic colour slots — the public layer of the 2-tier token system
 * whose source of truth is the "[Design] UX-UI" Figma design system
 * (raw scales in [UntanglePalette] → semantic slots here, TEA-293 designer re-sync).
 * Slot names are stable; only their palette mappings change on designer syncs, so
 * consumers never churn. This is a custom token set that does NOT map 1:1 to
 * Material3 slots: it is exposed as its own [UntangleColors] value via
 * [LocalUntangleColors] and consumed through `UntangleTheme.colors` — brand colours
 * never route through `MaterialTheme`'s ColorScheme slots. M3-native widgets
 * (e.g. ModalBottomSheet) must be passed explicit colours at the call site.
 *
 * All values are opaque unless a token is explicitly translucent (border / scrim).
 */
@Immutable
data class UntangleColors(
    // Neutrals / paper (cool gray)
    val paper: Color,
    val paperSunk: Color,
    val paperEdge: Color,
    val ink: Color,
    val inkSoft: Color,
    val white: Color,
    // Brand (periwinkle purple ramp)
    val primary: Color,
    val primaryDeep: Color,
    val primaryLight: Color,
    val primaryTint: Color,
    // Secondary
    val lavender: Color,
    val lavenderSurface: Color,
    val lavenderInk: Color,
    // Accent ("now")
    val peach: Color,
    val peachTint: Color,
    val peachInk: Color,
    // 4th category (green icon circles)
    val mint: Color,
    val mintSurface: Color,
    val mintInk: Color,
    // Emphasis / dark
    val noteYellow: Color,
    val slab1: Color,
    val slab2: Color,
    val danger: Color,
    // Hairlines
    val border: Color,
    val borderStrong: Color,
    // Scrim (bottom-sheet overlay)
    val scrim: Color,
    // Importance colours (중요도 3단계 — TEA-295; slot family keeps the "priority" name)
    val priorityHigh: PriorityColors,
    val priorityMedium: PriorityColors,
    val priorityLow: PriorityColors,
    // Check circle
    val checkUnchecked: Color,
    val checkChecked: Color,
    val doneText: Color,
) {
    /** Resolve the colour triple for an importance level. */
    fun priority(level: PriorityLevel): PriorityColors = when (level) {
        PriorityLevel.High -> priorityHigh
        PriorityLevel.Medium -> priorityMedium
        PriorityLevel.Low -> priorityLow
    }
}

/**
 * Visual importance levels — 중요도 3단계 높음/중간/낮음 (screen-flow-v1 §0.3, TEA-295;
 * replaces the old four-step P1~P4 token). A pure design-system token kept separate from
 * `feature:todo/domain`'s importance type so `core:designsystem` stays free of domain
 * dependencies (dependency matrix: designsystem -> nothing). Features bridge with
 * `PriorityLevel.entries[importance.ordinal]` (declaration order HIGH/MEDIUM/LOW matches).
 */
enum class PriorityLevel { High, Medium, Low }

/** Left-border / badge colours for one importance level (TEA-293 triples, 3-step since TEA-295). */
@Immutable
data class PriorityColors(
    val leftBorder: Color,
    val badgeBackground: Color,
    val badgeForeground: Color,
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
 * consumer. Every scale is declared in full (Cyan included) even where no semantic
 * slot consumes it yet, so this object stays a faithful mirror of the designer palette.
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

    // Cyan (no semantic consumer yet — kept for palette fidelity)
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
 * source of designer values); this initializer is the semantic-mapping table agreed in
 * the TEA-293 designer re-sync contract (§2). Translucent slots (border / scrim) are
 * alpha-composited from palette colours and carry an rgba comment by convention.
 */
val UntangleLightColors: UntangleColors = UntangleColors(
    // background / surface
    paper = UntanglePalette.Gray50,
    // surface-container-low: 입력바·원형 버튼·액션 필 배경
    paperSunk = UntanglePalette.Gray100,
    // surface-variant: 체크 서클 테두리
    paperEdge = UntanglePalette.Gray200,
    // on-surface
    ink = UntanglePalette.Gray900,
    // 보조 텍스트 (섹션 헤더·완료 텍스트·카운터)
    inkSoft = UntanglePalette.Gray500,
    white = UntanglePalette.Common0,
    // 지배 액션색: FAB·체크 완료·프로그레스 fill·헤더 + 버튼
    primary = UntanglePalette.Violet500,
    // send 버튼
    primaryDeep = UntanglePalette.Violet700,
    // 액티브 칩 텍스트·매직 버튼 텍스트
    primaryLight = UntanglePalette.Violet400,
    // 액티브 칩/매직 버튼 배경
    primaryTint = UntanglePalette.Violet100,
    // 퍼플 아이콘 서클 아이콘색 (주: primaryLight와 동일값이나 역할 분리 유지)
    lavender = UntanglePalette.Violet400,
    lavenderSurface = UntanglePalette.Violet50,
    lavenderInk = UntanglePalette.Violet700,
    // 디자이너 팔레트에 오렌지 스케일 없음 → Yellow 계열로 대체 (디자이너 확인 항목)
    peach = UntanglePalette.Yellow500,
    peachTint = UntanglePalette.Yellow50,
    peachInk = UntanglePalette.Yellow700,
    mint = UntanglePalette.Green500,
    mintSurface = UntanglePalette.Green50,
    mintInk = UntanglePalette.Green700,
    // 용도 미정 — 스케일 내 근사값
    noteYellow = UntanglePalette.Yellow300,
    slab1 = UntanglePalette.Common100,
    slab2 = UntanglePalette.Gray800,
    // 구 #BA1A1A(선명) → 뮤트 톤 (디자이너 확인 항목)
    danger = UntanglePalette.Red500,
    // Gray300 30% — 액션 칩 헤어라인
    border = UntanglePalette.Gray300.copy(alpha = 0.3f), // rgba(208,208,218,0.30)
    // 비활성 칩 테두리·서브태스크 입력 테두리·드래그 핸들
    borderStrong = UntanglePalette.Gray300,
    // Common100 30% — 바텀시트 오버레이
    scrim = UntanglePalette.Common100.copy(alpha = 0.3f), // rgba(18,18,18,0.30)
    // 높음: 구 P1(긴급) 트리플 승계 — 경각용 뮤트 레드(REQ-TD-7 실패감 금지와 정합)
    priorityHigh = PriorityColors(
        leftBorder = UntanglePalette.Red500,
        badgeBackground = UntanglePalette.Red50,
        badgeForeground = UntanglePalette.Red600,
    ),
    // 중간(기본값): 구 P2(중요) 트리플 승계 — 웜 뉴트럴. 구 P3 Violet 트리플은 브랜드 primary 충돌 회피로 은퇴
    priorityMedium = PriorityColors(
        leftBorder = UntanglePalette.Yellow500,
        badgeBackground = UntanglePalette.Yellow50,
        badgeForeground = UntanglePalette.Yellow700,
    ),
    // 낮음: 구 P4(가벼움) 트리플 승계 — 시각적으로 후퇴
    priorityLow = PriorityColors(
        leftBorder = UntanglePalette.Gray400,
        badgeBackground = UntanglePalette.Gray100,
        badgeForeground = UntanglePalette.Gray600,
    ),
    checkUnchecked = UntanglePalette.Gray200,
    checkChecked = UntanglePalette.Violet500,
    doneText = UntanglePalette.Gray500,
)

/** Theme access point for the brand palette. Read via `UntangleTheme.colors`. */
val LocalUntangleColors = staticCompositionLocalOf { UntangleLightColors }
