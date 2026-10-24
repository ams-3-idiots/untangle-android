package com.untangle.feature.plan.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.DayNumber
import com.untangle.core.ui.component.labelRes
import com.untangle.feature.plan.R
import com.untangle.feature.plan.presentation.contract.PlanContract
import com.untangle.feature.plan.presentation.util.WEEK_PAGE_COUNT
import com.untangle.feature.plan.presentation.util.mondayOfWeekPage
import com.untangle.feature.plan.presentation.util.weekPageOf
import java.time.LocalDate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull

private val DotTopInCircle = 30.5.dp
private const val DISABLED_ALPHA = 0.4f

@Composable
internal fun WeekStrip(
    state: PlanContract.State,
    onSelectDay: (LocalDate) -> Unit,
    onShowWeek: (LocalDate) -> Unit,
    userScrollEnabled: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val weekPage = weekPageOf(state.selectedDay)
    val pagerState = rememberPagerState(initialPage = weekPage) { WEEK_PAGE_COUNT }
    val currentOnShowWeek by rememberUpdatedState(onShowWeek)

    // 알림 진입·연월 누르기로 고른 날의 주가 바뀌면 페이저가 따라간다. 스와이프로 멈춘 주는 아래에서 ShowWeek로 올라가 고른 날이 이미 그 주이므로 움직이지 않는다.
    LaunchedEffect(pagerState, weekPage) {
        if (pagerState.currentPage != weekPage) pagerState.animateScrollToPage(weekPage)
    }
    // rememberPagerState가 프로세스 데스 뒤 옛 페이지를 복원하는데 ViewModel은 오늘로 다시 시작하므로, 첫 방출은 보내지 않는다.
    // 같은 페이지라도 멈출 때마다 보낸다. 따라가던 넘김을 손가락이 끊어 옛 주로 되돌아와도 고른 날이 그 주로 맞춰진다.
    LaunchedEffect(pagerState) {
        snapshotFlow { if (pagerState.isScrollInProgress) null else pagerState.settledPage }
            .filterNotNull()
            .drop(1)
            .collect { currentOnShowWeek(mondayOfWeekPage(it)) }
    }

    HorizontalPager(
        state = pagerState,
        userScrollEnabled = userScrollEnabled && enabled,
        modifier = modifier.fillMaxWidth().alpha(if (enabled) 1f else DISABLED_ALPHA),
    ) { page ->
        // 가장자리 여백은 페이지 안쪽에 둬야 옆 주가 화면 끝에서 밀려 들어온다.
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = UntangleTheme.dimens.space1)) {
            for (day in state.weekDaysOf(mondayOfWeekPage(page))) {
                WeekCell(
                    day = day,
                    onClick = { onSelectDay(day.date) },
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun WeekCell(
    day: PlanContract.WeekDay,
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val weekday = stringResource(day.date.dayOfWeek.labelRes())
    val description = stringResource(R.string.plan_week_cd_day, day.date.monthValue, day.date.dayOfMonth, weekday)
    val state = listOfNotNull(
        stringResource(R.string.plan_day_today).takeIf { day.isToday },
        stringResource(R.string.plan_week_cd_has_tasks).takeIf { day.hasDot },
    ).joinToString(", ")

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .pressScaleClickable(enabled = enabled, onClick = onClick)
            // 요일·숫자·점이 따로 읽히지 않게 칸 하나를 한 번에 읽는다.
            .clearAndSetSemantics {
                contentDescription = description
                stateDescription = state
                selected = day.isSelected
                if (!enabled) disabled()
            },
    ) {
        Text(
            text = weekday,
            style = UntangleTheme.typography.caption1,
            color = colors.label.secondary,
        )
        Spacer(modifier = Modifier.height(UntangleTheme.dimens.space1))
        DayNumber(
            day = day.date.dayOfMonth,
            selected = day.isSelected,
            isToday = day.isToday,
        ) {
            if (day.hasDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = DotTopInCircle)
                        .size(UntangleTheme.dimens.space1)
                        .background(colors.label.alternative, CircleShape),
                )
            }
        }
    }
}

private val PreviewToday: LocalDate = LocalDate.of(2026, 10, 1)

@Composable
private fun WeekStripPreviewFrame(selectedDay: LocalDate) {
    val state = PlanContract.State(
        today = PreviewToday,
        selectedDay = selectedDay,
        datesWithTasks = setOf(PreviewToday.minusDays(2), PreviewToday, PreviewToday.plusDays(2)),
    )
    UntangleTheme {
        WeekStrip(state = state, onSelectDay = {}, onShowWeek = {}, userScrollEnabled = true)
    }
}

@Preview(showBackground = true, widthDp = 402)
@Composable
private fun WeekStripTodaySelectedPreview() {
    WeekStripPreviewFrame(selectedDay = PreviewToday)
}

@Preview(showBackground = true, widthDp = 402)
@Composable
private fun WeekStripOtherDaySelectedPreview() {
    WeekStripPreviewFrame(selectedDay = PreviewToday.plusDays(2))
}
