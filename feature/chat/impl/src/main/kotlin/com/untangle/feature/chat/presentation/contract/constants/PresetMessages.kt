package com.untangle.feature.chat.presentation.contract.constants

import com.untangle.feature.chat.presentation.contract.state.MessageUiState

// 전부 히스토리에 직렬화되므로 리소스가 아니라 코드 상수다. 전사 판정은 값이 아니라 id로 비교한다 —
// 문구를 바꾸면 옛 행이 새 값과 달라진다. 그래서 다른 모드의 고정 발화끼리는 id가 겹치면 안 된다: 진입 칩·입력창 안내가
// 이 id로 갈린다. 같은 모드의 문구만 id를 공유한다.

internal val Greeting = MessageUiState.Ai("greeting", "안녕하세요!\n오늘 무엇을 함께 계획해볼까요?")

internal val SplitIntro = MessageUiState.Ai("split_intro", "시작하기 어려운 일은 무엇인가요?")

internal val SampleSplitIntro =
    MessageUiState.Ai(SplitIntro.id, "오늘 해야 하는 일 한 가지만 말씀해 주세요. 제가 쪼개드릴게요!")

internal const val DUMP_INTRO_ID = "dump_intro"

/** [쏟아내기] 칩 안내 3종 — 탭할 때 하나를 뽑는다(어느 것이 뽑혔는지는 얼려진 히스토리가 안다). */
internal val DumpIntros: List<MessageUiState.Ai> = listOf(
    "지금 생각나는 일들을 전부 말씀해주세요!\n제가 정리해드릴게요",
    "오늘 해야하는 일들을 아무렇게나 말씀해주세요.\n제가 정리해드릴게요",
    "아무렇게나 적으시면 정리해서 할 일에 추가해드릴게요.",
).map { MessageUiState.Ai(DUMP_INTRO_ID, it) }

internal val RestartNotice = MessageUiState.System("새로운 대화를 시작했어요 · 이전 대화는 저장되지 않아요")

/** 그릴 수 없는 턴의 말풍선 카피 — id는 턴 스코프라 문구만 둔다. */
internal const val UNKNOWN_TURN_TEXT = "이 답변을 표시하려면 앱을 업데이트해 주세요."

/** Leading turn: 인사 한 줄뿐 — 진입 칩은 State를 읽어 대화 꼬리에 그린다. */
internal val GreetingHistory: List<MessageUiState> = listOf(Greeting)

// 사용자 말풍선으로 남고 그대로 서버로 가는 문구 — 화면이 아니라 여기서 만든다(전송값 = 표시값).

internal fun dumpSavedText(titles: List<String>): String = "${titles.joinToString(", ")} 저장했어"

internal fun splitRequestText(title: String): String = "$title 쪼개줘"

internal fun splitMoreText(title: String): String = "$title 더 쪼개줘"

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
