package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.tti.TtiTracker
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.Question
import com.untangle.feature.chat.domain.model.QuestionAnswer
import com.untangle.feature.chat.domain.model.QuestionOption
import com.untangle.feature.chat.domain.model.SessionHistoryWindow
import com.untangle.feature.chat.domain.model.StoredMessage
import com.untangle.feature.chat.domain.model.StoredRow
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.domain.repository.ReportRepository
import com.untangle.core.stt.SpeechRecognizer
import com.untangle.feature.chat.presentation.contract.BundleAnswer
import com.untangle.feature.chat.presentation.contract.BundlePanel
import com.untangle.feature.chat.presentation.contract.ChatContract
import com.untangle.feature.chat.presentation.contract.constants.bundleAnswerText
import com.untangle.feature.chat.presentation.contract.constants.parseBundleAnswer
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.QuestionOptionUiState
import com.untangle.feature.chat.presentation.contract.state.QuestionUiState
import com.untangle.feature.chat.presentation.contract.state.toStored
import com.untangle.feature.chat.presentation.contract.state.toUiState
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class ChatQuestionBundleViewModelTest {

    private val chatRepository: ChatRepository = mockk()
    private val analytics: AnalyticsHelper = mockk(relaxed = true)
    private val tti: TtiTracker = mockk(relaxed = true)
    private val recognizer: SpeechRecognizer = mockk(relaxed = true)
    private val window = MutableStateFlow(window())

    private val bundle = MessageUiState.Ai(
        id = "turn#1",
        text = "몇 가지만 물어볼게요.",
        questions = listOf(
            q(1, "이사 날짜는 정해졌어요?", "다음 달 초예요", "아직 안 정했어요"),
            q(2, "논문 마감은 언제예요?"),
        ),
        questionSetId = "set-1",
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { chatRepository.sessionTasks(any()) } returns emptyList()
        every { chatRepository.observeTaskTitles(any()) } returns flowOf(emptyMap())
        coEvery { chatRepository.splitTargetTasks() } returns emptyList()
        coEvery { chatRepository.appendMessage(any(), any()) } just Runs
        coEvery { chatRepository.appendMessages(any(), any()) } just Runs
        coEvery { chatRepository.setTurnSeq(any(), any()) } just Runs
        coEvery { chatRepository.observeConversation(any()) } returns window
        coEvery { chatRepository.updateMessage(any(), any(), any()) } returns true
        coEvery { chatRepository.closeBundle(any(), any(), any()) } just Runs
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

    private val now = Instant.parse("2026-10-24T12:00:00Z")

    private fun enteredViewModel(clock: Clock = Clock.fixed(now, ZoneOffset.UTC)) =
        ChatViewModel(chatRepository, mockk(), analytics, tti, SavedStateHandle(), recognizer, clock)
            .also { it.onShown(null) }

    /** 저장소 쓰기를 기록에 그대로 반영한다 — 쓰기가 창을 다시 방출하는 Room처럼. */
    private fun reflectWrites() {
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
        coEvery { chatRepository.closeBundle(any(), any(), any()) } answers {
            val closed = secondArg<StoredMessage?>()
            val payload = thirdArg<StoredMessage>().payload
            val messages = window.value.messages.map {
                if (it.message.messageId == closed?.messageId) it.copy(message = closed) else it
            }
            window.value = window.value.copy(messages = messages - messages.last { it.message.payload == payload })
        }
    }

    private fun storedAi(): MessageUiState.Ai =
        window.value.messages.mapNotNull { it.toUiState() as? MessageUiState.Ai }.last()

    @Test
    fun `질문 묶음 턴은 도입 문장과 질문 목록을 같은 AI 행에 저장하고 선택지를 남기지 않는다`() {
        coEvery { chatRepository.chat(any(), any(), any()) } returns ChatOutcome.Success(
            ChatTurn.Chat(
                "몇 가지만 물어볼게요.",
                emptyList(),
                listOf(Question(1, "q1", listOf(QuestionOption(7, "a"))), Question(2, "q2", emptyList())),
                questionSetId = "set-1",
            ),
        )
        val stored = mutableListOf<StoredMessage>()
        coEvery { chatRepository.appendMessage(any(), capture(stored)) } just Runs
        coEvery { chatRepository.appendMessages(any(), any()) } answers { stored.addAll(secondArg()) }

        val viewModel = enteredViewModel().apply { handleIntent(ChatContract.Intent.SendTurn("정리해줘")) }

        val ai = stored.map { StoredRow(0, it).toUiState() }.filterIsInstance<MessageUiState.Ai>().single()
        assertThat(ai.text).isEqualTo("몇 가지만 물어볼게요.")
        assertThat(ai.questions)
            .containsExactly(QuestionUiState(1, "q1", listOf(QuestionOptionUiState(7, "a"))), q(2, "q2"))
            .inOrder()
        assertThat(ai.questionSetId).isEqualTo("set-1")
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
    fun `questionSetId가 없는 묶음은 제출할 수 없어 활성이 아니다`() {
        window.value = window(bundle.copy(questionSetId = null))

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
    fun `완료하면 묶음 답 문자열이 사용자 메시지로 저장되고 서버에는 id로 제출되며 활성 묶음이 없어진다`() {
        coEvery { chatRepository.submitAnswers(any(), any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Chat("고마워요", emptyList()))
        val answer = "이사 날짜는 정해졌어요?\n→ 다음 달 초예요\n\n논문 마감은 언제예요?\n→ 건너뜀"
        window.value = window(bundle)
        val viewModel = enteredViewModel()
        viewModel.answer(BundleAnswer.Option(1, "다음 달 초예요"))

        viewModel.handleIntent(ChatContract.Intent.SubmitBundle)
        window.value = window(bundle, MessageUiState.User(answer))

        coVerify(exactly = 1) { chatRepository.appendMessage(any(), MessageUiState.User(answer).toStored()) }
        coVerify(exactly = 1) {
            chatRepository.submitAnswers("server-1", "set-1", listOf(QuestionAnswer.Choice(1, 1), QuestionAnswer.Skip(2)), any())
        }
        coVerify(exactly = 0) { chatRepository.chat(any(), any(), any()) }
        assertThat(viewModel.uiState.value.activeBundle).isNull()
    }

    private val bundle3 = MessageUiState.Ai(
        id = "turn#1",
        text = "몇 가지만 물어볼게요.",
        questions = listOf(
            q(1, "오늘 가장 먼저 할 일이 있어요?", "보고서 마무리", "메일 답장"),
            q(2, "언제 시작하고 싶어요?", "지금", "오후"),
            q(3, "얼마나 걸릴 것 같아요?"),
        ),
        questionSetId = "set-3",
    )

    private fun ChatViewModel.answer(answer: BundleAnswer) =
        handleIntent(ChatContract.Intent.AnswerBundleQuestion(answer))

    private fun ChatViewModel.panel(panel: BundlePanel) = handleIntent(ChatContract.Intent.ChangeBundlePanel(panel))

    private val ChatViewModel.progress get() = requireNotNull(uiState.value.bundleProgress) { "묶음 진행 상태가 없다" }

    @Test
    fun `활성 묶음이 오면 첫 질문과 빈 답으로 펼친 패널이 보이고 shown이 한 번 나간다`() {
        window.value = window(bundle3)

        val state = enteredViewModel().uiState.value

        assertThat(state.bundlePanelVisible).isTrue()
        val progress = requireNotNull(state.bundleProgress) { "묶음 진행 상태가 없다" }
        assertThat(progress.index).isEqualTo(0)
        assertThat(progress.answers).isEmpty()
        verify(exactly = 1) { analytics.logEvent("question_bundle_shown", mapOf("question_count" to 3)) }
    }

    @Test
    fun `프로세스가 죽은 뒤 새 ViewModel은 같은 묶음을 첫 질문과 빈 답으로 연다`() {
        window.value = window(bundle3)
        enteredViewModel().apply { answer(BundleAnswer.Skipped) }

        val restored = enteredViewModel().progress

        assertThat(restored.index).isEqualTo(0)
        assertThat(restored.answers).isEmpty()
        assertThat(restored.panel).isEqualTo(BundlePanel.OPEN)
    }

    @Test
    fun `마지막이 아닌 질문의 선택지는 체크를 보인 뒤 넘어가고 마지막 질문의 선택지는 넘어가지 않는다`() = runTest {
        window.value = window(bundle3)
        val viewModel = enteredViewModel()

        viewModel.answer(BundleAnswer.Option(1, "보고서 마무리"))
        assertThat(viewModel.progress.index).isEqualTo(0)
        advanceTimeBy(BUNDLE_ADVANCE_DELAY_MILLIS + 1)
        assertThat(viewModel.progress.index).isEqualTo(1)

        viewModel.answer(BundleAnswer.Option(1, "지금"))
        advanceTimeBy(BUNDLE_ADVANCE_DELAY_MILLIS + 1)
        viewModel.answer(BundleAnswer.Option(1, "두 시간쯤"))
        advanceTimeBy(BUNDLE_ADVANCE_DELAY_MILLIS + 1)

        assertThat(viewModel.progress.index).isEqualTo(2)
        assertThat(viewModel.progress.answers[2]).isEqualTo(BundleAnswer.Option(1, "두 시간쯤"))
    }

    @Test
    fun `넘어가기 전에 다른 질문으로 옮기면 그 자리에 머문다`() = runTest {
        window.value = window(bundle3)
        val viewModel = enteredViewModel()
        viewModel.handleIntent(ChatContract.Intent.ShowBundleQuestion(1))

        viewModel.answer(BundleAnswer.Option(1, "지금"))
        viewModel.handleIntent(ChatContract.Intent.ShowBundleQuestion(0))
        advanceTimeBy(BUNDLE_ADVANCE_DELAY_MILLIS + 1)

        assertThat(viewModel.progress.index).isEqualTo(0)
    }

    @Test
    fun `선택지를 고른 직후 직접 작성으로 바꾸면 넘어가지 않는다`() = runTest {
        window.value = window(bundle3)
        val viewModel = enteredViewModel()

        viewModel.answer(BundleAnswer.Option(1, "보고서 마무리"))
        viewModel.answer(BundleAnswer.Written("기획서"))
        advanceTimeBy(BUNDLE_ADVANCE_DELAY_MILLIS + 1)

        assertThat(viewModel.progress.index).isEqualTo(0)
    }

    @Test
    fun `선택지를 다시 고르면 마지막 선택부터 다시 잰다`() = runTest {
        window.value = window(bundle3)
        val viewModel = enteredViewModel()

        viewModel.answer(BundleAnswer.Option(1, "보고서 마무리"))
        advanceTimeBy(BUNDLE_ADVANCE_DELAY_MILLIS - 100)
        viewModel.answer(BundleAnswer.Option(2, "메일 답장"))
        advanceTimeBy(BUNDLE_ADVANCE_DELAY_MILLIS - 100)
        assertThat(viewModel.progress.index).isEqualTo(0)

        advanceTimeBy(101)
        assertThat(viewModel.progress.index).isEqualTo(1)
    }

    @Test
    fun `건너뛰기는 바로 넘어가고 마지막 질문에서는 답만 정한다`() {
        window.value = window(bundle3)
        val viewModel = enteredViewModel()

        viewModel.answer(BundleAnswer.Skipped)
        viewModel.answer(BundleAnswer.Skipped)
        viewModel.answer(BundleAnswer.Skipped)

        assertThat(viewModel.progress.index).isEqualTo(2)
        assertThat(viewModel.progress.answers.values).containsExactly(BundleAnswer.Skipped, BundleAnswer.Skipped, BundleAnswer.Skipped)
    }

    @Test
    fun `질문이 하나인 묶음은 선택지를 눌러도 넘어가지 않는다`() = runTest {
        window.value = window(bundle3.copy(questions = bundle3.questions.take(1)))
        val viewModel = enteredViewModel()

        viewModel.answer(BundleAnswer.Option(2, "메일 답장"))
        advanceTimeBy(BUNDLE_ADVANCE_DELAY_MILLIS + 1)

        assertThat(viewModel.progress.index).isEqualTo(0)
        assertThat(viewModel.uiState.value.bundleAnswerText).isEqualTo("오늘 가장 먼저 할 일이 있어요?\n→ 메일 답장")
    }

    @Test
    fun `완료 전에는 답하기 옮기기 닫기 다시 열기 어느 것도 요청을 만들지 않는다`() {
        window.value = window(bundle3)
        val viewModel = enteredViewModel()

        viewModel.answer(BundleAnswer.Skipped)
        viewModel.answer(BundleAnswer.Written("오후에"))
        viewModel.handleIntent(ChatContract.Intent.ShowBundleQuestion(0))
        viewModel.panel(BundlePanel.CLOSED)
        viewModel.panel(BundlePanel.OPEN)

        coVerify(exactly = 0) { chatRepository.chat(any(), any(), any()) }
        coVerify(exactly = 0) { chatRepository.submitAnswers(any(), any(), any(), any()) }
        coVerify(exactly = 0) { chatRepository.appendMessage(any(), any()) }
    }

    @Test
    fun `닫았다 다시 열어도 보던 질문과 고른 답이 남고 shown은 한 번 closed는 닫을 때만 나간다`() {
        window.value = window(bundle3)
        val viewModel = enteredViewModel()
        viewModel.answer(BundleAnswer.Skipped)

        viewModel.panel(BundlePanel.CLOSED)
        assertThat(viewModel.uiState.value.bundlePanelVisible).isFalse()
        assertThat(viewModel.uiState.value.bundleReopenVisible).isTrue()
        viewModel.panel(BundlePanel.OPEN)
        window.value = window(bundle3)

        assertThat(viewModel.progress.index).isEqualTo(1)
        assertThat(viewModel.progress.answers).containsExactly(0, BundleAnswer.Skipped)
        verify(exactly = 1) { analytics.logEvent("question_bundle_shown", any()) }
        verify(exactly = 1) { analytics.logEvent("question_bundle_closed", any()) }
    }

    @Test
    fun `녹음 바가 보이는 동안에는 다시 보기가 패널을 열지 않는다`() {
        coEvery { recognizer.listen(any(), any()) } coAnswers { awaitCancellation() }
        window.value = window(bundle3)
        val viewModel = enteredViewModel()
        viewModel.panel(BundlePanel.CLOSED)
        viewModel.handleIntent(ChatContract.Intent.TapMic(permissionGranted = true))

        viewModel.panel(BundlePanel.OPEN)

        assertThat(viewModel.uiState.value.voiceBar).isNotNull()
        assertThat(viewModel.progress.panel).isEqualTo(BundlePanel.CLOSED)
    }

    @Test
    fun `선택지 건너뛰기 직접 작성으로 답하고 완료하면 질문마다 답 하나가 나가고 sent의 수가 질문 수와 맞는다`() {
        coEvery { chatRepository.submitAnswers(any(), any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Chat("좋아요", emptyList()))
        window.value = window(bundle3)
        val viewModel = enteredViewModel()
        viewModel.answer(BundleAnswer.Option(1, "보고서 마무리"))
        viewModel.handleIntent(ChatContract.Intent.ShowBundleQuestion(1))
        viewModel.answer(BundleAnswer.Skipped)
        viewModel.answer(BundleAnswer.Written("두 시간\n쯤 "))
        val expected = "오늘 가장 먼저 할 일이 있어요?\n→ 보고서 마무리\n\n언제 시작하고 싶어요?\n→ 건너뜀\n\n얼마나 걸릴 것 같아요?\n→ 두 시간 쯤"

        viewModel.handleIntent(ChatContract.Intent.SubmitBundle)

        coVerify(exactly = 1) { chatRepository.appendMessage(any(), MessageUiState.User(expected).toStored()) }
        coVerify(exactly = 1) {
            chatRepository.submitAnswers(
                "server-1",
                "set-3",
                listOf(QuestionAnswer.Choice(1, 1), QuestionAnswer.Skip(2), QuestionAnswer.Text(3, "두 시간\n쯤")),
                any(),
            )
        }
        verify(exactly = 1) {
            analytics.logEvent(
                "question_bundle_sent",
                mapOf("question_count" to 3, "answered_count" to 2, "skipped_count" to 1, "written_count" to 1),
            )
        }
        assertThat(parseBundleAnswer(expected)).containsExactly(
            "오늘 가장 먼저 할 일이 있어요?" to "보고서 마무리",
            "언제 시작하고 싶어요?" to "건너뜀",
            "얼마나 걸릴 것 같아요?" to "두 시간 쯤",
        ).inOrder()
    }

    @Test
    fun `답하지 않았거나 공백만 적은 질문은 건너뜀으로 나간다`() {
        window.value = window(bundle3)
        val viewModel = enteredViewModel()
        viewModel.handleIntent(ChatContract.Intent.ShowBundleQuestion(2))
        viewModel.answer(BundleAnswer.Written("   "))

        assertThat(viewModel.uiState.value.bundleAnswerText).isEqualTo(
            "오늘 가장 먼저 할 일이 있어요?\n→ 건너뜀\n\n언제 시작하고 싶어요?\n→ 건너뜀\n\n얼마나 걸릴 것 같아요?\n→ 건너뜀",
        )
        coEvery { chatRepository.submitAnswers(any(), any(), any(), any()) } returns
            ChatOutcome.Success(ChatTurn.Chat("좋아요", emptyList()))
        viewModel.handleIntent(ChatContract.Intent.SubmitBundle)
        coVerify(exactly = 1) {
            chatRepository.submitAnswers(
                "server-1",
                "set-3",
                listOf(QuestionAnswer.Skip(1), QuestionAnswer.Skip(2), QuestionAnswer.Skip(3)),
                any(),
            )
        }
    }

    @Test
    fun `완료 뒤 응답을 기다리는 동안 패널이 사라지고 실패하면 기존 안내가 뜨고 패널은 돌아오지 않는다`() = runTest {
        coEvery { chatRepository.submitAnswers(any(), any(), any(), any()) } returns ChatOutcome.Failure(status = null)
        window.value = window(bundle3)
        val viewModel = enteredViewModel()
        val text = requireNotNull(viewModel.uiState.value.bundleAnswerText) { "묶음 답이 없다" }
        coEvery { chatRepository.appendMessage(any(), any()) } answers { window.value = window(bundle3, MessageUiState.User(text)) }

        viewModel.handleIntent(ChatContract.Intent.SubmitBundle)

        assertThat(viewModel.sideEffect.first()).isInstanceOf(ChatContract.SideEffect.ShowMessage::class.java)
        assertThat(viewModel.uiState.value.bundlePanelVisible).isFalse()
        assertThat(viewModel.uiState.value.bundleReopenVisible).isFalse()
        assertThat(viewModel.uiState.value.bundleProgress).isNull()
    }

    @Test
    fun `질문 묶음을 받으면 받은 시각을 AI 행에 저장한다`() {
        coEvery { chatRepository.chat(any(), any(), any()) } returns ChatOutcome.Success(
            ChatTurn.Chat("몇 가지만 물어볼게요.", emptyList(), listOf(Question(1, "q1", emptyList())), questionSetId = "set-1"),
        )
        reflectWrites()

        enteredViewModel().handleIntent(ChatContract.Intent.SendTurn("정리해줘"))

        assertThat(storedAi().receivedAt).isEqualTo(now.toEpochMilli())
    }

    @Test
    fun `409 question_set_not_pending이면 묶음 답을 지우고 패널이 읽기 전용이 된다`() =
        bundleClosedByServer(HttpResponseStatus.Conflict)

    @Test
    fun `만료 422도 묶음 답을 지우고 패널이 읽기 전용이 된다`() =
        bundleClosedByServer(HttpResponseStatus.UnprocessableEntity)

    private fun bundleClosedByServer(status: HttpResponseStatus) = runTest {
        coEvery { chatRepository.submitAnswers(any(), any(), any(), any()) } returns
            ChatOutcome.Failure(status, bundleNotPending = true)
        window.value = window(bundle3)
        reflectWrites()
        val viewModel = enteredViewModel()

        viewModel.handleIntent(ChatContract.Intent.SubmitBundle)

        assertThat(viewModel.sideEffect.first()).isInstanceOf(ChatContract.SideEffect.ShowMessage::class.java)
        assertThat(window.value.messages.map { it.toUiState() }).containsExactly(bundle3.copy(bundleClosed = true))
        val state = viewModel.uiState.value
        assertThat(state.bundleReadOnly).isTrue()
        assertThat(state.bundleReopenVisible).isTrue()
        viewModel.panel(BundlePanel.OPEN)
        assertThat(viewModel.uiState.value.bundlePanelVisible).isTrue()
        viewModel.answer(BundleAnswer.Skipped)
        viewModel.handleIntent(ChatContract.Intent.SubmitBundle)
        assertThat(viewModel.progress.answers).isEmpty()
        coVerify(exactly = 1) { chatRepository.submitAnswers(any(), any(), any(), any()) }
    }

    @Test
    fun `다른 409는 묶음 답을 남기고 묶음을 닫지 않는다`() = runTest {
        coEvery { chatRepository.submitAnswers(any(), any(), any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.Conflict)
        window.value = window(bundle3)
        reflectWrites()
        val viewModel = enteredViewModel()

        viewModel.handleIntent(ChatContract.Intent.SubmitBundle)

        viewModel.sideEffect.first()
        assertThat(window.value.messages.last().toUiState()).isInstanceOf(MessageUiState.User::class.java)
        coVerify(exactly = 0) { chatRepository.closeBundle(any(), any(), any()) }
    }

    @Test
    fun `받은 지 24시간이 지난 묶음은 읽기 전용으로 보이지만 닫힘을 저장하지 않고 shown이 나가지 않는다`() {
        window.value = window(bundle3.copy(receivedAt = now.toEpochMilli() - BUNDLE_EXPIRY_MILLIS))
        reflectWrites()

        val state = enteredViewModel().uiState.value

        assertThat(storedAi().bundleClosed).isFalse()
        assertThat(state.bundleReadOnly).isTrue()
        assertThat(state.bundlePanelVisible).isFalse()
        assertThat(state.bundleReopenVisible).isTrue()
        coVerify(exactly = 0) { chatRepository.updateMessage(any(), any(), any()) }
        verify(exactly = 0) { analytics.logEvent("question_bundle_shown", any()) }
    }

    @Test
    fun `살아 있는 VM에서 24시간이 지나면 제출을 막고 저장 없이 읽기 전용이 되며 시계가 돌아오면 다시 답할 수 있다`() {
        var millis = now.toEpochMilli()
        val clock = mockk<Clock> { every { millis() } answers { millis } }
        coEvery { chatRepository.submitAnswers(any(), any(), any(), any()) } returns
            ChatOutcome.Failure(HttpResponseStatus.Conflict)
        window.value = window(bundle3.copy(receivedAt = now.toEpochMilli()))
        reflectWrites()
        val viewModel = enteredViewModel(clock)
        viewModel.answer(BundleAnswer.Skipped)

        millis += BUNDLE_EXPIRY_MILLIS
        viewModel.handleIntent(ChatContract.Intent.SubmitBundle)

        assertThat(storedAi().bundleClosed).isFalse()
        assertThat(viewModel.uiState.value.bundleReadOnly).isTrue()
        coVerify(exactly = 0) { chatRepository.submitAnswers(any(), any(), any(), any()) }
        coVerify(exactly = 0) { chatRepository.updateMessage(any(), any(), any()) }

        millis = now.toEpochMilli()
        viewModel.onShown(null)
        assertThat(viewModel.uiState.value.bundleReadOnly).isFalse()
        viewModel.answer(BundleAnswer.Skipped)
        viewModel.handleIntent(ChatContract.Intent.SubmitBundle)
        coVerify(exactly = 1) { chatRepository.submitAnswers(any(), any(), any(), any()) }
    }

    @Test
    fun `24시간이 안 됐거나 받은 시각이 없는 묶음은 답할 수 있다`() {
        reflectWrites()
        window.value = window(bundle3.copy(receivedAt = now.toEpochMilli() - BUNDLE_EXPIRY_MILLIS + 1))
        assertThat(enteredViewModel().uiState.value.bundleReadOnly).isFalse()

        window.value = window(bundle3)
        assertThat(enteredViewModel().uiState.value.bundlePanelVisible).isTrue()
        coVerify(exactly = 0) { chatRepository.updateMessage(any(), any(), any()) }
    }

    @Test
    fun `패널을 닫고 입력바로 직접 보내면 다시 보기가 사라진다`() {
        window.value = window(bundle3)
        val viewModel = enteredViewModel()
        viewModel.panel(BundlePanel.CLOSED)

        window.value = window(bundle3, MessageUiState.User("그냥 보고서부터 할게"))

        assertThat(viewModel.uiState.value.bundleReopenVisible).isFalse()
        verify(exactly = 0) { analytics.logEvent("question_bundle_sent", any()) }
    }

    @Test
    fun `새 대화에서 같은 id의 묶음이 오면 진행 상태를 새로 시작한다`() {
        window.value = window(bundle3)
        val viewModel = enteredViewModel()
        viewModel.answer(BundleAnswer.Skipped)

        window.value = window(bundle3).copy(conversationId = "c2")

        assertThat(viewModel.progress.key).isEqualTo("c2" to "turn#1")
        assertThat(viewModel.progress.answers).isEmpty()
        verify(exactly = 2) { analytics.logEvent("question_bundle_shown", any()) }
    }

    @Test
    fun `묶음 답 형식이 아닌 사용자 글은 평문으로 읽힌다`() {
        assertThat(parseBundleAnswer("보고서부터 할게")).isNull()
        assertThat(parseBundleAnswer("언제?\n→ 지금\n\n그리고 하나 더")).isNull()
        assertThat(parseBundleAnswer("언제?\n지금")).isNull()
    }

    @Test
    fun `만든 묶음 답은 같은 질문과 답으로 다시 읽힌다`() {
        val pairs = listOf("이사 날짜는 정해졌어요?" to "다음 달 초예요", "논문 마감은 언제예요?" to "건너뜀")

        assertThat(parseBundleAnswer(bundleAnswerText(pairs))).isEqualTo(pairs)
    }

    @Test
    fun `질문과 답에 섞인 줄바꿈은 공백으로 펴서 형식을 지킨다`() {
        val text = bundleAnswerText(listOf("이사 날짜는\n정해졌어요?" to "다음 달\r\n초예요"))

        assertThat(text).isEqualTo("이사 날짜는 정해졌어요?\n→ 다음 달 초예요")
        assertThat(parseBundleAnswer(text)).containsExactly("이사 날짜는 정해졌어요?" to "다음 달 초예요")
    }
}

private fun q(id: Int, text: String, vararg options: String) =
    QuestionUiState(id, text, options.mapIndexed { i, option -> QuestionOptionUiState(i + 1, option) })
