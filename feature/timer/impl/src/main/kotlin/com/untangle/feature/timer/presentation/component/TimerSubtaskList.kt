package com.untangle.feature.timer.presentation.component

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBadge
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.focusLabel
import com.untangle.feature.timer.domain.model.Subtask

private val ROW_HEIGHT = 44.dp
private val ROW_CHECKBOX_SIZE = 24.dp

// 체크한 행이 완료 자리로 내려가는 것은 눈이 따라갈 수 있어야 한다 — 보간이 없으면 행이 순간이동한다.
private val ROW_PLACEMENT_SPEC = spring(
    stiffness = Spring.StiffnessMediumLow,
    visibilityThreshold = IntOffset.VisibilityThreshold,
)

@Composable
internal fun TimerSubtaskList(
    header: String,
    count: String,
    subtasks: List<Subtask>,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = header,
                style = UntangleTheme.typography.subtitle2,
                color = UntangleTheme.colors.label.strong,
            )
            Text(
                text = count,
                style = UntangleTheme.typography.caption1,
                color = UntangleTheme.colors.label.secondary,
            )
        }
        Spacer(modifier = Modifier.height(UntangleTheme.dimens.space2))
        // 목록만 스크롤한다 — 높이는 부모가 정하고 헤더는 제자리에 남는다.
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
        ) {
            items(items = subtasks, key = { it.id }) { subtask ->
                SubtaskRow(
                    subtask = subtask,
                    onToggle = { onToggle(subtask.id) },
                    modifier = Modifier.animateItem(placementSpec = ROW_PLACEMENT_SPEC),
                )
            }
        }
    }
}

@Composable
private fun SubtaskRow(
    subtask: Subtask,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(ROW_HEIGHT)
            .background(UntangleTheme.colors.background.basic, UntangleTheme.shapes.lg)
            // 체크 원만 누를 수 있으면 44dp 행에서 24dp만 반응한다.
            .clickable(onClick = onToggle)
            .padding(horizontal = UntangleTheme.dimens.space4),
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = subtask.title,
            style = UntangleTheme.typography.body4,
            color = if (subtask.isDone) {
                UntangleTheme.colors.label.alternative
            } else {
                UntangleTheme.colors.label.normal
            },
            textDecoration = if (subtask.isDone) TextDecoration.LineThrough else null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        // 누적이 없는 행에는 실을 값이 없다 — 타이머 없이 체크만 한 하위 작업이 그렇다.
        focusLabel(subtask.focusedSeconds)?.let { UntangleBadge(text = it) }
        UntangleCheckbox(
            checked = subtask.isDone,
            onToggle = onToggle,
            size = ROW_CHECKBOX_SIZE,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun TimerSubtaskListPreview() {
    UntangleTheme {
        Box(
            modifier = Modifier
                .background(UntangleTheme.colors.background.gray)
                .padding(UntangleTheme.dimens.space4),
        ) {
            TimerSubtaskList(
                header = "하위 작업",
                count = "1 / 4",
                subtasks = listOf(
                    Subtask(id = "1", title = "레퍼런스 3개 찾기", isDone = false),
                    Subtask(id = "2", title = "자료 디자인 다듬기", isDone = false),
                    Subtask(id = "3", title = "PDF 용량 압축하기", isDone = false),
                    Subtask(id = "4", title = "발표 가이드라인 확인", isDone = true, focusedSeconds = 720),
                ),
                onToggle = {},
            )
        }
    }
}
