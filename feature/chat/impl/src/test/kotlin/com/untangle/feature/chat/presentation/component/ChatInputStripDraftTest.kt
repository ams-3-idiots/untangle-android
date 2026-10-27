package com.untangle.feature.chat.presentation.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performTextInput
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

/** 묶음 패널이 입력바를 컴포지션에서 빼도, 패널을 닫고 돌아오면 쓰던 글이 남는지 잠근다. */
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
            UntangleTheme { ChatInputStrip(state = state, onIntent = {}, onMicClick = {}) }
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
}
