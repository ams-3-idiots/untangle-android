package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.tti.TtiOutcome
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.core.common.ui.UiText
import com.untangle.core.navigation.ChatStartMode
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.domain.model.ChangeType
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.ChatRecord
import com.untangle.feature.chat.domain.model.ChatRecordMessage
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.CommittedTask
import com.untangle.feature.chat.domain.model.DecomposeResult
import com.untangle.feature.chat.domain.model.DumpResult
import com.untangle.feature.chat.domain.model.HomeSnapshot
import com.untangle.feature.chat.domain.model.Importance
import com.untangle.feature.chat.domain.model.ReportType
import com.untangle.feature.chat.domain.model.SavedTodo
import com.untangle.feature.chat.domain.model.SessionSubtask
import com.untangle.feature.chat.domain.model.SessionTask
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.TurnOutcome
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
 * The mocked suspend calls never park, so `Dispatchers.setMain(UnconfinedTestDispatcher())` runs
 * every `viewModelScope.launch` to completion — each intent's resulting state is assertable
 * immediately.
 */
class ChatViewModelTest {

    private val repository: ChatRepository = mockk()
    private val reportRepository: ReportRepository = mockk(relaxed = true)
    private val analyticsHelper: AnalyticsHelper = mockk(relaxed = true)
    private val tti: TtiTracker = mockk(relaxed = true)

    private val logged = mutableListOf<Pair<String, Map<String, Any?>>>()

    private fun events(name: String): List<Map<String, Any?>> =
        logged.filter { it.first == name }.map { it.second }

    // SavedStateHandle is Android-backed (Bundle) — a JVM test can only mock it.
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
        coEvery { repository.homeSnapshot() } returns homeSnapshot()
        coEvery { repository.dump(any()) } returns ChatOutcome.Success(
            DumpResult(
                sessionId = "ai-1",
                tasks = listOf(aiTask("빨래"), aiTask("설거지"), aiTask("청소"), aiTask("장보기")),
                assistantText = "정리했어요",
            ),
        )
        coEvery { repository.commit(any(), any(), any()) } answers {
            firstArg<List<CommittedTask>>().mapIndexed { index, item ->
                SavedTodo(id = "saved-$index", title = item.title, estimatedMinutes = item.estimatedMinutes)
            }
        }
        coEvery { repository.setOnboardingChatDone() } just Runs
        coEvery { repository.loadConversation() } returns null
        coEvery { repository.saveConversation(any()) } just Runs
        coEvery { repository.startNewConversation() } just Runs
        coEvery { repository.expireSession() } just Runs
        coEvery { repository.createSession() } returns ChatOutcome.Success("sess-1")
        coEvery { repository.sessionTasks() } returns emptyList()
        coEvery { repository.applyTurn(any(), any(), any()) } returns emptyList()
        coEvery { repository.markDone(any()) } just Runs
        coEvery { repository.setEstimateAndReminder(any(), any(), any()) } just Runs
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Chat("네, 알겠어요", emptyList()))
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

    @Test
    fun `onboarding enter seeds the greeting-only history and burns the force flag once`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        coVerify(exactly = 1) { repository.setOnboardingChatDone() }
        assertThat(state.onboarding).isTrue()
        assertThat(state.mode).isEqualTo(ChatMode.Split)
        assertThat(state.splitTarget).isNull()
        assertThat(state.pickTargets).isEmpty()
        assertThat(state.inputEnabled).isTrue()
        assertThat(state.committed).isFalse()
        assertThat(state.history).isEqualTo(onboardingGreetingHistory())
        assertThat(state.history).doesNotContain(ChatMessage.ModeChips)
        assertThat(state.messages).contains(ChatMessage.Ai(ONB_ASK_ID, ONB_ASK_TEXT))
        assertThat(state.messages).doesNotContain(ChatMessage.Ai(BD_INTRO_ID, BD_INTRO))
    }

    @Test
    fun `onboarding enter seeds without waiting on any suspend read`() {
        // 유일한 suspend 호출을 영원히 매달아 둔다 — 진입 시드가 그것을 기다렸다면 빈 화면이 된다.
        coEvery { repository.setOnboardingChatDone() } coAnswers { awaitCancellation() }

        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        assertThat(state.mode).isEqualTo(ChatMode.Split)
        assertThat(state.history).isEqualTo(onboardingGreetingHistory())
        coVerify(exactly = 0) { repository.homeSnapshot() }
    }

    @Test
    fun `onboarding enter survives a failing flag write and keeps the conversation usable`() {
        coEvery { repository.setOnboardingChatDone() } throws IllegalStateException("prefs down")

        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        assertThat(state.onboarding).isTrue()
        assertThat(state.mode).isEqualTo(ChatMode.Split)
        assertThat(state.history).isEqualTo(onboardingGreetingHistory())

        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))
        assertThat(state.splitTargetId).isEqualTo("onb-target")
        assertThat(state.resultVisible).isTrue()
        assertThat(state.visibleCards).isNotEmpty()
    }

    @Test
    fun `an onboarding entry is not overwritten by a restored session's entry policy`() = runTest {
        // 직전 세션이 **일반** 챗이었다면 복원된 SavedStateHandle의 온보딩 플래그가 false라, init의
        // 재판정이 도는 중에 온보딩 진입이 들어온다 — 늦게 도착한 판정이 시드를 덮으면 안 된다.
        every { savedStateHandle.get<Boolean>("chat.onboarding") } returns false
        val snapshot = CompletableDeferred<HomeSnapshot>()
        coEvery { repository.homeSnapshot() } coAnswers { snapshot.await() }

        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))
        snapshot.complete(homeSnapshot(active = listOf(savedTodo("t1", title = "빨래"))))

        assertThat(state.onboarding).isTrue()
        assertThat(state.mode).isEqualTo(ChatMode.Split)
        assertThat(state.entry).isEqualTo(ChatEntry.Standard)
        assertThat(state.history).isEqualTo(onboardingGreetingHistory())
        assertThat(state.messages).contains(ChatMessage.Ai(ONB_ASK_ID, ONB_ASK_TEXT))
        assertThat(state.messages).doesNotContain(ChatMessage.EntryChips(canSplit = true))
    }

    @Test
    fun `the first onboarding message becomes a top-level task and starts the decompose`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))

        coVerify(exactly = 1) { repository.addSplitTarget("이사 준비") }
        coVerify(exactly = 1) { repository.startDecompose("이사 준비", null) }
        assertThat(state.splitTarget).isEqualTo("이사 준비")
        assertThat(state.splitTargetId).isEqualTo("onb-target")
        coVerify(exactly = 0) { repository.dump(any()) }
        assertThat(events("brain_dump_submitted")).isEmpty()
        assertThat(events("task_created").single()["source"]).isEqualTo("split_target")
        assertThat(events("split_started").single()["trigger"]).isEqualTo("write_first")
    }

    @Test
    fun `BD commit passes only the checked cards and stores the returned saved tasks`() = runTest {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.keepOnly(0, 2)
        vm.handleIntent(ChatContract.Intent.Commit)

        val committedTitles = mutableListOf<List<CommittedTask>>()
        coVerify(exactly = 1) { repository.commit(capture(committedTitles), null, "정리할 것") }
        assertThat(committedTitles.single().map { it.title }).containsExactly("빨래", "청소").inOrder()
        assertThat(state.committed).isTrue()
        assertThat(state.savedTasks.map { it.id }).containsExactly("saved-0", "saved-1").inOrder()
        assertThat(state.savedTasks.map { it.title }).containsExactly("빨래", "청소").inOrder()
        coVerify(exactly = 0) { repository.setOnboardingChatDone() }
        assertThat(state.messages).contains(ChatMessage.Ai("bd_split_q", SPLIT_PICK_PROMPT))
        assertThat(state.messages.last()).isEqualTo(ChatMessage.SplitPick)
    }

    @Test
    fun `onboarding write-first commit writes no onboarding prefs of its own`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))
        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))
        vm.handleIntent(ChatContract.Intent.Commit)

        coVerify(exactly = 1) { repository.setOnboardingChatDone() }
        coVerify(exactly = 1) { repository.commit(any(), "onb-target", any()) }
        assertThat(state.onboarding).isTrue()
    }

    /** 카드 0개로 끝난 dump 턴 — 입력바가 열린 채라 같은 자리에서 재전송할 수 있다. */
    private fun stubClarifyDump(text: String) {
        coEvery { repository.dump(any()) } returns ChatOutcome.Success(
            DumpResult(sessionId = "ai-1", tasks = emptyList(), assistantText = text),
        )
    }

    /**
     * 칩이 **실제로 떠 있는** 진입 상태([ChatEntry.Ongoing])에서 모드 칩을 탭한다. 빈 날
     * ([ChatEntry.FreshStart])은 칩 없이 곧바로 BD로 들어가, 그 위에 또 모드를 고르면 인트로가 두 번
     * 쌓인다 — 제품에 없는 경로다.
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

        assertThat(state.history).contains(ChatMessage.User("짧게"))
        val frozenResult = state.history.filterIsInstance<ChatMessage.Ai>().single { it.text == clarify }
        assertThat(frozenResult.id).startsWith("$BD_RESULT_BASE#")
        assertThat(state.userText).isEqualTo("자세히 다시 적을게요")
        assertThat(state.introShown).isTrue()
        assertThat(activeSegment(state)).contains(ChatMessage.User("자세히 다시 적을게요"))
        coVerify(exactly = 2) { repository.dump(any()) }
    }

    @Test
    fun `mid-flow re-send does not repeat the mode intro or the chip-entry preamble`() {
        stubClarifyDump("조금만 더 구체적으로 적어주세요.")
        val vm = enterThenPickMode(ChatMode.BrainDump)
        vm.handleIntent(ChatContract.Intent.Send("짧게"))

        vm.handleIntent(ChatContract.Intent.Send("자세히 다시 적을게요"))

        val intro = ChatMessage.Ai("bd_intro", BD_INTRO)
        assertThat(activeSegment(state)).doesNotContain(intro)
        assertThat(state.messages.count { it == intro }).isEqualTo(1)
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

        assertThat(state.history).isEqualTo(historyBefore)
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
        vm.keepOnly(0)
        vm.handleIntent(ChatContract.Intent.Commit)

        vm.handleIntent(ChatContract.Intent.Send("새로 생각난 일"))

        assertThat(state.committed).isFalse()
        assertThat(state.introShown).isFalse()
        assertThat(state.userText).isEqualTo("새로 생각난 일")
        assertThat(activeSegment(state)).contains(ChatMessage.Ai("bd_intro", BD_INTRO))
    }

    private val liveResultId: String
        get() = state.messages.filterIsInstance<ChatMessage.Feedback>().single().id

    /** 카드 id는 턴 스코프(`"bd0#3"` — [cardId])라 하드코딩할 수 없다 — 매번 상태에서 읽는다. */
    private fun cardIdAt(index: Int): String = state.visibleCards[index].id

    /** 결과 카드는 **전부 체크된 채** 도착하므로 픽은 빼는 방향이다 — [indices]만 남긴다. */
    private fun ChatViewModel.keepOnly(vararg indices: Int) {
        val keep = indices.toSet()
        state.visibleCards.indices
            .filterNot { it in keep }
            .forEach { handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(it))) }
    }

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
        assertThat(state.thumbsUpIds).doesNotContain(secondId)
        assertThat(state.thumbsUpIds).contains(firstId)
        assertThat(state.messages).contains(ChatMessage.Ai(secondId, BD_RESULT_PROMPT))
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
        assertThat(ids).hasSize(2)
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
        assertThat(sessionText.captured).contains("[신고 대상] AI: $BD_RESULT_PROMPT")
        assertThat(state.reportTargetId).isNull()
    }

    /**
     * 신고의 correlation id는 **서버 AI 세션 id**여야 한다 — 클라이언트가 만든 uuid를 보내면 서버가
     * `404 ai session not found`로 모든 신고를 거절한다.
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

        coVerify(exactly = 1) { reportRepository.submit("ai-1", any(), any(), any()) }
        assertThat(state.reportedIds).contains(targetId)
    }

    /**
     * 세부 입력이 없으면 VM은 **빈 content**를 넘기고 폴백은 repository가 wire 코드로 채운다 —
     * 한국어 사유 라벨을 여기서 실으면 payload가 기기 언어를 따라 흔들린다.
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

        vm.handleIntent(ChatContract.Intent.Send("오늘까지요"))

        assertThat(cardIdAt(0)).isNotEqualTo(firstCardId)
        assertThat(state.cardDrafts).isEmpty()
        assertThat(state.effectiveTitle(state.visibleCards[0])).isEqualTo("1단계")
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
        vm.keepOnly(0)
        assertThat(state.cardDrafts.keys).containsExactly(id0)

        vm.handleIntent(ChatContract.Intent.Commit)

        val captured = mutableListOf<List<CommittedTask>>()
        coVerify(exactly = 1) { repository.commit(capture(captured), null, "정리할 것") }
        val committedItem = captured.single().single()
        assertThat(committedItem.title).isEqualTo("내가 고친 제목")
        assertThat(committedItem.memo).isEqualTo("내 메모")
        assertThat(committedItem.importance).isEqualTo(Importance.HIGH)
        assertThat(committedItem.estimatedMinutes).isEqualTo(45)
    }

    @Test
    fun `the AI's server metadata rides the card into the committed task, untouched by edits`() = runTest {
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
        vm.handleIntent(ChatContract.Intent.Commit)

        val captured = mutableListOf<List<CommittedTask>>()
        coVerify(exactly = 1) { repository.commit(capture(captured), null, "정리할 것") }
        val item = captured.single().single()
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
        assertThat(firstTurnIds).isEqualTo(state.visibleCards.map { it.id })
        assertThat(firstTurnIds.toSet()).hasSize(firstTurnIds.size)
        assertThat(firstTurnIds.first()).startsWith("bd0#")
        val turnSuffix = "#" + firstTurnIds.first().substringAfterLast('#')
        assertThat(liveResultId).endsWith(turnSuffix)

        vm.handleIntent(ChatContract.Intent.Regenerate)

        assertThat(state.visibleCards.map { it.id }).containsNoneIn(firstTurnIds)
    }

    @Test
    fun `ConfirmSplitPick mounts the pick as Split context and never calls addSplitTarget`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.keepOnly(0)
        vm.handleIntent(ChatContract.Intent.Commit)

        vm.handleIntent(ChatContract.Intent.ToggleSplitPick("saved-0"))
        vm.handleIntent(ChatContract.Intent.ConfirmSplitPick)

        // 이미 Room에 있는 task다 — 여기서 또 쓰면 같은 항목이 두 벌 생긴다.
        coVerify(exactly = 0) { repository.addSplitTarget(any()) }
        coVerify(exactly = 1) { repository.startDecompose("빨래", null) }
        assertThat(state.mode).isEqualTo(ChatMode.Split)
        assertThat(state.splitTargetId).isEqualTo("saved-0")
        assertThat(state.splitTarget).isEqualTo("빨래")
        assertThat(state.resultCards).isNotEmpty()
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
        assertThat(state.history.filterIsInstance<ChatMessage.User>()).isEmpty()
        coVerify(exactly = 1) { repository.startDecompose("이사 준비", null) }
    }

    @Test
    fun `ConfirmSplitPick without a selection is a no-op`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.keepOnly(0)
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

        vm.handleIntent(ChatContract.Intent.Commit)

        // 완료 플래그의 write 지점은 진입 하나뿐이다 — 저장을 기준으로 쓰면 AI가 계속 실패하는
        // 사용자는 기록되지 못한 채 dismiss 불가 시트에 갇힌다.
        coVerify(exactly = 1) { repository.setOnboardingChatDone() }
        coVerify(exactly = 1) { repository.commit(any(), "onb-target", any()) }
        assertThat(state.committed).isTrue()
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
        vm.keepOnly(0)
        vm.handleIntent(ChatContract.Intent.Commit)
        vm.handleIntent(ChatContract.Intent.ToggleSplitPick("saved-0"))
        vm.handleIntent(ChatContract.Intent.ConfirmSplitPick)

        vm.handleIntent(ChatContract.Intent.Commit)

        coVerify(exactly = 0) { repository.setOnboardingChatDone() }
    }

    @Test
    fun `DeclineSplit outside onboarding echoes the skip and re-resolves the next step`() {
        coEvery { repository.homeSnapshot() } returnsMany listOf(
            homeSnapshot(),
            homeSnapshot(active = listOf(savedTodo("saved-0", title = "빨래"))),
        )
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.keepOnly(0)
        vm.handleIntent(ChatContract.Intent.Commit)

        vm.handleIntent(ChatContract.Intent.DeclineSplit)

        assertThat(state.mode).isEqualTo(ChatMode.None)
        assertThat(state.history).contains(ChatMessage.User(SPLIT_SKIP_LABEL))
        assertThat(state.history).doesNotContain(ChatMessage.Ai("bd_more", MORE_PROMPT))
        assertThat(state.history).doesNotContain(ChatMessage.ModeChips)
        assertThat(state.history.last()).isEqualTo(ChatMessage.EntryChips(canSplit = true))
        assertThat(state.entry).isEqualTo(ChatEntry.Ongoing)
        // 마커는 freeze가 떨군다 — history엔 대화 줄만 남는다.
        assertThat(state.history).doesNotContain(ChatMessage.SplitPick)
    }

    @Test
    fun `DeclineSplit during onboarding is ignored`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))
        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))

        vm.handleIntent(ChatContract.Intent.DeclineSplit)

        // 온보딩엔 건너뛸 대상이 없다 — 쪼개기가 본 작업이다.
        assertThat(state.mode).isEqualTo(ChatMode.Split)
        assertThat(state.splitTarget).isEqualTo("이사 준비")
        assertThat(state.messages).doesNotContain(ChatMessage.User(SPLIT_SKIP_LABEL))
    }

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
        assertThat(state.onboardingFailure).isNull()
        assertThat(state.messages).doesNotContain(ChatMessage.Ai(ONB_AI_FAILED_ID, ONB_AI_FAILED_TEXT))
        // 이 턴은 결국 성공했다 — 재시도를 실패로 세면 온보딩 실패율이 일반 챗과 비교 불가해진다.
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

            // 최초 + 자동 재시도 1회 — 더 늘면 실패가 무한 재시도로 굳는다.
            coVerify(exactly = 2) { repository.startDecompose(any(), any()) }
            assertThat(state.onboardingFailure).isEqualTo(OnboardingAiFailure.Exhausted)
            assertThat(state.thinking).isFalse()
            assertThat(state.messages).contains(ChatMessage.Ai(ONB_AI_FAILED_ID, ONB_AI_FAILED_TEXT))
            assertThat(state.messages.last()).isEqualTo(ChatMessage.HomeCta)
            coVerify(exactly = 1) { repository.addSplitTarget("이사 준비") }
            // 사람이 본 안내는 하나 = 실패도 하나(재시도는 별건이 아니다).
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

            coVerify(exactly = 1) { repository.startDecompose(any(), any()) }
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

        vm.handleIntent(ChatContract.Intent.Send("다시 해줘"))

        assertThat(state.onboardingFailure).isNull()
        // 안내는 스크롤백에 기록으로 남되 **한 번만** — 플래그를 승계하면 freeze된 버블 위에
        // activeSegment가 같은 줄을 또 그린다.
        assertThat(
            state.messages.filterIsInstance<ChatMessage.Ai>().count { it.id == ONB_AI_FAILED_ID },
        ).isEqualTo(1)
        assertThat(state.messages).doesNotContain(ChatMessage.HomeCta)
        assertThat(state.resultVisible).isTrue()
    }

    @Test
    fun `a send after the onboarding save does not start a new brain dump`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))
        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))
        vm.handleIntent(ChatContract.Intent.Commit)

        vm.handleIntent(ChatContract.Intent.Send("새로 생각난 일"))

        assertThat(state.inputEnabled).isFalse()
        coVerify(exactly = 0) { repository.dump(any()) }
        assertThat(state.messages.last()).isEqualTo(ChatMessage.HomeCta)
    }

    @Test
    fun `free-text send at the regular split-question stage starts a fresh brain dump`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.keepOnly(0)
        vm.handleIntent(ChatContract.Intent.Commit)

        vm.handleIntent(ChatContract.Intent.Send("새로 생각난 일"))

        coVerify(exactly = 2) { repository.dump(any()) }
        assertThat(state.committed).isFalse()
    }

    @Test
    fun `an arriving result seeds every card checked`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))

        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))

        assertThat(state.checkedCardIds).containsExactlyElementsIn(state.visibleCards.map { it.id })
        assertThat(state.commitCount).isEqualTo(4)
        assertThat(state.canStartPick).isTrue()
    }

    @Test
    fun `a card toggle removes it from the picks and re-tapping puts it back`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))

        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(1)))
        assertThat(state.checkedCardIds).doesNotContain(cardIdAt(1))
        assertThat(state.commitCount).isEqualTo(3)

        vm.handleIntent(ChatContract.Intent.ToggleCard(cardIdAt(1)))
        assertThat(state.checkedCardIds).contains(cardIdAt(1))

        assertThat(state.commitCount).isEqualTo(4)
        assertThat(state.canStartPick).isTrue()
    }

    @Test
    fun `unchecking every card disables the save CTA`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))

        vm.keepOnly()

        assertThat(state.checkedCardIds).isEmpty()
        assertThat(state.canStartPick).isFalse()
    }

    @Test
    fun `a regenerated turn seeds its own cards checked instead of inheriting the picks`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.keepOnly(0)
        val firstTurnIds = state.visibleCards.map { it.id }

        vm.handleIntent(ChatContract.Intent.Regenerate)

        assertThat(state.checkedCardIds).containsNoneIn(firstTurnIds)
        assertThat(state.checkedCardIds).containsExactlyElementsIn(state.visibleCards.map { it.id })
    }

    @Test
    fun `split pick toggle is single-select with re-tap deselect`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.keepOnly(0, 1)
        vm.handleIntent(ChatContract.Intent.Commit)

        vm.handleIntent(ChatContract.Intent.ToggleSplitPick("saved-0"))
        assertThat(state.splitPickId).isEqualTo("saved-0")

        vm.handleIntent(ChatContract.Intent.ToggleSplitPick("saved-1"))
        assertThat(state.splitPickId).isEqualTo("saved-1")

        vm.handleIntent(ChatContract.Intent.ToggleSplitPick("saved-1"))
        assertThat(state.splitPickId).isNull()
    }

    @Test
    fun `fresh-State reduces preserve the onboarding flag`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        // State를 새로 세우는 reduce 분기 셋을 차례로 지난다: ModeSelected · TurnSubmitted · Regenerated.
        vm.handleIntent(ChatContract.Intent.SelectMode(ChatMode.QuickAdd))
        assertThat(state.onboarding).isTrue()

        vm.handleIntent(ChatContract.Intent.SelectMode(ChatMode.BrainDump))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        assertThat(state.onboarding).isTrue()

        vm.handleIntent(ChatContract.Intent.Regenerate)
        assertThat(state.onboarding).isTrue()
    }

    @Test
    fun `BD regenerate re-runs the dump with the captured text without re-typing`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))

        vm.handleIntent(ChatContract.Intent.Regenerate)

        coVerify(exactly = 2) { repository.dump("정리할 것") }
        assertThat(state.userText).isEqualTo("정리할 것")
        assertThat(state.resultCards).isNotEmpty()
    }

    @Test
    fun `GoHome emits the NavigateHome side effect`() = runTest {
        val vm = startVm()
        vm.sideEffect.test {
            vm.handleIntent(ChatContract.Intent.GoHome)
            assertThat(awaitItem()).isEqualTo(ChatContract.SideEffect.NavigateHome)
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun enterWith(active: List<SavedTodo> = emptyList(), doneCount: Int = 0): ChatViewModel {
        coEvery { repository.homeSnapshot() } returns homeSnapshot(active, doneCount)
        return startVm().also { it.handleIntent(ChatContract.Intent.Enter(itemId = null)) }
    }

    @Test
    fun `an empty day greets with the dump chip only and never enters brain dump mode`() {
        enterWith()

        assertThat(state.entry).isEqualTo(ChatEntry.FreshStart)
        assertThat(state.mode).isEqualTo(ChatMode.None)
        assertThat(state.entryChips).isTrue()
        assertThat(state.splitChipVisible).isFalse()
        // 옛 BD 직행 인트로가 인사·칩 위에 한 번 더 그려지던 회귀를 막는다.
        assertThat(state.messages.none { it is ChatMessage.Ai && it.id == BD_INTRO_ID }).isTrue()
        assertThat(state.inputEnabled).isTrue()
    }

    @Test
    fun `a day with work left greets with the ongoing prompt and two chips`() {
        enterWith(active = listOf(savedTodo("t1", title = "빨래")))

        assertThat(state.entry).isEqualTo(ChatEntry.Ongoing)
        assertThat(state.mode).isEqualTo(ChatMode.None)
        assertThat(state.history).isEqualTo(greetingHistory() + entryTurns(state.entry))
        assertThat(state.history.last()).isEqualTo(ChatMessage.EntryChips(canSplit = true))
        assertThat(state.pickTargets.map { it.id }).containsExactly("t1")
        assertThat(state.inputEnabled).isTrue()
    }

    @Test
    fun `many tasks today still open the same ongoing conversation`() {
        enterWith(active = listOf(savedTodo("t1"), savedTodo("t2"), savedTodo("t3")), doneCount = 2)

        assertThat(state.entry).isEqualTo(ChatEntry.Ongoing)
        assertThat(state.history.last()).isEqualTo(ChatMessage.EntryChips(canSplit = true))
        assertThat(state.inputEnabled).isTrue()
    }

    @Test
    fun `a finished day celebrates but keeps the conversation open`() {
        enterWith(active = emptyList(), doneCount = 3)

        assertThat(state.entry).isEqualTo(ChatEntry.AllDone)
        assertThat(state.mode).isEqualTo(ChatMode.None)
        assertThat(state.history).contains(ChatMessage.Ai(ENTRY_ALL_DONE_ID, ALL_DONE_PROMPT))
        assertThat(state.history.last()).isEqualTo(ChatMessage.EntryChips(canSplit = false))
        assertThat(state.inputEnabled).isTrue()
    }

    @Test
    fun `a send on a finished day starts a new brain dump`() {
        val vm = enterWith(active = emptyList(), doneCount = 3)

        vm.handleIntent(ChatContract.Intent.Send("하나 더 할래요"))

        coVerify(exactly = 1) { repository.dump("하나 더 할래요") }
        assertThat(state.mode).isEqualTo(ChatMode.BrainDump)
        assertThat(state.resultVisible).isTrue()
    }

    @Test
    fun `a send is ignored while the split target picker holds the input bar closed`() {
        val vm = enterWith(active = listOf(savedTodo("t1", title = "빨래")))
        vm.handleIntent(ChatContract.Intent.SelectMode(ChatMode.Split))
        val before = state

        vm.handleIntent(ChatContract.Intent.Send("그래도 적어볼래요"))

        assertThat(state).isEqualTo(before)
        coVerify(exactly = 0) { repository.dump(any()) }
    }

    @Test
    fun `picking the split chip keeps the candidates so the target card renders`() {
        val vm = enterWith(active = listOf(savedTodo("t1", title = "빨래")))

        vm.handleIntent(ChatContract.Intent.SelectMode(ChatMode.Split))

        assertThat(state.pickTargets.map { it.id }).containsExactly("t1")
        assertThat(state.messages.last()).isEqualTo(ChatMessage.SplitPick)
        assertThat(state.inputEnabled).isFalse()
    }

    @Test
    fun `confirming a split pick from the entry candidates mounts it without re-saving`() {
        val vm = enterWith(
            active = listOf(savedTodo("t1", title = "빨래"), savedTodo("t2"), savedTodo("t3")),
        )
        vm.handleIntent(ChatContract.Intent.SelectMode(ChatMode.Split))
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

        coVerify(exactly = 0) { repository.addSplitTarget(any()) }
        assertThat(state.splitTargetId).isEqualTo("t1")
        assertThat(state.splitTarget).isEqualTo("빨래")
        assertThat(state.inputEnabled).isTrue()
    }

    @Test
    fun `the entry snapshot preserves the feedback sets, name and turn sequence`() {
        coEvery { reportRepository.submit(any(), any(), any(), any()) } returns true
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        val targetId = liveResultId
        vm.handleIntent(ChatContract.Intent.ThumbsUp(targetId))
        vm.handleIntent(ChatContract.Intent.ReportMessage(targetId))
        vm.handleIntent(ChatContract.Intent.SubmitReport(typeIndex = 0, detailText = null))
        val seqBefore = state.turnSeq

        // 저장 → 쪼개기 스킵 → 재판정(EntryResolved)이 새 State를 세운다.
        vm.keepOnly(0)
        vm.handleIntent(ChatContract.Intent.Commit)
        vm.handleIntent(ChatContract.Intent.DeclineSplit)

        assertThat(state.thumbsUpIds).contains(targetId)
        assertThat(state.reportedIds).contains(targetId)
        assertThat(state.turnSeq).isEqualTo(seqBefore)
    }

    @Test
    fun `a Split save re-resolves the next step while a BrainDump save leaves the flow alone`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.keepOnly(0)

        vm.handleIntent(ChatContract.Intent.Commit)
        coVerify(exactly = 1) { repository.homeSnapshot() }
        assertThat(state.messages.last()).isEqualTo(ChatMessage.SplitPick)
        assertThat(state.history).doesNotContain(ChatMessage.EntryChips(canSplit = true))

        vm.handleIntent(ChatContract.Intent.ToggleSplitPick("saved-0"))
        vm.handleIntent(ChatContract.Intent.ConfirmSplitPick)
        vm.handleIntent(ChatContract.Intent.Commit)

        coVerify(exactly = 2) { repository.homeSnapshot() }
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
    fun `a startMode entry keeps the standard shape`() {
        coEvery { repository.homeSnapshot() } returns
            homeSnapshot(active = listOf(savedTodo("t1", title = "빨래")))
        val vm = startVm()

        vm.handleIntent(
            ChatContract.Intent.Enter(itemId = null, startMode = ChatStartMode.BRAIN_DUMP),
        )

        assertThat(state.entry).isEqualTo(ChatEntry.Standard)
        assertThat(state.mode).isEqualTo(ChatMode.BrainDump)
        assertThat(state.messages).contains(ChatMessage.User(ChatMode.BrainDump.chipLabel()))
        assertThat(state.messages).contains(ChatMessage.ModeSwitch(ChatMode.BrainDump.chipLabel()))
        assertThat(state.history).doesNotContain(ChatMessage.EntryChips(canSplit = true))
    }

    @Test
    fun `a startMode entry is honored no matter what today already holds`() {
        // 모드까지 함께 서야 한다 — 한쪽만 서면 BD가 모드 없이 열린다.
        val days = listOf(
            homeSnapshot(active = listOf(savedTodo("t1"), savedTodo("t2")), doneCount = 1),
            homeSnapshot(active = emptyList(), doneCount = 3),
        )
        for (day in days) {
            coEvery { repository.homeSnapshot() } returns day
            startVm().handleIntent(
                ChatContract.Intent.Enter(itemId = null, startMode = ChatStartMode.BRAIN_DUMP),
            )

            assertThat(state.entry).isEqualTo(ChatEntry.Standard)
            assertThat(state.mode).isEqualTo(ChatMode.BrainDump)
            assertThat(state.messages).contains(ChatMessage.Ai("bd_intro", BD_INTRO))
            assertThat(state.inputEnabled).isTrue()
        }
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
    }

    /** 오늘이 "완료 2개"면 쪼갤 후보가 없어, 선택 카드 대신 write-first 입력 단계가 열린다. */
    private fun enterWriteFirstSplit(vararg snapshots: HomeSnapshot): ChatViewModel {
        coEvery { repository.homeSnapshot() } returnsMany snapshots.toList()
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.SelectMode(ChatMode.Split))
        return vm
    }

    @Test
    fun `a write-first split target is saved and then decomposed`() {
        val vm = enterWriteFirstSplit(homeSnapshot(active = emptyList(), doneCount = 2))
        coEvery { repository.addSplitTarget("이사 준비") } returns "new-1"

        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))

        assertThat(state.splitTargetId).isEqualTo("new-1")
        assertThat(state.splitTarget).isEqualTo("이사 준비")
        coVerify(exactly = 1) { repository.startDecompose("이사 준비", null) }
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
        vm.keepOnly(0)

        vm.handleIntent(ChatContract.Intent.Commit)
        vm.handleIntent(ChatContract.Intent.Commit)
        gate.complete(Unit)

        coVerify(exactly = 1) { repository.commit(any(), any(), any()) }
        assertThat(events("task_created")).hasSize(1)
        assertThat(state.committed).isTrue()
    }

    @Test
    fun `a second send while the split target write is in flight creates only one task`() {
        val gate = CompletableDeferred<String>()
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
    fun `a restored session re-resolves the entry policy instead of reopening policy-free`() {
        // 프로세스 데스 복원에선 ChatSheet의 rememberSaveable 가드도 함께 복원돼 Enter가 다시 오지
        // 않는다 — 첫 세션이 SavedStateHandle에 **실제로 쓴** 값을 되먹여 그 상황을 만든다.
        val bundle = mutableMapOf<String, Any?>()
        every { savedStateHandle.set(any(), any<Any>()) } answers {
            bundle[firstArg<String>()] = secondArg<Any?>()
        }
        startVm().handleIntent(ChatContract.Intent.Enter(itemId = null))
        every { savedStateHandle.get<Any>(any()) } answers { bundle[firstArg<String>()] }
        coEvery { repository.homeSnapshot() } returns homeSnapshot(
            active = listOf(savedTodo("t1", title = "빨래"), savedTodo("t2")),
            doneCount = 1,
        )

        startVm()

        assertThat(state.entry).isEqualTo(ChatEntry.Ongoing)
        assertThat(state.pickTargets.map { it.id }).containsExactly("t1", "t2").inOrder()
        assertThat(state.history.last()).isEqualTo(ChatMessage.EntryChips(canSplit = true))
    }

    @Test
    fun `a restored session does not repeat the entry guidance it already ends with`() {
        // 복원된 history는 kill 전에 영속된 안내 버블로 끝나는데, 재판정이 같은 턴을 한 번 더 붙이면
        // 사용자에게 같은 말이 두 번 보인다(에뮬레이터 실측으로 발견).
        val today = homeSnapshot(active = listOf(savedTodo("t1"), savedTodo("t2")), doneCount = 1)
        coEvery { repository.homeSnapshot() } returns today
        val bundle = mutableMapOf<String, Any?>()
        every { savedStateHandle.set(any(), any<Any>()) } answers {
            bundle[firstArg<String>()] = secondArg<Any?>()
        }
        startVm().handleIntent(ChatContract.Intent.Enter(itemId = null))
        assertThat(state.history.count { it == ChatMessage.Ai(ENTRY_ONGOING_ID, ONGOING_PROMPT) })
            .isEqualTo(1)
        every { savedStateHandle.get<Any>(any()) } answers { bundle[firstArg<String>()] }

        startVm()

        assertThat(state.entry).isEqualTo(ChatEntry.Ongoing)
        assertThat(state.history.count { it == ChatMessage.Ai(ENTRY_ONGOING_ID, ONGOING_PROMPT) })
            .isEqualTo(1)
    }

    @Test
    fun `a restored brain dump does not repeat the intro already frozen into the scrollback`() {
        // BD 인트로는 entryTurns가 아니라 activeSegment가 그린다 — 진입 재판정이 introShown을
        // 기본값으로 되돌리면 복원된 스크롤백의 얼린 인트로와 겹쳐 두 번 보인다.
        val bundle = mutableMapOf<String, Any?>()
        every { savedStateHandle.set(any(), any<Any>()) } answers {
            bundle[firstArg<String>()] = secondArg<Any?>()
        }
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        // 인트로는 두 번째 send가 직전 교환을 얼릴 때 비로소 history로 넘어간다(첫 턴엔 live).
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.keepOnly(0)
        vm.handleIntent(ChatContract.Intent.Commit)
        vm.handleIntent(ChatContract.Intent.Send("또 생각난 일"))
        assertThat(state.history.count { it is ChatMessage.Ai && it.id == BD_INTRO_ID }).isEqualTo(1)
        every { savedStateHandle.get<Any>(any()) } answers { bundle[firstArg<String>()] }

        startVm()

        // 진입 재판정이 BD 모드로 넘기지 않으므로 live 인트로는 다시 그려지지 않는다 — 얼린 것 하나가 상한.
        assertThat(state.messages.count { it is ChatMessage.Ai && it.id == BD_INTRO_ID }).isAtMost(1)
    }

    @Test
    fun `every exposed candidate leaves a row, tied to one impression`() {
        // 고르지 **않은** 후보가 남기는 유일한 흔적이다 — 여기서 빠지면 대조군을 사후에 만들 수 없다.
        coEvery { repository.homeSnapshot() } returns homeSnapshot(
            active = listOf(savedTodo("t1"), savedTodo("t2", estimatedMinutes = 30), savedTodo("t3")),
        )
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.SelectMode(ChatMode.Split))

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
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.keepOnly(0)

        vm.handleIntent(ChatContract.Intent.Commit)

        assertThat(events("split_candidates_shown").single()["trigger"]).isEqualTo("after_save")
    }

    @Test
    fun `a split save records the parent, its new subtasks, and closes the span`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.Send("정리할 것"))
        vm.keepOnly(0)
        vm.handleIntent(ChatContract.Intent.Commit)
        vm.handleIntent(ChatContract.Intent.ToggleSplitPick("saved-0"))
        vm.handleIntent(ChatContract.Intent.ConfirmSplitPick)

        assertThat(events("split_started").single()["trigger"]).isEqualTo("candidate")

        vm.handleIntent(ChatContract.Intent.Commit)

        val saved = events("task_split_saved").single()
        assertThat(saved["task_id"]).isEqualTo("saved-0")
        assertThat(saved["subtask_count"]).isEqualTo(2)
        assertThat(saved["regenerated"]).isEqualTo(false)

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
        // 답한 번호가 아니라 **떠날 때 화면에 있던 질문**이다 — 답이 온 뒤 AI가 한 번 더 물었다.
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

        assertThat(events("onboarding_chat_entered")).hasSize(1)
        assertThat(events("onboarding_completed")).isEmpty()

        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))
        vm.handleIntent(ChatContract.Intent.Commit)
        vm.handleIntent(ChatContract.Intent.GoHome)

        // 3 = write-first로 적은 한 가지 + 쪼갠 단계 2.
        assertThat(events("onboarding_completed").single()["saved_count"]).isEqualTo(3)
        assertThat(events("brain_dump_submitted")).isEmpty()
        assertThat(events("task_created").first()["onboarding"]).isEqualTo(true)
    }

    @Test
    fun `a dump reports what the user typed only as a length`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))

        vm.handleIntent(ChatContract.Intent.Send("빨래하고 설거지하고 청소해야 해"))
        vm.keepOnly(0)
        vm.handleIntent(ChatContract.Intent.Commit)

        val submitted = events("brain_dump_submitted").single()
        assertThat(submitted["input_length"]).isEqualTo("빨래하고 설거지하고 청소해야 해".length)
        assertThat(events("brain_dump_result").single()["extracted_count"]).isEqualTo(4)

        // 사용자가 적은 문장·할 일 제목은 어떤 파라미터에도 실려서는 안 된다.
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
        vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1"))

        vm.handleIntent(ChatContract.Intent.Send("오늘까지요"))

        verify(exactly = 1) { tti.start("chat:split_continue") }
        verify(exactly = 1) { tti.end("chat:split_continue", TtiOutcome.SUCCESS) }
        verify(exactly = 1) { tti.start("chat:split_start") }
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
        // 두 이벤트는 (task_id, question_index)로 조인된다 — 축이 어긋나면 어디서 멈췄는지 복원 불가.
        coEvery { repository.getSplitTargetTitle("task-1") } returns "이사 준비"
        coEvery { repository.startDecompose(any(), any()) } returns
            questionTurn(options = listOf("이번 주 안에", "다음 주", "아직 몰라"))
        coEvery { repository.continueDecompose(any(), any()) } returns questionTurn()
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1"))

        val first = events("split_question_shown").single()
        assertThat(first["question_index"]).isEqualTo(1)
        assertThat(first["task_id"]).isEqualTo("task-1")
        assertThat(first["option_count"]).isEqualTo(3)
        // 재시도(503/타임아웃)는 repository 안에서 끝나므로 응답 하나 = 행 하나다.
        coVerify(exactly = 1) { repository.startDecompose(any(), any()) }

        vm.handleIntent(ChatContract.Intent.Send("이번 주 안에"))

        assertThat(events("split_question_answered").single()["question_index"]).isEqualTo(1)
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
        coEvery { repository.continueDecompose(any(), any()) } returns ChatOutcome.Success(
            DecomposeResult("dec-1", listOf(aiTask("1단계"), aiTask("2단계")), emptyList(), null, "쪼갰어요"),
        )
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1"))

        vm.handleIntent(ChatContract.Intent.Send("이번 주 안에"))

        val result = events("split_result_shown").single()
        assertThat(result["task_id"]).isEqualTo("task-1")
        assertThat(result["step_count"]).isEqualTo(2)
        assertThat(result["question_count"]).isEqualTo(1)
        // 결과 턴은 질문이 아니다 — 되물음 수는 1에서 멈춘다.
        assertThat(events("split_question_shown")).hasSize(1)
    }

    @Test
    fun `a turn the user never saw is not recorded as shown`() {
        // 이름이 "보였다"이므로 stale 가드에 걸린 턴은 찍히지 않는다 — 전송 사실을 세는
        // brain_dump_result와 갈리는 지점.
        val held = CompletableDeferred<ChatOutcome<DecomposeResult>>()
        coEvery { repository.getSplitTargetTitle("task-1") } returns "이사 준비"
        coEvery { repository.startDecompose(any(), any()) } coAnswers { held.await() }
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = "task-1"))

        vm.handleIntent(ChatContract.Intent.SelectMode(ChatMode.BrainDump))
        held.complete(questionTurn(options = listOf("이번 주 안에")))

        assertThat(events("split_question_shown")).isEmpty()
        assertThat(events("split_result_shown")).isEmpty()
    }

    // ---- SendTurn(대화 엔드포인트) — 화면은 아직 이 인텐트를 부르지 않는다 -----------------------

    private fun sessionTask(id: String, title: String = "일-$id"): SessionTask =
        SessionTask(id = id, title = title)

    private fun tasksTurn(vararg tasks: SessionTask): ChatTurn.Tasks = ChatTurn.Tasks(
        outcome = TurnOutcome.DUMPED,
        message = "정리했어요",
        options = emptyList(),
        tasks = tasks.toList(),
        changes = tasks.associate { it.id to ChangeType.CREATED },
    )

    /** Tasks 턴 하나로 목록을 세워 두고 다음 턴의 "불변"을 관찰 가능하게 만든다. */
    private fun vmWithList(): ChatViewModel {
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(tasksTurn(sessionTask("t1")))
        coEvery { repository.applyTurn(any(), any(), any()) } returns listOf(sessionTask("t1"))
        return startVm().also { it.handleIntent(ChatContract.Intent.SendTurn("이사 준비")) }
    }

    @Test
    fun `a sent turn posts the user bubble and waits with a typing indicator`() {
        val gate = CompletableDeferred<ChatOutcome<ChatTurn>>()
        coEvery { repository.chat(any(), any(), any()) } coAnswers { gate.await() }
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        assertThat(state.history).contains(ChatMessage.User("이사 준비"))
        assertThat(state.messages.last()).isEqualTo(ChatMessage.Typing)
    }

    @Test
    fun `the first turn opens a session and the next one reuses it`() {
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        vm.handleIntent(ChatContract.Intent.SendTurn("하나 더"))

        coVerify(exactly = 1) { repository.createSession() }
        coVerify(exactly = 2) { repository.chat("sess-1", any(), any()) }
    }

    @Test
    fun `the turn carries the snapshot taken at send time`() {
        val snapshot = listOf(sessionTask("t1"))
        coEvery { repository.sessionTasks() } returns snapshot
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        coVerify { repository.chat("sess-1", "이사 준비", snapshot) }
    }

    @Test
    fun `a tasks turn applies the received snapshot and shows the server message`() {
        val snapshot = listOf(sessionTask("t1"))
        val applied = listOf(sessionTask("t1"), sessionTask("t2"))
        coEvery { repository.sessionTasks() } returns snapshot
        coEvery { repository.chat(any(), any(), any()) } returns ChatOutcome.Success(
            // 고친 항목 — dumped가 새로 만든 것과 달리 조용히 기기에 반영된다.
            tasksTurn(sessionTask("t2")).copy(changes = mapOf("t2" to ChangeType.EDITED)),
        )
        coEvery { repository.applyTurn(any(), any(), any()) } returns applied
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        coVerify { repository.applyTurn("sess-1", snapshot, listOf(sessionTask("t2"))) }
        assertThat(state.sessionTasks).isEqualTo(applied)
        assertThat(state.history.last()).isEqualTo(ChatMessage.Ai("turn#1", "정리했어요"))
    }

    @Test
    fun `a chat turn leaves the list alone and carries the options`() {
        val vm = vmWithList()
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Chat("어떤 게 급한가요?", listOf("오늘", "내일")))

        vm.handleIntent(ChatContract.Intent.SendTurn("음"))

        coVerify(exactly = 1) { repository.applyTurn(any(), any(), any()) }
        assertThat(state.sessionTasks).isEqualTo(listOf(sessionTask("t1")))
        assertThat(state.options).containsExactly("오늘", "내일").inOrder()
    }

    @Test
    fun `an unknown turn asks for an update and leaves the list alone`() {
        val vm = vmWithList()
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Unknown("type=???"))

        vm.handleIntent(ChatContract.Intent.SendTurn("음"))

        assertThat(state.history.last()).isEqualTo(ChatMessage.Ai("turn#2", UNKNOWN_TURN_TEXT))
        assertThat(state.sessionTasks).isEqualTo(listOf(sessionTask("t1")))
    }

    @Test
    fun `a failed turn keeps the list and hands the user a message`() = runTest {
        val vm = vmWithList()
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable)

        vm.sideEffect.test {
            vm.handleIntent(ChatContract.Intent.SendTurn("음"))

            assertThat(awaitItem()).isInstanceOf(ChatContract.SideEffect.ShowMessage::class.java)
            assertThat(state.thinking).isFalse()
            assertThat(state.sessionTasks).isEqualTo(listOf(sessionTask("t1")))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `an expired session is dropped so the next turn opens a new one`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.NotFound)
        vm.handleIntent(ChatContract.Intent.SendTurn("음"))
        assertThat(state.aiSessionId).isNull()

        vm.handleIntent(ChatContract.Intent.SendTurn("다시"))

        coVerify(exactly = 2) { repository.createSession() }
    }

    @Test
    fun `a quota-exceeded turn still reaches the user`() = runTest {
        // 문구 분기 자체는 단언할 수 없다 — 라이브러리 유닛 테스트에서 R.string.*은 전부 0이라
        // 할당량 문구와 다른 문구가 같은 UiText.Res(0)으로 보인다(#227).
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.TooManyRequests, quotaExceeded = true)
        val vm = startVm()

        vm.sideEffect.test {
            vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

            val effect = awaitItem() as ChatContract.SideEffect.ShowMessage
            assertThat(effect.message).isInstanceOf(UiText.Res::class.java)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `an onboarding turn retries once and lands the second answer`() {
        coEvery { repository.chat(any(), any(), any()) } returnsMany listOf(
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable),
            ChatOutcome.Success(ChatTurn.Chat("됐어요", emptyList())),
        )
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        coVerify(exactly = 2) { repository.chat(any(), any(), any()) }
        assertThat(state.history.last()).isEqualTo(ChatMessage.Ai("turn#1", "됐어요"))
    }

    @Test
    fun `an onboarding turn that fails twice reports once`() = runTest {
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable)
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        vm.sideEffect.test {
            vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

            coVerify(exactly = 2) { repository.chat(any(), any(), any()) }
            assertThat(awaitItem()).isInstanceOf(ChatContract.SideEffect.ShowMessage::class.java)
            expectNoEvents()
        }
    }

    @Test
    fun `a restored session picks the conversation back up from the store`() {
        // 프로세스 데스 복원에선 ChatSheet의 rememberSaveable 가드도 함께 복원돼 Enter가 다시 오지
        // 않는다 — 첫 세션이 SavedStateHandle에 **실제로 쓴** 값을 되먹여 그 상황을 만든다.
        val bundle = mutableMapOf<String, Any?>()
        every { savedStateHandle.set(any(), any<Any>()) } answers {
            bundle[firstArg<String>()] = secondArg<Any?>()
        }
        startVm().handleIntent(ChatContract.Intent.Enter(itemId = null))
        every { savedStateHandle.get<Any>(any()) } answers { bundle[firstArg<String>()] }
        coEvery { repository.loadConversation() } returns ChatRecord(
            sessionId = "sess-1",
            turnSeq = 2,
            messages = listOf(ChatRecordMessage(id = "", fromUser = true, text = "이사 준비")),
        )

        startVm()

        assertThat(state.aiSessionId).isEqualTo("sess-1")
        assertThat(state.turnSeq).isEqualTo(2)
        assertThat(state.history).containsExactly(ChatMessage.User("이사 준비"))
    }

    @Test
    fun `an entry with a stored conversation continues it instead of greeting again`() {
        coEvery { repository.loadConversation() } returns ChatRecord(
            sessionId = "sess-1",
            turnSeq = 4,
            messages = listOf(
                ChatRecordMessage(id = "", fromUser = true, text = "이사 준비"),
                ChatRecordMessage(id = "turn#4", fromUser = false, text = "어떤 것부터 할까요?"),
            ),
        )

        startVm().handleIntent(ChatContract.Intent.Enter(itemId = null))

        assertThat(state.history).containsExactly(
            ChatMessage.User("이사 준비"),
            ChatMessage.Ai("turn#4", "어떤 것부터 할까요?"),
        ).inOrder()
        assertThat(state.aiSessionId).isEqualTo("sess-1")
        assertThat(state.turnSeq).isEqualTo(4)
        // 이어보기 대화 뒤에 인사·진입 칩이 다시 붙으면 안 된다 — 판정 자체를 타지 않는다.
        assertThat(state.messages).doesNotContain(ChatMessage.EntryChips(canSplit = true))
        coVerify(exactly = 0) { repository.homeSnapshot() }
    }

    @Test
    fun `an expired stored session keeps its lines and opens a new session on the next send`() {
        coEvery { repository.loadConversation() } returns ChatRecord(
            sessionId = null,
            turnSeq = 3,
            messages = listOf(ChatRecordMessage(id = "", fromUser = true, text = "이사 준비")),
        )
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))

        assertThat(state.history).containsExactly(ChatMessage.User("이사 준비"))
        assertThat(state.aiSessionId).isNull()
        coVerify(exactly = 0) { repository.homeSnapshot() }

        vm.handleIntent(ChatContract.Intent.SendTurn("다시"))

        coVerify(exactly = 1) { repository.createSession() }
        assertThat(state.aiSessionId).isEqualTo("sess-1")
    }

    @Test
    fun `an entry with nothing stored opens by the entry policy as before`() {
        coEvery { repository.homeSnapshot() } returns homeSnapshot(active = listOf(savedTodo("t1")))

        startVm().handleIntent(ChatContract.Intent.Enter(itemId = null))

        assertThat(state.entry).isEqualTo(ChatEntry.Ongoing)
        assertThat(state.history.first()).isEqualTo(ChatMessage.Ai(GREETING_ID, GREETING_TEXT))
        assertThat(state.history.last()).isEqualTo(ChatMessage.EntryChips(canSplit = true))
    }

    @Test
    fun `a finished turn stores the user line and the answer, never the framing copy`() {
        val records = mutableListOf<ChatRecord>()
        coEvery { repository.saveConversation(capture(records)) } just Runs
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        val saved = records.last()
        assertThat(saved.sessionId).isEqualTo("sess-1")
        assertThat(saved.turnSeq).isEqualTo(1)
        assertThat(saved.messages).containsExactly(
            ChatRecordMessage(id = "", fromUser = true, text = "이사 준비"),
            ChatRecordMessage(id = "turn#1", fromUser = false, text = "네, 알겠어요"),
        ).inOrder()
    }

    @Test
    fun `refreshing moves the conversation to a new session instead of erasing it`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        vm.handleIntent(ChatContract.Intent.Refresh)

        coVerify(exactly = 1) { repository.startNewConversation() }
        coVerify(exactly = 0) { repository.expireSession() }
        assertThat(state.aiSessionId).isNull()
        assertThat(state.history).containsExactly(ChatMessage.Ai(GREETING_ID, GREETING_TEXT))
        // 빈 세션은 진입 판정을 다시 탄다 — 오늘 상태에 맞는 안내로 열려야 한다.
        assertThat(state.entry).isEqualTo(ChatEntry.FreshStart)
    }

    @Test
    fun `refreshing is ignored while the turn is still in flight`() {
        val gate = CompletableDeferred<ChatOutcome<ChatTurn>>()
        coEvery { repository.chat(any(), any(), any()) } coAnswers { gate.await() }
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        vm.handleIntent(ChatContract.Intent.Refresh)

        coVerify(exactly = 0) { repository.startNewConversation() }
        assertThat(state.thinking).isTrue()
        assertThat(state.history).contains(ChatMessage.User("이사 준비"))
    }

    @Test
    fun `an expired session only marks the pointer, keeping the stored lines`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.NotFound)

        vm.handleIntent(ChatContract.Intent.SendTurn("음"))

        coVerify(exactly = 1) { repository.expireSession() }
        coVerify(exactly = 0) { repository.startNewConversation() }
        assertThat(state.history).contains(ChatMessage.User("이사 준비"))
    }

    @Test
    fun `an onboarding session neither reads nor writes the stored conversation`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null, onboarding = true))

        vm.handleIntent(ChatContract.Intent.Send("이사 준비"))

        assertThat(state.aiSessionId).isEqualTo("dec-1")
        coVerify(exactly = 0) { repository.loadConversation() }
        coVerify(exactly = 0) { repository.saveConversation(any()) }
    }

    @Test
    fun `re-entering a live conversation neither reloads nor re-greets it`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        val before = state.history

        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))

        assertThat(state.history).isEqualTo(before)
        coVerify(exactly = 1) { repository.loadConversation() }
        coVerify(exactly = 1) { repository.homeSnapshot() }
    }

    @Test
    fun `a turn sent while thinking is ignored`() {
        val gate = CompletableDeferred<ChatOutcome<ChatTurn>>()
        coEvery { repository.chat(any(), any(), any()) } coAnswers { gate.await() }
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        vm.handleIntent(ChatContract.Intent.SendTurn("또 있어요"))

        coVerify(exactly = 1) { repository.chat(any(), any(), any()) }
    }

    // ---- 09/09 개정: 카드·칩·되돌리기(#346 S1) ---------------------------------------------------

    private fun parentTask(vararg subtasks: SessionSubtask) = SessionTask(
        id = "p1",
        title = "이사 준비",
        subtasks = if (subtasks.isEmpty()) {
            listOf(SessionSubtask("s1", "박스 사기"), SessionSubtask("s2", "업체 예약"))
        } else {
            subtasks.toList()
        },
    )

    private fun splitTurn(parent: SessionTask = parentTask()) = ChatTurn.Tasks(
        outcome = TurnOutcome.SPLIT,
        message = "쪼갰어요",
        options = emptyList(),
        tasks = listOf(parent),
        changes = parent.subtasks.associate { it.id to ChangeType.CREATED },
    )

    /** dumped 턴 한 번으로 카드를 세우고, 그 뒤의 턴은 평범한 대화로 돌려놓는다. */
    private fun vmWithDumpCard(): Pair<ChatViewModel, ChatMessage.DumpCard> {
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(tasksTurn(sessionTask("t1"), sessionTask("t2")))
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.SendTurn("정리해줘"))
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Chat("네", emptyList()))
        return vm to state.history.filterIsInstance<ChatMessage.DumpCard>().single()
    }

    /** 쪼개기 턴 한 번으로 카드를 세우고, 그 뒤의 턴은 평범한 대화로 돌려놓는다. */
    private fun vmWithSplitCard(): Pair<ChatViewModel, ChatMessage.SplitCard> {
        coEvery { repository.chat(any(), any(), any()) } returns ChatOutcome.Success(splitTurn())
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비 쪼개줘"))
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Chat("네", emptyList()))
        return vm to state.history.filterIsInstance<ChatMessage.SplitCard>().single()
    }

    @Test
    fun `a dumped turn quietly applies the edits and cards the new items, all checked`() {
        val snapshot = listOf(sessionTask("t1"))
        coEvery { repository.sessionTasks() } returns snapshot
        coEvery { repository.chat(any(), any(), any()) } returns ChatOutcome.Success(
            tasksTurn(sessionTask("t1"), sessionTask("t2"))
                .copy(changes = mapOf("t1" to ChangeType.EDITED, "t2" to ChangeType.CREATED)),
        )
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.SendTurn("정리해줘"))

        // 새로 만든 t2는 기기에 없다 — 카드에서 고른 것만 나중에 저장된다.
        coVerify { repository.applyTurn("sess-1", snapshot, listOf(sessionTask("t1"))) }
        val card = state.history.filterIsInstance<ChatMessage.DumpCard>().single()
        assertThat(card.items.map { it.id }).containsExactly("t2")
        assertThat(card.checked).containsExactly("t2")
        assertThat(card.saved).isFalse()
    }

    @Test
    fun `a dumped turn that created nothing shows no card at all`() {
        coEvery { repository.chat(any(), any(), any()) } returns ChatOutcome.Success(
            tasksTurn(sessionTask("t1")).copy(changes = mapOf("t1" to ChangeType.EDITED)),
        )
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.SendTurn("정리해줘"))

        assertThat(state.history.filterIsInstance<ChatMessage.DumpCard>()).isEmpty()
        assertThat(state.history.last()).isEqualTo(ChatMessage.Ai("turn#1", "정리했어요"))
    }

    @Test
    fun `saving a dump card writes only the checked items and tells the assistant so`() {
        val (vm, card) = vmWithDumpCard()

        vm.handleIntent(ChatContract.Intent.ToggleDumpItem(card.id, "t2"))
        vm.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))

        coVerify { repository.applyTurn("sess-1", emptyList(), listOf(sessionTask("t1"))) }
        coVerify { repository.chat("sess-1", "일-t1 저장했어", any()) }
        assertThat(state.history).contains(ChatMessage.User("일-t1 저장했어"))
        val saved = state.history.filterIsInstance<ChatMessage.DumpCard>().single { it.id == card.id }
        assertThat(saved.saved).isTrue()
    }

    @Test
    fun `the save copy lists every checked title in order`() {
        val (vm, card) = vmWithDumpCard()

        vm.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))

        coVerify { repository.chat("sess-1", "일-t1, 일-t2 저장했어", any()) }
    }

    @Test
    fun `saving with nothing checked is a no-op`() {
        val (vm, card) = vmWithDumpCard()

        vm.handleIntent(ChatContract.Intent.ToggleDumpItem(card.id, "t1"))
        vm.handleIntent(ChatContract.Intent.ToggleDumpItem(card.id, "t2"))
        vm.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))

        // 첫 dumped 턴의 반영 1회뿐 — 저장은 일어나지 않았다.
        coVerify(exactly = 1) { repository.applyTurn(any(), any(), any()) }
        coVerify(exactly = 1) { repository.chat(any(), any(), any()) }
    }

    @Test
    fun `a splited turn touches nothing on the device and cards the parent as a draft`() {
        val snapshot = listOf(sessionTask("p1"))
        coEvery { repository.sessionTasks() } returns snapshot
        val (_, card) = vmWithSplitCard()

        // 쪼갠 결과는 [저장하기] 전까지 기기에 없다 — 반영할 것이 없어 스냅샷만 되읽는다.
        coVerify { repository.applyTurn("sess-1", snapshot, emptyList()) }
        assertThat(card.parent.id).isEqualTo("p1")
        assertThat(card.parent.title).isEqualTo("이사 준비")
        assertThat(card.saved).isFalse()
        assertThat(card.subtasks.map { it.title }).containsExactly("박스 사기", "업체 예약").inOrder()
    }

    @Test
    fun `splitting the same parent again replaces its card instead of stacking a second one`() {
        val (vm, _) = vmWithSplitCard()
        coEvery { repository.chat(any(), any(), any()) } returns ChatOutcome.Success(
            splitTurn(parentTask(SessionSubtask("s1", "박스 사기"), SessionSubtask("s3", "짐 싸기"))),
        )

        vm.handleIntent(ChatContract.Intent.SendTurn("더 쪼개줘"))

        val card = state.history.filterIsInstance<ChatMessage.SplitCard>().single()
        assertThat(card.subtasks.map { it.title }).containsExactly("박스 사기", "짐 싸기").inOrder()
    }

    @Test
    fun `answering an option clears the options so the pills leave with the answer`() {
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Chat("어떤 게 급한가요?", listOf("오늘", "내일")))
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.SendTurn("음"))
        assertThat(state.options).isNotEmpty()
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Chat("알겠어요", emptyList()))

        vm.handleIntent(ChatContract.Intent.SendTurn("오늘"))

        assertThat(state.options).isEmpty()
        assertThat(state.history).contains(ChatMessage.User("오늘"))
    }

    @Test
    fun `a fresh session opens on the greeting with the chips up`() {
        coEvery { repository.homeSnapshot() } returns homeSnapshot(active = listOf(savedTodo("t1")))

        startVm().handleIntent(ChatContract.Intent.Enter(itemId = null))

        assertThat(state.history.first()).isEqualTo(ChatMessage.Ai(GREETING_ID, GREETING_TEXT))
        assertThat(state.entryChips).isTrue()
        assertThat(state.splitChipVisible).isTrue()
        assertThat(state.undoVisible).isFalse()
    }

    @Test
    fun `an empty day hides the split chip because there is nothing to break down`() {
        startVm().handleIntent(ChatContract.Intent.Enter(itemId = null))

        assertThat(state.entryChips).isTrue()
        assertThat(state.splitChipVisible).isFalse()
    }

    @Test
    fun `the dump chip trades the greeting for one of the three guidance lines`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))

        vm.handleIntent(ChatContract.Intent.TapDumpChip(introIndex = 1))

        assertThat(state.entryChips).isFalse()
        assertThat(state.history).doesNotContain(ChatMessage.Ai(GREETING_ID, GREETING_TEXT))
        assertThat(state.history.last()).isEqualTo(ChatMessage.Ai(DUMP_INTRO_ID, DUMP_INTROS[1]))
    }

    @Test
    fun `the split chip asks its question and lists today's active tasks`() {
        coEvery { repository.homeSnapshot() } returns homeSnapshot(active = listOf(savedTodo("t1")))
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))

        vm.handleIntent(ChatContract.Intent.TapSplitChip)

        assertThat(state.entryChips).isFalse()
        assertThat(state.history).doesNotContain(ChatMessage.Ai(GREETING_ID, GREETING_TEXT))
        assertThat(state.history.last())
            .isEqualTo(ChatMessage.Ai(SPLIT_INTRO_ID, SPLIT_INTRO_TEXT))
        assertThat(state.splitCandidates).containsExactly(savedTodo("t1"))
    }

    @Test
    fun `typing without picking a chip only drops the chips, keeping the greeting`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        assertThat(state.entryChips).isFalse()
        assertThat(state.splitCandidates).isNull()
        assertThat(state.history).contains(ChatMessage.Ai(GREETING_ID, GREETING_TEXT))
        assertThat(state.history).contains(ChatMessage.User("이사 준비"))
        assertThat(state.undoVisible).isTrue()
    }

    @Test
    fun `the restart is asked for first and cancelling leaves the conversation alone`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        val before = state.history

        vm.handleIntent(ChatContract.Intent.RequestRestart)
        assertThat(state.restartDialog).isTrue()
        vm.handleIntent(ChatContract.Intent.DismissRestart)

        assertThat(state.restartDialog).isFalse()
        assertThat(state.history).isEqualTo(before)
        coVerify(exactly = 0) { repository.startNewConversation() }
    }

    @Test
    fun `confirming the restart opens a new session behind a system line`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(itemId = null))
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        vm.handleIntent(ChatContract.Intent.RequestRestart)

        vm.handleIntent(ChatContract.Intent.ConfirmRestart)

        coVerify(exactly = 1) { repository.startNewConversation() }
        assertThat(state.restartDialog).isFalse()
        assertThat(state.entryChips).isTrue()
        assertThat(state.history.first()).isEqualTo(ChatMessage.System(RESTART_NOTICE))
        assertThat(state.history).contains(ChatMessage.Ai(GREETING_ID, GREETING_TEXT))
        assertThat(state.history.filterIsInstance<ChatMessage.User>()).isEmpty()
        assertThat(state.undoVisible).isFalse()
    }

    @Test
    fun `entering from a home card sends the split request as a plain turn`() {
        coEvery { repository.getSplitTargetTitle("task-9") } returns "이사 준비"
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.EnterSplitTarget("task-9"))

        coVerify { repository.chat("sess-1", "이사 준비 쪼개줘", any()) }
        assertThat(state.history).contains(ChatMessage.User("이사 준비 쪼개줘"))
    }

    @Test
    fun `regenerating a split card asks for a finer break-down of the same parent`() {
        val (vm, card) = vmWithSplitCard()

        vm.handleIntent(ChatContract.Intent.RegenerateSplit(card.id))

        coVerify { repository.chat("sess-1", "이사 준비 더 쪼개줘", any()) }
    }

    /** 시트가 확정한 값 — 제목·소요시간·알림·하위 목록을 통째로 되밀어 준다. */
    private fun editIntent(card: ChatMessage.SplitCard) = ChatContract.Intent.EditSplitCard(
        cardId = card.id,
        parent = card.parent.copy(
            title = "이사 준비하기",
            description = "주말까지",
            estimatedMinutes = 30,
            remindAt = "2026-09-10T09:00:00.000Z",
        ),
        subtasks = listOf(
            CardSubtask("s1", "박스 주문", isDone = true),
            CardSubtask("s2", "업체 예약"),
        ),
    )

    @Test
    fun `the edit sheet only redraws the card draft — nothing is sent or written`() {
        val (vm, card) = vmWithSplitCard()

        vm.handleIntent(editIntent(card))

        // 첫 쪼개기 턴 1회뿐 — 초안 편집은 서버로도 기기로도 가지 않는다.
        coVerify(exactly = 1) { repository.applyTurn(any(), any(), any()) }
        coVerify(exactly = 1) { repository.chat(any(), any(), any()) }
        val edited = state.history.filterIsInstance<ChatMessage.SplitCard>().single()
        assertThat(edited.id).isEqualTo(card.id)
        assertThat(edited.parent.title).isEqualTo("이사 준비하기")
        assertThat(edited.parent.estimatedMinutes).isEqualTo(30)
        assertThat(edited.parent.remindAt).isEqualTo("2026-09-10T09:00:00.000Z")
        assertThat(edited.subtasks.map { it.title }).containsExactly("박스 주문", "업체 예약").inOrder()
        assertThat(edited.saved).isFalse()
    }

    @Test
    fun `saving a split card applies the edited parent with its steps and says so`() {
        val (vm, card) = vmWithSplitCard()
        vm.handleIntent(editIntent(card))

        vm.handleIntent(ChatContract.Intent.SaveSplitCard(card.id))

        coVerify {
            repository.applyTurn(
                "sess-1",
                emptyList(),
                listOf(
                    SessionTask(
                        id = "p1",
                        title = "이사 준비하기",
                        description = "주말까지",
                        remindAt = "2026-09-10T09:00:00.000Z",
                        estimatedMinutes = 30,
                        subtasks = listOf(
                            SessionSubtask("s1", "박스 주문"),
                            SessionSubtask("s2", "업체 예약"),
                        ),
                    ),
                ),
            )
        }
        // 스냅샷 반영이 다루지 않는 두 축은 따로 착지한다.
        coVerify(exactly = 1) {
            repository.setEstimateAndReminder("p1", 30, "2026-09-10T09:00:00.000Z")
        }
        // 체크된 단계만 완료로 — 반영이 만든 행은 전부 active다.
        coVerify(exactly = 1) { repository.markDone(listOf("s1")) }
        coVerify { repository.chat("sess-1", "이사 준비하기 저장했어", any()) }
        assertThat(state.history).contains(ChatMessage.User("이사 준비하기 저장했어"))
        val saved = state.history.filterIsInstance<ChatMessage.SplitCard>().single { it.id == card.id }
        assertThat(saved.saved).isTrue()
    }

    @Test
    fun `saving a card with nothing checked marks nothing done`() {
        val (vm, card) = vmWithSplitCard()

        vm.handleIntent(ChatContract.Intent.SaveSplitCard(card.id))

        coVerify(exactly = 1) { repository.markDone(emptyList()) }
    }

    @Test
    fun `a saved card stays in the scrollback — the next split stacks a new card`() {
        val (vm, card) = vmWithSplitCard()
        vm.handleIntent(ChatContract.Intent.SaveSplitCard(card.id))
        coEvery { repository.chat(any(), any(), any()) } returns ChatOutcome.Success(
            splitTurn(parentTask(SessionSubtask("s1", "박스 사기"), SessionSubtask("s3", "짐 싸기"))),
        )

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비 더 쪼개줘"))

        val cards = state.history.filterIsInstance<ChatMessage.SplitCard>()
        assertThat(cards).hasSize(2)
        assertThat(cards.first().id).isEqualTo(card.id)
        assertThat(cards.first().saved).isTrue()
        assertThat(cards.first().subtasks.map { it.title })
            .containsExactly("박스 사기", "업체 예약").inOrder()
        assertThat(cards.last().saved).isFalse()
        assertThat(cards.last().subtasks.map { it.title })
            .containsExactly("박스 사기", "짐 싸기").inOrder()
    }
}
