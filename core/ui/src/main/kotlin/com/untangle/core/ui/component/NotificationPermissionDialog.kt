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

/** API 33 미만의 앱 단위 끄기와 33 이상의 런타임 권한 거부를 함께 본다. */
fun Context.areNotificationsEnabled(): Boolean = NotificationManagerCompat.from(this).areNotificationsEnabled()

/** "허용하러 가기"는 OS 앱 알림 설정을 연다 — 돌아온 뒤의 상태는 호출부가 resume에서 다시 읽는다. */
@Composable
fun NotificationPermissionDialog(onDismissRequest: () -> Unit) {
    val context = LocalContext.current
    UntangleDialog(
        title = stringResource(R.string.ui_notification_permission_title),
        text = stringResource(R.string.ui_notification_permission_body),
        confirmLabel = stringResource(R.string.ui_notification_permission_confirm),
        onConfirm = {
            onDismissRequest()
            // 알림 설정 화면이 없는 기기가 있다 — 안내를 못 여는 것이 크래시보다 낫다.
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
