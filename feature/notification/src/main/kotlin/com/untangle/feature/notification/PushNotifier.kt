package com.untangle.feature.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.deeplink.NoticeLinks
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.deeplink.PlanLinks
import com.untangle.core.deeplink.Source
import com.untangle.feature.notification.data.local.NotificationDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import javax.inject.Inject
import javax.inject.Singleton

internal const val PUSH_CHANNEL_ID = "server_push"

private const val SCHEMA_VERSION = "1"
private const val KEY_SCHEMA_VERSION = "schemaVersion"
private const val KEY_NOTIFICATION_ID = "notificationId"
private const val KEY_INSTALLATION_ID = "installationId"
private const val KEY_CAMPAIGN_TYPE = "campaignType"
private const val KEY_EXPIRES_AT = "expiresAt"
private const val KEY_DESTINATION = "destination"
private const val KEY_NOTICE_ID = "noticeId"
private const val KEY_TITLE = "title"
private const val KEY_BODY = "body"
private const val TITLE_MAX_LENGTH = 80
private const val BODY_MAX_LENGTH = 300

private const val CAMPAIGN_PERSONAL_NOTICE = "personal_notice"

// 리마인더(tag 없음, id = taskId.hashCode())와 id 공간이 겹치므로 푸시는 전부 tag 로 가르고 id 는 하나다.
private const val PUSH_NOTIFICATION_ID = 0
private val CAMPAIGN_TYPES = setOf("today_completion", "daily_return", "first_completion_return", CAMPAIGN_PERSONAL_NOTICE)

internal enum class PushDestination(val value: String) {
    TODAY_TASKS("today_tasks"),
    TODAY_ENTRY("today_entry"),
    NOTICES("notices"),
    ;

    companion object {
        fun of(value: String?): PushDestination? = entries.firstOrNull { it.value == value }
    }
}

internal class PushMessage(
    val notificationId: String,
    val installationId: String,
    val campaignType: String,
    val expiresAt: Instant,
    val destination: PushDestination,
    val title: String,
    val body: String,
    val noticeId: String?,
)

// 싱글턴이어야 수신 서비스의 게시와 등록기의 취소가 같은 Mutex 를 지난다.
@Singleton
internal class PushNotifier(
    private val context: Context,
    private val planLinks: PlanLinks,
    private val noticeLinks: NoticeLinks,
    private val tokenManager: TokenManager,
    private val store: NotificationDataStore,
    private val analytics: AnalyticsHelper,
    private val crashReporter: CrashReporter,
    private val clock: Clock,
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        planLinks: PlanLinks,
        noticeLinks: NoticeLinks,
        tokenManager: TokenManager,
        store: NotificationDataStore,
        analytics: AnalyticsHelper,
        crashReporter: CrashReporter,
    ) : this(context, planLinks, noticeLinks, tokenManager, store, analytics, crashReporter, Clock.systemUTC())

    private val manager = NotificationManagerCompat.from(context)
    // 게시와 계정 변경 취소는 한 경계 안에서 번갈아 돈다 — 취소가 먼저 지나간 뒤 재개된 게시가 앞 계정의 알림을 다시 남기지 않게.
    private val mutex = Mutex()

    suspend fun notify(data: Map<String, String>) {
        val message = parse(data) ?: return
        if (!clock.instant().isBefore(message.expiresAt)) return
        // 하이드레이션 전의 null 은 "아직 모른다"다 — 수신 서비스가 프로세스를 띄운 직후에도 저장된 세션을 읽을 때까지 기다린다.
        tokenManager.authState.first { it != AuthState.Loading }
        val accountId = tokenManager.userId.value ?: return
        val installationId = try {
            store.currentId()
        } catch (e: IOException) {
            crashReporter.recordException(e)
            return
        }
        // 저장된 id 가 없으면(계정이 바뀌어 비웠다) 옛 설치로 온 푸시다.
        if (installationId == null || message.installationId != installationId) return

        val source = Source.Push(message.campaignType, message.notificationId)
        val link = when (message.destination) {
            PushDestination.TODAY_TASKS -> planLinks.today(source)
            PushDestination.TODAY_ENTRY -> planLinks.add(source)
            PushDestination.NOTICES -> noticeLinks.list(source)
        }

        mutex.withLock {
            // 설치 id 를 읽는 동안 계정이 바뀌었을 수 있다 — 캡처한 계정이 지금도 들어와 있을 때만 게시한다.
            if (tokenManager.userId.value != accountId) return
            // 세션 읽기·설치 id 읽기·잠금 대기가 expiresAt 을 넘겼을 수 있다 — 앞의 검사는 비용 절약용이고 판정은 여기다.
            if (!clock.instant().isBefore(message.expiresAt)) return

            manager.createNotificationChannel(
                NotificationChannel(
                    PUSH_CHANNEL_ID,
                    context.getString(R.string.notification_push_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
            if (!manager.areNotificationsEnabled() ||
                manager.getNotificationChannel(PUSH_CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE
            ) return

            // 같은 종류의 새 회차는 앞의 알림을 대체하고, 다른 종류끼리는 쌓인다. 개인 소식은 소식마다 쌓인다.
            val tag = "push:" + (message.noticeId ?: message.campaignType)
            val notification = NotificationCompat.Builder(context, PUSH_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_reminder)
                .setContentTitle(message.title)
                .setContentText(message.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message.body))
                .setContentIntent(openIntent(tag.hashCode(), link))
                .setAutoCancel(true)
                .build()
            manager.notify(tag, PUSH_NOTIFICATION_ID, notification)
            analytics.logPushShown(message.campaignType, message.notificationId)
        }
    }

    /** `server_push` 채널의 알림을 모두 지운다 — 계정이 바뀌면 앞 계정의 문구가 트레이에 남지 않게. 리마인더 채널은 건드리지 않는다. */
    suspend fun cancelAll() = mutex.withLock {
        context.getSystemService(NotificationManager::class.java).activeNotifications
            .filter { it.notification.channelId == PUSH_CHANNEL_ID }
            .forEach { manager.cancel(it.tag, it.id) }
    }

    private fun parse(data: Map<String, String>): PushMessage? {
        val schemaVersion = data[KEY_SCHEMA_VERSION]
        if (schemaVersion != SCHEMA_VERSION) return reject("unsupported push schemaVersion: $schemaVersion")
        val campaignType = data[KEY_CAMPAIGN_TYPE]?.takeIf { it in CAMPAIGN_TYPES }
            ?: return reject("unsupported push campaignType: ${data[KEY_CAMPAIGN_TYPE]}")
        val destination = PushDestination.of(data[KEY_DESTINATION])
            ?: return reject("unsupported push destination: ${data[KEY_DESTINATION]}")
        val notificationId = data[KEY_NOTIFICATION_ID]?.takeIf { it.isNotBlank() }
            ?: return reject("push without notificationId")
        val installationId = data[KEY_INSTALLATION_ID]?.takeIf { it.isNotBlank() }
            ?: return reject("push without installationId")
        val expiresAt = data[KEY_EXPIRES_AT]?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }
            ?: return reject("unreadable push expiresAt: ${data[KEY_EXPIRES_AT]}")
        val title = data[KEY_TITLE]?.takeIf { it.isNotBlank() && it.length <= TITLE_MAX_LENGTH }
            ?: return reject("push title outside 1..$TITLE_MAX_LENGTH chars: ${data[KEY_TITLE]?.length}")
        val body = data[KEY_BODY]?.takeIf { it.isNotBlank() && it.length <= BODY_MAX_LENGTH }
            ?: return reject("push body outside 1..$BODY_MAX_LENGTH chars: ${data[KEY_BODY]?.length}")
        val noticeId = if (campaignType == CAMPAIGN_PERSONAL_NOTICE) data[KEY_NOTICE_ID]?.takeIf { it.isNotBlank() } ?: notificationId else null
        return PushMessage(notificationId, installationId, campaignType, expiresAt, destination, title, body, noticeId)
    }

    private fun reject(reason: String): Nothing? {
        crashReporter.recordException(IllegalArgumentException(reason))
        return null
    }

    private fun openIntent(requestCode: Int, link: Uri): PendingIntent =
        PendingIntent.getActivity(
            context,
            requestCode,
            Intent()
                .setClassName(context, MAIN_ACTIVITY)
                .setData(link)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}
