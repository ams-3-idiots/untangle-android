package com.untangle.feature.chat.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.tti.TtiStage
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.AiSessionTaskDao
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.AiSessionTaskEntity
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.committed
import com.untangle.feature.chat.data.remote.datasource.ChatRemoteDataSource
import com.untangle.feature.chat.data.remote.dto.ChatTurnRequest
import com.untangle.feature.chat.data.remote.dto.ChatTurnResponse
import com.untangle.feature.chat.data.remote.dto.CreateSessionResponse
import com.untangle.feature.chat.data.remote.dto.DecomposeResponse
import com.untangle.feature.chat.data.remote.dto.DumpRequest
import com.untangle.feature.chat.data.remote.dto.DumpResponse
import com.untangle.feature.chat.data.remote.dto.SuggestRequest
import com.untangle.feature.chat.data.remote.dto.SuggestResponse
import com.untangle.feature.chat.data.remote.dto.TaskDraftDto
import com.untangle.feature.chat.domain.model.ChangeType
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.Importance
import com.untangle.feature.chat.domain.model.SessionSubtask
import com.untangle.feature.chat.domain.model.SessionSubtaskInput
import com.untangle.feature.chat.domain.model.SessionTask
import com.untangle.feature.chat.domain.model.SessionTaskInput
import com.untangle.feature.chat.httpError
import com.untangle.feature.chat.taskEntity
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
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
    private val aiSessionTasks: AiSessionTaskDao = mockk(relaxed = true)
    private val transactions: TransactionRunner = mockk()
    private val repo =
        ChatRepositoryImpl(dao, remote, crashReporter, userPreferences, tti, aiSessionTasks, transactions)

    @Before
    fun runTransactionsInline() {
        coEvery { transactions.run<Any?>(any()) } coAnswers { firstArg<suspend () -> Any?>().invoke() }
    }


    @Test
    fun `commit allocates gap sort_order slots from the base and writes the ACL columns`() = runTest {
        val captured = mutableListOf<TaskEntity>()
        coEvery { dao.nextSortOrder(null) } returns 2048L
        coEvery { dao.upsert(capture(captured)) } just Runs

        repo.commit(
            items = listOf(
                committed(title = "첫째", importance = Importance.HIGH, memo = "메모A", estimatedMinutes = 10),
                committed(title = "둘째", importance = Importance.LOW, memo = null, estimatedMinutes = null),
                committed(title = "셋째", importance = Importance.MEDIUM),
            ),
            parentId = null,
            rawInput = "원본 입력",
        )

        assertThat(captured).hasSize(3)
        // sort_order = base + index * 1024 (SORT_ORDER_GAP), preserving list = run order.
        assertThat(captured.map { it.sortOrder }).containsExactly(2048L, 3072L, 4096L).inOrder()
        assertThat(captured.map { it.importance }).containsExactly(1, 3, 2).inOrder()
        assertThat(captured.map { it.title }).containsExactly("첫째", "둘째", "셋째").inOrder()
        assertThat(captured.map { it.status }).containsExactly("active", "active", "active")
        assertThat(captured.map { it.parentId }).containsExactly(null, null, null)
        assertThat(captured.all { it.sourceExcerpt == "원본 입력" }).isTrue()
        assertThat(captured[0].memo).isEqualTo("메모A")
        assertThat(captured[0].estimatedMinutes).isEqualTo(10)
        assertThat(captured[1].memo).isNull()
        assertThat(captured.map { it.id }.toSet()).hasSize(3)
        assertThat(captured.all { it.id.isNotBlank() }).isTrue()
        assertThat(captured.all { it.createdAt == it.updatedAt }).isTrue()
        assertThat(captured.all { it.createdAt.endsWith("Z") }).isTrue()
    }

    @Test
    fun `commit returns the saved rows as SavedTodos in insertion order with the generated ids`() = runTest {
        val captured = mutableListOf<TaskEntity>()
        coEvery { dao.nextSortOrder(null) } returns 1024L
        coEvery { dao.upsert(capture(captured)) } just Runs

        val saved = repo.commit(
            items = listOf(
                committed(title = "첫째", estimatedMinutes = 10),
                committed(title = "둘째", estimatedMinutes = null),
            ),
            parentId = null,
            rawInput = null,
        )

        assertThat(saved.map { it.title }).containsExactly("첫째", "둘째").inOrder()
        assertThat(saved.map { it.estimatedMinutes }).containsExactly(10, null).inOrder()
        assertThat(saved.map { it.id }).isEqualTo(captured.map { it.id })
    }

    @Test
    fun `commit files subtasks under the given parentId with that parent's sort base`() = runTest {
        val captured = mutableListOf<TaskEntity>()
        coEvery { dao.nextSortOrder("parent-1") } returns 1024L
        coEvery { dao.upsert(capture(captured)) } just Runs

        repo.commit(
            items = listOf(committed("하위1"), committed("하위2")),
            parentId = "parent-1",
            rawInput = null,
        )

        assertThat(captured.map { it.parentId }).containsExactly("parent-1", "parent-1")
        assertThat(captured.map { it.sortOrder }).containsExactly(1024L, 2048L).inOrder()
        assertThat(captured.all { it.sourceExcerpt == null }).isTrue()
        coVerify(exactly = 1) { dao.nextSortOrder("parent-1") }
    }


    @Test
    fun `commit stamps every row with today's logical planned_for`() = runTest {
        val captured = mutableListOf<TaskEntity>()
        coEvery { dao.nextSortOrder(null) } returns 1024L
        coEvery { dao.upsert(capture(captured)) } just Runs

        repo.commit(
            items = listOf(committed("첫째"), committed("둘째"), committed("셋째")),
            parentId = null,
            rawInput = null,
        )

        // 규칙 정본은 core:common `logicalTodayKey` — 다시 구현하지 않고 그대로 대조한다.
        assertThat(captured.map { it.plannedFor })
            .containsExactly(logicalTodayKey(), logicalTodayKey(), logicalTodayKey())
    }

    @Test
    fun `commit shares one planned_for across the whole batch`() = runTest {
        val captured = mutableListOf<TaskEntity>()
        coEvery { dao.nextSortOrder(null) } returns 1024L
        coEvery { dao.upsert(capture(captured)) } just Runs

        repo.commit(
            items = listOf(committed("첫째"), committed("둘째"), committed("셋째")),
            parentId = null,
            rawInput = null,
        )

        // 날짜는 배치당 한 번만 계산된다 — 저장 도중 04:00을 넘겨도 형제들이 두 날로 갈라지지 않는다.
        assertThat(captured.map { it.plannedFor }.toSet()).hasSize(1)
    }

    @Test
    fun `commit stamps subtasks with today too, leaving no holes on the day axis`() = runTest {
        val captured = mutableListOf<TaskEntity>()
        coEvery { dao.nextSortOrder("parent-1") } returns 1024L
        coEvery { dao.upsert(capture(captured)) } just Runs

        repo.commit(items = listOf(committed("하위1"), committed("하위2")), parentId = "parent-1", rawInput = null)

        // 홈 쿼리는 부모만 날짜로 거르지만, 하위에 빈 배정일을 남기면 "배정된 날"로 훑을 때 자식만 누락된다.
        assertThat(captured.map { it.parentId }).containsExactly("parent-1", "parent-1")
        assertThat(captured.map { it.plannedFor }).containsExactly(logicalTodayKey(), logicalTodayKey())
    }


    @Test
    fun `commit writes the AI-provided due, time and reminder columns`() = runTest {
        val captured = mutableListOf<TaskEntity>()
        coEvery { dao.nextSortOrder(null) } returns 1024L
        coEvery { dao.upsert(capture(captured)) } just Runs

        repo.commit(
            items = listOf(
                committed(
                    title = "치과 예약하기",
                    dueDate = "2026-07-25",
                    dueTime = "14:30",
                    reminderMinutesBefore = 30,
                ),
                committed(title = "빨래"),
            ),
            parentId = null,
            rawInput = null,
        )

        assertThat(captured.map { it.dueDate }).containsExactly("2026-07-25", null).inOrder()
        assertThat(captured.map { it.dueTime }).containsExactly("14:30", null).inOrder()
        assertThat(captured.map { it.reminderMinutesBefore }).containsExactly(30, null).inOrder()
        // 마감 축은 저장만 하고 배정일은 건드리지 않는다 — 서로 다른 축이다.
        assertThat(captured.map { it.plannedFor }).containsExactly(logicalTodayKey(), logicalTodayKey())
    }

    @Test
    fun `commit prefers the item's server sourceExcerpt over the raw input`() = runTest {
        val captured = mutableListOf<TaskEntity>()
        coEvery { dao.nextSortOrder(null) } returns 1024L
        coEvery { dao.upsert(capture(captured)) } just Runs

        repo.commit(
            items = listOf(
                committed(title = "치과 예약하기", sourceExcerpt = "다음 주에 치과 예약해야 하는데"),
                committed(title = "빨래", sourceExcerpt = "빨래도 밀렸고"),
            ),
            parentId = null,
            rawInput = "다음 주에 치과 예약해야 하는데 빨래도 밀렸고 정신이 없어",
        )

        assertThat(captured.map { it.sourceExcerpt })
            .containsExactly("다음 주에 치과 예약해야 하는데", "빨래도 밀렸고").inOrder()
    }

    @Test
    fun `commit falls back to the raw input when the server sent no sourceExcerpt`() = runTest {
        val captured = mutableListOf<TaskEntity>()
        coEvery { dao.nextSortOrder(null) } returns 1024L
        coEvery { dao.upsert(capture(captured)) } just Runs

        repo.commit(
            items = listOf(
                committed(title = "치과 예약하기", sourceExcerpt = "치과 예약"),
                committed(title = "빨래", sourceExcerpt = null),
            ),
            parentId = null,
            rawInput = "원본 입력",
        )

        assertThat(captured.map { it.sourceExcerpt }).containsExactly("치과 예약", "원본 입력").inOrder()
    }


    @Test
    fun `addSplitTarget upserts a top-level active todo and returns its generated id`() = runTest {
        val captured = mutableListOf<TaskEntity>()
        coEvery { dao.nextSortOrder(null) } returns 5120L
        coEvery { dao.upsert(capture(captured)) } just Runs

        val id = repo.addSplitTarget("이사 준비")

        assertThat(captured).hasSize(1)
        val entity = captured.single()
        assertThat(id).isEqualTo(entity.id)
        assertThat(entity.id).isNotEmpty()
        assertThat(entity.title).isEqualTo("이사 준비")
        assertThat(entity.parentId).isNull()
        assertThat(entity.status).isEqualTo("active")
        assertThat(entity.importance).isNull()
        assertThat(entity.memo).isNull()
        assertThat(entity.sourceExcerpt).isNull()
        assertThat(entity.sortOrder).isEqualTo(5120L)
    }

    @Test
    fun `addSplitTarget stamps today's logical planned_for`() = runTest {
        val captured = mutableListOf<TaskEntity>()
        coEvery { dao.nextSortOrder(null) } returns 1024L
        coEvery { dao.upsert(capture(captured)) } just Runs

        repo.addSplitTarget("이사 준비")

        assertThat(captured.single().plannedFor).isEqualTo(logicalTodayKey())
    }

    @Test
    fun `addSplitTarget never consults the day's task counts before writing`() = runTest {
        // 세는 스트림을 **하나도 스텁하지 않고**(strict mock) 통과하는 것이 "세지 않는다"의 가장
        // 정확한 형태다 — 읽으려는 순간 이 테스트가 깨진다.
        val captured = mutableListOf<TaskEntity>()
        coEvery { dao.nextSortOrder(null) } returns 3072L
        coEvery { dao.upsert(capture(captured)) } just Runs

        val id = repo.addSplitTarget("이사 준비")

        assertThat(captured.single().title).isEqualTo("이사 준비")
        assertThat(captured.single().id).isEqualTo(id)
        coVerify(exactly = 0) { dao.observeActive(any()) }
        coVerify(exactly = 0) { dao.observeDone(any()) }
    }


    @Test
    fun `homeSnapshot folds today's two home streams into the entry-policy input`() = runTest {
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
        // 진입 정책이 보는 "오늘"과 홈 카드가 보는 "오늘"은 같은 축이어야 한다.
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


    @Test
    fun `startDecompose returns Success and maps the decompose result on a 2xx`() = runTest {
        coEvery { remote.startDecompose(any(), any()) } returns DecomposeResponse(
            sessionId = "d1",
            items = listOf(TaskDraftDto(title = "1단계")),
            assistantText = "쪼갰어요",
        )

        val outcome = repo.startDecompose("이사 준비", instruction = null)

        assertThat(outcome).isInstanceOf(ChatOutcome.Success::class.java)
        val result = (outcome as ChatOutcome.Success).value
        assertThat(result.sessionId).isEqualTo("d1")
        assertThat(result.items?.map { it.title }).containsExactly("1단계")
        coVerify(exactly = 1) { remote.startDecompose(any(), any()) }
    }


    @Test
    fun `callAi retries a 503 and succeeds, reusing the same Idempotency-Key across the retry`() = runTest {
        val keys = mutableListOf<String>()
        coEvery { remote.startDecompose(any(), capture(keys)) } throws
            httpError(HttpResponseStatus.ServiceUnavailable) andThen
            DecomposeResponse(sessionId = "d2", items = emptyList(), assistantText = "ok")

        val outcome = repo.startDecompose("t", null)

        assertThat(outcome).isInstanceOf(ChatOutcome.Success::class.java)
        coVerify(exactly = 2) { remote.startDecompose(any(), any()) }
        assertThat(keys).hasSize(2)
        assertThat(keys.toSet()).hasSize(1)
    }

    @Test
    fun `callAi retries a socket timeout and succeeds`() = runTest {
        coEvery { remote.startDecompose(any(), any()) } throws
            SocketTimeoutException("read timed out") andThen
            DecomposeResponse(sessionId = "d3", items = emptyList(), assistantText = "ok")

        val outcome = repo.startDecompose("t", null)

        assertThat(outcome).isInstanceOf(ChatOutcome.Success::class.java)
        coVerify(exactly = 2) { remote.startDecompose(any(), any()) }
    }


    @Test
    fun `callAi gives up after MAX_RETRIES on a persistent 503 and classifies the status`() = runTest {
        coEvery { remote.startDecompose(any(), any()) } throws httpError(HttpResponseStatus.ServiceUnavailable)

        val outcome = repo.startDecompose("t", null)

        assertThat(outcome).isInstanceOf(ChatOutcome.Failure::class.java)
        assertThat((outcome as ChatOutcome.Failure).status).isEqualTo(HttpResponseStatus.ServiceUnavailable)
        // 1 initial attempt + MAX_RETRIES(2) = 3 total calls.
        coVerify(exactly = 3) { remote.startDecompose(any(), any()) }
    }

    @Test
    fun `callAi maps a persistent socket timeout to a null status (offline - no HTTP response)`() = runTest {
        coEvery { remote.startDecompose(any(), any()) } throws SocketTimeoutException()

        val outcome = repo.startDecompose("t", null)

        assertThat(outcome).isInstanceOf(ChatOutcome.Failure::class.java)
        assertThat((outcome as ChatOutcome.Failure).status).isNull()
        coVerify(exactly = 3) { remote.startDecompose(any(), any()) }
    }


    @Test
    fun `callAi fails immediately on a non-retriable HTTP error with no retry`() = runTest {
        coEvery { remote.startDecompose(any(), any()) } throws httpError(HttpResponseStatus.BadRequest)

        val outcome = repo.startDecompose("t", null)

        assertThat(outcome).isInstanceOf(ChatOutcome.Failure::class.java)
        assertThat((outcome as ChatOutcome.Failure).status).isEqualTo(HttpResponseStatus.BadRequest)
        coVerify(exactly = 1) { remote.startDecompose(any(), any()) }
    }


    @Test
    fun `a cancelled AI call propagates instead of being folded into a residual failure`() = runTest {
        // 화면을 떠나면 viewModelScope가 취소된다. 그 취소를 실패로 접으면 잔여 버킷으로 분류돼 가짜
        // non-fatal 리포트가 나가고(TTI도 FAILURE로 닫힌다) 백그라운드 전환마다 지표가 오염된다.
        coEvery { remote.startDecompose(any(), any()) } coAnswers { awaitCancellation() }
        var outcome: ChatOutcome<*>? = null

        val job = launch { outcome = repo.startDecompose("t", null) }
        advanceUntilIdle()
        job.cancelAndJoin()

        assertThat(outcome).isNull() // 실패로 접히지 않고 호출부로 전파됐다
        verify(exactly = 0) { crashReporter.recordException(any()) }
        verify(exactly = 0) { crashReporter.log(any()) }
    }


    @Test
    fun `dump creates a session then dumps, threading the session id into the result`() = runTest {
        coEvery { dao.observeActive(any()) } returns flowOf(listOf(taskEntity("t0", title = "기존 할 일")))
        coEvery { remote.createSession(any()) } returns CreateSessionResponse(sessionId = "sess-42")
        coEvery { remote.dump(any(), any(), any()) } returns DumpResponse(
            tasks = listOf(TaskDraftDto(title = "A"), TaskDraftDto(title = "B")),
            assistantText = "정리했어요",
        )

        val outcome = repo.dump("정리할 것 많아요")

        assertThat(outcome).isInstanceOf(ChatOutcome.Success::class.java)
        val result = (outcome as ChatOutcome.Success).value
        assertThat(result.sessionId).isEqualTo("sess-42")
        assertThat(result.tasks.map { it.title }).containsExactly("A", "B").inOrder()
        assertThat(result.assistantText).isEqualTo("정리했어요")
        coVerify(exactly = 1) { remote.createSession(any()) }
        coVerify(exactly = 1) { remote.dump("sess-42", any(), any()) }
    }


    @Test
    fun `dump propagates a session-create failure and never calls the dump endpoint`() = runTest {
        // sessionId 없는 응답 → error("missing sessionId") → HTTP 응답이 아니라 status는 null.
        coEvery { remote.createSession(any()) } returns CreateSessionResponse(sessionId = null)

        val outcome = repo.dump("정리할 것 많아요")

        assertThat(outcome).isInstanceOf(ChatOutcome.Failure::class.java)
        assertThat((outcome as ChatOutcome.Failure).status).isNull()
        coVerify(exactly = 0) { remote.dump(any(), any(), any()) }
    }


    @Test
    fun `suggest builds today tasks from active plus done and flattens the now-task pick`() = runTest {
        coEvery { dao.observeActive(any()) } returns flowOf(listOf(taskEntity("a0", title = "활성")))
        coEvery { dao.observeDone(any()) } returns flowOf(listOf(taskEntity("d0", title = "완료")))
        coEvery { remote.createSession(any()) } returns CreateSessionResponse(sessionId = "sess-7")
        coEvery { remote.suggest(any(), any(), any()) } returns SuggestResponse(
            nowTask = com.untangle.feature.chat.data.remote.dto.NowTaskDto(
                title = "설거지",
                firstStep = "그릇 담그기",
                reason = "가장 급해요",
            ),
            assistantText = "이걸 추천해요",
        )

        val outcome = repo.suggest("뭐부터 하죠")

        assertThat(outcome).isInstanceOf(ChatOutcome.Success::class.java)
        val result = (outcome as ChatOutcome.Success).value
        assertThat(result.sessionId).isEqualTo("sess-7")
        assertThat(result.nowTaskTitle).isEqualTo("설거지")
        assertThat(result.nowTaskReason).isEqualTo("가장 급해요")
        coVerify(exactly = 1) { remote.suggest("sess-7", any(), any()) }
    }


    @Test
    fun `existingTitles reads only today's active tasks (via dump)`() = runTest {
        val day = slot<String>()
        val body = slot<DumpRequest>()
        val todayRow = taskEntity("t0", title = "오늘 것", plannedFor = logicalTodayKey())
        coEvery { dao.observeActive(capture(day)) } returns flowOf(listOf(todayRow))
        coEvery { remote.createSession(any()) } returns CreateSessionResponse(sessionId = "sess-1")
        coEvery { remote.dump(any(), capture(body), any()) } returns DumpResponse(
            tasks = emptyList(),
            assistantText = "정리했어요",
        )

        repo.dump("정리할 것 많아요")

        // de-dup 목록은 전체가 아니라 **오늘 배정분**만 본다 — 어제 남은 항목은 Revisit이 정리한다.
        assertThat(day.captured).isEqualTo(logicalTodayKey())
        assertThat(body.captured.existingTaskTitles).containsExactly("오늘 것")
    }

    @Test
    fun `todayTaskDtos reads active and done with the same logical today (via suggest)`() = runTest {
        val activeDay = slot<String>()
        val doneDay = slot<String>()
        val body = slot<SuggestRequest>()
        val today = logicalTodayKey()
        coEvery { dao.observeActive(capture(activeDay)) } returns
            flowOf(listOf(taskEntity("a0", title = "활성", plannedFor = today)))
        coEvery { dao.observeDone(capture(doneDay)) } returns
            flowOf(listOf(taskEntity("d0", title = "완료", plannedFor = today)))
        coEvery { remote.createSession(any()) } returns CreateSessionResponse(sessionId = "sess-8")
        coEvery { remote.suggest(any(), capture(body), any()) } returns SuggestResponse(assistantText = "ok")

        repo.suggest("뭐부터 하죠")

        assertThat(activeDay.captured).isEqualTo(logicalTodayKey())
        // 한 호출 안의 두 읽기가 같은 날을 봐야 한다 — 갈라지면 "오늘"의 완료분이 다른 날에서 온다.
        assertThat(doneDay.captured).isEqualTo(activeDay.captured)
        assertThat(body.captured.todayTasks.map { it.title }).containsExactly("활성", "완료").inOrder()
        assertThat(body.captured.todayTasks.map { it.done }).containsExactly(false, true).inOrder()
    }


    @Test
    fun `dump stages the session hand-off before the AI response`() = runTest {
        coEvery { dao.observeActive(any()) } returns flowOf(emptyList())
        coEvery { remote.createSession(any()) } returns CreateSessionResponse(sessionId = "sess-9")
        coEvery { remote.dump(any(), any(), any()) } returns DumpResponse(tasks = emptyList(), assistantText = "ok")

        repo.dump("정리할 것")

        verifyOrder {
            tti.stage(TtiStage.SESSION_READY, any())
            tti.stage(TtiStage.RESPONSE, any())
        }
        // 세션 생성도 callAi를 타지만 RESPONSE는 AI 플로우에서만 찍힌다 — 한 턴에 정확히 한 번.
        verify(exactly = 1) { tti.stage(TtiStage.RESPONSE, any()) }
    }

    @Test
    fun `callAi stages every retry with its attempt number`() = runTest {
        coEvery { remote.startDecompose(any(), any()) } throws httpError(HttpResponseStatus.ServiceUnavailable)

        repo.startDecompose("t", null)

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
                SessionTaskInput(
                    id = "t1",
                    title = "이사 준비",
                    estimatedMinutes = 120,
                    subtasks = listOf(SessionSubtaskInput(id = "s1", title = "박스 사기")),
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

    // ---- 세션 작업 목록(소속) · 스냅샷 반영 ------------------------------------------------

    @Test
    fun `sessionTasks keeps only the session's active top-level rows, in sort order`() = runTest {
        coEvery { aiSessionTasks.getTaskIds("s1") } returns listOf("t2", "t1", "done", "gone", "sub")
        coEvery { dao.getTask("t1") } returns taskEntity("t1", title = "먼저", memo = "메모", sortOrder = 1024L)
        coEvery { dao.getTask("t2") } returns taskEntity("t2", title = "나중", sortOrder = 2048L)
        coEvery { dao.getTask("done") } returns taskEntity("done", status = "done", sortOrder = 512L)
        coEvery { dao.getTask("gone") } returns null
        coEvery { dao.getTask("sub") } returns taskEntity("sub", parentId = "t1", sortOrder = 1L)
        coEvery { dao.observeSubtasks(any<String>()) } returns flowOf(emptyList())

        val tasks = repo.sessionTasks("s1")

        assertThat(tasks.map { it.id }).containsExactly("t1", "t2").inOrder()
        assertThat(tasks.first().description).isEqualTo("메모")
        assertThat(tasks.last().description).isEmpty()
    }

    @Test
    fun `sessionTasks caps both layers at seven`() = runTest {
        val ids = (1..8).map { "t$it" }
        coEvery { aiSessionTasks.getTaskIds("s1") } returns ids
        ids.forEachIndexed { index, id ->
            coEvery { dao.getTask(id) } returns taskEntity(id, sortOrder = (index + 1) * 1024L)
        }
        coEvery { dao.observeSubtasks(any<String>()) } returns flowOf(
            (1..8).map { taskEntity("s$it", parentId = "t1", sortOrder = it * 1024L) },
        )

        val tasks = repo.sessionTasks("s1")

        assertThat(tasks.map { it.id }).containsExactly("t1", "t2", "t3", "t4", "t5", "t6", "t7").inOrder()
        assertThat(tasks.first().subtasks.map { it.id })
            .containsExactly("s1", "s2", "s3", "s4", "s5", "s6", "s7").inOrder()
    }

    @Test
    fun `sessionTasks drops done subtasks`() = runTest {
        coEvery { aiSessionTasks.getTaskIds("s1") } returns listOf("t1")
        coEvery { dao.getTask("t1") } returns taskEntity("t1")
        coEvery { dao.observeSubtasks("t1") } returns flowOf(
            listOf(
                taskEntity("a", parentId = "t1", sortOrder = 1024L),
                taskEntity("b", parentId = "t1", status = "done", sortOrder = 2048L),
            ),
        )

        assertThat(repo.sessionTasks("s1").single().subtasks.map { it.id }).containsExactly("a")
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
            sent = listOf(SessionTaskInput(id = "t1", title = "옛 제목", description = "옛 메모")),
            received = listOf(sessionTask("t1", title = "새 제목", description = "새 메모")),
        )

        coVerify(exactly = 1) { dao.updateSnapshot("t1", "새 제목", "새 메모", 1024L, any()) }
        coVerify(exactly = 0) { dao.upsert(any()) }
    }

    @Test
    fun `applyTurn soft-deletes a sent task the response dropped, along with its subtasks and membership`() =
        runTest {
            coEvery { dao.getTask("t1") } returns taskEntity("t1")
            coEvery { dao.getTask("sub1") } returns taskEntity("sub1", parentId = "t1")
            coEvery { dao.getTask("sub2") } returns taskEntity("sub2", parentId = "t1")
            coEvery { dao.softDelete(any(), any(), any()) } just Runs
            coEvery { dao.observeSubtasks("t1") } returns flowOf(
                listOf(taskEntity("sub1", parentId = "t1"), taskEntity("sub2", parentId = "t1")),
            )
            stubEmptySnapshot()

            repo.applyTurn(
                sessionId = "s1",
                sent = listOf(SessionTaskInput(id = "t1", title = "지울 것")),
                received = emptyList(),
            )

            coVerify(exactly = 1) { dao.softDelete("t1", any(), any()) }
            coVerify(exactly = 1) { dao.softDelete("sub1", any(), any()) }
            coVerify(exactly = 1) { dao.softDelete("sub2", any(), any()) }
            coVerify(exactly = 1) { aiSessionTasks.delete("s1", listOf("t1")) }
        }

    @Test
    fun `applyTurn keeps a task the user completed while waiting even when the response dropped it`() =
        runTest {
            coEvery { dao.getTask("t1") } returns taskEntity("t1", status = "done")
            coEvery { dao.observeSubtasks("t1") } returns flowOf(emptyList())
            stubEmptySnapshot()

            repo.applyTurn(
                sessionId = "s1",
                sent = listOf(SessionTaskInput(id = "t1", title = "끝낸 것")),
                received = emptyList(),
            )

            coVerify(exactly = 0) { dao.softDelete(any(), any(), any()) }
            // 소속에서는 빠진다 — 완료된 항목은 다음 턴의 목록에 실리지 않는다.
            coVerify(exactly = 1) { aiSessionTasks.delete("s1", listOf("t1")) }
        }

    @Test
    fun `applyTurn leaves rows it did not send alone even when the response omits them`() = runTest {
        coEvery { dao.getTask("t1") } returns taskEntity("t1")
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any()) } just Runs
        stubEmptySnapshot()

        // 보내지 않은 "other"는 응답에 없다 — 서버가 모르는 것이지 지우라는 뜻이 아니다.
        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(SessionTaskInput(id = "t1", title = "보낸 것")),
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
            sent = listOf(SessionTaskInput(id = "t1", title = "보낸 제목", description = "보낸 메모")),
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
            sent = listOf(SessionTaskInput(id = "t1", title = "보낸 것")),
            received = listOf(sessionTask("t1", subtasks = listOf(SessionSubtask("s", "하위", ChangeType.CREATED)))),
        )

        coVerify(exactly = 0) { dao.upsert(any()) }
    }

    @Test
    fun `applyTurn touches neither the content nor the status of a task completed while waiting`() = runTest {
        coEvery { dao.getTask("t1") } returns taskEntity("t1", status = "done")
        stubEmptySnapshot()

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(SessionTaskInput(id = "t1", title = "보낸 것")),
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
                        SessionSubtask("a", "첫 단계", ChangeType.CREATED),
                        SessionSubtask("b", "둘째 단계", ChangeType.CREATED),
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
    fun `applyTurn re-attaches every applied top-level id to the session`() = runTest {
        coEvery { dao.getTask("t1") } returns taskEntity("t1")
        coEvery { dao.getTask("t2") } returns null
        coEvery { dao.updateSnapshot(any(), any(), any(), any(), any()) } just Runs
        coEvery { dao.upsert(any()) } just Runs
        stubEmptySnapshot()

        repo.applyTurn(
            sessionId = "s1",
            sent = listOf(SessionTaskInput(id = "t1", title = "보낸 것")),
            received = listOf(sessionTask("t1"), sessionTask("t2")),
        )

        coVerify(exactly = 1) {
            aiSessionTasks.upsertAll(
                listOf(AiSessionTaskEntity("s1", "t1"), AiSessionTaskEntity("s1", "t2")),
            )
        }
    }

    @Test
    fun `applyTurn writes nothing when the transaction runner never runs the block`() = runTest {
        coEvery { transactions.run<Any?>(any()) } throws IllegalStateException("트랜잭션 실패")

        runCatching {
            repo.applyTurn(
                sessionId = "s1",
                sent = listOf(SessionTaskInput(id = "t1", title = "보낸 것")),
                received = listOf(sessionTask("t2")),
            )
        }

        // strict mock이라 블록이 새 나가면 스텁 없는 호출에서 먼저 깨진다 — 아래는 그 확인의 명시.
        coVerify(exactly = 0) { dao.upsert(any()) }
        coVerify(exactly = 0) { dao.updateSnapshot(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { dao.softDelete(any(), any(), any()) }
        coVerify(exactly = 0) { aiSessionTasks.upsertAll(any()) }
        coVerify(exactly = 0) { aiSessionTasks.delete(any(), any()) }
    }

    @Test
    fun `attachToSession and detachSession delegate straight to the membership dao`() = runTest {
        repo.attachToSession("s1", listOf("t1", "t2"))
        repo.detachSession("s1")

        coVerify(exactly = 1) {
            aiSessionTasks.upsertAll(listOf(AiSessionTaskEntity("s1", "t1"), AiSessionTaskEntity("s1", "t2")))
        }
        coVerify(exactly = 1) { aiSessionTasks.deleteSession("s1") }
    }

    /** [ChatRepositoryImpl.applyTurn]이 마지막에 다시 뜨는 반환 스냅샷 — 이 테스트들의 관심사가 아니다. */
    private fun stubEmptySnapshot() {
        coEvery { aiSessionTasks.getTaskIds(any()) } returns emptyList()
    }

    private fun sessionTask(
        id: String,
        title: String = "task-$id",
        description: String = "",
        subtasks: List<SessionSubtask> = emptyList(),
    ): SessionTask = SessionTask(
        id = id,
        title = title,
        description = description,
        remindAt = null,
        estimatedMinutes = null,
        changeType = ChangeType.UNCHANGED,
        subtasks = subtasks,
    )
}
