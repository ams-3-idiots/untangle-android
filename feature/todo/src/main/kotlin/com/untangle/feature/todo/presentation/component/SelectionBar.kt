package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleHeaderActionButton
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.R
import com.untangle.feature.todo.presentation.contract.TodoContract

// Figma K-2 실측 — UntangleDimens 슬롯에 대응하지 않는다.
private val SelectAllHeight = 36.dp
private val SelectAllHorizontalPadding = 14.dp

/** 선택 모드의 헤더 — 선택 막대 줄(✕ · 개수 · 모두 선택) 아래에 제목이 ⋯·+ 없이 남는다. */
@Composable
internal fun SelectionHeader(
    count: Int,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val pill = UntangleTheme.shapes.pill

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = dimens.space6, end = dimens.space6, top = HeaderActionsTop),
        ) {
            UntangleHeaderActionButton(
                icon = UntangleIcons.X,
                contentDescription = stringResource(R.string.todo_edit_cd_close),
                onClick = { onIntent(TodoContract.Intent.EndSelection) },
                modifier = Modifier.align(Alignment.CenterStart),
            )
            Text(
                text = stringResource(R.string.todo_selection_count, count),
                style = UntangleTheme.typography.subtitle1,
                color = colors.label.strong,
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .pressScaleClickable(onClick = { onIntent(TodoContract.Intent.ToggleSelectAll) })
                    .shadow(
                        elevation = dimens.popElevation,
                        shape = pill,
                        ambientColor = colors.label.strong,
                        spotColor = colors.label.strong,
                    )
                    .background(colors.background.basic, pill)
                    .heightIn(min = SelectAllHeight)
                    .padding(horizontal = SelectAllHorizontalPadding),
            ) {
                Text(
                    text = stringResource(R.string.todo_selection_select_all),
                    style = UntangleTheme.typography.subtitle2,
                    color = colors.label.strong,
                )
            }
        }
        // 제목 줄은 HomeHeader와 같은 높이·위치라, 목록은 막대 줄 높이만큼만 내려간다.
        HomeTitle(modifier = Modifier.height(HeaderHeight).padding(start = dimens.space6, top = dimens.space3))
    }
}
