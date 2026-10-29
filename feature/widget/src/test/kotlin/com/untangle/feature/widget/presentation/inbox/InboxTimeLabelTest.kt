package com.untangle.feature.widget.presentation.inbox

import android.content.Context
import android.content.res.Configuration
import java.util.Locale
import android.text.format.DateFormat
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.feature.widget.presentation.inbox.component.inboxTimeLabel
import java.time.LocalTime
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

// `@Config(sdk = [34])`: Robolectric 4.14.1 supports SDK <= 35 while `compileSdk` is 37 —
// booting the default fails.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InboxTimeLabelTest {

    private val context = ApplicationProvider.getApplicationContext<Context>().let {
        it.createConfigurationContext(Configuration(it.resources.configuration).apply { setLocale(Locale.KOREA) })
    }

    @Test
    fun `German app locale formats time in 24 hours even when process locale is Korean`() {
        val german = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
            setLocale(Locale.GERMANY)
        })
        assertThat(german.inboxTimeLabel(at(14, 5))).isEqualTo("14:05")
    }


    /** 앱 Inbox 카드의 알림 칩과 같은 formatClock 표기여야 한다. */
    @Test
    fun inboxTimeLabel_writesMorningAndAfternoonInTwelveHourForm() {
        assertThat(context.inboxTimeLabel(at(9, 0))).isEqualTo("오전 9:00")
        assertThat(context.inboxTimeLabel(at(14, 0))).isEqualTo("오후 2:00")
        assertThat(context.inboxTimeLabel(at(19, 5))).isEqualTo("오후 7:05")
    }

    @Test
    fun inboxTimeLabel_writesTwelve_atBothMidnightAndNoon() {
        // 0 시와 12 시를 나머지 연산 그대로 쓰면 "오전 0:00" 이 된다.
        assertThat(context.inboxTimeLabel(at(0, 30))).isEqualTo("오전 12:30")
        assertThat(context.inboxTimeLabel(at(12, 30))).isEqualTo("오후 12:30")
    }

    @Test
    fun inboxTimeLabel_ignoresTheDeviceTwentyFourHourSetting() {
        ShadowSettings.set24HourTimeFormat(true)
        assertThat(DateFormat.is24HourFormat(context)).isTrue()

        // 앱 안의 알림 칩과 같은 표기여야 같은 할 일의 시각이 두 자리에서 다르게 읽히지 않는다.
        assertThat(context.inboxTimeLabel(at(23, 59))).isEqualTo("오후 11:59")
    }

    @Test
    fun `unsupported app language uses English fallback time instead of Korean`() {
        val unsupported = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
            setLocale(Locale.FRANCE)
        })
        assertThat(unsupported.inboxTimeLabel(at(14, 5)).replace('\u202f', ' ')).isEqualTo("2:05 PM")
    }

    private fun at(hour: Int, minute: Int): LocalTime = LocalTime.of(hour, minute)
}
