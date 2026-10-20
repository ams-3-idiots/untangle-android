package com.untangle.feature.chat.presentation

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.speech.VoiceFailure
import com.untangle.core.speech.VoiceRecognizer
import com.untangle.core.speech.VoiceResult
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.presentation.contract.ChatContract
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
    private val recognizer = FakeVoiceRecognizer()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = ChatViewModel(
        chatRepository,
        mockk(relaxed = true),
        analytics,
        mockk(relaxed = true),
        SavedStateHandle(),
        recognizer,
    )

    private fun ChatViewModel.startListening(draft: String = "") {
        handleIntent(ChatContract.Intent.ChangeDraft(draft))
        handleIntent(ChatContract.Intent.TapMic(permissionGranted = true))
    }

    @Test
    fun `권한이 없으면 듣지 않고 권한을 요청한다`() = runTest {
        val viewModel = viewModel()

        viewModel.handleIntent(ChatContract.Intent.TapMic(permissionGranted = false))

        assertThat(viewModel.sideEffect.first()).isEqualTo(ChatContract.SideEffect.RequestMicPermission)
        assertThat(viewModel.uiState.value.listening).isFalse()
        assertThat(recognizer.listens).isEqualTo(0)
    }

    @Test
    fun `권한을 허용하면 다시 누르지 않아도 듣기 시작하고 거부하면 설정 안내를 낸다`() = runTest {
        val viewModel = viewModel()

        viewModel.handleIntent(ChatContract.Intent.MicPermissionResult(granted = true))
        assertThat(viewModel.uiState.value.listening).isTrue()
        verify(exactly = 1) { analytics.logEvent("voice_input_started", any()) }

        viewModel.handleIntent(ChatContract.Intent.CancelVoice)
        viewModel.handleIntent(ChatContract.Intent.MicPermissionResult(granted = false))
        assertThat(viewModel.sideEffect.first()).isEqualTo(ChatContract.SideEffect.MicPermissionDenied)
    }

    @Test
    fun `듣는 중 다시 누르면 멈추고 최종 결과를 입력창에 넣지만 전송하지 않는다`() {
        val viewModel = viewModel().apply { startListening() }

        viewModel.handleIntent(ChatContract.Intent.TapMic(permissionGranted = true))
        assertThat(recognizer.stops).isEqualTo(1)
        recognizer.finish(VoiceResult.Text("병원 예약하기"))

        assertThat(viewModel.uiState.value.draft).isEqualTo("병원 예약하기")
        assertThat(viewModel.uiState.value.listening).isFalse()
        verify(exactly = 1) { analytics.logEvent("voice_input_completed", mapOf("text_length" to 7)) }
        coVerify(exactly = 0) { chatRepository.appendMessage(any(), any()) }
    }

    @Test
    fun `입력창에 글이 있으면 공백 하나 뒤에 이어 붙인다`() {
        val viewModel = viewModel().apply { startListening(draft = "빨래 ") }

        recognizer.finish(VoiceResult.Text("설거지"))

        assertThat(viewModel.uiState.value.draft).isEqualTo("빨래 설거지")
    }

    @Test
    fun `실패하면 입력창을 그대로 두고 이유에 맞는 안내와 이벤트를 낸다`() = runTest {
        val viewModel = viewModel().apply { startListening(draft = "빨래") }

        recognizer.finish(VoiceResult.Failed(VoiceFailure.Network))

        assertThat(viewModel.uiState.value.draft).isEqualTo("빨래")
        assertThat(viewModel.uiState.value.listening).isFalse()
        assertThat(viewModel.sideEffect.first()).isInstanceOf(ChatContract.SideEffect.ShowMessage::class.java)
        verify(exactly = 1) { analytics.logEvent("voice_input_failed", mapOf("reason" to "network")) }
    }

    @Test
    fun `취소는 입력창을 바꾸지 않고 완료나 실패 이벤트를 남기지 않는다`() {
        val viewModel = viewModel().apply { startListening(draft = "빨래") }

        viewModel.handleIntent(ChatContract.Intent.CancelVoice)

        assertThat(recognizer.cancelled).isTrue()
        assertThat(viewModel.uiState.value.listening).isFalse()
        assertThat(viewModel.uiState.value.draft).isEqualTo("빨래")
        verify(exactly = 0) { analytics.logEvent("voice_input_completed", any()) }
        verify(exactly = 0) { analytics.logEvent("voice_input_failed", any()) }
    }
}

private class FakeVoiceRecognizer : VoiceRecognizer {
    override val isAvailable = true
    var listens = 0
    var stops = 0
    var cancelled = false
    private var pending: CompletableDeferred<VoiceResult>? = null

    override suspend fun listen(): VoiceResult {
        listens += 1
        return try {
            CompletableDeferred<VoiceResult>().also { pending = it }.await()
        } catch (e: CancellationException) {
            cancelled = true
            throw e
        }
    }

    override fun stop() {
        stops += 1
    }

    fun finish(result: VoiceResult) {
        checkNotNull(pending).complete(result)
    }
}
