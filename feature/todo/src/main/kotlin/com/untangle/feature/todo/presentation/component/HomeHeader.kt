package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.untangle.core.common.time.logicalToday
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.R
import com.untangle.feature.todo.domain.model.HomeViewMode
import com.untangle.feature.todo.presentation.contract.TodoContract
import com.untangle.feature.todo.presentation.contract.ViewChangeSource
import com.untangle.feature.todo.presentation.contract.state.TodoHomeUiState
import java.time.format.DateTimeFormatter
import java.util.Locale

// 목업 실측의 1회성 미세 치수 — UntangleDimens 슬롯에 대응하지 않는다.
/** 헤더 액션 버튼 한 변(Btn/Icon 44) + 글리프 24. */
private val HeaderButtonSize = 44.dp
private val HeaderButtonIconSize = 24.dp

/** 헤더 메뉴 드롭다운의 폭과 leading 글리프 크기. */
private val MenuWidth = 200.dp
private val MenuIconSize = 20.dp

/**
 * 뷰 토글. 칸 38×38 + 안쪽 여백 3 = 트랙 높이 44 — 옆 액션 버튼(44)과 같은 높이·같은 윗선에 놓는다
 * (사용자 결정 — Figma 의 Toggle/View 는 74×36). 글리프 20.
 */
private val ViewToggleSlotSize = 38.dp
private val ViewTogglePadding = 3.dp
private val ViewToggleIconSize = 20.dp
private val ViewToggleSelectedElevation = 1.dp

/**
 * 홈 헤더 3단: 타이틀 → 날짜 줄 → [TodayProgressSegments]. 앞 두 줄만 액션 버튼과 같은 Row에 있고
 * **진행률 칸은 Row 밖** gutter↔gutter 전폭(버튼 폭만큼 잘리지 않게). 목업 프레임에 없는 메뉴(⋯)·
 * 추가([+]) 버튼은 유지(사용자 결정 — 제거하면 추가/보관함/설정의 유일한 진입점이 사라진다).
 * 목업의 요약 줄("N개 완료 · M개 남음")은 미구현(사용자 결정).
 */
@Composable
internal fun HomeHeader(
    state: TodoContract.State,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens

    // `remember`의 람다는 비-Composable이라 패턴은 밖에서 읽어 캡처하고 키에 넣는다.
    val datePattern = stringResource(R.string.todo_date_pattern_month_day)
    // 리스트가 새벽 4시 경계로 필터되므로 헤더도 logicalToday()를 쓴다 — LocalDate.now()면
    // 00:00~04:00에 날짜 줄과 목록 기준일이 하루 어긋난다. remember: 매 Room 방출마다 재계산 방지.
    val today = remember(datePattern) {
        logicalToday().format(DateTimeFormatter.ofPattern(datePattern, Locale.KOREAN))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = dimens.gutter, end = dimens.gutter, top = dimens.space5, bottom = dimens.space3),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(dimens.space3),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.todo_home_title),
                    style = UntangleTheme.typography.title1,
                    color = colors.label.strong,
                )

                // 타이틀↔날짜줄 4dp (목업 3px 근사).
                Text(
                    text = today,
                    style = UntangleTheme.typography.body3,
                    color = colors.label.neutral,
                    modifier = Modifier.padding(top = dimens.space1),
                )
            }

            // 토글은 타이틀 Row 안, 액션 버튼 왼쪽이다(Figma 01). 별도 줄에 두면 진행 바가 밀린다.
            // 버튼과 같은 44 높이라 Row 의 Top 정렬을 그대로 따라 윗선이 맞는다.
            if (state.home is TodoHomeUiState.Success) {
                ViewModeToggle(
                    mode = state.cardState.viewMode,
                    onIntent = onIntent,
                )
            }

            // 드롭다운은 이 Box를 앵커로 삼는다 — 트리거 버튼과 같은 Box 안에 있어야 버튼 아래로 붙는다.
            Box {
                HeaderActionButton(
                    icon = UntangleIcons.MeatballHorizontal,
                    contentDescription = stringResource(R.string.todo_home_cd_menu),
                    background = colors.background.basic,
                    contentColor = colors.label.assistive,
                    onClick = { onIntent(TodoContract.Intent.OpenMenu) },
                )
                HeaderMenu(expanded = state.isMenuVisible, onIntent = onIntent)
            }

            HeaderActionButton(
                icon = UntangleIcons.Plus,
                contentDescription = stringResource(R.string.todo_home_cd_add),
                background = colors.background.lightViolet,
                contentColor = colors.primary.normal,
                onClick = { onIntent(TodoContract.Intent.OpenAddSheet) },
            )
        }

        // 날짜줄↔진행률 칸 12dp(목업 14px 근사). 할 일 0개면 칸 자체를 그리지 않는다.
        val home = state.home
        if (home is TodoHomeUiState.Success) {
            TodayProgressSegments(
                total = home.totalCount,
                completed = home.completedCount,
                modifier = Modifier.padding(top = dimens.space3),
            )
        }
    }
}

/**
 * 목록·카드 토글. 목록 칸이 앞이다(사용자 결정 — Figma 01 은 카드가 앞이다). Figma 의
 * `Icon/List view`·`Icon/Card view` 는 각각 `Icon/Menu`·`Icon/Box` 와 같은 경로라 그 글리프를 쓴다.
 * 트랙은 페이지 배경(Gray50)보다 한 단계 진한 Gray100 이어야 트랙으로 보인다.
 */
@Composable
private fun ViewModeToggle(
    mode: HomeViewMode,
    onIntent: (TodoContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    Row(
        modifier = modifier
            .clip(UntangleTheme.shapes.pill)
            .background(colors.background.darkgray)
            .padding(ViewTogglePadding),
    ) {
        ViewModeSlot(
            icon = UntangleIcons.Menu,
            contentDescription = stringResource(R.string.todo_card_cd_view_list),
            isSelected = mode == HomeViewMode.LIST,
            onClick = { onIntent(TodoContract.Intent.SetViewMode(HomeViewMode.LIST, ViewChangeSource.TOGGLE)) },
        )
        ViewModeSlot(
            icon = UntangleIcons.Box,
            contentDescription = stringResource(R.string.todo_card_cd_view_card),
            isSelected = mode == HomeViewMode.CARD,
            onClick = { onIntent(TodoContract.Intent.SetViewMode(HomeViewMode.CARD, ViewChangeSource.TOGGLE)) },
        )
    }
}

@Composable
private fun ViewModeSlot(
    icon: ImageVector,
    contentDescription: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val colors = UntangleTheme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(ViewToggleSlotSize)
            .pressScaleClickable(onClick = onClick)
            .then(
                if (isSelected) {
                    Modifier.shadow(ViewToggleSelectedElevation, UntangleTheme.shapes.pill)
                } else {
                    Modifier
                },
            )
            .clip(UntangleTheme.shapes.pill)
            .background(if (isSelected) colors.background.basic else Color.Transparent),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (isSelected) colors.label.strong else colors.label.alternative,
            modifier = Modifier.size(ViewToggleIconSize),
        )
    }
}

/**
 * 44×44 사각 헤더 액션 버튼 — 공유 UntangleIconButton Box 변형을 쓰지 않는 이유: 그쪽은 흰 배경
 * 고정인데 [+]는 라벤더 채움이 필요하다. 배경·글리프색·보더는 호출부 주도.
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

@Composable
internal fun HeaderMenu(
    expanded: Boolean,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography

    val dimens = UntangleTheme.dimens
    // 좌우 여백만 디자인 값으로 좁힌다 — 항목 높이는 DropdownMenuItem의 minHeight가 잡는다.
    val defaultItemPadding = MenuDefaults.DropdownMenuItemContentPadding
    val itemPadding = PaddingValues(
        start = dimens.space3,
        top = defaultItemPadding.calculateTopPadding(),
        end = dimens.space3,
        bottom = defaultItemPadding.calculateBottomPadding(),
    )

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = { onIntent(TodoContract.Intent.CloseMenu) },
        modifier = Modifier.width(MenuWidth),
        // 앵커는 [⋯] 버튼이지만 메뉴는 오른쪽 끝을 [+] 버튼에, 위쪽 끝을 두 버튼 상단에 맞춘다.
        offset = DpOffset(
            x = -(MenuWidth - HeaderButtonSize * 2 - dimens.space3),
            y = -HeaderButtonSize,
        ),
        shape = UntangleTheme.shapes.card,
        containerColor = colors.background.basic,
        tonalElevation = 0.dp,
    ) {
        DropdownMenuItem(
            text = {
                Text(
                    text = stringResource(R.string.todo_archive),
                    style = typography.body1,
                    color = colors.label.strong,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = UntangleIcons.Box,
                    contentDescription = null,
                    tint = colors.label.normal,
                    modifier = Modifier.size(MenuIconSize),
                )
            },
            contentPadding = itemPadding,
            onClick = { onIntent(TodoContract.Intent.OpenArchive) },
        )
        DropdownMenuItem(
            text = {
                Text(
                    text = stringResource(R.string.todo_menu_settings),
                    style = typography.body1,
                    color = colors.label.strong,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = UntangleIcons.Setting,
                    contentDescription = null,
                    tint = colors.label.normal,
                    modifier = Modifier.size(MenuIconSize),
                )
            },
            contentPadding = itemPadding,
            onClick = { onIntent(TodoContract.Intent.OpenSettings) },
        )
    }
}
