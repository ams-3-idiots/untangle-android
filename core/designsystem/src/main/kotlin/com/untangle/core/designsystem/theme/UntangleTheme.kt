package com.untangle.core.designsystem.theme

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
 * site (e.g. `UntangleBottomSheet` sets `containerColor`/`scrimColor`). The default
 * text style is re-provided so unstyled [androidx.compose.material3.Text] renders in
 * Plus Jakarta Sans rather than the M3 default.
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
            ProvideTextStyle(value = typography.bodyLarge, content = content)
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
