package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.untangle.core.common.time.logicalToday
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.R
import com.untangle.feature.todo.presentation.TodoContract
import java.time.format.DateTimeFormatter
import java.util.Locale

private val HeaderButtonSize = 44.dp
private val HeaderButtonIconSize = 24.dp

private val MenuIconSize = 20.dp

@Composable
internal fun HomeHeader(
    state: TodoContract.State,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens

    val datePattern = stringResource(R.string.todo_date_pattern_month_day)
    // 리스트가 새벽 4시 경계로 필터되므로 헤더도 logicalToday()를 쓴다 — LocalDate.now()면
    // 00:00~04:00에 날짜 줄과 목록 기준일이 하루 어긋난다.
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

                Text(
                    text = if (state.totalCount > 0) {
                        stringResource(R.string.todo_home_subtitle, today, state.totalCount)
                    } else {
                        today
                    },
                    style = UntangleTheme.typography.body3,
                    color = colors.label.neutral,
                    modifier = Modifier.padding(top = dimens.space1),
                )
            }

            HeaderActionButton(
                icon = UntangleIcons.Plus,
                contentDescription = stringResource(R.string.todo_home_cd_add),
                background = colors.background.lightViolet,
                contentColor = colors.primary.normal,
                onClick = { onIntent(TodoContract.Intent.OpenAddSheet) },
            )

            Box {
                HeaderActionButton(
                    icon = UntangleIcons.Menu,
                    contentDescription = stringResource(R.string.todo_home_cd_menu),
                    background = colors.background.basic,
                    contentColor = colors.label.assistive,
                    onClick = { onIntent(TodoContract.Intent.OpenMenu) },
                )
                HamburgerMenu(expanded = state.isMenuOpen, onIntent = onIntent)
            }
        }

        if (state.totalCount > 0) {
            TodayProgressSegments(
                total = state.totalCount,
                completed = state.completedCount,
                modifier = Modifier.padding(top = dimens.space3),
            )
        }
    }
}

/** 공유 `UntangleIconButton` Box 변형을 쓰지 않는 이유: 그쪽은 흰 배경 고정인데 [+]는 라벤더 채움이 필요하다. */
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
            onClick = { onIntent(TodoContract.Intent.OpenSettings) },
        )
    }
}
