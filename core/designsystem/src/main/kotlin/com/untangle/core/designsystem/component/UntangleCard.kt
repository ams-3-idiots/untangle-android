package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.tooling.preview.Preview
import com.untangle.core.designsystem.theme.UntangleDimens
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Base white surface card (Figma [Component] Card `110:901`, #97): a **flat**
 * `background.basic` surface — no border, no shadow (the design separates cards from the
 * `background.gray` screen purely by fill) — with 20/16 content padding and an optional
 * 3dp priority left-accent stripe. The default [shape] stays `shapes.card` (24dp) until
 * the design's 20dp radius gets a shape token (STOP item, #97 report — theme/ is
 * token-owner territory).
 *
 * Stateless: caller supplies the content and (optionally) tap / long-press handlers.
 * When [onClick]/[onLongClick] are provided the card gets the 0.98 press-shrink.
 *
 * @param borderColor opt-in hairline (pass e.g. `colors.border`); the design default is borderless.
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
    borderColor: Color? = null,
    leftAccentColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(
        horizontal = UntangleTheme.dimens.space5,
        vertical = UntangleTheme.dimens.space4,
    ),
    content: @Composable ColumnScope.() -> Unit,
) {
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
            .then(
                if (borderColor != null) {
                    Modifier.border(UntangleTheme.dimens.hairline, borderColor, shape)
                } else {
                    Modifier
                },
            )
            .padding(contentPadding),
        content = content,
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFF9F9FB)
@Composable
private fun UntangleCardPreview() {
    UntangleTheme {
        UntangleCard(
            modifier = Modifier
                .padding(UntangleTheme.dimens.space4)
                .fillMaxWidth(),
        ) {
            Text(
                text = "발표 자료 만들기",
                style = UntangleTheme.typography.subtitle1,
                color = UntangleTheme.colors.label.strong,
            )
        }
    }
}
