package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.Question
import com.untangle.feature.chat.domain.model.SessionHistoryWindow
import com.untangle.feature.chat.domain.model.StoredMessage
import com.untangle.feature.chat.domain.model.StoredRow
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.domain.repository.ReportRepository
import com.untangle.feature.chat.presentation.contract.ChatContract
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.QuestionUiState
import com.untangle.feature.chat.presentation.contract.state.toStored
import com.untangle.feature.chat.presentation.contract.state.toUiState
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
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
class ChatQuestionBundleViewModelTest {

    private val chatRepository: ChatRepository = mockk()
    private val analytics: AnalyticsHelper = mockk(relaxed = true)
    private val tti: TtiTracker = mockk(relaxed = true)
    private val window = MutableStateFlow(window())

    private val bundle = MessageUiState.Ai(
        id = "turn#1",
        text = "몇 가지만 물어볼게요.",
        questions = listOf(
            QuestionUiState("이사 날짜는 정해졌어요?", listOf("다음 달 초예요", "아직 안 정했어요")),
            QuestionUiState("논문 마감은 언제예요?"),
        ),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { chatRepository.sessionTasks(any()) } returns emptyList()
        every { chatRepository.observeTaskTitles(any()) } returns flowOf(emptyMap())
        coEvery { chatRepository.splitTargetTasks() } returns emptyList()
        coEvery { chatRepository.appendMessage(any(), any()) } just Runs
        coEvery { chatRepository.setTurnSeq(any(), any()) } just Runs
        coEvery { chatRepository.observeConversation(any()) } returns window
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun window(vararg messages: MessageUiState) = SessionHistoryWindow(
        conversationId = "c1",
        serverSessionId = "server-1",
        turnSeq = 1,
        messages = messages.mapIndexed { i, it -> StoredRow(seq = i + 1, message = it.toStored()) },
    )

    private fun enteredViewModel() =
        ChatViewModel(chatRepository, mockk(), analytics, tti, SavedStateHandle(), mockk(relaxed = true))
            .also { it.onShown(null) }

    @Test
    fun `질문 묶음 턴은 도입 문장과 질문 목록을 같은 AI 행에 저장하고 선택지를 남기지 않는다`() {
        coEvery { chatRepository.chat(any(), any(), any()) } returns ChatOutcome.Success(
            ChatTurn.Chat("몇 가지만 물어볼게요.", emptyList(), listOf(Question("q1", listOf("a")), Question("q2", emptyList()))),
        )
        val stored = mutableListOf<StoredMessage>()
        coEvery { chatRepository.appendMessage(any(), capture(stored)) } just Runs

        val viewModel = enteredViewModel().apply { handleIntent(ChatContract.Intent.SendTurn("정리해줘")) }

        val ai = stored.map { StoredRow(0, it).toUiState() }.filterIsInstance<MessageUiState.Ai>().single()
        assertThat(ai.text).isEqualTo("몇 가지만 물어볼게요.")
        assertThat(ai.questions)
            .containsExactly(QuestionUiState("q1", listOf("a")), QuestionUiState("q2"))
            .inOrder()
        assertThat(viewModel.uiState.value.options).isEmpty()
    }

    @Test
    fun `질문 목록 키가 없는 옛 AI 행은 묶음 없는 메시지로 읽힌다`() {
        val legacy = StoredRow(1, StoredMessage("turn#1", """{"type":"ai","id":"turn#1","text":"언제까지?"}"""))

        val ai = legacy.toUiState() as MessageUiState.Ai

        assertThat(ai.text).isEqualTo("언제까지?")
        assertThat(ai.questions).isEmpty()
    }

    @Test
    fun `묶음 없는 AI 행의 payload는 질문 키를 쓰지 않는다`() {
        assertThat(MessageUiState.Ai(id = "turn#1", text = "응").toStored().payload).doesNotContain("questions")
    }

    @Test
    fun `마지막 AI 메시지가 묶음을 갖고 그 뒤에 사용자 메시지가 없으면 활성 묶음이다`() {
        window.value = window(MessageUiState.User("정리해줘"), bundle)

        assertThat(enteredViewModel().uiState.value.activeBundle).isEqualTo(bundle)
    }

    @Test
    fun `묶음 뒤에 사용자 메시지가 있으면 활성 묶음이 없다`() {
        window.value = window(bundle, MessageUiState.User("그냥 내가 말할게"))

        assertThat(enteredViewModel().uiState.value.activeBundle).isNull()
    }

    @Test
    fun `마지막 AI 메시지에 묶음이 없으면 앞선 묶음은 활성이 아니다`() {
        window.value = window(bundle, MessageUiState.Ai(id = "turn#2", text = "알겠어요"))

        assertThat(enteredViewModel().uiState.value.activeBundle).isNull()
    }

    @Test
    fun `사용자 메시지가 아닌 기록 항목은 활성 판정에 영향을 주지 않는다`() {
        window.value = window(bundle, MessageUiState.System("되돌렸어요"), MessageUiState.SaveNotice(plannedFor = null))

        assertThat(enteredViewModel().uiState.value.activeBundle).isEqualTo(bundle)
    }

    @Test
    fun `다시 열어도 기록의 마지막 묶음이 활성 묶음으로 복원된다`() {
        window.value = window(bundle)
        enteredViewModel()

        assertThat(enteredViewModel().uiState.value.activeBundle?.questions).isEqualTo(bundle.questions)
    }

    @Test
    fun `묶음 답은 보낸 문자열 그대로 사용자 메시지로 저장되고 활성 묶음이 없어진다`() {
        coEvery { chatRepository.chat(any(), any(), any()) } returns ChatOutcome.Success(ChatTurn.Chat("고마워요", emptyList()))
        val answer = "이사 날짜는 정해졌어요?\n→ 다음 달 초예요\n\n논문 마감은 언제예요?\n→ 건너뜀"
        window.value = window(bundle)
        val viewModel = enteredViewModel()
        val userRow = MessageUiState.User(answer).toStored()

        viewModel.handleIntent(ChatContract.Intent.SendTurn(answer))
        window.value = window(bundle, MessageUiState.User(answer))

        coVerify(exactly = 1) { chatRepository.appendMessage(any(), userRow) }
        coVerify(exactly = 1) { chatRepository.chat("server-1", answer, any()) }
        assertThat(viewModel.uiState.value.activeBundle).isNull()
    }
}
