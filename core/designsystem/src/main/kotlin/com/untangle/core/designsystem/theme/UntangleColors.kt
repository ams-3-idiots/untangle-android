package com.untangle.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Untangle's "Serene Productivity" palette (DESIGN-SPEC(TEA-293) §1): a cool-gray
 * paper surface with a periwinkle-purple primary ramp. This is a custom token set that
 * does NOT map 1:1 to Material3 slots, so it is exposed as its own [UntangleColors]
 * value via [LocalUntangleColors] and consumed through `UntangleTheme.colors`.
 *
 * A derived Material3 [ColorScheme] ([toColorScheme]) is still fed to `MaterialTheme`
 * so stock M3 components (ripples, text selection, etc.) render on-brand.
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
    // Priority section colours
    val priorityP1: PriorityColors,
    val priorityP2: PriorityColors,
    val priorityP3: PriorityColors,
    val priorityP4: PriorityColors,
    // Check circle
    val checkUnchecked: Color,
    val checkChecked: Color,
    val doneText: Color,
) {
    /** Resolve the colour triple for a priority section. */
    fun priority(level: PriorityLevel): PriorityColors = when (level) {
        PriorityLevel.P1 -> priorityP1
        PriorityLevel.P2 -> priorityP2
        PriorityLevel.P3 -> priorityP3
        PriorityLevel.P4 -> priorityP4
    }
}

/**
 * Visual priority levels. A pure design-system token mirroring the four Today
 * sections. Kept separate from `feature:todo/domain`'s `Priority` so `core:designsystem`
 * stays free of domain dependencies (dependency matrix: designsystem -> nothing).
 * Features bridge with `PriorityLevel.entries[todo.priority.ordinal]`.
 */
enum class PriorityLevel { P1, P2, P3, P4 }

/** Left-border / badge colours for one priority section (DESIGN-SPEC(TEA-293) §1). */
@Immutable
data class PriorityColors(
    val leftBorder: Color,
    val badgeBackground: Color,
    val badgeForeground: Color,
)

/** Default microcopy for each priority badge (DESIGN-SPEC §1). Override at call site if needed. */
fun PriorityLevel.defaultBadgeLabel(): String = when (this) {
    PriorityLevel.P1 -> "지금 가장 중요"
    PriorityLevel.P2 -> "중요"
    PriorityLevel.P3 -> "여유 될 때"
    PriorityLevel.P4 -> "언젠가 · 가벼움"
}

/** The single light palette. Untangle is intentionally light-only. */
val UntangleLightColors: UntangleColors = UntangleColors(
    // background / surface
    paper = Color(0xFFF8F9FB),
    // surface-container-low: 입력바·원형 버튼·액션 필 배경
    paperSunk = Color(0xFFF2F4F6),
    // surface-variant: 체크 서클 테두리
    paperEdge = Color(0xFFE1E2E4),
    // on-surface
    ink = Color(0xFF191C1E),
    // 보조 텍스트 (섹션 헤더·완료 텍스트·카운터)
    inkSoft = Color(0xFF787584),
    white = Color(0xFFFFFFFF),
    // 지배 액션색: FAB·체크 완료·프로그레스 fill·헤더 + 버튼
    primary = Color(0xFF6F64DB),
    // send 버튼
    primaryDeep = Color(0xFF564AC0),
    // 액티브 칩 텍스트·매직 버튼 텍스트
    primaryLight = Color(0xFF8B80F9),
    // 액티브 칩/매직 버튼 배경
    primaryTint = Color(0xFFE8E5FD),
    // 퍼플 아이콘 서클 아이콘색 (주: primaryLight와 동일값이나 역할 분리 유지)
    lavender = Color(0xFF8B80F9),
    lavenderSurface = Color(0xFFEDEAFF),
    lavenderInk = Color(0xFF564AC0),
    peach = Color(0xFFF2946B),
    peachTint = Color(0xFFFFEBE0),
    peachInk = Color(0xFFC05621),
    mint = Color(0xFF4CAF8E),
    mintSurface = Color(0xFFE0F2E9),
    mintInk = Color(0xFF2F7D5F),
    noteYellow = Color(0xFFFAE84B),
    slab1 = Color(0xFF1A1A1A),
    slab2 = Color(0xFF2D2D2D),
    danger = Color(0xFFBA1A1A),
    // outline-variant 30% — 액션 칩 헤어라인
    border = Color(0x4DC8C4D5), // rgba(200,196,213,0.30)
    // 비활성 칩 테두리·서브태스크 입력 테두리·드래그 핸들
    borderStrong = Color(0xFFCACACA),
    scrim = Color(0x4D000000), // rgba(0,0,0,0.30)
    priorityP1 = PriorityColors(
        leftBorder = Color(0xFFE05A4E),
        badgeBackground = Color(0xFFFDE7E4),
        badgeForeground = Color(0xFFBA1A1A),
    ),
    priorityP2 = PriorityColors(
        leftBorder = Color(0xFFF2A65A),
        badgeBackground = Color(0xFFFFEBE0),
        badgeForeground = Color(0xFFC77A45),
    ),
    priorityP3 = PriorityColors(
        leftBorder = Color(0xFF8B80F9),
        badgeBackground = Color(0xFFE8E5FD),
        badgeForeground = Color(0xFF564AC0),
    ),
    priorityP4 = PriorityColors(
        leftBorder = Color(0xFFC8C4D5),
        badgeBackground = Color(0xFFEDEEF0),
        badgeForeground = Color(0xFF787584),
    ),
    checkUnchecked = Color(0xFFE1E2E4),
    checkChecked = Color(0xFF6F64DB),
    doneText = Color(0xFF787584),
)

/**
 * Derive a Material3 [ColorScheme] from the brand palette so stock M3 components
 * (ripple, selection handles, [androidx.compose.material3.ModalBottomSheet], etc.)
 * render on-brand. Untangle atoms use [UntangleColors] tokens directly; this is the
 * fallback bridge for M3-native widgets.
 */
fun UntangleColors.toColorScheme(): ColorScheme = lightColorScheme(
    primary = primary,
    onPrimary = white,
    primaryContainer = primaryTint,
    onPrimaryContainer = primaryDeep,
    secondary = lavender,
    onSecondary = white,
    secondaryContainer = lavenderSurface,
    onSecondaryContainer = lavenderInk,
    tertiary = mint,
    onTertiary = white,
    tertiaryContainer = mintSurface,
    onTertiaryContainer = mintInk,
    background = paper,
    onBackground = ink,
    surface = white,
    onSurface = ink,
    surfaceVariant = paperSunk,
    onSurfaceVariant = inkSoft,
    surfaceContainerLowest = white,
    surfaceContainerLow = paper,
    surfaceContainer = paperSunk,
    surfaceContainerHigh = paperEdge,
    outline = inkSoft,
    outlineVariant = paperEdge,
    scrim = Color(0xFF000000),
    error = danger,
    onError = white,
)

/** Theme access point for the brand palette. Read via `UntangleTheme.colors`. */
val LocalUntangleColors = staticCompositionLocalOf { UntangleLightColors }
