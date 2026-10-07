package com.untangle.feature.plan.presentation.component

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.untangle.core.designsystem.component.UntangleHeaderActionButton
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.plan.R
import java.time.LocalDate

private val ActionButtonTop = 10.dp

// UntangleHeaderActionButton의 한 변과 같아야 한다 — 메뉴 오프셋 계산에 쓴다.
private val ActionButtonSize = 44.dp
private val MenuWidth = 200.dp
private val MenuIconSize = 20.dp

// 타이포그래피 토큰에 28 슬롯이 없어 title1의 글자 크기만 키운다.
private val TitleFontSize = 28.sp

@Composable
internal fun PlanHeader(
    selectedDay: LocalDate,
    onYearMonthClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val goTodayLabel = stringResource(R.string.plan_header_cd_go_today)
    var menuExpanded by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(start = dimens.space6, top = dimens.space3)) {
            Text(
                text = stringResource(R.string.plan_title),
                style = UntangleTheme.typography.title1.copy(fontSize = TitleFontSize),
                color = colors.label.strong,
            )
            Text(
                text = stringResource(R.string.plan_header_year_month, selectedDay.year, selectedDay.monthValue),
                style = UntangleTheme.typography.body4,
                color = colors.label.strong,
                modifier = Modifier
                    .padding(top = dimens.space1)
                    .pressScaleClickable(onClick = onYearMonthClick)
                    // 연월 글자는 그대로 읽히고 동작 안내만 얹는다. pressScaleClickable은 클릭 라벨을 받지 않는다.
                    .semantics { onClick(label = goTodayLabel, action = null) },
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(dimens.space2),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = ActionButtonTop, end = dimens.gutter),
        ) {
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
                    onSettingsClick = {
                        menuExpanded = false
                        onOpenSettings()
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

@Composable
private fun HeaderMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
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
        // 앵커는 ⋯ 버튼이고, 메뉴는 오른쪽 끝과 위쪽 끝을 버튼에 맞춘다.
        offset = DpOffset(x = -(MenuWidth - ActionButtonSize), y = -ActionButtonSize),
        shape = UntangleTheme.shapes.card,
        containerColor = colors.background.basic,
        tonalElevation = 0.dp,
    ) {
        DropdownMenuItem(
            text = {
                Text(
                    text = stringResource(R.string.plan_header_menu_settings),
                    style = UntangleTheme.typography.body1,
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
            onClick = onSettingsClick,
        )
    }
}

@Preview(showBackground = true, widthDp = 402)
@Composable
private fun PlanHeaderPreview() {
    UntangleTheme {
        PlanHeader(
            selectedDay = LocalDate.of(2026, 10, 1),
            onYearMonthClick = {},
            onOpenSettings = {},
            onOpenAdd = {},
        )
    }
}
