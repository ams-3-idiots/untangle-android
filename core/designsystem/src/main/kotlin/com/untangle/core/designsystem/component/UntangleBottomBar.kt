package com.untangle.core.designsystem.component

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

/** [UntangleBottomBar]의 탭 항목. 아이콘은 24 크기로 그린다. */
@Composable
fun RowScope.UntangleBottomBarItem(
    selected: Boolean,
    onClick: () -> Unit,
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
) {
    BottomBarItem(
        selected = selected,
        onClick = onClick,
        label = label,
        icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(UntangleTheme.dimens.space6)) },
        modifier = modifier,
    )
}

/**
 * [UntangleBottomBar]의 탱글 동작 항목. 탭이 아니라 오버레이를 여는 버튼이라 선택되지 않는다.
 * 호출부가 [modifier]로 넘긴 testTag는 시맨틱 정리보다 바깥에 붙어 지워지지 않는다.
 */
@Composable
fun RowScope.UntangleBottomBarTangleItem(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dimens = UntangleTheme.dimens
    BottomBarItem(
        // 오버레이를 여는 버튼이라 선택되지 않는다.
        selected = false,
        onClick = onClick,
        label = label,
        // M3는 아이콘 높이로 표시기 높이를 잡아 라벨을 내리므로, 레이아웃은 다른 아이콘과 같은 24로 두고 32로 넘쳐 그린다.
        icon = {
            TangleFace(
                eyesUp = true,
                modifier = Modifier
                    .size(dimens.space6)
                    .wrapContentSize(unbounded = true)
                    .clip(CircleShape),
                size = dimens.space8,
            )
        },
        // NavigationBarItem이 붙이는 Tab 역할과 "선택되지 않음" 낭독을 지운다. testTag가 지워지지 않게 modifier를 바깥에 둔다.
        modifier = modifier.clearAndSetSemantics {
            role = Role.Button
            contentDescription = label
            onClick { onClick(); true }
        },
    )
}

/**
 * [UntangleBottomBar]의 동작 항목. 탭이 아니라 누르면 동작을 일으키는 버튼이라 선택되지 않는다.
 * [color]는 활성일 때의 아이콘·글자 색이고, 비활성이면 disable 색으로 그린다.
 */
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
        icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(UntangleTheme.dimens.space6)) },
        // Tab 역할과 "선택되지 않음" 낭독을 지운다. 비활성이면 onClick 없이 disabled만 남긴다.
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
            UntangleBottomBarTangleItem(label = "채팅", onClick = {})
        }
    }
}
