package com.untangle.core.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import com.untangle.core.designsystem.theme.UntangleDimens
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Base white surface card (Figma [Component] Card `110:901`): a **flat**
 * `background.basic` surface — no border, no shadow (the design separates cards from
 * the `background.gray` screen purely by fill) — with 20/16 content padding and an
 * optional 3dp left-accent stripe.
 *
 * Stateless: caller supplies the content and (optionally) tap / long-press handlers.
 * When [onClick]/[onLongClick] are provided the card gets the 0.98 press-shrink **and**
 * click semantics ([Role.Button]) so accessibility services can activate it. With neither
 * handler the card stays a plain surface — a decorative card must not read as a button.
 *
 * @param borderColor opt-in hairline (pass e.g. `colors.border`); the design default is borderless.
 * @param leftAccentColor when non-null, paints the 3dp accent stripe on the left edge.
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
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) UntangleDimens.PRESS_SCALE_CARD else 1f,
        label = "cardPressScale",
    )

    Column(
        modifier = modifier
            .then(
                if (pressable) {
                    Modifier
                        .scale(scale)
                        .combinedClickable(
                            interactionSource = interaction,
                            // 리플 대신 press-shrink가 Untangle 모션이다.
                            indication = null,
                            role = Role.Button,
                            onLongClick = onLongClick,
                            // 롱프레스 햅틱은 호출부 관심사 — 아톰은 모션만 준다.
                            hapticFeedbackEnabled = false,
                            onClick = onClick ?: {},
                        )
                } else {
                    Modifier
                },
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
