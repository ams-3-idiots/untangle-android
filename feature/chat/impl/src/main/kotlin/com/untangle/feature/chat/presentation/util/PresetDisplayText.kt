package com.untangle.feature.chat.presentation.util

import android.icu.text.ListFormatter
import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.contract.constants.DUMP_INTRO_ID
import com.untangle.feature.chat.presentation.contract.constants.DumpIntros
import com.untangle.feature.chat.presentation.contract.constants.Greeting
import com.untangle.feature.chat.presentation.contract.constants.PRESET_SAVED
import com.untangle.feature.chat.presentation.contract.constants.PRESET_SPLIT_MORE
import com.untangle.feature.chat.presentation.contract.constants.PRESET_SPLIT_REQUEST
import com.untangle.feature.chat.presentation.contract.constants.RestartNotice
import com.untangle.feature.chat.presentation.contract.constants.SampleSplitIntro
import com.untangle.feature.chat.presentation.contract.constants.SplitIntro
import com.untangle.feature.chat.presentation.contract.constants.UNKNOWN_TURN_TEXT
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import java.util.Locale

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

// 저장한 제목은 목록으로 남겨 표시 언어의 목록 서식으로 합친다. 옛 행은 ", "로 합친 한 개짜리 목록이다.
// ICU 한국어 서식은 "및"을 넣어 말투가 바뀌므로, [joinsWithComma](values-ko)면 전송 문구처럼 쉼표로 잇는다.
internal fun MessageUiState.User.displayText(locale: Locale, joinsWithComma: Boolean): UiText = when (preset) {
    PRESET_SAVED -> arguments.takeIf { it.isNotEmpty() }?.let {
        val titles = if (joinsWithComma) it.joinToString(", ") else ListFormatter.getInstance(locale).format(it)
        uiText(R.string.chat_preset_saved, titles)
    }
    PRESET_SPLIT_REQUEST -> arguments.singleOrNull()?.let { uiText(R.string.chat_preset_split_request, it) }
    PRESET_SPLIT_MORE -> arguments.singleOrNull()?.let { uiText(R.string.chat_preset_split_more, it) }
    else -> null
} ?: UiText.Raw(text)
