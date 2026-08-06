package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.tti.TtiOutcome
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.core.common.model.Importance
import com.untangle.core.navigation.ChatStartMode
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.CommittedTask
import com.untangle.feature.chat.domain.model.DecomposeResult
import com.untangle.feature.chat.domain.model.DumpResult
import com.untangle.feature.chat.domain.model.HomeSnapshot
import com.untangle.feature.chat.domain.model.ReportType
import com.untangle.feature.chat.domain.model.SavedTodo
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.domain.repository.ReportRepository
import com.untangle.feature.chat.homeSnapshot
import com.untangle.feature.chat.savedTodo
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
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
 * **온보딩 완료 플래그는 진입에서 딱 한 번**(#152 — 저장 단계는 더 쓰지 않는다) · ConfirmSplitPick
 * reuses the Split flow with **no** `addSplitTarget` (중복 저장 금지) · the DeclineSplit onboarding
 * guard · the onboarding split-question send no-op · the 3-pick cap · single-select split pick ·
 * onboarding snapshot preservation across fresh-State reduces.
 */
class ChatViewModelTest {

    private val repository: ChatRepository = mockk()
    private val reportRepository: ReportRepository = mockk(relaxed = true)
    private val analyticsHelper: AnalyticsHelper = mockk(relaxed = true)
    private val tti: TtiTracker = mockk(relaxed = true)

    /** 방출된 이벤트를 순서대로 받아 두는 기록기 — 계측 단언은 이 목록만 읽는다. */
    private val logged = mutableListOf<Pair<String, Map<String, Any?>>>()

    private fun events(name: String): List<Map<String, Any?>> =
        logged.filter { it.first == name }.map { it.second }

    // Real SavedStateHandle is Android-backed (Bundle) — a JVM test mocks the two-key surface the VM
    // touches: get() always misses (fresh open) and set() records silently.
    private val savedStateHandle: SavedStateHandle = mockk()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        logged.clear()
        every { analyticsHelper.logEvent(any(), any()) } answers {
            logged += firstArg<String>() to secondArg<Map<String, Any?>>()
        }
        every { savedStateHandle.get<Any>(any()) } returns null
        justRun { savedStateHandle.set(any(), any<Any>()) }
        every { repository.observeUserName() } returns emptyFlow()
        // #148 — 기본은 "오늘 아무것도 정하지 않은 날"(FreshStart): 진입하면 곧바로 BD가 열린다.
        // 개수에 의존하는 테스트만 이 스텁을 덮어쓴다.
        coEvery { repository.homeSnapshot() } returns homeSnapshot()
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
        coEvery { repository.setOnboardingChatDone() } just Runs
        // 온보딩은 write-first 쪼개기로 열리므로(#219) 첫 입력이 항상 이 write를 탄다.
        coEvery { repository.addSplitTarget(any()) } returns "onb-target"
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

    private fun vm() =
        ChatViewModel(repository, reportRepository, analyticsHelper, tti, savedStateHandle)

    /**
     * One AI draft. 서버 메타데이터 4종(#157)은 기본 null — AI가 채워 보낸 값이 담기까지 흘러가는지
     * 보는 테스트만 채운다.
     */
    private fun aiTask(
        title: String,
        dueDate: String? = null,
        dueTime: String? = null,
        reminderMinutesBefore: Int? = null,
        sourceExcerpt: String? = null,
    ) = Task(
        title = title,
        memo = null,
        importance = Importance.LOW,
        estimatedMinutes = 15,
        dueDate = dueDate,
        dueTime = dueTime,
        reminderMinutesBefore = reminderMinutesBefore,
        sourceExcerpt = sourceExcerpt,
    )

    private val state get() = latest!!.uiState.value
    private var latest: ChatViewModel? = null

    private fun startVm(): ChatViewModel = vm().also { latest = it }

    // ---- onboarding enter (#131 · 강제 = 최초 1회 세션 #152) -----------------------------------

    @Test
    fun `onboarding enter seeds the greeting-only history and burns the force flag once`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        // 진입 자체가 "강제를 이번 세션으로 소진"하는 지점 (#152) — 다음 실행은 홈 직행이다.
        coVerify(exactly = 1) { repository.setOnboardingChatDone() }
        assertThat(state.onboarding).isTrue()
        // #219 — 온보딩은 대상 없는 쪼개기로 열린다: 후보가 없어야 write-first 질문이 뜬다.
        assertThat(state.mode).isEqualTo(ChatMode.Split)
        assertThat(state.splitTarget).isNull()
        assertThat(state.pickTargets).isEmpty()
        assertThat(state.inputEnabled).isTrue()
        assertThat(state.committed).isFalse()
        assertThat(state.history).isEqualTo(onboardingGreetingHistory())
        assertThat(state.history).doesNotContain(ChatMessage.ModeChips)
        assertThat(state.messages).contains(ChatMessage.Ai(ONB_ASK_ID, ONB_ASK_TEXT))
        // 브레인덤프는 더 이상 온보딩의 첫 걸음이 아니다.
        assertThat(state.messages).doesNotContain(ChatMessage.Ai(BD_INTRO_ID, BD_INTRO))
    }

    @Test
    fun `onboarding enter seeds without waiting on any suspend read`() {
        // #152: 재개 stage 조회가 사라져 진입 재구성은 **순수**하다. 유일한 suspend 호출(완료 플래그
        // 기록)을 영원히 매달아 두어도 시드가 이미 서 있어야 한다 — prefs/Room 재조회에 얹혀 있었다면
        // 여기서 빈 화면으로 드러난다.
        coEvery { repository.setOnboardingChatDone() } coAnswers { awaitCancellation() }

        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        assertThat(state.mode).isEqualTo(ChatMode.Split)
        assertThat(state.history).isEqualTo(onboardingGreetingHistory())
        coVerify(exactly = 0) { repository.homeSnapshot() } // 진입 판정도 타지 않는다 (#148)
    }

    @Test
    fun `onboarding enter survives a failing flag write and keeps the conversation usable`() {
        // 플래그 기록은 fire-and-forget(runCatching)이다 (#152): 실패해도 대화를 막지 않는다 —
        // 최악의 결과는 다음 실행에 한 번 더 강제되는 것뿐이다.
        coEvery { repository.setOnboardingChatDone() } throws IllegalStateException("prefs down")

        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        assertThat(state.onboarding).isTrue()
        assertThat(state.mode).isEqualTo(ChatMode.Split)
        assertThat(state.history).isEqualTo(onboardingGreetingHistory())

        // 이후 대화도 정상 진행된다.
        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))
        assertThat(state.splitTargetId).isEqualTo("onb-target")
        assertThat(state.resultVisible).isTrue()
        assertThat(state.visibleCards).isNotEmpty()
    }

    @Test
    fun `an onboarding entry is not overwritten by a restored session's entry policy`() = runTest {
        // 로그아웃 → 재로그인 → 이름 → 강제 시트. 그 전 세션이 **일반** 챗이었다면 복원된
        // SavedStateHandle엔 스크롤백만 있고 온보딩 플래그는 없어, init이 재판정을 띄운 채로
        // 온보딩 진입이 들어온다. 늦게 도착한 판정이 온보딩 시드를 덮으면 안 된다.
        every { savedStateHandle.get<String>("chat_history") } returns
            kotlinx.serialization.json.Json.encodeToString(greetingHistory())
        val snapshot = CompletableDeferred<HomeSnapshot>()
        coEvery { repository.homeSnapshot() } coAnswers { snapshot.await() }

        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))
        // 오늘 할 일이 1개 있는 홈 — 판정이 이겼다면 Refill(2개 더 고르기) 안내가 뜬다.
        snapshot.complete(homeSnapshot(active = listOf(savedTodo("t1", title = "빨래"))))

        assertThat(state.onboarding).isTrue()
        assertThat(state.mode).isEqualTo(ChatMode.Split)
        assertThat(state.entry).isEqualTo(ChatEntry.Standard)
        assertThat(state.history).isEqualTo(onboardingGreetingHistory())
        assertThat(state.messages).contains(ChatMessage.Ai(ONB_ASK_ID, ONB_ASK_TEXT))
        assertThat(state.messages).doesNotContain(ChatMessage.EntryChips(canSplit = true))
    }

    // ---- onboarding write-first (#219) ---------------------------------------------------------

    @Test
    fun `the first onboarding message becomes a top-level task and starts the decompose`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))

        coVerify(exactly = 1) { repository.addSplitTarget("이사 준비") }
        coVerify(exactly = 1) { repository.startDecompose("이사 준비", null) }
        assertThat(state.splitTarget).isEqualTo("이사 준비")
        assertThat(state.splitTargetId).isEqualTo("onb-target")
        // 브레인덤프는 이 경로에 없다 — 적은 한 가지가 그대로 대상이 된다.
        coVerify(exactly = 0) { repository.dump(any()) }
        assertThat(events("brain_dump_submitted")).isEmpty()
        assertThat(events("task_created").single()["source"]).isEqualTo("split_target")
        assertThat(events("split_started").single()["trigger"]).isEqualTo("write_first")
    }

    // ---- BD commit (#131) ---------------------------------------------------------------------

    @Test
    fun `BD commit passes only the checked cards and stores the returned saved tasks`() = runTest {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(0)))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(2)))
        vm.handleIntent(ChatContract.Intent.Commit)

        val committedTitles = mutableListOf<List<CommittedTask>>()
        coVerify(exactly = 1) { repository.commit(capture(committedTitles), null, "정리할 것") }
        assertThat(committedTitles.single().map { it.title }).containsExactly("빨래", "청소").inOrder()
        assertThat(state.committed).isTrue()
        assertThat(state.savedTasks.map { it.id }).containsExactly("saved-0", "saved-1").inOrder()
        assertThat(state.savedTasks.map { it.title }).containsExactly("빨래", "청소").inOrder()
        // 일반 챗: 온보딩 prefs는 건드리지 않는다.
        coVerify(exactly = 0) { repository.setOnboardingChatDone() }
        // 저장 후 쪼개기 질문 단계의 transcript 형상.
        assertThat(state.messages).contains(ChatMessage.Ai("bd_split_q", SPLIT_PICK_PROMPT))
        assertThat(state.messages.last()).isEqualTo(ChatMessage.SplitPick)
    }

    @Test
    fun `onboarding write-first commit writes no onboarding prefs of its own`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))
        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))
        vm.handleIntent(ChatContract.Intent.Commit)

        // #152: 완료 플래그를 저장 단계에서 다시 쓰지 않는다 — 진입분 1회가 전부다.
        coVerify(exactly = 1) { repository.setOnboardingChatDone() }
        // 하위 단계는 write-first로 만든 대상 아래로 파일된다.
        coVerify(exactly = 1) { repository.commit(any(), "onb-target", any()) }
        assertThat(state.onboarding).isTrue() // 스냅샷 보존 — commit을 거쳐도 온보딩 run 유지
    }

    // ---- mid-flow re-send (#131 후속 — 이전 대화 소실 방지) -------------------------------------

    /** A dump turn where the AI produced no actionable task (카드 0개 → 입력바 재전송이 열린다). */
    private fun stubClarifyDump(text: String) {
        coEvery { repository.dump(any()) } returns ChatOutcome.Success(
            DumpResult(sessionId = "ai-1", tasks = emptyList(), assistantText = text),
        )
    }

    /**
     * 칩이 **실제로 떠 있는** 진입 상태(오늘 1개 = [ChatEntry.Refill])에서 열고 모드 칩을 탭한다
     * (#148). 진입 정책이 붙은 뒤로 "칩 진입"을 재현하려면 칩이 존재하는 분기여야 한다 — 빈 날
     * ([ChatEntry.FreshStart])은 칩 없이 곧바로 BD로 들어가므로 그 위에 또 모드를 고르면 인트로가
     * 두 번 쌓인다(제품에는 없는 경로).
     */
    private fun enterThenPickMode(mode: ChatMode): ChatViewModel {
        coEvery { repository.homeSnapshot() } returns
            homeSnapshot(active = listOf(savedTodo("t0", title = "기존 할 일")))
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.SelectMode(mode))
        return vm
    }

    @Test
    fun `mid-flow re-send freezes the previous exchange into history instead of overwriting it`() {
        val clarify = "입력 내용이 잘 파악되지 않아요. 조금만 더 구체적으로 적어주세요."
        stubClarifyDump(clarify)
        val vm = enterThenPickMode(ChatMode.BrainDump)
        vm.handleIntent(ChatContract.Intent.Send("짧게"))

        vm.handleIntent(ChatContract.Intent.Send("자세히 다시 적을게요"))

        // ① 직전 유저 턴 + AI 답변이 히스토리에 남는다(예전엔 통째로 사라졌다).
        assertThat(state.history).contains(ChatMessage.User("짧게"))
        val frozenResult = state.history.filterIsInstance<ChatMessage.Ai>().single { it.text == clarify }
        assertThat(frozenResult.id).startsWith("$BD_RESULT_BASE#") // 턴 스코프 id (#131 후속)
        // ② 새 턴이 아래에 이어 붙는다.
        assertThat(state.userText).isEqualTo("자세히 다시 적을게요")
        assertThat(state.introShown).isTrue()
        assertThat(activeSegment(state)).contains(ChatMessage.User("자세히 다시 적을게요"))
        coVerify(exactly = 2) { repository.dump(any()) }
    }

    @Test
    fun `mid-flow re-send does not repeat the mode intro or the chip-entry preamble`() {
        stubClarifyDump("조금만 더 구체적으로 적어주세요.")
        val vm = enterThenPickMode(ChatMode.BrainDump) // 칩 진입 = echo + 모드 전환 라벨
        vm.handleIntent(ChatContract.Intent.Send("짧게"))

        vm.handleIntent(ChatContract.Intent.Send("자세히 다시 적을게요"))

        val intro = ChatMessage.Ai("bd_intro", BD_INTRO)
        assertThat(activeSegment(state)).doesNotContain(intro)
        assertThat(state.messages.count { it == intro }).isEqualTo(1)
        // 칩 echo / "모드 전환" 라벨도 한 번씩만.
        assertThat(state.messages.count { it == ChatMessage.User(ChatMode.BrainDump.chipLabel()) })
            .isEqualTo(1)
        assertThat(state.messages.count { it == ChatMessage.ModeSwitch(ChatMode.BrainDump.chipLabel()) })
            .isEqualTo(1)
    }

    @Test
    fun `the first send after entering a mode fills the current segment without freezing`() {
        val vm = enterThenPickMode(ChatMode.BrainDump)
        val historyBefore = state.history

        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))

        assertThat(state.history).isEqualTo(historyBefore) // freeze 없음 — 기존 동작 유지
        assertThat(state.introShown).isFalse()
        assertThat(state.userText).isEqualTo("정리할 것")
        assertThat(activeSegment(state)).contains(ChatMessage.Ai("bd_intro", BD_INTRO))
        assertThat(activeSegment(state)).contains(ChatMessage.User("정리할 것"))
    }

    @Test
    fun `a send after saving starts a new session with the intro shown again`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(0)))
        vm.handleIntent(ChatContract.Intent.Commit)

        vm.handleIntent(ChatContract.Intent.Send("새로 생각난 일"))

        assertThat(state.committed).isFalse()
        assertThat(state.introShown).isFalse() // 새 세션이라 인트로 재노출이 맞다
        assertThat(state.userText).isEqualTo("새로 생각난 일")
        assertThat(activeSegment(state)).contains(ChatMessage.Ai("bd_intro", BD_INTRO))
    }

    // ---- turn-scoped result ids (#131 후속 — 피드백 마커 id 충돌 분리) --------------------------

    /** The live segment's single feedback marker id (= that turn's result bubble id). */
    private val liveResultId: String
        get() = state.messages.filterIsInstance<ChatMessage.Feedback>().single().id

    /**
     * The [index]-th visible card's id in the **current** turn. Card ids are turn-scoped
     * (`"bd0#3"` — [cardId], #131 후속) so tests must read them off the state instead of hardcoding
     * `"bd0"`; this also keeps every toggle/edit test expressing "the n-th card of this turn".
     */
    private fun cardIdAt(index: Int): String = state.visibleCards[index].id

    @Test
    fun `regenerate starts a new turn whose result id is not the previous turn's thumbs-up`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))

        val firstId = liveResultId
        vm.handleIntent(ChatContract.Intent.ThumbsUp(firstId))
        assertThat(state.thumbsUpIds).containsExactly(firstId)

        vm.handleIntent(ChatContract.Intent.Regenerate)

        val secondId = liveResultId
        assertThat(secondId).isNotEqualTo(firstId)
        // 새 턴의 피드백은 비활성 — 예전엔 고정 id("bd_result")라 직전 턴의 👍를 그대로 물려받았다.
        assertThat(state.thumbsUpIds).doesNotContain(secondId)
        assertThat(state.thumbsUpIds).contains(firstId)
        // 결과 버블과 피드백 마커의 id는 같은 턴 스코프 값을 공유한다.
        assertThat(state.messages).contains(ChatMessage.Ai(secondId, bdPickPrompt(state.pickLimit)))
    }

    @Test
    fun `a mid-flow re-send gives the new turn a different result id`() {
        val clarify = "조금만 더 구체적으로 적어주세요."
        stubClarifyDump(clarify)
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("짧게"))
        val firstId = state.messages.filterIsInstance<ChatMessage.Ai>().single { it.text == clarify }.id

        vm.handleIntent(ChatContract.Intent.Send("자세히 다시 적을게요"))

        val ids = state.messages.filterIsInstance<ChatMessage.Ai>().filter { it.text == clarify }.map { it.id }
        assertThat(ids).hasSize(2) // 얼려진 직전 턴 + 새 턴
        assertThat(ids[0]).isEqualTo(firstId)
        assertThat(ids[0]).isNotEqualTo(ids[1])
    }

    @Test
    fun `continuing a Split decompose starts a new turn id`() {
        coEvery { repository.getSplitTargetTitle("task-1") } returns "이사 준비"
        coEvery { repository.continueDecompose(any(), any()) } returns ChatOutcome.Success(
            DecomposeResult(
                sessionId = "dec-1",
                items = listOf(aiTask("1단계"), aiTask("2단계")),
                options = emptyList(),
                firstStep = null,
                assistantText = "다시 쪼갰어요",
            ),
        )
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1"))
        val firstId = liveResultId
        vm.handleIntent(ChatContract.Intent.ThumbsUp(firstId))

        vm.handleIntent(ChatContract.Intent.Send("오늘까지요"))

        val secondId = liveResultId
        assertThat(secondId).isNotEqualTo(firstId)
        assertThat(state.thumbsUpIds).doesNotContain(secondId)
    }

    @Test
    fun `report targets the turn-scoped result id and flags that line in the submitted transcript`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        val targetId = liveResultId

        vm.handleIntent(ChatContract.Intent.ReportMessage(targetId))
        assertThat(state.reportTargetId).isEqualTo(targetId)
        vm.handleIntent(ChatContract.Intent.SubmitReport(typeIndex = 0, detailText = "이상해요"))

        val sessionText = slot<String>()
        coVerify(exactly = 1) { reportRepository.submit(any(), capture(sessionText), any(), "이상해요") }
        // 새 id로도 신고 대상 라인이 정확히 표시된다(serializeTranscript는 id로 매칭).
        assertThat(sessionText.captured).contains("[신고 대상] AI: ${bdPickPrompt(BD_PICK_LIMIT)}")
        assertThat(state.reportTargetId).isNull()
    }

    /**
     * #134 회귀 — 신고의 correlation id는 **서버 AI 세션 id**여야 한다. 클라이언트가 만든 uuid를
     * 보내던 시절 서버가 `404 ai session not found`로 모든 신고를 거절했다(성공 표시가 뜰 수 없었다).
     */
    @Test
    fun `report submits the server AI session id and marks the message on success`() {
        coEvery { reportRepository.submit(any(), any(), any(), any()) } returns true
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        val targetId = liveResultId

        vm.handleIntent(ChatContract.Intent.ReportMessage(targetId))
        vm.handleIntent(ChatContract.Intent.SubmitReport(typeIndex = 0, detailText = null))

        // dump()의 세션 id — State.aiSessionId로 들어와 신고에 그대로 실린다.
        coVerify(exactly = 1) { reportRepository.submit("ai-1", any(), any(), any()) }
        assertThat(state.reportedIds).contains(targetId)
    }

    /**
     * 세부 입력이 없으면 VM은 **빈 content**를 넘긴다 — 폴백은 repository가 wire 코드로 채운다.
     * 한국어 사유 라벨을 여기서 실으면 payload가 기기 언어를 따라 흔들리고, VM이 화면 카피를
     * 알아야 해 그 라벨을 리소스로 옮길 수 없게 된다(#234).
     */
    @Test
    fun `a report without detail text submits empty content instead of a localized reason label`() {
        coEvery { reportRepository.submit(any(), any(), any(), any()) } returns true
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))

        vm.handleIntent(ChatContract.Intent.ReportMessage(liveResultId))
        vm.handleIntent(ChatContract.Intent.SubmitReport(typeIndex = 3, detailText = null))

        coVerify(exactly = 1) { reportRepository.submit(any(), any(), ReportType.OTHER, "") }
    }

    /** #134 — 서버가 접수하지 못한 신고는 완료 표시를 남기지 않는다(재신고 가능). */
    @Test
    fun `a rejected report leaves the message unmarked`() {
        coEvery { reportRepository.submit(any(), any(), any(), any()) } returns false
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        val targetId = liveResultId

        vm.handleIntent(ChatContract.Intent.ReportMessage(targetId))
        vm.handleIntent(ChatContract.Intent.SubmitReport(typeIndex = 0, detailText = null))

        assertThat(state.reportedIds).isEmpty()
        assertThat(state.reportTargetId).isNull()
    }

    /** #134 — 모드 전환으로 세그먼트가 재구성돼도 이미 남긴 신고 완료 표시는 유지된다. */
    @Test
    fun `report marks survive a mode switch`() {
        coEvery { reportRepository.submit(any(), any(), any(), any()) } returns true
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        val targetId = liveResultId
        vm.handleIntent(ChatContract.Intent.ReportMessage(targetId))
        vm.handleIntent(ChatContract.Intent.SubmitReport(typeIndex = 0, detailText = null))

        vm.handleIntent(ChatContract.Intent.SelectMode(ChatMode.QuickAdd))

        assertThat(state.reportedIds).contains(targetId)
    }

    // ---- turn-scoped card ids / drafts (#131 후속 — 카드 편집값 누수 차단) ----------------------

    @Test
    fun `a new Split turn does not inherit the previous turn's card drafts`() {
        coEvery { repository.getSplitTargetTitle("task-1") } returns "이사 준비"
        coEvery { repository.continueDecompose(any(), any()) } returns ChatOutcome.Success(
            DecomposeResult(
                sessionId = "dec-1",
                items = listOf(aiTask("1단계"), aiTask("2단계")),
                options = emptyList(),
                firstStep = null,
                assistantText = "다시 쪼갰어요",
            ),
        )
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1"))

        // 1턴: 첫 단계 카드를 연필로 편집.
        val firstCardId = cardIdAt(0)
        vm.handleIntent(
            ChatContract.Intent.UpdateCardDraft(
                id = firstCardId,
                title = "내가 고친 단계",
                memo = "내 메모",
                importance = Importance.HIGH,
                minutes = 45,
            ),
        )
        assertThat(state.effectiveTitle(state.visibleCards[0])).isEqualTo("내가 고친 단계")

        // 2턴: 이어가기(SplitContinued — state.copy 경로라 예전엔 편집값이 그대로 붙었다).
        vm.handleIntent(ChatContract.Intent.Send("오늘까지요"))

        assertThat(cardIdAt(0)).isNotEqualTo(firstCardId) // 턴 스코프 id
        assertThat(state.cardDrafts).isEmpty() // 위생 처리: 새 턴에서 비운다
        assertThat(state.effectiveTitle(state.visibleCards[0])).isEqualTo("1단계") // AI 값 그대로
    }

    @Test
    fun `card drafts survive within the same turn and are committed`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))

        val id0 = cardIdAt(0)
        vm.handleIntent(
            ChatContract.Intent.UpdateCardDraft(
                id = id0,
                title = "내가 고친 제목",
                memo = "내 메모",
                importance = Importance.HIGH,
                minutes = 45,
            ),
        )
        vm.handleIntent(ChatContract.Intent.ToggleCard(id0))
        // 같은 턴 안에서는 편집값이 유지된다(카드 체크·확인 사이에 사라지면 안 된다).
        assertThat(state.cardDrafts.keys).containsExactly(id0)

        vm.handleIntent(ChatContract.Intent.Commit)

        val captured = mutableListOf<List<CommittedTask>>()
        coVerify(exactly = 1) { repository.commit(capture(captured), null, "정리할 것") }
        val committedItem = captured.single().single()
        assertThat(committedItem.title).isEqualTo("내가 고친 제목") // #84 계약 회귀 방지
        assertThat(committedItem.memo).isEqualTo("내 메모")
        assertThat(committedItem.importance).isEqualTo(Importance.HIGH)
        assertThat(committedItem.estimatedMinutes).isEqualTo(45)
    }

    @Test
    fun `the AI's server metadata rides the card into the committed task, untouched by edits`() = runTest {
        // #157: due/reminder/sourceExcerpt는 편집 표면이 없어 draft에 존재하지 않는다 — 카드 원본에서
        // 곧장 CommittedTask로 건너가야 하고, 사용자가 제목·메모·시간을 고쳐도 살아남아야 한다.
        coEvery { repository.dump(any()) } returns ChatOutcome.Success(
            DumpResult(
                sessionId = "ai-1",
                tasks = listOf(
                    aiTask(
                        title = "치과 예약하기",
                        dueDate = "2026-07-25",
                        dueTime = "14:30",
                        reminderMinutesBefore = 30,
                        sourceExcerpt = "다음 주에 치과 예약해야 하는데",
                    ),
                ),
                assistantText = "정리했어요",
            ),
        )
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))

        val id0 = cardIdAt(0)
        vm.handleIntent(
            ChatContract.Intent.UpdateCardDraft(
                id = id0,
                title = "내가 고친 제목",
                memo = "내 메모",
                importance = Importance.HIGH,
                minutes = 45,
            ),
        )
        vm.handleIntent(ChatContract.Intent.ToggleCard(id0))
        vm.handleIntent(ChatContract.Intent.Commit)

        val captured = mutableListOf<List<CommittedTask>>()
        coVerify(exactly = 1) { repository.commit(capture(captured), null, "정리할 것") }
        val item = captured.single().single()
        // 편집분(draft) + 서버 메타데이터(card 원본)가 한 값으로 합쳐진다.
        assertThat(item.title).isEqualTo("내가 고친 제목")
        assertThat(item.estimatedMinutes).isEqualTo(45)
        assertThat(item.dueDate).isEqualTo("2026-07-25")
        assertThat(item.dueTime).isEqualTo("14:30")
        assertThat(item.reminderMinutesBefore).isEqualTo(30)
        assertThat(item.sourceExcerpt).isEqualTo("다음 주에 치과 예약해야 하는데")
    }

    @Test
    fun `card ids are unique per turn, stable within it, and change on the next turn`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))

        val firstTurnIds = state.visibleCards.map { it.id }
        assertThat(firstTurnIds).isEqualTo(state.visibleCards.map { it.id }) // 같은 State → 같은 id
        assertThat(firstTurnIds.toSet()).hasSize(firstTurnIds.size) // 한 턴 안에서는 유일
        assertThat(firstTurnIds.first()).startsWith("bd0#")
        // 결과 버블과 같은 턴 접미사를 공유한다(같은 turnSeq에서 생성).
        val turnSuffix = "#" + firstTurnIds.first().substringAfterLast('#')
        assertThat(liveResultId).endsWith(turnSuffix)

        vm.handleIntent(ChatContract.Intent.Regenerate)

        assertThat(state.visibleCards.map { it.id }).containsNoneIn(firstTurnIds)
    }

    // ---- split pick (#131) --------------------------------------------------------------------

    @Test
    fun `ConfirmSplitPick mounts the pick as Split context and never calls addSplitTarget`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(0)))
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
        // #131 후속: 고른 할 일 제목이 유저 말풍선으로 남아야 "골랐다"는 사실이 대화에 보인다.
        assertThat(state.history.last()).isEqualTo(ChatMessage.User("빨래"))
    }

    @Test
    fun `context entry via itemId mounts the target without echoing its title`() {
        coEvery { repository.getSplitTargetTitle("task-1") } returns "이사 준비"
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1"))

        assertThat(state.mode).isEqualTo(ChatMode.Split)
        assertThat(state.splitTarget).isEqualTo("이사 준비")
        assertThat(state.splitTargetId).isEqualTo("task-1")
        // todo 화면발 진입은 대화 턴이 아니라 진입 파라미터 — echo 없음(기존 동작 불변, #131 후속).
        assertThat(state.history.filterIsInstance<ChatMessage.User>()).isEmpty()
        coVerify(exactly = 1) { repository.startDecompose("이사 준비", null) }
    }

    @Test
    fun `ConfirmSplitPick without a selection is a no-op`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(0)))
        vm.handleIntent(ChatContract.Intent.Commit)

        vm.handleIntent(ChatContract.Intent.ConfirmSplitPick)

        coVerify(exactly = 0) { repository.startDecompose(any(), any()) }
        assertThat(state.mode).isEqualTo(ChatMode.BrainDump)
    }

    @Test
    fun `onboarding Split commit does not re-write the force flag`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))
        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))

        vm.handleIntent(ChatContract.Intent.Commit) // Split 단계 저장

        // #152: 플래그 write 지점은 진입 하나뿐이다 — 완주가 기준이던 시절엔 여기가 유일한 write라
        // AI가 계속 실패하면 영원히 기록되지 않았다(락의 원인). 전체 호출은 여전히 진입분 1회.
        coVerify(exactly = 1) { repository.setOnboardingChatDone() }
        coVerify(exactly = 1) { repository.commit(any(), "onb-target", any()) }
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
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(0)))
        vm.handleIntent(ChatContract.Intent.Commit)
        vm.handleIntent(ChatContract.Intent.ToggleSplitPick("saved-0"))
        vm.handleIntent(ChatContract.Intent.ConfirmSplitPick)

        vm.handleIntent(ChatContract.Intent.Commit)

        coVerify(exactly = 0) { repository.setOnboardingChatDone() }
    }

    // ---- DeclineSplit guard (#131) ------------------------------------------------------------

    @Test
    fun `DeclineSplit outside onboarding echoes the skip and re-resolves the next step`() {
        // 스킵 시점의 오늘 = 방금 저장한 1개 → 재판정은 Refill(2개 더) (#148).
        coEvery { repository.homeSnapshot() } returnsMany listOf(
            homeSnapshot(),
            homeSnapshot(active = listOf(savedTodo("saved-0", title = "빨래"))),
        )
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(0)))
        vm.handleIntent(ChatContract.Intent.Commit)

        vm.handleIntent(ChatContract.Intent.DeclineSplit)

        assertThat(state.mode).isEqualTo(ChatMode.None)
        assertThat(state.history).contains(ChatMessage.User(SPLIT_SKIP_LABEL))
        // #148 — 옛 "더 필요한 일" + 4모드 칩 대신 상황 안내 + 2칩이 붙는다.
        assertThat(state.history).doesNotContain(ChatMessage.Ai("bd_more", MORE_PROMPT))
        assertThat(state.history).doesNotContain(ChatMessage.ModeChips)
        assertThat(state.history.last()).isEqualTo(ChatMessage.EntryChips(canSplit = true))
        assertThat(state.entry).isEqualTo(
            ChatEntry.Refill(remaining = 2, canSplit = true),
        )
        // SplitPick 마커는 freeze가 떨궈 history에 남지 않는다.
        assertThat(state.history).doesNotContain(ChatMessage.SplitPick)
    }

    @Test
    fun `DeclineSplit during onboarding is ignored`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))
        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))

        vm.handleIntent(ChatContract.Intent.DeclineSplit)

        // 상태 불변: 온보딩엔 건너뛸 대상이 없다(쪼개기가 본 작업).
        assertThat(state.mode).isEqualTo(ChatMode.Split)
        assertThat(state.splitTarget).isEqualTo("이사 준비")
        assertThat(state.messages).doesNotContain(ChatMessage.User(SPLIT_SKIP_LABEL))
    }

    // ---- onboarding × 정원 만석 폴백 (#219 — write-first 규칙 그대로) ---------------------------

    @Test
    fun `a full day rejects the onboarding target and falls back to picking an existing task`() {
        // 재로그인 엣지: 완료 플래그만 지워지고 Room의 오늘 할 일은 남은 상태.
        coEvery { repository.addSplitTarget(any()) } returns null
        coEvery { repository.homeSnapshot() } returns
            homeSnapshot(active = listOf(savedTodo("t1", title = "빨래")), doneCount = 2)
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))

        // 저장도 분해도 없다 — 적은 말은 대화에 남고 이유를 말한 뒤 되돌린다.
        coVerify(exactly = 0) { repository.startDecompose(any(), any()) }
        assertThat(state.splitTargetId).isNull()
        assertThat(state.messages).contains(ChatMessage.User("이사 준비"))
        assertThat(state.messages).contains(
            ChatMessage.Ai(CAP_REJECT_ID, SPLIT_TARGET_REJECTED_NOTICE),
        )
        assertThat(state.entry).isEqualTo(ChatEntry.SplitOnly)
        assertThat(state.messages.last()).isEqualTo(ChatMessage.SplitPick)
        assertThat(state.onboarding).isTrue() // 폴백을 지나도 온보딩 run 유지
    }

    @Test
    fun `an onboarding fallback onto a finished day still offers the way home`() {
        coEvery { repository.addSplitTarget(any()) } returns null
        coEvery { repository.homeSnapshot() } returns homeSnapshot(active = emptyList(), doneCount = 3)
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))

        // 대화도 입력도 닫히는 분기 — CTA가 없으면 강제 시트를 나갈 방법이 사라진다.
        assertThat(state.entry).isEqualTo(ChatEntry.AllDone)
        assertThat(state.inputEnabled).isFalse()
        assertThat(state.messages.last()).isEqualTo(ChatMessage.HomeCta)
    }

    // ---- onboarding decompose failure (#219 — 안내 → 1회 자동 재시도 → 홈 CTA) ------------------

    @Test
    fun `an onboarding decompose failure retries once and recovers silently`() {
        coEvery { repository.startDecompose(any(), any()) } returnsMany listOf(
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable),
            ChatOutcome.Success(
                DecomposeResult(
                    sessionId = "dec-1",
                    items = listOf(aiTask("1단계"), aiTask("2단계")),
                    options = emptyList(),
                    firstStep = null,
                    assistantText = "쪼갰어요",
                ),
            ),
        )
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))

        coVerify(exactly = 2) { repository.startDecompose(any(), any()) }
        assertThat(state.resultVisible).isTrue()
        assertThat(state.onboardingFailure).isNull() // 성공 reveal이 안내를 지운다
        assertThat(state.messages).doesNotContain(ChatMessage.Ai(ONB_AI_FAILED_ID, ONB_AI_FAILED_TEXT))
        // 이 턴은 결국 성공했다 — 실패로 세면 온보딩 실패율이 일반 챗과 비교 불가해진다.
        assertThat(events("chat_ai_failed")).isEmpty()
        verify(exactly = 1) { tti.start("chat:split_start") }
        verify(exactly = 1) { tti.end("chat:split_start", TtiOutcome.SUCCESS) }
    }

    @Test
    fun `a doubly failed onboarding decompose logs once and opens the way home`() = runTest {
        coEvery { repository.startDecompose(any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable)
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        vm.sideEffect.test {
            vm.handleIntent(ChatContract.Intent.Send("이사 준비"))

            // 시도는 최초 + 자동 재시도 1회로 고정(무한 루프 없음).
            coVerify(exactly = 2) { repository.startDecompose(any(), any()) }
            assertThat(state.onboardingFailure).isEqualTo(OnboardingAiFailure.Exhausted)
            assertThat(state.thinking).isFalse()
            assertThat(state.messages).contains(ChatMessage.Ai(ONB_AI_FAILED_ID, ONB_AI_FAILED_TEXT))
            // 적은 한 가지는 이미 저장돼 홈에 남는다 — 빈손으로 나가지 않는다.
            assertThat(state.messages.last()).isEqualTo(ChatMessage.HomeCta)
            coVerify(exactly = 1) { repository.addSplitTarget("이사 준비") }
            // 사람이 본 안내는 하나 = 실패도 하나. trace도 한 번만 열고 닫는다.
            assertThat(events("chat_ai_failed")).hasSize(1)
            verify(exactly = 1) { tti.start("chat:split_start") }
            verify(exactly = 1) { tti.end("chat:split_start", TtiOutcome.FAILURE) }
            // 안내는 버블이 한다 — 스낵바로 같은 사실을 두 번 말하지 않는다.
            expectNoEvents()
        }
    }

    @Test
    fun `a regular split failure still uses the snackbar and no retry`() = runTest {
        coEvery { repository.getSplitTargetTitle("task-1") } returns "이사 준비"
        coEvery { repository.startDecompose(any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable)
        val vm = startVm()

        vm.sideEffect.test {
            vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1"))

            coVerify(exactly = 1) { repository.startDecompose(any(), any()) } // 재시도 없음
            assertThat(state.onboardingFailure).isNull()
            assertThat(state.messages).doesNotContain(ChatMessage.HomeCta)
            assertThat(awaitItem()).isInstanceOf(ChatContract.SideEffect.ShowMessage::class.java)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `answering after an exhausted onboarding failure clears the notice and the way home`() {
        coEvery { repository.startDecompose(any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable)
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))
        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))
        // 세션이 서지 못했으므로 이어가기도 startDecompose로 나간다(폴백).
        coEvery { repository.startDecompose(any(), any()) } returns ChatOutcome.Success(
            DecomposeResult(
                sessionId = "dec-1",
                items = listOf(aiTask("1단계")),
                options = emptyList(),
                firstStep = null,
                assistantText = "쪼갰어요",
            ),
        )

        vm.handleIntent(ChatContract.Intent.Send("다시 해줘")) // 대상이 서 있으니 이어가기 경로

        assertThat(state.onboardingFailure).isNull()
        // 안내는 스크롤백에 기록으로 남되 **한 번만** — 플래그를 승계하면 freeze된 버블 위에
        // activeSegment가 같은 줄을 또 그린다.
        assertThat(
            state.messages.filterIsInstance<ChatMessage.Ai>().count { it.id == ONB_AI_FAILED_ID },
        ).isEqualTo(1)
        // 대화가 다시 나아갔으니 나가는 문은 닫힌다(live 마커라 얼려지지도 않았다).
        assertThat(state.messages).doesNotContain(ChatMessage.HomeCta)
        assertThat(state.resultVisible).isTrue()
    }

    // ---- onboarding post-save input (#219 — 저장 후엔 홈 CTA로 끝난다) --------------------------

    @Test
    fun `a send after the onboarding save does not start a new brain dump`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))
        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))
        vm.handleIntent(ChatContract.Intent.Commit)

        vm.handleIntent(ChatContract.Intent.Send("새로 생각난 일"))

        // 입력바가 닫혀 있어 이 인텐트는 상태 판단 한 곳에서 걸러진다.
        assertThat(state.inputEnabled).isFalse()
        coVerify(exactly = 0) { repository.dump(any()) }
        assertThat(state.messages.last()).isEqualTo(ChatMessage.HomeCta)
    }

    @Test
    fun `free-text send at the regular split-question stage starts a fresh brain dump`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(0)))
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

        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(0)))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(1)))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(2)))
        assertThat(state.checkedCardIds).containsExactly(cardIdAt(0), cardIdAt(1), cardIdAt(2))
        assertThat(state.pickLimitHit).isFalse()
        assertThat(state.canStartPick).isTrue()

        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(3))) // 4번째 — no-op + 캡션
        assertThat(state.checkedCardIds).containsExactly(cardIdAt(0), cardIdAt(1), cardIdAt(2))
        assertThat(state.pickLimitHit).isTrue()

        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(1))) // 해제 — 캡션 해제
        assertThat(state.checkedCardIds).containsExactly(cardIdAt(0), cardIdAt(2))
        assertThat(state.pickLimitHit).isFalse()

        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(3))) // 재체크 성공
        assertThat(state.checkedCardIds).containsExactly(cardIdAt(0), cardIdAt(2), cardIdAt(3))
    }

    @Test
    fun `split pick toggle is single-select with re-tap deselect`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(0)))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(1)))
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

    // ---- 재방문 진입 정책 (#148) ----------------------------------------------------------------

    /** 오늘 배정 스냅샷을 고정한 뒤 평범한 재방문으로 연다(온보딩·컨텍스트·startMode 아님). */
    private fun enterWith(active: List<SavedTodo> = emptyList(), doneCount: Int = 0): ChatViewModel {
        coEvery { repository.homeSnapshot() } returns homeSnapshot(active, doneCount)
        return startVm().also { it.handleIntent(ChatContract.Intent.Enter(itemId = null)) }
    }

    @Test
    fun `an empty day opens straight into a brain dump`() {
        enterWith()

        assertThat(state.entry).isEqualTo(ChatEntry.FreshStart)
        assertThat(state.mode).isEqualTo(ChatMode.BrainDump)
        assertThat(state.pickLimit).isEqualTo(BD_PICK_LIMIT)
        // 인사 다음이 곧바로 BD 인트로 — 진입 안내 버블이 끼어들지 않는다(중복 방지).
        assertThat(state.history).isEqualTo(greetingHistory())
        assertThat(state.messages).contains(ChatMessage.Ai("bd_intro", BD_INTRO))
        assertThat(state.inputEnabled).isTrue()
    }

    @Test
    fun `a partly planned day greets with the refill prompt and two chips`() {
        enterWith(active = listOf(savedTodo("t1", title = "빨래")))

        assertThat(state.entry).isEqualTo(
            ChatEntry.Refill(remaining = 2, canSplit = true),
        )
        assertThat(state.mode).isEqualTo(ChatMode.None) // 칩 선택 대기
        assertThat(state.pickLimit).isEqualTo(2) // 남은 자리만큼만 고를 수 있다
        assertThat(state.history).isEqualTo(
            greetingHistory() + entryTurns(state.entry),
        )
        assertThat(state.history.last()).isEqualTo(ChatMessage.EntryChips(canSplit = true))
        assertThat(state.inputEnabled).isTrue()
    }

    @Test
    fun `a partly planned day with everything done offers the dump chip only`() {
        enterWith(active = emptyList(), doneCount = 2)

        assertThat(state.entry).isEqualTo(
            ChatEntry.Refill(remaining = 1, canSplit = false),
        )
        assertThat(state.history.last()).isEqualTo(ChatMessage.EntryChips(canSplit = false))
    }

    @Test
    fun `a full day opens the split target picker with the input bar closed`() {
        enterWith(active = listOf(savedTodo("t1", title = "빨래"), savedTodo("t2")), doneCount = 1)

        assertThat(state.entry).isEqualTo(ChatEntry.SplitOnly)
        assertThat(state.mode).isEqualTo(ChatMode.Split)
        assertThat(state.splitTarget).isNull()
        assertThat(state.pickTargets.map { it.id }).containsExactly("t1", "t2").inOrder()
        assertThat(state.history).contains(ChatMessage.Ai(ENTRY_SPLIT_ID, SPLIT_ONLY_PROMPT))
        assertThat(state.messages.last()).isEqualTo(ChatMessage.SplitPick)
        assertThat(state.inputEnabled).isFalse()
    }

    @Test
    fun `a finished day only celebrates and accepts no input`() {
        enterWith(active = emptyList(), doneCount = 3)

        assertThat(state.entry).isEqualTo(ChatEntry.AllDone)
        assertThat(state.mode).isEqualTo(ChatMode.None)
        assertThat(state.history).contains(ChatMessage.Ai(ENTRY_ALL_DONE_ID, ALL_DONE_PROMPT))
        assertThat(state.inputEnabled).isFalse()
    }

    @Test
    fun `a send is ignored while the input bar is closed`() {
        enterWith(active = emptyList(), doneCount = 3) // AllDone
        val before = state

        latest!!.handleIntent(ChatContract.Intent.Send("그래도 적어볼래요"))

        assertThat(state).isEqualTo(before)
        coVerify(exactly = 0) { repository.dump(any()) }
    }

    @Test
    fun `the pick cap follows the day's remaining capacity`() {
        // 오늘 1개가 이미 있으면 이번 쏟아내기에서는 2개까지만 고를 수 있다 (#148).
        val vm = enterWith(active = listOf(savedTodo("t1", title = "빨래")))
        vm.handleIntent(ChatContract.Intent.SelectMode(ChatMode.BrainDump))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))

        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(0)))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(1)))
        assertThat(state.canStartPick).isTrue()

        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(2))) // 3번째 = 상한 초과
        assertThat(state.checkedCardIds).hasSize(2)
        assertThat(state.pickLimitHit).isTrue()
    }

    @Test
    fun `picking the split chip keeps the candidates so the target card renders`() {
        // 2칩에서 [쪼개기]를 골랐을 때 후보를 잃으면 선택 카드가 빈 채로 열린다 — 승계 회귀 방지.
        val vm = enterWith(active = listOf(savedTodo("t1", title = "빨래")))

        vm.handleIntent(ChatContract.Intent.SelectMode(ChatMode.Split))

        assertThat(state.pickTargets.map { it.id }).containsExactly("t1")
        assertThat(state.pickLimit).isEqualTo(2) // 진입 스냅샷 승계
        assertThat(state.messages.last()).isEqualTo(ChatMessage.SplitPick)
        assertThat(state.inputEnabled).isFalse()
    }

    @Test
    fun `confirming a split pick from the entry candidates mounts it without re-saving`() {
        // 정원이 찬 날(SplitOnly) — 카드가 실제로 떠 있는 상태에서 고른다.
        val vm = enterWith(
            active = listOf(savedTodo("t1", title = "빨래"), savedTodo("t2"), savedTodo("t3")),
        )
        coEvery { repository.startDecompose("빨래", null) } returns ChatOutcome.Success(
            DecomposeResult(
                sessionId = "dec-1",
                items = listOf(aiTask("1단계")),
                options = emptyList(),
                firstStep = null,
                assistantText = "쪼갰어요",
            ),
        )

        vm.handleIntent(ChatContract.Intent.ToggleSplitPick("t1"))
        vm.handleIntent(ChatContract.Intent.ConfirmSplitPick)

        coVerify(exactly = 0) { repository.addSplitTarget(any()) } // 이미 Room에 있다
        assertThat(state.splitTargetId).isEqualTo("t1")
        assertThat(state.splitTarget).isEqualTo("빨래")
        assertThat(state.inputEnabled).isTrue() // 대상이 정해지면 다시 열린다
    }

    @Test
    fun `the entry snapshot preserves the feedback sets, name and turn sequence`() {
        coEvery { reportRepository.submit(any(), any(), any(), any()) } returns true
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null)) // FreshStart → BD
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        val targetId = liveResultId
        vm.handleIntent(ChatContract.Intent.ThumbsUp(targetId))
        vm.handleIntent(ChatContract.Intent.ReportMessage(targetId))
        vm.handleIntent(ChatContract.Intent.SubmitReport(typeIndex = 0, detailText = null))
        val seqBefore = state.turnSeq

        // 저장 → 쪼개기 스킵 → 재판정(EntryResolved)이 새 State를 세운다.
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(0)))
        vm.handleIntent(ChatContract.Intent.Commit)
        vm.handleIntent(ChatContract.Intent.DeclineSplit)

        assertThat(state.thumbsUpIds).contains(targetId)
        assertThat(state.reportedIds).contains(targetId)
        assertThat(state.turnSeq).isEqualTo(seqBefore) // 재판정은 AI 턴이 아니다
    }

    @Test
    fun `a Split save re-resolves the next step but a BrainDump save only re-reads the cap`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null)) // 진입 판정 1회
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(0)))

        // BD 저장은 쪼개기 질문으로 이어진다 — 재판정이 그 대화를 갈아엎지 않는다. 다만 오늘 개수가
        // 바뀌었으므로 상한은 다시 읽는다(#215 H4a).
        vm.handleIntent(ChatContract.Intent.Commit)
        coVerify(exactly = 2) { repository.homeSnapshot() }
        assertThat(state.messages.last()).isEqualTo(ChatMessage.SplitPick)
        assertThat(state.history).doesNotContain(ChatMessage.EntryChips(canSplit = true))

        vm.handleIntent(ChatContract.Intent.ToggleSplitPick("saved-0"))
        vm.handleIntent(ChatContract.Intent.ConfirmSplitPick)
        vm.handleIntent(ChatContract.Intent.Commit) // Split 저장 = 한 단계 종료 → 재판정

        coVerify(exactly = 3) { repository.homeSnapshot() }
        assertThat(state.entry).isEqualTo(ChatEntry.FreshStart) // 스텁 스냅샷 기준
    }

    @Test
    fun `an onboarding Split save never re-resolves (it ends on its own CTA)`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))
        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))

        vm.handleIntent(ChatContract.Intent.Commit)

        coVerify(exactly = 0) { repository.homeSnapshot() }
        assertThat(state.messages.last()).isEqualTo(ChatMessage.HomeCta)
    }

    @Test
    fun `a startMode entry keeps the standard shape but adopts today's pick limit`() {
        coEvery { repository.homeSnapshot() } returns
            homeSnapshot(active = listOf(savedTodo("t1", title = "빨래")))
        val vm = startVm()

        vm.handleIntent(
            ChatContract.Intent.Enter(itemId = null, startMode = ChatStartMode.BRAIN_DUMP),
        )

        // 진입 안내 없이 칩 탭과 같은 형상(echo + 모드 전환 라벨 + 인트로)으로 BD가 열린다.
        assertThat(state.entry).isEqualTo(ChatEntry.Standard)
        assertThat(state.mode).isEqualTo(ChatMode.BrainDump)
        assertThat(state.messages).contains(ChatMessage.User(ChatMode.BrainDump.chipLabel()))
        assertThat(state.messages).contains(ChatMessage.ModeSwitch(ChatMode.BrainDump.chipLabel()))
        assertThat(state.history).doesNotContain(ChatMessage.EntryChips(canSplit = true))
        // 그래도 정원은 오늘 기준이다.
        assertThat(state.pickLimit).isEqualTo(2)
    }

    @Test
    fun `a startMode entry yields to the policy once today is full`() {
        // #192 — Revisit CTA(startMode)로 열어도 정원이 찬 날엔 BD가 열리지 않는다: 판정이 이긴다.
        coEvery { repository.homeSnapshot() } returns homeSnapshot(
            active = listOf(savedTodo("t1", title = "빨래"), savedTodo("t2")),
            doneCount = 1,
        )
        val vm = startVm()

        vm.handleIntent(
            ChatContract.Intent.Enter(itemId = null, startMode = ChatStartMode.BRAIN_DUMP),
        )

        assertThat(state.entry).isEqualTo(ChatEntry.SplitOnly)
        // ModeSelected까지 함께 막지 않으면 BD가 방금 세운 Split 모드를 덮어쓴다.
        assertThat(state.mode).isEqualTo(ChatMode.Split)
        assertThat(state.pickLimit).isEqualTo(0)
        assertThat(state.messages).doesNotContain(ChatMessage.Ai("bd_intro", BD_INTRO))
        assertThat(state.messages).doesNotContain(ChatMessage.User(ChatMode.BrainDump.chipLabel()))
        assertThat(state.messages.last()).isEqualTo(ChatMessage.SplitPick)
    }

    @Test
    fun `a startMode entry on a finished day only celebrates`() {
        coEvery { repository.homeSnapshot() } returns homeSnapshot(active = emptyList(), doneCount = 3)
        val vm = startVm()

        vm.handleIntent(
            ChatContract.Intent.Enter(itemId = null, startMode = ChatStartMode.BRAIN_DUMP),
        )

        assertThat(state.entry).isEqualTo(ChatEntry.AllDone)
        assertThat(state.mode).isEqualTo(ChatMode.None)
        assertThat(state.inputEnabled).isFalse()
    }

    @Test
    fun `a context entry skips the policy entirely`() {
        coEvery { repository.getSplitTargetTitle("task-1") } returns "이사 준비"
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1"))

        coVerify(exactly = 0) { repository.homeSnapshot() }
        assertThat(state.entry).isEqualTo(ChatEntry.Standard)
        assertThat(state.splitTargetId).isEqualTo("task-1")
    }

    @Test
    fun `an onboarding entry skips the policy entirely`() {
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        coVerify(exactly = 0) { repository.homeSnapshot() }
        assertThat(state.entry).isEqualTo(ChatEntry.Standard)
        assertThat(state.pickLimit).isEqualTo(BD_PICK_LIMIT)
    }

    // ---- write-first 쪼개기와 오늘 정원 (#192) --------------------------------------------------

    /**
     * 후보 없이 Split 모드에 서 있는 상태(= write-first 입력 단계)로 연다. 오늘이 "완료 2개"면 쪼갤
     * 대상이 없어 후보 카드가 뜨지 않으므로 입력바로 직접 적는 그 경로가 열린다.
     */
    private fun enterWriteFirstSplit(vararg snapshots: HomeSnapshot): ChatViewModel {
        coEvery { repository.homeSnapshot() } returnsMany snapshots.toList()
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.SelectMode(ChatMode.Split))
        return vm
    }

    @Test
    fun `a write-first split target still saves while the day has room`() {
        val vm = enterWriteFirstSplit(homeSnapshot(active = emptyList(), doneCount = 2))
        coEvery { repository.addSplitTarget("이사 준비") } returns "new-1"

        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))

        assertThat(state.splitTargetId).isEqualTo("new-1")
        assertThat(state.splitTarget).isEqualTo("이사 준비")
        coVerify(exactly = 1) { repository.startDecompose("이사 준비", null) }
    }

    @Test
    fun `a rejected write-first target is not decomposed and re-resolves into the picker`() {
        val vm = enterWriteFirstSplit(
            homeSnapshot(active = emptyList(), doneCount = 2), // 진입: 아직 자리가 있다
            // 재판정: 그 사이 정원이 찼다(오늘 3개, 미완료 1개) → 고르는 대화로.
            homeSnapshot(active = listOf(savedTodo("t1", title = "빨래")), doneCount = 2),
        )
        coEvery { repository.addSplitTarget("이사 준비") } returns null

        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))

        // 저장이 없었으니 대상도 AI 호출도 없다.
        coVerify(exactly = 0) { repository.startDecompose(any(), any()) }
        assertThat(state.splitTargetId).isNull()
        assertThat(state.splitTarget).isNull()
        // 적은 말은 남기고 저장하지 않았다는 사실만 알린다.
        assertThat(state.history).contains(ChatMessage.User("이사 준비"))
        assertThat(state.history).contains(
            ChatMessage.Ai(CAP_REJECT_ID, SPLIT_TARGET_REJECTED_NOTICE),
        )
        // 그리고 같은 판정 함수가 오늘 정한 일 중에서 고르는 단계를 연다.
        assertThat(state.entry).isEqualTo(ChatEntry.SplitOnly)
        assertThat(state.pickTargets.map { it.id }).containsExactly("t1")
        assertThat(state.messages.last()).isEqualTo(ChatMessage.SplitPick)
        assertThat(state.inputEnabled).isFalse()
    }

    // ---- 오늘 정원 누수 차단 (#215 H4) -----------------------------------------------------------

    @Test
    fun `a brain dump save shrinks the cap so the next dump cannot overfill the day`() {
        // 빈 날에 열어(상한 3) 3개를 저장하면 오늘은 찬다. 이어지는 dump가 **진입 시점** 상한을
        // 그대로 물려받으면 같은 세션에서 3개를 더 담을 수 있다 — 정작 홈 [+]는 "정원이 찼다"며
        // 숨어 있는 상태다.
        coEvery { repository.homeSnapshot() } returnsMany listOf(
            homeSnapshot(),
            homeSnapshot(
                active = listOf(savedTodo("saved-0"), savedTodo("saved-1"), savedTodo("saved-2")),
            ),
        )
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        assertThat(state.pickLimit).isEqualTo(BD_PICK_LIMIT)
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(0)))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(1)))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(2)))

        vm.handleIntent(ChatContract.Intent.Commit)

        assertThat(state.pickLimit).isEqualTo(0)

        vm.handleIntent(ChatContract.Intent.Send("또 생각난 일"))

        // 새 세그먼트도 줄어든 상한을 물려받는다 — 아무것도 체크되지 않고 저장 CTA는 죽어 있다.
        assertThat(state.pickLimit).isEqualTo(0)
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(0)))
        assertThat(state.checkedCardIds).isEmpty()
        assertThat(state.pickLimitHit).isTrue()
        assertThat(state.canStartPick).isFalse()
    }

    @Test
    fun `a second commit tap while the write is in flight does not save twice`() {
        // State.committed는 write가 **반환된 뒤에야** 서고 저장 CTA엔 디바운스가 없다 — 상태만으로는
        // 더블탭을 막을 수 없어 같은 항목이 두 벌 쓰이고 생성 계측도 두 배로 나가던 자리.
        val gate = CompletableDeferred<Unit>()
        coEvery { repository.commit(any(), any(), any()) } coAnswers {
            gate.await()
            firstArg<List<CommittedTask>>().mapIndexed { index, item ->
                SavedTodo(id = "saved-$index", title = item.title, estimatedMinutes = item.estimatedMinutes)
            }
        }
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(0)))

        vm.handleIntent(ChatContract.Intent.Commit)
        vm.handleIntent(ChatContract.Intent.Commit)
        gate.complete(Unit)

        coVerify(exactly = 1) { repository.commit(any(), any(), any()) }
        assertThat(events("task_created")).hasSize(1)
        assertThat(state.committed).isTrue()
    }

    @Test
    fun `a second send while the split target write is in flight creates only one task`() {
        val gate = CompletableDeferred<String?>()
        val vm = enterWriteFirstSplit(homeSnapshot(active = emptyList(), doneCount = 2))
        coEvery { repository.addSplitTarget("이사 준비") } coAnswers { gate.await() }

        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))
        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))
        gate.complete("new-1")

        coVerify(exactly = 1) { repository.addSplitTarget(any()) }
        assertThat(events("task_created")).hasSize(1)
        assertThat(state.splitTargetId).isEqualTo("new-1")
    }

    @Test
    fun `a restored session re-resolves the entry policy instead of reopening with a full cap`() {
        // 프로세스 데스 복원에선 ChatSheet의 rememberSaveable 가드도 함께 복원돼 Enter가 다시 오지
        // 않는다 — 첫 세션이 SavedStateHandle에 **실제로 쓴** 값을 되먹여 그 상황을 만든다(키·직렬화
        // 포맷을 테스트가 따로 적지 않는다).
        val bundle = mutableMapOf<String, Any?>()
        every { savedStateHandle.set(any(), any<Any>()) } answers {
            bundle[firstArg<String>()] = secondArg<Any?>()
        }
        startVm().handleIntent(ChatContract.Intent.Enter(itemId = null))
        every { savedStateHandle.get<Any>(any()) } answers { bundle[firstArg<String>()] }
        // 그 사이 오늘이 꽉 찼다.
        coEvery { repository.homeSnapshot() } returns homeSnapshot(
            active = listOf(savedTodo("t1", title = "빨래"), savedTodo("t2")),
            doneCount = 1,
        )

        startVm() // Enter 없이 init만으로 재생성

        assertThat(state.entry).isEqualTo(ChatEntry.SplitOnly)
        assertThat(state.pickLimit).isEqualTo(0)
        assertThat(state.inputEnabled).isFalse()
        assertThat(state.pickTargets.map { it.id }).containsExactly("t1", "t2").inOrder()
        assertThat(state.messages.last()).isEqualTo(ChatMessage.SplitPick)
    }

    @Test
    fun `a restored session does not repeat the entry guidance it already ends with`() {
        // 복원된 history는 kill 전에 영속된 안내 버블로 끝나는데, 재판정이 같은 턴을 한 번 더 붙이면
        // 사용자에게 같은 말이 두 번 보인다(에뮬레이터 실측으로 발견).
        val full = homeSnapshot(active = listOf(savedTodo("t1"), savedTodo("t2")), doneCount = 1)
        coEvery { repository.homeSnapshot() } returns full
        val bundle = mutableMapOf<String, Any?>()
        every { savedStateHandle.set(any(), any<Any>()) } answers {
            bundle[firstArg<String>()] = secondArg<Any?>()
        }
        startVm().handleIntent(ChatContract.Intent.Enter(itemId = null))
        // 첫 세션이 이미 SplitOnly라 안내가 history에 실려 저장된다.
        assertThat(state.history.count { it == ChatMessage.Ai(ENTRY_SPLIT_ID, SPLIT_ONLY_PROMPT) })
            .isEqualTo(1)
        every { savedStateHandle.get<Any>(any()) } answers { bundle[firstArg<String>()] }

        startVm() // Enter 없이 init만으로 재생성

        assertThat(state.entry).isEqualTo(ChatEntry.SplitOnly)
        assertThat(state.history.count { it == ChatMessage.Ai(ENTRY_SPLIT_ID, SPLIT_ONLY_PROMPT) })
            .isEqualTo(1)
    }

    @Test
    fun `a restored brain dump does not repeat the intro already frozen into the scrollback`() {
        // BD 인트로는 entryTurns가 아니라 activeSegment가 그린다 — 진입 재판정이 introShown을
        // 기본값으로 되돌리면 복원된 스크롤백의 얼린 인트로와 겹쳐 두 번 보인다(에뮬 실측).
        val bundle = mutableMapOf<String, Any?>()
        every { savedStateHandle.set(any(), any<Any>()) } answers {
            bundle[firstArg<String>()] = secondArg<Any?>()
        }
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        // 한 턴을 완결하고 다시 보내면 직전 교환이 얼려진다 — 그때 인트로가 history로 넘어간다
        // (첫 턴엔 아직 live 세그먼트에 있어 복원 대상이 아니다).
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(0)))
        vm.handleIntent(ChatContract.Intent.Commit)
        vm.handleIntent(ChatContract.Intent.Send("또 생각난 일"))
        assertThat(state.history.count { it is ChatMessage.Ai && it.id == BD_INTRO_ID }).isEqualTo(1)
        every { savedStateHandle.get<Any>(any()) } answers { bundle[firstArg<String>()] }

        startVm() // Enter 없이 init만으로 재생성

        assertThat(state.messages.count { it is ChatMessage.Ai && it.id == BD_INTRO_ID }).isEqualTo(1)
    }

    // ---- 계측 (#191) ---------------------------------------------------------------------------

    @Test
    fun `every exposed candidate leaves a row, tied to one impression`() {
        // 고르지 **않은** 후보가 남기는 유일한 흔적이다 — 여기서 빠지면 대조군을 사후에 만들 수 없다.
        coEvery { repository.homeSnapshot() } returns homeSnapshot(
            active = listOf(savedTodo("t1"), savedTodo("t2", estimatedMinutes = 30), savedTodo("t3")),
        )
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))

        val exposure = events("split_candidates_shown").single()
        assertThat(exposure["candidate_count"]).isEqualTo(3)
        assertThat(exposure["trigger"]).isEqualTo("entry_policy")

        val rows = events("split_candidate_impression")
        assertThat(rows.map { it["task_id"] }).containsExactly("t1", "t2", "t3").inOrder()
        assertThat(rows.map { it["impression_id"] }.distinct()).containsExactly(exposure["impression_id"])
        assertThat(rows[1]["size_at_creation"]).isEqualTo(30)
    }

    @Test
    fun `candidates shown after a save are marked apart from the entry policy's`() {
        // 방금 만든 것들과 오늘 남은 것들은 다른 모집단이라 한 값으로 뭉치면 안 된다.
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(0)))

        vm.handleIntent(ChatContract.Intent.Commit)

        assertThat(events("split_candidates_shown").single()["trigger"]).isEqualTo("after_save")
    }

    @Test
    fun `a split save records the parent, its new subtasks, and closes the span`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(0)))
        vm.handleIntent(ChatContract.Intent.Commit)
        vm.handleIntent(ChatContract.Intent.ToggleSplitPick("saved-0"))
        vm.handleIntent(ChatContract.Intent.ConfirmSplitPick)

        assertThat(events("split_started").single()["trigger"]).isEqualTo("candidate")

        vm.handleIntent(ChatContract.Intent.Commit)

        val saved = events("task_split_saved").single()
        assertThat(saved["task_id"]).isEqualTo("saved-0")
        assertThat(saved["subtask_count"]).isEqualTo(2)
        assertThat(saved["regenerated"]).isEqualTo(false)

        // 하위 항목도 각자 생성 사실을 남긴다 — 부모 아래라는 것은 parent_id가 말한다.
        val subtasks = events("task_created").filter { it["source"] == "ai_split" }
        assertThat(subtasks).hasSize(2)
        assertThat(subtasks.map { it["parent_id"] }.distinct()).containsExactly("saved-0")

        // 저장이 구간을 닫았으므로 이후의 닫힘은 이탈이 아니다.
        vm.handleIntent(ChatContract.Intent.SheetClosed)
        assertThat(events("split_abandoned")).isEmpty()
    }

    @Test
    fun `closing mid-question records the abandonment with how far it got`() {
        coEvery { repository.getSplitTargetTitle("task-1") } returns "이사 준비"
        // 질문 턴: items 없이 선택지만 온다 — 사용자는 아직 단계를 보지 못했다.
        coEvery { repository.startDecompose(any(), any()) } returns ChatOutcome.Success(
            DecomposeResult(
                sessionId = "dec-1",
                items = null,
                options = listOf("이번 주 안에"),
                firstStep = null,
                assistantText = "언제까지 끝내야 하나요?",
            ),
        )
        coEvery { repository.continueDecompose(any(), any()) } returns ChatOutcome.Success(
            DecomposeResult(
                sessionId = "dec-1",
                items = null,
                options = emptyList(),
                firstStep = null,
                assistantText = "어디서 하실 건가요?",
            ),
        )
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1"))

        assertThat(events("split_started").single()["trigger"]).isEqualTo("edit_sheet")

        vm.handleIntent(ChatContract.Intent.Send("이번 주 안에"))

        val answer = events("split_question_answered").single()
        assertThat(answer["question_index"]).isEqualTo(1)
        // 서버가 준 선택지를 그대로 보냈다 = 칩 탭.
        assertThat(answer["input_type"]).isEqualTo("option")

        vm.handleIntent(ChatContract.Intent.SheetClosed)

        val abandoned = events("split_abandoned").single()
        assertThat(abandoned["task_id"]).isEqualTo("task-1")
        // 답한 번호가 아니라 **떠날 때 화면에 있던 질문** — 답이 온 뒤 AI가 한 번 더 물었고, 거기서 멈췄다.
        assertThat(abandoned["last_question_index"]).isEqualTo(2)
        assertThat(abandoned["stage"]).isEqualTo("question")

        // 그 번호에 답변 행이 없다는 사실이 곧 이탈 지점이다(조인의 쓸모).
        val answered = events("split_question_answered").map { it["question_index"] }
        assertThat(events("split_question_shown").map { it["question_index"] })
            .containsExactly(1, 2).inOrder()
        assertThat(answered).doesNotContain(abandoned["last_question_index"])
    }

    @Test
    fun `a freeform answer is told apart from a tapped option`() {
        coEvery { repository.getSplitTargetTitle("task-1") } returns "이사 준비"
        coEvery { repository.startDecompose(any(), any()) } returns ChatOutcome.Success(
            DecomposeResult(
                sessionId = "dec-1",
                items = null,
                options = listOf("이번 주 안에"),
                firstStep = null,
                assistantText = "언제까지 끝내야 하나요?",
            ),
        )
        coEvery { repository.continueDecompose(any(), any()) } returns ChatOutcome.Success(
            DecomposeResult("dec-1", null, emptyList(), null, "그 다음은요?"),
        )
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1"))

        vm.handleIntent(ChatContract.Intent.Send("모레까지요"))

        assertThat(events("split_question_answered").single()["input_type"]).isEqualTo("freeform")
    }

    @Test
    fun `an unfinished split is not reported as abandoned on a configuration change`() {
        // 설정 변경엔 SheetClosed 자체가 오지 않는다(ChatSheet가 거른다) — VM 쪽에서 이탈을 자체
        // 판단하지 않는다는 사실을 고정한다: 신호 없이는 아무것도 기록되지 않는다.
        coEvery { repository.getSplitTargetTitle("task-1") } returns "이사 준비"
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1"))

        assertThat(events("split_abandoned")).isEmpty()
    }

    @Test
    fun `the onboarding funnel separates entering from finishing`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        // 완료 플래그는 "한 번 열었다"는 뜻이라(#152) 완주는 홈 CTA에서만 나온다.
        assertThat(events("onboarding_chat_entered")).hasSize(1)
        assertThat(events("onboarding_completed")).isEmpty()

        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))
        vm.handleIntent(ChatContract.Intent.Commit)
        vm.handleIntent(ChatContract.Intent.GoHome)

        // 온보딩이 실제로 만든 할 일: 적은 한 가지(write-first) 1 + 쪼갠 단계 2.
        assertThat(events("onboarding_completed").single()["saved_count"]).isEqualTo(3)
        // 브레인덤프는 온보딩 퍼널에서 은퇴했다 — 이 단계의 지표는 write-first 생성이다.
        assertThat(events("brain_dump_submitted")).isEmpty()
        assertThat(events("task_created").first()["onboarding"]).isEqualTo(true)
    }

    @Test
    fun `a dump reports what the user typed only as a length`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))

        vm.handleIntent(ChatContract.Intent.Send("빨래하고 설거지하고 청소해야 해"))
        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(0)))
        vm.handleIntent(ChatContract.Intent.Commit)

        val submitted = events("brain_dump_submitted").single()
        assertThat(submitted["input_length"]).isEqualTo("빨래하고 설거지하고 청소해야 해".length)
        assertThat(events("brain_dump_result").single()["extracted_count"]).isEqualTo(4)

        // 이 앱이 다루는 것은 사용자의 머릿속 내용이다 — 어떤 파라미터에도 그 문장이나 할 일 제목이
        // 실려서는 안 된다.
        val strings = logged.flatMap { (_, params) -> params.values.filterIsInstance<String>() }
        assertThat(strings.none { it.contains("빨래") || it.contains("설거지") }).isTrue()
    }

    @Test
    fun `an AI failure is bucketed, not carried as a message`() {
        coEvery { repository.dump(any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable)
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))

        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))

        val failure = events("chat_ai_failed").single()
        assertThat(failure["mode"]).isEqualTo("brain_dump")
        assertThat(failure["status"]).isEqualTo("server_error")
        assertThat(failure["http_code"]).isEqualTo(503L)
        assertThat(events("brain_dump_result")).isEmpty()
    }

    // ---- TTI 계측 -------------------------------------------------------------------------------

    @Test
    fun `a successful AI turn opens and closes exactly one trace`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))

        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))

        verify(exactly = 1) { tti.start("chat:brain_dump") }
        verify(exactly = 1) { tti.end("chat:brain_dump", TtiOutcome.SUCCESS) }
    }

    @Test
    fun `a failed AI turn closes the trace as a failure`() {
        coEvery { repository.dump(any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable)
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))

        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))

        verify(exactly = 1) { tti.start("chat:brain_dump") }
        verify(exactly = 1) { tti.end("chat:brain_dump", TtiOutcome.FAILURE) }
    }

    @Test
    fun `a first decompose is traced as a split start and the open resets the tracker`() {
        coEvery { repository.getSplitTargetTitle("task-1") } returns "이사 준비"
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1"))

        // 오버레이 VM은 시트 close를 넘어 산다 — 매 오픈 리셋이 직전 오픈의 미완 추적을 회수한다.
        verify(exactly = 1) { tti.cancelAll() }
        verify(exactly = 1) { tti.start("chat:split_start") }
        verify(exactly = 1) { tti.end("chat:split_start", TtiOutcome.SUCCESS) }
    }

    @Test
    fun `a write-first split opens the start trace`() {
        coEvery { repository.addSplitTarget("이사 준비") } returns "t-new"
        val vm = enterWith()
        vm.handleIntent(ChatContract.Intent.SelectMode(ChatMode.Split))

        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))

        verify(exactly = 1) { tti.start("chat:split_start") }
        verify(exactly = 1) { tti.end("chat:split_start", TtiOutcome.SUCCESS) }
        verify(exactly = 0) { tti.start("chat:split_continue") }
    }

    @Test
    fun `continuing an existing session is traced apart from the first decompose`() {
        coEvery { repository.getSplitTargetTitle("task-1") } returns "이사 준비"
        coEvery { repository.continueDecompose(any(), any()) } returns ChatOutcome.Success(
            DecomposeResult(
                sessionId = "dec-1",
                items = listOf(aiTask("1단계"), aiTask("2단계")),
                options = emptyList(),
                firstStep = null,
                assistantText = "쪼갰어요",
            ),
        )
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1")) // 첫 분해로 세션이 선다

        vm.handleIntent(ChatContract.Intent.Send("오늘까지요"))

        verify(exactly = 1) { tti.start("chat:split_continue") }
        verify(exactly = 1) { tti.end("chat:split_continue", TtiOutcome.SUCCESS) }
        verify(exactly = 1) { tti.start("chat:split_start") } // 첫 분해 몫 그대로
    }

    /** 세션이 없으면 이어가기가 `startDecompose`로 폴백한다 — trace 이름도 그 값과 **함께** 움직인다. */
    @Test
    fun `a session-less continue is traced as a start`() {
        coEvery { repository.getSplitTargetTitle("task-1") } returns "이사 준비"
        // 첫 분해가 실패하면 세션 id가 서지 않는다(대상·모드는 유지되어 이어서 보낼 수 있다).
        coEvery { repository.startDecompose(any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable)
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1"))

        vm.handleIntent(ChatContract.Intent.Send("오늘까지요"))

        coVerify(exactly = 0) { repository.continueDecompose(any(), any()) }
        verify(exactly = 0) { tti.start("chat:split_continue") }
        verify(exactly = 2) { tti.start("chat:split_start") } // 첫 분해 + 폴백한 이어가기
    }

    // ---- 되묻기 계측 ----------------------------------------------------------------------------

    /** 질문 턴: 단계 없이 선택지만 온다. */
    private fun questionTurn(options: List<String> = emptyList()) = ChatOutcome.Success(
        DecomposeResult(
            sessionId = "dec-1",
            items = null,
            options = options,
            firstStep = null,
            assistantText = "언제까지 끝내야 하나요?",
        ),
    )

    @Test
    fun `a question and its answer land on the same index`() {
        // 두 이벤트가 (task_id, question_index)로 조인된다 — 축이 어긋나면 "몇 번째 질문에서 멈췄나"를
        // 아무도 복원할 수 없다.
        coEvery { repository.getSplitTargetTitle("task-1") } returns "이사 준비"
        coEvery { repository.startDecompose(any(), any()) } returns
            questionTurn(options = listOf("이번 주 안에", "다음 주", "아직 몰라"))
        coEvery { repository.continueDecompose(any(), any()) } returns questionTurn()
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1"))

        val first = events("split_question_shown").single()
        assertThat(first["question_index"]).isEqualTo(1)
        assertThat(first["task_id"]).isEqualTo("task-1")
        // 선택지 개수만 남는다 — 문구는 담지 않는다.
        assertThat(first["option_count"]).isEqualTo(3)
        // 재시도(503/타임아웃)는 repository 안에서 끝나므로 응답 하나 = 행 하나다.
        coVerify(exactly = 1) { repository.startDecompose(any(), any()) }

        vm.handleIntent(ChatContract.Intent.Send("이번 주 안에"))

        assertThat(events("split_question_answered").single()["question_index"]).isEqualTo(1)
        // 답이 다음 질문을 불렀다 = 새 번호.
        assertThat(events("split_question_shown").map { it["question_index"] })
            .containsExactly(1, 2).inOrder()
    }

    @Test
    fun `a question with no options is recorded as zero, not as missing`() {
        coEvery { repository.getSplitTargetTitle("task-1") } returns "이사 준비"
        coEvery { repository.startDecompose(any(), any()) } returns questionTurn()
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1"))

        assertThat(events("split_question_shown").single()["option_count"]).isEqualTo(0)
    }

    @Test
    fun `regenerating asks again under a fresh number, never a duplicate`() {
        coEvery { repository.getSplitTargetTitle("task-1") } returns "이사 준비"
        coEvery { repository.startDecompose(any(), any()) } returns questionTurn()
        coEvery { repository.continueDecompose(any(), any()) } returns questionTurn()
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1"))

        vm.handleIntent(ChatContract.Intent.Regenerate)

        val indices = events("split_question_shown").map { it["question_index"] }
        assertThat(indices).containsExactly(1, 2).inOrder()
        assertThat(indices).containsNoDuplicates()
    }

    @Test
    fun `steps arriving close the questioning instead of adding to it`() {
        coEvery { repository.getSplitTargetTitle("task-1") } returns "이사 준비"
        coEvery { repository.startDecompose(any(), any()) } returns questionTurn()
        // 두 번째 턴에서 단계가 나온다 = 구체화 완료.
        coEvery { repository.continueDecompose(any(), any()) } returns ChatOutcome.Success(
            DecomposeResult("dec-1", listOf(aiTask("1단계"), aiTask("2단계")), emptyList(), null, "쪼갰어요"),
        )
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1"))

        vm.handleIntent(ChatContract.Intent.Send("이번 주 안에"))

        val result = events("split_result_shown").single()
        assertThat(result["task_id"]).isEqualTo("task-1")
        assertThat(result["step_count"]).isEqualTo(2)
        // 단계에 닿기까지 AI가 되물은 횟수 — G의 축이다.
        assertThat(result["question_count"]).isEqualTo(1)
        // 결과는 질문이 아니다.
        assertThat(events("split_question_shown")).hasSize(1)
    }

    @Test
    fun `a turn the user never saw is not recorded as shown`() {
        // 이름이 "보였다"이므로 stale 가드에 걸린 턴은 찍히지 않는다 — brain_dump_result(전송 사실)와
        // 다르게 다뤄지는 지점.
        val held = CompletableDeferred<ChatOutcome<DecomposeResult>>()
        coEvery { repository.getSplitTargetTitle("task-1") } returns "이사 준비"
        coEvery { repository.startDecompose(any(), any()) } coAnswers { held.await() }
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1"))

        // 응답을 기다리는 동안 사용자가 다른 모드로 갈아탄다 → reveal 가드가 결과를 떨군다.
        vm.handleIntent(ChatContract.Intent.SelectMode(ChatMode.BrainDump))
        held.complete(questionTurn(options = listOf("이번 주 안에")))

        assertThat(events("split_question_shown")).isEmpty()
        assertThat(events("split_result_shown")).isEmpty()
    }
}
