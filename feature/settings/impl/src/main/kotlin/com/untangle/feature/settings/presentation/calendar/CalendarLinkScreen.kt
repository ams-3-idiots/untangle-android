package com.untangle.feature.settings.presentation.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleDialog
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconCircle
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleScreenHeader
import com.untangle.feature.settings.R
import com.untangle.feature.settings.domain.model.DeviceCalendar
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract.Intent
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract.State
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract.Step

@Composable
internal fun CalendarLinkScreen(
    state: State,
    onIntent: (Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(UntangleTheme.colors.background.gray)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        when (state.step) {
            Step.None, Step.Permission -> Unit
            Step.Consent -> ConsentContent(onIntent)
            Step.Picker -> PickerContent(state, onIntent)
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
}

@Composable
private fun ColumnScope.ConsentContent(onIntent: (Intent) -> Unit) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography
    val notices = listOf(
        R.string.settings_calendar_consent_stored,
        R.string.settings_calendar_consent_past,
        R.string.settings_calendar_consent_attendees,
        R.string.settings_calendar_consent_unlink,
        R.string.settings_calendar_consent_permission,
    )

    UntangleIconButton(
        icon = UntangleIcons.X,
        onClick = { onIntent(Intent.Close) },
        contentDescription = stringResource(R.string.settings_calendar_cd_close),
        modifier = Modifier.padding(start = dimens.space3, top = dimens.space2),
    )
    Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = dimens.gutter),
    ) {
        Spacer(Modifier.height(dimens.space4))
        UntangleIconCircle(size = dimens.space16) {
            Icon(imageVector = UntangleIcons.Calendar, contentDescription = null)
        }
        Spacer(Modifier.height(dimens.space6))
        Text(
            text = stringResource(R.string.settings_calendar_consent_title),
            style = typography.title2,
            color = colors.label.strong,
        )
        Spacer(Modifier.height(dimens.space3))
        Text(
            text = stringResource(R.string.settings_calendar_consent_subtitle),
            style = typography.body2,
            color = colors.label.neutral,
        )
        Spacer(Modifier.height(dimens.space5))
        UntangleCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(dimens.space3)) {
                notices.forEach { notice ->
                    Text(
                        text = stringResource(R.string.settings_calendar_consent_bullet, stringResource(notice)),
                        style = typography.body2,
                        color = colors.label.normal,
                    )
                }
            }
        }
    }
    Text(
        text = stringResource(R.string.settings_calendar_consent_agreement),
        style = typography.caption1,
        color = colors.label.assistive,
        modifier = Modifier
            .align(Alignment.CenterHorizontally)
            .padding(horizontal = dimens.gutter, vertical = dimens.space3),
    )
    UntangleButton(
        text = stringResource(R.string.settings_calendar_consent_agree),
        onClick = { onIntent(Intent.Agree) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = dimens.gutter, end = dimens.gutter, bottom = dimens.space5),
    )
}

@Composable
private fun ColumnScope.PickerContent(state: State, onIntent: (Intent) -> Unit) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography
    val groups = state.calendars.groupBy { it.accountName to it.accountType }

    UntangleScreenHeader(
        title = stringResource(R.string.settings_calendar_picker_title),
        onBack = { onIntent(Intent.Close) },
    )
    Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = dimens.gutter)
            .selectableGroup(),
    ) {
        Spacer(Modifier.height(dimens.space3))
        Text(
            text = stringResource(
                when {
                    state.isLoadFailed -> R.string.settings_calendar_picker_load_failure
                    groups.isEmpty() -> R.string.settings_calendar_picker_empty
                    else -> R.string.settings_calendar_picker_description
                },
            ),
            style = typography.body2,
            color = colors.label.neutral,
        )
        groups.forEach { (account, calendars) ->
            Spacer(Modifier.height(dimens.space5))
            Text(
                text = account.first,
                style = typography.caption1,
                color = colors.label.assistive,
            )
            Spacer(Modifier.height(dimens.space2))
            UntangleCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(vertical = dimens.space2),
            ) {
                calendars.forEach { calendar ->
                    CalendarRow(
                        calendar = calendar,
                        selected = calendar.id == state.selectedId,
                        onSelect = { onIntent(Intent.Select(calendar.id)) },
                    )
                }
            }
        }
        Spacer(Modifier.height(dimens.space5))
    }
    UntangleButton(
        text = stringResource(R.string.settings_calendar_picker_confirm),
        onClick = { onIntent(Intent.Confirm) },
        enabled = state.selectedId != null && !state.isLinking,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = dimens.gutter, end = dimens.gutter, top = dimens.space3, bottom = dimens.space5),
    )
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
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = dimens.space5, vertical = dimens.space3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(calendar.color?.let(::Color) ?: colors.label.assistive, CircleShape),
        )
        Spacer(Modifier.width(dimens.space3))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = calendar.displayName ?: stringResource(R.string.settings_calendar_unnamed),
                style = UntangleTheme.typography.body1,
                color = colors.label.strong,
            )
            if (calendar.isPrimary) {
                Text(
                    text = stringResource(R.string.settings_calendar_primary),
                    style = UntangleTheme.typography.caption1,
                    color = colors.label.assistive,
                )
            }
        }
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = colors.primary.normal,
                unselectedColor = colors.label.assistive,
            ),
        )
    }
}
