package com.untangle.feature.chat.presentation.util

import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

/**
 * 소프트 키보드의 지우기는 키 이벤트가 아니라 `InputConnection`의 삭제 명령으로 오기도 한다. 커서 앞에 글이
 * 없으면 그 명령은 필드 값을 바꾸지 못해 `onValueChange`로도 보이지 않으므로, 연결에서 가로채 [onDeleteAtStart]에
 * 넘긴다. 칩을 지웠으면 true를 돌려받아 명령을 필드에 넘기지 않는다.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun RemoveChipOnImeDelete(onDeleteAtStart: () -> Boolean, content: @Composable () -> Unit) {
    val currentOnDelete by rememberUpdatedState(onDeleteAtStart)
    InterceptPlatformTextInput(
        interceptor = { request, nextHandler ->
            nextHandler.startInputMethod(
                PlatformTextInputMethodRequest { outAttributes ->
                    object : InputConnectionWrapper(request.createInputConnection(outAttributes), false) {
                        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean =
                            removesChip(beforeLength) || super.deleteSurroundingText(beforeLength, afterLength)

                        override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean =
                            removesChip(beforeLength) || super.deleteSurroundingTextInCodePoints(beforeLength, afterLength)

                        private fun InputConnection.removesChip(beforeLength: Int): Boolean {
                            val atStart = getTextBeforeCursor(1, 0).isNullOrEmpty() && getSelectedText(0).isNullOrEmpty()
                            return beforeLength > 0 && atStart && currentOnDelete()
                        }
                    }
                },
            )
        },
        content = content,
    )
}
