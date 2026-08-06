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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.common.time.logicalToday
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonSize
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.asString
import com.untangle.feature.todo.R
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord
import com.untangle.feature.todo.presentation.revisit.component.MemoryCard
import com.untangle.feature.todo.presentation.revisit.component.SuggestCard
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// 디자인 정본(Figma `[Page] Revisit` 418:22127 Content) 실측값 중 디자인 시스템 슬롯이 없는 것들.
private val ContentTopPadding = 14.dp

private val GreetingGap = 6.dp

/**
 * Stateless Revisit 화면(디자인 정본 `418:22125`) — 출구는 CTA 하나뿐(뒤로가기·스킵 없음). 배경은
 * 덮개를 소유한 [com.untangle.feature.todo.RevisitHost]가 칠한다 — 판정 중에도 같은 면이 깔려 있어야
 * 홈이 비쳤다 사라지지 않는다. 세로 스크롤은 작은 화면·큰 글꼴 대비.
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

    // `remember`의 람다는 비-Composable이라 패턴은 밖에서 읽어 캡처하고 키에 넣는다.
    val datePattern = stringResource(R.string.todo_date_pattern_month_day)
    // 하루 경계가 새벽 4시라 LocalDate.now()가 아닌 logicalToday()를 쓴다(02:00에 열면 아직 어제).
    val date = remember(datePattern) {
        logicalToday().format(DateTimeFormatter.ofPattern(datePattern, Locale.KOREAN))
    }
    val todayLabel = stringResource(R.string.todo_revisit_date_today, date)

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
                text = state.greeting.asString(),
                style = typography.title1,
                color = colors.label.strong,
            )
        }

        MemoryCard(state = state)

        SuggestCard(text = state.suggestion.asString())

        // 정본 CTA는 r15 사각 + `primary.strong`이지만 아톰 Solid/Primary는 pill + `primary.normal`
        // 고정(사각 버튼 승격 보류) — 로컬 버튼을 만들지 않고 아톰을 그대로 쓰며 편차는 디자이너 확인 항목.
        UntangleButton(
            text = stringResource(R.string.todo_revisit_cta),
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
