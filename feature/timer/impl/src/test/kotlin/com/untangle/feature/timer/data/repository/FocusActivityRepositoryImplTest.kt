package com.untangle.feature.timer.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.database.dao.EngagementDao
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class FocusActivityRepositoryImplTest {

    private val dao: EngagementDao = mockk(relaxed = true)
    private val crashReporter: CrashReporter = mockk(relaxed = true)
    private val repository = FocusActivityRepositoryImpl(dao, crashReporter)

    @Test
    fun `진행 중이면 focusing을 켜고 아니면 끈다`() = runTest {
        repository.setFocusing(true)
        repository.setFocusing(false)

        coVerify(exactly = 1) { dao.setActivity("timer_session", "focusing") }
        coVerify(exactly = 1) { dao.clearActivity("timer_session") }
    }

    @Test
    fun `쓰기가 실패해도 던지지 않고 기록만 남긴다`() = runTest {
        coEvery { dao.setActivity(any(), any()) } throws IOException()

        repository.setFocusing(true)

        verify { crashReporter.recordException(any()) }
    }
}
