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
import com.untangle.core.deeplink.PlanLinks
import com.untangle.core.deeplink.Source
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

internal const val PUSH_CHANNEL_ID = "server_push"
internal const val PUSH_KIND_PLAN_NUDGE = "plan_nudge"
internal const val PUSH_KIND_NOTICE = "notice"

private const val KEY_KIND = "kind"
private const val KEY_CAMPAIGN_ID = "campaign_id"
private const val KEY_TITLE = "title"
private const val KEY_BODY = "body"

internal class PushNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val planLinks: PlanLinks,
    private val noticeLinks: NoticeLinks,
    private val analytics: AnalyticsHelper,
    private val crashReporter: CrashReporter,
) {

    private val manager = NotificationManagerCompat.from(context)

    fun notify(data: Map<String, String>) {
        val source = Source.Push(kind = data[KEY_KIND].orEmpty(), campaignId = data[KEY_CAMPAIGN_ID])
        val content = when (source.kind) {
            PUSH_KIND_PLAN_NUDGE -> PushContent(
                title = context.getString(R.string.notification_plan_nudge_title),
                body = context.getString(R.string.notification_plan_nudge_body),
                link = planLinks.today(source),
            )
            PUSH_KIND_NOTICE -> noticeContent(data, source) ?: return
            else -> {
                crashReporter.recordException(IllegalArgumentException("unsupported push kind: ${data[KEY_KIND]}"))
                return
            }
        }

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

        val notificationId = source.kind.hashCode()
        val notification = NotificationCompat.Builder(context, PUSH_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_reminder)
            .setContentTitle(content.title)
            .setContentText(content.body)
            .setContentIntent(openIntent(notificationId, content.link))
            .setAutoCancel(true)
            .build()
        manager.notify(notificationId, notification)
        analytics.logPushShown(source.kind, source.campaignId)
    }

    private fun noticeContent(data: Map<String, String>, source: Source.Push): PushContent? {
        val title = data[KEY_TITLE]
        val body = data[KEY_BODY]
        if (title.isNullOrBlank() || body.isNullOrBlank()) {
            crashReporter.recordException(IllegalArgumentException("notice push without title or body"))
            return null
        }
        return PushContent(title = title, body = body, link = noticeLinks.list(source))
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

    private data class PushContent(val title: String, val body: String, val link: Uri)
}
