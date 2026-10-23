package com.untangle.core.designsystem.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.tooling.preview.Preview
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Figma Bar/Nav Android. 라우트를 모르며, 항목은 호출부가 [content]에 채운다.
 */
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
 * [UntangleBottomBar]의 탭 항목. 아이콘은 24 크기로 그리고 선택 상태 색으로 틴트한다.
 *
 * [keepIconColors]가 true면 아이콘 파일에 든 색을 그대로 두고(틴트하지 않음) 32 크기로 그린다 — 색이 든
 * 탱글 얼굴([UntangleIcons.TangleFace])용이다(Figma Bar/Nav의 Item/채팅 Mascot).
 */
@Composable
fun RowScope.UntangleBottomBarItem(
    selected: Boolean,
    onClick: () -> Unit,
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    keepIconColors: Boolean = false,
) {
    val dimens = UntangleTheme.dimens
    BottomBarItem(
        selected = selected,
        onClick = onClick,
        label = label,
        icon = {
            if (keepIconColors) {
                // M3는 아이콘 높이로 표시기 높이를 잡아 라벨을 내리므로, 레이아웃은 다른 아이콘과 같은 24로 두고 32로 넘쳐 그린다.
                Image(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier
                        .size(UntangleIconSize.large)
                        .wrapContentSize(unbounded = true)
                        .size(dimens.space8),
                )
            } else {
                Icon(icon, contentDescription = null, modifier = Modifier.size(UntangleIconSize.large))
            }
        },
        modifier = modifier,
    )
}

/** [UntangleBottomBar]의 동작 항목. 탭이 아니라 버튼이라 선택 상태가 없다. */
@Composable
fun RowScope.UntangleBottomBarActionItem(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = UntangleTheme.colors.label.strong,
) {
    BottomBarItem(
        selected = false,
        onClick = onClick,
        label = label,
        icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(UntangleIconSize.large)) },
        // Tab 역할과 "선택되지 않음" 낭독을 지운다.
        modifier = modifier.clearAndSetSemantics {
            role = Role.Button
            contentDescription = label
            if (enabled) onClick { onClick(); true } else disabled()
        },
        enabled = enabled,
        color = color,
    )
}

@Composable
private fun RowScope.BottomBarItem(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = UntangleTheme.colors.label.strong,
) {
    val colors = UntangleTheme.colors
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = icon,
        modifier = modifier,
        enabled = enabled,
        label = { Text(label, style = UntangleTheme.typography.caption1) },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = colors.label.strong,
            selectedTextColor = colors.label.strong,
            unselectedIconColor = color,
            unselectedTextColor = color,
            disabledIconColor = colors.label.disable,
            disabledTextColor = colors.label.disable,
            indicatorColor = colors.line.normal,
        ),
    )
}

@Preview(showBackground = true)
@Composable
private fun UntangleBottomBarPreview() {
    UntangleTheme {
        UntangleBottomBar {
            UntangleBottomBarItem(selected = true, onClick = {}, icon = UntangleIcons.Checkboard, label = "할 일")
            UntangleBottomBarItem(selected = false, onClick = {}, icon = UntangleIcons.Calendar, label = "계획")
            UntangleBottomBarItem(
                selected = false,
                onClick = {},
                icon = UntangleIcons.TangleFace,
                label = "채팅",
                keepIconColors = true,
            )
        }
    }
}
