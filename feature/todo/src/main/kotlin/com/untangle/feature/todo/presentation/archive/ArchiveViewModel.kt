package com.untangle.feature.todo.presentation.archive

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.navigation.TodoRoute
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.ObserveArchivedUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class ArchiveViewModel @Inject constructor(
    observeArchived: ObserveArchivedUseCase,
    private val repository: TodoRepository,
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
            is ArchiveContract.Intent.Restore -> {
                viewModelScope.launch { repository.restore(intent.todo.id) }
                setSideEffect(ArchiveContract.SideEffect.ShowMessage("할 일로 되돌렸어요"))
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
