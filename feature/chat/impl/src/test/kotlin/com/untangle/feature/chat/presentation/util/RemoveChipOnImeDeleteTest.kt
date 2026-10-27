package com.untangle.feature.chat.presentation.util

import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.google.common.truth.Truth.assertThat
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.presentation.component.ChatInputBar
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 지우기가 커서 바로 앞 칩을 지우는지를 실제 입력 연결(IME 삭제 명령)과 키 이벤트로 잠근다. 커서는 칩을 눌러 칩 사이에 둔다. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RemoveChipOnImeDeleteTest {

    @get:Rule
    val compose = createComposeRule()

    private var chips by mutableStateOf(listOf("보고서 쓰기", "장보기"))
    private var field by mutableStateOf(TextFieldValue())
    private lateinit var view: View

    private fun setUpBar() {
        compose.setContent {
            view = LocalView.current
            UntangleTheme {
                ChatInputBar(field = field, onFieldChange = { field = it }, onSend = {}, placeholder = "", taskChips = chips, onRemoveChip = { i -> chips = chips.filterIndexed { j, _ -> j != i } }, emptyAction = null)
            }
        }
        compose.onNode(hasSetTextAction()).performClick()
        compose.waitForIdle()
    }

    private fun inputConnection(): InputConnection =
        checkNotNull(view.onCreateInputConnection(EditorInfo())) { "입력 연결이 열리지 않았다" }

    @Test
    fun `빈 글에서 IME 삭제 명령은 마지막 칩 하나만 지운다`() {
        setUpBar()

        assertThat(inputConnection().deleteSurroundingText(1, 0)).isTrue()
        compose.waitForIdle()

        assertThat(chips).containsExactly("보고서 쓰기")
    }

    @Test
    fun `커서가 글 맨 앞이면 코드 포인트 삭제 명령도 마지막 칩을 지우고 글은 그대로다`() {
        setUpBar()
        compose.onNode(hasSetTextAction()).performTextInput("뭐부터")
        compose.onNode(hasSetTextAction()).performTextInputSelection(TextRange.Zero)
        compose.waitForIdle()

        inputConnection().deleteSurroundingTextInCodePoints(1, 0)
        compose.waitForIdle()

        assertThat(chips).containsExactly("보고서 쓰기")
        assertThat(inputConnection().getTextBeforeCursor(10, 0).toString() + inputConnection().getTextAfterCursor(10, 0)).isEqualTo("뭐부터")
    }

    @Test
    fun `커서 앞에 글이 있으면 IME 삭제 명령은 글을 지우고 칩은 남긴다`() {
        setUpBar()
        compose.onNode(hasSetTextAction()).performTextInput("뭐부터")
        compose.waitForIdle()

        inputConnection().deleteSurroundingText(1, 0)
        compose.waitForIdle()

        assertThat(chips).containsExactly("보고서 쓰기", "장보기").inOrder()
    }

    @Test
    fun `칩을 누르면 그 칩 뒤에 커서가 놓여 지우기가 그 칩부터 앞쪽으로 지운다`() {
        chips = listOf("보고서 쓰기", "장보기", "운동")
        setUpBar()
        compose.onNodeWithText("장보기").performClick()
        compose.waitForIdle()

        inputConnection().deleteSurroundingText(1, 0)
        compose.waitForIdle()
        assertThat(chips).containsExactly("보고서 쓰기", "운동").inOrder()

        inputConnection().deleteSurroundingText(1, 0)
        compose.waitForIdle()
        assertThat(chips).containsExactly("운동")

        assertThat(inputConnection().deleteSurroundingText(1, 0)).isTrue()
        compose.waitForIdle()
        assertThat(chips).containsExactly("운동")
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `칩 사이 커서에서 지우기 키도 커서 앞 칩을 지우고 글은 그대로다`() {
        setUpBar()
        compose.onNode(hasSetTextAction()).performTextInput("뭐부터")
        compose.onNodeWithText("보고서 쓰기").performClick()
        compose.waitForIdle()

        compose.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Backspace) }
        compose.waitForIdle()

        assertThat(chips).containsExactly("장보기")
        assertThat(inputConnection().getTextAfterCursor(10, 0).toString()).isEqualTo("뭐부터")
    }
}
