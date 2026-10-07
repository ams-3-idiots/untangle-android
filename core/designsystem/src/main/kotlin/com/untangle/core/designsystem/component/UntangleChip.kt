package com.untangle.core.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleColors
import com.untangle.core.designsystem.theme.UntangleDimens
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.designsystem.theme.UntangleTypography

/**
 * Figma [Component] Chip — Chip/Quick-Int `117:1287`의 상태 축을 스타일 enum에 얹었다
 * ([Neutral]=Default·[Primary]=Active). [Lavender]/[Mint]/[Dark]는 컴포넌트 시트 밖 변형.
 */
enum class UntangleChipStyle { Primary, Lavender, Mint, Dark, Neutral }

@Composable
fun UntangleChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: UntangleChipStyle = UntangleChipStyle.Primary,
    leadingIcon: ImageVector? = null,
    iconTint: Color? = null,
    enabled: Boolean = true,
) {
    val spec = style.spec(UntangleTheme.colors, UntangleTheme.typography, enabled)
    // pressScaleClickable 대신 직접 press를 추적한다 — Quick-Int "Pressed" 배경 교체가
    // press-shrink와 같은 interaction을 타야 해서.
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) UntangleDimens.PRESS_SCALE_CONTROL else 1f,
        label = "chipPressScale",
    )
    val background = if (pressed && enabled && spec.pressedBackground != null) {
        spec.pressedBackground
    } else {
        spec.background
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
        modifier = modifier
            .scale(scale)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .clip(UntangleTheme.shapes.pill)
            .background(background)
            .then(
                if (spec.border != null) {
                    Modifier.border(UntangleTheme.dimens.hairline, spec.border, UntangleTheme.shapes.pill)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = UntangleTheme.dimens.space3, vertical = UntangleTheme.dimens.space2),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = iconTint ?: spec.foreground,
                modifier = Modifier.size(UntangleIconSize.medium),
            )
        }
        Text(
            text = text,
            color = spec.foreground,
            style = spec.textStyle,
        )
    }
}

private data class ChipSpec(
    val background: Color,
    val foreground: Color,
    val border: Color?,
    val textStyle: TextStyle,
    val pressedBackground: Color? = null,
)

private fun UntangleChipStyle.spec(
    c: UntangleColors,
    t: UntangleTypography,
    enabled: Boolean,
): ChipSpec {
    val base = when (this) {
        UntangleChipStyle.Primary -> ChipSpec(
            background = c.background.lightViolet,
            foreground = c.primary.normal,
            border = c.primary.light,
            textStyle = t.label1,
        )
        UntangleChipStyle.Neutral -> ChipSpec(
            background = c.background.basic,
            foreground = c.label.neutral,
            border = c.label.disable,
            textStyle = t.label2,
            pressedBackground = c.background.gray,
        )
        UntangleChipStyle.Lavender -> ChipSpec(c.background.lightViolet, c.primary.dark, null, t.subtitle2)
        UntangleChipStyle.Mint -> ChipSpec(c.priorityLow.light, c.priorityLow.strong, null, t.subtitle2)
        UntangleChipStyle.Dark -> ChipSpec(c.staticBlack, c.staticWhite, null, t.subtitle2)
    }
    return if (enabled) {
        base
    } else {
        base.copy(
            background = c.background.basic,
            foreground = c.label.disable,
            border = null,
            pressedBackground = null,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleChipPreview() {
    UntangleTheme {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(8.dp),
        ) {
            UntangleChip(text = "할 일 추가", onClick = {}, style = UntangleChipStyle.Neutral)
            UntangleChip(text = "할 일 추가", onClick = {}, style = UntangleChipStyle.Primary)
            UntangleChip(text = "할 일 추가", onClick = {}, style = UntangleChipStyle.Neutral, enabled = false)
        }
    }
}
