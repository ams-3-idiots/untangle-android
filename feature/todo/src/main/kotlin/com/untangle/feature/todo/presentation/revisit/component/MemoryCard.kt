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
import com.untangle.core.common.model.Importance
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleIconCircle
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.asString
import com.untangle.core.ui.component.priority
import com.untangle.feature.todo.R
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord
import com.untangle.feature.todo.presentation.component.TodayProgressSegments
import com.untangle.feature.todo.presentation.revisit.RevisitContract

// 디자인 정본(Figma `[Page] Revisit` 418:22131) 실측값 중 디자인 시스템 슬롯이 없는 것들.
/** 카드 헤더 아이콘 원 지름 — `418:22133` 26dp(반지름 13 = 정원). `dimens.iconTile`(48)보다 훨씬 작다. */
private val HeaderCircleSize = 26.dp

private val HeaderGlyphSize = 15.dp

private val EntryCheckSize = 20.dp

/** 목록 행 체크 링 두께 — `418:22147` 2dp(`dimens.hairline` 1dp보다 굵다). */
private val EntryCheckBorder = 2.dp

private val EntryCheckGlyphSize = 12.dp

private val EntryGap = 10.dp

private val EntryVerticalPadding = 7.dp

private val EntrySpacing = 2.dp

/**
 * "어제의 기록" 카드(디자인 정본 `418:22131`) — 문구는 전부 [state]의 순수 파생값이라 이 파일은
 * 조판만 한다. 목록은 **읽기 전용**(지난 날의 기록이라 체크를 바꿀 수 없다) — 탭 가능한 공용
 * `UntangleCheckbox` 대신 정본 스펙(20dp·2px 링)을 그대로 그리는 화면 전용 [RevisitEntryRow]를 둔다.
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
        // 정본은 이 카드에만 얕은 그림자를 준다 — 아톰 기본은 그림자가 없어 호출부 관심사로만
        // 얹는다(FAB 글로우 선례).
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
                    // 정본은 앞 칸부터 채우고(s0·s1 채움 / s2 빈) 채움색이 홈보다 한 단 진하다.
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
 * 기록 목록 한 줄(`418:22146`) — 읽기 전용. 완료색 `#C75D5D`는 우선순위 High 토큰과 같은 값이라 새
 * 슬롯 없이 `UntangleColors.priority(Importance.HIGH).strong`을 쓴다 — 의미는 "중요도"가 아니라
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
