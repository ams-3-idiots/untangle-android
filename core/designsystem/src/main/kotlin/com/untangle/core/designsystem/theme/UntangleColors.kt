package com.untangle.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Untangle's warm-paper palette (DESIGN-SPEC §1). This is a custom token set that
 * does NOT map 1:1 to Material3 slots, so it is exposed as its own [UntangleColors]
 * value via [LocalUntangleColors] and consumed through `UntangleTheme.colors`.
 *
 * A derived Material3 [ColorScheme] ([toColorScheme]) is still fed to `MaterialTheme`
 * so stock M3 components (ripples, text selection, etc.) render on-brand.
 *
 * All values are opaque unless a token is explicitly translucent (borders / sky surface).
 */
@Immutable
data class UntangleColors(
    // Neutrals / paper
    val paper: Color,
    val paperSunk: Color,
    val paperEdge: Color,
    val ink: Color,
    val inkSoft: Color,
    val white: Color,
    // Brand
    val sage: Color,
    val sageTint: Color,
    val sageDeep: Color,
    // Secondary
    val lavender: Color,
    val lavenderSurface: Color,
    val lavenderInk: Color,
    // Accent ("now")
    val peach: Color,
    val peachTint: Color,
    val peachInk: Color,
    // 4th category
    val sky: Color,
    val skySurface: Color,
    val skyInk: Color,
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

/** Left-border / badge colours for one priority section (DESIGN-SPEC §1). */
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

/** The single light palette. Untangle is intentionally light-only (warm paper). */
val UntangleLightColors: UntangleColors = UntangleColors(
    paper = Color(0xFFF7F4EF),
    paperSunk = Color(0xFFF0EBE3),
    paperEdge = Color(0xFFE8E4DD),
    ink = Color(0xFF2D2A26),
    inkSoft = Color(0xFF968C84),
    white = Color(0xFFFFFFFF),
    sage = Color(0xFF68A084),
    sageTint = Color(0xFFE1ECE6),
    sageDeep = Color(0xFF4F8169),
    lavender = Color(0xFF9B8DC4),
    lavenderSurface = Color(0xFFEDE8F5),
    lavenderInk = Color(0xFF5B4E89),
    peach = Color(0xFFF4A87B),
    peachTint = Color(0xFFFBE7DA),
    peachInk = Color(0xFF6B3412),
    sky = Color(0xFF8AB4C8),
    skySurface = Color(0x338AB4C8), // rgba(138,180,200,0.20)
    skyInk = Color(0xFF3E6E82),
    noteYellow = Color(0xFFFAE84B),
    slab1 = Color(0xFF1A1A1A),
    slab2 = Color(0xFF2D2D2D),
    danger = Color(0xFFD4183D),
    border = Color(0x1F786E64), // rgba(120,110,100,0.12)
    borderStrong = Color(0x38786E64), // rgba(120,110,100,0.22)
    scrim = Color(0x4D000000), // rgba(0,0,0,0.30)
    priorityP1 = PriorityColors(
        leftBorder = Color(0xFFD9634A),
        badgeBackground = Color(0xFFFBE3DC),
        badgeForeground = Color(0xFFC2503A),
    ),
    priorityP2 = PriorityColors(
        leftBorder = Color(0xFFE2924F),
        badgeBackground = Color(0xFFFBEFE6),
        badgeForeground = Color(0xFFC77A45),
    ),
    priorityP3 = PriorityColors(
        leftBorder = Color(0xFF8AB4C8),
        badgeBackground = Color(0x388AB4C8), // rgba(138,180,200,0.22)
        badgeForeground = Color(0xFF3E6E82),
    ),
    priorityP4 = PriorityColors(
        leftBorder = Color(0xFFC7BEB3),
        badgeBackground = Color(0xFFF0EBE3),
        badgeForeground = Color(0xFF968C84),
    ),
    checkUnchecked = Color(0xFFC7BEB3),
    checkChecked = Color(0xFF68A084),
    doneText = Color(0xFFA89F94),
)

/**
 * Derive a Material3 [ColorScheme] from the brand palette so stock M3 components
 * (ripple, selection handles, [androidx.compose.material3.ModalBottomSheet], etc.)
 * render on-brand. Untangle atoms use [UntangleColors] tokens directly; this is the
 * fallback bridge for M3-native widgets.
 */
fun UntangleColors.toColorScheme(): ColorScheme = lightColorScheme(
    primary = sage,
    onPrimary = white,
    primaryContainer = sageTint,
    onPrimaryContainer = sageDeep,
    secondary = lavender,
    onSecondary = white,
    secondaryContainer = lavenderSurface,
    onSecondaryContainer = lavenderInk,
    tertiary = sky,
    onTertiary = white,
    tertiaryContainer = skySurface,
    onTertiaryContainer = skyInk,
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
