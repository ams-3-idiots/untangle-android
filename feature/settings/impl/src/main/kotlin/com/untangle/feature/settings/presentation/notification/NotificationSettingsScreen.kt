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
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.NotificationPermissionDialog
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
                icon = UntangleIcons.Alarm,
                checked = state.isReminderOn,
                onCheckedChange = { onIntent(NotificationSettingsContract.Intent.SetReminder(it)) },
                modifier = Modifier.padding(horizontal = dimens.gutter, vertical = dimens.space2),
            )

            SettingsToggleRow(
                title = stringResource(R.string.settings_notification_marketing_title),
                icon = UntangleIcons.Alarm,
                checked = state.isMarketingOn,
                onCheckedChange = { onIntent(NotificationSettingsContract.Intent.SetMarketingConsent(it)) },
                modifier = Modifier.padding(horizontal = dimens.gutter, vertical = dimens.space2),
            )
        }
    }

    if (state.isPermissionDialogVisible) {
        NotificationPermissionDialog(
            onDismissRequest = { onIntent(NotificationSettingsContract.Intent.DismissPermissionDialog) },
        )
    }

}
