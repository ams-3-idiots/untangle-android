package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.stt.VoiceFailure
import com.untangle.core.stt.SpeechRecognizer
import com.untangle.core.stt.VoiceResult
import com.untangle.feature.chat.api.ChatRequest
import com.untangle.feature.chat.domain.model.SessionHistoryWindow
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.presentation.contract.ChatContract
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.toStored
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatVoiceInputViewModelTest {

    private val analytics: AnalyticsHelper = mockk(relaxed = true)
    private val chatRepository: ChatRepository = mockk(relaxed = true)
    private val recognizer: SpeechRecognizer = mockk(relaxUnitFun = true)
    private var pending = CompletableDeferred<VoiceResult>()
    private var onLevel: (Float) -> Unit = {}
    private var onText: (String) -> Unit = {}
    private var cancelled = false

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { chatRepository.observeConversation(any()) } returns
            flowOf(SessionHistoryWindow(conversationId = "c1", serverSessionId = "s1", turnSeq = 0, messages = emptyList()))
        every { recognizer.isAvailable } returns true
        coEvery { recognizer.listen(any(), any()) } coAnswers {
            onLevel = firstArg()
            onText = secondArg()
            pending = CompletableDeferred()
            try {
                pending.await()
            } catch (e: CancellationException) {
                cancelled = true
                throw e
            }
        }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(savedStateHandle: SavedStateHandle = SavedStateHandle()) = ChatViewModel(
        chatRepository,
        mockk(relaxed = true),
        analytics,
        mockk(relaxed = true),
        savedStateHandle,
        recognizer,
        mockk(),
        mockk(),
    ).also { it.onShown(null) }

    private val widgetStartMic = ChatRequest.StartMic(id = "w1", source = "widget", widgetKind = "voice")

    private fun ChatViewModel.takeVoice(draftEmpty: Boolean = true, granted: Boolean = true) {
        val id = uiState.value.voiceRequestId
        assertThat(id).isNotNull()
        handleIntent(ChatContract.Intent.TakeVoiceRequest(requireNotNull(id), draftEmpty, granted))
    }

    private fun verifyWidgetOpened(times: Int) = verify(exactly = times) {
        analytics.logEvent("widget_opened", mapOf("target" to "chat", "widget_kind" to "voice"))
    }

    private fun listeningViewModel() = viewModel().apply {
        handleIntent(ChatContract.Intent.TapMic(permissionGranted = true))
    }

    private fun verifySent(text: String, times: Int = 1) =
        coVerify(exactly = times) { chatRepository.appendMessage("c1", MessageUiState.User(text).toStored()) }

    @Test
    fun `권한이 없으면 듣지 않고 권한을 요청한다`() = runTest {
        val viewModel = viewModel()

        viewModel.handleIntent(ChatContract.Intent.TapMic(permissionGranted = false))

        assertThat(viewModel.sideEffect.first()).isEqualTo(ChatContract.SideEffect.RequestMicPermission)
        assertThat(viewModel.uiState.value.voiceBar).isNull()
        coVerify(exactly = 0) { recognizer.listen(any(), any()) }
    }

    @Test
    fun `권한을 허용하면 다시 누르지 않아도 녹음 바가 뜨고 거부하면 설정 안내를 낸다`() = runTest {
        val viewModel = viewModel()

        viewModel.handleIntent(ChatContract.Intent.MicPermissionResult(granted = true))
        assertThat(viewModel.uiState.value.voiceBar).isNotNull()
        verify(exactly = 1) { analytics.logEvent("voice_input_started", any()) }

        viewModel.handleIntent(ChatContract.Intent.CancelVoice)
        viewModel.handleIntent(ChatContract.Intent.MicPermissionResult(granted = false))
        assertThat(viewModel.sideEffect.first()).isEqualTo(ChatContract.SideEffect.ShowMicPermissionSnackbar)
    }

    @Test
    fun `보내기를 누르면 듣기를 끝내고 인식한 글을 바로 보낸다`() {
        val viewModel = listeningViewModel()

        viewModel.handleIntent(ChatContract.Intent.SendVoice)
        verify(exactly = 1) { recognizer.stop() }
        pending.complete(VoiceResult.Text("병원 예약하기"))

        assertThat(viewModel.uiState.value.voiceBar).isNull()
        verifySent("병원 예약하기")
        verify(exactly = 1) { analytics.logEvent("voice_input_completed", mapOf("text_length" to 7)) }
    }

    @Test
    fun `인식기가 먼저 끝나면 녹음 바를 두고 보내기를 기다린다`() {
        val viewModel = listeningViewModel()

        pending.complete(VoiceResult.Text("설거지"))
        assertThat(viewModel.uiState.value.voiceBar?.transcript).isEqualTo("설거지")
        verifySent("설거지", times = 0)

        viewModel.handleIntent(ChatContract.Intent.SendVoice)

        verify(exactly = 0) { recognizer.stop() }
        assertThat(viewModel.uiState.value.voiceBar).isNull()
        verifySent("설거지")
    }

    @Test
    fun `듣는 동안 모은 글을 녹음 바에 보이고 보내기는 듣기를 끝낸 최종 글을 보낸다`() {
        val viewModel = listeningViewModel()

        onText("설거지")
        assertThat(viewModel.uiState.value.voiceBar?.transcript).isEqualTo("설거지")

        viewModel.handleIntent(ChatContract.Intent.SendVoice)
        verify(exactly = 1) { recognizer.stop() }
        verifySent("설거지", times = 0)

        pending.complete(VoiceResult.Text("설거지 하기"))
        assertThat(viewModel.uiState.value.voiceBar).isNull()
        verifySent("설거지 하기")
    }

    @Test
    fun `인식한 글이 없거나 실패하면 보내지 않고 이유에 맞는 안내와 이벤트를 낸다`() = runTest {
        val viewModel = listeningViewModel()

        viewModel.handleIntent(ChatContract.Intent.SendVoice)
        pending.complete(VoiceResult.Failed(VoiceFailure.NoSpeech))

        assertThat(viewModel.uiState.value.voiceBar).isNull()
        assertThat(viewModel.sideEffect.first()).isInstanceOf(ChatContract.SideEffect.ShowMessage::class.java)
        verify(exactly = 1) { analytics.logEvent("voice_input_failed", mapOf("reason" to "no_speech")) }
        coVerify(exactly = 0) { chatRepository.appendMessage(any(), any()) }
    }

    @Test
    fun `듣는 중 실패하면 녹음 바를 닫고 안내한다`() = runTest {
        val viewModel = listeningViewModel()

        pending.complete(VoiceResult.Failed(VoiceFailure.Network))

        assertThat(viewModel.uiState.value.voiceBar).isNull()
        assertThat(viewModel.sideEffect.first()).isInstanceOf(ChatContract.SideEffect.ShowMessage::class.java)
        verify(exactly = 1) { analytics.logEvent("voice_input_failed", mapOf("reason" to "network")) }
    }

    @Test
    fun `휴지통은 듣기를 취소하고 보내지 않으며 취소 분류값을 남긴다`() {
        val viewModel = listeningViewModel()

        viewModel.handleIntent(ChatContract.Intent.DiscardVoice)

        assertThat(cancelled).isTrue()
        assertThat(viewModel.uiState.value.voiceBar).isNull()
        verify(exactly = 1) { analytics.logEvent("voice_input_failed", mapOf("reason" to "cancelled")) }
        coVerify(exactly = 0) { chatRepository.appendMessage(any(), any()) }
    }

    @Test
    fun `듣는 중 선택지로 다른 턴을 보내면 듣기를 버린다`() {
        val viewModel = listeningViewModel()

        viewModel.handleIntent(ChatContract.Intent.SendTurn("오늘 할 일"))

        assertThat(cancelled).isTrue()
        assertThat(viewModel.uiState.value.voiceBar).isNull()
        verifySent("오늘 할 일")
        verify(exactly = 0) { analytics.logEvent("voice_input_completed", any()) }
    }

    @Test
    fun `시트 닫힘 같은 취소는 보내지 않고 이벤트를 남기지 않는다`() {
        val viewModel = listeningViewModel()

        viewModel.handleIntent(ChatContract.Intent.CancelVoice)

        assertThat(cancelled).isTrue()
        assertThat(viewModel.uiState.value.voiceBar).isNull()
        verify(exactly = 0) { analytics.logEvent("voice_input_completed", any()) }
        verify(exactly = 0) { analytics.logEvent("voice_input_failed", any()) }
        coVerify(exactly = 0) { chatRepository.appendMessage(any(), any()) }
    }

    @Test
    fun `경과 시간과 소리 크기가 녹음 바에 쌓이고 최대 길이가 지나면 보내기로 다룬다`() = runTest {
        val viewModel = listeningViewModel()

        onLevel(0.5f)
        advanceTimeBy(1_000L + 1)
        val bar = checkNotNull(viewModel.uiState.value.voiceBar)
        assertThat(bar.elapsedSeconds).isEqualTo(1)
        assertThat(bar.levels).contains(0.5f)
        verify(exactly = 0) { recognizer.stop() }

        advanceTimeBy(VOICE_MAX_MILLIS)
        verify(exactly = 1) { recognizer.stop() }
        pending.complete(VoiceResult.Text("빨래"))

        verifySent("빨래")
    }

    @Test
    fun `위젯 듣기 요청은 마이크를 누르지 않아도 듣기를 시작하고 진입과 듣기 시작을 남긴다`() = runTest {
        val viewModel = viewModel()

        viewModel.onShown(widgetStartMic)
        viewModel.takeVoice()

        assertThat(viewModel.uiState.value.voiceBar).isNotNull()
        coVerify(exactly = 1) { recognizer.listen(any(), any()) }
        verify(exactly = 1) { analytics.logEvent("voice_input_started", any()) }
        verifyWidgetOpened(times = 1)
    }

    @Test
    fun `같은 요청 id는 다시 들어와도 듣기를 한 번만 시작하고 진입도 한 번만 남긴다`() = runTest {
        val viewModel = viewModel()

        viewModel.onShown(widgetStartMic)
        viewModel.takeVoice()
        viewModel.handleIntent(ChatContract.Intent.TakeVoiceRequest(widgetStartMic.id, draftEmpty = true, permissionGranted = true))
        viewModel.handleIntent(ChatContract.Intent.CancelVoice)
        viewModel.onShown(widgetStartMic)

        assertThat(viewModel.uiState.value.voiceRequestId).isNull()
        coVerify(exactly = 1) { recognizer.listen(any(), any()) }
        verifyWidgetOpened(times = 1)
    }

    @Test
    fun `처리한 요청은 프로세스가 복원돼도 듣기를 다시 시작하지 않는다`() = runTest {
        val saved = SavedStateHandle()
        viewModel(saved).apply {
            onShown(widgetStartMic)
            takeVoice()
        }

        val restored = viewModel(saved).apply { onShown(widgetStartMic) }

        assertThat(restored.uiState.value.voiceRequestId).isNull()
        coVerify(exactly = 1) { recognizer.listen(any(), any()) }
        verifyWidgetOpened(times = 1)
    }

    @Test
    fun `권한이 없으면 열자마자 권한을 묻고 허용하면 녹음 바가 뜨며 거부 상태면 설정 안내를 낸다`() = runTest {
        val viewModel = viewModel()

        viewModel.onShown(widgetStartMic)
        viewModel.takeVoice(granted = false)
        assertThat(viewModel.sideEffect.first()).isEqualTo(ChatContract.SideEffect.RequestMicPermission)
        viewModel.handleIntent(ChatContract.Intent.MicPermissionResult(granted = true))
        assertThat(viewModel.uiState.value.voiceBar).isNotNull()

        viewModel.handleIntent(ChatContract.Intent.CancelVoice)
        viewModel.onShown(widgetStartMic.copy(id = "w2"))
        viewModel.takeVoice(granted = false)
        viewModel.handleIntent(ChatContract.Intent.MicPermissionResult(granted = false))
        assertThat(viewModel.sideEffect.first()).isEqualTo(ChatContract.SideEffect.RequestMicPermission)
        assertThat(viewModel.sideEffect.first()).isEqualTo(ChatContract.SideEffect.ShowMicPermissionSnackbar)
        assertThat(viewModel.uiState.value.voiceBar).isNull()
    }

    @Test
    fun `이미 듣는 중이면 지금 듣기를 두고 요청을 버린다`() = runTest {
        val viewModel = listeningViewModel()

        viewModel.onShown(widgetStartMic)
        viewModel.takeVoice(granted = false)

        assertThat(cancelled).isFalse()
        coVerify(exactly = 1) { recognizer.listen(any(), any()) }
        assertDroppedWithoutPermission(viewModel)
    }

    @Test
    fun `응답을 만드는 중이면 듣지 않고 응답이 끝나도 그 요청으로 듣지 않는다`() = runTest {
        coEvery { chatRepository.sendMessage(any(), any()) } coAnswers { awaitCancellation() }
        val viewModel = viewModel()
        viewModel.handleIntent(ChatContract.Intent.SendTurn("안녕"))
        assertThat(viewModel.uiState.value.loading).isTrue()

        viewModel.onShown(widgetStartMic)
        viewModel.takeVoice(granted = false)

        assertThat(viewModel.uiState.value.voiceRequestId).isNull()
        assertDroppedWithoutPermission(viewModel)
    }

    @Test
    fun `쓰던 글이 있으면 듣지 않는다`() = runTest {
        val viewModel = viewModel()

        viewModel.onShown(widgetStartMic)
        viewModel.takeVoice(draftEmpty = false, granted = false)

        assertDroppedWithoutPermission(viewModel)
    }

    @Test
    fun `입력바에 할 일 칩이 있으면 듣지 않는다`() = runTest {
        every { chatRepository.observeTaskTitles(any()) } answers { flowOf(firstArg<List<String>>().associateWith { "보고서" }) }
        val viewModel = viewModel()
        viewModel.onShown(ChatRequest.AttachTasks(taskIds = listOf("t1"), id = "a1", source = "todo_select"))

        viewModel.onShown(widgetStartMic)
        viewModel.takeVoice(granted = false)

        assertDroppedWithoutPermission(viewModel)
    }

    @Test
    fun `음성 인식기를 쓸 수 없으면 듣지 않고 안내하지 않는다`() = runTest {
        every { recognizer.isAvailable } returns false
        val viewModel = viewModel()

        viewModel.onShown(widgetStartMic)
        viewModel.takeVoice(granted = false)

        assertDroppedWithoutPermission(viewModel)
    }

    @Test
    fun `받기 전에 탭을 떠나면 요청을 버려 돌아와도 듣지 않는다`() = runTest {
        val viewModel = viewModel()
        viewModel.onShown(widgetStartMic)
        viewModel.onHidden()
        viewModel.onShown(null)
        assertThat(viewModel.uiState.value.voiceRequestId).isNull()

        val titles = MutableSharedFlow<Map<String, String>>()
        every { chatRepository.observeTaskTitles(any()) } returns titles
        viewModel.onShown(ChatRequest.AttachTasks(taskIds = listOf("t1"), id = "a1", source = "todo_select"))
        viewModel.onShown(widgetStartMic.copy(id = "w2"))
        viewModel.onHidden()
        viewModel.onShown(null)
        titles.emit(mapOf("t1" to "보고서"))

        assertThat(viewModel.uiState.value.voiceRequestId).isNull()
        coVerify(exactly = 0) { recognizer.listen(any(), any()) }
    }

    @Test
    fun `받기 전에 요청이 연달아 와도 탭을 떠나면 모두 버려 돌아와도 듣지 않는다`() = runTest {
        val titles = MutableSharedFlow<Map<String, String>>()
        every { chatRepository.observeTaskTitles(any()) } returns titles
        val viewModel = viewModel()
        viewModel.onShown(ChatRequest.AttachTasks(taskIds = listOf("t1"), id = "a1", source = "todo_select"))

        viewModel.onShown(widgetStartMic)
        viewModel.onShown(widgetStartMic.copy(id = "w2"))
        viewModel.onHidden()
        viewModel.onShown(null)
        titles.emit(mapOf("t1" to "보고서"))

        assertThat(viewModel.uiState.value.voiceRequestId).isNull()
        coVerify(exactly = 0) { recognizer.listen(any(), any()) }
    }

    @Test
    fun `출처를 모르는 링크는 듣기를 시작하되 위젯 진입을 남기지 않는다`() = runTest {
        val viewModel = viewModel()

        viewModel.onShown(ChatRequest.StartMic(id = "l1", source = "link", widgetKind = null))
        viewModel.takeVoice()

        assertThat(viewModel.uiState.value.voiceBar).isNotNull()
        verify(exactly = 0) { analytics.logEvent("widget_opened", any()) }
    }

    private fun TestScope.assertDroppedWithoutPermission(viewModel: ChatViewModel) {
        assertThat(viewModel.uiState.value.voiceRequestId).isNull()
        val effects = mutableListOf<ChatContract.SideEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.sideEffect.collect(effects::add) }
        assertThat(effects).doesNotContain(ChatContract.SideEffect.RequestMicPermission)
        verifyWidgetOpened(times = 1)
    }
}
