package com.untangle.feature.chat.presentation

import com.untangle.feature.chat.presentation.contract.state.MessageUiState

internal const val GREETING_ID = "greeting"

internal const val GREETING_TEXT =
    "안녕하세요!\n오늘 무엇을 함께 계획해볼까요?"

internal const val ONB_GREETING_ID = "onb_greeting"
internal const val ONB_GREETING_TEXT = "안녕하세요!\n만나서 반가워요!"

/**
 * 온보딩 첫 질문 — 일반 챗의 진입 안내와 **id를 나눈다**: 한 id에 두 카피가 실리면 얼려진 히스토리가
 * 어느 문장이었는지 잃는다.
 */
internal const val ONB_ASK_ID = "onb_ask"
internal const val ONB_ASK_TEXT = "오늘 꼭 끝내고 싶은 일 한 가지는 무엇인가요?"

// TODO(디자인 카피): 온보딩 완주 버블 문구는 임시본 — 확정 카피 도착 시 교체.
internal const val ONB_DONE_ID = "onb_done"
internal const val ONB_DONE_TEXT = "좋아요, 오늘의 준비는 끝났어요! 이제 홈에서 하나씩 시작해볼까요?"

/**
 * 그릴 수 없는 턴의 말풍선 카피. 리소스가 아닌 이유: [MessageUiState.Ai]의 `text`가 되어 히스토리에
 * **직렬화**된다 — 옮기려면 payload가 문구 대신 키를 싣도록 모델을 바꿔야 한다.
 */
internal const val UNKNOWN_TURN_TEXT = "이 답변을 표시하려면 앱을 업데이트해 주세요."

/* 09/09 개정 카피 — 전부 [MessageUiState]에 실려 히스토리에 **직렬화**되므로 리소스가 아니라 상수다. */

/** [쏟아내기] 칩 안내 3종 — 탭할 때 하나를 뽑는다(어느 것이 뽑혔는지는 얼려진 히스토리가 안다). */
internal val DUMP_INTROS: List<String> = listOf(
    "지금 생각나는 일들을 전부 말씀해주세요!\n제가 정리해드릴게요",
    "오늘 해야하는 일들을 아무렇게나 말씀해주세요.\n제가 정리해드릴게요",
    "아무렇게나 적으시면 정리해서 할 일에 추가해드릴게요.",
)

internal const val DUMP_INTRO_ID = "dump_intro"
internal const val SPLIT_INTRO_ID = "split_intro"
internal const val SPLIT_INTRO_TEXT = "시작하기 어려운 일은 무엇인가요?"

internal const val RESTART_NOTICE = "새로운 대화를 시작했어요 · 이전 대화는 저장되지 않아요"

/* 사용자 말풍선으로 남고 그대로 서버로 가는 문구 — 화면이 아니라 여기서 만든다(전송값 = 표시값). */

internal fun dumpSavedText(titles: List<String>): String = "${titles.joinToString(", ")} 저장했어"

internal fun splitRequestText(title: String): String = "$title 쪼개줘"

internal fun regenerateSplitText(title: String): String = "$title 더 쪼개줘"

/** Leading turn: 인사 한 줄뿐 — 진입 칩은 State를 읽어 대화 꼬리에 그린다. */
internal fun greetingHistory(): List<MessageUiState> = listOf(
    MessageUiState.Ai(GREETING_ID, GREETING_TEXT),
)

/** 온보딩 시드: 인사 + 첫 질문. 온보딩엔 진입 칩이 없다. */
internal fun onboardingGreetingHistory(): List<MessageUiState> = listOf(
    MessageUiState.Ai(ONB_GREETING_ID, ONB_GREETING_TEXT),
    MessageUiState.Ai(ONB_ASK_ID, ONB_ASK_TEXT),
)

/**
 * 히스토리 뒤에 붙는 **live 마커** — 저장하지 않는 둘뿐이다. 순수 함수(같은 state → 같은 리스트)라
 * 렌더마다 재계산해도 안전하고, 새 턴을 세우는 reduce 분기가 마커를 따로 지울 필요가 없다.
 */
internal fun activeSegment(state: ChatContract.State): List<MessageUiState> = buildList {
    if (state.thinking) add(MessageUiState.Typing)
    if (state.homeCtaVisible) add(MessageUiState.HomeCta)
}
