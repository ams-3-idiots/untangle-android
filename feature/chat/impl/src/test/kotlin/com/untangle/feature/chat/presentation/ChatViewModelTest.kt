package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.chat.CardField
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.feature.chat.domain.model.Briefing
import com.untangle.feature.chat.domain.model.ChangeType
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.ChatTurn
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
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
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

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { chatRepository.sessionTasks(any()) } returns emptyList()
        coEvery { chatRepository.splitTargetTasks() } returns emptyList()
        coEvery { chatRepository.updateMessage(any(), any(), any()) } returns true
        coEvery { chatRepository.appendMessage(any(), any()) } just Runs
        coEvery { chatRepository.setTurnSeq(any(), any()) } just Runs
        coEvery { chatRepository.markDone(any()) } returns emptyList()
        coEvery { chatRepository.getPlacement(any()) } returns null
        coEvery { chatRepository.chat(any(), any(), any()) } returns ChatOutcome.Success(ChatTurn.Chat("응", emptyList()))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun enteredViewModel(
        cardInTranscript: MessageUiState = card,
        serverSessionId: String? = null,
    ): ChatViewModel {
        val window = SessionHistoryWindow(
            conversationId = CONVERSATION_ID,
            serverSessionId = serverSessionId,
            turnSeq = 1,
            messages = listOf(StoredRow(seq = 1, message = cardInTranscript.toStored())),
        )
        coEvery { chatRepository.observeConversation(any()) } returns flowOf(window)
        return ChatViewModel(chatRepository, reportRepository, analytics, tti, SavedStateHandle(), mockk(relaxed = true))
            .also { it.handleIntent(ChatContract.Intent.Enter) }
    }

    private fun ChatViewModel.edit(parent: TaskUiState = card.parent, subtasks: List<SubtaskUiState> = card.subtasks) =
        handleIntent(ChatContract.Intent.EditSplitCard(card.id, parent, subtasks))

    private fun verifyCardEditedLogged(times: Int) =
        verify(exactly = times) { analytics.logEvent("chat_card_edited", any()) }

    private fun sentAi(turn: ChatTurn): MessageUiState.Ai {
        coEvery { chatRepository.chat(any(), any(), any()) } returns ChatOutcome.Success(turn)
        val stored = mutableListOf<StoredMessage>()
        coEvery { chatRepository.appendMessage(any(), capture(stored)) } just Runs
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

        val ai = sentAi(ChatTurn.Proposal("오늘 계획이에요.", emptyList(), briefing))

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
        assertThat(sentAi(ChatTurn.Chat("응", emptyList())).briefing).isNull()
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
        coEvery { chatRepository.recordProposalResult(any()) } just Runs
        coEvery { chatRepository.chat(any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Proposal("이렇게 바꿀까요?", listOf(created, changed)))
        val stored = capturedMessages()

        enteredViewModel(serverSessionId = "server-1").handleIntent(ChatContract.Intent.SendTurn("정리해줘"))

        val cards = stored.decoded().filterIsInstance<MessageUiState.ProposalCard>()
        assertThat(cards.map { it.proposalId to it.decision })
            .containsExactly("pr-1" to ProposalDecision.APPLIED, "pr-2" to null).inOrder()
        assertThat(stored.decoded().indexOfFirst { it is MessageUiState.Ai })
            .isLessThan(stored.decoded().indexOfFirst { it is MessageUiState.ProposalCard })
        coVerify(exactly = 1) { chatRepository.recordProposalResult(ProposalResult.Applied("pr-1", "n1")) }
        coVerify(exactly = 0) { chatRepository.applyProposal(any(), changed) }
    }

    @Test
    fun `변경 카드를 수락하면 할 일에 반영하고 결과를 보관한 뒤 카드를 잠근다`() {
        coEvery { chatRepository.applyProposal(any(), any()) } returns ProposalApplication(ProposalResult.Applied("pr-2", "t1"))
        coEvery { chatRepository.recordProposalResult(any()) } just Runs

        enteredViewModel(cardInTranscript = changeCard).apply {
            handleIntent(ChatContract.Intent.DecideProposal(changeCard.id, accept = true))
            decidedPayload(changeCard, ProposalDecision.APPLIED)
        }
        coVerify(exactly = 1) { chatRepository.applyProposal("server-1", match { it.id == "pr-2" }) }
        coVerify(exactly = 1) { chatRepository.recordProposalResult(ProposalResult.Applied("pr-2", "t1")) }
    }

    @Test
    fun `반영이 실패한 수락은 카드를 실패로 잠근다`() {
        coEvery { chatRepository.applyProposal(any(), any()) } returns
            ProposalApplication(ProposalResult.Failed("pr-2", "target_not_found"))
        coEvery { chatRepository.recordProposalResult(any()) } just Runs

        enteredViewModel(cardInTranscript = changeCard).apply {
            handleIntent(ChatContract.Intent.DecideProposal(changeCard.id, accept = true))
            decidedPayload(changeCard, ProposalDecision.FAILED)
        }
    }

    @Test
    fun `거절은 할 일을 바꾸지 않고 거절만 보관한다`() {
        coEvery { chatRepository.recordProposalResult(any()) } just Runs

        enteredViewModel(cardInTranscript = changeCard).apply {
            handleIntent(ChatContract.Intent.DecideProposal(changeCard.id, accept = false))
            decidedPayload(changeCard, ProposalDecision.REJECTED)
        }
        coVerify(exactly = 1) { chatRepository.recordProposalResult(ProposalResult.Rejected("pr-2")) }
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

        coVerify(exactly = 1) { chatRepository.undoProposal("pr-1", "n1", ProposalChange.CREATED) }
    }

    @Test
    fun `반영한 삭제 카드 되돌리기는 지운 항목을 되살리고 변경 카드는 되돌리지 않는다`() {
        val deleteCard = changeCard.copy(
            id = "proposal#pr-3",
            proposalId = "pr-3",
            proposalType = ProposalType.DELETE_TODO.wire,
            after = null,
            decision = ProposalDecision.APPLIED,
        )
        coEvery { chatRepository.undoProposal(any(), any(), any()) } returns true

        enteredViewModel(cardInTranscript = deleteCard).apply {
            handleIntent(ChatContract.Intent.UndoProposal(deleteCard.id))
            decidedPayload(deleteCard, ProposalDecision.UNDONE)
        }
        enteredViewModel(cardInTranscript = changeCard.copy(decision = ProposalDecision.APPLIED))
            .handleIntent(ChatContract.Intent.UndoProposal(changeCard.id))

        coVerify(exactly = 1) { chatRepository.undoProposal(any(), any(), any()) }
        coVerify(exactly = 1) { chatRepository.undoProposal("pr-3", "t1", ProposalChange.DELETED) }
    }

    @Test
    fun `되돌리기가 실패하면 카드는 반영한 채 남는다`() {
        coEvery { chatRepository.undoProposal(any(), any(), any()) } returns false

        enteredViewModel(cardInTranscript = createdCard).handleIntent(ChatContract.Intent.UndoProposal(createdCard.id))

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
    fun `전송은 일정까지 실린 목록을 보낸다`() {
        val scheduled = Task(id = "t2", title = "병원", plannedFor = "2026-10-14", plannedTime = "09:30")
        coEvery { chatRepository.sessionTasks() } returns listOf(scheduled)

        enteredViewModel(serverSessionId = "server-1").handleIntent(ChatContract.Intent.SendTurn("옮겨줘"))

        coVerify(exactly = 1) { chatRepository.chat("server-1", "옮겨줘", listOf(scheduled)) }
    }

    @Test
    fun `쪼개기 요청은 대상 id를 전송 목록에 넘긴다`() {
        coEvery { chatRepository.getSplitTargetTitle("todo13") } returns "빨래"

        enteredViewModel(serverSessionId = "server-1").apply {
            handleIntent(ChatContract.Intent.SendTurn("청소 쪼개줘", targetId = "todo1"))
            handleIntent(ChatContract.Intent.EnterSplitTarget("todo13"))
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
        mutableListOf<StoredMessage>().also { coEvery { chatRepository.appendMessage(any(), capture(it)) } just Runs }

    private fun List<StoredMessage>.decoded(): List<MessageUiState> = mapNotNull { StoredRow(0, it).toUiState() }

    private fun splitTurn(parent: Task, createdSubtaskId: String) = ChatTurn.Tasks(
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
        val turn = ChatTurn.Tasks(
            outcome = TurnOutcome.UPDATED,
            message = "고쳤어",
            options = emptyList(),
            tasks = listOf(changed, created),
            changes = mapOf("t1" to ChangeType.CHANGED, "t2" to ChangeType.CREATED),
        )
        coEvery { chatRepository.chat(any(), any(), any()) } returns ChatOutcome.Success(turn)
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
        coEvery { chatRepository.chat(any(), any(), any()) } returns ChatOutcome.Success(splitTurn(answered, "n1"))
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
        coEvery { chatRepository.chat(any(), any(), any()) } returns ChatOutcome.Success(splitTurn(answered, "n1"))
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
        coEvery { chatRepository.chat(any(), any(), any()) } returns ChatOutcome.Success(splitTurn(answered, "n1"))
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
        coEvery { chatRepository.chat(any(), any(), any()) } returns ChatOutcome.Success(splitTurn(answered, "n1"))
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
            MessageUiState.User("청소 저장했어"),
        ).inOrder()
    }

    @Test
    fun `저장 사이 부모가 지워졌으면 안내 없이 저장 보고 턴만 잇는다`() {
        val saved = savedCard(listOf(SubtaskUiState("s1", "책상")))
        coEvery { chatRepository.applySplit(any(), any(), any()) } returns emptyList()
        val appended = capturedMessages()

        enteredViewModel(saved, serverSessionId = "server-1").handleIntent(ChatContract.Intent.SaveSplitCard(saved.id))

        assertThat(appended.decoded().filterIsInstance<MessageUiState.SaveNotice>()).isEmpty()
        assertThat(appended.decoded().first()).isEqualTo(MessageUiState.User("청소 저장했어"))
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
}
