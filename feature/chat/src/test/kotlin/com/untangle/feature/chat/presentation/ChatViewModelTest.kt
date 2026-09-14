package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.tti.TtiOutcome
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.core.common.ui.UiText
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.FakeConversationStore
import com.untangle.feature.chat.domain.model.ChangeType
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.ConversationKind
import com.untangle.feature.chat.domain.model.HomeSnapshot
import com.untangle.feature.chat.domain.model.ReportType
import com.untangle.feature.chat.domain.model.StoredMessage
import com.untangle.feature.chat.domain.model.Subtask
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.TurnOutcome
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.domain.repository.ReportRepository
import com.untangle.feature.chat.homeSnapshot
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.SubtaskUiState
import com.untangle.feature.chat.presentation.contract.state.TURN_RESULT_BASE
import com.untangle.feature.chat.presentation.contract.state.TaskUiState
import com.untangle.feature.chat.presentation.contract.state.resultId
import com.untangle.feature.chat.presentation.contract.state.toStored
import com.untangle.feature.chat.presentation.contract.state.toTask
import com.untangle.feature.chat.savedTodo
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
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
 * immediately. 대화 저장은 [FakeConversationStore]가 계약대로 흉내 내고, 화면은 그 창만 그린다.
 */
class ChatViewModelTest {

    private val repository: ChatRepository = mockk()
    private val reportRepository: ReportRepository = mockk(relaxed = true)
    private val analyticsHelper: AnalyticsHelper = mockk(relaxed = true)
    private val tti: TtiTracker = mockk(relaxed = true)
    private val store = FakeConversationStore()

    private val logged = mutableListOf<Pair<String, Map<String, Any?>>>()

    private fun events(name: String): List<Map<String, Any?>> =
        logged.filter { it.first == name }.map { it.second }

    // SavedStateHandle is Android-backed (Bundle) — a JVM test can only mock it.
    private val savedStateHandle: SavedStateHandle = mockk()

    private val remindAt = "2026-09-10T09:00:00.000Z"

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        logged.clear()
        every { analyticsHelper.logEvent(any(), any()) } answers {
            logged += firstArg<String>() to secondArg<Map<String, Any?>>()
        }
        every { savedStateHandle.get<Any>(any()) } returns null
        justRun { savedStateHandle.set(any(), any<Any>()) }
        coEvery { repository.homeSnapshot() } returns homeSnapshot()
        coEvery { repository.setOnboardingChatDone() } just Runs
        every { repository.observeConversation(any(), any()) } answers {
            store.observe(firstArg(), secondArg())
        }
        coEvery { repository.startConversation(any(), any()) } coAnswers {
            store.start(firstArg(), secondArg())
        }
        coEvery { repository.appendMessage(any(), any()) } coAnswers {
            store.append(firstArg(), secondArg())
        }
        coEvery { repository.updateMessage(any(), any(), any()) } coAnswers {
            store.update(firstArg(), secondArg(), thirdArg())
        }
        coEvery { repository.replaceMessage(any(), any(), any()) } coAnswers {
            store.replace(firstArg(), secondArg(), thirdArg())
        }
        coEvery { repository.setServerSession(any(), any()) } coAnswers {
            store.setServerSession(firstArg(), secondArg())
        }
        coEvery { repository.setTurnSeq(any(), any()) } coAnswers {
            store.setTurnSeq(firstArg(), secondArg())
        }
        coEvery { repository.createSession() } returns ChatOutcome.Success("sess-1")
        coEvery { repository.sessionTasks() } returns emptyList()
        coEvery { repository.applyTurn(any(), any(), any()) } returns emptyList()
        coEvery { repository.markDone(any()) } just Runs
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Chat("네, 알겠어요", emptyList()))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun vm() =
        ChatViewModel(repository, reportRepository, analyticsHelper, tti, savedStateHandle)

    private val state get() = latest!!.uiState.value
    private var latest: ChatViewModel? = null

    private fun startVm(): ChatViewModel = vm().also { latest = it }

    /** 일반 진입까지 마친 VM — 발화는 포인터가 선 대화에만 쓸 수 있다. */
    private fun openChat(): ChatViewModel = startVm().also { it.handleIntent(ChatContract.Intent.Enter()) }

    /**
     * 이 뒤로 VM이 SavedStateHandle에 **실제로 쓴** 값을 모으고, 돌려준 함수를 부르면 다음 VM이 그 값을
     * 읽는다 — 프로세스 데스 복원에선 ChatSheet의 rememberSaveable 가드도 함께 복원돼 Enter가 다시 오지 않는다.
     */
    private fun recordSavedState(): () -> Unit {
        val bundle = mutableMapOf<String, Any?>()
        every { savedStateHandle.set(any(), any<Any>()) } answers {
            bundle[firstArg<String>()] = secondArg<Any?>()
        }
        return { every { savedStateHandle.get<Any>(any()) } answers { bundle[firstArg<String>()] } }
    }

    private fun sessionTask(id: String, title: String = "일-$id"): Task =
        Task(id = id, title = title)

    private fun tasksTurn(vararg tasks: Task): ChatTurn.Tasks = ChatTurn.Tasks(
        outcome = TurnOutcome.DUMPED,
        message = "정리했어요",
        options = emptyList(),
        tasks = tasks.toList(),
        changes = tasks.associate { it.id to ChangeType.CREATED },
    )

    private fun parentTask(vararg subtasks: Subtask) = Task(
        id = "p1",
        title = "이사 준비",
        subtasks = if (subtasks.isEmpty()) {
            listOf(Subtask("s1", "박스 사기"), Subtask("s2", "업체 예약"))
        } else {
            subtasks.toList()
        },
    )

    private fun splitTurn(parent: Task = parentTask()) = ChatTurn.Tasks(
        outcome = TurnOutcome.SPLIT,
        message = "쪼갰어요",
        options = emptyList(),
        tasks = listOf(parent),
        changes = parent.subtasks.associate { it.id to ChangeType.CREATED },
    )

    /** Tasks 턴 하나로 목록을 세워 두고 다음 턴의 "불변"을 관찰 가능하게 만든다. */
    private fun vmWithList(): ChatViewModel {
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(tasksTurn(sessionTask("t1")))
        coEvery { repository.applyTurn(any(), any(), any()) } returns listOf(sessionTask("t1"))
        return openChat().also { it.handleIntent(ChatContract.Intent.SendTurn("이사 준비")) }
    }

    /** dumped 턴 한 번으로 카드를 세우고, 그 뒤의 턴은 평범한 대화로 돌려놓는다. */
    private fun vmWithDumpCard(onboarding: Boolean = false): Pair<ChatViewModel, MessageUiState.DumpCard> {
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(tasksTurn(sessionTask("t1"), sessionTask("t2")))
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(onboarding))
        vm.handleIntent(ChatContract.Intent.SendTurn("정리해줘"))
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Chat("네", emptyList()))
        return vm to state.history.filterIsInstance<MessageUiState.DumpCard>().single()
    }

    /** 목록에 없던 부모 — 매퍼가 발급한 id를 달고, 부모도 하위 단계와 함께 CREATED로 온다. */
    private fun newParentSplitTurn(parentId: String): ChatTurn.Tasks {
        val turn = splitTurn(
            Task(
                id = parentId,
                title = "보고서 쓰기",
                subtasks = listOf(Subtask("$parentId-s1", "자료 모으기"), Subtask("$parentId-s2", "초안 쓰기")),
            ),
        )
        return turn.copy(changes = turn.changes + (parentId to ChangeType.CREATED))
    }

    /** 쪼개기 턴 한 번으로 카드를 세우고, 그 뒤의 턴은 평범한 대화로 돌려놓는다. */
    private fun vmWithSplitCard(
        turn: ChatTurn.Tasks = splitTurn(),
    ): Pair<ChatViewModel, MessageUiState.SplitCard> {
        coEvery { repository.chat(any(), any(), any()) } returns ChatOutcome.Success(turn)
        val vm = openChat()
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비 쪼개줘"))
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Chat("네", emptyList()))
        return vm to state.history.filterIsInstance<MessageUiState.SplitCard>().single()
    }

    /** 목록에 이미 있는 "이사 준비"(예상 30분·알림)를 쪼갠 카드 — 서버는 두 축을 보낸 그대로 돌려준다. */
    private fun vmWithExistingParentSplit(): Pair<ChatViewModel, MessageUiState.SplitCard> {
        val onList = Task(id = "p1", title = "이사 준비", remindAt = remindAt, estimatedMinutes = 30)
        coEvery { repository.sessionTasks() } returns listOf(onList)
        return vmWithSplitCard(
            splitTurn(onList.copy(subtasks = listOf(Subtask("s1", "박스 사기"), Subtask("s2", "업체 예약")))),
        )
    }

    // ---- 온보딩 -----------------------------------------------------------------------------------

    @Test
    fun `onboarding enter seeds the greeting and the first question, burning the flag once`() {
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.Enter(onboarding = true))

        coVerify(exactly = 1) { repository.setOnboardingChatDone() }
        assertThat(state.onboarding).isTrue()
        assertThat(state.history).isEqualTo(onboardingGreetingHistory())
        assertThat(state.conversationId).isEqualTo(store.pointer(ConversationKind.ONBOARDING))
        assertThat(state.inputEnabled).isTrue()
        assertThat(state.homeCtaVisible).isFalse()
        assertThat(state.entryChips).isFalse()
    }

    @Test
    fun `onboarding enter seeds without waiting on the flag write`() {
        // 플래그 write를 영원히 매달아 둔다 — 진입 시드가 그것을 기다렸다면 빈 화면이 된다.
        coEvery { repository.setOnboardingChatDone() } coAnswers { awaitCancellation() }

        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(onboarding = true))

        assertThat(state.history).isEqualTo(onboardingGreetingHistory())
        coVerify(exactly = 0) { repository.homeSnapshot() }
    }

    @Test
    fun `onboarding enter survives a failing flag write and keeps the conversation usable`() {
        coEvery { repository.setOnboardingChatDone() } throws IllegalStateException("prefs down")

        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(onboarding = true))
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        assertThat(state.onboarding).isTrue()
        assertThat(state.history).contains(MessageUiState.User("이사 준비"))
        assertThat(state.history.last()).isEqualTo(MessageUiState.Ai("turn#1", "네, 알겠어요"))
    }

    @Test
    fun `an onboarding entry is not overwritten by a restored session's entry resolution`() {
        // 직전 세션이 **일반** 챗이었다면 복원된 SavedStateHandle의 온보딩 플래그가 false라, init의
        // 진입이 도는 중에 온보딩 진입이 들어온다 — 늦게 도착한 조회가 온보딩 화면에 닿으면 안 된다.
        every { savedStateHandle.get<Boolean>("chat.onboarding") } returns false
        val snapshot = CompletableDeferred<HomeSnapshot>()
        coEvery { repository.homeSnapshot() } coAnswers { snapshot.await() }

        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(onboarding = true))
        snapshot.complete(homeSnapshot(active = listOf(savedTodo("t1", title = "빨래"))))

        assertThat(state.onboarding).isTrue()
        assertThat(state.conversationId).isEqualTo(store.pointer(ConversationKind.ONBOARDING))
        assertThat(state.history).isEqualTo(onboardingGreetingHistory())
        assertThat(state.pickTargets).isEmpty()
        assertThat(state.entryChips).isFalse()
    }

    @Test
    fun `an onboarding turn retries once and lands the second answer`() {
        coEvery { repository.chat(any(), any(), any()) } returnsMany listOf(
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable),
            ChatOutcome.Success(ChatTurn.Chat("됐어요", emptyList())),
        )
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(onboarding = true))

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        coVerify(exactly = 2) { repository.chat(any(), any(), any()) }
        assertThat(state.history.last()).isEqualTo(MessageUiState.Ai("turn#1", "됐어요"))
        assertThat(state.homeCtaVisible).isFalse()
    }

    @Test
    fun `an onboarding turn that fails twice reports once and opens the way home`() = runTest {
        // 강제 시트에 나갈 문이 하나도 없으면 AI가 계속 실패하는 사용자는 홈에 도달할 수 없다.
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable)
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(onboarding = true))

        vm.sideEffect.test {
            vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

            coVerify(exactly = 2) { repository.chat(any(), any(), any()) }
            assertThat(awaitItem()).isInstanceOf(ChatContract.SideEffect.ShowMessage::class.java)
            expectNoEvents()
        }
        assertThat(events("chat_ai_failed")).hasSize(1)
        assertThat(state.messages.last()).isEqualTo(MessageUiState.HomeCta)
        // 다시 적어 보는 것이 그 상황의 유일한 회복 수단이다 — 입력은 열어 둔다.
        assertThat(state.inputEnabled).isTrue()
    }

    @Test
    fun `the way home closes again once the next try lands`() {
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable)
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(onboarding = true))
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        assertThat(state.onboardingStuck).isTrue()
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Chat("됐어요", emptyList()))

        vm.handleIntent(ChatContract.Intent.SendTurn("다시 적을게요"))

        assertThat(state.onboardingStuck).isFalse()
        assertThat(state.messages).doesNotContain(MessageUiState.HomeCta)
    }

    @Test
    fun `a regular turn failure opens no way home — the sheet has a close of its own`() {
        val vm = vmWithList()
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable)

        vm.handleIntent(ChatContract.Intent.SendTurn("음"))

        assertThat(state.homeCtaVisible).isFalse()
    }

    @Test
    fun `saving in onboarding ends the conversation with the completion line and the CTA`() {
        val (vm, card) = vmWithDumpCard(onboarding = true)

        vm.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))

        coVerify { repository.applyTurn("sess-1", emptyList(), listOf(sessionTask("t1"), sessionTask("t2"))) }
        assertThat(state.onboardingDone).isTrue()
        assertThat(state.history.last()).isEqualTo(MessageUiState.Ai(ONB_DONE_ID, ONB_DONE_TEXT))
        assertThat(state.messages.last()).isEqualTo(MessageUiState.HomeCta)
        // 완주 CTA가 뜬 뒤엔 입력이 잠긴다 — 온보딩 세션 안에서 새 대화가 시작되면 안 된다.
        assertThat(state.inputEnabled).isFalse()
    }

    @Test
    fun `the onboarding save says nothing more to the assistant`() {
        val (vm, card) = vmWithDumpCard(onboarding = true)

        vm.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))

        // 첫 턴 하나뿐 — 완주 문구 뒤에 AI 턴이 더 붙으면 작별 인사가 스크롤백에 파묻힌다.
        coVerify(exactly = 1) { repository.chat(any(), any(), any()) }
        assertThat(state.history.filterIsInstance<MessageUiState.User>())
            .containsExactly(MessageUiState.User("정리해줘"))
    }

    @Test
    fun `a second card save neither repeats the completion line nor re-opens the input`() {
        val (vm, card) = vmWithDumpCard(onboarding = true)
        vm.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))

        vm.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))

        assertThat(state.history.count { it == MessageUiState.Ai(ONB_DONE_ID, ONB_DONE_TEXT) }).isEqualTo(1)
        assertThat(state.inputEnabled).isFalse()
    }

    @Test
    fun `a regular save keeps the conversation going and locks nothing`() {
        val (vm, card) = vmWithDumpCard()

        vm.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))

        assertThat(state.onboardingDone).isFalse()
        assertThat(state.inputEnabled).isTrue()
        assertThat(state.messages).doesNotContain(MessageUiState.HomeCta)
        assertThat(state.history).doesNotContain(MessageUiState.Ai(ONB_DONE_ID, ONB_DONE_TEXT))
    }

    @Test
    fun `onboarding is stored as its own conversation and the regular chat never shows it`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(onboarding = true))
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        val onboardingId = store.pointer(ConversationKind.ONBOARDING)!!

        vm.handleIntent(ChatContract.Intent.Enter())

        assertThat(store.messages(onboardingId)).contains(MessageUiState.User("이사 준비"))
        assertThat(state.onboarding).isFalse()
        assertThat(state.conversationId).isEqualTo(store.pointer(ConversationKind.CHAT))
        assertThat(state.history).isEqualTo(greetingHistory())
    }

    @Test
    fun `a finished onboarding comes back finished after process death`() {
        val restore = recordSavedState()
        val (vm, card) = vmWithDumpCard(onboarding = true)
        vm.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))
        restore()

        startVm()

        assertThat(state.onboarding).isTrue()
        assertThat(state.onboardingDone).isTrue()
        assertThat(state.messages.last()).isEqualTo(MessageUiState.HomeCta)
        assertThat(state.inputEnabled).isFalse()
        assertThat(state.history.filterIsInstance<MessageUiState.DumpCard>().single().saved).isTrue()
    }

    @Test
    fun `the onboarding funnel separates entering from finishing`() {
        val (vm, card) = vmWithDumpCard(onboarding = true)

        assertThat(events("onboarding_chat_entered")).hasSize(1)
        assertThat(events("onboarding_completed")).isEmpty()

        vm.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))
        vm.handleIntent(ChatContract.Intent.GoHome)

        // 저장한 두 가지가 그대로 완주 지표의 분자가 된다.
        assertThat(events("onboarding_completed").single()["saved_count"]).isEqualTo(2)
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

    // ---- 대화 턴 ---------------------------------------------------------------------------------

    @Test
    fun `a sent turn posts the user bubble and waits with a typing indicator`() {
        val gate = CompletableDeferred<ChatOutcome<ChatTurn>>()
        coEvery { repository.chat(any(), any(), any()) } coAnswers { gate.await() }
        val vm = openChat()

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        assertThat(state.history).contains(MessageUiState.User("이사 준비"))
        assertThat(state.messages.last()).isEqualTo(MessageUiState.Typing)
        // 타이핑은 live 마커다 — 저장된 전사에는 없다.
        assertThat(state.history).doesNotContain(MessageUiState.Typing)
    }

    @Test
    fun `the first turn opens a session and the next one reuses it`() {
        val vm = openChat()

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        vm.handleIntent(ChatContract.Intent.SendTurn("하나 더"))

        coVerify(exactly = 1) { repository.createSession() }
        coVerify(exactly = 2) { repository.chat("sess-1", any(), any()) }
    }

    @Test
    fun `the turn carries the snapshot taken at send time`() {
        val snapshot = listOf(sessionTask("t1"))
        coEvery { repository.sessionTasks() } returns snapshot
        val vm = openChat()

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
        val vm = openChat()

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        coVerify { repository.applyTurn("sess-1", snapshot, listOf(sessionTask("t2"))) }
        assertThat(state.sessionTasks).isEqualTo(applied)
        assertThat(state.history.last()).isEqualTo(MessageUiState.Ai("turn#1", "정리했어요"))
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

        assertThat(state.history.last()).isEqualTo(MessageUiState.Ai("turn#2", UNKNOWN_TURN_TEXT))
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
    fun `after the session expires the next turn opens a new one and carries on in the same conversation`() {
        coEvery { repository.createSession() } returnsMany listOf(
            ChatOutcome.Success("sess-1"),
            ChatOutcome.Success("sess-2"),
        )
        val vm = openChat()
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        val conversationId = state.conversationId
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.NotFound)
        vm.handleIntent(ChatContract.Intent.SendTurn("음"))
        assertThat(state.aiSessionId).isNull()
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Chat("다시 이어갈게요", emptyList()))

        vm.handleIntent(ChatContract.Intent.SendTurn("다시"))

        coVerify { repository.chat("sess-2", "다시", any()) }
        assertThat(state.aiSessionId).isEqualTo("sess-2")
        assertThat(state.conversationId).isEqualTo(conversationId)
        assertThat(store.conversationIds(ConversationKind.CHAT)).hasSize(1)
        assertThat(state.history.filterIsInstance<MessageUiState.User>().map { it.text })
            .containsExactly("이사 준비", "음", "다시").inOrder()
    }

    @Test
    fun `a quota-exceeded turn still reaches the user`() = runTest {
        // 문구 분기 자체는 단언할 수 없다 — 라이브러리 유닛 테스트에서 R.string.*은 전부 0이라
        // 할당량 문구와 다른 문구가 같은 UiText.Res(0)으로 보인다(#227).
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.TooManyRequests, quotaExceeded = true)
        val vm = openChat()

        vm.sideEffect.test {
            vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

            val effect = awaitItem() as ChatContract.SideEffect.ShowMessage
            assertThat(effect.message).isInstanceOf(UiText.Res::class.java)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a turn sent while thinking is ignored`() {
        val gate = CompletableDeferred<ChatOutcome<ChatTurn>>()
        coEvery { repository.chat(any(), any(), any()) } coAnswers { gate.await() }
        val vm = openChat()

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        vm.handleIntent(ChatContract.Intent.SendTurn("또 있어요"))

        coVerify(exactly = 1) { repository.chat(any(), any(), any()) }
    }

    @Test
    fun `a late answer lands in the conversation it was sent from, never in the next one`() {
        val gate = CompletableDeferred<ChatOutcome<ChatTurn>>()
        coEvery { repository.chat(any(), any(), any()) } coAnswers { gate.await() }
        val vm = openChat()
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        val chatId = state.conversationId!!

        vm.handleIntent(ChatContract.Intent.Enter(onboarding = true))
        gate.complete(ChatOutcome.Success(ChatTurn.Chat("늦은 답", listOf("오늘", "내일"))))

        assertThat(store.messages(chatId).last()).isEqualTo(MessageUiState.Ai("turn#1", "늦은 답"))
        assertThat(state.history).isEqualTo(onboardingGreetingHistory())
        assertThat(state.options).isEmpty()
    }

    @Test
    fun `an AI failure is bucketed, not carried as a message`() {
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable)
        val vm = openChat()

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        val failure = events("chat_ai_failed").single()
        assertThat(failure["onboarding"]).isEqualTo(false)
        assertThat(failure["status"]).isEqualTo("server_error")
        assertThat(failure["http_code"]).isEqualTo(503L)
    }

    @Test
    fun `a successful AI turn opens and closes exactly one trace`() {
        val vm = openChat()

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        verify(exactly = 1) { tti.start("chat:turn") }
        verify(exactly = 1) { tti.end("chat:turn", TtiOutcome.SUCCESS) }
    }

    @Test
    fun `a failed AI turn closes the trace as a failure`() {
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable)
        val vm = openChat()

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        verify(exactly = 1) { tti.start("chat:turn") }
        verify(exactly = 1) { tti.end("chat:turn", TtiOutcome.FAILURE) }
    }

    @Test
    fun `the open reclaims a turn left behind by the previous open`() {
        startVm().handleIntent(ChatContract.Intent.Enter())

        verify(exactly = 1) { tti.cancelAll() }
    }

    // ---- 피드백 · 신고 -----------------------------------------------------------------------------

    private val liveResultId: String get() = resultId(TURN_RESULT_BASE, state.turnSeq)

    @Test
    fun `report targets the turn-scoped result id and flags that line in the submitted transcript`() {
        val vm = openChat()
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        val targetId = liveResultId

        vm.handleIntent(ChatContract.Intent.ReportMessage(targetId))
        assertThat(state.reportTargetId).isEqualTo(targetId)
        vm.handleIntent(ChatContract.Intent.SubmitReport(typeIndex = 0, detailText = "이상해요"))

        val sessionText = slot<String>()
        coVerify(exactly = 1) { reportRepository.submit(any(), capture(sessionText), any(), "이상해요") }
        assertThat(sessionText.captured).contains("[신고 대상] AI: 네, 알겠어요")
        assertThat(state.reportTargetId).isNull()
    }

    /**
     * 신고의 correlation id는 **서버 AI 세션 id**여야 한다 — 클라이언트가 만든 uuid를 보내면 서버가
     * `404 ai session not found`로 모든 신고를 거절한다.
     */
    @Test
    fun `report submits the server AI session id and marks the message on success`() {
        coEvery { reportRepository.submit(any(), any(), any(), any()) } returns true
        val vm = openChat()
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        val targetId = liveResultId

        vm.handleIntent(ChatContract.Intent.ReportMessage(targetId))
        vm.handleIntent(ChatContract.Intent.SubmitReport(typeIndex = 0, detailText = null))

        coVerify(exactly = 1) { reportRepository.submit("sess-1", any(), any(), any()) }
        assertThat(state.reportedIds).contains(targetId)
    }

    /**
     * 세부 입력이 없으면 VM은 **빈 content**를 넘기고 폴백은 repository가 wire 코드로 채운다 —
     * 한국어 사유 라벨을 여기서 실으면 payload가 기기 언어를 따라 흔들린다.
     */
    @Test
    fun `a report without detail text submits empty content instead of a localized reason label`() {
        coEvery { reportRepository.submit(any(), any(), any(), any()) } returns true
        val vm = openChat()
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        vm.handleIntent(ChatContract.Intent.ReportMessage(liveResultId))
        vm.handleIntent(ChatContract.Intent.SubmitReport(typeIndex = 3, detailText = null))

        coVerify(exactly = 1) { reportRepository.submit(any(), any(), ReportType.OTHER, "") }
    }

    @Test
    fun `a rejected report leaves the message unmarked`() {
        coEvery { reportRepository.submit(any(), any(), any(), any()) } returns false
        val vm = openChat()
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        val targetId = liveResultId

        vm.handleIntent(ChatContract.Intent.ReportMessage(targetId))
        vm.handleIntent(ChatContract.Intent.SubmitReport(typeIndex = 0, detailText = null))

        assertThat(state.reportedIds).isEmpty()
        assertThat(state.reportTargetId).isNull()
    }

    @Test
    fun `the feedback marks stay on their line as the conversation moves on`() {
        coEvery { reportRepository.submit(any(), any(), any(), any()) } returns true
        val vm = openChat()
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        val targetId = liveResultId
        vm.handleIntent(ChatContract.Intent.ThumbsUp(targetId))
        vm.handleIntent(ChatContract.Intent.ReportMessage(targetId))
        vm.handleIntent(ChatContract.Intent.SubmitReport(typeIndex = 0, detailText = null))

        vm.handleIntent(ChatContract.Intent.SendTurn("하나 더"))

        assertThat(liveResultId).isNotEqualTo(targetId)
        assertThat(state.thumbsUpIds).containsExactly(targetId)
        assertThat(state.reportedIds).containsExactly(targetId)
    }

    // ---- 저장된 대화 · 진입 -------------------------------------------------------------------------

    @Test
    fun `a process-death restore picks the stored conversation back up and numbers the next turn after it`() {
        val restore = recordSavedState()
        openChat().handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        restore()

        val vm = startVm()

        assertThat(state.history).containsExactly(
            MessageUiState.Ai(GREETING_ID, GREETING_TEXT),
            MessageUiState.User("이사 준비"),
            MessageUiState.Ai("turn#1", "네, 알겠어요"),
        ).inOrder()
        assertThat(state.aiSessionId).isEqualTo("sess-1")
        assertThat(state.resumed).isTrue()

        vm.handleIntent(ChatContract.Intent.SendTurn("하나 더"))

        // 턴 번호는 포인터에 산다 — 0부터 다시 세면 새 결과 버블이 복원된 turn#1과 겹친다.
        assertThat(state.history.last()).isEqualTo(MessageUiState.Ai("turn#2", "네, 알겠어요"))
        coVerify(exactly = 1) { repository.createSession() }
    }

    @Test
    fun `an entry with a stored conversation continues it instead of greeting again`() {
        store.start(
            ConversationKind.CHAT,
            listOf(
                MessageUiState.User("이사 준비").toStored(),
                MessageUiState.Ai("turn#4", "어떤 것부터 할까요?").toStored(),
            ),
        )

        startVm().handleIntent(ChatContract.Intent.Enter())

        assertThat(state.history).containsExactly(
            MessageUiState.User("이사 준비"),
            MessageUiState.Ai("turn#4", "어떤 것부터 할까요?"),
        ).inOrder()
        // 이어보기 대화 뒤에 인사·진입 칩이 다시 붙으면 안 된다.
        assertThat(state.entryChips).isFalse()
        assertThat(state.resumed).isTrue()
        coVerify(exactly = 0) { repository.startConversation(any(), any()) }
    }

    @Test
    fun `an entry with nothing stored starts a conversation on the greeting with today's split targets`() {
        coEvery { repository.homeSnapshot() } returns homeSnapshot(active = listOf(savedTodo("t1")))

        startVm().handleIntent(ChatContract.Intent.Enter())

        assertThat(state.conversationId).isEqualTo(store.pointer(ConversationKind.CHAT))
        assertThat(state.history).containsExactly(MessageUiState.Ai(GREETING_ID, GREETING_TEXT))
        assertThat(state.pickTargets).containsExactly(savedTodo("t1"))
        assertThat(state.entryChips).isTrue()
        assertThat(state.resumed).isFalse()
    }

    @Test
    fun `everything on the transcript is stored, cards included`() {
        val (_, card) = vmWithDumpCard()

        assertThat(state.history).containsExactly(
            MessageUiState.Ai(GREETING_ID, GREETING_TEXT),
            MessageUiState.User("정리해줘"),
            MessageUiState.Ai("turn#1", "정리했어요"),
            card,
        ).inOrder()
    }

    @Test
    fun `a card and its checks come back as they were when the conversation is opened again`() {
        val (vm, card) = vmWithDumpCard()
        vm.handleIntent(ChatContract.Intent.ToggleDumpItem(card.id, "t2"))

        startVm().handleIntent(ChatContract.Intent.Enter())

        val restored = state.history.filterIsInstance<MessageUiState.DumpCard>().single()
        assertThat(restored.id).isEqualTo(card.id)
        assertThat(restored.checked).containsExactly("t1")
        assertThat(restored.sessionId).isEqualTo("sess-1")
    }

    @Test
    fun `a restored draft saves under the session that made it even after that session expired`() {
        coEvery { repository.createSession() } returnsMany listOf(
            ChatOutcome.Success("sess-1"),
            ChatOutcome.Success("sess-2"),
        )
        val (vm, card) = vmWithDumpCard()
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.NotFound)
        vm.handleIntent(ChatContract.Intent.SendTurn("음"))
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Chat("네", emptyList()))
        val reopened = startVm().also { it.handleIntent(ChatContract.Intent.Enter()) }
        assertThat(state.aiSessionId).isNull()

        reopened.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))

        coVerify { repository.applyTurn("sess-1", emptyList(), listOf(sessionTask("t1"), sessionTask("t2"))) }
        assertThat(state.history.filterIsInstance<MessageUiState.DumpCard>().single().saved).isTrue()
    }

    @Test
    fun `re-entering a live conversation neither restarts nor re-greets it`() {
        val vm = openChat()
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        val before = state.history

        vm.handleIntent(ChatContract.Intent.Enter())

        assertThat(state.history).isEqualTo(before)
        coVerify(exactly = 1) { repository.startConversation(any(), any()) }
        coVerify(exactly = 1) { repository.homeSnapshot() }
    }

    @Test
    fun `re-entering while the chips are up reads the split targets again`() {
        val vm = openChat()
        coEvery { repository.homeSnapshot() } returns homeSnapshot(active = listOf(savedTodo("t9")))

        vm.handleIntent(ChatContract.Intent.Enter())

        assertThat(state.pickTargets).containsExactly(savedTodo("t9"))
        coVerify(exactly = 1) { repository.startConversation(any(), any()) }
    }

    @Test
    fun `reaching the top loads another page until nothing is left`() {
        val total = 2 * TRANSCRIPT_PAGE_SIZE + 10
        store.start(ConversationKind.CHAT, List(total) { MessageUiState.User("m$it").toStored() })
        val vm = openChat()
        assertThat(state.history).hasSize(TRANSCRIPT_PAGE_SIZE)
        assertThat(state.history.first()).isEqualTo(MessageUiState.User("m${total - TRANSCRIPT_PAGE_SIZE}"))
        assertThat(state.historySeqs.first()).isEqualTo(total - TRANSCRIPT_PAGE_SIZE)
        assertThat(state.hasMore).isTrue()

        vm.handleIntent(ChatContract.Intent.LoadMore)
        assertThat(state.history).hasSize(2 * TRANSCRIPT_PAGE_SIZE)

        vm.handleIntent(ChatContract.Intent.LoadMore)
        assertThat(state.history).hasSize(total)
        assertThat(state.hasMore).isFalse()

        // 더 불러올 것이 없으면 창을 늘리지 않는다.
        vm.handleIntent(ChatContract.Intent.LoadMore)
        verify(exactly = 0) { repository.observeConversation(any(), 4 * TRANSCRIPT_PAGE_SIZE) }
    }

    @Test
    fun `a row that cannot be read is skipped and the rest keep their list keys`() {
        store.start(
            ConversationKind.CHAT,
            listOf(
                MessageUiState.User("이사 준비").toStored(),
                StoredMessage(messageId = "", payload = "{broken"),
                MessageUiState.Ai("turn#1", "네").toStored(),
            ),
        )

        openChat()

        assertThat(state.history)
            .containsExactly(MessageUiState.User("이사 준비"), MessageUiState.Ai("turn#1", "네")).inOrder()
        assertThat(state.historySeqs).containsExactly(0, 2).inOrder()
    }

    @Test
    fun `the home card's split turn waits until the conversation is ready`() {
        val ready = CompletableDeferred<Unit>()
        coEvery { repository.startConversation(any(), any()) } coAnswers {
            ready.await()
            store.start(firstArg(), secondArg())
        }
        coEvery { repository.getSplitTargetTitle("task-9") } returns "이사 준비"
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.Enter())
        vm.handleIntent(ChatContract.Intent.EnterSplitTarget("task-9"))
        coVerify(exactly = 0) { repository.chat(any(), any(), any()) }
        ready.complete(Unit)

        coVerify { repository.chat("sess-1", "이사 준비 쪼개줘", any()) }
        assertThat(state.history.first()).isEqualTo(MessageUiState.Ai(GREETING_ID, GREETING_TEXT))
        assertThat(state.history).contains(MessageUiState.User("이사 준비 쪼개줘"))
    }

    // ---- 카드 · 칩 · 되돌리기 ------------------------------------------------------------------------

    @Test
    fun `a dumped turn quietly applies the edits and cards the new items, all checked`() {
        val snapshot = listOf(sessionTask("t1"))
        coEvery { repository.sessionTasks() } returns snapshot
        coEvery { repository.chat(any(), any(), any()) } returns ChatOutcome.Success(
            tasksTurn(sessionTask("t1"), sessionTask("t2"))
                .copy(changes = mapOf("t1" to ChangeType.EDITED, "t2" to ChangeType.CREATED)),
        )
        val vm = openChat()

        vm.handleIntent(ChatContract.Intent.SendTurn("정리해줘"))

        // 새로 만든 t2는 기기에 없다 — 카드에서 고른 것만 나중에 저장된다.
        coVerify { repository.applyTurn("sess-1", snapshot, listOf(sessionTask("t1"))) }
        val card = state.history.filterIsInstance<MessageUiState.DumpCard>().single()
        assertThat(card.items.map { it.id }).containsExactly("t2")
        assertThat(card.checked).containsExactly("t2")
        assertThat(card.saved).isFalse()
        assertThat(card.sessionId).isEqualTo("sess-1")
    }

    @Test
    fun `a dumped turn that created nothing shows no card at all`() {
        coEvery { repository.chat(any(), any(), any()) } returns ChatOutcome.Success(
            tasksTurn(sessionTask("t1")).copy(changes = mapOf("t1" to ChangeType.EDITED)),
        )
        val vm = openChat()

        vm.handleIntent(ChatContract.Intent.SendTurn("정리해줘"))

        assertThat(state.history.filterIsInstance<MessageUiState.DumpCard>()).isEmpty()
        assertThat(state.history.last()).isEqualTo(MessageUiState.Ai("turn#1", "정리했어요"))
    }

    @Test
    fun `saving a dump card writes only the checked items and tells the assistant so`() {
        val (vm, card) = vmWithDumpCard()

        vm.handleIntent(ChatContract.Intent.ToggleDumpItem(card.id, "t2"))
        vm.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))

        coVerify { repository.applyTurn("sess-1", emptyList(), listOf(sessionTask("t1"))) }
        coVerify { repository.chat("sess-1", "일-t1 저장했어", any()) }
        assertThat(state.history).contains(MessageUiState.User("일-t1 저장했어"))
        val saved = state.history.filterIsInstance<MessageUiState.DumpCard>().single { it.id == card.id }
        assertThat(saved.saved).isTrue()
    }

    @Test
    fun `saving a dump card hands over each picked task with its estimate and reminder`() {
        coEvery { repository.chat(any(), any(), any()) } returns ChatOutcome.Success(
            tasksTurn(Task(id = "t1", title = "장보기", remindAt = remindAt, estimatedMinutes = 25)),
        )
        val vm = openChat()
        vm.handleIntent(ChatContract.Intent.SendTurn("정리해줘"))
        val card = state.history.filterIsInstance<MessageUiState.DumpCard>().single()

        vm.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))

        // 카드에 보인 소요 시간·알림이 그대로 기기로 간다 — 빠지면 홈엔 시간 없는 할 일이 생긴다.
        coVerify {
            repository.applyTurn(
                "sess-1",
                emptyList(),
                listOf(Task(id = "t1", title = "장보기", remindAt = remindAt, estimatedMinutes = 25)),
            )
        }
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
    fun `a second save tap while the write is in flight does not save twice`() {
        // 저장 CTA엔 디바운스가 없고 카드의 saved 표시는 write가 **반환된 뒤에야** 선다.
        val gate = CompletableDeferred<Unit>()
        val (vm, card) = vmWithDumpCard()
        coEvery { repository.applyTurn(any(), any(), any()) } coAnswers {
            gate.await()
            emptyList()
        }

        vm.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))
        vm.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))
        gate.complete(Unit)

        coVerify(exactly = 1) {
            repository.applyTurn("sess-1", emptyList(), listOf(sessionTask("t1"), sessionTask("t2")))
        }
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
        // 목록에 있던 부모 — 보낸 값이 저장의 기준선이 된다.
        assertThat(card.baseline).isEqualTo(TaskUiState("p1", "일-p1"))
    }

    @Test
    fun `splitting the same parent again replaces its card instead of stacking a second one`() {
        val (vm, _) = vmWithSplitCard()
        coEvery { repository.chat(any(), any(), any()) } returns ChatOutcome.Success(
            splitTurn(parentTask(Subtask("s1", "박스 사기"), Subtask("s3", "짐 싸기"))),
        )

        vm.handleIntent(ChatContract.Intent.SendTurn("더 쪼개줘"))

        val card = state.history.filterIsInstance<MessageUiState.SplitCard>().single()
        assertThat(card.subtasks.map { it.title }).containsExactly("박스 사기", "짐 싸기").inOrder()
    }

    @Test
    fun `answering an option clears the options so the pills leave with the answer`() {
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Chat("어떤 게 급한가요?", listOf("오늘", "내일")))
        val vm = openChat()
        vm.handleIntent(ChatContract.Intent.SendTurn("음"))
        assertThat(state.options).isNotEmpty()
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Chat("알겠어요", emptyList()))

        vm.handleIntent(ChatContract.Intent.SendTurn("오늘"))

        assertThat(state.options).isEmpty()
        assertThat(state.history).contains(MessageUiState.User("오늘"))
    }

    @Test
    fun `a fresh session opens on the greeting with the chips up`() {
        coEvery { repository.homeSnapshot() } returns homeSnapshot(active = listOf(savedTodo("t1")))

        startVm().handleIntent(ChatContract.Intent.Enter())

        assertThat(state.history.first()).isEqualTo(MessageUiState.Ai(GREETING_ID, GREETING_TEXT))
        assertThat(state.entryChips).isTrue()
        assertThat(state.splitChipVisible).isTrue()
        assertThat(state.undoVisible).isFalse()
    }

    @Test
    fun `an empty day hides the split chip because there is nothing to break down`() {
        startVm().handleIntent(ChatContract.Intent.Enter())

        assertThat(state.entryChips).isTrue()
        assertThat(state.splitChipVisible).isFalse()
    }

    @Test
    fun `the dump chip trades the greeting for one of the three guidance lines`() {
        val vm = openChat()

        vm.handleIntent(ChatContract.Intent.TapDumpChip(introIndex = 1))

        assertThat(state.entryChips).isFalse()
        assertThat(state.history).doesNotContain(MessageUiState.Ai(GREETING_ID, GREETING_TEXT))
        assertThat(state.history.last()).isEqualTo(MessageUiState.Ai(DUMP_INTRO_ID, DUMP_INTROS[1]))
    }

    @Test
    fun `the split chip asks its question and lists today's active tasks`() {
        coEvery { repository.homeSnapshot() } returns homeSnapshot(active = listOf(savedTodo("t1")))
        val vm = openChat()

        vm.handleIntent(ChatContract.Intent.TapSplitChip)

        assertThat(state.entryChips).isFalse()
        assertThat(state.history).doesNotContain(MessageUiState.Ai(GREETING_ID, GREETING_TEXT))
        assertThat(state.history.last())
            .isEqualTo(MessageUiState.Ai(SPLIT_INTRO_ID, SPLIT_INTRO_TEXT))
        assertThat(state.splitCandidates).containsExactly(savedTodo("t1"))
    }

    @Test
    fun `typing without picking a chip only drops the chips, keeping the greeting`() {
        val vm = openChat()

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        assertThat(state.entryChips).isFalse()
        assertThat(state.splitCandidates).isNull()
        assertThat(state.history).contains(MessageUiState.Ai(GREETING_ID, GREETING_TEXT))
        assertThat(state.history).contains(MessageUiState.User("이사 준비"))
        assertThat(state.undoVisible).isTrue()
    }

    @Test
    fun `the restart is asked for first and cancelling leaves the conversation alone`() {
        val vm = openChat()
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        val before = state.history

        vm.handleIntent(ChatContract.Intent.RequestRestart)
        assertThat(state.restartDialog).isTrue()
        vm.handleIntent(ChatContract.Intent.DismissRestart)

        assertThat(state.restartDialog).isFalse()
        assertThat(state.history).isEqualTo(before)
        assertThat(store.conversationIds(ConversationKind.CHAT)).hasSize(1)
    }

    @Test
    fun `confirming the restart moves to a new conversation behind a system line and keeps the old one`() {
        val vm = openChat()
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        val oldId = state.conversationId!!
        vm.handleIntent(ChatContract.Intent.ThumbsUp(liveResultId))
        vm.handleIntent(ChatContract.Intent.RequestRestart)

        vm.handleIntent(ChatContract.Intent.ConfirmRestart)

        assertThat(state.restartDialog).isFalse()
        assertThat(state.conversationId).isNotEqualTo(oldId)
        assertThat(state.history).containsExactly(
            MessageUiState.System(RESTART_NOTICE),
            MessageUiState.Ai(GREETING_ID, GREETING_TEXT),
        ).inOrder()
        assertThat(state.aiSessionId).isNull()
        assertThat(state.entryChips).isTrue()
        assertThat(state.undoVisible).isFalse()
        // 새 대화의 turn#1은 옛 대화의 것과 id가 같다 — 피드백 표시가 따라오면 유령 표시다.
        assertThat(state.thumbsUpIds).isEmpty()
        assertThat(store.messages(oldId)).contains(MessageUiState.User("이사 준비"))
    }

    @Test
    fun `the restart is ignored while the turn is still in flight`() {
        val gate = CompletableDeferred<ChatOutcome<ChatTurn>>()
        coEvery { repository.chat(any(), any(), any()) } coAnswers { gate.await() }
        val vm = openChat()
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        vm.handleIntent(ChatContract.Intent.ConfirmRestart)

        // 진입이 세운 대화 하나뿐이다.
        coVerify(exactly = 1) { repository.startConversation(any(), any()) }
        assertThat(state.thinking).isTrue()
        assertThat(state.history).contains(MessageUiState.User("이사 준비"))
    }

    @Test
    fun `regenerating a split card asks for a finer break-down of the same parent`() {
        val (vm, card) = vmWithSplitCard()

        vm.handleIntent(ChatContract.Intent.RegenerateSplit(card.id))

        coVerify { repository.chat("sess-1", "이사 준비 더 쪼개줘", any()) }
    }

    /** 시트가 확정한 값 — 제목·소요시간·알림·하위 목록을 통째로 되밀어 준다. */
    private fun editIntent(card: MessageUiState.SplitCard) = ChatContract.Intent.EditSplitCard(
        cardId = card.id,
        parent = card.parent.copy(
            title = "이사 준비하기",
            description = "주말까지",
            estimatedMinutes = 30,
            remindAt = remindAt,
        ),
        subtasks = listOf(
            SubtaskUiState("s1", "박스 주문", isDone = true),
            SubtaskUiState("s2", "업체 예약"),
        ),
    )

    @Test
    fun `the edit sheet only redraws the card draft — nothing goes to the server or the task list`() {
        val (vm, card) = vmWithSplitCard()

        vm.handleIntent(editIntent(card))

        // 첫 쪼개기 턴 1회뿐 — 초안 편집은 서버로도 할 일 목록으로도 가지 않는다.
        coVerify(exactly = 1) { repository.applyTurn(any(), any(), any()) }
        coVerify(exactly = 1) { repository.chat(any(), any(), any()) }
        val edited = state.history.filterIsInstance<MessageUiState.SplitCard>().single()
        assertThat(edited.id).isEqualTo(card.id)
        assertThat(edited.parent.title).isEqualTo("이사 준비하기")
        assertThat(edited.parent.estimatedMinutes).isEqualTo(30)
        assertThat(edited.parent.remindAt).isEqualTo(remindAt)
        assertThat(edited.subtasks.map { it.title }).containsExactly("박스 주문", "업체 예약").inOrder()
        assertThat(edited.saved).isFalse()
    }

    @Test
    fun `saving a split card applies the edited parent with its steps and says so`() {
        val (vm, card) = vmWithSplitCard()
        vm.handleIntent(editIntent(card))

        vm.handleIntent(ChatContract.Intent.SaveSplitCard(card.id))

        // 두 단계 — 반영이 네 축을 함께 쓰고(새 부모라 기준선이 없다), 그 행이 선 뒤에야 체크된 단계를 완료로 돌린다.
        coVerifyOrder {
            repository.applyTurn(
                "sess-1",
                emptyList(),
                listOf(
                    Task(
                        id = "p1",
                        title = "이사 준비하기",
                        description = "주말까지",
                        remindAt = remindAt,
                        estimatedMinutes = 30,
                        subtasks = listOf(
                            Subtask("s1", "박스 주문"),
                            Subtask("s2", "업체 예약"),
                        ),
                    ),
                ),
            )
            repository.markDone(listOf("s1"))
        }
        coVerify { repository.chat("sess-1", "이사 준비하기 저장했어", any()) }
        assertThat(state.history).contains(MessageUiState.User("이사 준비하기 저장했어"))
        val saved = state.history.filterIsInstance<MessageUiState.SplitCard>().single { it.id == card.id }
        assertThat(saved.saved).isTrue()
    }

    @Test
    fun `saving a split of a task already on the list hands over what was sent as the baseline`() {
        val (vm, card) = vmWithExistingParentSplit()

        vm.handleIntent(ChatContract.Intent.SaveSplitCard(card.id))

        // 기준선이 두 축까지 실어야 초안 뒤 할 일 화면에서 고친 소요 시간·알림을 반영 경로의 D8이 지킨다.
        coVerify {
            repository.applyTurn(
                "sess-1",
                listOf(Task(id = "p1", title = "이사 준비", remindAt = remindAt, estimatedMinutes = 30)),
                listOf(card.toTask()),
            )
        }
    }

    @Test
    fun `an estimate changed on the card goes out against the sent baseline for a task already on the list`() {
        val (vm, card) = vmWithExistingParentSplit()
        vm.handleIntent(
            ChatContract.Intent.EditSplitCard(card.id, card.parent.copy(estimatedMinutes = 45), card.subtasks),
        )

        vm.handleIntent(ChatContract.Intent.SaveSplitCard(card.id))

        // 보낸 30분이 기준선, 시트가 고친 45분이 받은 값이다 — 지금 값이 기준선 그대로면 45분이 쓰인다.
        coVerify(exactly = 1) {
            repository.applyTurn(
                "sess-1",
                listOf(Task(id = "p1", title = "이사 준비", remindAt = remindAt, estimatedMinutes = 30)),
                listOf(
                    Task(
                        id = "p1",
                        title = "이사 준비",
                        remindAt = remindAt,
                        estimatedMinutes = 45,
                        subtasks = listOf(Subtask("s1", "박스 사기"), Subtask("s2", "업체 예약")),
                    ),
                ),
            )
        }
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
            splitTurn(parentTask(Subtask("s1", "박스 사기"), Subtask("s3", "짐 싸기"))),
        )

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비 더 쪼개줘"))

        val cards = state.history.filterIsInstance<MessageUiState.SplitCard>()
        assertThat(cards).hasSize(2)
        assertThat(cards.first().id).isEqualTo(card.id)
        assertThat(cards.first().saved).isTrue()
        assertThat(cards.first().subtasks.map { it.title })
            .containsExactly("박스 사기", "업체 예약").inOrder()
        assertThat(cards.last().saved).isFalse()
        assertThat(cards.last().subtasks.map { it.title })
            .containsExactly("박스 사기", "짐 싸기").inOrder()
    }

    @Test
    fun `a split of a parent not on the list cards it with the ids minted for it`() {
        val (_, card) = vmWithSplitCard(newParentSplitTurn("minted-1"))

        assertThat(card.parent.id).isEqualTo("minted-1")
        assertThat(card.subtasks.map { it.id }).containsExactly("minted-1-s1", "minted-1-s2").inOrder()
        assertThat(card.saved).isFalse()
        assertThat(card.baseline).isNull()
        // 부모까지 CREATED여도 받는 순간엔 아무것도 쓰지 않는다 — 카드가 저장 전 초안이다.
        coVerify { repository.applyTurn("sess-1", emptyList(), emptyList()) }
    }

    @Test
    fun `more splitting a new-parent draft swaps that card in place though the parent id changed`() {
        val (vm, card) = vmWithSplitCard(newParentSplitTurn("minted-1"))
        val position = state.history.indexOf(card)
        val key = state.historySeqs[position]
        // 서버는 저장 전 초안을 모른다 — 같은 일을 다시 쪼개도 새 id가 발급된다.
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(newParentSplitTurn("minted-2"))

        vm.handleIntent(ChatContract.Intent.RegenerateSplit(card.id))

        val redrawn = state.history.filterIsInstance<MessageUiState.SplitCard>().single()
        assertThat(state.history.indexOf(redrawn)).isEqualTo(position)
        // 같은 행이 내용만 바뀐다 — 리스트 key가 그대로라 보던 자리가 흔들리지 않는다.
        assertThat(state.historySeqs[position]).isEqualTo(key)
        assertThat(redrawn.parent.id).isEqualTo("minted-2")
        assertThat(redrawn.regenerated).isTrue()
    }

    /** 새 부모 초안에서 [더 쪼개기]를 누르고 [answer]로 턴을 끝낸 뒤, 무관한 쪼개기 답을 하나 더 받는다. */
    private fun splitParentsAfterRegenerateEndingWith(answer: ChatOutcome<ChatTurn>): List<String> {
        val (vm, card) = vmWithSplitCard(newParentSplitTurn("minted-1"))
        coEvery { repository.chat(any(), any(), any()) } returns answer
        vm.handleIntent(ChatContract.Intent.RegenerateSplit(card.id))
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(newParentSplitTurn("minted-3"))

        vm.handleIntent(ChatContract.Intent.SendTurn("빨래 쪼개줘"))

        return state.history.filterIsInstance<MessageUiState.SplitCard>().map { it.parent.id }
    }

    @Test
    fun `a non-split answer to more splitting lets go of the pressed card`() {
        val parents = splitParentsAfterRegenerateEndingWith(
            ChatOutcome.Success(ChatTurn.Chat("어디서 막히나요?", emptyList())),
        )

        assertThat(parents).containsExactly("minted-1", "minted-3").inOrder()
    }

    @Test
    fun `a failed more-splitting turn lets go of the pressed card`() {
        val parents = splitParentsAfterRegenerateEndingWith(
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable),
        )

        assertThat(parents).containsExactly("minted-1", "minted-3").inOrder()
    }

    @Test
    fun `saving a new-parent card writes the ids minted for its parent and steps`() {
        val (vm, card) = vmWithSplitCard(newParentSplitTurn("minted-1"))

        vm.handleIntent(ChatContract.Intent.SaveSplitCard(card.id))

        coVerify {
            repository.applyTurn(
                "sess-1",
                emptyList(),
                listOf(
                    Task(
                        id = "minted-1",
                        title = "보고서 쓰기",
                        subtasks = listOf(
                            Subtask("minted-1-s1", "자료 모으기"),
                            Subtask("minted-1-s2", "초안 쓰기"),
                        ),
                    ),
                ),
            )
        }
    }

    // ---- 계측 -----------------------------------------------------------------------------------

    @Test
    fun `each sent turn is counted where it is sent, numbered from one`() {
        val vm = openChat()

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        vm.handleIntent(ChatContract.Intent.SendTurn("하나 더"))

        val sent = events("chat_turn_sent")
        assertThat(sent.map { it["turn_index"] }).containsExactly(1, 2).inOrder()
        assertThat(sent.map { it["text_length"] }).containsExactly(5, 4).inOrder()
        assertThat(sent.map { it["onboarding"] }).containsExactly(false, false)
    }

    @Test
    fun `a failed turn stays in the denominator — it is the failure rate's other half`() {
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable)
        val vm = openChat()

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        val sent = events("chat_turn_sent").single()
        assertThat(sent["turn_index"]).isEqualTo(1)
        assertThat(events("chat_ai_failed")).hasSize(1)
        // 응답 종류는 보내는 시점에 모른다 — 실어 두면 실패한 턴에서 거짓이 된다.
        assertThat(sent).doesNotContainKey("card_type")
    }

    @Test
    fun `an onboarding turn is marked as one`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(onboarding = true))

        vm.handleIntent(ChatContract.Intent.SendTurn("보고서 쓰기"))

        assertThat(events("chat_turn_sent").single()["onboarding"]).isEqualTo(true)
    }

    @Test
    fun `saving a dump card counts the offer, the pick, and every row it put on the device`() {
        coEvery { repository.chat(any(), any(), any()) } returns ChatOutcome.Success(
            tasksTurn(Task(id = "t1", title = "장보기", estimatedMinutes = 25), sessionTask("t2")),
        )
        val vm = openChat()
        vm.handleIntent(ChatContract.Intent.SendTurn("정리해줘"))
        val card = state.history.filterIsInstance<MessageUiState.DumpCard>().single()
        vm.handleIntent(ChatContract.Intent.ToggleDumpItem(card.id, "t2"))

        vm.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))

        val saved = events("chat_card_saved").single()
        assertThat(saved["card_type"]).isEqualTo("dump")
        assertThat(saved["offered_count"]).isEqualTo(2)
        assertThat(saved["saved_count"]).isEqualTo(1)
        // 체크를 뺀 항목은 기기에 없다 — 생성 행도 없다.
        val created = events("task_created").single()
        assertThat(created["task_id"]).isEqualTo("t1")
        assertThat(created["source"]).isEqualTo("ai_dump")
        assertThat(created["size_at_creation"]).isEqualTo(25)
        assertThat(created["title_length"]).isEqualTo(3)
        assertThat(created["parent_id"]).isNull()
    }

    @Test
    fun `saving a split card counts the parent once and each step it created`() {
        val (vm, card) = vmWithSplitCard()

        vm.handleIntent(ChatContract.Intent.SaveSplitCard(card.id))

        val saved = events("chat_card_saved").single()
        assertThat(saved["card_type"]).isEqualTo("split")
        // 쪼개기 카드는 저장 때 고를 단계가 없다 — 제안한 만큼 그대로 들어간다.
        assertThat(saved["offered_count"]).isEqualTo(2)
        assertThat(saved["saved_count"]).isEqualTo(2)

        val split = events("task_split_saved").single()
        assertThat(split["task_id"]).isEqualTo("p1")
        assertThat(split["subtask_count"]).isEqualTo(2)
        assertThat(split["regenerated"]).isEqualTo(false)
        assertThat(split["onboarding"]).isEqualTo(false)

        // 부모는 세지 않는다(이미 기기에 있던 행일 수 있다) — 하위 단계만 생성으로 남는다.
        val created = events("task_created")
        assertThat(created.map { it["task_id"] }).containsExactly("s1", "s2").inOrder()
        assertThat(created.map { it["parent_id"] }).containsExactly("p1", "p1")
        assertThat(created.map { it["source"] }).containsExactly("ai_split", "ai_split")
        // 카드에 단계별 예상 시간 축이 없다 — 0이 아니라 "모른다".
        assertThat(created.map { it["size_at_creation"] }.all { it == null }).isTrue()
    }

    @Test
    fun `a split card that replaced a draft is saved as regenerated`() {
        val (vm, card) = vmWithSplitCard()
        coEvery { repository.chat(any(), any(), any()) } returns ChatOutcome.Success(
            splitTurn(parentTask(Subtask("s1", "박스 사기"), Subtask("s3", "짐 싸기"))),
        )

        vm.handleIntent(ChatContract.Intent.RegenerateSplit(card.id))
        val redrawn = state.history.filterIsInstance<MessageUiState.SplitCard>().single()
        vm.handleIntent(ChatContract.Intent.SaveSplitCard(redrawn.id))

        assertThat(redrawn.id).isNotEqualTo(card.id)
        assertThat(events("task_split_saved").single()["regenerated"]).isEqualTo(true)
    }
}
