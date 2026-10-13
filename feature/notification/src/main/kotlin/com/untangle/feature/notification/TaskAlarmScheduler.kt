package com.untangle.feature.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.untangle.core.deeplink.PlanLinks
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** 구현은 하나뿐이고, 이 seam 이 사는 이유는 유닛 테스트가 시스템 알람표를 대역으로 바꿔 끼우는 것이다. */
internal interface TaskAlarmScheduler {
    fun schedule(taskId: String, atMillis: Long)
    fun cancel(taskId: String)
}

internal class SystemTaskAlarmScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val planLinks: PlanLinks,
) : TaskAlarmScheduler {

    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    override fun schedule(taskId: String, atMillis: Long) {
        cancelAt(planLinks.legacyAlarmUri(taskId), taskId)
        val pending = pendingIntent(
            planLinks.alarmUri(taskId),
            taskId,
            PendingIntent.FLAG_UPDATE_CURRENT,
            atMillis,
        ) ?: return
        // 권한 없이 정확 알람을 부르면 SecurityException 이다.
        if (canScheduleExact()) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
        }
    }

    override fun cancel(taskId: String) {
        cancelAt(planLinks.alarmUri(taskId), taskId)
        cancelAt(planLinks.legacyAlarmUri(taskId), taskId)
    }

    private fun cancelAt(uri: Uri, taskId: String) {
        pendingIntent(uri, taskId, PendingIntent.FLAG_NO_CREATE)?.let(alarmManager::cancel)
    }

    /**
     * 예약과 취소가 **같은** `PendingIntent` 를 만들어야 취소가 성립한다 — 그래서 둘이 이 한 자리를
     * 지난다. 요청 코드는 id 의 해시라 충돌할 수 있지만 동일성은 extra 가 아니라 data URI 로 갈린다.
     */
    private fun pendingIntent(uri: Uri, taskId: String, flag: Int, scheduledAtMillis: Long? = null): PendingIntent? =
        PendingIntent.getBroadcast(
            context,
            taskId.hashCode(),
            Intent(context, TaskAlarmReceiver::class.java).setData(uri).apply {
                if (scheduledAtMillis != null) putExtra(EXTRA_REMINDER_SCHEDULED_AT, scheduledAtMillis)
            },
            flag or PendingIntent.FLAG_IMMUTABLE,
        )

    /** `canScheduleExactAlarms()` 는 API 31 부터다 — minSdk 28 이라 그 아래는 항상 참. */
    private fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
}
