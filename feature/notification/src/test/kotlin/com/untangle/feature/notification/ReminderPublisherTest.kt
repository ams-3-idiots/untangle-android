package com.untangle.feature.notification

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.cache.StoreResetException
import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import io.mockk.Called
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.IOException
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

private class RecordingNotifier : ReminderNotifier {
    val posted = mutableListOf<Triple<String, String, Instant>>()

    val sampleFlags = mutableListOf<Boolean>()

    val starts = mutableListOf<ReminderStart?>()

    var enabled = true

    override fun notify(
        taskId: String,
        title: String,
        remindAt: Instant,
        start: ReminderStart?,
        isSample: Boolean,
    ): Boolean {
        if (!enabled) return false
        posted += Triple(taskId, title, remindAt)
        starts += start
        sampleFlags += isSample
        return true
    }
}

private class RecordingAnalytics : AnalyticsHelper {
    val events = mutableListOf<String>()
    val params = mutableListOf<Map<String, Any?>>()

    override fun logEvent(type: String, params: Map<String, Any?>) {
        events += type
        this.params += params
    }

    override fun setUserId(id: String?) = Unit

    override fun setUserProperty(name: String, value: String?) = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
class ReminderPublisherTest {

    private val dao: TaskDao = mockk()
    private val notifier = RecordingNotifier()
    private val analytics = RecordingAnalytics()
    private val crashReporter = mockk<CrashReporter>(relaxed = true)

    private val past = Instant.now().minusSeconds(3600).toUtcIsoMillis()

    @Test
    fun `활성인 행은 한 번 게시되고 reminder_shown 도 한 번이다`() = runTest {
        stored(task())

        publisher().publish("t1", Instant.parse(past).toEpochMilli())

        assertThat(notifier.posted)
            .containsExactly(Triple("t1", "할 일", Instant.parse(past)))
        assertThat(analytics.events).containsExactly("reminder_shown")
        assertThat(analytics.params.single()["is_sample"]).isEqualTo(false)
        assertThat(notifier.sampleFlags).containsExactly(false)
    }

    @Test
    fun `샘플 행의 게시는 알림과 reminder_shown 에 is_sample true 를 싣는다`() = runTest {
        stored(task(isSample = true))

        publisher().publish("t1", Instant.parse(past).toEpochMilli())

        assertThat(notifier.sampleFlags).containsExactly(true)
        assertThat(analytics.params.single()["is_sample"]).isEqualTo(true)
    }

    @Test
    fun `샘플 행의 알림 차단은 reminder_blocked 에 is_sample true 를 싣는다`() = runTest {
        stored(task(isSample = true))
        notifier.enabled = false

        publisher().publish("t1", Instant.parse(past).toEpochMilli())

        assertThat(analytics.events).containsExactly("reminder_blocked")
        assertThat(analytics.params.single()["is_sample"]).isEqualTo(true)
    }

    @Test
    fun `완료된 행은 게시되지 않는다`() = runTest {
        stored(task(status = "done"))

        publisher().publish("t1", Instant.parse(past).toEpochMilli())

        assertThat(notifier.posted).isEmpty()
        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `보관된 행은 게시되지 않는다`() = runTest {
        stored(task(status = "archived"))

        publisher().publish("t1", Instant.parse(past).toEpochMilli())

        assertThat(notifier.posted).isEmpty()
        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `삭제된 행은 게시되지 않는다`() = runTest {
        // soft delete 가드가 걸린 `getTask` 는 삭제된 행을 null 로 준다.
        stored(null)

        publisher().publish("t1", Instant.parse(past).toEpochMilli())

        assertThat(notifier.posted).isEmpty()
        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `게시되는 제목은 예약 시점이 아니라 지금 저장된 제목이다`() = runTest {
        stored(task(title = "고친 제목"))

        publisher().publish("t1", Instant.parse(past).toEpochMilli())

        assertThat(notifier.posted)
            .containsExactly(Triple("t1", "고친 제목", Instant.parse(past)))
    }

    @Test
    fun `알림 차단은 게시 성공으로 집계하지 않는다`() = runTest {
        stored(task())
        notifier.enabled = false
        publisher().publish("t1", Instant.parse(past).toEpochMilli())
        assertThat(notifier.posted).isEmpty()
        assertThat(analytics.events).containsExactly("reminder_blocked")
    }

    @Test
    fun `수정 전 예약의 늦은 브로드캐스트는 새 예약으로 게시하지 않는다`() = runTest {
        stored(task())
        publisher().publish("t1", Instant.parse(past).minusSeconds(3600).toEpochMilli())
        assertThat(notifier.posted).isEmpty()
        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `같은 날 30분 뒤 시작은 간격 30에 내일이 아니다`() = runTest {
        val start = startOf(remindAt = "2026-10-06T14:30:00Z", plannedFor = "2026-10-06", plannedTime = "15:00")

        assertThat(start).isEqualTo(ReminderStart(LocalTime.of(15, 0), 30, isTomorrow = false))
    }

    @Test
    fun `알림이 시작 시각과 같으면 간격은 0이다`() = runTest {
        val start = startOf(remindAt = "2026-10-06T15:00:00Z", plannedFor = "2026-10-06", plannedTime = "15:00")

        assertThat(start).isEqualTo(ReminderStart(LocalTime.of(15, 0), 0, isTomorrow = false))
    }

    @Test
    fun `하루 일찍 알림은 1440이고 시작일이 다음 날이면 내일이다`() = runTest {
        val start = startOf(remindAt = "2026-10-06T09:00:00Z", plannedFor = "2026-10-07", plannedTime = "09:00")

        assertThat(start).isEqualTo(ReminderStart(LocalTime.of(9, 0), 1440, isTomorrow = true))
    }

    @Test
    fun `23시 50분 알림의 00시 20분 시작은 자정을 넘겨 내일이다`() = runTest {
        val start = startOf(remindAt = "2026-10-06T23:50:00Z", plannedFor = "2026-10-07", plannedTime = "00:20")

        assertThat(start).isEqualTo(ReminderStart(LocalTime.of(0, 20), 30, isTomorrow = true))
    }

    @Test
    fun `날짜 판정과 시작 시각은 UTC가 아니라 시계의 zone을 쓴다`() = runTest {
        val seoul = ZoneId.of("Asia/Seoul")

        val start = startOf(
            remindAt = "2026-10-06T15:30:00Z",
            plannedFor = "2026-10-08",
            plannedTime = "00:30",
            clock = clockAt("2026-10-06T15:30:00Z", seoul),
        )

        // 서울은 7일 00:30이라 8일이 내일이다(UTC 달력이면 6일이다).
        assertThat(start).isEqualTo(ReminderStart(LocalTime.of(0, 30), 1440, isTomorrow = true))
    }

    @Test
    fun `시작 시각이 없거나 날짜만 있거나 깨졌으면 null이다`() = runTest {
        val remindAt = "2026-10-06T14:30:00Z"

        assertThat(startOf(remindAt, plannedFor = null, plannedTime = null)).isNull()
        assertThat(startOf(remindAt, plannedFor = "2026-10-06", plannedTime = null)).isNull()
        assertThat(startOf(remindAt, plannedFor = null, plannedTime = "15:00")).isNull()
        assertThat(startOf(remindAt, plannedFor = "2026-10-06", plannedTime = "25:99")).isNull()
        assertThat(startOf(remindAt, plannedFor = "내일", plannedTime = "15:00")).isNull()
    }

    @Test
    fun `간격은 0부터 1440까지만 인정한다`() = runTest {
        val remindAt = "2026-10-06T09:00:00Z"

        assertThat(startOf(remindAt, "2026-10-06", "08:59")).isNull()
        assertThat(startOf(remindAt, "2026-10-06", "09:00")?.leadMinutes).isEqualTo(0)
        assertThat(startOf(remindAt, "2026-10-07", "09:00")?.leadMinutes).isEqualTo(1440)
        assertThat(startOf(remindAt, "2026-10-07", "09:01")).isNull()
    }

    @Test
    fun `알림 시각의 초는 버리고 분 단위로 간격을 센다`() = runTest {
        val start = startOf(remindAt = "2026-10-06T09:00:45Z", plannedFor = "2026-10-06", plannedTime = "09:30")

        assertThat(start?.leadMinutes).isEqualTo(30)
    }

    @Test
    fun `시작 시각이 있어도 게시 시각과 reservation_id 는 remind_at 그대로다`() = runTest {
        val remindAt = Instant.parse("2026-10-06T14:30:00Z")
        stored(task(remindAt = remindAt.toUtcIsoMillis(), plannedFor = "2026-10-06", plannedTime = "15:00"))

        publisher(clockAt("2026-10-06T14:30:00Z")).publish("t1", remindAt.toEpochMilli())

        assertThat(notifier.posted).containsExactly(Triple("t1", "할 일", remindAt))
        assertThat(analytics.params.single()["reservation_id"])
            .isEqualTo(reminderReservationId("t1", remindAt.toUtcIsoMillis()))
    }

    @Test
    fun `물리 초기화 실패는 기록하고 알림과 계측 없이 완료 콜백을 부른다`() = runTest {
        val failure = StoreResetException(IOException("reset failed"))
        coEvery { dao.getTask("t1") } throws failure
        val notifier = mockk<ReminderNotifier>(relaxed = true)
        val analytics = mockk<AnalyticsHelper>(relaxed = true)
        val onDone = mockk<() -> Unit>(relaxed = true)
        val publisher = ReminderPublisher(dao, notifier, analytics, backgroundScope, crashReporter)

        publisher.publishAsync("t1", Instant.parse(past).toEpochMilli(), onDone)
        runCurrent()

        verify(exactly = 1) { crashReporter.recordException(failure) }
        verify(exactly = 1) { onDone() }
        verify { notifier wasNot Called }
        verify { analytics wasNot Called }
    }

    @Test
    fun `다른 게시 실패는 완료 콜백 뒤 기록 없이 전파한다`() {
        for (failure in listOf(IOException("disk"), IllegalStateException("invalid state"))) {
            coEvery { dao.getTask("t1") } throws failure
            val onDone = mockk<() -> Unit>(relaxed = true)

            val thrown = runCatching {
                runTest {
                    ReminderPublisher(dao, notifier, analytics, this, crashReporter)
                        .publishAsync("t1", Instant.parse(past).toEpochMilli(), onDone)
                    runCurrent()
                }
            }.exceptionOrNull()

            assertThat(thrown).isSameInstanceAs(failure)
            verify(exactly = 1) { onDone() }
        }
        verify(exactly = 0) { crashReporter.recordException(any()) }
        assertThat(notifier.posted).isEmpty()
        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `게시 취소는 완료 콜백 뒤 기록 없이 코루틴을 취소한다`() = runTest {
        val failure = CancellationException("cancelled")
        coEvery { dao.getTask("t1") } throws failure
        val onDone = mockk<() -> Unit>(relaxed = true)
        ReminderPublisher(dao, notifier, analytics, this, crashReporter)
            .publishAsync("t1", Instant.parse(past).toEpochMilli(), onDone)
        val publishJob = checkNotNull(coroutineContext[Job]).children.single()
        var completionCause: Throwable? = null
        publishJob.invokeOnCompletion { completionCause = it }

        runCurrent()

        assertThat(publishJob.isCancelled).isTrue()
        assertThat(completionCause).isSameInstanceAs(failure)
        verify(exactly = 1) { onDone() }
        verify(exactly = 0) { crashReporter.recordException(any()) }
        assertThat(notifier.posted).isEmpty()
        assertThat(analytics.events).isEmpty()
    }

    private fun clockAt(instant: String, zone: ZoneId = ZoneOffset.UTC): Clock =
        Clock.fixed(Instant.parse(instant), zone)

    private suspend fun TestScope.startOf(
        remindAt: String,
        plannedFor: String?,
        plannedTime: String?,
        clock: Clock = clockAt(remindAt),
    ): ReminderStart? {
        val at = Instant.parse(remindAt)
        notifier.starts.clear()
        stored(task(remindAt = at.toUtcIsoMillis(), plannedFor = plannedFor, plannedTime = plannedTime))
        publisher(clock).publish("t1", at.toEpochMilli())
        return notifier.starts.single()
    }

    private fun TestScope.publisher(clock: Clock = Clock.systemDefaultZone()) =
        ReminderPublisher(dao, notifier, analytics, backgroundScope, crashReporter, clock)

    private fun stored(row: TaskEntity?) {
        coEvery { dao.getTask("t1") } returns row
    }

    private fun task(
        title: String = "할 일",
        status: String = "active",
        isSample: Boolean = false,
        remindAt: String = past,
        plannedFor: String? = null,
        plannedTime: String? = null,
    ) = TaskEntity(
        id = "t1",
        title = title,
        status = status,
        sortOrder = 1024,
        createdAt = past,
        updatedAt = past,
        // 알람이 울린 시점이라 예약 시각은 이미 과거다.
        remindAt = remindAt,
        plannedFor = plannedFor,
        plannedTime = plannedTime,
        isSample = isSample,
    )
}
