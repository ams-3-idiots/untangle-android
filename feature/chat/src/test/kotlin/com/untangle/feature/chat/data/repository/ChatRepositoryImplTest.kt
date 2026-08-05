package com.untangle.feature.chat.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.tti.TtiStage
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.committed
import com.untangle.feature.chat.data.remote.datasource.ChatRemoteDataSource
import com.untangle.feature.chat.data.remote.dto.CreateSessionResponse
import com.untangle.feature.chat.data.remote.dto.DecomposeResponse
import com.untangle.feature.chat.data.remote.dto.DumpRequest
import com.untangle.feature.chat.data.remote.dto.DumpResponse
import com.untangle.feature.chat.data.remote.dto.SuggestRequest
import com.untangle.feature.chat.data.remote.dto.SuggestResponse
import com.untangle.feature.chat.data.remote.dto.TaskDraftDto
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.httpError
import com.untangle.core.common.model.Importance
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
import org.junit.Test
import java.net.SocketTimeoutException

/**
 * Tier 3 — `data/repository/ChatRepositoryImpl.kt` (TaskDao + ChatRemoteDataSource mocked with MockK,
 * coroutines driven by `runTest`). Covers the 담기 write path (sort_order gap allocation, column ACL)
 * and the AI-call wrapper's retry/error-classification logic. The retry backoff `delay()` is skipped
 * automatically by `runTest`'s virtual clock, so these tests run instantly.
 *
 * MAX_RETRIES = 2 (verified in ChatRepositoryImpl) → a retriable failure is attempted up to 3 times
 * total (1 initial + 2 retries). SORT_ORDER_GAP = 1024L.
 */
class ChatRepositoryImplTest {

    private val dao: TaskDao = mockk()
    private val remote: ChatRemoteDataSource = mockk()
    // #86: callAi records only *residual* failures (not IOException/HttpResponseException) to
    // CrashReporter; the retry/error-classification paths under test never touch it, so a relaxed
    // no-op mock keeps current behaviour.
    private val crashReporter: CrashReporter = mockk(relaxed = true)
    // #129: shared user prefs (onboarding name → greeting personalization). The commit/AI paths
    // under test never read it, so a relaxed mock suffices.
    private val userPreferences: UserPreferencesDataSource = mockk(relaxed = true)
    private val tti: TtiTracker = mockk(relaxed = true)
    private val repo = ChatRepositoryImpl(dao, remote, crashReporter, userPreferences, tti)

    // ---- commit() -----------------------------------------------------------------------------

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
        // Column ACL: importance integer codes, canonical lowercase status, sourceExcerpt = rawInput.
        assertThat(captured.map { it.importance }).containsExactly(1, 3, 2).inOrder()
        assertThat(captured.map { it.title }).containsExactly("첫째", "둘째", "셋째").inOrder()
        assertThat(captured.map { it.status }).containsExactly("active", "active", "active")
        assertThat(captured.map { it.parentId }).containsExactly(null, null, null)
        assertThat(captured.all { it.sourceExcerpt == "원본 입력" }).isTrue()
        assertThat(captured[0].memo).isEqualTo("메모A")
        assertThat(captured[0].estimatedMinutes).isEqualTo(10)
        assertThat(captured[1].memo).isNull()
        // UUID / timestamps are non-deterministic — assert only their shape/invariants.
        assertThat(captured.map { it.id }.toSet()).hasSize(3) // distinct UUIDs
        assertThat(captured.all { it.id.isNotBlank() }).isTrue()
        assertThat(captured.all { it.createdAt == it.updatedAt }).isTrue() // same `now` stamp
        assertThat(captured.all { it.createdAt.endsWith("Z") }).isTrue() // UTC ISO-8601
    }

    @Test
    fun `commit returns the saved rows as SavedTodos in insertion order with the generated ids`() = runTest {
        // #131: the returned SavedTodos must mirror the upserted entities (id/title/estimate, order).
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
        assertThat(saved.map { it.id }).isEqualTo(captured.map { it.id }) // 반환 id = 실제 저장 id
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

    // ---- commit(): 배정일 스탬프 (#141) ----------------------------------------------------------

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

        // 챗이 만드는 행은 "지금 하려고" 만든 것 — 배정일 = 논리적 오늘(04:00 경계). 규칙 자체는
        // core:common `logicalTodayKey`가 정본이라 여기서 다시 구현하지 않고 그대로 대조한다.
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

    // ---- commit(): 서버가 준 필드 전수 기록 (#157) ------------------------------------------------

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
                committed(title = "빨래"), // 서버가 마감을 안 준 항목은 그대로 null
            ),
            parentId = null,
            rawInput = null,
        )

        assertThat(captured.map { it.dueDate }).containsExactly("2026-07-25", null).inOrder()
        assertThat(captured.map { it.dueTime }).containsExactly("14:30", null).inOrder()
        assertThat(captured.map { it.reminderMinutesBefore }).containsExactly(30, null).inOrder()
        // 마감 축은 저장만 하고 배정일은 건드리지 않는다 (#141 유지 — 서로 다른 축).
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

        // 항목별 발췌가 원문 전체보다 정밀하다 (#157 D2).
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

        // 폴백은 항목 단위다 — 발췌가 온 항목만 그 값을 쓰고, 없는 항목은 기존 동작(rawInput) 그대로다.
        assertThat(captured.map { it.sourceExcerpt }).containsExactly("치과 예약", "원본 입력").inOrder()
    }

    // ---- addSplitTarget() ---------------------------------------------------------------------

    /**
     * 오늘 배정 스트림을 고정한다 — write-first 정원 가드가 저장 직전에 읽는 그 쿼리들이다.
     * 하위 스트림은 정원 계산에 들어가지 않지만(정원은 최상위만 센다) `homeSnapshot` 이 후보의
     * 하위 개수를 채우느라 함께 읽으므로 비워서 고정한다.
     */
    private fun stubToday(activeCount: Int, doneCount: Int = 0) {
        coEvery { dao.observeActive(any()) } returns
            flowOf(List(activeCount) { taskEntity("a$it") })
        coEvery { dao.observeDone(any()) } returns flowOf(List(doneCount) { taskEntity("d$it") })
        coEvery { dao.observeSubtasks() } returns flowOf(emptyList())
    }

    @Test
    fun `addSplitTarget upserts a top-level active todo and returns its generated id`() = runTest {
        val captured = mutableListOf<TaskEntity>()
        stubToday(activeCount = 0)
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
        stubToday(activeCount = 0)
        coEvery { dao.nextSortOrder(null) } returns 1024L
        coEvery { dao.upsert(capture(captured)) } just Runs

        repo.addSplitTarget("이사 준비")

        // write-first Split 대상도 챗이 만든 행이다 — 만들자마자 홈의 "오늘 배정분"에 떠야 한다(#141).
        assertThat(captured.single().plannedFor).isEqualTo(logicalTodayKey())
    }

    @Test
    fun `addSplitTarget saves nothing once today is full`() = runTest {
        // #192 — write-first는 새 최상위 할 일을 만드는 경로라 정원(3) 밖으로 새면 안 된다.
        stubToday(activeCount = 2, doneCount = 1)
        coEvery { dao.nextSortOrder(null) } returns 1024L
        coEvery { dao.upsert(any()) } just Runs

        val id = repo.addSplitTarget("이사 준비")

        assertThat(id).isNull()
        coVerify(exactly = 0) { dao.upsert(any()) }
    }

    @Test
    fun `addSplitTarget still saves on the last open slot`() = runTest {
        // 경계값 2 — 아직 한 자리가 남은 날은 기존 동작 그대로다.
        val captured = mutableListOf<TaskEntity>()
        stubToday(activeCount = 1, doneCount = 1)
        coEvery { dao.nextSortOrder(null) } returns 3072L
        coEvery { dao.upsert(capture(captured)) } just Runs

        val id = repo.addSplitTarget("이사 준비")

        assertThat(id).isNotNull()
        assertThat(captured.single().title).isEqualTo("이사 준비")
        assertThat(captured.single().id).isEqualTo(id)
    }

    // ---- homeSnapshot() (#148) -----------------------------------------------------------------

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
        // 진입 정책이 세는 "오늘 N개"는 홈 카드 개수와 같은 수여야 한다 — 축이 어긋나면 안 된다.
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
        // 노출 시점의 하위 개수는 "이미 쪼갠 일"과 "아직 통짜인 일"을 가른다 — 고르지 않은 후보에
        // 대해선 이 값 말고 사후에 복원할 근거가 없다.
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

    // ---- onboarding 진입 기록 (#131 · 재개 기계 은퇴 #152) ---------------------------------------

    @Test
    fun `setOnboardingChatDone only records the flag and touches nothing else`() = runTest {
        coEvery { userPreferences.setOnboardingChatDone() } just Runs

        repo.setOnboardingChatDone()

        // 중간 stage(저장 ids) 마커가 사라졌으므로 이 write는 플래그 한 번으로 끝난다 — 부수 클리어
        // 호출이 다시 생기면 여기서 잡힌다(#152).
        coVerify(exactly = 1) { userPreferences.setOnboardingChatDone() }
        coVerify(exactly = 0) { dao.getTask(any()) }
    }

    // ---- callAi(): success (via startDecompose — direct call, no session) ----------------------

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

    // ---- callAi(): retriable 503 → retry then succeed, same Idempotency-Key --------------------

    @Test
    fun `callAi retries a 503 and succeeds, reusing the same Idempotency-Key across the retry`() = runTest {
        val keys = mutableListOf<String>()
        coEvery { remote.startDecompose(any(), capture(keys)) } throws
            httpError(HttpResponseStatus.ServiceUnavailable) andThen
            DecomposeResponse(sessionId = "d2", items = emptyList(), assistantText = "ok")

        val outcome = repo.startDecompose("t", null)

        assertThat(outcome).isInstanceOf(ChatOutcome.Success::class.java)
        coVerify(exactly = 2) { remote.startDecompose(any(), any()) } // 1 fail + 1 retry
        assertThat(keys).hasSize(2)
        assertThat(keys.toSet()).hasSize(1) // Idempotency-Key reused across the retry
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

    // ---- callAi(): retriable failure exhausts MAX_RETRIES --------------------------------------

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

    // ---- callAi(): non-retriable HTTP fails immediately ----------------------------------------

    @Test
    fun `callAi fails immediately on a non-retriable HTTP error with no retry`() = runTest {
        coEvery { remote.startDecompose(any(), any()) } throws httpError(HttpResponseStatus.BadRequest)

        val outcome = repo.startDecompose("t", null)

        assertThat(outcome).isInstanceOf(ChatOutcome.Failure::class.java)
        assertThat((outcome as ChatOutcome.Failure).status).isEqualTo(HttpResponseStatus.BadRequest)
        coVerify(exactly = 1) { remote.startDecompose(any(), any()) } // no retry
    }

    // ---- callAi(): 취소는 실패가 아니다 (#215 H1) ------------------------------------------------

    @Test
    fun `a cancelled AI call propagates instead of being folded into a residual failure`() = runTest {
        // 사용자가 화면을 떠나면 viewModelScope가 취소된다. 그 취소를 실패로 접으면 잔여 버킷으로
        // 분류돼 가짜 non-fatal 리포트가 나가고(TTI도 FAILURE로 닫힌다) 백그라운드 전환마다 지표가
        // 오염된다.
        coEvery { remote.startDecompose(any(), any()) } coAnswers { awaitCancellation() }
        var outcome: ChatOutcome<*>? = null

        val job = launch { outcome = repo.startDecompose("t", null) }
        advanceUntilIdle()
        job.cancelAndJoin()

        assertThat(outcome).isNull() // 실패로 접히지 않고 호출부로 전파됐다
        verify(exactly = 0) { crashReporter.recordException(any()) }
        verify(exactly = 0) { crashReporter.log(any()) }
    }

    // ---- withSession(): dump happy path (createSession → dump) ---------------------------------

    @Test
    fun `dump creates a session then dumps, threading the session id into the result`() = runTest {
        // 읽기가 날짜 인자를 받는다(#141) — 이 테스트의 관심은 세션 스레딩이라 날짜는 any()로 열어둔다
        // (오늘 축 자체는 아래 "오늘 축" 절이 잡는다).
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

    // ---- withSession(): a session-create failure propagates, block never runs ------------------

    @Test
    fun `dump propagates a session-create failure and never calls the dump endpoint`() = runTest {
        // createSession returns a body with no sessionId → error("missing sessionId") → non-HTTP → null status.
        coEvery { remote.createSession(any()) } returns CreateSessionResponse(sessionId = null)

        val outcome = repo.dump("정리할 것 많아요")

        assertThat(outcome).isInstanceOf(ChatOutcome.Failure::class.java)
        assertThat((outcome as ChatOutcome.Failure).status).isNull()
        coVerify(exactly = 0) { remote.dump(any(), any(), any()) }
    }

    // ---- withSession(): suggest happy path (exercises observeActive + observeDone) -------------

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

    // ---- 오늘 축 (#141): the DAO reads are day-scoped -------------------------------------------

    @Test
    fun `existingTitles reads only today's active tasks (via dump)`() = runTest {
        val day = slot<String>()
        val body = slot<DumpRequest>()
        // 스텁이 돌려주는 행은 "오늘 배정분" 질의의 답이므로 그 축으로 스탬프해 둔다.
        val todayRow = taskEntity("t0", title = "오늘 것", plannedFor = logicalTodayKey())
        coEvery { dao.observeActive(capture(day)) } returns flowOf(listOf(todayRow))
        coEvery { remote.createSession(any()) } returns CreateSessionResponse(sessionId = "sess-1")
        coEvery { remote.dump(any(), capture(body), any()) } returns DumpResponse(
            tasks = emptyList(),
            assistantText = "정리했어요",
        )

        repo.dump("정리할 것 많아요")

        // de-dup 목록은 전체가 아니라 **오늘 배정분**만 본다 — 어제 남은 항목은 Revisit이 정리하므로
        // 오늘 새로 쏟아낸 일과 겹칠 이유가 없다.
        assertThat(day.captured).isEqualTo(logicalTodayKey())
        // 그 날짜로 읽은 결과가 그대로 요청에 실린다.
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

    // ---- TTI 단계 -------------------------------------------------------------------------------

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
        // 응답을 받지 못한 턴이라 RESPONSE는 없다.
        verify(exactly = 0) { tti.stage(TtiStage.RESPONSE, any()) }
    }
}
