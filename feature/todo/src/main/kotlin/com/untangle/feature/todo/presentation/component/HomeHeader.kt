package com.untangle.feature.todo.presentation.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.presentation.TodoContract
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// "One-off micro adjustments" measured off the design mock (claude.ai/design
// `Tangle Prototype.dc.html`, "4. 오늘 할 일 (홈)"). None maps onto a UntangleDimens slot.
/**
 * 진행률 칸 높이 — 목업 실측 6dp. `dimens.progressTrack`(8)은 카드 진행률 바 제거로 홈에 소비처가
 * 남지 않아, 홈 전용 실측값을 여기 두고 토큰은 건드리지 않는다.
 */
private val SegmentHeight = 6.dp

/** 진행률 칸 사이 간격 — 목업 실측 5px(4dp grid 밖이라 리터럴). */
private val SegmentGap = 5.dp

/** 진행률 칸 채움 전환 시간 (#147) — 카드가 하단으로 내려앉는 스프링과 대략 같은 체감 길이. */
private const val SegmentFillDurationMillis = 320

/** 헤더 액션 버튼 한 변(#99 Btn/Icon 44) + 글리프 24 — 디자인 시스템 슬롯 없음. */
private val HeaderButtonSize = 44.dp
private val HeaderButtonIconSize = 24.dp

/** 햄버거 드롭다운 항목의 leading 글리프 크기. */
private val MenuIconSize = 20.dp

/**
 * Home header (#133, design mock "4. 오늘 할 일 (홈)"): three stacked lines —
 * 타이틀 "오늘 할 일" → 날짜 줄 "M월 d일 · 오늘 꼭 끝낼 N가지" → [TodayProgressSegments] 진행률 칸.
 * 앞의 두 줄만 액션 버튼과 같은 Row에 들어가고, **진행률 칸은 그 Row 밖**에서 gutter↔gutter 전폭을
 * 차지한다(버튼 폭만큼 짧게 잘리던 것을 사용자 피드백으로 분리) —
 * plus the two 44×44 rounded-square action buttons kept from #99 (사용자 결정 D3: the mock frame has
 * no buttons, but dropping them would remove the only entry points to 추가/보관함/설정): a lavender
 * [+] (manual-add sheet) and a low-contrast [≡] hamburger whose dropdown offers {보관함, 설정}.
 *
 * The summary line the mock also shows ("N개 완료 · M개 남음") is intentionally NOT implemented
 * (사용자 결정 D5) — the header ends at the progress segments.
 */
@Composable
internal fun HomeHeader(
    state: TodoContract.State,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens

    // "7월 20일" — java.time is native from API 26 and minSdk is 28, so no desugaring is needed.
    // Remembered because the home screen recomposes on every Room emission.
    val today = remember {
        LocalDate.now().format(DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = dimens.gutter, end = dimens.gutter, top = dimens.space5, bottom = dimens.space3),
    ) {
        // 상단 줄: 텍스트 2단 + 액션 버튼. 진행률 칸은 이 Row **밖**에 두어 버튼 폭에 눌리지 않고
        // gutter↔gutter 전폭을 쓴다(사용자 피드백).
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(dimens.space3),
            verticalAlignment = Alignment.Top,
        ) {
            // Weighted title column so the date line can grow downwards without shifting the
            // action buttons (which stay top-aligned).
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "오늘 할 일",
                    style = UntangleTheme.typography.title1,
                    color = colors.label.strong,
                )

                // 타이틀↔날짜줄 4dp (목업 3px 근사).
                Text(
                    text = if (state.totalCount > 0) "$today · 오늘 꼭 끝낼 ${state.totalCount}가지" else today,
                    style = UntangleTheme.typography.body3,
                    color = colors.label.neutral,
                    modifier = Modifier.padding(top = dimens.space1),
                )
            }

            // [+] — lavender rounded-square (Figma Btn 174:5371): background.lightViolet + primary glyph.
            HeaderActionButton(
                icon = UntangleIcons.Plus,
                contentDescription = "할 일 추가",
                background = colors.background.lightViolet,
                contentColor = colors.primary.normal,
                onClick = { onIntent(TodoContract.Intent.OpenAddSheet) },
            )

            // [≡] — borderless white rounded-square (Figma Btn 174:5372): background.basic + a
            // low-contrast assistive glyph, anchoring the {보관함, 설정} dropdown.
            Box {
                HeaderActionButton(
                    icon = UntangleIcons.Menu,
                    contentDescription = "메뉴",
                    background = colors.background.basic,
                    contentColor = colors.label.assistive,
                    onClick = { onIntent(TodoContract.Intent.OpenMenu) },
                )
                HamburgerMenu(expanded = state.isMenuOpen, onIntent = onIntent)
            }
        }

        // 날짜줄↔진행률 칸 12dp (목업 14px 근사). 할 일이 하나도 없으면 칸 자체를 그리지 않는다.
        if (state.totalCount > 0) {
            TodayProgressSegments(
                total = state.totalCount,
                completed = state.completedCount,
                modifier = Modifier.padding(top = dimens.space3),
            )
        }
    }
}

/**
 * 오늘 진행률 칸 (#133 D6): **할 일 1개당 칸 1개**(상한 없음), each an equal-weight 6dp pill —
 * filled `primary.normal` when done, `label.disable` otherwise.
 *
 * The mock paints "칸 i = 할 일 i의 완료 여부", but the flat home list orders active tasks first and
 * completed ones last, so filling the *leading* segments would read backwards against the list.
 * We therefore fill from the **end** (`index >= total - completed`), keeping 칸 순서 = 리스트 순서.
 *
 * #147: the fill **transitions** instead of swapping instantly, so a completion visibly advances the
 * bar. The card's deferred commit means this fires as the card starts sliding down — the two reads
 * as one motion.
 */
@Composable
private fun TodayProgressSegments(
    total: Int,
    completed: Int,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(SegmentGap),
    ) {
        repeat(total) { index ->
            val fill by animateColorAsState(
                targetValue = if (index >= total - completed) colors.primary.normal else colors.label.disable,
                animationSpec = tween(durationMillis = SegmentFillDurationMillis),
                label = "progressSegment",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(SegmentHeight)
                    .clip(UntangleTheme.shapes.pill)
                    .background(fill),
            )
        }
    }
}

/**
 * One 44×44 rounded-square (`shapes.sm` r10) header action button (#99 Btn/Icon). The [background]
 * fill, glyph [contentColor] and optional [borderColor] hairline are call-site driven so the same
 * shape renders both the lavender [+] and the white bordered [≡]. Not the shared
 * [com.untangle.core.designsystem.component.UntangleIconButton] Box variant because that is fixed
 * white — the [+] needs the lavender fill from the design.
 */
@Composable
private fun HeaderActionButton(
    icon: ImageVector,
    contentDescription: String,
    background: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
) {
    val shape = UntangleTheme.shapes.sm
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(HeaderButtonSize)
            .pressScaleClickable(onClick = onClick)
            .clip(shape)
            .background(background)
            .then(
                if (borderColor != null) {
                    Modifier.border(UntangleTheme.dimens.hairline, borderColor, shape)
                } else {
                    Modifier
                },
            ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(HeaderButtonIconSize),
        )
    }
}

/** The header hamburger dropdown (#99): 보관함 → the archive page, 설정 → the settings page (SettingsRoute, #91). */
@Composable
internal fun HamburgerMenu(
    expanded: Boolean,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = { onIntent(TodoContract.Intent.CloseMenu) },
        shape = UntangleTheme.shapes.card,
        containerColor = colors.background.basic,
        tonalElevation = 0.dp,
    ) {
        DropdownMenuItem(
            text = { Text("보관함", style = typography.body1, color = colors.label.strong) },
            leadingIcon = {
                Icon(
                    imageVector = UntangleIcons.Box,
                    contentDescription = null,
                    tint = colors.label.normal,
                    modifier = Modifier.size(MenuIconSize),
                )
            },
            onClick = { onIntent(TodoContract.Intent.OpenArchive) },
        )
        DropdownMenuItem(
            text = { Text("설정", style = typography.body1, color = colors.label.strong) },
            leadingIcon = {
                Icon(
                    imageVector = UntangleIcons.Setting,
                    contentDescription = null,
                    tint = colors.label.normal,
                    modifier = Modifier.size(MenuIconSize),
                )
            },
            onClick = { onIntent(TodoContract.Intent.OpenSettings) },
        )
    }
}
