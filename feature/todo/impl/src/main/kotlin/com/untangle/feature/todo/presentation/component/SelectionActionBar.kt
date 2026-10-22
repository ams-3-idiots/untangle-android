package com.untangle.feature.todo.presentation.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.untangle.core.designsystem.component.UntangleBottomBar
import com.untangle.core.designsystem.component.UntangleBottomBarActionItem
import com.untangle.core.designsystem.component.UntangleBottomBarTangleActionItem
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.R
import com.untangle.feature.todo.presentation.contract.TodoContract

@Composable
internal fun SelectionActionBar(
    enabled: Boolean,
    chatEnabled: Boolean,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    UntangleBottomBar {
        UntangleBottomBarActionItem(
            label = stringResource(R.string.todo_card_action_move_date),
            icon = UntangleIcons.Calendar,
            onClick = { onIntent(TodoContract.Intent.OpenSelectionDateSheet) },
            enabled = enabled,
        )
        UntangleBottomBarTangleActionItem(
            label = stringResource(R.string.todo_selection_chat),
            onClick = { onIntent(TodoContract.Intent.SendSelectedToChat) },
            enabled = chatEnabled,
            color = UntangleTheme.colors.primary.strong,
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
