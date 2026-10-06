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
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleDimens
import com.untangle.core.designsystem.theme.UntangleTheme

private val ACCENT_STRIPE_WIDTH = 3.dp

/**
 * Figma [Component] Card `110:901`. 핸들러가 하나라도 있으면 press-shrink와 함께 클릭
 * 시맨틱([Role.Button])이 붙어 접근성 서비스가 활성화할 수 있고, 둘 다 없으면 시맨틱도
 * 붙지 않는다 — 장식용 카드가 버튼으로 읽히면 안 된다.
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
                            indication = null,
                            role = Role.Button,
                            onLongClick = onLongClick,
                            // 햅틱은 호출부 소관 — 아톰이 같이 울리면 이중 발화.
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
                            size = Size(ACCENT_STRIPE_WIDTH.toPx(), size.height),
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
