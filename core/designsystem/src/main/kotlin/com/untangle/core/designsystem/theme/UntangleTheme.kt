package com.untangle.core.designsystem.theme

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

/**
 * Root theme for Untangle. Every brand token (colors / typography / shapes / dimens)
 * is provided through its own composition local and read via the [UntangleTheme]
 * accessors — nothing routes through `MaterialTheme` slots (BBANGZIP-style pattern).
 *
 * [MaterialTheme] is still called, but bare (stock defaults): it only exists so
 * M3-native widgets (ripple, ModalBottomSheet scaffolding) have a theme to resolve
 * against. Any M3 widget we use must be passed explicit Untangle colours at the call
 * site (e.g. `UntangleBottomSheet` sets `containerColor`/`scrimColor`). Two locals
 * that `MaterialTheme` itself provides are re-provided INSIDE it (nearest-wins) so
 * they come from brand tokens instead of the M3 baseline scheme: the default text
 * style (unstyled [androidx.compose.material3.Text] renders in Pretendard `body1`)
 * and the text-selection colours (cursor/handles/highlight follow `primary`).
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
    CompositionLocalProvider(
        LocalUntangleColors provides colors,
        LocalUntangleTypography provides typography,
        LocalUntangleShapes provides shapes,
        LocalUntangleDimens provides dimens,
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
 * Token accessors. Mirrors Material3's `MaterialTheme` object convention so call sites
 * read naturally: `UntangleTheme.colors`, `.typography`, `.shapes`, `.dimens`.
 *
 * (A function and an object may share the name `UntangleTheme` — same pattern as M3.)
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
}
