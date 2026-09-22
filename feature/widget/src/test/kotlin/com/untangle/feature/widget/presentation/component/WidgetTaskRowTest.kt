package com.untangle.feature.widget.presentation.component

import android.content.Context
import android.text.format.DateFormat
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

// `@Config(sdk = [34])`: Robolectric 4.14.1 supports SDK <= 35 while `compileSdk` is 36 —
// booting the default fails.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetTaskRowTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    /** 앱 홈 카드의 알림 칩(`todo_reminder_time_am`·`_pm`)과 글자 그대로 같은 표기여야 한다. */
    @Test
    fun widgetTimeLabel_writesMorningAndAfternoonInTwelveHourForm() {
        assertThat(context.widgetTimeLabel(at(9, 0))).isEqualTo("오전 9:00")
        assertThat(context.widgetTimeLabel(at(14, 0))).isEqualTo("오후 2:00")
        assertThat(context.widgetTimeLabel(at(19, 5))).isEqualTo("오후 7:05")
    }

    @Test
    fun widgetTimeLabel_writesTwelve_atBothMidnightAndNoon() {
        // 0 시와 12 시를 나머지 연산 그대로 쓰면 "오전 0:00" 이 된다.
        assertThat(context.widgetTimeLabel(at(0, 30))).isEqualTo("오전 12:30")
        assertThat(context.widgetTimeLabel(at(12, 30))).isEqualTo("오후 12:30")
    }

    @Test
    fun widgetTimeLabel_ignoresTheDeviceTwentyFourHourSetting() {
        ShadowSettings.set24HourTimeFormat(true)
        assertThat(DateFormat.is24HourFormat(context)).isTrue()

        // 앱 안의 알림 칩과 같은 표기여야 같은 할 일의 시각이 두 자리에서 다르게 읽히지 않는다.
        assertThat(context.widgetTimeLabel(at(23, 59))).isEqualTo("오후 11:59")
    }

    private fun at(hour: Int, minute: Int): Instant =
        LocalDateTime.of(2026, 6, 1, hour, minute).atZone(ZoneId.systemDefault()).toInstant()
}
