package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

// "One-off micro adjustments" measured off the designs; neither maps onto a UntangleDimens slot.
/**
 * 진행률 칸 높이 — 실측 6dp (홈 목업 `Tangle Prototype.dc.html` "4. 오늘 할 일 (홈)" ·
 * Revisit `418:22139` 둘 다 6). `dimens.progressTrack`(8)은 카드 진행률 바 전용이라 쓰지 않는다.
 */
private val SegmentHeight = 6.dp

/** 진행률 칸 사이 간격 — 실측 5px(4dp grid 밖이라 리터럴). 두 화면 동일. */
private val SegmentGap = 5.dp

/**
 * 하루 진행률 칸 (#133 홈 헤더 · #141 Revisit MemoryCard 공용): **할 일 1개당 칸 1개**(상한 없음),
 * 각각 등폭(`weight(1f)`)의 6dp pill — 완료분은 [fillColor], 나머지는 `label.disable`.
 *
 * 두 화면이 같은 그림을 다른 방향으로 읽기 때문에 채움 방향이 파라미터다:
 * - **홈**([fillFromEnd] = true, 기본): flat 홈 리스트는 활성 카드를 먼저, 완료 카드를 뒤에 쌓으므로
 *   앞 칸부터 채우면 리스트와 순서가 거꾸로 읽힌다 → **뒤에서부터** 채워 칸 순서 = 리스트 순서.
 * - **Revisit**([fillFromEnd] = false): 지난 하루를 돌아보는 요약이라 리스트 순서 대응이 없고,
 *   디자인 정본(`418:22139` s0·s1 채움 / s2 빈)이 **앞에서부터** 채운다.
 *
 * @param total 칸 개수 = 그 날의 할 일 수.
 * @param completed 채워진 칸 수(완료한 할 일 수).
 * @param fillColor 채워진 칸 색 — 홈은 `primary.normal`(기본), Revisit 정본은 `primary.strong`.
 * @param fillFromEnd 채움 방향(위 참조).
 */
@Composable
internal fun TodayProgressSegments(
    total: Int,
    completed: Int,
    modifier: Modifier = Modifier,
    fillColor: Color = UntangleTheme.colors.primary.normal,
    fillFromEnd: Boolean = true,
) {
    val colors = UntangleTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(SegmentGap),
    ) {
        repeat(total) { index ->
            val filled = if (fillFromEnd) index >= total - completed else index < completed
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(SegmentHeight)
                    .clip(UntangleTheme.shapes.pill)
                    .background(if (filled) fillColor else colors.label.disable),
            )
        }
    }
}
