package com.untangle.feature.todo.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.database.dao.EngagementDao
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class EditingActivityRepositoryTest {

    private val dao: EngagementDao = mockk(relaxed = true)
    private val crashReporter: CrashReporter = mockk(relaxed = true)
    private val repository = EditingActivityRepository(dao, crashReporter)

    @Test
    fun `열려 있으면 editing을 켜고 아니면 끈다`() = runTest {
        repository.setEditing(true)
        repository.setEditing(false)

        coVerify(exactly = 1) { dao.setActivity("todo_sheet", "editing") }
        coVerify(exactly = 1) { dao.clearActivity("todo_sheet") }
    }

    @Test
    fun `쓰기가 실패해도 던지지 않고 기록만 남긴다`() = runTest {
        coEvery { dao.setActivity(any(), any()) } throws IOException()

        repository.setEditing(true)

        verify { crashReporter.recordException(any()) }
    }
}
