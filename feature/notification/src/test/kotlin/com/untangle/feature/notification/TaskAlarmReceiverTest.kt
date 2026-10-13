package com.untangle.feature.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.untangle.core.deeplink.PlanLinks
import dagger.hilt.android.EntryPointAccessors
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.spyk
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TaskAlarmReceiverTest {

    private val scheduledAt = 1_780_000_000_000L
    private val context: Context = RuntimeEnvironment.getApplication()
    private val publisher = mockk<ReminderPublisher>(relaxed = true)
    private val planLinks = mockk<PlanLinks>()
    private val pending = mockk<BroadcastReceiver.PendingResult>(relaxed = true)
    private val receiver = spyk(TaskAlarmReceiver())

    @Before
    fun setUp() {
        val deps = mockk<TaskAlarmReceiver.Deps> {
            every { reminderPublisher() } returns publisher
            every { planLinks() } returns this@TaskAlarmReceiverTest.planLinks
        }
        mockkStatic(EntryPointAccessors::class)
        every { EntryPointAccessors.fromApplication(any<Context>(), TaskAlarmReceiver.Deps::class.java) } returns deps
        every { planLinks.taskIdOf(any()) } returns null
        every { receiver.goAsync() } returns pending
    }

    @After
    fun tearDown() {
        unmockkStatic(EntryPointAccessors::class)
    }

    private fun alarm(data: String?, withScheduledAt: Boolean = true) =
        Intent(context, TaskAlarmReceiver::class.java).apply {
            data?.let { setData(it.toUri()) }
            if (withScheduledAt) putExtra(EXTRA_REMINDER_SCHEDULED_AT, scheduledAt)
        }

    @Test
    fun `새 형식 data 에서 판정된 할 일 id 로 게시하고 끝나면 pending 을 닫는다`() {
        every { planLinks.taskIdOf("untangle://plan/tasks/t1".toUri()) } returns "t1"
        val onDone = slot<() -> Unit>()

        receiver.onReceive(context, alarm("untangle://plan/tasks/t1"))

        verify(exactly = 1) { receiver.goAsync() }
        verify(exactly = 1) { publisher.publishAsync("t1", scheduledAt, capture(onDone)) }
        verify(exactly = 0) { pending.finish() }
        onDone.captured()
        verify(exactly = 1) { pending.finish() }
    }

    @Test
    fun `옛 형식 data 에서 판정된 할 일 id 로 게시한다`() {
        every { planLinks.taskIdOf("untangle-reminder://task/t1".toUri()) } returns "t1"

        receiver.onReceive(context, alarm("untangle-reminder://task/t1"))

        verify(exactly = 1) { receiver.goAsync() }
        verify(exactly = 1) { publisher.publishAsync("t1", scheduledAt, any()) }
    }

    @Test
    fun `할 일 id 를 못 꺼내면 게시하지 않는다`() {
        receiver.onReceive(context, alarm("untangle://plan/tasks/t1"))

        verify(exactly = 0) { receiver.goAsync() }
        verify(exactly = 0) { publisher.publishAsync(any(), any(), any()) }
    }

    @Test
    fun `예약 시각 extra 가 없으면 게시하지 않는다`() {
        every { planLinks.taskIdOf("untangle://plan/tasks/t1".toUri()) } returns "t1"

        receiver.onReceive(context, alarm("untangle://plan/tasks/t1", withScheduledAt = false))

        verify(exactly = 0) { receiver.goAsync() }
        verify(exactly = 0) { publisher.publishAsync(any(), any(), any()) }
    }

    @Test
    fun `data 가 없으면 게시하지 않는다`() {
        every { planLinks.taskIdOf(any()) } returns "t1"

        receiver.onReceive(context, alarm(null))

        verify(exactly = 0) { receiver.goAsync() }
        verify(exactly = 0) { publisher.publishAsync(any(), any(), any()) }
    }
}
