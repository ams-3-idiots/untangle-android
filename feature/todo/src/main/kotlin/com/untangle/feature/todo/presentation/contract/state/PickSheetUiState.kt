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
) {
    /** 펼치거나 고른 행의 부모 id. '다음으로'는 이 행 아래에만 있다. */
    val selectedParentId: String? get() = expandedSetId ?: selectedSingleId

    /**
     * 펼쳤거나 고른 행이 후보에서 사라지거나 모양이 바뀌면 그 선택을 푼다 — 없는 행을 고르지 않고,
     * 하위를 다 끝내 단독이 된 부모를 세트로 펼쳐 두지 않는다.
     */
    fun retainIn(candidates: List<PickCandidateUiState>): PickSheetUiState {
        return copy(
            expandedSetId = expandedSetId?.takeIf { id ->
                candidates.any { it is PickCandidateUiState.Set && it.parentId == id }
            },
            selectedSingleId = selectedSingleId?.takeIf { id ->
                candidates.any { it is PickCandidateUiState.Single && it.parentId == id }
            },
        )
    }
}

/**
 * 시트의 후보 행 하나. 순서는 행동 큐와 같고, 고를 것이 없는 부모는 후보에 오르지 않는다 — 올리면
 * 눌러도 아무 일도 없는 행이 생긴다.
 */
internal sealed interface PickCandidateUiState {
    val parentId: String
    val title: String

    /** '다음으로'가 다음 자리에 쓸 행동 id. */
    val actionId: String

    /**
     * 미완료 하위 작업이 남은 부모. 펼치면 [pending] 이 보이고 그 첫 행이 고정된 행동이다 — 하위 행은
     * 표시만 하고 탭 대상이 아니다.
     */
    data class Set(
        override val parentId: String,
        override val title: String,
        val completedCount: Int,
        val totalCount: Int,
        /** 지금 행동을 뺀 미완료 하위 작업, `sort_order` 순. 비어 있지 않다. */
        val pending: List<PickRowUiState>,
    ) : PickCandidateUiState {
        override val actionId: String get() = pending.first().id
    }

    /**
     * 미완료 하위 작업이 없는 부모 — 부모 자신이 행동이다. [subtaskCount] 가 0 이면 '하위 작업 없음'을
     * 적고, 전부 완료한 하위가 있으면 그 수를 적는다.
     */
    data class Single(
        override val parentId: String,
        override val title: String,
        val subtaskCount: Int,
    ) : PickCandidateUiState {
        override val actionId: String get() = parentId
    }
}

internal data class PickRowUiState(val id: String, val title: String)

/**
 * 후보는 이 방출의 활성 부모 전부다. 완료·보관 부모는 [TodoHomeUiState.Success.active] 에 없어
 * 여기서도 없다. 세트인지 단독인지는 `isDone` 만 보고, 커밋 대기 중인 하위 행은 그 뒤에 뺀다 —
 * 여기서 먼저 빼면 마지막 미완료 하위가 커밋 대기인 부모가 커밋이 끝나기 전에 단독으로 오른다.
 * [TodoHomeUiState.Success.actionQueue] 는 그 부모 자신을 큐에 두므로 지금 카드는 부모로 넘어가고,
 * 후보는 커밋이 끝나 단독이 된 뒤에야 오른다.
 *
 * @param nowActionId 지금 행동. 세트에서는 이것을 뺀 첫 미완료 하위가 고를 행동이고, 지금을 빼면
 *   미완료가 없는 세트와 지금이 부모 자신인 단독 행은 후보에서 빠진다.
 */
internal fun TodoHomeUiState.Success.pickCandidates(nowActionId: String?): List<PickCandidateUiState> =
    active.mapNotNull { parent ->
        val pending = parent.subtasks.filter { !it.isDone }
        if (pending.isEmpty()) {
            if (parent.id == nowActionId || parent.id in completingIds) {
                null
            } else {
                PickCandidateUiState.Single(
                    parentId = parent.id,
                    title = parent.title,
                    subtaskCount = parent.subtasks.size,
                )
            }
        } else {
            val rows = pending
                .filterNot { it.id == nowActionId || it.id in completingIds }
                .map { PickRowUiState(it.id, it.title) }
            if (rows.isEmpty()) {
                null
            } else {
                PickCandidateUiState.Set(
                    parentId = parent.id,
                    title = parent.title,
                    completedCount = parent.subtasks.count { it.isDone },
                    totalCount = parent.subtasks.size,
                    pending = rows,
                )
            }
        }
    }
