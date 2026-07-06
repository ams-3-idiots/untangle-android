package com.untangle.core.designsystem.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

/**
 * Corner radius tokens (DESIGN-SPEC(TEA-293) §3) — extra-rounded: cards at 24dp,
 * sheets at 32dp top-only, and controls/avatars/fabs fully `pill` (circle motif).
 * Read via `UntangleTheme.shapes`.
 *
 * Typed as [CornerBasedShape] so they slot directly into Material3 [Shapes] and are
 * still usable anywhere a `Shape` is expected.
 */
@Immutable
data class UntangleShapes(
    val sm: CornerBasedShape = RoundedCornerShape(8.dp),
    val md: CornerBasedShape = RoundedCornerShape(12.dp),
    val lg: CornerBasedShape = RoundedCornerShape(16.dp),
    val card: CornerBasedShape = RoundedCornerShape(24.dp),
    val xl: CornerBasedShape = RoundedCornerShape(24.dp),
    /** Bottom-sheet: only the top corners are rounded (32dp). */
    val sheet: CornerBasedShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    /** Fully rounded pill (chips, tabs, fab, avatars, buttons). */
    val pill: CornerBasedShape = RoundedCornerShape(percent = 50),
)

/** Map the brand shape tokens onto the Material3 [Shapes] slots for stock M3 widgets. */
fun UntangleShapes.toM3Shapes(): Shapes = Shapes(
    extraSmall = sm,
    small = md,
    medium = card,
    large = xl,
    extraLarge = sheet,
)

val LocalUntangleShapes = staticCompositionLocalOf { UntangleShapes() }
