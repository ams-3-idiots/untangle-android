package com.untangle.feature.settings.presentation.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleDialog
import com.untangle.core.designsystem.component.UntangleToggle
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleScreenHeader
import com.untangle.feature.settings.R
import com.untangle.feature.settings.domain.model.DeviceCalendar
import com.untangle.feature.settings.domain.model.UnlinkScope
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract.Intent
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract.State
import com.untangle.feature.settings.presentation.component.SettingsGroup

private val ROW_HEIGHT = 60.dp

@Composable
internal fun CalendarLinkScreen(
    state: State,
    onIntent: (Intent) -> Unit,
    hasPermission: () -> Boolean,
    isOnline: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background.gray)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        UntangleScreenHeader(
            title = stringResource(R.string.settings_row_calendar_link),
            onBack = { onIntent(Intent.Close) },
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = dimens.gutter)
                .padding(top = dimens.space3, bottom = dimens.space5),
            verticalArrangement = Arrangement.spacedBy(dimens.space3),
        ) {
            BuiltInCalendarCard(
                state = state,
                onToggle = { onIntent(Intent.Toggle(it, hasPermission(), isOnline())) },
            )
            when {
                !state.isEnabled -> Text(
                    text = stringResource(R.string.settings_calendar_help),
                    style = typography.caption2,
                    color = colors.label.secondary,
                )
                state.isPermissionDenied -> UntangleButton(
                    text = stringResource(R.string.settings_calendar_permission_open_settings),
                    onClick = { onIntent(Intent.RequestPermissionGuide) },
                    modifier = Modifier.fillMaxWidth(),
                )
                state.isLoadFailed -> Notice(stringResource(R.string.settings_calendar_picker_load_failure))
                state.calendars == null -> Unit
                state.calendars.isEmpty() -> Notice(stringResource(R.string.settings_calendar_picker_empty))
                else -> CalendarGroups(state.calendars, state.selectedId, onSelect = { onIntent(Intent.Select(it)) })
            }
        }
        if (state.isEnabled && !state.isPermissionDenied) {
            UntangleButton(
                text = stringResource(R.string.settings_calendar_save),
                onClick = { onIntent(Intent.Save) },
                enabled = state.canSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = dimens.gutter, end = dimens.gutter, top = dimens.space2, bottom = dimens.space5),
            )
        }
    }

    if (state.isSettingsGuideOpen) {
        UntangleDialog(
            title = stringResource(R.string.settings_calendar_permission_title),
            text = stringResource(R.string.settings_calendar_permission_body),
            confirmLabel = stringResource(R.string.settings_calendar_permission_open_settings),
            onConfirm = { onIntent(Intent.OpenAppSettings) },
            onDismissRequest = { onIntent(Intent.DismissSettingsGuide) },
        )
    }
    if (state.isUnlinkDialogOpen) {
        UnlinkDialog(onIntent)
    }
}

// UntangleDialog는 버튼이 둘이라 세 선택지를 담지 못한다.
@Composable
private fun UnlinkDialog(onIntent: (Intent) -> Unit) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val dismiss = { onIntent(Intent.DismissUnlinkDialog) }

    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .padding(horizontal = dimens.space6)
                .fillMaxWidth()
                .background(colors.background.basic, UntangleTheme.shapes.card)
                .padding(dimens.space6),
        ) {
            Text(
                text = stringResource(R.string.settings_calendar_unlink_title),
                style = UntangleTheme.typography.title3,
                color = colors.label.strong,
            )
            Spacer(Modifier.height(dimens.space2))
            Text(
                text = stringResource(R.string.settings_calendar_unlink_body),
                style = UntangleTheme.typography.body3,
                color = colors.label.neutral,
            )
            Spacer(Modifier.height(dimens.space6))
            Column(verticalArrangement = Arrangement.spacedBy(dimens.space2)) {
                DialogChoice(
                    text = stringResource(R.string.settings_calendar_unlink_from_now),
                    color = colors.priorityHigh.strong,
                    onClick = { onIntent(Intent.Unlink(UnlinkScope.FROM_NOW)) },
                )
                DialogChoice(
                    text = stringResource(R.string.settings_calendar_unlink_all),
                    color = colors.priorityHigh.strong,
                    onClick = { onIntent(Intent.Unlink(UnlinkScope.ALL)) },
                )
                DialogChoice(
                    text = stringResource(R.string.settings_calendar_unlink_cancel),
                    color = colors.label.strong,
                    onClick = dismiss,
                )
            }
        }
    }
}

@Composable
private fun DialogChoice(text: String, color: Color, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(UntangleTheme.dimens.space12)
            .clip(UntangleTheme.shapes.md)
            .background(UntangleTheme.colors.background.darkgray)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Text(text = text, style = UntangleTheme.typography.button2, color = color)
    }
}

@Composable
private fun BuiltInCalendarCard(state: State, onToggle: (Boolean) -> Unit) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val linked = state.linkedCalendar

    UntangleCard(
        onClick = { onToggle(!state.isEnabled) },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CalendarAppIcon()
            Spacer(Modifier.width(dimens.space3))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_calendar_builtin),
                    style = UntangleTheme.typography.body1,
                    color = colors.label.strong,
                )
                Text(
                    text = when {
                        linked != null -> stringResource(
                            R.string.settings_calendar_link_body,
                            linked.displayName ?: stringResource(R.string.settings_calendar_unnamed),
                            linked.accountName,
                        )
                        state.isEnabled -> stringResource(R.string.settings_calendar_builtin_choose)
                        else -> stringResource(R.string.settings_calendar_builtin_off)
                    },
                    style = UntangleTheme.typography.caption2,
                    color = colors.label.secondary,
                )
            }
            Spacer(Modifier.width(dimens.space3))
            UntangleToggle(checked = state.isEnabled, onCheckedChange = onToggle)
        }
    }
}

// ponytail: 기기 기본 캘린더 앱 아이콘 자리 표시(Figma 그대로), 실제 에셋이 정해지면 바꾼다.
@Composable
private fun CalendarAppIcon() {
    val colors = UntangleTheme.colors
    val shape = UntangleTheme.shapes.sm

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(UntangleTheme.dimens.space8)
            .clip(shape)
            .background(colors.background.basic)
            .border(UntangleTheme.dimens.hairline, colors.line.normal, shape),
    ) {
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(10.dp)
                .background(colors.secondary.normal),
        )
        Text(
            text = stringResource(R.string.settings_calendar_icon_day),
            style = UntangleTheme.typography.subtitle1,
            color = colors.secondary.strong,
            modifier = Modifier.padding(top = UntangleTheme.dimens.space2),
        )
    }
}

@Composable
private fun Notice(text: String) {
    Text(
        text = text,
        style = UntangleTheme.typography.caption2,
        color = UntangleTheme.colors.label.secondary,
        modifier = Modifier.padding(start = UntangleTheme.dimens.space1),
    )
}

@Composable
private fun CalendarGroups(calendars: List<DeviceCalendar>, selectedId: Long?, onSelect: (Long) -> Unit) {
    Column(
        modifier = Modifier.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
    ) {
        calendars.groupBy { it.accountName to it.accountType }.forEach { (account, rows) ->
            Text(
                text = account.first,
                style = UntangleTheme.typography.caption1,
                color = UntangleTheme.colors.label.secondary,
                modifier = Modifier.padding(start = UntangleTheme.dimens.space1, top = UntangleTheme.dimens.space2),
            )
            SettingsGroup(
                rows = rows.map { calendar ->
                    @Composable {
                        CalendarRow(
                            calendar = calendar,
                            selected = calendar.id == selectedId,
                            onSelect = { onSelect(calendar.id) },
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun CalendarRow(
    calendar: DeviceCalendar,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(ROW_HEIGHT)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = dimens.space5),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(dimens.space5)
                .background(calendar.color?.let(::Color) ?: colors.label.assistive, UntangleTheme.shapes.xxs),
        )
        Spacer(Modifier.width(dimens.space3))
        Text(
            text = calendar.displayName ?: stringResource(R.string.settings_calendar_unnamed),
            style = UntangleTheme.typography.body1,
            color = colors.label.strong,
            modifier = Modifier.weight(1f),
        )
        SelectMark(selected)
    }
}

@Composable
private fun SelectMark(selected: Boolean) {
    val colors = UntangleTheme.colors
    val size = UntangleTheme.dimens.space5

    if (selected) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .background(colors.label.strong, CircleShape),
        ) {
            Icon(
                imageVector = UntangleIcons.Check,
                contentDescription = null,
                tint = colors.staticWhite,
                modifier = Modifier.size(UntangleTheme.dimens.space3),
            )
        }
    } else {
        Box(
            Modifier
                .size(size)
                .border(1.5.dp, colors.label.assistive, CircleShape),
        )
    }
}
