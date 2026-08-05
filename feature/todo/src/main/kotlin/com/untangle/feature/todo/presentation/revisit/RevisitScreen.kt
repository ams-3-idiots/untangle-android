package com.untangle.feature.todo.presentation.revisit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.common.time.logicalToday
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonSize
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord
import com.untangle.feature.todo.presentation.revisit.component.MemoryCard
import com.untangle.feature.todo.presentation.revisit.component.SuggestCard
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ContentTopPadding = 14.dp

private val GreetingGap = 6.dp

/**
 * 배경은 덮개를 소유한 [com.untangle.feature.todo.RevisitHost]가 칠한다 — 판정 중에도 같은 면이
 * 깔려 있어야 홈이 비쳤다 사라지지 않는다.
 */
@Composable
internal fun RevisitScreen(
    state: RevisitContract.State,
    onIntent: (RevisitContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography

    // 하루 경계가 새벽 4시라 LocalDate.now()가 아니다 — 02:00에 열면 아직 어제다.
    val todayLabel = remember {
        val date = logicalToday().format(DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN))
        "$date · 오늘"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(
                start = dimens.space6,
                end = dimens.space6,
                top = ContentTopPadding,
                bottom = dimens.space5,
            ),
        verticalArrangement = Arrangement.spacedBy(dimens.space5),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(GreetingGap),
        ) {
            Text(
                text = todayLabel,
                style = typography.body3,
                color = colors.label.neutral,
            )
            Text(
                text = state.greeting,
                style = typography.title1,
                color = colors.label.strong,
            )
        }

        MemoryCard(state = state)

        SuggestCard(text = state.suggestion)

        // 정본 CTA는 r15 사각 + `primary.strong`이지만 아톰이 pill + `primary.normal` 고정이라
        // 편차를 안고 아톰을 그대로 쓴다(디자이너 확인 항목).
        UntangleButton(
            text = "오늘 할 일 정하기",
            onClick = { onIntent(RevisitContract.Intent.StartToday) },
            modifier = Modifier.fillMaxWidth(),
            size = UntangleButtonSize.Large,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF9F9FB, heightDp = 720)
@Composable
private fun RevisitScreenPreview() {
    UntangleTheme {
        Column(modifier = Modifier.background(UntangleTheme.colors.background.gray)) {
            RevisitScreen(
                state = RevisitContract.State(
                    phase = RevisitContract.State.Phase.Show,
                    userName = "지우",
                    record = RevisitRecord(
                        day = LocalDate.of(2026, 7, 21),
                        entries = listOf(
                            RevisitRecord.Entry("1", "발표 자료 만들기", isDone = true),
                            RevisitRecord.Entry("2", "팀플 자료 정리하기", isDone = true),
                            RevisitRecord.Entry("3", "엄마 생신 선물 고르기", isDone = false),
                        ),
                    ),
                ),
                onIntent = {},
            )
        }
    }
}
