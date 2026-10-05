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
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.tooling.preview.Preview
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme

@Immutable
class UntangleBottomBarTab<out K>(val key: K, val label: String, val icon: ImageVector)

/**
 * Figma Bar/Nav Android. [tabs] 뒤에 탱글 동작 버튼 하나를 둔다. 키 타입 [K]는 호출부의 것이며
 * 이 컴포넌트는 [selectedKey]와 같은지만 비교한다. [actionModifier]에는 testTag처럼
 * 동작 버튼의 시맨틱 정리에 지워지면 안 되는 것을 넘긴다.
 */
@Composable
fun <K> UntangleBottomBar(
    tabs: List<UntangleBottomBarTab<K>>,
    selectedKey: K?,
    onSelect: (K) -> Unit,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    actionModifier: Modifier = Modifier,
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
    ) {
        tabs.forEach { tab ->
            BottomBarItem(
                selected = tab.key == selectedKey,
                onClick = { onSelect(tab.key) },
                label = tab.label,
                icon = { Icon(tab.icon, contentDescription = null, modifier = Modifier.size(dimens.space6)) },
            )
        }
        BottomBarItem(
            // 오버레이를 여는 버튼이라 선택되지 않는다.
            selected = false,
            onClick = onAction,
            label = actionLabel,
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
            // NavigationBarItem이 붙이는 Tab 역할과 "선택되지 않음" 낭독을 지운다. testTag가 지워지지 않게 actionModifier를 바깥에 둔다.
            modifier = actionModifier.clearAndSetSemantics {
                role = Role.Button
                contentDescription = actionLabel
                onClick { onAction(); true }
            },
        )
    }
}

@Composable
private fun RowScope.BottomBarItem(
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
        UntangleBottomBar(
            tabs = listOf(
                UntangleBottomBarTab("todo", "할 일", UntangleIcons.Checkboard),
                UntangleBottomBarTab("plan", "계획", UntangleIcons.Calendar),
            ),
            selectedKey = "todo",
            onSelect = {},
            actionLabel = "채팅",
            onAction = {},
        )
    }
}
