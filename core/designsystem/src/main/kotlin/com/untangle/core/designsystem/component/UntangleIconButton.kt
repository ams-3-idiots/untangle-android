package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleColors
import com.untangle.core.designsystem.theme.UntangleShapes
import com.untangle.core.designsystem.theme.UntangleTheme

private val BoxIconButtonSize = 44.dp

enum class UntangleIconButtonStyle { Solid, Deep, Neutral, Plain, Danger }

/**
 * Figma "[Component] Btn/Icon" 정본. [Box]는 **`size`와 style의 배경을 무시**하고 44dp 흰
 * 사각으로 고정된다(style은 글리프 틴트로만 남아 두 축이 계속 조합 가능).
 */
enum class UntangleIconButtonShape { Circle, Box }

@Composable
fun UntangleIconButton(
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    style: UntangleIconButtonStyle = UntangleIconButtonStyle.Neutral,
    shape: UntangleIconButtonShape = UntangleIconButtonShape.Circle,
    size: Dp = UntangleTheme.dimens.space10,
    enabled: Boolean = true,
) {
    val (styleBackground, foreground) = style.spec(UntangleTheme.colors, enabled)
    val geometry = shape.geometry(UntangleTheme.shapes, size)
    val background = when (shape) {
        UntangleIconButtonShape.Circle -> styleBackground
        UntangleIconButtonShape.Box -> UntangleTheme.colors.background.basic
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .pressScaleClickable(onClick = onClick, enabled = enabled)
            .size(geometry.size)
            .clip(geometry.clip)
            .background(background)
            .then(
                if (style == UntangleIconButtonStyle.Danger) {
                    Modifier.border(UntangleTheme.dimens.hairline, UntangleTheme.colors.line.normal, geometry.clip)
                } else {
                    Modifier
                },
            ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = foreground,
            modifier = Modifier.size(geometry.size * 0.5f),
        )
    }
}

private data class IconButtonGeometry(val clip: Shape, val size: Dp)

private fun UntangleIconButtonShape.geometry(shapes: UntangleShapes, requestedSize: Dp): IconButtonGeometry =
    when (this) {
        UntangleIconButtonShape.Circle -> IconButtonGeometry(CircleShape, requestedSize)
        UntangleIconButtonShape.Box -> IconButtonGeometry(shapes.sm, BoxIconButtonSize)
    }

private fun UntangleIconButtonStyle.spec(c: UntangleColors, enabled: Boolean): Pair<Color, Color> = when (this) {
    UntangleIconButtonStyle.Solid ->
        if (enabled) c.primary.normal to c.staticWhite else c.label.disable to c.staticWhite

    UntangleIconButtonStyle.Deep ->
        if (enabled) c.primary.dark to c.staticWhite else c.label.disable to c.staticWhite

    // TODO(디자이너 컴포넌트 시트): Neutral/Plain의 Disable은 미정의 — 글리프만 label.disable로 뮤트 폴백.
    UntangleIconButtonStyle.Neutral ->
        if (enabled) c.background.darkgray to c.label.strong else c.background.darkgray to c.label.disable

    UntangleIconButtonStyle.Plain ->
        if (enabled) Color.Transparent to c.label.neutral else Color.Transparent to c.label.disable

    // Figma Bar/Voice 휴지통: 흰 바탕·회색 테두리에 Red/500 글리프. 테두리는 [UntangleIconButton]이 그린다.
    UntangleIconButtonStyle.Danger ->
        if (enabled) c.background.basic to c.priorityHigh.strong else c.background.basic to c.label.disable
}

@Preview(showBackground = true)
@Composable
private fun UntangleIconButtonPreview() {
    UntangleTheme {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(8.dp),
        ) {
            UntangleIconButton(
                icon = UntangleIcons.Star,
                onClick = {},
                contentDescription = "AI 코플래너 열기",
                style = UntangleIconButtonStyle.Solid,
                size = UntangleTheme.dimens.space16,
            )
            UntangleIconButton(
                icon = UntangleIcons.Send,
                onClick = {},
                contentDescription = "보내기",
                style = UntangleIconButtonStyle.Deep,
                size = UntangleTheme.dimens.space12,
            )
            UntangleIconButton(
                icon = UntangleIcons.Plus,
                onClick = {},
                contentDescription = "추가",
            )
            UntangleIconButton(
                icon = UntangleIcons.MeatballHorizontal,
                onClick = {},
                style = UntangleIconButtonStyle.Plain,
            )
            UntangleIconButton(
                icon = UntangleIcons.MeatballHorizontal,
                onClick = {},
                style = UntangleIconButtonStyle.Neutral,
                shape = UntangleIconButtonShape.Box,
            )
            UntangleIconButton(
                icon = UntangleIcons.Send,
                onClick = {},
                contentDescription = "보내기",
                style = UntangleIconButtonStyle.Solid,
                enabled = false,
            )
            UntangleIconButton(
                icon = UntangleIcons.Plus,
                onClick = {},
                enabled = false,
            )
        }
    }
}
