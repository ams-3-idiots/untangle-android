package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleHeaderActionButton
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.HeaderMenu
import com.untangle.core.ui.component.HeaderMenuItem
import com.untangle.core.ui.R as UiR
import com.untangle.feature.todo.R
import com.untangle.feature.todo.presentation.contract.TodoContract

// 목업 실측의 1회성 미세 치수 — UntangleDimens 슬롯에 대응하지 않는다.
internal val HeaderHeight = 66.dp

@Composable
internal fun InboxHeader(
    state: TodoContract.State,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val dimens = UntangleTheme.dimens

    Box(modifier = Modifier.fillMaxWidth().height(HeaderHeight)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(end = dimens.space5),
            verticalAlignment = Alignment.Top,
        ) {
            InboxTitle(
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
                        contentDescription = stringResource(R.string.todo_inbox_cd_menu),
                        onClick = { onIntent(TodoContract.Intent.OpenMenu) },
                    )
                    HeaderMenu(
                        expanded = state.isMenuVisible,
                        items = menuItems(state, onIntent),
                        onDismissRequest = { onIntent(TodoContract.Intent.CloseMenu) },
                    )
                }

                UntangleHeaderActionButton(
                    icon = UntangleIcons.Plus,
                    contentDescription = stringResource(R.string.todo_inbox_cd_add),
                    onClick = { onIntent(TodoContract.Intent.OpenAddSheet) },
                )
            }
        }
    }
}

@Composable
internal fun InboxTitle(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.todo_inbox_title),
        style = UntangleTheme.typography.title1,
        color = UntangleTheme.colors.label.strong,
        modifier = modifier,
    )
}

@Composable
private fun menuItems(
    state: TodoContract.State,
    onIntent: (TodoContract.Intent) -> Unit,
): List<HeaderMenuItem> = buildList {
    if (state.visibleItems.isNotEmpty()) {
        add(
            HeaderMenuItem(
                label = stringResource(UiR.string.ui_menu_select_tasks),
                icon = UntangleIcons.Check,
                onClick = { onIntent(TodoContract.Intent.StartSelection) },
            ),
        )
    }
    add(
        HeaderMenuItem(
            label = stringResource(if (state.isDoneHidden) R.string.todo_menu_show_done else R.string.todo_menu_hide_done),
            icon = UntangleIcons.Checkboard,
            onClick = { onIntent(TodoContract.Intent.ToggleDoneHidden) },
        ),
    )
    add(
        HeaderMenuItem(
            label = stringResource(UiR.string.ui_menu_notice),
            icon = UntangleIcons.Megaphone,
            onClick = { onIntent(TodoContract.Intent.NavigateToNotice) },
        ),
    )
    add(
        HeaderMenuItem(
            label = stringResource(UiR.string.ui_menu_settings),
            icon = UntangleIcons.Setting,
            onClick = { onIntent(TodoContract.Intent.NavigateToSettings) },
        ),
    )
}
