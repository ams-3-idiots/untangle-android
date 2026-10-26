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
import com.untangle.feature.chat.data.local.ChatConversationDao
import com.untangle.feature.chat.data.local.ChatDatabase
import com.untangle.feature.chat.data.local.ChatMessageEntity
import com.untangle.feature.chat.data.local.ChatPointerEntity
import com.untangle.feature.chat.data.remote.datasource.ChatRemoteDataSource
import com.untangle.feature.chat.data.remote.dto.AnswerRequestDto
import com.untangle.feature.chat.data.remote.dto.ChatTurnRequest
import com.untangle.feature.chat.data.remote.dto.ChatTurnResponse
import com.untangle.feature.chat.data.remote.dto.CreateSessionResponse
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.ChatResponseType
import com.untangle.feature.chat.domain.model.CreatedTask
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.QuestionAnswer
import com.untangle.feature.chat.domain.model.SessionHistoryWindow
import com.untangle.feature.chat.domain.model.StoredMessage
import com.untangle.feature.chat.domain.model.StoredRow
import com.untangle.feature.chat.domain.model.Subtask
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.TaskPlacement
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
    private val conversations: ChatConversationDao = mockk(relaxed = true)
    private val taskFlusher: TaskFlusher = mockk { coEvery { flushPending(any()) } returns TaskFlushResult.NONE }
    private val repo =
        ChatRepositoryImpl(dao, remote, crashReporter, tti, transactions, conversations, taskFlusher)

    @Before
    fun setUp() {
        coEvery { transactions.run<Any?>(any()) } coAnswers { firstArg<suspend () -> Any?>().invoke() }
        coEvery { dao.nextSortOrder(any()) } returns 1024L
        coEvery { dao.getActiveParentsPlannedBetween(any(), any()) } returns emptyList()
        coEvery { dao.getActiveUndatedParents() } returns emptyList()
    }

    // callAi의 재시도·취소·TTI 계측은 엔드포인트 중립 로직이라 chat을 vehicle로 계속 대조한다
    // (dump/suggest/startDecompose 등 옛 엔드포인트 전용 시나리오만 제거).

    @Test
    fun `markDone returns only confirmed active transitions and skips missing or inactive rows`() = runTest {
        coEvery { dao.getTask("new-child") } returns taskEntity("new-child", parentId = "parent")
        coEvery { dao.getTask("done-child") } returns taskEntity("done-child", status = "done")
        coEvery { dao.getTask("archived-child") } returns taskEntity("archived-child", status = "archived")
        coEvery { dao.getTask("deleted-child") } returns null
        coEvery { dao.setStatus(any(), any(), any(), any()) } just Runs

        val changed = repo.markDone(listOf("new-child", "done-child", "archived-child", "deleted-child", "new-child"))

        assertThat(changed).containsExactly("new-child")
        coVerify(exactly = 1) { dao.setStatus("new-child", "done", any(), any()) }
        coVerify(exactly = 1) { dao.setStatus(any(), any(), any(), any()) }
    }

    @Test
    fun `applyTurn reports fresh split parent and child metadata and reports nothing on replay`() = runTest {
        val rows = mutableMapOf<String, TaskEntity>()
        coEvery { dao.getTask(any()) } coAnswers { rows[firstArg<String>()] }
        coEvery { dao.insertIfAbsent(any()) } coAnswers {
            val row = firstArg<TaskEntity>()
            if (rows.containsKey(row.id)) -1L else {
                rows[row.id] = row
                1L
            }
        }
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        val parent = Task(
            id = "parent", title = "split parent", description = "server memo", estimatedMinutes = 25,
            subtasks = listOf(Subtask("child", "first step")),
        )

        val created = repo.applyTurn("session", sent = emptyList(), received = listOf(parent))
        val replay = repo.applyTurn("session", sent = emptyList(), received = listOf(parent))

        assertThat(created).containsExactly(
            CreatedTask("parent", null, "split parent".length, "server memo".length, 25),
            CreatedTask("child", "parent", "first step".length, 0, null),
        ).inOrder()
        assertThat(rows["parent"]!!.memo).isEqualTo("server memo")
        assertThat(rows["child"]!!.memo).isNull()
        assertThat(replay).isEmpty()
        coVerify(exactly = 2) { dao.insertIfAbsent(any()) }
    }

    @Test
    fun `applyTurn reports only newly inserted child when split parent already exists`() = runTest {
        coEvery { dao.getTask("parent") } returns taskEntity("parent", memo = "existing memo")
        coEvery { dao.getTask("child") } returns null
        coEvery { dao.insertIfAbsent(any()) } returns 1L
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs

        val created = repo.applyTurn(
            "session", sent = emptyList(), received = listOf(Task("parent", "parent title", subtasks = listOf(Subtask("child", "step")))),
        )

        assertThat(created).containsExactly(CreatedTask("child", "parent", 4, 0, null))
        coVerify(exactly = 0) { dao.insertIfAbsent(match { it.id == "parent" }) }
    }

    @Test
    fun `applyTurn reports no creation for inactive parents or ignored tombstone insertion`() = runTest {
        for (status in listOf("done", "archived")) {
            coEvery { dao.getTask("parent") } returns taskEntity("parent", status = status)
            assertThat(repo.applyTurn(
                "session", sent = emptyList(), received = listOf(Task("parent", "title", subtasks = listOf(Subtask("child", "step")))),
            )).isEmpty()
        }
        coEvery { dao.getTask("parent") } returns null
        coEvery { dao.insertIfAbsent(any()) } returns -1L

        assertThat(repo.applyTurn(
            "session", sent = emptyList(), received = listOf(Task("parent", "title", subtasks = listOf(Subtask("child", "step")))),
        )).isEmpty()

        coVerify(exactly = 0) { dao.getTask("child") }
        coVerify(exactly = 0) { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `response type preserves question and bounds unknown wire values at repository boundary`() = runTest {
        val cases = listOf(
            ChatTurnResponse(type = "chat", message = "answer") to ChatResponseType.CHAT,
            ChatTurnResponse(type = "question", message = "question", options = listOf("choice")) to ChatResponseType.QUESTION,
            ChatTurnResponse(type = "tasks", message = "tasks", tasks = emptyList()) to ChatResponseType.TASKS,
            ChatTurnResponse(type = "future-private-type", message = "answer") to ChatResponseType.UNKNOWN,
            ChatTurnResponse(type = null, message = "answer") to ChatResponseType.UNKNOWN,
            ChatTurnResponse(type = "question", message = "") to ChatResponseType.QUESTION,
        )
        for ((response, expected) in cases) {
            coEvery { remote.chat(any(), any(), any(), any()) } returns response

            val turn = (repo.chat("session", "request", emptyList()) as ChatOutcome.Success).value

            assertThat(turn.responseType).isEqualTo(expected)
            if (expected == ChatResponseType.QUESTION) assertThat(turn).isInstanceOf(ChatTurn.Unknown::class.java)
        }
    }

    @Test
    fun `callAi retries a socket timeout and succeeds`() = runTest {
        coEvery { remote.chat(any(), any(), any(), any()) } throws
            SocketTimeoutException("read timed out") andThen
            ChatTurnResponse(type = "chat", message = "됐어요")

        val outcome = repo.chat("sess-1", "다시", emptyList())

        assertThat(outcome).isInstanceOf(ChatOutcome.Success::class.java)
        coVerify(exactly = 2) { remote.chat(any(), any(), any(), any()) }
    }

    @Test
    fun `callAi gives up after MAX_RETRIES on a persistent 503 and classifies the status`() = runTest {
        coEvery { remote.chat(any(), any(), any(), any()) } throws httpError(HttpResponseStatus.ServiceUnavailable)

        val outcome = repo.chat("sess-1", "다시", emptyList())

        assertThat(outcome).isInstanceOf(ChatOutcome.Failure::class.java)
        assertThat((outcome as ChatOutcome.Failure).status).isEqualTo(HttpResponseStatus.ServiceUnavailable)
        // 1 initial attempt + MAX_RETRIES(2) = 3 total calls.
        coVerify(exactly = 3) { remote.chat(any(), any(), any(), any()) }
    }

    @Test
    fun `a cancelled AI call propagates instead of being folded into a residual failure`() = runTest {
        // 화면을 떠나면 viewModelScope가 취소된다. 그 취소를 실패로 접으면 잔여 버킷으로 분류돼 가짜
        // non-fatal 리포트가 나가고(TTI도 FAILURE로 닫힌다) 백그라운드 전환마다 지표가 오염된다.
        coEvery { remote.chat(any(), any(), any(), any()) } coAnswers { awaitCancellation() }
        var outcome: ChatOutcome<*>? = null

        val job = launch { outcome = repo.chat("sess-1", "다시", emptyList()) }
        advanceUntilIdle()
        job.cancelAndJoin()

        assertThat(outcome).isNull() // 실패로 접히지 않고 호출부로 전파됐다
        verify(exactly = 0) { crashReporter.recordException(any()) }
        verify(exactly = 0) { crashReporter.log(any()) }
    }

    @Test
    fun `callAi stages every retry with its attempt number`() = runTest {
        coEvery { remote.chat(any(), any(), any(), any()) } throws httpError(HttpResponseStatus.ServiceUnavailable)

        repo.chat("sess-1", "다시", emptyList())

        verify(exactly = 1) { tti.stage(TtiStage.RETRY, mapOf("attempt" to "1")) }
        verify(exactly = 1) { tti.stage(TtiStage.RETRY, mapOf("attempt" to "2")) }
        verify(exactly = 0) { tti.stage(TtiStage.RESPONSE, any()) }
    }

    @Test
    fun `chat neither creates a session nor builds the list, sending the caller's tasks verbatim`() = runTest {
        val body = slot<ChatTurnRequest>()
        coEvery { remote.chat(any(), capture(body), any(), any()) } returns
            ChatTurnResponse(type = "chat", message = "언제까지?")

        val outcome = repo.chat(
            sessionId = "sess-1",
            message = "이사 준비해야 해요",
            tasks = listOf(
                Task(
                    id = "t1",
                    title = "이사 준비",
                    estimatedMinutes = 120,
                    subtasks = listOf(Subtask(id = "s1", title = "박스 사기")),
                ),
            ),
        )

        assertThat(outcome).isInstanceOf(ChatOutcome.Success::class.java)
        assertThat((outcome as ChatOutcome.Success).value).isEqualTo(ChatTurn.Chat("언제까지?", emptyList()))
        assertThat(body.captured.message).isEqualTo("이사 준비해야 해요")
        assertThat(body.captured.questionSetId).isNull()
        assertThat(body.captured.answers).isNull()
        assertThat(body.captured.tasks.map { it.id }).containsExactly("t1")
        assertThat(body.captured.tasks.single().estimatedMinutes).isEqualTo(120)
        assertThat(body.captured.tasks.single().subtasks.map { it.title }).containsExactly("박스 사기")
        coVerify(exactly = 1) { remote.chat("sess-1", any(), any(), any()) }
        // 세션 발급은 createSession 몫, 목록은 호출자가 든다 — strict mock이라 건드리면 여기서 터진다.
        coVerify(exactly = 0) { remote.createSession(any()) }
        coVerify(exactly = 0) { dao.getTasksPlannedFor(any()) }
    }

    @Test
    fun `chat retries a 503 with the same Idempotency-Key`() = runTest {
        val keys = mutableListOf<String>()
        coEvery { remote.chat(any(), any(), capture(keys), any()) } throws
            httpError(HttpResponseStatus.ServiceUnavailable) andThen
            ChatTurnResponse(type = "chat", message = "됐어요")

        val outcome = repo.chat("sess-1", "다시", emptyList())

        assertThat(outcome).isInstanceOf(ChatOutcome.Success::class.java)
        // 재시도는 서버 dedup을 타야 한다 — 키가 갈리면 같은 턴이 두 번 처리된다.
        assertThat(keys).hasSize(2)
        assertThat(keys.toSet()).hasSize(1)
    }

    @Test
    fun `chat flushes pending tasks first and every attempt carries that result`() = runTest {
        val flushes = mutableListOf<String>()
        coEvery { taskFlusher.flushPending(any()) } returns TaskFlushResult.FLUSHED
        coEvery { remote.chat(any(), any(), any(), capture(flushes)) } throws
            httpError(HttpResponseStatus.ServiceUnavailable) andThen
            ChatTurnResponse(type = "chat", message = "됐어요")

        repo.chat("sess-1", "브리핑해줘", emptyList())

        coVerifyOrder {
            taskFlusher.flushPending(any())
            remote.chat(any(), any(), any(), any())
        }
        // 재시도마다 다시 올리지 않는다 — 같은 턴은 처음 결과를 다시 싣는다.
        coVerify(exactly = 1) { taskFlusher.flushPending(any()) }
        assertThat(flushes).containsExactly("flushed", "flushed")
    }

    @Test
    fun `submitAnswers carries the flush result too`() = runTest {
        val flush = slot<String>()
        coEvery { taskFlusher.flushPending(any()) } returns TaskFlushResult.TIMEOUT
        coEvery { remote.chat(any(), any(), any(), capture(flush)) } returns ChatTurnResponse(type = "chat", message = "응")

        repo.submitAnswers("sess-1", "set-1", listOf(QuestionAnswer.Skip(1)), emptyList())

        assertThat(flush.captured).isEqualTo("timeout")
    }

    @Test
    fun `submitAnswers sends the set id and answers without a message and retries with the same key`() = runTest {
        val bodies = mutableListOf<ChatTurnRequest>()
        val keys = mutableListOf<String>()
        coEvery { remote.chat(any(), capture(bodies), capture(keys), any()) } throws
            httpError(HttpResponseStatus.ServiceUnavailable) andThen
            ChatTurnResponse(type = "chat", message = "고마워요")

        val outcome = repo.submitAnswers(
            "sess-1",
            "set-1",
            listOf(QuestionAnswer.Choice(1, 2), QuestionAnswer.Skip(2)),
            emptyList(),
        )

        assertThat(outcome).isInstanceOf(ChatOutcome.Success::class.java)
        assertThat(bodies.last()).isEqualTo(
            ChatTurnRequest(
                tasks = emptyList(),
                questionSetId = "set-1",
                answers = listOf(AnswerRequestDto(1, "choice", optionId = 2), AnswerRequestDto(2, "skip")),
            ),
        )
        assertThat(keys.toSet()).hasSize(1)
    }

    @Test
    fun `chat maps a transient 429 to a rate-limited failure, not a spent quota`() = runTest {
        coEvery { remote.chat(any(), any(), any(), any()) } throws httpError(
            HttpResponseStatus.TooManyRequests,
            body = """{"type":"about:blank","title":"Too many requests","status":429}""",
        )

        val outcome = repo.chat("sess-1", "다시", emptyList())

        assertThat(outcome).isEqualTo(
            ChatOutcome.Failure(HttpResponseStatus.TooManyRequests, quotaExceeded = false),
        )
        coVerify(exactly = 1) { remote.chat(any(), any(), any(), any()) }
    }

    @Test
    fun `chat flags the one 429 whose body says the quota is spent`() = runTest {
        coEvery { remote.chat(any(), any(), any(), any()) } throws httpError(
            HttpResponseStatus.TooManyRequests,
            body = """{"type":"about:blank","title":"Quota exceeded","status":429,"detail":"daily limit"}""",
        )

        val outcome = repo.chat("sess-1", "다시", emptyList())

        assertThat((outcome as ChatOutcome.Failure).quotaExceeded).isTrue()
        assertThat(outcome.status).isEqualTo(HttpResponseStatus.TooManyRequests)
    }

    @Test
    fun `chat treats an unparseable or absent 429 body as a transient rate limit`() = runTest {
        // 단정할 근거가 없으면 "잠시 몰림" — 틀린 쪽으로 기울어도 사용자는 다시 시도할 수 있다.
        coEvery { remote.chat(any(), any(), any(), any()) } throws
            httpError(HttpResponseStatus.TooManyRequests, body = "<html>429</html>")
        assertThat((repo.chat("s", "m", emptyList()) as ChatOutcome.Failure).quotaExceeded).isFalse()

        coEvery { remote.chat(any(), any(), any(), any()) } throws httpError(HttpResponseStatus.TooManyRequests)
        assertThat((repo.chat("s", "m", emptyList()) as ChatOutcome.Failure).quotaExceeded).isFalse()
    }

    @Test
    fun `submitAnswers flags only the 409 whose code says the set was already answered`() = runTest {
        val answers = listOf(QuestionAnswer.Skip(1))
        coEvery { remote.chat(any(), any(), any(), any()) } throws httpError(
            HttpResponseStatus.Conflict,
            body = """{"type":"about:blank","title":"Conflict","status":409,"code":"question_set_not_pending"}""",
        )
        assertThat((repo.submitAnswers("s", "set-1", answers, emptyList()) as ChatOutcome.Failure).bundleNotPending)
            .isTrue()

        coEvery { remote.chat(any(), any(), any(), any()) } throws httpError(
            HttpResponseStatus.Conflict,
            body = """{"type":"about:blank","title":"Conflict","status":409,"code":"other"}""",
        )
        assertThat((repo.submitAnswers("s", "set-1", answers, emptyList()) as ChatOutcome.Failure).bundleNotPending)
            .isFalse()
    }

    @Test
    fun `submitAnswers treats a server 422 as a closed set but not a plain chat 422`() = runTest {
        coEvery { remote.chat(any(), any(), any(), any()) } throws httpError(HttpResponseStatus.UnprocessableEntity)

        assertThat((repo.submitAnswers("s", "set-1", listOf(QuestionAnswer.Skip(1)), emptyList()) as ChatOutcome.Failure).bundleNotPending)
            .isTrue()
        assertThat((repo.chat("s", "m", emptyList()) as ChatOutcome.Failure).bundleNotPending).isFalse()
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
    fun `chat does not send a list whose task has more subtasks than the server accepts`() = runTest {
        val subtasks = (1..16).map { Subtask(id = "s$it", title = "단계 $it") }

        val outcome = repo.chat(
            "sess-1",
            "다시",
            listOf(Task(id = "t1", title = "보고서 쓰기", subtasks = subtasks)),
        )

        assertThat(outcome).isEqualTo(
            ChatOutcome.Failure(HttpResponseStatus.UnprocessableEntity, oversizedTaskTitle = "보고서 쓰기"),
        )
        coVerify(exactly = 0) { remote.chat(any(), any(), any(), any()) }
    }

    @Test
    fun `chat fails a 422 immediately without retrying`() = runTest {
        coEvery { remote.chat(any(), any(), any(), any()) } throws httpError(HttpResponseStatus.UnprocessableEntity)

        val outcome = repo.chat("sess-1", "다시", emptyList())

        assertThat(outcome).isEqualTo(
            ChatOutcome.Failure(HttpResponseStatus.UnprocessableEntity, quotaExceeded = false),
        )
        coVerify(exactly = 1) { remote.chat(any(), any(), any(), any()) }
    }

    @Test
    fun `chat maps a persistent socket timeout to a null status`() = runTest {
        coEvery { remote.chat(any(), any(), any(), any()) } throws SocketTimeoutException()

        val outcome = repo.chat("sess-1", "다시", emptyList())

        assertThat((outcome as ChatOutcome.Failure).status).isNull()
        assertThat(outcome.quotaExceeded).isFalse()
        coVerify(exactly = 3) { remote.chat(any(), any(), any(), any()) }
    }

    @Test
    fun `createSession hands the caller the issued session id`() = runTest {
        coEvery { remote.createSession(any()) } returns CreateSessionResponse(sessionId = "sess-42")

        val outcome = repo.createSession()

        assertThat((outcome as ChatOutcome.Success).value).isEqualTo("sess-42")
    }

    @Test
    fun `createSession fails with a null status when the response carries no session id`() = runTest {
        // HTTP는 성공했으므로 status로 실을 코드가 없다 — 잔여 실패다.
        coEvery { remote.createSession(any()) } returns CreateSessionResponse(sessionId = null)

        val outcome = repo.createSession()

        assertThat((outcome as ChatOutcome.Failure).status).isNull()
        assertThat(outcome.quotaExceeded).isFalse()
    }

    // ---- 세션 작업 목록 · 스냅샷 반영 ------------------------------------------------

    @Test
    fun `sessionTasks lifts every active task assigned to today, in home order`() = runTest {
        val tasks = (1..8).map { taskEntity("t$it", sortOrder = it * 1024L) }
        coEvery { dao.getTasksPlannedFor(logicalTodayKey()) } returns
            listOf(taskEntity("t0", memo = "메모", sortOrder = 512L)) + tasks
        coEvery { dao.observeSubtasks(any<String>()) } returns flowOf(emptyList())

        val lifted = repo.sessionTasks()

        assertThat(lifted.map { it.id })
            .containsExactly("t0", "t1", "t2", "t3", "t4", "t5", "t6", "t7", "t8").inOrder()
        assertThat(lifted.first().description).isEqualTo("메모")
        assertThat(lifted.last().description).isEmpty()
        coVerify(exactly = 1) { dao.getTasksPlannedFor(logicalTodayKey()) }
    }

    @Test
    fun `sessionTasks filters out a done parent, keeping only active ones in order`() = runTest {
        coEvery { dao.getTasksPlannedFor(any()) } returns listOf(
            taskEntity("t1", sortOrder = 1024L),
            taskEntity("t2", status = "done", sortOrder = 2048L),
            taskEntity("t3", sortOrder = 3072L),
        )
        coEvery { dao.observeSubtasks(any<String>()) } returns flowOf(emptyList())

        assertThat(repo.sessionTasks().map { it.id }).containsExactly("t1", "t3").inOrder()
    }

    @Test
    fun `sessionTasks drops a sample parent together with its subtasks and keeps the rest`() = runTest {
        coEvery { dao.getTasksPlannedFor(any()) } returns listOf(
            taskEntity("t1", sortOrder = 1024L),
            taskEntity("sample", isSample = true, sortOrder = 2048L),
            taskEntity("t3", sortOrder = 3072L),
        )
        coEvery { dao.observeSubtasks(any<String>()) } returns flowOf(emptyList())

        assertThat(repo.sessionTasks().map { it.id }).containsExactly("t1", "t3").inOrder()
        coVerify(exactly = 0) { dao.observeSubtasks("sample") }
    }

    @Test
    fun `getSplitTargetTitle refuses a sample task`() = runTest {
        coEvery { dao.getTask("sample") } returns taskEntity("sample", isSample = true)
        coEvery { dao.getTask("t1") } returns taskEntity("t1")

        assertThat(repo.getSplitTargetTitle("sample")).isNull()
        assertThat(repo.getSplitTargetTitle("t1")).isNotNull()
    }

    @Test
    fun `sessionTasks keeps only active subtasks, in sort order`() = runTest {
        coEvery { dao.getTasksPlannedFor(any()) } returns listOf(taskEntity("t1"))
        coEvery { dao.observeSubtasks("t1") } returns flowOf(
            listOf(
                taskEntity("b", parentId = "t1", sortOrder = 2048L),
                taskEntity("done", parentId = "t1", status = "done", sortOrder = 1L),
                taskEntity("a", parentId = "t1", sortOrder = 1024L),
            ),
        )

        assertThat(repo.sessionTasks().single().subtasks.map { it.id }).containsExactly("a", "b").inOrder()
    }

    // ---- 세션 목록의 일정 — 오늘 뒤에 가까운 날부터 15건까지 --------------------------------------

    private fun dayKey(offset: Long): String =
        logicalToday().plusDays(offset).format(DateTimeFormatter.ISO_LOCAL_DATE)

    private fun stubToday(rows: List<TaskEntity>) {
        coEvery { dao.getTasksPlannedFor(logicalTodayKey()) } returns rows
        coEvery { dao.observeSubtasks(any<String>()) } returns flowOf(emptyList())
    }

    private fun stubSchedule(rows: List<TaskEntity>) {
        coEvery { dao.getActiveParentsPlannedBetween(any(), any()) } coAnswers {
            val from = firstArg<String>()
            val to = secondArg<String>()
            rows.filter { row ->
                val day = row.plannedFor ?: return@filter false
                row.parentId == null && row.status == "active" && !row.isSample && row.deletedAt == null &&
                    day in from..to
            }
        }
    }

    private fun todayRows(count: Int): List<TaskEntity> =
        (1..count).map { taskEntity("t$it", sortOrder = it * 1024L) }

    @Test
    fun `sessionTasks lists today first with its date and time, then the nearest other days, future before past`() =
        runTest {
            val today = logicalTodayKey()
            stubToday(
                listOf(
                    taskEntity("a", plannedTime = "09:00", sortOrder = 1024L),
                    taskEntity("b", sortOrder = 2048L),
                ),
            )
            stubSchedule(
                listOf(
                    // 오늘 행은 일정으로 다시 싣지 않는다.
                    taskEntity("a", plannedFor = today, plannedTime = "09:00"),
                    taskEntity("p1", plannedFor = dayKey(-1)),
                    taskEntity("f1", plannedFor = dayKey(1), plannedTime = "10:00"),
                    taskEntity("f1n", plannedFor = dayKey(1)),
                    taskEntity("f1e", plannedFor = dayKey(1), plannedTime = "08:00"),
                    taskEntity("p1t", plannedFor = dayKey(-1), plannedTime = "07:00"),
                    taskEntity("f2", plannedFor = dayKey(2), sortOrder = 2048L),
                    taskEntity("f2b", plannedFor = dayKey(2), sortOrder = 1024L),
                    taskEntity("p3", plannedFor = dayKey(-3)),
                    taskEntity("f5", plannedFor = dayKey(5)),
                ),
            )

            val listed = repo.sessionTasks()

            assertThat(listed.map { it.id }).containsExactly(
                "a", "b", "f1e", "f1", "f1n", "p1t", "p1", "f2b", "f2", "p3", "f5",
            ).inOrder()
            assertThat(listed[0].plannedFor).isEqualTo(today)
            assertThat(listed[0].plannedTime).isEqualTo("09:00")
            assertThat(listed[1].plannedFor).isEqualTo(today)
            assertThat(listed[1].plannedTime).isNull()
            val scheduled = listed.single { it.id == "f1e" }
            assertThat(scheduled.plannedFor).isEqualTo(dayKey(1))
            assertThat(scheduled.plannedTime).isEqualTo("08:00")
        }

    @Test
    fun `sessionTasks carries a schedule item's active subtasks in sort order`() = runTest {
        stubToday(emptyList())
        stubSchedule(listOf(taskEntity("f1", plannedFor = dayKey(1))))
        coEvery { dao.observeSubtasks("f1") } returns flowOf(
            listOf(
                taskEntity("b", parentId = "f1", sortOrder = 2048L),
                taskEntity("done", parentId = "f1", status = "done", sortOrder = 1L),
                taskEntity("a", parentId = "f1", sortOrder = 1024L),
            ),
        )

        assertThat(repo.sessionTasks().single().subtasks.map { it.id }).containsExactly("a", "b").inOrder()
    }

    @Test
    fun `sessionTasks fills the schedule only up to 15 in total`() = runTest {
        stubToday(todayRows(10))
        stubSchedule((1..10).map { taskEntity("f$it", plannedFor = dayKey(it.toLong())) })

        val listed = repo.sessionTasks()

        assertThat(listed).hasSize(15)
        assertThat(listed.take(10).map { it.id }).containsExactlyElementsIn((1..10).map { "t$it" }).inOrder()
        assertThat(listed.drop(10).map { it.id }).containsExactly("f1", "f2", "f3", "f4", "f5").inOrder()
    }

    @Test
    fun `sessionTasks reads no schedule once today fills 15`() = runTest {
        stubSchedule(listOf(taskEntity("f1", plannedFor = dayKey(1))))

        for (count in listOf(15, 16)) {
            stubToday(todayRows(count))

            assertThat(repo.sessionTasks().map { it.id })
                .containsExactlyElementsIn((1..count).map { "t$it" }).inOrder()
        }

        coVerify(exactly = 0) { dao.getActiveParentsPlannedBetween(any(), any()) }
    }

    @Test
    fun `today's list is capped at 20 for the request but not for the split targets`() = runTest {
        stubToday(todayRows(25))
        stubSchedule(listOf(taskEntity("f1", plannedFor = dayKey(1))))

        assertThat(repo.sessionTasks().map { it.id }).containsExactlyElementsIn((1..20).map { "t$it" }).inOrder()
        assertThat(repo.splitTargetTasks().map { it.id }).containsExactlyElementsIn((1..25).map { "t$it" }).inOrder()
        coVerify(exactly = 0) { dao.getActiveParentsPlannedBetween(any(), any()) }
    }

    @Test
    fun `sessionTasks reads the schedule from 7 days back to 14 days ahead, both ends included`() = runTest {
        stubToday(emptyList())
        stubSchedule(
            listOf(
                taskEntity("past8", plannedFor = dayKey(-8)),
                taskEntity("past7", plannedFor = dayKey(-7)),
                taskEntity("future14", plannedFor = dayKey(14)),
                taskEntity("future15", plannedFor = dayKey(15)),
            ),
        )

        assertThat(repo.sessionTasks().map { it.id }).containsExactly("past7", "future14").inOrder()
        coVerify(exactly = 1) { dao.getActiveParentsPlannedBetween(dayKey(-7), dayKey(14)) }
    }

    @Test
    fun `sessionTasks lists the undated todo items after today and before other days, with no date`() = runTest {
        stubToday(todayRows(2))
        coEvery { dao.getActiveUndatedParents() } returns listOf(taskEntity("todo1"), taskEntity("todo2"))
        stubSchedule(listOf(taskEntity("f1", plannedFor = dayKey(1))))

        val listed = repo.sessionTasks()

        assertThat(listed.map { it.id }).containsExactly("t1", "t2", "todo1", "todo2", "f1").inOrder()
        assertThat(listed.single { it.id == "todo1" }.plannedFor).isNull()
        assertThat(listed.single { it.id == "todo1" }.plannedTime).isNull()
    }

    @Test
    fun `sessionTasks fills todo items and then the schedule only up to 15 in total`() = runTest {
        stubToday(todayRows(10))
        coEvery { dao.getActiveUndatedParents() } returns (1..3).map { taskEntity("todo$it") }
        stubSchedule((1..10).map { taskEntity("f$it", plannedFor = dayKey(it.toLong())) })

        assertThat(repo.sessionTasks().drop(10).map { it.id })
            .containsExactly("todo1", "todo2", "todo3", "f1", "f2").inOrder()

        coEvery { dao.getActiveUndatedParents() } returns (1..8).map { taskEntity("todo$it") }

        assertThat(repo.sessionTasks().drop(10).map { it.id })
            .containsExactly("todo1", "todo2", "todo3", "todo4", "todo5").inOrder()
    }

    @Test
    fun `sessionTasks adds the split target the caps left out`() = runTest {
        stubToday(todayRows(3))
        coEvery { dao.getActiveUndatedParents() } returns (1..20).map { taskEntity("todo$it") }
        coEvery { dao.getTask("todo13") } returns taskEntity("todo13")

        val listed = repo.sessionTasks(targetId = "todo13")

        assertThat(listed.map { it.id })
            .containsExactlyElementsIn(listOf("t1", "t2", "t3") + (1..13).map { "todo$it" }).inOrder()
        assertThat(listed.last().plannedFor).isNull()
    }

    @Test
    fun `sessionTasks drops the last listed task to fit the split target under the server limit`() = runTest {
        stubToday(todayRows(20))
        coEvery { dao.getTask("todo1") } returns taskEntity("todo1")

        assertThat(repo.sessionTasks(targetId = "todo1").map { it.id })
            .containsExactlyElementsIn((1..19).map { "t$it" } + "todo1").inOrder()
    }

    @Test
    fun `sessionTasks never adds a split target that is a subtask, done or a sample`() = runTest {
        stubToday(emptyList())
        stubSchedule(emptyList())
        coEvery { dao.getTask("sub") } returns taskEntity("sub", parentId = "p")
        coEvery { dao.getTask("done") } returns taskEntity("done", status = "done")
        coEvery { dao.getTask("sample") } returns taskEntity("sample", isSample = true)

        listOf("sub", "done", "sample").forEach { assertThat(repo.sessionTasks(targetId = it)).isEmpty() }
    }

    @Test
    fun `sessionTasks adds referenced tasks of any status or date that the list left out`() = runTest {
        stubToday(todayRows(2))
        coEvery { dao.getActiveUndatedParents() } returns emptyList()
        stubSchedule(emptyList())
        coEvery { dao.getTask("done") } returns taskEntity("done", status = "done")
        coEvery { dao.getTask("far") } returns taskEntity("far", plannedFor = dayKey(40))
        coEvery { dao.getTask("sample") } returns taskEntity("sample", isSample = true)
        coEvery { dao.getTask("gone") } returns null

        val listed = repo.sessionTasks(referencedIds = listOf("t2", "done", "far", "sample", "gone", "done"))

        assertThat(listed.map { it.id }).containsExactly("t1", "t2", "done", "far").inOrder()
        assertThat(listed.single { it.id == "far" }.plannedFor).isEqualTo(dayKey(40))
    }

    @Test
    fun `sessionTasks drops unreferenced listed tasks from the end to fit referenced ones under the server limit`() =
        runTest {
            stubToday(todayRows(20))
            coEvery { dao.getTask("todo1") } returns taskEntity("todo1")
            coEvery { dao.getTask("x") } returns taskEntity("x", status = "done")
            coEvery { dao.getTask("y") } returns taskEntity("y")

            val listed = repo.sessionTasks(targetId = "todo1", referencedIds = listOf("t20", "x", "y"))

            assertThat(listed.map { it.id })
                .containsExactlyElementsIn((1..16).map { "t$it" } + listOf("t20", "todo1", "x", "y")).inOrder()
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

    @Test
    fun `splitTargetTasks lists today's tasks then the undated ones, never the schedule`() = runTest {
        stubToday(
            listOf(
                taskEntity("t1", plannedTime = "09:00"),
                taskEntity("done", status = "done"),
                taskEntity("archived", status = "archived"),
                taskEntity("sample", isSample = true),
            ),
        )
        stubSchedule(listOf(taskEntity("f1", plannedFor = dayKey(1))))
        coEvery { dao.getActiveUndatedParents() } returns listOf(taskEntity("todo"))

        val tasks = repo.splitTargetTasks()

        assertThat(tasks.map { it.id }).containsExactly("t1", "todo").inOrder()
        assertThat(tasks.first().plannedFor).isEqualTo(logicalTodayKey())
        assertThat(tasks.first().plannedTime).isEqualTo("09:00")
        assertThat(tasks.last().plannedFor).isNull()
        coVerify(exactly = 0) { dao.getActiveParentsPlannedBetween(any(), any()) }
    }

    @Test
    fun `chat sends each task's planned date and time`() = runTest {
        val body = slot<ChatTurnRequest>()
        coEvery { remote.chat(any(), capture(body), any(), any()) } returns ChatTurnResponse(type = "chat", message = "응")

        repo.chat(
            sessionId = "sess-1",
            message = "옮겨줘",
            tasks = listOf(
                Task(id = "t1", title = "일정", plannedFor = "2026-10-13", plannedTime = "09:30"),
                Task(id = "t2", title = "미정"),
            ),
        )

        assertThat(body.captured.tasks.map { it.plannedFor }).containsExactly("2026-10-13", null).inOrder()
        assertThat(body.captured.tasks.map { it.plannedTime }).containsExactly("09:30", null).inOrder()
    }

    // ---- 스냅샷 반영 — applyTurn · applySplit ------------------------------------------------

    @Test
    fun `applyTurn inserts an undated unseen task as a todo item with the session origin and the next sort order`() =
        runTest {
            val captured = mutableListOf<TaskEntity>()
            coEvery { dao.getTask(any()) } returns null
            coEvery { dao.insertIfAbsent(capture(captured)) } returns 1L
            coEvery { dao.nextSortOrder(null) } returnsMany listOf(1024L, 2048L)

            repo.applyTurn(
                sessionId = "s1",
                sent = emptyList(),
                received = listOf(sessionTask("n1", description = ""), sessionTask("n2", description = "설명")),
            )

            assertThat(captured.map { it.id }).containsExactly("n1", "n2").inOrder()
            assertThat(captured.map { it.sortOrder }).containsExactly(1024L, 2048L).inOrder()
            coVerify(exactly = 2) { dao.nextSortOrder(null) }
            assertThat(captured.map { it.plannedFor }).containsExactly(null, null)
            assertThat(captured.map { it.sourceSessionId }).containsExactly("s1", "s1")
            assertThat(captured.map { it.memo }).containsExactly(null, "설명").inOrder()
        }

    @Test
    fun `applyTurn updates an existing active task through updateSnapshot, never insert`() = runTest {
        coEvery { dao.getTask("t1") } returns taskEntity("t1", title = "옛 제목", memo = "옛 메모")
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(Task(id = "t1", title = "옛 제목", description = "옛 메모")),
            received = listOf(sessionTask("t1", title = "새 제목", description = "새 메모")),
        )

        coVerify(exactly = 1) { dao.updateSnapshot("t1", "새 제목", "새 메모", any(), any(), any()) }
        coVerify(exactly = 0) { dao.insertIfAbsent(any()) }
    }

    private suspend fun insertPlanned(plannedFor: String?, plannedTime: String?): TaskEntity {
        val inserted = mutableListOf<TaskEntity>()
        coEvery { dao.getTask(any()) } returns null
        coEvery { dao.insertIfAbsent(capture(inserted)) } returns 1L

        repo.applyTurn(
            sessionId = "s1",
            sent = emptyList(),
            received = listOf(Task(id = "n1", title = "task-n1", plannedFor = plannedFor, plannedTime = plannedTime)),
        )

        return inserted.single()
    }

    @Test
    fun `applyTurn stores the card's date and time on a new task`() = runTest {
        val row = insertPlanned(plannedFor = "2099-01-02", plannedTime = "09:30")

        assertThat(row.plannedFor).isEqualTo("2099-01-02")
        assertThat(row.plannedTime).isEqualTo("09:30")
    }

    @Test
    fun `applyTurn stores a past card date as it is`() = runTest {
        val row = insertPlanned(plannedFor = "2020-01-02", plannedTime = "09:30")

        assertThat(row.plannedFor).isEqualTo("2020-01-02")
        assertThat(row.plannedTime).isEqualTo("09:30")
    }

    @Test
    fun `applyTurn files a new task with a time but no date as a todo item without the time`() = runTest {
        val row = insertPlanned(plannedFor = null, plannedTime = "09:30")

        assertThat(row.plannedFor).isNull()
        assertThat(row.plannedTime).isNull()
    }

    @Test
    fun `applySplit stores an undated new parent without a date and its new subtasks under today`() = runTest {
        val inserted = mutableListOf<TaskEntity>()
        coEvery { dao.getTask(any()) } returns null
        coEvery { dao.insertIfAbsent(capture(inserted)) } returns 1L

        repo.applySplit(
            sessionId = "s1",
            baseline = null,
            card = Task(id = "p", title = "새 할 일", plannedTime = "09:30", subtasks = listOf(Subtask("a", "첫 단계"))),
        )

        assertThat(inserted.map { it.id to it.plannedFor })
            .containsExactly("p" to null, "a" to logicalTodayKey()).inOrder()
        assertThat(inserted.first().plannedTime).isNull()
        assertThat(inserted.first().estimatedMinutes).isNull()
    }

    @Test
    fun `applyDump stores an undated new task without a date and a dated one on its date with the default estimate`() =
        runTest {
            val inserted = mutableListOf<TaskEntity>()
            coEvery { dao.getTask(any()) } returns null
            coEvery { dao.insertIfAbsent(capture(inserted)) } returns 1L

            repo.applyDump(
                sessionId = "s1",
                items = listOf(Task(id = "u", title = "빨래"), Task(id = "d", title = "장보기", plannedFor = "2026-10-16")),
            )

            assertThat(inserted.map { Triple(it.id, it.plannedFor, it.estimatedMinutes) })
                .containsExactly(Triple("u", null, null), Triple("d", "2026-10-16", 60)).inOrder()
        }

    @Test
    fun `getPlacement reads the stored date, time and estimate, null once the row is gone or not active`() = runTest {
        coEvery { dao.getTask("p") } returns
            taskEntity("p", plannedFor = "2026-10-16", plannedTime = "14:00", estimatedMinutes = 30)
        coEvery { dao.getTask("done") } returns taskEntity("done", plannedFor = "2026-10-16", status = "done")
        coEvery { dao.getTask("gone") } returns null

        assertThat(repo.getPlacement("p")).isEqualTo(TaskPlacement("2026-10-16", "14:00", 30))
        assertThat(repo.getPlacement("done")).isNull()
        assertThat(repo.getPlacement("gone")).isNull()
    }

    @Test
    fun `applyTurn stores a one-hour estimate on a new task only when the card has a date but no estimate`() =
        runTest {
            assertThat(insertPlanned(plannedFor = "2099-01-02", plannedTime = null).estimatedMinutes).isEqualTo(60)
            assertThat(insertPlanned(plannedFor = null, plannedTime = null).estimatedMinutes).isNull()
        }

    @Test
    fun `applyTurn leaves an existing task's missing estimate alone when the AI dates it`() = runTest {
        val today = logicalTodayKey()
        coEvery { dao.getTask("t1") } returns taskEntity("t1", plannedFor = today)
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(Task(id = "t1", title = "task-t1", plannedFor = today)),
            received = listOf(Task(id = "t1", title = "task-t1", plannedFor = dayKey(2))),
        )

        verifyNothingWritten("t1")
        coVerify(exactly = 1) { dao.setPlannedDateTime("t1", dayKey(2), null, any()) }
    }

    @Test
    fun `applySplit stores a one-hour estimate on an existing parent the card dates without an estimate`() = runTest {
        coEvery { dao.getTask("p") } returns taskEntity("p")
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs

        repo.applySplit(
            sessionId = "s1",
            baseline = Task(id = "p", title = "task-p"),
            card = Task(id = "p", title = "task-p", plannedFor = dayKey(2)),
        )

        verifyPlanWritten("p", estimatedMinutes = 60, remindAt = null)
    }

    @Test
    fun `applyTurn applies an AI reschedule with its shifted reminder, with a time and without one`() = runTest {
        val today = logicalTodayKey()
        val target = dayKey(3)
        for (id in listOf("t1", "t2")) {
            coEvery { dao.getTask(id) } returns
                taskEntity(id, plannedFor = today, plannedTime = "08:00", remindAt = remindSent)
        }
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf("t1", "t2").map {
                Task(id = it, title = "task-$it", remindAt = remindSent, plannedFor = today, plannedTime = "08:00")
            },
            received = listOf(
                Task(id = "t1", title = "task-t1", remindAt = remindAi, plannedFor = target, plannedTime = "09:30"),
                Task(id = "t2", title = "task-t2", remindAt = remindAi, plannedFor = target),
            ),
        )

        coVerify(exactly = 1) { dao.setPlannedDateTime("t1", target, "09:30", any()) }
        coVerify(exactly = 1) { dao.setPlannedDateTime("t2", target, null, any()) }
        verifyPlanWritten("t1", estimatedMinutes = null, remindAt = remindAi)
        verifyPlanWritten("t2", estimatedMinutes = null, remindAt = remindAi)
    }

    @Test
    fun `applyTurn keeps the date or time the user moved after sending`() = runTest {
        val today = logicalTodayKey()
        coEvery { dao.getTask("date") } returns taskEntity("date", plannedFor = dayKey(5), plannedTime = "08:00")
        coEvery { dao.getTask("time") } returns taskEntity("time", plannedFor = today, plannedTime = "18:00")
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf("date", "time").map {
                Task(id = it, title = "task-$it", plannedFor = today, plannedTime = "08:00")
            },
            received = listOf("date", "time").map {
                Task(id = it, title = "task-$it", plannedFor = dayKey(3), plannedTime = "09:30")
            },
        )

        coVerify(exactly = 0) { dao.setPlannedDateTime(any(), any(), any(), any()) }
    }

    @Test
    fun `applyTurn drops the reminder that followed a schedule change the user overrode`() = runTest {
        val today = logicalTodayKey()
        val remind = "2026-10-08T00:50:00Z"
        coEvery { dao.getTask("p") } returns
            taskEntity("p", plannedFor = dayKey(5), plannedTime = "08:00", remindAt = remind)
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(Task(id = "p", title = "task-p", plannedFor = today, plannedTime = "08:00", remindAt = remind)),
            received = listOf(
                Task(
                    id = "p", title = "task-p", plannedFor = dayKey(3), plannedTime = "08:00",
                    remindAt = "2026-10-10T00:50:00Z",
                ),
            ),
        )

        coVerify(exactly = 0) { dao.setPlannedDateTime(any(), any(), any(), any()) }
        coVerify(exactly = 0) { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `applyTurn dates an undated todo item the AI scheduled`() = runTest {
        coEvery { dao.getTask("t1") } returns taskEntity("t1", remindAt = remindSent)
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(Task(id = "t1", title = "task-t1", remindAt = remindSent)),
            received = listOf(
                Task(id = "t1", title = "task-t1", remindAt = remindSent, plannedFor = dayKey(1), plannedTime = "15:00"),
            ),
        )

        coVerify(exactly = 1) { dao.setPlannedDateTime("t1", dayKey(1), "15:00", any()) }
        verifyNothingWritten("t1")
    }

    @Test
    fun `applyTurn keeps the date the user gave a sent todo item while waiting`() = runTest {
        val remind = "2026-10-08T00:50:00Z"
        coEvery { dao.getTask("t1") } returns
            taskEntity("t1", plannedFor = dayKey(5), plannedTime = "08:00", remindAt = remind)
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(Task(id = "t1", title = "task-t1", remindAt = remind)),
            received = listOf(
                Task(
                    id = "t1", title = "task-t1", plannedFor = dayKey(1), plannedTime = "15:00",
                    remindAt = "2026-10-10T00:50:00Z",
                ),
            ),
        )

        coVerify(exactly = 0) { dao.setPlannedDateTime(any(), any(), any(), any()) }
        verifyNothingWritten("t1")
    }

    @Test
    fun `applyTurn moves a scheduled task back to the todo list when the AI clears its schedule`() = runTest {
        coEvery { dao.getTask("t1") } returns
            taskEntity("t1", plannedFor = dayKey(1), plannedTime = "15:00", remindAt = remindSent)
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(
                Task(id = "t1", title = "task-t1", remindAt = remindSent, plannedFor = dayKey(1), plannedTime = "15:00"),
            ),
            // 시작 시각에 묶인 알림은 AI가 함께 지워 보낸다.
            received = listOf(Task(id = "t1", title = "task-t1", remindAt = null, scheduleCleared = true)),
        )

        coVerify(exactly = 1) { dao.setPlannedDateTime("t1", null, null, any()) }
        verifyPlanWritten("t1", estimatedMinutes = null, remindAt = null)
    }

    @Test
    fun `applyTurn keeps the schedule and reminder the user moved while the AI cleared it`() = runTest {
        coEvery { dao.getTask("t1") } returns
            taskEntity("t1", plannedFor = dayKey(2), plannedTime = "15:00", remindAt = remindSent)
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(
                Task(id = "t1", title = "task-t1", remindAt = remindSent, plannedFor = dayKey(1), plannedTime = "15:00"),
            ),
            received = listOf(Task(id = "t1", title = "task-t1", remindAt = null, scheduleCleared = true)),
        )

        coVerify(exactly = 0) { dao.setPlannedDateTime(any(), any(), any(), any()) }
        verifyNothingWritten("t1")
    }

    @Test
    fun `applyTurn clears the reminder the user changed while the AI cleared the schedule`() = runTest {
        coEvery { dao.getTask("t1") } returns
            taskEntity("t1", plannedFor = dayKey(1), plannedTime = "15:00", remindAt = "2026-09-11T00:30:00.000Z")
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(
                Task(id = "t1", title = "task-t1", remindAt = remindSent, plannedFor = dayKey(1), plannedTime = "15:00"),
            ),
            received = listOf(Task(id = "t1", title = "task-t1", remindAt = null, scheduleCleared = true)),
        )

        coVerify(exactly = 1) { dao.setPlannedDateTime("t1", null, null, any()) }
        verifyPlanWritten("t1", estimatedMinutes = null, remindAt = null)
    }

    @Test
    fun `applyTurn writes nothing when the AI clears the schedule of an already undated task`() = runTest {
        coEvery { dao.getTask("t1") } returns taskEntity("t1")
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(Task(id = "t1", title = "task-t1")),
            received = listOf(Task(id = "t1", title = "task-t1", scheduleCleared = true)),
        )

        coVerify(exactly = 0) { dao.setPlannedDateTime(any(), any(), any(), any()) }
        verifyNothingWritten("t1")
    }

    @Test
    fun `applySplit keeps an other-day parent on its day when the card only sets a start time`() = runTest {
        coEvery { dao.getTask("p") } returns taskEntity("p", plannedFor = dayKey(5))
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs

        repo.applySplit(
            sessionId = "s1",
            baseline = Task(id = "p", title = "task-p", plannedFor = dayKey(5)),
            card = Task(id = "p", title = "task-p", plannedFor = dayKey(5), plannedTime = "15:00"),
        )

        coVerify(exactly = 1) { dao.setPlannedDateTime("p", dayKey(5), "15:00", any()) }
    }

    @Test
    fun `applySplit writes the card's date over a baseline that carried none`() = runTest {
        coEvery { dao.getTask("p") } returns taskEntity("p", plannedFor = dayKey(5), plannedTime = "18:00")
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs

        repo.applySplit(
            sessionId = "s1",
            baseline = Task(id = "p", title = "task-p"),
            card = Task(id = "p", title = "task-p", plannedFor = dayKey(3), plannedTime = "09:30"),
        )

        coVerify(exactly = 1) { dao.setPlannedDateTime("p", dayKey(3), "09:30", any()) }
    }

    @Test
    fun `applySplit clears the date, time and reminder of an existing parent the card saves without a date`() = runTest {
        coEvery { dao.getTask("p") } returns
            taskEntity("p", plannedFor = dayKey(2), plannedTime = "09:30", remindAt = remindSent)
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs

        repo.applySplit(
            sessionId = "s1",
            // 대기 중 고친 알림도 날짜와 함께 지운다.
            baseline = Task(id = "p", title = "task-p", plannedFor = dayKey(2), plannedTime = "09:30", remindAt = remindAi),
            card = Task(id = "p", title = "task-p"),
        )

        coVerify(exactly = 1) { dao.setPlannedDateTime("p", null, null, any()) }
        verifyPlanWritten("p", estimatedMinutes = null, remindAt = null)
    }

    @Test
    fun `applySplit keeps the schedule of a parent the user moved while waiting even if the card has no date`() =
        runTest {
            coEvery { dao.getTask("p") } returns
                taskEntity("p", plannedFor = dayKey(5), plannedTime = "09:30", remindAt = remindSent)
            coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs

            repo.applySplit(
                sessionId = "s1",
                baseline = Task(id = "p", title = "task-p", plannedFor = dayKey(2), plannedTime = "09:30", remindAt = remindSent),
                card = Task(id = "p", title = "task-p"),
            )

            coVerify(exactly = 0) { dao.setPlannedDateTime(any(), any(), any(), any()) }
            verifyNothingWritten("p")
        }

    @Test
    fun `applySplit keeps the date the user gave an undated parent while waiting when the card has no date`() = runTest {
        coEvery { dao.getTask("p") } returns taskEntity("p", plannedFor = dayKey(2), plannedTime = "09:30")

        repo.applySplit(
            sessionId = "s1",
            baseline = Task(id = "p", title = "task-p"),
            card = Task(id = "p", title = "task-p"),
        )

        coVerify(exactly = 0) { dao.setPlannedDateTime(any(), any(), any(), any()) }
        verifyNothingWritten("p")
    }

    @Test
    fun `applyTurn leaves the date of a task the response sends back without one`() = runTest {
        val today = logicalTodayKey()
        coEvery { dao.getTask("t1") } returns taskEntity("t1", plannedFor = today, plannedTime = "08:00")
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(Task(id = "t1", title = "task-t1", plannedFor = today, plannedTime = "08:00")),
            received = listOf(Task(id = "t1", title = "task-t1")),
        )

        coVerify(exactly = 0) { dao.setPlannedDateTime(any(), any(), any(), any()) }
        verifyNothingWritten("t1")
    }

    @Test
    fun `applyTurn overwrites an existing task's date and time as a pair when the card has a date`() = runTest {
        coEvery { dao.getTask("t1") } returns
            taskEntity("t1", plannedFor = "2099-01-01").copy(plannedTime = "08:00")
        coEvery { dao.getTask("t2") } returns
            taskEntity("t2", plannedFor = "2099-01-01").copy(plannedTime = "08:00")
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = emptyList(),
            received = listOf(
                Task(id = "t1", title = "task-t1", plannedFor = "2099-01-02", plannedTime = "09:30"),
                Task(id = "t2", title = "task-t2", plannedFor = "2099-01-02"),
            ),
        )

        coVerify(exactly = 1) { dao.setPlannedDateTime("t1", "2099-01-02", "09:30", any()) }
        coVerify(exactly = 1) { dao.setPlannedDateTime("t2", "2099-01-02", null, any()) }
    }

    @Test
    fun `applyTurn keeps an existing task's date and time when the card has no date`() = runTest {
        coEvery { dao.getTask("t1") } returns
            taskEntity("t1", plannedFor = "2099-01-01").copy(plannedTime = "08:00")
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = emptyList(),
            received = listOf(Task(id = "t1", title = "task-t1", plannedTime = "09:30")),
        )

        coVerify(exactly = 0) { dao.setPlannedDateTime(any(), any(), any(), any()) }
    }

    @Test
    fun `applyTurn deletes nothing the response left out`() = runTest {
        coEvery { dao.getTask("t1") } returns taskEntity("t1")
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.softDeleteWithSubtasks(any(), any(), any()) } just Runs
        coEvery { dao.softDeleteActiveSubtasks(any(), any(), any()) } just Runs
        stubEmptySnapshot()

        // 보낸 최상위 "gone"·보낸 하위 "sub"가 응답에서 빠졌다 — 서버가 모른다는 뜻이지 삭제가 아니다.
        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(
                Task(id = "t1", title = "보낸 것", subtasks = listOf(Subtask("sub", "하위"))),
                Task(id = "gone", title = "빠진 것"),
            ),
            received = listOf(sessionTask("t1")),
        )

        coVerify(exactly = 0) { dao.softDeleteWithSubtasks(any(), any(), any()) }
        coVerify(exactly = 0) { dao.softDeleteActiveSubtasks(any(), any(), any()) }
    }

    @Test
    fun `applyTurn keeps a title the user edited while waiting and still takes the new memo`() = runTest {
        coEvery { dao.getTask("t1") } returns taskEntity("t1", title = "사용자가 고친 제목", memo = "보낸 메모")
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(Task(id = "t1", title = "보낸 제목", description = "보낸 메모")),
            received = listOf(sessionTask("t1", title = "AI 제목", description = "AI 메모")),
        )

        coVerify(exactly = 1) { dao.updateSnapshot("t1", "사용자가 고친 제목", "AI 메모", any(), any(), any()) }
    }

    @Test
    fun `applyTurn does not resurrect a task the user deleted while waiting`() = runTest {
        coEvery { dao.getTask("t1") } returns null

        val created = repo.applyTurn(
            sessionId = "s1",
            sent = listOf(Task(id = "t1", title = "보낸 것")),
            received = listOf(sessionTask("t1", subtasks = listOf(Subtask("s", "하위")))),
        )

        assertThat(created).isEmpty()
        coVerify(exactly = 0) { dao.insertIfAbsent(any()) }
    }

    @Test
    fun `applyTurn touches neither the content nor the status of a task completed while waiting`() = runTest {
        coEvery { dao.getTask("t1") } returns taskEntity("t1", status = "done")

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(Task(id = "t1", title = "보낸 것")),
            received = listOf(sessionTask("t1", title = "AI 제목")),
        )

        coVerify(exactly = 0) { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { dao.softDeleteWithSubtasks(any(), any(), any()) }
    }

    @Test
    fun `applyTurn files new subtasks under their parent with the next sort order read for that parent`() = runTest {
        val captured = mutableListOf<TaskEntity>()
        coEvery { dao.getTask(any()) } returns null
        coEvery { dao.insertIfAbsent(capture(captured)) } returns 1L
        coEvery { dao.nextSortOrder("t1") } returnsMany listOf(1024L, 2048L)

        repo.applyTurn(
            sessionId = "s1",
            sent = emptyList(),
            received = listOf(
                sessionTask(
                    "t1",
                    subtasks = listOf(
                        Subtask("a", "첫 단계"),
                        Subtask("b", "둘째 단계"),
                    ),
                ),
            ),
        )

        val subtasks = captured.filter { it.parentId != null }
        assertThat(subtasks.map { it.id }).containsExactly("a", "b").inOrder()
        assertThat(subtasks.map { it.parentId }).containsExactly("t1", "t1")
        assertThat(subtasks.map { it.sortOrder }).containsExactly(1024L, 2048L).inOrder()
        coVerify(exactly = 2) { dao.nextSortOrder("t1") }
        assertThat(subtasks.map { it.sourceSessionId }).containsExactly("s1", "s1")
    }

    @Test
    fun `applyTurn writes nothing when the transaction runner never runs the block`() = runTest {
        coEvery { transactions.run<Any?>(any()) } throws IllegalStateException("트랜잭션 실패")

        runCatching {
            repo.applyTurn(
                sessionId = "s1",
                sent = listOf(Task(id = "t1", title = "보낸 것")),
                received = listOf(sessionTask("t2")),
            )
        }

        // strict mock이라 블록이 새 나가면 스텁 없는 호출에서 먼저 깨진다 — 아래는 그 확인의 명시.
        coVerify(exactly = 0) { dao.insertIfAbsent(any()) }
        coVerify(exactly = 0) { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { dao.softDeleteWithSubtasks(any(), any(), any()) }
    }

    private fun stubEmptySnapshot() {
        coEvery { dao.getTasksPlannedFor(any()) } returns emptyList()
    }

    private fun sessionTask(
        id: String,
        title: String = "task-$id",
        description: String = "",
        subtasks: List<Subtask> = emptyList(),
    ): Task = Task(id = id, title = title, description = description, subtasks = subtasks)

    @Test
    fun `applyTurn merges a listed parent by D8 and still inserts the split's new subtasks`() = runTest {
        // 카드가 만들어진 뒤 사용자가 할 일 화면에서 제목만 고쳤다. 기준선은 하위 단계 없는 부모 원본이다.
        coEvery { dao.getTask("p") } returns taskEntity("p", title = "할 일 화면에서 고친 제목", memo = "원본 메모")
        coEvery { dao.getTask("a") } returns null
        coEvery { dao.getTask("b") } returns null
        val inserted = mutableListOf<TaskEntity>()
        coEvery { dao.insertIfAbsent(capture(inserted)) } returns 1L
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(Task(id = "p", title = "원본 제목", description = "원본 메모")),
            received = listOf(
                sessionTask(
                    "p",
                    title = "카드 제목",
                    description = "카드 메모",
                    subtasks = listOf(Subtask("a", "첫 단계"), Subtask("b", "둘째 단계")),
                ),
            ),
        )

        // 고친 제목은 사용자 값이, 손대지 않은 메모는 카드 값이 이긴다.
        coVerify(exactly = 1) { dao.updateSnapshot("p", "할 일 화면에서 고친 제목", "카드 메모", any(), any(), any()) }
        // 기준선에 없는 하위 단계는 "대기 중 지운 항목"으로 걸러지지 않는다.
        assertThat(inserted.map { it.id }).containsExactly("a", "b").inOrder()
        assertThat(inserted.map { it.parentId }).containsExactly("p", "p")
    }

    // ---- 소요 시간·알림 — 제목·메모와 같은 D8 --------------------------------------------------

    private val remindSent = "2026-09-11T00:00:00.000Z"
    private val remindAi = "2026-09-11T03:00:00.000Z"

    /** 병합 결과 중 두 축만 대조한다 — 제목·메모는 위 테스트들의 관심사다. */
    private fun verifyPlanWritten(id: String, estimatedMinutes: Int?, remindAt: String?) = coVerify(exactly = 1) {
        dao.updateSnapshot(id, any(), any(), estimatedMinutes, remindAt, any())
    }

    private fun verifyNothingWritten(id: String) = coVerify(exactly = 0) {
        dao.updateSnapshot(id, any(), any(), any(), any(), any())
    }

    @Test
    fun `applyTurn stores the AI's estimate and reminder on a new task but none on its new steps`() = runTest {
        val inserted = mutableListOf<TaskEntity>()
        coEvery { dao.getTask(any()) } returns null
        coEvery { dao.insertIfAbsent(capture(inserted)) } returns 1L

        repo.applyTurn(
            sessionId = "s1",
            sent = emptyList(),
            received = listOf(
                Task(
                    id = "p",
                    title = "장보기",
                    remindAt = remindAi,
                    estimatedMinutes = 30,
                    subtasks = listOf(Subtask("a", "목록 쓰기")),
                ),
            ),
        )

        val parent = inserted.single { it.id == "p" }
        assertThat(parent.estimatedMinutes).isEqualTo(30)
        assertThat(parent.remindAt).isEqualTo(remindAi)
        // 하위 단계엔 두 축이 없다 — 부모 값을 물려받지도 않는다.
        val step = inserted.single { it.id == "a" }
        assertThat(step.estimatedMinutes).isNull()
        assertThat(step.remindAt).isNull()
    }

    @Test
    fun `applyTurn keeps an estimate the user changed after sending, even one sent empty`() = runTest {
        // t1은 30분으로, t2는 소요 시간 없이 보냈다. 대기 중 둘 다 45분으로 고쳤는데 응답은 30분이다.
        coEvery { dao.getTask("t1") } returns taskEntity("t1", estimatedMinutes = 45, remindAt = remindSent)
        coEvery { dao.getTask("t2") } returns taskEntity("t2", estimatedMinutes = 45)
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(
                Task(id = "t1", title = "task-t1", remindAt = remindSent, estimatedMinutes = 30),
                Task(id = "t2", title = "task-t2"),
            ),
            received = listOf(
                Task(id = "t1", title = "task-t1", remindAt = remindAi, estimatedMinutes = 30),
                Task(id = "t2", title = "task-t2", estimatedMinutes = 30),
            ),
        )

        // 축마다 따로 가른다 — t1의 알림은 손대지 않았으니 받은 값을 쓴다.
        verifyPlanWritten("t1", estimatedMinutes = 45, remindAt = remindAi)
        // t2는 사용자 값 45가 이겨 병합 결과가 행과 같다 — 쓰지 않으니 AI의 30이 행에 닿지 않는다.
        verifyNothingWritten("t2")
    }

    @Test
    fun `applyTurn takes the AI's estimate and reminder for a task left as sent or never sent`() = runTest {
        // t1은 보낸 그대로다. t2는 이 턴에 보내지 않은 기존 행이라 지킬 편집을 가려낼 기준선이 없다.
        coEvery { dao.getTask("t1") } returns taskEntity("t1", estimatedMinutes = 30, remindAt = remindSent)
        coEvery { dao.getTask("t2") } returns taskEntity("t2", estimatedMinutes = 45)
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(Task(id = "t1", title = "task-t1", remindAt = remindSent, estimatedMinutes = 30)),
            received = listOf(
                Task(id = "t1", title = "task-t1", remindAt = remindAi, estimatedMinutes = 60),
                Task(id = "t2", title = "task-t2", remindAt = remindAi, estimatedMinutes = 60),
            ),
        )

        verifyPlanWritten("t1", estimatedMinutes = 60, remindAt = remindAi)
        verifyPlanWritten("t2", estimatedMinutes = 60, remindAt = remindAi)
    }

    @Test
    fun `applyTurn leaves an existing step's estimate and reminder as they are`() = runTest {
        // 하위 단계엔 두 축이 없다 — 모르는 것이지 비운 것이 아니다.
        coEvery { dao.getTask("p") } returns taskEntity("p")
        coEvery { dao.getTask("a") } returns
            taskEntity("a", parentId = "p", estimatedMinutes = 15, remindAt = remindSent)
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(Task(id = "p", title = "task-p", subtasks = listOf(Subtask("a", "task-a")))),
            received = listOf(Task(id = "p", title = "task-p", subtasks = listOf(Subtask("a", "첫 단계")))),
        )

        verifyPlanWritten("a", estimatedMinutes = 15, remindAt = remindSent)
    }

    // ---- 값이 그대로면 쓰지 않는다 ------------------------------------------------------------

    @Test
    fun `applyTurn leaves a row whose merged values equal it unwritten and still files its new subtasks`() = runTest {
        coEvery { dao.getTask("p") } returns
            taskEntity("p", title = "같은 제목", memo = "같은 메모", estimatedMinutes = 25, remindAt = remindSent)
        coEvery { dao.getTask("a") } returns null
        val inserted = mutableListOf<TaskEntity>()
        coEvery { dao.insertIfAbsent(capture(inserted)) } returns 1L

        val created = repo.applyTurn(
            sessionId = "s1",
            sent = emptyList(),
            received = listOf(
                Task(
                    id = "p", title = "같은 제목", description = "같은 메모", remindAt = remindSent,
                    estimatedMinutes = 25, subtasks = listOf(Subtask("a", "새 단계")),
                ),
            ),
        )

        verifyNothingWritten("p")
        coVerify(exactly = 0) { dao.setPlannedDateTime(any(), any(), any(), any()) }
        assertThat(inserted.map { it.id }).containsExactly("a")
        assertThat(created.map { it.id }).containsExactly("a")
    }

    @Test
    fun `applyTurn treats a reminder re-serialized to the same instant as unchanged`() = runTest {
        val stored = "2026-10-08T01:30:00.000Z"
        for (id in listOf("t1", "t2", "t3", "t4")) {
            coEvery { dao.getTask(id) } returns taskEntity(id, remindAt = stored)
        }
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = emptyList(),
            received = listOf(
                Task(id = "t1", title = "task-t1", remindAt = "2026-10-08T01:30:00Z"),
                Task(id = "t2", title = "task-t2", remindAt = "2026-10-08T10:30:00+09:00"),
                // 진짜 다른 시각은 받은 문자열 그대로 쓴다.
                Task(id = "t3", title = "task-t3", remindAt = "2026-10-08T02:30:00Z"),
                // 다른 축이 바뀌어 쓰더라도 같은 시각의 알림은 행의 문자열을 지킨다.
                Task(id = "t4", title = "새 제목", remindAt = "2026-10-08T10:30:00+09:00"),
            ),
        )

        verifyNothingWritten("t1")
        verifyNothingWritten("t2")
        verifyPlanWritten("t3", estimatedMinutes = null, remindAt = "2026-10-08T02:30:00Z")
        coVerify(exactly = 1) { dao.updateSnapshot("t4", "새 제목", any(), any(), stored, any()) }
    }

    @Test
    fun `applyTurn skips the date write when the card's date and time equal the row`() = runTest {
        coEvery { dao.getTask("t1") } returns
            taskEntity("t1", plannedFor = "2099-01-02", estimatedMinutes = 25).copy(plannedTime = "09:30")
        coEvery { dao.getTask("t2") } returns taskEntity("t2", plannedFor = "2099-01-02", estimatedMinutes = 25)
        coEvery { dao.getTask("t3") } returns
            taskEntity("t3", plannedFor = "2099-01-02", estimatedMinutes = 25).copy(plannedTime = "09:30")
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } just Runs

        repo.applyTurn(
            sessionId = "s1",
            sent = emptyList(),
            received = listOf(
                Task(id = "t1", title = "task-t1", plannedFor = "2099-01-02", estimatedMinutes = 25, plannedTime = "09:30"),
                Task(id = "t2", title = "task-t2", plannedFor = "2099-01-02", estimatedMinutes = 25),
                // 날짜는 같아도 시각이 지워졌으면 쌍이 달라 쓴다.
                Task(id = "t3", title = "task-t3", plannedFor = "2099-01-02", estimatedMinutes = 25),
            ),
        )

        coVerify(exactly = 1) { dao.setPlannedDateTime(any(), any(), any(), any()) }
        coVerify(exactly = 1) { dao.setPlannedDateTime("t3", "2099-01-02", null, any()) }
        coVerify(exactly = 0) { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `applyTurn reads the next sort order per inserted row scoped to its parent, never for existing rows`() =
        runTest {
            coEvery { dao.getTask("e") } returns taskEntity("e")
            coEvery { dao.getTask("s1") } returns null
            coEvery { dao.getTask("n") } returns null
            coEvery { dao.getTask("s2") } returns null
            coEvery { dao.insertIfAbsent(any()) } returns 1L
            coEvery { dao.nextSortOrder("e") } returns 3072L
            coEvery { dao.nextSortOrder(null) } returns 5120L
            coEvery { dao.nextSortOrder("n") } returns 1024L

            repo.applyTurn(
                sessionId = "s1",
                sent = emptyList(),
                received = listOf(
                    sessionTask("e", subtasks = listOf(Subtask("s1", "기존 부모의 새 단계"))),
                    sessionTask("n", subtasks = listOf(Subtask("s2", "새 부모의 새 단계"))),
                ),
            )

            coVerifyOrder {
                dao.nextSortOrder("e")
                dao.insertIfAbsent(match { it.id == "s1" && it.parentId == "e" && it.sortOrder == 3072L })
                dao.nextSortOrder(null)
                dao.insertIfAbsent(match { it.id == "n" && it.parentId == null && it.sortOrder == 5120L })
                dao.nextSortOrder("n")
                dao.insertIfAbsent(match { it.id == "s2" && it.parentId == "n" && it.sortOrder == 1024L })
            }
            // 기존 부모 "e"는 삽입이 아니라 읽을 값이 없다 — 호출은 삽입한 세 행뿐이다.
            coVerify(exactly = 3) { dao.nextSortOrder(any()) }
        }

    // ---- applySplit — 카드에서 빠진 기준선 하위 작업만 지운다 --------------------------------------

    @Test
    fun `applySplit soft-deletes the baseline subtasks the card dropped`() = runTest {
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
        coEvery { dao.getTask("b") } returns taskEntity("b", parentId = "p")
        coEvery { dao.getTask("n") } returns null
        coEvery { dao.insertIfAbsent(any()) } returns 1L
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any()) } just Runs

        val created = repo.applySplit(
            sessionId = "s1",
            baseline = Task(
                id = "p", title = "task-p",
                subtasks = listOf(Subtask("a", "task-a"), Subtask("b", "task-b"), Subtask("c", "task-c")),
            ),
            card = Task(
                id = "p", title = "카드 제목",
                subtasks = listOf(Subtask("b", "task-b"), Subtask("n", "새 단계")),
            ),
        )

        assertThat(created.map { it.id }).containsExactly("n")
        coVerifyOrder {
            dao.insertIfAbsent(match { it.id == "n" })
            dao.softDeleteActiveSubtasks(listOf("a", "c"), any(), any())
        }
        assertThat(deletedInTransaction).isTrue()
        assertThat(deletedAt.captured).isEqualTo(updatedAt.captured)
    }

    @Test
    fun `applySplit without a baseline removes nothing`() = runTest {
        coEvery { dao.getTask(any()) } returns null
        coEvery { dao.insertIfAbsent(any()) } returns 1L

        val created = repo.applySplit(
            sessionId = "s1",
            baseline = null,
            card = sessionTask("p", subtasks = listOf(Subtask("a", "첫 단계"))),
        )

        assertThat(created.map { it.id }).containsExactly("p", "a").inOrder()
        coVerify(exactly = 0) { dao.softDeleteActiveSubtasks(any(), any(), any()) }
    }

    @Test
    fun `applySplit with a baseline carrying no subtasks removes nothing`() = runTest {
        coEvery { dao.getTask("p") } returns taskEntity("p")
        coEvery { dao.getTask("a") } returns null
        coEvery { dao.insertIfAbsent(any()) } returns 1L

        val created = repo.applySplit(
            sessionId = "s1",
            baseline = Task(id = "p", title = "task-p"),
            card = sessionTask("p", subtasks = listOf(Subtask("a", "첫 단계"))),
        )

        assertThat(created.map { it.id }).containsExactly("a")
        coVerify(exactly = 0) { dao.softDeleteActiveSubtasks(any(), any(), any()) }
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
        coVerify(exactly = 0) { dao.setStatus("s2", any(), any(), any()) }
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
        coEvery { dao.setStatus(any(), any(), any(), any()) } coAnswers {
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
        coVerify(exactly = 1) { dao.setStatus("s1", "active", null, any()) }
        coVerify(exactly = 0) { dao.setStatus("s2", any(), any(), any()) }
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
        val request = slot<ChatTurnRequest>()
        coEvery { remote.chat(any(), capture(request), any(), any()) } returns ChatTurnResponse(type = "chat", message = "응")

        repo.chat("s1", "안녕", emptyList())

        assertThat(request.captured.proposalResults.map { it.proposalId to it.decision })
            .containsExactly("a" to "rejected", "b" to "rejected").inOrder()
        coVerify(exactly = 1) { conversations.deleteSentProposalResults("s1", listOf(storedResult("a"), storedResult("b"))) }
    }

    @Test
    fun `submitAnswers keeps stored proposal results when the request fails`() = runTest {
        coEvery { conversations.proposalResults("s1") } returns listOf(storedResult("a"))
        coEvery { remote.chat(any(), any(), any(), any()) } throws httpError(HttpResponseStatus.UnprocessableEntity)

        repo.submitAnswers("s1", "set-1", emptyList(), emptyList())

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
            dao = mockk(),
            remote = mockk(),
            crashReporter = mockk(),
            tti = mockk(),
            transactions = mockk(),
            conversations = db.conversationDao(),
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
            MessageUiState.DumpCard(
                id = "dump#3",
                items = listOf(TaskUiState("task", "title", description = "memo")),
                checked = setOf("task"),
                sessionId = "received-session",
                turnIndex = 3,
            ),
            MessageUiState.SplitCard(
                id = "split#parent#3",
                parent = TaskUiState("parent", "title"),
                subtasks = listOf(SubtaskUiState("child", "step")),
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
            dao = mockk(), remote = mockk(), crashReporter = mockk(), tti = mockk(),
            transactions = mockk(), conversations = db.conversationDao(), taskFlusher = mockk(),
        ).observeConversation(50).first()!!
        val restored = rehydrated.messages.mapNotNull { it.toUiState() }

        assertThat(rehydrated.serverSessionId).isEqualTo("replacement-session")
        assertThat(rehydrated.turnSeq).isEqualTo(8)
        assertThat(restored).containsExactlyElementsIn(messages).inOrder()
        assertThat(restored.map { it.sessionId }).containsExactly(
            "received-session", "received-session", "received-session",
        )
        assertThat(restored.map { it.turnIndex }).containsExactly(3, 3, 3)
    }

    @Test
    fun `legacy transcript without metadata stays readable and does not inherit pointer correlation`() = runTest {
        val conversation = repo.startConversation(
            listOf(
                StoredMessage("turn#1", """{"type":"ai","id":"turn#1","text":"old response"}"""),
                StoredMessage("dump#1", """{"type":"dump_card","id":"dump#1","items":[],"checked":[],"sessionId":"old-session"}"""),
                StoredMessage("split#parent#1", """{"type":"split_card","id":"split#parent#1","parent":{"id":"parent","title":"old title"},"subtasks":[]}"""),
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
