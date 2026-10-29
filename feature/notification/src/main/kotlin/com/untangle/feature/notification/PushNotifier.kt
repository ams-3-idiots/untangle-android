package com.untangle.feature.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.deeplink.PlanLinks
import com.untangle.core.deeplink.Source
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

internal const val PUSH_CHANNEL_ID = "server_push"
internal const val PUSH_KIND_PLAN_NUDGE = "plan_nudge"

private const val KEY_KIND = "kind"
private const val KEY_CAMPAIGN_ID = "campaign_id"

// 회차마다 쌓지 않고 앞의 독려 알림을 대체한다.
private val PLAN_NUDGE_NOTIFICATION_ID = PUSH_KIND_PLAN_NUDGE.hashCode()

internal class PushNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val planLinks: PlanLinks,
    private val analytics: AnalyticsHelper,
    private val crashReporter: CrashReporter,
) {

    private val manager = NotificationManagerCompat.from(context)

    fun notify(data: Map<String, String>) {
        val kind = data[KEY_KIND]
        if (kind != PUSH_KIND_PLAN_NUDGE) {
            crashReporter.recordException(IllegalArgumentException("unsupported push kind: $kind"))
            return
        }
        val campaignId = data[KEY_CAMPAIGN_ID]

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

        val notification = NotificationCompat.Builder(context, PUSH_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_reminder)
            .setContentTitle(context.getString(R.string.notification_plan_nudge_title))
            .setContentText(context.getString(R.string.notification_plan_nudge_body))
            .setContentIntent(openIntent(Source.Push(kind, campaignId)))
            .setAutoCancel(true)
            .build()
        manager.notify(PLAN_NUDGE_NOTIFICATION_ID, notification)
        analytics.logPushShown(kind, campaignId)
    }

    private fun openIntent(source: Source.Push): PendingIntent =
        PendingIntent.getActivity(
            context,
            PLAN_NUDGE_NOTIFICATION_ID,
            Intent()
                .setClassName(context, MAIN_ACTIVITY)
                .setData(planLinks.today(source))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}
