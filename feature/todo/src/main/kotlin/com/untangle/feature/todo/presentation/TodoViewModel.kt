package com.untangle.feature.todo.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.navigation.ChatRoute
import com.untangle.feature.todo.domain.DeleteTodoUseCase
import com.untangle.feature.todo.domain.ObserveGroupedTodosUseCase
import com.untangle.feature.todo.domain.ToggleTodoUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Today (오늘) MVI ViewModel. Inherits the project's own [BaseViewModel] (core:common)
 * — no external MVI library.
 *
 * On init it subscribes to the priority-grouped todos (Room = SSOT) and reduces each
 * emission into [TodoContract.State]. Writes (toggle / delete) go through use cases and
 * surface back via that same Flow (offline-first, unidirectional). Navigation to the AI
 * chat is a one-shot [TodoContract.SideEffect.Navigate] carrying a neutral core:navigation
 * [ChatRoute]; the app router turns that into the overlay sheet. Splitting passes the
 * target todo's title as [ChatRoute.itemId] so chat can show it as context.
 */
@HiltViewModel
internal class TodoViewModel @Inject constructor(
    observeGroupedTodos: ObserveGroupedTodosUseCase,
    private val toggleTodo: ToggleTodoUseCase,
    private val deleteTodo: DeleteTodoUseCase,
) : BaseViewModel<TodoContract.State, TodoContract.Intent, TodoContract.SideEffect>(TodoContract.State()) {

    init {
        observeGroupedTodos()
            .onEach { groups -> updateState { copy(groups = groups, isLoading = false) } }
            .launchIn(viewModelScope)
    }

    override fun handleIntent(intent: TodoContract.Intent) {
        when (intent) {
            is TodoContract.Intent.ToggleDone ->
                viewModelScope.launch { toggleTodo(intent.todo.id, !intent.todo.done) }

            is TodoContract.Intent.LongPress ->
                updateState { copy(sheetTarget = intent.todo) }

            TodoContract.Intent.CloseSheet ->
                updateState { copy(sheetTarget = null) }

            TodoContract.Intent.SheetSplit -> {
                val target = currentState.sheetTarget
                updateState { copy(sheetTarget = null) }
                setSideEffect(TodoContract.SideEffect.Navigate(ChatRoute(itemId = target?.title)))
            }

            TodoContract.Intent.SheetEdit ->
                // Edit flow is out of scope (TEA-246 renders Today only) — just close.
                updateState { copy(sheetTarget = null) }

            TodoContract.Intent.SheetDelete -> {
                val target = currentState.sheetTarget
                updateState { copy(sheetTarget = null) }
                target?.let { todo -> viewModelScope.launch { deleteTodo(todo.id) } }
            }

            TodoContract.Intent.OpenChatFab ->
                setSideEffect(TodoContract.SideEffect.Navigate(ChatRoute()))
        }
    }
}
