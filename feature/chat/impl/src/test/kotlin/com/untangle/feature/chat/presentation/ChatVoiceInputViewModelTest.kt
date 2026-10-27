package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.stt.VoiceFailure
import com.untangle.core.stt.SpeechRecognizer
import com.untangle.core.stt.VoiceResult
import com.untangle.feature.chat.domain.model.SessionHistoryWindow
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.domain.usecase.SendChatUseCase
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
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

    private fun viewModel() = ChatViewModel(
        chatRepository,
        SendChatUseCase(chatRepository),
        mockk(relaxed = true),
        analytics,
        mockk(relaxed = true),
        SavedStateHandle(),
        recognizer,
    ).also { it.onShown(null) }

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
}
