package com.untangle.feature.todo.presentation.contract.state

/**
 * 같은 행동을 그날 세 번 뒤로 보냈을 때 뜨는 재협상 시트. null 이면 닫혀 있다.
 *
 * 시트는 맞바꿈이 끝난 뒤에 뜬다 — 뒤에는 이미 '뒤로 보냄' 라벨이 붙은 카드가 있고, 닫아도 되돌릴
 * 것이 없다.
 */
internal data class RenegotiateSheetUiState(
    /** 뒤로 보내진 행동(탭 직전의 지금). 홈 스트림이 바뀌어 큐에서 사라지면 시트를 닫는다. */
    val actionId: String,
    /**
     * 쪼개기가 여는 할 일. 행동이 하위 작업이면 부모, 부모 자신이면 그 id 다 — chat 쪼개기는 최상위
     * 할 일을 받는다.
     */
    val todoId: String,
)

