package com.untangle.feature.todo.presentation.archive

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.navigation.TodoRoute
import com.untangle.feature.todo.domain.usecase.ObserveArchivedUseCase
import com.untangle.feature.todo.domain.usecase.RestoreTodoUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 보관함 (archive) MVI ViewModel (#99). Inherits the project's own [BaseViewModel] (core:common).
 *
 * On init it subscribes to the archived list (Room = SSOT, offline-only) and reduces each emission
 * into [ArchiveContract.State]. Restoring a card writes through [RestoreTodoUseCase] and surfaces
 * back via that same Flow (the card leaves this list and re-appears in the active home). Back
 * navigation is a one-shot [ArchiveContract.SideEffect.Navigate] carrying [TodoRoute] — the app
 * router's clear-to-root branch returns home (system back does the equivalent pop).
 */
@HiltViewModel
internal class ArchiveViewModel @Inject constructor(
    observeArchived: ObserveArchivedUseCase,
    private val restoreTodo: RestoreTodoUseCase,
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
                viewModelScope.launch { restoreTodo(intent.todo.id) }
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
