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
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.theme.UntangleTheme

// 디자인 정본(Figma `[Page] Revisit` 418:22159) 실측값 중 디자인 시스템 슬롯이 없는 것들.
/** 카드 좌우 패딩 — 정본 18dp(상하 16 = `dimens.space4`와 달리 4dp 그리드 밖). */
private val SuggestHorizontalPadding = 18.dp

/** 제목 ↔ 본문 간격 — 정본 6dp. */
private val SuggestTitleGap = 6.dp

/** 마스코트 한 변 — 정본 `418:16820` 68dp(= [TangleFace] 원저작 그리드). */
private val MascotSize = 68.dp

// 정본 `418:16820`의 마스코트는 radius 18 **스쿼클**이지만 여기서는 **원형 클립**을 쓴다.
// 공유 아톰 [TangleFace]는 자기 실루엣을 그리지 않는다 — 박스 **밖**(5, -9.5)을 중심으로 반지름
// 100인 큰 사선 워시를 사각 전체에 칠하고, **모양은 호출부 클립이 만든다**(아톰 KDoc 명시).
// 반면 정본 마스코트는 박스 **중심**에서 반지름 34로 퍼지는 대칭 글로우다. 그래서 우리 아톰을
// 스쿼클로 자르면 정본 같은 발광체가 아니라 좌상단이 진한 **사선 그라디언트 사각**이 되고,
// 카드 배경(`background.lightViolet`)과 만나는 우하단에 눈에 띄는 하드 엣지가 남는다(실기기 확인).
// 중심 대칭 글로우 변형은 core:designsystem 변경이라 이번 스코프 밖 → 앱 전역 관례인 원형 클립을
// 따르고, 스쿼클 실루엣 편차는 디자이너 확인 항목으로 등재한다.

/**
 * 제안 카드 보더 `#E0D8FF` — 대응하는 시맨틱 슬롯이 없다(Violet100 `#EAE4FF`와 Violet200 `#D5C9FF`
 * 사이 값). 이 카드 한 곳에서만 쓰는 1회성 미세 조정이라 팔레트/슬롯을 늘리지 않고 리터럴로 둔다
 * (compose-component §3 예외). 다른 화면에 두 번째 소비자가 생기면 디자이너 확인 후 슬롯으로 승격.
 */
private val SuggestBorderColor = Color(0xFFE0D8FF)

/**
 * "탱글이의 제안" 카드 (#141, 디자인 정본 `418:22159`) — 연보라 면 + 얕은 보더 위에 제안 문구와
 * 마스코트를 나란히 놓는다. 문구 조립은 `RevisitContract.State.suggestion`이 하고 여기는 받아 그린다.
 *
 * [TangleFace]는 정사각을 가득 채우므로 원형 클립은 **호출부 책임**이다(`TodoScreen` FAB·
 * `StatusMascot`·로그인 히어로와 같은 관례).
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
                text = "탱글이의 제안",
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
            // 정본 `418:16822`/`418:16823`의 눈은 (15,20)·(30,20) = **Eye=Up**이다.
            // Down 변형은 눈이 (30,35)·(45,35)로 우하단에 붙어 정본과 다른 인상이 된다.
            eyesUp = true,
            size = MascotSize,
            modifier = Modifier.clip(CircleShape),
        )
    }
}
