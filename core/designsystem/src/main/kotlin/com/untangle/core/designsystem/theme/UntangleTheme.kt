package com.untangle.core.designsystem.theme

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

/**
 * Root theme for Untangle. Every brand token (colors / typography / shapes / dimens / motion)
 * is provided through its own composition local and read via the [UntangleTheme]
 * accessors — nothing routes through `MaterialTheme` slots.
 *
 * [MaterialTheme] is still called, but bare (stock defaults): it only exists so
 * M3-native widgets (ripple, ModalBottomSheet scaffolding) have a theme to resolve
 * against — any M3 widget must be passed explicit Untangle colours at the call site
 * (e.g. `UntangleBottomSheet` sets `containerColor`/`scrimColor`). Two locals are
 * re-provided INSIDE it (nearest-wins) so they come from brand tokens: the default
 * text style (unstyled Text renders in Pretendard `body1`) and the text-selection
 * colours (cursor/handles/highlight follow `primary`).
 *
 * Untangle is intentionally light-only, so there is no dark-scheme param.
 */
@Composable
fun UntangleTheme(
    content: @Composable () -> Unit,
) {
    val colors = UntangleLightColors
    val typography = UntangleDefaultTypography
    val shapes = UntangleShapes()
    val dimens = UntangleDimens()
    val motion = UntangleMotion()
    CompositionLocalProvider(
        LocalUntangleColors provides colors,
        LocalUntangleTypography provides typography,
        LocalUntangleShapes provides shapes,
        LocalUntangleDimens provides dimens,
        LocalUntangleMotion provides motion,
    ) {
        MaterialTheme {
            val selectionColors = TextSelectionColors(
                handleColor = colors.primary.normal,
                backgroundColor = colors.primary.normal.copy(alpha = 0.4f), // M3 관례 불투명도
            )
            CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
                ProvideTextStyle(value = typography.body1, content = content)
            }
        }
    }
}

/**
 * Token accessors — mirrors M3's `MaterialTheme` object convention (a function and an
 * object may share the name): `UntangleTheme.colors`, `.typography`, `.shapes`, `.dimens`,
 * `.motion`.
 */
object UntangleTheme {
    val colors: UntangleColors
        @Composable @ReadOnlyComposable get() = LocalUntangleColors.current

    val typography: UntangleTypography
        @Composable @ReadOnlyComposable get() = LocalUntangleTypography.current

    val shapes: UntangleShapes
        @Composable @ReadOnlyComposable get() = LocalUntangleShapes.current

    val dimens: UntangleDimens
        @Composable @ReadOnlyComposable get() = LocalUntangleDimens.current

    val motion: UntangleMotion
        @Composable @ReadOnlyComposable get() = LocalUntangleMotion.current
}
