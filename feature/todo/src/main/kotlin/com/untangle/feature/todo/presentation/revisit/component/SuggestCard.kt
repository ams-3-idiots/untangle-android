package com.untangle.feature.todo.presentation.revisit.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.R

// 디자인 정본(Figma `[Page] Revisit` 418:22159) 실측값 중 디자인 시스템 슬롯이 없는 것들.
private val SuggestHorizontalPadding = 18.dp

private val SuggestTitleGap = 6.dp

private val MascotSize = 68.dp

// 정본 `418:16820`의 마스코트는 radius 18 **스쿼클**이지만 여기서는 **원형 클립**을 쓴다. [TangleFace]는
// 사각 전체에 좌상단 기점의 사선 워시를 칠하고 모양은 호출부 클립이 만드는데, 스쿼클로 자르면 정본의
// 중심 대칭 글로우가 아니라 우하단에 하드 엣지가 남는 사선 그라디언트 사각이 된다(실기기 확인). 중심
// 글로우 변형은 core:designsystem 변경이라 앱 전역 관례인 원형 클립을 따르고, 편차는 디자이너 확인 항목.

/**
 * 제안 카드 보더 `#E0D8FF` — 대응 시맨틱 슬롯이 없다(Violet100과 Violet200 사이 값). 이 한 곳의
 * 1회성 미세 조정이라 리터럴로 둔다(compose-component §3 예외) — 2번째 소비자가 생기면 슬롯 승격.
 */
private val SuggestBorderColor = Color(0xFFE0D8FF)

/**
 * "탱글이의 제안" 카드(디자인 정본 `418:22159`) — 문구 조립은 `RevisitContract.State.suggestion`이
 * 하고 여기는 받아 그린다. [TangleFace]는 정사각을 가득 채우므로 원형 클립은 **호출부 책임**이다.
 */
@Composable
internal fun SuggestCard(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography
    val shape = UntangleTheme.shapes.xl

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.background.lightViolet)
            .border(dimens.hairline, SuggestBorderColor, shape)
            .padding(horizontal = SuggestHorizontalPadding, vertical = dimens.space4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dimens.space3),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(SuggestTitleGap),
        ) {
            Text(
                text = stringResource(R.string.todo_revisit_suggest_card_title),
                style = typography.subtitle2,
                color = colors.primary.dark,
            )
            Text(
                text = text,
                style = typography.body3,
                color = colors.label.normal,
            )
        }
        TangleFace(
            // 정본(`418:16822`)의 눈은 Eye=Up — Down 변형은 눈이 우하단에 붙어 다른 인상이 된다.
            eyesUp = true,
            size = MascotSize,
            modifier = Modifier.clip(CircleShape),
        )
    }
}
