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

private val SuggestHorizontalPadding = 18.dp

private val SuggestTitleGap = 6.dp

private val MascotSize = 68.dp

/**
 * 대응 시맨틱 슬롯이 없는 값이라(Violet100과 Violet200 사이) 리터럴로 둔다 — raw Color 금지 규칙의
 * 문서화된 예외이며, 2번째 소비자가 생기면 슬롯으로 승격한다.
 */
private val SuggestBorderColor = Color(0xFFE0D8FF)

/**
 * 정본 마스코트는 스쿼클이지만 여기서는 **원형 클립**을 쓴다 — [TangleFace]는 사각 전체에 좌상단
 * 기점의 사선 워시를 칠하고 모양은 호출부 클립이 만들어서, 스쿼클로 자르면 우하단에 하드 엣지가
 * 남는 사각이 된다(실기기 확인). 편차는 디자이너 확인 항목.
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
            eyesUp = true,
            size = MascotSize,
            modifier = Modifier.clip(CircleShape),
        )
    }
}
