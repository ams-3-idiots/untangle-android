package com.untangle.feature.chat.presentation.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performTextInput
import com.google.common.truth.Truth.assertThat
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.presentation.contract.BundlePanel
import com.untangle.feature.chat.presentation.contract.BundleProgressUiState
import com.untangle.feature.chat.presentation.contract.ChatContract
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.QuestionOptionUiState
import com.untangle.feature.chat.presentation.contract.state.QuestionUiState
import com.untangle.feature.chat.presentation.contract.state.SessionHistoryUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 쓰던 글은 이 스트립만 든다 — 묶음 패널을 지나도 남는지, 듣기 요청에 그 유무를 싣는지 잠근다. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatInputStripDraftTest {

    @get:Rule
    val compose = createComposeRule()

    private val bundleAi = MessageUiState.Ai(id = "ai-1", text = "몇 가지 물어볼게요", questions = listOf(QuestionUiState(1, "언제 시작해요?", listOf(QuestionOptionUiState(1, "오늘")))))
    private val key = "c" to "ai-1"
    private var state by mutableStateOf(ChatContract.State())

    @Test
    fun `패널이 떴다가 닫혀 입력바로 돌아와도 쓰던 글이 남는다`() {
        compose.setContent {
            UntangleTheme { ChatInputStrip(state = state, onIntent = {}, onMicClick = {}, onVoiceRequest = { _, _ -> }) }
        }
        compose.onNode(hasSetTextAction()).performTextInput("쓰던 글")

        state = ChatContract.State(
            sessionHistory = SessionHistoryUiState(history = listOf(bundleAi)),
            bundleProgress = BundleProgressUiState(key = key, panel = BundlePanel.OPEN),
        )
        compose.waitForIdle()
        state = state.copy(bundleProgress = BundleProgressUiState(key = key, panel = BundlePanel.CLOSED))
        compose.waitForIdle()

        compose.onNode(hasSetTextAction()).assertTextContains("쓰던 글")
    }

    @Test
    fun `듣기 요청마다 그때 쓰던 글이 있는지를 한 번 돌려준다`() {
        val taken = mutableListOf<Pair<String, Boolean>>()
        compose.setContent {
            UntangleTheme {
                ChatInputStrip(state = state, onIntent = {}, onMicClick = {}, onVoiceRequest = { id, empty -> taken += id to empty })
            }
        }
        state = ChatContract.State(voiceRequestId = "r1")
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performTextInput("쓰던 글")
        state = state.copy(voiceRequestId = "r2")
        compose.waitForIdle()

        assertThat(taken).containsExactly("r1" to true, "r2" to false).inOrder()
    }
}
