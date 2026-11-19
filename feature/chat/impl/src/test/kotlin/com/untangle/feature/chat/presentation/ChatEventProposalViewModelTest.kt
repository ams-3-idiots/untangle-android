package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.untangle.feature.chat.domain.model.ChatResponse
import com.untangle.feature.chat.domain.model.DeviceEvent
import com.untangle.feature.chat.domain.model.EventApplyException
import com.untangle.feature.chat.domain.model.EventProposal
import com.untangle.feature.chat.domain.model.EventProposalType
import com.untangle.feature.chat.domain.model.EventRef
import com.untangle.feature.chat.domain.model.EventValues
import com.untangle.feature.chat.domain.model.ProposalResult
import com.untangle.feature.chat.domain.model.SessionHistoryWindow
import com.untangle.feature.chat.domain.model.StoredMessage
import com.untangle.feature.chat.domain.model.StoredRow
import com.untangle.feature.chat.domain.repository.CalendarEventRepository
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.domain.usecase.ApplyEventProposalUseCase
import com.untangle.feature.chat.presentation.contract.ChatContract
import com.untangle.feature.chat.presentation.contract.EventConfirmUiState
import com.untangle.feature.chat.presentation.contract.state.EventCardFailure
import com.untangle.feature.chat.presentation.contract.state.EventCardStatus
import com.untangle.feature.chat.presentation.contract.state.EventValuesUiState
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.toStored
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatEventProposalViewModelTest {

    private val chatRepository: ChatRepository = mockk()
    private val calendarEventRepository: CalendarEventRepository = mockk()
    private val window = MutableStateFlow(SessionHistoryWindow("c1", "server-1", 1, emptyList()))

    private val ref = EventRef(eventId = 10, originalStartMillis = 1_000)
    private val seen = EventValues(1_000, 2_000, "회의")
    private val changes = EventValues(startMillis = 3_000, endMillis = 4_000)
    private val device = DeviceEvent(ref, originalEventId = null, values = seen)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { chatRepository.observeTaskTitles(any()) } returns flowOf(emptyMap())
        coEvery { chatRepository.observeConversation(any()) } returns window
        coEvery { chatRepository.setTurnSeq(any(), any()) } just Runs
        coEvery { chatRepository.recordProposalResult(any(), any()) } just Runs
        // 저장소 쓰기를 창에 그대로 반영한다. Room이 쓰기마다 창을 다시 방출하는 것과 같다.
        fun append(row: StoredMessage) {
            window.value = window.value.copy(messages = window.value.messages + StoredRow(window.value.messages.size + 1, row))
        }
        coEvery { chatRepository.appendMessage(any(), any()) } answers { append(secondArg()) }
        coEvery { chatRepository.appendMessages(any(), any()) } answers { secondArg<List<StoredMessage>>().forEach(::append) }
        coEvery { chatRepository.updateMessage(any(), any(), any()) } answers {
            val id = secondArg<String>()
            window.value = window.value.copy(
                messages = window.value.messages.map {
                    if (it.message.messageId == id) it.copy(message = StoredMessage(id, thirdArg())) else it
                },
            )
            true
        }
        coEvery { calendarEventRepository.isLinkedCalendarWritable() } returns true
        coEvery { calendarEventRepository.lookupEvent(ref) } returns device
        coEvery { calendarEventRepository.updateEvent(any(), any()) } returns ref
        coEvery { calendarEventRepository.deleteEvent(any()) } just Runs
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun card(
        type: EventProposalType = EventProposalType.UPDATE_EVENT,
        status: EventCardStatus? = null,
        failure: EventCardFailure? = null,
    ) = MessageUiState.EventProposalCard(
        id = "proposal#e1",
        proposalId = "e1",
        proposalType = type.wire,
        eventId = ref.eventId,
        originalStartMillis = ref.originalStartMillis,
        seen = EventValuesUiState(1_000, 2_000, "회의"),
        changes = if (type == EventProposalType.DELETE_EVENT) EventValuesUiState() else EventValuesUiState(3_000, 4_000),
        status = status,
        failure = failure,
        sessionId = "server-1",
        turnIndex = 1,
    )

    private fun enteredViewModel(vararg messages: MessageUiState): ChatViewModel {
        window.value = window.value.copy(messages = messages.mapIndexed { i, it -> StoredRow(i + 1, it.toStored()) })
        return ChatViewModel(
            chatRepository,
            mockk(),
            mockk(relaxed = true),
            mockk(relaxed = true),
            SavedStateHandle(),
            mockk(relaxed = true),
            calendarEventRepository,
            ApplyEventProposalUseCase(calendarEventRepository),
        ).also { it.onShown(null) }
    }

    private val ChatViewModel.eventCards
        get() = uiState.value.sessionHistory.history.filterIsInstance<MessageUiState.EventProposalCard>()

    private val ChatViewModel.eventCard get() = eventCards.single()

    private fun ChatViewModel.apply() = handleIntent(ChatContract.Intent.DecideEventProposal("proposal#e1", apply = true))

    private fun assertNothingWritten() {
        coVerify(exactly = 0) { calendarEventRepository.updateEvent(any(), any()) }
        coVerify(exactly = 0) { calendarEventRepository.deleteEvent(any()) }
    }

    @Test
    fun `일정 변경안 n건은 결정 전 카드 n개로 저장되고 기기 캘린더에 쓰지 않는다`() {
        val proposals = listOf("e1", "e2").map { EventProposal(it, EventProposalType.UPDATE_EVENT, ref, seen, changes) }
        coEvery { chatRepository.sendMessage(any(), any()) } returns ChatResponse.Proposal("옮길까요?", emptyList(), events = proposals)

        val viewModel = enteredViewModel()
        viewModel.handleIntent(ChatContract.Intent.SendTurn("회의 미뤄줘"))

        assertThat(viewModel.eventCards.map { it.proposalId to it.status }).containsExactly("e1" to null, "e2" to null)
        assertThat(viewModel.eventCards.map { it.readOnly }).containsExactly(false, false)
        assertNothingWritten()
    }

    @Test
    fun `읽기 전용 캘린더를 연결했으면 받은 카드가 읽기 전용이고 적용해도 쓰지 않는다`() {
        coEvery { calendarEventRepository.isLinkedCalendarWritable() } returns false
        val proposal = EventProposal("e1", EventProposalType.UPDATE_EVENT, ref, seen, changes)
        coEvery { chatRepository.sendMessage(any(), any()) } returns ChatResponse.Proposal("옮길까요?", emptyList(), events = listOf(proposal))

        val viewModel = enteredViewModel()
        viewModel.handleIntent(ChatContract.Intent.SendTurn("회의 미뤄줘"))
        viewModel.apply()

        assertThat(viewModel.eventCard.readOnly).isTrue()
        assertNothingWritten()
    }

    @Test
    fun `적용할 때 읽기 전용이 되었으면 카드를 읽기 전용으로 바꾸고 쓰지 않는다`() {
        val viewModel = enteredViewModel(card())
        coEvery { calendarEventRepository.isLinkedCalendarWritable() } returns false

        viewModel.apply()

        assertThat(viewModel.eventCard.readOnly).isTrue()
        assertThat(viewModel.eventCard.status).isNull()
        assertNothingWritten()
    }

    @Test
    fun `기기 값이 AI가 본 값과 같으면 묻지 않고 바뀌는 항목만 쓰고 쓴 회차를 보고한다`() {
        val written = EventRef(eventId = 11, originalStartMillis = 1_000)
        coEvery { calendarEventRepository.updateEvent(device, changes) } returns written
        val viewModel = enteredViewModel(card())

        viewModel.apply()

        assertThat(viewModel.eventCard.status).isEqualTo(EventCardStatus.APPLIED)
        assertThat(viewModel.uiState.value.eventConfirm).isNull()
        coVerify(exactly = 1) { calendarEventRepository.updateEvent(device, changes) }
        coVerify(exactly = 1) { chatRepository.recordProposalResult("server-1", ProposalResult.EventApplied("e1", written)) }
    }

    @Test
    fun `기기 값이 다르면 쓰지 않고 차이를 묻고, 그래도 적용하면 쓴다`() {
        val moved = device.copy(values = seen.copy(startMillis = 1_500, endMillis = 2_500))
        coEvery { calendarEventRepository.lookupEvent(ref) } returns moved
        val viewModel = enteredViewModel(card())

        viewModel.apply()

        assertThat(viewModel.uiState.value.eventConfirm).isEqualTo(
            EventConfirmUiState("proposal#e1", card().seen, EventValuesUiState(1_500, 2_500, "회의")),
        )
        assertThat(viewModel.eventCard.status).isNull()
        assertNothingWritten()

        viewModel.handleIntent(ChatContract.Intent.ConfirmEventProposal)

        assertThat(viewModel.uiState.value.eventConfirm).isNull()
        assertThat(viewModel.eventCard.status).isEqualTo(EventCardStatus.APPLIED)
        coVerify(exactly = 1) { calendarEventRepository.updateEvent(moved, changes) }
    }

    @Test
    fun `카드를 복구하는 저장이 끝나야 확인창을 보이고 저장 방출이 늦어도 적용한다`() {
        val moved = device.copy(values = seen.copy(title = "점심"))
        coEvery { calendarEventRepository.lookupEvent(ref) } returns moved
        val restore = CompletableDeferred<Boolean>()
        val viewModel = enteredViewModel(card())
        var updates = 0
        coEvery { chatRepository.updateMessage(any(), any(), any()) } coAnswers {
            when (++updates) {
                1 -> {
                    window.value = window.value.copy(messages = listOf(StoredRow(1, card(status = EventCardStatus.APPLYING).toStored())))
                    true
                }
                2 -> restore.await()
                else -> true
            }
        }

        viewModel.apply()
        assertThat(viewModel.eventCard.status).isEqualTo(EventCardStatus.APPLYING)
        assertThat(viewModel.uiState.value.eventConfirm).isNull()

        restore.complete(true)
        assertThat(viewModel.uiState.value.eventConfirm).isNotNull()
        viewModel.handleIntent(ChatContract.Intent.ConfirmEventProposal)

        coVerify(exactly = 1) { calendarEventRepository.updateEvent(moved, changes) }
    }

    @Test
    fun `차이를 묻다 취소하면 카드는 결정 전 그대로다`() {
        coEvery { calendarEventRepository.lookupEvent(ref) } returns device.copy(values = seen.copy(title = "점심"))
        val viewModel = enteredViewModel(card())

        viewModel.apply()
        viewModel.handleIntent(ChatContract.Intent.DismissEventConfirm)

        assertThat(viewModel.uiState.value.eventConfirm).isNull()
        assertThat(viewModel.eventCard).isEqualTo(card())
        assertNothingWritten()
    }

    @Test
    fun `지우기는 값을 비교하지 않고 그 회차를 지운다`() {
        coEvery { calendarEventRepository.lookupEvent(ref) } returns device.copy(values = seen.copy(title = "점심"))
        val viewModel = enteredViewModel(card(EventProposalType.DELETE_EVENT))

        viewModel.apply()

        assertThat(viewModel.eventCard.status).isEqualTo(EventCardStatus.APPLIED)
        coVerify(exactly = 1) { calendarEventRepository.deleteEvent(any()) }
        coVerify(exactly = 1) { chatRepository.recordProposalResult("server-1", ProposalResult.EventApplied("e1", ref)) }
    }

    @Test
    fun `쓰기가 실패하면 이유를 카드에 저장하고 보고하지 않는다`() {
        val cases = listOf(
            SecurityException() to EventCardFailure.PERMISSION,
            EventApplyException(EventApplyException.Reason.CALENDAR_MISSING) to EventCardFailure.CALENDAR_MISSING,
            EventApplyException(EventApplyException.Reason.EVENT_MISSING) to EventCardFailure.EVENT_MISSING,
            EventApplyException(EventApplyException.Reason.SYNC_OFF) to EventCardFailure.SYNC_OFF,
            IllegalStateException() to EventCardFailure.UNKNOWN,
        )
        cases.forEach { (error, failure) ->
            coEvery { calendarEventRepository.updateEvent(any(), any()) } throws error
            val viewModel = enteredViewModel(card())

            viewModel.apply()

            assertThat(viewModel.eventCard.status).isEqualTo(EventCardStatus.FAILED)
            assertThat(viewModel.eventCard.failure).isEqualTo(failure)
        }
        coVerify(exactly = 0) { chatRepository.recordProposalResult(any(), any()) }
    }

    @Test
    fun `일정을 찾지 못하면 쓰지 않고 일정 없음으로 실패한다`() {
        coEvery { calendarEventRepository.lookupEvent(ref) } throws EventApplyException(EventApplyException.Reason.EVENT_MISSING)
        val viewModel = enteredViewModel(card())

        viewModel.apply()

        assertThat(viewModel.eventCard.failure).isEqualTo(EventCardFailure.EVENT_MISSING)
        assertNothingWritten()
    }

    @Test
    fun `다시 시도는 기기 값을 다시 읽고 비교부터 한다`() {
        coEvery { calendarEventRepository.lookupEvent(ref) } returns device.copy(values = seen.copy(title = "점심"))
        val viewModel = enteredViewModel(card(status = EventCardStatus.FAILED, failure = EventCardFailure.PERMISSION))

        viewModel.apply()

        coVerify(exactly = 1) { calendarEventRepository.lookupEvent(ref) }
        assertThat(viewModel.uiState.value.eventConfirm).isNotNull()
        assertNothingWritten()
    }

    @Test
    fun `쓰는 중으로 저장된 채 열린 카드는 결과 모름이라 다시 적용할 수 있다`() {
        val viewModel = enteredViewModel(card(status = EventCardStatus.APPLYING))

        assertThat(viewModel.uiState.value.applyingEventCardId).isNull()
        viewModel.apply()

        assertThat(viewModel.eventCard.status).isEqualTo(EventCardStatus.APPLIED)
        coVerify(exactly = 1) { calendarEventRepository.updateEvent(device, changes) }
    }

    @Test
    fun `적용을 마친 카드와 건너뛴 카드는 다시 적용하지 않는다`() {
        listOf(EventCardStatus.APPLIED, EventCardStatus.SKIPPED).forEach { status ->
            enteredViewModel(card(status = status)).apply()
        }

        coVerify(exactly = 0) { calendarEventRepository.lookupEvent(any()) }
        assertNothingWritten()
    }

    @Test
    fun `건너뛰기는 쓰지 않고 건너뜀을 보고한다`() {
        val viewModel = enteredViewModel(card())

        viewModel.handleIntent(ChatContract.Intent.DecideEventProposal("proposal#e1", apply = false))

        assertThat(viewModel.eventCard.status).isEqualTo(EventCardStatus.SKIPPED)
        coVerify(exactly = 1) { chatRepository.recordProposalResult("server-1", ProposalResult.Rejected("e1")) }
        coVerify(exactly = 0) { calendarEventRepository.lookupEvent(any()) }
        assertNothingWritten()
    }
}
