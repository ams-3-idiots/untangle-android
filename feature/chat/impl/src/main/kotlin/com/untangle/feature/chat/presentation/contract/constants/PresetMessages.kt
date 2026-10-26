package com.untangle.feature.chat.presentation.contract.constants

import com.untangle.feature.chat.ChatChip
import com.untangle.feature.chat.presentation.contract.state.MessageUiState

// 전부 히스토리에 직렬화되므로 리소스가 아니라 코드 상수다. 전사 판정은 값이 아니라 id로 비교한다 —
// 문구를 바꾸면 옛 행이 새 값과 달라진다. 그래서 다른 모드의 고정 발화끼리는 id가 겹치면 안 된다: 입력창 안내가
// 이 id로 갈린다. 같은 모드의 문구만 id를 공유한다.

// 인사와 되돌리기 안내 줄은 더 저장하지 않는다 — 인사는 빈 대화에 화면이 그린다. 옛 대화에 남은 두 행은 읽되 그리지 않는다.
private const val RETIRED_GREETING_ID = "greeting"

internal fun MessageUiState.isRetired(): Boolean =
    this is MessageUiState.System || (this is MessageUiState.Ai && id == RETIRED_GREETING_ID)

internal val SplitIntro = MessageUiState.Ai("split_intro", "시작하기 어려운 일은 무엇인가요?")

internal val SampleSplitIntro =
    MessageUiState.Ai(SplitIntro.id, "오늘 해야 하는 일 한 가지만 말씀해 주세요. 제가 쪼개드릴게요!")

// 옛 대화에 남은 쏟아내기 안내 행 — 입력창 안내가 이 id로 갈린다.
internal const val DUMP_INTRO_ID = "dump_intro"

/** 그릴 수 없는 턴의 말풍선 카피 — id는 턴 스코프라 문구만 둔다. */
internal const val UNKNOWN_TURN_TEXT = "이 답변을 표시하려면 앱을 업데이트해 주세요."

// 사용자 말풍선으로 남고 그대로 서버로 가는 문구 — 화면이 아니라 여기서 만든다(전송값 = 표시값).
// 표시 언어로 바꿀 때 쓰는 키도 히스토리에 저장되므로, 값을 바꾸면 옛 행이 원문으로 돌아간다.

internal const val PRESET_SAVED = "saved"
internal const val PRESET_SPLIT_REQUEST = "split_request"
internal const val PRESET_SPLIT_MORE = "split_more"
internal const val PRESET_CHIP_QUESTION = "chip_question"

internal fun dumpSavedText(titles: List<String>): String = "${titles.joinToString(", ")} 저장했어"

internal fun splitRequestText(title: String): String = "$title 쪼개줘"

internal fun splitMoreText(title: String): String = "$title 더 쪼개줘"

internal fun chipQuestionText(chip: ChatChip): String = when (chip) {
    ChatChip.Dump -> "머릿속 할 일 정리하기가 무엇을 하는 건가요?"
    ChatChip.Backlog -> "밀린 할 일 정리하기가 무엇을 하는 건가요?"
    ChatChip.Split -> "할 일 쪼개주기가 무엇을 하는 건가요?"
}
internal const val BUNDLE_SKIPPED = "건너뜀"

private const val BUNDLE_ANSWER_PREFIX = "→ "

/**
 * 묶음 답 말풍선 형식 — 질문마다 질문 줄과 `→ 답` 줄, 질문 사이는 빈 줄 하나. 서버에는 id로 제출하고(v3)
 * 이 글은 기록에 남아 그릴 때만 읽힌다. iOS도 같은 형식을 쓴다.
 * 질문·답에 섞인 줄바꿈은 공백으로 펴서 블록이 늘 두 줄이 되게 한다.
 */
internal fun bundleAnswerText(answers: List<Pair<String, String>>): String =
    answers.joinToString("\n\n") { (question, answer) -> "${question.oneLine()}\n$BUNDLE_ANSWER_PREFIX${answer.oneLine()}" }

private fun String.oneLine(): String = lines().joinToString(" ") { it.trim() }.trim()

/** [bundleAnswerText]의 역 — 모든 블록이 형식에 맞을 때만 (질문, 답) 목록, 아니면 평문 발화라 null. */
internal fun parseBundleAnswer(text: String): List<Pair<String, String>>? =
    text.split("\n\n").map { block ->
        val lines = block.split("\n")
        if (lines.size != 2 || !lines[1].startsWith(BUNDLE_ANSWER_PREFIX)) return null
        lines[0] to lines[1].removePrefix(BUNDLE_ANSWER_PREFIX)
    }
