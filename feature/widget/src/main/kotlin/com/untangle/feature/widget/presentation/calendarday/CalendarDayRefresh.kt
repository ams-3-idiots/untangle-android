package com.untangle.feature.widget.presentation.calendarday

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import com.untangle.feature.widget.data.di.widgetEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** 플랫폼 seam — 사는 이유는 유닛 테스트의 대역 교체 하나다. */
internal interface CalendarDayRefreshAlarm {

    /** Glance 의 수신기 목록이 아니라 플랫폼에 묻는다 — 첫 부착 신호 시점에도 붙은 위젯이 보인다. */
    fun isWidgetPlaced(): Boolean

    fun schedule(atMillis: Long)

    fun cancel()
}

internal class SystemCalendarDayRefreshAlarm @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : CalendarDayRefreshAlarm {

    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    override fun isWidgetPlaced(): Boolean =
        AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, CalendarDayWidgetReceiver::class.java))
            .isNotEmpty()

    // 기기를 깨우지 않는다(`RTC`) — 화면이 꺼져 있으면 아무도 위젯을 보지 않고, 켜지는 순간 전달된다.
    override fun schedule(atMillis: Long) {
        val pending = pendingIntent(PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        // 권한 없이 정확 알람을 부르면 SecurityException 이다.
        if (canScheduleExact()) {
            alarmManager.setExact(AlarmManager.RTC, atMillis, pending)
        } else {
            alarmManager.set(AlarmManager.RTC, atMillis, pending)
        }
    }

    override fun cancel() {
        pendingIntent(PendingIntent.FLAG_NO_CREATE)?.let(alarmManager::cancel)
    }

    /**
     * 예약과 취소가 같은 `PendingIntent` 를 지나야 취소가 성립한다. 수신기 컴포넌트가 할 일 알림 예약과
     * 달라 요청 코드가 같아도 서로의 예약을 덮거나 지우지 않는다.
     */
    private fun pendingIntent(flag: Int): PendingIntent? = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, CalendarDayRefreshReceiver::class.java),
        flag or PendingIntent.FLAG_IMMUTABLE,
    )

    /** `canScheduleExactAlarms()` 는 API 31 부터다 — minSdk 28 이라 그 아래는 항상 참. */
    private fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
}

/**
 * 가장 이른 끝 시각(또는 자정)의 알람과 시간대 변경에 다시 그리고 다음 시각을 건다. 정확 알람 권한이 바뀌면
 * 남은 알람을 그 권한으로 다시 건다.
 */
internal class CalendarDayRefreshReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val updates = context.widgetEntryPoint().widgetUpdates()
        val job = if (intent.action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED) {
            updates.onCalendarDayWidgetsChanged()
        } else {
            updates.onCalendarDayRefresh()
        }
        job.invokeOnCompletion { pending.finish() }
    }
}
