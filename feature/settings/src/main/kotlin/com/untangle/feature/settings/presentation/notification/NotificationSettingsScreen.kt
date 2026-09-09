package com.untangle.feature.settings.presentation.notification

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.untangle.core.designsystem.component.UntangleDialog
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleScreenHeader
import com.untangle.feature.settings.R
import com.untangle.feature.settings.presentation.component.SettingsToggleRow

@Composable
internal fun NotificationSettingsScreen(
    state: NotificationSettingsContract.State,
    onIntent: (NotificationSettingsContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background.gray),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            UntangleScreenHeader(
                title = stringResource(R.string.settings_row_notification),
                onBack = { onIntent(NotificationSettingsContract.Intent.Back) },
            )

            SettingsToggleRow(
                title = stringResource(R.string.settings_notification_reminder_title),
                body = stringResource(R.string.settings_notification_reminder_body),
                icon = UntangleIcons.Alarm,
                checked = state.isReminderOn,
                onCheckedChange = { onIntent(NotificationSettingsContract.Intent.SetReminder(it)) },
                modifier = Modifier.padding(horizontal = dimens.gutter, vertical = dimens.space2),
                note = stringResource(
                    if (state.isReminderOn) R.string.settings_notification_reminder_note_on
                    else R.string.settings_notification_reminder_note_off,
                ),
            )
        }
    }

    if (state.isPermissionDialogVisible) {
        UntangleDialog(
            title = stringResource(R.string.settings_notification_permission_dialog_title),
            text = stringResource(R.string.settings_notification_permission_dialog_body),
            confirmLabel = stringResource(R.string.settings_notification_permission_dialog_confirm),
            onConfirm = { onIntent(NotificationSettingsContract.Intent.OpenSystemNotificationSettings) },
            onDismissRequest = { onIntent(NotificationSettingsContract.Intent.DismissPermissionDialog) },
        )
    }
}
