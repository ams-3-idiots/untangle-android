package com.untangle.feature.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import com.google.common.truth.Truth.assertThat
import com.untangle.core.deeplink.PlanLinks
import io.mockk.every
import io.mockk.mockk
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
    private lateinit var context: Context
    private lateinit var alarmManager: AlarmManager
    private lateinit var scheduler: SystemTaskAlarmScheduler

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        alarmManager = context.getSystemService(AlarmManager::class.java)
        val planLinks = mockk<PlanLinks>()
        every { planLinks.alarmUri(any()) } answers { "test-new://alarm/${firstArg<String>()}".toUri() }
        every { planLinks.legacyAlarmUri(any()) } answers { "test-old://alarm/${firstArg<String>()}".toUri() }
        scheduler = SystemTaskAlarmScheduler(context, planLinks)
    }

    private fun plant(uri: Uri, taskId: String) {
        val pending = PendingIntent.getBroadcast(
            context,
            taskId.hashCode(),
            Intent(context, TaskAlarmReceiver::class.java).setData(uri).putExtra(EXTRA_REMINDER_SCHEDULED_AT, at),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
    }

    @Suppress("DEPRECATION")
    private fun scheduledDatas(): List<Uri?> =
        shadowOf(alarmManager).scheduledAlarms.map { shadowOf(it.operation).savedIntent.data }

    @Test
    fun `새 URI 로 예약한 알람은 취소하면 사라진다`() {
        scheduler.schedule("t1", at)
        assertThat(scheduledDatas()).containsExactly("test-new://alarm/t1".toUri())

        scheduler.cancel("t1")

        assertThat(scheduledDatas()).isEmpty()
    }

    @Test
    fun `예약은 옛 URI 알람을 취소한 뒤 새 URI 로 예약한다`() {
        plant("test-old://alarm/t1".toUri(), "t1")

        scheduler.schedule("t1", at)

        assertThat(scheduledDatas()).containsExactly("test-new://alarm/t1".toUri())
    }

    @Test
    fun `취소는 새 URI 와 옛 URI 알람을 모두 취소한다`() {
        plant("test-new://alarm/t1".toUri(), "t1")
        plant("test-old://alarm/t1".toUri(), "t1")
        assertThat(scheduledDatas()).hasSize(2)

        scheduler.cancel("t1")

        assertThat(scheduledDatas()).isEmpty()
    }

    @Test
    fun `요청 코드가 같은 다른 할 일의 알람은 서로를 취소하지 않는다`() {
        assertThat("Aa".hashCode()).isEqualTo("BB".hashCode())
        plant("test-old://alarm/BB".toUri(), "BB")
        scheduler.schedule("Aa", at)

        scheduler.cancel("Aa")

        assertThat(scheduledDatas()).containsExactly("test-old://alarm/BB".toUri())
    }
}
