package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.R
import com.untangle.feature.todo.presentation.contract.TodoContract
import com.untangle.feature.todo.presentation.contract.state.ActionUiState
import com.untangle.feature.todo.presentation.contract.state.HomeCardUiState
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal const val NOW_CARD_TEST_TAG = "now_card"
internal const val NEXT_CARD_TEST_TAG = "next_card"

// Figma 실측의 1회성 치수 — UntangleDimens 슬롯에 대응하지 않는다.
/** 겹친 두 카드가 차지하는 높이와 카드 한 장의 높이, 앞 카드가 내려오는 양, 앞 카드의 그림자. */
private val StackHeight = 300.dp
private val CardHeight = 196.dp
private val NowCardOffset = 104.dp
private val NowCardElevation = 8.dp
private val AlarmIconSize = 18.dp

/**
 * 겹친 두 카드. 뒷 카드가 먼저 그려지고 앞 카드가 그 위를 덮는다 — 그래서 뒷 카드의 아래쪽만
 * 보이고 그 영역이 곧 교환을 받는 자리다.
 *
 * 큐에 행동이 하나뿐이면 뒷 카드 자리에 '다음 작업 없음'만 적고, 그 줄은 앞 카드 바로 위에 붙는다.
 */
@Composable
internal fun NowNextStack(
    card: HomeCardUiState,
    onIntent: (TodoContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val now = card.now ?: return
    Box(modifier = modifier.fillMaxWidth().height(StackHeight)) {
        val next = card.next
        if (next == null) {
            Box(
                contentAlignment = Alignment.BottomStart,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .height(NowCardOffset),
            ) {
                Text(
                    text = stringResource(R.string.todo_card_no_next),
                    style = UntangleTheme.typography.body3,
                    color = UntangleTheme.colors.label.alternative,
                    modifier = Modifier.padding(bottom = UntangleTheme.dimens.space4),
                )
            }
        } else {
            NextCard(
                action = next,
                isSentBack = card.isNextSentBack,
                onClick = { onIntent(TodoContract.Intent.SwapNowNext) },
                modifier = Modifier.align(Alignment.TopStart),
            )
        }
        NowCard(
            action = now,
            onClick = { onIntent(TodoContract.Intent.EditTodo(now.todoId)) },
            modifier = Modifier.align(Alignment.TopStart).padding(top = NowCardOffset),
        )
    }
}

/**
 * 앞 카드. 탭은 완료가 아니라 **그 행동이 속한 부모의 수정 시트**를 연다 — 완료는 아래 버튼이
 * 하는 다른 일이다. 그림자가 있어야 뒷 카드(Gray100) 위에 떠 있는 것으로 보인다.
 */
@Composable
private fun NowCard(
    action: ActionUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(CardHeight)
            .pressScaleClickable(onClick = onClick)
            .shadow(NowCardElevation, UntangleTheme.shapes.card)
            .clip(UntangleTheme.shapes.card)
            .background(colors.background.basic)
            .padding(horizontal = dimens.space5, vertical = dimens.space5)
            .testTag(NOW_CARD_TEST_TAG),
    ) {
        Text(
            text = stringResource(R.string.todo_card_now_label),
            style = UntangleTheme.typography.caption1,
            color = colors.primary.normal,
        )
        // 목표 줄은 행동이 부모 자신이면 비운다 — 자기 제목을 두 번 적지 않는다.
        action.goal?.let { goal ->
            Text(
                text = goal,
                style = UntangleTheme.typography.caption1,
                color = colors.label.neutral,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = dimens.space3),
            )
        }
        Text(
            text = action.title,
            style = UntangleTheme.typography.title2,
            color = colors.label.strong,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = dimens.space1),
        )
        action.remindAt?.let { at ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dimens.space2),
                modifier = Modifier.padding(top = dimens.space4),
            ) {
                Icon(
                    imageVector = UntangleIcons.Alarm,
                    contentDescription = null,
                    tint = colors.label.neutral,
                    modifier = Modifier.size(AlarmIconSize),
                )
                Text(
                    text = at.atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern(stringResource(R.string.todo_card_alarm_pattern), Locale.KOREAN)),
                    style = UntangleTheme.typography.body3,
                    color = colors.label.neutral,
                )
            }
        }
    }
}

/**
 * 뒷 카드. 라벨은 다음의 출처로 갈린다 — 뒤로 보낸 카드가 '다음'으로 보이면 사용자가 방금 한
 * 일이 화면에 남지 않는다. 줄 순서는 앞 카드와 같다(라벨 → 목표 줄 → 제목, 사용자 결정 — Figma 는
 * 제목 → 목표 줄) — 두 카드가 같은 자리에 같은 것을 두어야 교환해도 눈이 새로 읽지 않는다. 제목은
 * 앞 카드보다 한 단계 옅어야 지금이 아니라는 것이 읽힌다.
 */
@Composable
private fun NextCard(
    action: ActionUiState,
    isSentBack: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(CardHeight)
            .pressScaleClickable(onClick = onClick)
            .clip(UntangleTheme.shapes.card)
            // 페이지 배경이 Gray50 이라 뒷 카드는 한 단계 진한 Gray100 이어야 카드로 보인다.
            .background(colors.background.darkgray)
            .padding(horizontal = dimens.space5, vertical = dimens.space5)
            .testTag(NEXT_CARD_TEST_TAG),
    ) {
        Text(
            text = stringResource(
                if (isSentBack) R.string.todo_card_sent_back_label else R.string.todo_card_next_label,
            ),
            style = UntangleTheme.typography.caption1,
            color = colors.label.neutral,
        )
        action.goal?.let { goal ->
            Text(
                text = goal,
                style = UntangleTheme.typography.caption1,
                color = colors.label.neutral,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = dimens.space3),
            )
        }
        // 보이는 띠가 104dp 라 제목은 한 줄이다 — 두 줄이면 앞 카드 아래로 잘린다.
        Text(
            text = action.title,
            style = UntangleTheme.typography.title2,
            color = colors.label.normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = dimens.space1),
        )
    }
}
