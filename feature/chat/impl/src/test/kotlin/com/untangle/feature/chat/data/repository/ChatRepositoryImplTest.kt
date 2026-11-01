package com.untangle.feature.chat.data.repository

import com.untangle.feature.chat.data.local.ChatProposalResultEntity
import com.untangle.feature.chat.domain.model.ProposalResult
import com.untangle.feature.chat.domain.model.ProposalChange
import com.untangle.feature.chat.domain.model.ProposalType
import com.untangle.feature.chat.domain.model.TaskProposal
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.tti.TtiStage
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.core.common.time.logicalToday
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.database.TaskFlushResult
import com.untangle.core.database.TaskFlusher
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.data.local.ChatDao
import com.untangle.feature.chat.data.local.ChatDatabase
import com.untangle.feature.chat.data.local.ChatMessageEntity
import com.untangle.feature.chat.data.local.ChatPointerEntity
import com.untangle.feature.chat.data.remote.datasource.ChatRemoteDataSource
import com.untangle.feature.chat.data.remote.dto.AnswerRequestDto
import com.untangle.feature.chat.data.remote.dto.ChatRequestDto
import com.untangle.feature.chat.data.remote.dto.ChatResponseDto
import com.untangle.feature.chat.data.remote.dto.CreateSessionResponse
import com.untangle.feature.chat.domain.model.ChatResponseType
import com.untangle.feature.chat.domain.model.CreatedTask
import com.untangle.feature.chat.domain.model.ChatResponse
import com.untangle.feature.chat.domain.model.QuestionAnswer
import com.untangle.feature.chat.domain.model.SessionHistoryWindow
import com.untangle.feature.chat.domain.model.StoredMessage
import com.untangle.feature.chat.domain.model.StoredRow
import com.untangle.feature.chat.domain.model.Subtask
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.TaskUiState
import com.untangle.feature.chat.presentation.contract.state.SubtaskUiState
import com.untangle.feature.chat.presentation.contract.state.sessionId
import com.untangle.feature.chat.presentation.contract.state.turnIndex
import com.untangle.feature.chat.presentation.contract.state.toStored
import com.untangle.feature.chat.presentation.contract.state.toUiState
import com.untangle.feature.chat.httpError
import com.untangle.feature.chat.taskEntity
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.SocketTimeoutException
import java.time.format.DateTimeFormatter

class ChatRepositoryImplTest {

    private val dao: TaskDao = mockk()
    private val remote: ChatRemoteDataSource = mockk()
    private val crashReporter: CrashReporter = mockk(relaxed = true)
    private val tti: TtiTracker = mockk(relaxed = true)
    private val transactions: TransactionRunner = mockk()
    private val conversations: ChatDao = mockk(relaxed = true)
    private val taskFlusher: TaskFlusher = mockk { coEvery { flushPending(any()) } returns TaskFlushResult.NONE }
    private val repo =
        ChatRepositoryImpl(dao, remote, crashReporter, tti, transactions, conversations, taskFlusher)

    @Before
    fun setUp() {
        coEvery { transactions.run<Any?>(any()) } coAnswers { firstArg<suspend () -> Any?>().invoke() }
        coEvery { dao.nextSortOrder(any()) } returns 1024L
        coEvery { dao.reorder(any(), any()) } just Runs
    }

    // callAi의 실패 전파·취소·TTI 계측은 엔드포인트 중립 로직이라 chat을 vehicle로 대조한다.

    @Test
    fun `markDone returns only confirmed active transitions and skips missing or inactive rows`() = runTest {
        coEvery { dao.getTask("new-child") } returns taskEntity("new-child", parentId = "parent")
        coEvery { dao.getTask("done-child") } returns taskEntity("done-child", status = "done")
        coEvery { dao.getTask("archived-child") } returns taskEntity("archived-child", status = "archived")
        coEvery { dao.getTask("deleted-child") } returns null
        coEvery { dao.updateStatus(any(), any(), any(), any(), any()) } just Runs

        val changed = repo.markDone(listOf("new-child", "done-child", "archived-child", "deleted-child", "new-child"))

        assertThat(changed).containsExactly("new-child")
        coVerify(exactly = 1) { dao.updateStatus("new-child", "done", any(), any(), any()) }
        coVerify(exactly = 1) { dao.updateStatus(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `response type preserves question and bounds unknown wire values at repository boundary`() = runTest {
        val cases = listOf(
            ChatResponseDto(type = "chat", message = "answer") to ChatResponseType.CHAT,
            ChatResponseDto(type = "question", message = "question", options = listOf("choice")) to ChatResponseType.QUESTION,
            ChatResponseDto(type = "future-private-type", message = "answer") to ChatResponseType.UNKNOWN,
            ChatResponseDto(type = null, message = "answer") to ChatResponseType.UNKNOWN,
            ChatResponseDto(type = "question", message = "") to ChatResponseType.QUESTION,
        )
        for ((response, expected) in cases) {
            coEvery { remote.chat(any(), any(), any(), any()) } returns response

            val turn = repo.sendMessage("session", "request")

            assertThat(turn.responseType).isEqualTo(expected)
            if (expected == ChatResponseType.QUESTION) assertThat(turn).isInstanceOf(ChatResponse.Unknown::class.java)
        }
    }

    @Test
    fun `callAi throws every failure from the first attempt without retrying`() = runTest {
        val failures = listOf(
            httpError(HttpResponseStatus.ServiceUnavailable),
            httpError(HttpResponseStatus.TooManyRequests),
            httpError(HttpResponseStatus.UnprocessableEntity),
            SocketTimeoutException(),
        )
        for (failure in failures) {
            clearMocks(remote, answers = false, recordedCalls = true, verificationMarks = true)
            coEvery { remote.chat(any(), any(), any(), any()) } throws failure

            val error = runCatching { repo.sendMessage("sess-1", "다시") }.exceptionOrNull()

            assertThat(error).isSameInstanceAs(failure)
            coVerify(exactly = 1) { remote.chat(any(), any(), any(), any()) }
        }
        verify(exactly = 0) { tti.stage(TtiStage.RESPONSE, any()) }
    }

    @Test
    fun `a cancelled AI call propagates instead of being folded into a residual failure`() = runTest {
        // 화면을 떠나면 viewModelScope가 취소된다. 그 취소를 실패로 접으면 잔여 버킷으로 분류돼 가짜
        // non-fatal 리포트가 나가고(TTI도 FAILURE로 닫힌다) 백그라운드 전환마다 지표가 오염된다.
        coEvery { remote.chat(any(), any(), any(), any()) } coAnswers { awaitCancellation() }
        val job = launch { repo.sendMessage("sess-1", "다시") }
        advanceUntilIdle()
        job.cancelAndJoin()

        assertThat(job.isCancelled).isTrue()
        verify(exactly = 0) { crashReporter.recordException(any()) }
        verify(exactly = 0) { crashReporter.log(any()) }
    }

    @Test
    fun `chat neither creates a session nor sends a task list`() = runTest {
        val body = slot<ChatRequestDto>()
        coEvery { remote.chat(any(), capture(body), any(), any()) } returns
            ChatResponseDto(type = "chat", message = "언제까지?")

        val outcome = repo.sendMessage(
            sessionId = "sess-1",
            message = "이사 준비해야 해요",
        )

        assertThat(outcome).isEqualTo(ChatResponse.Chat("언제까지?", emptyList()))
        assertThat(body.captured.message).isEqualTo("이사 준비해야 해요")
        assertThat(body.captured.questionSetId).isNull()
        assertThat(body.captured.answers).isNull()
        assertThat(body.captured.tasks).isEmpty()
        coVerify(exactly = 1) { remote.chat("sess-1", any(), any(), any()) }
        // 세션 발급은 createSession 몫이다 — strict mock이라 건드리면 여기서 터진다.
        coVerify(exactly = 0) { remote.createSession(any()) }
    }

    @Test
    fun `chat flushes pending tasks first and carries that result`() = runTest {
        val flush = slot<String>()
        coEvery { taskFlusher.flushPending(any()) } returns TaskFlushResult.FLUSHED
        coEvery { remote.chat(any(), any(), any(), capture(flush)) } returns ChatResponseDto(type = "chat", message = "됐어요")

        repo.sendMessage("sess-1", "브리핑해줘")

        coVerifyOrder {
            taskFlusher.flushPending(any())
            remote.chat(any(), any(), any(), any())
        }
        assertThat(flush.captured).isEqualTo("flushed")
    }

    @Test
    fun `submitAnswers carries the flush result too`() = runTest {
        val flush = slot<String>()
        coEvery { taskFlusher.flushPending(any()) } returns TaskFlushResult.TIMEOUT
        coEvery { remote.chat(any(), any(), any(), capture(flush)) } returns ChatResponseDto(type = "chat", message = "응")

        repo.submitAnswers("sess-1", "set-1", listOf(QuestionAnswer.Skip(1)))

        assertThat(flush.captured).isEqualTo("timeout")
    }

    @Test
    fun `submitAnswers sends the set id and answers without a message`() = runTest {
        val body = slot<ChatRequestDto>()
        coEvery { remote.chat(any(), capture(body), any(), any()) } returns ChatResponseDto(type = "chat", message = "고마워요")

        repo.submitAnswers(
            "sess-1",
            "set-1",
            listOf(QuestionAnswer.Choice(1, 2), QuestionAnswer.Skip(2)),
        )

        assertThat(body.captured).isEqualTo(
            ChatRequestDto(
                questionSetId = "set-1",
                answers = listOf(AnswerRequestDto(1, "choice", optionId = 2), AnswerRequestDto(2, "skip")),
            ),
        )
    }

    @Test
    fun `closeBundle closes the set and drops the rejected answer through one DAO transaction`() = runTest {
        coEvery { conversations.updateAndDeleteLast(any(), any(), any(), any()) } just Runs
        coEvery { conversations.deleteLast(any(), any()) } just Runs

        repo.closeBundle("c1", closed = StoredMessage("turn#1", "closed"), rejected = StoredMessage("", "answer"))
        repo.closeBundle("c2", closed = null, rejected = StoredMessage("", "answer"))

        coVerify(exactly = 1) { conversations.updateAndDeleteLast("c1", "turn#1", "closed", "answer") }
        coVerify(exactly = 1) { conversations.deleteLast("c2", "answer") }
        coVerify(exactly = 0) { conversations.updatePayload(any(), any(), any()) }
    }

    @Test
    fun `createSession hands the caller the issued session id`() = runTest {
        coEvery { remote.createSession(any()) } returns CreateSessionResponse(sessionId = "sess-42")

        assertThat(repo.createSession()).isEqualTo("sess-42")
    }

    @Test
    fun `createSession reports and throws a response that carries no session id`() = runTest {
        // HTTP는 성공했으므로 잔여 실패다.
        coEvery { remote.createSession(any()) } returns CreateSessionResponse(sessionId = null)

        val error = runCatching { repo.createSession() }.exceptionOrNull()

        assertThat(error).isInstanceOf(IllegalStateException::class.java)
        verify(exactly = 1) { crashReporter.recordException(error!!) }
    }

    // ---- 세션 작업 목록 · 스냅샷 반영 ------------------------------------------------

    private fun dayKey(offset: Long): String =
        logicalToday().plusDays(offset).format(DateTimeFormatter.ISO_LOCAL_DATE)

    @Test
    fun `getSplitTargetTitle refuses a sample task`() = runTest {
        coEvery { dao.getTask("sample") } returns taskEntity("sample", isSample = true)
        coEvery { dao.getTask("t1") } returns taskEntity("t1")

        assertThat(repo.getSplitTargetTitle("sample")).isNull()
        assertThat(repo.getSplitTargetTitle("t1")).isNotNull()
    }

    @Test
    fun `observeTaskTitles maps live rows to their current titles and skips the query for no ids`() = runTest {
        every { dao.observeTasksAmong(listOf("a", "b")) } returns flowOf(listOf(taskEntity("a", title = "보고서")))

        assertThat(repo.observeTaskTitles(listOf("a", "b")).first()).containsExactly("a", "보고서")
        assertThat(repo.observeTaskTitles(emptyList()).first()).isEmpty()
        verify(exactly = 0) { dao.observeTasksAmong(emptyList()) }
    }

    @Test
    fun `observeTaskTitles splits ids over the SQLite variable limit and merges the chunks`() = runTest {
        val ids = (1..1_000).map { "t$it" }
        every { dao.observeTasksAmong(any()) } answers {
            val chunk = firstArg<List<String>>()
            check(chunk.size < 999)
            flowOf(listOf(taskEntity(chunk.last())))
        }

        assertThat(repo.observeTaskTitles(ids).first().keys).containsExactly("t900", "t1000")
    }

    private val remindSent = "2026-09-11T00:00:00.000Z"
    private val remindAi = "2026-09-11T03:00:00.000Z"

    /** 병합 결과 중 두 축만 대조한다 — 제목·메모는 다른 테스트들의 관심사다. */
    private fun verifyPlanWritten(id: String, estimatedMinutes: Int?, remindAt: String?) = coVerify(exactly = 1) {
        dao.updateSnapshot(id, any(), any(), estimatedMinutes, remindAt, any())
    }

    private fun verifyNothingWritten(id: String) = coVerify(exactly = 0) {
        dao.updateSnapshot(id, any(), any(), any(), any(), any())
    }

    private suspend fun insertCreated(card: Task): List<TaskEntity> {
        val inserted = mutableListOf<TaskEntity>()
        coEvery { dao.getTask(any()) } returns null
        coEvery { dao.insertIfAbsent(capture(inserted)) } returns 1L
        repo.applyProposal("s1", proposal(ProposalChange.CREATED, null, card))
        return inserted
    }

    private fun stubWrites() {
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs
        coEvery { dao.softDeleteActiveSubtasks(any(), any(), any()) } just Runs
    }

    private suspend fun applyChanged(before: Task, after: Task) =
        repo.applyProposal("s1", proposal(ProposalChange.CHANGED, before, after))

    @Test
    fun `applyProposal lays the card's steps out in the card's order after inserting new ones`() = runTest {
        coEvery { dao.getTask("parent") } returns taskEntity("parent")
        coEvery { dao.getTask("a") } returns taskEntity("a", parentId = "parent")
        coEvery { dao.getTask("b") } returns taskEntity("b", parentId = "parent")
        coEvery { dao.getTask("new") } returns null
        coEvery { dao.insertIfAbsent(any()) } returns 1L
        stubWrites()
        val before = Task(id = "parent", title = "p", subtasks = listOf(Subtask("a", "a"), Subtask("b", "b")))
        val after = before.copy(subtasks = listOf(Subtask("b", "b"), Subtask("new", "n"), Subtask("a", "a")))

        applyChanged(before, after)

        coVerifyOrder {
            dao.insertIfAbsent(match { it.id == "new" })
            dao.reorder(listOf("b", "new", "a"), any())
        }
    }

    @Test
    fun `applyProposal reports a created card's parent and child metadata and nothing on replay`() = runTest {
        val rows = mutableMapOf<String, TaskEntity>()
        coEvery { dao.getTask(any()) } coAnswers { rows[firstArg<String>()] }
        coEvery { dao.insertIfAbsent(any()) } coAnswers {
            val row = firstArg<TaskEntity>()
            if (rows.containsKey(row.id)) -1L else {
                rows[row.id] = row
                1L
            }
        }
        stubWrites()
        val parent = Task(
            id = "parent", title = "split parent", description = "server memo", estimatedMinutes = 25,
            subtasks = listOf(Subtask("child", "first step")),
        )

        val created = repo.applyProposal("session", proposal(ProposalChange.CREATED, null, parent)).created
        val replay = repo.applyProposal("session", proposal(ProposalChange.CREATED, null, parent)).created

        assertThat(created).containsExactly(
            CreatedTask("parent", null, "split parent".length, "server memo".length, 25),
            CreatedTask("child", "parent", "first step".length, 0, null),
        ).inOrder()
        assertThat(rows["parent"]!!.memo).isEqualTo("server memo")
        assertThat(rows["child"]!!.memo).isNull()
        assertThat(replay).isEmpty()
        coVerify(exactly = 2) { dao.insertIfAbsent(any()) }
        coVerify(exactly = 0) { dao.softDeleteActiveSubtasks(any(), any(), any()) }
    }

    @Test
    fun `applyProposal files an undated created card as a todo item with the session origin and the next sort order`() =
        runTest {
            val blank = insertCreated(Task(id = "n1", title = "t", description = "")).single()
            val memo = insertCreated(Task(id = "n2", title = "t", description = "설명")).single()

            assertThat(blank.memo).isNull()
            assertThat(memo.memo).isEqualTo("설명")
            assertThat(listOf(blank, memo).map { it.plannedFor }).containsExactly(null, null)
            assertThat(listOf(blank, memo).map { it.sourceSessionId }).containsExactly("s1", "s1")
            assertThat(listOf(blank, memo).map { it.sortOrder }).containsExactly(1024L, 1024L)
            coVerify(exactly = 2) { dao.nextSortOrder(null) }
        }

    @Test
    fun `applyProposal stores a created card's date and time, a one-hour estimate only when it has a date and none`() =
        runTest {
            val dated = insertCreated(Task(id = "n1", title = "t", plannedFor = "2099-01-02", plannedTime = "09:30")).single()
            val past = insertCreated(Task(id = "n2", title = "t", plannedFor = "2020-01-02", plannedTime = "09:30")).single()
            val undated = insertCreated(Task(id = "n3", title = "t")).single()

            assertThat(dated.plannedFor).isEqualTo("2099-01-02")
            assertThat(dated.plannedTime).isEqualTo("09:30")
            assertThat(dated.estimatedMinutes).isEqualTo(60)
            assertThat(past.plannedFor).isEqualTo("2020-01-02")
            assertThat(past.plannedTime).isEqualTo("09:30")
            assertThat(undated.estimatedMinutes).isNull()
        }

    @Test
    fun `applyProposal files a created card with a time but no date as a todo item without the time`() = runTest {
        val row = insertCreated(Task(id = "n1", title = "t", plannedTime = "09:30")).single()

        assertThat(row.plannedFor).isNull()
        assertThat(row.plannedTime).isNull()
    }

    @Test
    fun `applyProposal files a created card's new steps under today with the next sort order read for the parent`() =
        runTest {
            coEvery { dao.nextSortOrder("p") } returnsMany listOf(1024L, 2048L)

            val rows = insertCreated(
                Task(id = "p", title = "새 할 일", subtasks = listOf(Subtask("a", "첫 단계"), Subtask("b", "둘째 단계"))),
            )

            val steps = rows.filter { it.parentId != null }
            assertThat(steps.map { it.id }).containsExactly("a", "b").inOrder()
            assertThat(steps.map { it.parentId }).containsExactly("p", "p")
            assertThat(steps.map { it.sortOrder }).containsExactly(1024L, 2048L).inOrder()
            assertThat(steps.map { it.plannedFor }).containsExactly(logicalTodayKey(), logicalTodayKey())
            assertThat(steps.map { it.sourceSessionId }).containsExactly("s1", "s1")
            coVerify(exactly = 2) { dao.nextSortOrder("p") }
        }

    @Test
    fun `applyProposal stores a created card's estimate and reminder but none on its new steps`() = runTest {
        val rows = insertCreated(
            Task(id = "p", title = "장보기", remindAt = remindAi, estimatedMinutes = 30, subtasks = listOf(Subtask("a", "목록 쓰기"))),
        )

        val parent = rows.single { it.id == "p" }
        assertThat(parent.estimatedMinutes).isEqualTo(30)
        assertThat(parent.remindAt).isEqualTo(remindAi)
        val step = rows.single { it.id == "a" }
        assertThat(step.estimatedMinutes).isNull()
        assertThat(step.remindAt).isNull()
    }

    @Test
    fun `applyProposal reads the next sort order only for the rows it inserts`() = runTest {
        coEvery { dao.getTask("e") } returns taskEntity("e")
        coEvery { dao.getTask("s1") } returns null
        coEvery { dao.insertIfAbsent(any()) } returns 1L
        coEvery { dao.nextSortOrder("e") } returns 3072L
        stubWrites()
        val before = Task(id = "e", title = "task-e")

        applyChanged(before, before.copy(subtasks = listOf(Subtask("s1", "기존 부모의 새 단계"))))

        coVerify(exactly = 1) { dao.insertIfAbsent(match { it.id == "s1" && it.parentId == "e" && it.sortOrder == 3072L }) }
        coVerify(exactly = 1) { dao.nextSortOrder(any()) }
    }

    @Test
    fun `applyProposal merges a changed card by D8 and still inserts its new subtasks`() = runTest {
        // 제안을 받은 뒤 사용자가 할 일 화면에서 제목만 고쳤다.
        coEvery { dao.getTask("p") } returns taskEntity("p", title = "할 일 화면에서 고친 제목", memo = "원본 메모")
        coEvery { dao.getTask("a") } returns null
        coEvery { dao.getTask("b") } returns null
        val inserted = mutableListOf<TaskEntity>()
        coEvery { dao.insertIfAbsent(capture(inserted)) } returns 1L
        stubWrites()

        applyChanged(
            Task(id = "p", title = "원본 제목", description = "원본 메모"),
            Task(
                id = "p", title = "카드 제목", description = "카드 메모",
                subtasks = listOf(Subtask("a", "첫 단계"), Subtask("b", "둘째 단계")),
            ),
        )

        coVerify(exactly = 1) { dao.updateSnapshot("p", "할 일 화면에서 고친 제목", "카드 메모", any(), any(), any()) }
        assertThat(inserted.map { it.id }).containsExactly("a", "b").inOrder()
        assertThat(inserted.map { it.parentId }).containsExactly("p", "p")
    }

    @Test
    fun `applyProposal does not resurrect a subtask the user deleted after the proposal`() = runTest {
        coEvery { dao.getTask("p") } returns taskEntity("p")
        coEvery { dao.getTask("s") } returns null
        stubWrites()

        val applied = applyChanged(
            Task(id = "p", title = "task-p", subtasks = listOf(Subtask("s", "원래 단계"))),
            Task(id = "p", title = "task-p", subtasks = listOf(Subtask("s", "새 단계"))),
        )

        assertThat(applied.created).isEmpty()
        coVerify(exactly = 0) { dao.insertIfAbsent(any()) }
    }

    @Test
    fun `applyProposal soft-deletes the subtasks a changed card dropped after inserting the new ones, in one transaction`() =
        runTest {
            var inTransaction = false
            coEvery { transactions.run<Any?>(any()) } coAnswers {
                inTransaction = true
                try {
                    firstArg<suspend () -> Any?>().invoke()
                } finally {
                    inTransaction = false
                }
            }
            var deletedInTransaction = false
            val deletedAt = slot<String>()
            val updatedAt = slot<String>()
            coEvery { dao.softDeleteActiveSubtasks(any(), capture(deletedAt), capture(updatedAt)) } coAnswers {
                deletedInTransaction = inTransaction
            }
            coEvery { dao.getTask("p") } returns taskEntity("p")
            for (id in listOf("a", "b", "c")) coEvery { dao.getTask(id) } returns taskEntity(id, parentId = "p")
            coEvery { dao.getTask("n") } returns null
            coEvery { dao.insertIfAbsent(any()) } returns 1L
            coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs

            val applied = applyChanged(
                Task(
                    id = "p", title = "task-p",
                    subtasks = listOf(Subtask("a", "task-a"), Subtask("b", "task-b"), Subtask("c", "task-c")),
                ),
                Task(id = "p", title = "카드 제목", subtasks = listOf(Subtask("b", "task-b"), Subtask("n", "새 단계"))),
            )

            assertThat(applied.created.map { it.id }).containsExactly("n")
            coVerifyOrder {
                dao.insertIfAbsent(match { it.id == "n" })
                dao.softDeleteActiveSubtasks(listOf("a", "c"), any(), any())
            }
            assertThat(deletedInTransaction).isTrue()
            assertThat(deletedAt.captured).isEqualTo(updatedAt.captured)
        }

    // ---- 변경 카드 — 소요 시간·알림 --------------------------------------------------------------

    @Test
    fun `applyProposal keeps an estimate the user changed after the proposal, even one the baseline lacked`() = runTest {
        // t1의 기준선은 30분, t2는 소요 시간 없음이다. 대기 중 둘 다 45분으로 고쳤는데 카드는 30분이다.
        coEvery { dao.getTask("t1") } returns taskEntity("t1", estimatedMinutes = 45, remindAt = remindSent)
        coEvery { dao.getTask("t2") } returns taskEntity("t2", estimatedMinutes = 45)
        stubWrites()

        applyChanged(
            Task(id = "t1", title = "task-t1", remindAt = remindSent, estimatedMinutes = 30),
            Task(id = "t1", title = "task-t1", remindAt = remindAi, estimatedMinutes = 30),
        )
        applyChanged(
            Task(id = "t2", title = "task-t2"),
            Task(id = "t2", title = "task-t2", estimatedMinutes = 30),
        )

        // 축마다 따로 가른다 — t1의 알림은 손대지 않았으니 카드 값을 쓴다.
        verifyPlanWritten("t1", estimatedMinutes = 45, remindAt = remindAi)
        verifyNothingWritten("t2")
    }

    @Test
    fun `applyProposal takes the card's estimate and reminder for a task left as the baseline`() = runTest {
        coEvery { dao.getTask("t1") } returns taskEntity("t1", estimatedMinutes = 30, remindAt = remindSent)
        stubWrites()

        applyChanged(
            Task(id = "t1", title = "task-t1", remindAt = remindSent, estimatedMinutes = 30),
            Task(id = "t1", title = "task-t1", remindAt = remindAi, estimatedMinutes = 60),
        )

        verifyPlanWritten("t1", estimatedMinutes = 60, remindAt = remindAi)
    }

    @Test
    fun `applyProposal leaves an existing step's estimate and reminder as they are`() = runTest {
        coEvery { dao.getTask("p") } returns taskEntity("p")
        coEvery { dao.getTask("a") } returns
            taskEntity("a", parentId = "p", estimatedMinutes = 15, remindAt = remindSent)
        stubWrites()

        applyChanged(
            Task(id = "p", title = "task-p", subtasks = listOf(Subtask("a", "task-a"))),
            Task(id = "p", title = "task-p", subtasks = listOf(Subtask("a", "첫 단계"))),
        )

        verifyPlanWritten("a", estimatedMinutes = 15, remindAt = remindSent)
    }

    @Test
    fun `applyProposal leaves a row whose merged values equal it unwritten and still files its new subtasks`() = runTest {
        coEvery { dao.getTask("p") } returns
            taskEntity("p", title = "같은 제목", memo = "같은 메모", estimatedMinutes = 25, remindAt = remindSent)
        coEvery { dao.getTask("a") } returns null
        coEvery { dao.insertIfAbsent(any()) } returns 1L
        stubWrites()
        val before = Task(
            id = "p", title = "같은 제목", description = "같은 메모", remindAt = remindSent, estimatedMinutes = 25,
        )

        val applied = applyChanged(before, before.copy(subtasks = listOf(Subtask("a", "새 단계"))))

        verifyNothingWritten("p")
        coVerify(exactly = 0) { dao.setPlannedDateTime(any(), any(), any(), any()) }
        assertThat(applied.created.map { it.id }).containsExactly("a")
    }

    @Test
    fun `applyProposal treats a reminder re-serialized to the same instant as unchanged`() = runTest {
        val stored = "2026-10-08T01:30:00.000Z"
        for (id in listOf("t1", "t2", "t3", "t4")) {
            coEvery { dao.getTask(id) } returns taskEntity(id, remindAt = stored)
        }
        stubWrites()

        for ((id, remindAt) in listOf(
            "t1" to "2026-10-08T01:30:00Z",
            "t2" to "2026-10-08T10:30:00+09:00",
            // 진짜 다른 시각은 카드 문자열 그대로 쓴다.
            "t3" to "2026-10-08T02:30:00Z",
            // 다른 축이 바뀌어 쓰더라도 같은 시각의 알림은 행의 문자열을 지킨다.
            "t4" to "2026-10-08T10:30:00+09:00",
        )) {
            applyChanged(
                Task(id = id, title = "task-$id", remindAt = stored),
                Task(id = id, title = if (id == "t4") "새 제목" else "task-$id", remindAt = remindAt),
            )
        }

        verifyNothingWritten("t1")
        verifyNothingWritten("t2")
        verifyPlanWritten("t3", estimatedMinutes = null, remindAt = "2026-10-08T02:30:00Z")
        coVerify(exactly = 1) { dao.updateSnapshot("t4", "새 제목", any(), any(), stored, any()) }
    }

    // ---- 변경 카드 — 날짜·시각 --------------------------------------------------------------------

    @Test
    fun `applyProposal dates an undated task and gives it the one-hour estimate the card lacks`() = runTest {
        coEvery { dao.getTask("t1") } returns taskEntity("t1", remindAt = remindSent)
        stubWrites()

        applyChanged(
            Task(id = "t1", title = "task-t1", remindAt = remindSent),
            Task(id = "t1", title = "task-t1", remindAt = remindSent, plannedFor = dayKey(1), plannedTime = "15:00"),
        )

        coVerify(exactly = 1) { dao.setPlannedDateTime("t1", dayKey(1), "15:00", any()) }
        verifyPlanWritten("t1", estimatedMinutes = 60, remindAt = remindSent)
    }

    @Test
    fun `applyProposal applies a reschedule with its shifted reminder, with a time and without one`() = runTest {
        val today = logicalTodayKey()
        val target = dayKey(3)
        for (id in listOf("t1", "t2")) {
            coEvery { dao.getTask(id) } returns
                taskEntity(id, plannedFor = today, plannedTime = "08:00", remindAt = remindSent, estimatedMinutes = 25)
        }
        stubWrites()

        for ((id, time) in listOf("t1" to "09:30", "t2" to null)) {
            applyChanged(
                Task(id = id, title = "task-$id", remindAt = remindSent, plannedFor = today, plannedTime = "08:00", estimatedMinutes = 25),
                Task(id = id, title = "task-$id", remindAt = remindAi, plannedFor = target, plannedTime = time, estimatedMinutes = 25),
            )
        }

        coVerify(exactly = 1) { dao.setPlannedDateTime("t1", target, "09:30", any()) }
        coVerify(exactly = 1) { dao.setPlannedDateTime("t2", target, null, any()) }
        verifyPlanWritten("t1", estimatedMinutes = 25, remindAt = remindAi)
        verifyPlanWritten("t2", estimatedMinutes = 25, remindAt = remindAi)
    }

    @Test
    fun `applyProposal keeps the date or time the user moved after the proposal`() = runTest {
        val today = logicalTodayKey()
        coEvery { dao.getTask("date") } returns
            taskEntity("date", plannedFor = dayKey(5), plannedTime = "08:00", estimatedMinutes = 25)
        coEvery { dao.getTask("time") } returns
            taskEntity("time", plannedFor = today, plannedTime = "18:00", estimatedMinutes = 25)
        stubWrites()

        for (id in listOf("date", "time")) {
            applyChanged(
                Task(id = id, title = "task-$id", plannedFor = today, plannedTime = "08:00", estimatedMinutes = 25),
                Task(id = id, title = "task-$id", plannedFor = dayKey(3), plannedTime = "09:30", estimatedMinutes = 25),
            )
        }

        coVerify(exactly = 0) { dao.setPlannedDateTime(any(), any(), any(), any()) }
    }

    @Test
    fun `applyProposal drops the reminder that followed a schedule change the user overrode`() = runTest {
        val remind = "2026-10-08T00:50:00Z"
        coEvery { dao.getTask("p") } returns
            taskEntity("p", plannedFor = dayKey(5), plannedTime = "08:00", remindAt = remind, estimatedMinutes = 25)
        stubWrites()

        applyChanged(
            Task(id = "p", title = "task-p", plannedFor = logicalTodayKey(), plannedTime = "08:00", remindAt = remind, estimatedMinutes = 25),
            Task(
                id = "p", title = "task-p", plannedFor = dayKey(3), plannedTime = "08:00",
                remindAt = "2026-10-10T00:50:00Z", estimatedMinutes = 25,
            ),
        )

        coVerify(exactly = 0) { dao.setPlannedDateTime(any(), any(), any(), any()) }
        verifyNothingWritten("p")
    }

    @Test
    fun `applyProposal overwrites a task's date and time as a pair when the card has a date`() = runTest {
        for (id in listOf("t1", "t2")) {
            coEvery { dao.getTask(id) } returns
                taskEntity(id, plannedFor = "2099-01-01", plannedTime = "08:00", estimatedMinutes = 25)
        }
        stubWrites()

        for ((id, time) in listOf("t1" to "09:30", "t2" to null)) {
            applyChanged(
                Task(id = id, title = "task-$id", plannedFor = "2099-01-01", plannedTime = "08:00", estimatedMinutes = 25),
                Task(id = id, title = "task-$id", plannedFor = "2099-01-02", plannedTime = time, estimatedMinutes = 25),
            )
        }

        coVerify(exactly = 1) { dao.setPlannedDateTime("t1", "2099-01-02", "09:30", any()) }
        coVerify(exactly = 1) { dao.setPlannedDateTime("t2", "2099-01-02", null, any()) }
    }

    @Test
    fun `applyProposal skips the date write when the card's date and time equal the row`() = runTest {
        coEvery { dao.getTask("t1") } returns
            taskEntity("t1", plannedFor = "2099-01-02", plannedTime = "09:30", estimatedMinutes = 25)
        coEvery { dao.getTask("t2") } returns taskEntity("t2", plannedFor = "2099-01-02", estimatedMinutes = 25)
        coEvery { dao.getTask("t3") } returns
            taskEntity("t3", plannedFor = "2099-01-02", plannedTime = "09:30", estimatedMinutes = 25)
        stubWrites()

        for ((id, times) in listOf(
            "t1" to ("09:30" to "09:30"),
            "t2" to (null to null),
            // 날짜는 같아도 시각이 지워졌으면 쌍이 달라 쓴다.
            "t3" to ("09:30" to null),
        )) {
            applyChanged(
                Task(id = id, title = "task-$id", plannedFor = "2099-01-02", plannedTime = times.first, estimatedMinutes = 25),
                Task(id = id, title = "task-$id", plannedFor = "2099-01-02", plannedTime = times.second, estimatedMinutes = 25),
            )
        }

        coVerify(exactly = 1) { dao.setPlannedDateTime(any(), any(), any(), any()) }
        coVerify(exactly = 1) { dao.setPlannedDateTime("t3", "2099-01-02", null, any()) }
        coVerify(exactly = 0) { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `applyProposal keeps an other-day task on its day when the card only sets a start time`() = runTest {
        coEvery { dao.getTask("p") } returns taskEntity("p", plannedFor = dayKey(5))
        stubWrites()

        applyChanged(
            Task(id = "p", title = "task-p", plannedFor = dayKey(5)),
            Task(id = "p", title = "task-p", plannedFor = dayKey(5), plannedTime = "15:00"),
        )

        coVerify(exactly = 1) { dao.setPlannedDateTime("p", dayKey(5), "15:00", any()) }
    }

    @Test
    fun `applyProposal clears the date, time and reminder of a task the card leaves without a date`() = runTest {
        coEvery { dao.getTask("p") } returns
            taskEntity("p", plannedFor = dayKey(2), plannedTime = "09:30", remindAt = remindSent)
        stubWrites()

        applyChanged(
            // 대기 중 고친 알림도 날짜와 함께 지운다.
            Task(id = "p", title = "task-p", plannedFor = dayKey(2), plannedTime = "09:30", remindAt = remindAi),
            Task(id = "p", title = "task-p"),
        )

        coVerify(exactly = 1) { dao.setPlannedDateTime("p", null, null, any()) }
        verifyPlanWritten("p", estimatedMinutes = null, remindAt = null)
    }

    @Test
    fun `applyProposal keeps the schedule of a task the user moved after the proposal even if the card has no date`() =
        runTest {
            coEvery { dao.getTask("p") } returns
                taskEntity("p", plannedFor = dayKey(5), plannedTime = "09:30", remindAt = remindSent)
            stubWrites()

            applyChanged(
                Task(id = "p", title = "task-p", plannedFor = dayKey(2), plannedTime = "09:30", remindAt = remindSent),
                Task(id = "p", title = "task-p"),
            )

            coVerify(exactly = 0) { dao.setPlannedDateTime(any(), any(), any(), any()) }
            verifyNothingWritten("p")
        }

    @Test
    fun `applyProposal keeps the date the user gave an undated task when the card has no date`() = runTest {
        coEvery { dao.getTask("p") } returns taskEntity("p", plannedFor = dayKey(2), plannedTime = "09:30")
        stubWrites()

        applyChanged(Task(id = "p", title = "task-p"), Task(id = "p", title = "task-p"))

        coVerify(exactly = 0) { dao.setPlannedDateTime(any(), any(), any(), any()) }
        verifyNothingWritten("p")
    }

    // ---- 제안 카드 — 적용 · 결과 보관 -------------------------------------------------------

    private fun proposal(change: ProposalChange, before: Task?, after: Task?) = TaskProposal(
        id = "pr-1",
        type = ProposalType.UPDATE_TODO,
        change = change,
        before = before,
        after = after,
        changes = emptyMap(),
    )

    private fun storedResult(id: String) = ChatProposalResultEntity(id, "s1", "rejected", null, null, null)

    @Test
    fun `applyProposal inserts an accepted created card and reports its new id`() = runTest {
        val inserted = mutableListOf<TaskEntity>()
        coEvery { dao.getTask(any()) } returns null
        coEvery { dao.insertIfAbsent(capture(inserted)) } returns 1L

        val applied = repo.applyProposal("s1", proposal(ProposalChange.CREATED, null, Task(id = "n1", title = "새 할 일")))

        assertThat(applied.result).isEqualTo(ProposalResult.Applied("pr-1", "n1"))
        assertThat(inserted.map { it.id }).containsExactly("n1")
        assertThat(applied.created.map { it.id }).containsExactly("n1")
    }

    @Test
    fun `applyProposal leaves completed subtasks untouched when it applies a changed card`() = runTest {
        val rows = mutableMapOf(
            "p" to taskEntity("p", title = "옛 제목"),
            "s1" to taskEntity("s1", title = "옛 단계", parentId = "p"),
            "s2" to taskEntity("s2", title = "끝난 단계", parentId = "p", status = "done"),
        )
        val inserted = mutableListOf<TaskEntity>()
        coEvery { dao.getTask(any()) } coAnswers { rows[firstArg<String>()] }
        coEvery { dao.insertIfAbsent(capture(inserted)) } returns 1L
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.softDeleteActiveSubtasks(any(), any(), any()) } just Runs
        val done = Subtask("s2", "끝난 단계", isCompleted = true)
        val before = Task(id = "p", title = "옛 제목", subtasks = listOf(Subtask("s1", "옛 단계"), done))
        val after = Task(id = "p", title = "새 제목", subtasks = listOf(Subtask("s1", "새 단계"), done, Subtask("s3", "더한 단계")))

        val applied = repo.applyProposal("s1", proposal(ProposalChange.CHANGED, before, after))

        assertThat(applied.result).isEqualTo(ProposalResult.Applied("pr-1", "p"))
        coVerify { dao.updateSnapshot("p", "새 제목", any(), any(), any(), any()) }
        coVerify(exactly = 0) { dao.updateSnapshot("s2", any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { dao.updateStatus("s2", any(), any(), any(), any()) }
        coVerify(exactly = 0) { dao.softDeleteActiveSubtasks(match { "s2" in it }, any(), any()) }
        assertThat(inserted.map { it.id }).containsExactly("s3")
    }

    @Test
    fun `applyProposal soft-deletes an accepted deleted card with its subtasks`() = runTest {
        coEvery { dao.getTask("p") } returns taskEntity("p")
        coEvery { dao.softDeleteWithSubtasks(any(), any(), any()) } just Runs

        val applied = repo.applyProposal("s1", proposal(ProposalChange.DELETED, Task(id = "p", title = "지울 것"), null))

        val stamp = slot<String>()
        assertThat(applied.result).isEqualTo(ProposalResult.Applied("pr-1", "p"))
        coVerify(exactly = 1) { dao.softDeleteWithSubtasks("p", capture(stamp), any()) }
        assertThat(applied.deletedAt).isEqualTo(stamp.captured)
    }

    @Test
    fun `applyProposal checks the target in the same transaction as the write`() = runTest {
        var inTransaction = false
        coEvery { transactions.run<Any?>(any()) } coAnswers {
            inTransaction = true
            try { firstArg<suspend () -> Any?>().invoke() } finally { inTransaction = false }
        }
        coEvery { dao.getTask("p") } answers { check(inTransaction); taskEntity("p") }
        coEvery { dao.softDeleteWithSubtasks(any(), any(), any()) } answers { check(inTransaction) }

        val applied = repo.applyProposal("s1", proposal(ProposalChange.DELETED, Task(id = "p", title = "지울 것"), null))

        assertThat(applied.result).isEqualTo(ProposalResult.Applied("pr-1", "p"))
    }

    @Test
    fun `applyProposal changes nothing and reports target_not_found when the target is gone or inactive`() = runTest {
        coEvery { dao.getTask("gone") } returns null
        coEvery { dao.getTask("done") } returns taskEntity("done", status = "done")

        val changed = repo.applyProposal(
            "s1",
            proposal(ProposalChange.CHANGED, Task(id = "gone", title = "a"), Task(id = "gone", title = "b")),
        )
        val deleted = repo.applyProposal("s1", proposal(ProposalChange.DELETED, Task(id = "done", title = "a"), null))

        assertThat(changed.result).isEqualTo(ProposalResult.Failed("pr-1", "target_not_found"))
        assertThat(deleted.result).isEqualTo(ProposalResult.Failed("pr-1", "target_not_found"))
        coVerify(exactly = 0) { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { dao.softDeleteWithSubtasks(any(), any(), any()) }
    }

    @Test
    fun `applyProposal reports apply_failed when applying throws`() = runTest {
        coEvery { dao.getTask("p") } returns taskEntity("p")
        coEvery { dao.softDeleteWithSubtasks(any(), any(), any()) } throws IllegalStateException("db")

        val applied = repo.applyProposal("s1", proposal(ProposalChange.DELETED, Task(id = "p", title = "a"), null))

        assertThat(applied.result).isEqualTo(ProposalResult.Failed("pr-1", "apply_failed"))
    }

    @Test
    fun `recordProposalResult stores the wire values of the result`() = runTest {
        val stored = slot<ChatProposalResultEntity>()
        coEvery { conversations.upsertProposalResult(capture(stored)) } just Runs

        repo.recordProposalResult("s1", ProposalResult.Failed("pr-1", "target_not_found"))

        assertThat(stored.captured).isEqualTo(ChatProposalResultEntity("pr-1", "s1", "accepted", "failed", null, "target_not_found"))
    }

    @Test
    fun `undoProposal soft-deletes a created task and overwrites the result as rejected`() = runTest {
        coEvery { dao.softDeleteWithSubtasks(any(), any(), any()) } just Runs
        val stored = slot<ChatProposalResultEntity>()
        coEvery { conversations.upsertProposalResult(capture(stored)) } just Runs

        assertThat(repo.undoProposal("s1", proposal(ProposalChange.CREATED, null, Task(id = "n1", title = "새 할 일")), null))
            .isTrue()

        coVerify(exactly = 1) { dao.softDeleteWithSubtasks("n1", any(), any()) }
        assertThat(stored.captured).isEqualTo(ChatProposalResultEntity("pr-1", "s1", "rejected", null, null, null))
    }

    @Test
    fun `undoProposal keeps the applied result when the delete fails`() = runTest {
        coEvery { dao.softDeleteWithSubtasks(any(), any(), any()) } throws IllegalStateException("db")

        assertThat(repo.undoProposal("s1", proposal(ProposalChange.CREATED, null, Task(id = "n1", title = "새 할 일")), null))
            .isFalse()

        coVerify(exactly = 0) { conversations.upsertProposalResult(any()) }
    }

    @Test
    fun `undoProposal restores a deleted task by its own deletion stamp and overwrites the result as rejected`() = runTest {
        coEvery { dao.restoreSoftDeleted(any(), any(), any()) } just Runs
        val stored = slot<ChatProposalResultEntity>()
        coEvery { conversations.upsertProposalResult(capture(stored)) } just Runs

        val deleted = proposal(ProposalChange.DELETED, Task(id = "t1", title = "지운 것"), null)

        assertThat(repo.undoProposal("s1", deleted, "2026-10-24T09:00:00.000Z")).isTrue()

        coVerify(exactly = 1) { dao.restoreSoftDeleted("t1", "2026-10-24T09:00:00.000Z", any()) }
        assertThat(stored.captured).isEqualTo(ChatProposalResultEntity("pr-1", "s1", "rejected", null, null, null))
    }

    @Test
    fun `applyProposal stamps a changed card with the time it removed subtasks`() = runTest {
        coEvery { dao.getTask(any()) } coAnswers { taskEntity(firstArg(), parentId = "p".takeIf { firstArg<String>() != "p" }) }
        coEvery { dao.softDeleteActiveSubtasks(any(), any(), any()) } just Runs
        val before = Task(id = "p", title = "task-p", subtasks = listOf(Subtask("gone", "task-gone")))

        val applied = repo.applyProposal("s1", proposal(ProposalChange.CHANGED, before, before.copy(subtasks = emptyList())))

        val stamp = slot<String>()
        coVerify(exactly = 1) { dao.softDeleteActiveSubtasks(listOf("gone"), capture(stamp), any()) }
        assertThat(applied.deletedAt).isEqualTo(stamp.captured)
    }

    @Test
    fun `undoProposal puts a changed card's original values and subtasks back and overwrites the result as rejected`() =
        runTest {
            // 반영 뒤의 행 — s1은 고친 제목, s3은 카드가 더한 단계, s2는 카드가 지웠다가 되살린 단계다.
            val rows = mutableMapOf(
                "p" to taskEntity("p", title = "새 제목"),
                "s1" to taskEntity("s1", title = "새 단계", parentId = "p"),
                "s2" to taskEntity("s2", title = "지운 단계", parentId = "p"),
                "s3" to taskEntity("s3", title = "더한 단계", parentId = "p"),
            )
            coEvery { dao.getTask(any()) } coAnswers { rows[firstArg<String>()] }
            coEvery { dao.restoreSoftDeleted(any(), any(), any()) } just Runs
            coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
            coEvery { dao.softDeleteActiveSubtasks(any(), any(), any()) } just Runs
            val stored = slot<ChatProposalResultEntity>()
            coEvery { conversations.upsertProposalResult(capture(stored)) } just Runs
            val before = Task(id = "p", title = "옛 제목", subtasks = listOf(Subtask("s1", "옛 단계"), Subtask("s2", "지운 단계")))
            val after = Task(id = "p", title = "새 제목", subtasks = listOf(Subtask("s1", "새 단계"), Subtask("s3", "더한 단계")))

            val undone = repo.undoProposal("s1", proposal(ProposalChange.CHANGED, before, after), "2026-10-24T09:00:00.000Z")

            assertThat(undone).isTrue()
            coVerify(exactly = 1) { dao.restoreSoftDeleted("p", "2026-10-24T09:00:00.000Z", any()) }
            coVerify(exactly = 1) { dao.updateSnapshot("p", "옛 제목", any(), any(), any(), any()) }
            coVerify(exactly = 1) { dao.updateSnapshot("s1", "옛 단계", any(), any(), any(), any()) }
            coVerify(exactly = 1) { dao.softDeleteActiveSubtasks(listOf("s3"), any(), any()) }
            assertThat(stored.captured).isEqualTo(ChatProposalResultEntity("pr-1", "s1", "rejected", null, null, null))
        }

    @Test
    fun `undoProposal keeps values the user changed after a changed card was applied`() = runTest {
        coEvery { dao.getTask("p") } returns taskEntity("p", title = "내가 고친 제목")
        coEvery { conversations.upsertProposalResult(any()) } just Runs

        val undone = repo.undoProposal(
            "s1",
            proposal(ProposalChange.CHANGED, Task(id = "p", title = "옛 제목"), Task(id = "p", title = "새 제목")),
            null,
        )

        assertThat(undone).isTrue()
        coVerify(exactly = 0) { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `undoProposal keeps a step the user renamed before accepting even though the card left it out`() = runTest {
        // 수락 전에 고친 s1은 반영이 지우지 않고 남겼다 — 되돌리기가 원래 제목으로 덮으면 안 된다.
        val rows = mapOf(
            "p" to taskEntity("p", title = "새 제목"),
            "s1" to taskEntity("s1", title = "내가 고친 단계", parentId = "p"),
        )
        coEvery { dao.restoreSoftDeleted(any(), any(), any()) } just Runs
        coEvery { dao.getTask(any()) } coAnswers { rows[firstArg<String>()] }
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { conversations.upsertProposalResult(any()) } just Runs
        val before = Task(id = "p", title = "옛 제목", subtasks = listOf(Subtask("s1", "옛 단계")))
        val after = Task(id = "p", title = "새 제목")

        val undone = repo.undoProposal("s1", proposal(ProposalChange.CHANGED, before, after), "2026-10-24T09:00:00.000Z")

        assertThat(undone).isTrue()
        coVerify(exactly = 1) { dao.updateSnapshot("p", "옛 제목", any(), any(), any(), any()) }
        coVerify(exactly = 0) { dao.updateSnapshot("s1", any(), any(), any(), any(), any()) }
    }

    @Test
    fun `undoProposal reopens the steps the accept completed and leaves the ones the user already reopened`() = runTest {
        val rows = mutableMapOf(
            "p" to taskEntity("p", title = "새 제목"),
            "s1" to taskEntity("s1", title = "새 단계", parentId = "p", status = "done"),
            "s2" to taskEntity("s2", title = "옛 단계2", parentId = "p"),
        )
        coEvery { dao.restoreSoftDeleted(any(), any(), any()) } just Runs
        coEvery { dao.getTask(any()) } coAnswers { rows[firstArg<String>()] }
        coEvery { dao.updateStatus(any(), any(), any(), any(), any()) } coAnswers {
            rows[firstArg()] = checkNotNull(rows[firstArg()]).copy(status = secondArg())
        }
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { conversations.upsertProposalResult(any()) } just Runs
        val before = Task(id = "p", title = "옛 제목", subtasks = listOf(Subtask("s1", "옛 단계"), Subtask("s2", "옛 단계2")))
        val after = Task(id = "p", title = "새 제목", subtasks = listOf(Subtask("s1", "새 단계"), Subtask("s2", "옛 단계2")))

        val undone = repo.undoProposal(
            "s1", proposal(ProposalChange.CHANGED, before, after), "2026-10-24T09:00:00.000Z", listOf("s1", "s2"),
        )

        assertThat(undone).isTrue()
        coVerify(exactly = 1) { dao.updateStatus("s1", "active", null, any(), any()) }
        coVerify(exactly = 0) { dao.updateStatus("s2", any(), any(), any(), any()) }
        // 다시 연 단계라야 반영이 원래 제목을 되돌린다.
        coVerify(exactly = 1) { dao.updateSnapshot("s1", "옛 단계", any(), any(), any(), any()) }
    }

    @Test
    fun `undoProposal puts back the original estimate over the 60-minute default the card saved`() = runTest {
        coEvery { dao.restoreSoftDeleted(any(), any(), any()) } just Runs
        coEvery { dao.getTask("p") } returns taskEntity("p", estimatedMinutes = 60, plannedFor = "2026-10-26")
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { conversations.upsertProposalResult(any()) } just Runs
        val before = Task(id = "p", title = "task-p", estimatedMinutes = 30, plannedFor = "2026-10-26")
        val after = Task(id = "p", title = "task-p", plannedFor = "2026-10-26")

        val undone = repo.undoProposal("s1", proposal(ProposalChange.CHANGED, before, after), "2026-10-24T09:00:00.000Z")

        assertThat(undone).isTrue()
        coVerify(exactly = 1) { dao.updateSnapshot("p", any(), any(), 30, any(), any()) }
    }

    @Test
    fun `undoProposal clears the 60-minute default when the original had no estimate`() = runTest {
        coEvery { dao.restoreSoftDeleted(any(), any(), any()) } just Runs
        coEvery { dao.getTask("p") } returns taskEntity("p", estimatedMinutes = 60, plannedFor = "2026-10-26")
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { conversations.upsertProposalResult(any()) } just Runs
        val before = Task(id = "p", title = "task-p", plannedFor = "2026-10-26")
        val after = Task(id = "p", title = "새 제목", plannedFor = "2026-10-26")

        val undone = repo.undoProposal("s1", proposal(ProposalChange.CHANGED, before, after), "2026-10-24T09:00:00.000Z")

        assertThat(undone).isTrue()
        coVerify(exactly = 1) { dao.updateSnapshot("p", any(), any(), null, any(), any()) }
    }

    @Test
    fun `undoProposal fails and keeps the applied result when the changed target is gone or inactive`() = runTest {
        coEvery { dao.getTask("p") } returns taskEntity("p", status = "done")

        val undone = repo.undoProposal(
            "s1",
            proposal(ProposalChange.CHANGED, Task(id = "p", title = "옛 제목"), Task(id = "p", title = "새 제목")),
            null,
        )

        assertThat(undone).isFalse()
        coVerify(exactly = 0) { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { conversations.upsertProposalResult(any()) }
    }

    @Test
    fun `appendMessages writes the AI row and its cards through one chat-db transaction`() = runTest {
        val rows = listOf(MessageUiState.Ai(id = "a", text = "응").toStored(), MessageUiState.User("u").toStored())

        repo.appendMessages("c1", rows)

        coVerify(exactly = 1) { conversations.appendMessageGroup("c1", rows) }
        coVerify(exactly = 0) { conversations.append(any(), any(), any()) }
    }

    @Test
    fun `applyProposal keeps a removed subtask the user edited after the proposal and drops the untouched ones`() =
        runTest {
            val rows = mutableMapOf(
                "p" to taskEntity("p", title = "옛 제목"),
                "keep" to taskEntity("keep", title = "단계", parentId = "p"),
                "edited" to taskEntity("edited", title = "내가 고친 단계", parentId = "p"),
                "same" to taskEntity("same", title = "그대로", parentId = "p"),
            )
            coEvery { dao.getTask(any()) } coAnswers { rows[firstArg<String>()] }
            coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
            coEvery { dao.softDeleteActiveSubtasks(any(), any(), any()) } just Runs
            val before = Task(
                id = "p", title = "옛 제목",
                subtasks = listOf(Subtask("keep", "단계"), Subtask("edited", "원래 단계"), Subtask("same", "그대로")),
            )
            val after = Task(id = "p", title = "새 제목", subtasks = listOf(Subtask("keep", "단계")))

            repo.applyProposal("s1", proposal(ProposalChange.CHANGED, before, after))

            coVerify(exactly = 1) { dao.softDeleteActiveSubtasks(listOf("same"), any(), any()) }
        }

    @Test
    fun `applyProposal keeps the schedule the user gave an undated task after the proposal`() = runTest {
        coEvery { dao.getTask("p") } returns taskEntity("p", plannedFor = dayKey(5), plannedTime = "18:00")
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs
        val before = Task(id = "p", title = "task-p")
        val after = Task(id = "p", title = "task-p", plannedFor = dayKey(3), plannedTime = "09:30")

        repo.applyProposal("s1", proposal(ProposalChange.CHANGED, before, after))

        coVerify(exactly = 0) { dao.setPlannedDateTime(any(), any(), any(), any()) }
    }

    @Test
    fun `chat carries stored proposal results and clears only the sent ones on success`() = runTest {
        coEvery { conversations.proposalResults("s1") } returns listOf(storedResult("a"), storedResult("b"))
        val request = slot<ChatRequestDto>()
        coEvery { remote.chat(any(), capture(request), any(), any()) } returns ChatResponseDto(type = "chat", message = "응")

        repo.sendMessage("s1", "안녕")

        assertThat(request.captured.proposalResults.map { it.proposalId to it.decision })
            .containsExactly("a" to "rejected", "b" to "rejected").inOrder()
        coVerify(exactly = 1) { conversations.deleteSentProposalResults("s1", listOf(storedResult("a"), storedResult("b"))) }
    }

    @Test
    fun `chat keeps the answered turn and reports when clearing sent proposal results fails`() = runTest {
        val failure = IllegalStateException("disk")
        coEvery { conversations.proposalResults("s1") } returns listOf(storedResult("a"))
        coEvery { conversations.deleteSentProposalResults(any(), any()) } throws failure
        coEvery { remote.chat(any(), any(), any(), any()) } returns ChatResponseDto(type = "chat", message = "응")

        assertThat(repo.sendMessage("s1", "안녕")).isEqualTo(ChatResponse.Chat("응", emptyList()))
        verify(exactly = 1) { crashReporter.recordException(failure) }
    }

    @Test
    fun `submitAnswers keeps stored proposal results when the request fails`() = runTest {
        coEvery { conversations.proposalResults("s1") } returns listOf(storedResult("a"))
        coEvery { remote.chat(any(), any(), any(), any()) } throws httpError(HttpResponseStatus.UnprocessableEntity)

        runCatching { repo.submitAnswers("s1", "set-1", emptyList()) }

        coVerify(exactly = 0) { conversations.deleteSentProposalResults(any(), any()) }
    }
}

// 대화 저장의 계약은 SQL의 WHERE다 — 목 DAO로는 호출만 확인돼 vacuous하므로 실 DB로 대조한다.
// Robolectric 4.14.1은 SDK <= 35만 지원하는데 compileSdk는 37이다 — @Config 없이 부팅하면 실패한다.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatRepositoryImplConversationTest {

    private lateinit var db: ChatDatabase
    private lateinit var repo: ChatRepositoryImpl

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            ChatDatabase::class.java,
        ).allowMainThreadQueries().build()
        // 대화 저장은 이 다섯에 닿지 않는다 — strict mock이라 닿으면 스텁 없는 호출에서 터진다.
        repo = ChatRepositoryImpl(
            taskDao = mockk(),
            chatDataSource = mockk(),
            crashReporter = mockk(),
            tti = mockk(),
            transactions = mockk(),
            conversationDao = db.conversationDao(),
            taskFlusher = TaskFlusher { TaskFlushResult.NONE },
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun window(limit: Int = 50) = repo.observeConversation(limit).first()

    private fun messageRowCount(): Int =
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM chat_messages").use {
            it.moveToFirst()
            it.getInt(0)
        }

    // 대화가 바뀌는 사이엔 옛 대화의 재방출이 끼어들 수 있다 — 그 대화의 창이 올 때까지 넘긴다.
    private suspend fun ReceiveTurbine<SessionHistoryWindow?>.awaitWindowOf(
        conversationId: String,
    ): SessionHistoryWindow {
        while (true) {
            val window = awaitItem()
            if (window?.conversationId == conversationId) return window
        }
    }

    @Test
    fun `received metadata survives repository rehydration and server session replacement`() = runTest {
        val messages = listOf(
            MessageUiState.Ai("turn#3", "response", sessionId = "received-session", turnIndex = 3),
            MessageUiState.ProposalCard(
                id = "proposal#p1",
                proposalId = "p1",
                proposalType = "update_todo",
                before = TaskUiState("task", "title"),
                after = TaskUiState("task", "new title"),
                afterSubtasks = listOf(SubtaskUiState("child", "step")),
                sessionId = "received-session",
                turnIndex = 3,
            ),
        )
        val conversation = repo.startConversation(messages.map { it.toStored() })
        repo.setServerSession(conversation, "received-session")
        repo.setTurnSeq(conversation, 3)
        repo.setServerSession(conversation, null)
        repo.setServerSession(conversation, "replacement-session")
        repo.setTurnSeq(conversation, 8)

        val rehydrated = ChatRepositoryImpl(
            taskDao = mockk(), chatDataSource = mockk(), crashReporter = mockk(), tti = mockk(),
            transactions = mockk(), conversationDao = db.conversationDao(), taskFlusher = mockk(),
        ).observeConversation(50).first()!!
        val restored = rehydrated.messages.mapNotNull { it.toUiState() }

        assertThat(rehydrated.serverSessionId).isEqualTo("replacement-session")
        assertThat(rehydrated.turnSeq).isEqualTo(8)
        assertThat(restored).containsExactlyElementsIn(messages).inOrder()
        assertThat(restored.map { it.sessionId }).containsExactly("received-session", "received-session")
        assertThat(restored.map { it.turnIndex }).containsExactly(3, 3)
    }

    @Test
    fun `legacy transcript without metadata stays readable and does not inherit pointer correlation`() = runTest {
        val conversation = repo.startConversation(
            listOf(
                StoredMessage("turn#1", """{"type":"ai","id":"turn#1","text":"old response"}"""),
                StoredMessage("proposal#p1", """{"type":"proposal_card","id":"proposal#p1","proposalId":"p1","proposalType":"update_todo","sessionId":"old-session"}"""),
                StoredMessage("proposal#p2", """{"type":"proposal_card","id":"proposal#p2","proposalId":"p2","proposalType":"update_todo"}"""),
            ),
        )
        repo.setServerSession(conversation, "current-session")
        repo.setTurnSeq(conversation, 10)

        val restored = window()!!.messages.mapNotNull { it.toUiState() }

        assertThat(restored).hasSize(3)
        assertThat(restored.map { it.turnIndex }).containsExactly(null, null, null)
        assertThat(restored.map { it.sessionId }).containsExactly(null, "old-session", null).inOrder()
        assertThat((restored[0] as MessageUiState.Ai).text).isEqualTo("old response")
    }

    @Test
    fun `updateMessage reports whether the draft still exists after history is cleared`() = runTest {
        val conversation = repo.startConversation(listOf(StoredMessage("split#parent#1", "draft")))

        assertThat(repo.updateMessage(conversation, "split#parent#1", "edited")).isTrue()
        assertThat(window()!!.messages.single().message.payload).isEqualTo("edited")
        assertThat(repo.updateMessage(conversation, "split#parent#1", "edited")).isFalse()
        assertThat(repo.updateMessage(conversation, "missing", "edited")).isFalse()
        db.clearAllTables()
        assertThat(repo.updateMessage(conversation, "split#parent#1", "edited again")).isFalse()
    }

    @Test
    fun `startConversation seeds from seq 0 and moves the pointer, dropping the old rows`() = runTest {
        val old = repo.startConversation(listOf(StoredMessage("greet", "g1")))
        repo.appendMessage(old, StoredMessage("", "u1"))
        repo.setServerSession(old, "s1")
        repo.setTurnSeq(old, 2)

        val new = repo.startConversation(
            listOf(StoredMessage("greet", "g2"), StoredMessage("dump_intro", "i2")),
        )

        assertThat(new).isNotEqualTo(old)
        assertThat(window()).isEqualTo(
            SessionHistoryWindow(
                conversationId = new,
                serverSessionId = null,
                turnSeq = 0,
                messages = listOf(
                    StoredRow(0, StoredMessage("greet", "g2")),
                    StoredRow(1, StoredMessage("dump_intro", "i2")),
                ),
            ),
        )
        assertThat(db.conversationDao().observeNewest(old, limit = 10).first()).isEmpty()
    }

    @Test
    fun `the window follows the kind 1 pointer already on the device and ignores other kinds`() = runTest {
        val dao = db.conversationDao()
        dao.start(
            ChatPointerEntity(kind = 2, conversationId = "other", serverSessionId = null, turnSeq = 0),
            listOf(ChatMessageEntity("other", 0, "m", "o")),
        )
        assertThat(window()).isNull()

        dao.start(
            ChatPointerEntity(kind = 1, conversationId = "stored", serverSessionId = "s1", turnSeq = 3),
            listOf(ChatMessageEntity("stored", 0, "greet", "g")),
        )
        assertThat(window()!!.conversationId).isEqualTo("stored")
    }

    @Test
    fun `a window lists the newest rows oldest first`() = runTest {
        val conversation = repo.startConversation(
            listOf(StoredMessage("m0", "p0"), StoredMessage("m1", "p1"), StoredMessage("m2", "p2")),
        )
        repo.appendMessage(conversation, StoredMessage("m3", "p3"))
        repo.appendMessage(conversation, StoredMessage("m4", "p4"))

        val clipped = window(limit = 3)!!
        assertThat(clipped.messages).containsExactly(
            StoredRow(2, StoredMessage("m2", "p2")),
            StoredRow(3, StoredMessage("m3", "p3")),
            StoredRow(4, StoredMessage("m4", "p4")),
        ).inOrder()
    }

    @Test
    fun `a session expiry keeps writing into the same conversation without duplicating rows`() = runTest {
        val conversation = repo.startConversation(listOf(StoredMessage("greet", "g")))
        repo.setServerSession(conversation, "s1")
        repo.appendMessage(conversation, StoredMessage("", "u1"))
        repo.appendMessage(conversation, StoredMessage("turn#1", "a1"))

        repo.setServerSession(conversation, null) // 404 — 서버 세션 만료
        val expired = window()!!
        assertThat(expired.conversationId).isEqualTo(conversation)
        assertThat(expired.serverSessionId).isNull()

        repo.setServerSession(conversation, "s2") // 다음 전송이 새 세션을 연다
        repo.appendMessage(conversation, StoredMessage("", "u2"))

        val resumed = window()!!
        assertThat(resumed.conversationId).isEqualTo(conversation)
        assertThat(resumed.serverSessionId).isEqualTo("s2")
        assertThat(resumed.messages.map { it.message.payload }).containsExactly("g", "u1", "a1", "u2").inOrder()
        assertThat(messageRowCount()).isEqualTo(4)
    }

    @Test
    fun `pointer writes land only while the pointer is on that conversation`() = runTest {
        val old = repo.startConversation(emptyList())
        val current = repo.startConversation(emptyList())

        // 되돌리기 전에 떠난 요청의 늦은 답
        repo.setServerSession(old, "late")
        repo.setTurnSeq(old, 7)
        assertThat(window()!!.serverSessionId).isNull()
        assertThat(window()!!.turnSeq).isEqualTo(0)

        repo.setServerSession(current, "s1")
        repo.setTurnSeq(current, 3)
        assertThat(window()!!.serverSessionId).isEqualTo("s1")
        assertThat(window()!!.turnSeq).isEqualTo(3)
    }

    @Test
    fun `update reaches the stored rows by message id`() = runTest {
        val conversation = repo.startConversation(listOf(StoredMessage("greet", "g")))
        repo.appendMessage(conversation, StoredMessage("", "u"))
        repo.appendMessage(conversation, StoredMessage("turn#1", "a"))

        repo.updateMessage(conversation, "turn#1", "a-edited")

        assertThat(window()!!.messages).containsExactly(
            StoredRow(0, StoredMessage("greet", "g")),
            StoredRow(1, StoredMessage("", "u")),
            StoredRow(2, StoredMessage("turn#1", "a-edited")),
        ).inOrder()
    }

    @Test
    fun `observeConversation emits the new conversation's window when the pointer moves`() = runTest {
        repo.observeConversation(limit = 10).test {
            assertThat(awaitItem()).isNull()

            val first = repo.startConversation(listOf(StoredMessage("greet", "g1")))
            assertThat(awaitWindowOf(first).messages.map { it.message.payload }).containsExactly("g1")

            val second = repo.startConversation(listOf(StoredMessage("greet", "g2")))
            assertThat(awaitWindowOf(second).messages.map { it.message.payload }).containsExactly("g2")

            cancelAndIgnoreRemainingEvents()
        }
    }
}
