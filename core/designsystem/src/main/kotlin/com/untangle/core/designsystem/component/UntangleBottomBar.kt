package com.untangle.core.designsystem.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.draw.alpha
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
import androidx.compose.ui.unit.dp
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
        icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(UntangleIconSize.large)) },
        modifier = modifier,
    )
}

/** [UntangleBottomBar]의 탱글 탭 항목. 단색 아이콘 대신 색 있는 탱글 얼굴 아이콘을 그린다. */
@Composable
fun RowScope.UntangleBottomBarTangleItem(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    val dimens = UntangleTheme.dimens
    BottomBarItem(
        selected = selected,
        onClick = onClick,
        label = label,
        // M3는 아이콘 높이로 표시기 높이를 잡아 라벨을 내리므로, 레이아웃은 다른 아이콘과 같은 24로 두고 32로 넘쳐 그린다.
        icon = {
            Image(
                imageVector = UntangleIcons.TangleFace,
                contentDescription = null,
                modifier = Modifier
                    .size(dimens.space6)
                    .wrapContentSize(unbounded = true)
                    .size(dimens.space8),
            )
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
        modifier = modifier.actionSemantics(label, enabled, onClick),
        enabled = enabled,
        color = color,
    )
}

/**
 * [UntangleBottomBar]의 탱글 동작 항목. 단색 아이콘 대신 색 있는 탱글 얼굴 아이콘을 그린다. 비활성이면 얼굴을 단색으로
 * 다시 칠하지 않고 흐리게 그린다.
 */
@Composable
fun RowScope.UntangleBottomBarTangleActionItem(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = UntangleTheme.colors.label.strong,
) {
    BottomBarItem(
        selected = false,
        onClick = onClick,
        label = label,
        // 라벨 높이가 옆 동작 항목과 맞도록 레이아웃은 다른 아이콘과 같은 24로 둔다.
        icon = {
            Image(
                imageVector = UntangleIcons.TangleFace,
                contentDescription = null,
                modifier = Modifier
                    .size(UntangleIconSize.large)
                    .wrapContentSize()
                    .size(TANGLE_ACTION_FACE_SIZE)
                    .alpha(if (enabled) 1f else DISABLED_FACE_ALPHA),
            )
        },
        modifier = modifier.actionSemantics(label, enabled, onClick),
        enabled = enabled,
        color = color,
    )
}

/** Figma Bar/Select action의 Btn/FAB · 탱글. */
private val TANGLE_ACTION_FACE_SIZE = 22.dp

/** 흰 바탕에서 `label.disable`(Gray200)이 `label.strong`(Gray900)을 흐린 정도와 같다. */
private const val DISABLED_FACE_ALPHA = 0.12f

// Tab 역할과 "선택되지 않음" 낭독을 지운다.
private fun Modifier.actionSemantics(label: String, enabled: Boolean, onClick: () -> Unit) =
    clearAndSetSemantics {
        role = Role.Button
        contentDescription = label
        if (enabled) onClick { onClick(); true } else disabled()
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
            UntangleBottomBarTangleItem(selected = false, onClick = {}, label = "채팅")
            UntangleBottomBarItem(selected = false, onClick = {}, icon = UntangleIcons.Calendar, label = "계획")
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleBottomBarActionPreview() {
    UntangleTheme {
        Column {
            listOf(true, false).forEach { enabled ->
                UntangleBottomBar {
                    UntangleBottomBarActionItem(label = "날짜 옮기기", icon = UntangleIcons.Calendar, onClick = {}, enabled = enabled)
                    UntangleBottomBarTangleActionItem(
                        label = "채팅",
                        onClick = {},
                        enabled = enabled,
                        color = UntangleTheme.colors.primary.strong,
                    )
                    UntangleBottomBarActionItem(
                        label = "삭제",
                        icon = UntangleIcons.Trash,
                        onClick = {},
                        enabled = enabled,
                        color = UntangleTheme.colors.redVivid,
                    )
                }
            }
        }
    }
}
