package com.untangle.feature.todo.presentation.contract.state

import com.untangle.feature.todo.domain.model.Todo
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * [draft]는 프로세스 데스에서 폐기한다([androidx.lifecycle.SavedStateHandle]에 싣지 않는다): 시트도 함께
 * 사라지므로 재개 의미론은 "저장된 값에서 다시 연다"다.
 */
internal data class EditSheetUiState(
    val origin: Todo,
    val draft: Todo,
    val isDiscardDialogVisible: Boolean = false,
    val openedAt: TimeMark = TimeSource.Monotonic.markNow(),
) {

    val isDirty: Boolean get() = draft != origin

    val hasSavedReminder: Boolean get() = origin.remindAt != null
}
