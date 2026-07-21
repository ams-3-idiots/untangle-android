package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.AnalyticsHelper
import com.untangle.core.common.model.Importance
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.CommittedTask
import com.untangle.feature.chat.domain.model.DecomposeResult
import com.untangle.feature.chat.domain.model.DumpResult
import com.untangle.feature.chat.domain.model.OnboardingProgress
import com.untangle.feature.chat.domain.model.SavedTodo
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.domain.repository.ReportRepository
import com.untangle.feature.chat.savedTodo
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.justRun
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Tier 3 — [ChatViewModel]'s onboarding/BD flow orchestration (#131), driven exclusively through the
 * public surface ([ChatViewModel.handleIntent] → `uiState`; `reduce`/`dispatch` are protected, #122).
 * Repositories are MockK fakes; `Dispatchers.setMain(UnconfinedTestDispatcher())` makes every
 * `viewModelScope.launch` run to completion synchronously (the mocked suspend calls never park), so
 * each intent's resulting state is assertable immediately.
 *
 * Pinned behaviours: BD commit filters to the checked picks and stores the returned [SavedTodo]s ·
 * onboarding-only prefs writes (mark ids / set done) · ConfirmSplitPick reuses the Split flow with
 * **no** `addSplitTarget` (중복 저장 금지) · the DeclineSplit onboarding guard · the onboarding
 * split-question send no-op · the 3-pick cap · single-select split pick · onboarding snapshot
 * preservation across fresh-State reduces.
 */
class ChatViewModelTest {

    private val repository: ChatRepository = mockk()
    private val reportRepository: ReportRepository = mockk(relaxed = true)
    private val analyticsHelper: AnalyticsHelper = mockk(relaxed = true)

    // Real SavedStateHandle is Android-backed (Bundle) — a JVM test mocks the two-key surface the VM
    // touches: get() always misses (fresh open) and set() records silently.
    private val savedStateHandle: SavedStateHandle = mockk()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { savedStateHandle.get<Any>(any()) } returns null
        justRun { savedStateHandle.set(any(), any<Any>()) }
        every { repository.observeUserName() } returns emptyFlow()
        coEvery { repository.onboardingProgress() } returns OnboardingProgress.NotStarted
        coEvery { repository.dump(any()) } returns ChatOutcome.Success(
            DumpResult(
                sessionId = "ai-1",
                tasks = listOf(aiTask("빨래"), aiTask("설거지"), aiTask("청소"), aiTask("장보기")),
                assistantText = "정리했어요",
            ),
        )
        // Echo the committed items back as SavedTodos with deterministic ids (insertion order).
        coEvery { repository.commit(any(), any(), any()) } answers {
            firstArg<List<CommittedTask>>().mapIndexed { index, item ->
                SavedTodo(id = "saved-$index", title = item.title, estimatedMinutes = item.estimatedMinutes)
            }
        }
        coEvery { repository.markOnboardingTasksSaved(any()) } just Runs
        coEvery { repository.setOnboardingChatDone() } just Runs
        coEvery { repository.startDecompose(any(), any()) } returns ChatOutcome.Success(
            DecomposeResult(
                sessionId = "dec-1",
                items = listOf(aiTask("1단계"), aiTask("2단계")),
                options = emptyList(),
                firstStep = null,
                assistantText = "쪼갰어요",
            ),
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun vm() = ChatViewModel(repository, reportRepository, analyticsHelper, savedStateHandle)

    private fun aiTask(title: String) =
        Task(title = title, memo = null, importance = Importance.LOW, estimatedMinutes = 15)

    private val state get() = latest!!.uiState.value
    private var latest: ChatViewModel? = null

    private fun startVm(): ChatViewModel = vm().also { latest = it }

    // ---- onboarding enter (#131) --------------------------------------------------------------

    @Test
    fun `onboarding enter with NotStarted seeds the greeting-only history in BrainDump mode`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        assertThat(state.onboarding).isTrue()
        assertThat(state.mode).isEqualTo(ChatMode.BrainDump)
        assertThat(state.committed).isFalse()
        assertThat(state.history).isEqualTo(onboardingGreetingHistory())
        assertThat(state.history).doesNotContain(ChatMessage.ModeChips)
        // BD 인트로는 activeSegment의 기존 bd_intro 경로 재사용.
        assertThat(state.messages).contains(ChatMessage.Ai("bd_intro", BD_INTRO))
        assertThat(state.sessionId).isNotEmpty()
    }

    @Test
    fun `onboarding enter with TasksSaved resumes committed at the split question`() {
        val saved = listOf(savedTodo("t1", title = "빨래", estimatedMinutes = 10), savedTodo("t2", title = "설거지"))
        coEvery { repository.onboardingProgress() } returns OnboardingProgress.TasksSaved(saved)

        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        assertThat(state.onboarding).isTrue()
        assertThat(state.mode).isEqualTo(ChatMode.BrainDump)
        assertThat(state.committed).isTrue()
        assertThat(state.savedTasks).isEqualTo(saved)
        assertThat(state.history).isEqualTo(onboardingResumeHistory(saved))
        // 유저 echo 없음 + 라이브 세그먼트는 선택 카드만.
        assertThat(state.messages.filterIsInstance<ChatMessage.User>()).isEmpty()
        assertThat(state.messages.last()).isEqualTo(ChatMessage.SplitPick)
    }

    // ---- BD commit (#131) ---------------------------------------------------------------------

    @Test
    fun `BD commit passes only the checked cards and stores the returned saved tasks`() = runTest {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard("bd0"))
        vm.handleIntent(ChatContract.Intent.ToggleCard("bd2"))
        vm.handleIntent(ChatContract.Intent.Commit)

        val committedTitles = mutableListOf<List<CommittedTask>>()
        coVerify(exactly = 1) { repository.commit(capture(committedTitles), null, "정리할 것") }
        assertThat(committedTitles.single().map { it.title }).containsExactly("빨래", "청소").inOrder()
        assertThat(state.committed).isTrue()
        assertThat(state.savedTasks.map { it.id }).containsExactly("saved-0", "saved-1").inOrder()
        assertThat(state.savedTasks.map { it.title }).containsExactly("빨래", "청소").inOrder()
        // 일반 챗: 온보딩 prefs는 건드리지 않는다.
        coVerify(exactly = 0) { repository.markOnboardingTasksSaved(any()) }
        // 저장 후 쪼개기 질문 단계의 transcript 형상.
        assertThat(state.messages).contains(ChatMessage.Ai("bd_split_q", SPLIT_PICK_PROMPT))
        assertThat(state.messages.last()).isEqualTo(ChatMessage.SplitPick)
    }

    @Test
    fun `onboarding BD commit records the saved ids to prefs in order`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard("bd1"))
        vm.handleIntent(ChatContract.Intent.ToggleCard("bd3"))
        vm.handleIntent(ChatContract.Intent.Commit)

        coVerify(exactly = 1) { repository.markOnboardingTasksSaved(listOf("saved-0", "saved-1")) }
        coVerify(exactly = 0) { repository.setOnboardingChatDone() }
        assertThat(state.onboarding).isTrue() // 스냅샷 보존 — commit을 거쳐도 온보딩 run 유지
    }

    // ---- split pick (#131) --------------------------------------------------------------------

    @Test
    fun `ConfirmSplitPick mounts the pick as Split context and never calls addSplitTarget`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard("bd0"))
        vm.handleIntent(ChatContract.Intent.Commit)

        vm.handleIntent(ChatContract.Intent.ToggleSplitPick("saved-0"))
        vm.handleIntent(ChatContract.Intent.ConfirmSplitPick)

        // task는 이미 Room에 있다 — 재저장 금지 (#131 핵심 계약).
        coVerify(exactly = 0) { repository.addSplitTarget(any()) }
        coVerify(exactly = 1) { repository.startDecompose("빨래", null) }
        assertThat(state.mode).isEqualTo(ChatMode.Split)
        assertThat(state.splitTargetId).isEqualTo("saved-0")
        assertThat(state.splitTarget).isEqualTo("빨래")
        assertThat(state.resultCards).isNotEmpty() // decompose 결과 도착
    }

    @Test
    fun `ConfirmSplitPick without a selection is a no-op`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard("bd0"))
        vm.handleIntent(ChatContract.Intent.Commit)

        vm.handleIntent(ChatContract.Intent.ConfirmSplitPick)

        coVerify(exactly = 0) { repository.startDecompose(any(), any()) }
        assertThat(state.mode).isEqualTo(ChatMode.BrainDump)
    }

    @Test
    fun `onboarding Split commit marks onboarding done`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard("bd0"))
        vm.handleIntent(ChatContract.Intent.Commit)
        vm.handleIntent(ChatContract.Intent.ToggleSplitPick("saved-0"))
        vm.handleIntent(ChatContract.Intent.ConfirmSplitPick)

        vm.handleIntent(ChatContract.Intent.Commit) // Split 단계 저장

        coVerify(exactly = 1) { repository.setOnboardingChatDone() }
        // Split 커밋은 2번째 commit 호출 — 하위 단계가 pick 아래로 파일된다.
        coVerify(exactly = 1) { repository.commit(any(), "saved-0", any()) }
        assertThat(state.committed).isTrue()
        // 온보딩 종결 턴: onb_done + 홈 CTA, 재선택 칩 없음.
        assertThat(state.messages).contains(ChatMessage.Ai("onb_done", ONB_DONE_TEXT))
        assertThat(state.messages.last()).isEqualTo(ChatMessage.HomeCta)
        assertThat(state.messages.takeLastWhile { it != ChatMessage.User(SAVE_LABEL) })
            .doesNotContain(ChatMessage.ModeChips)
    }

    @Test
    fun `regular Split commit does not touch the onboarding prefs`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard("bd0"))
        vm.handleIntent(ChatContract.Intent.Commit)
        vm.handleIntent(ChatContract.Intent.ToggleSplitPick("saved-0"))
        vm.handleIntent(ChatContract.Intent.ConfirmSplitPick)

        vm.handleIntent(ChatContract.Intent.Commit)

        coVerify(exactly = 0) { repository.setOnboardingChatDone() }
        coVerify(exactly = 0) { repository.markOnboardingTasksSaved(any()) }
    }

    // ---- DeclineSplit guard (#131) ------------------------------------------------------------

    @Test
    fun `DeclineSplit outside onboarding returns to idle with the skip echo and re-pick chips`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard("bd0"))
        vm.handleIntent(ChatContract.Intent.Commit)

        vm.handleIntent(ChatContract.Intent.DeclineSplit)

        assertThat(state.mode).isEqualTo(ChatMode.None)
        assertThat(state.history).contains(ChatMessage.User(SPLIT_SKIP_LABEL))
        assertThat(state.history).contains(ChatMessage.Ai("bd_more", MORE_PROMPT))
        assertThat(state.history.last()).isEqualTo(ChatMessage.ModeChips)
        // SplitPick 마커는 freeze가 떨궈 history에 남지 않는다.
        assertThat(state.history).doesNotContain(ChatMessage.SplitPick)
    }

    @Test
    fun `DeclineSplit during onboarding is ignored`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard("bd0"))
        vm.handleIntent(ChatContract.Intent.Commit)

        vm.handleIntent(ChatContract.Intent.DeclineSplit)

        // 상태 불변: 여전히 쪼개기 질문 단계.
        assertThat(state.mode).isEqualTo(ChatMode.BrainDump)
        assertThat(state.committed).isTrue()
        assertThat(state.messages.last()).isEqualTo(ChatMessage.SplitPick)
    }

    // ---- onboarding split-question send no-op (#131) ------------------------------------------

    @Test
    fun `free-text send is a no-op at the onboarding split-question stage`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard("bd0"))
        vm.handleIntent(ChatContract.Intent.Commit)

        vm.handleIntent(ChatContract.Intent.Send("새로 생각난 일"))

        coVerify(exactly = 1) { repository.dump(any()) } // 최초 dump 1회뿐 — 새 BD 미시작
        assertThat(state.mode).isEqualTo(ChatMode.BrainDump)
        assertThat(state.committed).isTrue()
    }

    @Test
    fun `free-text send at the regular split-question stage starts a fresh brain dump`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard("bd0"))
        vm.handleIntent(ChatContract.Intent.Commit)

        vm.handleIntent(ChatContract.Intent.Send("새로 생각난 일"))

        coVerify(exactly = 2) { repository.dump(any()) } // 일반 챗은 새 BD 허용
        assertThat(state.committed).isFalse()
    }

    // ---- pick cap + single select (#131 reducer rules via intents) ----------------------------

    @Test
    fun `card toggle caps at three picks and flags the limit on the fourth`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))

        vm.handleIntent(ChatContract.Intent.ToggleCard("bd0"))
        vm.handleIntent(ChatContract.Intent.ToggleCard("bd1"))
        vm.handleIntent(ChatContract.Intent.ToggleCard("bd2"))
        assertThat(state.checkedCardIds).containsExactly("bd0", "bd1", "bd2")
        assertThat(state.pickLimitHit).isFalse()
        assertThat(state.canStartPick).isTrue()

        vm.handleIntent(ChatContract.Intent.ToggleCard("bd3")) // 4번째 — no-op + 캡션
        assertThat(state.checkedCardIds).containsExactly("bd0", "bd1", "bd2")
        assertThat(state.pickLimitHit).isTrue()

        vm.handleIntent(ChatContract.Intent.ToggleCard("bd1")) // 해제 — 캡션 해제
        assertThat(state.checkedCardIds).containsExactly("bd0", "bd2")
        assertThat(state.pickLimitHit).isFalse()

        vm.handleIntent(ChatContract.Intent.ToggleCard("bd3")) // 재체크 성공
        assertThat(state.checkedCardIds).containsExactly("bd0", "bd2", "bd3")
    }

    @Test
    fun `split pick toggle is single-select with re-tap deselect`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard("bd0"))
        vm.handleIntent(ChatContract.Intent.ToggleCard("bd1"))
        vm.handleIntent(ChatContract.Intent.Commit)

        vm.handleIntent(ChatContract.Intent.ToggleSplitPick("saved-0"))
        assertThat(state.splitPickId).isEqualTo("saved-0")

        vm.handleIntent(ChatContract.Intent.ToggleSplitPick("saved-1")) // 교체
        assertThat(state.splitPickId).isEqualTo("saved-1")

        vm.handleIntent(ChatContract.Intent.ToggleSplitPick("saved-1")) // 재탭 = 해제
        assertThat(state.splitPickId).isNull()
    }

    // ---- onboarding snapshot preservation (#131 — fresh-State reduces) ------------------------

    @Test
    fun `fresh-State reduces preserve the onboarding flag`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        // ModeSelected (fresh-State 재구성) — 온보딩 run은 유지된다.
        vm.handleIntent(ChatContract.Intent.SelectMode(ChatMode.QuickAdd))
        assertThat(state.onboarding).isTrue()

        // TurnSubmitted fresh 분기 (committed 후 새 BD) 역시 유지 — 일반 send 허용 상태를 만들려고
        // QuickAdd에서 BD로 흘리는 대신 mode 전환 후 dump로 검증.
        vm.handleIntent(ChatContract.Intent.SelectMode(ChatMode.BrainDump))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        assertThat(state.onboarding).isTrue()

        // Regenerated (BD 자동 재실행) 후에도 유지.
        vm.handleIntent(ChatContract.Intent.Regenerate)
        assertThat(state.onboarding).isTrue()
    }

    @Test
    fun `BD regenerate re-runs the dump with the captured text without re-typing`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))

        vm.handleIntent(ChatContract.Intent.Regenerate)

        coVerify(exactly = 2) { repository.dump("정리할 것") } // 같은 텍스트로 자동 재dump
        assertThat(state.userText).isEqualTo("정리할 것")
        assertThat(state.resultCards).isNotEmpty()
    }

    // ---- GoHome (#131) ------------------------------------------------------------------------

    @Test
    fun `GoHome emits the NavigateHome side effect`() = runTest {
        val vm = startVm()
        vm.sideEffect.test {
            vm.handleIntent(ChatContract.Intent.GoHome)
            assertThat(awaitItem()).isEqualTo(ChatContract.SideEffect.NavigateHome)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
