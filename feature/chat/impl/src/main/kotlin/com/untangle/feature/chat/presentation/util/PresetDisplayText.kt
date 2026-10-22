package com.untangle.feature.chat.presentation.util

import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.contract.constants.DUMP_INTRO_ID
import com.untangle.feature.chat.presentation.contract.constants.DumpIntros
import com.untangle.feature.chat.presentation.contract.constants.Greeting
import com.untangle.feature.chat.presentation.contract.constants.RestartNotice
import com.untangle.feature.chat.presentation.contract.constants.SampleSplitIntro
import com.untangle.feature.chat.presentation.contract.constants.SplitIntro
import com.untangle.feature.chat.presentation.contract.constants.UNKNOWN_TURN_TEXT
import com.untangle.feature.chat.presentation.contract.state.MessageUiState

// 저장·전송 본문은 보존하고, 알려진 로컬 발화만 표시할 때 해석한다.
internal fun MessageUiState.Ai.displayText(): UiText = when {
    id == Greeting.id && text == Greeting.text -> uiText(R.string.chat_preset_greeting)
    id == SplitIntro.id && text == SplitIntro.text -> uiText(R.string.chat_preset_split_intro)
    id == SampleSplitIntro.id && text == SampleSplitIntro.text -> uiText(R.string.chat_preset_sample_split_intro)
    id == DUMP_INTRO_ID && text == DumpIntros[0].text -> uiText(R.string.chat_preset_dump_intro_1)
    id == DUMP_INTRO_ID && text == DumpIntros[1].text -> uiText(R.string.chat_preset_dump_intro_2)
    id == DUMP_INTRO_ID && text == DumpIntros[2].text -> uiText(R.string.chat_preset_dump_intro_3)
    id.startsWith("turn#") && text == UNKNOWN_TURN_TEXT -> uiText(R.string.chat_preset_unknown_turn)
    else -> UiText.Raw(text)
}

internal fun MessageUiState.System.displayText(): UiText =
    if (text == RestartNotice.text) uiText(R.string.chat_preset_restart_notice) else UiText.Raw(text)

internal fun MessageUiState.User.displayText(): UiText {
    val argument = arguments.singleOrNull() ?: return UiText.Raw(text)
    return when (preset) {
        "saved" -> uiText(R.string.chat_preset_saved, argument)
        "split_request" -> uiText(R.string.chat_preset_split_request, argument)
        "split_more" -> uiText(R.string.chat_preset_split_more, argument)
        else -> UiText.Raw(text)
    }
}
