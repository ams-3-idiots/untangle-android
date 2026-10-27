package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.chat.CardField
import com.untangle.feature.chat.ChatChip
import com.untangle.feature.chat.api.ChatRequest
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.feature.chat.domain.model.Briefing
import com.untangle.feature.chat.domain.model.ChangeType
import com.untangle.feature.chat.domain.model.ChatResponse
import com.untangle.feature.chat.domain.model.ProposalApplication
import com.untangle.feature.chat.domain.model.ProposalChange
import com.untangle.feature.chat.domain.model.ProposalResult
import com.untangle.feature.chat.domain.model.ProposalType
import com.untangle.feature.chat.domain.model.SessionHistoryWindow
import com.untangle.feature.chat.domain.model.StoredMessage
import com.untangle.feature.chat.domain.model.StoredRow
import com.untangle.feature.chat.domain.model.Subtask
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.TaskPlacement
import com.untangle.feature.chat.domain.model.TaskProposal
import com.untangle.feature.chat.domain.model.TurnOutcome
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.domain.usecase.SendChatUseCase
import com.untangle.feature.chat.domain.repository.ReportRepository
import com.untangle.feature.chat.presentation.contract.ChatContract
import com.untangle.feature.chat.presentation.contract.state.BriefingUiState
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.ProposalDecision
import com.untangle.feature.chat.presentation.contract.state.SubtaskUiState
import com.untangle.feature.chat.presentation.contract.state.TaskUiState
import com.untangle.feature.chat.presentation.contract.state.toStored
import com.untangle.feature.chat.presentation.contract.state.toUiState
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import com.untangle.core.common.ui.UiText
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.httpError
import java.io.IOException
import org.junit.After
import org.junit.Before
import org.junit.Test

private const val CONVERSATION_ID = "c1"

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {

    private val chatRepository: ChatRepository = mockk()
    private val reportRepository: ReportRepository = mockk()
    private val analytics: AnalyticsHelper = mockk(relaxed = true)
    private val tti: TtiTracker = mockk(relaxed = true)

    private val card = MessageUiState.SplitCard(
        id = "split#p1#1",
        parent = TaskUiState(id = "p1", title = "청소", estimatedMinutes = 30),
        subtasks = listOf(SubtaskUiState(id = "s1", title = "책상")),
        sessionId = "server-1",
        turnIndex = 1,
    )

    /** 지워지지 않은 할 일의 지금 제목 — 바꾸면 관찰 중인 VM에 그대로 흘러간다. */
    private val liveTitles = MutableStateFlow(mapOf("a" to "보고서", "b" to "장보기", "c" to "빨래"))

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { chatRepository.sessionTasks(any(), any()) } returns emptyList()
        every { chatRepository.observeTaskTitles(any()) } answers {
            val ids = firstArg<List<String>>()
            liveTitles.map { titles -> titles.filterKeys { it in ids } }
        }
        coEvery { chatRepository.splitTargetTasks() } returns emptyList()
        coEvery { chatRepository.updateMessage(any(), any(), any()) } returns true
        coEvery { chatRepository.appendMessage(any(), any()) } just Runs
        coEvery { chatRepository.appendMessages(any(), any()) } just Runs
        coEvery { chatRepository.setTurnSeq(any(), any()) } just Runs
        coEvery { chatRepository.markDone(any()) } returns emptyList()
        coEvery { chatRepository.getPlacement(any()) } returns null
        coEvery { chatRepository.sendMessage(any(), any(), any()) } returns ChatResponse.Chat("응", emptyList())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun enteredViewModel(
        cardInTranscript: MessageUiState = card,
        serverSessionId: String? = null,
        savedState: SavedStateHandle = SavedStateHandle(),
        request: ChatRequest? = null,
    ): ChatViewModel {
        val window = SessionHistoryWindow(
            conversationId = CONVERSATION_ID,
            serverSessionId = serverSessionId,
            turnSeq = 1,
            messages = listOf(StoredRow(seq = 1, message = cardInTranscript.toStored())),
        )
        coEvery { chatRepository.observeConversation(any()) } returns flowOf(window)
        return ChatViewModel(chatRepository, SendChatUseCase(chatRepository), reportRepository, analytics, tti, savedState, mockk(relaxed = true))
            .also { it.onShown(request) }
    }

    private fun ChatViewModel.edit(parent: TaskUiState = card.parent, subtasks: List<SubtaskUiState> = card.subtasks) =
        handleIntent(ChatContract.Intent.EditSplitCard(card.id, parent, subtasks))

    private fun verifyCardEditedLogged(times: Int) =
        verify(exactly = times) { analytics.logEvent("chat_card_edited", any()) }

    private fun sentAi(turn: ChatResponse): MessageUiState.Ai {
        coEvery { chatRepository.sendMessage(any(), any(), any()) } returns turn
        val stored = mutableListOf<StoredMessage>()
        coEvery { chatRepository.appendMessage(any(), capture(stored)) } just Runs
        coEvery { chatRepository.appendMessages(any(), any()) } answers { stored.addAll(secondArg()) }
        enteredViewModel(serverSessionId = "server-1").handleIntent(ChatContract.Intent.SendTurn("오늘 뭐 해"))
        return stored.mapNotNull { StoredRow(1, it).toUiState() as? MessageUiState.Ai }.last()
    }

    @Test
    fun `브리핑이 온 턴은 완료한 항목과 날짜 있는 할 일을 빼고 계획을 시각순으로 AI 행에 저장하며 다시 열어도 남는다`() {
        val briefing = Briefing(
            date = "2026-10-23",
            plans = listOf(
                Task(id = "p1", title = "회의", plannedFor = "2026-10-23", plannedTime = "14:00"),
                Task(id = "p2", title = "보고서", plannedFor = "2026-10-23", plannedTime = "10:00"),
                Task(id = "p3", title = "약", plannedFor = "2026-10-23"),
                Task(id = "p4", title = "산책", plannedFor = "2026-10-23", plannedTime = "08:00", isCompleted = true),
            ),
            todos = listOf(
                Task(id = "t1", title = "장보기"),
                Task(id = "t2", title = "빨래", isCompleted = true),
                Task(id = "t3", title = "치과", plannedFor = "2026-10-25"),
                Task(id = "p1", title = "회의"),
            ),
            planCount = 4,
            todoCount = 2,
        )

        val ai = sentAi(ChatResponse.Proposal("오늘 계획이에요.", emptyList(), briefing))

        assertThat(ai.briefing).isEqualTo(
            BriefingUiState(
                date = "2026-10-23",
                plans = listOf(
                    TaskUiState(id = "p3", title = "약", plannedFor = "2026-10-23"),
                    TaskUiState(id = "p2", title = "보고서", plannedFor = "2026-10-23", plannedTime = "10:00"),
                    TaskUiState(id = "p1", title = "회의", plannedFor = "2026-10-23", plannedTime = "14:00"),
                ),
                todos = listOf(TaskUiState(id = "t1", title = "장보기")),
                planCount = 4,
                todoCount = 2,
            ),
        )
        val reopened = enteredViewModel(cardInTranscript = ai).uiState.value.sessionHistory.history
        assertThat(reopened.filterIsInstance<MessageUiState.Ai>().single().briefing).isEqualTo(ai.briefing)
    }

    @Test
    fun `브리핑이 null인 턴은 AI 행에 브리핑이 없다`() {
        assertThat(sentAi(ChatResponse.Chat("응", emptyList())).briefing).isNull()
    }

    private val changeCard = MessageUiState.ProposalCard(
        id = "proposal#pr-2",
        proposalId = "pr-2",
        proposalType = ProposalType.UPDATE_TODO.wire,
        before = TaskUiState(id = "t1", title = "청소"),
        after = TaskUiState(id = "t1", title = "방 청소"),
        sessionId = "server-1",
        turnIndex = 1,
    )

    private val createdCard = MessageUiState.ProposalCard(
        id = "proposal#pr-1",
        proposalId = "pr-1",
        proposalType = ProposalType.CREATE_TODO.wire,
        after = TaskUiState(id = "n1", title = "빨래"),
        decision = ProposalDecision.APPLIED,
        sessionId = "server-1",
        turnIndex = 1,
    )

    private fun ChatViewModel.decidedPayload(card: MessageUiState.ProposalCard, decision: ProposalDecision) =
        coVerify(exactly = 1) {
            chatRepository.updateMessage(CONVERSATION_ID, card.id, card.copy(decision = decision).toStored().payload)
        }

    @Test
    fun `제안 턴은 추가 카드만 받는 즉시 저장하고 카드마다 AI 행 뒤에 기록한다`() {
        val created = TaskProposal("pr-1", ProposalType.CREATE_TODO, ProposalChange.CREATED, null, Task("n1", "빨래"), emptyMap())
        val changed = TaskProposal(
            "pr-2", ProposalType.UPDATE_TODO, ProposalChange.CHANGED, Task("t1", "청소"), Task("t1", "방 청소"), emptyMap(),
        )
        coEvery { chatRepository.applyProposal("server-1", created) } returns
            ProposalApplication(ProposalResult.Applied("pr-1", "n1"))
        coEvery { chatRepository.recordProposalResult(any(), any()) } just Runs
        coEvery { chatRepository.sendMessage(any(), any(), any()) } returns
            ChatResponse.Proposal("이렇게 바꿀까요?", listOf(created, changed))
        val stored = capturedMessages()

        enteredViewModel(serverSessionId = "server-1").handleIntent(ChatContract.Intent.SendTurn("정리해줘"))

        val cards = stored.decoded().filterIsInstance<MessageUiState.ProposalCard>()
        assertThat(cards.map { it.proposalId to it.decision })
            .containsExactly("pr-1" to ProposalDecision.APPLIED, "pr-2" to null).inOrder()
        assertThat(stored.decoded().indexOfFirst { it is MessageUiState.Ai })
            .isLessThan(stored.decoded().indexOfFirst { it is MessageUiState.ProposalCard })
        coVerify(exactly = 1) { chatRepository.recordProposalResult("server-1", ProposalResult.Applied("pr-1", "n1")) }
        coVerify(exactly = 0) { chatRepository.applyProposal(any(), changed) }
        coVerifyOrder {
            chatRepository.appendMessages(CONVERSATION_ID, any())
            chatRepository.applyProposal("server-1", created)
        }
    }

    @Test
    fun `추가 카드 반영이 실패해도 카드 행은 남고 카드와 결과가 실패로 기록된다`() {
        val created = TaskProposal("pr-1", ProposalType.CREATE_TODO, ProposalChange.CREATED, null, Task("n1", "빨래"), emptyMap())
        coEvery { chatRepository.applyProposal(any(), any()) } returns
            ProposalApplication(ProposalResult.Failed("pr-1", "apply_failed"))
        coEvery { chatRepository.recordProposalResult(any(), any()) } just Runs
        coEvery { chatRepository.sendMessage(any(), any(), any()) } returns
            ChatResponse.Proposal("추가할게요.", listOf(created))
        val stored = capturedMessages()

        enteredViewModel(serverSessionId = "server-1").apply {
            handleIntent(ChatContract.Intent.SendTurn("정리해줘"))
            decidedPayload(createdCard.copy(turnIndex = 2), ProposalDecision.FAILED)
        }

        assertThat(stored.decoded().filterIsInstance<MessageUiState.ProposalCard>().map { it.proposalId }).containsExactly("pr-1")
        coVerify(exactly = 1) { chatRepository.recordProposalResult("server-1", ProposalResult.Failed("pr-1", "apply_failed")) }
    }

    @Test
    fun `변경 카드를 수락하면 할 일에 반영하고 결과를 보관한 뒤 카드를 잠근다`() {
        coEvery { chatRepository.applyProposal(any(), any()) } returns ProposalApplication(ProposalResult.Applied("pr-2", "t1"))
        coEvery { chatRepository.recordProposalResult(any(), any()) } just Runs

        enteredViewModel(cardInTranscript = changeCard).apply {
            handleIntent(ChatContract.Intent.DecideProposal(changeCard.id, accept = true))
            decidedPayload(changeCard, ProposalDecision.APPLIED)
        }
        coVerify(exactly = 1) { chatRepository.applyProposal("server-1", match { it.id == "pr-2" }) }
        coVerify(exactly = 1) { chatRepository.recordProposalResult("server-1", ProposalResult.Applied("pr-2", "t1")) }
    }

    @Test
    fun `삭제 카드를 수락하면 반영 때 찍은 삭제 스탬프를 카드에 남긴다`() {
        val deleteCard = changeCard.copy(id = "proposal#pr-3", proposalId = "pr-3", proposalType = ProposalType.DELETE_TODO.wire, after = null)
        coEvery { chatRepository.applyProposal(any(), any()) } returns
            ProposalApplication(ProposalResult.Applied("pr-3", "t1"), deletedAt = "2026-10-24T09:00:00.000Z")
        coEvery { chatRepository.recordProposalResult(any(), any()) } just Runs

        enteredViewModel(cardInTranscript = deleteCard).handleIntent(ChatContract.Intent.DecideProposal(deleteCard.id, accept = true))

        coVerify(exactly = 1) {
            chatRepository.updateMessage(
                CONVERSATION_ID,
                deleteCard.id,
                deleteCard.copy(decision = ProposalDecision.APPLIED, deletedAt = "2026-10-24T09:00:00.000Z").toStored().payload,
            )
        }
    }

    @Test
    fun `반영이 실패한 수락은 카드를 실패로 잠근다`() {
        coEvery { chatRepository.applyProposal(any(), any()) } returns
            ProposalApplication(ProposalResult.Failed("pr-2", "target_not_found"))
        coEvery { chatRepository.recordProposalResult(any(), any()) } just Runs

        enteredViewModel(cardInTranscript = changeCard).apply {
            handleIntent(ChatContract.Intent.DecideProposal(changeCard.id, accept = true))
            decidedPayload(changeCard, ProposalDecision.FAILED)
        }
    }

    @Test
    fun `거절은 할 일을 바꾸지 않고 거절만 보관한다`() {
        coEvery { chatRepository.recordProposalResult(any(), any()) } just Runs

        enteredViewModel(cardInTranscript = changeCard).apply {
            handleIntent(ChatContract.Intent.DecideProposal(changeCard.id, accept = false))
            decidedPayload(changeCard, ProposalDecision.REJECTED)
        }
        coVerify(exactly = 1) { chatRepository.recordProposalResult("server-1", ProposalResult.Rejected("pr-2")) }
        coVerify(exactly = 0) { chatRepository.applyProposal(any(), any()) }
    }

    @Test
    fun `결정한 카드와 저장된 추가 카드의 수락·거절은 무시한다`() {
        enteredViewModel(cardInTranscript = changeCard.copy(decision = ProposalDecision.REJECTED))
            .handleIntent(ChatContract.Intent.DecideProposal(changeCard.id, accept = true))
        enteredViewModel(cardInTranscript = createdCard)
            .handleIntent(ChatContract.Intent.DecideProposal(createdCard.id, accept = false))

        coVerify(exactly = 0) { chatRepository.applyProposal(any(), any()) }
        coVerify(exactly = 0) { chatRepository.updateMessage(any(), any(), any()) }
    }

    @Test
    fun `추가 카드 되돌리기는 만든 항목을 지우고 카드를 되돌림으로 바꾸며 다시 누를 수 없다`() {
        coEvery { chatRepository.undoProposal(any(), any(), any()) } returns true

        enteredViewModel(cardInTranscript = createdCard).apply {
            handleIntent(ChatContract.Intent.UndoProposal(createdCard.id))
            decidedPayload(createdCard, ProposalDecision.UNDONE)
        }
        enteredViewModel(cardInTranscript = createdCard.copy(decision = ProposalDecision.UNDONE))
            .handleIntent(ChatContract.Intent.UndoProposal(createdCard.id))

        coVerify(exactly = 1) {
            chatRepository.undoProposal("server-1", match { it.id == "pr-1" && it.change == ProposalChange.CREATED }, null)
        }
    }

    @Test
    fun `반영한 삭제·변경 카드 되돌리기는 반영 때 찍은 스탬프로 되돌린다`() {
        val deleteCard = changeCard.copy(
            id = "proposal#pr-3",
            proposalId = "pr-3",
            proposalType = ProposalType.DELETE_TODO.wire,
            after = null,
            decision = ProposalDecision.APPLIED,
            deletedAt = "2026-10-24T09:00:00.000Z",
        )
        val appliedChange = changeCard.copy(decision = ProposalDecision.APPLIED, deletedAt = "2026-10-24T10:00:00.000Z")
        coEvery { chatRepository.undoProposal(any(), any(), any()) } returns true

        enteredViewModel(cardInTranscript = deleteCard).apply {
            handleIntent(ChatContract.Intent.UndoProposal(deleteCard.id))
            decidedPayload(deleteCard, ProposalDecision.UNDONE)
        }
        enteredViewModel(cardInTranscript = appliedChange).apply {
            handleIntent(ChatContract.Intent.UndoProposal(appliedChange.id))
            decidedPayload(appliedChange, ProposalDecision.UNDONE)
        }

        coVerify(exactly = 1) {
            chatRepository.undoProposal("server-1", match { it.id == "pr-3" && it.change == ProposalChange.DELETED }, "2026-10-24T09:00:00.000Z")
        }
        coVerify(exactly = 1) {
            chatRepository.undoProposal(
                "server-1",
                match { it.id == "pr-2" && it.before?.id == "t1" && it.after != null },
                "2026-10-24T10:00:00.000Z",
            )
        }
    }

    @Test
    fun `스탬프 없이 반영된 옛 변경 카드는 되돌리지 않는다`() {
        val oldChange = changeCard.copy(decision = ProposalDecision.APPLIED)

        enteredViewModel(cardInTranscript = oldChange).handleIntent(ChatContract.Intent.UndoProposal(oldChange.id))

        assertThat(oldChange.canUndo).isFalse()
        coVerify(exactly = 0) { chatRepository.undoProposal(any(), any(), any()) }
    }

    @Test
    fun `되돌리기가 실패하면 카드는 반영한 채 남는다`() {
        coEvery { chatRepository.undoProposal(any(), any(), any()) } returns false

        enteredViewModel(cardInTranscript = createdCard).handleIntent(ChatContract.Intent.UndoProposal(createdCard.id))

        coVerify(exactly = 0) { chatRepository.updateMessage(any(), any(), any()) }
    }

    @Test
    fun `거절한 카드의 다시 보기는 할 일을 바꾸지 않고 결정 전으로 돌려 다시 수락할 수 있다`() {
        val rejected = changeCard.copy(decision = ProposalDecision.REJECTED)

        enteredViewModel(cardInTranscript = rejected).apply {
            handleIntent(ChatContract.Intent.ReopenProposal(rejected.id))
            coVerify(exactly = 1) {
                chatRepository.updateMessage(CONVERSATION_ID, rejected.id, rejected.copy(decision = null).toStored().payload)
            }
        }
        coVerify(exactly = 0) { chatRepository.applyProposal(any(), any()) }
        coVerify(exactly = 0) { chatRepository.recordProposalResult(any(), any()) }
    }

    @Test
    fun `거절하지 않은 카드의 다시 보기는 무시한다`() {
        enteredViewModel(cardInTranscript = changeCard.copy(decision = ProposalDecision.APPLIED))
            .handleIntent(ChatContract.Intent.ReopenProposal(changeCard.id))
        enteredViewModel(cardInTranscript = changeCard.copy(decision = ProposalDecision.UNDONE))
            .handleIntent(ChatContract.Intent.ReopenProposal(changeCard.id))

        coVerify(exactly = 0) { chatRepository.updateMessage(any(), any(), any()) }
    }

    @Test
    fun `결정 전 변경 카드의 수정은 제안 값만 바꾸고 수락은 고친 값을 반영한다`() {
        val edited = TaskUiState(id = "t1", title = "거실 청소", estimatedMinutes = 30)
        val steps = listOf(SubtaskUiState(id = "s1", title = "청소기 돌리기"))
        val updated = changeCard.copy(after = edited, afterSubtasks = steps)
        coEvery { chatRepository.applyProposal(any(), any()) } returns ProposalApplication(ProposalResult.Applied("pr-2", "t1"))
        coEvery { chatRepository.recordProposalResult(any(), any()) } just Runs

        enteredViewModel(cardInTranscript = changeCard).handleIntent(ChatContract.Intent.EditProposal(changeCard.id, edited, steps))
        coVerify(exactly = 1) { chatRepository.updateMessage(CONVERSATION_ID, changeCard.id, updated.toStored().payload) }

        enteredViewModel(cardInTranscript = updated).handleIntent(ChatContract.Intent.DecideProposal(updated.id, accept = true))
        coVerify(exactly = 1) {
            chatRepository.applyProposal("server-1", match { it.after?.title == "거실 청소" && it.after?.subtasks?.single()?.id == "s1" })
        }
    }

    @Test
    fun `수락은 시트에서 체크한 단계를 완료로 돌리고 되돌리기에 그 목록을 넘긴다`() {
        val steps = listOf(SubtaskUiState(id = "s1", title = "청소기", isDone = true), SubtaskUiState(id = "s2", title = "걸레"))
        val card = changeCard.copy(afterSubtasks = steps)
        coEvery { chatRepository.applyProposal(any(), any()) } returns
            ProposalApplication(ProposalResult.Applied("pr-2", "t1"), deletedAt = "2026-10-26T09:00:00.000Z")
        coEvery { chatRepository.recordProposalResult(any(), any()) } just Runs
        coEvery { chatRepository.markDone(listOf("s1")) } returns listOf("s1")
        coEvery { chatRepository.undoProposal(any(), any(), any(), any()) } returns true

        enteredViewModel(cardInTranscript = card).handleIntent(ChatContract.Intent.DecideProposal(card.id, accept = true))
        val accepted = card.copy(
            decision = ProposalDecision.APPLIED,
            deletedAt = "2026-10-26T09:00:00.000Z",
            completedIds = listOf("s1"),
        )
        coVerify(exactly = 1) { chatRepository.updateMessage(CONVERSATION_ID, card.id, accepted.toStored().payload) }

        enteredViewModel(cardInTranscript = accepted).handleIntent(ChatContract.Intent.UndoProposal(card.id))
        coVerify(exactly = 1) { chatRepository.undoProposal("server-1", any(), "2026-10-26T09:00:00.000Z", listOf("s1")) }
    }

    @Test
    fun `반영하지 못한 수락은 체크한 단계를 완료로 돌리지 않는다`() {
        val card = changeCard.copy(afterSubtasks = listOf(SubtaskUiState(id = "s1", title = "청소기", isDone = true)))
        coEvery { chatRepository.applyProposal(any(), any()) } returns
            ProposalApplication(ProposalResult.Failed("pr-2", "target_not_found"))
        coEvery { chatRepository.recordProposalResult(any(), any()) } just Runs

        enteredViewModel(cardInTranscript = card).handleIntent(ChatContract.Intent.DecideProposal(card.id, accept = true))

        coVerify(exactly = 0) { chatRepository.markDone(any()) }
    }

    @Test
    fun `결정한 카드의 수정은 무시한다`() {
        val edited = TaskUiState(id = "t1", title = "거실 청소")
        enteredViewModel(cardInTranscript = changeCard.copy(decision = ProposalDecision.REJECTED))
            .handleIntent(ChatContract.Intent.EditProposal(changeCard.id, edited, emptyList()))
        enteredViewModel(cardInTranscript = changeCard.copy(decision = ProposalDecision.APPLIED))
            .handleIntent(ChatContract.Intent.EditProposal(changeCard.id, edited, emptyList()))

        coVerify(exactly = 0) { chatRepository.updateMessage(any(), any(), any()) }
    }

    @Test
    fun `쪼개기 후보는 오늘 할 일에서만 읽고 일정은 전송 목록에만 싣는다`() {
        val today = Task(id = "t1", title = "청소", plannedFor = "2026-10-12")
        val scheduled = Task(id = "t2", title = "병원", plannedFor = "2026-10-14", plannedTime = "09:30")
        coEvery { chatRepository.splitTargetTasks() } returns listOf(today)
        coEvery { chatRepository.sessionTasks() } returns listOf(today, scheduled)

        val viewModel = enteredViewModel()

        assertThat(viewModel.uiState.value.splitTargets).containsExactly(today.toUiState())
        coVerify(exactly = 1) { chatRepository.splitTargetTasks() }
        coVerify(exactly = 0) { chatRepository.sessionTasks() }
    }

    @Test
    fun `새로 시작 버튼은 대화에 사용자 메시지가 생겨야 보인다`() {
        val ai = StoredRow(seq = 1, message = MessageUiState.Ai("t1", "안녕하세요").toStored())
        val window = MutableStateFlow(SessionHistoryWindow(CONVERSATION_ID, null, 1, listOf(ai)))
        coEvery { chatRepository.observeConversation(any()) } returns window
        val viewModel = ChatViewModel(chatRepository, SendChatUseCase(chatRepository), reportRepository, analytics, tti, SavedStateHandle(), mockk(relaxed = true))
            .also { it.onShown(null) }

        assertThat(viewModel.uiState.value.undoVisible).isFalse()

        val user = StoredRow(seq = 2, message = MessageUiState.User("청소해야 해").toStored())
        window.value = window.value.copy(messages = listOf(ai, user))

        assertThat(viewModel.uiState.value.undoVisible).isTrue()
    }

    @Test
    fun `전송은 일정까지 실린 목록을 보낸다`() {
        val scheduled = Task(id = "t2", title = "병원", plannedFor = "2026-10-14", plannedTime = "09:30")
        coEvery { chatRepository.sessionTasks() } returns listOf(scheduled)

        enteredViewModel(serverSessionId = "server-1").handleIntent(ChatContract.Intent.SendTurn("옮겨줘"))

        coVerify(exactly = 1) { chatRepository.sendMessage("server-1", "옮겨줘", listOf(scheduled)) }
    }

    @Test
    fun `쪼개기 요청은 대상 id를 전송 목록에 넘긴다`() {
        coEvery { chatRepository.getSplitTargetTitle("todo13") } returns "빨래"

        enteredViewModel(serverSessionId = "server-1").apply {
            handleIntent(ChatContract.Intent.SendTurn("청소 쪼개줘", targetId = "todo1"))
            onShown(ChatRequest.SplitTask(taskId = "todo13", id = "r1", source = "detail_split"))
            handleIntent(ChatContract.Intent.SplitMore(card.id))
        }

        coVerify(exactly = 1) { chatRepository.sessionTasks("todo1") }
        coVerify(exactly = 1) { chatRepository.sessionTasks("todo13") }
        coVerify(exactly = 1) { chatRepository.sessionTasks("p1") }
    }

    @Test
    fun `날짜와 시각만 바꾼 수정은 저장하고 카드 수정 이벤트는 보내지 않는다`() {
        val edited = card.parent.copy(plannedFor = "2026-10-09", plannedTime = "09:30")

        enteredViewModel().edit(parent = edited)

        coVerify(exactly = 1) {
            chatRepository.updateMessage(CONVERSATION_ID, card.id, card.copy(parent = edited).toStored().payload)
        }
        verifyCardEditedLogged(times = 0)
    }

    @Test
    fun `같은 값의 수정은 쓰지 않는다`() {
        enteredViewModel().edit()

        coVerify(exactly = 0) { chatRepository.updateMessage(any(), any(), any()) }
        verifyCardEditedLogged(times = 0)
    }

    @Test
    fun `제목을 바꾸면 저장하고 카드 수정 이벤트를 보낸다`() {
        val edited = card.parent.copy(title = "방 청소")

        enteredViewModel().edit(parent = edited)

        coVerify(exactly = 1) { chatRepository.updateMessage(CONVERSATION_ID, card.id, any()) }
        verify(exactly = 1) {
            analytics.logEvent("chat_card_edited", match { it["field"] == CardField.Title.wire })
        }
    }

    private fun capturedMessages(): MutableList<StoredMessage> =
        mutableListOf<StoredMessage>().also { stored ->
            coEvery { chatRepository.appendMessage(any(), capture(stored)) } just Runs
            coEvery { chatRepository.appendMessages(any(), any()) } answers { stored.addAll(secondArg()) }
        }

    private fun List<StoredMessage>.decoded(): List<MessageUiState> = mapNotNull { StoredRow(0, it).toUiState() }

    private fun splitTurn(parent: Task, createdSubtaskId: String) = ChatResponse.Tasks(
        outcome = TurnOutcome.SPLIT,
        message = "쪼갰어",
        options = emptyList(),
        tasks = listOf(parent),
        changes = mapOf(createdSubtaskId to ChangeType.CREATED),
    )

    private fun savedCard(
        baselineSubtasks: List<SubtaskUiState>?,
    ) = card.copy(
        baseline = card.parent,
        baselineSubtasks = baselineSubtasks,
        subtasks = listOf(SubtaskUiState(id = "s1", title = "책상")),
    )

    @Test
    fun `updated 턴은 changed 할 일만 바로 반영하고 카드를 붙이지 않는다`() {
        val changed = Task(id = "t1", title = "청소")
        val created = Task(id = "t2", title = "빨래")
        val turn = ChatResponse.Tasks(
            outcome = TurnOutcome.UPDATED,
            message = "고쳤어",
            options = emptyList(),
            tasks = listOf(changed, created),
            changes = mapOf("t1" to ChangeType.CHANGED, "t2" to ChangeType.CREATED),
        )
        coEvery { chatRepository.sendMessage(any(), any(), any()) } returns turn
        coEvery { chatRepository.applyTurn(any(), any(), any()) } returns emptyList()
        val appended = capturedMessages()

        enteredViewModel(serverSessionId = "server-1").handleIntent(ChatContract.Intent.SendTurn("고쳐줘"))

        coVerify(exactly = 1) { chatRepository.applyTurn("server-1", emptyList(), listOf(changed)) }
        assertThat(appended.decoded().map { it::class })
            .containsExactly(MessageUiState.User::class, MessageUiState.Ai::class).inOrder()
    }

    @Test
    fun `쪼개기 응답 카드는 보낸 부모의 하위 작업을 기준선으로 싣는다`() {
        val sentParent = Task(
            id = "p1",
            title = "청소",
            estimatedMinutes = 30,
            subtasks = listOf(Subtask("s1", "책상"), Subtask("s2", "바닥")),
        )
        val answered = sentParent.copy(subtasks = listOf(Subtask("s1", "책상"), Subtask("n1", "창문")))
        coEvery { chatRepository.sessionTasks() } returns listOf(sentParent)
        coEvery { chatRepository.sendMessage(any(), any(), any()) } returns splitTurn(answered, "n1")
        coEvery { chatRepository.applyTurn(any(), any(), any()) } returns emptyList()
        val appended = capturedMessages()

        enteredViewModel(serverSessionId = "server-1").handleIntent(ChatContract.Intent.SendTurn("쪼개줘"))

        val split = appended.decoded().filterIsInstance<MessageUiState.SplitCard>().single()
        assertThat(split.baseline).isEqualTo(sentParent.toUiState())
        assertThat(split.baselineSubtasks)
            .containsExactly(SubtaskUiState("s1", "책상"), SubtaskUiState("s2", "바닥")).inOrder()
        assertThat(split.subtasks.map { it.id }).containsExactly("s1", "n1").inOrder()
    }

    @Test
    fun `쪼개기 응답 카드는 날짜 없이 돌아온 기존 부모에 보낸 날짜와 시각을 채운다`() {
        val sentParent = Task(id = "p1", title = "청소", plannedFor = "2026-10-20", plannedTime = "09:30")
        val answered = Task(id = "p1", title = "청소", subtasks = listOf(Subtask("n1", "창문")))
        coEvery { chatRepository.sessionTasks() } returns listOf(sentParent)
        coEvery { chatRepository.sendMessage(any(), any(), any()) } returns splitTurn(answered, "n1")
        coEvery { chatRepository.applyTurn(any(), any(), any()) } returns emptyList()
        val appended = capturedMessages()

        enteredViewModel(serverSessionId = "server-1").handleIntent(ChatContract.Intent.SendTurn("쪼개줘"))

        val parent = appended.decoded().filterIsInstance<MessageUiState.SplitCard>().single().parent
        assertThat(parent.plannedFor to parent.plannedTime).isEqualTo("2026-10-20" to "09:30")
    }

    @Test
    fun `쪼개기 응답이 기존 부모의 날짜를 돌려주면 카드는 보낸 날짜가 아니라 응답 날짜를 쓴다`() {
        val sentParent = Task(id = "p1", title = "청소", plannedFor = "2026-10-20", plannedTime = "09:30")
        val answered = Task(
            id = "p1",
            title = "청소",
            plannedFor = "2026-10-22",
            subtasks = listOf(Subtask("n1", "창문")),
        )
        coEvery { chatRepository.sessionTasks() } returns listOf(sentParent)
        coEvery { chatRepository.sendMessage(any(), any(), any()) } returns splitTurn(answered, "n1")
        coEvery { chatRepository.applyTurn(any(), any(), any()) } returns emptyList()
        val appended = capturedMessages()

        enteredViewModel(serverSessionId = "server-1").handleIntent(ChatContract.Intent.SendTurn("쪼개줘"))

        val parent = appended.decoded().filterIsInstance<MessageUiState.SplitCard>().single().parent
        assertThat(parent.plannedFor to parent.plannedTime).isEqualTo("2026-10-22" to null)
    }

    @Test
    fun `일정을 지우는 쪼개기 응답 카드는 보낸 날짜를 채우지 않는다`() {
        val sentParent = Task(id = "p1", title = "청소", plannedFor = "2026-10-15", plannedTime = "15:00")
        val answered = Task(id = "p1", title = "청소", subtasks = listOf(Subtask("n1", "책상")), scheduleCleared = true)
        coEvery { chatRepository.sessionTasks() } returns listOf(sentParent)
        coEvery { chatRepository.sendMessage(any(), any(), any()) } returns splitTurn(answered, "n1")
        coEvery { chatRepository.applyTurn(any(), any(), any()) } returns emptyList()
        val appended = capturedMessages()

        enteredViewModel(serverSessionId = "server-1").handleIntent(ChatContract.Intent.SendTurn("쪼개고 일정에서 빼줘"))

        val parent = appended.decoded().filterIsInstance<MessageUiState.SplitCard>().single().parent
        assertThat(parent.plannedFor to parent.plannedTime).isEqualTo(null to null)
    }

    @Test
    fun `쏟아내기 카드 저장은 고른 항목만 applyDump에 넘긴다`() {
        val dump = MessageUiState.DumpCard(
            id = "d1",
            items = listOf(TaskUiState("t1", "빨래"), TaskUiState("t2", "장보기", plannedFor = "2026-10-16")),
            checked = setOf("t2"),
            sessionId = "server-1",
        )
        coEvery { chatRepository.applyDump(any(), any()) } returns emptyList()

        enteredViewModel(dump, serverSessionId = "server-1").handleIntent(ChatContract.Intent.SaveDumpCard(dump.id))

        coVerify(exactly = 1) {
            chatRepository.applyDump("server-1", listOf(Task(id = "t2", title = "장보기", plannedFor = "2026-10-16")))
        }
        coVerify(exactly = 0) { chatRepository.applyTurn(any(), any(), any()) }
    }

    @Test
    fun `쪼개기 카드 저장은 기준선 하위 작업을 applySplit에 넘긴다`() {
        val saved = savedCard(listOf(SubtaskUiState("s1", "책상"), SubtaskUiState("s2", "바닥")))
        coEvery { chatRepository.applySplit(any(), any(), any()) } returns emptyList()

        enteredViewModel(saved, serverSessionId = "server-1").handleIntent(ChatContract.Intent.SaveSplitCard(saved.id))

        val parent = Task(id = "p1", title = "청소", estimatedMinutes = 30)
        coVerify(exactly = 1) {
            chatRepository.applySplit(
                "server-1",
                parent.copy(subtasks = listOf(Subtask("s1", "책상"), Subtask("s2", "바닥"))),
                parent.copy(subtasks = listOf(Subtask("s1", "책상"))),
            )
        }
    }

    @Test
    fun `기준선 키가 없는 옛 쪼개기 카드는 하위 작업 없는 기준선으로 저장된다`() {
        val saved = savedCard(baselineSubtasks = null)
        coEvery { chatRepository.applySplit(any(), any(), any()) } returns emptyList()

        enteredViewModel(saved, serverSessionId = "server-1").handleIntent(ChatContract.Intent.SaveSplitCard(saved.id))

        val parent = Task(id = "p1", title = "청소", estimatedMinutes = 30)
        coVerify(exactly = 1) {
            chatRepository.applySplit(
                "server-1",
                parent,
                parent.copy(subtasks = listOf(Subtask("s1", "책상"))),
            )
        }
    }

    @Test
    fun `쪼개기 카드 저장은 카드를 잠근 뒤 저장한 자리 안내를 붙이고 저장 보고 턴을 잇는다`() {
        val saved = savedCard(listOf(SubtaskUiState("s1", "책상")))
        coEvery { chatRepository.applySplit(any(), any(), any()) } returns emptyList()
        coEvery { chatRepository.getPlacement("p1") } returns TaskPlacement("2026-10-16", "14:00", 30)
        val appended = capturedMessages()

        enteredViewModel(saved, serverSessionId = "server-1").handleIntent(ChatContract.Intent.SaveSplitCard(saved.id))

        coVerifyOrder {
            chatRepository.applySplit(any(), any(), any())
            chatRepository.updateMessage(CONVERSATION_ID, saved.id, saved.copy(saved = true).toStored().payload)
            chatRepository.getPlacement("p1")
            chatRepository.appendMessage(CONVERSATION_ID, any())
        }
        assertThat(appended.decoded().take(2)).containsExactly(
            MessageUiState.SaveNotice("2026-10-16", "14:00", 30),
            MessageUiState.User("청소 저장했어", preset = "saved", arguments = listOf("청소")),
        ).inOrder()
    }

    @Test
    fun `저장 사이 부모가 지워졌으면 안내 없이 저장 보고 턴만 잇는다`() {
        val saved = savedCard(listOf(SubtaskUiState("s1", "책상")))
        coEvery { chatRepository.applySplit(any(), any(), any()) } returns emptyList()
        val appended = capturedMessages()

        enteredViewModel(saved, serverSessionId = "server-1").handleIntent(ChatContract.Intent.SaveSplitCard(saved.id))

        assertThat(appended.decoded().filterIsInstance<MessageUiState.SaveNotice>()).isEmpty()
        assertThat(appended.decoded().first()).isEqualTo(MessageUiState.User("청소 저장했어", preset = "saved", arguments = listOf("청소")))
    }

    @Test
    fun `저장 안내 칩은 날짜가 있으면 그 날짜의 계획 탭, 없으면 할 일 탭으로 보낸다`() = runTest {
        val viewModel = enteredViewModel()

        viewModel.handleIntent(ChatContract.Intent.OpenPlacement("2026-10-16"))
        val plan = viewModel.sideEffect.first()
        viewModel.handleIntent(ChatContract.Intent.OpenPlacement(null))
        val todo = viewModel.sideEffect.first()

        assertThat(plan).isEqualTo(ChatContract.SideEffect.NavigateToPlanDay("2026-10-16"))
        assertThat(todo).isEqualTo(ChatContract.SideEffect.NavigateToTodo)
    }

    @Test
    fun `쪼개기 요청은 id마다 한 번만 턴을 얹고 재생성 뒤에도 다시 얹지 않는다`() {
        coEvery { chatRepository.getSplitTargetTitle("todo13") } returns "빨래"
        val request = ChatRequest.SplitTask(taskId = "todo13", id = "r1", source = "detail_split")
        val savedState = SavedStateHandle()

        enteredViewModel(serverSessionId = "server-1", savedState = savedState).apply {
            onShown(request)
            onShown(request)
        }
        enteredViewModel(serverSessionId = "server-1", savedState = savedState).onShown(request)

        coVerify(exactly = 1) { chatRepository.getSplitTargetTitle("todo13") }
    }

    @Test
    fun `쪼개기 요청은 턴을 얹기 전에 프로세스가 끝나면 복원 뒤 다시 처리한다`() {
        coEvery { chatRepository.getSplitTargetTitle("todo13") } coAnswers { CompletableDeferred<String?>().await() }
        val request = ChatRequest.SplitTask(taskId = "todo13", id = "r1", source = "detail_split")
        val savedState = SavedStateHandle()

        enteredViewModel(serverSessionId = "server-1", savedState = savedState, request = request).onShown(request)
        enteredViewModel(serverSessionId = "server-1", savedState = savedState, request = request)

        coVerify(exactly = 2) { chatRepository.getSplitTargetTitle("todo13") }
    }

    @Test
    fun `프로세스 복원 뒤 열림은 요청의 출처를 남기고 탭 복귀는 fab을 남긴다`() {
        coEvery { chatRepository.getSplitTargetTitle("todo13") } returns "빨래"
        val request = ChatRequest.SplitTask(taskId = "todo13", id = "r1", source = "detail_split")
        val savedState = SavedStateHandle()

        enteredViewModel(serverSessionId = "server-1", savedState = savedState, request = request)
        enteredViewModel(serverSessionId = "server-1", savedState = savedState, request = request).apply {
            onHidden()
            onShown(request)
        }

        verify(exactly = 2) { analytics.logEvent("chat_opened", mapOf("source" to "detail_split", "onboarding" to false)) }
        verify(exactly = 1) { analytics.logEvent("chat_opened", mapOf("source" to "fab", "onboarding" to false)) }
    }

    @Test
    fun `채팅 탭이 살아 있어도 새 요청 id면 새 대상의 턴을 얹는다`() {
        coEvery { chatRepository.getSplitTargetTitle(any()) } returns "빨래"

        enteredViewModel(serverSessionId = "server-1").apply {
            onShown(ChatRequest.SplitTask(taskId = "a", id = "r1", source = "detail_split"))
            onHidden()
            onShown(ChatRequest.SplitTask(taskId = "b", id = "r2", source = "detail_split"))
        }

        coVerify(exactly = 1) { chatRepository.getSplitTargetTitle("a") }
        coVerify(exactly = 1) { chatRepository.getSplitTargetTitle("b") }
    }

    @Test
    fun `채팅 탭이 맨 위인 구간마다 열림과 닫힘을 한 번씩 남기고 출처는 요청을 따른다`() {
        val viewModel = enteredViewModel()
        viewModel.onShown(null)
        viewModel.onHidden()
        viewModel.onShown(ChatRequest.SplitIntro(id = "r1", source = "detail_split_more"))

        verify(exactly = 1) { analytics.logEvent("chat_opened", mapOf("source" to "fab", "onboarding" to false)) }
        verify(exactly = 1) { analytics.logEvent("chat_opened", mapOf("source" to "detail_split_more", "onboarding" to false)) }
        verify(exactly = 1) { analytics.logEvent("chat_closed", any()) }
    }

    @Test
    fun `할 일 목록 요청은 대화를 두고 턴 없이 입력바 칩을 바꾸며 출처를 남긴다`() {
        val viewModel = enteredViewModel()
        val messages = viewModel.uiState.value.messages
        viewModel.onHidden()

        viewModel.onShown(ChatRequest.AttachTasks(taskIds = listOf("b", "a"), id = "r1", source = "todo_select"))
        assertThat(viewModel.uiState.value.taskChipIds).containsExactly("b", "a").inOrder()

        viewModel.onShown(ChatRequest.AttachTasks(taskIds = listOf("c"), id = "r2", source = "todo_select"))
        assertThat(viewModel.uiState.value.taskChipIds).containsExactly("c")

        assertThat(viewModel.uiState.value.messages).isEqualTo(messages)
        coVerify(exactly = 0) { chatRepository.sendMessage(any(), any(), any()) }
        verify(exactly = 1) { analytics.logEvent("chat_opened", mapOf("source" to "todo_select", "onboarding" to false)) }
    }

    @Test
    fun `할 일 목록 요청은 id마다 한 번만 칩을 채우고 재생성 뒤에도 다시 채우지 않는다`() {
        val request = ChatRequest.AttachTasks(taskIds = listOf("a"), id = "r1", source = "todo_select")
        val savedState = SavedStateHandle()
        enteredViewModel(savedState = savedState).onShown(request)

        val recreated = enteredViewModel(savedState = savedState)
        recreated.onShown(request)

        assertThat(recreated.uiState.value.taskChipIds).isEmpty()
    }

    @Test
    fun `다른 요청이나 요청 없는 진입은 칩을 건드리지 않는다`() {
        val viewModel = enteredViewModel()
        viewModel.onShown(ChatRequest.AttachTasks(taskIds = listOf("a"), id = "r1", source = "todo_select"))

        viewModel.onShown(null)
        viewModel.onShown(ChatRequest.SplitIntro(id = "r2", source = "detail_split"))

        assertThat(viewModel.uiState.value.taskChipIds).containsExactly("a")
    }

    @Test
    fun `다른 탭에 다녀오면 쪼개기 후보를 다시 읽는다`() {
        val viewModel = enteredViewModel()
        viewModel.onHidden()
        viewModel.onShown(null)

        coVerify(exactly = 2) { chatRepository.splitTargetTasks() }
    }

    @Test
    fun `진입이 도는 중에 다른 탭에 다녀오면 끝난 뒤 후보를 다시 읽고 회전은 다시 읽지 않는다`() {
        val firstRead = CompletableDeferred<List<Task>>()
        coEvery { chatRepository.splitTargetTasks() } coAnswers { firstRead.await() }
        val viewModel = enteredViewModel()

        viewModel.onShown(null)
        viewModel.onHidden()
        viewModel.onShown(null)
        firstRead.complete(emptyList())

        coVerify(exactly = 2) { chatRepository.splitTargetTasks() }
    }

    private fun ChatViewModel.showChips(ids: List<String>) =
        onShown(ChatRequest.AttachTasks(taskIds = ids, id = ids.joinToString(), source = "todo_select"))

    private fun ChatViewModel.sendFromInputBar(text: String) =
        handleIntent(ChatContract.Intent.SendTurn(text, taskIds = uiState.value.inputChipIds))

    @Test
    fun `칩과 글을 보내면 토큰을 칩 순서대로 앞에 붙인 문장 하나를 저장하고 보낸다`() {
        val appended = capturedMessages()
        val viewModel = enteredViewModel(serverSessionId = "server-1")

        viewModel.showChips(listOf("b", "a"))
        assertThat(viewModel.uiState.value.inputChipTitles).containsExactly("장보기", "보고서").inOrder()
        viewModel.sendFromInputBar("뭐부터 할까")

        val message = "{{task:b}} {{task:a}} 뭐부터 할까"
        coVerify(exactly = 1) { chatRepository.sendMessage("server-1", message, any()) }
        assertThat(appended.decoded()).contains(MessageUiState.User(message))
        assertThat(viewModel.uiState.value.taskChipIds).isEmpty()
    }

    @Test
    fun `칩만 보내면 토큰만, 칩 없이 보내면 글 그대로다`() {
        val viewModel = enteredViewModel(serverSessionId = "server-1")

        viewModel.showChips(listOf("a", "c"))
        viewModel.sendFromInputBar("")
        viewModel.sendFromInputBar("그냥 말")

        coVerify(exactly = 1) { chatRepository.sendMessage("server-1", "{{task:a}} {{task:c}}", any()) }
        coVerify(exactly = 1) { chatRepository.sendMessage("server-1", "그냥 말", any()) }
    }

    @Test
    fun `칩도 글도 없으면 보내지 않는다`() {
        enteredViewModel(serverSessionId = "server-1").sendFromInputBar("")

        coVerify(exactly = 0) { chatRepository.sendMessage(any(), any(), any()) }
    }

    @Test
    fun `토큰으로 가리킨 할 일을 같은 요청의 전송 목록에 싣게 넘긴다`() {
        val viewModel = enteredViewModel(serverSessionId = "server-1")

        viewModel.showChips(listOf("a", "b"))
        viewModel.sendFromInputBar("정리해줘")

        coVerify(exactly = 1) { chatRepository.sessionTasks(null, listOf("a", "b")) }
    }

    @Test
    fun `지우기는 고른 칩 하나만 빼고 나머지 순서를 둔다`() {
        val viewModel = enteredViewModel()

        viewModel.showChips(listOf("a", "b", "c"))
        viewModel.handleIntent(ChatContract.Intent.RemoveChip("b"))

        assertThat(viewModel.uiState.value.inputChipIds).containsExactly("a", "c").inOrder()
    }

    @Test
    fun `넘겨받은 뒤 지운 할 일은 칩이 되지 않고 토큰으로도 실리지 않는다`() {
        val viewModel = enteredViewModel(serverSessionId = "server-1")

        viewModel.showChips(listOf("a", "gone", "b"))
        assertThat(viewModel.uiState.value.inputChipIds).containsExactly("a", "b").inOrder()
        liveTitles.value = mapOf("b" to "장보기")
        assertThat(viewModel.uiState.value.inputChipIds).containsExactly("b")
        viewModel.handleIntent(ChatContract.Intent.SendTurn("", taskIds = listOf("a", "gone", "b")))

        coVerify(exactly = 1) { chatRepository.sendMessage("server-1", "{{task:b}}", any()) }
    }

    @Test
    fun `모두 지웠으면 칩 없이 입력바만 남는다`() {
        val viewModel = enteredViewModel()

        viewModel.showChips(listOf("gone"))

        assertThat(viewModel.uiState.value.inputChipTitles).isEmpty()
    }

    @Test
    fun `칩이 든 턴의 계측은 토큰을 뺀 글 길이와 칩 개수를 따로 남긴다`() {
        val viewModel = enteredViewModel(serverSessionId = "server-1")

        viewModel.showChips(listOf("a", "b"))
        viewModel.sendFromInputBar("뭐부터")

        verify(exactly = 1) {
            analytics.logEvent(
                "chat_turn_sent",
                match { it["text_length"] == 3 && it["task_chip_count"] == 2 },
            )
        }
    }

    @Test
    fun `칩 없이 보낸 다른 턴은 입력바 칩을 남긴다`() {
        val viewModel = enteredViewModel(serverSessionId = "server-1")

        viewModel.showChips(listOf("a"))
        viewModel.handleIntent(ChatContract.Intent.SendTurn("선택지"))

        assertThat(viewModel.uiState.value.inputChipIds).containsExactly("a")
    }

    @Test
    fun `보낸 말풍선의 토큰은 입력바 칩과 같은 조회로 지금 제목을 읽고, 지워진 할 일은 읽은 뒤 제목이 null이다`() {
        val viewModel = enteredViewModel(MessageUiState.User("{{task:a}} {{task:gone}} 이거 먼저"))

        viewModel.showChips(listOf("b"))
        liveTitles.value = mapOf("a" to "보고서 새 제목", "b" to "장보기")

        verify { chatRepository.observeTaskTitles(listOf("b", "a", "gone")) }
        assertThat(viewModel.uiState.value.taskTitles).containsExactly("a", "보고서 새 제목", "b", "장보기", "gone", null)
    }

    @Test
    fun `칩을 실어 보내는 동안 읽어 둔 칩 제목은 한 번도 비지 않는다`() = runTest {
        val viewModel = enteredViewModel(serverSessionId = "server-1")
        viewModel.showChips(listOf("a"))
        liveTitles.value = mapOf("a" to "보고서 쓰기")
        val seen = mutableListOf<ChatContract.State>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.toList(seen) }

        viewModel.handleIntent(ChatContract.Intent.SendTurn("이거 먼저", taskIds = listOf("a")))

        assertThat(seen.map { it.taskTitles["a"] }.distinct()).containsExactly("보고서 쓰기")
    }

    @Test
    fun `칩에서 뺀 할 일을 다시 넘겨받으면 제목을 다시 읽기 전까지 칩도 토큰도 되지 않는다`() {
        val viewModel = enteredViewModel(serverSessionId = "server-1")
        viewModel.showChips(listOf("a"))
        viewModel.handleIntent(ChatContract.Intent.RemoveChip("a"))
        // 빼 둔 동안 지워졌고, 다시 읽은 결과는 아직 오지 않았다.
        every { chatRepository.observeTaskTitles(listOf("a")) } returns MutableSharedFlow()

        viewModel.onShown(ChatRequest.AttachTasks(taskIds = listOf("a"), id = "again", source = "todo_select"))
        viewModel.handleIntent(ChatContract.Intent.SendTurn("", taskIds = listOf("a")))

        assertThat(viewModel.uiState.value.inputChipIds).isEmpty()
        coVerify(exactly = 0) { chatRepository.sendMessage(any(), any(), any()) }
    }

    private val pointer = MutableStateFlow<SessionHistoryWindow?>(null)

    private fun conversation(id: String, vararg rows: MessageUiState) = SessionHistoryWindow(
        conversationId = id,
        serverSessionId = null,
        turnSeq = 0,
        messages = rows.mapIndexed { seq, message -> StoredRow(seq = seq, message = message.toStored()) },
    )

    /** 포인터가 [current]를 가리킨 채 연다 — 새 대화는 행 0개로 "c2"에 만들어진다. */
    private fun openedOn(current: SessionHistoryWindow?, splitTargets: List<Task> = emptyList()): ChatViewModel {
        pointer.value = current
        coEvery { chatRepository.splitTargetTasks() } returns splitTargets
        coEvery { chatRepository.observeConversation(any()) } returns pointer
        coEvery { chatRepository.startConversation(any()) } answers {
            pointer.value = conversation("c2")
            "c2"
        }
        return ChatViewModel(chatRepository, SendChatUseCase(chatRepository), reportRepository, analytics, tti, SavedStateHandle(), mockk(relaxed = true))
            .also { it.onShown(null) }
    }

    @Test
    fun `처음 열면 행 0개인 대화를 만들고 인사와 칩을 그릴 빈 대화가 된다`() {
        val viewModel = openedOn(current = null)

        coVerify(exactly = 1) { chatRepository.startConversation(emptyList()) }
        assertThat(viewModel.uiState.value.sessionHistory.conversationId).isEqualTo("c2")
        assertThat(viewModel.uiState.value.emptyConversation).isTrue()
        assertThat(viewModel.uiState.value.messages).isEmpty()
    }

    @Test
    fun `인사와 안내 줄만 남은 옛 대화를 열면 새 대화로 옮기고 옛 행은 건드리지 않는다`() {
        val retired = conversation(
            CONVERSATION_ID,
            MessageUiState.System("새로운 대화를 시작했어요"),
            MessageUiState.Ai("greeting", "안녕하세요"),
        )

        val viewModel = openedOn(current = retired)

        coVerify(exactly = 1) { chatRepository.startConversation(emptyList()) }
        coVerify(exactly = 0) { chatRepository.updateMessage(CONVERSATION_ID, any(), any()) }
        coVerify(exactly = 0) { chatRepository.appendMessage(CONVERSATION_ID, any()) }
        assertThat(viewModel.uiState.value.sessionHistory.conversationId).isEqualTo("c2")
        assertThat(viewModel.uiState.value.emptyConversation).isTrue()
    }

    @Test
    fun `옛 대화의 인사와 안내 줄은 그리지 않지만 대화는 이어 쓴다`() {
        val old = conversation(
            CONVERSATION_ID,
            MessageUiState.System("새로운 대화를 시작했어요"),
            MessageUiState.Ai("greeting", "안녕하세요"),
            MessageUiState.User("청소 쪼개줘"),
        )

        val viewModel = openedOn(current = old)

        coVerify(exactly = 0) { chatRepository.startConversation(any()) }
        assertThat(viewModel.uiState.value.messages).containsExactly(MessageUiState.User("청소 쪼개줘"))
        assertThat(viewModel.uiState.value.emptyConversation).isFalse()
    }

    @Test
    fun `새로 시작은 인사도 안내 줄도 없는 행 0개의 대화로 옮긴다`() {
        val viewModel = openedOn(current = conversation(CONVERSATION_ID, MessageUiState.User("안녕")))

        viewModel.handleIntent(ChatContract.Intent.ConfirmRestart)

        coVerify(exactly = 1) { chatRepository.startConversation(emptyList()) }
        coVerify(exactly = 0) { chatRepository.appendMessage(any(), any()) }
        assertThat(viewModel.uiState.value.emptyConversation).isTrue()
    }

    @Test
    fun `칩은 정해진 질문을 첫 턴으로 보내고 칩 값을 남긴다`() {
        coEvery { chatRepository.createSession() } returns "server-1"
        coEvery { chatRepository.setServerSession(any(), any()) } just Runs
        val questions = mapOf(
            ChatChip.Dump to "머릿속 할 일 정리하기가 무엇을 하는 건가요?",
            ChatChip.Backlog to "밀린 할 일 정리하기가 무엇을 하는 건가요?",
            ChatChip.Split to "할 일 쪼개주기가 무엇을 하는 건가요?",
        )

        questions.forEach { (chip, question) ->
            openedOn(current = conversation(CONVERSATION_ID)).handleIntent(ChatContract.Intent.TapChip(chip))

            coVerify(exactly = 1) { chatRepository.sendMessage("server-1", question, any()) }
            verify(exactly = 1) { analytics.logEvent("chat_chip_tapped", mapOf("onboarding" to false, "chip" to chip.wire)) }
        }
        assertThat(ChatChip.entries.map { it.wire }).containsExactly("dump", "backlog", "split")
    }

    @Test
    fun `답을 기다리는 동안 다시 누른 칩은 보내지 않는다`() {
        coEvery { chatRepository.createSession() } returns "server-1"
        coEvery { chatRepository.setServerSession(any(), any()) } just Runs
        coEvery { chatRepository.sendMessage(any(), any(), any()) } coAnswers { awaitCancellation() }
        val viewModel = openedOn(current = conversation(CONVERSATION_ID))

        viewModel.handleIntent(ChatContract.Intent.TapChip(ChatChip.Dump))
        viewModel.handleIntent(ChatContract.Intent.TapChip(ChatChip.Split))

        coVerify(exactly = 1) { chatRepository.sendMessage(any(), any(), any()) }
        verify(exactly = 1) { analytics.logEvent("chat_chip_tapped", any()) }
    }

    @Test
    fun `행이 생긴 대화에서는 칩이 아무것도 보내거나 남기지 않는다`() {
        val viewModel = openedOn(current = conversation(CONVERSATION_ID, MessageUiState.User("안녕")))

        viewModel.handleIntent(ChatContract.Intent.TapChip(ChatChip.Dump))

        coVerify(exactly = 0) { chatRepository.sendMessage(any(), any(), any()) }
        verify(exactly = 0) { analytics.logEvent("chat_chip_tapped", any()) }
    }

    @Test
    fun `하위 단계가 상한을 넘는 할 일은 보내지 않고 그 제목으로 안내하며 AI 실패로 세지 않는다`() = runTest {
        val oversized = Task(id = "p1", title = "보고서 쓰기", subtasks = (1..16).map { Subtask("s$it", "단계 $it") })
        coEvery { chatRepository.sessionTasks(any(), any()) } returns listOf(oversized)
        val viewModel = enteredViewModel(serverSessionId = "server-1")

        viewModel.handleIntent(ChatContract.Intent.SendTurn("정리해줘"))

        val effect = viewModel.sideEffect.first() as ChatContract.SideEffect.ShowMessage
        assertThat((effect.message as UiText.Res).args).containsExactly("보고서 쓰기")
        coVerify(exactly = 0) { chatRepository.sendMessage(any(), any(), any()) }
        verify(exactly = 0) { analytics.logEvent("chat_ai_failed", any()) }
    }

    @Test
    fun `AI 호출이 HTTP 오류로 실패하면 상태 값을 싣고 오프라인이면 offline을 싣는다`() = runTest {
        coEvery { chatRepository.sendMessage(any(), any(), any()) } throws httpError(HttpResponseStatus.TooManyRequests)
        val viewModel = enteredViewModel(serverSessionId = "server-1")
        viewModel.handleIntent(ChatContract.Intent.SendTurn("정리해줘"))
        viewModel.sideEffect.first()

        coEvery { chatRepository.sendMessage(any(), any(), any()) } throws IOException()
        viewModel.handleIntent(ChatContract.Intent.SendTurn("다시"))
        viewModel.sideEffect.first()

        verify(exactly = 1) {
            analytics.logEvent(
                "chat_ai_failed",
                mapOf("onboarding" to false, "status" to HttpResponseStatus.TooManyRequests.msg, "http_code" to 429),
            )
        }
        verify(exactly = 1) {
            analytics.logEvent("chat_ai_failed", mapOf("onboarding" to false, "status" to "offline", "http_code" to null))
        }
    }

    @Test
    fun `세션이 사라진 404면 서버 세션을 비운다`() = runTest {
        coEvery { chatRepository.sendMessage(any(), any(), any()) } throws httpError(HttpResponseStatus.NotFound)
        coEvery { chatRepository.setServerSession(any(), any()) } just Runs
        val viewModel = enteredViewModel(serverSessionId = "server-1")

        viewModel.handleIntent(ChatContract.Intent.SendTurn("정리해줘"))
        viewModel.sideEffect.first()

        coVerify(exactly = 1) { chatRepository.setServerSession(CONVERSATION_ID, null) }
    }
}
