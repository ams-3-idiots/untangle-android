package com.untangle.core.designsystem.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

/**
 * Corner radius tokens (DESIGN-SPEC §1). Everything is rounded; controls/avatars/
 * fabs are fully `pill`. Read via `UntangleTheme.shapes`.
 *
 * Typed as [CornerBasedShape] so they slot directly into Material3 [Shapes] and are
 * still usable anywhere a `Shape` is expected.
 */
@Immutable
data class UntangleShapes(
    val sm: CornerBasedShape = RoundedCornerShape(8.dp),
    val md: CornerBasedShape = RoundedCornerShape(12.dp),
    val lg: CornerBasedShape = RoundedCornerShape(14.dp),
    val card: CornerBasedShape = RoundedCornerShape(16.dp),
    val xl: CornerBasedShape = RoundedCornerShape(20.dp),
    /** Bottom-sheet: only the top corners are rounded (24dp). */
    val sheet: CornerBasedShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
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
