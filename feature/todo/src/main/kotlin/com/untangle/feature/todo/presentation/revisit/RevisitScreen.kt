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

// 디자인 정본(Figma `[Page] Revisit` 418:22127 Content) 실측값 중 디자인 시스템 슬롯이 없는 것들.
/** Content 상단 패딩 — 정본 14dp(4dp 그리드 밖). 좌우 24 = `dimens.space6`, 하단 20 = `space5`. */
private val ContentTopPadding = 14.dp

/** 날짜 줄 ↔ 인사말 간격 — 정본 `418:22128` 6dp. */
private val GreetingGap = 6.dp

/**
 * Stateless Revisit(하루 리셋 회고) 화면 (#141, 디자인 정본 Figma `[Page] Revisit` 418:22125).
 *
 * 오직 [state]로만 그리고 모든 입력을 [onIntent]로 호이스트한다. 위에서부터 인사(날짜 줄 + 이름) →
 * "어제의 기록" 카드 → "탱글이의 제안" 카드 → CTA 순이며, 출구는 CTA 하나뿐이다(뒤로가기·스킵 없음).
 *
 * 배경(`background.gray`)은 이 화면이 아니라 덮개를 소유한 [com.untangle.feature.todo.RevisitHost]가
 * 칠한다 — 판정 중(Deciding)에도 같은 면이 깔려 있어야 홈이 비쳤다 사라지지 않는다.
 *
 * 항목이 3개로 제한돼 보통은 한 화면에 들어오지만, 작은 화면·큰 글꼴 대비로 세로 스크롤을 연다.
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

    // "7월 21일 · 오늘" — 하루 경계가 자정이 아니라 새벽 4시라 `LocalDate.now()`가 아닌
    // logicalToday()를 쓴다(02:00에 열면 아직 어제). 컴포지션당 1회면 충분하다.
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
                // 이름이 있으면 두 줄("다시 만나서 반가워요," / "{이름}님") — 줄바꿈은 파생값이 쥔다.
                text = state.greeting,
                style = typography.title1,
                color = colors.label.strong,
            )
        }

        MemoryCard(state = state)

        SuggestCard(text = state.suggestion)

        // 정본 CTA는 r15 사각 + `primary.strong`이지만 공용 아톰 [UntangleButton]의 Solid/Primary는
        // pill + `primary.normal` 고정이다(디자인 시스템은 #97에서 사각 버튼 승격을 보류했다). 새
        // 로컬 버튼을 만들거나 core:designsystem을 고치는 대신 아톰을 그대로 쓰고 편차를 보고한다.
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
