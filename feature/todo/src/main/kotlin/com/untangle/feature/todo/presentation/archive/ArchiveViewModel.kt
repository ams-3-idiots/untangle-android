package com.untangle.feature.todo.presentation.archive

import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.ui.uiText
import com.untangle.core.navigation.TodoRoute
import com.untangle.feature.todo.R
import com.untangle.feature.todo.TaskStatusSource
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.ObserveArchivedUseCase
import com.untangle.feature.todo.logTaskStatusChanged
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class ArchiveViewModel @Inject constructor(
    observeArchived: ObserveArchivedUseCase,
    private val repository: TodoRepository,
    private val analytics: AnalyticsHelper,
) : BaseViewModel<ArchiveContract.State, ArchiveContract.Intent, ArchiveContract.Event, ArchiveContract.SideEffect>(
    ArchiveContract.State(),
) {

    init {
        observeArchived()
            .onEach { archived -> dispatch(ArchiveContract.Event.Loaded(archived)) }
            .launchIn(viewModelScope)
    }

    override fun handleIntent(intent: ArchiveContract.Intent) {
        when (intent) {
            is ArchiveContract.Intent.Restore -> viewModelScope.launch {
                if (!repository.restore(intent.todo.id)) return@launch
                analytics.logTaskStatusChanged(
                    taskId = intent.todo.id,
                    parentId = null,
                    isSample = intent.todo.isSample,
                    from = TaskStatus.ARCHIVED,
                    to = TaskStatus.ACTIVE,
                    sizeAtCreation = intent.todo.estimatedMinutes,
                    // 보관함 스트림은 자식을 붙이지 않는다 — 0으로 적으면 "쪼개지 않은 할 일"이라는 거짓이 남는다.
                    subtaskCount = null,
                    completedSubtasks = null,
                    source = TaskStatusSource.ARCHIVE_RESTORE,
                )
                setSideEffect(ArchiveContract.SideEffect.ShowMessage(uiText(R.string.todo_snackbar_restored)))
            }

            ArchiveContract.Intent.Back ->
                setSideEffect(ArchiveContract.SideEffect.Navigate(TodoRoute))
        }
    }

    override fun reduce(state: ArchiveContract.State, event: ArchiveContract.Event): ArchiveContract.State =
        when (event) {
            is ArchiveContract.Event.Loaded -> state.copy(archived = event.archived, isLoading = false)
        }
}
