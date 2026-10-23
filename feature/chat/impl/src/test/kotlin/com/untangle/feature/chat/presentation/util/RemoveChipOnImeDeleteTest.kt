package com.untangle.feature.chat.presentation.util

import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import com.google.common.truth.Truth.assertThat
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.presentation.component.ChatInputBar
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 소프트 키보드가 키 이벤트 대신 보내는 IME 삭제 명령으로 마지막 칩이 지워지는지를 실제 입력 연결로 잠근다. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RemoveChipOnImeDeleteTest {

    @get:Rule
    val compose = createComposeRule()

    private var chips by mutableStateOf(listOf("보고서 쓰기", "장보기"))
    private lateinit var view: View

    private fun setUpBar() {
        compose.setContent {
            view = LocalView.current
            UntangleTheme {
                ChatInputBar(onSend = {}, placeholder = "", taskChips = chips, onRemoveLastChip = { chips = chips.dropLast(1) }, emptyAction = null)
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
}
