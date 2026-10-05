package com.untangle.feature.todo.presentation.contract.state

import com.untangle.feature.todo.domain.model.Todo
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * [draft]는 프로세스 데스에서 폐기한다([androidx.lifecycle.SavedStateHandle]에 싣지 않는다): 다시 열릴 때
 * (계획 탭은 저장된 id로 호스트가 다시 연다) 저장된 값에서 읽는다.
 */
internal data class EditSheetUiState(
    val origin: Todo,
    val draft: Todo,
    val isDiscardDialogVisible: Boolean = false,
    val openedAt: TimeMark = TimeSource.Monotonic.markNow(),
) {

    val isDirty: Boolean get() = draft != origin
}
