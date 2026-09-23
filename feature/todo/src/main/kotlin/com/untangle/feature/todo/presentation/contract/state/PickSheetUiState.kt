package com.untangle.feature.todo.presentation.contract.state

/**
 * 다음 작업 고르기 시트. null 이면 시트가 닫혀 있다.
 *
 * 세트는 한 번에 하나만 펼치고 단독은 하나만 고를 수 있어, 둘 다 nullable id 하나로 든다. 둘 중
 * 하나만 값이 있다 — 다른 행을 누르면 앞의 것이 풀린다.
 */
internal data class PickSheetUiState(
    val expandedSetId: String? = null,
    val selectedSingleId: String? = null,
)
