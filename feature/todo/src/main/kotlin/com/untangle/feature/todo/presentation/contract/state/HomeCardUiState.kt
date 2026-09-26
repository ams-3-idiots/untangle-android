package com.untangle.feature.todo.presentation.contract.state

import com.untangle.feature.todo.domain.model.HomeCardState
import com.untangle.feature.todo.domain.model.NextOrigin
import com.untangle.feature.todo.domain.model.Subtask
import com.untangle.feature.todo.domain.model.Todo
import java.time.Instant

/**
 * 카드 한 장이 그리는 값. 예상 시간·메모·하위 진행률은 없다 — 카드가 그것을 그리지 않는다.
 */
internal data class ActionUiState(
    val id: String,
    val title: String,
    /** 목표 줄. 행동이 부모 자신이면 null 이고 그 줄을 비운다. */
    val goal: String?,
    /** 언제나 부모의 값이다 — 하위 작업 행에는 알림 시각이 없다. */
    val remindAt: Instant?,
    /** 이 행동이 속한 할 일. 행동이 부모 자신이면 자기 id 이며, 앞 카드 탭이 여는 수정 시트의 대상이다. */
    val todoId: String,
)

/** [now] 가 null 이면 오늘 할 행동이 없다(전부 완료). [next] 만 null 이면 마지막 하나다. */
internal data class HomeCardUiState(
    val now: ActionUiState?,
    val next: ActionUiState?,
    /** 뒷 카드의 라벨을 '뒤로 보냄'으로 그릴지. 출처가 `sent_back` 이고 그 값이 유효할 때만 참이다. */
    val isNextSentBack: Boolean,
)

/**
 * 행동 큐. 저장하지 않고 방출마다 다시 센다 — 완료·보관·삭제가 어느 경로에서 일어나도 다음
 * 방출에서 스스로 맞는다.
 *
 * 순서는 [TodoHomeUiState.Success.active] 그대로다. 카드 뷰가 새 순서를 만들면 같은 할 일에
 * 순서가 둘이 되고, 목록 뷰·위젯·서버가 읽는 순서와 갈린다. **하위 작업이 있는 부모는 자기
 * 카드로 오르지 않는다** — 그 부모의 행동은 미완료 하위 작업뿐이고, 하위를 다 끝낸 부모는 목록
 * 뷰에서 사용자가 직접 체크한다(사용자 결정). 하위 작업이 없는 할 일만 부모 자신이 행동이다.
 *
 * 커밋 대기 중인 행동은 빠진다. 그 행은 아직 완료로 방출되지 않았지만 사용자에게는 이미 끝낸
 * 것이라, 남겨 두면 방금 체크한 것이 지금 카드로 되돌아온다.
 */
internal fun TodoHomeUiState.Success.actionQueue(): List<ActionUiState> =
    active.flatMap { parent ->
        if (parent.subtasks.isEmpty()) {
            listOf(parent.toAction())
        } else {
            parent.subtasks.filter { !it.isDone }.map { it.toAction(parent) }
        }
    }.filterNot { it.id in completingIds }

/**
 * 저장된 지금·다음을 큐 위에 얹는다. 큐에 없는 id 는 그 값만 버리고 파생 값을 쓴다 — 완료·보관·
 * 삭제되었거나 다른 날짜로 옮겨진 행이 여기 해당한다.
 */
internal fun TodoHomeUiState.Success.toCardUiState(card: HomeCardState): HomeCardUiState {
    val queue = actionQueue()
    val now = queue.firstOrNull { it.id == card.nowActionId } ?: queue.firstOrNull()
    val next = queue.firstOrNull { it.id == card.nextActionId && it.id != now?.id }
        ?: now?.let { queue.nextAfter(it) }
    return HomeCardUiState(
        now = now,
        next = next,
        // 출처는 다음 id 가 저장된 값일 때만 뜻이 있다. 파생으로 채워진 다음은 '다음'이다.
        isNextSentBack = next != null &&
            next.id == card.nextActionId &&
            card.nextOrigin == NextOrigin.SENT_BACK,
    )
}

/**
 * 파생 다음은 **지금의 부모를 먼저 소진**한다 — 같은 부모의 남은 하위 작업 중 첫째, 없으면 목록
 * 순서에서 다른 부모의 첫 행동. 고른 다음이 소비된 뒤에도 그 부모 안에서 이어지고, 다른 부모로
 * 넘어가는 것은 지금의 부모에 남은 하위가 없을 때뿐이다.
 */
private fun List<ActionUiState>.nextAfter(now: ActionUiState): ActionUiState? =
    firstOrNull { it.id != now.id && it.todoId == now.todoId }
        ?: firstOrNull { it.todoId != now.todoId }

private fun Todo.toAction() = ActionUiState(
    id = id,
    title = title,
    goal = null,
    remindAt = remindAt,
    todoId = id,
)

private fun Subtask.toAction(parent: Todo) = ActionUiState(
    id = id,
    title = title,
    goal = parent.title,
    remindAt = parent.remindAt,
    todoId = parent.id,
)
