package com.untangle.feature.login.data.repository

import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.datastore.install.InstallPreferencesDataSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

class SampleTaskSeederTest {

    private val taskDao: TaskDao = mockk(relaxed = true)
    private val transactions: TransactionRunner = mockk()
    private val install: InstallPreferencesDataSource = mockk(relaxed = true)
    private val context: Context = mockk {
        every { getString(any()) } returns "문구"
    }

    // 서울 19:00 — 논리적 하루 경계(04:00)와 멀어 날짜가 흔들리지 않는다.
    private val clock = Clock.fixed(Instant.parse("2026-09-30T10:00:00Z"), ZoneId.of("Asia/Seoul"))
    private val seeder = SampleTaskSeeder(taskDao, transactions, install, context, clock)

    private val inserted = mutableListOf<TaskEntity>()

    @Before
    fun setUp() {
        coEvery { transactions.run<Any?>(any()) } coAnswers { firstArg<suspend () -> Any?>().invoke() }
        coEvery { taskDao.insertIfAbsent(capture(inserted)) } returns 1L
        coEvery { taskDao.nextSortOrder(null) } returnsMany listOf(1024L, 2048L, 3072L)
        coEvery { taskDao.nextSortOrder("sample-split") } returnsMany listOf(1L, 2L, 3L)
    }

    @Test
    fun `완료 대기를 삽입보다 먼저 기록한다`() = runTest {
        seeder.seed()

        coVerifyOrder {
            install.armOnboardingCompletion(NOW, TODAY)
            taskDao.insertIfAbsent(any())
        }
    }

    @Test
    fun `삽입이 실패해도 완료 대기는 기록돼 있다`() = runTest {
        coEvery { taskDao.insertIfAbsent(any()) } throws IllegalStateException("db")

        runCatching { seeder.seed() }

        coVerify(exactly = 1) { install.armOnboardingCompletion(NOW, TODAY) }
    }

    @Test
    fun `고정 id 6개를 설명용 표식과 저장 시점의 날짜·시각으로 넣는다`() = runTest {
        seeder.seed()

        assertThat(inserted.map { it.id }).containsExactly(
            "sample-split",
            "sample-split-1",
            "sample-split-2",
            "sample-split-3",
            "sample-reminder",
            "sample-widget",
        ).inOrder()
        assertThat(inserted.all { it.isSample }).isTrue()
        assertThat(inserted.all { it.remindAt == null && it.reminderMinutesBefore == null }).isTrue()
        assertThat(inserted.map { it.plannedFor }.toSet()).containsExactly(TODAY)
        assertThat(inserted.map { it.createdAt }.toSet()).containsExactly(NOW)
        assertThat(inserted.map { it.updatedAt }.toSet()).containsExactly(NOW)

        val byId = inserted.associateBy { it.id }
        assertThat(inserted.filter { it.parentId != null }.map { it.parentId }.toSet())
            .containsExactly("sample-split")
        assertThat(byId.getValue("sample-split").estimatedMinutes).isEqualTo(5)
        assertThat(byId.getValue("sample-reminder").estimatedMinutes).isEqualTo(25)
        assertThat(byId.getValue("sample-widget").estimatedMinutes).isEqualTo(1)
        assertThat(inserted.filter { it.memo != null }.map { it.id }).containsExactly("sample-widget")
        // 홈은 sort_order 오름차순이다 — 1번이 맨 위.
        assertThat(listOf("sample-split", "sample-reminder", "sample-widget").map { byId.getValue(it).sortOrder })
            .isInStrictOrder()
        assertThat((1..3).map { byId.getValue("sample-split-$it").sortOrder }).containsExactly(1L, 2L, 3L).inOrder()
    }

    @Test
    fun `재시도해도 행이 늘지 않도록 insertIfAbsent만 쓴다`() = runTest {
        seeder.seed()

        coVerify(exactly = 0) { taskDao.upsert(any()) }
        coVerify(exactly = 6) { taskDao.insertIfAbsent(any()) }
    }

    private companion object {
        const val NOW = "2026-09-30T10:00:00.000Z"
        const val TODAY = "2026-09-30"
    }
}
