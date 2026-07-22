package com.untangle.feature.todo.presentation.revisit.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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

/**
 * 마스코트 모서리 — 정본 `418:16820`은 원이 아니라 **radius 18 스쿼클**이다. 앱의 다른 마스코트
 * 소비처(FAB·빈 상태·로그인 히어로)가 전부 원형 클립이라 여기도 원일 거라 넘겨짚기 쉽지만,
 * 이 카드에서는 정본이 명시적으로 둥근 사각을 그린다. 18은 `shapes` 스케일(xs5·sm10·lg15·xl20)
 * 어디에도 없어 이 화면 전용 실측값으로 둔다.
 */
private val MascotCornerRadius = 18.dp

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
 * [TangleFace]는 정사각을 가득 채우므로 모서리 클립은 **호출부 책임**이다(`TodoScreen` FAB·
 * `StatusMascot` 선례). 다만 그 선례들과 달리 여기는 원이 아니라 [MascotCornerRadius] 스쿼클이다.
 * eyesUp = false — 옆의 문장을 내려다보는 시선.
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
            eyesUp = false,
            size = MascotSize,
            modifier = Modifier.clip(RoundedCornerShape(MascotCornerRadius)),
        )
    }
}
