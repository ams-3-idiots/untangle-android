package com.untangle.feature.notification

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant

private class RecordingNotifier : ReminderNotifier {
    val posted = mutableListOf<Triple<String, String, Instant>>()

    val sampleFlags = mutableListOf<Boolean>()

    var enabled = true

    override fun notify(taskId: String, title: String, remindAt: Instant, isSample: Boolean): Boolean {
        if (!enabled) return false
        posted += Triple(taskId, title, remindAt)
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

    private fun TestScope.publisher() =
        ReminderPublisher(dao, notifier, analytics, backgroundScope)

    private fun stored(row: TaskEntity?) {
        coEvery { dao.getTask("t1") } returns row
    }

    private fun task(
        title: String = "할 일",
        status: String = "active",
        isSample: Boolean = false,
    ) = TaskEntity(
        id = "t1",
        title = title,
        status = status,
        sortOrder = 1024,
        createdAt = past,
        updatedAt = past,
        // 알람이 울린 시점이라 예약 시각은 이미 과거다.
        remindAt = past,
        isSample = isSample,
    )
}
