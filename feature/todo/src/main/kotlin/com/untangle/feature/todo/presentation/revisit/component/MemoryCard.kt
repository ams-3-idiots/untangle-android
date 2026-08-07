package com.untangle.feature.todo.presentation.revisit.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleIconCircle
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.asString
import com.untangle.feature.todo.R
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord
import com.untangle.feature.todo.domain.model.todo.Importance
import com.untangle.feature.todo.presentation.component.TodayProgressSegments
import com.untangle.feature.todo.presentation.component.priority
import com.untangle.feature.todo.presentation.revisit.RevisitContract

private val HeaderCircleSize = 26.dp

private val HeaderGlyphSize = 15.dp

private val EntryCheckSize = 20.dp

private val EntryCheckBorder = 2.dp

private val EntryCheckGlyphSize = 12.dp

private val EntryGap = 10.dp

private val EntryVerticalPadding = 7.dp

private val EntrySpacing = 2.dp

/**
 * 목록은 **읽기 전용**이라(지난 날의 기록이라 체크를 바꿀 수 없다) 탭 가능한 공용
 * `UntangleCheckbox` 대신 화면 전용 [RevisitEntryRow]를 쓴다.
 */
@Composable
internal fun MemoryCard(
    state: RevisitContract.State,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography
    val shape = UntangleTheme.shapes.xl

    UntangleCard(
        modifier = modifier
            .fillMaxWidth()
            .shadow(elevation = dimens.cardElevation, shape = shape),
        shape = shape,
        contentPadding = PaddingValues(dimens.space5),
    ) {
        // UntangleCard의 ColumnScope는 arrangement를 노출하지 않아 간격 전용 Column을 한 겹 둔다.
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(dimens.space3),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dimens.space2),
            ) {
                UntangleIconCircle(
                    backgroundColor = colors.primary.lighter,
                    contentColor = colors.primary.dark,
                    size = HeaderCircleSize,
                ) {
                    Icon(
                        imageVector = UntangleIcons.Star,
                        contentDescription = null,
                        modifier = Modifier.size(HeaderGlyphSize),
                    )
                }
                Text(
                    text = stringResource(R.string.todo_revisit_memory_card_title),
                    style = typography.subtitle2,
                    color = colors.primary.dark,
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(dimens.space2),
            ) {
                TodayProgressSegments(
                    total = state.record?.total ?: 0,
                    completed = state.record?.completed ?: 0,
                    fillColor = colors.primary.strong,
                    fillFromEnd = false,
                )
                Text(
                    text = state.caption?.asString().orEmpty(),
                    style = typography.caption1,
                    color = colors.label.neutral,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(dimens.hairline)
                    .background(colors.line.light),
            )

            Text(
                text = state.headline?.asString().orEmpty(),
                style = typography.title2,
                color = colors.label.strong,
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(EntrySpacing),
            ) {
                state.displayEntries.forEach { entry ->
                    RevisitEntryRow(entry = entry)
                }
                if (state.overflowCount > 0) {
                    Text(
                        text = stringResource(R.string.todo_revisit_overflow_more, state.overflowCount),
                        style = typography.caption1,
                        color = colors.label.neutral,
                        modifier = Modifier.padding(top = dimens.space1),
                    )
                }
            }
        }
    }
}

/**
 * 완료색이 우선순위 High 토큰과 **값이 같아서** 새 슬롯 없이 재사용한다 — 의미는 "중요도"가 아니라
 * 정본이 지정한 회고 완료색이며, 값이 갈라지면 그때 슬롯을 분리한다.
 */
@Composable
private fun RevisitEntryRow(
    entry: RevisitRecord.Entry,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val doneColor = colors.priority(Importance.HIGH).strong

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = EntryVerticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(EntryGap),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(EntryCheckSize)
                .clip(CircleShape)
                .background(if (entry.isDone) doneColor else Color.Transparent)
                .border(
                    width = EntryCheckBorder,
                    color = if (entry.isDone) doneColor else colors.label.assistive,
                    shape = CircleShape,
                ),
        ) {
            if (entry.isDone) {
                Icon(
                    imageVector = UntangleIcons.Check,
                    contentDescription = null,
                    tint = colors.staticWhite,
                    modifier = Modifier.size(EntryCheckGlyphSize),
                )
            }
        }
        Text(
            text = entry.title,
            style = UntangleTheme.typography.body3,
            color = if (entry.isDone) colors.label.alternative else colors.label.normal,
            modifier = Modifier.weight(1f),
        )
    }
}
