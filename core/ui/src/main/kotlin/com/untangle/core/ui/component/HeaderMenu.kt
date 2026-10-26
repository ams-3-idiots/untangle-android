package com.untangle.core.ui.component

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleHeaderActionButton
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.theme.UntangleTheme

/** [UntangleHeaderActionButton]의 한 변(44dp)과 같아야 한다 — 메뉴 오프셋 계산에 쓴다. */
private val HeaderButtonSize = 44.dp

private val MenuWidth = 240.dp

/** 항목을 누르면 [onClick]을 부르고, 메뉴를 닫는 것은 쓰는 쪽이 한다. */
class HeaderMenuItem(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

/**
 * 헤더 ⋯ 메뉴. ⋯ 버튼과 같은 Box 안에 두어 그 버튼을 앵커로 삼고, 항목은 [items] 순서대로 그린다.
 * 메뉴는 오른쪽 끝을 ⋯ 오른쪽의 [+] 버튼에, 위쪽 끝을 두 버튼 상단에 맞춘다.
 */
@Composable
fun HeaderMenu(
    expanded: Boolean,
    items: List<HeaderMenuItem>,
    onDismissRequest: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    // 좌우 여백만 디자인 값으로 좁힌다 — 항목 높이는 DropdownMenuItem의 minHeight가 잡는다.
    val defaultItemPadding = MenuDefaults.DropdownMenuItemContentPadding
    val itemPadding = PaddingValues(
        start = dimens.space3,
        top = defaultItemPadding.calculateTopPadding(),
        end = dimens.space3,
        bottom = defaultItemPadding.calculateBottomPadding(),
    )

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = Modifier.width(MenuWidth),
        offset = DpOffset(
            x = -(MenuWidth - HeaderButtonSize * 2 - dimens.space2),
            y = -HeaderButtonSize,
        ),
        shape = UntangleTheme.shapes.card,
        containerColor = colors.background.basic,
        tonalElevation = 0.dp,
    ) {
        items.forEach { item ->
            DropdownMenuItem(
                text = {
                    Text(
                        text = item.label,
                        style = UntangleTheme.typography.body1,
                        color = colors.label.strong,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = null,
                        tint = colors.label.normal,
                        modifier = Modifier.size(UntangleIconSize.medium),
                    )
                },
                contentPadding = itemPadding,
                onClick = item.onClick,
            )
        }
    }
}
