package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.tti.TtiOutcome
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.core.common.ui.UiText
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.domain.model.ChangeType
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.ChatRecord
import com.untangle.feature.chat.domain.model.ChatRecordMessage
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.HomeSnapshot
import com.untangle.feature.chat.domain.model.ReportType
import com.untangle.feature.chat.domain.model.Subtask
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
        return startVm().also { it.handleIntent(ChatContract.Intent.SendTurn("이사 준비")) }
    }

    /** dumped 턴 한 번으로 카드를 세우고, 그 뒤의 턴은 평범한 대화로 돌려놓는다. */
    private fun vmWithDumpCard(onboarding: Boolean = false): Pair<ChatViewModel, ChatMessage.DumpCard> {
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(tasksTurn(sessionTask("t1"), sessionTask("t2")))
        val vm = startVm()
        if (onboarding) vm.handleIntent(ChatContract.Intent.Enter(onboarding = true))
        vm.handleIntent(ChatContract.Intent.SendTurn("정리해줘"))
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Chat("네", emptyList()))
        return vm to state.history.filterIsInstance<ChatMessage.DumpCard>().single()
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
    ): Pair<ChatViewModel, ChatMessage.SplitCard> {
        coEvery { repository.chat(any(), any(), any()) } returns ChatOutcome.Success(turn)
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비 쪼개줘"))
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Chat("네", emptyList()))
        return vm to state.history.filterIsInstance<ChatMessage.SplitCard>().single()
    }

    // ---- 온보딩 -----------------------------------------------------------------------------------

    @Test
    fun `onboarding enter seeds the greeting and the first question, burning the flag once`() {
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.Enter(onboarding = true))

        coVerify(exactly = 1) { repository.setOnboardingChatDone() }
        assertThat(state.onboarding).isTrue()
        assertThat(state.history).isEqualTo(onboardingGreetingHistory())
        assertThat(state.history.last()).isEqualTo(ChatMessage.Ai(ONB_ASK_ID, ONB_ASK_TEXT))
        assertThat(state.inputEnabled).isTrue()
        assertThat(state.homeCtaVisible).isFalse()
        assertThat(state.entryChips).isFalse()
    }

    @Test
    fun `onboarding enter seeds without waiting on any suspend read`() {
        // 유일한 suspend 호출을 영원히 매달아 둔다 — 진입 시드가 그것을 기다렸다면 빈 화면이 된다.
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
        assertThat(state.history).contains(ChatMessage.User("이사 준비"))
        assertThat(state.history.last()).isEqualTo(ChatMessage.Ai("turn#1", "네, 알겠어요"))
    }

    @Test
    fun `an onboarding entry is not overwritten by a restored session's entry resolution`() = runTest {
        // 직전 세션이 **일반** 챗이었다면 복원된 SavedStateHandle의 온보딩 플래그가 false라, init의
        // 진입 복원이 도는 중에 온보딩 진입이 들어온다 — 늦게 도착한 조회가 시드를 덮으면 안 된다.
        every { savedStateHandle.get<Boolean>("chat.onboarding") } returns false
        val snapshot = CompletableDeferred<HomeSnapshot>()
        coEvery { repository.homeSnapshot() } coAnswers { snapshot.await() }

        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(onboarding = true))
        snapshot.complete(homeSnapshot(active = listOf(savedTodo("t1", title = "빨래"))))

        assertThat(state.onboarding).isTrue()
        assertThat(state.history).isEqualTo(onboardingGreetingHistory())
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
        assertThat(state.history.last()).isEqualTo(ChatMessage.Ai("turn#1", "됐어요"))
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
        assertThat(state.messages.last()).isEqualTo(ChatMessage.HomeCta)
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
        assertThat(state.messages).doesNotContain(ChatMessage.HomeCta)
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
        assertThat(state.history.last()).isEqualTo(ChatMessage.Ai(ONB_DONE_ID, ONB_DONE_TEXT))
        assertThat(state.messages.last()).isEqualTo(ChatMessage.HomeCta)
        // 완주 CTA가 뜬 뒤엔 입력이 잠긴다 — 온보딩 세션 안에서 새 대화가 시작되면 안 된다.
        assertThat(state.inputEnabled).isFalse()
    }

    @Test
    fun `the onboarding save says nothing more to the assistant`() {
        val (vm, card) = vmWithDumpCard(onboarding = true)

        vm.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))

        // 첫 턴 하나뿐 — 완주 문구 뒤에 AI 턴이 더 붙으면 작별 인사가 스크롤백에 파묻힌다.
        coVerify(exactly = 1) { repository.chat(any(), any(), any()) }
        assertThat(state.history.filterIsInstance<ChatMessage.User>())
            .containsExactly(ChatMessage.User("정리해줘"))
    }

    @Test
    fun `a second card save neither repeats the completion line nor re-opens the input`() {
        val (vm, card) = vmWithDumpCard(onboarding = true)
        vm.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))

        vm.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))

        assertThat(state.history.count { it == ChatMessage.Ai(ONB_DONE_ID, ONB_DONE_TEXT) }).isEqualTo(1)
        assertThat(state.inputEnabled).isFalse()
    }

    @Test
    fun `a regular save keeps the conversation going and locks nothing`() {
        val (vm, card) = vmWithDumpCard()

        vm.handleIntent(ChatContract.Intent.SaveDumpCard(card.id))

        assertThat(state.onboardingDone).isFalse()
        assertThat(state.inputEnabled).isTrue()
        assertThat(state.messages).doesNotContain(ChatMessage.HomeCta)
        assertThat(state.history).doesNotContain(ChatMessage.Ai(ONB_DONE_ID, ONB_DONE_TEXT))
    }

    @Test
    fun `an onboarding session neither reads nor writes the stored conversation`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter(onboarding = true))

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        assertThat(state.aiSessionId).isEqualTo("sess-1")
        coVerify(exactly = 0) { repository.loadConversation() }
        coVerify(exactly = 0) { repository.saveConversation(any()) }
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
    fun `a turn sent while thinking is ignored`() {
        val gate = CompletableDeferred<ChatOutcome<ChatTurn>>()
        coEvery { repository.chat(any(), any(), any()) } coAnswers { gate.await() }
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        vm.handleIntent(ChatContract.Intent.SendTurn("또 있어요"))

        coVerify(exactly = 1) { repository.chat(any(), any(), any()) }
    }

    @Test
    fun `an AI failure is bucketed, not carried as a message`() {
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable)
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        val failure = events("chat_ai_failed").single()
        assertThat(failure["onboarding"]).isEqualTo(false)
        assertThat(failure["status"]).isEqualTo("server_error")
        assertThat(failure["http_code"]).isEqualTo(503L)
    }

    @Test
    fun `a successful AI turn opens and closes exactly one trace`() {
        val vm = startVm()

        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        verify(exactly = 1) { tti.start("chat:turn") }
        verify(exactly = 1) { tti.end("chat:turn", TtiOutcome.SUCCESS) }
    }

    @Test
    fun `a failed AI turn closes the trace as a failure`() {
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.ServiceUnavailable)
        val vm = startVm()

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
        val vm = startVm()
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
        val vm = startVm()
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
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        vm.handleIntent(ChatContract.Intent.ReportMessage(liveResultId))
        vm.handleIntent(ChatContract.Intent.SubmitReport(typeIndex = 3, detailText = null))

        coVerify(exactly = 1) { reportRepository.submit(any(), any(), ReportType.OTHER, "") }
    }

    @Test
    fun `a rejected report leaves the message unmarked`() {
        coEvery { reportRepository.submit(any(), any(), any(), any()) } returns false
        val vm = startVm()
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
        val vm = startVm()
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

    // ---- 보관된 대화 · 진입 -------------------------------------------------------------------------

    @Test
    fun `a restored session picks the conversation back up from the store`() {
        // 프로세스 데스 복원에선 ChatSheet의 rememberSaveable 가드도 함께 복원돼 Enter가 다시 오지
        // 않는다 — 첫 세션이 SavedStateHandle에 **실제로 쓴** 값을 되먹여 그 상황을 만든다.
        val bundle = mutableMapOf<String, Any?>()
        every { savedStateHandle.set(any(), any<Any>()) } answers {
            bundle[firstArg<String>()] = secondArg<Any?>()
        }
        startVm().handleIntent(ChatContract.Intent.Enter())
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
        assertThat(state.resumed).isTrue()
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

        startVm().handleIntent(ChatContract.Intent.Enter())

        assertThat(state.history).containsExactly(
            ChatMessage.User("이사 준비"),
            ChatMessage.Ai("turn#4", "어떤 것부터 할까요?"),
        ).inOrder()
        assertThat(state.aiSessionId).isEqualTo("sess-1")
        assertThat(state.turnSeq).isEqualTo(4)
        // 이어보기 대화 뒤에 인사·진입 칩이 다시 붙으면 안 된다 — 진입 조회 자체를 타지 않는다.
        assertThat(state.entryChips).isFalse()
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

        vm.handleIntent(ChatContract.Intent.Enter())

        assertThat(state.history).containsExactly(ChatMessage.User("이사 준비"))
        assertThat(state.aiSessionId).isNull()
        coVerify(exactly = 0) { repository.homeSnapshot() }

        vm.handleIntent(ChatContract.Intent.SendTurn("다시"))

        coVerify(exactly = 1) { repository.createSession() }
        assertThat(state.aiSessionId).isEqualTo("sess-1")
    }

    @Test
    fun `an entry with nothing stored opens on the greeting with today's split targets`() {
        coEvery { repository.homeSnapshot() } returns homeSnapshot(active = listOf(savedTodo("t1")))

        startVm().handleIntent(ChatContract.Intent.Enter())

        assertThat(state.pickTargets).containsExactly(savedTodo("t1"))
        assertThat(state.history).containsExactly(ChatMessage.Ai(GREETING_ID, GREETING_TEXT))
        assertThat(state.entryChips).isTrue()
    }

    @Test
    fun `a finished turn stores the user line and the answer, never the framing copy`() {
        val records = mutableListOf<ChatRecord>()
        coEvery { repository.saveConversation(capture(records)) } just Runs
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter())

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
    fun `an expired session only marks the pointer, keeping the stored lines`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter())
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.NotFound)

        vm.handleIntent(ChatContract.Intent.SendTurn("음"))

        coVerify(exactly = 1) { repository.expireSession() }
        coVerify(exactly = 0) { repository.startNewConversation() }
        assertThat(state.history).contains(ChatMessage.User("이사 준비"))
    }

    @Test
    fun `re-entering a live conversation neither reloads nor re-greets it`() {
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter())
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        val before = state.history

        vm.handleIntent(ChatContract.Intent.Enter())

        assertThat(state.history).isEqualTo(before)
        coVerify(exactly = 1) { repository.loadConversation() }
        coVerify(exactly = 1) { repository.homeSnapshot() }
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
    }

    @Test
    fun `splitting the same parent again replaces its card instead of stacking a second one`() {
        val (vm, _) = vmWithSplitCard()
        coEvery { repository.chat(any(), any(), any()) } returns ChatOutcome.Success(
            splitTurn(parentTask(Subtask("s1", "박스 사기"), Subtask("s3", "짐 싸기"))),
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

        startVm().handleIntent(ChatContract.Intent.Enter())

        assertThat(state.history.first()).isEqualTo(ChatMessage.Ai(GREETING_ID, GREETING_TEXT))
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
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter())

        vm.handleIntent(ChatContract.Intent.TapDumpChip(introIndex = 1))

        assertThat(state.entryChips).isFalse()
        assertThat(state.history).doesNotContain(ChatMessage.Ai(GREETING_ID, GREETING_TEXT))
        assertThat(state.history.last()).isEqualTo(ChatMessage.Ai(DUMP_INTRO_ID, DUMP_INTROS[1]))
    }

    @Test
    fun `the split chip asks its question and lists today's active tasks`() {
        coEvery { repository.homeSnapshot() } returns homeSnapshot(active = listOf(savedTodo("t1")))
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.Enter())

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
        vm.handleIntent(ChatContract.Intent.Enter())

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
        vm.handleIntent(ChatContract.Intent.Enter())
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
        vm.handleIntent(ChatContract.Intent.Enter())
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))
        vm.handleIntent(ChatContract.Intent.RequestRestart)

        vm.handleIntent(ChatContract.Intent.ConfirmRestart)

        coVerify(exactly = 1) { repository.startNewConversation() }
        coVerify(exactly = 0) { repository.expireSession() }
        assertThat(state.restartDialog).isFalse()
        assertThat(state.aiSessionId).isNull()
        assertThat(state.entryChips).isTrue()
        assertThat(state.history.first()).isEqualTo(ChatMessage.System(RESTART_NOTICE))
        assertThat(state.history).contains(ChatMessage.Ai(GREETING_ID, GREETING_TEXT))
        assertThat(state.history.filterIsInstance<ChatMessage.User>()).isEmpty()
        assertThat(state.undoVisible).isFalse()
    }

    @Test
    fun `the restart is ignored while the turn is still in flight`() {
        val gate = CompletableDeferred<ChatOutcome<ChatTurn>>()
        coEvery { repository.chat(any(), any(), any()) } coAnswers { gate.await() }
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.SendTurn("이사 준비"))

        vm.handleIntent(ChatContract.Intent.ConfirmRestart)

        coVerify(exactly = 0) { repository.startNewConversation() }
        assertThat(state.thinking).isTrue()
        assertThat(state.history).contains(ChatMessage.User("이사 준비"))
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
                    Task(
                        id = "p1",
                        title = "이사 준비하기",
                        description = "주말까지",
                        remindAt = "2026-09-10T09:00:00.000Z",
                        estimatedMinutes = 30,
                        subtasks = listOf(
                            Subtask("s1", "박스 주문"),
                            Subtask("s2", "업체 예약"),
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
            splitTurn(parentTask(Subtask("s1", "박스 사기"), Subtask("s3", "짐 싸기"))),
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

    @Test
    fun `a split of a parent not on the list cards it with the ids minted for it`() {
        val (_, card) = vmWithSplitCard(newParentSplitTurn("minted-1"))

        assertThat(card.parent.id).isEqualTo("minted-1")
        assertThat(card.subtasks.map { it.id }).containsExactly("minted-1-s1", "minted-1-s2").inOrder()
        assertThat(card.saved).isFalse()
        // 부모까지 CREATED여도 받는 순간엔 아무것도 쓰지 않는다 — 카드가 저장 전 초안이다.
        coVerify { repository.applyTurn("sess-1", emptyList(), emptyList()) }
    }

    @Test
    fun `more splitting a new-parent draft swaps that card in place though the parent id changed`() {
        val (vm, card) = vmWithSplitCard(newParentSplitTurn("minted-1"))
        val position = state.history.indexOf(card)
        // 서버는 저장 전 초안을 모른다 — 같은 일을 다시 쪼개도 새 id가 발급된다.
        coEvery { repository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(newParentSplitTurn("minted-2"))

        vm.handleIntent(ChatContract.Intent.RegenerateSplit(card.id))

        val redrawn = state.history.filterIsInstance<ChatMessage.SplitCard>().single()
        assertThat(state.history.indexOf(redrawn)).isEqualTo(position)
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

        return state.history.filterIsInstance<ChatMessage.SplitCard>().map { it.parent.id }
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
        val vm = startVm()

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
        val vm = startVm()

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
        val vm = startVm()
        vm.handleIntent(ChatContract.Intent.SendTurn("정리해줘"))
        val card = state.history.filterIsInstance<ChatMessage.DumpCard>().single()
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
        val redrawn = state.history.filterIsInstance<ChatMessage.SplitCard>().single()
        vm.handleIntent(ChatContract.Intent.SaveSplitCard(redrawn.id))

        assertThat(redrawn.id).isNotEqualTo(card.id)
        assertThat(events("task_split_saved").single()["regenerated"]).isEqualTo(true)
    }
}
