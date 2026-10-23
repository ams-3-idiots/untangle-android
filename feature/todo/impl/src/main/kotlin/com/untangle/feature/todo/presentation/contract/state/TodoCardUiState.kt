package com.untangle.feature.todo.presentation.contract.state

import androidx.compose.runtime.Immutable
import com.untangle.feature.todo.domain.model.Subtask
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import java.time.Instant

/**
 * 홈 카드가 그리는 값만 담는다. 재방출마다 새로 만들어지므로 `@Immutable`이어야 카드가 내용 비교로
 * 건너뛴다 — 가변 필드를 더하면 바뀐 값이 화면에 반영되지 않는다.
 *
 * @param progress null이면 하위작업 줄 없이 그리는 카드다(완료 카드이거나 자식이 없다).
 * @param minutes 하위작업이 있으면 남은 시간, 없으면 예상 시간이다.
 */
@Immutable
internal data class TodoCardUiState(
    val id: String,
    val title: String,
    val active: Boolean,
    val completing: Boolean,
    val memo: String?,
    val minutes: Int?,
    val progress: SubtaskProgress?,
    val remindAt: Instant?,
    val focusedSeconds: Int,
    val pendingSubtasks: List<SubtaskRowUiState>,
)

@Immutable
internal data class SubtaskRowUiState(
    val id: String,
    val title: String,
    val completing: Boolean,
)

internal data class SubtaskProgress(
    val done: Int,
    val total: Int,
)

internal fun Todo.toCardUiState(completingIds: Set<String>): TodoCardUiState {
    val active = status == TaskStatus.ACTIVE
    val progress = if (active) subtasks.progress() else null
    return TodoCardUiState(
        id = id,
        title = title,
        active = active,
        completing = id in completingIds,
        memo = memo,
        // 카드는 남은 시간(완료 하위 차감), 상세 시트 칩은 저장된 총량 — 시트 값은 편집 대상이라 깎으면 안 된다.
        minutes = if (progress != null) subtasks.remainingMinutes(estimatedMinutes) else estimatedMinutes,
        progress = progress,
        remindAt = remindAt,
        focusedSeconds = focusedSeconds,
        pendingSubtasks = if (progress == null) {
            emptyList()
        } else {
            subtasks.filter { !it.isDone }.map { SubtaskRowUiState(it.id, it.title, it.id in completingIds) }
        },
    )
}

/**
 * `null` = 하위작업 없음. 완료된 자식도 세므로, 카드가 미완료 행만 나열해도 "2/5"는 전체 자식
 * 기준으로 읽힌다.
 */
private fun List<Subtask>.progress(): SubtaskProgress? =
    if (isEmpty()) null else SubtaskProgress(done = count { it.isDone }, total = size)

/**
 * 총량은 [parentEstimate]가 우선이고, 없을 때만 자식 합으로 근사한다. 자식 합이 총량을 넘을 수
 * 있어(자식이 나중에 붙거나 총량이 낮게 잡힘) 0으로 clamp한다.
 *
 * `null` = 총량을 세울 근거가 없어 시간 라벨을 그리지 않는다.
 */
private fun List<Subtask>.remainingMinutes(parentEstimate: Int?): Int? {
    val subtotal = sumOf { it.estimatedMinutes ?: 0 }
    val base = parentEstimate ?: subtotal.takeIf { it > 0 } ?: return null
    val doneMinutes = filter { it.isDone }.sumOf { it.estimatedMinutes ?: 0 }
    return (base - doneMinutes).coerceAtLeast(0)
}
