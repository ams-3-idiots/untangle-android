package com.untangle.feature.notification

import android.app.AlarmManager
import android.content.Context
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TaskAlarmSchedulerTest {

    private val at = 1_780_000_000_000L
    private lateinit var alarmManager: AlarmManager
    private lateinit var scheduler: SystemTaskAlarmScheduler

    @Before
    fun setUp() {
        val context: Context = RuntimeEnvironment.getApplication()
        alarmManager = context.getSystemService(AlarmManager::class.java)
        scheduler = SystemTaskAlarmScheduler(context)
    }

    @Suppress("DEPRECATION")
    private fun scheduledDatas(): List<Uri?> =
        shadowOf(alarmManager).scheduledAlarms.map { shadowOf(it.operation).savedIntent.data }

    @Test
    fun `예약한 알람은 취소하면 사라진다`() {
        scheduler.schedule("t1", at)
        assertThat(scheduledDatas()).containsExactly(taskReminderUri("t1"))

        scheduler.cancel("t1")

        assertThat(scheduledDatas()).isEmpty()
    }

    @Test
    fun `같은 할 일을 다시 예약하면 알람이 하나만 남는다`() {
        scheduler.schedule("t1", at)
        scheduler.schedule("t1", at + 60_000L)

        assertThat(scheduledDatas()).containsExactly(taskReminderUri("t1"))
    }

    @Test
    fun `요청 코드가 같은 다른 할 일의 알람은 서로를 취소하지 않는다`() {
        assertThat("Aa".hashCode()).isEqualTo("BB".hashCode())
        scheduler.schedule("Aa", at)
        scheduler.schedule("BB", at)

        scheduler.cancel("Aa")

        assertThat(scheduledDatas()).containsExactly(taskReminderUri("BB"))
    }
}
