package com.untangle.feature.chat.presentation.util

import android.icu.text.ListFormatter
import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.feature.chat.ChatChip
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.contract.constants.BUNDLE_SKIPPED
import com.untangle.feature.chat.presentation.contract.constants.DUMP_INTRO_ID
import com.untangle.feature.chat.presentation.contract.constants.PRESET_CHIP_QUESTION
import com.untangle.feature.chat.presentation.contract.constants.PRESET_SAVED
import com.untangle.feature.chat.presentation.contract.constants.PRESET_SPLIT_MORE
import com.untangle.feature.chat.presentation.contract.constants.PRESET_SPLIT_REQUEST
import com.untangle.feature.chat.presentation.contract.constants.UNKNOWN_TURN_TEXT
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import java.util.Locale

// 옛 대화에 남은 쪼개기 안내 2종의 id와 저장 문구 — 더 만들지 않지만 남은 행은 그린다.
private const val SPLIT_INTRO_ID = "split_intro"
private const val SPLIT_INTRO_TEXT = "시작하기 어려운 일은 무엇인가요?"
private const val SAMPLE_SPLIT_INTRO_TEXT = "오늘 해야 하는 일 한 가지만 말씀해 주세요. 제가 쪼개드릴게요!"

// 옛 대화에 남은 쏟아내기 안내 3종의 저장 문구 — 더 만들지 않지만 남은 행은 그린다.
private val DUMP_INTRO_TEXTS = listOf(
    "지금 생각나는 일들을 전부 말씀해주세요!\n제가 정리해드릴게요",
    "오늘 해야하는 일들을 아무렇게나 말씀해주세요.\n제가 정리해드릴게요",
    "아무렇게나 적으시면 정리해서 할 일에 추가해드릴게요.",
)

// 저장·전송 본문은 보존하고, 알려진 로컬 발화만 표시할 때 해석한다.
internal fun MessageUiState.Ai.displayText(): UiText = when {
    id == SPLIT_INTRO_ID && text == SPLIT_INTRO_TEXT -> uiText(R.string.chat_preset_split_intro)
    id == SPLIT_INTRO_ID && text == SAMPLE_SPLIT_INTRO_TEXT -> uiText(R.string.chat_preset_sample_split_intro)
    id == DUMP_INTRO_ID && text == DUMP_INTRO_TEXTS[0] -> uiText(R.string.chat_preset_dump_intro_1)
    id == DUMP_INTRO_ID && text == DUMP_INTRO_TEXTS[1] -> uiText(R.string.chat_preset_dump_intro_2)
    id == DUMP_INTRO_ID && text == DUMP_INTRO_TEXTS[2] -> uiText(R.string.chat_preset_dump_intro_3)
    id.startsWith("turn#") && text == UNKNOWN_TURN_TEXT -> uiText(R.string.chat_preset_unknown_turn)
    else -> UiText.Raw(text)
}

// 저장한 제목은 목록으로 남겨 표시 언어의 목록 서식으로 합친다. 옛 행은 ", "로 합친 한 개짜리 목록이다.
// ICU 한국어 서식은 "및"을 넣어 말투가 바뀌므로, [joinsWithComma](values-ko)면 전송 문구처럼 쉼표로 잇는다.
internal fun MessageUiState.User.displayText(locale: Locale, joinsWithComma: Boolean): UiText = when (preset) {
    PRESET_SAVED -> arguments.takeIf { it.isNotEmpty() }?.let {
        val titles = if (joinsWithComma) it.joinToString(", ") else ListFormatter.getInstance(locale).format(it)
        uiText(R.string.chat_preset_saved, titles)
    }
    PRESET_SPLIT_REQUEST -> arguments.singleOrNull()?.let { uiText(R.string.chat_preset_split_request, it) }
    PRESET_SPLIT_MORE -> arguments.singleOrNull()?.let { uiText(R.string.chat_preset_split_more, it) }
    PRESET_CHIP_QUESTION -> when (ChatChip.entries.find { it.wire == arguments.singleOrNull() }) {
        ChatChip.Dump -> uiText(R.string.chat_preset_chip_question_dump)
        ChatChip.Backlog -> uiText(R.string.chat_preset_chip_question_backlog)
        ChatChip.Split -> uiText(R.string.chat_preset_chip_question_split)
        null -> null
    }
    else -> null
} ?: UiText.Raw(text)

// 묶음 답은 표시 전용 기록이라 건너뛴 답만 표시 언어로 바꾼다.
internal fun bundleAnswerDisplay(answer: String): UiText =
    if (answer == BUNDLE_SKIPPED) uiText(R.string.chat_bundle_skipped) else UiText.Raw(answer)
