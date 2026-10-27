package com.untangle.feature.widget.presentation.calendarday

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.LocalTime
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import com.untangle.feature.widget.presentation.WidgetLayout
import com.untangle.feature.widget.presentation.fittingRowCount

// `@Config(sdk = [34])`: Robolectric 4.14.1 supports SDK <= 35 while `compileSdk` is 37 —
// booting the default fails.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalendarDayWidgetTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    @Test
    fun timeLabel_isTwentyFourHour_regardlessOfLanguageAndDeviceSetting() {
        assertThat(calendarDayTimeLabel(LocalTime.of(13, 0))).isEqualTo("13:00")
        assertThat(calendarDayTimeLabel(LocalTime.of(9, 5))).isEqualTo("09:05")
    }

    @Test
    fun layout_isWideOnlyFromAThreeCellWidthThatFitsTheTitles() {
        assertThat(calendarDayLayoutFor(168.dp)).isEqualTo(WidgetLayout.Compact)
        // 5열 Pixel 런처(셀 57.8dp, 간격 15.3dp)가 주는 3셀 폭 — 넓은 배치면 제목이 잘린다.
        assertThat(calendarDayLayoutFor(204.dp)).isEqualTo(WidgetLayout.Compact)
        assertThat(calendarDayLayoutFor(230.dp)).isEqualTo(WidgetLayout.Wide)
        assertThat(calendarDayLayoutFor(256.dp)).isEqualTo(WidgetLayout.Wide)
    }

    @Test
    fun fittingRowCount_neverClipsTheLastRow_andShrinksWithTheFont() {
        // 시안의 넓은 배치 목록: 블록 28dp 다섯 줄과 사이 6dp 넷.
        assertThat(CalendarDayMetrics(1f).fittingRowCount(listHeight = 164.dp, rowCount = 9)).isEqualTo(5)
        assertThat(CalendarDayMetrics(1f).fittingRowCount(listHeight = 163.dp, rowCount = 9)).isEqualTo(4)
        assertThat(CalendarDayMetrics(1f).fittingRowCount(listHeight = 164.dp, rowCount = 2)).isEqualTo(2)
        assertThat(CalendarDayMetrics(1.5f).fittingRowCount(listHeight = 164.dp, rowCount = 9)).isLessThan(5)
    }

    @Test
    fun refreshAlarm_doesNotReplaceOrCancel_anotherComponentsAlarmWithTheSameRequestCode() {
        val other = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, OtherReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        alarmManager.set(AlarmManager.RTC_WAKEUP, 1_000L, other)
        val refresh = SystemCalendarDayRefreshAlarm(context)

        refresh.schedule(2_000L)
        assertThat(shadowOf(alarmManager).scheduledAlarms).hasSize(2)

        refresh.cancel()
        assertThat(shadowOf(alarmManager).scheduledAlarms.map { it.operation }).containsExactly(other)
    }

    @Test
    fun refreshAlarm_keepsOnlyTheLatestTime_whenRescheduled() {
        val refresh = SystemCalendarDayRefreshAlarm(context)

        refresh.schedule(2_000L)
        refresh.schedule(3_000L)

        assertThat(shadowOf(alarmManager).scheduledAlarms.map { it.triggerAtTime }).containsExactly(3_000L)
    }

    /** 할 일 알림 예약의 대역 — 다른 수신기 컴포넌트를 가리키는 같은 요청 코드의 예약. */
    private class OtherReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = Unit
    }
}
