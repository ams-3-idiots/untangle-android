package com.untangle.feature.notification

import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.pm.PackageInfoCompat
import com.untangle.core.network.BuildConfig
import com.untangle.feature.notification.data.remote.dto.InstallationRequestDto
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

// 이 설치가 받을 수 있는 서버 푸시 종류. 개인 소식 푸시를 받게 되면 "personal_notice_v1" 을 더한다.
private val CAPABILITIES: List<String> = emptyList()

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
            buildNumber = PackageInfoCompat.getLongVersionCode(info).toString(),
            timeZone = TimeZone.getDefault().id,
            locale = Locale.getDefault().toLanguageTag().take(MAX_FIELD_LENGTH),
            fcmToken = token,
            permission = if (notificationsEnabled) "authorized" else "denied",
            // 채널이 없으면(게시기가 첫 게시 때 만든다) 아직 생성 전이라 받을 수 있는 상태다 — 차단은 importance NONE 뿐이다.
            channelEnabled = notificationsEnabled &&
                manager.getNotificationChannel(SERVER_PUSH_CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE,
            observedAt = Instant.now().toString(),
            capabilities = CAPABILITIES,
        )
    }

    private companion object {
        const val MAX_FIELD_LENGTH = 40
    }
}
