package com.untangle.feature.plan.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.database.dao.EngagementDao
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class PlanEngagementRepositoryTest {

    private val dao: EngagementDao = mockk(relaxed = true)
    private val crashReporter: CrashReporter = mockk(relaxed = true)
    private val repository = PlanEngagementRepository(dao, crashReporter)

    @Test
    fun `열려 있으면 editing을 켜고 아니면 끈다`() = runTest {
        repository.setEditing(true)
        repository.setEditing(false)

        coVerify(exactly = 1) { dao.setActivity("plan_sheet", "editing") }
        coVerify(exactly = 1) { dao.clearActivity("plan_sheet") }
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
