package com.untangle.feature.chat.data.repository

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
import com.untangle.feature.chat.data.local.ChatConversationDao
import com.untangle.feature.chat.data.local.ChatMessageEntity
import com.untangle.feature.chat.data.local.ChatSessionEntity
import com.untangle.feature.chat.data.remote.datasource.ChatRemoteDataSource
import com.untangle.feature.chat.data.remote.dto.ChatTurnRequest
import com.untangle.feature.chat.data.remote.dto.ChatTurnResponse
import com.untangle.feature.chat.data.remote.dto.CreateSessionResponse
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.ChatRecord
import com.untangle.feature.chat.domain.model.ChatRecordMessage
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.SessionSubtask
import com.untangle.feature.chat.domain.model.SessionTask
import com.untangle.feature.chat.httpError
import com.untangle.feature.chat.taskEntity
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
import java.net.SocketTimeoutException

class ChatRepositoryImplTest {

    private val dao: TaskDao = mockk()
    private val remote: ChatRemoteDataSource = mockk()
    private val crashReporter: CrashReporter = mockk(relaxed = true)
    private val userPreferences: UserPreferencesDataSource = mockk(relaxed = true)
    private val tti: TtiTracker = mockk(relaxed = true)
    private val transactions: TransactionRunner = mockk()
    private val conversations: ChatConversationDao = mockk(relaxed = true)
    private val repo =
        ChatRepositoryImpl(dao, remote, crashReporter, userPreferences, tti, transactions, conversations)

    @Before
    fun runTransactionsInline() {
        coEvery { transactions.run<Any?>(any()) } coAnswers { firstArg<suspend () -> Any?>().invoke() }
    }


    @Test
    fun `homeSnapshot folds today's two home streams into one snapshot`() = runTest {
        coEvery { dao.observeActive(any()) } returns flowOf(
            listOf(
                taskEntity("a0", title = "빨래", estimatedMinutes = 10),
                taskEntity("a1", title = "설거지"),
            ),
        )
        coEvery { dao.observeDone(any()) } returns flowOf(listOf(taskEntity("d0"), taskEntity("d1")))
        coEvery { dao.observeSubtasks() } returns flowOf(emptyList())

        val snapshot = repo.homeSnapshot()

        // 미완료는 쪼개기 후보로 그대로 쓰이므로 DAO 정렬 순서를 보존한다.
        assertThat(snapshot.activeTasks.map { it.id }).containsExactly("a0", "a1").inOrder()
        assertThat(snapshot.activeTasks.map { it.title }).containsExactly("빨래", "설거지").inOrder()
        assertThat(snapshot.activeTasks.first().estimatedMinutes).isEqualTo(10)
        assertThat(snapshot.doneCount).isEqualTo(2)
        assertThat(snapshot.total).isEqualTo(4)
    }

    @Test
    fun `homeSnapshot reads both streams scoped to the logical today`() = runTest {
        // 챗이 보는 "오늘"과 홈 카드가 보는 "오늘"은 같은 축이어야 한다.
        val activeDay = slot<String>()
        val doneDay = slot<String>()
        coEvery { dao.observeActive(capture(activeDay)) } returns flowOf(emptyList())
        coEvery { dao.observeDone(capture(doneDay)) } returns flowOf(emptyList())
        coEvery { dao.observeSubtasks() } returns flowOf(emptyList())

        val snapshot = repo.homeSnapshot()

        assertThat(activeDay.captured).isEqualTo(logicalTodayKey())
        assertThat(doneDay.captured).isEqualTo(logicalTodayKey())
        assertThat(snapshot.total).isEqualTo(0)
    }

    @Test
    fun `homeSnapshot counts each candidate's existing subtasks`() = runTest {
        // 노출 시점의 하위 개수는 "이미 쪼갠 일"과 "통짜인 일"을 가른다 — 고르지 않은 후보는
        // 이 값 말고 사후에 복원할 근거가 없다.
        coEvery { dao.observeActive(any()) } returns flowOf(
            listOf(taskEntity("a0"), taskEntity("a1")),
        )
        coEvery { dao.observeDone(any()) } returns flowOf(emptyList())
        coEvery { dao.observeSubtasks() } returns flowOf(
            listOf(
                taskEntity("s0").copy(parentId = "a0"),
                taskEntity("s1").copy(parentId = "a0"),
                taskEntity("s2").copy(parentId = "other"),
            ),
        )

        val snapshot = repo.homeSnapshot()

        assertThat(snapshot.activeTasks.single { it.id == "a0" }.subtaskCount).isEqualTo(2)
        assertThat(snapshot.activeTasks.single { it.id == "a1" }.subtaskCount).isEqualTo(0)
    }


    @Test
    fun `setOnboardingChatDone only records the flag and touches nothing else`() = runTest {
        coEvery { userPreferences.setOnboardingChatDone() } just Runs

        repo.setOnboardingChatDone()

        // 진입 기록은 플래그 한 번으로 끝난다 — 부수 조회·클리어가 다시 붙으면 여기서 잡힌다.
        coVerify(exactly = 1) { userPreferences.setOnboardingChatDone() }
        coVerify(exactly = 0) { dao.getTask(any()) }
    }


    // callAi의 재시도·취소·TTI 계측은 엔드포인트 중립 로직이라 chat을 vehicle로 계속 대조한다
    // (dump/suggest/startDecompose 등 옛 엔드포인트 전용 시나리오만 제거).

    @Test
    fun `callAi retries a socket timeout and succeeds`() = runTest {
        coEvery { remote.chat(any(), any(), any()) } throws
            SocketTimeoutException("read timed out") andThen
            ChatTurnResponse(type = "chat", message = "됐어요")

        val outcome = repo.chat("sess-1", "다시", emptyList())

        assertThat(outcome).isInstanceOf(ChatOutcome.Success::class.java)
        coVerify(exactly = 2) { remote.chat(any(), any(), any()) }
    }

    @Test
    fun `callAi gives up after MAX_RETRIES on a persistent 503 and classifies the status`() = runTest {
        coEvery { remote.chat(any(), any(), any()) } throws httpError(HttpResponseStatus.ServiceUnavailable)

        val outcome = repo.chat("sess-1", "다시", emptyList())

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

        val job = launch { outcome = repo.chat("sess-1", "다시", emptyList()) }
        advanceUntilIdle()
        job.cancelAndJoin()

        assertThat(outcome).isNull() // 실패로 접히지 않고 호출부로 전파됐다
        verify(exactly = 0) { crashReporter.recordException(any()) }
        verify(exactly = 0) { crashReporter.log(any()) }
    }

    @Test
    fun `callAi stages every retry with its attempt number`() = runTest {
        coEvery { remote.chat(any(), any(), any()) } throws httpError(HttpResponseStatus.ServiceUnavailable)

        repo.chat("sess-1", "다시", emptyList())

        verify(exactly = 1) { tti.stage(TtiStage.RETRY, mapOf("attempt" to "1")) }
        verify(exactly = 1) { tti.stage(TtiStage.RETRY, mapOf("attempt" to "2")) }
        verify(exactly = 0) { tti.stage(TtiStage.RESPONSE, any()) }
    }

    @Test
    fun `chat neither creates a session nor builds the list, sending the caller's tasks verbatim`() = runTest {
        val body = slot<ChatTurnRequest>()
        coEvery { remote.chat(any(), capture(body), any()) } returns
            ChatTurnResponse(type = "chat", message = "언제까지?")

        val outcome = repo.chat(
            sessionId = "sess-1",
            message = "이사 준비해야 해요",
            tasks = listOf(
                SessionTask(
                    id = "t1",
                    title = "이사 준비",
                    estimatedMinutes = 120,
                    subtasks = listOf(SessionSubtask(id = "s1", title = "박스 사기")),
                ),
            ),
        )

        assertThat(outcome).isInstanceOf(ChatOutcome.Success::class.java)
        assertThat((outcome as ChatOutcome.Success).value).isEqualTo(ChatTurn.Chat("언제까지?", emptyList()))
        assertThat(body.captured.message).isEqualTo("이사 준비해야 해요")
        assertThat(body.captured.tasks.map { it.id }).containsExactly("t1")
        assertThat(body.captured.tasks.single().estimatedMinutes).isEqualTo(120)
        assertThat(body.captured.tasks.single().subtasks.map { it.title }).containsExactly("박스 사기")
        coVerify(exactly = 1) { remote.chat("sess-1", any(), any()) }
        // 세션 발급은 createSession 몫, 목록은 호출자가 든다 — strict mock이라 건드리면 여기서 터진다.
        coVerify(exactly = 0) { remote.createSession(any()) }
        coVerify(exactly = 0) { dao.observeActive(any()) }
    }

    @Test
    fun `chat retries a 503 with the same Idempotency-Key`() = runTest {
        val keys = mutableListOf<String>()
        coEvery { remote.chat(any(), any(), capture(keys)) } throws
            httpError(HttpResponseStatus.ServiceUnavailable) andThen
            ChatTurnResponse(type = "chat", message = "됐어요")

        val outcome = repo.chat("sess-1", "다시", emptyList())

        assertThat(outcome).isInstanceOf(ChatOutcome.Success::class.java)
        // 재시도는 서버 dedup을 타야 한다 — 키가 갈리면 같은 턴이 두 번 처리된다.
        assertThat(keys).hasSize(2)
        assertThat(keys.toSet()).hasSize(1)
    }

    @Test
    fun `chat maps a transient 429 to a rate-limited failure, not a spent quota`() = runTest {
        coEvery { remote.chat(any(), any(), any()) } throws httpError(
            HttpResponseStatus.TooManyRequests,
            body = """{"type":"about:blank","title":"Too many requests","status":429}""",
        )

        val outcome = repo.chat("sess-1", "다시", emptyList())

        assertThat(outcome).isEqualTo(
            ChatOutcome.Failure(HttpResponseStatus.TooManyRequests, quotaExceeded = false),
        )
        coVerify(exactly = 1) { remote.chat(any(), any(), any()) }
    }

    @Test
    fun `chat flags the one 429 whose body says the quota is spent`() = runTest {
        coEvery { remote.chat(any(), any(), any()) } throws httpError(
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
        coEvery { remote.chat(any(), any(), any()) } throws
            httpError(HttpResponseStatus.TooManyRequests, body = "<html>429</html>")
        assertThat((repo.chat("s", "m", emptyList()) as ChatOutcome.Failure).quotaExceeded).isFalse()

        coEvery { remote.chat(any(), any(), any()) } throws httpError(HttpResponseStatus.TooManyRequests)
        assertThat((repo.chat("s", "m", emptyList()) as ChatOutcome.Failure).quotaExceeded).isFalse()
    }

    @Test
    fun `chat fails a 422 immediately without retrying`() = runTest {
        coEvery { remote.chat(any(), any(), any()) } throws httpError(HttpResponseStatus.UnprocessableEntity)

        val outcome = repo.chat("sess-1", "다시", emptyList())

        assertThat(outcome).isEqualTo(
            ChatOutcome.Failure(HttpResponseStatus.UnprocessableEntity, quotaExceeded = false),
        )
        coVerify(exactly = 1) { remote.chat(any(), any(), any()) }
    }

    @Test
    fun `chat maps a persistent socket timeout to a null status`() = runTest {
        coEvery { remote.chat(any(), any(), any()) } throws SocketTimeoutException()

        val outcome = repo.chat("sess-1", "다시", emptyList())

        assertThat((outcome as ChatOutcome.Failure).status).isNull()
        assertThat(outcome.quotaExceeded).isFalse()
        coVerify(exactly = 3) { remote.chat(any(), any(), any()) }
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
        coEvery { dao.observeActive(logicalTodayKey()) } returns flowOf(
            listOf(taskEntity("t0", memo = "메모", sortOrder = 512L)) + tasks,
        )
        coEvery { dao.observeSubtasks(any<String>()) } returns flowOf(emptyList())

        val lifted = repo.sessionTasks()

        assertThat(lifted.map { it.id })
            .containsExactly("t0", "t1", "t2", "t3", "t4", "t5", "t6", "t7", "t8").inOrder()
        assertThat(lifted.first().description).isEqualTo("메모")
        assertThat(lifted.last().description).isEmpty()
        // 완료·타인 날짜 행을 거르는 것은 이 쿼리다 — 목록을 다른 소스로 뜨면 홈과 어긋난다.
        coVerify(exactly = 1) { dao.observeActive(logicalTodayKey()) }
    }

    @Test
    fun `sessionTasks keeps only active subtasks, in sort order`() = runTest {
        coEvery { dao.observeActive(any()) } returns flowOf(listOf(taskEntity("t1")))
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
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any()) } just Runs
        stubEmptySnapshot()

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(SessionTask(id = "t1", title = "옛 제목", description = "옛 메모")),
            received = listOf(sessionTask("t1", title = "새 제목", description = "새 메모")),
        )

        coVerify(exactly = 1) { dao.updateSnapshot("t1", "새 제목", "새 메모", 1024L, any()) }
        coVerify(exactly = 0) { dao.upsert(any()) }
    }

    @Test
    fun `applyTurn deletes nothing the response left out`() = runTest {
        coEvery { dao.getTask("t1") } returns taskEntity("t1")
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.softDelete(any(), any(), any()) } just Runs
        stubEmptySnapshot()

        // 보낸 최상위 "gone"·보낸 하위 "sub"가 응답에서 빠졌다 — 서버가 모른다는 뜻이지 삭제가 아니다.
        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(
                SessionTask(id = "t1", title = "보낸 것", subtasks = listOf(SessionSubtask("sub", "하위"))),
                SessionTask(id = "gone", title = "빠진 것"),
            ),
            received = listOf(sessionTask("t1")),
        )

        coVerify(exactly = 0) { dao.softDelete(any(), any(), any()) }
    }

    @Test
    fun `applyTurn keeps a title the user edited while waiting and still takes the new memo`() = runTest {
        coEvery { dao.getTask("t1") } returns taskEntity("t1", title = "사용자가 고친 제목", memo = "보낸 메모")
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any()) } just Runs
        stubEmptySnapshot()

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(SessionTask(id = "t1", title = "보낸 제목", description = "보낸 메모")),
            received = listOf(sessionTask("t1", title = "AI 제목", description = "AI 메모")),
        )

        coVerify(exactly = 1) { dao.updateSnapshot("t1", "사용자가 고친 제목", "AI 메모", any(), any()) }
    }

    @Test
    fun `applyTurn does not resurrect a task the user deleted while waiting`() = runTest {
        coEvery { dao.getTask("t1") } returns null
        stubEmptySnapshot()

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(SessionTask(id = "t1", title = "보낸 것")),
            received = listOf(sessionTask("t1", subtasks = listOf(SessionSubtask("s", "하위")))),
        )

        coVerify(exactly = 0) { dao.upsert(any()) }
    }

    @Test
    fun `applyTurn touches neither the content nor the status of a task completed while waiting`() = runTest {
        coEvery { dao.getTask("t1") } returns taskEntity("t1", status = "done")
        stubEmptySnapshot()

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(SessionTask(id = "t1", title = "보낸 것")),
            received = listOf(sessionTask("t1", title = "AI 제목")),
        )

        coVerify(exactly = 0) { dao.updateSnapshot(any(), any(), any(), any(), any()) }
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
                        SessionSubtask("a", "첫 단계"),
                        SessionSubtask("b", "둘째 단계"),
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
                sent = listOf(SessionTask(id = "t1", title = "보낸 것")),
                received = listOf(sessionTask("t2")),
            )
        }

        // strict mock이라 블록이 새 나가면 스텁 없는 호출에서 먼저 깨진다 — 아래는 그 확인의 명시.
        coVerify(exactly = 0) { dao.upsert(any()) }
        coVerify(exactly = 0) { dao.updateSnapshot(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { dao.softDelete(any(), any(), any()) }
    }

    /** [ChatRepositoryImpl.applyTurn]이 마지막에 다시 뜨는 반환 스냅샷 — 이 테스트들의 관심사가 아니다. */
    private fun stubEmptySnapshot() {
        coEvery { dao.observeActive(any()) } returns flowOf(emptyList())
    }

    private fun sessionTask(
        id: String,
        title: String = "task-$id",
        description: String = "",
        subtasks: List<SessionSubtask> = emptyList(),
    ): SessionTask = SessionTask(id = id, title = title, description = description, subtasks = subtasks)

    @Test
    fun `saveConversation replaces the session and messages as seq 0 dot dot n minus 1`() = runTest {
        val captured = slot<List<ChatMessageEntity>>()
        coEvery { conversations.replace(any(), capture(captured)) } just Runs

        repo.saveConversation(
            ChatRecord(
                sessionId = "s1",
                turnSeq = 3,
                messages = listOf(
                    ChatRecordMessage(id = "", fromUser = true, text = "안녕"),
                    ChatRecordMessage(id = "turn#1", fromUser = false, text = "응답"),
                ),
            ),
        )

        coVerify {
            conversations.replace(ChatSessionEntity(sessionId = "s1", expired = false, turnSeq = 3), any())
        }
        assertThat(captured.captured).containsExactly(
            ChatMessageEntity(sessionId = "s1", seq = 0, id = "", fromUser = true, text = "안녕"),
            ChatMessageEntity(sessionId = "s1", seq = 1, id = "turn#1", fromUser = false, text = "응답"),
        ).inOrder()
    }

    @Test
    fun `loadConversation returns null when no session row is stored`() = runTest {
        coEvery { conversations.getSession() } returns null

        assertThat(repo.loadConversation()).isNull()
    }

    @Test
    fun `loadConversation maps the stored session and its own messages in order`() = runTest {
        coEvery { conversations.getSession() } returns ChatSessionEntity(sessionId = "s1", expired = false, turnSeq = 4)
        coEvery { conversations.getMessages("s1") } returns listOf(
            ChatMessageEntity(sessionId = "s1", seq = 0, id = "", fromUser = true, text = "안녕"),
            ChatMessageEntity(sessionId = "s1", seq = 1, id = "turn#1", fromUser = false, text = "응답"),
        )

        val record = repo.loadConversation()

        assertThat(record).isEqualTo(
            ChatRecord(
                sessionId = "s1",
                turnSeq = 4,
                messages = listOf(
                    ChatRecordMessage(id = "", fromUser = true, text = "안녕"),
                    ChatRecordMessage(id = "turn#1", fromUser = false, text = "응답"),
                ),
            ),
        )
    }

    /** 만료된 포인터는 다음 전송이 새 세션을 발급하도록 sessionId를 null로 내보낸다 — 메시지는 그대로. */
    @Test
    fun `loadConversation nulls out an expired sessionId but keeps its messages`() = runTest {
        coEvery { conversations.getSession() } returns ChatSessionEntity(sessionId = "s1", expired = true, turnSeq = 4)
        coEvery { conversations.getMessages("s1") } returns listOf(
            ChatMessageEntity(sessionId = "s1", seq = 0, id = "", fromUser = true, text = "안녕"),
        )

        val record = repo.loadConversation()

        assertThat(record?.sessionId).isNull()
        assertThat(record?.messages).hasSize(1)
    }

    @Test
    fun `startNewConversation deletes only the pointer`() = runTest {
        repo.startNewConversation()

        coVerify { conversations.deleteSession() }
    }

    @Test
    fun `expireSession marks the pointer expired`() = runTest {
        repo.expireSession()

        coVerify { conversations.markExpired() }
    }
}
