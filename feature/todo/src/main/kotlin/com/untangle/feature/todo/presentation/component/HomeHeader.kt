package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.R
import com.untangle.feature.todo.domain.model.HomeViewMode
import com.untangle.feature.todo.presentation.contract.TodoContract
import com.untangle.feature.todo.presentation.contract.state.TodoHomeUiState

// 목업 실측의 1회성 미세 치수 — UntangleDimens 슬롯에 대응하지 않는다.
/** 헤더 영역 높이(상태 바 아래). 액션 줄·진행 칸이 이 안에 위에서부터 놓인다. */
private val HeaderHeight = 90.dp
private val HeaderActionsTop = 10.dp
private val HeaderProgressTop = 66.dp

/** 타이틀 28sp — 타이포그래피 토큰에 28 슬롯이 없어 title1 의 글자 크기만 키운다. */
private val HeaderTitleFontSize = 28.sp

/** 헤더 액션 버튼 지름(Btn/Icon 44) + 글리프 24. */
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
 * 홈 헤더(높이 [HeaderHeight]): 왼쪽 위 타이틀, 오른쪽 위 액션 줄(뷰 토글 · ⋯ · [+]), 그 아래
 * [TodayProgressSegments]를 위에서부터 놓는다. 진행률 칸은 액션 줄 밖이라 버튼 폭만큼 잘리지 않고
 * 타이틀과 같은 좌우 여백으로 전폭을 쓴다. 뷰 토글은 Figma 헤더 프레임에 없지만 유지한다(사용자 결정).
 */
@Composable
internal fun HomeHeader(
    state: TodoContract.State,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val home = state.home

    Box(modifier = Modifier.fillMaxWidth().height(HeaderHeight)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(end = dimens.gutter),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = stringResource(R.string.todo_home_title),
                style = UntangleTheme.typography.title1.copy(fontSize = HeaderTitleFontSize),
                color = colors.label.strong,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = dimens.space6, top = dimens.space3),
            )

            Row(
                modifier = Modifier.padding(top = HeaderActionsTop),
                horizontalArrangement = Arrangement.spacedBy(dimens.space2),
            ) {
                // 토글은 액션 버튼 왼쪽이다(Figma 01). 버튼과 같은 44 높이·같은 Row 라 윗선이 맞는다.
                if (home is TodoHomeUiState.Success) {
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
                        onClick = { onIntent(TodoContract.Intent.OpenMenu) },
                    )
                    HeaderMenu(expanded = state.isMenuVisible, onIntent = onIntent)
                }

                HeaderActionButton(
                    icon = UntangleIcons.Plus,
                    contentDescription = stringResource(R.string.todo_home_cd_add),
                    onClick = { onIntent(TodoContract.Intent.OpenAddSheet) },
                )
            }
        }

        // 할 일 0개면 칸 자체를 그리지 않는다.
        if (home is TodoHomeUiState.Success) {
            TodayProgressSegments(
                total = home.totalCount,
                completed = home.completedCount,
                modifier = Modifier.padding(start = dimens.space6, top = HeaderProgressTop, end = dimens.space6),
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
            onClick = { onIntent(TodoContract.Intent.SetViewMode(HomeViewMode.LIST)) },
        )
        ViewModeSlot(
            icon = UntangleIcons.Box,
            contentDescription = stringResource(R.string.todo_card_cd_view_card),
            isSelected = mode == HomeViewMode.CARD,
            onClick = { onIntent(TodoContract.Intent.SetViewMode(HomeViewMode.CARD)) },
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
 * 44 원형 흰 배경 헤더 액션 버튼 — 공유 UntangleIconButton 을 쓰지 않는 이유: 그쪽은 글리프가 버튼 크기의
 * 절반(22)이고 그림자가 없으며, Circle 의 배경은 style 이 정한다. 그림자는 Figma 의 `0 6 24 rgba(26,26,36,0.1)`
 * 을 [Modifier.shadow] 고도로 근사한 값이다.
 */
@Composable
private fun HeaderActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val colors = UntangleTheme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(HeaderButtonSize)
            .pressScaleClickable(onClick = onClick)
            .shadow(
                elevation = UntangleTheme.dimens.popElevation,
                shape = CircleShape,
                ambientColor = colors.label.strong,
                spotColor = colors.label.strong,
            )
            .background(colors.background.basic, CircleShape),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = colors.label.strong,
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
            x = -(MenuWidth - HeaderButtonSize * 2 - dimens.space2),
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
