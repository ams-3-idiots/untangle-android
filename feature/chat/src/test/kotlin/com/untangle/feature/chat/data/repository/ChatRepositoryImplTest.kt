package com.untangle.feature.chat.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.CrashReporter
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.committed
import com.untangle.feature.chat.data.remote.datasource.ChatRemoteDataSource
import com.untangle.feature.chat.data.remote.dto.CreateSessionResponse
import com.untangle.feature.chat.data.remote.dto.DecomposeResponse
import com.untangle.feature.chat.data.remote.dto.DumpResponse
import com.untangle.feature.chat.data.remote.dto.SuggestResponse
import com.untangle.feature.chat.data.remote.dto.TaskDraftDto
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.OnboardingProgress
import com.untangle.feature.chat.httpError
import com.untangle.core.common.model.Importance
import com.untangle.feature.chat.taskEntity
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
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
    private val repo = ChatRepositoryImpl(dao, remote, crashReporter, userPreferences)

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

    // ---- addSplitTarget() ---------------------------------------------------------------------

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

    // ---- onboardingProgress() (#131) -----------------------------------------------------------

    @Test
    fun `onboardingProgress is NotStarted when no ids are stored`() = runTest {
        every { userPreferences.onboardingSavedTaskIds } returns flowOf(emptyList())

        assertThat(repo.onboardingProgress()).isEqualTo(OnboardingProgress.NotStarted)
        coVerify(exactly = 0) { dao.getTask(any()) }
        coVerify(exactly = 0) { userPreferences.clearOnboardingSavedTaskIds() }
    }

    @Test
    fun `onboardingProgress rehydrates the stored ids in order and drops dead rows`() = runTest {
        every { userPreferences.onboardingSavedTaskIds } returns flowOf(listOf("a", "b", "c"))
        coEvery { dao.getTask("a") } returns taskEntity("a", title = "빨래", estimatedMinutes = 10)
        coEvery { dao.getTask("b") } returns null // soft-deleted/유실 — 떨군다
        coEvery { dao.getTask("c") } returns taskEntity("c", title = "설거지", estimatedMinutes = null)

        val progress = repo.onboardingProgress()

        assertThat(progress).isInstanceOf(OnboardingProgress.TasksSaved::class.java)
        val saved = (progress as OnboardingProgress.TasksSaved).saved
        assertThat(saved.map { it.id }).containsExactly("a", "c").inOrder() // 저장 순서 보존
        assertThat(saved.map { it.title }).containsExactly("빨래", "설거지").inOrder()
        assertThat(saved.map { it.estimatedMinutes }).containsExactly(10, null).inOrder()
        coVerify(exactly = 0) { userPreferences.clearOnboardingSavedTaskIds() }
    }

    @Test
    fun `onboardingProgress clears the stale ids and restarts when every row is gone`() = runTest {
        every { userPreferences.onboardingSavedTaskIds } returns flowOf(listOf("a", "b"))
        coEvery { dao.getTask(any()) } returns null
        coEvery { userPreferences.clearOnboardingSavedTaskIds() } just Runs

        assertThat(repo.onboardingProgress()).isEqualTo(OnboardingProgress.NotStarted)
        coVerify(exactly = 1) { userPreferences.clearOnboardingSavedTaskIds() }
    }

    // ---- onboarding prefs writes (#131) --------------------------------------------------------

    @Test
    fun `markOnboardingTasksSaved delegates the ordered ids to the prefs datasource`() = runTest {
        coEvery { userPreferences.setOnboardingSavedTaskIds(any()) } just Runs

        repo.markOnboardingTasksSaved(listOf("x", "y", "z"))

        coVerify(exactly = 1) { userPreferences.setOnboardingSavedTaskIds(listOf("x", "y", "z")) }
    }

    @Test
    fun `setOnboardingChatDone records done and clears the intermediate ids`() = runTest {
        coEvery { userPreferences.setOnboardingChatDone() } just Runs
        coEvery { userPreferences.clearOnboardingSavedTaskIds() } just Runs

        repo.setOnboardingChatDone()

        coVerify(exactly = 1) { userPreferences.setOnboardingChatDone() }
        coVerify(exactly = 1) { userPreferences.clearOnboardingSavedTaskIds() }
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

    // ---- withSession(): dump happy path (createSession → dump) ---------------------------------

    @Test
    fun `dump creates a session then dumps, threading the session id into the result`() = runTest {
        coEvery { dao.observeActive() } returns flowOf(listOf(taskEntity("t0", title = "기존 할 일")))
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
        coEvery { dao.observeActive() } returns flowOf(listOf(taskEntity("a0", title = "활성")))
        coEvery { dao.observeDone() } returns flowOf(listOf(taskEntity("d0", title = "완료")))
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
}
