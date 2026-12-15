package com.untangle.feature.plan.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.database.dao.EngagementDao
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class PlanEngagementRepositoryImplTest {

    private val dao: EngagementDao = mockk(relaxed = true)
    private val crashReporter: CrashReporter = mockk(relaxed = true)
    private val repository = PlanEngagementRepositoryImpl(dao, crashReporter)

    @Test
    fun `열려 있으면 editing을 켜고 아니면 끈다`() = runTest {
        repository.setEditing(true)
        repository.setEditing(false)

        val source = slot<String>()
        coVerify(exactly = 1) { dao.setActivity(capture(source), "editing") }
        coVerify(exactly = 1) { dao.clearActivity(source.captured) }
        assertThat(source.captured).startsWith("plan_sheet:")
    }

    @Test
    fun `인스턴스마다 다른 source로 쓴다`() = runTest {
        val other = PlanEngagementRepositoryImpl(dao, crashReporter)
        repository.setEditing(true)
        other.setEditing(true)

        val sources = mutableListOf<String>()
        coVerify(exactly = 2) { dao.setActivity(capture(sources), "editing") }
        assertThat(sources.toSet()).hasSize(2)
    }

    @Test
    fun `쓰기가 실패해도 던지지 않고 기록만 남긴다`() = runTest {
        coEvery { dao.setActivity(any(), any()) } throws IOException()

        repository.setEditing(true)

        verify { crashReporter.recordException(any()) }
    }

    @Test
    fun `오늘 조회는 날짜와 새 이벤트 id로 남긴다`() = runTest {
        repository.recordTodayTasksViewed("2026-11-02")

        coVerify { dao.recordTodayTasksViewed("2026-11-02", match { it.length == 36 }, match { it.endsWith("Z") }) }
    }
}
