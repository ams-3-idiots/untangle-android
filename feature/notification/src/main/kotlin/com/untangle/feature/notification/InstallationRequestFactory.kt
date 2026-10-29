package com.untangle.feature.notification

import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.pm.PackageInfoCompat
import com.untangle.core.network.BuildConfig
import com.untangle.feature.notification.data.remote.dto.InstallationRequestDto
import com.untangle.feature.notification.data.remote.dto.PushAddressDto
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.URI
import java.time.Instant
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject

// 서버 푸시 채널 id. 게시기와 같은 값이어야 한다.
private const val SERVER_PUSH_CHANNEL_ID = "server_push"

// 서버 계약(`environment`)은 호출한 서버와 같아야 한다 — flavor 가 아니라 실제 base URL 에서 읽는다.
private val ENVIRONMENT = if (URI(BuildConfig.BASE_URL).host.orEmpty().startsWith("dev-")) "dev" else "prod"

/** 지금 이 설치의 상태를 서버 계약의 본문으로 읽는다. 관측 시각은 만드는 순간이다. */
internal class InstallationRequestFactory @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val manager = NotificationManagerCompat.from(context)

    fun create(token: String?): InstallationRequestDto {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val notificationsEnabled = manager.areNotificationsEnabled()
        return InstallationRequestDto(
            platform = "android",
            environment = ENVIRONMENT,
            appVersion = info.versionName.orEmpty().take(MAX_FIELD_LENGTH),
            buildNumber = PackageInfoCompat.getLongVersionCode(info).toString(),
            timeZone = TimeZone.getDefault().id,
            locale = Locale.getDefault().toLanguageTag().take(MAX_FIELD_LENGTH),
            pushAddress = token?.let { PushAddressDto(provider = "fcm", kind = "registration_token", value = it) },
            permission = if (notificationsEnabled) "authorized" else "denied",
            channelEnabled = notificationsEnabled &&
                manager.getNotificationChannel(SERVER_PUSH_CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE,
            observedAt = Instant.now().toString(),
            eventSchemaVersion = 1,
        )
    }

    private companion object {
        const val MAX_FIELD_LENGTH = 40
    }
}
