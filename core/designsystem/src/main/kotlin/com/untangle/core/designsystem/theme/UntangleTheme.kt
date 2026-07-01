package com.untangle.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

/**
 * Root theme for Untangle. Wraps [MaterialTheme] (so stock M3 widgets stay on-brand)
 * and provides the custom brand tokens via composition locals.
 *
 * The app and every feature theme through this. Access tokens with the [UntangleTheme]
 * object accessors, e.g. `UntangleTheme.colors.sage`, `UntangleTheme.shapes.card`.
 *
 * Untangle is intentionally light-only (warm paper), so there is no dark-scheme param.
 */
@Composable
fun UntangleTheme(
    content: @Composable () -> Unit,
) {
    val colors = UntangleLightColors
    val shapes = UntangleShapes()
    val dimens = UntangleDimens()
    CompositionLocalProvider(
        LocalUntangleColors provides colors,
        LocalUntangleShapes provides shapes,
        LocalUntangleDimens provides dimens,
    ) {
        MaterialTheme(
            colorScheme = colors.toColorScheme(),
            typography = UntangleTypography,
            shapes = shapes.toM3Shapes(),
            content = content,
        )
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

    val typography: Typography
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography

    val shapes: UntangleShapes
        @Composable @ReadOnlyComposable get() = LocalUntangleShapes.current

    val dimens: UntangleDimens
        @Composable @ReadOnlyComposable get() = LocalUntangleDimens.current
}
