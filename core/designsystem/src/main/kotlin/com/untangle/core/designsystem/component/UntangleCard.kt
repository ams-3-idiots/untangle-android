package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleDimens
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Base white surface card (DESIGN-SPEC(TEA-293) §5): `shapes.card` radius (24dp),
 * hairline border, soft card shadow, and an optional 3dp priority left-accent stripe
 * (used by the Today todo rows).
 *
 * Stateless: caller supplies the content and (optionally) tap / long-press handlers.
 * When [onClick]/[onLongClick] are provided the card gets the 0.98 press-shrink.
 *
 * @param leftAccentColor when non-null, paints the 3dp priority stripe on the left edge.
 * @param content laid out in a [ColumnScope] inside [contentPadding].
 */
@Composable
fun UntangleCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    shape: Shape = UntangleTheme.shapes.card,
    backgroundColor: Color = UntangleTheme.colors.background.basic,
    borderColor: Color = UntangleTheme.colors.border,
    leftAccentColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 13.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val ink = UntangleTheme.colors.label.strong
    val stripeWidth = UntangleTheme.dimens.accentStripe
    val pressable = onClick != null || onLongClick != null

    Column(
        modifier = modifier
            .pressScale(
                pressedScale = UntangleDimens.PRESS_SCALE_CARD,
                enabled = pressable,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .shadow(
                elevation = UntangleTheme.dimens.cardElevation,
                shape = shape,
                clip = false,
                ambientColor = ink,
                spotColor = ink,
            )
            .clip(shape)
            .background(backgroundColor)
            .then(
                if (leftAccentColor != null) {
                    Modifier.drawBehind {
                        drawRect(
                            color = leftAccentColor,
                            topLeft = Offset.Zero,
                            size = Size(stripeWidth.toPx(), size.height),
                        )
                    }
                } else {
                    Modifier
                },
            )
            .border(UntangleTheme.dimens.hairline, borderColor, shape)
            .padding(contentPadding),
        content = content,
    )
}
