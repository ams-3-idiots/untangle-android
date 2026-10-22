package com.untangle.feature.plan.presentation.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleHeaderActionButton
import com.untangle.core.designsystem.component.UntangleHeaderActionIcon
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.plan.R
import com.untangle.feature.plan.domain.model.PlanViewMode
import java.time.LocalDate

// UntangleHeaderActionButton의 한 변과 같아야 한다 — 연월 줄의 최소 높이와 메뉴 오프셋 계산에 쓴다.
private val ActionButtonSize = 44.dp
private val MenuWidth = 240.dp
private const val ICON_SWAP_MS = 200
private const val ICON_SWAP_DEGREES = 90f

@Composable
internal fun PlanHeader(
    selectedDay: LocalDate,
    viewMode: PlanViewMode?,
    onYearMonthClick: () -> Unit,
    onChangeViewMode: (PlanViewMode) -> Unit,
    onNavigateToNotice: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onOpenAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val goTodayLabel = stringResource(R.string.plan_header_cd_go_today)
    var menuExpanded by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.plan_header_year_month, selectedDay.year, selectedDay.monthValue),
            style = UntangleTheme.typography.title1,
            color = colors.label.strong,
            modifier = Modifier
                .padding(start = dimens.space6, top = dimens.space2)
                .pressScaleClickable(onClick = onYearMonthClick)
                // 연월 글자는 그대로 읽히고 동작 안내만 얹는다. pressScaleClickable은 클릭 라벨을 받지 않는다.
                .semantics { onClick(label = goTodayLabel, action = null) }
                .heightIn(min = ActionButtonSize)
                .wrapContentHeight(Alignment.CenterVertically),
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(dimens.space2),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = dimens.space2, end = dimens.space5),
        ) {
            ViewModeButton(viewMode = viewMode, onChangeViewMode = onChangeViewMode)
            // 드롭다운은 이 Box를 앵커로 삼으므로 트리거 버튼과 같은 Box 안에 둔다.
            Box {
                UntangleHeaderActionButton(
                    icon = UntangleIcons.MeatballHorizontal,
                    contentDescription = stringResource(R.string.plan_header_cd_menu),
                    onClick = { menuExpanded = true },
                )
                HeaderMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    onNoticeClick = {
                        menuExpanded = false
                        onNavigateToNotice()
                    },
                    onSettingsClick = {
                        menuExpanded = false
                        onNavigateToSettings()
                    },
                )
            }
            UntangleHeaderActionButton(
                icon = UntangleIcons.Plus,
                contentDescription = stringResource(R.string.plan_header_cd_add),
                onClick = onOpenAdd,
            )
        }
    }
}

// 아이콘은 누르면 열릴 보기를 가리킨다. 읽기 전(null)에는 원만 그려 버튼 자리가 밀리지 않고, 읽은 첫 아이콘은 돌지 않는다.
// 읽기 전 원은 TalkBack에 이름 없는 버튼으로 잡히지 않게 시맨틱을 지운다.
@Composable
private fun ViewModeButton(viewMode: PlanViewMode?, onChangeViewMode: (PlanViewMode) -> Unit) {
    val next = viewMode?.let { if (it == PlanViewMode.CALENDAR) PlanViewMode.LIST else PlanViewMode.CALENDAR }
    UntangleHeaderActionButton(
        modifier = if (next == null) Modifier.clearAndSetSemantics {} else Modifier,
        contentDescription = when (next) {
            PlanViewMode.LIST -> stringResource(R.string.plan_header_cd_show_list)
            PlanViewMode.CALENDAR -> stringResource(R.string.plan_header_cd_show_calendar)
            null -> ""
        },
        onClick = { next?.let(onChangeViewMode) },
    ) {
        if (next == null) return@UntangleHeaderActionButton
        AnimatedContent(
            targetState = next,
            transitionSpec = { fadeIn(tween(ICON_SWAP_MS)) togetherWith fadeOut(tween(ICON_SWAP_MS)) },
            label = "planViewModeIcon",
        ) { shown ->
            val rotation by transition.animateFloat(
                transitionSpec = { tween(ICON_SWAP_MS) },
                label = "planViewModeIconRotation",
            ) { phase ->
                when (phase) {
                    EnterExitState.PreEnter -> -ICON_SWAP_DEGREES
                    EnterExitState.Visible -> 0f
                    EnterExitState.PostExit -> ICON_SWAP_DEGREES
                }
            }
            UntangleHeaderActionIcon(
                icon = if (shown == PlanViewMode.LIST) UntangleIcons.Menu else UntangleIcons.Calendar,
                modifier = Modifier.graphicsLayer { rotationZ = rotation },
            )
        }
    }
}

@Composable
private fun HeaderMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    onNoticeClick: () -> Unit,
    onSettingsClick: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val defaultItemPadding = MenuDefaults.DropdownMenuItemContentPadding
    val itemPadding = PaddingValues(
        start = dimens.space3,
        top = defaultItemPadding.calculateTopPadding(),
        end = dimens.space3,
        bottom = defaultItemPadding.calculateBottomPadding(),
    )

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = Modifier.width(MenuWidth),
        // 앵커는 ⋯ 버튼이지만 메뉴는 오른쪽 끝을 + 버튼에, 위쪽 끝을 두 버튼 상단에 맞춘다.
        offset = DpOffset(
            x = -(MenuWidth - ActionButtonSize * 2 - dimens.space2),
            y = -ActionButtonSize,
        ),
        shape = UntangleTheme.shapes.card,
        containerColor = colors.background.basic,
        tonalElevation = 0.dp,
    ) {
        HeaderMenuItem(
            label = stringResource(R.string.plan_header_menu_notice),
            icon = UntangleIcons.Megaphone,
            contentPadding = itemPadding,
            onClick = onNoticeClick,
        )
        HeaderMenuItem(
            label = stringResource(R.string.plan_header_menu_settings),
            icon = UntangleIcons.Setting,
            contentPadding = itemPadding,
            onClick = onSettingsClick,
        )
    }
}

@Composable
private fun HeaderMenuItem(
    label: String,
    icon: ImageVector,
    contentPadding: PaddingValues,
    onClick: () -> Unit,
) {
    val colors = UntangleTheme.colors
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                style = UntangleTheme.typography.body1,
                color = colors.label.strong,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.label.normal,
                modifier = Modifier.size(UntangleIconSize.medium),
            )
        },
        contentPadding = contentPadding,
        onClick = onClick,
    )
}

@Preview(showBackground = true, widthDp = 402)
@Composable
private fun PlanHeaderPreview() {
    UntangleTheme {
        PlanHeader(
            selectedDay = LocalDate.of(2026, 10, 1),
            viewMode = PlanViewMode.CALENDAR,
            onYearMonthClick = {},
            onChangeViewMode = {},
            onNavigateToNotice = {},
            onNavigateToSettings = {},
            onOpenAdd = {},
        )
    }
}
