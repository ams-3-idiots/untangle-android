package com.untangle.feature.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.untangle.core.common.time.toWallClockTime
import com.untangle.core.deeplink.EntrySource
import com.untangle.core.deeplink.PlanLinks
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.LocalTime
import javax.inject.Inject

private const val CHANNEL_ID = "task_reminder"

private const val MINUTES_PER_HOUR = 60
internal const val MINUTES_PER_DAY = 1440

/**
 * 이 모듈은 `app`을 의존할 수 없어 여는 Activity를 클래스가 아니라 FQCN 문자열로 가리킨다 —
 * Activity를 리네임하면 이 문자열을 함께 고쳐야 한다(`:baselineprofile`도 같은 이유로 `:app`의
 * 상수들을 복제하고 있다).
 */
private const val MAIN_ACTIVITY = "com.untangle.app.MainActivity"

internal data class ReminderStart(val time: LocalTime, val leadMinutes: Int, val isTomorrow: Boolean)

/** 구현은 하나뿐이고, 이 seam 이 사는 이유는 유닛 테스트가 플랫폼 알림을 대역으로 바꿔 끼우는 것이다. */
internal interface ReminderNotifier {
    fun notify(
        taskId: String,
        title: String,
        remindAt: Instant,
        start: ReminderStart?,
        isSample: Boolean,
    ): Boolean
}

internal class SystemReminderNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val planLinks: PlanLinks,
) : ReminderNotifier {

    private val manager = NotificationManagerCompat.from(context)

    override fun notify(
        taskId: String,
        title: String,
        remindAt: Instant,
        start: ReminderStart?,
        isSample: Boolean,
    ): Boolean {
        // 채널 생성은 멱등이라 게시 직전에 부른다 — 별도 초기화 지점을 두면 그 호출 순서가 계약이 된다.
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notification_reminder_channel_name),
                // 화면을 보고 있는 사용자에게도 닿으려면 헤드업으로 떠야 한다.
                NotificationManager.IMPORTANCE_HIGH,
            ),
        )

        if (!manager.areNotificationsEnabled() ||
            manager.getNotificationChannel(CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE
        ) return false

        // 알람 요청 코드와 같은 유도 — 한 할 일에 알림도 하나다.
        val id = taskId.hashCode()
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_reminder)
            // 제목은 게시 시점에 조회한 값이다(인텐트에 실어 오면 예약 뒤의 수정이 반영되지 않는다).
            .setContentTitle(title)
            // 본문의 시각은 정한 시각(시작 시각, 없으면 `remindAt`)이다 — 시스템이 우측에 찍는 것은
            // 게시 시각이라, 비정확 알람이 몇 분 늦게 울리면 두 값이 갈린다.
            .setContentText(body(remindAt, start))
            .setContentIntent(openIntent(taskId, id, remindAt, isSample))
            .setAutoCancel(true)
            .build()
        manager.notify(id, notification)
        return true
    }

    private fun body(remindAt: Instant, start: ReminderStart?): String {
        if (start == null) return context.getString(R.string.notification_reminder_body, clockLabel(remindAt.toWallClockTime()))
        val startLabel = clockLabel(start.time).let {
            if (start.isTomorrow) context.getString(R.string.notification_reminder_time_tomorrow, it) else it
        }
        if (start.leadMinutes == 0) return context.getString(R.string.notification_reminder_body, startLabel)
        return context.getString(R.string.notification_reminder_body_ahead, leadLabel(start.leadMinutes), startLabel)
    }

    /** `core:ui`의 `reminderLabel`을 의존 없이 복제한 분기와 문자열이다 — 한쪽을 고치면 다른 쪽도 고친다. */
    private fun leadLabel(minutes: Int): String = when {
        minutes == MINUTES_PER_DAY -> context.getString(R.string.notification_reminder_lead_day)
        minutes % MINUTES_PER_HOUR == 0 ->
            context.getString(R.string.notification_reminder_lead_hours, minutes / MINUTES_PER_HOUR)
        minutes < MINUTES_PER_HOUR -> context.getString(R.string.notification_reminder_lead_minutes, minutes)
        else -> context.getString(
            R.string.notification_reminder_lead_hours_minutes,
            minutes / MINUTES_PER_HOUR,
            minutes % MINUTES_PER_HOUR,
        )
    }

    /** 12시간 표기는 기기의 24시간 설정을 따르지 않는다 — 앱 안의 알림 칩과 같은 표기여야 한다. */
    private fun clockLabel(time: LocalTime): String {
        val hour = (time.hour % 12).let { if (it == 0) 12 else it }
        return context.getString(
            if (time.hour >= 12) R.string.notification_reminder_time_pm
            else R.string.notification_reminder_time_am,
            hour,
            time.minute,
        )
    }

    /**
     * `SINGLE_TOP`이 없으면 앱이 떠 있을 때 탭이 새 인스턴스를 쌓아 `onNewIntent`로 들어오지 않고,
     * 그 경로가 없으면 웜 스타트의 탭이 진입 링크로 처리되지 않는다.
     */
    private fun openIntent(
        taskId: String,
        requestCode: Int,
        remindAt: Instant,
        isSample: Boolean,
    ): PendingIntent =
        PendingIntent.getActivity(
            context,
            requestCode,
            Intent()
                .setClassName(context, MAIN_ACTIVITY)
                .setData(
                    planLinks.task(
                        taskId,
                        EntrySource.NOTIFICATION,
                        isSample = isSample,
                        reservationId = "$taskId:${remindAt.toEpochMilli()}",
                    ),
                )
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}
