package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleHeaderActionButton
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.R
import com.untangle.feature.todo.presentation.contract.TodoContract

// 목업 실측의 1회성 미세 치수 — UntangleDimens 슬롯에 대응하지 않는다.
internal val HeaderHeight = 66.dp

/** [UntangleHeaderActionButton]의 한 변(44dp)과 같아야 한다 — 메뉴 오프셋 계산에 쓴다. */
private val HeaderButtonSize = 44.dp

private val MenuWidth = 240.dp

@Composable
internal fun HomeHeader(
    state: TodoContract.State,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val dimens = UntangleTheme.dimens

    Box(modifier = Modifier.fillMaxWidth().height(HeaderHeight)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(end = dimens.space5),
            verticalAlignment = Alignment.Top,
        ) {
            HomeTitle(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = dimens.space6, top = dimens.space3),
            )

            Row(
                modifier = Modifier.padding(top = dimens.space2),
                horizontalArrangement = Arrangement.spacedBy(dimens.space2),
            ) {
                // 드롭다운은 이 Box를 앵커로 삼는다 — 트리거 버튼과 같은 Box 안에 있어야 버튼 아래로 붙는다.
                Box {
                    UntangleHeaderActionButton(
                        icon = UntangleIcons.MeatballHorizontal,
                        contentDescription = stringResource(R.string.todo_home_cd_menu),
                        onClick = { onIntent(TodoContract.Intent.OpenMenu) },
                    )
                    HeaderMenu(
                        expanded = state.isMenuVisible,
                        selectable = state.visibleItems.isNotEmpty(),
                        isDoneHidden = state.isDoneHidden,
                        onIntent = onIntent,
                    )
                }

                UntangleHeaderActionButton(
                    icon = UntangleIcons.Plus,
                    contentDescription = stringResource(R.string.todo_home_cd_add),
                    onClick = { onIntent(TodoContract.Intent.OpenAddSheet) },
                )
            }
        }
    }
}

@Composable
internal fun HomeTitle(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.todo_home_title),
        style = UntangleTheme.typography.title1,
        color = UntangleTheme.colors.label.strong,
        modifier = modifier,
    )
}

@Composable
internal fun HeaderMenu(
    expanded: Boolean,
    selectable: Boolean,
    isDoneHidden: Boolean,
    onIntent: (TodoContract.Intent) -> Unit,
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
        onDismissRequest = { onIntent(TodoContract.Intent.CloseMenu) },
        modifier = Modifier.width(MenuWidth),
        // 앵커는 [⋯] 버튼이지만 메뉴는 오른쪽 끝을 [+] 버튼에, 위쪽 끝을 두 버튼 상단에 맞춘다.
        offset = DpOffset(
            x = -(MenuWidth - HeaderButtonSize * 2 - dimens.space2),
            y = -HeaderButtonSize,
        ),
        shape = UntangleTheme.shapes.card,
        containerColor = colors.background.basic,
        tonalElevation = 0.dp,
    ) {
        if (selectable) {
            HeaderMenuItem(
                label = stringResource(R.string.todo_menu_select_tasks),
                icon = UntangleIcons.Check,
                contentPadding = itemPadding,
                onClick = { onIntent(TodoContract.Intent.StartSelection) },
            )
        }
        HeaderMenuItem(
            label = stringResource(if (isDoneHidden) R.string.todo_menu_show_done else R.string.todo_menu_hide_done),
            icon = UntangleIcons.Checkboard,
            contentPadding = itemPadding,
            onClick = { onIntent(TodoContract.Intent.ToggleDoneHidden) },
        )
        HeaderMenuItem(
            label = stringResource(R.string.todo_menu_notice),
            icon = UntangleIcons.Megaphone,
            contentPadding = itemPadding,
            onClick = { onIntent(TodoContract.Intent.NavigateToNotice) },
        )
        HeaderMenuItem(
            label = stringResource(R.string.todo_menu_settings),
            icon = UntangleIcons.Setting,
            contentPadding = itemPadding,
            onClick = { onIntent(TodoContract.Intent.NavigateToSettings) },
        )
    }
}

@Composable
private fun HeaderMenuItem(
    label: String,
    icon: ImageVector,
    contentPadding: PaddingValues,
    onClick: () -> Unit,
) {
    val colors = UntangleTheme.colors
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                style = UntangleTheme.typography.body1,
                color = colors.label.strong,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.label.normal,
                modifier = Modifier.size(UntangleIconSize.medium),
            )
        },
        contentPadding = contentPadding,
        onClick = onClick,
    )
}
