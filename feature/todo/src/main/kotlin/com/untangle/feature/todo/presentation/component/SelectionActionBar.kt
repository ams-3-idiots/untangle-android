package com.untangle.feature.todo.presentation.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.untangle.core.designsystem.component.UntangleBottomBar
import com.untangle.core.designsystem.component.UntangleBottomBarActionItem
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.R
import com.untangle.feature.todo.presentation.contract.TodoContract

/** 선택 중 앱의 하단 탭 바가 사라지고 그 자리에 서는 동작 막대. */
@Composable
internal fun SelectionActionBar(
    enabled: Boolean,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    UntangleBottomBar {
        UntangleBottomBarActionItem(
            label = stringResource(R.string.todo_card_action_move_date),
            icon = UntangleIcons.Calendar,
            onClick = { onIntent(TodoContract.Intent.OpenSelectionDateSheet) },
            enabled = enabled,
        )
        UntangleBottomBarActionItem(
            label = stringResource(R.string.todo_delete),
            icon = UntangleIcons.Trash,
            onClick = { onIntent(TodoContract.Intent.DeleteSelected) },
            enabled = enabled,
            color = UntangleTheme.colors.redVivid,
        )
    }
}
