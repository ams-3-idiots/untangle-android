package com.untangle.core.ui.component

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationManagerCompat
import com.untangle.core.designsystem.component.UntangleDialog
import com.untangle.core.ui.R

fun Context.areNotificationsEnabled(): Boolean = NotificationManagerCompat.from(this).areNotificationsEnabled()

@Composable
fun NotificationPermissionDialog(onDismissRequest: () -> Unit) {
    val context = LocalContext.current
    UntangleDialog(
        title = stringResource(R.string.ui_notification_permission_title),
        text = stringResource(R.string.ui_notification_permission_body),
        confirmLabel = stringResource(R.string.ui_notification_permission_confirm),
        onConfirm = {
            onDismissRequest()
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }
        },
        onDismissRequest = onDismissRequest,
    )
}
