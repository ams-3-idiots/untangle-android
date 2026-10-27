package com.untangle.feature.chat.presentation.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.untangle.core.common.time.logicalToday
import com.untangle.core.common.time.toWallClockTime
import com.untangle.core.ui.component.EditSheet
import com.untangle.core.ui.component.EditSheetSchedule
import com.untangle.core.ui.component.EditSheetSubtask
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.contract.state.SubtaskUiState
import com.untangle.feature.chat.presentation.contract.state.TaskUiState
import com.untangle.feature.chat.presentation.util.applyTo
import com.untangle.feature.chat.presentation.util.plannedDateLabel
import com.untangle.feature.chat.presentation.util.schedule
import com.untangle.feature.chat.presentation.util.toEditDraft
import com.untangle.feature.chat.presentation.util.updateSchedule
import java.util.UUID

/**
 * 쪼개기 결과 카드와 결정 전 제안 카드의 **저장 전 초안**을 고친다. Room·서버에 닿지 않으므로 초안은 여기 로컬이고 ✓(확정)만이
 * [onConfirm]으로 되돌려 준다.
 *
 * @param canDeleteExistingSubtasks 카드의 하위 작업 삭제 메뉴를 여는지 — 새 부모 카드이거나 기준선이 실린
 * 카드면 연다(기준선 단계는 저장이 지우고, AI가 새로 제안한 단계는 저장하지 않으면 그만이다). 기준선 키가
 * 없던 옛 카드는 저장이 지우지 못해 숨긴다.
 */
@Composable
internal fun SplitCardEditSheet(
    parent: TaskUiState,
    subtasks: List<SubtaskUiState>,
    canDeleteExistingSubtasks: Boolean,
    onConfirm: (TaskUiState, List<SubtaskUiState>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val origin = remember(parent.id) { parent.toEditDraft(subtasks) }
    var draft by remember(parent.id) { mutableStateOf(origin) }
    val today = remember { logicalToday() }
    val isDirty = draft != origin
    var discardVisible by remember { mutableStateOf(false) }
    val undeletableIds = remember(origin, canDeleteExistingSubtasks) {
        if (canDeleteExistingSubtasks) emptySet<String>() else origin.subtasks.map { it.id }.toSet()
    }
    fun updateSubtasks(change: (List<SubtaskUiState>) -> List<SubtaskUiState>) {
        draft = draft.copy(subtasks = change(draft.subtasks))
    }
    EditSheet(
        title = draft.title,
        onTitleChange = { draft = draft.copy(title = it) },
        estimatedMinutes = draft.minutes,
        onEstimateChange = { draft = draft.copy(minutes = it) },
        // 카드가 실어 나르는 배열 순서(=실행 순서)를 재정렬하지 않는다.
        subtasks = draft.subtasks.map { EditSheetSubtask(it.id, it.title, it.isDone, canDelete = it.id !in undeletableIds) },
        onAddSubtask = { title -> updateSubtasks { it + SubtaskUiState(id = UUID.randomUUID().toString(), title = title) } },
        onRenameSubtask = { id, title -> updateSubtasks { steps -> steps.map { if (it.id == id) it.copy(title = title) else it } } },
        onToggleSubtask = { id -> updateSubtasks { steps -> steps.map { if (it.id == id) it.copy(isDone = !it.isDone) else it } } },
        onDeleteSubtask = { id -> updateSubtasks { steps -> steps.filterNot { it.id == id } } },
        memo = draft.memo,
        onMemoChange = { draft = draft.copy(memo = it) },
        isDirty = isDirty,
        isDiscardDialogVisible = discardVisible,
        onRequestClose = { if (isDirty) discardVisible = true else onDismiss() },
        onSave = {
            // 손대지 않은 ✓가 서버 제목의 앞뒤 공백을 trim해 하지 않은 수정으로 기록되지 않게 한다.
            if (isDirty) {
                val confirmed = draft.copy(title = draft.title.trim().ifEmpty { origin.title })
                onConfirm(confirmed.applyTo(parent), confirmed.subtasks)
            } else {
                onDismiss()
            }
        },
        onDiscard = onDismiss,
        schedule = EditSheetSchedule(
            day = draft.plannedFor,
            dayLabel = draft.plannedFor?.let { context.plannedDateLabel(it, today) }
                ?: context.getString(R.string.chat_card_edit_date_none),
            today = today,
            startTime = draft.startTime,
            remindBeforeMinutes = draft.schedule.reminderInterval(),
            remindAt = draft.remindAt?.toWallClockTime(),
            onChange = { day, time, before -> draft = draft.updateSchedule { it.withSchedule(day, time, before) } },
            onStartTimeChange = { time ->
                draft = draft.updateSchedule { it.withSchedule(it.day, time, it.reminderInterval()) }
            },
            onReminderChange = { before -> draft = draft.updateSchedule { it.withReminderBefore(before) } },
            onClear = { draft = draft.updateSchedule { it.withSchedule(null, null, null) } },
        ),
    )
}
