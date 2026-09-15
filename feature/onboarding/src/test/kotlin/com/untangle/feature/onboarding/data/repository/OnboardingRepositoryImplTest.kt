package com.untangle.feature.onboarding.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.tti.TtiStage
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.onboarding.data.remote.datasource.ChatRemoteDataSource
import com.untangle.feature.onboarding.data.remote.dto.ChatTurnRequest
import com.untangle.feature.onboarding.data.remote.dto.ChatTurnResponse
import com.untangle.feature.onboarding.data.remote.dto.CreateSessionResponse
import com.untangle.feature.onboarding.domain.model.ChatOutcome
import com.untangle.feature.onboarding.domain.model.ChatTurn
import com.untangle.feature.onboarding.domain.model.SessionTurn
import com.untangle.feature.onboarding.domain.model.Subtask
import com.untangle.feature.onboarding.domain.model.Task
import com.untangle.feature.onboarding.httpError
import com.untangle.feature.onboarding.taskEntity
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class OnboardingRepositoryImplTest {

    private val dao: TaskDao = mockk()
    private val remote: ChatRemoteDataSource = mockk()
    private val crashReporter: CrashReporter = mockk(relaxed = true)
    private val userPreferences: UserPreferencesDataSource = mockk(relaxed = true)
    private val tti: TtiTracker = mockk(relaxed = true)
    private val transactions: TransactionRunner = mockk()
    private val repo = OnboardingRepositoryImpl(dao, remote, crashReporter, userPreferences, tti, transactions)

    @Before
    fun setUp() {
        coEvery { transactions.run<Any?>(any()) } coAnswers { firstArg<suspend () -> Any?>().invoke() }
        coEvery { remote.createSession(any()) } returns CreateSessionResponse(sessionId = "sess-1")
    }

    private val chatOk = ChatTurnResponse(type = "chat", message = "됐어요")

    @Test
    fun `setOnboardingChatDone only records the flag and touches nothing else`() = runTest {
        coEvery { userPreferences.setOnboardingChatDone() } just Runs

        repo.setOnboardingChatDone()

        // 진입 기록은 플래그 한 번으로 끝난다 — 부수 조회·클리어가 다시 붙으면 여기서 잡힌다.
        coVerify(exactly = 1) { userPreferences.setOnboardingChatDone() }
        coVerify(exactly = 0) { dao.getTask(any()) }
    }

    // ---- AI 호출 재시도·실패 분류 ------------------------------------------------------

    @Test
    fun `callAi retries a socket timeout and succeeds`() = runTest {
        coEvery { remote.chat(any(), any(), any()) } throws SocketTimeoutException("read timed out") andThen chatOk

        val outcome = repo.send("다시", emptyList())

        assertThat(outcome).isInstanceOf(ChatOutcome.Success::class.java)
        coVerify(exactly = 2) { remote.chat(any(), any(), any()) }
    }

    @Test
    fun `callAi gives up after MAX_RETRIES on a persistent 503 and classifies the status`() = runTest {
        coEvery { remote.chat(any(), any(), any()) } throws httpError(HttpResponseStatus.ServiceUnavailable)

        val outcome = repo.send("다시", emptyList())

        assertThat(outcome).isInstanceOf(ChatOutcome.Failure::class.java)
        assertThat((outcome as ChatOutcome.Failure).status).isEqualTo(HttpResponseStatus.ServiceUnavailable)
        // 1 initial attempt + MAX_RETRIES(2) = 3 total calls.
        coVerify(exactly = 3) { remote.chat(any(), any(), any()) }
    }

    @Test
    fun `a cancelled AI call propagates instead of being folded into a residual failure`() = runTest {
        // 화면을 떠나면 viewModelScope가 취소된다. 그 취소를 실패로 접으면 잔여 버킷으로 분류돼 가짜
        // non-fatal 리포트가 나가고(TTI도 FAILURE로 닫힌다) 백그라운드 전환마다 지표가 오염된다.
        coEvery { remote.chat(any(), any(), any()) } coAnswers { awaitCancellation() }
        var outcome: ChatOutcome<*>? = null

        val job = launch { outcome = repo.send("다시", emptyList()) }
        advanceUntilIdle()
        job.cancelAndJoin()

        assertThat(outcome).isNull() // 실패로 접히지 않고 호출부로 전파됐다
        verify(exactly = 0) { crashReporter.recordException(any()) }
        verify(exactly = 0) { crashReporter.log(any()) }
    }

    @Test
    fun `callAi stages every retry with its attempt number`() = runTest {
        coEvery { remote.chat(any(), any(), any()) } throws httpError(HttpResponseStatus.ServiceUnavailable)

        repo.send("다시", emptyList())

        verify(exactly = 1) { tti.stage(TtiStage.RETRY, mapOf("attempt" to "1")) }
        verify(exactly = 1) { tti.stage(TtiStage.RETRY, mapOf("attempt" to "2")) }
        verify(exactly = 0) { tti.stage(TtiStage.RESPONSE, any()) }
    }

    @Test
    fun `send retries a 503 with the same Idempotency-Key`() = runTest {
        val keys = mutableListOf<String>()
        coEvery { remote.chat(any(), any(), capture(keys)) } throws
            httpError(HttpResponseStatus.ServiceUnavailable) andThen chatOk

        val outcome = repo.send("다시", emptyList())

        assertThat(outcome).isInstanceOf(ChatOutcome.Success::class.java)
        // 재시도는 서버 dedup을 타야 한다 — 키가 갈리면 같은 턴이 두 번 처리된다.
        assertThat(keys).hasSize(2)
        assertThat(keys.toSet()).hasSize(1)
    }

    @Test
    fun `send maps a transient 429 to a rate-limited failure, not a spent quota`() = runTest {
        coEvery { remote.chat(any(), any(), any()) } throws httpError(
            HttpResponseStatus.TooManyRequests,
            body = """{"type":"about:blank","title":"Too many requests","status":429}""",
        )

        val outcome = repo.send("다시", emptyList())

        assertThat(outcome).isEqualTo(
            ChatOutcome.Failure(HttpResponseStatus.TooManyRequests, quotaExceeded = false),
        )
        coVerify(exactly = 1) { remote.chat(any(), any(), any()) }
    }

    @Test
    fun `send flags the one 429 whose body says the quota is spent`() = runTest {
        coEvery { remote.chat(any(), any(), any()) } throws httpError(
            HttpResponseStatus.TooManyRequests,
            body = """{"type":"about:blank","title":"Quota exceeded","status":429,"detail":"daily limit"}""",
        )

        val outcome = repo.send("다시", emptyList())

        assertThat((outcome as ChatOutcome.Failure).quotaExceeded).isTrue()
        assertThat(outcome.status).isEqualTo(HttpResponseStatus.TooManyRequests)
    }

    @Test
    fun `send treats an unparseable or absent 429 body as a transient rate limit`() = runTest {
        // 단정할 근거가 없으면 "잠시 몰림" — 틀린 쪽으로 기울어도 사용자는 다시 시도할 수 있다.
        coEvery { remote.chat(any(), any(), any()) } throws
            httpError(HttpResponseStatus.TooManyRequests, body = "<html>429</html>")
        assertThat((repo.send("m", emptyList()) as ChatOutcome.Failure).quotaExceeded).isFalse()

        coEvery { remote.chat(any(), any(), any()) } throws httpError(HttpResponseStatus.TooManyRequests)
        assertThat((repo.send("m", emptyList()) as ChatOutcome.Failure).quotaExceeded).isFalse()
    }

    @Test
    fun `send fails a 422 immediately without retrying`() = runTest {
        coEvery { remote.chat(any(), any(), any()) } throws httpError(HttpResponseStatus.UnprocessableEntity)

        val outcome = repo.send("다시", emptyList())

        assertThat(outcome).isEqualTo(
            ChatOutcome.Failure(HttpResponseStatus.UnprocessableEntity, quotaExceeded = false),
        )
        coVerify(exactly = 1) { remote.chat(any(), any(), any()) }
    }

    @Test
    fun `send maps a persistent socket timeout to a null status`() = runTest {
        coEvery { remote.chat(any(), any(), any()) } throws SocketTimeoutException()

        val outcome = repo.send("다시", emptyList())

        assertThat((outcome as ChatOutcome.Failure).status).isNull()
        assertThat(outcome.quotaExceeded).isFalse()
        coVerify(exactly = 3) { remote.chat(any(), any(), any()) }
    }

    @Test
    fun `send fails with a null status when session creation carries no session id`() = runTest {
        // HTTP는 성공했으므로 status로 실을 코드가 없다 — 잔여 실패다.
        coEvery { remote.createSession(any()) } returns CreateSessionResponse(sessionId = null)

        val outcome = repo.send("다시", emptyList())

        assertThat((outcome as ChatOutcome.Failure).status).isNull()
        assertThat(outcome.quotaExceeded).isFalse()
        coVerify(exactly = 0) { remote.chat(any(), any(), any()) }
    }

    // ---- 서버 세션 --------------------------------------------------------------------

    @Test
    fun `send opens a session when none is held and sends the caller's tasks verbatim`() = runTest {
        val body = slot<ChatTurnRequest>()
        coEvery { remote.chat(any(), capture(body), any()) } returns
            ChatTurnResponse(type = "chat", message = "언제까지?")

        val outcome = repo.send(
            text = "이사 준비해야 해요",
            sent = listOf(
                Task(
                    id = "t1",
                    title = "이사 준비",
                    estimatedMinutes = 120,
                    subtasks = listOf(Subtask(id = "s1", title = "박스 사기")),
                ),
            ),
        )

        assertThat(outcome).isEqualTo(
            ChatOutcome.Success(SessionTurn("sess-1", ChatTurn.Chat("언제까지?", emptyList()))),
        )
        assertThat(body.captured.message).isEqualTo("이사 준비해야 해요")
        assertThat(body.captured.tasks.map { it.id }).containsExactly("t1")
        assertThat(body.captured.tasks.single().estimatedMinutes).isEqualTo(120)
        assertThat(body.captured.tasks.single().subtasks.map { it.title }).containsExactly("박스 사기")
        coVerify(exactly = 1) { remote.createSession(any()) }
        coVerify(exactly = 1) { remote.chat("sess-1", any(), any()) }
        // 목록은 호출자가 든다 — strict mock이라 건드리면 여기서 터진다.
        coVerify(exactly = 0) { dao.getTasksPlannedFor(any()) }
    }

    @Test
    fun `send reuses the held session on the next turn`() = runTest {
        coEvery { remote.chat(any(), any(), any()) } returns chatOk

        repo.send("첫 턴", emptyList())
        val second = repo.send("둘째 턴", emptyList())

        assertThat((second as ChatOutcome.Success).value.sessionId).isEqualTo("sess-1")
        coVerify(exactly = 1) { remote.createSession(any()) }
        coVerify(exactly = 2) { remote.chat("sess-1", any(), any()) }
    }

    @Test
    fun `a 404 opens a new session and resends the same turn under a new key`() = runTest {
        coEvery { remote.createSession(any()) } returnsMany listOf(
            CreateSessionResponse(sessionId = "sess-old"),
            CreateSessionResponse(sessionId = "sess-new"),
        )
        val bodies = mutableListOf<ChatTurnRequest>()
        val keys = mutableListOf<String>()
        coEvery { remote.chat("sess-old", capture(bodies), capture(keys)) } returns chatOk andThenThrows
            httpError(HttpResponseStatus.NotFound)
        coEvery { remote.chat("sess-new", capture(bodies), capture(keys)) } returns
            ChatTurnResponse(type = "chat", message = "이어서 할게요")
        repo.send("첫 턴", emptyList())
        val sent = listOf(Task(id = "t1", title = "빨래"))

        val outcome = repo.send("오래 쉬었다 보냄", sent)

        assertThat(outcome).isEqualTo(
            ChatOutcome.Success(SessionTurn("sess-new", ChatTurn.Chat("이어서 할게요", emptyList()))),
        )
        val (expired, resent) = bodies.drop(1)
        assertThat(resent).isEqualTo(expired)
        assertThat(resent.message).isEqualTo("오래 쉬었다 보냄")
        assertThat(resent.tasks.map { it.id }).containsExactly("t1")
        // 새 세션의 전송은 새 논리 요청이다 — 만료된 세션의 키를 재사용하지 않는다.
        assertThat(keys[2]).isNotEqualTo(keys[1])
    }

    @Test
    fun `a 404 whose new session cannot be opened returns that failure`() = runTest {
        coEvery { remote.createSession(any()) } returns CreateSessionResponse(sessionId = "sess-old") andThenThrows
            IOException("offline")
        coEvery { remote.chat("sess-old", any(), any()) } returns chatOk andThenThrows
            httpError(HttpResponseStatus.NotFound)
        repo.send("첫 턴", emptyList())

        val outcome = repo.send("둘째 턴", emptyList())

        assertThat(outcome).isEqualTo(ChatOutcome.Failure(status = null, quotaExceeded = false))
        coVerify(exactly = 2) { remote.chat("sess-old", any(), any()) }
    }

    @Test
    fun `a second 404 in one send is returned without another recovery`() = runTest {
        coEvery { remote.createSession(any()) } returnsMany listOf(
            CreateSessionResponse(sessionId = "sess-a"),
            CreateSessionResponse(sessionId = "sess-b"),
        )
        coEvery { remote.chat(any(), any(), any()) } throws httpError(HttpResponseStatus.NotFound)

        val outcome = repo.send("다시", emptyList())

        assertThat(outcome).isEqualTo(ChatOutcome.Failure(HttpResponseStatus.NotFound, quotaExceeded = false))
        coVerify(exactly = 2) { remote.createSession(any()) }
        coVerify(exactly = 2) { remote.chat(any(), any(), any()) }
    }

    @Test
    fun `a failure other than 404 keeps the held session`() = runTest {
        coEvery { remote.chat(any(), any(), any()) } throws
            httpError(HttpResponseStatus.UnprocessableEntity) andThen chatOk

        repo.send("첫 턴", emptyList())
        val next = repo.send("둘째 턴", emptyList())

        assertThat((next as ChatOutcome.Success).value.sessionId).isEqualTo("sess-1")
        coVerify(exactly = 1) { remote.createSession(any()) }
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

    @Test
    fun `applyTurn inserts an unseen task with today's planned_for, the session origin and gap sort order`() =
        runTest {
            val captured = mutableListOf<TaskEntity>()
            coEvery { dao.getTask(any()) } returns null
            coEvery { dao.upsert(capture(captured)) } just Runs
            stubEmptySnapshot()

            repo.applyTurn(
                sessionId = "s1",
                sent = emptyList(),
                received = listOf(sessionTask("n1", description = ""), sessionTask("n2", description = "설명")),
            )

            assertThat(captured.map { it.id }).containsExactly("n1", "n2").inOrder()
            assertThat(captured.map { it.sortOrder }).containsExactly(1024L, 2048L).inOrder()
            assertThat(captured.map { it.plannedFor }).containsExactly(logicalTodayKey(), logicalTodayKey())
            assertThat(captured.map { it.sourceSessionId }).containsExactly("s1", "s1")
            assertThat(captured.map { it.memo }).containsExactly(null, "설명").inOrder()
        }

    @Test
    fun `applyTurn updates an existing active task through updateSnapshot, never upsert`() = runTest {
        coEvery { dao.getTask("t1") } returns taskEntity("t1", title = "옛 제목", memo = "옛 메모", sortOrder = 99L)
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any(), any()) } just Runs
        stubEmptySnapshot()

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(Task(id = "t1", title = "옛 제목", description = "옛 메모")),
            received = listOf(sessionTask("t1", title = "새 제목", description = "새 메모")),
        )

        coVerify(exactly = 1) { dao.updateSnapshot("t1", "새 제목", "새 메모", any(), any(), 1024L, any()) }
        coVerify(exactly = 0) { dao.upsert(any()) }
    }

    @Test
    fun `applyTurn deletes nothing the response left out`() = runTest {
        coEvery { dao.getTask("t1") } returns taskEntity("t1")
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.softDelete(any(), any(), any()) } just Runs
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

        coVerify(exactly = 0) { dao.softDelete(any(), any(), any()) }
    }

    @Test
    fun `applyTurn keeps a title the user edited while waiting and still takes the new memo`() = runTest {
        coEvery { dao.getTask("t1") } returns taskEntity("t1", title = "사용자가 고친 제목", memo = "보낸 메모")
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any(), any()) } just Runs
        stubEmptySnapshot()

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(Task(id = "t1", title = "보낸 제목", description = "보낸 메모")),
            received = listOf(sessionTask("t1", title = "AI 제목", description = "AI 메모")),
        )

        coVerify(exactly = 1) { dao.updateSnapshot("t1", "사용자가 고친 제목", "AI 메모", any(), any(), any(), any()) }
    }

    @Test
    fun `applyTurn does not resurrect a task the user deleted while waiting`() = runTest {
        coEvery { dao.getTask("t1") } returns null
        stubEmptySnapshot()

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(Task(id = "t1", title = "보낸 것")),
            received = listOf(sessionTask("t1", subtasks = listOf(Subtask("s", "하위")))),
        )

        coVerify(exactly = 0) { dao.upsert(any()) }
    }

    @Test
    fun `applyTurn touches neither the content nor the status of a task completed while waiting`() = runTest {
        coEvery { dao.getTask("t1") } returns taskEntity("t1", status = "done")
        stubEmptySnapshot()

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(Task(id = "t1", title = "보낸 것")),
            received = listOf(sessionTask("t1", title = "AI 제목")),
        )

        coVerify(exactly = 0) { dao.updateSnapshot(any(), any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { dao.softDelete(any(), any(), any()) }
    }

    @Test
    fun `applyTurn files new subtasks under their parent with sibling-index sort order`() = runTest {
        val captured = mutableListOf<TaskEntity>()
        coEvery { dao.getTask(any()) } returns null
        coEvery { dao.upsert(capture(captured)) } just Runs
        stubEmptySnapshot()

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
        coVerify(exactly = 0) { dao.upsert(any()) }
        coVerify(exactly = 0) { dao.updateSnapshot(any(), any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { dao.softDelete(any(), any(), any()) }
    }

    // [OnboardingRepositoryImpl.applyTurn]이 마지막에 다시 뜨는 반환 스냅샷 — 이 테스트들의 관심사가 아니다.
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
    fun `applyTurn merges a listed parent by edit precedence and still inserts the split's new subtasks`() = runTest {
        // 카드가 만들어진 뒤 사용자가 할 일 화면에서 제목만 고쳤다. 기준선은 하위 단계 없는 부모 원본이다.
        coEvery { dao.getTask("p") } returns taskEntity("p", title = "할 일 화면에서 고친 제목", memo = "원본 메모")
        coEvery { dao.getTask("a") } returns null
        coEvery { dao.getTask("b") } returns null
        val inserted = mutableListOf<TaskEntity>()
        coEvery { dao.upsert(capture(inserted)) } just Runs
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any(), any()) } just Runs
        stubEmptySnapshot()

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
        coVerify(exactly = 1) { dao.updateSnapshot("p", "할 일 화면에서 고친 제목", "카드 메모", any(), any(), any(), any()) }
        // 기준선에 없는 하위 단계는 "대기 중 지운 항목"으로 걸러지지 않는다.
        assertThat(inserted.map { it.id }).containsExactly("a", "b").inOrder()
        assertThat(inserted.map { it.parentId }).containsExactly("p", "p")
    }

    // ---- 소요 시간·알림 — 제목·메모와 같은 병합 규칙 ----------------------------------------

    private val remindSent = "2026-09-11T00:00:00.000Z"
    private val remindAi = "2026-09-11T03:00:00.000Z"

    // 병합 결과 중 두 축만 대조한다 — 제목·메모·정렬은 위 테스트들의 관심사다.
    private fun verifyPlanWritten(id: String, estimatedMinutes: Int?, remindAt: String?) = coVerify(exactly = 1) {
        dao.updateSnapshot(id, any(), any(), estimatedMinutes, remindAt, any(), any())
    }

    @Test
    fun `applyTurn stores the AI's estimate and reminder on a new task but none on its new steps`() = runTest {
        val inserted = mutableListOf<TaskEntity>()
        coEvery { dao.getTask(any()) } returns null
        coEvery { dao.upsert(capture(inserted)) } just Runs
        stubEmptySnapshot()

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
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any(), any()) } just Runs
        stubEmptySnapshot()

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
        verifyPlanWritten("t2", estimatedMinutes = 45, remindAt = null)
    }

    @Test
    fun `applyTurn takes the AI's estimate and reminder for a task left as sent or never sent`() = runTest {
        // t1은 보낸 그대로다. t2는 이 턴에 보내지 않은 기존 행이라 지킬 편집을 가려낼 기준선이 없다.
        coEvery { dao.getTask("t1") } returns taskEntity("t1", estimatedMinutes = 30, remindAt = remindSent)
        coEvery { dao.getTask("t2") } returns taskEntity("t2", estimatedMinutes = 45)
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any(), any()) } just Runs
        stubEmptySnapshot()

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
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any(), any(), any()) } just Runs
        stubEmptySnapshot()

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(Task(id = "p", title = "task-p", subtasks = listOf(Subtask("a", "task-a")))),
            received = listOf(Task(id = "p", title = "task-p", subtasks = listOf(Subtask("a", "첫 단계")))),
        )

        verifyPlanWritten("a", estimatedMinutes = 15, remindAt = remindSent)
    }
}
