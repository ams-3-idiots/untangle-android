package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.feature.chat.domain.model.SessionHistoryWindow
import com.untangle.feature.chat.domain.model.StoredRow
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.domain.repository.ReportRepository
import com.untangle.feature.chat.presentation.contract.ChatContract
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.SubtaskUiState
import com.untangle.feature.chat.presentation.contract.state.TaskUiState
import com.untangle.feature.chat.presentation.contract.state.toStored
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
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
        coEvery { chatRepository.sessionTasks() } returns emptyList()
        coEvery { chatRepository.updateMessage(any(), any(), any()) } returns true
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun enteredViewModel(): ChatViewModel {
        val window = SessionHistoryWindow(
            conversationId = CONVERSATION_ID,
            serverSessionId = null,
            turnSeq = 1,
            messages = listOf(StoredRow(seq = 1, message = card.toStored())),
        )
        coEvery { chatRepository.observeConversation(any()) } returns flowOf(window)
        return ChatViewModel(chatRepository, reportRepository, analytics, tti, SavedStateHandle())
            .also { it.handleIntent(ChatContract.Intent.Enter) }
    }

    private fun ChatViewModel.edit(parent: TaskUiState = card.parent, subtasks: List<SubtaskUiState> = card.subtasks) =
        handleIntent(ChatContract.Intent.EditSplitCard(card.id, parent, subtasks))

    private fun verifyCardEditedLogged(times: Int) =
        verify(exactly = times) { analytics.logEvent("chat_card_edited", any()) }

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
}
