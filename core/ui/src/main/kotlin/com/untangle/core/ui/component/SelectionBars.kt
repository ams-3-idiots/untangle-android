package com.untangle.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.stringResource
import com.untangle.core.designsystem.component.UntangleBottomBar
import com.untangle.core.designsystem.component.UntangleBottomBarActionItem
import com.untangle.core.designsystem.component.UntangleHeaderActionButton
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.R

/** 선택 모드의 머리 자리 — ✕ · N개 선택됨 · 모두 선택만 그린다. 그 아래의 탭 제목은 쓰는 탭이 그린다. */
@Composable
fun SelectionHeader(
    count: Int,
    onClose: () -> Unit,
    onToggleSelectAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val pill = UntangleTheme.shapes.pill

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = dimens.space6, end = dimens.space7, top = dimens.space2),
    ) {
        UntangleHeaderActionButton(
            icon = UntangleIcons.X,
            contentDescription = stringResource(R.string.ui_cd_close),
            onClick = onClose,
            modifier = Modifier.align(Alignment.CenterStart),
        )
        Text(
            text = stringResource(R.string.ui_selection_count, count),
            style = UntangleTheme.typography.subtitle1,
            color = colors.label.strong,
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .pressScaleClickable(onClick = onToggleSelectAll)
                .shadow(
                    elevation = dimens.popElevation,
                    shape = pill,
                    ambientColor = colors.label.strong,
                    spotColor = colors.label.strong,
                )
                .background(colors.background.basic, pill)
                .heightIn(min = dimens.space9)
                .padding(horizontal = dimens.space3),
        ) {
            Text(
                text = stringResource(R.string.ui_selection_select_all),
                style = UntangleTheme.typography.body3,
                color = colors.label.strong,
            )
        }
    }
}

/** 앱 하단 바 자리에 같은 컨테이너로 그려 선택 모드에 들고 날 때 목록 아래 높이가 그대로다. */
@Composable
fun SelectionActionBar(
    enabled: Boolean,
    chatEnabled: Boolean,
    onMoveDate: () -> Unit,
    onChat: () -> Unit,
    onDelete: () -> Unit,
) {
    UntangleBottomBar {
        UntangleBottomBarActionItem(
            label = stringResource(R.string.ui_selection_move_date),
            icon = UntangleIcons.Calendar,
            onClick = onMoveDate,
            enabled = enabled,
        )
        UntangleBottomBarActionItem(
            label = stringResource(R.string.ui_selection_chat),
            icon = UntangleIcons.TangleFace,
            onClick = onChat,
            enabled = chatEnabled,
            color = UntangleTheme.colors.primary.strong,
            keepIconColors = true,
        )
        UntangleBottomBarActionItem(
            label = stringResource(R.string.ui_delete),
            icon = UntangleIcons.Trash,
            onClick = onDelete,
            enabled = enabled,
            color = UntangleTheme.colors.redVivid,
        )
    }
}
