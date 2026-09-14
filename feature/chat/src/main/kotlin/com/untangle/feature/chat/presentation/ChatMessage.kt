package com.untangle.feature.chat.presentation

import com.untangle.feature.chat.presentation.contract.state.MessageUiState

/**
 * 히스토리 뒤에 붙는 **live 마커** — 저장하지 않는 둘뿐이다. 순수 함수(같은 state → 같은 리스트)라
 * 렌더마다 재계산해도 안전하고, 새 턴을 세우는 reduce 분기가 마커를 따로 지울 필요가 없다.
 */
internal fun activeSegment(state: ChatContract.State): List<MessageUiState> = buildList {
    if (state.thinking) add(MessageUiState.Typing)
    if (state.homeCtaVisible) add(MessageUiState.HomeCta)
}
