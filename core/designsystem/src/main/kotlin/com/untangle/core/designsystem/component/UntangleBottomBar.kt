package com.untangle.core.designsystem.component

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme

/** Figma Bar/Nav Android. 위 테두리 hairline과 배경만 정하고 항목은 [UntangleBottomBarItem]으로 채운다. */
@Composable
fun UntangleBottomBar(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val lineColor = colors.line.normal
    NavigationBar(
        modifier = modifier.drawWithContent {
            drawContent()
            drawRect(lineColor, size = Size(size.width, dimens.hairline.toPx()))
        },
        containerColor = colors.background.basic,
        content = content,
    )
}

/**
 * [icon]은 24 기준 슬롯이다 — M3가 아이콘 높이로 선택 표시기 높이와 라벨 위치를 정하므로,
 * 크기가 다른 아이콘은 호출부가 24 슬롯에 맞춰 넘겨야 한다.
 */
@Composable
fun RowScope.UntangleBottomBarItem(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = icon,
        modifier = modifier,
        label = { Text(label, style = UntangleTheme.typography.caption1) },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = colors.label.strong,
            selectedTextColor = colors.label.strong,
            unselectedIconColor = colors.label.strong,
            unselectedTextColor = colors.label.strong,
            indicatorColor = colors.line.normal,
        ),
    )
}

@Preview(showBackground = true)
@Composable
private fun UntangleBottomBarPreview() {
    UntangleTheme {
        UntangleBottomBar {
            UntangleBottomBarItem(
                selected = true,
                onClick = {},
                label = "할 일",
                icon = { Icon(UntangleIcons.Checkboard, contentDescription = null) },
            )
            UntangleBottomBarItem(
                selected = false,
                onClick = {},
                label = "계획",
                icon = { Icon(UntangleIcons.Calendar, contentDescription = null) },
            )
            UntangleBottomBarItem(
                selected = false,
                onClick = {},
                label = "채팅",
                icon = { TangleFace(eyesUp = true, size = 24.dp) },
            )
        }
    }
}
