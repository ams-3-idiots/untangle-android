package com.untangle.feature.login.data.repository

import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.datastore.install.InstallPreferencesDataSource
import com.untangle.feature.login.data.local.OnboardingPreferencesDataSource
import com.untangle.feature.login.domain.model.SampleTask
import com.untangle.feature.login.domain.model.SampleTaskText
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

class SampleTaskRepositoryImplTest {

    private val taskDao: TaskDao = mockk(relaxed = true)
    private val transactions: TransactionRunner = mockk()
    private val install: InstallPreferencesDataSource = mockk(relaxed = true)
    private val onboarding: OnboardingPreferencesDataSource = mockk(relaxed = true)
    private val context: Context = mockk {
        every { getString(any()) } returns "문구"
    }

    // 서울 19:00 — 논리적 하루 경계(자정)와 멀어 날짜가 흔들리지 않는다.
    private val clock = Clock.fixed(Instant.parse("2026-09-30T10:00:00Z"), ZoneId.of("Asia/Seoul"))
    private lateinit var repository: SampleTaskRepositoryImpl

    private val inserted = mutableListOf<TaskEntity>()
    private var inTransaction = false
    private var insertedInTransaction = true

    private val tasks = listOf(
        SampleTask("sample-split", SampleTaskText.SPLIT_TITLE, estimatedMinutes = 10),
        SampleTask("sample-widget", SampleTaskText.WIDGET_TITLE, estimatedMinutes = 15, memo = SampleTaskText.WIDGET_MEMO),
    )

    @Before
    fun setUp() {
        mockkStatic(Clock::class)
        every { Clock.systemDefaultZone() } returns clock
        repository = SampleTaskRepositoryImpl(taskDao, transactions, install, onboarding, context)
        coEvery { transactions.run<Any?>(any()) } coAnswers {
            inTransaction = true
            try {
                firstArg<suspend () -> Any?>().invoke()
            } finally {
                inTransaction = false
            }
        }
        coEvery { taskDao.insertIfAbsent(capture(inserted)) } coAnswers {
            insertedInTransaction = insertedInTransaction && inTransaction
            1L
        }
        coEvery { taskDao.nextSortOrder(null) } returnsMany listOf(1024L, 2048L)
    }

    @After
    fun tearDown() {
        unmockkStatic(Clock::class)
    }

    @Test
    fun `완료 대기를 저장 시점의 시각과 논리적 오늘로 기록한다`() = runTest {
        repository.armOnboardingCompletion()

        coVerifyOrder {
            install.recordSampleSeededDay(TODAY)
            onboarding.arm(NOW)
        }
    }

    @Test
    fun `넘긴 목록을 설명용 표식과 저장 시각으로 날짜 없는 상위 행에 심는다`() = runTest {
        repository.insertSampleTasks(tasks)

        assertThat(inserted.map { it.id }).containsExactly("sample-split", "sample-widget").inOrder()
        assertThat(inserted.all { it.isSample }).isTrue()
        assertThat(inserted.all { it.remindAt == null && it.reminderMinutesBefore == null }).isTrue()
        assertThat(inserted.all { it.plannedFor == null && it.parentId == null }).isTrue()
        assertThat(inserted.map { it.createdAt }.toSet()).containsExactly(NOW)
        assertThat(inserted.map { it.updatedAt }.toSet()).containsExactly(NOW)
        assertThat(inserted.map { it.estimatedMinutes }).containsExactly(10, 15).inOrder()
        assertThat(inserted.filter { it.memo != null }.map { it.id }).containsExactly("sample-widget")
        assertThat(inserted.map { it.sortOrder }).containsExactly(1024L, 2048L).inOrder()
    }

    @Test
    fun `재시도해도 행이 늘지 않도록 insertIfAbsent만 쓴다`() = runTest {
        repository.insertSampleTasks(tasks)

        coVerify(exactly = 0) { taskDao.upsert(any()) }
        coVerify(exactly = 2) { taskDao.insertIfAbsent(any()) }
    }

    @Test
    fun `삽입은 한 트랜잭션 안에서 한다`() = runTest {
        repository.insertSampleTasks(tasks)

        coVerify(exactly = 1) { transactions.run<Any?>(any()) }
        assertThat(insertedInTransaction).isTrue()
    }

    private companion object {
        const val NOW = "2026-09-30T10:00:00.000Z"
        const val TODAY = "2026-09-30"
    }
}
